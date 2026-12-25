package com.scanni.app.ui.scanner

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.scanni.app.core.geometry.OverlayTransform
import com.scanni.app.ui.theme.ScanniColors

/**
 * The page outline over the camera picture. While the page is still, magenta
 * runs round the edge; when it closes, the photo is taken. [live] is read only
 * in the draw phase.
 */
@Composable
fun OutlineOverlay(live: State<LiveOutline>, capturing: () -> Boolean, modifier: Modifier = Modifier) {
    val outline = remember { Path() }
    val done = remember { Path() }
    val measure = remember { PathMeasure() }
    Canvas(modifier) {
        val state = live.value
        val quad = state.quad ?: return@Canvas
        val transform = OverlayTransform(
            imageWidth = state.frameWidth.toFloat(),
            imageHeight = state.frameHeight.toFloat(),
            viewWidth = size.width,
            viewHeight = size.height,
            mode = OverlayTransform.ScaleMode.FILL,
        )
        // Starts at the reading-start corner and runs the way the eye reads.
        val order = if (layoutDirection == LayoutDirection.Rtl) RTL else LTR
        val points = order.map { i -> transform.imageToView(quad.corners[i]).let { Offset(it.x, it.y) } }
        outline.rewind()
        outline.moveTo(points[0].x, points[0].y)
        for (i in 1..3) outline.lineTo(points[i].x, points[i].y)
        outline.close()

        val full = state.locked || capturing()
        if (full) drawPath(outline, ScanniColors.found.copy(alpha = 0.12f))
        drawPath(outline, ScanniColors.foundCasing, style = Stroke(7.dp.toPx()))
        if (full) {
            drawPath(outline, ScanniColors.found, style = Stroke(4.dp.toPx()))
        } else {
            drawPath(outline, Color.White, style = Stroke(2.dp.toPx()))
            if (state.progress > 0f) {
                measure.setPath(outline, true)
                done.rewind()
                measure.getSegment(0f, measure.length * state.progress, done, true)
                drawPath(done, ScanniColors.found, style = Stroke(4.dp.toPx()))
            }
        }
        val s = 12.dp.toPx()
        val rim = 1.5.dp.toPx()
        for (p in points) {
            drawRect(ScanniColors.cameraInk, p - Offset(s / 2 + rim, s / 2 + rim), Size(s + 2 * rim, s + 2 * rim))
            drawRect(if (full) ScanniColors.found else Color.White, p - Offset(s / 2, s / 2), Size(s, s))
        }
    }
}

private val LTR = intArrayOf(0, 1, 2, 3)
private val RTL = intArrayOf(1, 0, 3, 2)
