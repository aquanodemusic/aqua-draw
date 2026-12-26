package com.wavecurve.draw.engine

import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Textures of 512 x 512 that repeat without a seam. */
internal object Weave {
    const val N = 512

    fun at(t: FloatArray, x: Float, y: Float): Float {
        val fx = floor(x); val fy = floor(y); val i = fx.toInt() and 511; val j = (fy.toInt() and 511) shl 9; val k = (i + 1) and 511; val l = (j + N) and 0x3FFFF; val u = x - fx; val v = y - fy
        return (t[j + i] * (1 - u) + t[j + k] * u) * (1 - v) + (t[l + i] * (1 - u) + t[l + k] * u) * v
    }

    /** Close to e to the power of -[x], but quick. */
    fun bell(x: Float): Float { if (x >= 6f) return 0f; val t = 1 - x / 6; val s = t * t; return s * s * s }

    fun step(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }

    /** Drifting fog, 0..1. */
    val fog: FloatArray by lazy {
        val r = Random(5); val o = FloatArray(N * N)
        for (q in 0..3) {
            val m = 8 shl q; val g = FloatArray(m * m) { r.nextFloat() }; val s = N / m; val w = .5f / (1 shl q)
            for (y in 0 until N) for (x in 0 until N) {
                var fx = (x % s) / s.toFloat(); var fy = (y % s) / s.toFloat(); fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy); val i = x / s; val j = (y / s) * m; val k = (i + 1) % m; val l = (y / s + 1) % m * m
                o[y * N + x] += w * ((g[j + i] * (1 - fx) + g[j + k] * fx) * (1 - fy) + (g[l + i] * (1 - fx) + g[l + k] * fx) * fy)
            }
        }
        for (i in o.indices) o[i] = ((o[i] - .47f) * 1.9f + .5f).coerceIn(0f, 1f)
        o
    }

    /** Round bumps in three sizes, the way cumulus and cauliflower grow; around 0. */
    val bumps: FloatArray by lazy {
        val r = Random(9); val a = FloatArray(N * N); var w = 1f
        for (c in intArrayOf(64, 32, 16)) {
            val m = N / c; val px = FloatArray(m * m * 2) { r.nextFloat() }
            for (y in 0 until N) for (x in 0 until N) {
                var best = 9f
                for (j in -1..1) for (i in -1..1) { val gx = x / c + i; val gy = y / c + j; val q = (((gy + m) % m) * m + (gx + m) % m) * 2; val dx = (gx + px[q]) * c - x; val dy = (gy + px[q + 1]) * c - y; val d = (dx * dx + dy * dy) / (c * c); if (d < best) best = d }
                a[y * N + x] += w * (1 - min(1f, best * 1.1f))
            }
            w /= 2
        }
        val mean = a.average().toFloat(); var v = 0.0; for (q in a) v += (q - mean) * (q - mean); val k = .5f / sqrt(v / a.size).toFloat()
        for (i in a.indices) a[i] = (a[i] - mean) * k
        a
    }

    /** How much each side of the bumps faces a sun in the upper left. */
    val lit: FloatArray by lazy { val b = bumps; FloatArray(N * N) { val x = it and 511; val y = it shr 9; b[it] - at(b, x - 2f, y - 3.5f) } }
}

/**
 * Clouds that grow as they are drawn. Each step of the pen adds a few large, round volumes whose rims are broken up by
 * smaller and smaller bumps. Lower ones stand in front of higher ones, whatever the order they came in, light falls from
 * the upper left, and the base dissolves. Nothing is a finished picture, so no two are alike.
 */
class Clouds {
    /** What makes one kind of cloud different from another. */
    private class Kind(val coarse: Float, val fine: Float, val lace: Float, val glow: Float, val mist: Float, val flat: Float, val base: Float, val crisp: Float, val silver: Boolean, val torn: Float, val spacing: Float, val tall: Float)

    /** One volume: center, half width and height, how far in front it stands, and its place in the noise. */
    class Puff { var cx = 0f; var cy = 0f; var rx = 0f; var ry = 0f; var front = 0f; var alpha = 0f; var tint = 0f; var foot = 0f; var fade = 0f; var ox = 0f; var oy = 0f; var px = 0f; var py = 0f }

