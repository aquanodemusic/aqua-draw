package com.wavecurve.draw.engine

import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A palm leaf that unfolds while it is drawn. The stroke is its rib; blades sprout to both sides, lean forward and stay
 * short near the pen, and open and lengthen as the pen moves on. So the leaf ends in a point wherever the pen is lifted.
 */
class Palm {
    /** What makes one kind of leaf different from another. Lengths are shares of the pen's width. */
    private class Kind(val gap: Float, val open: Float, val curl: Float, val droop: Float, val wide: Float, val loose: Float, val stem: Float, val bare: Float, val uneven: Float, val motley: Float, val broad: Boolean)

    private class Blade(val x: Float, val y: Float, val dx: Float, val dy: Float, val at: Float, val len: Float, val side: Float, val open: Float, val curl: Float, val droop: Float, val wide: Float, val tone: Float) {
        val px = FloatArray(N + 1); val py = FloatArray(N + 1); val pr = FloatArray(N + 1)
        var age = -1f; var cx = x; var cy = y; var reach = -1f
    }

    private lateinit var dice: Random
    private var kind = KINDS[0]; private var size = 1f; private var soft = 0f; private var patch = 0f
    private val blades = ArrayList<Blade>()
    // the rib: place, distance from the start, thickness
    private var n = 0; private var rx = FloatArray(256); private var ry = FloatArray(256); private var ra = FloatArray(256); private var rw = FloatArray(256); private var press = FloatArray(256)
    private var next = 0f; private var count = 0; private var split = IntArray(2); private var firm = 0; private var ripe = 0; private var length = 0f
    private var hx = 0f; private var hy = 0f

    fun begin(dice: Random, which: Int, size: Float, softness: Float) {
        this.dice = dice; kind = KINDS[which.coerceIn(0, 2)]; this.size = size; soft = softness; patch = roll() * 512
        blades.clear(); n = 0; next = size * kind.bare; count = 0; split[0] = 5 + dice.nextInt(9); split[1] = 5 + dice.nextInt(9); firm = 0; ripe = 0; length = 0f; hx = 0f; hy = 0f
    }

    private fun roll() = dice.nextFloat()
    val empty get() = n == 0

    /** The rib goes on to (x, y), where the leaf may be [r] wide to each side. */
    fun grow(x: Float, y: Float, r: Float) {
        if (n == rx.size) { rx = rx.copyOf(n * 2); ry = ry.copyOf(n * 2); ra = ra.copyOf(n * 2); rw = rw.copyOf(n * 2); press = press.copyOf(n * 2) }
        if (n == 0) { rx[0] = x; ry[0] = y; press[0] = r; n = 1; return }
        val ax = rx[n - 1]; val ay = ry[n - 1]; val l = hypot(x - ax, y - ay); if (l < 1e-3f) return
        val ux = (x - ax) / l; val uy = (y - ay) / l
        // blades follow the sweep of the rib, not every tremble of the hand
        val k = min(1f, l / (size * .06f)); if (hx == 0f && hy == 0f) { hx = ux; hy = uy } else { hx += (ux - hx) * k; hy += (uy - hy) * k }
        val q = hypot(hx, hy).coerceAtLeast(1e-3f); val dx = hx / q; val dy = hy / q
        rx[n] = x; ry[n] = y; ra[n] = ra[n - 1] + l; press[n] = r; length = ra[n]; n++
        while (next <= length) {
            val f = 1 - (length - next) / l; val r0 = press[n - 2] + (r - press[n - 2]) * f; count++
            for (s in -1..1 step 2) {
                val i = (s + 1) / 2
                // a banana leaf tears here and there
                if (kind.broad) { if (--split[i] <= 0) { split[i] = 7 + dice.nextInt(10); continue } } else if (roll() < .04f) continue
                val open = kind.open * (1 + (roll() - .5f) * kind.loose * 1.4f); val c = cos(open); val v = sin(open) * s; val bx = dx * c - dy * v; val by = dx * v + dy * c
                blades.add(Blade(ax + (x - ax) * f, ay + (y - ay) * f, dx, dy, next, r0 * 1.12f * (1 - kind.uneven * roll()) * Weave.step(-.35f, .9f, next / size * 1.1f), s.toFloat(), open, kind.curl * (.75f + .5f * roll()), kind.droop * (.7f + .6f * roll()), r0 * 2 * kind.wide * (.85f + .3f * roll()),
                    .50f - .16f * by - .10f * bx + (roll() - .5f) * kind.motley + (Weave.at(Weave.fog, patch + next / size * 90, s * 40f + 200) - .5f) * .30f))
            }
            next += size * kind.gap * (.8f + .4f * roll())
        }
    }

