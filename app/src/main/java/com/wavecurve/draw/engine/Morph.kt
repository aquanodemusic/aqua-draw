package com.wavecurve.draw.engine

import android.graphics.Bitmap
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * A second pen that acts on what the first one paints. [pen] is a copy with settings of its own, [much] says how strong
 * its effect is (0..1), and [wide] how broad it is, compared with the first.
 */
class Mate(val pen: Brush, var much: Float = .6f, var wide: Float = 1f) {
    /** How two pens can be mixed. */
    enum class Way {
        /** The first pen gets the texture and the outline of the second. */
        LOOK,
        /** The second one goes over the fresh paint and carries it along. */
        DRAG,
        /** The fresh paint is bent. */
        BEND,
        /** A filter for everything the first pen paints. */
        TURN
    }
    val way get() = when (pen.tip) { Tip.SMUDGE, Tip.MIX -> Way.DRAG; Tip.WARP -> Way.BEND; Tip.BLUR, Tip.ENHANCE, Tip.FILTER -> Way.TURN; else -> Way.LOOK }
    /** A filter works on all of the paint, so there is no width to choose. */
    val sized get() = way != Way.TURN

    fun toJson(): JSONObject = JSONObject().put("id", pen.id).put("much", much.toDouble()).put("wide", wide.toDouble()).put("pen", pen.toJson())

    companion object {
        const val SLIM = .25f; const val BROAD = 3f
        private val pens by lazy { Brush.all(1f).associateBy { it.id } }
        /** A pen as it is set now, ready to be the second one. */
        fun with(b: Brush, much: Float = .6f, wide: Float = 1f) = Mate(b.twin().apply { mate = null; runs = 0f }, much, wide)
        fun of(o: JSONObject): Mate? {
            val b = pens[o.optString("id")]?.takeIf { it.joins } ?: return null; val pen = b.twin(); o.optJSONObject("pen")?.let(pen::fromJson); pen.mate = null; pen.runs = 0f
            return Mate(pen, o.optDouble("much", .6).toFloat().coerceIn(0f, 1f), o.optDouble("wide", 1.0).toFloat().coerceIn(SLIM, BROAD))
        }
    }
}

/**
 * Paints one stroke with two pens. The first paints on a sheet of its own, the second works on that, and only what
 * comes out of it is laid over the drawing: nothing that was there before gets smeared, bent or filtered.
 */
internal class Morph(private val doc: Document) {
    private class Sheet {
        val doc = Document(java.io.File("/"), ""); val engine = StrokeEngine(doc); var layer = Layer(1, "")
        fun clear() { layer = Layer(1, ""); doc.layers.clear(); doc.layers.add(layer) }
        fun at(k: Long): Bitmap? = layer.tiles[k]?.bmp
    }
    private class Kept(val key: Long, val before: Bitmap?) { val bmp: Bitmap = Px.bitmap(TS, TS).apply { setHasMipMap(true) } }
    private class Desk { val base = IntArray(TS * TS); val out = IntArray(TS * TS); val src = IntArray(TS * TS); val more = IntArray(TS * TS) }

    private val one = Sheet(); private val two = Sheet(); private var warp: Warp? = null
    private lateinit var layer: Layer; private lateinit var mate: Mate; private lateinit var pen: Brush
    private var way = Mate.Way.LOOK; private var much = 0f; private var erase = false; private var mode = PenBlend.NORMAL
    private var guard: Guard? = null; private var shaped = false
    private var turns = Turn.NONE; private var size = 1f; private var inkA = 0; private var inkB = 0; private var inkC = 0
    private val kept = HashMap<Long, Kept>()
    private val news = LinkedHashMap<Long, IntArray>()   // what the first pen has just changed
    private val due = LinkedHashMap<Long, IntArray>()    // what has to be laid over the drawing again
    private val moved = HashSet<Long>()                  // where the second pen has been
    private val trail = ArrayDeque<FloatArray>(); private var far = 0f; private var lag = 0f; private var started = false; private var px = 0f; private var py = 0f; private var time = 0f
    private var turn: Filtering? = null; private var tone: Tone? = null; private var pad = 0; private var relief = false

    val tipX get() = one.engine.tipX
    val tipY get() = one.engine.tipY
    fun width(p: Float) = one.engine.width(p)
    /** Something painted is still waiting to be shown. */
    val pending get() = due.isNotEmpty()
    /** Told about every piece of a tile that has been laid over the drawing: left, top, right, bottom. */
    var heard: ((Long, Int, Int, Int, Int) -> Unit)? = null

    init {
        one.engine.heard = { k, l, t, r, b -> add(news, k, l, t, r, b) }
        two.engine.heard = { k, l, t, r, b -> moved.add(k); add(due, k, l, t, r, b) }
    }

