package com.wavecurve.draw.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Finds the clean shape someone meant with a hand-drawn stroke: a line, an arc, a circle or oval, or a figure with corners. */
class Shape private constructor(val kind: Kind, private val pts: FloatArray, private val closed: Boolean) {
    enum class Kind { LINE, ARC, CIRCLE, OVAL, TRIANGLE, SQUARE, RECTANGLE, POLYGON }

    private val cx: Float; private val cy: Float
    init { var x = 0f; var y = 0f; val n = pts.size / 2; for (i in 0 until n) { x += pts[i * 2]; y += pts[i * 2 + 1] }; cx = x / n; cy = y / n }

    /**
     * The shape once the pen, which held still at ([hx], [hy]), has moved on to ([x], [y]): the end of a line follows it,
     * everything else grows and shrinks around its middle.
     */
    fun pulled(hx: Float, hy: Float, x: Float, y: Float): Shape {
        if (kind == Kind.LINE) return Shape(kind, floatArrayOf(pts[0], pts[1], pts[2] + x - hx, pts[3] + y - hy), false)
        val k = (hypot(x - cx, y - cy) / hypot(hx - cx, hy - cy).coerceAtLeast(1f)).coerceIn(.1f, 10f)
        return Shape(kind, FloatArray(pts.size) { if (it % 2 == 0) cx + (pts[it] - cx) * k else cy + (pts[it] - cy) * k }, closed)
    }

    /** Points along it, about [step] apart. */
    fun walk(step: Float, out: (Float, Float) -> Unit) {
        val n = pts.size / 2; val last = if (closed) n else n - 1
        out(pts[0], pts[1])
        for (i in 0 until last) {
            val j = (i + 1) % n; val ax = pts[i * 2]; val ay = pts[i * 2 + 1]; val bx = pts[j * 2]; val by = pts[j * 2 + 1]
            val m = ceil(hypot(bx - ax, by - ay) / step).toInt().coerceIn(1, 4000)
            for (k in 1..m) out(ax + (bx - ax) * k / m, ay + (by - ay) * k / m)
        }
        // a little over the seam, so that it closes like the rest
        if (closed) { val dx = pts[2] - pts[0]; val dy = pts[3] - pts[1]; val l = hypot(dx, dy).coerceAtLeast(.01f); val o = min(l, step); out(pts[0] + dx / l * o, pts[1] + dy / l * o) }
    }

    val points get() = pts.copyOf()

