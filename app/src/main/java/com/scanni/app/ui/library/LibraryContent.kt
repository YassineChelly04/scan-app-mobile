package com.scanni.app.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.sharp.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.scanni.app.R
import com.scanni.app.domain.model.Document
import com.scanni.app.domain.model.Folder
import com.scanni.app.domain.model.SearchHit
import com.scanni.app.ui.common.PageImage
import com.scanni.app.ui.common.QuietButton
import com.scanni.app.ui.common.documentDetail
import com.scanni.app.ui.common.markMatches
import com.scanni.app.ui.theme.ScanniColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

@Composable
fun LibraryContent(
    content: LibraryUiState.Content,
    selection: Set<String>,
    onOpen: (String) -> Unit,
    onHold: (String) -> Unit,
    onRetry: () -> Unit,
) {
    when (content.status) {
        LibraryUiState.Status.LOADING -> LoadingGrid()
        LibraryUiState.Status.FAILED -> LowMessage(stringResource(R.string.library_load_failed), null) {
            QuietButton(stringResource(R.string.action_retry), onRetry)
        }
        LibraryUiState.Status.READY -> when {
            content.groups.isNotEmpty() -> Grid(content.groups, selection, onOpen, onHold)
            content.folder != null -> LowMessage(
                stringResource(R.string.library_folder_empty_title, content.folder.name),
                stringResource(R.string.library_folder_empty_body),
            )
            else -> LowMessage(
                stringResource(R.string.library_empty_title), stringResource(R.string.library_empty_body),
                picture = { BlankPage() },
            )
        }
    }
}

@Composable
private fun Grid(groups: List<DateGroup>, selection: Set<String>, onOpen: (String) -> Unit, onHold: (String) -> Unit) {
    LazyVerticalGrid(
        GridCells.Adaptive(156.dp),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        groups.forEach { group ->
            val key = group.month?.toString() ?: "week"
            item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = "heading") {
                Text(
                    groupTitle(group),
                    Modifier.padding(top = 16.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            items(group.documents, key = { it.id }, contentType = { "document" }) { document ->
                DocumentCell(
                    document, document.id in selection, { onOpen(document.id) }, { onHold(document.id) }, Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun groupTitle(group: DateGroup): String {
    val month = group.month ?: return stringResource(R.string.library_group_week)
    val locale = LocalConfiguration.current.locales[0]
    if (group.isCurrentMonth) {
        return stringResource(R.string.library_group_month, DateTimeFormatter.ofPattern("LLLL", locale).format(month))
    }
    val pattern = if (month.year == LocalDate.now().year) "LLLL" else "LLLL yyyy"
    return DateTimeFormatter.ofPattern(pattern, locale).format(month).replaceFirstChar { it.titlecase(locale) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentCell(document: Document, selected: Boolean, onClick: () -> Unit, onHold: () -> Unit, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    Column(
        modifier
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onHold()
                },
            )
            .semantics { this.selected = selected },
    ) {
        BoxWithConstraints(Modifier.height(184.dp).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
            val limitW = minOf(maxWidth - 12.dp, 168.dp)
            val aspect = document.aspect.coerceIn(0.2f, 5f)
            val width = minOf(limitW, 176.dp * aspect)
            Sheet(document, selected, Modifier.size(width, width / aspect))
        }
        Text(
            document.title, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            documentDetail(document), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The first page, with up to two more sheets showing behind it. */
@Composable
private fun Sheet(document: Document, selected: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val behind = (document.pageCount - 1).coerceIn(0, 2)
    Box(
        modifier.drawBehind {
            val line = 1.dp.toPx()
            val rim = 4.dp.toPx()
            for (i in behind downTo 1) {
                val shift = Offset(3.dp.toPx() * i, -3.dp.toPx() * i)
                drawRect(Color.White, shift, size)
                drawRect(colors.outline, shift, size, style = Stroke(line))
            }
            if (selected) {
                drawRect(colors.primary, Offset(-rim, -rim), Size(size.width + 2 * rim, size.height + 2 * rim))
            }
        },
    ) {
        PageImage(
            document.thumbPath,
            Modifier.fillMaxSize().background(colors.surfaceContainerHigh).border(1.dp, colors.outlineVariant),
            revision = document.updatedAt.hashCode(),
        )
        if (selected) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(8.dp).size(28.dp).background(colors.primary),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Sharp.Check, null, Modifier.size(20.dp), tint = colors.onPrimary) }
        }
    }
}

/** Fast loads show nothing at all; a flash of grey blocks looks like a fault. */
@Composable
private fun LoadingGrid() {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(150)
        slow = true
    }
    if (!slow) return
    Row(Modifier.padding(start = 16.dp, top = 56.dp), horizontalArrangement = Arrangement.spacedBy(50.dp)) {
        repeat(2) { Box(Modifier.size(118.dp, 168.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh)) }
    }
}

/** Text low on the screen, next to the button it is about. */
@Composable
private fun LowMessage(
    title: String,
    body: String?,
    picture: @Composable () -> Unit = {},
    action: @Composable () -> Unit = {},
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 32.dp).widthIn(max = 480.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        picture()
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
        if (body != null) {
            Text(
                body, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(Modifier.padding(top = 16.dp)) { action() }
    }
}

/** A page waiting to be found: dashed, with the magenta outline part-way round. */
@Composable
private fun BlankPage() {
    val dashes = MaterialTheme.colorScheme.outline
    Box(
        Modifier.padding(bottom = 28.dp).size(108.dp, 152.dp).drawBehind {
            val dash = 6.dp.toPx()
            drawRect(dashes, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))))
            val page = Path().apply { addRect(Rect(Offset.Zero, size)) }
            val measure = PathMeasure().apply { setPath(page, true) }
            val part = Path()
            measure.getSegment(0f, measure.length * 0.4f, part, true)
            drawPath(part, ScanniColors.found, style = Stroke(4.dp.toPx()))
        },
    )
}

@Composable
fun SearchResults(hits: List<SearchHit>?, query: String, folders: List<Folder>, onOpen: (String) -> Unit) {
    if (hits == null) return
    if (hits.isEmpty()) {
        Column(Modifier.padding(20.dp)) {
            Text(stringResource(R.string.library_no_results, query.trim()), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.library_no_results_body), Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 12.dp)) {
        item {
            Text(
                pluralStringResource(R.plurals.library_result_count, hits.size, hits.size),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium,
            )
        }
        items(hits, key = { it.document.id }) { HitRow(it, folders, onOpen) }
    }
}

@Composable
private fun HitRow(hit: SearchHit, folders: List<Folder>, onOpen: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val document = hit.document
    val aspect = document.aspect.coerceIn(0.4f, 2.5f)
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(document.id) }.padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PageImage(
            document.thumbPath,
            Modifier.width(56.dp).height(56.dp / aspect).border(1.dp, colors.outlineVariant),
            revision = document.updatedAt.hashCode(),
        )
        Column(Modifier.weight(1f)) {
            Text(document.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val folder = folders.firstOrNull { it.id == document.folderId }
            val place = folder?.let { " " + stringResource(R.string.document_in_folder, it.name) }.orEmpty()
            Text(documentDetail(document) + place, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            hit.snippet?.let {
                Text(
                    markMatches(it, SpanStyle(color = colors.onTertiaryContainer, background = colors.tertiaryContainer)),
                    Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
