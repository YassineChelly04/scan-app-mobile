package com.scanni.app.core.geometry

import kotlin.math.abs

/** Intersection over union of two convex quads: 1 = identical, 0 = disjoint. */
fun Quad.overlap(other: Quad): Float {
    val shared = polygonArea(clip(corners, other.corners))
    val union = area() + other.area() - shared
    return if (union <= 0f) 0f else (shared / union).coerceIn(0f, 1f)
}

/** Sutherland-Hodgman clipping; both polygons run clockwise in screen space. */
internal fun clip(subject: List<Vec2>, window: List<Vec2>): List<Vec2> {
    var out = subject
    for (i in window.indices) {
        val a = window[i]
        val b = window[(i + 1) % window.size]
        fun side(p: Vec2) = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
        val input = out
        if (input.isEmpty()) return emptyList()
        out = buildList {
            for (k in input.indices) {
                val p = input[k]
                val q = input[(k + 1) % input.size]
                val sp = side(p)
                val sq = side(q)
                if (sp >= 0) add(p)
                if ((sp >= 0) != (sq >= 0)) add(p.lerp(q, sp / (sp - sq)))
            }
        }
    }
    return out
}

internal fun polygonArea(points: List<Vec2>): Float {
    var sum = 0f
    for (i in points.indices) {
        val a = points[i]
        val b = points[(i + 1) % points.size]
        sum += a.x * b.y - b.x * a.y
    }
    return abs(sum) / 2f
}
