package com.wavecurve.draw.engine

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Watercolor that runs. Water spreads over the paper from cell to cell, carries pigment along and dries; where it gets into
 * other paint, that paint is dissolved and runs as well.
 *
 * Every cell holds an amount of water and three densities, one for each color of light: how much of it the pigment swallows;
 * and a fourth one for the body of white and pale paint, which covers what lies below.
 * Densities add up, so that yellow and blue really become green. The paper lets the water through more easily in some places
 * than in others, which gives the edge its shape, and as the edge dries first, pigment gathers there.
 *
 * All strokes that follow each other stay in one puddle: a new one wets the older ones again where it touches them.
 *
 * Other pens can bring their paint as well. It is painted the usual way on a sheet of its own, gets wet and then dissolves.
 */
internal class Puddle(private val doc: Document) {
    /** One tile of paper. The arrays have a rim of six cells that repeats what lies on the tiles around. */
    private class Sheet(val key: Long, val n: Int, var dry: Bitmap?) {
        val m = n + 2 * RIM; val w = FloatArray(m * m); /** Where it has been wet at all: 1, else 0. */ val seen = FloatArray(m * m); val a = FloatArray(m * m); val b = FloatArray(m * m); val c = FloatArray(m * m); val d = FloatArray(m * m); val lift = FloatArray(m * m)
        val w2 = FloatArray(m * m); val a2 = FloatArray(m * m); val b2 = FloatArray(m * m); val c2 = FloatArray(m * m); val d2 = FloatArray(m * m)
        val high = FloatArray(m * m); /** How easily water runs through, about 1, and how much of it has to stand beside a dry cell before that gets wet. */ val ease = FloatArray(m * m); val wall = FloatArray(m * m); /** The same for this moment, and what the outline is cut from. */ val bar = FloatArray(m * m); val near = FloatArray(m * m); val rim = FloatArray(m * m); val mask = FloatArray(n * n); /** Where there was paint before this stroke. */ val old = BooleanArray(n * n)
        /** The paint that has been there before, as densities. */
        var da: FloatArray? = null; var db: FloatArray? = null; var dc: FloatArray? = null; var dd: FloatArray? = null
        var l = n; var t = n; var r = 0; var u = 0   // where it is wet
        val wet get() = l < r && t < u
        fun wets(x0: Int, y0: Int, x1: Int, y1: Int) { l = min(l, max(0, x0)); t = min(t, max(0, y0)); r = max(r, min(n, x1)); u = max(u, min(n, y1)) }
        var cl = n; var ct = n; var cr = 0; var cu = 0   // what has changed since it was last shown
        fun changes(x0: Int, y0: Int, x1: Int, y1: Int) { cl = min(cl, max(0, x0 - 4)); ct = min(ct, max(0, y0 - 4)); cr = max(cr, min(n, x1 + 4)); cu = max(cu, min(n, y1 + 4)) }
    }
    private class Kept(val before: Bitmap?) { val bmp: Bitmap = Px.bitmap(TS, TS).apply { setHasMipMap(true) } }
    private class Desk { val base = IntArray(TS * TS); val out = IntArray(TS * TS); val p = FloatArray((TS + 2 * RIM) * (TS + 2 * RIM)); val q = FloatArray((TS + 2 * RIM) * (TS + 2 * RIM)) }

    // the pen that brings the paint, if it is another one, where it paints, and what it has changed there
    private val paper by lazy { Document(java.io.File("/"), "").also { it.below = { k -> sheets[k]?.let { s -> s.dry } ?: doc.pixels(layer, k) } } }
    private val pen by lazy { StrokeEngine(paper).apply { heard = { k, l, t, r, b -> val d = news.getOrPut(k) { intArrayOf(TS, TS, 0, 0) }; d[0] = min(d[0], l); d[1] = min(d[1], t); d[2] = max(d[2], r); d[3] = max(d[3], b) } } }
    private val news = HashMap<Long, IntArray>(); private val first = HashMap<Long, Bitmap?>(); private var brings = false; private var down = false
    private val sheets = HashMap<Long, Sheet>(); private val kept = HashMap<Long, Kept>(); private val due = LinkedHashSet<Long>(); private val shut = HashSet<Long>()
    private lateinit var layer: Layer; private lateinit var brush: Brush; private var turns = Turn.NONE; private var guard: Guard? = null; private var shaped = false
    private var serial = -1; private var cell = 2; private var n = TS / 2
    private var ka = 0f; private var kb = 0f; private var kc = 0f; private var kd = 0f; private var water = 1f; private var rate = .3f; private var evap = .0025f; private var open = 1f; private var damp = .7f; private var all = true; private var frill = Brush.FRILL; private var calm = 0f; private var grit = Brush.GRIT; private var gritSize = 1f; private var most = .92f
    private var count = 0; private var px = 0f; private var py = 0f; private var pr = 0f; private var clock = 0L; private var steps = 0

    val tipX get() = if (brings) pen.tipX else px
    val tipY get() = if (brings) pen.tipY else py
    /** The paint still moves, or has not been shown yet. */
    val pending get() = due.isNotEmpty() || sheets.values.any { it.wet }

