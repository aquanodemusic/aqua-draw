package com.wavecurve.draw.engine

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.pow

/**
 * What wet and dry paint does on paper, for the pens Soft watercolor, Canvas oil, Soft pencil, Liquid liner, Splashes and Glow.
 * [wash], [canvas] and [lead] get how much of the pen has reached a place and say how much color stays there. They belong to
 * the paper, not to the stroke, so that several strokes fit together.
 */
internal object Dabs {
    private fun step(a: Float, b: Float, x: Float) = Weave.step(a, b, x)

    /** Pigment that floats to where the water dries last: it gets darker and darker and ends in a crumbly line. [k]: size of the picture in the paint, [much]: how strong these lines are. */
    fun wash(m: Float, x: Float, y: Float, k: Float, much: Float): Float {
        val u = x * k; val v = y * k; val fine = Weave.at(Weave.fog, u * 5.1f + 40, v * 5.1f + 9); val broad = Weave.at(Weave.fog, u * 1.15f + 20, v * 1.15f + 300); val g1 = Fields.noise(x * .42f, y * .60f, 31); val g2 = Fields.noise(x * .17f, y * .30f, 32)
        // an edge that has run into the paper
        val n = fine * .55f + g2 * .30f + g1 * .15f; val rim = step(.01f + .20f * n, .62f + .50f * n, m); if (rim <= 0f) return 0f
        val flow = Weave.at(Weave.fog, u * .34f + 211, v * .55f + 60) * 2.1f + (broad - .5f) * .42f + (fine - .5f) * .10f + (g2 - .5f) * .050f + (g1 - .5f) * .030f
        val pool = step(.45f, .95f, Weave.at(Weave.fog, u * .50f + 340, v * .62f + 170)); val part = floor(flow); val f = flow - part; val strong = .45f + .55f * (Fields.hash(part.toInt(), 5, 91) and 255) / 255f
        // the line is only clear in places, elsewhere it dissolves
        val clear = step(.45f, .72f, Weave.at(Weave.fog, u * .8f + 90, v * .8f + 400)); val end = .965f - .30f * (1 - clear); val dark = f * f * (if (f < end) 1f else step(1f, end, f)) * strong
        // grains of pigment lie in the hollows, with a little light on their edges
        val lift = Fields.noise(x * .42f + .55f, y * .60f + .75f, 31) - g1; val grain = lift * (.11f + .22f * dark) + (g2 - .5f) * (.07f + .10f * dark)
        return (rim * (.14f + .26f * pool + (broad - .4f) * .14f + dark * (.16f + .62f * much) + grain)).coerceIn(0f, 1f)
    }

    /**
     * How much color a wide wet brush leaves: [q] across it, from the soft side (-1) to the clear one (1), and [at] pixels after its start.
     * [far]: how much of the brush one pixel is, [much]: how strong the streaks are, [seed]: which stroke this is.
     */
    fun veil(q0: Float, at: Float, r: Float, far: Float, press: Float, soft: Float, much: Float, seed: Float): Float {
        // where the brush lifts it gets narrow, and all its hairs run together into a tip near the clear side
        val full = (press / .42f).coerceIn(0f, 1f); val right = 1f - .30f * (1 - full) * (1 - full); val span = 2f * full - (1 - right) * full; if (span * r < .35f) return 0f
        val q = 1f - 2f * (right - q0) / span; if (q > 1.05f || q < -1.05f) return 0f
        val s = at * far; val hair = Fields.noise(q * 15f + seed, s * .55f, 61); val fine = Fields.noise(q * 34f + seed, s * .30f, 62); val left = -1f
        // short hairs reach out across the stroke on the soft side
        val cross = Fields.noise(s * 13f + q * 1.5f, seed + 3f, 63); val reach = left + (.02f + .13f * cross + .05f * Fields.noise(s * 1.7f, seed, 64)) * (.4f + 1.2f * soft); val a = step(reach, reach + .06f + 1.0f * soft, q); if (a <= 0f) return 0f
        val b = ((1 - .07f * Fields.noise(s * .7f, seed + 9, 68) - q) * r * span * .5f * (.9f - .7f * soft - .3f * (1 - full) * soft) + .5f).coerceIn(0f, 1f)
        // it begins frayed: every tuft sets down a little later than the one beside it
        val tuft = Fields.noise(q * 3.4f + seed, 7f, 65); val from = -.10f + .75f * tuft * tuft + .26f * hair + .07f * fine; val begin = if (s > 1.4f) 1f else step(from, from + .34f, s)
        if (begin <= 0f) return 0f
        // more paint towards the clear side, but not right at it
        var c = .36f + .40f * step(-.8f, .5f, q) - .16f * step(.66f, .94f, q)
        for (k in 0..2) { val e = -.45f + .52f * k + .55f * (Fields.noise(s * .16f + k * 40, seed, 66) - .5f) + .03f * (hair - .5f); val wide = .55f; if (q < e) c += much * .24f * step(e - wide, e - .06f, q) * step(e, e - .13f, q) }
        c += much * (much * ((hair - .5f) * .17f + (fine - .5f) * .10f) + (cross - .5f) * .07f * (1 - step(-.7f, .5f, q))) + (Fields.noise(s * .5f, q * 1.2f + seed, 67) - .5f) * .14f
        return (c * sqrt(a) * a * b * begin * (.74f + .26f * press)).coerceIn(0f, 1f)
    }

