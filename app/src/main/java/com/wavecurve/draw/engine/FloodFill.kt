package com.wavecurve.draw.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Flood fill that does not leak through small gaps.
 *
 * Think of rolling a ball inside the shape: it cannot escape through an opening narrower than itself.
 *  1. measure for every pixel how far away the nearest line is (distance transform)
 *  2. flood only through places where the ball fits
 *  3. grow the result back to the lines and into corners too narrow for the ball
 *  4. blend under the soft edge of the lines, so no pale fringe remains
 */
object FloodFill {
    class Result(val edit: Edit?, val leaked: Boolean, val usedGap: Float, val shade: Shade? = null)

    /** Where color could spread to: 1 in [state] is filled. */
    private class Reach(val seen: List<Layer>, val state: ByteArray, val dist: ShortArray, val area: Rect, val k: Int, val w: Int, val h: Int, val clip: Rect, val seedX: Int, val seedY: Int, val leaked: Boolean, val used: Float)

    /**
     * A filled shape that remembers how firmly each pixel took the color, so that a gradient can be moved about in it
     * without finding the shape again.
     */
    class Shade(private val doc: Document, val layer: Layer, val old: HashMap<Long, Bitmap?>, private val weight: HashMap<Long, ByteArray>, private val seeds: HashMap<Long, IntArray>, /** The shape's extent on the canvas. */ val box: RectF) {
        private val keeps = layer.keepsShape
        val keys: Set<Long> get() = weight.keys

        /** One tile with [look] in it. Can run on several threads at once. */
        fun tile(k: Long, look: Backdrop, opacity: Float): Bitmap {
            val b = Px.bitmap(TS, TS).apply { setHasMipMap(true) }; val g = IntArray(TS * TS); val p = IntArray(TS * TS); val seed = seeds[k]; val f = weight[k]!!
            look.paint(Canvas(b), 1f, -keyX(k) * TS.toFloat(), -keyY(k) * TS.toFloat(), 0f, 0f, TS.toFloat(), TS.toFloat()); Px.read(b, g)
            old[k]?.let { Px.read(it, p) }
            for (i in p.indices) {
                val c = f[i].toInt() and 255; if (c == 0) continue
                val v = add(p[i], g[i], seed?.get(i) ?: 0, c / 255f * opacity, (g[i] ushr 24) / 255f); p[i] = if (keeps) Guard.shaped(p[i], v) else v
            }
            Px.write(b, p); return b
        }
    }

    private const val MAX_CELLS = 14_000_000L

    /**
     * @param gap widest opening, in canvas pixels, that still counts as closed
     * @param tolerance 0..1, how different a color must be to act as a border
     * @param throughShading gradual changes of color are not a border, only visible edges are
     * @param grow how far the color reaches under the border, in canvas pixels
     */
    fun run(doc: Document, layer: Layer, sx: Float, sy: Float, view: Rect, gap: Float, tolerance: Float,
            grow: Float, allLayers: Boolean, argb: Int, opacity: Float, throughShading: Boolean = true, look: ((RectF) -> Backdrop)? = null): Result {
        val r = reach(doc, layer, sx, sy, view, gap, tolerance, grow, allLayers, throughShading) ?: return Result(null, false, gap)
        val shade = if (look != null) arrayOfNulls<Shade>(1) else null
        val e = paint(doc, layer, r, tolerance, argb, opacity, shade)
        val s = shade?.get(0) ?: return Result(e, r.leaked, r.used)
        // the gradient goes in at once, so that nothing flashes up in between
        val g = look!!(s.box); val fresh = HashMap<Long, Bitmap>(); val keys = s.keys.toList(); val made = arrayOfNulls<Bitmap>(keys.size)
        java.util.stream.IntStream.range(0, keys.size).parallel().forEach { made[it] = s.tile(keys[it], g, opacity) }
        for ((n, k) in keys.withIndex()) fresh[k] = made[n]!!
        return Result(PendingFill(layer, s.old, fresh), r.leaked, r.used, s)
    }

