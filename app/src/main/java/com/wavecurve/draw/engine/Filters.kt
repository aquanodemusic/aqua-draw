package com.wavecurve.draw.engine

import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One setting of a filter: a number from [lo] to [hi], or the choice of one of [names]. */
class Knob(val label: String, val lo: Float, val hi: Float, val start: Float, val unit: String = "", vararg val names: String) {
    constructor(label: String, start: Int, vararg names: String) : this(label, 0f, names.size - 1f, start.toFloat(), "", *names)
}

/**
 * The filters, most of them after those of Krita. Every one works on a piece of the picture and what lies around it, and
 * knows where on the canvas that piece is. So it can change a whole layer tile by tile, or only the spot under a pen,
 * and both fit together.
 */
enum class Fx(val label: String, val group: String, vararg val knobs: Knob) {
    SOFT("Blur", "Focus", Knob("Radius", 1f, 80f, 8f, "px")),
    MOTION("Motion blur", "Focus", Knob("Length", 2f, 160f, 30f, "px"), Knob("Direction", 0f, 180f, 0f, "°")),
    LENS("Lens blur", "Focus", Knob("Radius", 1f, 30f, 9f, "px"), Knob("Highlights", 0f, 100f, 40f, "%")),
    SHARP("Sharpen", "Focus", Knob("Radius", 1f, 20f, 2f, "px"), Knob("Strength", 5f, 400f, 120f, "%")),
    CLEAN("Clean up noise", "Focus", Knob("Radius", 1f, 7f, 3f, "px"), Knob("Tolerance", 1f, 60f, 14f, "%")),
    BLOOM("Soft glow", "Light", Knob("Radius", 3f, 80f, 22f, "px"), Knob("Strength", 5f, 200f, 70f, "%"), Knob("From brightness", 0f, 95f, 45f, "%")),
    DODGE("Lighten, darken", "Light", Knob("Exposure", -100f, 100f, 40f, "%"), Knob("On", 1, "Shadows", "Middle", "Lights")),
    LEVELS("Levels", "Light", Knob("Black from", 0f, 95f, 8f, "%"), Knob("White from", 5f, 100f, 92f, "%"), Knob("Middle", -100f, 100f, 0f, "")),
    COLORS("Hue, saturation", "Colors", Knob("Hue", -180f, 180f, 0f, "°"), Knob("Saturation", -100f, 100f, 35f, "%"), Knob("Brightness", -100f, 100f, 0f, "%"), Knob("Contrast", -100f, 100f, 0f, "%")),
    POSTER("Posterize", "Colors", Knob("Steps", 2f, 24f, 5f)),
    THRESH("Black and white", "Colors", Knob("Threshold", 1f, 99f, 50f, "%"), Knob("Soft edge", 0f, 50f, 3f, "%"), Knob("White becomes", 0, "White", "Clear")),
    INVERT("Negative", "Colors", Knob("Strength", 0f, 100f, 100f, "%")),
    CLEAR("Color to clear", "Colors", Knob("Tolerance", 1f, 100f, 100f, "%")),
    FRINGE("Color fringes", "Colors", Knob("Shift", 1f, 40f, 5f, "px"), Knob("Direction", 0f, 180f, 0f, "°")),
    OILS("Oil painting", "Art", Knob("Brush", 1f, 12f, 4f, "px"), Knob("Detail", 4f, 60f, 24f)),
    BLOCKS("Pixels", "Art", Knob("Size", 2f, 100f, 14f, "px")),
    HALFTONE("Halftone", "Art", Knob("Dots", 4f, 60f, 11f, "px"), Knob("Angle", 0f, 90f, 45f, "°"), Knob("Kind", 0, "Dots", "Lines"), Knob("Ink", 0, "Black", "Colors"), Knob("Between", 0, "White", "Clear")),
    LINES("Find outlines", "Art", Knob("Width", 1f, 8f, 1.6f, "px"), Knob("Sensitivity", 1f, 100f, 45f, "%"), Knob("On", 1, "The picture", "White", "Clear")),
    EMBOSS("Emboss", "Art", Knob("Depth", 1f, 100f, 40f, "%"), Knob("Light from", 0f, 360f, 225f, "°"), Knob("Width", 1f, 12f, 1.5f, "px"), Knob("Colors", 0, "Keep", "Gray")),
    NOISE("Noise", "Art", Knob("Strength", 1f, 100f, 18f, "%"), Knob("Grain", 1f, 12f, 1f, "px"), Knob("Kind", 0, "Gray", "Colored")),
    WAVE("Waves", "Shape", Knob("Height", 1f, 80f, 8f, "px"), Knob("Length", 8f, 400f, 70f, "px"), Knob("Direction", 0, "Sideways", "Upwards", "Both")),
    SPREAD("Scatter pixels", "Shape", Knob("Distance", 1f, 60f, 9f, "px"), Knob("How many", 1f, 100f, 100f, "%")),
    OUTLINE("Outline", "Shape", Knob("Width", 1f, 40f, 6f, "px"), Knob("Soft edge", 0f, 100f, 0f, "%"), Knob("Paint", 0, "Keep", "Only outline")),
    SHADOW("Drop shadow", "Shape", Knob("Distance", 0f, 100f, 16f, "px"), Knob("Falls to", 0f, 360f, 45f, "°"), Knob("Blur", 0f, 60f, 10f, "px"), Knob("Strength", 5f, 100f, 45f, "%"));

