package com.scanni.app.core.geometry

import com.scanni.app.core.geometry.QuadStabilizer.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuadStabilizerTest {

    private val page = Quad(Vec2(0.1f, 0.1f), Vec2(0.9f, 0.1f), Vec2(0.9f, 0.9f), Vec2(0.1f, 0.9f))
    private val stabilizer = QuadStabilizer()
    private var now = 0L

    private fun Quad.moved(dx: Float, dy: Float = 0f) =
        Quad(topLeft + Vec2(dx, dy), topRight + Vec2(dx, dy), bottomRight + Vec2(dx, dy), bottomLeft + Vec2(dx, dy))

    private fun hold(quad: Quad?, ms: Long, look: FloatArray? = null, allowLock: Boolean = true, step: Long = 33): State {
        var state: State = State.Searching
        val end = now + ms
        while (now < end) {
            state = stabilizer.onFrame(quad, now, allowLock, look)
            now += step
        }
        return state
    }

    @Test
    fun `nothing detected means searching`() {
        assertEquals(State.Searching, stabilizer.onFrame(null, 0))
    }

    @Test
    fun `still page fills up and then locks`() {
        val half = hold(page, 330) as State.Tracking
        assertTrue("progress ${half.steadyProgress}", half.steadyProgress in 0.35f..0.65f)
        assertTrue(hold(page, 400) is State.Locked)
    }

    @Test
    fun `slow panning never locks at any frame rate`() {
        for (step in listOf(16L, 33L, 100L)) {
            val s = QuadStabilizer()
            var t = 0L
            while (t < 3000) {
                val state = s.onFrame(page.moved(0.15f * t / 1000f - 0.1f), t)
                assertFalse("locked while moving at ${step}ms", state is State.Locked)
                t += step
            }
        }
    }

    @Test
    fun `hand tremor still locks`() {
        var state: State = State.Searching
        for (i in 0 until 40) {
            state = stabilizer.onFrame(page.moved(if (i % 2 == 0) 0.002f else -0.002f), i * 33L)
        }
        assertTrue("got $state", state is State.Locked)
    }

    @Test
    fun `one wild detection does not move the outline`() {
        hold(page, 300)
        val state = stabilizer.onFrame(Quad.FULL, now) as State.Tracking
        assertTrue(state.quad.maxCornerDistance(page) < 0.01f)
    }

    @Test
    fun `a repeated new position is followed`() {
        hold(page, 300)
        val other = page.moved(0f).lerp(Quad(Vec2(0.4f, 0.4f), Vec2(0.7f, 0.4f), Vec2(0.7f, 0.7f), Vec2(0.4f, 0.7f)), 1f)
        val state = hold(other, 200) as State.Tracking
        assertTrue(state.quad.maxCornerDistance(other) < 0.01f)
    }

    @Test
    fun `short dropouts keep tracking and long ones do not`() {
        hold(page, 300)
        assertTrue(hold(null, 200) !is State.Searching)
        assertEquals(State.Searching, hold(null, 400))
    }

    @Test
    fun `unfit picture blocks the lock`() {
        assertFalse(hold(page, 3000, allowLock = false) is State.Locked)
    }

    @Test
    fun `the same page is captured only once`() {
        val look = FloatArray(1024) { if (it % 7 == 0) 90f else 220f }
        assertTrue(hold(page, 800, look) is State.Locked)
        stabilizer.markCaptured(look)
        // Ten seconds without moving, with the exposure drifting slightly.
        val brighter = FloatArray(1024) { look[it] + 12f }
        assertFalse(hold(page, 10_000, brighter) is State.Locked)
    }

    @Test
    fun `turning to a new page rearms without moving the phone`() {
        val first = FloatArray(1024) { if (it % 7 == 0) 90f else 220f }
        val second = FloatArray(1024) { if (it % 5 == 0) 70f else 225f }
        hold(page, 800, first)
        stabilizer.markCaptured(first)
        assertTrue(hold(page, 1200, second) is State.Locked)
    }

    @Test
    fun `losing sight of a captured page does not take it twice`() {
        val first = FloatArray(1024) { if (it % 7 == 0) 90f else 220f }
        val second = FloatArray(1024) { if (it % 5 == 0) 70f else 225f }
        hold(page, 800, first)
        stabilizer.markCaptured(first)
        assertEquals(State.Searching, hold(null, 1000))
        assertFalse(hold(page, 2000, first) is State.Locked)
        assertEquals(State.Searching, hold(null, 1000))
        assertTrue(hold(page, 1200, second) is State.Locked)
    }

    @Test
    fun `without a picture to compare, taking the page away rearms`() {
        hold(page, 800)
        stabilizer.markCaptured(null)
        hold(null, 1000)
        assertTrue(hold(page, 800) is State.Locked)
    }

    @Test
    fun `reset clears everything`() {
        hold(page, 300)
        stabilizer.reset()
        assertEquals(State.Searching, stabilizer.onFrame(null, now))
    }
}
