package com.scanni.app.ui.document

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scanni.app.domain.PendingDeletes
import com.scanni.app.domain.model.Document
import com.scanni.app.domain.model.Folder
import com.scanni.app.domain.model.OcrScript
import com.scanni.app.domain.model.OcrStatus
import com.scanni.app.domain.model.Page
import com.scanni.app.domain.ocr.OcrScheduler
import com.scanni.app.domain.repo.DocumentRepository
import com.scanni.app.domain.usecase.ExportDocumentUseCase
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Waiting or being read right now. */
val Page.isUnread: Boolean get() = ocrStatus == OcrStatus.PENDING || ocrStatus == OcrStatus.RUNNING

data class DocumentUiState(
    val document: Document? = null,
    val pages: List<Page> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val export: Export = Export.IDLE,
    val loaded: Boolean = false,
) {
    /** WAITING: the PDF will be made as soon as the text has been read. */
    enum class Export { IDLE, WAITING, WORKING }

    /** 1-based page being read, or 0 when reading is finished. */
    val readingPage: Int get() = pages.indexOfFirst { it.isUnread } + 1
}

sealed interface DocumentEvent {
    data class SharePdf(val file: File) : DocumentEvent
    data class ShareImages(val files: List<File>) : DocumentEvent
    data class CopyText(val text: String) : DocumentEvent
    data class PdfSaved(val uri: Uri) : DocumentEvent
    data object ExportFailed : DocumentEvent
}

class DocumentViewModel(
    private val documentId: String,
    shareNow: Boolean,
    private val repository: DocumentRepository,
    private val pendingDeletes: PendingDeletes,
    private val exportDocument: ExportDocumentUseCase,
    private val ocrScheduler: OcrScheduler,
) : ViewModel() {

    private val export = MutableStateFlow(DocumentUiState.Export.IDLE)
    private var exportJob: Job? = null

    private val _events = MutableSharedFlow<DocumentEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<DocumentEvent> = _events

    val uiState: StateFlow<DocumentUiState> = combine(
        repository.observeDocument(documentId),
        repository.observePages(documentId),
        repository.observeFolders(),
        export,
    ) { document, pages, folders, export ->
        DocumentUiState(document, pages, folders, export, loaded = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DocumentUiState())

    init {
        if (shareNow) sharePdf()
    }

    /** Waits for the text so the PDF is searchable; [shareWithoutText] skips that. */
    fun sharePdf() = startExport(waitForText = true) {
        _events.emit(DocumentEvent.SharePdf(exportDocument.exportPdf(documentId)))
    }

    fun shareWithoutText() {
        cancelExport()
        startExport(waitForText = false) {
            _events.emit(DocumentEvent.SharePdf(exportDocument.exportPdf(documentId)))
        }
    }

    fun savePdfTo(uri: Uri, copy: suspend (File, Uri) -> Unit) = startExport(waitForText = true) {
        copy(exportDocument.exportPdf(documentId), uri)
        _events.emit(DocumentEvent.PdfSaved(uri))
    }

    fun shareImages() = startExport(waitForText = false) {
        _events.emit(DocumentEvent.ShareImages(exportDocument.imageFiles(documentId).also { check(it.isNotEmpty()) }))
    }

    fun cancelExport() {
        exportJob?.cancel()
        export.value = DocumentUiState.Export.IDLE
    }

    private fun startExport(waitForText: Boolean, work: suspend () -> Unit) {
        if (export.value != DocumentUiState.Export.IDLE) return
        export.value = DocumentUiState.Export.WORKING
        exportJob = viewModelScope.launch {
            try {
                if (waitForText && repository.getPages(documentId).any { it.isUnread }) {
                    export.value = DocumentUiState.Export.WAITING
                    repository.observePages(documentId).first { pages -> pages.none { it.isUnread } }
                    export.value = DocumentUiState.Export.WORKING
                }
                work()
                export.value = DocumentUiState.Export.IDLE
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _events.emit(DocumentEvent.ExportFailed)
                export.value = DocumentUiState.Export.IDLE
            }
        }
    }

    fun copyAllText() {
        viewModelScope.launch { _events.emit(DocumentEvent.CopyText(exportDocument.allText(documentId))) }
    }

    fun rename(title: String) {
        viewModelScope.launch { repository.renameDocument(documentId, title) }
    }

    fun moveTo(folderId: String?) {
        viewModelScope.launch { repository.moveDocuments(listOf(documentId), folderId) }
    }

    fun moveToNew(name: String) {
        viewModelScope.launch { repository.moveDocuments(listOf(documentId), repository.createFolder(name)) }
    }

    /** Undo waits in the library, where the user lands next. */
    fun delete() = pendingDeletes.delete(setOf(documentId))

    fun readAgain(script: OcrScript?) {
        viewModelScope.launch {
            repository.resetOcr(documentId)
            ocrScheduler.scheduleDocument(documentId, script)
        }
    }
}