    private fun add(to: HashMap<Long, IntArray>, k: Long, l: Int, t: Int, r: Int, b: Int) {
        val d = to.getOrPut(k) { intArrayOf(TS, TS, 0, 0) }; d[0] = min(d[0], l); d[1] = min(d[1], t); d[2] = max(d[2], r); d[3] = max(d[3], b)
    }

    fun begin(l: Layer, b: Brush, argb: Int, erase: Boolean, turns: List<Turn>, level: Float, again: Boolean) {
        val m = b.mate!!; mate = m; way = m.way; much = m.much.coerceIn(0f, 1f); layer = l; this.erase = erase; mode = if (erase) PenBlend.NORMAL else b.blend; this.turns = turns
        guard = Guard(doc, l).takeIf { it.on }; shaped = guard?.alpha == true
        clear(); one.clear(); two.clear()
        val c = Px.premul(argb or (0xFF shl 24)); inkA = c and 255; inkB = c ushr 8 and 255; inkC = c ushr 16 and 255
        one.engine.begin(one.layer, b.twin().apply { mate = null; blend = PenBlend.NORMAL }, argb, false, turns, level, again = again)
        val q = m.pen.twin(); pen = q; q.mate = null; q.blend = PenBlend.NORMAL; q.pressureOpacity = false; q.curve.set(*b.curve.get()); q.size = (b.size * m.wide).coerceIn(1f, q.maxSize); size = q.size
        turn = null; tone = null; pad = 0; relief = q.tip == Tip.CRINKLE; warp = null
        when (way) {
            Mate.Way.LOOK -> { q.opacity = 1f; if (relief) q.crinkle = min(q.crinkle * 2.5f, 5f); two.engine.origin = null; two.engine.steady = false; two.engine.begin(two.layer, q, argb, false, turns, level, again = again) }
            Mate.Way.DRAG -> {
                // the finger passes every place dozens of times, so little is enough: from a slight pull to trails longer than the pen is wide
                if (q.tip == Tip.SMUDGE) { val z = 1.6f * much.pow(2.2f); q.opacity = z / (1 + z) / .99f; q.softness = .5f } else q.opacity = .4f * much * much
                q.amount = 1f; two.engine.origin = one::at; two.engine.steady = true; two.engine.begin(two.layer, q, argb, false, turns, again = again)
                // it keeps some distance, so that the paint lies there before it comes; leaves that still unfold have to be finished first
                lag = if (b.tip == Tip.PALM || b.tip == Tip.SHAPE) Float.MAX_VALUE else (b.size + q.size) * .45f
            }
            Mate.Way.BEND -> { q.opacity = if (Warp.mode(q) == Warp.Mode.PUSH) much * .8f else much; warp = Warp(two.doc).apply { origin = one::at; heard = { k, l, t, r, b -> moved.add(k); add(due, k, l, t, r, b) } } }
            Mate.Way.TURN -> {
                when (q.tip) {
                    Tip.BLUR -> turn = Filtering(Fx.SOFT, floatArrayOf((much * b.size * .16f).coerceIn(.6f, 80f)))
                    Tip.FILTER -> turn = q.filter.copy()
                    else -> { val up = if (q.amount >= .5f) 1 else -1; tone = when (q.form) { 0 -> Tone(hue = up * much * 180); 1 -> Tone(saturation = up * much); else -> Tone(brightness = up * much * .7f) } }
                }
                pad = turn?.pad ?: 0
            }
        }
    }

    private fun clear() { kept.clear(); news.clear(); due.clear(); moved.clear(); trail.clear(); far = 0f; started = false; time = 0f }

    fun point(x: Float, y: Float, p: Float, tilt: Float) {
        one.engine.point(x, y, p, tilt)
        when (way) {
            Mate.Way.LOOK -> two.engine.point(x, y, p, tilt)
            Mate.Way.DRAG -> { if (trail.isNotEmpty() || started) far += hypot(x - px, y - py); trail.addLast(floatArrayOf(x, y, p, tilt, far)) }
            Mate.Way.BEND -> bend(x, y, p)
            Mate.Way.TURN -> {}
        }
        px = x; py = y; started = true
    }

    private fun bend(x: Float, y: Float, p: Float) {
        val w = warp!!; if (!started) { w.begin(two.layer, pen, turns, x, y, p, 0); return }
        if (!w.restless) { w.move(x, y, p); return }
        // growing and twirling take time: here that is the way the pen has gone
        val long = hypot(x - px, y - py); val n = ceil(long / (size * .05f)).toInt().coerceIn(1, 60)
        for (i in 1..n) { w.move(px + (x - px) * i / n, py + (y - py) * i / n, p); time += long / n / size * 1000; w.tick(time.toLong()) }
    }

