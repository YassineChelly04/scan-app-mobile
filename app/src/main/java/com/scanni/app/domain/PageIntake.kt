package com.scanni.app.domain

import android.content.Context
import android.net.Uri
import com.scanni.app.core.geometry.Quad
import com.scanni.app.core.image.ImageIo
import com.scanni.app.data.files.PageFileStore
import com.scanni.app.domain.model.CapturedPage
import com.scanni.app.domain.model.ScanMode
import com.scanni.app.vision.DocumentDetector
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Brings photos into the current scan. A page appears at once with the outline
 * the camera showed; the exact outline is found on the full photo in the
 * background, so the next page can be captured without waiting.
 */
class PageIntake(
    private val session: ScanSession,
    private val fileStore: PageFileStore,
    private val detector: DocumentDetector,
    private val scope: CoroutineScope,
) {
    private val oneAtATime = Mutex()
    private val running = MutableStateFlow(0)

    /** Returns once every photo's exact outline has been worked out. */
    suspend fun awaitIdle() {
        running.first { it == 0 }
    }

    /** @param rotationDeg turn that makes the page upright when the phone was held sideways */
    suspend fun addPhoto(path: String, live: Quad?, rotationDeg: Int, mode: ScanMode) {
        val page = withContext(Dispatchers.IO) { newPage(path, live, rotationDeg, mode) }
        if (session.retaking.value != null) session.replaceRetaken(page) else session.add(page)
        if (mode.detectionEnabled) refineLater(page, live, mode)
    }

    /** @return how many of [uris] could be read */
    suspend fun importPhotos(context: Context, uris: List<Uri>, mode: ScanMode): Int =
        withContext(Dispatchers.IO) {
            uris.count { uri ->
                runCatching {
                    val target = fileStore.newSessionFile()
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("Cannot open $uri")
                    addPhoto(target.absolutePath, null, 0, mode)
                }.isSuccess
            }
        }

    private fun newPage(path: String, live: Quad?, rotationDeg: Int, mode: ScanMode): CapturedPage {
        val (width, height) = ImageIo.orientedSize(path)
        require(width > 0 && height > 0) { "Not an image: $path" }
        return CapturedPage(
            id = UUID.randomUUID().toString(),
            originalPath = path,
            widthPx = width,
            heightPx = height,
            detectedQuad = live,
            quad = live ?: Quad.FULL,
            rotationDeg = rotationDeg,
            filter = mode.defaultFilter,
        )
    }

    private fun refineLater(page: CapturedPage, live: Quad?, mode: ScanMode) {
        running.update { it + 1 }
        scope.launch {
            val found = oneAtATime.withLock {
                detector.detectFile(page.originalPath, mode.minAreaFraction, live)
            }
            session.update(page.id) { current ->
                when {
                    // The user already cropped it by hand: leave their crop alone.
                    current.quad != page.quad -> current
                    found == null -> current.copy(checkCrop = true)
                    else -> current.copy(
                        quad = found.quad,
                        detectedQuad = found.quad,
                        checkCrop = !found.isSure,
                    )
                }
            }
        }.invokeOnCompletion { running.update { it - 1 } }
    }
}
