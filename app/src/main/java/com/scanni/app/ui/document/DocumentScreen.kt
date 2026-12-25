package com.scanni.app.ui.document

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.sharp.ArrowBack
import androidx.compose.material.icons.automirrored.sharp.Notes
import androidx.compose.material.icons.sharp.Close
import androidx.compose.material.icons.sharp.ContentCopy
import androidx.compose.material.icons.sharp.Edit
import androidx.compose.material.icons.sharp.Image
import androidx.compose.material.icons.sharp.IosShare
import androidx.compose.material.icons.sharp.KeyboardArrowUp
import androidx.compose.material.icons.sharp.MoreVert
import androidx.compose.material.icons.sharp.PictureAsPdf
import androidx.compose.material.icons.sharp.SaveAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scanni.app.R
import com.scanni.app.di.AppGraph
import com.scanni.app.domain.model.OcrScript
import com.scanni.app.domain.model.Page
import com.scanni.app.export.ShareActions
import com.scanni.app.ui.common.BottomBar
import com.scanni.app.ui.common.EventEffect
import com.scanni.app.ui.common.IconAction
import com.scanni.app.ui.common.MainButton
import com.scanni.app.ui.common.MoveSheet
import com.scanni.app.ui.common.NameDialog
import com.scanni.app.ui.common.PageImage
import com.scanni.app.ui.common.ProgressLine
import com.scanni.app.ui.common.QuietButton
import com.scanni.app.ui.common.Sheet
import com.scanni.app.ui.common.SheetRow
import com.scanni.app.ui.common.TextAction
import com.scanni.app.ui.common.UndoBar
import com.scanni.app.ui.common.ZoomableImage
import com.scanni.app.ui.common.documentDetail
import com.scanni.app.ui.common.graphViewModel
import com.scanni.app.ui.document.DocumentUiState.Export
import com.scanni.app.ui.theme.CameraTheme
import com.scanni.app.ui.theme.LocalDarkTheme
import com.scanni.app.ui.theme.Motion
import com.scanni.app.ui.theme.ScanniColors
import com.scanni.app.ui.theme.SystemBarIcons
import kotlinx.coroutines.delay

private enum class Panel { SHARE, MOVE, RENAME, READ_AGAIN }

