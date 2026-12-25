package com.scanni.app.ui.scanner

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scanni.app.core.geometry.Quad
import com.scanni.app.core.geometry.QuadStabilizer
import com.scanni.app.core.geometry.Vec2
import com.scanni.app.domain.PageIntake
import com.scanni.app.domain.ScanSession
import com.scanni.app.domain.model.CapturedPage
import com.scanni.app.domain.model.ScanMode
import com.scanni.app.domain.repo.SettingsRepository
import com.scanni.app.vision.FrameReading
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The single message under the camera picture. */
enum class ScanHint { SEARCHING, NOT_FOUND, HOLD_STILL, READY, CAPTURED, NEXT_PAGE, MOVE_BACK, DARK, PHOTO, FAILED, BUSY }

/** Slow-changing state. The outline, which changes every frame, is [LiveOutline]. */
data class ScannerUiState(
    val mode: ScanMode = ScanMode.DOCUMENT,
    val torchOn: Boolean = false,
    val pages: List<CapturedPage> = emptyList(),
    val hint: ScanHint = ScanHint.SEARCHING,
    val autoCapture: Boolean = true,
    val capturing: Boolean = false,
    /** 1-based number of the page being retaken, or 0. */
    val retakingPage: Int = 0,
)

/** Read only while drawing, so camera frames never recompose the screen. */
data class LiveOutline(
    val quad: Quad? = null,
    val progress: Float = 0f,
    val locked: Boolean = false,
    val frameWidth: Int = 3,
    val frameHeight: Int = 4,
)

sealed interface ScannerEvent {
    data object Capture : ScannerEvent
    data object Captured : ScannerEvent
    data object RetakeDone : ScannerEvent
    data object ImportFailed : ScannerEvent
}

