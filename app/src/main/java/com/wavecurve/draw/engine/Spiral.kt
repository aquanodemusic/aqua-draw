package com.wavecurve.draw.engine

import android.graphics.Path
import org.json.JSONObject
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** An outline as x and y in turn. [corners]: its points are the ends of straight sides. [press]: how hard the pen was pressed at each point, if it was drawn by hand. */
class Outline(val pts: FloatArray, val closed: Boolean, val corners: Boolean, val press: FloatArray? = null) {
    val n get() = pts.size / 2
    val cx: Float; val cy: Float
    init { var x = 0f; var y = 0f; for (i in 0 until n) { x += pts[i * 2]; y += pts[i * 2 + 1] }; cx = x / max(1, n); cy = y / max(1, n) }
    /** How far its points are from the middle, on average. */
    val size get() = spread(pts)

    fun path(p: FloatArray = pts, close: Boolean = closed) = Path().apply { moveTo(p[0], p[1]); for (i in 1 until p.size / 2) lineTo(p[i * 2], p[i * 2 + 1]); if (close) close() }

    /** Points along [p], which is this outline or a copy of it, about [step] apart, with the pressure of the pen there. */
    fun walk(p: FloatArray, step: Float, even: Float, out: (Float, Float, Float) -> Unit) {
        val n = p.size / 2; val last = if (closed) n else n - 1; fun firm(i: Int) = press?.get(i % n) ?: even
        out(p[0], p[1], firm(0)); var rest = 0f
        for (i in 0 until last) {
            val j = (i + 1) % n; val dx = p[j * 2] - p[i * 2]; val dy = p[j * 2 + 1] - p[i * 2 + 1]; val l = hypot(dx, dy)
            // corners stay sharp, but the many points of a curve that has become small do not all count
            if (!corners && i < last - 1) { rest += l; if (rest < step) continue; rest = 0f }
            val m = ceil(l / step).toInt().coerceIn(1, 4000); for (k in 1..m) { val t = k / m.toFloat(); out(p[i * 2] + dx * t, p[i * 2 + 1] + dy * t, firm(i) + (firm(j) - firm(i)) * t) }
        }
        // a little over the seam, so that it closes like the rest
        if (closed && n > 1) { val dx = p[2] - p[0]; val dy = p[3] - p[1]; val l = hypot(dx, dy).coerceAtLeast(.01f); val o = min(l, step); out(p[0] + dx / l * o, p[1] + dy / l * o, firm(0)) }
    }

    companion object {
        fun spread(p: FloatArray): Float { val n = p.size / 2; var x = 0f; var y = 0f; for (i in 0 until n) { x += p[i * 2]; y += p[i * 2 + 1] }; x /= n; y /= n; var s = 0f; for (i in 0 until n) s += hypot(p[i * 2] - x, p[i * 2 + 1] - y); return s / n }

        /** What was drawn by hand, as x, y and pressure in turn. It counts as closed if its ends lie close together. */
        fun drawn(t: List<Float>): Outline? {
            val n = t.size / 3; if (n < 2) return null; var len = 0f; for (i in 1 until n) len += hypot(t[i * 3] - t[i * 3 - 3], t[i * 3 + 1] - t[i * 3 - 2]); if (len < 2f) return null
            var x0 = 1e9f; var x1 = -1e9f; var y0 = 1e9f; var y1 = -1e9f; for (i in 0 until n) { x0 = min(x0, t[i * 3]); x1 = max(x1, t[i * 3]); y0 = min(y0, t[i * 3 + 1]); y1 = max(y1, t[i * 3 + 1]) }
            val gap = hypot(t[n * 3 - 3] - t[0], t[n * 3 - 2] - t[1]); val shut = gap < hypot(x1 - x0, y1 - y0) * .18f && len > gap * 5
            // evenly spaced, so that every part of it counts the same
            val all = if (shut) len + gap else len; val m = (all / 2.5f).toInt().coerceIn(12, 700); val o = FloatArray(m * 2); val f = FloatArray(m); var i = 1; var at = 0f
            fun x(k: Int) = t[(k % n) * 3]
            fun y(k: Int) = t[(k % n) * 3 + 1]
            fun p(k: Int) = t[(k % n) * 3 + 2]
            val most = if (shut) n else n - 1; var seg = hypot(x(1) - x(0), y(1) - y(0))
            for (k in 0 until m) { val want = all * k / (if (shut) m else m - 1); while (i < most && at + seg < want) { at += seg; i++; seg = hypot(x(i) - x(i - 1), y(i) - y(i - 1)) }; val q = if (seg > 0) ((want - at) / seg).coerceIn(0f, 1f) else 0f; o[k * 2] = x(i - 1) + (x(i) - x(i - 1)) * q; o[k * 2 + 1] = y(i - 1) + (y(i) - y(i - 1)) * q; f[k] = p(i - 1) + (p(i) - p(i - 1)) * q }
            return Outline(o, shut, false, f)
        }
    }
}

