package com.wavecurve.draw.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A turn, optionally mirrored, around a center. Lengths stay as they are. */
class Turn(internal val a: Float, internal val b: Float, internal val c: Float, internal val d: Float, private val ox: Float, private val oy: Float) {
    /** -1 where left and right are swapped. */
    val hand = if (a * d - b * c < 0) -1f else 1f
    /** Leaves everything as it is. */
    val plain = a == 1f && d == 1f
    fun x(x: Float, y: Float) = a * (x - ox) + b * (y - oy) + ox
    fun y(x: Float, y: Float) = c * (x - ox) + d * (y - oy) + oy
    fun dx(x: Float, y: Float) = a * x + b * y
    fun dy(x: Float, y: Float) = c * x + d * y

    companion object { val NONE = listOf(Turn(1f, 0f, 0f, 1f, 0f, 0f)) }
}

/** Repeats every stroke around a center: a plain mirror, four quarters, a kaleidoscope, or its reflection in water. */
class Symmetry {
    enum class Mode { OFF, MIRROR, QUARTERS, KALEIDOSCOPE, WATER }
    var mode = Mode.OFF
    var sectors = 8
    var mirrored = true
    var x = 0f
    var y = 0f

    val on get() = mode != Mode.OFF
    /** Height of the waterline, if there is one. */
    val level get() = if (mode == Mode.WATER) y else Float.NaN

    fun turns(): List<Turn> {
        if (!on || mode == Mode.WATER) return Turn.NONE
        val n = when (mode) { Mode.MIRROR -> 1; Mode.QUARTERS -> 2; else -> sectors }
        val flip = mode != Mode.KALEIDOSCOPE || mirrored
        val out = ArrayList<Turn>()
        for (k in 0 until n) {
            val t = 2 * PI * k / n; val c = cos(t).toFloat(); val s = sin(t).toFloat()
            out.add(Turn(c, -s, s, c, x, y))
            if (flip) out.add(Turn(-c, -s, -s, c, x, y))
        }
        return out
    }

    /** Directions of the lines that separate the repeats, in radians; upright is one of them. */
    fun axes(): List<Double> = when {
        !on -> emptyList()
        mode == Mode.WATER -> listOf(0.0, PI)
        mode == Mode.MIRROR -> listOf(PI / 2, -PI / 2)
        mode == Mode.QUARTERS -> listOf(0.0, PI / 2, PI, -PI / 2)
        mirrored -> List(sectors * 2) { -PI / 2 + PI * it / sectors }
        else -> List(sectors) { -PI / 2 + 2 * PI * it / sectors }
    }
}