    private lateinit var dice: Random
    private var id = 0; private lateinit var kind: Kind; private var soft = .5f
    private var ox = 0f; private var oy = 0f; private var px = 0f; private var py = 0f
    private var swell = .8f; private var goal = .8f   // the cloud rises and falls along the stroke
    val spacing get() = kind.spacing

    fun begin(dice: Random, id: Int, softness: Float) {
        this.dice = dice; this.id = id; kind = KINDS[id]; soft = softness; swell = .8f; goal = .55f + .7f * roll(); scatter()
    }

    private fun roll() = dice.nextFloat()
    private fun bell() = dice.nextGaussian().toFloat()
    private fun scatter() { ox = roll() * 512; oy = roll() * 512; px = roll() * 512; py = roll() * 512 }

    /** One step of a pen of radius [r]. */
    fun step(x: Float, y: Float, r: Float, a: Float, out: (Puff) -> Unit) {
        fun puff(cx: Float, cy: Float, rx: Float, ry: Float, front: Float, alpha: Float, tint: Float, foot: Float, fade: Float) {
            if (rx < .8f || ry < .8f) return
            out(Puff().also { it.cx = cx; it.cy = cy; it.rx = rx; it.ry = ry; it.front = front; it.alpha = alpha; it.tint = tint; it.foot = foot; it.fade = fade; it.ox = ox; it.oy = oy; it.px = px; it.py = py })
        }
        swell += (goal - swell) * .45f; if (roll() < .35f) goal = .45f + 1f * roll() * roll() + .25f * roll()
        when (id) {
            TOWER, HEAP, SILVER -> {
                val n = if (id == TOWER) 3 else 2; val foot = y + r * (if (id == SILVER) .6f else .38f); val fade = r * (if (id == SILVER) .8f else .55f)
                val body = r * (.42f + .30f * roll()) * swell * (if (id == SILVER) 1.15f else 1f)
                for (k in 0 until n) {
                    val lift = (1 - k / n.toFloat()) * kind.tall * r * swell * (.6f + .5f * roll()); val bx = x + bell() * r * .34f; val by = y - lift + .1f * r; val br = body * (.70f + .5f * k / n + .35f * roll())
                    val front = by + br * .4f + bell() * r * .10f; val tint = (roll() - .5f) * .12f - .05f * k / n
                    puff(bx, by, br * 1.15f, br * .95f, front, a, tint, foot, fade)
                    repeat((2.6f * roll()).toInt()) {
                        val w = -1.5708f + (roll() - .5f) * 3f; val cr = br * (.34f + .30f * roll()); val o = br * (.60f + .3f * roll()); val qx = bx + o * cos(w) * 1.1f; val qy = by + o * sin(w)
                        puff(qx, qy, cr * 1.15f, cr, qy + cr * .4f + (roll() - .3f) * br * .5f, a, tint + (roll() - .5f) * .10f, foot, fade)
                    }
                }
            }
            BANK -> repeat(3) { val by = y + bell() * r * .22f; val br = r * (.18f + .22f * roll()); puff(x + bell() * r * .6f, by, br * (2.4f + 1.6f * roll()), br * .7f, by, a * (.6f + .4f * roll()), (roll() - .5f) * .16f, by + br * .15f, br * 1.1f) }
            SCRAPS -> repeat(2) {
                if (roll() < .45f) return@repeat
                val by = y + (roll() - .5f) * 1.7f * r; val br = r * (.12f + .30f * roll() * roll()); scatter()
                puff(x + (roll() - .5f) * 2 * r, by, br * (1.2f + .7f * roll()), br * (.75f + .4f * roll()), by, a * (.7f + .3f * roll()), (roll() - .5f) * .1f, by + br * .8f, br * 1.2f)
            }
            else -> repeat(2) { val by = y + bell() * r * .3f; val br = r * (.40f + .45f * roll()); puff(x + bell() * r * .45f, by, br * 1.8f, br * .7f, by, a * .20f, (roll() - .5f) * .2f, by + br * .4f, br * 1.2f) }
        }
    }

