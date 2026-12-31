package com.wavecurve.draw.engine

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import java.nio.ByteBuffer
import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Draws a [Face] as lines, with its shadows and the lines it is constructed from. The head is laid out in a depth buffer
 * first; lines go where it ends, where it folds and where one part meets another, and along what is painted on it. Keep
 * one per thread: it reuses its buffers.
 */
class Portrait {
    /** A line of the construction: [front] and what is hidden of it. */
    class Ring(val kind: Int, val front: Path, val back: Path)
    /** The pictures, where their upper left corner belongs, and how large one of their pixels is. [rings] are in full size. [whole] tells that nothing was cut off. */
    class Shot(val lines: Bitmap, val shade: Bitmap?, val cross: Bitmap?, val thirds: Bitmap?, val rings: List<Ring>, val x: Float, val y: Float, val size: Float, val whole: Boolean) {
        fun on(m: Matrix) { m.setScale(size, size); m.postTranslate(x, y) }
    }

    private var at = FloatArray(0); private var nor = FloatArray(0); private var sx = FloatArray(0); private var sy = FloatArray(0); private var sz = FloatArray(0); private var nx = FloatArray(0); private var ny = FloatArray(0); private var nz = FloatArray(0)
    private var depth = FloatArray(0); private var tri = IntArray(0); private var tilt = IntArray(0); private var dark = ByteArray(0); private var fade = ByteArray(0)
    private var lo = IntArray(0); private var hi = IntArray(0); private var partOf = ByteArray(0); private var jaw = BooleanArray(0); private var parted: Heads.Head? = null

    /**
     * [scale] pixels to one metre, with the middle of head and neck at ([cx], [cy]) and leaning by [roll] degrees. Only
     * what lies inside [area] is drawn. [line]: half the width of a line. [fine] times as many pixels are worked out each
     * way, for smooth lines; fewer if there would be more than [most]. Without [aids] there are nothing but lines.
     */
    fun draw(f: Face, scale: Float, cx: Float, cy: Float, roll: Float, area: RectF?, line: Float, aids: Boolean, fine: Float = 1f, most: Float = MOST): Shot? {
        val h = Heads.all[if (f.male) 1 else 0]; val m = h.at; val n = h.size
        if (at.size < n * 3) { at = FloatArray(n * 3); nor = FloatArray(n * 3); sx = FloatArray(n); sy = FloatArray(n); sz = FloatArray(n); nx = FloatArray(n); ny = FloatArray(n); nz = FloatArray(n) }
        f.shape(h, at, nor)
        val a = Eye(f, scale, cx, cy, roll); val all = RectF(1e9f, 1e9f, -1e9f, -1e9f)
        for (i in 0 until n) { a.turn(at[i * 3], at[i * 3 + 1] - MID, at[i * 3 + 2]); val z = a.z; a.place(); sx[i] = a.x; sy[i] = a.y; sz[i] = z; a.turn(nor[i * 3], nor[i * 3 + 1], nor[i * 3 + 2]); nx[i] = a.x; ny[i] = a.y; nz[i] = a.z }
        for (r in h.runs) if (r.part == Heads.SKIN || r.part == Heads.NECK) for (k in r.from * 3 until r.to * 3) { val i = h.t[k]; if (r.part == Heads.NECK && cut(h, i) < -.012f) continue; if (sx[i] < all.left) all.left = sx[i]; if (sx[i] > all.right) all.right = sx[i]; if (sy[i] < all.top) all.top = sy[i]; if (sy[i] > all.bottom) all.bottom = sy[i] }
        all.inset(-line * 2 - 3, -line * 2 - 3); val part = RectF(all); if (area != null && !part.intersect(area)) return null
        val k = min(fine, sqrt(most / (part.width() * part.height()).coerceAtLeast(1f))); for (i in 0 until n) { sx[i] *= k; sy[i] *= k }
        val x0 = floor(part.left * k).toInt(); val y0 = floor(part.top * k).toInt(); val w = (ceil(part.right * k).toInt() - x0 + 7) / 8 * 8; val hh = ceil(part.bottom * k).toInt() - y0; if (w < 8 || hh < 4) return null
        for (i in 0 until n) { sx[i] -= x0; sy[i] -= y0 }
        val px = w * hh; if (depth.size < px) { depth = FloatArray(px); tri = IntArray(px); tilt = IntArray(px); dark = ByteArray(px); fade = ByteArray(px) }; if (lo.size < hh) { lo = IntArray(hh); hi = IntArray(hh) }
        java.util.Arrays.fill(depth, 0, px, -1e9f); java.util.Arrays.fill(tri, 0, px, -1); java.util.Arrays.fill(lo, 0, hh, w); java.util.Arrays.fill(hi, 0, hh, -1)
        if (parted !== h) partOf = ByteArray(h.t.size / 3).also { q -> for (r in h.runs) java.util.Arrays.fill(q, r.from, r.to, r.part.toByte()) }
        if (parted !== h) jaw = BooleanArray(h.t.size / 3) { i -> val c = h.t[i * 3] * 3; partOf[i].toInt() == Heads.SKIN && h.p[c + 2] > -.035f && h.p[c + 1] < m.lips }; parted = h
        for (r in h.runs) if (r.part != Heads.LASH || !f.male) lay(h, r, w, hh, if (f.male) 1 else 0)
        val shade = if (aids && f.shade > .01f) ByteArray(px) else null; val cross = if (aids && f.cross) ByteArray(px) else null; val thirds = if (aids && f.thirds) ByteArray(px) else null
        look(h, f, a, w, hh, roll, scale * k, line * k, shade, cross, thirds); val ink = ByteArray(px); edges(w, hh, line * k, ink)
        return Shot(alpha(ink, w, hh), shade?.let { alpha(it, w, hh) }, cross?.let { alpha(it, w, hh) }, thirds?.let { alpha(it, w, hh) }, if (aids) rings(f, m, a) else emptyList(), x0 / k, y0 / k, 1 / k, part == all)
    }

