package com.scanni.app.vision

import com.scanni.app.core.geometry.Quad
import com.scanni.app.core.geometry.clip
import com.scanni.app.core.geometry.polygonArea
import com.scanni.app.vision.SyntheticScenes.Doc
import com.scanni.app.vision.SyntheticScenes.Scene
import com.scanni.app.vision.SyntheticScenes.Surface
import com.scanni.app.vision.SyntheticScenes.Trouble
import org.opencv.core.Mat

/** Scores a detector over every document x surface x trouble combination. */
object DetectorBenchmark {

    /** Overlap needed before a crop can be used without touching it. */
    const val GOOD_IOU = 0.95

    /** A whiteboard cut along the inside of its frame is a perfect crop too. */
    private fun goodFor(doc: Doc) = if (doc == Doc.WHITEBOARD) 0.92 else GOOD_IOU

    class Report(
        val goodRate: Double,
        val meanIou: Double,
        val falseAlarms: Double,
        /** Share of scenes where the detector was sure of a clearly bad crop. */
        val sureButWrong: Double,
        val medianMs: Double,
        val byTrouble: Map<Trouble, Double>,
        val bySurface: Map<Surface, Double>,
        val byDoc: Map<Doc, Double>,
        val failures: List<String>,
    ) {
        override fun toString() = buildString {
            appendLine("good crops %.1f%%  mean IoU %.3f  false alarms %.1f%%  sure but wrong %.1f%%  median %.1f ms".format(goodRate * 100, meanIou, falseAlarms * 100, sureButWrong * 100, medianMs))
            fun table(m: Map<*, Double>) = m.entries.joinToString("  ") { "${it.key} ${(it.value * 100).toInt()}%" }
            appendLine("  trouble: ${table(byTrouble)}")
            appendLine("  surface: ${table(bySurface)}")
            append("  document: ${table(byDoc)}")
        }
    }

    /** Written per scene so thresholds can be chosen from data. */
    val trace = StringBuilder()

    fun run(seeds: Int = 3, detect: (Mat) -> Detection?): Report {
        class Row(val d: Doc, val s: Surface, val t: Trouble, val iou: Double, val sure: Boolean, val name: String) {
            val good get() = iou >= goodFor(d)
        }
        val rows = ArrayList<Row>()
        val times = ArrayList<Double>()
        fun timed(scene: Scene): Detection? {
            val t0 = System.nanoTime()
            val q = detect(scene.rgb)
            times += (System.nanoTime() - t0) / 1e6
            return q
        }
        for (d in Doc.entries) for (s in Surface.entries) for (t in Trouble.entries) repeat(seeds) { i ->
            val seed = 1000L * d.ordinal + 100L * s.ordinal + 10L * t.ordinal + i
            val scene = SyntheticScenes.render(d, s, t, seed)
            val found = timed(scene)
            trace.append("${scene.name} ${iou(found?.quad, scene.truth!!)} ${found?.confidence}\n")
            rows += Row(d, s, t, iou(found?.quad, scene.truth!!), found?.isSure ?: false, "${scene.name}#$i")
            scene.rgb.release()
        }
        var alarms = 0
        var empties = 0
        for (s in Surface.entries) for (c in listOf(false, true)) repeat(seeds) { i ->
            val scene = SyntheticScenes.empty(s, c, 9000L + s.ordinal * 10 + i)
            if (timed(scene) != null) alarms++
            empties++
            scene.rgb.release()
        }
        fun <K> rate(key: (Row) -> K) = rows.groupBy(key).mapValues { (_, r) -> r.count { it.good } / r.size.toDouble() }
        return Report(
            goodRate = rows.count { it.good } / rows.size.toDouble(),
            meanIou = rows.map { it.iou }.average(),
            falseAlarms = alarms / empties.toDouble(),
            sureButWrong = rows.count { it.sure && it.iou < 0.85 } / rows.size.toDouble(),
            medianMs = times.sorted()[times.size / 2],
            byTrouble = rate { it.t }, bySurface = rate { it.s }, byDoc = rate { it.d },
            failures = rows.filter { !it.good }.map { "%s %.2f%s".format(it.name, it.iou, if (it.sure) " sure" else "") },
        )
    }

    /** Intersection over union, with the truth clipped to the visible frame. */
    fun iou(found: Quad?, truth: Quad): Double {
        if (found == null) return 0.0
        val visible = clip(truth.corners, Quad.FULL.corners)
        val shared = polygonArea(clip(visible, found.corners))
        val union = polygonArea(visible) + found.area() - shared
        return if (union <= 0f) 0.0 else (shared / union).toDouble()
    }
}
