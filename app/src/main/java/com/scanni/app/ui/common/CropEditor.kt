package com.scanni.app.ui.common

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.sharp.Undo
import androidx.compose.material.icons.sharp.AutoFixHigh
import androidx.compose.material.icons.sharp.Fullscreen
import androidx.compose.material.icons.sharp.Rotate90DegreesCw
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.scanni.app.R
import com.scanni.app.core.geometry.CropGeometry
import com.scanni.app.core.geometry.OverlayTransform
import com.scanni.app.core.geometry.Quad
import com.scanni.app.core.geometry.Vec2
import com.scanni.app.core.image.ImageIo
import com.scanni.app.ui.theme.CameraTheme
import com.scanni.app.ui.theme.ScanniColors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The crop as shown: [quad] is in the coordinates of the photo turned by [rotationDeg]. */
private data class CropState(val quad: Quad, val rotationDeg: Int)

private val CropStateSaver = Saver<CropState, String>(
    save = { "${it.rotationDeg}/${it.quad.encode()}" },
    restore = { text ->
        CropState(Quad.decode(text.substringAfter('/')) ?: Quad.FULL, text.substringBefore('/').toInt())
    },
)

/**
 * Full-screen crop by hand. Corners move relative to the finger, so touching a
 * handle never makes it jump, and a fixed magnifier shows what the finger hides.
 *
 * @param onApply receives the crop in photo coordinates and the page's rotation
 * @param detect runs only when the user asks for "Find edges"
 */
@Composable
fun CropEditor(
    imagePath: String,
    initialQuad: Quad,
    initialRotationDeg: Int,
    detectedQuad: Quad?,
    detect: suspend () -> Quad?,
    onApply: (Quad, Int) -> Unit,
    onCancel: () -> Unit,
) = CameraTheme {
    BackHandler(onBack = onCancel)
    var state by rememberSaveable(imagePath, stateSaver = CropStateSaver) {
        mutableStateOf(CropState(initialQuad.rotatedClockwise(initialRotationDeg), initialRotationDeg))
    }
    val history = remember(imagePath) { mutableStateListOf<CropState>() }
    var detected by remember(imagePath) { mutableStateOf(detectedQuad) }
    var finding by remember { mutableStateOf(false) }
    var nothingFound by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun change(next: CropState) {
        if (next == state) return
        history += state
        state = next
        nothingFound = false
    }

    var photo by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(imagePath, state.rotationDeg) { photo = loadPhoto(imagePath, state.rotationDeg) }

    Column(Modifier.fillMaxSize().background(ScanniColors.cameraInk).systemBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterStart) {
            Text(
                stringResource(if (nothingFound) R.string.crop_none_found else R.string.crop_title),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = Color.White,
                style = if (nothingFound) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
            )
        }
        // Same place and size as the camera picture, so nothing jumps between the two.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val height = minOf(maxWidth * 4 / 3, maxHeight)
            photo?.let {
                CropCanvas(
                    image = it,
                    quad = state.quad,
                    snapTo = detected?.rotatedClockwise(state.rotationDeg),
                    onStart = { history += state },
                    onChange = { quad -> state = state.copy(quad = quad) },
                    onEnd = { if (history.lastOrNull() == state) history.removeAt(history.lastIndex) },
                    modifier = Modifier.fillMaxWidth().height(height),
                )
            }
        }
        Row(Modifier.fillMaxWidth().height(80.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            ToolAction(
                Icons.Sharp.AutoFixHigh, stringResource(R.string.crop_detect),
                onClick = {
                    finding = true
                    scope.launch {
                        val found = detect()
                        finding = false
                        if (found == null) {
                            nothingFound = true
                        } else {
                            detected = found
                            change(state.copy(quad = found.rotatedClockwise(state.rotationDeg)))
                        }
                    }
                },
                working = finding,
            )
            ToolAction(Icons.Sharp.Fullscreen, stringResource(R.string.crop_full_page), {
                change(state.copy(quad = Quad.FULL))
            })
            ToolAction(Icons.Sharp.Rotate90DegreesCw, stringResource(R.string.review_action_rotate), {
                change(CropState(state.quad.rotatedClockwise(90), (state.rotationDeg + 90) % 360))
            })
            ToolAction(Icons.AutoMirrored.Sharp.Undo, stringResource(R.string.crop_undo), {
                history.removeLastOrNull()?.let { state = it }
            }, enabled = history.isNotEmpty())
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuietButton(stringResource(R.string.action_cancel), onCancel, Modifier.width(128.dp), outlined = true)
            MainButton(
                stringResource(R.string.crop_apply),
                { onApply(state.quad.rotatedClockwise(-state.rotationDeg), state.rotationDeg) },
                Modifier.weight(1f), enabled = photo != null, plain = true,
            )
        }
    }
}

