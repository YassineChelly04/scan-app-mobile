package com.scanni.app.ui.library

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.sharp.DriveFileMove
import androidx.compose.material.icons.sharp.AddPhotoAlternate
import androidx.compose.material.icons.sharp.Delete
import androidx.compose.material.icons.sharp.IosShare
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scanni.app.R
import com.scanni.app.di.AppGraph
import com.scanni.app.domain.model.Folder
import com.scanni.app.export.ShareActions
import com.scanni.app.ui.common.BottomBar
import com.scanni.app.ui.common.EventEffect
import com.scanni.app.ui.common.FolderNameDialog
import com.scanni.app.ui.common.KeepOrLoseDialog
import com.scanni.app.ui.common.MainButton
import com.scanni.app.ui.common.MoveSheet
import com.scanni.app.ui.common.QuietButton
import com.scanni.app.ui.common.ToolAction
import com.scanni.app.ui.common.UndoBar
import com.scanni.app.ui.common.graphViewModel
import com.scanni.app.ui.library.LibraryUiState.Working

@Composable
fun LibraryScreen(
    graph: AppGraph,
    onScan: () -> Unit,
    onReview: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val viewModel = graphViewModel {
        LibraryViewModel(
            graph.documentRepository, graph.pendingDeletes, graph.exportDocumentUseCase,
            graph.scanSession, graph.pageIntake,
        )
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    var newFolder by rememberSaveable { mutableStateOf(false) }
    var moving by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Folder?>(null) }
    var deleting by remember { mutableStateOf<Folder?>(null) }

    fun closeSearch() {
        searching = false
        viewModel.setQuery("")
        focus.clearFocus()
    }
    BackHandler(state.content.folder != null) { viewModel.selectFolder(null) }
    BackHandler(searching) { closeSearch() }
    BackHandler(state.selecting) { viewModel.clearSelection() }

    val importFailed = stringResource(R.string.scanner_import_failed)
    val shareFailed = stringResource(R.string.document_export_failed)
    EventEffect(viewModel.events) { event ->
        when (event) {
            is LibraryEvent.Share -> ShareActions.sharePdfs(context, event.files)
            LibraryEvent.ShareFailed -> Toast.makeText(context, shareFailed, Toast.LENGTH_LONG).show()
            LibraryEvent.Imported -> onReview()
            LibraryEvent.ImportFailed -> Toast.makeText(context, importFailed, Toast.LENGTH_LONG).show()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) {
        viewModel.importPhotos(context, it)
    }

    val collapse = remember { HeaderCollapse() }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        LibraryHeader(
            state = state,
            searching = searching,
            collapse = collapse,
            onSearching = { searching = true },
            onCloseSearch = ::closeSearch,
            onQuery = viewModel::setQuery,
            onSettings = onOpenSettings,
            onFolder = viewModel::selectFolder,
            onNewFolder = { newFolder = true },
            onRename = { renaming = it },
            onDelete = { deleting = it },
            onClearSelection = viewModel::clearSelection,
            onSelectAll = viewModel::selectAll,
        )
        Box(Modifier.weight(1f).fillMaxWidth().then(if (searching) Modifier.imePadding() else Modifier.nestedScroll(collapse))) {
            if (searching && state.query.isNotBlank()) {
                SearchResults(state.hits, state.query, state.content.folders, onOpenDocument)
            } else {
                LibraryContent(
                    content = state.content,
                    selection = state.selection,
                    onOpen = { if (state.selecting) viewModel.toggle(it) else onOpenDocument(it) },
                    onHold = viewModel::toggle,
                    onRetry = viewModel::retry,
                )
            }
            if (state.deletedCount > 0) {
                UndoBar(
                    pluralStringResource(R.plurals.undo_documents_deleted, state.deletedCount, state.deletedCount),
                    stringResource(R.string.action_undo), viewModel::undoDelete, Modifier.align(Alignment.BottomCenter),
                )
            }
        }
        when {
            state.selecting -> BottomBar {
                val free = state.working == null
                ToolAction(Icons.Sharp.IosShare, stringResource(R.string.library_share_pdfs), viewModel::shareSelected, free, working = !free)
                ToolAction(Icons.AutoMirrored.Sharp.DriveFileMove, stringResource(R.string.library_move), { moving = true }, free)
                ToolAction(
                    Icons.Sharp.Delete, stringResource(R.string.action_delete), viewModel::deleteSelected, free,
                    tint = MaterialTheme.colorScheme.error,
                )
            }
            !searching -> BottomBar {
                val importing = state.working == Working.IMPORTING
                val importLabel = stringResource(R.string.library_import)
                QuietButton(
                    "", {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    Modifier.width(56.dp).semantics { contentDescription = importLabel },
                    icon = Icons.Sharp.AddPhotoAlternate, enabled = !importing,
                )
                MainButton(
                    stringResource(if (importing) R.string.import_working else R.string.library_scan),
                    { viewModel.startScan(); onScan() },
                    Modifier.weight(1f), icon = painterResource(R.drawable.ic_mark_24), enabled = !importing,
                )
            }
        }
    }

    if (newFolder) {
        FolderNameDialog(state.content.folders, { newFolder = false; viewModel.createFolder(it) }, { newFolder = false })
    }
    renaming?.let { folder ->
        FolderNameDialog(
            state.content.folders, { renaming = null; viewModel.renameFolder(folder.id, it) }, { renaming = null }, renaming = folder,
        )
    }
    deleting?.let { folder ->
        KeepOrLoseDialog(
            stringResource(R.string.folder_delete_title, folder.name),
            stringResource(R.string.folder_delete_body),
            keepLabel = stringResource(R.string.folder_keep),
            loseLabel = stringResource(R.string.action_delete),
            onKeep = { deleting = null },
            onLose = { deleting = null; viewModel.deleteFolder(folder.id) },
        )
    }
    if (moving) {
        MoveSheet(
            state.content.folders,
            onMove = { moving = false; viewModel.moveSelected(it) },
            onMoveToNew = { moving = false; viewModel.moveSelectedToNew(it) },
            onDismiss = { moving = false },
        )
    }
}
