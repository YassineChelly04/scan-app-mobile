package com.scanni.app.core.geometry

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Recovers the true width/height ratio of a flat rectangle from its perspective
 * image, so a page shot at an angle comes out with the proportions of the paper.
 *
 * Method: Zhang & He, "Whiteboard Scanning and Image Enhancement". The corner
 * geometry gives the camera's focal length; when the view is too close to
 * head-on for that to be reliable, a typical phone main camera is assumed.
 */
object PageAspect {

    /** Focal length of a ~26mm-equivalent phone camera, in units of the long image side. */
    private const val TYPICAL_FOCAL = 0.76
    private const val MIN_FOCAL = 0.55
    private const val MAX_FOCAL = 1.8
    private const val SNAP_TOLERANCE = 0.02

    /** Long/short side of A-series paper, US Letter, US Legal and ID-1 cards. */
    private val STANDARD = doubleArrayOf(1.4142, 1.2941, 1.6471, 1.5858)

    /**
     * @param knownFocal focal length in units of the long image side, when the photo
     *   states it; more accurate than solving for it from noisy corners
     * @return width / height of the real page, or null for a degenerate quad
     */
    fun estimate(quad: Quad, imageWidth: Int, imageHeight: Int, knownFocal: Double? = null): Float? {
        val w = imageWidth.toDouble()
        val h = imageHeight.toDouble()
        val long = max(w, h)
        if (long <= 0 || !quad.isConvex()) return null

        // Units of the long image side, origin at the principal point.
        fun p(v: Vec2) = doubleArrayOf((v.x * w - w / 2) / long, (v.y * h - h / 2) / long, 1.0)
        val m1 = p(quad.topLeft)
        val m2 = p(quad.topRight)
        val m3 = p(quad.bottomLeft)
        val m4 = p(quad.bottomRight)

        val d2 = dot(cross(m2, m4), m3)
        val d3 = dot(cross(m3, m4), m2)
        if (abs(d2) < 1e-9 || abs(d3) < 1e-9) return null
        val k2 = dot(cross(m1, m4), m3) / d2
        val k3 = dot(cross(m1, m4), m2) / d3
        val n2 = DoubleArray(3) { k2 * m2[it] - m1[it] }
        val n3 = DoubleArray(3) { k3 * m3[it] - m1[it] }

        val denominator = n2[2] * n3[2]
        val solved = if (abs(denominator) > 1e-4) {
            -(n2[0] * n3[0] + n2[1] * n3[1]) / denominator
        } else {
            Double.NaN
        }
        val f2 = if (knownFocal != null && knownFocal in MIN_FOCAL..MAX_FOCAL) {
            knownFocal * knownFocal
        } else if (solved in MIN_FOCAL * MIN_FOCAL..MAX_FOCAL * MAX_FOCAL) {
            solved
        } else {
            TYPICAL_FOCAL * TYPICAL_FOCAL
        }

        val across = (n2[0] * n2[0] + n2[1] * n2[1]) / f2 + n2[2] * n2[2]
        val down = (n3[0] * n3[0] + n3[1] * n3[1]) / f2 + n3[2] * n3[2]
        if (across <= 0 || down <= 0) return null
        val ratio = sqrt(across / down)
        return if (ratio.isFinite() && ratio in 0.05..20.0) snap(ratio).toFloat() else null
    }

    /** Pulls a near-standard ratio onto the exact paper size; everything else is left alone. */
    private fun snap(ratio: Double): Double {
        val longOverShort = if (ratio >= 1) ratio else 1 / ratio
        val match = STANDARD.minBy { abs(it - longOverShort) }
        if (abs(match - longOverShort) / match > SNAP_TOLERANCE) return ratio
        return if (ratio >= 1) match else 1 / match
    }

    private fun cross(a: DoubleArray, b: DoubleArray) = doubleArrayOf(
        a[1] * b[2] - a[2] * b[1],
        a[2] * b[0] - a[0] * b[2],
        a[0] * b[1] - a[1] * b[0],
    )

    private fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
}