@Composable
private fun CropCanvas(
    image: ImageBitmap,
    quad: Quad,
    snapTo: Quad?,
    onStart: () -> Unit,
    onChange: (Quad) -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(quad)
    val snap by rememberUpdatedState(snapTo)
    val change by rememberUpdatedState(onChange)
    val start by rememberUpdatedState(onStart)
    val end by rememberUpdatedState(onEnd)
    var active by remember { mutableIntStateOf(CropGeometry.HANDLE_NONE) }
    var loupeAtStart by remember { mutableStateOf(true) }

    BoxWithConstraints(modifier) {
        val inset = with(density) { 16.dp.toPx() }
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val t = remember(image, width, height) {
            val fitted = OverlayTransform(
                image.width.toFloat(), image.height.toFloat(), width, height, OverlayTransform.ScaleMode.FIT,
            )
            // A 3:4 photo fills the frame like the camera did; others keep a margin.
            if (fitted.offsetX < 1f && fitted.offsetY < 1f) {
                Frame(fitted, 0f)
            } else {
                Frame(
                    OverlayTransform(
                        image.width.toFloat(), image.height.toFloat(), width - 2 * inset, height - 2 * inset,
                        OverlayTransform.ScaleMode.FIT,
                    ),
                    inset,
                )
            }
        }

        Canvas(
            Modifier.fillMaxSize().pointerInput(t) {
                val cornerReach = 28.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val handle = CropGeometry.hitTest(t.toView(current), Vec2(down.position.x, down.position.y), cornerReach)
                    if (handle == CropGeometry.HANDLE_NONE) return@awaitEachGesture
                    down.consume()
                    start()
                    active = handle
                    loupeAtStart = down.position.x > size.width / 2f
                    val first = current
                    // Where the finger is relative to the handle it picked up.
                    var free = if (CropGeometry.isCornerHandle(handle)) first.corners[handle] else Vec2(0f, 0f)
                    var snapped = false
                    drag(down.id) { event ->
                        val by = event.position - event.previousPosition
                        event.consume()
                        loupeAtStart = event.position.x > size.width / 2f
                        val delta = Vec2(
                            by.x / (image.width * t.inner.scale),
                            by.y / (image.height * t.inner.scale),
                        )
                        if (CropGeometry.isCornerHandle(handle)) {
                            free += delta
                            val target = CropGeometry.snapToCorner(free, snap?.corners?.get(handle), SNAP_RADIUS)
                            val onEdge = target !== free
                            if (onEdge && !snapped) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            snapped = onEdge
                            change(CropGeometry.dragCorner(current, handle, target))
                        } else {
                            val edge = handle - 4
                            val aspect = image.width.toFloat() / image.height
                            change(CropGeometry.dragEdge(current, edge, CropGeometry.acrossEdge(current, edge, delta, aspect)))
                        }
                    }
                    active = CropGeometry.HANDLE_NONE
                    end()
                }
            },
        ) {
            drawPhoto(image, t)
            val corners = t.toView(quad).corners.map { Offset(it.x, it.y) }
            val outline = Path().apply {
                moveTo(corners[0].x, corners[0].y)
                for (i in 1..3) lineTo(corners[i].x, corners[i].y)
                close()
            }
            drawPath(
                Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero, size))
                    addPath(outline)
                },
                ScanniColors.cameraInk.copy(alpha = 0.62f),
            )
            drawPath(outline, ScanniColors.foundCasing, style = Stroke(7.dp.toPx()))
            drawPath(outline, ScanniColors.found, style = Stroke(3.dp.toPx()))
            for (i in 0..3) {
                val a = corners[i]
                val b = corners[(i + 1) % 4]
                val angle = Math.toDegrees(atan2(b.y - a.y, b.x - a.x).toDouble()).toFloat()
                rotate(angle, (a + b) / 2f) {
                    handle((a + b) / 2f, Size(32.dp.toPx(), 8.dp.toPx()), active == i + 4)
                }
            }
            corners.forEachIndexed { i, c -> handle(c, Size(18.dp.toPx(), 18.dp.toPx()), active == i) }
            if (CropGeometry.isCornerHandle(active)) drawLoupe(image, t, quad, active, loupeAtStart)
        }

        // Invisible twins of the corners for TalkBack: swipe up or down moves one by 1%.
        quad.corners.forEachIndexed { i, c ->
            val view = t.toView(c)
            val label = stringResource(R.string.cd_corner, i + 1)
            val reach = abs(c.x - 0.5f) + abs(c.y - 0.5f)
            Box(
                Modifier
                    .offset { IntOffset((view.x - 24.dp.toPx()).roundToInt(), (view.y - 24.dp.toPx()).roundToInt()) }
                    .size(48.dp)
                    .semantics {
                        contentDescription = label
                        progressBarRangeInfo = ProgressBarRangeInfo(reach, 0f..1f, 99)
                        setProgress { wanted ->
                            val step = (wanted - reach) / 2f
                            val out = Vec2(if (i == 0 || i == 3) -step else step, if (i < 2) -step else step)
                            start()
                            change(CropGeometry.dragCorner(current, i, c + out))
                            true
                        }
                    },
            )
        }
    }
}