    /** Adds [q], seen through [t] with its center at (cx, cy), to one tile: how much paint, its tone, and what stands in front. */
    fun paint(q: Puff, t: Turn, cx: Float, cy: Float, m: FloatArray, tones: FloatArray, high: FloatArray, tx: Int, ty: Int, x0: Int, y0: Int, x1: Int, y1: Int) {
        val p = kind; val r = sqrt(q.rx * q.ry); val sq = sqrt(q.ry / q.rx); val fog = Weave.fog; val bumps = Weave.bumps; val lit = Weave.lit
        var f1 = 130 / r; var f2 = 520 / r; var a1 = p.coarse * (1.22f - .44f * soft); var a2 = p.fine * (1.5f - 1.05f * soft)
        if (f1 > 3f) { a1 *= 3f / f1; f1 = 3f }; if (f2 > 4f) { a2 *= 4f / f2; f2 = 4f }
        val sharp = 1.4f + r * .075f * max(0f, soft - .3f); val lace = p.lace * (1.18f - .36f * soft); val irx = 1 / q.rx; val iry = 1 / q.ry; val torn = p.torn
        for (y in y0 until y1) for (x in x0 until x1) {
            val ex = tx + x + .5f - cx; val ey = ty + y + .5f - cy; val lx = t.a * ex + t.c * ey; val ly = t.b * ex + t.d * ey
            val dx = lx * irx; val dy = ly * iry; val l = dx * dx + dy * dy; if (l > 2.5f) continue
            val gx = (q.cx + lx) * sq; val gy = (q.cy + ly) / sq
            val n0 = Weave.at(fog, gx * f1 * .35f + q.px, gy * f1 * .35f + q.py) - .5f
            // too far out for any bump to reach
            if (1 - l + .9f * a1 + .9f * a2 + n0 * (.75f + .9f * torn) + 1.5f * torn <= 0f) continue
            val u = gx * f1 + q.ox + n0 * 22; val v = gy * f1 + q.oy; val b1 = Weave.at(bumps, u, v); val s = gx * f2 + q.oy; val w = gy * f2 + q.ox; val b2 = Weave.at(bumps, s, w)
            var ragged = (1 - .55f * Weave.step(-.2f, -.9f, -dy)) * (1 - (.35f + .5f * soft) * Weave.step(.92f, 1.45f, l)); var d: Float
            if (torn > 0f) {
                ragged *= 1 - .6f * torn; val n3 = Weave.at(fog, gx * f1 * 1.3f + q.py, gy * f1 * 1.3f + q.px) - .5f; val n4 = Weave.at(fog, gx * f1 * 4 + q.ox, gy * f1 * 4 + q.py) - .5f
                d = 1 - l * (1 - .35f * torn) - .55f * torn + (a1 * b1 + a2 * b2) * ragged + n0 * (.75f + .9f * torn) + torn * (2.2f * n3 + .9f * n4)
            } else d = 1 - l + (a1 * b1 + a2 * b2) * ragged + n0 * .75f
            if (d <= 0f) continue
            val edge = d * .5f * r; val up = -(dy * .88f + dx * .40f)
            val wide = sharp + p.mist * r * (1 - p.crisp * Weave.step(-.15f, .45f, up + .14f * b1 + .5f * n0))
            val c = Weave.step(0f, 1f, edge / wide) * (1 - Weave.step(0f, 1f, (q.cy + ly - q.foot) / q.fade + n0 * 1.1f)) * q.alpha; if (c < .003f) continue
            val l1 = Weave.at(lit, u, v); val i = y * TS + x; val had = m[i]
            val body: Float; val light: Float
            if (p.silver) {
                // the sun is behind it: every outer rim glows, the inside stays calm and shady
                light = (1.08f * exp(-edge / (r * .050f + 1.5f)) + .60f * exp(-edge / (r * (.20f + .35f * (n0 + .25f + .2f * up).coerceIn(0f, 1f))))) * (1 - .86f * had)
                body = p.base + .10f * up + .55f * n0 + .06f * l1 * (.4f + exp(-d * 2.6f)) + q.tint
            } else {
                val l2 = Weave.at(lit, s, w); val rim = exp(-d * 2.6f)   // the bumps show towards the rim, the middle stays calm
                val sun = Weave.step(-.15f, .65f, up + .10f * l1)
                light = Weave.step(.30f, 1f, up * .66f + (.10f + .32f * rim) * l1 + .7f * n0 + p.glow) * .88f + exp(-edge / (1.2f + r * .040f)) * sun * Weave.step(-.45f, .40f, b2 * .8f + .5f * l2 + .3f * b1) * lace
                body = p.base + .20f * up * (1 - p.flat) + (.05f + .13f * rim) * l1 + .07f * rim * l2 + .30f * n0 + q.tint
            }
            var tone = body.coerceIn(0f, .64f); tone += (1 - tone) * light.coerceIn(0f, 1f)
            val melt = r * (.10f + .22f * soft); val front = Weave.step(-melt, melt, q.front - high[i]); val now = had + (1 - had) * c
            val mix = if (had <= 0f) 1f else (c * (front + (1 - front) * (1 - had)) / now).coerceIn(0f, 1f)
            tones[i] += (tone - tones[i]) * mix; high[i] += (q.front - high[i]) * mix; m[i] = now
        }
    }

