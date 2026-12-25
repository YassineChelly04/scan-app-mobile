package com.scanni.app.ui.editpage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scanni.app.core.geometry.Quad
import com.scanni.app.data.files.PageFileStore
import com.scanni.app.domain.model.Page
import com.scanni.app.domain.model.ScanFilter
import com.scanni.app.domain.processing.PageProcessor
import com.scanni.app.domain.repo.DocumentRepository
import com.scanni.app.domain.usecase.UpdatePageUseCase
import com.scanni.app.ui.common.PageLook
import com.scanni.app.ui.common.PagePreview
import com.scanni.app.ui.common.PageRenders
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EditPageUiState(
    val edit: Edit = Edit(),
    val preview: PagePreview? = null,
    val filters: Map<ScanFilter, String> = emptyMap(),
) {
    data class Edit(
        val page: Page? = null,
        val look: PageLook? = null,
        val cropping: Boolean = false,
        val saving: Boolean = false,
        val failed: Boolean = false,
    ) {
        val changed: Boolean get() = page != null && look != page.look()
    }
}

private fun Page.look() = PageLook(originalPath, quad, rotationDeg, filter)

class EditPageViewModel(
    private val pageId: String,
    private val repository: DocumentRepository,
    private val fileStore: PageFileStore,
    processor: PageProcessor,
    private val updatePage: UpdatePageUseCase,
) : ViewModel() {

    private val renders = PageRenders(processor, fileStore, viewModelScope)
    private val edit = MutableStateFlow(EditPageUiState.Edit())

    /** Emits once: the edit is saved, or the page no longer exists. */
    private val _done = MutableSharedFlow<Unit>(replay = 1)
    val done: SharedFlow<Unit> = _done

    val uiState: StateFlow<EditPageUiState> = combine(edit, renders.pages, renders.filters) { edit, pages, filters ->
        EditPageUiState(edit, pages[pageId], filters[pageId].orEmpty())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000), EditPageUiState())

    init {
        viewModelScope.launch {
            val page = repository.getPage(pageId)
            if (page == null) {
                _done.emit(Unit)
            } else {
                edit.update { it.copy(page = page) }
                show(page.look())
            }
        }
    }

    private fun show(look: PageLook) {
        edit.update { it.copy(look = look, cropping = false, failed = false) }
        renders.showPage(pageId, look)
        renders.showFilters(pageId, look)
    }

    private inline fun change(edited: (PageLook) -> PageLook) {
        edit.value.look?.let { show(edited(it)) }
    }

    fun setFilter(filter: ScanFilter) = change { it.copy(filter = filter) }

    fun rotate() = change { it.copy(rotationDeg = (it.rotationDeg + 90) % 360) }

    fun applyCrop(quad: Quad, rotationDeg: Int) = change { it.copy(quad = quad, rotationDeg = rotationDeg) }

    fun reset() = change { edit.value.page?.look() ?: it }

    fun setCropping(on: Boolean) = edit.update { it.copy(cropping = on) }

    fun save() {
        val look = edit.value.look ?: return
        if (edit.value.saving) return
        edit.update { it.copy(saving = true, failed = false) }
        viewModelScope.launch {
            runCatching { updatePage(pageId, look.quad, look.rotationDeg, look.filter) }
                .onSuccess {
                    fileStore.clearPreviews()
                    _done.emit(Unit)
                }
                .onFailure { edit.update { it.copy(saving = false, failed = true) } }
        }
    }
}
