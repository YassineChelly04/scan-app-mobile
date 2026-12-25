package com.scanni.app.vision

import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.scanni.app.core.geometry.Quad
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** What one camera frame says about the page in view. */
class FrameReading(
    val detection: Detection?,
    /** Display-oriented frame size, for mapping the outline onto the preview. */
    val width: Int,
    val height: Int,
    val timestampMs: Long,
    /** Mean brightness 0..255 of the page, or of the whole frame without one. */
    val brightness: Float,
    /** Focus measure of the page; only comparable with other frames of the same page. */
    val sharpness: Float,
    /** 32x32 brightness thumbnail of the flattened page. */
    val look: FloatArray?,
)

/**
 * Runs page detection on camera frames. Expects RGBA analysis output. Frames are
 * shrunk before being rotated, and all buffers are reused: this runs many times a
 * second on one thread.
 */
class CameraFrameAnalyzer(
    private val detector: DocumentDetector,
    private val isEnabled: () -> Boolean,
    private val isTracking: () -> Boolean,
    private val minAreaFraction: () -> Float,
    private val onReading: (FrameReading) -> Unit,
) : ImageAnalysis.Analyzer {

    private var lastReadAt = Long.MIN_VALUE / 2
    private val small = Mat()
    private val oriented = Mat()
    private val rgb = Mat()
    private val flat = Mat()
    private val gray = Mat()
    private val laplacian = Mat()
    private val thumb = Mat()
    private val thumbFloat = Mat()

    override fun analyze(image: ImageProxy) {
        try {
            if (!VisionRuntime.isAvailable) return
            // A steady pace instead of every frame: the outline is smoothed anyway,
            // and the phone stays cool through a long scan.
            val now = image.imageInfo.timestamp / 1_000_000
            if (now - lastReadAt in 0 until if (isTracking()) TRACKING_GAP_MS else SEARCHING_GAP_MS) return
            lastReadAt = now
            onReading(read(image))
        } catch (t: Throwable) {
            Log.w(TAG, "frame analysis failed", t)
        } finally {
            image.close()
        }
    }

    private fun read(image: ImageProxy): FrameReading {
        val plane = image.planes[0]
        plane.buffer.rewind()
        val frame = Mat(image.height, image.width, CvType.CV_8UC4, plane.buffer, plane.rowStride.toLong())
        try {
            val scale = WORK_SIZE / maxOf(image.width, image.height)
            if (scale < 1.0) {
                Imgproc.resize(frame, small, Size(), scale, scale, Imgproc.INTER_AREA)
            } else {
                frame.copyTo(small)
            }
        } finally {
            frame.release()
        }
        val turn = when (image.imageInfo.rotationDegrees) {
            90 -> Core.ROTATE_90_CLOCKWISE
            180 -> Core.ROTATE_180
            270 -> Core.ROTATE_90_COUNTERCLOCKWISE
            else -> -1
        }
        if (turn >= 0) Core.rotate(small, oriented, turn) else small.copyTo(oriented)
        Imgproc.cvtColor(oriented, rgb, Imgproc.COLOR_RGBA2RGB)

        val detection = if (isEnabled()) {
            detector.detectLive(rgb, minAreaFraction(), isTracking())
        } else {
            null
        }
        val timestamp = image.imageInfo.timestamp / 1_000_000
        if (detection == null) {
            val mean = Core.mean(rgb)
            val brightness = (0.299 * mean.`val`[0] + 0.587 * mean.`val`[1] + 0.114 * mean.`val`[2]).toFloat()
            return FrameReading(null, rgb.cols(), rgb.rows(), timestamp, brightness, 0f, null)
        }
        flatten(detection.quad)
        return FrameReading(
            detection, rgb.cols(), rgb.rows(), timestamp,
            brightness = Core.mean(gray).`val`[0].toFloat(),
            sharpness = sharpness(),
            look = look(),
        )
    }

    private fun flatten(quad: Quad) {
        val w = rgb.cols().toDouble()
        val h = rgb.rows().toDouble()
        val from = MatOfPoint2f(*quad.corners.map { Point(it.x * w, it.y * h) }.toTypedArray())
        val s = FLAT_SIZE - 1.0
        val to = MatOfPoint2f(Point(0.0, 0.0), Point(s, 0.0), Point(s, s), Point(0.0, s))
        val m = Imgproc.getPerspectiveTransform(from, to)
        Imgproc.warpPerspective(rgb, flat, m, Size(FLAT_SIZE, FLAT_SIZE), Imgproc.INTER_LINEAR)
        Imgproc.cvtColor(flat, gray, Imgproc.COLOR_RGB2GRAY)
        from.release()
        to.release()
        m.release()
    }

    private fun sharpness(): Float {
        Imgproc.Laplacian(gray, laplacian, CvType.CV_16S)
        val mean = MatOfDouble()
        val deviation = MatOfDouble()
        Core.meanStdDev(laplacian, mean, deviation)
        val d = deviation.toArray().firstOrNull() ?: 0.0
        mean.release()
        deviation.release()
        return (d * d).toFloat()
    }

    private fun look(): FloatArray {
        Imgproc.resize(gray, thumb, Size(32.0, 32.0), 0.0, 0.0, Imgproc.INTER_AREA)
        thumb.convertTo(thumbFloat, CvType.CV_32F)
        return FloatArray(32 * 32).also { thumbFloat.get(0, 0, it) }
    }

    private companion object {
        const val TAG = "CameraFrameAnalyzer"
        const val TRACKING_GAP_MS = 60L
        const val SEARCHING_GAP_MS = 120L
        const val WORK_SIZE = 720.0
        const val FLAT_SIZE = 256.0
    }
}
