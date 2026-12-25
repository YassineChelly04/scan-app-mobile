package com.scanni.app.ui.review

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.sharp.ArrowBack
import androidx.compose.material.icons.sharp.Check
import androidx.compose.material.icons.sharp.Crop
import androidx.compose.material.icons.sharp.Delete
import androidx.compose.material.icons.sharp.Edit
import androidx.compose.material.icons.sharp.IosShare
import androidx.compose.material.icons.sharp.MoreVert
import androidx.compose.material.icons.sharp.PhotoCamera
import androidx.compose.material.icons.sharp.Rotate90DegreesCw
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scanni.app.R
import com.scanni.app.di.AppGraph
import com.scanni.app.ui.common.BottomBar
import com.scanni.app.ui.common.CropEditor
import com.scanni.app.ui.common.EventEffect
import com.scanni.app.ui.common.FilterStrip
import com.scanni.app.ui.common.IconAction
import com.scanni.app.ui.common.KeepOrLoseDialog
import com.scanni.app.ui.common.MainButton
import com.scanni.app.ui.common.PageImage
import com.scanni.app.ui.common.PagePreview
import com.scanni.app.ui.common.ProgressLine
import com.scanni.app.ui.common.QuietButton
import com.scanni.app.ui.common.TextAction
import com.scanni.app.ui.common.ToolAction
import com.scanni.app.ui.common.UndoBar
import com.scanni.app.ui.common.appLocale
import com.scanni.app.ui.common.graphViewModel
import com.scanni.app.ui.theme.LocalDarkTheme
import com.scanni.app.ui.theme.Motion
import com.scanni.app.ui.theme.SystemBarIcons
import kotlinx.coroutines.launch