    companion object {
        const val TOWER = 0; const val HEAP = 1; const val SILVER = 2; const val BANK = 3; const val SCRAPS = 4; const val MIST = 5
        private val KINDS = listOf(
            // coarse, fine, lace, glow, mist, flat, base, crisp, silver, torn, spacing, tall
            Kind(.40f, .19f, 1.05f, .04f, .34f, 0f, .32f, .95f, false, 0f, .50f, 1.5f),
            Kind(.42f, .20f, 1.00f, .10f, .36f, 0f, .36f, .95f, false, 0f, .42f, .55f),
            Kind(.40f, .16f, 0f, 0f, .22f, 0f, .30f, .85f, true, 0f, .46f, .8f),
            Kind(.55f, .22f, .50f, .10f, .60f, .3f, .42f, .80f, false, 0f, .34f, 0f),
            Kind(.40f, .20f, .30f, .42f, .30f, .3f, .60f, .50f, false, 1f, .24f, 0f),
            Kind(.60f, .12f, 0f, .10f, 1.3f, .7f, .50f, 0f, false, .3f, .30f, 0f))
        fun warm() { Weave.fog; Weave.bumps; Weave.lit }
    }
}

/** Old concrete: stains, pores, places where the surface has flaked off, and cracks between large uneven pieces. */
internal object Stone {
    /** Stains and the grain of the sand, with pores. */
    private val face: FloatArray by lazy {
        val fog = Weave.fog; val r = Random(41); val o = FloatArray(Weave.N * Weave.N) { val x = (it and 511).toFloat(); val y = (it shr 9).toFloat(); (Weave.at(fog, x, y) - .5f) * .26f + (Weave.at(fog, x * 4 + 50, y * 4) - .5f) * .10f + (r.nextFloat() - .5f) * .13f }
        repeat(520) { val cx = r.nextInt(512); val cy = r.nextInt(512); val z = .7f + 2.4f * r.nextFloat() * r.nextFloat(); val q = ceil(z + 1.5f); for (j in -q..q) for (i in -q..q) { val d = sqrt((i * i + j * j).toFloat()); val k = (((cy + j) and 511) shl 9) + ((cx + i) and 511); o[k] -= .34f * (z + .5f - d).coerceIn(0f, 1f); o[k] += .14f * (1 - abs(sqrt(((i - 1) * (i - 1) + (j - 1) * (j - 1)).toFloat()) - z)).coerceIn(0f, 1f) } }
        o
    }
    private fun ceil(v: Float) = kotlin.math.ceil(v).toInt()

    /** How high the surface stands where nothing has cracked: flakes have come off in flat, sharp-edged layers. */
    private val flakes: FloatArray by lazy { val fog = Weave.fog; FloatArray(Weave.N * Weave.N) { val x = (it and 511).toFloat(); val y = (it shr 9).toFloat(); val n = Weave.at(fog, x * 1f + 200, y * 1f + 90) + (Weave.at(fog, x * 5, y * 5 + 30) - .5f) * .22f; Weave.step(.36f, .39f, n) + .8f * Weave.step(.22f, .245f, n) } }

    private val cracks: FloatArray by lazy {
        val n = Weave.N; val r = Random(63); val g = 4; val cw = n / g.toFloat(); val px = FloatArray(g * g) { .1f + .8f * r.nextFloat() }; val py = FloatArray(g * g) { .1f + .8f * r.nextFloat() }; val fog = Weave.fog
        FloatArray(n * n) { at ->
            val x = (at and 511).toFloat(); val y = (at shr 9).toFloat(); val wx = x + (Weave.at(fog, x * 2, y * 2) - .5f) * 74 + (Weave.at(fog, x * 7, y * 7) - .5f) * 16; val wy = y + (Weave.at(fog, x * 2 + 120, y * 2 + 60) - .5f) * 74 + (Weave.at(fog, x * 7 + 40, y * 7 + 10) - .5f) * 16
            val gx = floor(wx / cw).toInt(); val gy = floor(wy / cw).toInt(); var f1 = 9f; var f2 = 9f
            for (j in -1..1) for (i in -1..1) { val q = ((gy + j + g * 4) % g) * g + (gx + i + g * 4) % g; val dx = gx + i + px[q] - wx / cw; val dy = gy + j + py[q] - wy / cw; val d = sqrt(dx * dx + dy * dy); if (d < f1) { f2 = f1; f1 = d } else if (d < f2) f2 = d }
            f2 - f1
        }
    }