/**
 * Repeats whatever is drawn inside itself, again and again: every copy is turned a little further and a little smaller,
 * or its corners slide along the sides of the copy before. The colors run from the first copy to the last.
 */
class Spiral {
    /** What a stroke becomes: it stays as it was drawn, or it spans a figure. */
    enum class Form { OFF, FREE, RECTANGLE, POLYGON, STAR, CIRCLE }
    enum class Way { SPIN, SLIDE }
    enum class Look { LINES, FILL, BOTH }

    var form = Form.OFF; var way = Way.SLIDE; var look = Look.LINES
    var corners = 6; var copies = 24
    /** How far each copy is turned against the one before, in degrees; and the size of the last one, 1 being that of the first. */
    var turn = 6f; var last = .15f
    /** How far the corners slide along their sides, as a part of them. */
    var step = .10f
    /** Lines along the corners of all copies; lines that get thinner; and copies that wander to a point of their own. */
    /** How round the corners are, 1 being as round as they can get; and how soft the first and the last copy are, in pixels. */
    var round = 0f; var blur = 0f; var blurEnd = 0f
    var join = false; var thin = false; var aims = false
    var x = 0f; var y = 0f
    var first = 0xFF12B5D8.toInt(); var end = 0xFFE0489A.toInt()

    val on get() = form != Form.OFF
    val figure get() = form.ordinal > Form.FREE.ordinal

    /** The figure that is spanned from one point to another; [upright]: how far the paper is turned, in degrees. */
    fun figure(ax: Float, ay: Float, bx: Float, by: Float, upright: Float = 0f): Outline {
        val g = Math.toRadians(upright.toDouble()).toFloat()
        if (form == Form.RECTANGLE) {
            // from corner to corner, as one sees it on the screen; almost square becomes square
            val c = cos(g); val s = sin(g); var u = (bx - ax) * c - (by - ay) * s; var v = (bx - ax) * s + (by - ay) * c; if (abs(abs(u) - abs(v)) < max(abs(u), abs(v)) * .06f) { val l = (abs(u) + abs(v)) / 2; u = if (u < 0) -l else l; v = if (v < 0) -l else l }
            return Outline(floatArrayOf(ax, ay, ax + u * c, ay - u * s, ax + u * c + v * s, ay - u * s + v * c, ax + v * s, ay + v * c), true, true)
        }
        // from the middle to a corner; close to upright or level it snaps
        val r = hypot(bx - ax, by - ay); val every = 15f; var t = Math.toDegrees(atan2(by - ay, bx - ax).toDouble()).toFloat() + upright; val to = Math.round(t / every) * every; if (abs(t - to) < 3f) t = to; val a = Math.toRadians((t - upright).toDouble()).toFloat()
        if (form == Form.CIRCLE) { val n = 180; return Outline(FloatArray(n * 2) { val w = a + 2 * PI.toFloat() * (it / 2) / n; if (it % 2 == 0) ax + r * cos(w) else ay + r * sin(w) }, true, false) }
        val star = form == Form.STAR; val m = if (star) corners * 2 else corners; val inner = if (corners < 5) .38f else .5f
        return Outline(FloatArray(m * 2) { val i = it / 2; val w = a + 2 * PI.toFloat() * i / m; val k = if (star && i % 2 == 1) r * inner else r; if (it % 2 == 0) ax + k * cos(w) else ay + k * sin(w) }, true, true)
    }

