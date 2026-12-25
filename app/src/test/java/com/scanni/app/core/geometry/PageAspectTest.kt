package com.scanni.app.core.geometry

import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageAspectTest {

    /** Projects a [w] x [h] sheet through a 3000x4000 camera with the given focal length. */
    private fun shoot(w: Double, h: Double, pitchDeg: Double, yawDeg: Double, focal: Double = 0.76): Quad {
        val p = Math.toRadians(pitchDeg)
        val y = Math.toRadians(yawDeg)
        val depth = 2.2 * maxOf(w, h)
        fun at(x0: Double, y0: Double): Vec2 {
            val y1 = y0 * cos(p)
            val z1 = y0 * sin(p)
            val x2 = x0 * cos(y) + z1 * sin(y)
            val z2 = -x0 * sin(y) + z1 * cos(y) + depth
            return Vec2((0.5 + focal * 4000 * x2 / z2 / 3000).toFloat(), (0.5 + focal * y1 / z2).toFloat())
        }
        return Quad(at(-w / 2, -h / 2), at(w / 2, -h / 2), at(w / 2, h / 2), at(-w / 2, h / 2))
    }

    @Test
    fun `head-on page keeps its ratio`() {
        assertEquals(1 / 1.4142f, PageAspect.estimate(shoot(1.0, 1.4142, 0.0, 0.0), 3000, 4000)!!, 0.005f)
    }

    @Test
    fun `tilted pages recover the paper ratio`() {
        for ((pitch, yaw) in listOf(35.0 to 0.0, 0.0 to 30.0, 30.0 to 20.0, -25.0 to 25.0)) {
            assertEquals(1 / 1.4142f, PageAspect.estimate(shoot(1.0, 1.4142, pitch, yaw), 3000, 4000)!!, 0.01f)
        }
    }

    @Test
    fun `a different lens is solved from a two-way tilt`() {
        assertEquals(1.2f, PageAspect.estimate(shoot(1.2, 1.0, 30.0, 25.0, focal = 1.3), 3000, 4000)!!, 0.03f)
    }

    @Test
    fun `long receipts are not snapped to paper sizes`() {
        assertEquals(1 / 2.9f, PageAspect.estimate(shoot(1.0, 2.9, 25.0, 10.0), 3000, 4000)!!, 0.01f)
    }

    @Test
    fun `degenerate quads are rejected`() {
        val p = Vec2(0.5f, 0.5f)
        assertNull(PageAspect.estimate(Quad(p, p, p, p), 3000, 4000))
    }
}
