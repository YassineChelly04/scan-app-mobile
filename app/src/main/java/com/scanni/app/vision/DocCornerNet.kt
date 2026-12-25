package com.scanni.app.vision

import com.scanni.app.core.geometry.Quad
import com.scanni.app.core.geometry.Vec2
import kotlin.math.exp
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.dnn.Dnn
import org.opencv.dnn.Net
import org.opencv.imgproc.Imgproc

/**
 * Finds the four corners of a page with a small bundled network (DocCornerNet
 * LEAN, 1.8 MB). It understands what a page looks like, so a finger, a folded
 * corner or a bigger rectangle behind the page does not confuse it; the exact
 * edge position is left to [QuadRefiner].
 *
 * An OpenCV [Net] must not be shared between threads, hence the lock.
 */
class DocCornerNet(modelBytes: ByteArray) {

    class Prediction(val quad: Quad, val probability: Float)

    private val net: Net = MatOfByte(*modelBytes).let { bytes ->
        try {
            Dnn.readNetFromONNX(bytes)
        } finally {
            bytes.release()
        }
    }
    private val resized = Mat()
    private val input = Mat()
    private val values = FloatArray(8)
    private val logit = FloatArray(1)

    /** @param rgb 8-bit, 3-channel, display-oriented image of any size */
    @Synchronized
    fun predict(rgb: Mat): Prediction? {
        Imgproc.resize(rgb, resized, Size(SIDE.toDouble(), SIDE.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
        resized.convertTo(input, CvType.CV_32FC3, 1.0 / 255.0)
        Core.subtract(input, MEAN, input)
        Core.divide(input, STD, input)

        val blob = input.reshape(1, intArrayOf(1, SIDE, SIDE, 3))
        val outputs = ArrayList<Mat>(2)
        try {
            // Unnamed on purpose: OpenCV does not know this model's input by name.
            net.setInput(blob)
            net.forward(outputs, listOf("coords", "score_logit"))
            if (outputs.size < 2) return null
            // Outputs are 2D [1, n] matrices.
            outputs[0].get(0, 0, values)
            outputs[1].get(0, 0, logit)
        } finally {
            blob.release()
            outputs.forEach { it.release() }
        }
        if (values.any { !it.isFinite() } || !logit[0].isFinite()) return null

        val quad = Quad(
            topLeft = Vec2(values[0], values[1]),
            topRight = Vec2(values[2], values[3]),
            bottomRight = Vec2(values[4], values[5]),
            bottomLeft = Vec2(values[6], values[7]),
        ).clamped()
        // The network names corners by the paper's own top; the app needs them by
        // position on screen, or a page seen upside down would come out mirrored.
        val ordered = Quad.fromUnordered(quad.corners)
        if (!ordered.isConvex()) return null
        return Prediction(ordered, 1f / (1f + exp(-logit[0])))
    }

    private companion object {
        const val SIDE = 224
        val MEAN = Scalar(0.485, 0.456, 0.406)
        val STD = Scalar(0.229, 0.224, 0.225)
    }
}
