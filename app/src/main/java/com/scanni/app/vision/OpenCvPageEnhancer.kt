package com.scanni.app.vision

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.scanni.app.core.geometry.PageAspect
import com.scanni.app.core.geometry.Quad
import com.scanni.app.core.image.ImageIo
import com.scanni.app.domain.model.ScanFilter
import com.scanni.app.domain.processing.PageProcessor
import java.util.ArrayList
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Renders final page images: perspective-corrects the detected quad, applies the
 * chosen enhancement filter and the user's rotation. Falls back to simple
 * Android ColorMatrix filters when the OpenCV native library is unavailable.
 */
class OpenCvPageEnhancer : PageProcessor {

    override suspend fun render(
        originalPath: String,
        quad: Quad?,
        rotationDeg: Int,
        filter: ScanFilter,
        maxDimension: Int,
    ): Bitmap = withContext(Dispatchers.Default) {
        VisionRuntime.init()
        if (!VisionRuntime.isAvailable) {
            val source = ImageIo.decodeOriented(originalPath, maxDimension)
            return@withContext renderFallback(source, rotationDeg, filter)
        }

        var current = flatPage(originalPath, quad, maxDimension)
        try {
            coroutineContext.ensureActive()
            current = current.replacedBy { applyFilter(it, filter) }
            coroutineContext.ensureActive()
            when (((rotationDeg % 360) + 360) % 360) {
                90 -> current = current.replacedBy { m -> Mat().also { Core.rotate(m, it, Core.ROTATE_90_CLOCKWISE) } }
                180 -> current = current.replacedBy { m -> Mat().also { Core.rotate(m, it, Core.ROTATE_180) } }
                270 -> current = current.replacedBy { m -> Mat().also { Core.rotate(m, it, Core.ROTATE_90_COUNTERCLOCKWISE) } }
            }

            val output = Bitmap.createBitmap(current.cols(), current.rows(), Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(current, output)
            output
        } finally {
            current.release()
        }
    }

    // --- Flat page (decoded + perspective-corrected, before any filter) ---

    private data class FlatKey(val path: String, val quad: Quad?)

    /**
     * Recently flattened pages at preview size. Trying filters or rotating only
     * changes what happens after this step, so it need not decode the photo again.
     */
    private val flatCache = object : LinkedHashMap<FlatKey, Mat>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<FlatKey, Mat>): Boolean {
            if (size <= FLAT_CACHE_PAGES) return false
            eldest.value.release()
            return true
        }
    }
    private val flatMutex = Mutex()

    /** @return a Mat owned by the caller. */
    private suspend fun flatPage(path: String, quad: Quad?, maxDimension: Int): Mat {
        if (maxDimension > PageProcessor.PREVIEW_SIZE) return flatten(path, quad, maxDimension)
        return flatMutex.withLock {
            val cached = flatCache.getOrPut(FlatKey(path, quad)) {
                flatten(path, quad, PageProcessor.PREVIEW_SIZE)
            }
            val longest = max(cached.cols(), cached.rows())
            if (longest <= maxDimension) {
                cached.clone()
            } else {
                val scale = maxDimension.toDouble() / longest
                Mat().also { Imgproc.resize(cached, it, Size(), scale, scale, Imgproc.INTER_AREA) }
            }
        }
    }

    /**
     * Decodes only as much of the photo as the crop needs. A card filling a third
     * of the frame is read at full resolution instead of being shrunk with the
     * rest of the picture first.
     */
    private fun flatten(path: String, quad: Quad?, maxDimension: Int): Mat {
        val crop = quad?.takeIf { it != Quad.FULL }
        val (fullW, fullH) = ImageIo.orientedSize(path)
        val fullLongest = max(fullW, fullH)
        val decodeSize = if (crop == null) {
            maxDimension
        } else {
            val cropLongest = (0 until 4).maxOf { i ->
                val a = crop.corners[i]
                val b = crop.corners[(i + 1) % 4]
                hypot((a.x - b.x) * fullW, (a.y - b.y) * fullH)
            }.coerceAtLeast(1f)
            val needed = fullLongest * (maxDimension / cropLongest)
            needed.roundToInt().coerceIn(maxDimension, max(maxDimension, MAX_DECODE))
        }
        val source = ImageIo.decodeOriented(path, decodeSize)
        val src = Mat()
        Utils.bitmapToMat(source, src)
        source.recycle()
        return if (crop == null) src else src.replacedBy { warp(it, crop, maxDimension, ImageIo.focalRatio(path)) }
    }

    /** Applies [transform] and releases the receiver when a new Mat was produced. */
    private inline fun Mat.replacedBy(transform: (Mat) -> Mat): Mat {
        val result = transform(this)
        if (result !== this) release()
        return result
    }

    // --- Perspective correction ---

    private fun warp(src: Mat, quad: Quad, maxDimension: Int, focal: Double?): Mat {
        val w = src.cols().toFloat()
        val h = src.rows().toFloat()
        val tl = Point((quad.topLeft.x * w).toDouble(), (quad.topLeft.y * h).toDouble())
        val tr = Point((quad.topRight.x * w).toDouble(), (quad.topRight.y * h).toDouble())
        val br = Point((quad.bottomRight.x * w).toDouble(), (quad.bottomRight.y * h).toDouble())
        val bl = Point((quad.bottomLeft.x * w).toDouble(), (quad.bottomLeft.y * h).toDouble())

        // Longest opposite edges keep the detail; the recovered paper ratio then
        // stretches whichever side perspective had foreshortened.
        var outWidth = max(distance(tl, tr), distance(bl, br))
        var outHeight = max(distance(tl, bl), distance(tr, br))
        PageAspect.estimate(quad, src.cols(), src.rows(), focal)?.let { ratio ->
            if (outWidth / outHeight < ratio) outWidth = outHeight * ratio else outHeight = outWidth / ratio
        }
        val fit = min(1f, maxDimension / max(outWidth, outHeight))
        val outW = (outWidth * fit).roundToInt().coerceAtLeast(16)
        val outH = (outHeight * fit).roundToInt().coerceAtLeast(16)

        val srcPoints = MatOfPoint2f(tl, tr, br, bl)
        val dstPoints = MatOfPoint2f(
            Point(0.0, 0.0),
            Point(outW - 1.0, 0.0),
            Point(outW - 1.0, outH - 1.0),
            Point(0.0, outH - 1.0),
        )
        val transform = Imgproc.getPerspectiveTransform(srcPoints, dstPoints)
        val warped = Mat()
        Imgproc.warpPerspective(
            src,
            warped,
            transform,
            Size(outW.toDouble(), outH.toDouble()),
            Imgproc.INTER_LINEAR,
        )
        srcPoints.release()
        dstPoints.release()
        transform.release()
        return warped
    }

    private fun distance(a: Point, b: Point): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy).toFloat()
    }

    // --- Filters (input/output RGBA) ---

    internal fun applyFilter(src: Mat, filter: ScanFilter): Mat = when (filter) {
        ScanFilter.ORIGINAL -> src
        ScanFilter.AUTO -> magicColor(src)
        ScanFilter.GRAYSCALE -> grayscale(src)
        ScanFilter.BLACK_WHITE -> blackAndWhite(src)
        ScanFilter.WHITEBOARD -> whiteboard(src)
        ScanFilter.PHOTO -> photo(src)
    }

    /**
     * Clean paper look. One lighting map, estimated at a fixed working size, is
     * divided out of all channels equally: shadows go, colours stay, and a filter
     * thumbnail looks like the saved page.
     */
    private fun magicColor(src: Mat): Mat {
        val rgb = Mat()
        Imgproc.cvtColor(src, rgb, Imgproc.COLOR_RGBA2RGB)
        val even = evenLight(rgb, target = 240.0)
        rgb.release()
        stretch(even, black = 20.0, white = 235.0)
        return finish(even, sharpen = 0.3)
    }

    private fun grayscale(src: Mat): Mat {
        val gray = Mat()
        Imgproc.cvtColor(src, gray, Imgproc.COLOR_RGBA2GRAY)
        val light = lighting(src, gray)
        Core.divide(gray, light, gray, 240.0)
        light.release()
        stretch(gray, black = 14.0, white = 238.0)
        val out = Mat()
        Imgproc.cvtColor(gray, out, Imgproc.COLOR_GRAY2RGBA)
        gray.release()
        return out
    }

    /** Sauvola threshold on evenly lit gray: follows faint pencil without speckling the paper. */
    private fun blackAndWhite(src: Mat): Mat {
        val gray = Mat()
        Imgproc.cvtColor(src, gray, Imgproc.COLOR_RGBA2GRAY)
        val light = lighting(src, gray)
        Core.divide(gray, light, gray, 245.0)
        light.release()

        val small = Mat()
        val scale = min(1.0, 1000.0 / max(gray.cols(), gray.rows()))
        Imgproc.resize(gray, small, Size(), scale, scale, Imgproc.INTER_AREA)
        small.convertTo(small, CvType.CV_32F)
        val window = Size(17.0, 17.0)
        val mean = Mat()
        val meanSq = Mat()
        Imgproc.boxFilter(small, mean, CvType.CV_32F, window)
        Imgproc.sqrBoxFilter(small, meanSq, CvType.CV_32F, window)
        small.release()
        val deviation = Mat()
        val squared = Mat()
        Core.multiply(mean, mean, squared)
        Core.subtract(meanSq, squared, deviation)
        Core.max(deviation, Scalar(0.0), deviation)
        Core.sqrt(deviation, deviation)
        // T = mean * (1 + k * (deviation / 128 - 1)), k = 0.2
        deviation.convertTo(deviation, CvType.CV_32F, 0.2 / 128.0, 0.8)
        Core.multiply(mean, deviation, mean)
        mean.convertTo(mean, CvType.CV_8U)
        val threshold = Mat()
        Imgproc.resize(mean, threshold, gray.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
        val binary = Mat()
        Core.compare(gray, threshold, binary, Core.CMP_GT)
        val out = Mat()
        Imgproc.cvtColor(binary, out, Imgproc.COLOR_GRAY2RGBA)
        listOf(gray, mean, meanSq, squared, deviation, threshold, binary).forEach { it.release() }
        return out
    }

    private fun whiteboard(src: Mat): Mat {
        val rgb = Mat()
        Imgproc.cvtColor(src, rgb, Imgproc.COLOR_RGBA2RGB)
        val even = evenLight(rgb, target = 250.0)
        rgb.release()
        stretch(even, black = 10.0, white = 232.0)
        // Marker ink is thin and pale after evening out: bring its colour back.
        val hsv = Mat()
        Imgproc.cvtColor(even, hsv, Imgproc.COLOR_RGB2HSV)
        val channels = ArrayList<Mat>(3)
        Core.split(hsv, channels)
        try {
            channels[1].convertTo(channels[1], -1, 1.5, 0.0)
            Core.merge(channels, hsv)
        } finally {
            channels.forEach { it.release() }
        }
        Imgproc.cvtColor(hsv, even, Imgproc.COLOR_HSV2RGB)
        hsv.release()
        return finish(even, sharpen = 0.3)
    }

    private fun photo(src: Mat): Mat {
        val rgb = Mat()
        Imgproc.cvtColor(src, rgb, Imgproc.COLOR_RGBA2RGB)
        rgb.convertTo(rgb, -1, 1.07, -6.0)
        val sharpened = unsharp(rgb, amount = 0.25)
        rgb.release()
        val out = Mat()
        Imgproc.cvtColor(sharpened, out, Imgproc.COLOR_RGB2RGBA)
        sharpened.release()
        return out
    }

    /** Divides uneven lighting out of [rgb] and neutralises the paper's colour cast a little. */
    private fun evenLight(rgb: Mat, target: Double): Mat {
        val gray = Mat()
        Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
        val light = lighting(rgb, gray)
        val tone = paperTone(rgb, gray, light)
        val neutral = (tone[0] + tone[1] + tone[2]) / 3
        gray.release()

        val channels = ArrayList<Mat>(3)
        Core.split(rgb, channels)
        try {
            channels.forEachIndexed { c, channel ->
                // Bounded, so coloured paper keeps its tint.
                val balance = if (tone[c] > 1) (neutral / tone[c]).coerceIn(0.85, 1.2) else 1.0
                Core.divide(channel, light, channel, target * balance)
            }
            return Mat().also { Core.merge(channels, it) }
        } finally {
            channels.forEach { it.release() }
            light.release()
        }
    }

    /** Average colour of the bright, paper-like pixels. */
    private fun paperTone(color: Mat, gray: Mat, light: Mat): DoubleArray {
        val limit = Mat()
        light.convertTo(limit, -1, 0.9, 0.0)
        val paper = Mat()
        Core.compare(gray, limit, paper, Core.CMP_GE)
        val tone = Core.mean(color, paper).`val`
        limit.release()
        paper.release()
        return tone
    }

    /**
     * Brightness of the bare paper everywhere on the page, same size as [gray].
     * A strongly coloured cover is not badly lit paper: its light is taken as even,
     * or its dark parts would be bleached in patches.
     */
    private fun lighting(color: Mat, gray: Mat): Mat {
        val small = Mat()
        val scale = min(1.0, LIGHT_SIZE / max(gray.cols(), gray.rows()))
        Imgproc.resize(gray, small, Size(), scale, scale, Imgproc.INTER_AREA)
        val k = oddAtLeast((max(small.cols(), small.rows()) * 0.05).roundToInt(), 5).toDouble()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(k, k))
        val closed = Mat()
        Imgproc.morphologyEx(small, closed, Imgproc.MORPH_CLOSE, kernel)
        kernel.release()

        // A page that is mostly dark or pictorial has no paper to measure: go easy.
        val dark = Mat()
        val limit = Mat()
        closed.convertTo(limit, -1, 0.6, 0.0)
        Core.compare(small, limit, dark, Core.CMP_LT)
        val inked = Core.countNonZero(dark).toDouble() / (small.rows() * small.cols())
        if (inked > 0.35) closed.convertTo(closed, -1, 0.4, 144.0)
        listOf(dark, limit, small).forEach { it.release() }

        Imgproc.GaussianBlur(closed, closed, Size(k, k), 0.0)
        Core.max(closed, Scalar(24.0), closed)
        val smallColor = Mat()
        val smallGray = Mat()
        Imgproc.resize(color, smallColor, closed.size(), 0.0, 0.0, Imgproc.INTER_AREA)
        Imgproc.resize(gray, smallGray, closed.size(), 0.0, 0.0, Imgproc.INTER_AREA)
        val tone = paperTone(smallColor, smallGray, closed)
        smallColor.release()
        smallGray.release()
        val high = maxOf(tone[0], tone[1], tone[2])
        val saturation = if (high > 1) 1 - minOf(tone[0], tone[1], tone[2]) / high else 0.0
        val cover = ((saturation - TINTED) / (COLOURED - TINTED)).coerceIn(0.0, 1.0)
        if (cover > 0) closed.convertTo(closed, -1, 1 - cover, cover * EVEN_LIGHT)

        val full = Mat()
        Imgproc.resize(closed, full, gray.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
        closed.release()
        return full
    }

    private fun stretch(mat: Mat, black: Double, white: Double) {
        val gain = 255.0 / (white - black)
        mat.convertTo(mat, -1, gain, -black * gain)
    }

    /** Sharpens, converts to RGBA and releases [rgb]. */
    private fun finish(rgb: Mat, sharpen: Double): Mat {
        val sharp = unsharp(rgb, sharpen)
        rgb.release()
        val out = Mat()
        Imgproc.cvtColor(sharp, out, Imgproc.COLOR_RGB2RGBA)
        sharp.release()
        return out
    }

    private fun unsharp(src: Mat, amount: Double): Mat {
        val blurred = Mat()
        Imgproc.GaussianBlur(src, blurred, Size(0.0, 0.0), 1.2)
        val sharpened = Mat()
        Core.addWeighted(src, 1.0 + amount, blurred, -amount, 0.0, sharpened)
        blurred.release()
        return sharpened
    }

    private fun oddAtLeast(value: Int, minimum: Int): Int {
        val v = max(value, minimum)
        return if (v % 2 == 1) v else v + 1
    }

    // --- Fallback without OpenCV ---

    private fun renderFallback(source: Bitmap, rotationDeg: Int, filter: ScanFilter): Bitmap {
        val rotated = ImageIo.rotate(source, rotationDeg)
        val matrix = when (filter) {
            ScanFilter.GRAYSCALE, ScanFilter.BLACK_WHITE -> ColorMatrix().apply {
                setSaturation(0f)
                if (filter == ScanFilter.BLACK_WHITE) postConcat(contrastMatrix(1.6f))
            }
            ScanFilter.AUTO, ScanFilter.WHITEBOARD, ScanFilter.PHOTO -> contrastColorMatrix(1.12f)
            ScanFilter.ORIGINAL -> return rotated
        }
        val output = Bitmap.createBitmap(rotated.width, rotated.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(rotated, 0f, 0f, paint)
        rotated.recycle()
        return output
    }

    private fun contrastColorMatrix(contrast: Float): ColorMatrix = contrastMatrix(contrast)

    private fun contrastMatrix(contrast: Float): ColorMatrix {
        val translate = (1f - contrast) * 128f
        return ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
    }

    private companion object {
        /** Preview-size pages kept flattened (about 6 MB each). */
        const val FLAT_CACHE_PAGES = 3

        /** Decode ceiling on the long side: a 12 MP photo, 48 MB as ARGB. */
        const val MAX_DECODE = 4096

        const val LIGHT_SIZE = 512.0

        /** Paper colour strength: up to [TINTED] is coloured paper, from [COLOURED] a printed cover. */
        const val TINTED = 0.5
        const val COLOURED = 0.65
        const val EVEN_LIGHT = 225.0
    }
}
