package com.scanni.app.core.geometry

import kotlin.math.PI
import kotlin.math.abs

/**
 * Turns noisy per-frame detections into a calm outline and decides when the page
 * has been still long enough to photograph.
 *
 * - Smoothing is a One Euro filter: heavy when the page is still (no jitter),
 *   light when it moves (no lag), and independent of the frame rate.
 * - A single wild detection is ignored; a consistent new position is followed.
 * - After a capture the same page is not taken again, even when it leaves the view
 *   and comes back, until a different page is seen or the caller resets.
 */
class QuadStabilizer(private val config: Config = Config()) {

    data class Config(
        /** Corner speed, in frame widths per second, below which the page is still. */
        val stillSpeed: Float = 0.06f,
        /** Speed above which stillness is lost again; the gap avoids flicker. */
        val movingSpeed: Float = 0.10f,
        val steadyDurationMs: Long = 600,
        val lostGraceMs: Long = 350,
        /** Corner jump treated as a detection glitch until it repeats. */
        val jump: Float = 0.08f,
        /** Mean brightness difference (0..255) that makes it a different page. */
        val pageChange: Float = 9f,
    )

    sealed interface State {
        data object Searching : State
        data class Tracking(val quad: Quad, val steadyProgress: Float) : State
        data class Locked(val quad: Quad) : State
    }

    private class Sample(val quad: Quad, val at: Long)

    private var smoothed: Quad? = null
    private val speeds = FloatArray(8)
    private val recent = ArrayDeque<Sample>()
    private var lastSeenAt = -1L
    private var stillSince = -1L
    private var locked = false
    private var glitches = 0
    private var glitchQuad: Quad? = null

    /** Look of the page already photographed; null when any page may be taken. */
    private var takenLook: FloatArray? = null
    private var takenPending = false

    /** True while the page in view is the one already captured. */
    val waitingForNewPage: Boolean get() = takenPending

    /**
     * @param allowLock false while the picture is unfit (dark, blurred, cut off)
     * @param look small brightness thumbnail of the flattened page, if available
     */
    fun onFrame(
        detected: Quad?,
        nowMs: Long,
        allowLock: Boolean = true,
        look: FloatArray? = null,
    ): State {
        if (detected == null) return onMissing(nowMs)

        val previous = smoothed
        if (previous != null && previous.maxCornerDistance(detected) > config.jump) {
            val same = glitchQuad?.let { it.maxCornerDistance(detected) <= config.jump } ?: false
            glitches = if (same) glitches + 1 else 1
            glitchQuad = detected
            if (glitches < 3) {
                lastSeenAt = nowMs
                stillSince = -1
                locked = false
                return State.Tracking(previous, 0f)
            }
            restartAt(detected, nowMs)
        } else {
            val dt = if (lastSeenAt >= 0) ((nowMs - lastSeenAt) / 1000f).coerceIn(0.001f, 0.5f) else 0f
            smoothed = if (previous == null || dt == 0f) detected else smooth(previous, detected, dt)
        }
        glitches = 0
        glitchQuad = null
        lastSeenAt = nowMs

        recent.addLast(Sample(detected, nowMs))
        while (recent.size > 1 && nowMs - recent.first().at > SPEED_WINDOW_MS) recent.removeFirst()
        val oldest = recent.first()
        val speed = if (nowMs > oldest.at) {
            detected.maxCornerDistance(oldest.quad) * 1000f / maxOf(nowMs - oldest.at, SPEED_WINDOW_MS / 2)
        } else {
            0f
        }
        val limit = if (stillSince >= 0) config.movingSpeed else config.stillSpeed
        if (speed > limit) {
            stillSince = -1
            locked = false
        } else if (stillSince < 0) {
            stillSince = nowMs
        }

        if (!allowLock) {
            stillSince = -1
            locked = false
        }
        if (takenPending && stillSince >= 0 && nowMs - stillSince >= SETTLE_MS && isNewPage(look)) {
            takenPending = false
            takenLook = null
            stillSince = nowMs
        }
        return stateAt(nowMs)
    }

    /** The page in view was photographed: do not take it again. */
    fun markCaptured(look: FloatArray?) {
        takenLook = look
        takenPending = true
        locked = false
        stillSince = -1
    }

    /** Forgets everything, e.g. when the scan mode changes. */
    fun reset() {
        clearTrack()
        takenPending = false
        takenLook = null
    }

    private fun onMissing(nowMs: Long): State {
        if (smoothed != null && nowMs - lastSeenAt <= config.lostGraceMs) return stateAt(nowMs)
        // A shaky hand or the shutter can hide a page for a moment, so the captured
        // page is remembered and compared with whatever comes into view next.
        if (takenLook == null) takenPending = false
        clearTrack()
        return State.Searching
    }

    private fun isNewPage(look: FloatArray?): Boolean {
        val taken = takenLook ?: return false
        if (look == null || look.size != taken.size || look.isEmpty()) return false
        // Compare after removing overall brightness, so exposure drift is not a new page.
        val a = taken.average().toFloat()
        val b = look.average().toFloat()
        var sum = 0f
        for (i in look.indices) sum += abs((look[i] - b) - (taken[i] - a))
        return sum / look.size > config.pageChange
    }

    private fun restartAt(quad: Quad, nowMs: Long) {
        smoothed = quad
        speeds.fill(0f)
        recent.clear()
        stillSince = -1
        locked = false
        lastSeenAt = nowMs
    }

    private fun clearTrack() {
        smoothed = null
        speeds.fill(0f)
        recent.clear()
        lastSeenAt = -1
        stillSince = -1
        locked = false
        glitches = 0
        glitchQuad = null
    }

    private fun smooth(from: Quad, to: Quad, dt: Float): Quad {
        val out = FloatArray(8)
        for (i in 0 until 4) {
            out[i * 2] = euro(i * 2, from.corners[i].x, to.corners[i].x, dt)
            out[i * 2 + 1] = euro(i * 2 + 1, from.corners[i].y, to.corners[i].y, dt)
        }
        return Quad(Vec2(out[0], out[1]), Vec2(out[2], out[3]), Vec2(out[4], out[5]), Vec2(out[6], out[7]))
    }

    private fun euro(i: Int, previous: Float, value: Float, dt: Float): Float {
        speeds[i] += alpha(1f, dt) * ((value - previous) / dt - speeds[i])
        val cutoff = 1.2f + 12f * abs(speeds[i])
        return previous + alpha(cutoff, dt) * (value - previous)
    }

    private fun alpha(cutoffHz: Float, dt: Float): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoffHz)
        return 1f / (1f + tau / dt)
    }

    private fun stateAt(nowMs: Long): State {
        val quad = smoothed ?: return State.Searching
        if (takenPending) return State.Tracking(quad, 0f)
        if (locked) return State.Locked(quad)
        val progress = if (stillSince < 0) {
            0f
        } else {
            ((nowMs - stillSince).toFloat() / config.steadyDurationMs).coerceIn(0f, 1f)
        }
        if (progress >= 1f) {
            locked = true
            return State.Locked(quad)
        }
        return State.Tracking(quad, progress)
    }

    private companion object {
        const val SPEED_WINDOW_MS = 250L
        const val SETTLE_MS = 200L
    }
}