    /** How much everything is rounded off: very fine lines would vanish. */
    private fun calm(b: Brush, cell: Int) = (1 - b.frill) * ((b.size / cell - 2) / 4).coerceIn(0f, 1f)

    fun begin(l: Layer, b: Brush, argb: Int, turns: List<Turn>, level: Float, again: Boolean) {
        brings = b.tip != Tip.FLOW
        // some 16 to 32 cells across: water gets far in them, and the picture is drawn finer than they are; twice as many for what other pens paint
        val wide = if (brings) b.size * .55f else b.size; val c = when { wide <= 28f -> 1; wide <= 56f -> 2; wide <= 125f -> 4; wide <= 320f -> 8; else -> 16 }
        // still the same puddle, unless something else has happened to the drawing
        if (sheets.isNotEmpty() && (l !== layer || doc.history.serial != serial || c > cell * 4 || cell > c * 2 || b.frill != frill || b.grit != grit || b.gritSize != gritSize || abs(calm(b, cell) - calm) > .02f)) sheets.clear()
        if (sheets.isEmpty()) { cell = c; n = TS / c; calm = calm(b, c); grit = b.grit; gritSize = b.gritSize }
        frill = b.frill; layer = l; brush = b; this.turns = turns; guard = Guard(doc, l).takeIf { it.on }; shaped = guard?.alpha == true; kept.clear(); due.clear(); shut.clear(); for (s in sheets.values) { java.util.Arrays.fill(s.mask, 0f); for (y in 0 until s.n) for (x in 0 until s.n) { val i = (y + RIM) * s.m + x + RIM; if (s.a[i] + s.b[i] + s.c[i] + s.d[i] > .04f) s.old[y * s.n + x] = true } }
        val p = Px.premul(argb or (0xFF shl 24)); fun dense(s: Int) = min(3.6f, -ln(max(.02f, (p ushr s and 255) / 255f))) * b.opacity
        ka = dense(0); kb = dense(8); kc = dense(16); kd = body(min(p and 255, min(p ushr 8 and 255, p ushr 16 and 255))) * b.opacity
        val far = b.far; water = if (brings) .45f + .85f * far else .75f + .55f * far; rate = .12f + .08f * far; evap = .0050f - .0036f * far; open = 1.15f - .80f * far; damp = .55f + .36f * far; all = brings || b.form == 0; most = if (brings) .45f + .47f * far else .92f
        count = 0; clock = 0L; steps = 0; news.clear(); first.clear(); down = brings
        if (brings) { val s = Layer(1, ""); paper.layers.clear(); paper.layers.add(s); pen.begin(s, b.twin().apply { runs = 0f }, argb, false, turns, level, again = again) }
    }

    // ---------------------------------------------------------------- the pen

    private fun radius(p: Float) = max(brush.size * .5f * brush.curve(p), .6f)
    fun width(p: Float) = if (brings) pen.width(p) else radius(p) * 2

    fun point(x: Float, y: Float, p: Float, tilt: Float) {
        if (brings) { pen.point(x, y, p, tilt); return }
        if (count > 0 && hypot(x - px, y - py) < max(.4f, brush.size * .02f)) { pr = max(pr, p); if (count == 1) wash(x, y, pr, x, y, pr); return }
        if (count == 0) wash(x, y, p, x, y, p) else wash(px, py, pr, x, y, p)
        px = x; py = y; pr = p; count++
    }

    private fun wash(x0: Float, y0: Float, p0: Float, x1: Float, y1: Float, p1: Float) { val r0 = radius(p0); val r1 = radius(p1); for (t in turns) lay(t.x(x0, y0), t.y(x0, y0), r0, t.x(x1, y1), t.y(x1, y1), r1) }

    /** Water and pigment along a piece of the line. However often a stroke crosses itself, it lays its paint only once. */
    private fun lay(x0: Float, y0: Float, r0: Float, x1: Float, y1: Float, r1: Float) {
        val far = max(r0, r1) * 1.12f + cell; val soft = max(brush.softness * .9f, 1.5f * cell / max(r0, r1)).coerceAtMost(1f); val dx = x1 - x0; val dy = y1 - y0; val len = dx * dx + dy * dy
        val gx0 = floor((min(x0, x1) - far) / cell).toInt(); val gx1 = ceil((max(x0, x1) + far) / cell).toInt(); val gy0 = floor((min(y0, y1) - far) / cell).toInt(); val gy1 = ceil((max(y0, y1) + far) / cell).toInt()
        for (ty in Math.floorDiv(gy0, n)..Math.floorDiv(gy1 - 1, n)) for (tx in Math.floorDiv(gx0, n)..Math.floorDiv(gx1 - 1, n)) {
            val s = sheet(tileKey(tx, ty)) ?: continue; val ox = tx * n; val oy = ty * n; val lx0 = max(gx0 - ox, 0); val lx1 = min(gx1 - ox, n); val ly0 = max(gy0 - oy, 0); val ly1 = min(gy1 - oy, n); var any = false
            for (y in ly0 until ly1) { val cy = (oy + y + .5f) * cell; for (x in lx0 until lx1) {
                val cx = (ox + x + .5f) * cell; val q = if (len > 1e-6f) (((cx - x0) * dx + (cy - y0) * dy) / len).coerceIn(0f, 1f) else 0f; val i = (y + RIM) * s.m + x + RIM
                // the rim of the brush is never quite even
                val r = (r0 + (r1 - r0) * q) * (1f + .55f * (s.wall[i] - .33f)); val d = hypot(cx - x0 - dx * q, cy - y0 - dy * q); if (d >= r) continue
                var v = min(1f, (r - d) / (r * soft)); v = v * v * (3 - 2 * v); val had = s.mask[y * n + x]; if (v <= had) continue
                val more = v - had; s.mask[y * n + x] = v; s.w[i] = min(1.6f, s.w[i] + more * water); s.seen[i] = max(s.seen[i], min(1f, v * 3f)); s.a[i] += more * ka; s.b[i] += more * kb; s.c[i] += more * kc; s.d[i] += more * kd; any = true
            } }
            if (any) { s.wets(lx0, ly0, lx1, ly1); s.changes(lx0, ly0, lx1, ly1); due.add(s.key) }
        }
    }

