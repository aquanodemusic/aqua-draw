package com.wavecurve.draw.engine

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * An edit that can still be changed after it was made: a gradient that is pulled about, or colors on a slider. Tiles are
 * always worked out from [was], so nothing wears off however long one tries. Those in sight come first; the rest
 * follows once things have settled.
 */
class Live(private val doc: Document, val layer: Layer, private val was: HashMap<Long, Bitmap?>, private val worker: Executor,
           private val seen: () -> Rect, private val after: () -> Unit, private val make: () -> (Long) -> Bitmap?) {
    private val main = Handler(Looper.getMainLooper())
    private val serial = doc.history.serial
    private val waiting = HashSet<Long>()
    private var running = false; private var again = false

    /** Until anything else is done to the drawing. */
    val alive get() = doc.history.serial == serial
    val settled get() = !running && waiting.isEmpty()

    /** Call when what [make] depends on has changed. */
    fun refresh() { waiting.addAll(was.keys); if (running) again = true else next() }

    private fun next() {
        again = false
        if (!alive || waiting.isEmpty()) { running = false; return }
        val v = seen(); val near = waiting.filter { Rect.intersects(v, Rect(keyX(it) * TS, keyY(it) * TS, (keyX(it) + 1) * TS, (keyY(it) + 1) * TS)) }
        val some = near.ifEmpty { waiting.take(24) }; val f = make(); running = true
        worker.execute {
            val done = work(some, f)
            main.post { if (alive) { put(some, done); if (!again) waiting.removeAll(some.toSet()); after(); next() } else running = false }
        }
    }

    private fun work(keys: List<Long>, f: (Long) -> Bitmap?): Array<Bitmap?> {
        val out = arrayOfNulls<Bitmap>(keys.size); java.util.stream.IntStream.range(0, keys.size).parallel().forEach { out[it] = f(keys[it]) }; return out
    }
    private fun put(keys: List<Long>, b: Array<Bitmap?>) { for ((n, k) in keys.withIndex()) layer.setBitmap(k, b[n]); doc.changed = true }

    /** Everything that is still missing, right away. */
    fun finish() {
        if (!alive || waiting.isEmpty()) return
        val keys = waiting.toList(); val f = make(); for (part in keys.chunked(64)) put(part, work(part, f)); waiting.clear(); again = false; after()
    }
}

/**
 * Two colors instead of all others: what is dark becomes [dark], what is light becomes [light]. The tones between [from] and
 * [to] are spread over the whole way, so that a picture in white and pale gray ends up in white and black. [balance]: which
 * tone lies in the middle (.5 is even, less makes it lighter); [hard]: from soft passages (0) to nothing but the two colors (1).
 */
class Duo(val dark: Int, val light: Int, val from: Float = 0f, val to: Float = 1f, val balance: Float = .5f, val hard: Float = .25f) {
    private val table = IntArray(256) { i ->
        val v = i / 255f; var t = if (to - from < .02f) v else ((v - from) / (to - from)).coerceIn(0f, 1f); t = Math.pow(t.toDouble(), Math.log(.5) / Math.log(balance.coerceIn(.06f, .94f).toDouble())).toFloat()
        // the passage in the middle gets shorter and shorter
        val w = 1 - .985f * hard; val s = ((t - .5f) / w + .5f).coerceIn(0f, 1f); val k = s + (s * s * (3 - 2 * s) - s) * min(1f, hard * 2)
        val a = Palette.lab(dark and 0xFFFFFF); val b = Palette.lab(light and 0xFFFFFF); if (k <= 0f) dark and 0xFFFFFF else if (k >= 1f) light and 0xFFFFFF else Palette.rgb(a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k)
    }
    fun of(rgb: Int) = table[light(rgb)]

    companion object {
        /** How light a color looks, 0 to 255. */
        fun light(c: Int) = ((c ushr 16 and 255) * 77 + (c ushr 8 and 255) * 150 + (c and 255) * 29 + 128) shr 8

        /** The darkest and the lightest tone of some tiles, 0 to 1, as far as [s] covers them. Single specks do not count. */
        fun span(tiles: Map<Long, Bitmap?>, s: Selection?, more: List<Int> = emptyList()): Pair<Float, Float> {
            val n = LongArray(256); val a = IntArray(TS * TS); var all = 0L
            for ((k, b) in tiles) { Px.read(b ?: continue, a); val m = s?.cover(k); var i = (k and 1).toInt(); while (i < a.size) { val p = a[i]; val al = p ushr 24; if (al > 40 && (m == null || m[i] > 127)) { n[light(Px.toArgb(p) and 0xFFFFFF)] += al.toLong(); all += al }; i += 3 } }
            for (c in more) if (c ushr 24 > 0) { n[light(c)] += 1000L; all += 1000L }
            if (all == 0L) return 0f to 1f; val few = all / 200; var lo = 0; var q = 0L; while (lo < 255 && q + n[lo] <= few) q += n[lo++]; var hi = 255; q = 0L; while (hi > lo && q + n[hi] <= few) q += n[hi--]
            return lo / 255f to hi / 255f
        }
    }
}

