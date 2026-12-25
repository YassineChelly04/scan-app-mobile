package com.scanni.app.vision

import java.io.File
import nu.pattern.OpenCV
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.opencv.core.Mat
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc

class DetectorBenchmarkTest {

    @Test
    fun `new detector clearly beats contours alone`() {
        val contours = ContourDetector()
        val old = DetectorBenchmark.run { rgb ->
            val gray = Mat()
            Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
            contours.detect(gray, 0.04f)?.let { Detection(it, 1f) }
        }
        val detector = DocumentDetector { File("src/main/assets/models/doccornernet_lean.onnx").readBytes() }
        DetectorBenchmark.trace.clear()
        val live = DetectorBenchmark.run { detector.detectLive(it, 0.04f, tracking = false) }
        val still = DetectorBenchmark.run { detector.detectStill(it, 0.04f) }

        val out = File("build/reports/detector").apply { mkdirs() }
        val text = "BEFORE $old\n\nLIVE $live\n\nSTILL $still"
        File(out, "trace.txt").writeText(DetectorBenchmark.trace.toString())
        println(text)
        File(out, "benchmark.txt").writeText("$text\n\n${still.failures.joinToString("\n")}")
        for ((i, t) in SyntheticScenes.Trouble.entries.withIndex()) {
            val scene = SyntheticScenes.render(SyntheticScenes.Doc.entries[i % 5], SyntheticScenes.Surface.entries[i % 4], t, i.toLong())
            val bgr = Mat()
            Imgproc.cvtColor(scene.rgb, bgr, Imgproc.COLOR_RGB2BGR)
            Imgcodecs.imwrite(File(out, "scene_$i.jpg").path, bgr)
        }
        assertTrue("still ${still.goodRate} vs before ${old.goodRate}", still.goodRate > old.goodRate + 0.2)
        assertTrue("sure but wrong ${live.sureButWrong}", live.sureButWrong <= 0.02)
        assertTrue("false alarms ${live.falseAlarms}", live.falseAlarms <= 0.1)
    }

    companion object {
        @BeforeClass
        @JvmStatic
        fun loadNatives() {
            OpenCV.loadLocally()
            VisionRuntime::class.java.getDeclaredField("isAvailable").apply { isAccessible = true }.setBoolean(null, true)
        }
    }
}