    /** Oil on coarse canvas: it lies on the threads that run across and reaches only partly between them. [s]: size of the threads. */
    fun canvas(m: Float, x: Float, y: Float, s: Float): Float {
        val u = x / s; val v = y / s; val row = v / 8.6f + (Weave.at(Weave.fog, u * .6f, v * .05f) - .5f) * .5f; val n = floor(row).toInt(); val f = row - floor(row); val h = (Fields.hash(n, 3, 17) and 255) / 255f
        val tooth = .5f + .5f * cos(f * 2 * PI.toFloat()); val twill = Fields.noise((u + v) * .42f, (u - v) * .20f, 41) - .5f; val speck = Fields.noise(u * .8f, v * .8f, 42) - .5f
        // where the paint gets thin, it hangs on to single threads
        val c = step(0f, .55f, m - (1 - m) * (tooth * .20f + h * .12f + speck * .16f))
        return (c * (.10f + .90f * m) * (1 - .17f * tooth) * (.98f + twill * .30f + speck * .24f + (h - .5f) * .08f)).coerceIn(0f, 1f)
    }

    /** A soft lead that leaves slanted flecks, some dark and some hardly there. */
    fun lead(m: Float, x: Float, y: Float): Float {
        val u = (x + y) * .7071f; val v = (x - y) * .7071f; val n = Fields.noise(u * .30f, v * .58f, 51) * .55f + Fields.noise(x * .8f, y * .8f, 52) * .45f
        val edge = step(.02f + .45f * n, .35f + .50f * n, m); return edge * (.30f + .58f * step(.22f, .82f, n))
    }

    /** The outline of a torn brush tip: how far it reaches in a direction. Every print has the same one, that is where its teeth come from. */
    fun torn(way: Float, rough: Float): Float { val t = way / (2 * PI.toFloat()) * 4; val i = floor(t); val f = t - i; fun corner(n: Int) = .76f + .24f * ((Fields.hash(((n % 4) + 4) % 4, 21, 4) and 255) / 255f)
        val a = corner(i.toInt()); val b = corner(i.toInt() + 1)
        // straight from corner to corner
        val s = 2 * PI.toFloat() / 4; val p = f * s; val straight = a * b * sin(s) / (a * sin(p) + b * sin(s - p)); return 1f - (1f - straight) * (.25f + .95f * rough) }