    /** A whole leaf for a mere tap, rising from there. */
    fun sprout(x: Float, y: Float, r: Float) {
        var a = -1.5708f + (roll() - .5f) * 1.5f; val bend = (roll() - .5f) * .05f + (if (a > -1.5708f) .035f else -.035f); var px = x; var py = y; val step = size * 1.7f / 34
        grow(px, py, r); repeat(34) { a += bend; px += cos(a) * step; py += sin(a) * step; grow(px, py, r * (1 - .3f * it / 34)) }
    }

    /**
     * Brings all that still grows up to date. Returns left, top, right and bottom of what looks different now, or null.
     */
    fun unfold(): FloatArray? {
        if (n < 2) return null
        val o = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        fun mark(cx: Float, cy: Float, r: Float) { o[0] = min(o[0], cx - r); o[1] = min(o[1], cy - r); o[2] = max(o[2], cx + r); o[3] = max(o[3], cy + r) }
        for (i in ripe until blades.size) {
            val b = blades[i]; val d = (length - b.at) / size; val age = Weave.step(-.12f, 1.1f, d); if (age == b.age) continue
            if (b.reach >= 0) mark(b.cx, b.cy, b.reach); shape(b, age, Weave.step(0f, .9f, d)); mark(b.cx, b.cy, b.reach)
        }
        while (ripe < blades.size && blades[ripe].age >= 1f) ripe++
        for (i in firm until n) {
            val w = size * kind.stem * .5f * Weave.step(0f, 1.3f, (length - ra[i]) / size + .12f) + .5f; rw[i] = w
            mark(rx[i], ry[i], w + 2); if (i > 0) mark(rx[i - 1], ry[i - 1], w + 2)
        }
        while (firm < n - 1 && (length - ra[firm]) / size + .12f >= 1.3f) firm++
        return if (o[0] > o[2]) null else o
    }