    /** The shape around a point as something to work in. The second value tells whether it is open. */
    fun area(doc: Document, layer: Layer, sx: Float, sy: Float, view: Rect, gap: Float, tolerance: Float, grow: Float, allLayers: Boolean, throughShading: Boolean): Pair<Selection?, Boolean> {
        val r = reach(doc, layer, sx, sy, view, gap, tolerance, grow, allLayers, throughShading) ?: return null to false
        val box = r.box() ?: return null to false; val out = HashMap<Long, ByteArray>(); val cover = FloatArray(TS * TS)
        for (ty in (box.top shr TS_SHIFT)..((box.bottom - 1) shr TS_SHIFT)) for (tx in (box.left shr TS_SHIFT)..((box.right - 1) shr TS_SHIFT))
            if (r.cover(tx, ty, box, cover)) out[tileKey(tx, ty)] = ByteArray(TS * TS) { (cover[it] * 255f + .5f).toInt().coerceIn(0, 255).toByte() }
        return Selection.of(out) to r.leaked
    }

    private fun reach(doc: Document, layer: Layer, sx: Float, sy: Float, view: Rect, gap: Float, tolerance: Float, grow: Float, allLayers: Boolean, throughShading: Boolean): Reach? {
        val seedX = Math.floor(sx.toDouble()).toInt(); val seedY = Math.floor(sy.toDouble()).toInt()
        val area = workArea(doc, view)
        if (!area.contains(seedX, seedY)) return null
        var k = 1
        while (area.width().toLong() * area.height() / (k.toLong() * k) > MAX_CELLS) k++
        val w = (area.width() + k - 1) / k; val h = (area.height() + k - 1) / k

        val seen = if (allLayers) doc.shown else listOf(layer)
        val dist = measure(doc, seen, area, k, w, h, seedX, seedY, tolerance, throughShading)
        val start = ((seedY - area.top) / k) * w + (seedX - area.left) / k
        if (dist[start].toInt() == 0) return null

        // Try the chosen gap first; if the shape is open wider than that, look for the next size that holds.
        val state = ByteArray(w * h)
        var used = gap; var leaked = true
        for (f in floatArrayOf(1f, 2f, 3.5f)) {
            val g = if (gap <= 0f) 0f else gap * f
            java.util.Arrays.fill(state, 0)
            if (!flood(dist, state, w, h, start, g / k)) { leaked = false; used = g; break }
            if (g == 0f) break
        }
        if (leaked) { java.util.Arrays.fill(state, 0); flood(dist, state, w, h, start, gap / k); used = gap }
        growUnder(state, w, h, max(1, Math.round(grow / k)))
        val clip = if (leaked) view else area
        return Reach(seen, state, dist, area, k, w, h, clip, seedX, seedY, leaked, used)
    }

