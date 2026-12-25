package com.scanni.app.core.geometry

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pulls a roughly placed page outline onto the real paper edges.
 *
 * Each side is sampled at many stations along its length; at every station the
 * strongest brightness/colour step near the side is found, and a straight line
 * is fitted through them. Corners are where neighbouring lines meet, so a corner
 * hidden by a finger or folded over is rebuilt from the edges around it.
 *
 * Pure Kotlin over a pixel array: unit-testable and free of per-pixel JNI calls.
 */
class QuadRefiner {

    /** Interleaved 8-bit pixels. */
    class Pixels(val data: ByteArray, val width: Int, val height: Int, val channels: Int)

    /**
     * @param support share of the outline (0..1) that lies on a visible edge
     * @param weakest the same share for the least visible side alone
     * @param refined false when the edges were too weak and the input was kept
     */
    class Result(val quad: Quad, val support: Float, val weakest: Float, val refined: Boolean)

    fun refine(pixels: Pixels, coarse: Quad, reach: Float = REACH): Result {
        val long = max(pixels.width, pixels.height)
        val radius = (reach * long).toInt().coerceIn(4, MAX_RADIUS)
        val start = coarse.corners.map { floatArrayOf(it.x * pixels.width, it.y * pixels.height) }

        val lines = (0 until 4).map { fitSide(pixels, start[it], start[(it + 1) % 4], radius) }
        val coarseSupport = lines.map { it.coarseSupport }.average().toFloat()
        val kept = Result(coarse, coarseSupport, lines.minOf { it.coarseSupport }, false)
        if (lines.none { it.moved }) return kept

        val corners = (0 until 4).map { i ->
            val before = lines[(i + 3) % 4]
            intersect(before.a, before.b, lines[i].a, lines[i].b) ?: return kept
        }
        val limit = 1.6f * radius
        for (i in 0 until 4) {
            val dx = corners[i][0] - start[i][0]
            val dy = corners[i][1] - start[i][1]
            if (sqrt(dx * dx + dy * dy) > limit) return kept
        }
        val q = corners.map { Vec2(it[0] / pixels.width, it[1] / pixels.height) }
        val refined = Quad(q[0], q[1], q[2], q[3]).clamped()
        // On faint edges a fit can lock onto noise: demand a clearly better outline.
        val gained = lines.sumOf { it.strength.toDouble() } > lines.sumOf { it.coarseStrength.toDouble() } * 1.1
        if (!gained || !refined.isConvex() || refined.signedArea() <= 0f) {
            return kept
        }
        return Result(refined, lines.map { it.support }.average().toFloat(), lines.minOf { it.support }, true)
    }

    private class Side(
        val a: FloatArray,
        val b: FloatArray,
        val moved: Boolean,
        val support: Float,
        val strength: Float,
        val coarseSupport: Float,
        val coarseStrength: Float,
    )

