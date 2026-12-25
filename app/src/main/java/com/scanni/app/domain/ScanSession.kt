package com.scanni.app.domain

import com.scanni.app.core.util.move
import com.scanni.app.domain.model.CapturedPage
import com.scanni.app.domain.model.ScanMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory state of an in-progress scan, shared between the scanner and the
 * review screen. Cleared when the scan is saved or discarded.
 */
class ScanSession {

    private val _pages = MutableStateFlow<List<CapturedPage>>(emptyList())
    val pages: StateFlow<List<CapturedPage>> = _pages

    private val _mode = MutableStateFlow(ScanMode.DOCUMENT)
    val mode: StateFlow<ScanMode> = _mode

    fun setMode(mode: ScanMode) {
        _mode.value = mode
    }

    fun add(page: CapturedPage) {
        _pages.update { it + page }
    }

    /** Folder the finished document goes into, when the scan began inside one. */
    var folderId: String? = null

    private val _retaking = MutableStateFlow<String?>(null)

    /** Page the next photo replaces, or null when photos are appended. */
    val retaking: StateFlow<String?> = _retaking

    fun startRetake(pageId: String?) {
        _retaking.value = pageId
    }

    private var openAt: String? = null

    /** Index review should open on, once; 0 unless a page was just retaken. */
    fun takeOpenAt(): Int {
        val id = openAt
        openAt = null
        return _pages.value.indexOfFirst { it.id == id }.coerceAtLeast(0)
    }

    /** Puts [page] where the page being retaken was; appends if that page is gone. */
    fun replaceRetaken(page: CapturedPage) {
        val target = _retaking.value
        _retaking.value = null
        openAt = page.id
        _pages.update { pages ->
            if (pages.any { it.id == target }) pages.map { if (it.id == target) page else it } else pages + page
        }
    }

    fun insert(index: Int, page: CapturedPage) {
        _pages.update { it.toMutableList().apply { add(index.coerceIn(0, size), page) } }
    }

    fun updateAll(transform: (CapturedPage) -> CapturedPage) {
        _pages.update { it.map(transform) }
    }

    fun remove(pageId: String): CapturedPage? {
        var removed: CapturedPage? = null
        _pages.update { pages ->
            removed = pages.firstOrNull { it.id == pageId }
            pages.filterNot { it.id == pageId }
        }
        return removed
    }

    fun update(pageId: String, transform: (CapturedPage) -> CapturedPage) {
        _pages.update { pages ->
            pages.map { if (it.id == pageId) transform(it) else it }
        }
    }

    fun move(fromIndex: Int, toIndex: Int) {
        _pages.update { it.move(fromIndex, toIndex) }
    }

    fun clear() {
        _pages.value = emptyList()
        _retaking.value = null
        folderId = null
        _mode.value = ScanMode.DOCUMENT
    }
}