    /** From 0, dark, over .55 to 1, light, at a point of the texture; [wear] adds what time does. */
    fun tone(x: Float, y: Float, wear: Float): Float {
        val low = Weave.at(flakes, x, y); val up = low - Weave.at(flakes, x + 1.6f, y + 2.2f); val c = Weave.at(cracks, x, y); val wide = .010f + .030f * wear * Weave.at(Weave.fog, x * .8f, y * .8f + 200)
        val gap = Weave.step(wide + .014f, wide * .4f, c); val lip = Weave.step(wide + .014f, wide, Weave.at(cracks, x - 1.4f, y - 2f)) * (1 - gap)
        return .56f + Weave.at(face, x, y) + wear * (up * -.42f - (1.8f - low) * .09f - gap * .72f + lip * .22f)
    }

    fun warm() { face; flakes; cracks }
}

/** What wraps around a trunk: the soft rings of a palm, the smooth mottled skin of a jungle tree, or old bark with long plates and deep cracks. */
internal object Bark {
    private val height: FloatArray by lazy {
        val n = Weave.N; val r = Random(77); val cx = 8; val cy = 4; val cw = n / cx.toFloat(); val ch = n / cy.toFloat(); val fog = Weave.fog
        val px = FloatArray(cx * cy) { .2f + .6f * r.nextFloat() }; val py = FloatArray(cx * cy) { .15f + .7f * r.nextFloat() }; val pr = FloatArray(cx * cy) { r.nextFloat() }
        FloatArray(n * n) { at ->
            val x = (at and 511).toFloat(); val y = (at shr 9).toFloat()
            val wx = x + (Weave.at(fog, x, y) - .5f) * 40 + (Weave.at(fog, x * 3, y * 2) - .5f) * 12; val wy = y + (Weave.at(fog, x + 99, y + 31) - .5f) * 60
            val gx = floor(wx / cw).toInt(); var f1 = 9f; var f2 = 9f; var id = 0f
            for (i in -2..2) {
                val sh = if (((gx + i) and 1) != 0) .5f else 0f; val gy = floor(wy / ch - sh).toInt()   // every other row of plates is shifted
                for (j in -2..2) {
                    val q = ((gy + j + cy * 4) % cy) * cx + (gx + i + cx * 4) % cx; val dx = ((gx + i + px[q]) * cw - wx) / cw; val dy = ((gy + j + sh + py[q]) * ch - wy) / ch * 1.05f; val d = dx * dx + dy * dy
                    if (d < f1) { f2 = f1; f1 = d; id = pr[q] } else if (d < f2) f2 = d
                }
            }
            val h = Weave.step(-.07f, .46f, sqrt(f2) - sqrt(f1)); val fiber = Weave.at(fog, x * 6 + id * 200, y) - .5f; val fine = Weave.at(fog, x * 12, y * 2 + 77) - .5f
            val split = Weave.step(.13f, .01f, abs(Weave.at(fog, x * 3 + id * 300, y + id * 90) - .5f)) * .24f
            h * (.72f + .28f * id) - split * h + (fiber * .30f + fine * .10f) * (.35f + .65f * h)
        }
    }
    private val relief: FloatArray by lazy { val h = height; FloatArray(h.size) { h[it] - Weave.at(h, (it and 511) - 3f, (it shr 9) - 1.6f) } }
    /** The same, softened, for a gentler trunk. */
    private val calm: FloatArray by lazy { smooth(height) }
    private val swell: FloatArray by lazy { val h = calm; FloatArray(h.size) { h[it] - Weave.at(h, (it and 511) - 4f, (it shr 9) - 2.2f) } }
    fun warm() { height; relief; calm; swell }

