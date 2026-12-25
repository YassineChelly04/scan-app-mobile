package com.scanni.app.vision

import com.scanni.app.core.geometry.Quad
import com.scanni.app.core.geometry.Vec2
import java.util.Random
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Renders photos of paper with a known ground-truth outline, so detector changes
 * can be measured. Synthetic on purpose: it ranks algorithms and catches
 * regressions, it does not replace trying the app on real desks.
 */
object SyntheticScenes {

    enum class Doc(val aspect: Double, val coverage: ClosedFloatingPointRange<Double>) {
        PRINTED(1.414, 0.60..0.88),
        NOTES(1.414, 0.60..0.88),
        RECEIPT(2.9, 0.70..0.90),
        CARD(0.63, 0.35..0.60),
        WHITEBOARD(0.62, 0.70..0.92),
    }

    enum class Surface { DARK, WOOD, WHITE_DESK, PATTERN }

    enum class Trouble { NONE, SHADOW, FINGER, CLUTTER, CUT_OFF, FOLDED_CORNER, LOW_LIGHT }

    class Scene(val rgb: Mat, val truth: Quad?, val name: String)

    const val WIDTH = 720
    const val HEIGHT = 960

    fun render(doc: Doc, surface: Surface, trouble: Trouble, seed: Long): Scene {
        val rnd = Random(seed)
        val img = background(surface, rnd)
        if (trouble == Trouble.CLUTTER) clutter(img, rnd)
        val corners = project(doc, rnd, trouble == Trouble.CUT_OFF)

        // Contact shadow: the main cue separating white paper from a white desk.
        val shadow = Mat.zeros(img.size(), CvType.CV_32F)
        fill(shadow, corners.map { Point(it.x + 5, it.y + 7) }, Scalar(1.0))
        Imgproc.GaussianBlur(shadow, shadow, Size(0.0, 0.0), 7.0)
        multiply(img, shadow, 0.22)

        val page = page(doc, trouble == Trouble.FOLDED_CORNER, rnd)
        composite(img, page, corners, folded = trouble == Trouble.FOLDED_CORNER)

        when (trouble) {
            Trouble.SHADOW -> castShadow(img, rnd)
            Trouble.FINGER -> finger(img, corners, rnd)
            else -> Unit
        }
        finish(img, trouble == Trouble.LOW_LIGHT, rnd)

        val truth = Quad.fromUnordered(
            corners.map { Vec2((it.x / WIDTH).toFloat(), (it.y / HEIGHT).toFloat()) },
        )
        return Scene(img, truth, "$doc/$surface/$trouble")
    }

    /** A surface without any page: whatever is found here is a false alarm. */
    fun empty(surface: Surface, cluttered: Boolean, seed: Long): Scene {
        val rnd = Random(seed)
        val img = background(surface, rnd)
        if (cluttered) clutter(img, rnd)
        finish(img, false, rnd)
        return Scene(img, null, "EMPTY/$surface")
    }

    private fun Random.range(a: Double, b: Double) = a + nextDouble() * (b - a)

    private fun background(surface: Surface, rnd: Random): Mat {
        val base = when (surface) {
            Surface.DARK -> Scalar(48.0, 46.0, 50.0)
            Surface.WOOD -> Scalar(168.0, 122.0, 82.0)
            Surface.WHITE_DESK -> Scalar(214.0, 212.0, 208.0)
            Surface.PATTERN -> Scalar(120.0, 135.0, 150.0)
        }
        val img = Mat(HEIGHT, WIDTH, CvType.CV_8UC3, base)
        when (surface) {
            Surface.WOOD -> repeat(70) {
                val y = rnd.nextInt(HEIGHT).toDouble()
                val k = rnd.range(-26.0, 14.0)
                Imgproc.line(
                    img, Point(0.0, y), Point(WIDTH.toDouble(), y + rnd.range(-25.0, 25.0)),
                    Scalar(168 + k, 122 + k, 82 + k), 1 + rnd.nextInt(4), Imgproc.LINE_AA,
                )
            }
            Surface.PATTERN -> for (y in 0 until HEIGHT step 60) for (x in 0 until WIDTH step 60) {
                if ((x / 60 + y / 60) % 2 == 0) {
                    Imgproc.rectangle(
                        img, Point(x.toDouble(), y.toDouble()), Point(x + 60.0, y + 60.0),
                        Scalar(92.0, 104.0, 122.0), -1,
                    )
                }
            }
            else -> Unit
        }
        return img
    }

