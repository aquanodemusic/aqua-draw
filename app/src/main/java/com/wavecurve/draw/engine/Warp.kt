package com.wavecurve.draw.engine

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Liquid deform. The pen never touches pixels directly; it bends a grid of displacements, and the picture is drawn
 * through that grid from the untouched original. However long one keeps kneading, pixels are resampled only once,
 * so nothing turns blurry, and [Mode.RESTORE] can bring the original shape back.
 */
class Warp(private val doc: Document) {
    enum class Mode { PUSH, GROW, SHRINK, TWIRL, RESTORE }

    private class Out(val before: Bitmap?, val px: IntArray, val bmp: Bitmap) { val was by lazy { IntArray(TS * TS).also { a -> before?.let { Px.read(it, a) } } }; var blank = false }
    private var guard: Guard? = null

    private val field = HashMap<Long, FloatArray>()      // displacement per grid node, one cell per tile
    private val source = java.util.concurrent.ConcurrentHashMap<Long, IntArray>()       // the layer as it was before kneading began
    private val out = HashMap<Long, Out>()
    private val dirty = LinkedHashMap<Long, IntArray>()
    private var layer: Layer? = null
    private var serial = -1
    private lateinit var brush: Brush
    private var turns = Turn.NONE
    private var mode = Mode.PUSH
    private var x = 0f; private var y = 0f; private var p = 0f; private var time = 0L
    var active = false; private set
    /** For the second pen of a mix: the fresh paint it bends, told tile by tile, instead of its own layer. */
    internal var origin: ((Long) -> Bitmap?)? = null
    /** Told about every piece of a tile that changes: left, top, right, bottom. */
    internal var heard: ((Long, Int, Int, Int, Int) -> Unit)? = null
    private var far = 0f   // the longest way any paint has gone

    companion object {
        private const val STEP = 4; private const val N = TS / STEP
        private val EMPTY = IntArray(TS * TS); private val NONE = FloatArray(0)
        fun mode(b: Brush) = Mode.entries[Math.round(b.amount * 4).coerceIn(0, 4)]
    }

    fun begin(l: Layer, b: Brush, turns: List<Turn>, x: Float, y: Float, pressure: Float, timeMs: Long) {
        // the grid stays valid from stroke to stroke until anything else changes the drawing
        if (l !== layer || doc.history.serial != serial || source.size > 220) { field.clear(); source.clear(); layer = l }
        brush = b; this.turns = turns; mode = mode(b); this.x = x; this.y = y; p = pressure; time = timeMs; active = true
        out.clear(); dirty.clear(); guard = Guard(doc, l).takeIf { it.on }
    }

    private fun radius() = max(brush.size / 2 * brush.curve(p), 3f)

    fun move(nx: Float, ny: Float, pressure: Float) {
        if (mode == Mode.PUSH) {
            val r = radius(); val dx = nx - x; val dy = ny - y; val n = ceil(hypot(dx, dy) / (r * .22f)).toInt().coerceIn(1, 60)
            for (i in 1..n) bend(x + dx * i / n, y + dy * i / n, r, dx / n * brush.opacity, dy / n * brush.opacity)
        }
        x = nx; y = ny; p = pressure
    }

    /** Growing, shrinking, twirling and restoring go on while the pen rests. */
    fun tick(timeMs: Long) {
        val dt = (timeMs - time).coerceIn(0, 60); time = max(time, timeMs)
        if (mode == Mode.PUSH || dt <= 0) return
        bend(x, y, radius(), dt / 1000f * (.35f + .65f * p) * brush.opacity, 0f)
    }

    val restless get() = active && mode != Mode.PUSH

    private fun bend(cx: Float, cy: Float, r: Float, a: Float, b: Float) {
        if (turns.size > 1 && mode != Mode.RESTORE) { bendTogether(cx, cy, r, a, b); return }
        for (t in turns) bendAt(t.x(cx, cy), t.y(cx, cy), r, if (mode == Mode.PUSH) t.dx(a, b) else a, if (mode == Mode.PUSH) t.dy(a, b) else t.hand)
    }

