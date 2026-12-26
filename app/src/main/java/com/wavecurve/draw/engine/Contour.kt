package com.wavecurve.draw.engine

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Draws a [Doll] as plain lines. The figure is laid out in a depth buffer first; lines go where the depth jumps, where
 * one part meets another, and, faintly, across the face. Keep one per thread: it reuses its buffers.
 */
class Contour {
    /** A picture of the lines, where its upper left corner belongs, and how large one of its pixels is. [whole] tells that nothing was cut off. */
    class Shot(val lines: Bitmap, val x: Float, val y: Float, val size: Float, val whole: Boolean) {
        /** Puts it where it belongs. */
        fun on(m: Matrix) { m.setScale(size, size); m.postTranslate(x, y) }
    }

    private var depth = FloatArray(0); private var part = ByteArray(0); private var kind = ByteArray(0); private var ink = ByteArray(0); private var stack = IntArray(4096)
    /** Where the figure begins and ends in each row, and all pixels with a line on them. */
    private var lo = IntArray(0); private var hi = IntArray(0); private var spots = IntArray(4096); private var count = 0
    private var sx = FloatArray(0); private var sy = FloatArray(0); private var sz = FloatArray(0)

    /**
     * [scale] pixels to one unit of the figure, whose pelvis is at ([cx], [cy]) and which leans by [roll] degrees. Only what
     * lies inside [area] is drawn. [line] is the width of a line in pixels, and with [face] the face gets its cross.
     * [fine] times as many pixels are worked out each way, for smooth lines; fewer if there would be more than [most].
     */
    fun draw(d: Doll, scale: Float, cx: Float, cy: Float, roll: Float, area: RectF?, line: Float, face: Boolean = true, fine: Float = 1f, most: Float = MOST): Shot? {
        val all = d.bounds(scale, cx, cy, roll); val a = RectF(all); if (area != null && !a.intersect(area)) return null
        val f = min(fine, sqrt(most / (a.width() * a.height()).coerceAtLeast(1f))); return trace(d, scale * f, cx * f, cy * f, roll, a.left * f, a.top * f, a.right * f, a.bottom * f, line * f, face, 1 / f, a == all)
    }

    /** How much room the figure really takes, in its own units, with the pelvis at 0, 0. */
    fun around(d: Doll): RectF {
        val k = 9f; val s = draw(d, k, 0f, 0f, 0f, null, 1f, false) ?: return d.bounds(1f, 0f, 0f, 0f); val w = s.lines.width; val h = s.lines.height; var l = w; var t = h; var r = 0; var b = 0
        for (y in 0 until h) for (x in 0 until w) if (ink[y * w + x].toInt() != 0) { l = min(l, x); t = min(t, y); r = max(r, x); b = max(b, y) }
        return RectF((s.x + l) / k, (s.y + t) / k, (s.x + r + 1) / k, (s.y + b + 1) / k).apply { inset(-.1f, -.1f) }
    }