    /** What the other pen has just painted gets wet, and from then on it dissolves like all paint that has been there before. */
    private fun soak() {
        if (news.isEmpty()) return; val l = ArrayList<Pair<Sheet, IntArray>>()
        for ((k, d) in news) { val s = sheet(k) ?: continue; if (k !in first) first[k] = s.dry; val b = paper.layers[0].tiles[k]?.bmp ?: first[k]; s.dry = b; if (s.da == null) { s.da = FloatArray(n * n); s.db = FloatArray(n * n); s.dc = FloatArray(n * n); s.dd = FloatArray(n * n) }; l.add(s to d) }
        news.clear()
        each(l) { (s, d) ->
            val q = desk.get()!!; val was = q.base; val now = q.out; val before = first[s.key]; val b = s.dry; if (before != null) Px.read(before, was) else java.util.Arrays.fill(was, 0); if (b != null) Px.read(b, now) else java.util.Arrays.fill(now, 0)
            val x0 = d[0] / cell; val x1 = (d[2] + cell - 1) / cell; val y0 = d[1] / cell; val y1 = (d[3] + cell - 1) / cell; val part = 1f / (cell * cell); val da = s.da!!; val db = s.db!!; val dc = s.dc!!; val dd = s.dd!!; var any = false
            for (cy in y0 until y1) for (cx in x0 until x1) {
                var a = 0f; var e = 0f; var c = 0f; var w = 0f; var cover = 0
                for (y in cy * cell until (cy + 1) * cell) for (x in cx * cell until (cx + 1) * cell) { val v = now[y * TS + x]; val o = was[y * TS + x]; if (v != o) cover += min(255, Px.diff(v, o) * 4); val al = v ushr 24; if (al == 0) continue
                    a += DENSE[(255 - al + (v and 255)).coerceIn(0, 255)]; e += DENSE[(255 - al + (v ushr 8 and 255)).coerceIn(0, 255)]; c += DENSE[(255 - al + (v ushr 16 and 255)).coerceIn(0, 255)]; w += body(255 - al + min(v and 255, min(v ushr 8 and 255, v ushr 16 and 255))) * al / 255f }
                a *= part; e *= part; c *= part; w *= part; val j = cy * n + cx; val i = (cy + RIM) * s.m + cx + RIM; val up = s.lift[i]
                // where some has been dissolved already, the same share of the new paint is
                if (up > 0f) { s.a[i] = max(0f, s.a[i] + up * (a - da[j])); s.b[i] = max(0f, s.b[i] + up * (e - db[j])); s.c[i] = max(0f, s.c[i] + up * (c - dc[j])); s.d[i] = max(0f, s.d[i] + up * (w - dd[j])) }
                da[j] = a; db[j] = e; dc[j] = c; dd[j] = w
                val v = cover * part / 255f; val had = s.mask[j]; if (v > had) { s.mask[j] = v; s.w[i] = min(1.6f, s.w[i] + (v - had) * water); if (v > .25f) s.seen[i] = 1f; any = true }
            }
            if (any) s.wets(x0, y0, x1, y1); s.changes(x0, y0, x1, y1)
        }
        for ((s, _) in l) due.add(s.key)
    }

