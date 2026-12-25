package com.scanni.app.ui.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scanni.app.core.geometry.Quad
import com.scanni.app.data.files.PageFileStore
import com.scanni.app.domain.PageIntake
import com.scanni.app.domain.ScanSession
import com.scanni.app.domain.model.CapturedPage
import com.scanni.app.domain.model.ScanFilter
import com.scanni.app.domain.processing.PageProcessor
import com.scanni.app.domain.usecase.SaveScanUseCase
import com.scanni.app.ui.common.PageLook
import com.scanni.app.ui.common.PagePreview
import com.scanni.app.ui.common.PageRenders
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

enum class SaveProblem { FAILED, STORAGE_FULL }

/** A page that can still be brought back. */
data class DeletedPage(val index: Int, val page: CapturedPage)

data class ReviewUiState(
    val pages: List<CapturedPage> = emptyList(),
    val previews: Map<String, PagePreview> = emptyMap(),
    val filters: Map<String, Map<ScanFilter, String>> = emptyMap(),
    val edit: Edit = Edit(),
) {
    data class Edit(
        val croppingPageId: String? = null,
        /** The current filter goes to every page. */
        val sameFilter: Boolean = false,
        /** Page being written, counted from 1; 0 when not saving. */
        val savingPage: Int = 0,
        val problem: SaveProblem? = null,
        val deleted: DeletedPage? = null,
    )

    val saving: Boolean get() = edit.savingPage > 0
}

data class ScanSaved(val documentId: String, val share: Boolean)

class ReviewViewModel(
    private val session: ScanSession,
    private val fileStore: PageFileStore,
    private val intake: PageIntake,
    processor: PageProcessor,
    private val saveScan: SaveScanUseCase,
) : ViewModel() {

    private val renders = PageRenders(processor, fileStore, viewModelScope)
    private val edit = MutableStateFlow(ReviewUiState.Edit())
    private var undoTimer: Job? = null

    private val _saved = MutableSharedFlow<ScanSaved>(replay = 1)
    val saved: SharedFlow<ScanSaved> = _saved

    /** Page to show first: the one just retaken, otherwise the first. */
    val startIndex: Int = session.takeOpenAt()

    val uiState: StateFlow<ReviewUiState> = combine(
        session.pages, renders.pages, renders.filters, edit, ::ReviewUiState,
    ).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(2_000),
        // Seeded so the screen never looks empty on entry, which would close it.
        ReviewUiState(pages = session.pages.value),
    )

    init {
        viewModelScope.launch {
            session.pages.collect { pages -> pages.forEach { renders.showPage(it.id, it.look()) } }
        }
    }

    private fun CapturedPage.look() = PageLook(originalPath, quad, rotationDeg, filter)

    fun showFilters(page: CapturedPage) = renders.showFilters(page.id, page.look())

    fun setFilter(pageId: String, filter: ScanFilter) {
        if (edit.value.sameFilter) {
            session.updateAll { it.copy(filter = filter) }
        } else {
            session.update(pageId) { it.copy(filter = filter) }
        }
    }

    fun setSameFilter(on: Boolean, current: ScanFilter) {
        edit.update { it.copy(sameFilter = on) }
        if (on) session.updateAll { it.copy(filter = current) }
    }

    fun rotate(pageId: String) =
        session.update(pageId) { it.copy(rotationDeg = (it.rotationDeg + 90) % 360) }

    fun openCrop(pageId: String) = edit.update { it.copy(croppingPageId = pageId) }

    fun closeCrop() = edit.update { it.copy(croppingPageId = null) }

    fun applyCrop(pageId: String, quad: Quad, rotationDeg: Int) {
        session.update(pageId) { it.copy(quad = quad, rotationDeg = rotationDeg, checkCrop = false) }
        closeCrop()
    }

    fun retake(pageId: String) = session.startRetake(pageId)

    fun deletePage(pageId: String) {
        val index = session.pages.value.indexOfFirst { it.id == pageId }
        forgetDeleted()
        val page = session.remove(pageId) ?: return
        renders.forget(pageId)
        edit.update { it.copy(deleted = DeletedPage(index, page)) }
        undoTimer = viewModelScope.launch {
            delay(UNDO_MS)
            forgetDeleted()
        }
    }

    fun undoDelete() {
        val deleted = edit.value.deleted ?: return
        undoTimer?.cancel()
        edit.update { it.copy(deleted = null) }
        session.insert(deleted.index, deleted.page)
    }

    /** The photo file goes only when the page can no longer be brought back. */
    private fun forgetDeleted() {
        undoTimer?.cancel()
        edit.value.deleted?.let { fileStore.deleteSessionFile(it.page.originalPath) }
        edit.update { it.copy(deleted = null) }
    }

    fun movePage(from: Int, to: Int) = session.move(from, to)

    fun save(title: String, share: Boolean) {
        if (edit.value.savingPage > 0 || session.pages.value.isEmpty()) return
        forgetDeleted()
        edit.update { it.copy(savingPage = 1, problem = null) }
        viewModelScope.launch {
            runCatching {
                // The exact outline of the last photo may still be on its way.
                intake.awaitIdle()
                saveScan(title, session.folderId, session.pages.value) { page ->
                    edit.update { it.copy(savingPage = page) }
                }
            }.onSuccess { documentId ->
                _saved.emit(ScanSaved(documentId, share))
                discard()
            }.onFailure { error ->
                val full = fileStore.isStorageFull() || error.message?.contains("ENOSPC") == true
                edit.update {
                    it.copy(savingPage = 0, problem = if (full) SaveProblem.STORAGE_FULL else SaveProblem.FAILED)
                }
            }
        }
    }

    /** Ends the scan and removes its files. */
    fun discard() {
        session.clear()
        fileStore.clearSession()
        fileStore.clearPreviews()
    }

    private companion object {
        const val UNDO_MS = 6_000L
    }
}