class ScannerViewModel(
    private val session: ScanSession,
    private val settingsRepository: SettingsRepository,
    private val intake: PageIntake,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) : ViewModel() {

    private data class Camera(
        val torchOn: Boolean = false,
        val capturing: Boolean = false,
        val hint: ScanHint = ScanHint.SEARCHING,
    )

    private val lock = Any()
    private val stabilizer = QuadStabilizer()
    private var look: FloatArray? = null
    private var darkFrames = 0
    private var dark = false
    private var bestSharpness = 0f
    private var sureness = 0f
    private var searchingSince = -1L
    private var noticeUntil = 0L

    private val camera = MutableStateFlow(Camera())
    private val _outline = MutableStateFlow(LiveOutline())
    val outline: StateFlow<LiveOutline> = _outline

    private val _events = MutableSharedFlow<ScannerEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ScannerEvent> = _events

    /** Recovers the shutter if the camera never answers. */
    private var watchdog: Job? = null

    val uiState: StateFlow<ScannerUiState> = combine(
        session.pages, session.mode, settingsRepository.settings, camera, session.retaking,
    ) { pages, mode, settings, camera, retaking ->
        ScannerUiState(
            mode = mode,
            torchOn = camera.torchOn,
            pages = pages,
            hint = camera.hint,
            autoCapture = settings.autoCapture,
            capturing = camera.capturing,
            retakingPage = pages.indexOfFirst { it.id == retaking } + 1,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000), ScannerUiState())

    val mode: ScanMode get() = session.mode.value
    val isTracking: Boolean get() = _outline.value.quad != null

    /** Called on the camera analysis thread for every frame. */
    fun onReading(reading: FrameReading) {
        val ui = uiState.value
        val fire = synchronized(lock) {
            val quad = reading.detection?.quad
            updateLight(reading.brightness)
            val cutOff = quad != null && quad.corners.count { it.isAtEdge() } >= 2
            if (quad != null) {
                look = reading.look
                bestSharpness = maxOf(bestSharpness * 0.98f, reading.sharpness)
            }
            val sharp = reading.sharpness >= bestSharpness * 0.55f
            // Averaged: one doubtful frame must not restart the countdown.
            val now = if (reading.detection?.isSure == true) 1f else 0f
            sureness = if (quad == null) 0f else if (sureness == 0f) now else 0.75f * sureness + 0.25f * now
            val sure = sureness >= 0.5f
            val state = stabilizer.onFrame(
                quad, reading.timestampMs,
                allowLock = !dark && !cutOff && sharp && sure,
                look = reading.look,
            )
            _outline.value = when (state) {
                QuadStabilizer.State.Searching -> LiveOutline(null, 0f, false, reading.width, reading.height)
                is QuadStabilizer.State.Tracking ->
                    LiveOutline(state.quad, if (ui.autoCapture) state.steadyProgress else 0f, false, reading.width, reading.height)
                is QuadStabilizer.State.Locked ->
                    LiveOutline(state.quad, 1f, true, reading.width, reading.height)
            }
            showHint(state, cutOff, sure, ui.autoCapture)
            state is QuadStabilizer.State.Locked && ui.autoCapture
        }
        if (fire) requestCapture()
    }

    private fun Vec2.isAtEdge() =
        x < EDGE || y < EDGE || x > 1f - EDGE || y > 1f - EDGE

    private fun updateLight(brightness: Float) {
        darkFrames = if (brightness < DARK_BELOW) darkFrames + 1 else 0
        if (darkFrames >= 8) dark = true
        if (brightness > DARK_ABOVE) dark = false
    }

    private fun showHint(state: QuadStabilizer.State, cutOff: Boolean, sure: Boolean, auto: Boolean) {
        val now = clock()
        if (now < noticeUntil) return
        if (state != QuadStabilizer.State.Searching) searchingSince = -1
        val hint = when {
            !mode.detectionEnabled -> ScanHint.PHOTO
            dark && !camera.value.torchOn -> ScanHint.DARK
            state == QuadStabilizer.State.Searching -> {
                if (searchingSince < 0) searchingSince = now
                if (now - searchingSince > NOT_FOUND_AFTER_MS) ScanHint.NOT_FOUND else ScanHint.SEARCHING
            }
            cutOff -> ScanHint.MOVE_BACK
            stabilizer.waitingForNewPage -> ScanHint.NEXT_PAGE
            // Not certain enough to take the photo by itself: leave it to the user.
            !sure || state is QuadStabilizer.State.Locked && !auto -> ScanHint.READY
            else -> ScanHint.HOLD_STILL
        }
        camera.update { it.copy(hint = hint) }
    }

    private fun notice(hint: ScanHint, forMs: Long) {
        noticeUntil = clock() + forMs
        camera.update { it.copy(hint = hint) }
    }

    /** Shutter button, volume key or a page that has been still long enough. */
    fun requestCapture() {
        var fire = false
        camera.update {
            fire = !it.capturing
            it.copy(capturing = true)
        }
        if (!fire) return
        watchdog?.cancel()
        watchdog = viewModelScope.launch {
            delay(CAPTURE_TIMEOUT_MS)
            if (camera.value.capturing) onCaptureError()
        }
        _events.tryEmit(ScannerEvent.Capture)
    }

    /** @param rotationDeg turn that makes the photo upright when the phone was held sideways */
    fun onCaptured(path: String, rotationDeg: Int) {
        watchdog?.cancel()
        val mode = session.mode.value
        val live = synchronized(lock) {
            stabilizer.markCaptured(look)
            _outline.value.quad.takeIf { mode.detectionEnabled }
        }
        val retake = session.retaking.value != null
        viewModelScope.launch {
            runCatching { intake.addPhoto(path, live, rotationDeg, mode) }
                .onSuccess {
                    camera.update { it.copy(capturing = false) }
                    notice(ScanHint.CAPTURED, 900)
                    _events.tryEmit(if (retake) ScannerEvent.RetakeDone else ScannerEvent.Captured)
                }
                .onFailure { onCaptureError() }
        }
    }

    fun onCaptureError() {
        watchdog?.cancel()
        // Without a pause, auto-capture would hammer a camera that just failed.
        synchronized(lock) { stabilizer.reset() }
        camera.update { it.copy(capturing = false) }
        notice(ScanHint.FAILED, 2_500)
    }

    fun onCameraBusy() = notice(ScanHint.BUSY, Long.MAX_VALUE / 2)

    fun onCameraReady() {
        noticeUntil = 0
        camera.update { it.copy(hint = if (mode.detectionEnabled) ScanHint.SEARCHING else ScanHint.PHOTO) }
    }

    fun setMode(mode: ScanMode) {
        session.setMode(mode)
        synchronized(lock) {
            stabilizer.reset()
            bestSharpness = 0f
            searchingSince = -1
        }
        _outline.update { it.copy(quad = null, progress = 0f, locked = false) }
        camera.update { it.copy(hint = if (mode.detectionEnabled) ScanHint.SEARCHING else ScanHint.PHOTO) }
    }

    fun toggleTorch() = camera.update { it.copy(torchOn = !it.torchOn) }

    fun toggleAuto() {
        viewModelScope.launch { settingsRepository.setAutoCapture(!uiState.value.autoCapture) }
    }

    fun cancelRetake() = session.startRetake(null)

    fun importPhotos(context: Context, uris: List<Uri>) {
        viewModelScope.launch {
            val retake = session.retaking.value != null
            val opened = intake.importPhotos(context, uris, session.mode.value)
            when {
                opened == 0 -> _events.tryEmit(ScannerEvent.ImportFailed)
                retake -> _events.tryEmit(ScannerEvent.RetakeDone)
            }
        }
    }

    private companion object {
        const val CAPTURE_TIMEOUT_MS = 6_000L
        const val NOT_FOUND_AFTER_MS = 5_000L
        const val DARK_BELOW = 45f
        const val DARK_ABOVE = 60f
        const val EDGE = 0.004f
    }
}