    fun flush(): Boolean { step(false); return settle(false) }

    /** Both pens go on with their work. */
    private fun step(last: Boolean) {
        news.clear(); if (last) one.engine.end() else one.engine.flush()
        when (way) {
            Mate.Way.LOOK -> { if (last) two.engine.end() else two.engine.flush() }
            Mate.Way.DRAG -> {
                if (news.isNotEmpty()) two.engine.renew(news)
                while (trail.isNotEmpty() && (last || far - trail.first()[4] >= lag)) { val q = trail.removeFirst(); two.engine.point(q[0], q[1], q[2], q[3]) }
                if (last) two.engine.end() else two.engine.flush()
            }
            Mate.Way.BEND -> { val w = warp!!; for ((k, d) in news) w.renew(k, d); if (last) w.end() else w.flush() }
            Mate.Way.TURN -> if (pad > 0) { spill(); return }
        }
        for ((k, d) in news) add(due, k, d[0], d[1], d[2], d[3])
    }

    /** A filter that looks around, or lets paint flow, also changes what lies next to the fresh paint. */
    private fun spill() {
        for ((k, d) in news) {
            val x0 = keyX(k) * TS + d[0] - pad; val y0 = keyY(k) * TS + d[1] - pad; val x1 = keyX(k) * TS + d[2] + pad; val y1 = keyY(k) * TS + d[3] + pad
            for (ty in (y0 shr TS_SHIFT)..((y1 - 1) shr TS_SHIFT)) for (tx in (x0 shr TS_SHIFT)..((x1 - 1) shr TS_SHIFT)) add(due, tileKey(tx, ty), max(0, x0 - tx * TS), max(0, y0 - ty * TS), min(TS, x1 - tx * TS), min(TS, y1 - ty * TS))
        }
    }

    /** Lays what came out over the drawing. What one frame has no time for follows with the next, longest waiting first. */
    private fun settle(all: Boolean): Boolean {
        if (due.isEmpty()) return false
        val until = System.nanoTime() + 11_000_000L; val batch = max(4, Runtime.getRuntime().availableProcessors() * 2)
        do {
            val todo = ArrayList<Pair<Kept, IntArray>>()
            for (k in due.keys.take(batch)) { val d = due.remove(k)!!; todo.add((tile(k) ?: continue) to d) }
            val each = java.util.stream.IntStream.range(0, todo.size); (if (todo.size > 1) each.parallel() else each).forEach { lay(todo[it].first, todo[it].second) }
            for ((w, d) in todo) { layer.touch(w.key); heard?.invoke(w.key, d[0], d[1], d[2], d[3]) }
        } while (due.isNotEmpty() && (all || System.nanoTime() < until))
        return true
    }

    private fun tile(k: Long): Kept? {
        kept[k]?.let { return it }
        if (guard?.shut(k) == true) return null
        val before = doc.pixels(layer, k); if (before == null && (shaped || erase)) return null
        if (way != Mate.Way.TURN && one.at(k) == null && (way == Mate.Way.LOOK || two.at(k) == null)) return null
        val w = Kept(k, before); val a = desk.get()!!.base; read(before, a); Px.write(w.bmp, a)
        kept[k] = w; layer.setBitmap(k, w.bmp); return w
    }

    private fun read(b: Bitmap?, to: IntArray) { if (b != null) Px.read(b, to) else java.util.Arrays.fill(to, 0) }

    private fun lay(w: Kept, d: IntArray) {
        val q = desk.get()!!; val k = w.key; read(w.before, q.base); Px.read(w.bmp, q.out); val src = q.src; val more = q.more; val m = Math.round(much * 256)
        when (way) {
            Mate.Way.LOOK -> { read(one.at(k), src); read(two.at(k), more); for (y in d[1] until d[3]) for (i in y * TS + d[0] until y * TS + d[2]) src[i] = if (relief) emboss(src[i], more[i], m) else look(src[i], more[i], m) }
            Mate.Way.DRAG, Mate.Way.BEND -> read(if (k in moved) two.at(k) else one.at(k), src)
            Mate.Way.TURN -> {
                val f = turn; val t = tone; read(one.at(k), src)
                if (f != null) { f.tile(k, more, one::at); if (pen.tip == Tip.BLUR) System.arraycopy(more, 0, src, 0, TS * TS) else for (y in d[1] until d[3]) for (i in y * TS + d[0] until y * TS + d[2]) src[i] = Guard.lerp(src[i], more[i], min(255, m)) }
                else if (t != null) { var last = 0; var to = 0; for (y in d[1] until d[3]) for (i in y * TS + d[0] until y * TS + d[2]) { val p = src[i]; if (p ushr 24 == 0) continue; if (p != last) { last = p; to = Px.premul(t.of(Px.toArgb(p) and 0xFFFFFF), p ushr 24) }; src[i] = to } }
            }
        }
        for (y in d[1] until d[3]) for (i in y * TS + d[0] until y * TS + d[2]) q.out[i] = on(q.base[i], src[i])
        guard?.limit(k, q.base, q.out, d[0], d[1], d[2], d[3], false)
        Px.write(w.bmp, q.out)
    }