    /** Has a color of its own. */
    val colored get() = this == CLEAR || this == OUTLINE || this == SHADOW
    val color get() = if (this == CLEAR) 0xFFFFFF else if (this == OUTLINE) 0xFFFFFF else 0x101828
    companion object { val GROUPS = listOf("Focus", "Light", "Colors", "Art", "Shape") }
}

/** A filter and how it is set. */
class Filtering(val fx: Fx, val v: FloatArray = FloatArray(fx.knobs.size) { fx.knobs[it].start }, var color: Int = fx.color) {
    fun copy() = Filtering(fx, v.copyOf(), color)
    private operator fun get(i: Int) = v[i]
    private fun pick(i: Int) = Math.round(v[i])

    fun toJson(): JSONObject = JSONObject().put("fx", fx.name).put("color", color).put("v", JSONArray().also { a -> v.forEach { a.put(it.toDouble()) } })

    /** How far around a point one has to look to know what becomes of it. */
    val pad: Int get() = when (fx) {
        Fx.SOFT -> boxes(v[0]).sum(); Fx.BLOOM -> boxes(v[0]).sum(); Fx.MOTION -> ceil(v[0] / 2).toInt() + 1; Fx.LENS -> ceil(v[0]).toInt() + 1; Fx.SHARP -> boxes(v[0]).sum(); Fx.CLEAN -> Math.round(v[0])
        Fx.FRINGE -> ceil(v[0]).toInt() + 1; Fx.OILS -> Math.round(v[0]); Fx.BLOCKS -> ceil(v[0]).toInt(); Fx.HALFTONE -> ceil(v[0] * 1.5f).toInt() + 1; Fx.LINES -> ceil(v[0] * 2).toInt() + 3; Fx.EMBOSS -> ceil(v[2]).toInt() + 2
        Fx.WAVE -> ceil(v[0]).toInt() + 2; Fx.SPREAD -> ceil(v[0]).toInt() + 1; Fx.OUTLINE -> ceil(v[0]).toInt() + 2; Fx.SHADOW -> ceil(v[0]).toInt() + boxes(v[2]).sum() + 1; else -> 0
    }
    /** Paint can get to where there was none. */
    val spreads get() = fx in SPREADS

    /** What becomes of one tile. [tile] gives the picture as it was; the result holds premultiplied pixels. */
    fun tile(k: Long, out: IntArray, tile: (Long) -> Bitmap?) {
        val pad = pad; val s = TS + 2 * pad; val a = IntArray(s * s); val part = IntArray(TS * TS); val far = (pad + TS - 1) shr TS_SHIFT; var any = false
        for (j in -far..far) for (i in -far..far) {
            val b = tile(tileKey(keyX(k) + i, keyY(k) + j)) ?: continue; Px.read(b, part); any = true
            val ox = pad + i * TS; val oy = pad + j * TS; val x0 = max(0, -ox); val x1 = min(TS, s - ox); if (x0 >= x1) continue
            for (y in max(0, -oy) until min(TS, s - oy)) System.arraycopy(part, y * TS + x0, a, (oy + y) * s + ox + x0, x1 - x0)
        }
        if (!any) { java.util.Arrays.fill(out, 0); return }
        val r = run(a, s, s, keyX(k) * TS - pad, keyY(k) * TS - pad)
        for (y in 0 until TS) System.arraycopy(r, (y + pad) * s + pad, out, y * TS, TS)
    }

