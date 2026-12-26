package com.wavecurve.draw.engine

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/** Makes single strokes and areas soft before they are laid onto a layer, so that what lies beneath stays sharp. */
class Haze(private val doc: Document) {
    private var sums = Array(4) { FloatArray(0) }; private var half = FloatArray(0)
    private val pen = Paint(Paint.FILTER_BITMAP_FLAG)

    private fun lay(l: Layer, r: RectF, b: Bitmap, f: Float, paint: Paint, touches: ((Long) -> Boolean)?): Edit? {
        val sel = doc.selection; val m = Matrix().apply { setScale(f, f); postTranslate(r.left, r.top) }
        return Render.stamp(doc, l, Matrix(), r, touches) { c -> if (sel != null) { if (sel.inverse) c.clipOutPath(sel.outline) else c.clipPath(sel.outline) }; c.drawBitmap(b, m, paint) }
    }

    /** One area in one color, with an edge that is [blur] soft. */
    fun area(l: Layer, p: Path, color: Int, blur: Float): Edit? {
        val r = RectF(); p.computeBounds(r, true); r.inset(-blur * 2 - 3, -blur * 2 - 3)
        val f = max(1f, max(blur / 5f, sqrt(r.width() * r.height() / 500_000f))); val b = Px.bitmap(ceil(r.width() / f).toInt().coerceAtLeast(1), ceil(r.height() / f).toInt().coerceAtLeast(1))
        val q = Paint(Paint.ANTI_ALIAS_FLAG); q.color = color; q.maskFilter = BlurMaskFilter(max(.3f, blur), BlurMaskFilter.Blur.NORMAL)
        Canvas(b).apply { scale(1 / f, 1 / f); translate(-r.left, -r.top); drawPath(p, q) }
        return lay(l, r, b, f, pen, null)
    }

    /** Lays everything that was painted on [from] onto [l], [blur] pixels soft. Thin lines keep some of their strength, else nothing would be left of them. */
    fun strokes(l: Layer, from: Layer, blur: Float): Edit? {
        if (from.tiles.isEmpty()) return null
        val sigma = blur * .577f; var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = Int.MIN_VALUE; var y1 = Int.MIN_VALUE
        for (k in from.tiles.keys) { x0 = minOf(x0, keyX(k)); y0 = minOf(y0, keyY(k)); x1 = maxOf(x1, keyX(k) + 1); y1 = maxOf(y1, keyY(k) + 1) }
        var f = 1; while (f < 16 && sigma / f >= 5f) f *= 2
        val pad = ceil(sigma * 2.6f).toInt() + f; fun wide() = ((x1 - x0) * TS + 2 * pad) / f + 2
        fun high() = ((y1 - y0) * TS + 2 * pad) / f + 2
        while (f < 64 && wide().toLong() * high() > 1_600_000) f *= 2
        // the corner lies on a whole small pixel
        val w = wide(); val h = high(); val ox = Math.floorDiv(x0 * TS - pad, f) * f; val oy = Math.floorDiv(y0 * TS - pad, f) * f; val n = w * h
        if (half.size < n) { half = FloatArray(n); sums = Array(4) { FloatArray(n) } } else for (s in sums) s.fill(0f, 0, n)
        val bw = (w + 15) / 16; val bh = (h + 15) / 16; val full = BooleanArray(bw * bh); val px = IntArray(TS * TS); var top = 0; val share = 1f / (f * f)
        for ((k, t) in from.tiles) { val b = t.bmp ?: continue; Px.read(b, px); val tx = keyX(k) * TS - ox; val ty = keyY(k) * TS - oy
            for (y in 0 until TS) { val sy = (ty + y) / f; for (x in 0 until TS) { val v = px[y * TS + x]; if (v == 0) continue; val sx = (tx + x) / f; val i = sy * w + sx; full[(sy shr 4) * bw + (sx shr 4)] = true; val al = v ushr 24; if (al > top) top = al
                sums[0][i] += (v and 255) * share; sums[1][i] += (v shr 8 and 255) * share; sums[2][i] += (v shr 16 and 255) * share; sums[3][i] += al * share } } }
        if (top == 0) return null
        // only blocks with paint in or right beside them have anything to do
        val near = BooleanArray(bw * bh) { val x = it % bw; val y = it / bw; var any = false; for (v in max(0, y - 1)..minOf(bh - 1, y + 1)) for (u in max(0, x - 1)..minOf(bw - 1, x + 1)) any = any || full[v * bw + u]; any }
        val s = sigma / f; val r = ceil(s * 2.6f).toInt().coerceIn(1, 15); val g = FloatArray(r * 2 + 1) { val d = (it - r).toFloat(); exp(-d * d / (2 * s * s)) }; val sum = g.sum(); for (i in g.indices) g[i] /= sum
        fun blocks(job: (Int, Int, Int, Int) -> Unit) { for (v in 0 until bh) for (u in 0 until bw) if (near[v * bw + u]) job(u * 16, minOf(w, u * 16 + 16), v * 16, minOf(h, v * 16 + 16)) }
        for (a in sums) {
            half.fill(0f, 0, n)
            blocks { xa, xb, ya, yb -> for (y in ya until yb) for (x in xa until xb) { var q = 0f; for (d in -r..r) { val u = x + d; if (u in 0 until w) q += a[y * w + u] * g[d + r] }; half[y * w + x] = q } }
            blocks { xa, xb, ya, yb -> for (y in ya until yb) for (x in xa until xb) { var q = 0f; for (d in -r..r) { val v = y + d; if (v in 0 until h) q += half[v * w + x] * g[d + r] }; a[y * w + x] = q } }
        }
        var most = 0f; for (i in 0 until n) if (sums[3][i] > most) most = sums[3][i]
        val gain = (top / max(1f, most)).coerceAtLeast(1f).pow(.65f); val o = IntArray(n)
        for (i in 0 until n) { val al = (sums[3][i] * gain + .5f).toInt().coerceAtMost(255); if (al == 0) continue; fun c(k: Int) = (sums[k][i] * gain + .5f).toInt().coerceAtMost(al)
            o[i] = (al shl 24) or (c(2) shl 16) or (c(1) shl 8) or c(0) }
        val b = Px.bitmap(w, h); Px.write(b, o); val keys = HashSet<Long>()
        blocks { xa, xb, ya, yb -> for (ty in Math.floorDiv(oy + (ya - 1) * f, TS)..Math.floorDiv(oy + (yb + 1) * f, TS)) for (tx in Math.floorDiv(ox + (xa - 1) * f, TS)..Math.floorDiv(ox + (xb + 1) * f, TS)) keys.add(tileKey(tx, ty)) }
        return lay(l, RectF(ox.toFloat(), oy.toFloat(), ox + w * f.toFloat(), oy + h * f.toFloat()), b, f.toFloat(), pen) { it in keys }
    }
}
