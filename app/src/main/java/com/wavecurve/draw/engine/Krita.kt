package com.wavecurve.draw.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A pen that prints pictures of real brushes, chalk, plants and so on. The pictures are brush tips of Krita (CC-0), and so
 * is most of how they are used. Distances count in widths of the pen.
 */
class Stamp(
    val tip: String, val frames: Int,
    /** From one print to the next. */
    val spacing: Float,
    val facing: Facing = Facing.ANY,
    /** How far prints stray from the line, and how much smaller some of them are. */
    val scatter: Float = 0f, val jitter: Float = 0f,
    /** How much of its paint one print leaves. */
    val flow: Float = 1f,
    /** How far prints differ in tone. */
    val vary: Float = 0f,
    /** How much of the grain of the paper stays free. */
    val paper: Float = 0f,
    /** Paint so thick that it has light and shade of its own. */
    val thick: Boolean = false,
    /** May be printed the wrong way round. */
    val mirror: Boolean = true
) {
    /** Which way is up: always the same, along the line, or anything. */
    enum class Facing { UP, WAY, ANY }
}

/** The brush tips, read when they are first needed. */
object Stamps {
    /** Where the pictures come from. Set by the app, and by the tests. */
    @Volatile var open: (String) -> java.io.InputStream? = { null }
    private val all = HashMap<String, List<Sprite>>()

    fun of(s: Stamp): List<Sprite> = synchronized(all) { all[s.tip] } ?: read(s).also { if (it.isNotEmpty()) synchronized(all) { all[s.tip] = it } }

    private fun read(s: Stamp): List<Sprite> {
        val o = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false }
        val b = open("tips/${s.tip}.webp")?.use { BitmapFactory.decodeStream(it, null, o) } ?: return emptyList(); val n = b.width / s.frames; val px = IntArray(n * n)
        fun gray(x: Int, y: Int): FloatArray { b.getPixels(px, 0, n, x, y, n, n); return FloatArray(n * n) { (px[it] ushr 8 and 255) / 255f } }
        return List(s.frames) { i -> Sprite(n, gray(i * n, 0).also { a -> for (q in a.indices) if (a[q] < .02f) a[q] = 0f }, if (s.thick) gray(i * n, n) else FloatArray(n * n) { .5f }) }
    }

    /** A tip as a picture for a button: its first frame in white. */
    fun icon(s: Stamp, size: Int): Bitmap? {
        val f = of(s).firstOrNull() ?: return null; val l = f.level(size.toFloat()); val b = Px.bitmap(l.n, l.n)
        b.setPixels(IntArray(l.n * l.n) { min(255, (l.paint[it].toInt() and 255) * 5 / 4) shl 24 or 0xFFFFFF }, 0, l.n, 0, 0, l.n, l.n); return b
    }
}

/** Ways of drawing that Krita has and that need no pictures. */
object Krita {
    /**
     * How much of a place is black in print. [a] is the tone, 0 to 1; [u] and [v] count the cells of the screen, each of
     * them [g] pixels wide. [kind]: dots, lines, crossed lines, sand.
     */
    fun tone(a: Float, u: Float, v: Float, kind: Int, g: Float): Float {
        if (a <= .004f) return 0f; if (a >= .996f) return 1f
        val x = u - Math.floor(u.toDouble()).toFloat() - .5f; val y = v - Math.floor(v.toDouble()).toFloat() - .5f
        return when (kind) {
            0 -> { // dots that grow until they touch, and then holes that shrink
                if (a <= .5f) ((sqrt(a / 3.1416f) - sqrt(x * x + y * y)) * g + .5f).coerceIn(0f, 1f)
                else { val p = .5f - abs(x); val q = .5f - abs(y); ((sqrt(p * p + q * q) - sqrt((1 - a) / 3.1416f)) * g + .5f).coerceIn(0f, 1f) } }
            1 -> ((a * .5f - abs(y)) * g + .5f).coerceIn(0f, 1f)
            2 -> { val t = (1 - sqrt(1 - a)) * .5f; max(((t - abs(x)) * g + .5f).coerceIn(0f, 1f), ((t - abs(y)) * g + .5f).coerceIn(0f, 1f)) }
            else -> { val i = (Math.floorMod(Math.floor((v * g).toDouble()).toInt(), 512) shl 9) + Math.floorMod(Math.floor((u * g).toDouble()).toInt(), 512); ((a - Grain.paper[i]) * 7f + .5f).coerceIn(0f, 1f) }
        }
    }