    private var sx = 0f; private var sy = 0f
    /** Where the picture at a point ([ex], [ey]) away from the pen should come from, for a pull of strength [f]. */
    private fun shift(ex: Float, ey: Float, f: Float, a: Float, b: Float) = when (mode) {
        Mode.PUSH -> { sx = -f * a; sy = -f * b }
        Mode.TWIRL -> { val t = -f * a * 2.4f * b; val c = cos(t); val s = sin(t); sx = c * ex - s * ey - ex; sy = s * ex + c * ey - ey }
        else -> { val k = f * a * (if (mode == Mode.GROW) -1.1f else 1.1f); sx = ex * k; sy = ey * k }
    }

    private val sum = HashMap<Long, FloatArray>(); private val spare = ArrayList<FloatArray>()

    /** All copies at the same moment. One after the other, the later ones would drag along what the earlier ones just moved, and the picture would lose its symmetry where they meet. */
    private fun bendTogether(cx: Float, cy: Float, r: Float, a: Float, b: Float) {
        for (t in turns) {
            val x = t.x(cx, cy); val y = t.y(cx, cy); val ta = if (mode == Mode.PUSH) t.dx(a, b) else a; val tb = if (mode == Mode.PUSH) t.dy(a, b) else t.hand
            var ck = Long.MIN_VALUE; var c = NONE
            for (gy in floor((y - r) / STEP).toInt()..ceil((y + r) / STEP).toInt()) for (gx in floor((x - r) / STEP).toInt()..ceil((x + r) / STEP).toInt()) {
                val ex = gx * STEP + .5f - x; val ey = gy * STEP + .5f - y; val q = (ex * ex + ey * ey) / (r * r); if (q >= 1f) continue
                val key = tileKey(gx shr 6, gy shr 6)
                if (key != ck) { ck = key; c = sum.getOrPut(key) { spare.removeLastOrNull()?.also { it.fill(0f) } ?: FloatArray(N * N * 3) } }
                val f = (1 - q) * (1 - q); shift(ex, ey, f, ta, tb)
                val o = ((gy and 63) * N + (gx and 63)) * 3; c[o] += sx; c[o + 1] += sy; c[o + 2] += f
            }
            mark(x, y, r)
        }
        val fresh = ArrayList<Pair<Long, FloatArray>>(sum.size)
        var ck = Long.MIN_VALUE; var from: FloatArray? = null
        fun old(gx: Int, gy: Int, k: Int): Float {
            val key = tileKey(gx shr 6, gy shr 6); if (key != ck) { ck = key; from = field[key] }
            return from?.get(((gy and 63) * N + (gx and 63)) * 2 + k) ?: 0f
        }
        for ((key, c) in sum) {
            val to = field[key]?.copyOf() ?: FloatArray(N * N * 2); val gx0 = keyX(key) * N; val gy0 = keyY(key) * N
            for (gy in 0 until N) for (gx in 0 until N) {
                val o = (gy * N + gx) * 3; if (c[o + 2] == 0f) continue
                // where copies overlap they share the work, so that paint never moves further than the pen
                val w = 1 / max(1f, c[o + 2]); val mx = c[o] * w; val my = c[o + 1] * w
                val u = gx0 + gx + mx / STEP; val v = gy0 + gy + my / STEP; val iu = floor(u).toInt(); val iv = floor(v).toInt(); val fu = u - iu; val fv = v - iv
                val n = (gy * N + gx) * 2
                to[n] = (old(iu, iv, 0) * (1 - fu) + old(iu + 1, iv, 0) * fu) * (1 - fv) + (old(iu, iv + 1, 0) * (1 - fu) + old(iu + 1, iv + 1, 0) * fu) * fv + mx
                to[n + 1] = (old(iu, iv, 1) * (1 - fu) + old(iu + 1, iv, 1) * fu) * (1 - fv) + (old(iu, iv + 1, 1) * (1 - fu) + old(iu + 1, iv + 1, 1) * fu) * fv + my
                far = max(far, max(abs(to[n]), abs(to[n + 1])))
            }
            fresh.add(key to to); spare.add(c)
        }
        for ((key, to) in fresh) field[key] = to
        sum.clear()
    }

