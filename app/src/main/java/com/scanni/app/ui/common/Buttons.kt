package com.scanni.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.scanni.app.ui.theme.Motion

private val MainShape = CutCornerShape(topStart = 0.dp, topEnd = 0.dp, bottomEnd = 18.dp, bottomStart = 0.dp)

/**
 * The one main action of a screen. Its bottom end corner is lifted like the logo;
 * [plain] drops that for screens that already have one.
 *
 * @param progress non-null while working: the label should say what is happening
 */
@Composable
fun MainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Painter? = null,
    enabled: Boolean = true,
    plain: Boolean = false,
    progress: Float? = null,
) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val working = progress != null
    val fill by animateColorAsState(
        when {
            !enabled && !working -> colors.onSurface.copy(alpha = 0.12f)
            pressed -> colors.primary.copy(alpha = 0.88f).compositeOver(colors.onPrimary)
            else -> colors.primary
        },
        Motion.press(),
        label = "main",
    )
    val lifted = !plain && !working && enabled
    val corner = colors.tertiary
    Box(
        modifier.drawBehind {
            if (!lifted) return@drawBehind
            val s = 14.dp.toPx()
            val ltr = layoutDirection == LayoutDirection.Ltr
            val x = if (ltr) size.width else 0f
            val inner = if (ltr) x - s else x + s
            drawPath(
                Path().apply {
                    moveTo(x, size.height - s)
                    lineTo(x, size.height)
                    lineTo(inner, size.height)
                    close()
                },
                corner,
            )
        },
        propagateMinConstraints = true,
    ) {
        Surface(
            onClick = { if (!working) onClick() },
            enabled = enabled,
            shape = if (lifted) MainShape else MaterialTheme.shapes.small,
            color = fill,
            contentColor = if (enabled || working) colors.onPrimary else colors.onSurface.copy(alpha = 0.45f),
            interactionSource = source,
            modifier = Modifier.semantics { this.role = Role.Button },
        ) {
            Box(Modifier.heightIn(min = 56.dp), contentAlignment = Alignment.Center) {
                ButtonLabel(text, icon, 22.dp)
                if (progress != null) {
                    ProgressLine(progress, Modifier.align(Alignment.BottomCenter).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun ButtonLabel(text: String, icon: Painter?, iconSize: Dp) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(iconSize))
        if (text.isNotEmpty()) Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** Second-rank action: Save beside Share PDF, Cancel beside Use this crop. */
@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    outlined: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        color = when {
            outlined -> Color.Transparent
            selected -> colors.primaryContainer
            else -> colors.surfaceContainer
        },
        contentColor = when {
            !enabled -> colors.onSurface.copy(alpha = 0.45f)
            selected -> colors.onPrimaryContainer
            else -> colors.onSurface
        },
        border = if (outlined) BorderStroke(1.5.dp, if (enabled) colors.outline else colors.outlineVariant) else null,
        modifier = modifier,
    ) {
        Box(Modifier.heightIn(min = 56.dp), contentAlignment = Alignment.Center) {
            ButtonLabel(text, icon?.let { rememberVectorPainter(it) }, 20.dp)
        }
    }
}

@Composable
fun TextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (enabled) color else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = tint)
        Text(text, color = tint, style = MaterialTheme.typography.labelLarge)
    }
}

/** 48 dp icon for the few actions everyone knows without a word. */
@Composable
fun IconAction(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = LocalContentColor.current,
    background: Color = Color.Transparent,
) {
    Box(
        modifier
            .size(48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 24.dp),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(40.dp).background(background, MaterialTheme.shapes.small),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = if (enabled) tint else tint.copy(alpha = 0.45f))
        }
    }
}

/** Icon over a word, sharing the row equally: Crop, Rotate, Retake, Delete. */
@Composable
fun RowScope.ToolAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    working: Boolean = false,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val color = if (enabled) tint else tint.copy(alpha = 0.45f)
    Column(
        Modifier
            .weight(1f)
            .clickable(enabled = enabled && !working, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 56.dp)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (working) {
                CircularProgressIndicator(
                    Modifier.size(20.dp), color = color, strokeWidth = 2.dp,
                )
            } else {
                Icon(icon, null, tint = color)
            }
        }
        Text(
            label,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Square 6 dp progress bar; [progress] null means unknown duration. */
@Composable
fun ProgressLine(progress: Float?, modifier: Modifier = Modifier) {
    val fill = MaterialTheme.colorScheme.primaryContainer
    val track = MaterialTheme.colorScheme.outlineVariant
    if (progress == null) {
        LinearProgressIndicator(
            modifier.heightIn(min = 6.dp), color = MaterialTheme.colorScheme.primary, trackColor = track,
            strokeCap = StrokeCap.Butt, gapSize = 0.dp,
        )
    } else {
        Box(modifier.heightIn(min = 6.dp).drawBehind {
            drawRect(track)
            val w = size.width * progress.coerceIn(0f, 1f)
            val x = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - w
            drawRect(fill, Offset(x, 0f), size.copy(width = w))
        })
    }
}
