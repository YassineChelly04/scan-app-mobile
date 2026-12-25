package com.scanni.app.ui.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.sharp.ArrowBack
import androidx.compose.material.icons.sharp.Close
import androidx.compose.material.icons.sharp.CreateNewFolder
import androidx.compose.material.icons.sharp.MoreVert
import androidx.compose.material.icons.sharp.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.scanni.app.R
import com.scanni.app.domain.model.Folder
import com.scanni.app.ui.common.IconAction
import com.scanni.app.ui.common.SearchField
import com.scanni.app.ui.common.TextAction
import com.scanni.app.ui.theme.LocalDarkTheme
import com.scanni.app.ui.theme.Motion
import com.scanni.app.ui.theme.ScanniColors
import com.scanni.app.ui.theme.SystemBarIcons

private val TabShape = CutCornerShape(topStart = 0.dp, topEnd = 12.dp, bottomEnd = 0.dp, bottomStart = 0.dp)

/** Title and search slide away while reading down; the folder tabs stay. */
class HeaderCollapse : NestedScrollConnection {
    var hidden by mutableFloatStateOf(0f)
    var full = 0f

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val before = hidden
        hidden = (hidden - available.y).coerceIn(0f, full)
        return Offset(0f, before - hidden)
    }
}

@Composable
fun LibraryHeader(
    state: LibraryUiState,
    searching: Boolean,
    collapse: HeaderCollapse,
    onSearching: () -> Unit,
    onCloseSearch: () -> Unit,
    onQuery: (String) -> Unit,
    onSettings: () -> Unit,
    onFolder: (String?) -> Unit,
    onNewFolder: () -> Unit,
    onRename: (Folder) -> Unit,
    onDelete: (Folder) -> Unit,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
) {
    val dark = LocalDarkTheme.current
    val colors = MaterialTheme.colorScheme
    val folder = state.content.folder
    val target = when {
        state.selecting -> colors.surfaceContainerHighest
        folder != null -> ScanniColors.folder(folder.color, dark)
        else -> ScanniColors.headerAll
    }
    val fill by animateColorAsState(target, Motion.move(), label = "header")
    val ink = when {
        state.selecting -> colors.onSurface
        folder != null -> ScanniColors.onFolder(dark)
        else -> Color.White
    }
    SystemBarIcons(dark = target.luminance() > 0.4f, navigationDark = !dark)
    val empty = state.content.status == LibraryUiState.Status.READY &&
        state.content.folders.isEmpty() && state.content.groups.isEmpty()
    // A short list cannot be scrolled back, so never leave the header hidden.
    LaunchedEffect(folder?.id, state.selecting, searching) { collapse.hidden = 0f }

    Column(Modifier.fillMaxWidth().background(fill).statusBarsPadding()) {
        if (searching) {
            Row(Modifier.padding(end = 16.dp, top = 4.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconAction(Icons.AutoMirrored.Sharp.ArrowBack, stringResource(R.string.cd_back), onCloseSearch, tint = ink)
                Search(state.query, onQuery, {}, Modifier.weight(1f), focused = true)
            }
            return@Column
        }
        Column(
            Modifier.clipToBounds().layout { measurable, limits ->
                val placed = measurable.measure(limits)
                collapse.full = placed.height.toFloat()
                val gone = collapse.hidden.toInt().coerceAtMost(placed.height)
                layout(placed.width, placed.height - gone) { placed.place(0, -gone) }
            },
        ) {
            if (state.selecting) {
                SelectionTitle(state, onClearSelection, onSelectAll)
            } else {
                Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (folder == null) {
                        Image(painterResource(R.drawable.ic_mark_color), null, Modifier.size(26.dp))
                        Text(
                            stringResource(R.string.app_name), Modifier.padding(start = 12.dp).weight(1f),
                            color = ink, style = MaterialTheme.typography.headlineMedium,
                        )
                    } else {
                        Text(
                            folder.name, Modifier.weight(1f), color = ink, style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            IconAction(Icons.Sharp.MoreVert, stringResource(R.string.cd_more_options), { menu = true }, tint = ink)
                            FolderMenu(menu, { menu = false }, { onRename(folder) }, { onDelete(folder) })
                        }
                    }
                    IconAction(Icons.Sharp.Settings, stringResource(R.string.library_settings), onSettings, tint = ink)
                }
                if (!empty) {
                    Search("", {}, onSearching, Modifier.padding(horizontal = 16.dp).fillMaxWidth(), focused = false)
                }
            }
        }
        if (empty) {
            Spacer(Modifier.height(8.dp))
        } else {
            FolderTabs(state.content.folders, folder?.id, ink, onFolder, onNewFolder, onRename, onDelete)
        }
    }
}

