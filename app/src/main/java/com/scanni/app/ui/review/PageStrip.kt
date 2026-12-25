package com.scanni.app.ui.review

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.sharp.AddAPhoto
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.scanni.app.R
import com.scanni.app.domain.model.CapturedPage
import com.scanni.app.ui.common.PageImage
import com.scanni.app.ui.common.PagePreview
import com.scanni.app.ui.theme.Motion

private val ThumbWidth = 44.dp
private val ThumbGap = 14.dp

/** All pages in order. Hold one and drag it to change its place. */
@Composable
fun PageStrip(
    pages: List<CapturedPage>,
    previews: Map<String, PagePreview>,
    selected: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    onAdd: () -> Unit,
) {
    val list = rememberLazyListState()
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    var heldId by remember { mutableStateOf<String?>(null) }
    var pulled by remember { mutableFloatStateOf(0f) }
    val order by rememberUpdatedState(pages)
    val move by rememberUpdatedState(onMove)
    LaunchedEffect(selected) { if (heldId == null) list.animateScrollToItem((selected - 2).coerceAtLeast(0)) }

    LazyRow(
        Modifier.fillMaxWidth().height(82.dp),
        state = list,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(ThumbGap),
    ) {
        itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
            val on = index == selected
            val held = heldId == page.id
            val earlier = stringResource(R.string.cd_move_earlier)
            val later = stringResource(R.string.cd_move_later)
            val label = stringResource(R.string.document_page_of, index + 1, pages.size)
            Column(
                Modifier
                    .zIndex(if (held) 1f else 0f)
                    .then(if (held) Modifier else Modifier.animateItem(placementSpec = Motion.quick()))
                    .graphicsLayer {
                        if (held) {
                            translationX = pulled
                            scaleX = 1.08f
                            scaleY = 1.08f
                        }
                    }
                    .pointerInput(page.id, enabled, forward) {
                        if (!enabled) return@pointerInput
                        val stride = (ThumbWidth + ThumbGap).toPx()
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                heldId = page.id
                                pulled = 0f
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDragEnd = { heldId = null },
                            onDragCancel = { heldId = null },
                        ) { change, by ->
                            change.consume()
                            pulled += by.x
                            val from = order.indexOfFirst { it.id == page.id }
                            val step = if (pulled * forward > stride / 2) 1 else if (pulled * forward < -stride / 2) -1 else 0
                            if (step != 0 && from + step in order.indices) {
                                move(from, from + step)
                                // The page now rests one place further, so pull less.
                                pulled -= step * forward * stride
                            }
                        }
                    }
                    .selectable(on, enabled = enabled, role = Role.Tab) { onSelect(index) }
                    .semantics {
                        contentDescription = label
                        customActions = buildList {
                            if (index > 0) add(CustomAccessibilityAction(earlier) { onMove(index, index - 1); true })
                            if (index < pages.lastIndex) add(CustomAccessibilityAction(later) { onMove(index, index + 1); true })
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PageImage(
                    previews[page.id]?.path ?: page.originalPath,
                    Modifier
                        .size(ThumbWidth, 60.dp)
                        .background(colors.surfaceContainerHigh)
                        .border(if (on) 3.dp else 1.dp, if (on) colors.primary else colors.outlineVariant),
                    contentScale = ContentScale.Crop,
                )
                Text(
                    "${index + 1}", Modifier.padding(top = 3.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (on) colors.onSurface else colors.onSurfaceVariant,
                )
            }
        }
        item(key = "add") {
            val add = stringResource(R.string.review_action_add_page)
            Box(
                Modifier
                    .size(48.dp, 60.dp)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onAdd)
                    .semantics { contentDescription = add }
                    .drawBehind {
                        val dash = 4.dp.toPx()
                        drawRect(colors.outline, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))))
                    },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Sharp.AddAPhoto, null, tint = colors.onSurface) }
        }
    }
}