    /** Works on [w] x [h] premultiplied pixels, the first of which lies at ([ox], [oy]). The outermost [pad] of them come out wrong. */
    fun run(a: IntArray, w: Int, h: Int, ox: Int, oy: Int): IntArray = when (fx) {
        Fx.SOFT -> soft(a, w, h, v[0])
        Fx.MOTION -> { val n = max(2, Math.round(v[0])); val c = cos(v[1] * RAD); val s = -sin(v[1] * RAD); along(a, w, h, n) { (it - (n - 1) / 2f) * c to (it - (n - 1) / 2f) * s } }
        Fx.LENS -> lens(a, w, h)
        Fx.SHARP -> { val b = soft(a, w, h, v[0]); val k = v[1] / 100; IntArray(a.size) { i -> val p = a[i]; val q = b[i]; val al = p ushr 24; if (al == 0) 0 else join(al) { s -> val z = (q ushr 24).coerceAtLeast(1); val m = (q ushr s and 255) * al.toFloat() / z; (p ushr s and 255) + ((p ushr s and 255) - m) * k } } }
        Fx.CLEAN -> clean(a, w, h)
        Fx.BLOOM -> bloom(a, w, h)
        Fx.DODGE -> { val e = v[0] / 100; val on = pick(1); each(a) { rgb -> tint(rgb) { c -> val x = c / 255f; val y = when (on) { 0 -> if (e > 0) e * .55f + x * (1 - e * .55f) else ((x + e * .55f) / (1 + e * .55f)).coerceAtLeast(0f); 1 -> x.pow(1 / (1 + e * if (e > 0) 1.6f else .62f)); else -> x * (1 + e * .8f) }; y * 255 } } }
        Fx.LEVELS -> { val lo = v[0] / 100; val hi = max(v[1] / 100, lo + .01f); val g = 2f.pow(-v[2] / 50); val t = IntArray(256) { (((it / 255f - lo) / (hi - lo)).coerceIn(0f, 1f).pow(g) * 255 + .5f).toInt() }; each(a) { c -> t[c ushr 16 and 255] shl 16 or (t[c ushr 8 and 255] shl 8) or t[c and 255] } }
        Fx.COLORS -> { val t = Tone(v[0], v[1] / 100, v[2] / 100, v[3] / 100); if (t.plain) a else each(a, t::of) }
        Fx.POSTER -> { val n = Math.round(v[0]) - 1; val t = IntArray(256) { Math.round(Math.round(it / 255f * n) * 255f / n) }; each(a) { c -> t[c ushr 16 and 255] shl 16 or (t[c ushr 8 and 255] shl 8) or t[c and 255] } }
        Fx.THRESH -> { val at = v[0] * 2.55f; val wide = max(.5f, v[1] * 2.55f); val clear = pick(2) == 1; IntArray(a.size) { i -> val p = a[i]; val al = p ushr 24; if (al == 0) 0 else { val l = light(p) * 255f / al; val k = ((l - at) / wide * .5f + .5f).coerceIn(0f, 1f); if (clear) (al * (1 - k) + .5f).toInt() shl 24 else { val g = (al * k + .5f).toInt(); al shl 24 or (g shl 16) or (g shl 8) or g } } } }
        Fx.INVERT -> { val k = v[0] / 100; IntArray(a.size) { i -> val p = a[i]; val al = p ushr 24; if (al == 0) 0 else join(al) { s -> val c = (p ushr s and 255).toFloat(); c + (al - 2 * c) * k } } }
        Fx.CLEAR -> clear(a)
        Fx.FRINGE -> { val dx = cos(v[1] * RAD) * v[0]; val dy = -sin(v[1] * RAD) * v[0]; val red = Px.R; val blue = Px.B; IntArray(a.size) { i -> val x = i % w; val y = i / w; val p = a[i]; val q = look(a, w, h, x + dx, y + dy); val r = look(a, w, h, x - dx, y - dy); val al = max(p ushr 24, max(q ushr 24, r ushr 24)); al shl 24 or (min(al, q ushr red and 255) shl red) or (p and 0xFF00) or (min(al, r ushr blue and 255) shl blue) } }
        Fx.OILS -> oils(a, w, h)
        Fx.BLOCKS -> blocks(a, w, h, ox, oy)
        Fx.HALFTONE -> halftone(a, w, h, ox, oy)
        Fx.LINES -> lines(a, w, h)
        Fx.EMBOSS -> emboss(a, w, h)
        Fx.NOISE -> { val k = v[0] / 100 * 160; val g = v[1]; val own = pick(2) == 1; IntArray(a.size) { i -> val p = a[i]; val al = p ushr 24; if (al == 0) 0 else { val x = ox + i % w; val y = oy + i / w; val u = grain(x, y, g, 0); join(al) { s -> (p ushr s and 255) + (if (own) grain(x, y, g, 1 + s) else u) * k * al / 255 } } } }
        Fx.WAVE -> { val high = v[0]; val k = 6.2831855f / v[1]; val way = pick(2); IntArray(a.size) { i -> val x = i % w; val y = i / w; look(a, w, h, x + (if (way == 1) 0f else high * sin((oy + y) * k)), y + (if (way == 0) 0f else high * sin((ox + x) * k + 1f))) } }
        Fx.SPREAD -> { val far = v[0]; val many = (v[1] * 2.56f).toInt(); IntArray(a.size) { i -> val x = i % w; val y = i / w; val n = Fields.hash(ox + x, oy + y, 5); if ((n and 255) >= many) a[i] else { val t = (n ushr 8 and 1023) / 1024f * 6.2831855f; val r = far * sqrt((n ushr 18 and 1023) / 1024f); a[(y + Math.round(r * sin(t))).coerceIn(0, h - 1) * w + (x + Math.round(r * cos(t))).coerceIn(0, w - 1)] } } }
        Fx.OUTLINE -> outline(a, w, h)
        Fx.SHADOW -> shadow(a, w, h)
    }

