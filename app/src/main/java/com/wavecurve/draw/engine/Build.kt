package com.wavecurve.draw.engine

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** What a figure is built like. 0 is the way it was made; everything goes from -1 to 1. */
data class Build(val height: Float = 0f, val legs: Float = 0f, val head: Float = 0f, val fat: Float = 0f, val muscle: Float = 0f) {
    val plain get() = height == 0f && legs == 0f && head == 0f && fat == 0f && muscle == 0f
}

/**
 * Changes the build of one figure. How its skin moves with fat and muscle is known at a few hundred points on the left
 * side; every other point follows the nearest of them. Lengths are changed in the middle of the limbs, so that the
 * joints keep their shape.
 */
class Tailor(private val base: Dolls.Body, b: ByteBuffer) {
    private val trunk = b.short.toInt(); private val arm = b.short.toInt(); private val count = trunk + arm
    private val at = FloatArray(count * 3) { b.short / 800f }
    // more fat, less fat, more muscle, less muscle: how far the skin, the joints and the size of the balls go
    private val skin = ArrayList<FloatArray>(); private val joints = ArrayList<FloatArray>(); private val balls = ArrayList<FloatArray>()
    init { repeat(4) { skin.add(FloatArray(count * 3) { b.short / 4000f }); joints.add(FloatArray(Dolls.COUNT * 3) { b.short / 4000f }); balls.add(FloatArray(Dolls.COUNT) { b.short / 4000f }) } }

    /** Which points each point of a part follows, and how much. */
    private class Link(val to: ShortArray, val much: FloatArray)
    private val links by lazy { base.parts.map { p -> when { p.kind == 2 || p.kind == 3 || p.seg == Dolls.HAND -> null; p.seg == Dolls.ARM || p.seg == Dolls.FORE -> link(p, trunk, count); else -> link(p, 0, trunk) } } }

    private fun link(p: Dolls.Part, from: Int, end: Int): Link {
        val n = p.v.size / 3; val to = ShortArray(n * NEAR); val much = FloatArray(n * NEAR); val id = IntArray(NEAR + 1); val far = FloatArray(NEAR + 1)
        for (i in 0 until n) {
            val x = if (p.seg < Dolls.ARM) abs(p.v[i * 3]) else p.v[i * 3]; val y = p.v[i * 3 + 1]; val z = p.v[i * 3 + 2]; java.util.Arrays.fill(far, Float.MAX_VALUE)
            for (k in from until end) { val a = at[k * 3] - x; val e = at[k * 3 + 1] - y; val c = at[k * 3 + 2] - z; val d = a * a + e * e + c * c; if (d >= far[NEAR]) continue; var s = NEAR; while (s > 0 && far[s - 1] > d) { far[s] = far[s - 1]; id[s] = id[s - 1]; s-- }; far[s] = d; id[s] = k }
            // the farthest one counts nothing, which keeps everything smooth where it changes
            val edge = max(sqrt(far[NEAR]), 1e-4f); var sum = 0f; for (k in 0 until NEAR) { val w = max(0f, 1 - sqrt(far[k]) / edge); much[i * NEAR + k] = w * w + 1e-6f; sum += w * w + 1e-6f; to[i * NEAR + k] = id[k].toShort() }
            for (k in 0 until NEAR) much[i * NEAR + k] /= sum
        }
        return Link(to, much)
    }

    fun make(q: Build): Dolls.Body {
        val share = floatArrayOf(max(0f, q.fat), max(0f, -q.fat), max(0f, q.muscle), max(0f, -q.muscle)); val o = base.joint[0]
        val all = 1 + .065f * q.height; val leg = 1 + .13f * q.legs + .03f * q.height; val head = (1 + .16f * q.head) * (1 - .05f * q.height)
        // first the joints; what hangs on a longer leg moves along
        val soft = Array(Dolls.COUNT) { i -> var x = 0f; var y = 0f; var z = 0f; for (m in 0..3) if (share[m] > 0) { val d = joints[m]; x += d[i * 3] * share[m]; y += d[i * 3 + 1] * share[m]; z += d[i * 3 + 2] * share[m] }; base.joint[i] + V3(x, y, z) }
        val j = soft.copyOf(); for (s in intArrayOf(Dolls.THIGH, Dolls.THIGH + Dolls.RIGHT)) for (i in s..s + 1) j[i + 1] = j[i] + (soft[i + 1] - soft[i]) * leg
        val size = FloatArray(Dolls.COUNT) { i -> var r = 1f; for (m in 0..3) r += balls[m][i] * share[m]; r }; val hand = 1 + .05f * q.fat + .05f * q.muscle
        fun grown(p: V3) = o + (p - o) * all
        return Dolls.Body(Array(Dolls.COUNT) { grown(j[it]) }, grown(j[Dolls.HEAD] + V3(0f, base.eye - base.joint[Dolls.HEAD].y, 0f) * head).y, all, base.brow * all * head, 1.2f) {
            val d = FloatArray(count * 3); for (m in 0..3) if (share[m] > 0) { val s = skin[m]; for (i in d.indices) d[i] += s[i] * share[m] }
            base.parts.mapIndexed { n, p ->
                val v = p.v.copyOf(); val l = links[n]; val c = base.joint[p.seg]; val to = j[p.seg]; val count = v.size / 3
                if (l == null) {
                    val k = when { p.kind == 3 -> head; p.kind == 2 -> size[p.seg]; else -> hand }
                    for (i in 0 until count) { val y = v[i * 3 + 1] - c.y; val jaw = if (p.kind == 3) 1 + .07f * q.fat * (1 - Weave.step(.1f, 1.2f, y)) else 1f; v[i * 3] = to.x + (v[i * 3] - c.x) * k * jaw; v[i * 3 + 1] = to.y + y * k; v[i * 3 + 2] = to.z + (v[i * 3 + 2] - c.z) * k }
                } else {
                    for (i in 0 until count) { var x = 0f; var y = 0f; var z = 0f; for (k in i * NEAR until i * NEAR + NEAR) { val e = l.to[k] * 3; val w = l.much[k]; x += d[e] * w; y += d[e + 1] * w; z += d[e + 2] * w }; v[i * 3] += if (p.seg < Dolls.ARM && v[i * 3] < 0) -x else x; v[i * 3 + 1] += y; v[i * 3 + 2] += z }
                    if (p.seg in Dolls.THIGH..Dolls.FOOT && leg != 1f) {
                        val a = soft[p.seg]; val shift = to - a; val long = p.seg != Dolls.FOOT; val bone = if (long) soft[p.seg + 1] - a else V3(0f, -1f, 0f); val u = bone.unit; val len = bone.length; val start = len * (if (p.seg == Dolls.THIGH) .36f else .1f); val more = if (long) (leg - 1) * len else 0f
                        for (i in 0 until count) { val t = (v[i * 3] - a.x) * u.x + (v[i * 3 + 1] - a.y) * u.y + (v[i * 3 + 2] - a.z) * u.z; val s = more * Weave.step(start, len * .92f, t); v[i * 3] += shift.x + u.x * s; v[i * 3 + 1] += shift.y + u.y * s; v[i * 3 + 2] += shift.z + u.z * s }
                    }
                }
                if (all != 1f) for (i in 0 until count) { v[i * 3] = o.x + (v[i * 3] - o.x) * all; v[i * 3 + 1] = o.y + (v[i * 3 + 1] - o.y) * all; v[i * 3 + 2] = o.z + (v[i * 3 + 2] - o.z) * all }
                Dolls.Part(p.seg, p.kind, p.shape, v, p.t)
            }
        }
    }

    private companion object { const val NEAR = 8 }
}
