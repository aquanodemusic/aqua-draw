package com.wavecurve.draw.engine

import kotlin.math.abs
import kotlin.math.hypot

/** One, two or three vanishing points in canvas coordinates. */
class Perspective {
    var count = 0
    /** How many there were before they were turned off; these are still where they were. */
    var kept = 0
    val x = FloatArray(3)
    val y = FloatArray(3)
    var snap = false
    var spacing = 0.5f
    var strength = 0.5f

    /** Turns the guides on with [n] points, or off with 0. The same number as before finds them where they were left. */
    fun use(n: Int, cx: Float, cy: Float, w: Float, h: Float) {
        if (n == 0) { if (count > 0) kept = count; count = 0 } else if (count == 0 && kept == n) count = n else layout(n, cx, cy, w, h)
    }

    /** Lays the points out so that they suit the area currently on screen. */
    fun layout(n: Int, cx: Float, cy: Float, w: Float, h: Float) {
        count = n
        val horizon = cy - h * 0.12f
        when (n) {
            1 -> { x[0] = cx; y[0] = horizon }
            2 -> { x[0] = cx - w * 0.40f; y[0] = horizon; x[1] = cx + w * 0.40f; y[1] = horizon }
            3 -> {
                x[0] = cx - w * 0.40f; y[0] = horizon; x[1] = cx + w * 0.40f; y[1] = horizon
                x[2] = cx; y[2] = cy - h * 0.35f
            }
        }
    }

    /**
     * The guide direction through (px, py) closest to the movement (mx, my), as a unit vector.
     * One- and two-point perspective also allow the upright (and level) lines those views need.
     */
    fun direction(px: Float, py: Float, mx: Float, my: Float): FloatArray? {
        if (count == 0) return null
        var best = -1f; var bx = 0f; var by = 0f
        val ml = hypot(mx, my); if (ml == 0f) return null
        fun consider(dx: Float, dy: Float) {
            val l = hypot(dx, dy); if (l < 1e-3f) return
            val c = abs((dx * mx + dy * my) / (l * ml))
            if (c > best) { best = c; bx = dx / l; by = dy / l }
        }
        for (i in 0 until count) consider(x[i] - px, y[i] - py)
        if (count <= 2) consider(0f, 1f)
        if (count == 1) consider(1f, 0f)
        return floatArrayOf(bx, by)
    }
}