    // ---------------------------------------------------------------- focus

    private inline fun along(a: IntArray, w: Int, h: Int, n: Int, at: (Int) -> Pair<Float, Float>): IntArray {
        val dx = IntArray(n); val dy = IntArray(n); for (i in 0 until n) { val (x, y) = at(i); dx[i] = Math.round(x); dy[i] = Math.round(y) }
        val out = IntArray(a.size); val pad = pad
        for (y in pad until h - pad) for (x in pad until w - pad) {
            var c0 = n / 2; var c1 = n / 2; var c2 = n / 2; var c3 = n / 2
            for (i in 0 until n) { val p = a[(y + dy[i]) * w + x + dx[i]]; c0 += p and 255; c1 += p ushr 8 and 255; c2 += p ushr 16 and 255; c3 += p ushr 24 }
            out[y * w + x] = c3 / n shl 24 or (c2 / n shl 16) or (c1 / n shl 8) or c0 / n
        }
        return out
    }

    /** Points of light become discs, as behind a wide open lens. */
    private fun lens(a: IntArray, w: Int, h: Int): IntArray {
        val r = v[0]; val pad = pad; val boost = v[1] / 100 * 9; val n = ceil(r).toInt(); val out = IntArray(a.size)
        // running sums of each row, light places counting for more
        val s = Array(4) { FloatArray((w + 1) * h) }; val m = FloatArray((w + 1) * h)
        for (y in 0 until h) for (x in 0 until w) { val p = a[y * w + x]; val al = p ushr 24; val l = if (al == 0) 0f else light(p) / al.toFloat(); val k = 1 + boost * l * l * l * l; val i = y * (w + 1) + x; for (q in 0..3) s[q][i + 1] = s[q][i] + (p ushr (q * 8) and 255) * k; m[i + 1] = m[i] + k }
        val half = IntArray(2 * n + 1) { val d = it - n; val q = (r + .3f) * (r + .3f) - d * d; if (q <= 0) -1 else sqrt(q).toInt() }
        for (y in pad until h - pad) for (x in pad until w - pad) {
            var c0 = 0f; var c1 = 0f; var c2 = 0f; var c3 = 0f; var k = 0f
            for (j in -n..n) { val e = half[j + n]; if (e < 0) continue; val i = (y + j) * (w + 1) + x; val f = i - e; val t = i + e + 1; c0 += s[0][t] - s[0][f]; c1 += s[1][t] - s[1][f]; c2 += s[2][t] - s[2][f]; c3 += s[3][t] - s[3][f]; k += m[t] - m[f] }
            val al = (c3 / k + .5f).toInt().coerceIn(0, 255)
            out[y * w + x] = al shl 24 or ((c2 / k + .5f).toInt().coerceIn(0, al) shl 16) or ((c1 / k + .5f).toInt().coerceIn(0, al) shl 8) or (c0 / k + .5f).toInt().coerceIn(0, al)
        }
        return out
    }

    /** Evens out neighbors that differ little, and leaves edges alone. */
    private fun clean(a: IntArray, w: Int, h: Int): IntArray {
        val r = Math.round(v[0]); val t = v[1] * 2.55f; val out = IntArray(a.size); val near = FloatArray(1024) { d -> val x = d / 3f / t; if (x >= 1) 0f else (1 - x * x) * (1 - x * x) }
        for (y in r until h - r) for (x in r until w - r) {
            val p = a[y * w + x]; if (p ushr 24 == 0) continue; val b0 = p and 255; val b1 = p ushr 8 and 255; val b2 = p ushr 16 and 255; val b3 = p ushr 24
            var c0 = 0f; var c1 = 0f; var c2 = 0f; var c3 = 0f; var k = 0f
            for (j in -r..r) { var i = (y + j) * w + x - r; for (z in -r..r) { val q = a[i++]; val q0 = q and 255; val q1 = q ushr 8 and 255; val q2 = q ushr 16 and 255; val q3 = q ushr 24; val f = near[min(1023, abs(q0 - b0) + abs(q1 - b1) + abs(q2 - b2) + abs(q3 - b3))]; if (f == 0f) continue; c0 += q0 * f; c1 += q1 * f; c2 += q2 * f; c3 += q3 * f; k += f } }
            out[y * w + x] = (c3 / k + .5f).toInt() shl 24 or ((c2 / k + .5f).toInt() shl 16) or ((c1 / k + .5f).toInt() shl 8) or (c0 / k + .5f).toInt()
        }
        return out
    }