    private fun smooth(src: FloatArray): FloatArray {
        var a = src
        repeat(4) { val o = FloatArray(a.size); for (y in 0 until 512) { val row = y shl 9; var s = 0f; for (x in -4..4) s += a[row + (x and 511)]; for (x in 0 until 512) { o[(x shl 9) + y] = s / 9; s += a[row + ((x + 5) and 511)] - a[row + ((x - 4) and 511)] } }; a = o }
        return a
    }

    const val PALM = 0; const val JUNGLE = 1; const val OLD = 2
    private fun chance(k: Int): Float { var h = k * -1640531527; h = h xor (h ushr 15); h *= -2048144777; h = h xor (h ushr 13); return (h and 0xFFFFFF) / 16777216f }

    /** Height of a tropical trunk, [a] half widths along it and at [w] (-1..1) across. The second value is how far its edge stands out there. */
    private fun skin(kind: Int, a: Float, w: Float, seed: Float, soft: Float, out: FloatArray) {
        val fog = Weave.fog; val u = kotlin.math.asin(w.coerceIn(-1f, 1f)) * 60 + seed; val v = a * 60
        val n0 = Weave.at(fog, u * .55f, v * .42f + seed) - .5f; val n1 = Weave.at(fog, u * 1.7f + 99, v * .9f + seed * 2) - .5f; val fiber = Weave.at(fog, u * 5.5f, v * .55f + seed) - .5f
        if (kind == PALM) {
            // rings where old leaves once sat, seen a little from below
            val q = (a + .20f * sqrt(max(0f, 1 - w * w)) + .16f * n0 + .05f * n1) / .5f + seed; val k = floor(q).toInt(); var groove = 0f; var lip = 0f
            for (j in -1..1) {
                val d = q - (k + j + .5f + (chance(k + j) - .5f) * .55f); val e = d - .24f; val near = min(abs(d), abs(e)); if (near > .95f) continue
                val wide = .15f + .13f * soft + .06f * chance(k + j + 50); val i2 = 1 / (wide * wide); val s = .55f + .45f * chance(k + j + 90)
                groove = max(groove, Weave.bell(d * d * i2) * s); lip = max(lip, Weave.bell(e * e * i2 * .588f) * s)
            }
            out[1] = (lip * .030f - groove * .026f) * (1 - .5f * soft)
            out[0] = .60f - (.34f - .10f * soft) * groove + .16f * lip + .10f * (chance(k + 7) - .5f) + .40f * n0 + (.24f - .18f * soft) * fiber + .16f * n1; return
        }
        // smooth skin that peels in soft patches, and where water runs down
        val px = u * .9f + n0 * 46; val py = v * .40f + n1 * 20; val e = .07f + .12f * soft
        val patch = Weave.step(.50f - e, .50f + e, Weave.at(fog, px * .9f + seed, py * .9f)) * .30f + Weave.step(.58f - e, .58f + e, Weave.at(fog, px * 2.1f + 300, py * 1.5f + seed)) * .20f
        out[1] = .03f * n0; out[0] = .34f + patch + .30f * n0 + (.34f - .12f * soft) * (Weave.at(fog, u * 3 + n0 * 30, v * .16f + seed) - .5f) + (.12f - .08f * soft) * fiber
    }

    /** The piece of a tropical trunk; everything as in [paint]. */
    fun trunk(kind: Int, soft: Float, ax: Float, ay: Float, ra: Float, bx: Float, by: Float, rb: Float, hand: Float, s0: Float, back: Float, full: Float, ends: Int, seed: Float, m: FloatArray, tones: FloatArray, tx: Int, ty: Int, x0: Int, y0: Int, x1: Int, y1: Int) {
        val dx = bx - ax; val dy = by - ay; val len = sqrt(dx * dx + dy * dy); val ux = dx / len; val uy = dy / len; val fog = Weave.fog; val start = ends and 1 != 0; val stop = ends and 2 != 0; val o = FloatArray(2)
        for (y in y0 until y1) for (x in x0 until x1) {
            val px = tx + x + .5f - ax; val py = ty + y + .5f - ay; val along = px * ux + py * uy
            if (!start && along < -back || !stop && along > len + .8f) continue
            val r = ra + (rb - ra) * (along / len).coerceIn(0f, 1f); val out = px * uy - py * ux; if (abs(out) > r * 1.12f + 1) continue
            val i = y * TS + x; val beyond = along < 0 || along > len; if (beyond && m[i] > .5f) continue
            val side = out * hand; val a = (s0 + along) / full; skin(kind, a, side / r, seed, soft, o)
            val re = r * (1 + .05f * (Weave.at(fog, a * 40 + seed, if (side > 0) 100f else 300f) - .5f) + o[1]); val w = out / re; val blur = 1.2f + r * (.05f + .30f * soft)
            var c = Weave.step(0f, 1f, ((1 - abs(w)) * re + .5f) / blur); if (c <= 0f) continue
            if (start && along < 0 || stop && along > len) { c *= Weave.step(0f, 1f, 1 - (if (along < 0) -along else along - len) / (r * (.25f + .5f * soft) * (1 - w * w * .6f) + 1)); if (c <= 0f) continue }
            if (c >= m[i] * .98f || m[i] < .02f) {
                val light = .5f - .42f * (uy * w * .85f - ux * w * .6f) - .20f * w * w * w * w   // from the upper left
                tones[i] = (.05f + light * (.22f + 1.05f * o[0]) + .10f * o[0]).coerceIn(0f, 1f)
            }
            if (c > m[i]) m[i] = c
        }
    }

