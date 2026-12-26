package com.wavecurve.draw.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.OutputStream

/**
 * Writes a drawing as a Photoshop file with its layers: names, opacity, blend modes, visibility, clipping and locks all
 * come along, and gradients become pixels. Made entirely on the phone from the published file format.
 */
object Psd {
    private const val BAND = 256

    private fun key(b: Blend) = when (b) {
        Blend.NORMAL -> "norm"; Blend.MULTIPLY -> "mul "; Blend.DARKEN -> "dark"; Blend.BURN -> "idiv"; Blend.SCREEN -> "scrn"; Blend.LIGHTEN -> "lite"; Blend.DODGE -> "div "; Blend.ADD -> "lddg"
        Blend.OVERLAY -> "over"; Blend.SOFT -> "sLit"; Blend.HARD -> "hLit"; Blend.DIFFERENCE -> "diff"; Blend.EXCLUSION -> "smud"; Blend.HUE -> "hue "; Blend.SATURATION -> "sat "; Blend.COLOR -> "colr"; Blend.LUMINOSITY -> "lum "
    }

    /** One layer of the file, its pixels already packed into [data]. */
    private class Sheet(val name: String, val box: Rect, val lengths: LongArray, val data: File, val blend: Blend, val opacity: Int, val visible: Boolean, val clip: Boolean, val keeps: Boolean)