    // ---------------------------------------------------------------- light and color

    private fun bloom(a: IntArray, w: Int, h: Int): IntArray {
        val from = v[2] / 100; val k = v[1] / 100
        val lit = IntArray(a.size) { i -> val p = a[i]; val al = p ushr 24; if (al == 0) 0 else { val l = light(p) / al.toFloat(); val f = ((l - from) / (1 - from)).coerceIn(0f, 1f); join((al * f + .5f).toInt()) { s -> (p ushr s and 255) * f } } }
        val b = soft(lit, w, h, v[0])
        // light is added the way it is on film: never more than white
        return IntArray(a.size) { i -> val p = a[i]; val q = b[i]; val pa = p ushr 24; val qa = min(255f, (q ushr 24) * k); val al = (255 - (255 - pa) * (255 - qa) / 255 + .5f).toInt().coerceIn(0, 255); join(al) { s -> val c = (p ushr s and 255).toFloat(); val e = min(255f, (q ushr s and 255) * k); c + e - c * e / 255 } }
    }

    /** One color becomes glass, and what was mixed with it keeps only the rest: white paper goes, pencil strokes stay. */
    private fun clear(a: IntArray): IntArray {
        val t = v[0] / 100; val c = floatArrayOf((color ushr 16 and 255) / 255f, (color ushr 8 and 255) / 255f, (color and 255) / 255f); var last = 0; var to = 0
        return IntArray(a.size) { i ->
            val p = a[i]; if (p ushr 24 == 0) 0 else if (p == last) to else {
                val q = Px.toArgb(p); val e = floatArrayOf((q ushr 16 and 255) / 255f, (q ushr 8 and 255) / 255f, (q and 255) / 255f); var need = 0f
                for (n in 0..2) need = max(need, if (e[n] > c[n]) (e[n] - c[n]) / (1 - c[n]) else if (e[n] < c[n]) (c[n] - e[n]) / c[n] else 0f)
                val f = min(1f, need / t); var rgb = 0; if (f > 0f) for (n in 0..2) rgb = rgb shl 8 or (((e[n] - c[n]) / f + c[n]).coerceIn(0f, 1f) * 255 + .5f).toInt()
                last = p; to = Px.premul(0xFF shl 24 or rgb, ((q ushr 24) * f + .5f).toInt()); to
            }
        }
    }

    // ---------------------------------------------------------------- art

    /** Each point takes the color that its surroundings have most of. */
    private fun oils(a: IntArray, w: Int, h: Int): IntArray {
        val r = Math.round(v[0]); val n = Math.round(v[1]); val out = IntArray(a.size); val round = IntArray(2 * r + 1) { sqrt((r + .4f) * (r + .4f) - (it - r) * (it - r)).toInt() }
        val bin = ByteArray(a.size) { (light(a[it]) * n / 256).toByte() }; val c = IntArray(n + 1); val s = Array(4) { IntArray(n + 1) }
        for (y in r until h - r) {
            java.util.Arrays.fill(c, 0); for (q in s) java.util.Arrays.fill(q, 0)
            fun put(i: Int, k: Int) { val p = a[i]; val b = bin[i].toInt(); c[b] += k; s[0][b] += k * (p and 255); s[1][b] += k * (p ushr 8 and 255); s[2][b] += k * (p ushr 16 and 255); s[3][b] += k * (p ushr 24) }
            for (j in -r..r) for (i in -round[j + r]..round[j + r]) put((y + j) * w + r + i, 1)
            for (x in r until w - r) {
                var best = 0; for (b in 1..n) if (c[b] > c[best]) best = b
                val m = c[best]; out[y * w + x] = s[3][best] / m shl 24 or (s[2][best] / m shl 16) or (s[1][best] / m shl 8) or s[0][best] / m
                if (x + 1 < w - r) for (j in -r..r) { val e = round[j + r]; put((y + j) * w + x - e, -1); put((y + j) * w + x + 1 + e, 1) }
            }
        }
        return out
    }

