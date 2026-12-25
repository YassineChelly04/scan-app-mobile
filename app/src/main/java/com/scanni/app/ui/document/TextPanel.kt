package com.scanni.app.ui.document

import androidx.compose.animation.core.animate
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.sharp.ContentCopy
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.scanni.app.R
import com.scanni.app.domain.model.OcrStatus
import com.scanni.app.domain.model.Page
import com.scanni.app.ui.common.ProgressLine
import com.scanni.app.ui.common.SheetHandle
import com.scanni.app.ui.common.TextAction
import com.scanni.app.ui.theme.Motion

private const val HALF = 0.42f
private const val TALL = 0.94f

/** Page above, its text below; both stay usable. Drag the handle to change the split. */
@Composable
fun TextPanelLayout(
    modifier: Modifier,
    open: Boolean,
    onClose: () -> Unit,
    panel: @Composable () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    var share by remember { mutableFloatStateOf(if (open) HALF else 0f) }
    LaunchedEffect(open) { animate(share, if (open) HALF else 0f, animationSpec = Motion.move()) { value, _ -> share = value } }
    BoxWithConstraints(modifier) {
        val full = constraints.maxHeight.toFloat()
        val total = maxHeight
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f), content = content)
            if (share > 0.01f) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(total * share)
                        .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    SheetHandle(
                        Modifier.fillMaxWidth().draggable(
                            rememberDraggableState { share = (share - it / full).coerceIn(0.05f, TALL) },
                            Orientation.Vertical,
                            onDragStopped = { speed ->
                                val aim = share - speed * 0.15f / full
                                val rest = if (aim < HALF * 0.6f) 0f else if (aim > (HALF + TALL) / 2) TALL else HALF
                                animate(share, rest, animationSpec = Motion.move()) { value, _ -> share = value }
                                if (rest == 0f) onClose()
                            },
                        ),
                    )
                    panel()
                }
            }
        }
    }
}

@Composable
fun PageText(page: Page?, index: Int, count: Int, onCopyAll: () -> Unit, onRetry: () -> Unit) {
    if (page == null) return
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.document_text_title, index + 1), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (!page.ocrText.isNullOrBlank()) {
                TextAction(stringResource(R.string.document_copy_all), onCopyAll, icon = Icons.Sharp.ContentCopy)
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(remember(page.id) { ScrollState(0) }).padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
            when {
                page.isUnread -> {
                    Text(stringResource(R.string.document_text_pending, index + 1, count), Modifier.padding(vertical = 12.dp), color = soft)
                    ProgressLine(null, Modifier.fillMaxWidth())
                }
                page.ocrStatus == OcrStatus.FAILED -> {
                    Text(stringResource(R.string.document_text_failed, index + 1), style = MaterialTheme.typography.labelLarge)
                    Text(stringResource(R.string.document_text_failed_body), Modifier.padding(top = 4.dp), color = soft)
                    TextAction(stringResource(R.string.action_retry), onRetry)
                }
                page.ocrText.isNullOrBlank() -> Text(stringResource(R.string.document_text_empty), color = soft)
                // Each paragraph takes its direction from its own letters.
                else -> SelectionContainer {
                    Text(page.ocrText, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
                }
            }
        }
    }
}
