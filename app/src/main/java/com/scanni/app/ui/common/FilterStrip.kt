package com.scanni.app.ui.common

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scanni.app.R
import com.scanni.app.domain.model.ScanFilter

private fun ScanFilter.labelRes(): Int = when (this) {
    ScanFilter.ORIGINAL -> R.string.filter_original
    ScanFilter.AUTO -> R.string.filter_auto
    ScanFilter.GRAYSCALE -> R.string.filter_grayscale
    ScanFilter.BLACK_WHITE -> R.string.filter_bw
    ScanFilter.WHITEBOARD -> R.string.filter_whiteboard
    ScanFilter.PHOTO -> R.string.filter_photo
}

/** Every filter shown on the user's own page. */
@Composable
fun FilterStrip(
    selected: ScanFilter,
    images: Map<ScanFilter, String>,
    onSelect: (ScanFilter) -> Unit,
    modifier: Modifier = Modifier,
    /** Short screens: names only. */
    namesOnly: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    LazyRow(
        modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(ScanFilter.entries, key = { it.name }) { filter ->
            val on = filter == selected
            Column(
                Modifier
                    .widthIn(min = 64.dp)
                    .heightIn(min = 48.dp)
                    .selectable(on, role = Role.RadioButton) { onSelect(filter) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!namesOnly) PageImage(
                    images[filter],
                    Modifier
                        .size(64.dp, 52.dp)
                        .border(if (on) 3.dp else 1.dp, if (on) colors.primary else colors.outlineVariant, RectangleShape),
                    contentScale = ContentScale.Crop,
                )
                Text(
                    stringResource(filter.labelRes()),
                    Modifier.padding(top = if (namesOnly) 14.dp else 6.dp),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 20.sp),
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
