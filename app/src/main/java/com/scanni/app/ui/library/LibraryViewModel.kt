package com.scanni.app.ui.library

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scanni.app.domain.PageIntake
import com.scanni.app.domain.PendingDeletes
import com.scanni.app.domain.ScanSession
import com.scanni.app.domain.model.Document
import com.scanni.app.domain.model.Folder
import com.scanni.app.domain.model.ScanMode
import com.scanni.app.domain.model.SearchHit
import com.scanni.app.domain.repo.DocumentRepository
import com.scanni.app.domain.usecase.ExportDocumentUseCase
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val content: Content = Content(),
    val query: String = "",
    /** null while the search for [query] is still running. */
    val hits: List<SearchHit>? = null,
    val selection: Set<String> = emptySet(),
    val deletedCount: Int = 0,
    val working: Working? = null,
) {
    /** What the selected tab holds. */
    data class Content(
        val folders: List<Folder> = emptyList(),
        val folder: Folder? = null,
        val groups: List<DateGroup> = emptyList(),
        val status: Status = Status.LOADING,
    ) {
        val documents: List<Document> get() = groups.flatMap { it.documents }
    }

    enum class Status { LOADING, READY, FAILED }
    enum class Working { IMPORTING, SHARING }

    val selecting: Boolean get() = selection.isNotEmpty()
    val selectedPages: Int get() = content.documents.filter { it.id in selection }.sumOf { it.pageCount }
}

sealed interface LibraryEvent {
    data class Share(val files: List<File>) : LibraryEvent
    data object ShareFailed : LibraryEvent
    data object Imported : LibraryEvent
    data object ImportFailed : LibraryEvent
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class LibraryViewModel(
    private val repository: DocumentRepository,
    private val pendingDeletes: PendingDeletes,
    private val exportDocument: ExportDocumentUseCase,
    private val session: ScanSession,
    private val intake: PageIntake,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val folderId = MutableStateFlow<String?>(null)
    private val selection = MutableStateFlow<Set<String>>(emptySet())
    private val working = MutableStateFlow<LibraryUiState.Working?>(null)
    private val attempt = MutableStateFlow(0)

    private val _events = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<LibraryEvent> = _events

    private val content: Flow<LibraryUiState.Content> = combine(folderId, attempt) { id, _ -> id }
        .flatMapLatest { id ->
            combine(repository.observeDocuments(id), repository.observeFolders(), pendingDeletes.ids) { documents, folders, gone ->
                LibraryUiState.Content(
                    folders = folders,
                    folder = folders.firstOrNull { it.id == id },
                    groups = groupByDate(documents.filter { it.id !in gone }, LocalDate.now(), ZoneId.systemDefault()),
                    status = LibraryUiState.Status.READY,
                )
            }.catch { emit(LibraryUiState.Content(status = LibraryUiState.Status.FAILED)) }
        }
        .flowOn(Dispatchers.Default)

    private val hits: Flow<List<SearchHit>?> = query.debounce { if (it.isBlank()) 0 else 200 }
        .flatMapLatest { q ->
            if (q.isBlank()) {
                flowOf(null)
            } else {
                combine(repository.search(q), pendingDeletes.ids) { found, gone ->
                    found.filter { it.document.id !in gone }
                }
            }
        }

    val uiState: StateFlow<LibraryUiState> = combine(
        content, combine(query, hits, ::Pair), selection, pendingDeletes.ids, working,
    ) { content, (query, hits), selection, gone, working ->
        LibraryUiState(
            content = content,
            query = query,
            // Results of an older query stay until the new ones arrive.
            hits = hits,
            selection = selection,
            deletedCount = gone.size,
            working = working,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun setQuery(value: String) {
        query.value = value
    }

    fun retry() = attempt.update { it + 1 }

    fun selectFolder(id: String?) {
        folderId.value = id
        selection.value = emptySet()
    }

    /** A new scan is filed under the open folder. */
    fun startScan() {
        session.folderId = folderId.value
    }

    fun toggle(documentId: String) = selection.update {
        if (documentId in it) it - documentId else it + documentId
    }

    fun selectAll() {
        selection.value = uiState.value.content.documents.mapTo(HashSet()) { it.id }
    }

    fun clearSelection() {
        selection.value = emptySet()
    }

    fun deleteSelected() {
        pendingDeletes.delete(selection.value)
        clearSelection()
    }

    fun undoDelete() = pendingDeletes.undo()

    fun moveSelected(target: String?) {
        val ids = selection.value.toList()
        clearSelection()
        viewModelScope.launch { repository.moveDocuments(ids, target) }
    }

    fun moveSelectedToNew(name: String) {
        val ids = selection.value.toList()
        clearSelection()
        viewModelScope.launch { repository.moveDocuments(ids, repository.createFolder(name)) }
    }

    fun shareSelected() {
        val ids = uiState.value.content.documents.map { it.id }.filter { it in selection.value }
        if (ids.isEmpty() || working.value != null) return
        working.value = LibraryUiState.Working.SHARING
        viewModelScope.launch {
            runCatching { ids.map { exportDocument.exportPdf(it) } }
                .onSuccess {
                    clearSelection()
                    _events.emit(LibraryEvent.Share(it))
                }
                .onFailure { _events.emit(LibraryEvent.ShareFailed) }
            working.value = null
        }
    }

    fun importPhotos(context: Context, uris: List<Uri>) {
        if (uris.isEmpty() || working.value != null) return
        working.value = LibraryUiState.Working.IMPORTING
        startScan()
        viewModelScope.launch {
            val opened = intake.importPhotos(context, uris, ScanMode.DOCUMENT)
            working.value = null
            _events.emit(if (opened > 0) LibraryEvent.Imported else LibraryEvent.ImportFailed)
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch { selectFolder(repository.createFolder(name)) }
    }

    fun renameFolder(id: String, name: String) {
        viewModelScope.launch { repository.renameFolder(id, name) }
    }

    fun deleteFolder(id: String) {
        viewModelScope.launch {
            repository.deleteFolder(id)
            if (folderId.value == id) selectFolder(null)
        }
    }
}