    /** [area] of the canvas becomes a picture of [w] x [h]. [temp] is a folder for the time being. */
    fun write(doc: Document, area: RectF, w: Int, h: Int, temp: File, to: OutputStream) {
        val dir = File(temp, "psd${System.nanoTime()}").apply { mkdirs() }
        try {
            val sheets = ArrayList<Sheet>(); val scale = w / area.width(); val whole = Rect(0, 0, w, h)
            fun add(name: String, box: Rect, blend: Blend = Blend.NORMAL, opacity: Float = 1f, visible: Boolean = true, clip: Boolean = false, keeps: Boolean = false, draw: (Canvas, RectF) -> Unit) {
                val f = File(dir, "${sheets.size}"); val n = pack(box, area, scale, f, 4, draw)
                sheets.add(Sheet(name, box, n, f, blend, Math.round(opacity * 255), visible, clip, keeps))
            }
            // paper one can look through is there, but hidden
            add("Paper", whole, visible = !doc.bare) { c, part ->
                c.drawColor(doc.paper); if (doc.sky.on) doc.sky.paint(c, scale, -part.left * scale, -part.top * scale, 0f, 0f, part.width() * scale, part.height() * scale)
            }
            doc.layers.forEachIndexed { i, l ->
                val box = if (l.fill != null) whole else extent(doc, l, area, scale, whole)
                add(l.name, box, l.blend, l.opacity, l.visible, doc.baseOf(i) >= 0, l.keepsShape) { c, part -> Render.layer(doc, l, c, part, scale, Paint().apply { isFilterBitmap = scale != 1f }) }
            }
            if (doc.grain) add("Paper texture", whole) { c, part ->
                val pw = part.width() * scale; val ph = part.height() * scale; Render.paper(c, doc, scale, -part.left * scale, -part.top * scale, 0f, 0f, pw, ph)
                // without paper it only lies where there is paint
                if (doc.bare) { c.saveLayer(null, Paint().apply { blendMode = android.graphics.BlendMode.DST_IN }); val p = Paint().apply { isFilterBitmap = scale != 1f }; Render.stack(c, doc.shown) { l, a, m -> p.alpha = a; p.blendMode = m; Render.layer(doc, l, c, part, scale, p) }; c.restore() }
            }

            val o = DataOutputStream(BufferedOutputStream(to, 1 shl 16))
            o.writeBytes("8BPS"); o.writeShort(1); o.write(ByteArray(6)); o.writeShort(3); o.writeInt(h); o.writeInt(w); o.writeShort(8); o.writeShort(3)
            o.writeInt(0)   // no palette
            // 72 dpi, so that nothing guesses
            val res = ByteArrayOutputStream().also { b -> DataOutputStream(b).apply { writeBytes("8BIM"); writeShort(1005); writeShort(0); writeInt(16); writeInt(72 shl 16); writeShort(1); writeShort(1); writeInt(72 shl 16); writeShort(1); writeShort(1) } }.toByteArray()
            o.writeInt(res.size); o.write(res)
            // layers
            val records = ByteArrayOutputStream(); val r = DataOutputStream(records)
            r.writeShort(sheets.size)
            for (s in sheets) {
                r.writeInt(s.box.top); r.writeInt(s.box.left); r.writeInt(s.box.bottom); r.writeInt(s.box.right)
                r.writeShort(4); for (c in 0 until 4) { r.writeShort(if (c == 0) -1 else c - 1); r.writeInt(s.lengths[c].toInt()) }
                r.writeBytes("8BIM"); r.writeBytes(key(s.blend)); r.writeByte(s.opacity); r.writeByte(if (s.clip) 1 else 0)
                r.writeByte((if (s.keeps) 1 else 0) or (if (s.visible) 0 else 2) or 8); r.writeByte(0)
                val x = ByteArrayOutputStream(); val e = DataOutputStream(x)
                e.writeInt(0); e.writeInt(0)   // no mask, no blending ranges
                val plain = ByteArray(minOf(s.name.length, 31)) { s.name[it].let { c -> if (c.code in 32..126) c.code.toByte() else '_'.code.toByte() } }
                e.writeByte(plain.size); e.write(plain); while ((x.size() - 8) % 4 != 0) e.writeByte(0)
                val pad = s.name.length % 2; e.writeBytes("8BIM"); e.writeBytes("luni"); e.writeInt(4 + (s.name.length + pad) * 2); e.writeInt(s.name.length); e.writeChars(s.name); if (pad == 1) e.writeShort(0)
                r.writeInt(x.size()); r.write(x.toByteArray())
            }
            val pixels = sheets.sumOf { it.data.length() }; val odd = ((records.size() + pixels) % 2).toInt(); val info = records.size() + pixels + odd
            if (info > Int.MAX_VALUE - 1000L) throw OutOfMemoryError()
            o.writeInt((info + 8).toInt()); o.writeInt(info.toInt()); o.write(records.toByteArray())
            for (s in sheets) s.data.inputStream().use { it.copyTo(o) }
            if (odd == 1) o.writeByte(0)
            o.writeInt(0)   // no global mask
            // the finished picture, for programs that show no layers
            val f = File(dir, "all"); flat(doc, area, w, h, f); f.inputStream().use { it.copyTo(o) }
            o.flush()
        } finally { dir.deleteRecursively() }
    }

    /** Where [l] has paint, in pixels of the file. */
    private fun extent(doc: Document, l: Layer, area: RectF, scale: Float, whole: Rect): Rect {
        if (l.tiles.isEmpty()) return Rect()
        var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = Int.MIN_VALUE; var y1 = Int.MIN_VALUE
        for (t in l.tiles.values) { x0 = minOf(x0, t.tx); y0 = minOf(y0, t.ty); x1 = maxOf(x1, t.tx + 1); y1 = maxOf(y1, t.ty + 1) }
        val r = RectF((x0 * TS - area.left) * scale, (y0 * TS - area.top) * scale, (x1 * TS - area.left) * scale, (y1 * TS - area.top) * scale); val o = Rect(); r.roundOut(o); o.inset(-1, -1)
        return if (o.intersect(whole)) o else Rect()
    }

