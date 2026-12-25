package com.scanni.app.ui.editpage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.sharp.ArrowBack
import androidx.compose.material.icons.sharp.Crop
import androidx.compose.material.icons.sharp.Rotate90DegreesCw
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scanni.app.R
import com.scanni.app.core.geometry.Quad
import com.scanni.app.di.AppGraph
import com.scanni.app.ui.common.BottomBar
import com.scanni.app.ui.common.CropEditor
import com.scanni.app.ui.common.EventEffect
import com.scanni.app.ui.common.FilterStrip
import com.scanni.app.ui.common.IconAction
import com.scanni.app.ui.common.KeepOrLoseDialog
import com.scanni.app.ui.common.MainButton
import com.scanni.app.ui.common.QuietButton
import com.scanni.app.ui.common.TextAction
import com.scanni.app.ui.common.ToolAction
import com.scanni.app.ui.common.graphViewModel
import com.scanni.app.ui.review.PagePicture
import com.scanni.app.ui.theme.LocalDarkTheme
import com.scanni.app.ui.theme.SystemBarIcons

@Composable
fun EditPageScreen(graph: AppGraph, pageId: String, onDone: () -> Unit) {
    val viewModel = graphViewModel(key = pageId) {
        EditPageViewModel(pageId, graph.documentRepository, graph.fileStore, graph.pageProcessor, graph.updatePageUseCase)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val edit = state.edit
    var askLeave by rememberSaveable { mutableStateOf(false) }
    fun leave() {
        if (edit.saving) return
        if (edit.changed) askLeave = true else onDone()
    }
    EventEffect(viewModel.done) { onDone() }
    BackHandler(onBack = ::leave)

    val page = edit.page
    val look = edit.look
    if (edit.cropping && look != null) {
        CropEditor(
            imagePath = look.originalPath,
            initialQuad = look.quad ?: Quad.FULL,
            initialRotationDeg = look.rotationDeg,
            detectedQuad = null,
            detect = { graph.documentDetector.detectFile(look.originalPath)?.quad },
            onApply = viewModel::applyCrop,
            onCancel = { viewModel.setCropping(false) },
        )
        return
    }

    SystemBarIcons(dark = !LocalDarkTheme.current)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.AutoMirrored.Sharp.ArrowBack, stringResource(R.string.cd_back), ::leave)
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    page?.let { stringResource(R.string.edit_page_title, it.position + 1) }.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    stringResource(R.string.edit_page_subtitle),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextAction(stringResource(R.string.edit_reset), viewModel::reset, enabled = edit.changed && !edit.saving)
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp)) {
            if (look != null) PagePicture(look.originalPath, state.preview)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
            val ready = look != null && !edit.saving
            ToolAction(Icons.Sharp.Crop, stringResource(R.string.review_action_crop), { viewModel.setCropping(true) }, ready)
            ToolAction(Icons.Sharp.Rotate90DegreesCw, stringResource(R.string.review_action_rotate), viewModel::rotate, ready)
        }
        if (look != null) {
            FilterStrip(
                look.filter, state.filters, { if (!edit.saving) viewModel.setFilter(it) },
                Modifier.fillMaxWidth(), namesOnly = LocalConfiguration.current.screenHeightDp < 700,
            )
        }
        if (edit.failed) {
            Text(
                stringResource(R.string.edit_save_failed), Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
            )
        }
        Spacer(Modifier.height(12.dp))
        BottomBar {
            QuietButton(stringResource(R.string.action_cancel), ::leave, Modifier.width(112.dp), enabled = !edit.saving)
            MainButton(
                stringResource(if (edit.saving) R.string.processing else R.string.edit_save), viewModel::save,
                Modifier.weight(1f), enabled = edit.changed && !edit.saving,
            )
        }
    }
    if (askLeave) {
        KeepOrLoseDialog(
            stringResource(R.string.edit_leave_title), null,
            keepLabel = stringResource(R.string.edit_keep_editing),
            loseLabel = stringResource(R.string.edit_leave),
            onKeep = { askLeave = false },
            onLose = { askLeave = false; onDone() },
        )
    }
}
