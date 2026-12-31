package com.wavecurve.draw.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import java.util.Random

/**
 * A small stamp drawn from a formula: how much paint, how light or dark it is, and how far from the edge, for every
 * point of a square from -1 to 1. Kept in several sizes so that small prints stay clean.
 */
class Sprite private constructor(private val n: Int, private val f: ((Float, Float, FloatArray) -> Unit)?, given: Array<FloatArray>?) {
    constructor(n: Int = 128, f: (Float, Float, FloatArray) -> Unit) : this(n, f, null)
    /** From a picture of [n] x [n] points: how much paint, and how light it is. */
    constructor(n: Int, paint: FloatArray, shade: FloatArray) : this(n, null, arrayOf(paint, shade, paint))
    class Level(val n: Int, val paint: ByteArray, val shade: ByteArray, val core: ByteArray)
    @Volatile private var levels: List<Level> = if (given != null) shrink(n, given) else build(n, f!!)
    private var asked = f == null

    private fun build(n: Int, f: (Float, Float, FloatArray) -> Unit): List<Level> {
        val a = FloatArray(n * n); val s = FloatArray(n * n); val w = FloatArray(n * n); val o = FloatArray(3)
        val fine = if (n > 128) 1 else 2; val part = 1f / (fine * fine)   // large ones are sharp enough with one look per point
        for (y in 0 until n) for (x in 0 until n) {
            var pa = 0f; var ps = 0f; var pc = 0f
            for (j in 0 until fine) for (i in 0 until fine) { o[0] = 0f; o[1] = .5f; o[2] = 1f; f((x + (i + .5f) / fine) / n * 2 - 1, (y + (j + .5f) / fine) / n * 2 - 1, o); val c = o[0].coerceIn(0f, 1f); pa += c * part; ps += o[1].coerceIn(0f, 1f) * part; pc += o[2] * part }
            a[y * n + x] = pa; s[y * n + x] = ps; w[y * n + x] = pc
        }
        return shrink(n, arrayOf(a, s, w))
    }

    private fun shrink(n: Int, now: Array<FloatArray>): List<Level> {
        val out = ArrayList<Level>(); var size = n
        while (true) {
            fun pack(q: FloatArray) = ByteArray(size * size) { (q[it] * 255 + .5f).toInt().toByte() }
            out.add(Level(size, pack(now[0]), pack(now[1]), pack(now[2]))); if (size <= 8 || size and 1 == 1) return out
            val m = size / 2
            for (k in 0..2) { val b = now[k]; now[k] = FloatArray(m * m) { val i = (it / m) * 2 * size + (it % m) * 2; (b[i] + b[i + 1] + b[i + size] + b[i + size + 1]) / 4 } }
            size = m
        }
    }

    /** The smallest version that still has enough detail for a print [size] pixels wide. */
    fun level(size: Float): Level = levels.let { all -> all.lastOrNull { it.n >= size } ?: all[0] }

    /** Very large prints get a finer picture; until that is ready the usual one does. */
    private fun grow(size: Float) {
        if (size < n * 1.5f || asked) return
        asked = true; val to = 1024; helper.execute { levels = build(to, f!!) }
    }