    private fun bendAt(cx: Float, cy: Float, r: Float, a: Float, b: Float) {
        val pad = ceil((if (mode == Mode.PUSH) max(abs(a), abs(b)) else r * .4f) / STEP).toInt() + 2
        val gx0 = floor((cx - r) / STEP).toInt(); val gx1 = ceil((cx + r) / STEP).toInt(); val gy0 = floor((cy - r) / STEP).toInt(); val gy1 = ceil((cy + r) / STEP).toInt()
        val lx = gx0 - pad; val ly = gy0 - pad; val w = gx1 - gx0 + 1 + 2 * pad; val h = gy1 - gy0 + 1 + 2 * pad
        val old = FloatArray(w * h * 2)
        for (cj in (ly shr 6)..((ly + h - 1) shr 6)) for (ci in (lx shr 6)..((lx + w - 1) shr 6)) {
            val c = field[tileKey(ci, cj)] ?: continue
            for (gy in max(ly, cj * N) until min(ly + h, (cj + 1) * N)) {
                val x0 = max(lx, ci * N); val x1 = min(lx + w, (ci + 1) * N)
                System.arraycopy(c, ((gy - cj * N) * N + x0 - ci * N) * 2, old, ((gy - ly) * w + x0 - lx) * 2, (x1 - x0) * 2)
            }
        }
        var ck = Long.MIN_VALUE; var c = NONE
        for (gy in gy0..gy1) for (gx in gx0..gx1) {
            val px = gx * STEP + .5f; val py = gy * STEP + .5f   // pixel centers
            val ex = px - cx; val ey = py - cy; val q = (ex * ex + ey * ey) / (r * r)
            if (q >= 1f) continue
            val f = (1 - q) * (1 - q)
            val i = ((gy - ly) * w + gx - lx) * 2
            val vx: Float; val vy: Float
            if (mode == Mode.RESTORE) { val k = 1 - min(1f, f * a * 5f); vx = old[i] * k; vy = old[i + 1] * k }
            else {
                shift(ex, ey, f, a, b)
                val u = gx - lx + sx / STEP; val v = gy - ly + sy / STEP
                val iu = floor(u).toInt().coerceIn(0, w - 2); val iv = floor(v).toInt().coerceIn(0, h - 2); val fu = u - iu; val fv = v - iv
                val o = (iv * w + iu) * 2
                fun mix(k: Int) = (old[o + k] * (1 - fu) + old[o + 2 + k] * fu) * (1 - fv) + (old[o + w * 2 + k] * (1 - fu) + old[o + w * 2 + 2 + k] * fu) * fv
                vx = mix(0) + sx; vy = mix(1) + sy
            }
            val key = tileKey(gx shr 6, gy shr 6); if (key != ck) { ck = key; c = field.getOrPut(key) { FloatArray(N * N * 2) } }
            val j = ((gy and 63) * N + (gx and 63)) * 2
            c[j] = vx; c[j + 1] = vy; far = max(far, max(abs(vx), abs(vy)))
        }
        mark(cx, cy, r)
    }

    private fun mark(cx: Float, cy: Float, r: Float) {
        val x0 = floor(cx - r).toInt() - STEP; val x1 = ceil(cx + r).toInt() + STEP; val y0 = floor(cy - r).toInt() - STEP; val y1 = ceil(cy + r).toInt() + STEP
        for (ty in (y0 shr TS_SHIFT)..((y1 - 1) shr TS_SHIFT)) for (tx in (x0 shr TS_SHIFT)..((x1 - 1) shr TS_SHIFT)) {
            val d = dirty.getOrPut(tileKey(tx, ty)) { intArrayOf(TS, TS, 0, 0) }
            d[0] = min(d[0], max(0, x0 - tx * TS)); d[1] = min(d[1], max(0, y0 - ty * TS)); d[2] = max(d[2], min(TS, x1 - tx * TS)); d[3] = max(d[3], min(TS, y1 - ty * TS))
        }
    }

    private fun below(k: Long): Bitmap? { val o = origin; return if (o != null) o(k) else doc.pixels(layer!!, k) }