    private fun trace(d: Doll, scale: Float, cx: Float, cy: Float, roll: Float, left: Float, top: Float, right: Float, bottom: Float, line: Float, face: Boolean, size: Float, whole: Boolean): Shot? {
        val b = d.body; if (sx.size < b.most) { sx = FloatArray(b.most); sy = FloatArray(b.most); sz = FloatArray(b.most) }
        val v = d.view; val r = Math.toRadians(roll.toDouble()); val rc = cos(r).toFloat() * scale; val rs = sin(r).toFloat() * scale
        val x0 = floor(left).toInt(); val y0 = floor(top).toInt(); val w = (ceil(right).toInt() - x0 + 7) / 8 * 8; val h = ceil(bottom).toInt() - y0; if (w < 8 || h < 4) return null
        val n = w * h; if (depth.size < n) { depth = FloatArray(n); part = ByteArray(n); kind = ByteArray(n); ink = ByteArray(n) }; if (lo.size < h) { lo = IntArray(h); hi = IntArray(h) }
        java.util.Arrays.fill(depth, 0, n, -1e9f); java.util.Arrays.fill(part, 0, n, 0); java.util.Arrays.fill(kind, 0, n, 0); java.util.Arrays.fill(ink, 0, n, 0); java.util.Arrays.fill(lo, 0, h, w); java.util.Arrays.fill(hi, 0, h, -1)
        var id = 0; val ox = cx - x0; val oy = cy - y0
        for (side in 0..1) for (p in b.parts) {
            id++; val alone = p.seg < Dolls.ARM; if (side == 1 && alone || p.shape >= 0 && p.shape != d.hands[side]) continue
            val flip = if (side == 1) -1f else 1f; val seg = if (side == 1) p.seg + Dolls.RIGHT else p.seg; val m = p.v.size / 3
            if (p.kind == 1) bend(d, b, p, v) else {
                val q = (v * d.world[seg]); val c = v * d.place[seg]; val j = b.joint[seg]
                val m00 = 1 - 2 * (q.y * q.y + q.z * q.z); val m01 = 2 * (q.x * q.y - q.w * q.z); val m02 = 2 * (q.x * q.z + q.w * q.y); val m10 = 2 * (q.x * q.y + q.w * q.z); val m11 = 1 - 2 * (q.x * q.x + q.z * q.z); val m12 = 2 * (q.y * q.z - q.w * q.x); val m20 = 2 * (q.x * q.z - q.w * q.y); val m21 = 2 * (q.y * q.z + q.w * q.x); val m22 = 1 - 2 * (q.x * q.x + q.y * q.y)
                for (i in 0 until m) { val a = p.v[i * 3] * flip - j.x; val f = p.v[i * 3 + 1] - j.y; val g = p.v[i * 3 + 2] - j.z; sx[i] = m00 * a + m01 * f + m02 * g + c.x; sy[i] = m10 * a + m11 * f + m12 * g + c.y; sz[i] = m20 * a + m21 * f + m22 * g + c.z }
            }
            // the torso wins where it touches a thigh, so that their seam is one clean line
            val near = if (p.kind == 1) .07f else 0f
            for (i in 0 until m) { val z = sz[i]; val k = Doll.EYE / (Doll.EYE - z); val a = sx[i] * k; val f = sy[i] * k; sx[i] = ox + a * rc + f * rs; sy[i] = oy + a * rs - f * rc; sz[i] = z + near }
            fill(p, id.toByte(), w, h, -flip, if (p.kind == 3 && face) b else null)
        }
        edges(w, h, scale, line); soften(w, h)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8).apply { density = Bitmap.DENSITY_NONE }
        if (out.rowBytes == w) out.copyPixelsFromBuffer(ByteBuffer.wrap(ink, 0, n)) else { val row = ByteArray(out.rowBytes * h); for (y in 0 until h) System.arraycopy(ink, y * w, row, y * out.rowBytes, w); out.copyPixelsFromBuffer(ByteBuffer.wrap(row)) }
        return Shot(out, x0 * size, y0 * size, size, whole)
    }

    /** The waist follows both the pelvis and the chest. */
    private fun bend(d: Doll, b: Dolls.Body, p: Dolls.Part, v: Quat) {
        val b0 = b.joint[Dolls.BELLY].y - .9f * b.size; val c0 = b.joint[Dolls.CHEST].y + 1.3f * b.size; val q = Array(3) { v * d.world[it] }; val c = Array(3) { v * d.place[it] }
        for (i in 0 until p.v.size / 3) {
            val s = V3(p.v[i * 3], p.v[i * 3 + 1], p.v[i * 3 + 2]); val f = Weave.step(b0, c0, s.y) * 2; val a = min(1f, f); val g = max(0f, f - 1); var x = 0f; var y = 0f; var z = 0f
            for (k in 0..2) { val part = if (k == 0) 1 - a else if (k == 1) a - g else g; if (part <= 0f) continue; val o = q[k] * (s - b.joint[k]) + c[k]; x += o.x * part; y += o.y * part; z += o.z * part }
            sx[i] = x; sy[i] = y; sz[i] = z
        }
    }

    /** Only what looks towards the viewer is laid out; [front] tells which way round that is. */
    private fun fill(p: Dolls.Part, id: Byte, w: Int, h: Int, front: Float, face: Dolls.Body?) {
        val t = p.t; val size = t.size; var n = 0; val fz = face?.let { it.joint[Dolls.HEAD].z + it.brow } ?: 0f; val eye = face?.eye ?: 0f; val sx = sx; val sy = sy; val sz = sz; val depth = depth; val part = part; val kind = kind; val lo = lo; val hi = hi
        while (n < size) {
            val a = t[n]; val b = t[n + 1]; val c = t[n + 2]; n += 3
            val ax = sx[a]; val ay = sy[a]; val bx = sx[b]; val by = sy[b]; val cx = sx[c]; val cy = sy[c]; val area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax); if (area * front < 1e-7f) continue
            var least = if (ax < bx) ax else bx; if (cx < least) least = cx; var most = if (ax > bx) ax else bx; if (cx > most) most = cx; if (most < 0f || least > w) continue
            // the middle of a pixel counts; 4096 more keeps the rounding on the safe side of zero
            var x0 = (least + 4096.5f).toInt() - 4096; var x1 = (most + 4095.5f).toInt() - 4096; if (x0 < 0) x0 = 0; if (x1 >= w) x1 = w - 1; if (x0 > x1) continue
            least = if (ay < by) ay else by; if (cy < least) least = cy; most = if (ay > by) ay else by; if (cy > most) most = cy; if (most < 0f || least > h) continue
            var y0 = (least + 4096.5f).toInt() - 4096; var y1 = (most + 4095.5f).toInt() - 4096; if (y0 < 0) y0 = 0; if (y1 >= h) y1 = h - 1; if (y0 > y1) continue
            val inv = 1 / area; val w0x = (by - cy) * inv; val w0y = (cx - bx) * inv; val w1x = (cy - ay) * inv; val w1y = (ax - cx) * inv; val cz = sz[c]; val az = sz[a] - cz; val bz = sz[b] - cz
            var r0 = ((bx - x0 - .5f) * (cy - y0 - .5f) - (by - y0 - .5f) * (cx - x0 - .5f)) * inv; var r1 = ((cx - x0 - .5f) * (ay - y0 - .5f) - (cy - y0 - .5f) * (ax - x0 - .5f)) * inv
            for (y in y0..y1) {
                if (x0 < lo[y]) lo[y] = x0; if (x1 > hi[y]) hi[y] = x1
                var u = r0; var v = r1; var i = y * w + x0
                for (x in x0..x1) {
                    if (u >= -1e-5f && v >= -1e-5f && u + v <= 1.00001f) {
                        val z = u * az + v * bz + cz
                        if (z > depth[i]) {
                            depth[i] = z; part[i] = id; var k = 0
                            if (face != null) { val s = 1 - u - v; if (p.v[a * 3 + 2] * u + p.v[b * 3 + 2] * v + p.v[c * 3 + 2] * s >= fz) k = 1 + (if (p.v[a * 3] * u + p.v[b * 3] * v + p.v[c * 3] * s > 0) 1 else 0) + (if (p.v[a * 3 + 1] * u + p.v[b * 3 + 1] * v + p.v[c * 3 + 1] * s > eye) 2 else 0) }
                            kind[i] = k.toByte()
                        }
                    }
                    u += w0x; v += w1x; i++
                }
                r0 += w0y; r1 += w1y
            }
        }
    }

    /** Finds the lines, forgets the crumbs among them, and draws the rest with a round tip. */
    private fun edges(w: Int, h: Int, scale: Float, line: Float) {
        val far = .10f + 5 / scale; val n = w * h; val mark = ink; count = 0   // the kind of line: 1 depth, 2 seam, 3 face
        for (y in 0 until h) { val row = y * w
            // a line lies left of or above what it belongs to, so the row below counts as well
            var a = lo[y]; var e = hi[y]; if (y < h - 1) { a = min(a, lo[y + 1]); e = max(e, hi[y + 1]) }; a = max(0, a - 1)
            for (x in a..e) { val i = row + x; val z = depth[i]; val p = part[i]; var m = 0
                if (x < w - 1) { val j = i + 1; val q = part[j]; if (p != q || p.toInt() != 0) { if (abs(z - depth[j]) > far) m = 1 else if (p != q) m = 2 else if (kind[i] != kind[j] && kind[i] > 0 && kind[j] > 0) m = 3 } }
                if (m != 1 && y < h - 1) { val j = i + w; val q = part[j]; if (p != q || p.toInt() != 0) { if (abs(z - depth[j]) > far) m = 1 else if (p != q) m = 2 else if (m == 0 && kind[i] != kind[j] && kind[i] > 0 && kind[j] > 0) m = 3 } }
                if (m != 0) { mark[i] = m.toByte(); if (count == spots.size) spots = spots.copyOf(count * 2); spots[count++] = i } } }
        val least = max(5, (line * 2.5f).toInt()); val brushes = arrayOf(tip(line * 1.0f, 255f), tip(line * .84f, 225f), tip(line * .62f, 90f)); var kept = 0
        // connected lines, one after the other; a taken pixel loses its mark. Face lines are kept apart from the others
        for (o in 0 until count) { val s = spots[o]; if (mark[s] <= 0) continue
            val thin = mark[s].toInt() == 3; var top = 0; stack[top++] = s; kind[s] = mark[s]; mark[s] = 0; var from = 0
            while (from < top) { val i = stack[from++]; val x = i % w
                for (dy in -1..1) for (dx in -1..1) { val j = i + dy * w + dx; if (j < 0 || j >= n || x + dx < 0 || x + dx >= w || mark[j] <= 0 || (mark[j].toInt() == 3) != thin) continue; kind[j] = mark[j]; mark[j] = 0; if (top == stack.size) stack = stack.copyOf(top * 2); stack[top++] = j } }
            if (top >= least) { if (kept + top > keep.size) keep = keep.copyOf(max(keep.size * 2, kept + top)); System.arraycopy(stack, 0, keep, kept, top); kept += top }
        }
        for (o in 0 until kept) { val i = keep[o]; val x = i % w; val y = i / w; val b = brushes[kind[i] - 1]; val r = b.r; if (x - r < lo[y]) lo[y] = max(0, x - r); if (x + r > hi[y]) hi[y] = min(w - 1, x + r)
            for (dy in max(-r, -y)..min(r, h - 1 - y)) { var k = (dy + r) * (2 * r + 1); val q = (y + dy) * w + x; for (dx in -r..r) { val c = b.a[k++]; if (c == 0 || x + dx < 0 || x + dx >= w) continue; if (c > (ink[q + dx].toInt() and 255)) ink[q + dx] = c.toByte() } } }
        reach = brushes[0].r + 1
    }

    private var keep = IntArray(4096); private var reach = 0

    /** Takes the steps out of slanted lines. */
    private fun soften(w: Int, h: Int) {
        // the tip reaches over the edge of the figure
        val a0 = IntArray(h); val e0 = IntArray(h); for (y in 0 until h) { var l = w; var e = -1; for (d in -reach..reach) { val q = y + d; if (q in 0 until h && hi[q] >= 0) { l = min(l, lo[q]); e = max(e, hi[q]) } }; a0[y] = max(0, l - reach); e0[y] = min(w - 1, e + reach) }
        val a = ink; val b = kind; java.util.Arrays.fill(b, 0, w * h, 0)
        for (y in 0 until h) { if (e0[y] < reach) continue; val o = y * w; var l = 0; var c = a[o + a0[y]].toInt() and 255; for (x in a0[y]..e0[y]) { val r = if (x < w - 1) a[o + x + 1].toInt() and 255 else 0; b[o + x] = ((l + 2 * c + r) shr 2).toByte(); l = c; c = r } }
        for (y in 0 until h) { if (e0[y] < reach) continue; val o = y * w; val u = if (y > 0) o - w else o; val d = if (y < h - 1) o + w else o; for (x in a0[y]..e0[y]) a[o + x] = (((b[u + x].toInt() and 255) + 2 * (b[o + x].toInt() and 255) + (b[d + x].toInt() and 255)) shr 2).toByte() }
    }

    private class Tip(val r: Int, val a: IntArray)
    private fun tip(wide: Float, most: Float): Tip { val half = wide / 2; val r = ceil(half + .5f).toInt(); return Tip(r, IntArray((2 * r + 1) * (2 * r + 1)) { val dx = it % (2 * r + 1) - r; val dy = it / (2 * r + 1) - r; (most * (half + .5f - sqrt((dx * dx + dy * dy).toFloat())).coerceIn(0f, min(1f, wide))).toInt() }) }

    companion object { const val MOST = 8_000_000f }
}
