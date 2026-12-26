package com.wavecurve.draw.engine

import java.util.Random
import kotlin.math.*

/** The shapes behind the pens for sky, trees and shore: billowing clouds, crowns of leaves, fruit, light on the ground of shallow water, and surf. */
internal object Coast {
    /** One dome of a cloud. Its edge is a row of round lobes, large and small ones. */
    class Dome(val x: Float, val y: Float, val r: Float, val light: Float, q: Random) {
        private val n1 = 2 + q.nextInt(3) + .5f * q.nextInt(2); private val n2 = 6 + q.nextInt(5).toFloat(); private val n3 = 4 + q.nextInt(4).toFloat(); private val a1 = q.nextFloat() * 6.28f; private val a2 = q.nextFloat() * 6.28f; private val a3 = q.nextFloat() * 6.28f; private val seed = q.nextFloat() * 512; val high = r * .92f
        private fun lobes(t: Float) = 1 - abs(sin(t)).pow(.75f)
        /** Cover and lightness of the point (px, py), counted from the middle. [soft]: how gently it ends below. */
        fun at(px: Float, py: Float, soft: Float, o: FloatArray) {
            val u = px / r; val v = py / high; val l = hypot(u, v); if (l > 1.02f) { o[0] = 0f; return }; val t = atan2(v, u); val edge = 1 - .13f * lobes(n1 * t + a1) - .055f * lobes(n2 * t + a2); val d = edge - l; if (d <= 0f) { o[0] = 0f; return }
            val low = Weave.step(-.10f, .95f, v); o[0] = min(1f, d * r * .8f) * (1 - low * (.55f + .45f * soft))
            // the sun comes from the upper left: a bright cap with a scalloped lower edge, then pale, then the shade
            val face = if (l > 1e-3f) (-.50f * u - .87f * v) / l else 0f; val cap = (.05f + .30f * Weave.step(-.15f, 1f, face)) * (.45f + .75f * light); val white = Weave.step(cap + .035f, cap - .035f, d + .09f * lobes(n3 * t + a3)) * Weave.step(-.35f, .10f, face)
            val bump = Weave.at(Weave.lit, px * 90 / r + seed, py * 90 / r + seed) * .16f; val body = (.40f - .34f * v - .14f * u + (light - .5f) * .42f + bump).coerceIn(.02f, .78f); o[1] = body + (.985f - body) * white * (.62f + .38f * light)
        }
    }

    /** One leaf of a crown: how much of it covers the point, -1 .. 1 along it and across. */
    fun leaf(p: Float, q: Float): Float { val wide = .50f * (1 - p * p) * (1.15f - .35f * p); return wide - abs(q) }

    /** Cells whose borders are thin where they are long and thick where they meet, as light is gathered by small waves. Repeats without a seam. */
    val net: FloatArray by lazy {
        val n = 512; val m = 9; val r = Random(23); val px = FloatArray(m * m * 2) { .12f + .76f * r.nextFloat() }; val c = n / m.toFloat(); val o = FloatArray(n * n)
        java.util.stream.IntStream.range(0, n).parallel().forEach { y -> for (x in 0 until n) {
            val wx = x + (Weave.at(Weave.fog, x * 2f, y * 2f) - .5f) * 26f + (Weave.at(Weave.fog, x * 5f + 90, y * 5f) - .5f) * 7f; val wy = y + (Weave.at(Weave.fog, x * 2f + 200, y * 2f + 77) - .5f) * 26f; val gx = floor(wx / c).toInt(); val gy = floor(wy / c).toInt(); var a = 9f; var b = 9f; var e = 9f
            for (j in -2..2) for (i in -2..2) { val k = (Math.floorMod(gy + j, m) * m + Math.floorMod(gx + i, m)) * 2; val dx = gx + i + px[k] - wx / c; val dy = gy + j + px[k + 1] - wy / c; val d = sqrt(dx * dx + dy * dy); if (d < a) { e = b; b = a; a = d } else if (d < b) { e = b; b = d } else if (d < e) e = d }
            // 0 on the border of two cells, less where three meet
            o[y * n + x] = (b - a) - .16f * (1 - min(1f, (e - a) * 2.2f)) } }; o
    }
    /** How bright the net is at a point; [wide]: how thick its lines are, 0 to 1. */
    fun light(x: Float, y: Float, wide: Float): Float { val v = Weave.at(net, x, y); val w = .02f + .13f * wide; return Weave.step(w + .055f, w - .035f, v) }
}