    private fun shape(b: Blade, age: Float, spread: Float) {
        val g = .20f + .80f * age.pow(.8f); b.age = age; val step = b.len * g / N; var x = b.x; var y = b.y; val full = b.wide * g.pow(.6f); val open = b.open * (.42f + .58f * spread)
        b.px[0] = x; b.py[0] = y; b.pr[0] = .3f; var l = x; var t = y; var r = x; var u = y; var fat = 0f
        for (i in 1..N) {
            val f = i / N.toFloat(); val s = f * g; val a = open * (1 - b.curl * s); val c = cos(a); val v = sin(a) * b.side
            var ux = b.dx * c - b.dy * v; var uy = b.dx * v + b.dy * c + b.droop * s * 1.3f; val q = hypot(ux, uy); ux /= q; uy /= q
            x += ux * step; y += uy * step; b.px[i] = x; b.py[i] = y
            val w = (if (kind.broad) full * f.pow(.30f) * sqrt(1 - f * f * f) * .62f else full * f.pow(.45f) * (1 - f).pow(.62f) * 1.45f) + .35f; b.pr[i] = w; if (w > fat) fat = w
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > u) u = y
        }
        b.cx = (l + r) / 2; b.cy = (t + u) / 2; b.reach = hypot(r - l, u - t) / 2 + fat + 1.5f
    }

    /** Draws everything that reaches into one part of a tile, which has been wiped before. */
    fun paint(t: Turn, m: FloatArray, tones: FloatArray, tx: Int, ty: Int, x0: Int, y0: Int, x1: Int, y1: Int) {
        val l = tx + x0; val u = ty + y0; val r = tx + x1; val d = ty + y1; val broad = kind.broad
        fun meets(cx: Float, cy: Float, e: Float): Boolean { val x = t.x(cx, cy); val y = t.y(cx, cy); return x + e > l && x - e < r && y + e > u && y - e < d }
        for (b in blades) {
            if (b.reach < 3f || !meets(b.cx, b.cy, b.reach)) continue
            for (i in 1..N) {
                val ax = b.px[i - 1]; val ay = b.py[i - 1]; val bx = b.px[i]; val by = b.py[i]; val a = b.pr[i - 1]; val z = b.pr[i]; if (!meets((ax + bx) / 2, (ay + by) / 2, hypot(bx - ax, by - ay) / 2 + max(a, z) + 2)) continue
                // across the blade, towards the half that faces the light
                val q = hypot(bx - ax, by - ay).coerceAtLeast(1e-4f); var nx = -(by - ay) / q; var ny = (bx - ax) / q; if (ny > 0) { nx = -nx; ny = -ny }
                val tone = b.tone + .20f * (i / N.toFloat() - .35f)
                capsule(t.x(ax, ay), t.y(ax, ay), a, t.x(bx, by), t.y(bx, by), z, soft, tone - .016f, tone, t.dx(nx, ny), t.dy(nx, ny), if (broad) .55f else 1f, m, tones, tx, ty, x0, y0, x1, y1)
            }
        }
        for (i in 1 until n) if (meets((rx[i - 1] + rx[i]) / 2, (ry[i - 1] + ry[i]) / 2, (ra[i] - ra[i - 1]) / 2 + max(rw[i - 1], rw[i]) + 2))
            capsule(t.x(rx[i - 1], ry[i - 1]), t.y(rx[i - 1], ry[i - 1]), rw[i - 1], t.x(rx[i], ry[i]), t.y(rx[i], ry[i]), rw[i], soft * .6f, .64f, .64f, t.dx(-.6f, -.8f), t.dy(-.6f, -.8f), 1f, m, tones, tx, ty, x0, y0, x1, y1)
    }

    private fun capsule(ax: Float, ay: Float, ra: Float, bx: Float, by: Float, rb: Float, soft: Float, ta: Float, tb: Float, nx: Float, ny: Float, fold: Float, m: FloatArray, tones: FloatArray, tx: Int, ty: Int, x0: Int, y0: Int, x1: Int, y1: Int) {
        val dx = bx - ax; val dy = by - ay; val l2 = dx * dx + dy * dy; val inv = if (l2 > 1e-9f) 1 / l2 else 0f; val rm = max(ra, rb) + 1
        val gx0 = max(x0, (min(ax, bx) - rm).toInt() - tx - 1); val gx1 = min(x1, (max(ax, bx) + rm).toInt() - tx + 2); val gy0 = max(y0, (min(ay, by) - rm).toInt() - ty - 1); val gy1 = min(y1, (max(ay, by) + rm).toInt() - ty + 2)
        for (y in gy0 until gy1) for (x in gx0 until gx1) {
            val px = tx + x + .5f - ax; val py = ty + y + .5f - ay; val t = ((px * dx + py * dy) * inv).coerceIn(0f, 1f); val r = ra + (rb - ra) * t; val ex = px - t * dx; val ey = py - t * dy
            val d2 = ex * ex + ey * ey; if (d2 >= (r + .5f) * (r + .5f)) continue
            var c = min(1f, (r + .5f - sqrt(d2)) / (r * soft + 1)); c = c * c * (3 - 2 * c); if (r < .5f) c *= 2 * r
            val i = y * TS + x; if (c > m[i]) m[i] = c
            val q = (ex * nx + ey * ny) / max(r, .5f)
            val tone = ta + (tb - ta) * t + fold * (.16f * Weave.step(-.25f, .25f, q) - .08f - .13f * min(q * q, 1f)) + .10f * Weave.bell(q * q * 30)
            tones[i] += (tone - tones[i]) * Weave.step(0f, .6f, c)
        }
    }

    companion object {
        private const val N = 13
        const val FEATHER = 0; const val BANANA = 1; const val ARECA = 2
        private val KINDS = listOf(
            // gap, open, curl, droop, wide, loose, stem, bare, uneven, motley, broad
            Kind(.046f, .95f, .50f, .62f, .025f, .18f, .026f, .16f, .20f, .36f, false),
            Kind(.040f, 1.22f, .30f, .10f, .120f, .03f, .045f, .10f, .03f, .07f, true),
            Kind(.040f, .80f, .40f, .95f, .016f, .20f, .022f, .16f, .25f, .35f, false))
    }
}