@Composable
fun ReviewScreen(
    graph: AppGraph,
    onCamera: () -> Unit,
    onDiscarded: () -> Unit,
    onSaved: (documentId: String, share: Boolean) -> Unit,
) {
    val viewModel = graphViewModel {
        ReviewViewModel(graph.scanSession, graph.fileStore, graph.pageIntake, graph.pageProcessor, graph.saveScanUseCase)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var left by remember { mutableStateOf(false) }
    EventEffect(viewModel.saved) {
        left = true
        onSaved(it.documentId, it.share)
    }
    BackHandler { if (!state.saving) onCamera() }
    // Nothing left to review, and no Undo waiting: back to the camera.
    LaunchedEffect(state.pages.isEmpty(), state.saving, left) {
        if (state.pages.isEmpty() && !state.saving && !left) onCamera()
    }

    val pager = rememberPagerState(viewModel.startIndex) { state.pages.size }
    val cropping = state.pages.firstOrNull { it.id == state.edit.croppingPageId }
    if (cropping != null) {
        CropEditor(
            imagePath = cropping.originalPath,
            initialQuad = cropping.quad,
            initialRotationDeg = cropping.rotationDeg,
            detectedQuad = cropping.detectedQuad,
            detect = { graph.documentDetector.detectFile(cropping.originalPath)?.quad },
            onApply = { quad, turn -> viewModel.applyCrop(cropping.id, quad, turn) },
            onCancel = viewModel::closeCrop,
        )
    } else {
        val prefix = stringResource(R.string.review_default_name_prefix)
        val locale = appLocale()
        val suggested = rememberSaveable { graph.documentNamer.defaultName(prefix, locale) }
        ReviewContent(state, viewModel, pager, suggested, onCamera, onDiscarded)
    }
}

@Composable
private fun ReviewContent(
    state: ReviewUiState,
    viewModel: ReviewViewModel,
    pager: PagerState,
    suggested: String,
    onCamera: () -> Unit,
    onDiscarded: () -> Unit,
) {
    SystemBarIcons(dark = !LocalDarkTheme.current)
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val short = LocalConfiguration.current.screenHeightDp < 700
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(suggested)) }
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    val page = state.pages.getOrNull(pager.currentPage.coerceAtMost(state.pages.lastIndex))
    val title = name.text.trim().ifEmpty { suggested }

    LaunchedEffect(page?.id, page?.quad, page?.rotationDeg) { page?.let(viewModel::showFilters) }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.AutoMirrored.Sharp.ArrowBack, stringResource(R.string.cd_back), onCamera, enabled = !state.saving)
            NameField(name, { name = it }, suggested, Modifier.weight(1f))
            var menu by remember { mutableStateOf(false) }
            Box {
                IconAction(Icons.Sharp.MoreVert, stringResource(R.string.cd_more_options), { menu = true }, enabled = !state.saving)
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.review_discard_menu), color = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; askDiscard = true },
                    )
                }
            }
        }

        HorizontalPager(
            pager,
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = if (state.pages.size > 1) 58.dp else 32.dp, vertical = 12.dp),
            pageSpacing = 16.dp,
            key = { state.pages.getOrNull(it)?.id ?: it },
        ) { index ->
            state.pages.getOrNull(index)?.let { PagePicture(it.originalPath, state.previews[it.id]) }
        }

        if (page != null) {
            if (page.checkCrop) {
                TextAction(
                    stringResource(R.string.review_check_crop), { viewModel.openCrop(page.id) },
                    Modifier.fillMaxWidth(), icon = Icons.Sharp.Crop, color = MaterialTheme.colorScheme.tertiary,
                )
            }
            PageStrip(
                pages = state.pages,
                previews = state.previews,
                selected = pager.currentPage,
                enabled = !state.saving,
                onSelect = { scope.launch { pager.animateScrollToPage(it) } },
                onMove = { from, to ->
                    viewModel.movePage(from, to)
                    scope.launch { pager.scrollToPage(to) }
                },
                onAdd = onCamera,
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                val free = !state.saving
                ToolAction(Icons.Sharp.Crop, stringResource(R.string.review_action_crop), { focus.clearFocus(); viewModel.openCrop(page.id) }, free)
                ToolAction(Icons.Sharp.Rotate90DegreesCw, stringResource(R.string.review_action_rotate), { viewModel.rotate(page.id) }, free)
                ToolAction(Icons.Sharp.PhotoCamera, stringResource(R.string.review_action_retake), {
                    viewModel.retake(page.id)
                    onCamera()
                }, free)
                ToolAction(Icons.Sharp.Delete, stringResource(R.string.action_delete), { viewModel.deletePage(page.id) }, free)
            }
            if (state.edit.problem != null) {
                SaveProblemNotice(state.edit.problem) { viewModel.save(title, share = false) }
            } else {
                FilterStrip(
                    page.filter, state.filters[page.id].orEmpty(),
                    { if (!state.saving) viewModel.setFilter(page.id, it) },
                    Modifier.fillMaxWidth(), namesOnly = short,
                )
                if (state.pages.size > 1) {
                    SameFilterRow(state.pages.size, state.edit.sameFilter) { viewModel.setSameFilter(it, page.filter) }
                } else {
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
        state.edit.deleted?.let {
            UndoBar(
                stringResource(R.string.undo_page_deleted, it.index + 1),
                stringResource(R.string.action_undo), viewModel::undoDelete,
            )
        }
        BottomBar(Modifier.imePadding()) {
            if (state.saving) {
                MainButton(
                    stringResource(R.string.review_saving_page, state.edit.savingPage, state.pages.size), {},
                    Modifier.weight(1f), progress = state.edit.savingPage / (state.pages.size + 1f),
                )
            } else {
                QuietButton(
                    stringResource(R.string.action_save), { focus.clearFocus(); viewModel.save(title, share = false) },
                    Modifier.width(112.dp), enabled = page != null,
                )
                MainButton(
                    stringResource(R.string.review_share_pdf), { focus.clearFocus(); viewModel.save(title, share = true) },
                    Modifier.weight(1f), icon = rememberVectorPainter(Icons.Sharp.IosShare), enabled = page != null,
                )
            }
        }
    }

    if (askDiscard) {
        KeepOrLoseDialog(
            pluralStringResource(R.plurals.scan_leave_title, state.pages.size, state.pages.size),
            stringResource(R.string.scan_leave_body),
            stringResource(R.string.scan_leave_keep),
            stringResource(R.string.scan_leave_discard),
            onKeep = { askDiscard = false },
            onLose = {
                askDiscard = false
                onDiscarded()
                viewModel.discard()
            },
        )
    }
}

/** The page at its own shape: finished picture, or the photo while that is being made. */
@Composable
fun PagePicture(originalPath: String, preview: PagePreview?) {
    var ratio by remember { mutableStateOf(0.707f) }
    val description = stringResource(R.string.review_processing).takeIf { preview?.processing != false }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .aspectFit(ratio)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            PageImage(preview?.path ?: originalPath, Modifier.fillMaxSize(), contentDescription = description, onRatio = { ratio = it })
            if (preview == null || preview.processing) {
                ProgressLine(null, Modifier.align(Alignment.BottomCenter).fillMaxWidth())
            }
        }
    }
}