    private fun alpha(a: ByteArray, w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8).apply { density = Bitmap.DENSITY_NONE; if (rowBytes == w) copyPixelsFromBuffer(ByteBuffer.wrap(a)) else { val r = ByteArray(rowBytes * h); for (y in 0 until h) System.arraycopy(a, y * w, r, y * rowBytes, w); copyPixelsFromBuffer(ByteBuffer.wrap(r)) } }

    /** Turns points the way the head is turned, and puts them on the screen. The last result is in [x], [y], [z]. */
    private class Eye(f: Face, val size: Float, private val cx: Float, private val cy: Float, roll: Float) {
        var x = 0f; var y = 0f; var z = 0f
        private val cyaw = cos(f.yaw); private val syaw = sin(f.yaw); private val cp = cos(f.pitch); private val sp = sin(f.pitch); private val r = roll * (PI / 180).toFloat(); private val cr = cos(r); private val sr = sin(r)
        val far = .36f / (2 * tan((3 + f.lens * 62) * (PI / 360).toFloat()))
        fun turn(px: Float, py: Float, pz: Float) { val z1 = pz * cyaw - px * syaw; x = px * cyaw + pz * syaw; y = py * cp - z1 * sp; z = py * sp + z1 * cp }
        /** The same turn as rows of numbers, for many threads at once. */
        val rows get() = FloatArray(9).also { r -> for (i in 0..2) { turn(if (i == 0) 1f else 0f, if (i == 1) 1f else 0f, if (i == 2) 1f else 0f); r[i] = x; r[3 + i] = y; r[6 + i] = z } }
        /** From space to the screen; [z] becomes how much larger things are there. */
        fun place() { val k = far / (far - z); val a = x * k * size; val b = y * k * size; x = cx + a * cr + b * sr; y = cy + a * sr - b * cr; z = k }
    }

    /** How far a point of the neck is above the edge where the neck ends, in the head at rest. */
    private fun cut(h: Heads.Head, i: Int) = cut(h, h.p[i * 3], h.p[i * 3 + 1], h.p[i * 3 + 2])
    private fun cut(h: Heads.Head, x: Float, y: Float, z: Float) = y - (h.at.chin - .062f) - 3.2f * x * x - .35f * max(0f, -z - .02f)