    private fun blocks(a: IntArray, w: Int, h: Int, ox: Int, oy: Int): IntArray {
        val g = max(2, Math.round(v[0])); val out = IntArray(a.size); var y = Math.floorDiv(oy, g) * g - oy
        while (y < h) { var x = Math.floorDiv(ox, g) * g - ox; while (x < w) { val c = mean(a, w, h, x, y, x + g, y + g); for (j in max(0, y) until min(h, y + g)) for (i in max(0, x) until min(w, x + g)) out[j * w + i] = c; x += g }; y += g }
        return out
    }
    private fun mean(a: IntArray, w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int): Int {
        var c0 = 0L; var c1 = 0L; var c2 = 0L; var c3 = 0L; var n = 0
        for (j in max(0, y0) until min(h, y1)) for (i in max(0, x0) until min(w, x1)) { val p = a[j * w + i]; c0 += p and 255; c1 += p ushr 8 and 255; c2 += p ushr 16 and 255; c3 += p ushr 24; n++ }
        if (n == 0) return 0; val r = n / 2; return ((c3 + r) / n).toInt() shl 24 or (((c2 + r) / n).toInt() shl 16) or (((c1 + r) / n).toInt() shl 8) or ((c0 + r) / n).toInt()
    }

    private fun halftone(a: IntArray, w: Int, h: Int, ox: Int, oy: Int): IntArray {
        val g = v[0]; val c = cos(v[1] * RAD); val s = sin(v[1] * RAD); val rows = pick(2) == 1; val own = pick(3) == 1; val clear = pick(4) == 1; val b = soft(a, w, h, max(1f, g * .28f)); val seen = HashMap<Long, Int>()
        return IntArray(a.size) { i ->
            val al = a[i] ushr 24; if (al == 0 && b[i] ushr 24 == 0) return@IntArray 0
            val x = ox + i % w + .5f; val y = oy + i / w + .5f; val u = (x * c - y * s) / g; val t = (x * s + y * c) / g; val cu = floor(u); val ct = floor(t)
            // the tone in the middle of the cell, or for lines right here across them
            val at = if (rows) { val q = (t - ct - .5f) * g; look(b, w, h, i % w - s * q, i / w - c * q) } else seen.getOrPut(cu.toLong() shl 32 xor (ct.toLong() and 0xFFFFFFFFL)) { val mx = (cu + .5f) * g; val my = (ct + .5f) * g; look(b, w, h, mx * c + my * s - ox - .5f, -mx * s + my * c - oy - .5f) }
            val cover = at ushr 24; val dark = if (cover == 0) 0f else (1 - light(at) / cover.toFloat()) * cover / 255f
            val ink = (if (own) max(dark, cover / 255f * .30f) else dark).let { Krita.tone(it, u, t, if (rows) 1 else 0, g) }
            val e = if (own) { val q = max(1, cover); min(255, (at ushr 16 and 255) * 255 / q) shl 16 or (min(255, (at ushr 8 and 255) * 255 / q) shl 8) or min(255, (at and 255) * 255 / q) } else 0
            if (clear) { val k = (max(al, cover) * ink + .5f).toInt(); join(k) { z -> (e ushr z and 255) * k / 255f } } else join(al) { z -> al * (1 - ink) + (e ushr z and 255) * ink * al / 255f }
        }
    }

    private fun lines(a: IntArray, w: Int, h: Int): IntArray {
        val wide = v[0]; val b = if (wide > 1.2f) soft(a, w, h, wide * .5f) else a; val on = pick(2); val k = (.4f + v[1] / 100 * v[1] / 100 * 14) / 255f; val n = max(1, Math.round(wide * .5f))
        return IntArray(a.size) { i ->
            val x = i % w; val y = i / w; if (x < n || y < n || x >= w - n || y >= h - n) return@IntArray 0
            var g = 0f; var z = 0
            while (z < 32) { fun p(q: Int): Int { return b[q] ushr z and 255 }; val u = i - n * w; val d = i + n * w; val gx = p(u + n) + 2 * p(i + n) + p(d + n) - p(u - n) - 2 * p(i - n) - p(d - n); val gy = p(d - n) + 2 * p(d) + p(d + n) - p(u - n) - 2 * p(u) - p(u + n); g = max(g, hypot(gx.toFloat(), gy.toFloat()) / 4); z += 8 }
            val m = ((g * k) - .18f).coerceIn(0f, 1f); val e = m * m * (3 - 2 * m)
            when (on) { 2 -> (e * 255 + .5f).toInt() shl 24
                1 -> { val al = max(a[i] ushr 24, (e * 255).toInt()); val c = (al * (1 - e) + .5f).toInt(); al shl 24 or (c shl 16) or (c shl 8) or c }
                else -> { val p = a[i]; val al = max(p ushr 24, (e * 255).toInt()); join(al) { s -> (p ushr s and 255) * (1 - e) } } }
        }
    }