    /** The paint below has got more, in the part [d] of one tile. Whatever comes from there is drawn again. */
    internal fun renew(k: Long, d: IntArray) {
        source.remove(k); val f = ceil(far).toInt() + 1; val x0 = keyX(k) * TS + d[0] - f; val y0 = keyY(k) * TS + d[1] - f; val x1 = keyX(k) * TS + d[2] + f; val y1 = keyY(k) * TS + d[3] + f
        for (ty in (y0 shr TS_SHIFT)..((y1 - 1) shr TS_SHIFT)) for (tx in (x0 shr TS_SHIFT)..((x1 - 1) shr TS_SHIFT)) {
            if ((0..1).none { j -> (0..1).any { i -> field.containsKey(tileKey(tx + i, ty + j)) } }) continue
            val q = dirty.getOrPut(tileKey(tx, ty)) { intArrayOf(TS, TS, 0, 0) }
            q[0] = min(q[0], max(0, x0 - tx * TS)); q[1] = min(q[1], max(0, y0 - ty * TS)); q[2] = max(q[2], min(TS, x1 - tx * TS)); q[3] = max(q[3], min(TS, y1 - ty * TS))
        }
    }

    private fun pixels(k: Long): IntArray = source[k] ?: synchronized(source) { source.getOrPut(k) { below(k)?.let { b -> IntArray(TS * TS).also { Px.read(b, it) } } ?: EMPTY } }

    /** Something bent is still waiting to be drawn. */
    val pending get() = dirty.isNotEmpty()

    /**
     * Draws what was bent. Many copies of a wide pen can be more than one frame has time for; the rest then follows
     * with the next one, longest waiting first, so the screen never stops answering. [all] leaves nothing behind.
     */
    fun flush(all: Boolean = false): Boolean {
        if (dirty.isEmpty()) return false
        val until = System.nanoTime() + 10_000_000L; val batch = max(4, Runtime.getRuntime().availableProcessors() * 2)
        do {
            // tiles are worked out side by side; the layer itself changes only afterwards
            val keys = dirty.keys.asSequence().take(batch).toList(); val done = arrayOfNulls<IntArray>(keys.size)
            val each = java.util.stream.IntStream.range(0, keys.size); (if (keys.size > 1) each.parallel() else each).forEach { done[it] = tile(keys[it], dirty[keys[it]]!!) }
            for ((n, k) in keys.withIndex()) {
                val d = dirty.remove(k)!!
                val px = done[n] ?: continue; heard?.invoke(k, d[0] / STEP * STEP, d[1] / STEP * STEP, d[2], d[3])
                val o = out.getOrPut(k) { Out(doc.pixels(layer!!, k), px, Px.bitmap(TS, TS).apply { setHasMipMap(true) }).also { layer!!.setBitmap(k, it.bmp) } }
                val g = guard; if (g == null) { Px.write(o.bmp, o.px); o.blank = false } else { val seen = o.px.copyOf(); g.limit(k, o.was, seen); Px.write(o.bmp, seen); o.blank = seen.all { it == 0 } }
                layer!!.touch(k)
            }
        } while (dirty.isNotEmpty() && (all || System.nanoTime() < until))
        return true
    }

