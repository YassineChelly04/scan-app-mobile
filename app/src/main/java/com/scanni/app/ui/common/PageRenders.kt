package com.scanni.app.ui.common

import com.scanni.app.core.geometry.Quad
import com.scanni.app.core.image.ImageIo
import com.scanni.app.data.files.PageFileStore
import com.scanni.app.domain.model.ScanFilter
import com.scanni.app.domain.processing.PageProcessor
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** How a page looks after its edits. */
data class PageLook(val originalPath: String, val quad: Quad?, val rotationDeg: Int, val filter: ScanFilter) {
    val key: String get() = "${cropKey}_$filter"
    val cropKey: String get() = "${quad?.encode()}|$rotationDeg".hashCode().toString()
}

/** @param path last finished picture; kept on screen while a newer one is made */
data class PagePreview(val key: String, val path: String?, val processing: Boolean)

/** Screen-size pictures of edited pages and their filter samples, made in the background. */
class PageRenders(
    private val processor: PageProcessor,
    private val fileStore: PageFileStore,
    private val scope: CoroutineScope,
) {
    private val _pages = MutableStateFlow<Map<String, PagePreview>>(emptyMap())
    val pages: StateFlow<Map<String, PagePreview>> = _pages

    private val _filters = MutableStateFlow<Map<String, Map<ScanFilter, String>>>(emptyMap())
    val filters: StateFlow<Map<String, Map<ScanFilter, String>>> = _filters

    private val pageJobs = ConcurrentHashMap<String, Job>()
    private val filterJobs = ConcurrentHashMap<String, Pair<String, Job>>()

    /** Two full photos in memory at once is enough on small phones. */
    private val slots = Semaphore(2)

    fun showPage(id: String, look: PageLook) {
        if (_pages.value[id]?.key == look.key) return
        pageJobs[id]?.cancel()
        _pages.update { it + (id to PagePreview(look.key, it[id]?.path, processing = true)) }
        pageJobs[id] = scope.launch(Dispatchers.Default) {
            val path = render(id, look, PageProcessor.PREVIEW_SIZE)
            _pages.update { all ->
                if (all[id]?.key == look.key) all + (id to PagePreview(look.key, path, processing = false)) else all
            }
        }
    }

    fun showFilters(id: String, look: PageLook) {
        val running = filterJobs[id]
        if (running?.first == look.cropKey) return
        running?.second?.cancel()
        filterJobs[id] = look.cropKey to scope.launch(Dispatchers.Default) {
            for (filter in ScanFilter.entries) {
                val path = render(id, look.copy(filter = filter), PageProcessor.FILTER_CHIP_SIZE) ?: continue
                _filters.update { it + (id to (it[id].orEmpty() + (filter to path))) }
            }
        }
    }

    fun forget(id: String) {
        pageJobs.remove(id)?.cancel()
        filterJobs.remove(id)?.second?.cancel()
        _pages.update { it - id }
        _filters.update { it - id }
    }

    private suspend fun render(id: String, look: PageLook, size: Int): String? = slots.withPermit {
        try {
            val file = fileStore.previewFile("${id}_${look.key}_$size")
            if (!file.exists()) {
                val bitmap = processor.render(look.originalPath, look.quad, look.rotationDeg, look.filter, size)
                ImageIo.saveJpeg(bitmap, file, quality = 88)
                bitmap.recycle()
            }
            file.absolutePath
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Unreadable photo or out of memory: the screen falls back to the original.
            null
        }
    }
}