    /** One of the painted things under a point of the skin, softly between its pixels. */
    private fun paint(a: ByteArray, x: Float, y: Float): Float {
        val u = x - .5f; val v = y - .5f; val i = u.toInt().coerceIn(0, Heads.INK_W - 2); val j = v.toInt().coerceIn(0, Heads.INK_H - 2); val s = (u - i).coerceIn(0f, 1f); val t = (v - j).coerceIn(0f, 1f); val o = j * Heads.INK_W + i
        return (((a[o].toInt() and 255) * (1 - s) + (a[o + 1].toInt() and 255) * s) * (1 - t) + ((a[o + Heads.INK_W].toInt() and 255) * (1 - s) + (a[o + Heads.INK_W + 1].toInt() and 255) * s) * t) / 255
    }

    private fun lay(h: Heads.Head, run: Heads.Run, w: Int, hh: Int, who: Int) {
        val t = h.t; val sx = sx; val sy = sy; val sz = sz; val depth = depth; val tri = tri; val p = h.p; val uv = h.uv
        // where in the picture of all painted things this part is found
        val top = when (run.part) { Heads.RIM -> 512f; Heads.LASH -> 640f; Heads.BROW -> 768f; Heads.IRIS -> 896f; else -> -1f }; val tall = if (run.part == Heads.IRIS) 256f else 128f; val least = when (run.part) { Heads.RIM -> .40f; Heads.LASH -> .45f; Heads.BROW -> .25f; else -> .5f }; val neck = run.part == Heads.NECK
        for (n in run.from until run.to) {
            val a = t[n * 3]; val b = t[n * 3 + 1]; val c = t[n * 3 + 2]; val ax = sx[a]; val ay = sy[a]; val bx = sx[b]; val by = sy[b]; val cx = sx[c]; val cy = sy[c]; val area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax); if (abs(area) < 1e-7f) continue
            if (neck && nz[a] + nz[b] + nz[c] < 0) continue   // the neck is open below
            val left = min(ax, min(bx, cx)); val right = max(ax, max(bx, cx)); val up = min(ay, min(by, cy)); val down = max(ay, max(by, cy)); if (right < 0 || left > w || down < 0 || up > hh) continue
            val x0 = max(0, ceil(left - .5f).toInt()); val x1 = min(w - 1, floor(right - .5f).toInt()); val y0 = max(0, ceil(up - .5f).toInt()); val y1 = min(hh - 1, floor(down - .5f).toInt()); if (x0 > x1) continue
            val inv = 1 / area; val ux = (by - cy) * inv; val uy = (cx - bx) * inv; val vx = (cy - ay) * inv; val vy = (ax - cx) * inv; val az = sz[a] - sz[c]; val bz = sz[b] - sz[c]; val cz = sz[c]
            for (y in y0..y1) {
                var u = ((x0 + .5f - cx) * (by - cy) + (y + .5f - cy) * (cx - bx)) * inv; var v = ((x0 + .5f - cx) * (cy - ay) + (y + .5f - cy) * (ax - cx)) * inv; var i = y * w + x0; var some = false
                for (x in x0..x1) {
                    if (u >= -1e-5f && v >= -1e-5f && u + v <= 1.00001f) {
                        val z = u * az + v * bz + cz
                        if (z > depth[i]) {
                            val s = 1 - u - v; var on = true; var k = 0f; var soft = 255
                            if (top >= 0) {
                                val q = (((uv[a * 2] * u + uv[b * 2] * v + uv[c * 2] * s).coerceIn(.004f, .996f)) + who) * 512; val r = top + (uv[a * 2 + 1] * u + uv[b * 2 + 1] * v + uv[c * 2 + 1] * s).coerceIn(.012f, .988f) * tall
                                on = paint(Heads.solid, q, r) >= least; if (on) k = when (run.part) { Heads.RIM -> 1f; Heads.LASH -> .95f; Heads.BROW -> .85f; else -> paint(Heads.dark, q, r) }
                            } else if (neck) { val q = cut(h, p[a * 3] * u + p[b * 3] * v + p[c * 3] * s, p[a * 3 + 1] * u + p[b * 3 + 1] * v + p[c * 3 + 1] * s, p[a * 3 + 2] * u + p[b * 3 + 2] * v + p[c * 3 + 2] * s); on = q >= 0; soft = (Face.step(.003f, .032f, q) * 255).toInt() }
                            if (on) { depth[i] = z; tri[i] = n; dark[i] = (k * 255).toInt().toByte(); fade[i] = soft.toByte(); some = true }
                        }
                    }
                    u += ux; v += vx; i++
                }
                if (some) { if (x0 < lo[y]) lo[y] = x0; if (x1 > hi[y]) hi[y] = x1 }
            }
        }
    }

    /** Which way the skin looks in every pixel, what is painted there, and its shadow. */
    private fun look(h: Heads.Head, f: Face, eye: Eye, w: Int, hh: Int, roll: Float, scale: Float, line: Float, shade: ByteArray?, cross: ByteArray?, thirds: ByteArray?) {
        val t = h.t; val m = h.at; val p = h.p; val uv = h.uv; val who = if (f.male) 1 else 0; val l = (f.light - roll) * (PI / 180).toFloat(); val long = sqrt(1 + .7f * .7f); val lx = sin(l) / long; val ly = cos(l) / long; val lz = .7f / long
        val marks = floatArrayOf(m.brow, m.noseY - .006f, m.chin + .003f, 2 * m.brow - m.noseY + .006f); val half = max(.6f, line / f.line * .62f); val blur = (30 * .4f / (scale * .1f)).coerceIn(.04f, .3f); val strong = f.shade; val g = eye.rows
        IntStream.range(0, hh).parallel().forEach { y ->
            val o = y * w; for (x in lo[y]..hi[y]) {
                val n = tri[o + x]; if (n < 0) continue
                val a = t[n * 3]; val b = t[n * 3 + 1]; val c = t[n * 3 + 2]; val ax = sx[a]; val ay = sy[a]; val bx = sx[b]; val by = sy[b]; val cx = sx[c]; val cy = sy[c]; val area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax); val inv = 1 / area
                val u = ((x + .5f - cx) * (by - cy) + (y + .5f - cy) * (cx - bx)) * inv; val v = ((x + .5f - cx) * (cy - ay) + (y + .5f - cy) * (ax - cx)) * inv; val s = 1 - u - v; val part = partOf[n].toInt()
                var qx = nx[a] * u + nx[b] * v + nx[c] * s; var qy = ny[a] * u + ny[b] * v + ny[c] * s; var qz = nz[a] * u + nz[b] * v + nz[c] * s; if (qz < 0) { qx = -qx; qy = -qy; qz = -qz }; val k = 1 / max(1e-6f, sqrt(qx * qx + qy * qy + qz * qz)); qx *= k; qy *= k; qz *= k
                tilt[o + x] = ((qx * 32767).toInt() shl 16) or ((qy * 32767).toInt() and 0xFFFF)
                if (part == Heads.SKIN) {
                    val e = (uv[a * 2] * u + uv[b * 2] * v + uv[c * 2] * s) * 1024 - 307; val i = (uv[a * 2 + 1] * u + uv[b * 2 + 1] * v + uv[c * 2 + 1] * s) * 1024 - 430
                    if (e > 5 && e < 405 && i > 5 && i < 405) dark[o + x] = (Face.step(.34f - blur, .34f + blur, paint(Heads.dark, e * 512 / 410 + who * 512, i * 512 / 410)) * 235).toInt().toByte()
                }
                if (shade != null) {
                    // light falls on a rounder head than it is, which keeps shadows calm
                    if (part == Heads.SKIN) { val rx = p[a * 3] * u + p[b * 3] * v + p[c * 3] * s; val ry = p[a * 3 + 1] * u + p[b * 3 + 1] * v + p[c * 3 + 1] * s - m.ballY; val rz = p[a * 3 + 2] * u + p[b * 3 + 2] * v + p[c * 3 + 2] * s - m.ballZ; val r = 1.5f / max(1e-6f, sqrt(rx * rx + ry * ry + rz * rz)); qx += (g[0] * rx + g[1] * ry + g[2] * rz) * r; qy += (g[3] * rx + g[4] * ry + g[5] * rz) * r; qz += (g[6] * rx + g[7] * ry + g[8] * rz) * r; val z = 1 / max(1e-6f, sqrt(qx * qx + qy * qy + qz * qz)); qx *= z; qy *= z; qz *= z }
                    val lit = Face.step(.02f, .10f, qx * lx + qy * ly + qz * lz); var d = (1 - lit) * strong * (if (part == Heads.WHITE) .35f else 1f) * .62f
                    if (part == Heads.IRIS) d = .30f + .45f * (dark[o + x].toInt() and 255) / 255f else if (part == Heads.MOUTH) d = .55f
                    shade[o + x] = (d * (fade[o + x].toInt() and 255)).toInt().toByte()
                }
                if ((cross != null || thirds != null) && part == Heads.SKIN) {
                    // how far it is to a line on the skin: how far in the head, against how fast that changes from pixel to pixel
                    val z = p[a * 3 + 2] * u + p[b * 3 + 2] * v + p[c * 3 + 2] * s; val r = p[a * 3 + 1] * u + p[b * 3 + 1] * v + p[c * 3 + 1] * s
                    val ux = (by - cy) * inv; val uy = (cx - bx) * inv; val vx = (cy - ay) * inv; val vy = (ax - cx) * inv
                    fun near(d: Float, k: Int): Float { val i = p[a * 3 + k] - p[c * 3 + k]; val j = p[b * 3 + k] - p[c * 3 + k]; val gx = i * ux + j * vx; val gy = i * uy + j * vy; return (half + .5f - abs(d) / max(1e-9f, sqrt(gx * gx + gy * gy))).coerceIn(0f, 1f) }
                    if (cross != null) { val i = max(near(p[a * 3] * u + p[b * 3] * v + p[c * 3] * s, 0), if (z > -.03f) near(r - m.eye[0][1], 1) else 0f); cross[o + x] = (i * 255).toInt().toByte() }
                    if (thirds != null && z > 0) { var i = 0f; for (q in marks) i = max(i, near(r - q, 1)); thirds[o + x] = (i * 255).toInt().toByte() }
                }
            }
        }
    }

    private fun edges(w: Int, h: Int, line: Float, ink: ByteArray) {
        val dx = IntArray(8); val dy = IntArray(8); val fx = IntArray(8); val fy = IntArray(8); val r = max(1f, line); for (i in 0..7) { val a = i * (PI / 4).toFloat(); dx[i] = (cos(a) * r).roundToInt(); dy[i] = (sin(a) * r).roundToInt(); fx[i] = (cos(a) * r * 1.5f).roundToInt(); fy[i] = (sin(a) * r * 1.5f).roundToInt() }
        val reach = ceil(r * 1.5f).toInt() + 1; val tri = tri; val depth = depth; val tilt = tilt; val partOf = partOf
        IntStream.range(0, h).parallel().forEach { y ->
            var from = w; var to = -1; for (j in max(0, y - reach)..min(h - 1, y + reach)) { from = min(from, lo[j]); to = max(to, hi[j]) }; from = max(0, from - reach); to = min(w - 1, to + reach); val o = y * w
            for (x in from..to) {
                val i = o + x; val t = tri[i]; val id = if (t < 0) -1 else partOf[t].toInt(); var outer = 0f; var inner = 0f; var soft = if (t < 0) 255 else fade[i].toInt() and 255
                for (q in 0..7) {
                    val ax = x + fx[q]; val ay = y + fy[q]; val far = if (ax < 0 || ay < 0 || ax >= w || ay >= h) -1 else tri[ay * w + ax]
                    if ((far < 0) != (t < 0)) { outer += 1f; if (far >= 0 && partOf[far].toInt() == Heads.NECK) soft = min(soft, fade[ay * w + ax].toInt() and 255) }
                    if (t < 0) continue
                    val bx = x + dx[q]; val by = y + dy[q]; if (bx < 0 || by < 0 || bx >= w || by >= h) continue; val j = by * w + bx; val tj = tri[j]; if (tj < 0) continue
                    val cx = x - dx[q]; val cy = y - dy[q]; val l = if (cx < 0 || cy < 0 || cx >= w || cy >= h) -1 else cy * w + cx; val tl = if (l < 0) -1 else tri[l]; if (tj == t && tl == t) continue
                    // a jump in depth counts, and not a surface that merely turns away
                    if (tl >= 0 && id != Heads.MOUTH) { val a = depth[j] - depth[i]; val b = depth[l] - depth[i]; inner += Face.step(.0024f, .0048f, abs(a + b) - 1.6f * min(abs(a), abs(b))) * 1.3f }
                    val ij = partOf[tj].toInt()
                    if (id == Heads.SKIN && ij == Heads.SKIN) { val a = tilt[i]; val b = tilt[j]; val ux = (a shr 16) / 32767f; val uy = a.toShort() / 32767f; val vx = (b shr 16) / 32767f; val vy = b.toShort() / 32767f; val e = ux - vx; val g = uy - vy
                        if (e * e + g * g > .02f) { val z = sqrt(max(0f, 1 - ux * ux - uy * uy)) - sqrt(max(0f, 1 - vx * vx - vy * vy)); inner += Face.step(.75f, 1.15f, sqrt(e * e + g * g + z * z)) * .9f } }
                    else if (id != ij) { if ((id == Heads.MOUTH && ij == Heads.SKIN) || (ij == Heads.MOUTH && id == Heads.SKIN)) inner += .9f; if ((id == Heads.WHITE && ij == Heads.SKIN) || (ij == Heads.WHITE && id == Heads.SKIN)) inner += .45f; if (id == Heads.NECK && jaw[tj] || ij == Heads.NECK && jaw[t]) inner += .8f; if ((id == Heads.IRIS && ij == Heads.WHITE) || (ij == Heads.IRIS && id == Heads.WHITE)) inner += .5f }
                }
                var g = max(Face.step(1f, 3.2f, outer), Face.step(.9f, 2.6f, inner) * .86f)
                if (t >= 0) { val k = (dark[i].toInt() and 255) / 255f; g = max(g, if (id == Heads.IRIS) Face.step(.35f, 1f, k) * .9f else k) }
                if (g > 0) ink[i] = (g * soft).toInt().toByte()
            }
        }
    }

    /** The ball of the skull with its two cut-off sides, and the box around the head. */
    private fun rings(f: Face, m: Heads.Marks, e: Eye): List<Ring> {
        val out = ArrayList<Ring>(); val ky = 1 + f[Trait.SKULL] * .13f; val kx = 1 + f[Trait.WIDE] * .12f; fun spot(x: Float, y: Float, z: Float): FloatArray { e.turn(x, y - MID, z); val d = e.z; e.place(); return floatArrayOf(e.x, e.y, d, e.z) }
        if (f.ball) {
            val c = spot(0f, m.ballY, m.ballZ); val side = m.side * .985f; val r = sqrt(max(0f, m.ballR * m.ballR - side * side)); val front = Path(); val back = Path(); front.addCircle(c[0], c[1], m.ballR * ky * e.size * c[3], Path.Direction.CW)
            for (s in intArrayOf(-1, 1)) { var last = 0; for (i in 0..72) { val a = i * (PI / 36).toFloat(); val y = cos(a) * r * ky; val z = sin(a) * r; e.turn(s * side * kx, y, z); val near = e.z >= 0; val q = spot(s * side * kx, m.ballY + y, m.ballZ + z); val into = if (near) front else back; if (last == (if (near) 1 else -1)) into.lineTo(q[0], q[1]) else into.moveTo(q[0], q[1]); last = if (near) 1 else -1 } }
            out.add(Ring(BALL, front, back))
        }
        if (f.box) {
            val x = m.wide * .93f * kx; val y0 = m.chin + f[Trait.CHIN] * (m.chin - m.lips) * .5f; val y1 = m.top + (m.top - m.brow) * f[Trait.SKULL] * .2f; val q = Array(8) { i -> spot(if (i and 1 == 0) -x else x, if (i and 2 == 0) y0 else y1, if (i and 4 == 0) m.back else m.noseZ) }; val far = q.indices.minBy { q[it][2] }; val front = Path(); val back = Path()
            for (i in 0..7) for (b in intArrayOf(1, 2, 4)) if (i and b == 0) { val j = i or b; val into = if (i == far || j == far) back else front; into.moveTo(q[i][0], q[i][1]); into.lineTo(q[j][0], q[j][1]) }
            out.add(Ring(BOX, front, back))
        }
        return out
    }

    companion object {
        const val MOST = 3_600_000f; const val BALL = 0; const val BOX = 1
        /** The middle of head and neck. */
        const val MID = -.03f
    }
}
