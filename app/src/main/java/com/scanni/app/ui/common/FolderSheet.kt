package com.scanni.app.ui.common

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.sharp.CreateNewFolder
import androidx.compose.material.icons.sharp.Folder
import androidx.compose.material.icons.sharp.FolderOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.scanni.app.R
import com.scanni.app.domain.model.Folder
import com.scanni.app.ui.theme.LocalDarkTheme
import com.scanni.app.ui.theme.ScanniColors

/** Pick where documents go, or make a folder for them on the spot. */
@Composable
fun MoveSheet(
    folders: List<Folder>,
    onMove: (folderId: String?) -> Unit,
    onMoveToNew: (name: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var naming by remember { mutableStateOf(false) }
    if (naming) {
        FolderNameDialog(folders, onConfirm = onMoveToNew, onDismiss = onDismiss)
        return
    }
    val dark = LocalDarkTheme.current
    Sheet(stringResource(R.string.folder_move_title), onDismiss) {
        LazyColumn {
            items(folders, key = { it.id }) { folder ->
                SheetRow(
                    Icons.Sharp.Folder, folder.name, { onMove(folder.id) },
                    iconTint = ScanniColors.folder(folder.color, dark),
                )
            }
            item { SheetRow(Icons.Sharp.FolderOff, stringResource(R.string.folder_none), { onMove(null) }) }
            item {
                SheetRow(
                    Icons.Sharp.CreateNewFolder, stringResource(R.string.folder_new), { naming = true },
                    iconTint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** @param renaming the folder being renamed, or null for a new one */
@Composable
fun FolderNameDialog(
    folders: List<Folder>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    renaming: Folder? = null,
) {
    val context = LocalContext.current
    NameDialog(
        title = stringResource(if (renaming == null) R.string.folder_new else R.string.action_rename),
        hint = stringResource(R.string.folder_name_hint),
        confirmLabel = stringResource(if (renaming == null) R.string.action_create else R.string.action_rename),
        initial = renaming?.name.orEmpty(),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        problem = { name ->
            val taken = folders.any { it.id != renaming?.id && it.name.equals(name, ignoreCase = true) }
            if (taken) context.getString(R.string.folder_name_taken, name) else null
        },
    )
}
