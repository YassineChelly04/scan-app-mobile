package com.scanni.app.vision

import android.graphics.Bitmap
import android.util.Log
import com.scanni.app.core.geometry.Quad
import com.scanni.app.core.geometry.QuadRefiner
import com.scanni.app.core.geometry.overlap
import com.scanni.app.core.image.ImageIo
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** @param confidence 0..1; below [SURE] the crop deserves a look from the user */
data class Detection(val quad: Quad, val confidence: Float) {
    val isSure: Boolean get() = confidence >= SURE

    companion object {
        /** From DetectorBenchmark: above this about 1 crop in 80 is wrong. */
        const val SURE = 0.85f
    }
}

/**
 * Finds the page in a picture: [DocCornerNet] locates it, [QuadRefiner] puts the
 * outline exactly on the paper edge, and [ContourDetector] steps in when the
 * network is unsure or could not be loaded.
 */
class DocumentDetector(private val loadModel: () -> ByteArray?) {

    private val contours = ContourDetector()
    private val refiner = QuadRefiner()
    private val network: DocCornerNet? by lazy {
        runCatching { loadModel()?.let(::DocCornerNet) }
            .onFailure { Log.e(TAG, "corner network unavailable, using contours only", it) }
            .getOrNull()
    }

    /** Loads and runs the network once so the first camera frame is not slow. */
    fun warmUp() {
        if (!VisionRuntime.isAvailable) return
        val blank = Mat.zeros(64, 64, CvType.CV_8UC3)
        runCatching { network?.predict(blank) }
        blank.release()
    }

    /** Live path: one candidate, refined once. [rgb] is display-oriented. */
    fun detectLive(rgb: Mat, minAreaFraction: Float, tracking: Boolean): Detection? {
        if (!VisionRuntime.isAvailable || rgb.empty()) return null
        val pixels = pixelsOf(rgb, LIVE_SIZE)
        // Easier to keep a page than to find one, so the outline does not flicker.
        val threshold = if (tracking) KEEP else FIND
        network?.predict(rgb)?.let { p ->
            if (p.probability >= threshold && p.quad.area() >= minAreaFraction) {
                val r = refineOnce(pixels, p.quad)
                return Detection(r.quad, confidence(r, p.probability))
            }
        }
        return fromContours(rgb, pixels, minAreaFraction)
    }

    /**
     * Captured or imported photo: every candidate is refined and the one with the
     * best visible outline wins. [live] is what the user saw when the shutter fired.
     */
    fun detectStill(rgb: Mat, minAreaFraction: Float, live: Quad? = null): Detection? {
        if (!VisionRuntime.isAvailable || rgb.empty()) return null
        val pixels = pixelsOf(rgb, STILL_SIZE)
        val candidates = ArrayList<Detection>(3)

        network?.predict(rgb)?.let { p ->
            if (p.probability >= KEEP && p.quad.area() >= minAreaFraction * 0.8f) {
                val r = refineTwice(pixels, p.quad)
                candidates += Detection(r.quad, confidence(r, p.probability))
            }
        }
        if (live != null) {
            val r = refineTwice(pixels, live)
            candidates += Detection(r.quad, confidence(r, LIVE_TRUST))
        }
        if (candidates.none { it.isSure }) {
            fromContours(rgb, pixels, minAreaFraction)?.let { candidates += it }
        }
        return candidates.maxByOrNull { c ->
            c.confidence + if (live != null) 0.2f * c.quad.overlap(live) else 0f
        }
    }

    fun detectStill(bitmap: Bitmap, minAreaFraction: Float, live: Quad? = null): Detection? {
        if (!VisionRuntime.isAvailable) return null
        val rgba = Mat()
        val rgb = Mat()
        return try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            detectStill(rgb, minAreaFraction, live)
        } finally {
            rgba.release()
            rgb.release()
        }
    }

    /** "Find edges" in the crop editor. */
    suspend fun detectFile(
        path: String,
        minAreaFraction: Float = ON_DEMAND_MIN_AREA,
        live: Quad? = null,
    ): Detection? = withContext(Dispatchers.Default) {
        VisionRuntime.init()
        runCatching {
            val bitmap = ImageIo.decodeOriented(path, STILL_SIZE)
            try {
                detectStill(bitmap, minAreaFraction, live)
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()
    }

    /** Searches further out only when the outline does not sit on edges yet. */
    private fun refineOnce(pixels: QuadRefiner.Pixels, quad: Quad): QuadRefiner.Result {
        val near = refiner.refine(pixels, quad)
        if (near.refined && near.support >= WELL_PLACED) return near
        val far = refiner.refine(pixels, quad, QuadRefiner.WIDE_REACH)
        return if (far.refined && far.support > near.support) far else near
    }

    private fun refineTwice(pixels: QuadRefiner.Pixels, quad: Quad): QuadRefiner.Result {
        val first = refineOnce(pixels, quad)
        val second = refiner.refine(pixels, first.quad, reach = 0.008f)
        return if (second.refined) second else first
    }

    private fun fromContours(rgb: Mat, pixels: QuadRefiner.Pixels, minArea: Float): Detection? {
        val gray = Mat()
        val quad = try {
            Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
            contours.detect(gray, minArea)
        } finally {
            gray.release()
        } ?: return null
        val r = refiner.refine(pixels, quad)
        // Contours happily outline table tops and shadows; trust them only when
        // nearly the whole outline sits on a visible edge.
        return if (r.support >= CONTOUR_SUPPORT) Detection(r.quad, 0.5f * r.support) else null
    }

    /** One invisible side is enough to doubt the outline: the page may leave the picture there. */
    private fun confidence(r: QuadRefiner.Result, probability: Float) =
        0.2f * r.support + 0.5f * r.weakest + 0.3f * probability

    private fun pixelsOf(rgb: Mat, longSide: Int): QuadRefiner.Pixels {
        val small = Mat()
        try {
            val scale = longSide.toDouble() / max(rgb.cols(), rgb.rows())
            if (scale < 1.0) {
                Imgproc.resize(rgb, small, Size(), scale, scale, Imgproc.INTER_AREA)
            } else {
                rgb.copyTo(small)
            }
            Imgproc.GaussianBlur(small, small, Size(5.0, 5.0), 0.0)
            val data = ByteArray(small.cols() * small.rows() * small.channels())
            small.get(0, 0, data)
            return QuadRefiner.Pixels(data, small.cols(), small.rows(), small.channels())
        } finally {
            small.release()
        }
    }

    private companion object {
        const val TAG = "DocumentDetector"
        const val FIND = 0.6f
        const val KEEP = 0.4f
        const val WELL_PLACED = 0.85f
        const val LIVE_TRUST = 0.6f
        const val LIVE_SIZE = 720
        const val STILL_SIZE = 1600
        const val CONTOUR_SUPPORT = 0.7f
        const val ON_DEMAND_MIN_AREA = 0.04f
    }
}
