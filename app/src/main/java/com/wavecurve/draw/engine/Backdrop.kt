package com.wavecurve.draw.engine

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import com.wavecurve.draw.ui.Lch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.hypot
import kotlin.math.max

/**
 * A gradient behind everything or on a layer of its own, between two points on the endless canvas. It goes on in its first
 * and last color beyond them, and can lie mirrored in water. Colors in between are mixed as light, so they stay clear.
 */
class Backdrop {
    var on = false
    /** Around the first point instead of from one to the other. */
    var round = false
    val colors = ArrayList<Int>()
    /** Where along the way each color sits, 0 to 1. */
    val at = ArrayList<Float>()
    var x0 = 0f; var y0 = 0f; var x1 = 0f; var y1 = 1000f
    var water = false; var shore = 0f

    /** Lets something below shine through. */
    val clear get() = colors.any { it ushr 24 != 255 }

    fun use(look: IntArray) { colors.clear(); at.clear(); look.forEachIndexed { i, c -> colors.add(c); at.add(i / (look.size - 1f)) }; on = true }

    fun looksLike(look: IntArray) = on && colors.size == look.size && look.indices.all { colors[it] == look[it] }

    /** Splits the widest gap; returns the new color's place in the list. */
    fun add(): Int {
        val i = (1 until colors.size).maxBy { at[it] - at[it - 1] }
        colors.add(i, between(colors[i - 1], colors[i], .5f)); at.add(i, (at[i - 1] + at[i]) / 2); return i
    }

    fun remove(i: Int) { if (colors.size <= 2) return; colors.removeAt(i); at.removeAt(i); at[0] = 0f; at[at.size - 1] = 1f }

    fun x(i: Int) = x0 + (x1 - x0) * at[i]
    fun y(i: Int) = y0 + (y1 - y0) * at[i]

    fun copy() = Backdrop().also { it.fromJson(toJson()) }

    private fun between(a: Int, b: Int, t: Float): Int {
        val alpha = Math.round((a ushr 24) + ((b ushr 24) - (a ushr 24)) * t)
        // what cannot be seen has no say in the hue
        val c = if (a ushr 24 == 0) b else if (b ushr 24 == 0) a else if (a == b) a else Lch.mix(Lch.of(a), Lch.of(b), t).argb()
        return (c and 0xFFFFFF) or (alpha shl 24)
    }

    private var madeOf = 0; private var mixed = IntArray(0); private var places = FloatArray(0)

    @Synchronized private fun shader(): Shader {
        val now = 31 * colors.hashCode() + at.hashCode()
        if (now != madeOf || mixed.isEmpty()) {
            val c = ArrayList<Int>(); val p = ArrayList<Float>()
            for (i in 1 until colors.size) { for (k in 0 until 10) { c.add(between(colors[i - 1], colors[i], k / 10f)); p.add(at[i - 1] + (at[i] - at[i - 1]) * k / 10f) } }
            c.add(colors.last()); p.add(1f); mixed = c.toIntArray(); places = p.toFloatArray(); madeOf = now
        }
        return if (round) RadialGradient(x0, y0, max(hypot(x1 - x0, y1 - y0), 1f), mixed, places, Shader.TileMode.CLAMP)
        else LinearGradient(x0, y0, if (x0 == x1 && y0 == y1) x1 + 1 else x1, y1, mixed, places, Shader.TileMode.CLAMP)
    }

    /** Fills a rectangle of the target, on which canvas point (x, y) lies at (x * scale + ox, y * scale + oy). One that is [clear] and has water needs a sheet of its own to be painted on. */
    fun paint(c: Canvas, scale: Float, ox: Float, oy: Float, l: Float, t: Float, r: Float, b: Float) {
        if (!on || colors.size < 2) return
        val p = Paint().apply { isDither = true }; val line = if (water) shore * scale + oy else Float.MAX_VALUE
        val m = Matrix().apply { setScale(scale, scale); postTranslate(ox, oy) }
        if (line > t) { p.shader = shader().apply { setLocalMatrix(m) }; c.drawRect(l, t, r, minOf(b, line), p) }
        if (line < b) {
            val top = max(t, line)
            p.shader = shader().apply { setLocalMatrix(Matrix(m).apply { preScale(1f, -1f, 0f, shore) }) }; c.drawRect(l, top, r, b, p)
            // water swallows a little light, more of it further down
            p.shader = LinearGradient(0f, line, 0f, line + 1400 * scale, 0x18062A44, 0x66041E38, Shader.TileMode.CLAMP)
            if (clear) p.blendMode = android.graphics.BlendMode.SRC_ATOP; c.drawRect(l, top, r, b, p)
        }
    }

    fun toJson(): JSONObject = JSONObject().put("on", on).put("round", round).put("water", water).put("shore", shore.toDouble()).put("line", JSONArray().put(x0.toDouble()).put(y0.toDouble()).put(x1.toDouble()).put(y1.toDouble()))
        .put("colors", JSONArray(colors)).put("at", JSONArray().also { a -> at.forEach { a.put(it.toDouble()) } })

    fun fromJson(o: JSONObject) {
        madeOf = 0; val c = o.optJSONArray("colors") ?: return; val a = o.optJSONArray("at") ?: return; val l = o.optJSONArray("line") ?: return
        colors.clear(); at.clear(); for (i in 0 until minOf(c.length(), a.length())) { colors.add(c.getInt(i)); at.add(a.getDouble(i).toFloat()) }
        x0 = l.getDouble(0).toFloat(); y0 = l.getDouble(1).toFloat(); x1 = l.getDouble(2).toFloat(); y1 = l.getDouble(3).toFloat()
        round = o.optBoolean("round"); water = o.optBoolean("water"); shore = o.optDouble("shore", 0.0).toFloat(); on = o.optBoolean("on") && colors.size >= 2
    }

    companion object {
        private fun sky(vararg c: Long) = IntArray(c.size) { c[it].toInt() }
        /** Skies to begin with, from noon to night. */
        val LOOKS = listOf(
            "Day" to sky(0xFF2F6FD2, 0xFF62AEEC, 0xFFC4E8F7), "Clear" to sky(0xFF0083C4, 0xFF10AEDF, 0xFFA8E6F6, 0xFFF6FDFF), "Morning" to sky(0xFF5E8FD8, 0xFFA9CBEC, 0xFFF6E0CC, 0xFFFBC9A2),
            "Golden" to sky(0xFF4E6D98, 0xFF93A9C2, 0xFFE6D6CB, 0xFFF7E3BE), "Sunset" to sky(0xFF2C3A7C, 0xFF8A5AA3, 0xFFEC7C78, 0xFFFDBB70, 0xFFFFEAB6), "Dusk" to sky(0xFF141F52, 0xFF4B4192, 0xFFA66DB2, 0xFFF1AEAA),
            "Night" to sky(0xFF030620, 0xFF0A1F60, 0xFF1064AC, 0xFF22BAD3), "Overcast" to sky(0xFF5B6F89, 0xFF95A7BA, 0xFFD3DCE2))
    }
}
