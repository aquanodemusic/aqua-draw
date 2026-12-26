package com.wavecurve.draw.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The part of the canvas that can be worked on, as coverage 0..255 per pixel. It is never changed once it is made:
 * adding to it or taking from it makes a new one, so undo can simply keep the old one.
 */
class Selection private constructor(private val tiles: Map<Long, ByteArray>, val inverse: Boolean) {
    enum class Way { NEW, ADD, TAKE }

    /** Coverage of one tile before [inverse] counts, or null when there is none. */
    private fun raw(k: Long): ByteArray? = tiles[k]

    /** Nothing of this tile can be touched. */
    fun outside(k: Long) = tiles[k].let { if (inverse) it === FULL else it == null }
    /** All of this tile can be. */
    fun inside(k: Long) = tiles[k].let { if (inverse) it == null else it === FULL }

    fun cover(k: Long): Cover = Cover(raw(k), inverse)

    /** Coverage inside one tile. */
    class Cover(private val a: ByteArray?, private val inverse: Boolean) {
        operator fun get(i: Int): Int { val v = if (a == null) 0 else a[i].toInt() and 255; return if (inverse) 255 - v else v }
    }

    operator fun get(x: Int, y: Int): Int = cover(tileKey(x shr TS_SHIFT, y shr TS_SHIFT))[(y and 255) * TS + (x and 255)]

    val empty get() = tiles.isEmpty() && !inverse

    fun inverted() = Selection(tiles, !inverse)

    /** Bounds of the drawn outline, at tile size; null when there is none. */
    val bounds: Rect? by lazy {
        if (tiles.isEmpty()) null else Rect(tiles.keys.minOf { keyX(it) } * TS, tiles.keys.minOf { keyY(it) } * TS, (tiles.keys.maxOf { keyX(it) } + 1) * TS, (tiles.keys.maxOf { keyY(it) } + 1) * TS)
    }

    /** Tight bounds of the outline. */
    val extent: RectF by lazy { RectF().also { outline.computeBounds(it, true) } }

    /** This one with [b] added to it or taken from it. [b] itself must not be inverse. */
    fun with(b: Selection, way: Way): Selection {
        if (way == Way.NEW) return b
        // on the inverse, adding means taking from what is left out
        val more = (way == Way.ADD) != inverse
        val out = HashMap(tiles)
        for ((k, v) in b.tiles) {
            val old = tiles[k]
            if (more) { out[k] = if (v === FULL || old === FULL) FULL else if (old == null) v else tidy(ByteArray(TS * TS) { max(old[it].toInt() and 255, v[it].toInt() and 255).toByte() }) ?: continue }
            else {
                if (old == null) continue
                val n = if (v === FULL) null else tidy(ByteArray(TS * TS) { min(old[it].toInt() and 255, 255 - (v[it].toInt() and 255)).toByte() })
                if (n == null) out.remove(k) else out[k] = n
            }
        }
        return Selection(out, inverse)
    }

    // ---------------------------------------------------------------- its outline

    /** The outline to draw on screen, in canvas coordinates. */
    val outline: Path by lazy { trace() }

    private var ck = Long.MIN_VALUE; private var ca: ByteArray? = null
    private fun solid(x: Int, y: Int): Boolean {
        val k = tileKey(x shr TS_SHIFT, y shr TS_SHIFT); if (k != ck) { ck = k; ca = tiles[k] }
        val a = ca ?: return false; return a[(y and 255) * TS + (x and 255)] < 0   // 128 and more
    }

    /** Walks around every island and hole, keeping the covered side to the right. */
    @Synchronized private fun trace(): Path {
        ck = Long.MIN_VALUE
        val path = Path(); val seen = HashSet<Long>()
        for (k in tiles.keys) {
            val ox = keyX(k) * TS; val oy = keyY(k) * TS; val whole = tiles[k] === FULL
            for (y in oy until oy + (if (whole) 1 else TS)) for (x in ox until ox + TS) {
                if (!solid(x, y) || solid(x, y - 1) || !seen.add(tileKey(x, y))) continue
                val pts = ArrayList<Float>(); var px = x; var py = y; var dir = 0   // 0 right, 1 down, 2 left, 3 up
                var guard = 0
                do {
                    pts.add(px + DX[dir] * .5f); pts.add(py + DY[dir] * .5f)
                    px += DX[dir]; py += DY[dir]
                    // the two pixels ahead decide where the edge goes on
                    val l: Boolean; val r: Boolean
                    when (dir) { 0 -> { l = solid(px, py - 1); r = solid(px, py) }; 1 -> { l = solid(px, py); r = solid(px - 1, py) }; 2 -> { l = solid(px - 1, py); r = solid(px - 1, py - 1) }; else -> { l = solid(px - 1, py - 1); r = solid(px, py - 1) } }
                    dir = if (!r) (dir + 1) and 3 else if (l) (dir + 3) and 3 else dir
                    if (dir == 0 && !(px == x && py == y)) seen.add(tileKey(px, py))
                } while (!(px == x && py == y && dir == 0) && guard++ < 4_000_000)
                thin(pts, path)
            }
        }
        return path
    }

