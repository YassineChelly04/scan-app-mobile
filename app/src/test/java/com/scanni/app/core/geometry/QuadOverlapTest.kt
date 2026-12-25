package com.scanni.app.core.geometry

import org.junit.Assert.assertEquals
import org.junit.Test

class QuadOverlapTest {
    private fun box(l: Float, t: Float, r: Float, b: Float) = Quad(Vec2(l, t), Vec2(r, t), Vec2(r, b), Vec2(l, b))

    @Test
    fun `identical, half and disjoint`() {
        assertEquals(1f, box(0f, 0f, 1f, 1f).overlap(box(0f, 0f, 1f, 1f)), 1e-4f)
        assertEquals(0.5f, box(0f, 0f, 1f, 1f).overlap(box(0f, 0f, 0.5f, 1f)), 1e-4f)
        assertEquals(0f, box(0f, 0f, 0.2f, 0.2f).overlap(box(0.5f, 0.5f, 1f, 1f)), 1e-4f)
    }
}