    private fun fitSide(px: Pixels, a: FloatArray, b: FloatArray, radius: Int): Side {
        val dx = b[0] - a[0]
        val dy = b[1] - a[1]
        val len = sqrt(dx * dx + dy * dy)
        val span = 2 * radius + 1
        if (len < 8f) return Side(a, b, false, 0f, 0f, 0f, 0f)
        val nx = -dy / len
        val ny = dx / len

        val g = Array(STATIONS) { FloatArray(span) }
        for (s in 0 until STATIONS) {
            val t = station(s)
            val x = a[0] + dx * t
            val y = a[1] + dy * t
            for (o in 0 until span) {
                val d = (o - radius).toFloat()
                g[s][o] = step(px, x, y, nx, ny, d)
            }
        }

        // Best straight line, described by its offset at each end of the side.
        var bestScore = -1f
        var best0 = 0
        var best1 = 0
        val sigma = 0.7f * radius
        for (o0 in -radius..radius step 2) for (o1 in -radius..radius step 2) {
            var sum = 0f
            for (s in 0 until STATIONS) {
                val o = o0 + (o1 - o0) * station(s)
                sum += g[s][(o + radius + 0.5f).toInt().coerceIn(0, span - 1)]
            }
            val score = sum * exp(-((o0 * o0 + o1 * o1) / 2f) / (2 * sigma * sigma))
            if (score > bestScore) {
                bestScore = score
                best0 = o0
                best1 = o1
            }
        }

        // Exact edge position per station, then a robust line through them.
        val ts = FloatArray(STATIONS)
        val os = FloatArray(STATIONS)
        val ws = FloatArray(STATIONS)
        var found = 0
        for (s in 0 until STATIONS) {
            val centre = (best0 + (best1 - best0) * station(s) + radius + 0.5f).toInt()
            val from = max(1, centre - 3)
            val to = min(span - 2, centre + 3)
            if (from > to) continue
            var peak = from
            for (o in from..to) if (g[s][o] > g[s][peak]) peak = o
            val v = g[s][peak]
            if (v <= 0f) continue
            val curve = g[s][peak - 1] - 2 * v + g[s][peak + 1]
            val sub = if (curve < -1e-3f) 0.5f * (g[s][peak - 1] - g[s][peak + 1]) / curve else 0f
            ts[found] = station(s)
            os[found] = peak - radius + sub.coerceIn(-0.5f, 0.5f)
            ws[found] = v
            found++
        }
        val coarseHits = (0 until STATIONS).count { s -> (radius - 2..radius + 2).any { g[s][it] > 0f } }
        val coarseSupport = coarseHits / STATIONS.toFloat()
        val coarseStrength = strength(g, 0f, 0f, radius)
        if (found < MIN_SUPPORT * STATIONS) {
            return Side(a, b, false, coarseSupport, coarseStrength, coarseSupport, coarseStrength)
        }

        var c0 = 0f
        var c1 = 0f
        val weight = ws.copyOf()
        repeat(4) {
            var sw = 0f; var st = 0f; var so = 0f; var stt = 0f; var sto = 0f
            for (i in 0 until found) {
                val w = weight[i]
                sw += w; st += w * ts[i]; so += w * os[i]
                stt += w * ts[i] * ts[i]; sto += w * ts[i] * os[i]
            }
            val det = sw * stt - st * st
            if (abs(det) < 1e-6f) return@repeat
            c1 = (sw * sto - st * so) / det
            c0 = (so - c1 * st) / sw
            for (i in 0 until found) {
                val r = abs(os[i] - (c0 + c1 * ts[i]))
                weight[i] = ws[i] * if (r <= 0.8f) 1f else 0.8f / r
            }
        }
        val end0 = c0
        val end1 = c0 + c1
        return Side(
            a = floatArrayOf(a[0] + nx * end0, a[1] + ny * end0),
            b = floatArrayOf(b[0] + nx * end1, b[1] + ny * end1),
            moved = true,
            support = found / STATIONS.toFloat(),
            strength = strength(g, end0, end1, radius),
            coarseSupport = coarseSupport,
            coarseStrength = coarseStrength,
        )
    }

    private fun strength(g: Array<FloatArray>, end0: Float, end1: Float, radius: Int): Float {
        var sum = 0f
        for (s in 0 until STATIONS) {
            val o = (end0 + (end1 - end0) * station(s) + radius + 0.5f).toInt()
            if (o in g[s].indices) sum += g[s][o]
        }
        return sum
    }

    private fun station(s: Int) = 0.06f + 0.88f * s / (STATIONS - 1)

    /** Size of the step across the side at distance [d]; zero when faint or outside. */
    private fun step(px: Pixels, x: Float, y: Float, nx: Float, ny: Float, d: Float): Float {
        val x0 = x + nx * (d - 2)
        val y0 = y + ny * (d - 2)
        val x1 = x + nx * (d + 2)
        val y1 = y + ny * (d + 2)
        if (!inside(px, x0, y0) || !inside(px, x1, y1)) return 0f
        var sum = 0f
        for (c in 0 until px.channels) sum += abs(sample(px, x1, y1, c) - sample(px, x0, y0, c))
        val scaled = sum * 3f / px.channels
        // Capped so one strong printed line cannot outvote the whole paper edge.
        return if (scaled < FAINT) 0f else min(scaled, STRONG)
    }

    private fun inside(px: Pixels, x: Float, y: Float) =
        x >= 0f && y >= 0f && x < px.width - 1 && y < px.height - 1

    private fun sample(px: Pixels, x: Float, y: Float, c: Int): Float {
        val ix = x.toInt()
        val iy = y.toInt()
        val fx = x - ix
        val fy = y - iy
        val i = (iy * px.width + ix) * px.channels + c
        val row = px.width * px.channels
        fun at(k: Int) = (px.data[k].toInt() and 0xFF).toFloat()
        val top = at(i) + (at(i + px.channels) - at(i)) * fx
        val bottom = at(i + row) + (at(i + row + px.channels) - at(i + row)) * fx
        return top + (bottom - top) * fy
    }

    private fun intersect(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray): FloatArray? {
        val rx = b[0] - a[0]
        val ry = b[1] - a[1]
        val sx = d[0] - c[0]
        val sy = d[1] - c[1]
        val cross = rx * sy - ry * sx
        if (abs(cross) < 1e-3f) return null
        val t = ((c[0] - a[0]) * sy - (c[1] - a[1]) * sx) / cross
        return floatArrayOf(a[0] + rx * t, a[1] + ry * t)
    }

    companion object {
        private const val REACH = 0.025f

        /** Far enough to get past a folded corner or an outline that is well off. */
        const val WIDE_REACH = 0.06f
        private const val MAX_RADIUS = 100
        private const val STATIONS = 48
        private const val MIN_SUPPORT = 0.4f
        private const val FAINT = 8f
        private const val STRONG = 60f
    }
}