/** @param shareNow opens the share sheet as soon as the PDF is ready */
@Composable
fun DocumentScreen(
    graph: AppGraph,
    documentId: String,
    shareNow: Boolean,
    onBack: () -> Unit,
    onEditPage: (String) -> Unit,
) {
    val context = LocalContext.current
    val viewModel = graphViewModel(key = documentId) {
        // Not again when the process is recreated: the user has moved on by then.
        DocumentViewModel(
            documentId, shareNow, graph.documentRepository, graph.pendingDeletes,
            graph.exportDocumentUseCase, graph.ocrScheduler,
        )
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val document = state.document
    val list = rememberLazyListState()
    val inView by remember { derivedStateOf { list.pageInView() } }

    var panel by rememberSaveable { mutableStateOf<Panel?>(null) }
    var showText by rememberSaveable { mutableStateOf(false) }
    var zoomed by rememberSaveable { mutableStateOf<String?>(null) }
    var savedPdf by remember { mutableStateOf<Uri?>(null) }

    val copied = stringResource(R.string.document_text_copied)
    val failed = stringResource(R.string.document_export_failed)
    val appName = stringResource(R.string.app_name)
    EventEffect(viewModel.events) { event ->
        when (event) {
            is DocumentEvent.SharePdf -> ShareActions.sharePdfs(context, listOf(event.file))
            is DocumentEvent.ShareImages -> ShareActions.shareImages(context, event.files)
            is DocumentEvent.PdfSaved -> savedPdf = event.uri
            is DocumentEvent.CopyText -> {
                ShareActions.copyToClipboard(context, appName, event.text)
                // Android 13 and later say so themselves.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                }
            }
            DocumentEvent.ExportFailed -> Toast.makeText(context, failed, Toast.LENGTH_LONG).show()
        }
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) viewModel.savePdfTo(uri) { file, target -> ShareActions.copyToUri(context, file, target) }
    }
    LaunchedEffect(savedPdf) {
        if (savedPdf != null) {
            delay(6_000)
            savedPdf = null
        }
    }
    LaunchedEffect(state.loaded, document == null) { if (state.loaded && document == null) onBack() }
    BackHandler(showText) { showText = false }

    val zoomedPage = state.pages.firstOrNull { it.id == zoomed }
    if (zoomedPage != null) {
        PageViewer(zoomedPage) { zoomed = null }
        return
    }

    SystemBarIcons(dark = !LocalDarkTheme.current)
    val page = state.pages.getOrNull(inView)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.AutoMirrored.Sharp.ArrowBack, stringResource(R.string.cd_back), onBack)
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                if (document != null) {
                    Text(document.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val folder = state.folders.firstOrNull { it.id == document.folderId }
                    val place = folder?.let { " " + stringResource(R.string.document_in_folder, it.name) }.orEmpty()
                    Text(
                        documentDetail(document) + place, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconAction(Icons.Sharp.MoreVert, stringResource(R.string.cd_more_options), { menu = true })
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(stringResource(R.string.action_rename)) }, { menu = false; panel = Panel.RENAME })
                    DropdownMenuItem({ Text(stringResource(R.string.library_move)) }, { menu = false; panel = Panel.MOVE })
                    DropdownMenuItem({ Text(stringResource(R.string.document_text_rerun)) }, { menu = false; panel = Panel.READ_AGAIN })
                    DropdownMenuItem(
                        { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                        { menu = false; viewModel.delete(); onBack() },
                    )
                }
            }
        }
        TextPanelLayout(
            Modifier.weight(1f), open = showText, onClose = { showText = false },
            panel = {
                PageText(page, inView, state.pages.size, viewModel::copyAllText) { viewModel.readAgain(null) }
            },
        ) {
            Pages(state.pages, list, inView) { zoomed = it }
            savedPdf?.let { uri ->
                UndoBar(
                    stringResource(R.string.document_pdf_saved), stringResource(R.string.action_open),
                    {
                        savedPdf = null
                        val open = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        runCatching { context.startActivity(open) }
                    },
                    Modifier.align(Alignment.BottomCenter),
                )
            }
        }
        BottomBar {
            QuietButton(
                stringResource(R.string.document_text_button), { showText = !showText }, Modifier.weight(0.8f),
                icon = Icons.AutoMirrored.Sharp.Notes, selected = showText, enabled = page != null,
            )
            QuietButton(
                stringResource(R.string.document_edit), { page?.let { onEditPage(it.id) } }, Modifier.weight(0.8f),
                icon = Icons.Sharp.Edit, enabled = page != null,
            )
            ShareButton(
                Modifier.weight(1.6f), working = state.export == Export.WORKING, enabled = page != null,
                onShare = viewModel::sharePdf, onMore = { panel = Panel.SHARE },
            )
        }
    }

    if (state.export == Export.WAITING) {
        WaitingSheet(state.readingPage, state.pages.size, viewModel::shareWithoutText, viewModel::cancelExport)
    }
    when (panel) {
        Panel.SHARE -> Sheet(stringResource(R.string.document_export), { panel = null }) {
            SheetRow(
                Icons.Sharp.PictureAsPdf, stringResource(R.string.review_share_pdf), { panel = null; viewModel.sharePdf() },
                detail = stringResource(R.string.document_text_searchable),
            )
            SheetRow(
                Icons.Sharp.SaveAlt, stringResource(R.string.document_export_save_pdf),
                { panel = null; savePdf.launch("${document?.title ?: appName}.pdf") },
                detail = stringResource(R.string.document_export_save_pdf_desc),
            )
            SheetRow(Icons.Sharp.Image, stringResource(R.string.document_export_images), { panel = null; viewModel.shareImages() })
            SheetRow(Icons.Sharp.ContentCopy, stringResource(R.string.document_export_text), { panel = null; viewModel.copyAllText() })
        }
        Panel.MOVE -> MoveSheet(
            state.folders,
            onMove = { panel = null; viewModel.moveTo(it) },
            onMoveToNew = { panel = null; viewModel.moveToNew(it) },
            onDismiss = { panel = null },
        )
        Panel.RENAME -> if (document != null) {
            NameDialog(
                stringResource(R.string.document_rename_title), stringResource(R.string.review_document_name_hint),
                stringResource(R.string.action_rename), initial = document.title,
                onConfirm = { panel = null; viewModel.rename(it) }, onDismiss = { panel = null },
            )
        }
        Panel.READ_AGAIN -> Sheet(stringResource(R.string.document_text_rerun), { panel = null }) {
            val icon = Icons.AutoMirrored.Sharp.Notes
            SheetRow(icon, stringResource(R.string.settings_ocr_latin), { panel = null; viewModel.readAgain(OcrScript.LATIN) }, stringResource(R.string.settings_ocr_latin_desc))
            SheetRow(icon, stringResource(R.string.settings_ocr_arabic), { panel = null; viewModel.readAgain(OcrScript.ARABIC) }, stringResource(R.string.settings_ocr_arabic_desc))
        }
        null -> Unit
    }
}