    private fun emboss(a: IntArray, w: Int, h: Int): IntArray {
        val d = v[2]; val dx = cos(v[1] * RAD) * d; val dy = -sin(v[1] * RAD) * d; val k = v[0] / 100 * 2.4f; val gray = pick(3) == 1
        return IntArray(a.size) { i -> val p = a[i]; val al = p ushr 24; if (al == 0) 0 else { val x = i % w; val y = i / w
            // where there is no paint it is as high as white paper
            fun high(q: Int) = light(q) + 255 - (q ushr 24)
            val e = (high(look(a, w, h, x - dx, y - dy)) - high(look(a, w, h, x + dx, y + dy))) * k; join(al) { s -> ((if (gray) 128f * al / 255 else (p ushr s and 255).toFloat()) + e * al / 255) } } }
    }

    // ---------------------------------------------------------------- shape

    /** A line around everything painted, like the white edge of a sticker. */
    private fun outline(a: IntArray, w: Int, h: Int): IntArray {
        val r = v[0]; val n = ceil(r).toInt() + 1; val feather = max(1f, r * v[1] / 100); val only = pick(2) == 1; val c = Px.premul(0xFF shl 24 or color)
        // how far it is to the next paint: first along the columns, then across them
        val up = FloatArray(a.size) { 1e6f }
        for (x in 0 until w) { var d = 1e6f; for (y in 0 until h) { val al = a[y * w + x] ushr 24; d = if (al > 127) .5f - (al - 127.5f) / 255 else d + 1; up[y * w + x] = d }; d = 1e6f; for (y in h - 1 downTo 0) { val al = a[y * w + x] ushr 24; d = if (al > 127) .5f - (al - 127.5f) / 255 else d + 1; if (d < up[y * w + x]) up[y * w + x] = d } }
        return IntArray(a.size) { i ->
            val x = i % w; val y = i / w; var best = 1e9f; for (q in max(0, x - n)..min(w - 1, x + n)) { val d = up[y * w + q]; if (d > n) continue; val e = d * d + (q - x) * (q - x); if (e < best) best = e }
            val m = if (best > 1e8f) 0f else ((r - sqrt(best) + .5f) / feather).coerceIn(0f, 1f); val p = a[i]; val al = p ushr 24; val f = m * (255 - al) / 255
            if (only) { val z = (m * (255 - al) + .5f).toInt(); join(z) { s -> (c ushr s and 255) * z / 255f } } else if (f <= 0f) p else join(min(255, (al + 255 * f + .5f).toInt())) { s -> (p ushr s and 255) + (c ushr s and 255) * f }
        }
    }

    private fun shadow(a: IntArray, w: Int, h: Int): IntArray {
        val dx = Math.round(cos(v[1] * RAD) * v[0]); val dy = Math.round(sin(v[1] * RAD) * v[0]); val b = if (v[2] >= 1) soft(a, w, h, v[2]) else a; val c = Px.premul(0xFF shl 24 or color); val k = v[3] / 100
        return IntArray(a.size) { i -> val x = i % w - dx; val y = i / w - dy; val p = a[i]; if (x < 0 || y < 0 || x >= w || y >= h) p else { val al = p ushr 24; val f = (b[y * w + x] ushr 24) * k * (255 - al) / 65025f; if (f <= 0f) p else join(min(255, (al + 255 * f + .5f).toInt())) { s -> (p ushr s and 255) + (c ushr s and 255) * f } } }
    }