    /** The outline and all its copies, one after the other. They end early once they are smaller than [least]. */
    fun all(o: Outline, least: Float = 1.2f): List<FloatArray> {
        val out = ArrayList<FloatArray>(copies + 1); out.add(o.pts); val whole = max(.001f, o.size); val n = o.n; var now = o.pts
        if (way == Way.SPIN || !o.closed) {
            // a line that is open has no sides to slide along, so it is turned as a circle would be
            val t = abs(step); val each = if (way == Way.SPIN) turn else Math.toDegrees(atan2(step, 1 - t).toDouble()).toFloat(); val to = if (way == Way.SPIN) max(.02f, last) else hypot(1 - t, t).pow(copies)
            val px = if (aims) x else o.cx; val py = if (aims) y else o.cy
            for (k in 1..copies) { val s = to.pow(k / copies.toFloat()); if (whole * s < least) break; val w = Math.toRadians((each * k).toDouble()).toFloat(); val c = cos(w) * s; val q = sin(w) * s; out.add(FloatArray(n * 2) { val dx = o.pts[it / 2 * 2] - px; val dy = o.pts[it / 2 * 2 + 1] - py; if (it % 2 == 0) px + dx * c - dy * q else py + dx * q + dy * c }) }
            return out
        }
        // on a curve a quarter of the way round stands for the next corner
        val ahead = if (o.corners) 1 else max(1, n / 4); val t = abs(step).coerceIn(.004f, .5f); val way = if (step < 0) -ahead else ahead
        for (k in 1..copies) { val a = now; val b = FloatArray(n * 2) { val i = it / 2; val j = ((i + way) % n + n) % n; a[i * 2 + it % 2] * (1 - t) + a[j * 2 + it % 2] * t }; if (Outline.spread(b) < least) break; out.add(b); now = b }
        if (aims) for (k in 1 until out.size) { val m = 1 - Outline.spread(out[k]) / whole; val dx = (x - o.cx) * m; val dy = (y - o.cy) * m; val p = out[k]; for (i in p.indices) p[i] += if (i % 2 == 0) dx else dy }
        return out
    }

    /** Rounds the corners of [p]. Every corner turns into [ARC] + 1 points, an arc that begins and ends the same way along both of its sides. */
    private fun soft(p: FloatArray): FloatArray {
        val n = p.size / 2; val out = FloatArray(n * (ARC + 1) * 2)
        for (i in 0 until n) {
            val a = (i + n - 1) % n; val b = (i + 1) % n; val x = p[i * 2]; val y = p[i * 2 + 1]; val ax = p[a * 2] - x; val ay = p[a * 2 + 1] - y; val bx = p[b * 2] - x; val by = p[b * 2 + 1] - y
            val la = max(1e-4f, hypot(ax, ay)); val lb = max(1e-4f, hypot(bx, by)); val d = round * .5f * min(la, lb); val x0 = x + ax / la * d; val y0 = y + ay / la * d; val x1 = x + bx / lb * d; val y1 = y + by / lb * d
            // this weight makes it part of a circle
            val w = sqrt(((1 - (ax * bx + ay * by) / (la * lb)) / 2).coerceIn(0f, 1f))
            for (k in 0..ARC) { val t = k / ARC.toFloat(); val u = (1 - t) * (1 - t); val v = 2 * w * t * (1 - t); val q = t * t; val s = u + v + q; val j = (i * (ARC + 1) + k) * 2; out[j] = (x0 * u + x * v + x1 * q) / s; out[j + 1] = (y0 * u + y * v + y1 * q) / s }
        }
        return out
    }