    private fun clutter(img: Mat, rnd: Random) {
        // A dark slab (laptop/tablet) and a pen reaching into the frame.
        fill(
            img,
            listOf(Point(-60.0, -40.0), Point(420.0, -60.0), Point(400.0, 190.0), Point(-40.0, 210.0)),
            Scalar(34.0, 34.0, 38.0),
        )
        val x = rnd.range(60.0, 300.0)
        Imgproc.line(img, Point(x, 955.0), Point(x + 260, 880.0), Scalar(30.0, 60.0, 170.0), 12, Imgproc.LINE_AA)
    }

    /** Pinhole projection of a tilted sheet, scaled to a realistic share of the frame. */
    private fun project(doc: Doc, rnd: Random, cutOff: Boolean): List<Point> {
        val pitch = Math.toRadians(rnd.range(-28.0, 28.0))
        val yaw = Math.toRadians(rnd.range(-22.0, 22.0))
        val roll = Math.toRadians(rnd.range(-14.0, 14.0))
        val h = doc.aspect
        val depth = 3.2 * max(1.0, h)
        val pts = listOf(-0.5 to -h / 2, 0.5 to -h / 2, 0.5 to h / 2, -0.5 to h / 2).map { (x0, y0) ->
            val x1 = x0 * cos(roll) - y0 * sin(roll)
            val y1 = x0 * sin(roll) + y0 * cos(roll)
            val y2 = y1 * cos(pitch)
            val z2 = y1 * sin(pitch)
            val x3 = x1 * cos(yaw) + z2 * sin(yaw)
            val z3 = -x1 * sin(yaw) + z2 * cos(yaw)
            Point(x3 / (depth + z3), y2 / (depth + z3))
        }
        val w = pts.maxOf { it.x } - pts.minOf { it.x }
        val hh = pts.maxOf { it.y } - pts.minOf { it.y }
        val s = min(WIDTH / w, HEIGHT / hh) * rnd.range(doc.coverage.start, doc.coverage.endInclusive)
        val midX = (pts.maxOf { it.x } + pts.minOf { it.x }) / 2
        val midY = (pts.maxOf { it.y } + pts.minOf { it.y }) / 2
        val slackX = (WIDTH - w * s) / 2 * 0.7
        val slackY = (HEIGHT - hh * s) / 2 * 0.7
        // Cut off: one corner leaves the frame by a few percent, as in hurried shots.
        val ox = if (cutOff) WIDTH / 2.0 + (WIDTH - w * s) / 2 + 26 else WIDTH / 2.0 + rnd.range(-slackX, slackX)
        val oy = HEIGHT / 2.0 + rnd.range(-slackY, slackY)
        return pts.map { Point((it.x - midX) * s + ox, (it.y - midY) * s + oy) }
    }

    private fun page(doc: Doc, folded: Boolean, rnd: Random): Mat {
        val w = 700
        val h = (w * doc.aspect).toInt()
        val m = Mat(h, w, CvType.CV_8UC3, Scalar(243.0, 242.0, 238.0))
        val ink = Scalar(45.0, 45.0, 52.0)
        fun text(x0: Double, x1: Double, y: Double, t: Int) {
            var x = x0
            while (x < x1) {
                val word = rnd.range(14.0, 62.0)
                Imgproc.line(m, Point(x, y), Point(min(x + word, x1), y), ink, t)
                x += word + 9
            }
        }
        when (doc) {
            Doc.PRINTED -> {
                text(70.0, 420.0, 80.0, 16)
                var y = 150.0
                while (y < h - 80) { text(70.0, 630.0, y, 6); y += 20 }
                Imgproc.rectangle(m, Point(90.0, 420.0), Point(610.0, 640.0), Scalar(150.0, 160.0, 175.0), -1)
            }
            Doc.NOTES -> {
                var y = 60.0
                while (y < h) {
                    Imgproc.line(m, Point(0.0, y), Point(w.toDouble(), y), Scalar(170.0, 190.0, 220.0), 2)
                    if (rnd.nextDouble() < 0.75) text(110.0, rnd.range(300.0, 660.0), y - 10, 4)
                    y += 34
                }
                Imgproc.line(m, Point(90.0, 0.0), Point(90.0, h.toDouble()), Scalar(225.0, 130.0, 130.0), 2)
            }
            Doc.RECEIPT -> {
                var y = 90.0
                while (y < h - 60) { text(60.0, 360.0, y, 12); text(520.0, 640.0, y, 12); y += 48 }
            }
            Doc.CARD -> {
                m.setTo(Scalar(205.0, 220.0, 232.0))
                Imgproc.rectangle(m, Point(40.0, 110.0), Point(220.0, 340.0), Scalar(130.0, 110.0, 100.0), -1)
                for (i in 0 until 5) text(260.0, 620.0, 130.0 + i * 48, 10)
            }
            Doc.WHITEBOARD -> {
                Imgproc.rectangle(m, Point(0.0, 0.0), Point(w - 1.0, h - 1.0), Scalar(120.0, 122.0, 126.0), 16)
                Imgproc.circle(m, Point(210.0, 200.0), 80, Scalar(30.0, 80.0, 180.0), 5)
                Imgproc.line(m, Point(300.0, 200.0), Point(520.0, 300.0), Scalar(190.0, 40.0, 40.0), 5)
                text(80.0, 500.0, 60.0, 8)
            }
        }
        if (folded) {
            fill(m, listOf(Point(w - 110.0, 0.0), Point(w.toDouble(), 110.0), Point(w - 110.0, 110.0)), Scalar(205.0, 204.0, 200.0))
        }
        return m
    }