/** [OverlayTransform] inside a margin. */
private class Frame(val inner: OverlayTransform, val inset: Float) {
    fun toView(p: Vec2): Vec2 = inner.imageToView(p) + Vec2(inset, inset)
    fun toView(q: Quad) = Quad(toView(q.topLeft), toView(q.topRight), toView(q.bottomRight), toView(q.bottomLeft))
}

private fun DrawScope.drawPhoto(image: ImageBitmap, t: Frame) {
    drawImage(
        image,
        dstOffset = IntOffset((t.inner.offsetX + t.inset).roundToInt(), (t.inner.offsetY + t.inset).roundToInt()),
        dstSize = IntSize((image.width * t.inner.scale).roundToInt(), (image.height * t.inner.scale).roundToInt()),
    )
}

private fun DrawScope.handle(center: Offset, size: Size, held: Boolean) {
    val rim = 2.dp.toPx()
    drawRect(
        ScanniColors.cameraInk, center - Offset(size.width / 2 + rim, size.height / 2 + rim),
        Size(size.width + 2 * rim, size.height + 2 * rim),
    )
    drawRect(if (held) ScanniColors.found else Color.White, center - Offset(size.width / 2, size.height / 2), size)
}

/** Stays in the top corner away from the finger: easier to watch than one that follows. */
private fun DrawScope.drawLoupe(image: ImageBitmap, t: Frame, quad: Quad, corner: Int, left: Boolean) {
    val side = 144.dp.toPx()
    val gap = 12.dp.toPx()
    val origin = Offset(if (left) gap else size.width - gap - side, gap)
    val middle = origin + Offset(side / 2, side / 2)
    val zoom = t.inner.scale * LOUPE_ZOOM
    val focus = Offset(quad.corners[corner].x * image.width, quad.corners[corner].y * image.height)
    fun place(p: Vec2) = middle + (Offset(p.x * image.width, p.y * image.height) - focus) * zoom

    val border = 3.dp.toPx()
    val ink = 1.5.dp.toPx()
    drawRect(ScanniColors.cameraInk, origin - Offset(border + ink, border + ink), Size(side + 2 * (border + ink), side + 2 * (border + ink)))
    drawRect(Color.White, origin - Offset(border, border), Size(side + 2 * border, side + 2 * border))
    clipRect(origin.x, origin.y, origin.x + side, origin.y + side) {
        drawRect(ScanniColors.cameraInk, origin, Size(side, side))
        val topLeft = middle - focus * zoom
        drawImage(
            image,
            dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
            dstSize = IntSize((image.width * zoom).roundToInt(), (image.height * zoom).roundToInt()),
        )
        for (other in intArrayOf((corner + 1) % 4, (corner + 3) % 4)) {
            drawLine(ScanniColors.foundCasing, middle, place(quad.corners[other]), 5.dp.toPx())
            drawLine(ScanniColors.found, middle, place(quad.corners[other]), 2.dp.toPx())
        }
        val arm = 11.dp.toPx()
        drawLine(Color.White, middle - Offset(arm, 0f), middle + Offset(arm, 0f), 1.5.dp.toPx())
        drawLine(Color.White, middle - Offset(0f, arm), middle + Offset(0f, arm), 1.5.dp.toPx())
    }
}

private const val EDITOR_IMAGE_SIZE = 1600
private const val LOUPE_ZOOM = 2.4f

/** Fraction of the photo within which a dragged corner jumps to the found one. */
private const val SNAP_RADIUS = 0.02f

/** The photo turned the way the user sees it, or null when it cannot be read. */
private suspend fun loadPhoto(path: String, turn: Int): ImageBitmap? = withContext(Dispatchers.Default) {
    runCatching {
        val upright = ImageIo.decodeOriented(path, EDITOR_IMAGE_SIZE)
        val turned = if (turn == 0) {
            upright
        } else {
            val matrix = Matrix().apply { postRotate(turn.toFloat()) }
            Bitmap.createBitmap(upright, 0, 0, upright.width, upright.height, matrix, true)
        }
        turned.asImageBitmap()
    }.getOrNull()
}