    companion object {
        /** @param p x and y in turn, as drawn. [upright]: how far the paper is turned, so that near-level sides become level on screen. */
        fun of(p: FloatArray, upright: Float = 0f): Shape? {
            val a = even(p) ?: return null; val n = a.size / 2
            var x0 = Float.MAX_VALUE; var x1 = -x0; var y0 = x0; var y1 = -x0; var len = 0f
            for (i in 0 until n) { x0 = min(x0, a[i * 2]); x1 = max(x1, a[i * 2]); y0 = min(y0, a[i * 2 + 1]); y1 = max(y1, a[i * 2 + 1]); if (i > 0) len += hypot(a[i * 2] - a[i * 2 - 2], a[i * 2 + 1] - a[i * 2 - 1]) }
            val diag = hypot(x1 - x0, y1 - y0); if (diag < 1f) return null
            val ex = a[n * 2 - 2] - a[0]; val ey = a[n * 2 - 1] - a[1]; val chord = hypot(ex, ey)
            // a line
            var off = 0f; if (chord > .01f) for (i in 0 until n) off = max(off, abs((a[i * 2] - a[0]) * ey - (a[i * 2 + 1] - a[1]) * ex) / chord)
            if (chord > diag * .8f && off < chord * .075f && len < chord * 1.35f) return line(a[0], a[1], a[n * 2 - 2], a[n * 2 - 1], upright)
            if (chord < diag * .28f && len > diag * 1.6f) return round(a, n, diag, upright)
            return arc(a, n, chord)
        }

        private fun line(x0: Float, y0: Float, x1: Float, y1: Float, upright: Float): Shape {
            val t = atan2(y1 - y0, x1 - x0); val s = level(t, upright, 3.5f, 45f); val l = hypot(x1 - x0, y1 - y0)
            return Shape(Kind.LINE, floatArrayOf(x0, y0, x0 + l * cos(s), y0 + l * sin(s)), false)
        }

        /** The nearest multiple of [every] degrees as seen on screen, if [t] is close to it. */
        private fun level(t: Float, upright: Float, near: Float, every: Float): Float {
            val d = Math.toDegrees(t.toDouble()).toFloat() + upright; val to = Math.round(d / every) * every
            return if (abs(d - to) < near) Math.toRadians((to - upright).toDouble()).toFloat() else t
        }

        private fun round(a: FloatArray, n: Int, diag: Float, upright: Float): Shape? {
            // middle and spread of the area inside
            var ar = 0.0; var mx = 0.0; var my = 0.0; val ox = a[0].toDouble(); val oy = a[1].toDouble()
            fun each(f: (Double, Double, Double, Double, Double) -> Unit) { for (i in 0 until n) { val j = (i + 1) % n; val xa = a[i * 2] - ox; val ya = a[i * 2 + 1] - oy; val xb = a[j * 2] - ox; val yb = a[j * 2 + 1] - oy; f(xa, ya, xb, yb, xa * yb - xb * ya) } }
            each { xa, ya, xb, yb, c -> ar += c; mx += (xa + xb) * c; my += (ya + yb) * c }
            ar /= 2; if (abs(ar) < diag * diag * .04) return null
            mx /= 6 * ar; my /= 6 * ar; var sxx = 0.0; var syy = 0.0; var sxy = 0.0
            each { xa, ya, xb, yb, c -> sxx += (xa * xa + xa * xb + xb * xb) * c; syy += (ya * ya + ya * yb + yb * yb) * c; sxy += (xa * yb + 2 * xa * ya + 2 * xb * yb + xb * ya) * c }
            sxx = sxx / (12 * ar) - mx * mx; syy = syy / (12 * ar) - my * my; sxy = sxy / (24 * ar) - mx * my
            var t = (.5 * atan2(2 * sxy, sxx - syy)).toFloat(); val mid = (sxx + syy) / 2; val far = sqrt(((sxx - syy) / 2) * ((sxx - syy) / 2) + sxy * sxy)
            var ra = 2 * sqrt(max(mid + far, 1e-6)).toFloat(); var rb = 2 * sqrt(max(mid - far, 1e-6)).toFloat()
            val cx = (mx + ox).toFloat(); val cy = (my + oy).toFloat()
            var miss = 0f; val c = cos(t); val s = sin(t)
            for (i in 0 until n) { val x = a[i * 2] - cx; val y = a[i * 2 + 1] - cy; miss += abs(hypot((x * c + y * s) / ra, (y * c - x * s) / rb) - 1) }
            miss = miss / n * sqrt(ra * rb)
            // corners, if it has any
            val q = corners(a, n, diag * .085f); val m = q.size / 2
            if (m in 3..6) {
                var away = 0f; for (i in 0 until n) { var d = Float.MAX_VALUE; for (k in 0 until m) { val j = (k + 1) % m; d = min(d, apart(a[i * 2], a[i * 2 + 1], q[k * 2], q[k * 2 + 1], q[j * 2], q[j * 2 + 1])) }; away += d }
                if (away / n < miss * (if (m <= 4) 1f else .6f)) return if (m == 4) four(q, upright) else Shape(if (m == 3) Kind.TRIANGLE else Kind.POLYGON, q, true)
            }
            if (miss > sqrt(ra * rb) * .16f) return null
            val circle = rb > ra * .86f; if (circle) { ra = sqrt(ra * rb); rb = ra } else t = level(t, upright, 7f, 90f)
            // begins where the pen did and goes the same way
            val way = if (ar > 0) 1f else -1f; val u = cos(t); val v = sin(t); val x = a[0] - cx; val y = a[1] - cy; val from = atan2((y * u - x * v) / rb, (x * u + y * v) / ra)
            val steps = 180
            return Shape(if (circle) Kind.CIRCLE else Kind.OVAL, FloatArray(steps * 2) { val w = from + way * 2 * PI.toFloat() * (it / 2) / steps; val px = ra * cos(w); val py = rb * sin(w); if (it % 2 == 0) cx + px * u - py * v else cy + px * v + py * u }, true)
        }

        private fun four(q: FloatArray, upright: Float): Shape {
            fun side(i: Int) = atan2(q[((i + 1) % 4) * 2 + 1] - q[i * 2 + 1], q[((i + 1) % 4) * 2] - q[i * 2])
            var c = 0f; var s = 0f; var square = true
            for (i in 0 until 4) {
                val l = hypot(q[((i + 1) % 4) * 2] - q[i * 2], q[((i + 1) % 4) * 2 + 1] - q[i * 2 + 1]); val t = side(i); c += l * cos(4 * t); s += l * sin(4 * t)
                val turn = abs(Math.IEEEremainder((side((i + 1) % 4) - t).toDouble(), 2 * PI)); if (abs(turn - PI / 2) > .32) square = false
            }
            if (!square) return Shape(Kind.POLYGON, q, true)
            val t = level(atan2(s, c) / 4, upright, 8f, 90f); val u = cos(t); val v = sin(t)
            // each side goes through the middle of where its two corners are
            val x = FloatArray(4) { q[it * 2] * u + q[it * 2 + 1] * v }; val y = FloatArray(4) { q[it * 2 + 1] * u - q[it * 2] * v }
            val mx = x.average().toFloat(); val my = y.average().toFloat(); var hw = 0f; var hh = 0f; for (i in 0 until 4) { hw += abs(x[i] - mx) / 4; hh += abs(y[i] - my) / 4 }
            val even = min(hw, hh) > max(hw, hh) * .9f; if (even) { hw = (hw + hh) / 2; hh = hw }
            val r = FloatArray(8); for (i in 0 until 4) { val px = mx + if (x[i] < mx) -hw else hw; val py = my + if (y[i] < my) -hh else hh; r[i * 2] = px * u - py * v; r[i * 2 + 1] = px * v + py * u }
            return Shape(if (even) Kind.SQUARE else Kind.RECTANGLE, r, true)
        }

        private fun arc(a: FloatArray, n: Int, chord: Float): Shape? {
            // the circle through all points, as well as possible
            var mx = 0.0; var my = 0.0; for (i in 0 until n) { mx += a[i * 2]; my += a[i * 2 + 1] }
            mx /= n; my /= n
            var suu = 0.0; var svv = 0.0; var suv = 0.0; var su = 0.0; var sv = 0.0
            for (i in 0 until n) { val u = a[i * 2] - mx; val v = a[i * 2 + 1] - my; val w = u * u + v * v; suu += u * u; svv += v * v; suv += u * v; su += u * w / 2; sv += v * w / 2 }
            val det = suu * svv - suv * suv; if (abs(det) < 1e-3) return null
            val cx = (mx + (su * svv - sv * suv) / det).toFloat(); val cy = (my + (sv * suu - su * suv) / det).toFloat()
            var r = 0f; for (i in 0 until n) r += hypot(a[i * 2] - cx, a[i * 2 + 1] - cy)
            r /= n
            var miss = 0f; for (i in 0 until n) miss += abs(hypot(a[i * 2] - cx, a[i * 2 + 1] - cy) - r)
            if (miss / n > min(r * .05f, chord * .05f) || r > chord * 12) return null
            var from = atan2(a[1] - cy, a[0] - cx); var sweep = 0f; var was = from
            for (i in 1 until n) { val t = atan2(a[i * 2 + 1] - cy, a[i * 2] - cx); sweep += Math.IEEEremainder((t - was).toDouble(), 2 * PI).toFloat(); was = t }
            if (abs(sweep) > 2 * PI || abs(sweep) < .15f) return null
            return Shape(Kind.ARC, FloatArray(242) { val t = from + sweep * (it / 2) / 120f; if (it % 2 == 0) cx + r * cos(t) else cy + r * sin(t) }, false)
        }

        /** 128 points at equal distances. */
        private fun even(p: FloatArray): FloatArray? {
            val n = p.size / 2; if (n < 3) return null
            var len = 0f; for (i in 1 until n) len += hypot(p[i * 2] - p[i * 2 - 2], p[i * 2 + 1] - p[i * 2 - 1]); if (len < 1f) return null
            val m = 128; val o = FloatArray(m * 2); var i = 1; var at = 0f; var seg = hypot(p[2] - p[0], p[3] - p[1])
            for (k in 0 until m) {
                val want = len * k / (m - 1); while (i < n - 1 && at + seg < want) { at += seg; i++; seg = hypot(p[i * 2] - p[i * 2 - 2], p[i * 2 + 1] - p[i * 2 - 1]) }
                val f = if (seg > 0) ((want - at) / seg).coerceIn(0f, 1f) else 0f
                o[k * 2] = p[i * 2 - 2] + (p[i * 2] - p[i * 2 - 2]) * f; o[k * 2 + 1] = p[i * 2 - 1] + (p[i * 2 + 1] - p[i * 2 - 1]) * f
            }
            return o
        }

        private fun apart(x: Float, y: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
            val dx = bx - ax; val dy = by - ay; val t = (((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy).coerceAtLeast(1e-6f)).coerceIn(0f, 1f); return hypot(x - ax - dx * t, y - ay - dy * t)
        }

        /** The few points that hold up a closed outline. */
        private fun corners(a: FloatArray, n: Int, eps: Float): FloatArray {
            // from a point that surely is a corner: the one farthest from the middle
            var mx = 0f; var my = 0f; for (i in 0 until n) { mx += a[i * 2] / n; my += a[i * 2 + 1] / n }
            val s = (0 until n).maxBy { hypot(a[it * 2] - mx, a[it * 2 + 1] - my) }
            fun x(i: Int) = a[((s + i) % n) * 2]
            fun y(i: Int) = a[((s + i) % n) * 2 + 1]
            val keep = sortedSetOf(0); val opposite = (0 until n).maxBy { hypot(x(it) - x(0), y(it) - y(0)) }; keep.add(opposite)
            fun split(i: Int, j: Int) {
                var best = -1; var far = eps; for (k in i + 1 until j) { val d = apart(x(k), y(k), x(i), y(i), x(j), y(j)); if (d > far) { far = d; best = k } }
                if (best > 0) { split(i, best); keep.add(best); split(best, j) }
            }
            split(0, opposite); split(opposite, n)
            // the point opposite may lie on a side
            var l = keep.toList(); if (l.size > 3) l = l.filterIndexed { i, k -> val b = l[(i + l.size - 1) % l.size]; val c = l[(i + 1) % l.size]; apart(x(k), y(k), x(b), y(b), x(c), y(c)) > eps }
            return FloatArray(l.size * 2) { if (it % 2 == 0) x(l[it / 2]) else y(l[it / 2]) }
        }
    }
}