/** The page covering most of the screen, or the last one when scrolled to the end. */
private fun LazyListState.pageInView(): Int {
    val info = layoutInfo
    if (info.visibleItemsInfo.isEmpty()) return firstVisibleItemIndex
    if (!canScrollForward && canScrollBackward) return info.visibleItemsInfo.last().index
    return info.visibleItemsInfo.maxBy { item ->
        minOf(item.offset + item.size, info.viewportEndOffset) - maxOf(item.offset, info.viewportStartOffset)
    }.index
}

@Composable
private fun Pages(pages: List<Page>, list: LazyListState, inView: Int, onOpen: (String) -> Unit) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(), list,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
                val label = stringResource(R.string.document_page_of, index + 1, pages.size)
                PageImage(
                    page.processedPath,
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio((page.widthPx.toFloat() / page.heightPx.coerceAtLeast(1)).coerceIn(0.1f, 10f))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        .clickable { onOpen(page.id) },
                    revision = page.look, contentDescription = label,
                )
            }
        }
        var counting by remember { mutableStateOf(true) }
        LaunchedEffect(list.isScrollInProgress) {
            if (list.isScrollInProgress) {
                counting = true
            } else {
                delay(1_500)
                counting = false
            }
        }
        AnimatedVisibility(
            counting && pages.size > 1, Modifier.align(Alignment.BottomEnd).padding(12.dp),
            enter = fadeIn(Motion.quick()), exit = fadeOut(Motion.exit()),
        ) {
            Text(
                stringResource(R.string.document_page_of, inView + 1, pages.size),
                Modifier.background(MaterialTheme.colorScheme.inverseSurface).padding(horizontal = 10.dp, vertical = 6.dp),
                color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

/** Changes whenever the picture file was written again. */
private val Page.look: Int get() = listOf(quad, rotationDeg, filter).hashCode()

/** One page, as large as you like. */
@Composable
private fun PageViewer(page: Page, onClose: () -> Unit) = CameraTheme {
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(ScanniColors.cameraInk).systemBarsPadding()) {
        ZoomableImage(page.processedPath, Modifier.fillMaxSize(), page.look)
        IconAction(
            Icons.Sharp.Close, stringResource(R.string.cd_close), onClose, Modifier.padding(4.dp),
            tint = Color.White, background = ScanniColors.cameraInk,
        )
    }
}

/** Share PDF, with the other ways to send or save behind the arrow. */
@Composable
private fun ShareButton(modifier: Modifier, working: Boolean, enabled: Boolean, onShare: () -> Unit, onMore: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val more = stringResource(R.string.document_more_share)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        MainButton(
            stringResource(if (working) R.string.processing else R.string.review_share_pdf), onShare, Modifier.weight(1f),
            icon = if (working) null else rememberVectorPainter(Icons.Sharp.IosShare), enabled = enabled && !working, plain = true,
        )
        Box(
            Modifier
                .size(44.dp, 56.dp)
                .background(if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.12f), MaterialTheme.shapes.small)
                .clickable(enabled = enabled && !working, role = Role.Button, onClick = onMore)
                .semantics { contentDescription = more },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Sharp.KeyboardArrowUp, null, tint = if (enabled) colors.onPrimary else colors.onSurface.copy(alpha = 0.45f)) }
    }
}

@Composable
private fun WaitingSheet(page: Int, count: Int, onWithoutText: () -> Unit, onCancel: () -> Unit) {
    Sheet(stringResource(R.string.document_text_pending, page.coerceAtLeast(1), count), onCancel) {
        Text(
            stringResource(R.string.export_waiting_body), Modifier.padding(horizontal = 20.dp),
            style = MaterialTheme.typography.bodyLarge,
        )
        ProgressLine((page - 0.5f).coerceAtLeast(0f) / count.coerceAtLeast(1), Modifier.padding(20.dp).fillMaxWidth())
        TextAction(stringResource(R.string.export_without_text), onWithoutText, Modifier.padding(horizontal = 4.dp))
    }
}
