package com.scanni.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.sharp.Close
import androidx.compose.material.icons.sharp.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.scanni.app.R
import java.io.File

/** Local page image; [revision] must change when the file's content does. */
@Composable
fun PageImage(
    path: String?,
    modifier: Modifier = Modifier,
    revision: Int = 0,
    contentScale: ContentScale = ContentScale.Fit,
    contentDescription: String? = null,
    onRatio: ((Float) -> Unit)? = null,
) {
    if (path == null) {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))
        return
    }
    val context = LocalContext.current
    AsyncImage(
        model = remember(path, revision) {
            ImageRequest.Builder(context)
                .data(File(path))
                .memoryCacheKey("$path#$revision")
                .diskCachePolicy(CachePolicy.DISABLED)
                .build()
        },
        contentDescription = contentDescription,
        contentScale = contentScale,
        onSuccess = { state ->
            val d = state.result.drawable
            if (d.intrinsicHeight > 0) onRatio?.invoke(d.intrinsicWidth.toFloat() / d.intrinsicHeight)
        },
        modifier = modifier,
    )
}

/** Bottom action area: hairline on top, actions inside, clear of the gesture bar. */
@Composable
fun BottomBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Column(modifier.background(MaterialTheme.colorScheme.surface).navigationBarsPadding()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
fun UndoBar(text: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shape = MaterialTheme.shapes.small,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(Modifier.heightIn(min = 56.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextAction(action, onAction, color = MaterialTheme.colorScheme.inverseOnSurface)
        }
    }
}

@Composable
private fun DialogFrame(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.large,
            shadowElevation = 8.dp,
            modifier = Modifier.widthIn(max = 340.dp).fillMaxWidth(),
        ) {
            Column(Modifier.padding(24.dp), content = content)
        }
    }
}

/** Only for losing unsaved work. The safe choice comes first and is the filled one. */
@Composable
fun KeepOrLoseDialog(
    title: String,
    body: String?,
    keepLabel: String,
    loseLabel: String,
    onKeep: () -> Unit,
    onLose: () -> Unit,
) = DialogFrame(onKeep) {
    Text(title, style = MaterialTheme.typography.headlineSmall)
    if (body != null) Text(body, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge)
    MainButton(keepLabel, onKeep, Modifier.padding(top = 24.dp).fillMaxWidth(), plain = true)
    TextAction(loseLabel, onLose, Modifier.padding(top = 4.dp).fillMaxWidth(), color = MaterialTheme.colorScheme.error)
}

/** @param problem returns a message when the typed name cannot be used */
@Composable
fun NameDialog(
    title: String,
    hint: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initial: String = "",
    problem: (String) -> String? = { null },
) {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    var error by remember { mutableStateOf<String?>(null) }
    val emptyMessage = stringResource(R.string.folder_empty_name)
    val focus = remember { FocusRequester() }
    fun submit() {
        val name = value.text.trim()
        error = if (name.isEmpty()) emptyMessage else problem(name)
        if (error == null) onConfirm(name)
    }
    DialogFrame(onDismiss) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        val colors = MaterialTheme.colorScheme
        BasicTextField(
            value = value,
            onValueChange = { value = it; error = null },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.padding(top = 16.dp).fillMaxWidth().focusRequester(focus),
            decorationBox = { inner ->
                Box(
                    Modifier
                        .heightIn(min = 56.dp)
                        .background(colors.surfaceContainerLowest, MaterialTheme.shapes.small)
                        .border(2.dp, if (error != null) colors.error else colors.primary, MaterialTheme.shapes.small)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.text.isEmpty()) {
                        Text(hint, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                    }
                    inner()
                }
            },
        )
        error?.let { Text(it, Modifier.padding(top = 8.dp), color = colors.error, style = MaterialTheme.typography.bodySmall) }
        MainButton(confirmLabel, ::submit, Modifier.padding(top = 20.dp).fillMaxWidth(), plain = true)
        TextAction(stringResource(R.string.action_cancel), onDismiss, Modifier.padding(top = 4.dp).fillMaxWidth())
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f),
        dragHandle = { SheetHandle() },
    ) {
        Text(
            title,
            Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp),
            style = MaterialTheme.typography.headlineSmall,
        )
        content()
        Box(Modifier.size(12.dp))
    }
}

@Composable
fun SheetHandle(modifier: Modifier = Modifier) {
    Box(modifier.heightIn(min = 20.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(40.dp, 4.dp).background(MaterialTheme.colorScheme.outline))
    }
}

@Composable
fun SheetRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    detail: String? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = iconTint)
        Column(Modifier.padding(start = 20.dp).weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = modifier,
        decorationBox = { inner ->
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .background(colors.surfaceContainerLowest, MaterialTheme.shapes.small)
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Sharp.Search, null, tint = colors.onSurfaceVariant)
                Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    if (value.isEmpty()) {
                        Text(
                            hint, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
                if (value.isNotEmpty()) {
                    IconAction(Icons.Sharp.Close, stringResource(R.string.cd_close), { onValueChange("") }, tint = colors.onSurface)
                }
            }
        },
    )
}