    /** Draws the changed part [d] of one tile through the grid. Null when nothing looks different. */
    private fun tile(k: Long, d: IntArray): IntArray? {
        val tx = keyX(k); val ty = keyY(k); val nodes = FloatArray((N + 1) * (N + 1) * 2)
        var still = true
        for (cj in 0..1) for (ci in 0..1) {
            val c = field[tileKey(tx + ci, ty + cj)] ?: continue
            for (j in (if (cj == 0) 0 until N else N..N)) for (i in (if (ci == 0) 0 until N else N..N)) {
                val o = (j * (N + 1) + i) * 2; val s = ((j and 63) * N + (i and 63)) * 2
                nodes[o] = c[s]; nodes[o + 1] = c[s + 1]
                if (nodes[o] != 0f || nodes[o + 1] != 0f) still = false
            }
        }
        val own = pixels(k); val had = out[k]
        if (still && had == null) return null
        val target = had?.px ?: if (origin != null) own.copyOf() else IntArray(TS * TS).also { a -> doc.pixels(layer!!, k)?.let { Px.read(it, a) } }   // as it is now: earlier strokes may have bent it already
        var any = false
        var ck = Long.MIN_VALUE; var src = EMPTY
        for (gy in d[1] / STEP..(d[3] - 1) / STEP) for (gx in d[0] / STEP..(d[2] - 1) / STEP) {
            val n0 = (gy * (N + 1) + gx) * 2; val n1 = n0 + (N + 1) * 2
            val ax = nodes[n0]; val ay = nodes[n0 + 1]; val bx = nodes[n0 + 2]; val by = nodes[n0 + 3]
            val cx = nodes[n1]; val cy = nodes[n1 + 1]; val ex = nodes[n1 + 2]; val ey = nodes[n1 + 3]
            val rest = max(max(max(abs(ax), abs(bx)), max(abs(cx), abs(ex))), max(max(abs(ay), abs(by)), max(abs(cy), abs(ey)))) < .004f
            for (yy in max(gy * STEP, d[1]) until min(gy * STEP + STEP, d[3])) {
                val fy = (yy - gy * STEP) / STEP.toFloat()
                for (xx in max(gx * STEP, d[0]) until min(gx * STEP + STEP, d[2])) {
                    val i = yy * TS + xx; var v = own[i]
                    if (!rest) {
                        val fx = (xx - gx * STEP) / STEP.toFloat()
                        val dx = (ax * (1 - fx) + bx * fx) * (1 - fy) + (cx * (1 - fx) + ex * fx) * fy
                        val dy = (ay * (1 - fx) + by * fx) * (1 - fy) + (cy * (1 - fx) + ey * fx) * fy
                        if (abs(dx) >= .004f || abs(dy) >= .004f) {
                            val sx = tx * TS + xx + dx; val sy = ty * TS + yy + dy
                            val ix = floor(sx).toInt(); val iy = floor(sy).toInt()
                            val wx = ((sx - ix) * 256).toInt(); val wy = ((sy - iy) * 256).toInt()
                            val c = wx * wy shr 8; val b = wx - c; val a = wy - c; val z = 256 - wx - a
                            val key = tileKey(ix shr TS_SHIFT, iy shr TS_SHIFT)
                            if (key != ck) { ck = key; src = pixels(key) }
                            val qx = ix and 255; val qy = iy and 255; val o = qy * TS + qx
                            val p0 = src[o]
                            val p1 = if (b == 0) 0 else if (qx < 255) src[o + 1] else pixels(tileKey((ix + 1) shr TS_SHIFT, iy shr TS_SHIFT))[qy * TS]
                            val p2 = if (a == 0) 0 else if (qy < 255) src[o + TS] else pixels(tileKey(ix shr TS_SHIFT, (iy + 1) shr TS_SHIFT))[qx]
                            val p3 = if (c == 0) 0 else if (qx < 255 && qy < 255) src[o + TS + 1] else pixels(tileKey((ix + 1) shr TS_SHIFT, (iy + 1) shr TS_SHIFT))[((qy + 1) and 255) * TS + ((qx + 1) and 255)]
                            val rb = 0x800080 + (p0 and 0xFF00FF) * z + (p1 and 0xFF00FF) * b + (p2 and 0xFF00FF) * a + (p3 and 0xFF00FF) * c
                            val ag = 0x800080 + ((p0 ushr 8) and 0xFF00FF) * z + ((p1 ushr 8) and 0xFF00FF) * b + ((p2 ushr 8) and 0xFF00FF) * a + ((p3 ushr 8) and 0xFF00FF) * c
                            v = ((rb ushr 8) and 0xFF00FF) or (ag and 0xFF00FF.inv())
                        }
                    }
                    if (v != target[i]) { target[i] = v; any = true }
                }
            }
        }
        return if (any) target else null
    }

    fun end(): Edit? {
        if (!active) return null
        flush(true); active = false
        val old = HashMap<Long, Bitmap?>()
        for ((k, o) in out) { old[k] = o.before; if (if (guard == null) o.px.all { it == 0 } else o.blank) layer!!.setBitmap(k, null) }
        out.clear()
        return if (old.isEmpty()) null else TileEdit(layer!!, old)
    }

    /** Call after the edit of [end] has been recorded, so that the next stroke may build on this grid. */
    fun settled() { serial = doc.history.serial }

    fun cancel() {
        if (!active) return
        active = false
        for ((k, o) in out) layer!!.setBitmap(k, o.before)
        out.clear(); dirty.clear(); field.clear(); source.clear(); layer = null
    }
}