@Composable
private fun SelectionTitle(state: LibraryUiState, onClear: () -> Unit, onAll: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(Icons.Sharp.Close, stringResource(R.string.cd_close), onClear)
        Text(
            stringResource(R.string.library_selected_count, state.selection.size),
            Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.headlineSmall,
        )
        TextAction(stringResource(R.string.library_select_all), onAll, color = MaterialTheme.colorScheme.onSurface)
    }
    Box(Modifier.height(48.dp).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterStart) {
        Text(
            pluralStringResource(R.plurals.library_page_count, state.selectedPages, state.selectedPages),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun Search(query: String, onQuery: (String) -> Unit, onFocus: () -> Unit, modifier: Modifier, focused: Boolean) {
    val requester = remember { FocusRequester() }
    SearchField(
        query, onQuery, stringResource(R.string.library_search_hint),
        modifier.then(
            if (focused) Modifier.focusRequester(requester) else Modifier.onFocusChanged { if (it.isFocused) onFocus() },
        ),
    )
    if (focused) LaunchedEffect(Unit) { requester.requestFocus() }
}

@Composable
private fun FolderTabs(
    folders: List<Folder>,
    selected: String?,
    ink: Color,
    onSelect: (String?) -> Unit,
    onNew: () -> Unit,
    onRename: (Folder) -> Unit,
    onDelete: (Folder) -> Unit,
) {
    val dark = LocalDarkTheme.current
    Row(
        Modifier.padding(top = 8.dp).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tab(stringResource(R.string.folder_all_documents), null, selected == null, ScanniColors.tabAll, Color.White, { onSelect(null) }, null)
        folders.forEach { folder ->
            var menu by remember { mutableStateOf(false) }
            Box {
                Tab(
                    folder.name, folder.documentCount, folder.id == selected,
                    ScanniColors.folder(folder.color, dark), ScanniColors.onFolder(dark), { onSelect(folder.id) }, { menu = true },
                )
                FolderMenu(menu, { menu = false }, { onRename(folder) }, { onDelete(folder) })
            }
        }
        IconAction(Icons.Sharp.CreateNewFolder, stringResource(R.string.folder_new), onNew, tint = ink)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tab(
    name: String,
    count: Int?,
    on: Boolean,
    fill: Color,
    ink: Color,
    onClick: () -> Unit,
    onHold: (() -> Unit)?,
) {
    val color = if (on) MaterialTheme.colorScheme.onSurface else ink
    // 48 to touch, 44 to see.
    Box(
        Modifier.height(48.dp)
            .combinedClickable(onClick = onClick, onLongClick = onHold)
            .semantics { role = Role.Tab; selected = on },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            Modifier
                .clip(TabShape)
                .background(if (on) MaterialTheme.colorScheme.surface else fill)
                .height(44.dp)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                name, Modifier.widthIn(max = 140.dp), color = color, style = MaterialTheme.typography.labelMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (count != null) Text("$count", color = color, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun FolderMenu(open: Boolean, onClose: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    DropdownMenu(open, onClose) {
        DropdownMenuItem({ Text(stringResource(R.string.action_rename)) }, { onClose(); onRename() })
        DropdownMenuItem(
            { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }, { onClose(); onDelete() },
        )
    }
}