    /** Draws [box] band by band and packs it, one channel after the other: alpha, red, green, blue. Returns the length of each. */
    private fun pack(box: Rect, area: RectF, scale: Float, to: File, channels: Int, draw: (Canvas, RectF) -> Unit): LongArray {
        val w = box.width(); val h = box.height()
        if (w == 0 || h == 0) { to.outputStream().use { o -> repeat(channels) { o.write(byteArrayOf(0, 0)) } }; return LongArray(channels) { 2 } }
        val out = Array(channels) { ByteArrayOutputStream() }; val sizes = Array(channels) { ByteArrayOutputStream() }
        val b = Px.bitmap(w, BAND); val px = IntArray(w * BAND); val row = Array(4) { ByteArray(w) }; val packed = ByteArray(w + w / 100 + 16)
        // drawn at double size where halving keeps fine lines clean, as everywhere else
        val twice = scale > .3f && scale < .7f; val big = if (twice) Px.bitmap(w * 2, BAND * 2) else null; val soft = Paint().apply { isFilterBitmap = true }
        for (y in 0 until h step BAND) {
            val part = RectF(area.left + box.left / scale, area.top + (box.top + y) / scale, area.left + box.right / scale, area.top + (box.top + y + BAND) / scale)
            b.eraseColor(0)
            if (big != null) { big.eraseColor(0); val c = Canvas(big); c.scale(2f, 2f); draw(c, part); Canvas(b).drawBitmap(big, null, Rect(0, 0, w, BAND), soft) } else draw(Canvas(b), part)
            Px.read(b, px)
            for (yy in 0 until minOf(BAND, h - y)) {
                for (x in 0 until w) { val c = Px.toArgb(px[yy * w + x]); row[0][x] = (c ushr 24).toByte(); row[1][x] = (c ushr 16).toByte(); row[2][x] = (c ushr 8).toByte(); row[3][x] = c.toByte() }
                for (q in 0 until channels) { val n = squeeze(row[q + 4 - channels], packed); out[q].write(packed, 0, n); sizes[q].write(n ushr 8); sizes[q].write(n) }
            }
        }
        to.outputStream().buffered().use { o -> for (q in 0 until channels) { o.write(0); o.write(1); sizes[q].writeTo(o); out[q].writeTo(o) } }
        return LongArray(channels) { 2L + sizes[it].size() + out[it].size() }
    }

    private fun flat(doc: Document, area: RectF, w: Int, h: Int, to: File) {
        // here all channels share one table of lengths
        val out = Array(3) { ByteArrayOutputStream() }; val sizes = Array(3) { ByteArrayOutputStream() }; val scale = w / area.width(); val row = Array(3) { ByteArray(w) }; val packed = ByteArray(w + w / 100 + 16)
        for (y in 0 until h step BAND) {
            val n = minOf(BAND, h - y); val b = Render.region(doc, RectF(area.left, area.top + y / scale, area.right, area.top + (y + n) / scale), w, n, false); val px = IntArray(w * n); Px.read(b, px)
            for (yy in 0 until n) {
                for (x in 0 until w) { val c = Px.toArgb(px[yy * w + x]); row[0][x] = (c ushr 16).toByte(); row[1][x] = (c ushr 8).toByte(); row[2][x] = c.toByte() }
                for (q in 0 until 3) { val m = squeeze(row[q], packed); out[q].write(packed, 0, m); sizes[q].write(m ushr 8); sizes[q].write(m) }
            }
        }
        to.outputStream().buffered().use { o -> o.write(0); o.write(1); sizes.forEach { it.writeTo(o) }; out.forEach { it.writeTo(o) } }
    }

    /** PackBits: runs of equal bytes shrink to two. */
    internal fun squeeze(a: ByteArray, out: ByteArray): Int {
        var i = 0; var o = 0; val n = a.size
        while (i < n) {
            var run = 1; while (i + run < n && run < 128 && a[i + run] == a[i]) run++
            if (run >= 3) { out[o++] = (1 - run).toByte(); out[o++] = a[i]; i += run; continue }
            val from = i; i += run
            while (i < n && i - from < 128) { if (i + 2 < n && a[i] == a[i + 1] && a[i] == a[i + 2]) break; i++ }
            if (i - from > 128) i = from + 128
            out[o++] = (i - from - 1).toByte(); System.arraycopy(a, from, out, o, i - from); o += i - from
        }
        return o
    }
}