/** Hue in degrees; saturation, brightness and contrast from -1 to 1; and at last two colors for everything, if [duo] says so. */
class Tone(val hue: Float = 0f, val saturation: Float = 0f, val brightness: Float = 0f, val contrast: Float = 0f, val duo: Duo? = null) {
    val plain get() = hue == 0f && saturation == 0f && brightness == 0f && contrast == 0f && duo == null
    /** Steeper in the middle and gentle at both ends, so that light and shade are not cut off at once. */
    private fun apart(v: Float): Float { if (contrast <= 0) return .5f + (v - .5f) * (1 + contrast); val x = v * 2 - 1; val k = contrast * contrast * 9f + contrast * 1.6f; val y = x * (1 + k) / (1 + k * abs(x)); return (y + 1) / 2 }

    /** One opaque color, 0xRRGGBB. */
    fun of(rgb: Int): Int {
        var r = ((rgb ushr 16) and 255) / 255f; var g = ((rgb ushr 8) and 255) / 255f; var b = (rgb and 255) / 255f
        var hi = max(r, max(g, b)); var lo = min(r, min(g, b)); var l = (hi + lo) / 2; val d = hi - lo
        if (d > 0f && (hue != 0f || saturation != 0f)) {
            var s = d / (1 - abs(2 * l - 1)).coerceAtLeast(1e-4f)
            var h = (when (hi) { r -> (g - b) / d + 6; g -> (b - r) / d + 2; else -> (r - g) / d + 4 }) + hue / 60f
            h -= 6 * Math.floor(h / 6.0).toFloat()
            s = (if (saturation <= 0) s * (1 + saturation) else min(1f, s * (1 + saturation * 1.5f) + (1 - s) * s * saturation)).coerceIn(0f, 1f)
            val c = (1 - abs(2 * l - 1)) * s; val x = c * (1 - abs(h % 2 - 1)); val m = l - c / 2
            when (h.toInt()) { 0 -> { r = c; g = x; b = 0f }; 1 -> { r = x; g = c; b = 0f }; 2 -> { r = 0f; g = c; b = x }; 3 -> { r = 0f; g = x; b = c }; 4 -> { r = x; g = 0f; b = c }; else -> { r = c; g = 0f; b = x } }
            r += m; g += m; b += m
        }
        if (brightness < 0) { val k = 1 + brightness; r *= k; g *= k; b *= k } else if (brightness > 0) { r += (1 - r) * brightness; g += (1 - g) * brightness; b += (1 - b) * brightness }
        if (contrast != 0f) { r = apart(r.coerceIn(0f, 1f)); g = apart(g.coerceIn(0f, 1f)); b = apart(b.coerceIn(0f, 1f)) }
        fun o(v: Float) = (v * 255 + .5f).toInt().coerceIn(0, 255)
        val c = (o(r) shl 16) or (o(g) shl 8) or o(b); return duo?.of(c) ?: c
    }

    fun argb(c: Int) = (c and (0xFF shl 24)) or of(c and 0xFFFFFF)

    /** A tile in these colors, as far as [m] covers it. */
    fun tile(b: Bitmap, m: Selection.Cover?): Bitmap {
        val a = IntArray(TS * TS); Px.read(b, a); var last = 0; var lastTo = 0
        for (i in a.indices) {
            val p = a[i]; val al = p ushr 24; if (al == 0) continue; val c = m?.get(i) ?: 255; if (c == 0) continue
            val q: Int
            if (p == last) q = lastTo else { q = Px.premul(of(Px.toArgb(p) and 0xFFFFFF), al); last = p; lastTo = q }
            a[i] = if (c == 255) q else Guard.lerp(p, q, c)
        }
        return Px.bitmap(TS, TS).apply { setHasMipMap(true); Px.write(this, a) }
    }
}
