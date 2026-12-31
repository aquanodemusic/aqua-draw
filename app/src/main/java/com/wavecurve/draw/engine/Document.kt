package com.wavecurve.draw.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import java.io.File

/** Tile edge length in canvas pixels. */
const val TS = 256
const val TS_SHIFT = 8

fun tileKey(tx: Int, ty: Int): Long = (tx.toLong() shl 32) or (ty.toLong() and 0xffffffffL)
fun keyX(k: Long): Int = (k shr 32).toInt()
fun keyY(k: Long): Int = k.toInt()

/**
 * One 256 x 256 piece of a layer. Its bitmap is never painted into once an edit is finished:
 * every edit swaps in a fresh bitmap, so the undo history can simply keep the old one.
 */
class Tile(val tx: Int, val ty: Int, @JvmField var bmp: Bitmap?) {
    @JvmField var version = 1
    @JvmField var saved = 0
    @JvmField var lastUsed = 0L
    @JvmField var loading = false
}

/** A sparse, unbounded raster layer plus two reduced-size levels for zoomed-out viewing. */
class Layer(val id: Int, var name: String) {
    var visible = true
    var locked = false
    var opacity = 1f
    var blend = Blend.NORMAL
    /** Shows only where the layer it lies on is painted. */
    var clip = false
    /** Painting changes colors only, never what is covered. */
    var alphaLock = false
    /** A gradient covers everything, so there is no shape to keep. */
    val keepsShape get() = alphaLock && fill == null
    /** A gradient beneath the paint of this layer. It has no end. */
    var fill: Backdrop? = null
    /** Where the eraser took the gradient away: whatever is painted here is missing from it. */
    var holes: Layer? = null
    val pierced get() = holes?.tiles?.isNotEmpty() == true

    val tiles = HashMap<Long, Tile>()
    /** Level 1 covers 4 x 4 tiles per bitmap (1/4 size), level 2 covers 16 x 16 tiles (1/16 size). */
    val level1 = HashMap<Long, Bitmap>()
    val level2 = HashMap<Long, Bitmap>()
    private val dirty = HashSet<Long>()
    /** Tiles whose files must be deleted on the next save. */
    val removed = HashSet<Long>()

    fun touch(key: Long) { dirty.add(key) }

    fun setBitmap(key: Long, b: Bitmap?) {
        val t = tiles[key]
        if (b == null) {
            if (t != null) { tiles.remove(key); removed.add(key) }
        } else {
            if (t != null) { t.bmp = b; t.version++; t.loading = false }
            else { tiles[key] = Tile(keyX(key), keyY(key), b); removed.remove(key) }
        }
        dirty.add(key)
    }

    fun refreshLevels() {
        if (dirty.isEmpty()) return
        val up = HashSet<Long>()
        val it = dirty.iterator()
        while (it.hasNext()) {
            val k = it.next()
            val t = tiles[k]
            if (t != null && t.bmp == null) { it.remove(); continue } // paged out: its level 1 is still right
            reduceInto(level1, k, t?.bmp)
            up.add(tileKey(keyX(k) shr 2, keyY(k) shr 2))
            it.remove()
        }
        for (k in up) reduceInto(level2, k, level1[k])
    }

    private fun reduceInto(target: HashMap<Long, Bitmap>, k: Long, src: Bitmap?) {
        val tx = keyX(k); val ty = keyY(k)
        val pk = tileKey(tx shr 2, ty shr 2)
        var dst = target[pk]
        if (dst == null) {
            if (src == null) return
            dst = Px.bitmap(TS, TS)
            target[pk] = dst
        }
        val ox = (tx and 3) * 64; val oy = (ty and 3) * 64
        val c = Canvas(dst)
        if (src == null) {
            c.clipRect(ox, oy, ox + 64, oy + 64)
            c.drawColor(0, PorterDuff.Mode.CLEAR)
            return
        }
        synchronized(lock) {
            Px.read(src, big)
            for (y in 0 until 64) for (x in 0 until 64) {
                var rb = 0; var ag = 0
                val base = (y * 4) * TS + x * 4
                for (j in 0 until 4) {
                    val r = base + j * TS
                    for (i in 0 until 4) {
                        val p = big[r + i]
                        rb += p and 0xFF00FF
                        ag += (p ushr 8) and 0xFF00FF
                    }
                }
                small[y * 64 + x] = (((rb + 0x80008) ushr 4) and 0xFF00FF) or ((((ag + 0x80008) ushr 4) and 0xFF00FF) shl 8)
            }
            Px.write(smallBmp, small)
            c.drawBitmap(smallBmp, ox.toFloat(), oy.toFloat(), srcPaint)
        }
    }

    private companion object {
        val lock = Any()
        val big = IntArray(TS * TS)
        val small = IntArray(64 * 64)
        val smallBmp: Bitmap = Px.bitmap(64, 64)
        val srcPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
    }
}

/** Which canvas point sits in the middle of the screen, how large and how far turned (degrees). */
class ViewState(var cx: Float = 0f, var cy: Float = 0f, var zoom: Float = 1f, var angle: Float = 0f)