    /** The copies as they are painted. [o] is the first of them, and [joints] are the points that are joined from copy to copy. */
    class Copies(val o: Outline, val all: List<FloatArray>, val joints: IntArray)

    fun copies(o: Outline, least: Float = 1.2f): Copies {
        val all = all(o, least); if (round < .01f || !figure || !o.corners) return Copies(o, all, joints(o))
        val r = all.map { soft(it) }; return Copies(Outline(r[0], true, false), r, IntArray(o.n) { it * (ARC + 1) + ARC / 2 })
    }

    /** How soft a copy is, 0 for the first and 1 for the last. */
    fun haze(t: Float) = (blur + (blurEnd - blur) * t).let { if (it < .5f) 0f else it }

    /** Which points of an outline are joined from copy to copy. */
    fun joints(o: Outline): IntArray = if (o.corners) IntArray(o.n) { it } else if (!o.closed) intArrayOf(0, o.n - 1) else IntArray(8) { it * o.n / 8 }

    /** The color of a copy, 0 for the first and 1 for the last: mixed the way eyes do, so that nothing turns gray or dark on the way. */
    fun color(t: Float): Int {
        val a = lab(first); val b = lab(end); val u = t.coerceIn(0f, 1f); val m = FloatArray(3) { a[it] + (b[it] - a[it]) * u }
        // halfway between opposite colors lies gray: give back most of the strength both of them have
        val have = hypot(m[1], m[2]); val want = hypot(a[1], a[2]) * (1 - u) + hypot(b[1], b[2]) * u; if (have > .004f) { val k = 1 + (min(want / have, 2.6f) - 1) * .75f; m[1] *= k; m[2] *= k }
        return rgb(m)
    }

    /** Something new, as long as it stays pretty. */
    fun surprise(q: Random) {
        fun r(a: Float, b: Float) = a + (b - a) * q.nextFloat()
        if (form == Form.OFF || q.nextFloat() < .75f) form = arrayOf(Form.RECTANGLE, Form.POLYGON, Form.POLYGON, Form.POLYGON, Form.STAR)[q.nextInt(5)]
        corners = 3 + q.nextInt(8); way = if (q.nextFloat() < .55f) Way.SLIDE else Way.SPIN; look = Look.entries[intArrayOf(0, 0, 0, 1, 2)[q.nextInt(5)]]; val side = if (q.nextBoolean()) 1 else -1
        copies = r(12f, 56f).toInt(); step = r(.04f, .16f) * side; turn = r(2f, 11f) * side; last = if (q.nextFloat() < .6f) r(.03f, .15f) else r(.3f, .6f); join = q.nextFloat() < .25f; thin = q.nextFloat() < .3f
        round = if (q.nextFloat() < .4f) r(.2f, 1f) else 0f; blur = 0f; blurEnd = 0f; if (q.nextFloat() < .3f) { if (q.nextBoolean()) blur = r(6f, 24f) else blurEnd = r(4f, 16f) }
        val p = PAIRS[q.nextInt(PAIRS.size)]; val turned = q.nextBoolean(); first = (if (turned) p[1] else p[0]) or OPAQUE; end = (if (turned) p[0] else p[1]) or OPAQUE
    }

    fun toJson(): JSONObject = JSONObject().put("form", form.name).put("way", way.name).put("look", look.name).put("corners", corners).put("copies", copies).put("turn", turn.toDouble()).put("last", last.toDouble()).put("step", step.toDouble())
        .put("round", round.toDouble()).put("blur", blur.toDouble()).put("blurEnd", blurEnd.toDouble()).put("join", join).put("thin", thin).put("aims", aims).put("x", x.toDouble()).put("y", y.toDouble()).put("first", first).put("end", end)