    private fun sheet(k: Long): Sheet? {
        sheets[k]?.let { return it }; if (k in shut) return null
        val under = doc.pixels(layer, k)
        if (guard?.shut(k) == true || shaped && under == null || sheets.size > 700) { shut.add(k); return null }
        if (sheets.size > 180) sheets.values.filter { !it.wet && it.key !in due }.take(60).forEach { sheets.remove(it.key) }   // long dry
        val s = Sheet(k, n, under); val ox = keyX(k) * n; val oy = keyY(k) * n; val wide = max(4.5f, brush.size * .19f / cell); val fine = max(3f, wide / 2.7f)
        for (y in -RIM until n + RIM) for (x in -RIM until n + RIM) {
            val i = (y + RIM) * s.m + x + RIM; val gx = ox + x; val gy = oy + y
            val big = noise(gx / wide, gy / wide, 11); val small = noise(gx / fine, gy / fine, 12); val v = .84f * big + .16f * small; s.high[i] = (.02f + .08f * min(.5f, frill)) * small; s.wall[i] = .33f + .62f * frill * (v - .5f); val e = 1 - .6f * noise(gx / wide + 31.7f, gy / wide, 13) - .4f * small; s.ease[i] = (.90f + (.12f + 1.2f * frill) * (e * e * (3 - 2 * e) - .5f)).coerceIn(.35f, 1.3f)   // colors that blend any faster would swing back and forth
        }
        if (under != null) {
            val p = IntArray(TS * TS); Px.read(under, p); val da = FloatArray(n * n); val db = FloatArray(n * n); val dc = FloatArray(n * n); val dd = FloatArray(n * n); val part = 1f / (cell * cell)
            for (y in 0 until TS) for (x in 0 until TS) { val v = p[y * TS + x]; val al = v ushr 24; if (al == 0) continue; val j = y / cell * n + x / cell; fun dense(q: Int) = DENSE[(255 - al + (v ushr q and 255)).coerceIn(0, 255)] * part
                da[j] += dense(0); db[j] += dense(8); dc[j] += dense(16); dd[j] += body(255 - al + min(v and 255, min(v ushr 8 and 255, v ushr 16 and 255))) * al / 255f * part }
            s.da = da; s.db = db; s.dc = dc; s.dd = dd
            // water runs more easily where there is paint
            if (all) for (y in 0 until n) for (x in 0 until n) { val j = y * n + x; if (da[j] + db[j] + dc[j] + dd[j] > .04f) { val i = (y + RIM) * s.m + x + RIM; s.wall[i] *= SLICK; s.old[j] = true } }
        }
        sheets[k] = s; return s
    }

    /** White cannot swallow any light, so it has to cover: 0 for all strong colors, more for pale ones. [low]: the darkest of the three channels. */
    private fun body(low: Int): Float { val v = ((low - 185) / 70f).coerceIn(0f, 1f); return 2.4f * v * v }