    private fun Reach.box(): Rect? {
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) if (state[y * w + x] == 1.toByte()) {
            if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
        }
        if (x1 < 0) return null
        val box = Rect(area.left + x0 * k, area.top + y0 * k, area.left + (x1 + 1) * k, area.top + (y1 + 1) * k)
        return if (box.intersect(clip)) box else null
    }

    /** How firmly each pixel of a tile is covered; false when none is. */
    private fun Reach.cover(tx: Int, ty: Int, box: Rect, cover: FloatArray): Boolean {
        val ox = tx * TS; val oy = ty * TS; var any = false
        for (y in 0 until TS) for (x in 0 until TS) {
            val wx = ox + x; val wy = oy + y
            val c = if (wx < box.left || wy < box.top || wx >= box.right || wy >= box.bottom) 0f
            else if (k == 1) nine(state, w, h, wx - area.left, wy - area.top)
            else bilinear(state, w, h, (wx - area.left + 0.5f) / k - 0.5f, (wy - area.top + 0.5f) / k - 0.5f)
            cover[y * TS + x] = c
            if (c > 0f) any = true
        }
        return any
    }

    private fun workArea(doc: Document, view: Rect): Rect {
        val content = doc.tileBounds() ?: return Rect(view)
        content.inset(-8, -8)
        val room = max(MAX_CELLS, view.width().toLong() * view.height())
        for (reach in intArrayOf(4096, 2048, 1024, 512, 256)) {
            val r = Rect(view).apply { inset(-reach, -reach) }
            if (!r.intersect(content)) return Rect(view)
            r.union(view)
            if (r.width().toLong() * r.height() <= room) return r
        }
        return Rect(view)
    }

    /** Draws [layers] over the paper into [target], whose top left is canvas point (ox, oy), at scale 1/k. */
    private fun compose(doc: Document, layers: List<Layer>, target: Bitmap, ox: Int, oy: Int, k: Int, paper: Boolean) {
        val c = Canvas(target)
        target.eraseColor(if (paper && !doc.bare) doc.paper else 0)
        c.scale(1f / k, 1f / k); c.translate(-ox.toFloat(), -oy.toFloat())
        val p = Paint().apply { isFilterBitmap = k > 1; isAntiAlias = false }
        val x1 = ox + target.width * k; val y1 = oy + target.height * k
        Render.stack(c, layers) { l, a, m ->
            p.alpha = a; p.blendMode = m
            for (ty in (oy shr TS_SHIFT)..((y1 - 1) shr TS_SHIFT)) for (tx in (ox shr TS_SHIFT)..((x1 - 1) shr TS_SHIFT)) {
                val b = doc.pixels(l, tileKey(tx, ty)) ?: continue
                c.drawBitmap(b, (tx * TS).toFloat(), (ty * TS).toFloat(), p)
            }
        }
    }

    /** Distance to the nearest border pixel in thirds of a cell (3-4 chamfer); 0 marks the border itself. */
    private fun measure(doc: Document, layers: List<Layer>, area: Rect, k: Int, w: Int, h: Int, seedX: Int, seedY: Int, tol: Float, shading: Boolean): ShortArray {
        val one = Px.bitmap(1, 1)
        val px = IntArray(1)
        compose(doc, layers, one, seedX, seedY, 1, true); Px.read(one, px)
        val seed = px[0]; val limit = Math.round(tol * 255)
        val far = 6000
        val d = ShortArray(w * h)
        val stripH = min(256, h)
        // two spare rows above and below, so that contrast can be measured across strips
        val strip = Px.bitmap(w, stripH + 4); val row = IntArray(w * (stripH + 4))
        val step = max(3, limit * 2 / 5)
        fun edge(i: Int, x: Int): Boolean {
            val p = row[i]
            return Px.diff(p, row[i - 2 * w]) > step || Px.diff(p, row[i + 2 * w]) > step ||
                (x >= 2 && Px.diff(p, row[i - 2]) > step) || (x < w - 2 && Px.diff(p, row[i + 2]) > step)
        }
        var y0 = 0
        while (y0 < h) {
            compose(doc, layers, strip, area.left, area.top + (y0 - 2) * k, k, true)
            Px.read(strip, row)
            val n = min(stripH, h - y0) * w
            for (i in 0 until n) {
                val j = i + 2 * w
                d[y0 * w + i] = if (row[j] != seed && Px.diff(row[j], seed) > limit && (!shading || edge(j, i % w))) 0 else far.toShort()
            }
            y0 += stripH
        }
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x; var v = d[i].toInt(); if (v == 0) continue
            if (x > 0) v = min(v, d[i - 1] + 3)
            if (y > 0) {
                v = min(v, d[i - w] + 3)
                if (x > 0) v = min(v, d[i - w - 1] + 4)
                if (x < w - 1) v = min(v, d[i - w + 1] + 4)
            }
            d[i] = v.toShort()
        }
        for (y in h - 1 downTo 0) for (x in w - 1 downTo 0) {
            val i = y * w + x; var v = d[i].toInt(); if (v == 0) continue
            if (x < w - 1) v = min(v, d[i + 1] + 3)
            if (y < h - 1) {
                v = min(v, d[i + w] + 3)
                if (x < w - 1) v = min(v, d[i + w + 1] + 4)
                if (x > 0) v = min(v, d[i + w - 1] + 4)
            }
            d[i] = v.toShort()
        }
        return d
    }

    private class Stack(var a: IntArray = IntArray(1 shl 15)) {
        var n = 0
        fun push(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
    }

    /** Fills [state] with 1 from [start]. Returns true when the color ran out of the work area. */
    private fun flood(d: ShortArray, state: ByteArray, w: Int, h: Int, start: Int, gap: Float): Boolean {
        // climb to the roomiest spot nearby, so that tapping close to a line works too
        var s = start
        val want = (1.5f * gap).toInt()
        var guard = 0
        while (d[s] <= want && guard++ < 4000) {
            var best = s
            val x = s % w; val y = s / w
            for (j in -1..1) for (i in -1..1) {
                val nx = x + i; val ny = y + j
                if (nx in 0 until w && ny in 0 until h && d[ny * w + nx] > d[best]) best = ny * w + nx
            }
            if (best == s) break
            s = best
        }
        val t = min(want, max(0, d[s] - 1))   // a small shape gets a smaller ball
        val st = Stack(); st.push(s)
        var leak = false
        while (st.n > 0) {
            val i = st.a[--st.n]
            if (state[i] != 0.toByte() || d[i] <= t) continue
            val y = i / w; val rs = y * w; val re = rs + w
            var l = i; while (l > rs && state[l - 1] == 0.toByte() && d[l - 1] > t) l--
            var r = i; while (r < re - 1 && state[r + 1] == 0.toByte() && d[r + 1] > t) r++
            if (l == rs || r == re - 1 || y == 0 || y == h - 1) leak = true
            var up = false; var dn = false
            for (q in l..r) {
                state[q] = 1
                if (y > 0) { val u = q - w; val ok = state[u] == 0.toByte() && d[u] > t; if (ok && !up) st.push(u); up = ok }
                if (y < h - 1) { val v = q + w; val ok = state[v] == 0.toByte() && d[v] > t; if (ok && !dn) st.push(v); dn = ok }
            }
        }
        // Roll back out to the lines. Every other place the ball fits grows at the same pace, so an opening
        // is closed along its narrowest point instead of the color bulging out of it. Corners that are too
        // tight for the ball are simply reached from the only side that leads there.
        var fill = Stack(); var other = Stack()
        for (i in 0 until w * h) if (state[i] == 0.toByte() && d[i] > t) state[i] = 6
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (state[i] == 0.toByte()) continue
            if ((x > 0 && state[i - 1] == 0.toByte()) || (x < w - 1 && state[i + 1] == 0.toByte()) ||
                (y > 0 && state[i - w] == 0.toByte()) || (y < h - 1 && state[i + w] == 0.toByte())) (if (state[i] == 1.toByte()) fill else other).push(i)
        }
        var q = 0
        while (fill.n > 0) {
            fill = ring(d, state, w, h, fill, q % 2 == 1, 1, false)
            other = ring(d, state, w, h, other, q % 2 == 1, 6, false)
            q++
        }
        // whatever is still untouched and not a line counts as open area
        for (i in 0 until w * h) if (state[i] == 0.toByte() && d[i].toInt() != 0) state[i] = 6
        // iron out the small teeth where the two sides met in an opening
        val flips = Stack()
        for (y in 2 until h - 2) for (x in 2 until w - 2) {
            val i = y * w + x; val me = state[i].toInt()
            if (me == 0) continue
            val not = (7 - me).toByte()
            if (state[i - 1] != not && state[i + 1] != not && state[i - w] != not && state[i + w] != not) continue
            var mine = 0; var theirs = 0
            for (j in -2..2) for (k in -2..2) { val v = state[i + j * w + k].toInt(); if (v == me) mine++ else if (v != 0) theirs++ }
            if (theirs > mine) flips.push(i)
        }
        for (k in 0 until flips.n) state[flips.a[k]] = (7 - state[flips.a[k]]).toByte()
        return leak
    }

    private fun ring(d: ShortArray?, state: ByteArray, w: Int, h: Int, edge: Stack, diagonal: Boolean, mark: Int, any: Boolean): Stack {
        val next = Stack(IntArray(max(1024, edge.n + edge.n / 4)))
        for (e in 0 until edge.n) {
            val i = edge.a[e]; val x = i % w; val y = i / w
            for (j in -1..1) for (q in -1..1) {
                if (q == 0 && j == 0 || (!diagonal && q != 0 && j != 0)) continue
                val nx = x + q; val ny = y + j
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                val m = ny * w + nx
                if (state[m] != 0.toByte() || (!any && d!![m].toInt() == 0)) continue
                state[m] = mark.toByte(); next.push(m)
            }
        }
        return next
    }

    /**
     * Extends the color under the border. The open area on the far side grows towards it at the same pace,
     * so the two meet in the middle of a line and color never peeks out on the other side.
     */
    private fun growUnder(state: ByteArray, w: Int, h: Int, steps: Int) {
        var fill = Stack(); var open = Stack()
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val s = state[i].toInt()
            if (s != 1 && s != 6) continue
            if ((x > 0 && state[i - 1] == 0.toByte()) || (x < w - 1 && state[i + 1] == 0.toByte()) ||
                (y > 0 && state[i - w] == 0.toByte()) || (y < h - 1 && state[i + w] == 0.toByte())) (if (s == 1) fill else open).push(i)
        }
        for (q in 0 until steps) {
            fill = ring(null, state, w, h, fill, q % 2 == 1, 1, true)
            open = ring(null, state, w, h, open, q % 2 == 1, 6, true)
            if (fill.n == 0) break
        }
        for (i in state.indices) if (state[i] != 1.toByte()) state[i] = 0
    }

    private fun paint(doc: Document, layer: Layer, r: Reach, tol: Float, argb: Int, opacity: Float, shade: Array<Shade?>?): Edit? {
        val seen = r.seen; val state = r.state; val dist = r.dist; val area = r.area; val k = r.k; val w = r.w; val h = r.h; val seedX = r.seedX; val seedY = r.seedY
        val box = r.box() ?: return null; val chosen = doc.selection; val keeps = layer.keepsShape
        val weight = HashMap<Long, ByteArray>(); val seeds = HashMap<Long, IntArray>()

        val below = seen.takeWhile { it !== layer }.let { if (layer in seen) it else emptyList() }
        val fillA = Math.round(opacity * 255); val fill = Px.premul(argb or (0xFF shl 24), fillA)
        val pad = 3; val ps = TS + 2 * pad
        val padBmp = Px.bitmap(ps, ps)
        val under = IntArray(ps * ps); val own = IntArray(ps * ps)
        val one = Px.bitmap(1, 1); val px = IntArray(1)
        // the layer's raw pixels, without its opacity
        fun ownPixels(target: Bitmap, ox: Int, oy: Int) {
            target.eraseColor(0)
            val c = Canvas(target)
            for (ty in (oy shr TS_SHIFT)..((oy + target.height - 1) shr TS_SHIFT)) for (tx in (ox shr TS_SHIFT)..((ox + target.width - 1) shr TS_SHIFT)) {
                val b = doc.pixels(layer, tileKey(tx, ty)) ?: continue
                c.drawBitmap(b, (tx * TS - ox).toFloat(), (ty * TS - oy).toFloat(), null)
            }
        }
        ownPixels(one, seedX, seedY); Px.read(one, px); val seedOwn = px[0]; val seedA = seedOwn ushr 24
        val limit = max(2, Math.round(tol * 255) / 3)
        val old = HashMap<Long, Bitmap?>(); val fresh = HashMap<Long, Bitmap>()
        val out = IntArray(TS * TS); val cover = FloatArray(TS * TS)

        for (ty in (box.top shr TS_SHIFT)..((box.bottom - 1) shr TS_SHIFT)) for (tx in (box.left shr TS_SHIFT)..((box.right - 1) shr TS_SHIFT)) {
            val ox = tx * TS; val oy = ty * TS
            if (chosen?.outside(tileKey(tx, ty)) == true) continue
            var any = r.cover(tx, ty, box, cover)
            if (any && chosen != null) { val m = chosen.cover(tileKey(tx, ty)); any = false; for (i in cover.indices) if (cover[i] > 0f) { cover[i] *= m[i] / 255f; if (cover[i] > 0f) any = true } }
            if (!any) continue
            val key = tileKey(tx, ty)
            ownPixels(padBmp, ox - pad, oy - pad); Px.read(padBmp, own)
            val useUnder = below.isNotEmpty()
            if (useUnder) { compose(doc, below, padBmp, ox - pad, oy - pad, 1, true); Px.read(padBmp, under) }
            var changed = false; val fw = if (shade != null) ByteArray(TS * TS) else null; val fs = if (shade != null && seedA != 0) IntArray(TS * TS) else null
            /** Puts the color down; a gradient only notes where and how firmly. */
            fun lay(i: Int, p: Int, seed: Int, f: Float): Int {
                if (fw != null) { val q = (f * 255f + .5f).toInt().coerceIn(0, 255); fw[i] = q.toByte(); fs?.set(i, seed); if (q > 0) changed = true; return p }
                val v = add(p, fill, seed, f, fillA / 255f); return if (keeps) Guard.shaped(p, v) else v
            }
            for (y in 0 until TS) for (x in 0 until TS) {
                val i = y * TS + x; val pi = (y + pad) * ps + x + pad
                val p = own[pi]
                val c = cover[i]
                if (c <= 0f) { out[i] = p; continue }
                val cx = ((ox + x - area.left) / k).coerceIn(0, w - 1); val cy = ((oy + y - area.top) / k).coerceIn(0, h - 1)
                val pa = p ushr 24
                val v: Int
                if (dist[cy * w + cx] * k > 9) {
                    // well away from any line: paint behind what is on a transparent area, otherwise over it
                    v = if (seedA == 0) lay(i, p, 0, c * (1f - pa / 255f)) else lay(i, p, p, c)
                } else {
                    // near a line: compare with the background right here, then keep the share of line in this pixel
                    var ref = pi; var far = -1
                    for (j in -pad..pad) for (q in -pad..pad) {
                        val rx = ((ox + x + q - area.left) / k).coerceIn(0, w - 1); val ry = ((oy + y + j - area.top) / k).coerceIn(0, h - 1)
                        val rd = if (state[ry * w + rx] == 1.toByte()) dist[ry * w + rx].toInt() else -1
                        if (rd > far) { far = rd; ref = pi + j * ps + q }
                    }
                    var keep = 0f
                    // covering a soft edge from above: lean towards the fill, or a pale halo would shine through
                    if (useUnder && Px.diff(under[pi], under[ref]) > limit) { val t = share(under, ps, pi, under[ref]); keep = t * sqrt(t) }
                    if (seedA == 0) v = lay(i, p, 0, c * (1 - keep) * (1f - pa / 255f))
                    else {
                        if (Px.diff(p, own[ref]) > limit) keep = max(keep, share(own, ps, pi, own[ref]))
                        v = lay(i, p, own[ref], c * (1 - keep))
                    }
                }
                if (v != p) changed = true
                out[i] = v
            }
            if (!changed) continue
            if (fw != null) { weight[key] = fw; fs?.let { seeds[key] = it }; old[key] = doc.pixels(layer, key); continue }
            val b = Px.bitmap(TS, TS).apply { setHasMipMap(true) }
            Px.write(b, out)
            fresh[key] = b
            old[key] = doc.pixels(layer, key)
        }
        if (shade != null) { if (weight.isNotEmpty()) shade[0] = Shade(doc, layer, old, weight, seeds, RectF(box).also { if (chosen != null && !chosen.inverse) it.intersect(chosen.extent) }); return null }
        if (fresh.isEmpty()) return null
        return PendingFill(layer, old, fresh)
    }

    /** p + f * (fill - fillAlpha * seed), kept a valid premultiplied pixel. */
    private fun add(p: Int, fill: Int, seed: Int, f: Float, fa: Float): Int {
        val a = ((p ushr 24) + f * ((fill ushr 24) - fa * (seed ushr 24)) + 0.5f).toInt().coerceIn(0, 255)
        val r = ((p and 255) + f * ((fill and 255) - fa * (seed and 255)) + 0.5f).toInt().coerceIn(0, a)
        val g = (((p ushr 8) and 255) + f * (((fill ushr 8) and 255) - fa * ((seed ushr 8) and 255)) + 0.5f).toInt().coerceIn(0, a)
        val b = (((p ushr 16) and 255) + f * (((fill ushr 16) and 255) - fa * ((seed ushr 16) and 255)) + 0.5f).toInt().coerceIn(0, a)
        return (a shl 24) or (b shl 16) or (g shl 8) or r
    }

    private fun share(a: IntArray, s: Int, i: Int, seed: Int): Float {
        var m = 1
        for (j in -3..3) for (q in -3..3) m = max(m, Px.diff(a[i + j * s + q], seed))
        return ((Px.diff(a[i], seed) / m.toFloat() - 0.04f) / 0.92f).coerceIn(0f, 1f)
    }

    private fun nine(s: ByteArray, w: Int, h: Int, x: Int, y: Int): Float {
        if (x < 0 || y < 0 || x >= w || y >= h || s[y * w + x] == 0.toByte()) return 0f
        if (x == 0 || y == 0 || x == w - 1 || y == h - 1) return 1f
        val i = y * w + x
        val n = s[i - w - 1] + s[i - w] + s[i - w + 1] + s[i - 1] + s[i] + s[i + 1] + s[i + w - 1] + s[i + w] + s[i + w + 1]
        return if (n == 9) 1f else sqrt(n / 9f) * 0.9f
    }

    private fun bilinear(s: ByteArray, w: Int, h: Int, x: Float, y: Float): Float {
        val x0 = Math.floor(x.toDouble()).toInt(); val y0 = Math.floor(y.toDouble()).toInt()
        val fx = x - x0; val fy = y - y0
        fun v(a: Int, b: Int) = s[b.coerceIn(0, h - 1) * w + a.coerceIn(0, w - 1)].toFloat()
        return (v(x0, y0) * (1 - fx) + v(x0 + 1, y0) * fx) * (1 - fy) + (v(x0, y0 + 1) * (1 - fx) + v(x0 + 1, y0 + 1) * fx) * fy
    }

    /** Computed in the background; [apply] puts it into the drawing on the main thread. */
    class PendingFill(private val layer: Layer, private val old: HashMap<Long, Bitmap?>, private val fresh: HashMap<Long, Bitmap>) : Edit {
        override val bytes = 0L
        override fun undo(d: Document) {}
        override fun redo(d: Document) {}
        fun apply(): Edit {
            for ((k, b) in fresh) layer.setBitmap(k, b)
            return TileEdit(layer, old)
        }
    }
}