    fun fromJson(o: JSONObject) {
        form = Form.entries.find { it.name == o.optString("form") } ?: Form.OFF; way = Way.entries.find { it.name == o.optString("way") } ?: Way.SLIDE; look = Look.entries.find { it.name == o.optString("look") } ?: Look.LINES
        corners = o.optInt("corners", 6).coerceIn(3, 12); copies = o.optInt("copies", 24).coerceIn(1, MOST); fun f(n: String, d: Float) = o.optDouble(n, d.toDouble()).toFloat()
        turn = f("turn", 6f).coerceIn(-45f, 45f); last = f("last", .15f).coerceIn(.02f, 3f); step = f("step", .1f).coerceIn(-.5f, .5f); round = f("round", 0f).coerceIn(0f, 1f); blur = f("blur", 0f).coerceIn(0f, SOFT); blurEnd = f("blurEnd", 0f).coerceIn(0f, SOFT); join = o.optBoolean("join"); thin = o.optBoolean("thin"); aims = o.optBoolean("aims"); x = f("x", 0f); y = f("y", 0f); first = o.optInt("first", first); end = o.optInt("end", end)
    }

    companion object {
        const val MOST = 100; const val SOFT = 60f; private const val ARC = 16; private const val OPAQUE = 0xFF shl 24
        /** Colors that look good on the way from one to the other. */
        val PAIRS = arrayOf(intArrayOf(0x12B5D8, 0xE0489A), intArrayOf(0x0A7FB0, 0xA8F05A), intArrayOf(0x5B2BB5, 0x25E0D0), intArrayOf(0xFF7A3C, 0x7A2BC0), intArrayOf(0x0B4F8A, 0x7DF3F0), intArrayOf(0xFFC23C, 0xE8386E), intArrayOf(0x0E7A5A, 0xF2E24A), intArrayOf(0x243B9E, 0xFF9BC0))
        private fun flat(v: Int): Float { val c = v / 255f; return if (c <= .04045f) c / 12.92f else ((c + .055f) / 1.055f).pow(2.4f) }
        private fun bent(v: Float): Int { val c = v.coerceIn(0f, 1f); return ((if (c <= .0031308f) c * 12.92f else 1.055f * c.pow(1 / 2.4f) - .055f) * 255 + .5f).toInt() }
        private fun lab(c: Int): FloatArray { val r = flat(c shr 16 and 255); val g = flat(c shr 8 and 255); val b = flat(c and 255); val l = cbrt(.4122215f * r + .5363325f * g + .0514460f * b); val m = cbrt(.2119035f * r + .6806995f * g + .1073970f * b); val s = cbrt(.0883025f * r + .2817188f * g + .6299787f * b)
            return floatArrayOf(.2104543f * l + .7936178f * m - .0040720f * s, 1.9779985f * l - 2.4285922f * m + .4505937f * s, .0259040f * l + .7827718f * m - .8086758f * s) }
        private fun rgb(q: FloatArray): Int { val l = (q[0] + .3963378f * q[1] + .2158038f * q[2]).pow3(); val m = (q[0] - .1055613f * q[1] - .0638542f * q[2]).pow3(); val s = (q[0] - .0894842f * q[1] - 1.2914855f * q[2]).pow3()
            return OPAQUE or (bent(4.0767417f * l - 3.3077116f * m + .2309699f * s) shl 16) or (bent(-1.2684380f * l + 2.6097574f * m - .3413194f * s) shl 8) or bent(-.0041961f * l - .7034186f * m + 1.7076147f * s) }
        private fun Float.pow3() = this * this * this
    }
}

/** Paints an outline and all its copies with a pen, a few at a time, as one step that can be undone. */
class Unfolding(private val doc: Document, private val layer: Layer, private val spiral: Spiral, drawn: Outline, private val brush: Brush, private val ink: Int, private val even: Float, private val turns: List<Turn>, private val level: Float, private val engine: StrokeEngine, begun: TileEdit?) {
    private val set = spiral.copies(drawn, max(1.2f, brush.size * .3f)); private val o = set.o; private val all = set.all; private val haze = Haze(doc); private var filled = 0; private var at = if (begun == null) -1 else 1; private var edit = begun
    val left get() = all.size - at
    val done get() = at >= all.size
    private fun t(k: Int) = k / max(1, all.size - 1).toFloat()
    private fun add(e: Edit?) { val n = e as? TileEdit ?: return; val was = edit; if (was == null) edit = n else was.join(n) }