    /** Leaves out the points a line does without. */
    private fun thin(p: ArrayList<Float>, path: Path) {
        val n = p.size / 2; if (n < 3) return
        path.moveTo(p[0], p[1]); var from = 0; var i = 2
        while (i < n) {
            val dx = p[i * 2] - p[from * 2]; val dy = p[i * 2 + 1] - p[from * 2 + 1]; val l = hypot(dx, dy)
            var off = l < .01f || i - from > 400
            if (!off) { val step = max(1, (i - from) / 12); var j = from + 1; while (j < i) { if (abs((p[j * 2] - p[from * 2]) * dy - (p[j * 2 + 1] - p[from * 2 + 1]) * dx) > .6f * l) { off = true; break }; j += step } }
            if (off) { from = i - 1; path.lineTo(p[from * 2], p[from * 2 + 1]) }
            i++
        }
        path.close()
    }

    companion object {
        private val FULL = ByteArray(TS * TS) { -1 }
        private val DX = intArrayOf(1, 0, -1, 0); private val DY = intArrayOf(0, 1, 0, -1)
        private const val MOST = 6000   // tiles

        private fun tidy(a: ByteArray): ByteArray? = if (a.all { it == 0.toByte() }) null else if (a.all { it == (-1).toByte() }) FULL else a

        /** What lies inside [path]; null when that is nothing, or too much. */
        fun of(path: Path): Selection? {
            val r = RectF(); path.computeBounds(r, true)
            val x0 = floor(r.left / TS).toInt(); val x1 = ceil(r.right / TS).toInt(); val y0 = floor(r.top / TS).toInt(); val y1 = ceil(r.bottom / TS).toInt()
            if ((x1 - x0).toLong() * (y1 - y0) > MOST) return null
            val p = Paint(Paint.ANTI_ALIAS_FLAG); val b = Px.bitmap(TS, TS); val c = Canvas(b); val px = IntArray(TS * TS); val out = HashMap<Long, ByteArray>()
            for (ty in y0 until y1) for (tx in x0 until x1) {
                b.eraseColor(0); c.save(); c.translate(-tx * TS.toFloat(), -ty * TS.toFloat()); c.drawPath(path, p); c.restore(); Px.read(b, px)
                tidy(ByteArray(TS * TS) { (px[it] ushr 24).toByte() })?.let { out[tileKey(tx, ty)] = it }
            }
            return if (out.isEmpty()) null else Selection(out, false)
        }

        /** From coverage worked out elsewhere, tile by tile. */
        fun of(cover: Map<Long, ByteArray>): Selection? { val t = HashMap<Long, ByteArray>(); for ((k, a) in cover) tidy(a)?.let { t[k] = it }; return if (t.isEmpty()) null else Selection(t, false) }
    }
}

/**
 * Keeps paint where it may go: inside the selection, and on a layer with locked transparency on what is painted
 * already. Works on finished pixels, so everything that paints can share it.
 */
class Guard(doc: Document, layer: Layer) {
    private val sel = doc.selection
    val alpha = layer.keepsShape
    val on = sel != null || alpha

    /** Nothing on this tile can change. */
    fun shut(k: Long) = sel?.outside(k) == true

    /** Takes back whatever part of [out] is not allowed to differ from [base]. */
    fun limit(k: Long, base: IntArray, out: IntArray, l: Int = 0, t: Int = 0, r: Int = TS, b: Int = TS, alpha: Boolean = this.alpha) {
        if (alpha) for (y in t until b) for (i in y * TS + l until y * TS + r) if (out[i] != base[i]) out[i] = shaped(base[i], out[i])
        val s = sel ?: return; if (s.inside(k)) return
        val m = s.cover(k)
        for (y in t until b) for (i in y * TS + l until y * TS + r) { if (out[i] == base[i]) continue; val c = m[i]; if (c == 0) out[i] = base[i] else if (c < 255) out[i] = lerp(base[i], out[i], c) }
    }

    companion object {
        /** The color of [p] with the coverage of [base]. */
        fun shaped(base: Int, p: Int): Int {
            val a = base ushr 24; val pa = p ushr 24; if (a == 0 || pa == 0) return base; if (a == pa) return p
            fun ch(s: Int) = min(a, (((p ushr s) and 255) * a + pa / 2) / pa)
            return (a shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        /** From [a] to [b] by [c] of 255. */
        fun lerp(a: Int, b: Int, c: Int): Int {
            val f = c + (c ushr 7); val g = 256 - f
            val x = (a and 0xFF00FF) * g + (b and 0xFF00FF) * f + 0x800080; val z = ((a ushr 8) and 0xFF00FF) * g + ((b ushr 8) and 0xFF00FF) * f + 0x800080
            return ((x ushr 8) and 0xFF00FF) or (z and 0xFF00FF.inv())
        }
    }
}
