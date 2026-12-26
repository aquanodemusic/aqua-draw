package com.wavecurve.draw.engine

import java.util.Random
import kotlin.math.*

/** Noise, and seamless textures of weathered walls and leaves. Everything here is worked out from formulas; none of it is a photo. */
object Fields {
    const val N = 512

    fun hash(x: Int, y: Int, s: Int): Int { var h = x * 374761393 + y * 668265263 + s * 1274126177; h = (h xor (h ushr 13)) * 1274126177; h = (h xor (h ushr 15)) * 2057329163; return h xor (h ushr 16) }
    /** A number from 0 to 1 that belongs to this place. */
    fun at(x: Int, y: Int, s: Int): Float = (hash(x, y, s) and 0xFFFFFF) / 16777216f

    /** Soft hills between 0 and 1, about one unit wide. */
    fun noise(x: Float, y: Float, s: Int): Float {
        val fx = floor(x); val fy = floor(y); val i = fx.toInt(); val j = fy.toInt(); var u = x - fx; var v = y - fy
        u = u * u * (3 - 2 * u); v = v * v * (3 - 2 * v)
        val a = at(i, j, s); val b = at(i + 1, j, s); val c = at(i, j + 1, s); val d = at(i + 1, j + 1, s)
        return a + (b - a) * u + (c - a + (a - b - c + d) * u) * v
    }

    fun fbm(x: Float, y: Float, s: Int, octaves: Int = 4): Float { var v = 0f; var a = .5f; var t = 0f; var k = 1f; for (o in 0 until octaves) { v += a * noise(x * k, y * k, s + o * 17); t += a; a *= .5f; k *= 2.03f }; return v / t }

    /** Between two colors, without their cover. */
    fun mix(a: Int, b: Int, k: Float): Int {
        val q = (k.coerceIn(0f, 1f) * 256).toInt(); val r = a ushr 16 and 255; val g = a ushr 8 and 255; val u = a and 255
        return ((r + (((b ushr 16 and 255) - r) * q shr 8)) shl 16) or ((g + (((b ushr 8 and 255) - g) * q shr 8)) shl 8) or (u + (((b and 255) - u) * q shr 8))
    }

    fun step(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }

    /** A texture between its points; [x] and [y] in texels. */
    fun tex(t: FloatArray, x: Float, y: Float): Float {
        val fx = floor(x); val fy = floor(y); val u = x - fx; val v = y - fy; val i = fx.toInt() and 511; val j = (fy.toInt() and 511) shl 9; val i1 = (i + 1) and 511; val j1 = (j + 512) and (N * N - 1)
        val a = t[j + i]; val c = t[j1 + i]; val p = a + (t[j + i1] - a) * u; return p + (c + (t[j1 + i1] - c) * u - p) * v
    }

    /** Heights spread so that each is as frequent as any other: a threshold of .4 then covers just that share. */
    private fun even(a: FloatArray): FloatArray { val o = a.sortedArray(); return FloatArray(a.size) { i -> var q = o.binarySearch(a[i]); if (q < 0) q = -q - 1; q / a.size.toFloat() } }

    private fun soften(a: FloatArray, r: Int): FloatArray {
        var s = a
        repeat(2) { val o = FloatArray(s.size); val n = 2 * r + 1f; for (y in 0 until N) { val row = y shl 9; var q = 0f; for (x in -r..r) q += s[row + (x and 511)]; for (x in 0 until N) { o[(x shl 9) + y] = q / n; q += s[row + ((x + r + 1) and 511)] - s[row + ((x - r) and 511)] } }; s = o }
        return s
    }

    /**
     * Old render that has come off in level and upright scraps. Most marks are tiny and a few are very long, which is what
     * makes a wall look huge: half of them are under 1 % of the picture's height, a tenth over 6 %.
     */
    val scraps: FloatArray by lazy {
        val r = Random(5); val g = FloatArray(N * N)
        // where much and where little has come off
        val big = soften(FloatArray(N * N) { r.nextFloat() - .5f }, 26).let { val m = it.maxOf { v -> abs(v) }; FloatArray(it.size) { i -> it[i] / m } }
        fun mark(x0: Int, y0: Int, len: Int, wide: Int, up: Boolean, v: Float) {
            val s = r.nextInt()
            for (a in 0 until len) {
                // ragged at both ends and never quite as wide as before
                val ends = min(a, len - 1 - a); if (ends < 3 && at(a, s, 3) < .45f) continue
                val w = wide + (if (at(a shr 2, s, 1) < .3f) -1 else 0) + (if (at(a shr 3, s, 2) < .22f) 1 else 0)
                for (b in 0 until w) { val x = x0 + (if (up) b else a); val y = y0 + (if (up) a else b); val i = ((y and 511) shl 9) + (x and 511); g[i] = g[i] * .35f + v }
            }
        }
        repeat(15000) {
            val len = (4.4f * exp(1.28f * r.nextGaussian().toFloat())).toInt().coerceIn(1, 170); val x = r.nextInt(N); val y = r.nextInt(N)
            // scraps gather: light ones where it is light already
            val near = big[(y shl 9) + x]; val v = if (r.nextFloat() < .5f + near * .62f) 1f else -1f
            mark(x, y, len, 1 + (r.nextFloat().pow(3) * (if (len > 30) 9 else 4)).toInt(), r.nextFloat() < .53f, v)
        }
        val fine = soften(g, 1); even(FloatArray(N * N) { fine[it] * .8f + big[it] * 1.5f + g[it] * .12f })
    }

    /** Dabs of foliage, light and dark. */
    val leaves: FloatArray by lazy {
        val r = Random(9); val g = FloatArray(N * N) { .5f }; val big = soften(FloatArray(N * N) { r.nextFloat() - .5f }, 14).let { val m = it.maxOf { v -> abs(v) }; FloatArray(it.size) { i -> it[i] / m } }
        repeat(26000) {
            val x = r.nextInt(N); val y = r.nextInt(N); val a = r.nextFloat() * 6.283f; val l = 2.2f + r.nextFloat() * 3.4f; val w = l * (.32f + r.nextFloat() * .2f); val c = cos(a); val s = sin(a); val v = (.5f + big[(y shl 9) + x] * .75f + (r.nextFloat() - .5f) * .62f)
            for (j in -6..6) for (i in -6..6) { val p = (i * c + j * s) / l; val q = (-i * s + j * c) / w; if (p * p + abs(q) < 1f) g[(((y + j) and 511) shl 9) + ((x + i) and 511)] = v }
        }
        even(g)
    }

    fun warm() { scraps; leaves }
}