    private fun composite(img: Mat, page: Mat, corners: List<Point>, folded: Boolean) {
        val w = page.cols().toDouble()
        val h = page.rows().toDouble()
        val mask = Mat(page.size(), CvType.CV_8UC1, Scalar(255.0))
        if (folded) fill(mask, listOf(Point(w - 110, 0.0), Point(w, 0.0), Point(w, 110.0)), Scalar(0.0))
        val t = Imgproc.getPerspectiveTransform(
            MatOfPoint2f(Point(0.0, 0.0), Point(w, 0.0), Point(w, h), Point(0.0, h)),
            MatOfPoint2f(*corners.toTypedArray()),
        )
        val warped = Mat()
        val warpedMask = Mat()
        Imgproc.warpPerspective(page, warped, t, img.size(), Imgproc.INTER_AREA)
        Imgproc.warpPerspective(mask, warpedMask, t, img.size(), Imgproc.INTER_NEAREST)
        warped.copyTo(img, warpedMask)
    }

    private fun castShadow(img: Mat, rnd: Random) {
        // The phone and arm of the person scanning: a broad, soft diagonal.
        val s = Mat.zeros(img.size(), CvType.CV_32F)
        val x = rnd.range(200.0, 460.0)
        fill(s, listOf(Point(x, 0.0), Point(WIDTH.toDouble(), 0.0), Point(WIDTH.toDouble(), 960.0), Point(x + 160, 960.0)), Scalar(1.0))
        Imgproc.GaussianBlur(s, s, Size(0.0, 0.0), 24.0)
        multiply(img, s, 0.45)
    }

    private fun finger(img: Mat, c: List<Point>, rnd: Random) {
        val t = rnd.range(0.35, 0.65)
        val p = Point(c[3].x + (c[2].x - c[3].x) * t, c[3].y + (c[2].y - c[3].y) * t)
        Imgproc.ellipse(img, Point(p.x, p.y + 50), Size(34.0, 105.0), 0.0, 0.0, 360.0, Scalar(205.0, 155.0, 128.0), -1, Imgproc.LINE_AA)
    }

    private fun finish(img: Mat, lowLight: Boolean, rnd: Random) {
        Imgproc.GaussianBlur(img, img, Size(0.0, 0.0), if (lowLight) 1.6 else 0.9)
        if (lowLight) img.convertTo(img, -1, 0.32, 4.0)
        Core.setRNGSeed(rnd.nextInt(1 shl 20))
        val noise = Mat(img.size(), CvType.CV_16SC3)
        Core.randn(noise, 0.0, if (lowLight) 6.0 else 3.0)
        val wide = Mat()
        img.convertTo(wide, CvType.CV_16SC3)
        Core.add(wide, noise, wide)
        wide.convertTo(img, CvType.CV_8UC3)
    }

    private fun multiply(img: Mat, amount: Mat, strength: Double) {
        val gain = Mat()
        amount.convertTo(gain, CvType.CV_32F, -strength, 1.0)
        val gain3 = Mat()
        Core.merge(listOf(gain, gain, gain), gain3)
        val f = Mat()
        img.convertTo(f, CvType.CV_32FC3)
        Core.multiply(f, gain3, f)
        f.convertTo(img, CvType.CV_8UC3)
    }

    private fun fill(m: Mat, pts: List<Point>, color: Scalar) =
        Imgproc.fillConvexPoly(m, MatOfPoint(*pts.toTypedArray()), color, Imgproc.LINE_AA, 0)
}