    private fun noise(x: Float, y: Float, seed: Int): Float {
        val ix = floor(x).toInt(); val iy = floor(y).toInt(); var fx = x - ix; var fy = y - iy; fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy)
        fun at(i: Int, j: Int) = (Fields.hash(ix + i, iy + j, seed) and 1023) / 1023f
        return (at(0, 0) * (1 - fx) + at(1, 0) * fx) * (1 - fy) + (at(0, 1) * (1 - fx) + at(1, 1) * fx) * fy
    }

    // ---------------------------------------------------------------- the water

    /** Brings the rims up to date. */
    private fun rims(s: Sheet) {
        val n = s.n; val m = s.m
        for (dy in -1..1) for (dx in -1..1) { if (dx == 0 && dy == 0) continue
            val o = sheets[tileKey(keyX(s.key) + dx, keyY(s.key) + dy)]; val x0 = if (dx < 0) 0 else if (dx > 0) n + RIM else RIM; val x1 = if (dx < 0) RIM else if (dx > 0) m else n + RIM; val y0 = if (dy < 0) 0 else if (dy > 0) n + RIM else RIM; val y1 = if (dy < 0) RIM else if (dy > 0) m else n + RIM
            for (y in y0 until y1) for (x in x0 until x1) { val i = y * m + x
                if (o == null) { s.w[i] = 0f; s.a[i] = 0f; s.b[i] = 0f; s.c[i] = 0f; s.d[i] = 0f; s.lift[i] = 0f; s.seen[i] = 0f }
                else { val j = (y - dy * n) * m + x - dx * n; s.w[i] = o.w[j]; s.a[i] = o.a[j]; s.b[i] = o.b[j]; s.c[i] = o.c[j]; s.d[i] = o.d[j]; s.lift[i] = o.lift[j]; s.seen[i] = o.seen[j]; s.wall[i] = o.wall[j]; s.ease[i] = o.ease[j] } }
        }
    }

    private inline fun <T> each(l: List<T>, crossinline f: (T) -> Unit) { if (l.size > 1) java.util.stream.IntStream.range(0, l.size).parallel().forEach { f(l[it]) } else if (l.size == 1) f(l[0]) }

    /** One moment of time. False when everything is dry. */
    private fun step(): Boolean {
        val wet = sheets.values.filter { it.wet }; if (wet.isEmpty()) return false; steps++
        // where it reaches the end of a tile, the next one gets wet too
        for (s in wet) { val x = keyX(s.key); val y = keyY(s.key); val n = s.n
            if (s.l == 0) sheet(tileKey(x - 1, y))?.wets(n - 1, s.t - 1, n, s.u + 1); if (s.r == n) sheet(tileKey(x + 1, y))?.wets(0, s.t - 1, 1, s.u + 1)
            if (s.t == 0) sheet(tileKey(x, y - 1))?.wets(s.l - 1, n - 1, s.r + 1, n); if (s.u == n) sheet(tileKey(x, y + 1))?.wets(s.l - 1, 0, s.r + 1, 1) }
        val some = sheets.values.filter { it.wet }; each(some) { rims(it); bars(it) }; each(some) { spread(it) }
        each(some) { s ->
            val x0 = max(s.l - 1, 0); val x1 = min(s.r + 1, s.n); val y0 = max(s.t - 1, 0); val y1 = min(s.u + 1, s.n); s.changes(x0, y0, x1, y1); s.l = s.n; s.t = s.n; s.r = 0; s.u = 0
            for (y in y0 until y1) { val o = (y + RIM) * s.m + RIM; val k = x1 - x0; System.arraycopy(s.w2, o + x0, s.w, o + x0, k); System.arraycopy(s.a2, o + x0, s.a, o + x0, k); System.arraycopy(s.b2, o + x0, s.b, o + x0, k); System.arraycopy(s.c2, o + x0, s.c, o + x0, k); System.arraycopy(s.d2, o + x0, s.d, o + x0, k)
                var a = -1; var b = -1; for (x in x0 until x1) if (s.w[o + x] > 0f) { if (a < 0) a = x; b = x }; if (a >= 0) s.wets(a, y, b + 1, y + 1) }
        }
        for (s in some) due.add(s.key); return true
    }

    /** A place can hold only so much pigment: 1 as long as there is room, 0 when it is full. */
    private fun room(a: Float, b: Float, c: Float): Float { val k = max(a, max(b, c)); return if (k < 1.7f) 1f else max(0f, 1 - (k - 1.7f) / 1.5f) }

    /**
     * How much water has to stand beside each dry cell before it gets wet. Water holds together: where it would stick out as a
     * thin point this takes a lot, and a notch fills up easily. The calmer the edge is to be, the more so. How much water there
     * is around a cell is taken from 25 of them, and chance has a hand in when it is let in, so that nothing shows of their
     * rows and columns.
     */
    private fun bars(s: Sheet) {
        val m = s.m; val w = s.w; val wall = s.wall; val bar = s.bar; val near = s.near; val tmp = s.w2; val pull = 13f * (1 - frill) * (1 - frill); val open = open; val time = steps * 0x5851F42D + s.key.hashCode() * 31; val loose = .9f * (1 - frill)
        val x0 = max(s.l - 2, -1) + RIM; val x1 = min(s.r + 1, s.n) + RIM; val y0 = max(s.t - 2, -1) + RIM; val y1 = min(s.u + 1, s.n) + RIM; fun full(v: Float) = if (v > .16f) 1f else v * 6.25f
        for (y in y0 - 2..y1 + 2) for (i in y * m + x0..y * m + x1) tmp[i] = .0625f * (full(w[i - 2]) + full(w[i + 2])) + .25f * (full(w[i - 1]) + full(w[i + 1])) + .375f * full(w[i])
        for (y in y0..y1) for (i in y * m + x0..y * m + x1) {
            val g = .0625f * (tmp[i - 2 * m] + tmp[i + 2 * m]) + .25f * (tmp[i - m] + tmp[i + m]) + .375f * tmp[i]; if (g <= 0f) continue; val sides = (if (w[i - 1] > 0f) 1 else 0) + (if (w[i + 1] > 0f) 1 else 0) + (if (w[i - m] > 0f) 1 else 0) + (if (w[i + m] > 0f) 1 else 0)
            near[i] = exp(pull * (g - (if (sides > 1) .363f else .312f)));   // so much is around a cell at a straight edge, slanting or not
            if (w[i] > 0f) continue
            var h = (i * 0x3C6EF372) xor time; h = (h xor (h ushr 15)) * 0x2C1B3C6D; h = h xor (h ushr 13); bar[i] = wall[i] * open * (if (s.a[i] + s.b[i] + s.c[i] + s.d[i] > .04f) SLICK else 1f) * (1 + loose * ((h and 255) / 255f - .35f)) / near[i]
        }
    }

    private fun spread(s: Sheet) {
        val m = s.m; val n = s.n; val w = s.w; val a = s.a; val b = s.b; val c = s.c; val d4 = s.d; val high = s.high; val bar = s.bar; val near = s.near; val ease = s.ease; val tough = min(1f, frill * 2f); val off = intArrayOf(-1, 1, -m, m); val da = s.da; val db = s.db; val dc = s.dc; val lifts = all && da != null; val rate = rate; val evap = evap; val damp = damp; val time = steps * 0x9E3779B1.toInt() + s.key.hashCode()
        for (y in max(s.t - 1, 0) until min(s.u + 1, n)) for (x in max(s.l - 1, 0) until min(s.r + 1, n)) {
            val i = (y + RIM) * m + x + RIM; val w0 = w[i]; val a0 = a[i]; val b0 = b[i]; val c0 = c[i]; val d0 = d4[i]; val on = w0 > 0f
            if (!on && w[i - 1] <= 0f && w[i + 1] <= 0f && w[i - m] <= 0f && w[i + m] <= 0f) { s.w2[i] = 0f; s.a2[i] = a0; s.b2[i] = b0; s.c2[i] = c0; s.d2[i] = d0; continue }
            var dw = 0f; var ea = 0f; var eb = 0f; var ec = 0f; var ed = 0f; var bare = 0; var next = 0f; var from = i; val p0 = w0 + high[i]; val here = bar[i]; val hold = room(a0, b0, c0)
            for (q in off) {
                val j = i + q; val wj = w[j]; val d = p0 - wj - high[j]; val there = wj > 0f; if (wj > next) { next = wj; from = j }
                if (d > 0f) { if (on && (there || w0 > bar[j])) { val f = min(rate * d * (ease[i] + ease[j]) * .5f, w0 * .2f); dw -= f; val k = f / w0 * CARRY * room(a[j], b[j], c[j]); ea -= k * a0; eb -= k * b0; ec -= k * c0; ed -= k * d0 } }
                else if (there && (on || wj > here)) { val f = min(-rate * d * (ease[i] + ease[j]) * .5f, wj * .2f); dw += f; val k = f / wj * CARRY * hold; ea += k * a[j]; eb += k * b[j]; ec += k * c[j]; ed += k * d4[j] }
                if (on && there) { val g = BLEND * (.4f + ease[i] * ease[j]) * min(1f, min(w0, wj) * 5f); ea += g * (a[j] - a0); eb += g * (b[j] - b0); ec += g * (c[j] - c0); ed += g * (d4[j] - d0) } else if (!there) bare++
            }
            var v = w0 + dw
            // paint is never bone-dry: water that comes close wakes it up, more or less soon, and the farther away the less
            if (!on && next > .05f) { if (s.old[y * n + x]) { var h = (i * 0x3C6EF372) xor time; h = (h xor (h ushr 15)) * 0x2C1B3C6D; h = h xor (h ushr 13); if ((h and 255) < ((46 * (.9f + (ease[i] - .9f) * tough) * (.9f + (ease[i] - .9f) * tough) - 6) * near[i] * near[i]).toInt()) { v = max(v, next * damp); ea += (a[from] - a0) * SEEP; eb += (b[from] - b0) * SEEP; ec += (c[from] - c0) * SEEP; ed += (d4[from] - d0) * SEEP } } }
            if (v > 0f) v -= evap * (.12f + min(1f, v * 1.3f)) * (1f + .4f * bare)
            if (lifts && v > .04f) { val o = y * n + x; val k = da!![o] + db!![o] + dc!![o] + s.dd!![o]; if (k > .01f) { val up = LIFT * min(1f, v * 1.5f) * min(1f, k * 3f) * (most - s.lift[i]); if (up > 0f) { s.lift[i] += up; ea += up * da[o]; eb += up * db[o]; ec += up * dc[o]; ed += up * s.dd!![o] } } }
            if (v > .02f && s.seen[i] < 1f) s.seen[i] = max(s.seen[i], min(1f, (v - .02f) * 3.5f))
            s.w2[i] = if (v < DRY) 0f else v; s.a2[i] = max(0f, a0 + ea); s.b2[i] = max(0f, b0 + eb); s.c2[i] = max(0f, c0 + ec); s.d2[i] = max(0f, d0 + ed)
        }
    }

    // ---------------------------------------------------------------- the picture

    fun flush(): Boolean {
        if (down) { pen.flush(); soak() }
        val now = System.nanoTime(); if (clock == 0L) clock = now
        // about 120 moments a second, fewer where that is too much work
        val want = ((now - clock) / 8_000_000L).toInt().coerceIn(1, 5); clock = now; val until = now + 5_000_000L; var k = 0; while (k < want && step()) { k++; if (System.nanoTime() > until) break }
        return show(false)
    }

    private fun show(whole: Boolean): Boolean {
        if (due.isEmpty()) return false
        val until = System.nanoTime() + 6_000_000L; val batch = max(4, Runtime.getRuntime().availableProcessors() * 2)
        do {
            val keys = due.take(batch); due.removeAll(keys.toSet()); val todo = keys.mapNotNull { k -> val s = sheets[k] ?: return@mapNotNull null; (tile(k) ?: return@mapNotNull null) to s }
            each(todo) { (t, s) -> rims(s); paint(t, s) }; for ((_, s) in todo) layer.touch(s.key)
        } while (due.isNotEmpty() && (whole || System.nanoTime() < until))
        return true
    }

    private fun tile(k: Long): Kept? {
        kept[k]?.let { return it }; if (guard?.shut(k) == true) return null
        val t = Kept(doc.pixels(layer, k)); val a = desk.get()!!.base; if (t.before != null) Px.read(t.before, a) else java.util.Arrays.fill(a, 0); Px.write(t.bmp, a); kept[k] = t; layer.setBitmap(k, t.bmp); return t
    }

    /**
     * The cells are larger than pixels. Between them everything is rounded off, the places it is taken from tremble a little,
     * and the outline is cut sharply again, so that nothing shows of the cells.
     */
    private fun paint(t: Kept, s: Sheet) {
        val q = desk.get()!!; val base = q.base; val out = q.out; s.dry.let { if (it != null) Px.read(it, base) else java.util.Arrays.fill(base, 0) }; Px.read(t.bmp, out)
        val l = s.cl * cell; val r = s.cr * cell; for (y in s.ct * cell until s.cu * cell) System.arraycopy(base, y * TS + l, out, y * TS + l, r - l)
        val m = s.m; val f = 1f / cell; val grain = Grain.paper; val sway = Grain.wax; val ox = keyX(s.key) * TS; val oy = keyY(s.key) * TS; val seen = s.seen; val rim = s.rim; val soft = s.w2; val sa = s.a2; val sb = s.b2; val sc = s.c2; val sd = s.d2; val sl = s.near; val fine = 2f / cell; val far = min(1f, if (cell == 1) 1.2f * (grit + frill) else .5f * grit + .75f * frill)
        val deep = grit * (.8f + .7f * grit); val whole = gritSize == 1f; val small = 1f / gritSize
        // everything is rounded off some more, and the outline twice, unless the edge is to be ragged
        val calm = calm; round(s, s.seen, q.p, q.q, calm, 4); round(s, q.p, s.rim, q.q, calm, 2); round(s, s.seen, s.w2, calm); round(s, s.a, s.a2, calm); round(s, s.b, s.b2, calm); round(s, s.c, s.c2, calm); round(s, s.d, s.d2, calm); round(s, s.lift, s.near, calm)
        val low0 = .30f + .12f * calm; val steep = if (cell == 1) 2.4f else 3.2f + 9f * calm * min(1f, cell / 4f)
        for (by in s.ct until s.cu) for (bx in s.cl until s.cr) {
            // one cell after the other, those far from any water are left out
            var any = false; for (y in by + RIM - 2..by + RIM + 2) { val o = y * m + bx + RIM; if (seen[o - 2] > 0f || seen[o - 1] > 0f || seen[o] > 0f || seen[o + 1] > 0f || seen[o + 2] > 0f) { any = true; break } }; if (!any) continue
            for (y in by * cell until (by + 1) * cell) { val gy = (oy + y and 511) shl 9; val ty = ((oy + y) * fine).toInt(); val t0 = (ty and 511) shl 9; val t1 = (ty + 179 and 511) shl 9
                for (x in bx * cell until (bx + 1) * cell) {
                    val tx = ((ox + x) * fine).toInt(); val u = (x + .5f) * f + RIM - .5f + (sway[t0 + (tx and 511)] - .5f) * far; val v = (y + .5f) * f + RIM - .5f + (sway[t1 + (tx + 67 and 511)] - .5f) * far
                    val ix = (u + .5f).toInt().coerceIn(1, m - 2); val iy = (v + .5f).toInt().coerceIn(1, m - 2); val fx = u - ix; val fy = v - iy
                    val x0 = .5f * (.5f - fx) * (.5f - fx); val x2 = .5f * (.5f + fx) * (.5f + fx); val x1 = 1 - x0 - x2; val y0 = .5f * (.5f - fy) * (.5f - fy); val y2 = .5f * (.5f + fy) * (.5f + fy); val y1 = 1 - y0 - y2
                    val i1 = iy * m + ix; val i0 = i1 - m; val i2 = i1 + m
                    fun at(p: FloatArray) = (p[i0 - 1] * x0 + p[i0] * x1 + p[i0 + 1] * x2) * y0 + (p[i1 - 1] * x0 + p[i1] * x1 + p[i1 + 1] * x2) * y1 + (p[i2 - 1] * x0 + p[i2] * x1 + p[i2 + 1] * x2) * y2
                    val o = at(rim); if (o <= low0) continue; var cut = min(1f, (o - low0) * steep); cut = cut * cut * (3 - 2 * cut); val e = max(at(soft), .08f); val k = cut / e * (if (deep == 0f) 1f else max(.04f, 1f + deep * ((if (whole) grain[gy + (ox + x and 511)] else grain((ox + x) * small, (oy + y) * small)) - .5f))) * 512f
                    val ta = CLEAR[min(LAST, (at(sa) * k).toInt())]; val tb = CLEAR[min(LAST, (at(sb) * k).toInt())]; val tc = CLEAR[min(LAST, (at(sc) * k).toInt())]; val least = min(ta, min(tb, tc)); val thin = CLEAR[min(LAST, (at(sd) * k).toInt())]; val low = least * thin; val row = y * TS + x; val p = base[row]
                    // what of the older paint has not been dissolved lies below: it is thinner now, and the light goes through both
                    val al = p ushr 24; val stay = 1 - min(1f, at(sl) * cut / e); var rest = 0f; var ra = 1f; var rb = 1f; var rc = 1f
                    if (al > 0) { val o0 = 255 - al; ra = CLEAR[(DEEP[min(255, o0 + (p and 255))] * stay).toInt()]; rb = CLEAR[(DEEP[min(255, o0 + (p ushr 8 and 255))] * stay).toInt()]; rc = CLEAR[(DEEP[min(255, o0 + (p ushr 16 and 255))] * stay).toInt()]; rest = max(1 - min(ra, min(rb, rc)), al / 255f * stay) }
                    val na = (255f * (1 - (1 - rest) * low) + .5f).toInt()
                    fun ch(c: Float, t: Float): Int { val under = t - 1 + rest; return min(na, max(0f, 255f * (c - low + under * low - thin * (c - least) * (rest - under)) + .5f).toInt()) }
                    out[row] = na shl 24 or (ch(tc, rc) shl 16) or (ch(tb, rb) shl 8) or ch(ta, ra)
                } }
        }
        if (guard != null) { if (t.before != null) Px.read(t.before, base) else java.util.Arrays.fill(base, 0); guard!!.limit(s.key, base, out, l, s.ct * cell, r, s.cu * cell) }
        Px.write(t.bmp, out); s.cl = s.n; s.ct = s.n; s.cr = 0; s.cu = 0
    }

    /** The height of the paper between four of its points. */
    private fun grain(x: Float, y: Float): Float {
        val ix = floor(x).toInt(); val iy = floor(y).toInt(); val fx = x - ix; val fy = y - iy; val p = Grain.paper; val r0 = (iy and 511) shl 9; val r1 = (iy + 1 and 511) shl 9; val c0 = ix and 511; val c1 = ix + 1 and 511
        return (p[r0 + c0] * (1 - fx) + p[r0 + c1] * fx) * (1 - fy) + (p[r1 + c0] * (1 - fx) + p[r1 + c1] * fx) * fy
    }

    private fun round(s: Sheet, from: FloatArray, to: FloatArray, much: Float) {
        val m = s.m; val mid = 1 - .75f * much; val side = .125f * much; val far = .0625f * much
        for (y in s.ct + RIM - 2 until s.cu + RIM + 2) for (i in y * m + s.cl + RIM - 2 until y * m + s.cr + RIM + 2) to[i] = mid * from[i] + side * (from[i - 1] + from[i + 1] + from[i - m] + from[i + m]) + far * (from[i - m - 1] + from[i - m + 1] + from[i + m - 1] + from[i + m + 1])
    }

    /** The same over 25 cells, up to [wide] cells around what has changed. */
    private fun round(s: Sheet, from: FloatArray, to: FloatArray, t: FloatArray, much: Float, wide: Int) {
        val m = s.m; val mid = 1 - .625f * much; val side = .25f * much; val far = .0625f * much; val x0 = s.cl + RIM - wide; val x1 = s.cr + RIM + wide
        for (y in s.ct + RIM - wide - 2 until s.cu + RIM + wide + 2) for (i in y * m + x0 until y * m + x1) t[i] = mid * from[i] + side * (from[i - 1] + from[i + 1]) + far * (from[i - 2] + from[i + 2])
        for (y in s.ct + RIM - wide until s.cu + RIM + wide) for (i in y * m + x0 until y * m + x1) to[i] = mid * t[i] + side * (t[i - m] + t[i + m]) + far * (t[i - 2 * m] + t[i + 2 * m])
    }

    /** The pen has left the paper. */
    fun lift() { if (!down) return; down = false; pen.end(); soak() }

    /** Ends the stroke. With [dries], everything that would still flow does so at once. */
    fun end(dries: Boolean): Edit? {
        lift(); if (dries) { var k = 0; while (k++ < 900 && step()) {} }
        show(true)
        val old = HashMap<Long, Bitmap?>(); val l = kept.entries.toList(); val same = BooleanArray(l.size)
        java.util.stream.IntStream.range(0, l.size).parallel().forEach { i -> val q = desk.get()!!; val t = l[i].value; if (t.before != null) Px.read(t.before, q.base) else java.util.Arrays.fill(q.base, 0); Px.read(t.bmp, q.out); same[i] = q.out.contentEquals(q.base) }
        for ((i, e) in l.withIndex()) if (same[i]) layer.setBitmap(e.key, e.value.before) else old[e.key] = e.value.before
        kept.clear(); serial = -1; return if (old.isEmpty()) null else TileEdit(layer, old)
    }

    /** Call after the edit of [end] has been recorded, so that the next stroke may run into this one. */
    fun settled() { serial = doc.history.serial }

    fun cancel() { if (down) { down = false; pen.cancel() }; for ((k, t) in kept) layer.setBitmap(k, t.before); kept.clear(); due.clear(); sheets.clear(); serial = -1 }

    private companion object {
        /** What part of the pigment goes with the water, how soon colors blend, how soon older paint dissolves, and when paper counts as dry. */
        const val RIM = 6; /** Paint lets water in this much more easily than paper. */ const val SLICK = .45f; const val CARRY = .85f; const val BLEND = .09f; /** How much of its color the water brings along when it wakes up other paint. */ const val SEEP = .6f; const val LIFT = .02f; const val DRY = .012f; const val LAST = 4095
        val CLEAR = FloatArray(LAST + 1) { exp(-it / 512f) }
        val DENSE = FloatArray(256) { -ln(max(.02f, it / 255f)) }
        val DEEP = FloatArray(256) { min(LAST - 1f, -ln(max(.002f, it / 255f)) * 512f) }
        val desk = object : ThreadLocal<Desk>() { override fun initialValue() = Desk() }
    }
}