    companion object {
        private val helper = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "sprites").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }

        /** Call when a stamping pen of this size is about to be used. */
        fun prepare(tip: Tip, size: Float) {
            val all = when (tip) { Tip.LEAVES -> clumps; Tip.GRASS -> blades; Tip.SCATTER -> listOf(dot, heart, blossom); Tip.VINE -> tufts; Tip.RIPPLE -> waves; Tip.WISP -> wisps; Tip.SPARK -> sparks; Tip.BUBBLE -> listOf(bubble); else -> return }
            for (s in all) s.grow(size * (if (tip == Tip.SCATTER) .38f else .8f))
        }

        /** Waits for the finer pictures asked for so far. */
        internal fun settle() { helper.submit {}.get() }

        private fun step(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }
        private fun cloud(u: Float, v: Float, k: Int) = Grain.cloud[(((v + 1) * 90).toInt() + k * 131 and 511) * 512 + (((u + 1) * 90).toInt() + k * 197 and 511)]

        private class Disc(val x: Float, val y: Float, val r: Float)
        /** How deep a point lies inside a heap of discs; [out] points outwards from the nearest one. */
        private fun depth(heap: List<Disc>, u: Float, v: Float, out: FloatArray? = null): Float {
            var best = -9f
            for (q in heap) { val a = u - q.x; val b = v - q.y; val l = hypot(a, b); val d = q.r - l; if (d > best) { best = d; if (out != null) { out[0] = if (l > 1e-4f) a / l else 0f; out[1] = if (l > 1e-4f) b / l else 0f } } }
            return best
        }

        /** Dabs of a wet round brush: lobes that ran together, a fine dark rim, a gap here and there, one or two drops beside. */
        val clumps: List<Sprite> by lazy {
            List(6) { k ->
                val r = Random(40L + k); val heap = ArrayList<Disc>(); val gaps = ArrayList<Disc>(); val lobes = 8 + r.nextInt(4)
                heap.add(Disc(0f, 0f, .34f)); heap.add(Disc(r.nextFloat() * .3f - .15f, r.nextFloat() * .3f - .15f, .34f))
                for (q in 0 until lobes) { val w = (q + r.nextFloat() * .7f) / lobes * 6.2832f; val far = .36f + .24f * r.nextFloat(); heap.add(Disc(far * cos(w) * 1.08f, far * sin(w) * .92f, .15f + .13f * r.nextFloat())) }
                repeat(2 + r.nextInt(2)) { val w = r.nextFloat() * 6.2832f; val far = .82f + .06f * r.nextFloat(); heap.add(Disc(far * cos(w), far * sin(w), .035f + .05f * r.nextFloat())) }
                repeat(1 + r.nextInt(3)) { val w = r.nextFloat() * 6.2832f; val far = .30f + .16f * r.nextFloat(); gaps.add(Disc(far * cos(w), far * sin(w), .03f + .035f * r.nextFloat())) }
                val lean = r.nextFloat() * 6.2832f; val lx = cos(lean); val ly = sin(lean)
                Sprite(256) { u, v, o ->
                    val c = cloud(u, v, k + 20); val e = cloud(u * 2.6f, v * 2.6f, k + 30); val rough = (e - .5f) * .13f + (c - .5f) * .08f
                    var d = depth(heap, u, v) + rough; val g = -(depth(gaps, u * (1 + rough * 2), v * .8f) + rough * .5f); if (g < d) d = g
                    o[0] = step(0f, .018f, d) * (.60f + .24f * c + .30f * exp(-max(d, 0f) / .018f) + .08f * exp(-max(d, 0f) / .12f)); o[2] = step(0f, .20f, d)
                    o[1] = .5f + (u * lx + v * ly) * .42f + (c - .5f) * .7f - .10f * exp(-max(d, 0f) / .03f)
                }
            }
        }

        /** A handful of small leaves, each with a tone of its own: sunny ones at the upper left, dark ones below. */
        val tufts: List<Sprite> by lazy {
            List(4) { k ->
                val r = Random(140L + k); val all = List(46) { i -> val a = r.nextFloat() * 6.2832f; val far = (if (i < 14) .45f else .80f) * kotlin.math.sqrt(r.nextFloat()); val x = far * cos(a); val y = far * sin(a) * .86f; val turn = r.nextFloat() * 6.2832f; val l = .13f + .10f * r.nextFloat(); floatArrayOf(x, y, cos(turn), sin(turn), l, l * (.34f + .14f * r.nextFloat()), (.50f - x * .30f - y * .42f + (r.nextFloat() - .5f) * .55f).coerceIn(.02f, 1f)) }
                Sprite(256) { u, v, o ->
                    for (q in all) { val dx = u - q[0]; val dy = v - q[1]; if (dx * dx + dy * dy > q[4] * q[4]) continue; val p = (dx * q[2] + dy * q[3]) / q[4]; val s = (-dx * q[3] + dy * q[2]) / q[5]; val d = 1 - p * p - abs(s); if (d > 0) { o[0] = step(0f, .16f, d).coerceAtLeast(o[0]); o[1] = q[6] + (if (s > 0) .05f else -.05f) } }
                }
            }
        }
        /** One leaf, pointing up. */
        val leaf: Sprite by lazy { Sprite { u, v, o -> val q = (v + .1f) / .9f; val wide = .46f * (1 - q * q).coerceAtLeast(0f).pow(.9f) * (1f + .35f * v); o[0] = step(0f, .06f, wide - abs(u)); o[1] = if (u < 0) .62f else .40f } }
        /** Birds far away: wings raised, level and lowered. */
        val birds: List<Sprite> by lazy {
            List(3) { k -> val lift = floatArrayOf(.62f, .30f, -.18f)[k]; Sprite { u, v, o -> val x = abs(u); val y = v + .1f + lift * (x.pow(.75f) - .35f * x * x * 1.6f) - (if (k == 2) .1f else 0f); val thick = .085f * (1 - x).coerceAtLeast(0f).pow(.7f) + .055f * exp(-(x / .10f).pow(2)); o[0] = step(0f, .035f, thick - abs(y)); o[1] = .78f - x * .2f } }
        }

        /** Flat glints on water, pointed at both ends. */
        val waves: List<Sprite> by lazy {
            List(4) { k -> Sprite(256) { u, v, o ->
                val c = cloud(u * .8f, v, k + 60); val end = (1 - u * u).coerceAtLeast(0f)
                val mid = .035f * sin(u * (3.2f + k) + k * 2f) * end; val thick = (.028f + .012f * k) * end.pow(1.3f) * (.6f + .8f * c)
                val second = if (k % 2 == 0) .022f * (1 - ((u - .25f) / .5f).pow(2)).coerceAtLeast(0f) - abs(v - .15f - mid) else -1f
                o[0] = step(0f, .012f, max(thick - abs(v - mid), second)) * (.75f + .25f * c); o[1] = .5f + (c - .5f) * .3f
            } }
        }

        /** High clouds combed out by the wind: fine hairs that start together and fade. They run upwards. */
        val wisps: List<Sprite> by lazy {
            List(4) { k ->
                val r = Random(90L + k); val hair = List(16) { floatArrayOf((r.nextFloat() - .5f) * .34f, (r.nextFloat() - .5f) * .5f, .006f + .022f * r.nextFloat(), r.nextFloat() * .5f, .4f + .6f * r.nextFloat(), .55f + .45f * r.nextFloat()) }
                Sprite(256) { u, v, o ->
                    val l = (1 - v) / 2; val c = cloud(u, v * .5f, k + 70); var a = 0f
                    for (h in hair) { val t = ((l - h[3]) / (h[5] * (1 - h[3]))); if (t <= 0f || t >= 1f) continue; val d = abs(u - h[0] - h[1] * l * l) / (h[2] * (.5f + t)); if (d < 1f) a = a + (1 - a) * (1 - d * d) * h[4] * step(0f, .12f, t) * (1 - t).pow(.8f) }
                    o[0] = a * (.6f + .6f * c); o[1] = .5f + (c - .5f) * .3f
                }
            }
        }

        val blades: List<Sprite> by lazy {
            listOf(.10f, .34f, .62f).mapIndexed { k, bend ->
                Sprite { u, v, o ->
                    val l = (1 - v) / 2; val d = .075f * (1 - l).coerceAtLeast(0f).pow(.62f) - abs(u + bend * .5f - bend * l * l * 1.3f)
                    val c = cloud(u, v, k + 3)
                    o[0] = step(-.004f, .014f, d) * (.62f + .3f * c + .25f * exp(-max(d, 0f) / .012f)) * step(0f, .1f, l + .02f); o[1] = .3f + .4f * l + (c - .5f) * .3f
                }
            }
        }
        val blossom: Sprite by lazy {
            Sprite { u, v, o ->
                val r = hypot(u, v); val t = atan2(v, u) + .3f
                val petal = abs(cos(2.5f * t)); val edge = .42f + .55f * petal.pow(.55f)
                val d = edge - r; val c = cloud(u, v, 6)
                o[0] = step(0f, .03f, d) * (.52f + .26f * c + .4f * exp(-max(d, 0f) / .05f)) * (1 - .35f * exp(-(petal / .10f).pow(2)))
                o[1] = .62f + .25f * r + (c - .5f) * .25f
                if (r < .17f) { o[0] = 1f; o[1] = .12f }
            }
        }
        val heart: Sprite by lazy {
            Sprite { u, v, o ->
                val x = u * 1.28f; val y = -v * 1.22f + .18f; val q = x * x + y * y - 1
                val f = q * q * q - x * x * y * y * y; val c = cloud(u, v, 8)
                o[0] = if (f < 0) .72f + .2f * c + .28f * exp(f * 7f) else 0f; o[1] = .45f - v * .15f + (c - .5f) * .3f
            }
        }
        /** An air bubble: hardly there in the middle, a bright rim, a window's light above and its echo below. */
        val bubble: Sprite by lazy {
            Sprite(256) { u, v, o ->
                val r = hypot(u, v) / .96f; val rim = exp(-((r - .93f) / .055f).pow(2)); val film = step(.35f, .95f, r) * .30f; val turn = atan2(v, u)
                fun arc(at: Float, wide: Float, far: Float, thick: Float) = exp(-((r - far) / thick).pow(2)) * exp(-(Math.IEEEremainder((turn - at).toDouble(), 6.283185).toFloat() / wide).pow(2))
                val light = arc(-2.35f, .52f, .70f, .095f); val echo = arc(.80f, .75f, .80f, .070f) * .6f; val lit = .55f + .45f * cos(turn + 2.35f)
                o[0] = step(0f, .03f, 1 - r) * min(1f, .05f + film + rim * (.42f + .45f * lit) + light + echo); o[1] = .30f + .35f * rim * lit + .75f * light + .5f * echo
            }
        }
        /** Lights out of focus: a circle, a square and a hexagon, clear at the rim, with a soft glow around them. */
        val sparks: List<Sprite> by lazy {
            List(3) { k ->
                Sprite(256) { u, v, o ->
                    val x = abs(u); val y = abs(v); val r = hypot(u, v); val round = .10f
                    // how far out, 1 being the edge; corners are a little round
                    val far = when (k) { 0 -> r / .62f; 1 -> { val a = max(x - .52f + round, 0f); val b = max(y - .52f + round, 0f); (if (a > 0 && b > 0) .52f - round + hypot(a, b) else max(x, y)) / .52f }
                        else -> { val h = max(x * .8660254f + y * .5f, y); (h * .94f + r * .06f) / .58f } }
                    val inside = step(0f, .055f, 1.02f - far); val rim = exp(-((far - .93f) / .10f).pow(2)); val glow = exp(-max(far - 1f, 0f) * 5.2f) * step(0f, .25f, 1 - max(x, y).coerceAtMost(1f)) * step(0f, .2f, 1 - r)
                    o[0] = max(inside * (.58f + .42f * rim), glow * .26f); o[1] = .42f + inside * (.22f * (1 - far * far * .6f) + .36f * rim)
                }
            }
        }
        val dot: Sprite by lazy { Sprite { u, v, o -> val r = hypot(u, v); val c = cloud(u, v, 9); o[0] = step(0f, .03f, .96f - r) * (.72f + .18f * c + .3f * exp(-max(.96f - r, 0f) / .06f)); o[1] = .5f + (c - .5f) * .4f } }
    }
}
