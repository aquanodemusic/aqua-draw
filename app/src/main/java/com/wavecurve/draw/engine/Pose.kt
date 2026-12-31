package com.wavecurve.draw.engine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import org.json.JSONObject
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Something with steps of its own to go back and forth between. */
interface Steps { val canUndo: Boolean; val canRedo: Boolean; fun undo(): Boolean; fun redo(): Boolean }

/** An outlined mannequin that lies over the drawing to draw by: one of the pictures in [Poses], or a [Doll] that can be moved. It never ends up in the picture unless it is made a layer. */
class Pose : Floating(), Steps {
    override val w = Poses.W; override val h = Poses.H
    override val helper get() = true
    var on = false
    /** Which figure, and from where it is seen (a place in [Poses.VIEWS]). */
    var id = 0; var view = 1
    var strength = .7f
    /** The figure that can be moved, and whether it is shown instead of a picture. */
    val doll = Doll(); var solid = false
    /** Canvas pixels to one unit of that figure; it is then as tall as the pictures. */
    val unit get() = scale * h / Doll.TALL
    val path: Path? get() = Poses.path(id, view)
    override fun draw(c: Canvas) {}

    fun take(which: Int) { id = which; if (!Poses.has(id, view)) view = intArrayOf(1, 0, 2, 3, 4).first { Poses.has(id, it) }; on = true; solid = false }

    /** Gives the movable figure another build. Whatever is lowest on the screen, turned by [turn], stays where it is, so that it keeps standing. */
    fun reshape(b: Build, turn: Float) {
        val r = Math.toRadians(turn.toDouble()); val s = Math.sin(r).toFloat(); val c = Math.cos(r).toFloat(); fun at(i: Int) = doll.seen(doll.place[i], unit, cx, cy, angle)
        val low = doll.place.indices.maxBy { val p = at(it); p.x * s + p.y * c }; val was = at(low); doll.build = b; val now = at(low); cx += was.x - now.x; cy += was.y - now.y
    }

    // steps back and forth between poses of the movable figure
    private val past = ArrayDeque<String>(); private val future = ArrayDeque<String>()
    override val canUndo get() = past.isNotEmpty(); override val canRedo get() = future.isNotEmpty()
    val state get() = doll.toJson().toString()
    /** To be called with the [state] from before a change. */
    fun remember(before: String) { past.addLast(before); future.clear(); if (past.size > 200) past.removeFirst() }
    override fun undo(): Boolean { val s = past.removeLastOrNull() ?: return false; future.addLast(state); doll.fromJson(JSONObject(s), false); return true }
    override fun redo(): Boolean { val s = future.removeLastOrNull() ?: return false; past.addLast(state); doll.fromJson(JSONObject(s), false); return true }

    fun toJson(): JSONObject = JSONObject().put("on", on).put("solid", solid).also { if (solid) it.put("doll", doll.toJson()) }.put("id", id).put("view", view).put("strength", strength.toDouble()).put("cx", cx.toDouble()).put("cy", cy.toDouble())
        .put("scale", scale.toDouble()).put("wide", wide.toDouble()).put("tall", tall.toDouble()).put("angle", angle.toDouble()).put("flip", flip)

    fun fromJson(o: JSONObject) {
        fun f(k: String, d: Float) = o.optDouble(k, d.toDouble()).toFloat()
        id = o.optInt("id"); view = o.optInt("view", 1); strength = f("strength", .7f); cx = f("cx", 0f); cy = f("cy", 0f); scale = f("scale", 1f); wide = f("wide", 1f); tall = f("tall", 1f); angle = f("angle", 0f); flip = o.optBoolean("flip")
        val d = o.optJSONObject("doll"); solid = d != null && o.optBoolean("solid"); if (solid) doll.fromJson(d!!); on = o.optBoolean("on") && (solid || Poses.has(id, view))
    }
}