    /** One more copy. */
    fun next() {
        if (done) return
        // soft areas take a while, so they come one by one
        if (at < 0 && spiral.look != Spiral.Look.LINES && (spiral.blur >= .5f || spiral.blurEnd >= .5f) && filled < all.size) { val k = filled++; val p = Path(); for (m in matrices()) p.addPath(o.path(all[k], true), m); add(haze.area(layer, p, spiral.color(t(k)), max(.6f, spiral.haze(t(k))))); return }
        if (at < 0) { areas(); at = 0; if (spiral.look == Spiral.Look.FILL) at = all.size; return }
        val k = at++; val size = brush.size; if (spiral.thin) brush.size = size * (1 - .8f * t(k))
        val soft = spiral.haze(t(k)); val to = if (soft > 0f) Layer(-1, "") else layer
        engine.begin(to, brush, if (spiral.look == Spiral.Look.BOTH) ink else spiral.color(t(k)), false, turns, level)
        o.walk(all[k], (brush.size * brush.curve(even) * .05f).coerceIn(1f, 10f), even) { x, y, p -> engine.point(x, y, p, 0f) }
        val e = engine.end(); add(if (soft > 0f) haze.strokes(layer, to, soft) else e); brush.size = size
    }

    /** What lies under the lines: the areas of the copies, and the lines that join their corners. */
    private fun areas() {
        val areas = spiral.look != Spiral.Look.LINES; val fills = areas && filled == 0; if (!fills && !spiral.join) return
        val r = android.graphics.RectF(); val b = android.graphics.RectF(); val wide = max(.8f, brush.size * brush.curve(even) * .6f); val paths = all.map { o.path(it, true) }; for (p in paths) for (m in matrices()) { val q = Path(p); q.transform(m); q.computeBounds(b, true); r.union(b) }; r.inset(-wide, -wide)
        val pen = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeCap = android.graphics.Paint.Cap.ROUND; strokeWidth = wide }; val sel = doc.selection; val joints = set.joints; val most = max(spiral.blur, spiral.blurEnd); r.inset(-most * 2, -most * 2); val see = (brush.opacity * 255).toInt().coerceIn(1, 255)
        add(Render.stamp(doc, layer, android.graphics.Matrix(), r) { c -> c.save(); if (sel != null) { if (sel.inverse) c.clipOutPath(sel.outline) else c.clipPath(sel.outline) }
            for (m in matrices()) { c.save(); c.concat(m)
                if (fills) { pen.style = android.graphics.Paint.Style.FILL; for ((k, p) in paths.withIndex()) { pen.color = spiral.color(t(k)); c.drawPath(p, pen) } }
                if (spiral.join) { pen.style = android.graphics.Paint.Style.STROKE; for (k in 1 until all.size) { pen.color = if (areas) ink else spiral.color(t(k)); pen.alpha = see; val soft = spiral.haze(t(k)); pen.strokeWidth = wide * (if (spiral.thin) 1 - .8f * t(k) else 1f) + soft * .5f; pen.maskFilter = if (soft > 0f) android.graphics.BlurMaskFilter(soft, android.graphics.BlurMaskFilter.Blur.NORMAL) else null; for (j in joints) c.drawLine(all[k - 1][j * 2], all[k - 1][j * 2 + 1], all[k][j * 2], all[k][j * 2 + 1], pen) } }
                c.restore() }
            c.restore() })
    }
    private fun matrices() = turns.map { t -> android.graphics.Matrix().apply { val ox = t.x(0f, 0f); val oy = t.y(0f, 0f); setValues(floatArrayOf(t.a, t.b, ox, t.c, t.d, oy, 0f, 0f, 1f)) } }

    fun result(): Edit? = edit
}