    companion object {
        private const val RAD = .017453292f
        private val SPREADS = setOf(Fx.SOFT, Fx.MOTION, Fx.LENS, Fx.BLOOM, Fx.FRINGE, Fx.OILS, Fx.BLOCKS, Fx.HALFTONE, Fx.LINES, Fx.WAVE, Fx.SPREAD, Fx.OUTLINE, Fx.SHADOW)

        fun of(o: JSONObject?): Filtering? { val fx = Fx.entries.firstOrNull { it.name == o?.optString("fx") } ?: return null; val a = o!!.optJSONArray("v")
            return Filtering(fx, FloatArray(fx.knobs.size) { val k = fx.knobs[it]; (a?.optDouble(it, k.start.toDouble())?.toFloat() ?: k.start).coerceIn(k.lo, k.hi) }, o.optInt("color", fx.color)) }

        /** How light a premultiplied pixel is, 0 to 255. */
        private val RED = if (Px.R == 0) 77 else 29; private val BLUE = 106 - RED
        fun light(p: Int) = ((p and 255) * RED + (p ushr 8 and 255) * 150 + (p ushr 16 and 255) * BLUE + 128) shr 8

        /** A pixel of cover [al] with the colors [f] gives for the places 0, 8 and 16. */
        private inline fun join(al: Int, f: (Int) -> Float): Int { val m = al.toFloat(); return al shl 24 or ((f(16).coerceIn(0f, m) + .5f).toInt() shl 16) or ((f(8).coerceIn(0f, m) + .5f).toInt() shl 8) or (f(0).coerceIn(0f, m) + .5f).toInt() }
        private inline fun tint(rgb: Int, f: (Int) -> Float): Int = whole(f(rgb ushr 16 and 255)) shl 16 or (whole(f(rgb ushr 8 and 255)) shl 8) or whole(f(rgb and 255))
        private fun whole(x: Float) = (x + .5f).toInt().coerceIn(0, 255)
        /** Every color by itself. */
        private inline fun each(a: IntArray, f: (Int) -> Int): IntArray { var last = 0; var to = 0; return IntArray(a.size) { i -> val p = a[i]; if (p ushr 24 == 0) 0 else if (p == last) to else { last = p; to = Px.premul(0xFF shl 24 or f(Px.toArgb(p) and 0xFFFFFF), p ushr 24); to } } }

        /** The picture between its points. */
        private fun look(a: IntArray, w: Int, h: Int, x: Float, y: Float): Int {
            val u = x.coerceIn(0f, w - 1.001f); val t = y.coerceIn(0f, h - 1.001f); val ix = u.toInt(); val iy = t.toInt(); val fx = ((u - ix) * 256).toInt(); val fy = ((t - iy) * 256).toInt(); val i = iy * w + ix
            val p = mix(a[i], a[i + 1], fx); val q = mix(a[i + w], a[i + w + 1], fx); return mix(p, q, fy)
        }
        private fun mix(p: Int, q: Int, f: Int): Int { if (p == q) return p; val g = 256 - f; return (((p and 0xFF00FF) * g + (q and 0xFF00FF) * f + 0x800080) ushr 8 and 0xFF00FF) or (((p ushr 8 and 0xFF00FF) * g + (q ushr 8 and 0xFF00FF) * f + 0x800080) and 0xFF00FF.inv()) }

        /** -1 to 1, the same for the same place. */
        private fun grain(x: Int, y: Int, g: Float, n: Int): Float { if (g < 1.5f) return (Fields.hash(x, y, 31 + n) and 1023) / 511.5f - 1
            fun at(a: Int, b: Int) = (Fields.hash(a, b, 31 + n) and 1023) / 511.5f - 1
            val u = x / g; val t = y / g; val a = floor(u).toInt(); val b = floor(t).toInt(); val p = u - a; val q = t - b; val top = at(a, b) + (at(a + 1, b) - at(a, b)) * p; return (top + (at(a, b + 1) + (at(a + 1, b + 1) - at(a, b + 1)) * p - top) * q) * 1.5f }

        /** Three even blurs in a row come close to a perfect one. */
        fun boxes(r: Float): IntArray { val s = max(.3f, r * .5f); val ideal = sqrt(12 * s * s / 3 + 1); var lo = floor(ideal).toInt(); if (lo % 2 == 0) lo--; val m = Math.round((12 * s * s - 3 * lo * lo - 12 * lo - 9) / (-4 * lo - 4)); return IntArray(3) { ((if (it < m) lo else lo + 2) - 1) / 2 } }
        fun soft(a: IntArray, w: Int, h: Int, r: Float): IntArray { var p = a; for (n in boxes(r)) if (n > 0) { p = flip(p, w, h, n); p = flip(p, h, w, n) }; return if (p === a) a.copyOf() else p }

        /** Evens out along the rows and lays the result on its side. */
        private fun flip(src: IntArray, w: Int, h: Int, r: Int): IntArray {
            val out = IntArray(src.size); val div = 2 * r + 1; val half = div / 2; val mul = 65536 / div + 1
            for (y in 0 until h) {
                val row = y * w; var c0 = half; var c1 = half; var c2 = half; var c3 = half; val last = w - 1
                for (x in 0..min(r, last)) { val p = src[row + x]; c0 += p and 255; c1 += p ushr 8 and 255; c2 += p ushr 16 and 255; c3 += p ushr 24 }
                var o = y
                for (x in 0 until w) {
                    out[o] = (c3 * mul ushr 16 shl 24) or (c2 * mul ushr 16 shl 16) or (c1 * mul ushr 16 shl 8) or (c0 * mul ushr 16); o += h
                    if (x + r + 1 <= last) { val p = src[row + x + r + 1]; c0 += p and 255; c1 += p ushr 8 and 255; c2 += p ushr 16 and 255; c3 += p ushr 24 }
                    if (x - r >= 0) { val p = src[row + x - r]; c0 -= p and 255; c1 -= p ushr 8 and 255; c2 -= p ushr 16 and 255; c3 -= p ushr 24 }
                }
            }
            return out
        }
    }
}
