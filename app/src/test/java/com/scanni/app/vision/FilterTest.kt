package com.scanni.app.vision

import com.scanni.app.domain.model.ScanFilter
import nu.pattern.OpenCV
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

class FilterTest {

    private val enhancer = OpenCvPageEnhancer()

    @Test
    fun `a dark blue cover stays dark blue`() {
        val cover = shaded(Scalar(30.0, 80.0, 150.0, 255.0), from = 1.0, to = 0.45)
        Imgproc.putText(cover, "FORUM", Point(150.0, 500.0), Imgproc.FONT_HERSHEY_SIMPLEX, 4.0, Scalar(240.0, 240.0, 240.0, 255.0), 14)
        val clean = enhancer.applyFilter(cover, ScanFilter.AUTO)
        for (y in listOf(60, 400, 720)) {
            val before = colour(cover, y)
            val after = colour(clean, y)
            assertTrue("bleached at $y: ${before.toList()} -> ${after.toList()}", after[0] < 90 && after[1] < 130)
            assertTrue("not blue at $y", after[2] > after[0] + 30)
        }
    }

    @Test
    fun `a shadow on white or yellow paper still goes away`() {
        for (paper in listOf(Scalar(225.0, 222.0, 215.0, 255.0), Scalar(235.0, 215.0, 130.0, 255.0))) {
            val page = shaded(paper, from = 1.0, to = 0.5)
            val clean = enhancer.applyFilter(page, ScanFilter.AUTO)
            val bright = colour(clean, 60)
            val shadowed = colour(clean, 720)
            assertTrue("red ${bright[0]} vs ${shadowed[0]}", bright[0] > 225 && shadowed[0] > 225)
        }
    }

    private fun shaded(paper: Scalar, from: Double, to: Double): Mat {
        val m = Mat(800, 800, CvType.CV_8UC4)
        for (y in 0 until 800) {
            val k = from + (to - from) * y / 799.0
            Imgproc.line(m, Point(0.0, y.toDouble()), Point(799.0, y.toDouble()), Scalar(paper.`val`[0] * k, paper.`val`[1] * k, paper.`val`[2] * k, 255.0))
        }
        return m
    }

    private fun colour(m: Mat, y: Int): DoubleArray = Core.mean(Mat(m, Rect(20, y, 60, 20))).`val`

    companion object {
        @BeforeClass
        @JvmStatic
        fun loadNatives() {
            OpenCV.loadLocally()
        }
    }
}