/** Largest size with this [ratio] that fits, whichever side is the limit. */
private fun Modifier.aspectFit(ratio: Float) = layout { measurable, limits ->
    val width = minOf(limits.maxWidth, (limits.maxHeight * ratio).toInt()).coerceAtLeast(1)
    val height = (width / ratio).toInt().coerceIn(1, limits.maxHeight.coerceAtLeast(1))
    val placed = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) { placed.place(0, 0) }
}

@Composable
private fun NameField(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, suggested: String, modifier: Modifier) {
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value,
        onChange,
        modifier.onFocusChanged {
            if (it.isFocused && !focused) onChange(value.copy(selection = TextRange(0, value.text.length)))
            if (!it.isFocused && focused && value.text.isBlank()) onChange(TextFieldValue(suggested))
            focused = it.isFocused
        },
        singleLine = true,
        textStyle = MaterialTheme.typography.labelLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        decorationBox = { field ->
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.weight(1f, fill = false).drawBehind {
                        val y = size.height + 3.dp.toPx()
                        val w = if (focused) 2.dp else 1.dp
                        drawLine(if (focused) colors.primary else colors.outline, Offset(0f, y), Offset(size.width, y), w.toPx())
                    },
                ) { field() }
                if (!focused) {
                    Icon(
                        Icons.Sharp.Edit, stringResource(R.string.review_document_name_hint),
                        Modifier.padding(start = 8.dp).size(18.dp), tint = colors.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

@Composable
private fun SameFilterRow(count: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val fill by animateFloatAsState(if (checked) 1f else 0f, Motion.press(), label = "check")
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).height(48.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val shape = RoundedCornerShape(2.dp)
        Box(
            Modifier.size(20.dp).background(colors.primary.copy(alpha = fill), shape)
                .border(2.dp, if (checked) colors.primary else colors.outline, shape),
            contentAlignment = Alignment.Center,
        ) { if (checked) Icon(Icons.Sharp.Check, null, Modifier.size(16.dp), tint = colors.onPrimary) }
        Text(pluralStringResource(R.plurals.review_filter_all, count, count), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SaveProblemNotice(problem: SaveProblem, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .background(colors.errorContainer, MaterialTheme.shapes.small)
            .semantics { liveRegion = LiveRegionMode.Assertive }
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.review_save_failed), color = colors.onErrorContainer, style = MaterialTheme.typography.labelMedium)
            if (problem == SaveProblem.STORAGE_FULL) {
                Text(stringResource(R.string.review_storage_full), color = colors.onErrorContainer, style = MaterialTheme.typography.bodySmall)
            }
        }
        TextAction(stringResource(R.string.action_retry), onRetry, color = colors.onErrorContainer)
    }
}