    /** One puddle: even inside, with a clear edge on some sides and none at all on others, where drops have jumped off. */
    class Puddle(val x: Float, val y: Float, val r: Float, val tone: Float, private val soft: Float, dice: Random) {
        private val p1 = dice.nextFloat() * 6.2832f; private val p2 = dice.nextFloat() * 6.2832f; private val squash = .88f + .24f * dice.nextFloat(); private val at = dice.nextInt(400).toFloat()
        /** 1 where the edge is clear, 0 where it fades away. */
        fun clear(way: Float) = step(-.25f, .55f, sin(way + p1) * .75f + sin(way * 2 + p2) * .45f + .35f - 1.4f * soft)
        fun cover(px: Float, py: Float): Float { val u = px / r * squash; val v = py / r / squash; val d = hypot(u, v); if (d >= 1.02f) return 0f; if (d < .34f) return tone; val c = clear(atan2(v, u)); val n = Weave.at(Weave.fog, u * 26 + at, v * 26); val hard = ((1 - d) * r + .5f).coerceIn(0f, 1f); val faded = step(1.02f, .42f, d + (n - .5f) * .34f * step(.45f, .85f, d)); return tone * (hard * c + faded * (1 - c)) }
        /** Where a drop sits that belongs to it, seen from the middle, or nothing if the edge is clear there. */
        fun drop(dice: Random): FloatArray? { val w = dice.nextFloat() * 6.2832f; if (clear(w) > .6f) return null; val d = .80f + .19f * dice.nextFloat(); return floatArrayOf(cos(w) * d * r / squash, sin(w) * d * r * squash, w) }
    }

    /** Paint that glows: at first it covers with its own color, and the more of it there is, the brighter it gets. */
    class Glow {
        private val shades = IntArray(256); private val lies = FloatArray(256); private val seen = FloatArray(256); private var gain = 1f; private var r = 0; private var g = 0; private var b = 0; private var span = 1f
        /** [ramp]: from the color of the pen to white, as opaque pixels; [bright]: how soon it gets there. */
        fun begin(ramp: IntArray, bright: Float) { System.arraycopy(ramp, 0, shades, 0, 256); gain = .25f + 1.5f * bright; val p = shades[0]; r = p and 255; g = p ushr 8 and 255; b = p ushr 16 and 255; span = max(1f, ((255 - r) * (255 - r) + (255 - g) * (255 - g) + (255 - b) * (255 - b)).toFloat())
            // the other way round: how much paint must have been here to look like this
            var j = 0; for (i in 0..255) { while (j < 1100 && along(shade(CLOSED + j * .02f)) < i / 255f) j++; lies[i] = CLOSED + j * .02f }
            j = 0; for (i in 0..255) { while (j < 400 && cover(j * FULL / 400) < i / 255f) j++; seen[i] = j * FULL / 400 } }
        private fun along(p: Int): Float { val x = (p and 255) - r; val y = (p ushr 8 and 255) - g; val z = (p ushr 16 and 255) - b; return ((x * (255 - r) + y * (255 - g) + z * (255 - b)) / span).coerceIn(0f, 1f) }
        /** It shines more and more while it is still getting denser, so it gets darker only once, and never quite as dark as the pen. */
        private fun cover(d: Float) = if (d >= FULL) 1f else 1 - (1 - d / FULL).pow(3.3f)
        private fun shade(d: Float): Int = shades[((d * gain / WHITE).coerceIn(0f, 1f).pow(.85f) * 255).toInt()]
        /** [much] new paint on the pixel [p]. With [keep] the pixel stays as see-through as it is. */
        fun on(p: Int, much: Float, keep: Boolean): Int { if (much <= .002f) return p; val a = p ushr 24; if (keep && a == 0) return p
            val had = if (a < 254) { if (keep) 0f else seen[a] } else lies[(along(p) * 255).toInt()]; val now = had + much; val s0 = shade(had); val s1 = shade(now); val fade = exp(-3 * much)
            if (keep) { val k = cover(much); fun c(s: Int): Int { val o = p ushr s and 255; return (o + ((shade(max(now, much)) ushr s and 255) * a / 255f - o) * k + .5f).toInt().coerceIn(0, a) }; return (a shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0) }
            // whatever else is there gives way to it little by little
            val c0 = cover(had); val c1 = cover(now); val na = (c1 * 255 + (a - c0 * 255) * fade + .5f).toInt().coerceIn(a, 255); fun c(s: Int) = (c1 * (s1 ushr s and 255) + ((p ushr s and 255) - c0 * (s0 ushr s and 255)) * fade + .5f).toInt().coerceIn(0, na)
                return (na shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0) }
        /** The mask of a pen that lays print upon print, counted in paint. */
        fun paint(m: Float) = if (m >= .9999f) 9f else -ln(1 - m)
        private companion object { const val FULL = 3f; const val WHITE = 4.6f; const val CLOSED = 2.42f }
    }
}
