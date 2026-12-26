package com.wavecurve.draw.engine

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Turns jittery pen samples into a calm line. Works in screen pixels, so it feels the same at any zoom.
 *
 *  AVERAGE  two one-pole low-passes in series. Their coefficient depends on distance travelled as well
 *           as on time, so slow careful lines are smoothed just as well as quick ones.
 *  INERTIA  the nib is a mass on a spring behind the pen: a second-order low-pass with a little swing.
 *  STRING   the nib is dragged on a string: it rests until the string is taut. Very steady, keeps corners.
 *
 * Pressure trails behind just like the nib does, so every spot of the line gets the pressure the pen had there. And it
 * never falls as fast as it does in the instant a pen is lifted: that is the hand leaving, not a thinner line.
 */
class Smoother(private val dp: Float) {
    enum class Mode { AVERAGE, INERTIA, STRING }
    fun interface Out { fun point(x: Float, y: Float, pressure: Float) }

    var mode = Mode.AVERAGE
    /** 0 = off, 1 = strongest. */
    var strength = 0.25f

    var x = 0f; private set
    var y = 0f; private set
    private var p = 0f; private var ap = 0f; private var vp = 0f
    private var held = 0f; private var peak = 0f; private var way = 0f   // pressure without the drop of lifting; the highest so far; how far the nib came
    private var ax = 0f; private var ay = 0f
    private var vx = 0f; private var vy = 0f
    private var rx = 0f; private var ry = 0f; private var rp = 0f; private var rt = 0L

    /** Distance between the nib and the real pen position. */
    val lag: Float get() = hypot(rx - x, ry - y)

    fun begin(px: Float, py: Float, pressure: Float, timeMs: Long) {
        x = px; y = py; ax = px; ay = py; rx = px; ry = py; vx = 0f; vy = 0f
        p = pressure; ap = pressure; vp = 0f; held = pressure; peak = pressure; way = 0f; rp = pressure; rt = timeMs
    }

    fun move(px: Float, py: Float, pressure: Float, timeMs: Long, out: Out) {
        val dt = (timeMs - rt).coerceIn(0L, 100L).toFloat()
        held = max(pressure, held - dt / LIFT); peak = max(peak, held)
        step(px, py, held, dt, 1f, out)
        rt = maxOf(rt, timeMs)
    }

    private fun step(px: Float, py: Float, pressure: Float, dt: Float, damping: Float, out: Out) {
        val dist = hypot(px - rx, py - ry); val x0 = x; val y0 = y
        if (strength <= 0.005f) {
            x = px; y = py; ax = px; ay = py
            p += (pressure - p) * (1 - exp(-(dt / 10f + dist / (6f * dp))))
            out.point(x, y, p)
        } else {
            val n = maxOf(ceil(dist / (2.5f * dp)), ceil(dt / 2f)).toInt().coerceIn(1, 96)
            val d = dist / n; val h = dt / n
            val pa = 1 - exp(-(h / 14f + d / (6f * dp)))
            for (i in 1..n) {
                val f = i / n.toFloat()
                val tx = rx + (px - rx) * f; val ty = ry + (py - ry) * f
                val tp = rp + (pressure - rp) * f
                when (mode) {
                    Mode.AVERAGE -> {
                        val a = 1 - exp(-(d / (strength * strength * 70f * dp) + h / (4f + strength * 110f)))
                        ax += (tx - ax) * a; ay += (ty - ay) * a
                        x += (ax - x) * a; y += (ay - y) * a
                        ap += (tp - ap) * a; p += (ap - p) * a
                    }
                    Mode.INERTIA -> {
                        val hz = 13f * Math.pow(0.14, strength.toDouble()).toFloat()
                        val w = 2 * PI.toFloat() * hz; val z = 0.62f * damping
                        var left = h / 1000f
                        while (left > 1e-6f) {
                            val s = min(left, 0.002f)
                            vx += (w * w * (tx - x) - 2 * z * w * vx) * s
                            vy += (w * w * (ty - y) - 2 * z * w * vy) * s
                            x += vx * s; y += vy * s
                            // as late as the nib, but without its swing
                            val k = w * 1.6f; vp += (k * k * (tp - p) - 2 * k * vp) * s; p += vp * s
                            left -= s
                        }
                    }
                    Mode.STRING -> {
                        val len = strength * 56f * dp
                        val q = hypot(tx - x, ty - y)
                        if (q > len) { val k = (q - len) / q; x += (tx - x) * k; y += (ty - y) * k }
                        p += (tp - p) * pa
                    }
                }
                out.point(x, y, p.coerceIn(0f, 1f))
            }
        }
        way += hypot(x - x0, y - y0); rx = px; ry = py; rp = pressure
    }

    /** Lets the nib catch up while the pen rests. */
    fun idle(timeMs: Long, out: Out) {
        if (mode != Mode.STRING && strength > 0.005f && timeMs > rt && lag > 0.5f) move(rx, ry, rp, timeMs, out)
    }

    /** Pen lifted: average and inertia glide to where the pen left, the string simply stops. */
    fun end(out: Out) {
        if (mode != Mode.STRING && strength > 0.005f) { var guard = 0; while (lag > 0.6f && guard++ < 400) step(rx, ry, held, 6f, 1.6f, out) }
        // a mere dot is as thick as it was pressed
        if (way < 1.5f * dp) out.point(x, y, peak)
    }

    /** Milliseconds from full pressure to none, at the fastest. */
    private companion object { const val LIFT = 280f }
}