    /** What a screentone leaves of [m] at a place of the canvas. */
    fun screen(m: Float, x: Float, y: Float, b: Brush): Float { val g = CELL * b.grainSize; val c = b.across; val s = b.along; return tone(m * b.amount, (x * c - y * s) / g, (x * s + y * c) / g, b.form, g) }

    /** Lines drawn side by side with a steady but living hand; more pressure makes them thicker, and then they cross. */
    fun hatch(m: Float, x: Float, y: Float, b: Brush): Float {
        val g = LINE * b.grainSize; var out = 0f; val sets = when (b.form) { 0 -> 1; 1 -> if (m > .80f) 3 else if (m > .52f) 2 else 1; else -> 2 }
        for (n in 0 until sets) {
            val t = b.angle + (if (n == 0) 0f else if (n == 1) 62f else 118f); val c = kotlin.math.cos(t * .01745329f); val s = kotlin.math.sin(t * .01745329f); val u = x * c - y * s; val v = (x * s + y * c) / g
            val bend = (Weave.at(Weave.fog, u * .035f + n * 90, v * .9f) - .5f) * .85f; val w = v + bend; val row = Math.floor(w.toDouble()).toFloat(); val at = w - row - .5f
            val own = Weave.at(Weave.fog, u * .09f + row * 37.7f, row * 11.3f + n * 50); val fade = if (n == 0) 1f else ((m - (if (n == 1) .52f else .80f)) * 6f).coerceIn(0f, 1f)
            val thick = (.05f + .27f * m) * (.55f + .9f * own) * (if (b.form == 2) 1f else fade) * b.amount * 1.8f; if (own < .10f) continue
            val k = ((thick - abs(at)) * g + .5f).coerceIn(0f, 1f) * min(1f, m * 6f); if (k > out) out = k
        }
        return out
    }

    /** From one dot, or one line, to the next, in pixels of the canvas, before anybody has changed it. */
    const val CELL = 14f; const val LINE = 11f

    /** Paint that only reaches the tops of the paper. */
    fun rough(m: Float, k: Float, paper: Float) = (m * (1 + .35f * k) - k * paper).coerceIn(0f, 1f)
}

/** An area that is filled while its outline is being drawn. */
internal class Lasso {
    private var x = FloatArray(256); private var y = FloatArray(256); var n = 0; private set
    var l = 0f; var t = 0f; var r = 0f; var b = 0f; private var known = 0; private var last = 0L
    fun begin() { n = 0; known = 0; last = 0 }
    fun add(px: Float, py: Float) {
        if (n == x.size) { x = x.copyOf(n * 2); y = y.copyOf(n * 2) }
        if (n == 0) { l = px; r = px; t = py; b = py } else { l = min(l, px); r = max(r, px); t = min(t, py); b = max(b, py) }
        x[n] = px; y[n] = py; n++
    }
    /** Whether it is time to fill anew: not for every point while the pen is moving. */
    fun due(now: Boolean): Boolean { if (n < 3 || known == n) return false; val at = System.nanoTime(); if (!now && at - last < 22_000_000L) return false; last = at; known = n; return true }

    /** The cover of a tile whose corner lies at ([ox], [oy]). */
    fun fill(turn: Turn, m: FloatArray, ox: Float, oy: Float) {
        val p = Path(); for (i in 0 until n) { val a = turn.x(x[i], y[i]) - ox; val c = turn.y(x[i], y[i]) - oy; if (i == 0) p.moveTo(a, c) else p.lineTo(a, c) }; p.close()
        val s = scratch.get()!!; s.first.eraseColor(0); Canvas(s.first).drawPath(p, paint); Px.read(s.first, s.second)
        for (i in m.indices) { val a = (s.second[i] ushr 24) / 255f; if (a > m[i]) m[i] = a }
    }
    private companion object {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val scratch = object : ThreadLocal<Pair<Bitmap, IntArray>>() { override fun initialValue() = Px.bitmap(TS, TS) to IntArray(TS * TS) }
    }
}