class Document(val dir: File, var name: String) {
    /** Bottom to top. */
    val layers = ArrayList<Layer>()
    var active = 0
        set(v) { field = v.coerceIn(0, (layers.size - 1).coerceAtLeast(0)) }
    var paper = Color.WHITE
    /** Lays the bumps of watercolor paper over everything. */
    var grain = false
    /** How strongly these bumps show, and how large they are; 1 is how they were made. */
    var crinkle = 1f; var grainSize = 1f
    /** Nothing lies behind the layers. [paper] is remembered for pictures that need a color there. */
    var clear = false
    /** One can really look through: a sky would cover it. */
    val bare get() = clear && !sky.on
    val sky = Backdrop()
    val pose = Pose()
    /** The anime head to draw faces by. */
    val face = Face()
    /** Every sheet that holds pixels. */
    val sheets: List<Layer> get() = layers.flatMap { listOfNotNull(it, it.holes) }
    var nextLayerId = 1
    val history = History(this)
    val view = ViewState()
    val perspective = Perspective()
    val symmetry = Symmetry()
    val spiral = Spiral()
    var changed = false
    /** To be shown whole when it is opened: it has not been looked at on this screen before. */
    var unseen = false

    val activeLayer: Layer get() = layers[active]

    /** Where one may paint; null for everywhere. */
    var selection: Selection? = null

    /** The layer that gives layer [i] its outline, or -1. */
    fun baseOf(i: Int): Int { if (!layers[i].clip) return -1; var b = i - 1; while (b >= 0 && layers[b].clip) b--; return b }

    /** The first place above layer [i] that does not come between a layer and those held within it. */
    fun above(i: Int): Int { var a = i + 1; while (a < layers.size && layers[a].clip) a++; return a }

    /** Everything that shows, bottom to top: a held layer needs the one it lies on. */
    val shown: List<Layer> get() = layers.filterIndexed { i, l -> l.visible && l.opacity > 0f && baseOf(i).let { it < 0 || layers[it].visible && layers[it].opacity > 0f } }

    fun newLayer(name: String? = null): Layer {
        val id = nextLayerId++
        return Layer(id, name ?: "Layer $id")
    }

    /** The sheet that keeps what is erased from the gradient of [l]. */
    fun holesOf(l: Layer) = l.holes ?: Layer(nextLayerId++, "").also { l.holes = it }

    fun layerDir(l: Layer) = File(dir, "layer_${l.id}")
    fun tileFile(l: Layer, tx: Int, ty: Int) = File(layerDir(l), "${tx}_$ty.t")

    /** The tile's pixels, read back from storage first if they were paged out. */
    fun pixels(l: Layer, t: Tile): Bitmap? {
        t.bmp?.let { return it }
        val b = TileCodec.read(tileFile(l, t.tx, t.ty)) ?: return null
        t.bmp = b
        return b
    }

    fun pixels(l: Layer, key: Long): Bitmap? = l.tiles[key]?.let { pixels(l, it) } ?: below?.invoke(key)
    /** For sheets that lie over another picture for a while: what is to be found where they are empty. */
    internal var below: ((Long) -> Bitmap?)? = null

    /** Tight bounds of everything visible, or null when the canvas is empty. */
    fun contentBounds(only: Layer? = null): Rect? {
        var out: Rect? = null
        for (l in layers) {
            if (only != null && l !== only || !l.visible || l.tiles.isEmpty()) continue
            var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = Int.MIN_VALUE; var y1 = Int.MIN_VALUE
            for (t in l.tiles.values) {
                x0 = minOf(x0, t.tx); y0 = minOf(y0, t.ty); x1 = maxOf(x1, t.tx); y1 = maxOf(y1, t.ty)
            }
            val r = Rect(Int.MAX_VALUE, Int.MAX_VALUE, Int.MIN_VALUE, Int.MIN_VALUE)
            val buf = IntArray(TS * TS)
            for (t in l.tiles.values.toList()) {
                if (t.tx != x0 && t.tx != x1 && t.ty != y0 && t.ty != y1) continue
                val b = pixels(l, t) ?: continue
                Px.read(b, buf)
                var i = 0
                for (y in 0 until TS) for (x in 0 until TS) {
                    if (buf[i++] ushr 24 != 0) {
                        val wx = t.tx * TS + x; val wy = t.ty * TS + y
                        if (wx < r.left) r.left = wx
                        if (wy < r.top) r.top = wy
                        if (wx + 1 > r.right) r.right = wx + 1
                        if (wy + 1 > r.bottom) r.bottom = wy + 1
                    }
                }
            }
            if (r.left < r.right) { if (out == null) out = Rect(r) else out.union(r) }
        }
        return out
    }

    /** Cheap bounds at tile granularity. */
    fun tileBounds(): Rect? {
        var out: Rect? = null
        for (l in layers) if (l.visible) for (t in l.tiles.values) {
            val x = t.tx * TS; val y = t.ty * TS
            if (out == null) out = Rect(x, y, x + TS, y + TS) else out.union(x, y, x + TS, y + TS)
        }
        return out
    }
}
