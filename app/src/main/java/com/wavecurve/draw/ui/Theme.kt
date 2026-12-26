package com.wavecurve.draw.ui

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * Colors in OKLCH: lightness as the eye sees it, strength, and hue in degrees. Turning only the hue there keeps
 * contrast as it was, so text stays readable whatever color the app wears.
 */
class Lch(val l: Float, val c: Float, val h: Float) {

    /** As sRGB; colors no screen can show lose strength until they fit. */
    fun argb(alpha: Int = 255): Int {
        var lo = 0f; var hi = c
        rgb(l, c, h)?.let { return (alpha shl 24) or it }
        repeat(9) { val m = (lo + hi) / 2; if (rgb(l, m, h) != null) lo = m else hi = m }
        return (alpha shl 24) or (rgb(l, lo, h) ?: rgb(l, 0f, h) ?: 0)
    }

    companion object {
        /** Halfway colors that look halfway: mixed as light, not by turning the hue. */
        fun mix(p: Lch, q: Lch, t: Float): Lch {
            fun a(c: Lch) = c.c * cos(c.h * PI / 180)
            fun b(c: Lch) = c.c * sin(c.h * PI / 180)
            val x = a(p) + (a(q) - a(p)) * t; val y = b(p) + (b(q) - b(p)) * t
            return Lch(p.l + (q.l - p.l) * t, hypot(x, y).toFloat(), Math.toDegrees(atan2(y, x)).toFloat())
        }

        fun of(argb: Int): Lch {
            fun lin(s: Int): Double { val v = ((argb ushr s) and 255) / 255.0; return if (v <= .04045) v / 12.92 else ((v + .055) / 1.055).pow(2.4) }
            val r = lin(16); val g = lin(8); val b = lin(0)
            val l = cbrt(.4122214708 * r + .5363325363 * g + .0514459929 * b)
            val m = cbrt(.2119034982 * r + .6806995451 * g + .1073969566 * b)
            val s = cbrt(.0883024619 * r + .2817188376 * g + .6299787005 * b)
            val a = 1.9779984951 * l - 2.4285922050 * m + .4505937099 * s; val q = .0259040371 * l + .7827717662 * m - .8086757660 * s
            return Lch((.2104542553 * l + .7936177850 * m - .0040720468 * s).toFloat(), hypot(a, q).toFloat(), Math.toDegrees(atan2(q, a)).toFloat())
        }

        private fun rgb(l: Float, c: Float, h: Float): Int? {
            val t = h * PI / 180; val a = c * cos(t); val b = c * sin(t)
            val x = (l + .3963377774 * a + .2158037573 * b).pow(3); val y = (l - .1055613458 * a - .0638541728 * b).pow(3); val z = (l - .0894841775 * a - 1.2914855480 * b).pow(3)
            fun out(v: Double): Int {
                if (v < -.0015 || v > 1.0015) return -1
                val u = v.coerceIn(0.0, 1.0)
                return Math.round((if (u <= .0031308) 12.92 * u else 1.055 * u.pow(1 / 2.4) - .055) * 255).toInt()
            }
            val r = out(4.0767416621 * x - 3.3077115913 * y + .2309699292 * z); val g = out(-1.2684380046 * x + 2.6097574011 * y - .3413193965 * z); val e = out(-.0041960863 * x - .7034186147 * y + 1.7076147010 * z)
            return if (r < 0 || g < 0 || e < 0) null else (r shl 16) or (g shl 8) or e
        }
    }
}

/**
 * The color the interface wears, as a place on the wheel: [hue] around it, [depth] from the airy middle (0)
 * to the deep, earthy rim (1). Orange at the rim is brown.
 */
class Theme(val hue: Float, val depth: Float) {
    private val accentL = .86f - .42f * depth.pow(.8f)
    private val accentC = if (depth < .3f) .11f + .08f * depth / .3f else .19f - .105f * (depth - .3f) / .7f
    /** Text and signs on top of the accent color: dark on the airy colors, white on the others. */
    val on: Int by lazy { if (accentL > .73f) map(0xFF0B3654.toInt()) else -1 }
    /** The accent, but never so pale that a line in it would vanish on white. */
    val line: Int by lazy { Lch(minOf(accentL, .66f), accentC, hue).argb() }
    val accent: Int = Lch(accentL, accentC, hue).argb()
    private val cache = HashMap<Int, Int>()

    /** Carries one of the original blue interface colors over to this theme. */
    fun map(argb: Int): Int = cache.getOrPut(argb) {
        val o = Lch.of(argb)
        if (o.c < .004f) return@getOrPut argb
        val dl = accentL - BASE.l
        val bell = 4 * o.l * (1 - o.l) * (if (dl > 0 && o.l < .6f) 0f else 1f)   // near-white and near-black stay put
        Lch((o.l + dl * bell).coerceIn(0f, 1f), o.c * accentC / BASE.c, hue + (o.h - BASE.h) * .5f).argb(argb ushr 24)
    }

    companion object {
        private val BASE = Lch.of(0xFF0E8FE0.toInt())
        val NAMED = listOf("Aqua" to null, "Sky" to Theme(232f, .10f), "Ocean" to Theme(256f, .62f), "Teal" to Theme(197f, .34f),
            "Mint" to Theme(163f, .10f), "Leaf" to Theme(140f, .30f), "Moss" to Theme(122f, .52f), "Forest" to Theme(152f, .82f),
            "Sand" to Theme(76f, .16f), "Caramel" to Theme(64f, .44f), "Brown" to Theme(52f, .78f), "Cocoa" to Theme(40f, 1f))

        /** Themes saved by version 1.1 measured depth differently. */
        fun from11(hue: Float, depth: Float) = Theme(hue, (((.86f - (.72f - .29f * depth)) / .42f).coerceIn(0f, 1f)).pow(1.25f))
    }
}