/** All figures, kept as strokes: each picture is a list of lines, each line a list of small steps. */
object Poses {
    const val W = 900f; const val H = 1200f
    val VIEWS = listOf("Front", "¾", "Side", "Above", "Below")
    private var data = ByteArray(0); private var kinds = ByteArray(0); private var at = Array(0) { IntArray(0) }
    private val made = HashMap<Int, Path>()

    val count get() = kinds.size
    /** Only shown down to the hips. */
    fun bust(id: Int) = kinds[id].toInt() == 1
    fun has(id: Int, view: Int) = id in kinds.indices && view in 0..4 && at[id][view] >= 0

    @Synchronized fun load(c: Context) {
        if (count > 0) return
        val b = c.assets.open("poses.bin").use { it.readBytes() }; var i = 4
        fun u() = b[i++].toInt() and 255
        val n = (u() shl 8) or u(); val k = ByteArray(n); var o = 0
        val places = Array(n) { q -> k[q] = b[i++]; val mask = u(); IntArray(5) { v -> if (mask shr v and 1 == 0) -1 else { val l = (u() shl 24) or (u() shl 16) or (u() shl 8) or u(); o += l; o - l } } }
        for (p in places) for (v in 0..4) if (p[v] >= 0) p[v] += i
        data = b; at = places; kinds = k
    }

    @Synchronized fun path(id: Int, view: Int): Path? {
        if (!has(id, view)) return null
        return made.getOrPut(id * 8 + view) {
            val out = Path(); var i = at[id][view]
            fun v(): Int { var r = 0; var s = 0; while (true) { val b = data[i++].toInt(); r = r or ((b and 127) shl s); if (b >= 0) return r; s += 7 } }
            fun z(): Int { val q = v(); return (q ushr 1) xor -(q and 1) }
            repeat(v()) { val n = v(); var x = 0; var y = 0; val p = FloatArray(n * 2) { k -> if (k and 1 == 0) { x += z(); x / 2f } else { y += z(); y / 2f } }; line(out, p) }
            out
        }
    }

    /** A soft curve through all points, but corners stay corners. */
    private fun line(out: Path, p: FloatArray) {
        val n = p.size / 2; if (n < 2) return
        val closed = n > 3 && p[0] == p[n * 2 - 2] && p[1] == p[n * 2 - 1]; out.moveTo(p[0], p[1])
        val t = FloatArray(4)
        // the way the line runs at point i, coming in and going out
        fun tangent(i: Int) {
            val a = if (i > 0) i - 1 else if (closed) n - 2 else -1; val b = if (i < n - 1) i + 1 else if (closed) 1 else -1
            var ix = 0f; var iy = 0f; var ox = 0f; var oy = 0f
            if (a >= 0) { ix = p[i * 2] - p[a * 2]; iy = p[i * 2 + 1] - p[a * 2 + 1]; val l = max(hypot(ix, iy), 1e-4f); ix /= l; iy /= l }
            if (b >= 0) { ox = p[b * 2] - p[i * 2]; oy = p[b * 2 + 1] - p[i * 2 + 1]; val l = max(hypot(ox, oy), 1e-4f); ox /= l; oy /= l }
            if (a < 0) { ix = ox; iy = oy }; if (b < 0) { ox = ix; oy = iy }
            if (ix * ox + iy * oy > .55f) { val mx = ix + ox; val my = iy + oy; val l = max(hypot(mx, my), 1e-4f); ix = mx / l; iy = my / l; ox = ix; oy = iy }
            t[0] = ix; t[1] = iy; t[2] = ox; t[3] = oy
        }
        tangent(0); var sx = t[2]; var sy = t[3]
        for (i in 1 until n) {
            val ax = p[i * 2 - 2]; val ay = p[i * 2 - 1]; val bx = p[i * 2]; val by = p[i * 2 + 1]; val k = min(hypot(bx - ax, by - ay) / 3, 60f); tangent(i)
            out.cubicTo(ax + sx * k, ay + sy * k, bx - t[0] * k, by - t[1] * k, bx, by); sx = t[2]; sy = t[3]
        }
    }
}
