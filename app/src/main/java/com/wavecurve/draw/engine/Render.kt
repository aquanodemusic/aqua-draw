package com.wavecurve.draw.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.floor

/** Drawing the document somewhere other than the screen. */
object Render {

    private val cut = Paint().apply { blendMode = android.graphics.BlendMode.DST_OUT; isFilterBitmap = true }

    /** Leaves colors alone and makes everything that is there at all fully opaque. */
    val SOLID = android.graphics.ColorMatrixColorFilter(floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 255f, 0f))

    /** A layer and those that show only within its outline. */
    class Pile(val base: Layer, val held: List<Layer>)

    fun piles(shown: List<Layer>): List<Pile> {
        val out = ArrayList<Pile>(); var i = 0
        while (i < shown.size) { var j = i + 1; while (j < shown.size && shown[j].clip) j++; out.add(Pile(shown[i], shown.subList(i + 1, j))); i = j }
        return out
    }

    /**
     * Puts a pile down. What it holds is first mixed with the base on a sheet of its own; of that sheet only as much
     * is laid on the base as the base itself covers, so its edge stays exactly as it was painted.
     */
    inline fun pile(c: Canvas, q: Pile, alpha: Int, blend: android.graphics.BlendMode, draw: (Layer, Int, android.graphics.BlendMode) -> Unit) {
        if (q.held.isEmpty()) { draw(q.base, alpha, blend); return }
        val over = android.graphics.BlendMode.SRC_OVER
        c.saveLayer(null, Paint().apply { this.alpha = alpha; blendMode = blend }); draw(q.base, 255, over)
        c.saveLayer(null, Paint().apply { blendMode = android.graphics.BlendMode.SRC_ATOP })
        // colors mix with the color of the base alone, not with how thin it is at its edges; plain paint needs no such care
        if (q.held.any { it.blend != Blend.NORMAL }) { c.saveLayer(null, Paint().apply { colorFilter = SOLID }); draw(q.base, 255, over); c.restore() } else draw(q.base, 255, over)
        for (l in q.held) draw(l, Math.round(l.opacity * 255), l.blend.mode)
        c.restore(); c.restore()
    }

    /** All of [shown] from the bottom up. */
    inline fun stack(c: Canvas, shown: List<Layer>, draw: (Layer, Int, android.graphics.BlendMode) -> Unit) {
        for (q in piles(shown)) pile(c, q, Math.round(q.base.opacity * 255), q.base.blend.mode, draw)
    }

    /** A layer as it counts: its gradient, what is erased from it, and the paint on top. [area] of the canvas goes to the upper left corner of the target. */
    fun layer(doc: Document, l: Layer, c: Canvas, area: RectF, scale: Float, paint: Paint) {
        val f = l.fill; if (f == null) { tiles(doc, l, c, area, scale, paint); return }
        val w = area.width() * scale; val h = area.height() * scale; val plain = paint.alpha == 255 && (paint.blendMode ?: android.graphics.BlendMode.SRC_OVER) == android.graphics.BlendMode.SRC_OVER && !l.pierced && !(f.water && f.clear)
        if (!plain) c.saveLayer(0f, 0f, w, h, Paint().apply { alpha = paint.alpha; blendMode = paint.blendMode })
        f.paint(c, scale, -area.left * scale, -area.top * scale, 0f, 0f, w, h)
        if (l.pierced) tiles(doc, l.holes!!, c, area, scale, cut)
        tiles(doc, l, c, area, scale, if (plain) paint else Paint().apply { isFilterBitmap = paint.isFilterBitmap })
        if (!plain) c.restore()
    }

    private fun tiles(doc: Document, l: Layer, c: Canvas, area: RectF, scale: Float, paint: Paint) {
        val dst = Rect()
        fun edge(v: Float, o: Float) = Math.round((v - o) * scale)
        if (scale <= 0.3f) {
            l.refreshLevels()
            val deep = scale <= 0.075f
            val level = if (deep) l.level2 else l.level1
            val span = if (deep) TS * 16 else TS * 4
            for ((k, b) in level) {
                val x = keyX(k) * span.toFloat(); val y = keyY(k) * span.toFloat()
                if (x > area.right || y > area.bottom || x + span < area.left || y + span < area.top) continue
                dst.set(edge(x, area.left), edge(y, area.top), edge(x + span, area.left), edge(y + span, area.top))
                c.drawBitmap(b, null, dst, paint)
            }
            return
        }
        val x0 = floor(area.left / TS).toInt(); val x1 = ceil(area.right / TS).toInt()
        val y0 = floor(area.top / TS).toInt(); val y1 = ceil(area.bottom / TS).toInt()
        for (ty in y0 until y1) for (tx in x0 until x1) {
            val b = doc.pixels(l, tileKey(tx, ty)) ?: continue
            val x = tx * TS.toFloat(); val y = ty * TS.toFloat()
            dst.set(edge(x, area.left), edge(y, area.top), edge(x + TS, area.left), edge(y + TS, area.top))
            c.drawBitmap(b, null, dst, paint)
        }
    }

    /** Renders a rectangle of the canvas into a bitmap of the given size. */
    fun region(doc: Document, area: RectF, outW: Int, outH: Int, transparent: Boolean, grain: Boolean = doc.grain && (!transparent || doc.bare)): Bitmap {
        val out = Px.bitmap(outW, outH)
        val c = Canvas(out)
        val scale = outW / area.width()
        fun all(c: Canvas, area: RectF, scale: Float, w: Float, h: Float) {
            if (!transparent) { c.drawColor(doc.paper); doc.sky.paint(c, scale, -area.left * scale, -area.top * scale, 0f, 0f, w, h) }
            val p = Paint().apply { isFilterBitmap = scale != 1f }
            stack(c, doc.shown) { l, a, m -> p.alpha = a; p.blendMode = m; layer(doc, l, c, area, scale, p) }
        }
        if (scale > 0.3f && scale < 0.7f) {    // render at double size and halve: no moiré on fine lines
            val step = 256; val strip = Px.bitmap(outW * 2, step * 2); val sc = Canvas(strip); val o = Paint().apply { isFilterBitmap = true }
            for (y in 0 until outH step step) {
                strip.eraseColor(0)
                all(sc, RectF(area.left, area.top + y / scale, area.right, area.top + (y + step) / scale), scale * 2, outW * 2f, step * 2f)
                c.drawBitmap(strip, null, Rect(0, y, outW, y + step), o)
            }
        } else if (doc.shown.any { it.clip } && outH > 512) {
            // held layers need extra sheets; in bands these stay small however large the picture is
            for (y in 0 until outH step 512) { c.save(); c.clipRect(0, y, outW, y + 512); all(c, area, scale, outW.toFloat(), outH.toFloat()); c.restore() }
        } else all(c, area, scale, outW.toFloat(), outH.toFloat())
        if (grain) paper(c, doc, scale, -area.left * scale, -area.top * scale, 0f, 0f, outW.toFloat(), outH.toFloat(), transparent)
        return out
    }

    private fun tiled(b: Bitmap, smooth: Boolean) = Paint(if (smooth) Paint.FILTER_BITMAP_FLAG else 0).apply { shader = android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT) }
    private val sheet by lazy { tiled(Grain.sheet, true) }
    private val rough by lazy { tiled(Grain.rough, true) }

    /**
     * Covers a rectangle with the bumps of the paper of [doc], which keep their place on the canvas. From far away they are
     * too small to see. [onPaint]: only where there is paint already, for paper one can look through.
     */
    fun paper(c: Canvas, doc: Document, scale: Float, ox: Float, oy: Float, l: Float, t: Float, r: Float, b: Float, onPaint: Boolean = false) {
        val k = scale * doc.grainSize; val a = ((k - .15f) / .45f).coerceIn(0f, 1f) * doc.crinkle; if (a <= 0f) return
        val p = if (a <= 1f) sheet else rough
        synchronized(p) {
            p.alpha = Math.round(a * 255 / (if (p === rough) Grain.ROUGH else 1f)).coerceAtMost(255); p.blendMode = if (onPaint) android.graphics.BlendMode.SRC_ATOP else android.graphics.BlendMode.SRC_OVER
            p.shader.setLocalMatrix(Matrix().apply { setScale(k, k); postTranslate(ox, oy) }); c.drawRect(l, t, r, b, p)
        }
    }

    /** Grey squares that stand for "nothing here", [cell] pixels wide. */
    fun squares(cell: Int): Paint {
        val n = cell.coerceAtLeast(1); val b = Px.bitmap(n * 2, n * 2); val c = Canvas(b); c.drawColor(-1); val g = Paint().apply { color = 0xFFE1E7EB.toInt() }
        c.drawRect(0f, 0f, n.toFloat(), n.toFloat(), g); c.drawRect(n.toFloat(), n.toFloat(), n * 2f, n * 2f, g); return tiled(b, false)
    }

    fun thumbnail(doc: Document, size: Int): Bitmap {
        val b = doc.contentBounds()
        val r = if (b == null) RectF(0f, 0f, 100f, 100f) else RectF(b)
        val m = maxOf(r.width(), r.height()) * 0.06f + 8f
        r.inset(-m, -m)
        val s = maxOf(r.width(), r.height())
        r.set(r.centerX() - s / 2, r.centerY() - s / 2, r.centerX() + s / 2, r.centerY() + s / 2)
        if (!doc.bare) return region(doc, r, size, size, false)
        return Px.bitmap(size, size).also { val c = Canvas(it); c.drawPaint(squares(size / 28)); c.drawBitmap(region(doc, r, size, size, true), 0f, 0f, null) }
    }

    /** Color under a canvas point as it looks on screen. */
    fun pick(doc: Document, x: Float, y: Float): Int {
        val fx = floor(x); val fy = floor(y)
        return region(doc, RectF(fx, fy, fx + 1, fy + 1), 1, 1, false, false).getPixel(0, 0) or (0xFF shl 24)
    }

    /** Paints something into a layer through [matrix] (its own coordinates to canvas) and returns the undo step. [touches] can leave out tiles where nothing would change. */
    fun stamp(doc: Document, l: Layer, matrix: Matrix, bounds: RectF, touches: ((Long) -> Boolean)? = null, draw: (Canvas) -> Unit): Edit? {
        val r = RectF(bounds); matrix.mapRect(r); r.inset(-2f, -2f); val keeps = l.keepsShape
        val old = HashMap<Long, Bitmap?>()
        for (ty in floor(r.top / TS).toInt() until ceil(r.bottom / TS).toInt()) for (tx in floor(r.left / TS).toInt() until ceil(r.right / TS).toInt()) {
            val k = tileKey(tx, ty); if (touches != null && !touches(k)) continue
            val before = doc.pixels(l, k); if (keeps && before == null) continue
            val b = Px.bitmap(TS, TS).apply { setHasMipMap(true) }
            val c = Canvas(b)
            if (before != null) c.drawBitmap(before, 0f, 0f, null)
            c.translate(-tx * TS.toFloat(), -ty * TS.toFloat())
            c.concat(matrix)
            draw(c)
            if (before == null && blank(b)) continue
            if (keeps) { val was = IntArray(TS * TS); val now = IntArray(TS * TS); Px.read(before!!, was); Px.read(b, now); for (i in now.indices) now[i] = Guard.shaped(was[i], now[i]); Px.write(b, now) }
            old[k] = before
            l.setBitmap(k, b)
        }
        return if (old.isEmpty()) null else TileEdit(l, old)
    }

    /** Clears what is selected on [l]. */
    fun erase(doc: Document, l: Layer, s: Selection): Edit? {
        val old = HashMap<Long, Bitmap?>()
        for (k in l.tiles.keys.toList()) { if (s.outside(k)) continue; val was = doc.pixels(l, k) ?: continue; val b = part(was, s.cover(k), false); old[k] = was; l.setBitmap(k, if (blank(b)) null else b) }
        return if (old.isEmpty()) null else TileEdit(l, old)
    }

    /** What of [b] is covered, or with [keep] off what is not. */
    private fun part(b: Bitmap, m: Selection.Cover, keep: Boolean): Bitmap {
        val a = IntArray(TS * TS); Px.read(b, a); for (i in a.indices) if (a[i] != 0) a[i] = Guard.lerp(0, a[i], if (keep) m[i] else 255 - m[i])
        return Px.bitmap(TS, TS).apply { setHasMipMap(true); Px.write(this, a) }
    }

    /**
     * Takes the part of [l] inside [path] or [chosen] (or everything) out of the layer. Returns it as a floating image in the same
     * place, with the hole already cut; null when there is nothing there or it is too large to hold.
     */
    fun lift(doc: Document, l: Layer, path: android.graphics.Path?, chosen: Selection? = null): FloatingImage? {
        val area = Rect(); val keys = l.tiles.keys.filter { chosen?.outside(it) != true }; if (keys.isEmpty()) return null
        area.set(keys.minOf { keyX(it) } * TS, keys.minOf { keyY(it) } * TS, (keys.maxOf { keyX(it) } + 1) * TS, (keys.maxOf { keyY(it) } + 1) * TS)
        if (path != null) { val b = RectF(); path.computeBounds(b, true); val r = Rect(); b.roundOut(r); r.inset(-1, -1); if (!area.intersect(r)) return null }
        if (area.width().toLong() * area.height() > 70_000_000L) return null
        val whole = Px.bitmap(area.width(), area.height()); val c = Canvas(whole)
        c.translate(-area.left.toFloat(), -area.top.toFloat())
        val inside = keys.filter { Rect.intersects(area, Rect(keyX(it) * TS, keyY(it) * TS, (keyX(it) + 1) * TS, (keyY(it) + 1) * TS)) }
        for (k in inside) doc.pixels(l, k)?.let { if (chosen != null) part(it, chosen.cover(k), true) else it }?.let { c.drawBitmap(it, keyX(k) * TS.toFloat(), keyY(k) * TS.toFloat(), null) }
        val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = android.graphics.BlendMode.CLEAR }
        if (path != null) c.drawPath(android.graphics.Path(path).apply { toggleInverseFillType() }, clear)
        // shrink to what is really there, so that the handles hug it
        val row = IntArray(area.width()); var x0 = area.width(); var x1 = -1; var y0 = -1; var y1 = -1
        for (y in 0 until area.height()) {
            whole.getPixels(row, 0, area.width(), 0, y, area.width(), 1)
            val a = row.indexOfFirst { it != 0 }; if (a < 0) continue
            val b = row.indexOfLast { it != 0 }
            if (y0 < 0) y0 = y; y1 = y; if (a < x0) x0 = a; if (b > x1) x1 = b
        }
        if (x1 < 0) return null
        val piece = Bitmap.createBitmap(whole, x0, y0, x1 - x0 + 1, y1 - y0 + 1).apply { density = Bitmap.DENSITY_NONE }
        val old = HashMap<Long, Bitmap?>()
        for (k in inside) {
            old[k] = doc.pixels(l, k)
            if (chosen != null) { val left = old[k]?.let { part(it, chosen.cover(k), false) }; l.setBitmap(k, left?.takeIf { !blank(it) }); continue }
            if (path == null) { l.setBitmap(k, null); continue }
            val b = Px.bitmap(TS, TS).apply { setHasMipMap(true) }; val q = Canvas(b)
            old[k]?.let { q.drawBitmap(it, 0f, 0f, null) }
            q.translate(-keyX(k) * TS.toFloat(), -keyY(k) * TS.toFloat()); q.drawPath(path, clear)
            l.setBitmap(k, if (blank(b)) null else b)
        }
        return FloatingImage(piece).apply {
            cx = area.left + x0 + piece.width / 2f; cy = area.top + y0 + piece.height / 2f; lift = Lift(l, TileEdit(l, old))
        }
    }

    /**
     * Turns the gradient of [l] into ordinary paint, as far as [view] and what is painted already reach.
     * With [over], that layer is flattened onto it in the same go.
     */
    fun bake(doc: Document, l: Layer, view: RectF, over: Layer? = null): Edit {
        val r = RectF(view); for (s in listOfNotNull(l, over)) for (k in s.tiles.keys) { val x = keyX(k) * TS.toFloat(); val y = keyY(k) * TS.toFloat(); r.union(x, y, x + TS, y + TS) }
        fun many(q: RectF) = (ceil(q.right / TS) - floor(q.left / TS)) * (ceil(q.bottom / TS) - floor(q.top / TS))
        if (many(r) > 700) r.set(view); while (many(r) > 1400) r.inset(r.width() * .1f, r.height() * .1f)
        val keys = HashSet<Long>(); for (ty in floor(r.top / TS).toInt() until ceil(r.bottom / TS).toInt()) for (tx in floor(r.left / TS).toInt() until ceil(r.right / TS).toInt()) keys.add(tileKey(tx, ty))
        keys.addAll(l.tiles.keys); if (over != null) keys.addAll(over.tiles.keys)
        val old = HashMap<Long, Bitmap?>(); val was = l.opacity; val pl = Paint().apply { alpha = if (over == null) 255 else Math.round(was * 255) }; val po = Paint().apply { if (over != null) { alpha = Math.round(over.opacity * 255); blendMode = over.blend.mode } }
        for (k in keys) {
            val before = doc.pixels(l, k); val b = Px.bitmap(TS, TS).apply { setHasMipMap(true) }; val c = Canvas(b); val x = keyX(k) * TS.toFloat(); val y = keyY(k) * TS.toFloat(); val a = RectF(x, y, x + TS, y + TS)
            layer(doc, l, c, a, 1f, pl); if (over != null) layer(doc, over, c, a, 1f, po)
            if (before == null && blank(b)) continue
            old[k] = before; l.setBitmap(k, b)
        }
        val e = ArrayList<Edit>(); e.add(TileEdit(l, old)); e.add(LayerFill(l, l.fill, l.holes)); l.fill = null; l.holes = null
        if (over != null) { e.add(LayerOpacity(l, was, 1f)); l.opacity = 1f }
        return Group(e)
    }

    /** Flattens [top] onto [bottom]. Both opacities are baked in, so the picture looks the same afterwards.
     * (With a blend mode, the upper layer can only mix with [bottom] from then on, not with what lies further below.) */
    fun mergeDown(doc: Document, top: Layer, bottom: Layer, view: RectF): Edit {
        // plain paint can simply join the paint above a gradient; everything else needs the gradient as pixels
        if (top.fill != null || bottom.fill != null && (top.blend != Blend.NORMAL || bottom.opacity < 1f)) return bake(doc, bottom, view, top)
        val old = HashMap<Long, Bitmap?>()
        val pt = Paint().apply { alpha = Math.round(top.opacity * 255); blendMode = top.blend.mode }
        val pb = Paint().apply { alpha = Math.round(bottom.opacity * 255) }
        val keys = if (bottom.opacity < 1f) top.tiles.keys + bottom.tiles.keys else top.tiles.keys.toSet()
        for (k in keys) {
            val before = doc.pixels(bottom, k)
            val b = Px.bitmap(TS, TS).apply { setHasMipMap(true) }
            val c = Canvas(b)
            if (before != null) c.drawBitmap(before, 0f, 0f, pb)
            doc.pixels(top, k)?.let { c.drawBitmap(it, 0f, 0f, pt) }
            old[k] = before
            bottom.setBitmap(k, b)
        }
        val was = bottom.opacity
        bottom.opacity = 1f
        return Group(listOf(TileEdit(bottom, old), LayerOpacity(bottom, was, 1f)))
    }

    /**
     * Flattens layer [i] onto what lies below it, held layers included, and takes the flattened ones out. The picture
     * looks the same afterwards. Null when there is nothing to merge with.
     */
    fun merge(doc: Document, i: Int, view: RectF): Edit? {
        val top = doc.layers[i]; if (i == 0) return null
        val was = doc.active; val own = doc.baseOf(i)
        if (top.clip && own >= 0) {
            val low = doc.layers[i - 1]
            // two that are held by the same layer simply join; the first one joins the layer that holds it
            val e = if (own < i - 1) mergeDown(doc, top, low, view) else flatten(doc, low, listOf(top), view, true)
            return take(doc, listOf(i), was, i - 1, e)
        }
        val to = doc.baseOf(i - 1).let { if (it >= 0) it else i - 1 }; val end = doc.above(i); val low = doc.layers[to]
        val e = if (to == i - 1 && end == i + 1) mergeDown(doc, top, low, view) else flatten(doc, low, doc.layers.subList(to + 1, end).toList(), view, false)
        return take(doc, (to + 1 until end).toList(), was, to, e)
    }

    private fun take(doc: Document, at: List<Int>, was: Int, now: Int, e: Edit): Edit {
        val gone = at.map { it to doc.layers[it] }; val step = object : Edit {
            override val bytes get() = gone.sumOf { (_, l) -> l.tiles.size * (TS * TS * 4L) }
            override fun undo(d: Document) { for ((i, l) in gone) d.layers.add(i, l); d.active = was }
            override fun redo(d: Document) { for ((_, l) in gone) d.layers.remove(l); d.active = now }
        }
        step.redo(doc); return Group(listOf(e, step))
    }

    /** Draws [low] and [more] into [low]. With [within], everything stays inside the outline of [low], which keeps its own looks. */
    private fun flatten(doc: Document, low: Layer, more: List<Layer>, view: RectF, within: Boolean): Edit {
        val e = ArrayList<Edit>(); val all = listOf(low) + more
        for (l in all) if (l.fill != null) e.add(bake(doc, l, view))
        val keys = HashSet<Long>(low.tiles.keys); if (!within) for (l in more) keys.addAll(l.tiles.keys)
        val old = HashMap<Long, Bitmap?>(); val p = Paint(); val shown = all.filter { it === low || it.visible && it.opacity > 0f }; val fresh = HashMap<Long, Bitmap>()
        for (k in keys) {
            val b = Px.bitmap(TS, TS).apply { setHasMipMap(true) }; val c = Canvas(b)
            piles(shown).forEachIndexed { n, q -> pile(c, q, if (n == 0 && within) 255 else Math.round(q.base.opacity * 255), if (n == 0) android.graphics.BlendMode.SRC_OVER else q.base.blend.mode) { l, a, m -> p.alpha = a; p.blendMode = m; doc.pixels(l, k)?.let { c.drawBitmap(it, 0f, 0f, p) } } }
            old[k] = doc.pixels(low, k); fresh[k] = b
        }
        for ((k, b) in fresh) low.setBitmap(k, if (blank(b)) null else b)
        e.add(TileEdit(low, old)); if (!within && low.opacity < 1f) { e.add(LayerOpacity(low, low.opacity, 1f)); low.opacity = 1f }
        return Group(e)
    }

    private val scratch = object : ThreadLocal<IntArray>() { override fun initialValue() = IntArray(TS * TS) }   // pen previews are drawn beside the picture
    private fun blank(b: Bitmap): Boolean { val a = scratch.get()!!; Px.read(b, a); return a.all { it == 0 } }
}