    /** Paint [p] of the first pen with the texture of [q]: where the second one leaves gaps it fades, and its light and shade are added. */
    private fun look(p: Int, q: Int, m: Int): Int {
        val a = p ushr 24; if (a == 0) return 0
        val f = q ushr 24; val na = (a * (65280 - m * (255 - f)) + 32640) / 65280; if (na <= 0) return 0
        fun ch(s: Int, ink: Int): Int { val c = ((p ushr s and 255) * 255 + a / 2) / a; val by = if (f < 8) 0 else (((q ushr s and 255) * 255 + f / 2) / f - ink) * m shr 8; return ((c + by).coerceIn(0, 255) * na + 127) / 255 }
        return na shl 24 or (ch(16, inkC) shl 16) or (ch(8, inkB) shl 8) or ch(0, inkA)
    }

    /** The bumps of paper consist of nothing but light and shade. */
    private fun emboss(p: Int, q: Int, m: Int): Int {
        val a = p ushr 24; if (a == 0) return 0; val f = (q ushr 24) * m shr 8
        fun ch(s: Int) = min(a, ((p ushr s and 255) * (255 - f) + (q ushr s and 255) * m / 256 * a + 127) / 255)
        return a shl 24 or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Lays the finished paint [s] over the pixel [b], the way the first pen is set. */
    private fun on(b: Int, s: Int): Int {
        val a = s ushr 24; if (a == 0) return b
        val ba = b ushr 24; val inv = 255 - a
        if (erase) return ((ba * inv + 127) / 255 shl 24) or (((b ushr 16 and 255) * inv + 127) / 255 shl 16) or (((b ushr 8 and 255) * inv + 127) / 255 shl 8) or ((b and 255) * inv + 127) / 255
        if (shaped || mode == PenBlend.INSIDE) {
            if (ba == 0 || mode == PenBlend.BEHIND) return b
            fun ch(q: Int): Int { val p = b ushr q and 255; val c = min(255, ((s ushr q and 255) * 255 + a / 2) / a); return min(ba, (mode.mix(min(255, (p * 255 + ba / 2) / ba), c) * ba / 255 * a + p * inv + 127) / 255) }
            return (ba shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        if (mode == PenBlend.BEHIND) {
            val z = 255 - ba; val na = min(255, ba + (a * z + 127) / 255); fun ch(q: Int) = min(na, (b ushr q and 255) + ((s ushr q and 255) * z + 127) / 255)
            return (na shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        if (ba == 0) return s
        val na = min(255, a + (ba * inv + 127) / 255)
        if (mode == PenBlend.NORMAL) {
            fun ch(q: Int) = min(na, (s ushr q and 255) + ((b ushr q and 255) * inv + 127) / 255)
            return (na shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        fun ch(q: Int): Int {
            val p = b ushr q and 255; val c = min(255, ((s ushr q and 255) * 255 + a / 2) / a)
            return min(na, (((255 - ba) * c + ba * mode.mix(min(255, (p * 255 + ba / 2) / ba), c)) * a / 255 + p * inv + 127) / 255)
        }
        return (na shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    fun end(): Edit? {
        step(true); settle(true)
        val old = HashMap<Long, Bitmap?>(); val all = kept.values.toList(); val same = BooleanArray(all.size); val blank = BooleanArray(all.size)
        val each = java.util.stream.IntStream.range(0, all.size); (if (all.size > 4) each.parallel() else each).forEach { n -> val q = desk.get()!!; read(all[n].before, q.base); Px.read(all[n].bmp, q.out); same[n] = q.out.contentEquals(q.base); if (erase) blank[n] = q.out.all { it == 0 } }
        for ((n, w) in all.withIndex()) { if (same[n]) layer.setBitmap(w.key, w.before) else { old[w.key] = w.before; if (blank[n]) layer.setBitmap(w.key, null) } }
        drop(); return if (old.isEmpty()) null else TileEdit(layer, old)
    }

    fun cancel() { one.engine.cancel(); two.engine.cancel(); for ((k, w) in kept) layer.setBitmap(k, w.before); drop() }

    private fun drop() { clear(); one.clear(); two.clear(); warp = null }

    private companion object { val desk = object : ThreadLocal<Desk>() { override fun initialValue() = Desk() } }
}