    /** The piece of trunk from (ax, ay) to (bx, by), which begins [s0] along the stroke; [back] closes the wedge on the outside of a bend. */
    fun paint(soft: Float, ax: Float, ay: Float, ra: Float, bx: Float, by: Float, rb: Float, hand: Float, s0: Float, back: Float, full: Float, ends: Int, seed: Float, m: FloatArray, tones: FloatArray, tx: Int, ty: Int, x0: Int, y0: Int, x1: Int, y1: Int) {
        val dx = bx - ax; val dy = by - ay; val len = sqrt(dx * dx + dy * dy); val ux = dx / len; val uy = dy / len; val fog = Weave.fog; val gentle = min(1f, soft * 1.6f)
        val plate = max(full / 2.6f, 7f); val ku = 64 / plate; val kv = ku * .62f; val blur = 1.2f + full * (.035f + .30f * soft); val start = ends and 1 != 0; val stop = ends and 2 != 0
        for (y in y0 until y1) for (x in x0 until x1) {
            val px = tx + x + .5f - ax; val py = ty + y + .5f - ay; val along = px * ux + py * uy
            if (!start && along < -back || !stop && along > len + .8f) continue
            val r = ra + (rb - ra) * (along / len).coerceIn(0f, 1f); val out = px * uy - py * ux; if (abs(out) > r * 1.12f + 1) continue
            val side = out * hand; val v = (s0 + along) * kv + seed
            val e = Weave.at(fog, v * 1.6f, if (side > 0) 100f else 300f) - .5f; val e2 = Weave.at(fog, v * 5, if (side > 0) 10f else 200f) - .5f
            val re = r * (1 + .09f * e + .025f * e2); val w = side / re; if (abs(w) > 1.2f) continue
            var c = Weave.step(0f, 1f, ((1 - abs(w)) * re + .5f) / blur); if (c <= 0f) continue
            val u = kotlin.math.asin(w.coerceIn(-1f, 1f)) * full * ku + 256
            if (start && along < 0 || stop && along > len) {
                // broken off, not cut
                val o = if (along < 0) -along else along - len
                val reach = r * (.02f + .62f * (Weave.at(fog, u * 5, seed + 77) * .7f + Weave.at(fog, u * 1.5f, seed) * .6f - .25f).coerceIn(0f, 1f)) * (1 - w * w * .6f)
                c *= Weave.step(0f, 1f, (reach - o + .5f) / (blur * 1.6f)); if (c <= 0f) continue
            }
            val i = y * TS + x; if ((along < 0 || along > len) && m[i] > .5f) continue
            if (c >= m[i] * .98f || m[i] < .02f) {
                val h = Weave.at(height, u, v) * (1 - gentle) + Weave.at(calm, u, v) * gentle; val l = Weave.at(relief, u, v) * (1 - gentle) + Weave.at(swell, u, v) * gentle; val n = Weave.at(fog, u * .35f, v * .3f) - .5f; val across = out / re
                val round = .60f - .38f * (across * uy * .85f - across * ux * .60f) - .30f * w * w * w * w   // light from the upper left
                tones[i] = (round * (.34f + .86f * h) + .40f * l * (1 - w * w * .5f) + .22f * n).coerceIn(0f, 1f)
            }
            if (c > m[i]) m[i] = c
        }
    }
}
