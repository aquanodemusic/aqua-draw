package com.wavecurve.draw.engine

import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin

/**
 * How still water bends a reflection. Everything depends on the depth d below the waterline: close to it the waves
 * are fine and hardly sway, further down they grow long and wide.
 */
object Water {
    private const val N = 4096
    private val wave = FloatArray(N + 1) { (2 * PI * 5.2 * ln(1 + it / 40.0)).toFloat() }
    private fun phase(d: Float): Float { if (d >= N) return (2 * PI * 5.2 * ln(1 + d / 40.0)).toFloat(); val i = d.toInt(); return wave[i] + (wave[i + 1] - wave[i]) * (d - i) }

    /** The furthest anything is pushed sideways at depth [d]. */
    fun sway(d: Float) = 1.35f * min(1.2f + d * .021f, 13f)

    /** Sideways push at canvas column [x]. */
    fun shift(x: Float, d: Float): Float {
        val p = phase(d)
        return min(1.2f + d * .021f, 13f) * (sin(p + 1.2f * sin(x * .009f + d * .013f)) + .35f * sin(p * 2.3f + x * .017f))
    }

    /** How much of the picture the water gives back; bright glints break it up. */
    fun sheen(x: Float, d: Float): Float {
        val row = phase(d) * 24f; val col = x * .17f + d * .05f
        val r0 = floor(row).toInt(); val f = row - r0; val c = floor(col).toInt() and 511
        val n = Grain.cloud[(r0 and 511) * 512 + c] * (1 - f) + Grain.cloud[((r0 + 1) and 511) * 512 + c] * f
        val g = ((n - .58f) * 5f).coerceIn(0f, 1f)
        return (.74f - .24f * min(1f, d / 1300f)) * (1f - .55f * g * min(1f, d / 60f))
    }
}
