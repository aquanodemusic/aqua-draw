package com.wavecurve.draw.engine

import android.graphics.Bitmap
import com.wavecurve.draw.ui.Lch
import java.util.Random
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Paints one stroke at a time into a layer.
 *
 * The stroke is first collected as a coverage mask per tile and only then blended over the untouched
 * original pixels. Overlaps inside one stroke therefore never get darker, edges are antialiased
 * analytically, and cancelling is just "put the old bitmaps back".
 */
class StrokeEngine(private val doc: Document) {

    private class Work(val tx: Int, val ty: Int, val before: Bitmap?, masked: Boolean) {
        /** What the stroke is blended over: the untouched tile, or a snapshot if this one was put away meanwhile. */
        var base = before
        var mask = if (masked) Pool.floats() else EMPTY
        val bmp: Bitmap = Px.bitmap(TS, TS).apply { setHasMipMap(true) }
        /** Pixels that take the place of paint: softened ones, or a reflection. */
        var blur: IntArray? = null
        /** The smudge finger works on these directly. */
        var own: IntArray? = null
        /** Light and dark of pens whose prints differ in tone, and how far to the front they are. */
        var tone: FloatArray? = null; var high: FloatArray? = null
        /** What the water shows of the stroke, and its tones. */
        var echo: FloatArray? = null; var echoTone: FloatArray? = null
        /** The whole tile is covered at least this firmly; anything lighter changes nothing any more. */
        var full = 0f
        var asleep = false; var used = 0
        var l = TS; var t = TS; var r = 0; var b = 0
        var touched = false
        fun dirty(x0: Int, y0: Int, x1: Int, y1: Int) {
            if (x0 < l) l = x0; if (y0 < t) t = y0; if (x1 > r) r = x1; if (y1 > b) b = y1
        }
        fun release() {
            if (!asleep && mask !== EMPTY) Pool.give(mask)
            blur?.let { Pool.give(it) }; own?.let { Pool.give(it) }; for (a in listOf(tone, high, echo, echoTone)) if (a != null) Pool.give(a)
            mask = EMPTY; blur = null; own = null; tone = null; high = null; echo = null; echoTone = null
        }
    }

    /** One tile's share of a print, in its own pixels. */
    private class Part(val w: Work, val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    /**
     * Runs [body] for every tile a rectangle touches, side by side when there is much to do. Tiles that are already
     * covered as firmly as [need] are left out. [body] tells whether anything changed.
     */
    private inline fun each(gx0: Int, gy0: Int, gx1: Int, gy1: Int, need: Float = 2f, crossinline body: (w: Work, ox: Int, oy: Int, lx0: Int, ly0: Int, lx1: Int, ly1: Int) -> Boolean) {
        if (gx1 <= gx0 || gy1 <= gy0) return
        val parts = ArrayList<Part>()
        for (ty in (gy0 shr TS_SHIFT)..((gy1 - 1) shr TS_SHIFT)) for (tx in (gx0 shr TS_SHIFT)..((gx1 - 1) shr TS_SHIFT)) {
            val w = workFor(tx, ty) ?: continue; if (w.full >= need) continue
            val ox = tx * TS; val oy = ty * TS
            parts.add(Part(w, max(gx0 - ox, 0), max(gy0 - oy, 0), min(gx1 - ox, TS), min(gy1 - oy, TS)))
        }
        spread(parts.size, (gx1 - gx0).toLong() * (gy1 - gy0) > 60_000L) { n -> val q = parts[n]; if (body(q.w, q.w.tx * TS, q.w.ty * TS, q.x0, q.y0, q.x1, q.y1)) q.w.dirty(q.x0, q.y0, q.x1, q.y1) }
    }

    private inline fun spread(n: Int, wide: Boolean, crossinline f: (Int) -> Unit) {
        if (n > 1 && wide) java.util.stream.IntStream.range(0, n).parallel().forEach { f(it) } else for (i in 0 until n) f(i)
    }

    private val work = HashMap<Long, Work>()
    private val skip = HashSet<Long>()
    private lateinit var layer: Layer
    private lateinit var brush: Brush
    private var erase = false
    private var opacity = 1f
    private var cRB = 0; private var cAG = 0
    private var blend = PenBlend.NORMAL
    private var guard: Guard? = null; private var shaped = false   // the selection, and layers that keep their outline
    private var nibC = 1f; private var nibS = 0f
    private var dirX = 0f; private var dirY = 0f
    private var held = arrayOfNulls<FloatArray>(1); private var heldSize = IntArray(1)   // paint carried by the smudge finger
    private var turns = Turn.NONE
    private var level = Float.NaN   // the waterline
    private val shades = IntArray(256)   // the pen color from dark to light, for prints that differ in tone
    private val dice = Random(1); private var strokes = 0L; private var count = 0
    private val clouds = Clouds(); private val palm = Palm(); private val glow = Dabs.Glow()
    private val lasso = Lasso(); private val knots = ArrayList<FloatArray>(); private var prints = emptyList<Sprite>()
    /** From where the clone pen takes its picture: so far right and down of the place it paints. */
    var shiftX = 0; var shiftY = 0
    /** What the filter pen brings to light, if not a filter of its own: another state of the whole layer. */
    var reveal: Map<Long, Bitmap>? = null
    private var trail = 0f; private var barkAt = 0f   // how long the trunk is so far, and which part of the bark it shows
    private var blockAt = 0f; private var blockLong = 0f   // where the next block of concrete begins, and how long it will be
    private var clock = 0; private var awake = 200    // how many tiles may keep their masks
    private var blurRadius = 1
    private var broad = false; private var ragged = 1f
    private var crisp = 7f   // how steeply the edge of a puddle rises

    // quadratic path through the midpoints of the incoming points
    private var n = 0
    private var x0 = 0f; private var y0 = 0f; private var p0 = 0f
    private var x1 = 0f; private var y1 = 0f; private var p1 = 0f
    private var lastX = 0f; private var lastY = 0f; private var lastP = 0f
    private var tilt = 0f
    private var left = 0f
    private var drawn = false

    var active = false; private set

    // ---------------------------------------------------------------- two pens in one

    private var morph: Morph? = null; private var mixed = false   // a stroke that a second pen takes part in
    /** For the second pen: the fresh paint it works on, told tile by tile, instead of its own layer. */
    internal var origin: ((Long) -> Bitmap?)? = null
    /** Works with full strength however lightly the pen touches the paper. */
    internal var steady = false
    /** Told about every piece of a tile that changes: left, top, right, bottom. */
    internal var heard: ((Long, Int, Int, Int, Int) -> Unit)? = null
    /** Something painted is still waiting to be shown. */
    val pending get() = active && (if (mixed) morph!!.pending else flows && flow!!.pending)

    private var flow: Puddle? = null; private var flows = false   // watercolor that runs
    /** The paint gets all the time it wants, and [end] stops it where it is. Else it dries at once in the end. */
    internal var patient = false
    /** The pen has left the paper, and only the paint goes on. */
    fun lift() { if (flows && active) flow!!.lift() }
    /** Call after the edit of a flowing stroke has been recorded. */
    fun settled() { flow?.settled() }

    /** The paint below has got more. Whatever has been carried around already stays where it is, and the new paint comes on top. */
    internal fun renew(news: Map<Long, IntArray>) {
        skip.clear(); val from = origin ?: return
        for ((k, d) in news) {
            val w = work[k] ?: continue; val own = w.own ?: continue; val b = from(k) ?: continue; val q = scratch.get()!!; val was = q.base; val now = q.out; Px.read(b, now)
            val old = w.base; if (old != null) Px.read(old, was) else java.util.Arrays.fill(was, 0)
            for (y in d[1] until d[3]) for (i in y * TS + d[0] until y * TS + d[2]) if (was[i] != now[i]) own[i] = again(own[i], was[i], now[i])
            Px.write(old ?: Px.bitmap(TS, TS).also { w.base = it }, now); w.dirty(d[0], d[1], d[2], d[3])
        }
    }

    /** [was] has become [now]. The same for [o], which had moved on in the meantime. */
    private fun again(o: Int, was: Int, now: Int): Int {
        if (o == was) return now
        val a = was ushr 24; val b = now ushr 24; val keep = if (b <= a) (if (a == 255) 255 - min(255, Px.diff(was, now) * 2) else 255) else (255 - b) * 255 / (255 - a)
        fun ch(s: Int) = (now ushr s and 255) + ((o ushr s and 255) - (was ushr s and 255)) * keep / 255
        val na = ch(24).coerceIn(0, 255); return na shl 24 or (ch(16).coerceIn(0, na) shl 16) or (ch(8).coerceIn(0, na) shl 8) or ch(0).coerceIn(0, na)
    }

    /** With [paints], even an eraser leaves paint: that is how it makes holes in a gradient. */
    /** [again]: the same stroke once more, with the same dice. */
    fun begin(l: Layer, b: Brush, argb: Int, forceErase: Boolean = false, turns: List<Turn> = Turn.NONE, level: Float = Float.NaN, paints: Boolean = false, again: Boolean = false) {
        flows = b.liquid && !forceErase && !paints; if (flows) { mixed = false; active = true; (flow ?: Puddle(doc).also { flow = it }).begin(l, b, argb, turns, level, again); return }
        mixed = b.mate != null && b.mixes && !paints; if (mixed) { active = true; (morph ?: Morph(doc).also { morph = it }).also { it.heard = heard }.begin(l, b, argb, forceErase, turns, level, again); return }
        this.level = if (level.isNaN()) level else Math.round(level).toFloat()
        this.turns = if (b.tip == Tip.MIRROR) Turn.NONE else turns; if (!again) strokes++; dice.setSeed(strokes * 7919 + salt); count = 0; trail = 0f; clock = 0
        layer = l; brush = b; erase = (b.erases || forceErase) && !paints; opacity = b.opacity
        val c = Px.premul(argb or (0xFF shl 24))
        cRB = c and 0xFF00FF; cAG = (c ushr 8) and 0xFF00FF
        blurRadius = (1 + b.amount * 17f).toInt(); crisp = (b.size * .32f * b.softness).coerceIn(2f, 18f); broad = b.size > 260f; ragged = min(1f, 70f / max(1f, b.size * .5f * b.softness))
        blend = if (erase) PenBlend.NORMAL else b.blend
        val angle = b.amount * Math.PI; nibC = Math.cos(angle).toFloat(); nibS = -Math.sin(angle).toFloat()
        dirX = 0f; dirY = 0f; held = arrayOfNulls(turns.size); heldSize = IntArray(turns.size)
        guard = Guard(doc, l).takeIf { it.on }; shaped = guard?.alpha == true
        val arrays = 1 + (if (b.tip.toned) 2 else 0) + (if (level.isNaN()) 0 else 2)
        awake = (Runtime.getRuntime().maxMemory() * .4 / (TS * TS * 4L * arrays)).toInt().coerceIn(48, 2000); if (limit > 0) awake = limit
        if (b.tip.stamps) Sprite.prepare(b.tip, b.size)
        prints = b.stamp?.let { Stamps.of(it) } ?: emptyList(); if (b.tip == Tip.SHAPE) lasso.begin(); knots.clear()
        if (b.tip == Tip.CRUST) scrapAt = (Fields.hash(argb, 7, 7) and 4095) / 4.0
        when { b.tip == Tip.STAMP -> stampShades(argb, b.stamp!!); b.tip == Tip.CLOUD -> { cloudShades(argb); clouds.begin(dice, Math.round(b.amount * 5).coerceIn(0, 5), b.softness) }; b.tip == Tip.BARK -> { barkShades(argb); barkAt = dice.nextFloat() * 512 }; b.tip == Tip.GLOSS -> glossShades(argb); b.tip == Tip.LEAVES -> mixShades(argb, 1.15f, 26f); b.tip == Tip.PALM -> { leafShades(argb); palm.begin(dice, Math.round(b.amount * 2), b.size, b.softness) }; b.tip == Tip.WATER -> mixShades(argb, .7f, 21f); b.tip == Tip.HAIR -> { hairShades(argb); barkAt = dice.nextFloat() * 512 }; b.tip == Tip.VEIL -> barkAt = dice.nextFloat() * 512; b.tip == Tip.WINDOWS -> paneShades(argb); b.tip == Tip.SPARK || b.tip == Tip.BUBBLE -> filmShades(argb); b.tip == Tip.OIL -> { oilShades(argb); barkAt = dice.nextFloat() * 512 }; b.tip == Tip.CONCRETE -> { stoneShades(argb); blockAt = 0f; blockLong = b.size * (1.05f + .95f * dice.nextFloat()) }; b.tip == Tip.IRON -> { ironShades(argb); blockAt = 0f; blockLong = b.size * (1.2f + 1.1f * dice.nextFloat()) }; b.tip == Tip.CUMULUS -> billowShades(argb); b.tip == Tip.CROWN -> crownShades(argb); b.tip == Tip.FRUIT -> fruitShades(argb); b.tip == Tip.GLOW -> { glowShades(argb); glow.begin(shades, b.amount) }; b.tip == Tip.VINE -> mixShades(argb, 1.2f, 26f); b.tip.varied -> mixShades(argb, 1f) }
        n = 0; left = 0f; drawn = false; tilt = 0f; active = true
        work.clear(); skip.clear()
    }

    /** Adds a point in canvas coordinates. [tilt] is 0 for an upright pen, 1 for one lying flat. */
    fun point(x: Float, y: Float, p: Float, tilt: Float) {
        if (mixed) { morph!!.point(x, y, p, tilt); return }; if (flows) { flow!!.point(x, y, p, tilt); return }
        this.tilt = if (n == 0) tilt else this.tilt + (tilt - this.tilt) * 0.2f
        when (n) {
            0 -> { x0 = x; y0 = y; p0 = p; lastX = x; lastY = y; lastP = p; n = 1; return }
            1 -> {
                if (hypot(x - x0, y - y0) < 0.05f) { p0 = max(p0, p); lastP = p0; return }
                x1 = x; y1 = y; p1 = p; n = 2
                line((x0 + x) / 2, (y0 + y) / 2, (p0 + p) / 2)
                return
            }
        }
        // very wide pens need no points a hair apart
        if (hypot(x - x1, y - y1) < max(0.05f, brush.size * brush.curve(p) * (if (brush.tip == Tip.GLOSS || brush.tip == Tip.BARK) .022f else .006f) - .3f)) { p1 = p; return }
        val mx = (x1 + x) / 2; val my = (y1 + y) / 2; val mp = (p1 + p) / 2
        quad(x1, y1, p1, mx, my, mp)
        x0 = x1; y0 = y1; p0 = p1; x1 = x; y1 = y; p1 = p
    }

    /** End of what has been painted so far; the view draws a preview from here to the pen. */
    val tipX: Float get() = if (mixed) morph!!.tipX else if (flows) flow!!.tipX else lastX
    val tipY: Float get() = if (mixed) morph!!.tipY else if (flows) flow!!.tipY else lastY

    fun width(p: Float): Float = if (mixed) morph!!.width(p) else if (flows) flow!!.width(p) else max(radius(p) * 2, 0.6f)

    private fun radius(p: Float): Float {
        var r = brush.size * 0.5f * brush.curve(p)
        if (brush.tip == Tip.LEAD) r *= 1f + 4f * tilt * tilt
        if (brush.tip.grainy) r *= 1f + (if (brush.tip == Tip.GRAIN) 5f else 1.5f) * tilt * tilt
        return max(r, 0.3f)
    }

    private fun alpha(p: Float): Float {
        if (steady) return 1f
        if (brush.tip == Tip.BRISTLE) return p   // how firmly the hairs reach the paper
        if (brush.tip == Tip.WATER || brush.tip == Tip.CRINKLE) return 1f    // the mask holds the depth of the puddle instead
        if (brush.tip.grainy || brush.tip.reworks) {
            // here pressure is part of how the tool works, not a matter of opacity
            var a = brush.opacityFloor + (1 - brush.opacityFloor) * p
            if (brush.tip == Tip.GRAIN) a *= 1f - 0.45f * tilt
            return a
        }
        return brush.alphaAt(p)
    }

    private fun quad(cx: Float, cy: Float, cp: Float, ex: Float, ey: Float, ep: Float) {
        val sx = lastX; val sy = lastY; val sp = lastP
        val len = hypot(cx - sx, cy - sy) + hypot(ex - cx, ey - cy)
        // more pieces where the curve bends, fewer on straight runs
        val bend = hypot(sx - 2 * cx + ex, sy - 2 * cy + ey)
        val steps = max(ceil(sqrt(bend * 2f)), ceil(len / max(4f, radius(cp)))).toInt().coerceIn(1, 200)
        for (i in 1..steps) {
            val t = i / steps.toFloat(); val u = 1 - t
            line(u * u * sx + 2 * u * t * cx + t * t * ex, u * u * sy + 2 * u * t * cy + t * t * ey,
                u * u * sp + 2 * u * t * cp + t * t * ep)
        }
    }

    private fun line(x: Float, y: Float, p: Float) {
        drawn = true
        if (brush.tip.stamps) {
            val dx = x - lastX; val dy = y - lastY; val len = hypot(dx, dy)
            var d = left
            while (d <= len) {
                val f = if (len > 0) d / len else 0f
                val q = lastP + (p - lastP) * f
                val r = radius(q)
                val sx = lastX + dx * f; val sy = lastY + dy * f
                if (brush.tip == Tip.SMUDGE && !erase) smudge(sx, sy, r, alpha(q))
                else if (brush.tip == Tip.MIX && !erase) knead(sx, sy, r, alpha(q), if (len > 0) dx / len else 1f, if (len > 0) dy / len else 0f)
                else if (brush.tip == Tip.GLOW) spray(sx, sy, r, .068f * alpha(q))
                else if (brush.tip == Tip.BLUR || brush.tip == Tip.SPRAY) spray(sx, sy, r, (if (brush.tip == Tip.BLUR) 0.16f else if (brush.pressureOpacity) 0.075f else 0.045f) * alpha(q))
                else print(sx, sy, r, alpha(q), if (len > 0) dx / len else 1f, if (len > 0) dy / len else 0f)
                d += max(1f, r * when (brush.tip) { Tip.STAMP -> 2 * brush.stamp!!.spacing * Math.pow(2.5, 1.0 - 2 * brush.amount).toFloat(); Tip.MIX -> .10f; Tip.SMUDGE -> .08f; Tip.CLOUD -> clouds.spacing; Tip.SPATTER -> .16f; Tip.SCATTER -> .36f; Tip.VINE -> .30f; Tip.GRASS -> .15f; Tip.RIPPLE -> .12f; Tip.WISP -> .22f; Tip.LEAVES -> .46f; Tip.SPARK -> .42f; Tip.BUBBLE -> .34f; Tip.DRIP -> .30f; Tip.WINDOWS -> PITCH; Tip.CUMULUS -> .34f; Tip.CROWN -> .30f; Tip.FRUIT -> .62f; Tip.LINER -> .40f; Tip.SPRINKLE -> .14f; Tip.STAIN -> .12f; Tip.SPLASH -> .34f; Tip.GLOW -> .07f; else -> .14f })
            }
            left = d - len
        } else if (brush.tip == Tip.SHAPE) {
            if (lasso.n == 0) lasso.add(lastX, lastY); lasso.add(x, y)
        } else if (brush.tip == Tip.WEB) {
            if (hypot(x - lastX, y - lastY) < max(1.5f, brush.size * .03f)) return
            web(x, y, p)
        } else if (brush.tip == Tip.BARK) {
            if (hypot(x - lastX, y - lastY) < max(1.5f, radius(p) * .05f)) return
            bark(lastX, lastY, radius(lastP), x, y, radius(p), if (trail == 0f) 1 else 0)
        } else if (brush.tip == Tip.PALM) {
            if (hypot(x - lastX, y - lastY) < max(1.5f, brush.size * .012f)) return
            if (palm.empty) palm.grow(lastX, lastY, radius(lastP)); palm.grow(x, y, radius(p))
        } else if (brush.tip == Tip.GLOSS) {
            for (t in turns) gloss(t.x(lastX, lastY), t.y(lastX, lastY), radius(lastP), t.x(x, y), t.y(x, y), radius(p))
        } else if (brush.tip == Tip.HAIR || brush.tip == Tip.OIL || brush.tip == Tip.VEIL) {
            if (hypot(x - lastX, y - lastY) < max(.75f, radius(p) * .04f)) return
            sweep(lastX, lastY, radius(lastP), lastP, x, y, radius(p), p)
        } else if (brush.tip == Tip.BRISTLE) {
            // a hair's breadth is meaningless over tiny steps, so wait until there is a direction
            if (hypot(x - lastX, y - lastY) < 0.75f) return
            bristle(lastX, lastY, radius(lastP), alpha(lastP), x, y, radius(p), alpha(p))
        } else if (brush.tip == Tip.IRON) {
            if (hypot(x - lastX, y - lastY) < radius(p) * .05f) return
            sheets(x, y, radius(p))
        } else if (brush.tip == Tip.NET || brush.tip == Tip.SURF) {
            if (hypot(x - lastX, y - lastY) < radius(p) * .06f) return
            lace(lastX, lastY, radius(lastP), x, y, radius(p)); trail += hypot(x - lastX, y - lastY)
        } else if (brush.tip == Tip.CONCRETE) {
            if (hypot(x - lastX, y - lastY) < radius(p) * .08f) return
            if (brush.form == 1) blocks(x, y, radius(p)) else stone(lastX, lastY, radius(lastP), x, y, radius(p))
        } else {
            capsule(lastX, lastY, radius(lastP), alpha(lastP), x, y, radius(p), alpha(p))
        }
        lastX = x; lastY = y; lastP = p
    }

    private fun workFor(tx: Int, ty: Int): Work? {
        val k = tileKey(tx, ty)
        work[k]?.let { if (it.asleep) wake(it); return it }
        if (k in skip) return null
        if (guard?.shut(k) == true) { skip.add(k); return null }
        val from = origin; val before = if (from != null) from(k) else doc.pixels(layer, k)
        if (before == null) {
            if (shaped) { skip.add(k); return null }
            val near = brush.tip.reworks && !brush.tip.brings && brush.tip != Tip.ENHANCE && !erase && (-1..1).any { j -> (-1..1).any { i -> val q = tileKey(tx + i, ty + j); if (from != null) from(q) != null else layer.tiles.containsKey(q) } }
            if (erase || (brush.tip.reworks && !brush.tip.brings && !near)) { skip.add(k); return null }
        }
        val w = Work(tx, ty, before, !brush.tip.kneads || erase); val now = scratch.get()!!.base
        if (before != null) Px.read(before, now) else java.util.Arrays.fill(now, 0)
        Px.write(w.bmp, now); if (from != null && before != null) w.base = Px.bitmap(TS, TS).also { Px.write(it, now) }
        if (brush.tip.kneads && !erase) w.own = Pool.ints().also { System.arraycopy(now, 0, it, 0, TS * TS) }
        work[k] = w
        layer.setBitmap(k, w.bmp)
        return w
    }

    /** A stroke can run over more tiles than fit in memory. Those the pen left long ago keep only their finished pixels. */
    private fun rest() {
        val up = work.values.filter { !it.asleep }; if (up.size <= awake || brush.tip.kneads) return
        for (w in up.sortedBy { it.used }.take(up.size - awake * 3 / 4)) { if (w.used == clock) break; w.release(); w.asleep = true; w.full = 0f }
    }

    private fun wake(w: Work) {
        w.asleep = false; w.mask = Pool.floats(); w.used = clock
        w.base = Px.bitmap(TS, TS).also { val a = scratch.get()!!.base; Px.read(w.bmp, a); Px.write(it, a) }
    }

    /** Exactly the color of the pen, unless prints are to differ or the paint is thick enough for light and shade. */
    private fun stampShades(argb: Int, q: Stamp) {
        val c = Lch.of(argb)
        if (q.thick) ramp(0f to Lch(c.l * .38f, c.c * .8f, c.h), .25f to Lch(c.l * .62f, c.c * .95f, c.h), .5f to c, .75f to Lch(c.l + (1 - c.l) * .50f, c.c * .75f, c.h), 1f to Lch(c.l + (1 - c.l) * .85f, c.c * .4f, c.h))
        else if (q.vary > 0f) mixShades(argb, .9f, 22f) else java.util.Arrays.fill(shades, Px.premul(argb or (0xFF shl 24)))
    }

    /** From darker and cooler to lighter and warmer, the way real pigment varies. */
    private fun mixShades(argb: Int, amount: Float, hues: Float = 15f) {
        val c = Lch.of(argb); val toWarm = Math.IEEEremainder((95.0 - c.h), 360.0).toFloat()
        val swing = (toWarm / 30f).coerceIn(-1f, 1f) * hues * 2 * amount
        for (i in 0..255) {
            val t = i / 255f - .5f
            shades[i] = Px.premul(Lch((c.l + t * (if (hues > 25f && t > 0) .22f else .34f) * amount + (if (c.l < .15f) .05f * amount else 0f)).coerceIn(0f, 1f), c.c * (if (hues > 20f) 1.08f + .3f * t else 1 - .2f * kotlin.math.abs(t)), c.h + swing * t).argb())
        }
    }

    /** Fills [shades] from a few colors at places from 0 to 1, mixed evenly for the eye. */
    private fun ramp(vararg stops: Pair<Float, Lch>) {
        for (i in 0..255) {
            val t = i / 255f; var k = 0; while (k < stops.size - 2 && t > stops[k + 1].first) k++
            val (ta, a) = stops[k]; val (tb, b) = stops[k + 1]
            shades[i] = Px.premul(Lch.mix(a, b, ((t - ta) / (tb - ta)).coerceIn(0f, 1f)).argb())
        }
    }

    /** From the pen color in the shade of a cloud up to sunlit white. */
    private fun cloudShades(argb: Int) {
        val c = Lch.of(argb); val pale = c.l > .93f && c.c < .03f; val white = Lch(.995f, .004f, c.h)
        if (Math.round(brush.amount * 5) == Clouds.SILVER) { if (pale) ramp(0f to Lch(.82f, .024f, 270f), .6f to Lch(.945f, .009f, 265f), 1f to white) else ramp(0f to Lch(c.l * .92f, c.c * .95f, c.h), .6f to Lch(c.l + (1 - c.l) * .55f, c.c * .5f, c.h), 1f to white) }
        else if (pale) ramp(0f to Lch(.875f, .026f, 240f), .6f to Lch(.972f, .008f, 235f), 1f to white)
        else ramp(0f to Lch(c.l * .88f, c.c, c.h), .6f to Lch(c.l + (1 - c.l) * .52f, c.c * .62f, c.h), 1f to white)
    }

    /** The hue of [c] on its way to [to], but never so far that it becomes another color. */
    private fun drift(c: Lch, to: Float, by: Float) = c.h + (Math.IEEEremainder((to - c.h).toDouble(), 360.0).toFloat() * by).coerceIn(-32f, 32f)

    /** Cool and deep where a leaf turns away, fresh and bright where the sun shines through. */
    private fun leafShades(argb: Int) {
        val c = Lch.of(argb); val tint = min(1f, c.c / .05f)
        ramp(0f to Lch(c.l * .44f, c.c * .42f, drift(c, 175f, .85f * tint)), .34f to Lch(c.l * .74f, c.c * .76f, drift(c, 170f, .38f * tint)), .64f to Lch(c.l, c.c, c.h), 1f to Lch(c.l + (1 - c.l) * .74f, c.c * .72f, drift(c, 112f, .90f * tint)))
    }

    private fun barkShades(argb: Int) {
        val c = Lch.of(argb); val l = max(c.l, .30f)
        if (Math.round(brush.amount * 2) != Bark.OLD) {
            // moss in the shade, sun on the other side
            fun drift(to: Float, by: Float) = drift(c, to, by)
            val tint = min(c.c, .11f); ramp(0f to Lch(l * .43f, tint * .50f, drift(130f, .60f)), .34f to Lch(l * .67f, tint * .85f, drift(120f, .22f)), .64f to Lch(l, c.c, c.h), 1f to Lch(l + (1 - l) * .66f, c.c * .85f, drift(92f, .45f))); return
        }
        ramp(0f to Lch(l * .50f, c.c * .70f, c.h), .36f to Lch(l * .78f, c.c * .95f, c.h), .64f to Lch(l, c.c, c.h), 1f to Lch(l + (1 - l) * .42f, c.c * .70f, c.h))
    }

    private fun glossShades(argb: Int) {
        val c = Lch.of(argb)
        ramp(0f to Lch(c.l * .48f, c.c * .8f, c.h), .42f to Lch(max(c.l, .13f), c.c, c.h), .75f to Lch(c.l + (1 - c.l) * .55f, c.c * .75f, c.h), 1f to Lch(1f, 0f, c.h))
    }

    /** Deep between the strands, clear where a lock turns to the light. */
    private fun hairShades(argb: Int) {
        val c = Lch.of(argb); ramp(0f to Lch(c.l * .50f, c.c * .86f, c.h + 9f), .30f to Lch(c.l * .80f, c.c, c.h + 4f), .52f to c, .74f to Lch(c.l + (1 - c.l) * .30f, c.c * .92f, c.h - 3f), 1f to Lch(c.l + (1 - c.l) * .78f, c.c * .45f, c.h - 6f))
    }

    /** From an empty room behind glass to a lit one. */
    private fun paneShades(argb: Int) {
        val c = Lch.of(argb); ramp(0f to Lch(c.l * .30f, c.c * .75f, c.h), .5f to Lch(c.l * .78f, c.c, c.h), .75f to c, 1f to Lch(c.l + (1 - c.l) * .82f, c.c * .40f, c.h))
    }

    /** Paint that is not quite mixed, with light on its ridges. */
    private fun oilShades(argb: Int) {
        val c = Lch.of(argb); ramp(0f to Lch(c.l * .58f, c.c * .92f, drift(c, 265f, .30f)), .36f to Lch(c.l * .88f, c.c, drift(c, 265f, .10f)), .54f to c, .76f to Lch(c.l + (1 - c.l) * .26f, c.c * .95f, drift(c, 95f, .12f)), 1f to Lch(c.l + (1 - c.l) * .74f, c.c * .45f, drift(c, 95f, .22f)))
    }

    private fun stoneShades(argb: Int) {
        val c = Lch.of(argb); ramp(0f to Lch(c.l * .30f, c.c * .8f, c.h), .32f to Lch(c.l * .74f, c.c, c.h), .55f to c, 1f to Lch(c.l + (1 - c.l) * .62f, c.c * .6f, c.h))
    }

    /** Rust in the valleys, whatever the color of the paint, and light on the ridges. */
    private fun ironShades(argb: Int) {
        val c = Lch.of(argb); val brown = c.h > 20f && c.h < 95f && c.c > .025f; val h = if (brown) c.h else 48f; val rust = if (brown) max(c.c * 1.1f, .06f) else .075f
        ramp(0f to Lch(c.l * .26f, rust * .40f, h), .22f to Lch(c.l * .48f, rust * .85f, h), .40f to Lch(c.l * .72f, rust, h + 3f), .50f to Lch(c.l * .87f, if (brown) c.c else c.c * .45f, if (brown) c.h else c.h), .62f to c, 1f to Lch(c.l + (1 - c.l) * .55f, c.c * .55f, c.h))
    }

    /** From the shade below a cloud, a little bluer than the pen, to sunlit white. */
    private fun billowShades(argb: Int) {
        val c = Lch.of(argb); val pale = c.l > .93f && c.c < .03f
        if (pale) ramp(0f to Lch(.70f, .058f, 262f), .34f to Lch(.80f, .046f, 258f), .66f to Lch(.905f, .024f, 250f), 1f to Lch(.997f, .003f, 240f))
        else ramp(0f to Lch(c.l * .80f, c.c * 1.05f, drift(c, 265f, .2f)), .5f to c, .8f to Lch(c.l + (1 - c.l) * .6f, c.c * .55f, c.h), 1f to Lch(.995f, .006f, c.h))
    }
    /** From the cool dark inside a crown to leaves in the sun. */
    private fun crownShades(argb: Int) {
        val c = Lch.of(argb); val tint = min(1f, c.c / .05f)
        ramp(0f to Lch(c.l * .44f, c.c * .55f, drift(c, 195f, .8f * tint)), .34f to Lch(c.l * .72f, c.c * .84f, drift(c, 165f, .5f * tint)), .62f to c, 1f to Lch(c.l + (1 - c.l) * .46f, c.c * 1.02f, drift(c, 116f, .75f * tint)))
    }
    private fun fruitShades(argb: Int) { val c = Lch.of(argb); ramp(0f to Lch(c.l * .40f, c.c * .75f, c.h - 8f), .30f to Lch(c.l * .72f, c.c * .98f, c.h - 3f), .55f to c, .80f to Lch(c.l + (1 - c.l) * .42f, c.c * .75f, c.h + 6f), 1f to Lch(.995f, .01f, c.h)) }

    /** Lays something opaque over what this stroke has painted so far. [f] gets a point, counted from the middle, and tells its cover and its lightness. */
    private inline fun lay(x: Float, y: Float, rx: Float, ry: Float, a: Float, crossinline f: (Float, Float, FloatArray) -> Unit) {
        for (t in turns) { val cx = t.x(x, y); val cy = t.y(x, y); val e = if (t.plain) rx + 1 else max(rx, ry) + 1; val g = if (t.plain) ry + 1 else e; val c = t.dx(1f, 0f); val s = t.dy(1f, 0f); val h = t.hand
            each(floor(cx - e).toInt(), floor(cy - g).toInt(), ceil(cx + e).toInt(), ceil(cy + g).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
                val m = w.mask; val tones = w.tone ?: Pool.floats().also { w.tone = it }; val o = FloatArray(2)
                for (yy in ly0 until ly1) for (xx in lx0 until lx1) { val px = ox + xx + .5f - cx; val py = oy + yy + .5f - cy; f(px * c + py * s, (-px * s + py * c) * h, o); val k = o[0] * a; if (k <= .003f) continue; val i = yy * TS + xx; val now = m[i] + (1 - m[i]) * k; tones[i] += (o[1].coerceIn(0f, 1f) - tones[i]) * (k / now); m[i] = now }
                true } }
    }
    /** One print of an even color. It is laid upon what is there already if it is to [add], else only its darkest part counts. [f] tells its cover. */
    private inline fun dab(x: Float, y: Float, half: Float, a: Float, add: Boolean, crossinline f: (Float, Float) -> Float) {
        for (t in turns) { val cx = t.x(x, y); val cy = t.y(x, y); val c = t.dx(1f, 0f); val s = t.dy(1f, 0f); val h = t.hand
            each(floor(cx - half).toInt(), floor(cy - half).toInt(), ceil(cx + half).toInt(), ceil(cy + half).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
                val m = w.mask; for (yy in ly0 until ly1) for (xx in lx0 until lx1) { val px = ox + xx + .5f - cx; val py = oy + yy + .5f - cy; val k = f(px * c + py * s, (-px * s + py * c) * h) * a; if (k <= .002f) continue; val i = yy * TS + xx; if (add) m[i] += (1 - m[i]) * k else if (k > m[i]) m[i] = k }
                true } }
    }
    /** What stays on the paper of paint that has reached it. */
    private fun settled(m: Float, w: Work, i: Int): Float { val x = w.tx * TS + (i and 255) + .5f; val y = w.ty * TS + (i shr TS_SHIFT) + .5f; return when (brush.tip) { Tip.WASH -> Dabs.wash(m, x, y, 190f / max(24f, brush.size), brush.amount); Tip.CANVAS -> Dabs.canvas(m, x, y, brush.grainSize); Tip.TONE -> Krita.screen(m, x, y, brush); Tip.HATCH -> Krita.hatch(m, x, y, brush); else -> Dabs.lead(m, x, y) } }
    private fun blendGlow(w: Work, base: IntArray, out: IntArray) { for (y in w.t until w.b) for (i in y * TS + w.l until y * TS + w.r) { val m = max(w.mask[i], w.echo?.get(i) ?: 0f); if (m > 0f) out[i] = glow.on(base[i], glow.paint(m) * opacity, shaped) } }
    /** A leaf, or anything long and pointed: [ux], [uy] is where it points to. */
    private fun leafy(x: Float, y: Float, ux: Float, uy: Float, half: Float, tone: Float, a: Float) { if (half < .5f) return; val ex = half * (abs1(ux) + .5f * abs1(uy)); val ey = half * (abs1(uy) + .5f * abs1(ux)); lay(x, y, ex, ey, a) { px, py, o -> val p = (px * ux + py * uy) / half; val q = (py * ux - px * uy) / half; if (p < -1f || p > 1f) o[0] = 0f else { o[0] = (Coast.leaf(p, q) * half + .5f).coerceIn(0f, 1f); o[1] = tone + (if (q > 0f) -.05f else .05f) } } }
    /** A broad leaf of a vine with its veins: with [lobes] that of an ivy, else a leaflet of kudzu. */
    private fun broad(x: Float, y: Float, ux: Float, uy: Float, half: Float, tone: Float, a: Float, lobes: Boolean) { if (half < .5f) return; val e = half * 1.05f
        lay(x, y, e, e, a) { px, py, o -> val p = (px * ux + py * uy) / half; val q = (py * ux - px * uy) / half; val d = Coast.vine(p, q, lobes); o[0] = (d * half + .5f).coerceIn(0f, 1f)
            if (o[0] > 0f) { val vein = Coast.veins(p, q, lobes, 1.1f / half); o[1] = tone + (if (q > 0f) -.055f else .055f) + .07f * p - .10f * Weave.step(.14f, 0f, d) + .20f * vein } } }
    private fun abs1(v: Float) = kotlin.math.abs(v)
    /** A round fruit in the sun. */
    private fun ball(x: Float, y: Float, r: Float, tone: Float, a: Float) = lay(x, y, r, r, a) { px, py, o -> val u = px / r; val v = py / r; val l = hypot(u, v); o[0] = ((1 - l) * r + .5f).coerceIn(0f, 1f); if (o[0] > 0f) { val z = sqrt(max(0f, 1 - l * l)); val lit = (-.42f * u - .55f * v + .72f * z).coerceIn(0f, 1f); val back = Weave.step(.55f, 1f, l) * Weave.step(.1f, .9f, u * .5f + v * .8f) * .16f
        val spot = Weave.step(.30f, .16f, hypot((u + .36f) * 1.1f, (v + .40f) * 1.35f)); val b = .10f + .52f * lit + tone * .16f + back - .14f * Weave.step(.86f, 1f, l); o[1] = b + (1 - b) * spot * .92f } }

    private fun glowShades(argb: Int) { val c = Lch.of(argb); ramp(0f to c, .45f to Lch(c.l + (1 - c.l) * .48f, min(c.c * 1.05f, .26f), c.h), .8f to Lch(c.l + (1 - c.l) * .86f, c.c * .45f, c.h), 1f to Lch(1f, 0f, c.h)) }
    /** From the pen color to pure light. */
    private fun filmShades(argb: Int) { val c = Lch.of(argb); ramp(0f to c, .55f to Lch(c.l + (1 - c.l) * .45f, c.c * .8f, c.h), 1f to Lch(1f, 0f, c.h)) }

    /** One mark of the picture pens, repeated for every turn of the kaleidoscope. */
    private fun print(x: Float, y: Float, r: Float, a: Float, dx: Float, dy: Float) {
        fun roll() = dice.nextFloat()
        fun turnedSprite(s: Sprite, cx: Float, cy: Float, upX: Float, upY: Float, half: Float, alpha: Float, tone: Float, flip: Float = 1f, wet: Boolean = false) {
            for (t in turns) sprite(s, t.x(cx, cy), t.y(cx, cy), -t.dx(upY, -upX) * flip, -t.dy(upY, -upX) * flip, -t.dx(upX, upY), -t.dy(upX, upY), half, alpha, tone, wet)
        }
        when (brush.tip) {
            Tip.STAMP -> { val q = brush.stamp!!; val s = prints; val pick = roll(); val small = 1 - q.jitter * roll(); val w = roll() * 6.2832f; val far = q.scatter * 2 * r * sqrt(roll()); val turn = (roll() - .5f) * 6.2832f; val flip = if (roll() < .5f && q.mirror) -1f else 1f; val tone = .5f + (roll() - .5f) * q.vary; if (s.isEmpty()) return
                val lean = if (q.facing == Stamp.Facing.ANY) turn else if (q.facing == Stamp.Facing.UP) turn * .035f else 0f; val c = kotlin.math.cos(lean); val k = kotlin.math.sin(lean)
                // the side of the picture that is up
                val ax = if (q.facing == Stamp.Facing.WAY) dy else 0f; val ay = if (q.facing == Stamp.Facing.WAY) -dx else -1f
                turnedSprite(s[(pick * s.size).toInt().coerceAtMost(s.size - 1)], x + far * kotlin.math.cos(w), y + far * kotlin.math.sin(w), ax * c - ay * k, ax * k + ay * c, r * small, a * q.flow, tone, flip) }
            Tip.LINER -> { val way = .4f + (roll() - .5f) * .40f; val big = r * (1.12f + (roll() - .5f) * .20f); val rough = brush.amount
                dab(x, y, big, a, false) { px, py -> val d = hypot(px, py); if (d < big * .55f) 1f else { val w = kotlin.math.atan2(py, px); val e = Dabs.torn(w + way, rough) * big; val hair = Weave.at(Weave.fog, w * 60f, d * .05f); val k = (e - d) / (1f + big * .20f * rough * (.3f + 1.4f * hair)); k.coerceIn(0f, 1f) } } }
            Tip.SPRINKLE -> { val s = .35f + 1.6f * brush.amount; repeat((20 + 62 / (s * s + .25f)).toInt().coerceAtMost(140)) { val far = r * (if (roll() < .35f) roll() else sqrt(roll())) * (.72f + .33f * roll()); val w = roll() * 6.2832f; val big = r * .085f * s * (.5f + .75f * roll()); val soft = .25f + .75f * brush.softness; val e = max(big, .7f); val h = 1f - .18f * roll(); val k = a * (.11f + .14f * roll())
                dab(x + far * kotlin.math.cos(w), y + far * kotlin.math.sin(w), e + 1, k, true) { px, py -> val d = hypot(px, py * h); Weave.step(0f, 1f, ((e - d) / (e * soft + 1f) + .3f / e).coerceIn(0f, 1f)) } } }
            Tip.STAIN -> { val s = .35f + 1.3f * brush.amount; repeat(12) { val g = roll(); val far = r * (kotlin.math.abs(dice.nextGaussian().toFloat()) * .72f).let { if (it > 1f) roll() else it }; val w = roll() * 6.2832f; val big = max(1f, r * s * (.08f + .26f * g * g)); val e = .82f + .18f * roll(); val lean = roll() * 3.14f; val c = kotlin.math.cos(lean); val q = kotlin.math.sin(lean); val soft = brush.softness * (.6f + 1.6f * g * g); val k = a * (.03f + .05f * roll()) * (1.2f - .6f * far / r)
                // water leaves a slightly darker ring where it has dried
                dab(x + far * kotlin.math.cos(w), y + far * kotlin.math.sin(w) * .92f, big + 1, k, true) { px, py -> val d = hypot(px * c + py * q, (py * c - px * q) / e); val v = d / big; if (v > 1.1f) 0f else ((big - d) / (big * soft + 1f)).coerceIn(0f, 1f) * (.78f + .22f * Weave.step(.55f, .95f, v)) } } }
            Tip.SPLASH -> { val g = roll(); val big = r * (.62f + .36f * g); val w = roll() * 6.2832f; val o = (r - big) * sqrt(roll()) + r * .08f; val q = Dabs.Puddle(x + o * kotlin.math.cos(w), y + o * kotlin.math.sin(w), big, .80f + .20f * roll(), brush.softness, dice)
                dab(q.x, q.y, big * 1.17f, a * .86f, false) { px, py -> q.cover(px, py) }; dab(q.x, q.y, big * 1.17f, a * .10f, true) { px, py -> q.cover(px, py) }
                repeat((12 * brush.amount).toInt()) { q.drop(dice)?.let { p -> val s = max(.8f, big * (.028f + .026f * roll())); val c = kotlin.math.cos(p[2]); val u = kotlin.math.sin(p[2]); val e = .55f + .3f * roll(); dab(q.x + p[0], q.y + p[1], s * 1.2f + 1, a * (.5f + .5f * roll()), true) { px, py -> val d = hypot(px * u - py * c, (px * c + py * u) / e); ((s - d) / (s * .5f + .6f)).coerceIn(0f, 1f) } } } }
            Tip.SPATTER -> repeat((6 + r / 4.5f).toInt().coerceAtMost(if (r > 200) 110 else 44)) {
                val far = min(1.15f, kotlin.math.abs(dice.nextGaussian().toFloat()) * .42f) * r; val w = roll() * 6.2832f
                val big = roll(); val s = (.45f + big * big * big * 1.7f) * max(.8f, r / 48f)
                val px = x + far * kotlin.math.cos(w); val py = y + far * kotlin.math.sin(w)
                capsule(px, py, s, a * (.6f + .4f * roll()), px, py, s, a)
            }
            Tip.CLOUD -> clouds.step(x, y, r, a) { q ->
                for (t in turns) {
                    val cx = t.x(q.cx, q.cy); val cy = t.y(q.cx, q.cy); val ex = if (t.plain) q.rx * 1.6f else max(q.rx, q.ry) * 1.6f; val ey = if (t.plain) q.ry * 1.6f else ex
                    each(floor(cx - ex).toInt(), floor(cy - ey).toInt(), ceil(cx + ex).toInt(), ceil(cy + ey).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
                        clouds.paint(q, t, cx, cy, w.mask, w.tone ?: Pool.floats().also { w.tone = it }, w.high ?: Pool.floats().also { w.high = it }, ox, oy, lx0, ly0, lx1, ly1)
                        true
                    }
                }
            }
            Tip.SCATTER -> {
                val w = roll() * 6.2832f; val o = r * sqrt(roll()); val v = roll() * 6.2832f
                if (brush.form == 1) { if (roll() < .85f) { val lean = (roll() - .5f) * .9f; turnedSprite(Sprite.birds[dice.nextInt(3)], x + o * kotlin.math.cos(w), y + o * kotlin.math.sin(w) * .7f, kotlin.math.sin(lean), -kotlin.math.cos(lean), max(1.6f, r * (.07f + .13f * roll() * roll())), a * (.75f + .25f * roll()), .7f + .3f * roll()) }; return }
                val s = when (Math.round(brush.amount * 2)) { 0 -> Sprite.dot; 1 -> Sprite.heart; else -> Sprite.blossom }
                val upright = if (s === Sprite.heart) (roll() - .5f) * .8f - 1.5708f else v
                turnedSprite(s, x + o * kotlin.math.cos(w), y + o * kotlin.math.sin(w), kotlin.math.cos(upright), kotlin.math.sin(upright), r * (.10f + .24f * roll() * roll() + .04f), a * (.7f + .3f * roll()), roll())
            }
            Tip.GRASS -> {
                val lean = dice.nextGaussian().toFloat() * .2f + dx * .28f; val ux = kotlin.math.sin(lean); val uy = -kotlin.math.cos(lean); val half = r * (.45f + .7f * roll())
                val side = (roll() - .5f) * r * .35f
                turnedSprite(Sprite.blades[dice.nextInt(3)], x - dy * side + ux * half, y + dx * side + uy * half, ux, uy, half, a * (.55f + .45f * roll()), roll(), if (roll() < .5f) -1f else 1f)
            }
            Tip.LEAVES -> {
                // neighbors share a tone, as if the paint had still been wet; higher up it is sunnier
                fun one(far: Float, half: Float) {
                    val w = roll() * 6.2832f; val ox = far * kotlin.math.cos(w); val oy = far * kotlin.math.sin(w) * .85f; val v = roll() * 6.2832f; val px = x + ox; val py = y + oy; val k = 90f / max(r, 12f)
                    val patch = Grain.cloud[((py * k).toInt() and 511) * 512 + ((px * k).toInt() and 511)]
                    turnedSprite(Sprite.clumps[dice.nextInt(6)], px, py, kotlin.math.cos(v), kotlin.math.sin(v), half, a * (.80f + .2f * roll()), (patch * .85f + (roll() - .5f) * .55f - oy / r * .16f + .08f).coerceIn(0f, 1f), if (roll() < .5f) -1f else 1f, roll() < .8f)
                }
                one(r * .36f * roll(), r * (.52f + .28f * roll())); if (roll() < .7f) one(r * (.45f + .3f * roll()), r * (.28f + .18f * roll())); if (roll() < .7f) one(r * (.78f + .3f * roll()), r * (.09f + .15f * roll()))
            }
            Tip.VINE -> {
                // broad leaves that hold on along the line, and strands that hang down from them
                fun leaf(cx: Float, cy: Float, ux: Float, uy: Float, half: Float, light: Float) {
                    if (roll() < .55f) { broad(cx, cy, ux, uy, half, light, a, true); return }
                    // three leaflets on one stalk, the middle one in front
                    for (e in intArrayOf(-1, 1, 0)) { val w = e * (1.05f + .2f * roll()); val c = kotlin.math.cos(w); val q = kotlin.math.sin(w); val vx = ux * c - uy * q; val vy = ux * q + uy * c; val h = half * (if (e == 0) .74f else .62f); val f = if (e == 0) .42f else .30f; broad(cx + vx * h + (ux * f - ux * .35f) * half, cy + vy * h + (uy * f - uy * .35f) * half, vx, vy, h, light + e * .05f, a, false) }
                }
                fun tuft(cx: Float, cy: Float, half: Float, light: Float) { val w = 1.571f + (roll() - .5f) * 3.6f; leaf(cx, cy, kotlin.math.cos(w), kotlin.math.sin(w), half, (light + (roll() - .5f) * .34f).coerceIn(.06f, .94f)) }
                repeat(3) { val w = roll() * 6.2832f; val o = r * .58f * sqrt(roll()); val oy = o * kotlin.math.sin(w); tuft(x + o * kotlin.math.cos(w), y + oy, r * (.21f + .13f * roll()), .54f - oy / r * .45f) }
                if (roll() < .10f + brush.amount * .40f) {
                    val q = roll(); val len = r * (.6f + brush.amount * (.7f + 3.3f * q * q)); var px = x + (roll() - .5f) * r; var py = y + r * .2f; val n = (len / (r * .17f)).toInt().coerceIn(3, 60); val sway = (roll() - .5f) * r * .07f; val phase = roll() * 6.28f; val thin = max(.5f, r * .018f)
                    fun stem(nx: Float, ny: Float, k: Float) { capsule(px, py, thin * k, a, nx, ny, thin * k, a, .14f); px = nx; py = ny }
                    for (i in 1..n) { val f = i / n.toFloat(); stem(px + sway * (1 - f) + kotlin.math.sin(phase + i * .8f) * r * .035f, py + len / n, 1f)
                        val side = if (i % 2 == 0) 1f else -1f; val w = 1.571f - side * (.55f + .55f * roll()); val half = r * (.13f + .07f * roll()) * (1 - .55f * f); val ux = kotlin.math.cos(w); val uy = kotlin.math.sin(w); leaf(px + ux * half * .9f, py + uy * half * .9f, ux, uy, half, .30f + .50f * roll()) }
                    // and a tendril that curls up at the end
                    val hand = if (roll() < .5f) 1f else -1f; for (i in 0..13) { val w = 1.571f + hand * i * .46f; val e = r * .055f * (1 - i / 17f); stem(px + kotlin.math.cos(w) * e, py + kotlin.math.sin(w) * e, .75f) }
                }
            }
            Tip.RIPPLE -> {
                // lying flat on the water: always level, longer towards the viewer
                val w = roll() * 6.2832f; val o = r * sqrt(roll()); val oy = o * kotlin.math.sin(w) * .8f
                turnedSprite(Sprite.waves[dice.nextInt(4)], x + o * kotlin.math.cos(w) * .8f, y + oy, 0f, -1f, r * (.16f + .42f * roll()) * (1f + .55f * oy / r), a * (.35f + .6f * roll()), roll(), if (roll() < .5f) -1f else 1f)
            }
            Tip.WISP -> {
                val side = dice.nextGaussian().toFloat() * r * .34f; val sway = (roll() - .5f) * .22f; val c = kotlin.math.cos(sway); val s = kotlin.math.sin(sway); val ux = dx * c - dy * s; val uy = dx * s + dy * c
                turnedSprite(Sprite.wisps[dice.nextInt(4)], x - dy * side, y + dx * side, ux, uy, r * (.5f + .6f * roll()), a * (.16f + .42f * roll()), .45f + .5f * roll(), if (roll() < .5f) -1f else 1f)
            }
            Tip.SPARK -> {
                // all of one shape and upright, as a lens makes them; the small ones shine, the large ones are faint
                val w = roll() * 6.2832f; val o = r * sqrt(roll()); val s = roll(); val z = s * s * s
                turnedSprite(Sprite.sparks[Math.round(brush.amount * 2).coerceIn(0, 2)], x + o * kotlin.math.cos(w), y + o * kotlin.math.sin(w), 0f, -1f, max(r * (.045f + .06f * roll() + .30f * z), 1.4f), a * (.55f + .45f * roll()) * (1 - .62f * z), .50f + .45f * roll())
            }
            Tip.BUBBLE -> {
                // many small ones, now and then a large one; they gather where the pen goes
                val w = roll() * 6.2832f; val o = r * min(1f, kotlin.math.abs(dice.nextGaussian().toFloat()) * .55f); val s = roll()
                turnedSprite(Sprite.bubble, x + o * kotlin.math.cos(w), y + o * kotlin.math.sin(w), 0f, -1f, max(r * (.035f + .07f * roll() + .30f * s * s * s * s * s), 1.2f), a * (.55f + .45f * roll()), .45f + .35f * roll())
            }
            Tip.DRIP -> {
                // most stay short, a few run far down; they leave the edge broad, thin out and end in a drop
                val q = roll(); val len = r * (.10f + 1.85f * q * q * q); val w = max(r * (.035f + .045f * roll()), .7f); val px = x + (roll() - .5f) * r * .3f; val rim = max(w * .8f, r * .035f)
                capsule(x - dx * r * .3f, y - dy * r * .3f, rim, a, x + dx * r * .3f, y + dy * r * .3f, rim, a)
                capsule(px, y, w * 2.1f, a, px, y + w * 2.6f, w, a); capsule(px, y + w * 2.4f, w, a, px, y + w * 2.4f + len, w * .62f, a); capsule(px, y + w * 2.4f + len, w * .7f, a, px, y + w * 3.4f + len, w * 1.02f, a)
                if (q > .75f && roll() < .35f) { val fall = y + w * 3.4f + len + r * (.15f + .35f * roll()); capsule(px, fall, w * .35f, a, px, fall + w * 1.8f, w * .75f, a) }
            }
            Tip.CUMULUS -> {
                // large domes stand behind, smaller ones roll in front of them; what is higher catches more light
                val much = brush.amount
                fun dome(ox: Float, oy: Float, s: Float) { val q = Coast.Dome(x + ox, y + oy, s, (.62f - oy / r * .55f + (roll() - .5f) * .35f + (much - .5f) * .6f).coerceIn(0f, 1f), dice); lay(q.x, q.y, q.r, q.high, a) { px, py, o -> q.at(px, py, brush.softness, o) } }
                val w = roll() * 6.2832f; val far = r * .42f * sqrt(roll()); dome(far * kotlin.math.cos(w), far * kotlin.math.sin(w) * .7f - r * .10f, r * (.46f + .20f * roll()))
                repeat(dice.nextInt(3)) { val v = roll() * 6.2832f; val f = r * (.38f + .34f * roll()); dome(f * kotlin.math.cos(v), f * kotlin.math.sin(v) * .72f, r * (.17f + .20f * roll())) }
            }
            Tip.CROWN -> {
                // a dark heart, and leaves over it that get lighter towards the sun
                val w = roll() * 6.2832f; val far = r * .45f * sqrt(roll()); val cx = x + far * kotlin.math.cos(w); val cy = y + far * kotlin.math.sin(w) * .8f; val s = r * (.42f + .26f * roll()); val calm = brush.softness; fun flat(t: Float) = t + (.54f - t) * calm * .80f
                    val leaf = r * (.075f + .115f * brush.amount) * (1 + .7f * calm); val sun = (.5f - (cy - y) / r * .30f + (roll() - .5f) * .16f)
                lay(cx, cy + s * .10f, s * .86f, s * .74f, a) { px, py, o -> val l = hypot(px / (s * .86f), py / (s * .74f)); val e = .92f - .14f * (Weave.at(Weave.fog, (px + cx) * 170 / r, (py + cy) * 170 / r)) - l; o[0] = (e * s * .7f).coerceIn(0f, 1f); o[1] = flat(.10f + .16f * sun - .10f * py / s) }
                val n = ((26 + 30 * (1 - brush.amount)) * (1 - .45f * calm)).toInt(); val all = Array(n) { val v = roll() * 6.2832f; val f = s * (.25f + .75f * sqrt(roll())); val px = f * kotlin.math.cos(v); val py = f * kotlin.math.sin(v) * .84f; val turn = kotlin.math.atan2(py, px) + (roll() - .5f) * 1.9f; floatArrayOf(px, py, kotlin.math.cos(turn), kotlin.math.sin(turn), leaf * (.62f + .75f * roll()), (sun * .62f + .16f - (py * .62f + px * .22f) / s * .42f + (roll() - .5f) * .20f).coerceIn(.02f, 1f).let { flat(it) }) }
                all.sortBy { it[5] }; for (q in all) leafy(cx + q[0], cy + q[1], q[2], q[3], q[4], q[5], a)
            }
            Tip.FRUIT -> {
                val w = roll() * 6.2832f; val o = r * .72f * sqrt(roll()); val cx = x + o * kotlin.math.cos(w); val cy = y + o * kotlin.math.sin(w)
                if (brush.amount < .34f) { // single ones on their stems
                    val s = r * (.15f + .09f * roll()); val sway = (roll() - .5f) * s * .5f; val up = s * (1.6f + 1.8f * roll()); capsule(cx + sway, cy - s - up, max(.4f, s * .06f), a, cx, cy - s * .8f, max(.5f, s * .08f), a, .12f); ball(cx, cy, s, roll(), a); leafy(cx + s * .30f, cy - s * 1.02f, .92f, -.38f, s * .55f, .16f, a); leafy(cx - s * .28f, cy - s * 1.0f, -.90f, -.30f, s * .45f, .10f, a)
                } else { val grape = brush.amount > .67f; val s = r * (if (grape) .105f else .085f) * (.85f + .3f * roll()); val rows = if (grape) 4 + dice.nextInt(3) else 2 + dice.nextInt(2); capsule(cx, cy - s * rows * .8f - s * 2, max(.4f, s * .10f), a, cx, cy - s * rows * .7f, max(.4f, s * .12f), a, .12f)
                    for (j in 0 until rows) { val many = if (grape) max(1, (rows - j) * 3 / 4 + 1) else 2 + dice.nextInt(2); for (i in 0 until many) ball(cx + (i - (many - 1) / 2f) * s * 1.55f + (roll() - .5f) * s * .6f, cy + (j - rows / 2f) * s * 1.45f + (roll() - .5f) * s * .5f, s * (.88f + .24f * roll()), roll(), a) } }
            }
            Tip.WINDOWS -> {
                // they stand upright, or point to the third vanishing point if there is one; along a wall that runs up or down they stand across it
                val u = upright(x, y, dx, dy); val ux = u[0]; val uy = u[1]
                if (brush.form == 1) {
                    // a balcony: the dark behind it, the parapet in the light, the edge of the floor above; now and then one has come off
                    val half = r * PITCH * .5f; val whole = roll() > brush.amount * .5f; val v = roll()
                    for (t in turns) { val sx = t.dx(dx, dy); val sy = t.dy(dx, dy); val gx = t.dx(ux, uy); val gy = t.dy(ux, uy); fun at(k: Float, w: Float, high: Float, tone: Float, lit: Boolean) = pane(t.x(x + ux * r * k, y + uy * r * k), t.y(x + ux * r * k, y + uy * r * k), sx, sy, gx, gy, w, high, a, tone, lit)
                        at(.22f, half * 1.01f, r * .60f, .03f + .07f * v, false); at(.91f, half * 1.02f, r * .10f, .80f, false); if (whole) at(-.58f, half * .96f, r * .34f, .86f + .14f * v, false) else at(-.86f, half * 1.01f, r * .07f, .70f, false) }
                    return
                }
                val lit = roll() < brush.amount; val tone = if (lit) .74f + .26f * roll() else .10f + .46f * roll()
                for (t in turns) pane(t.x(x, y), t.y(x, y), t.dx(dx, dy), t.dy(dx, dy), t.dx(ux, uy), t.dy(ux, uy), r * PITCH * .36f, r * .92f, a, tone, lit)
            }
            else -> {}
        }
    }

    /** One window: a leaning rectangle around (cx, cy). (sx, sy) runs along the row, (ux, uy) up the wall. */
    private fun pane(cx: Float, cy: Float, sx: Float, sy: Float, ux: Float, uy: Float, half: Float, high: Float, alpha: Float, tone: Float, lit: Boolean) {
        val det = sx * uy - sy * ux; val flat = kotlin.math.abs(det); if (flat < .05f) return
        val ex = kotlin.math.abs(sx) * half + kotlin.math.abs(ux) * high + 1; val ey = kotlin.math.abs(sy) * half + kotlin.math.abs(uy) * high + 1
        each(floor(cx - ex).toInt(), floor(cy - ey).toInt(), ceil(cx + ex).toInt(), ceil(cy + ey).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
            val m = w.mask; val tones = w.tone ?: Pool.floats().also { w.tone = it }
            for (yy in ly0 until ly1) for (xx in lx0 until lx1) {
                val px = ox + xx + .5f - cx; val py = oy + yy + .5f - cy; val s = (px * uy - py * ux) / det; val v = (sx * py - sy * px) / det
                val c = min(((half - kotlin.math.abs(s)) * flat + .5f).coerceIn(0f, 1f), ((high - kotlin.math.abs(v)) * flat + .5f).coerceIn(0f, 1f)) * alpha
                val i = yy * TS + xx; if (c <= m[i]) continue
                // glass mirrors more of the sky towards the top
                var q = tone + (if (lit) .06f else .16f) * v / high; if (!lit) q += .10f * (1 - ((s / half + v / high * .6f - .1f) * 3f).let { it * it }).coerceAtLeast(0f)
                tones[i] = q.coerceIn(0f, 1f); m[i] = c
            }
            true
        }
    }

    /** Prints a sprite. (ux, uy) and (vx, vy) are where its right and its lower edge point to. */
    private fun sprite(s: Sprite, cx: Float, cy: Float, ux: Float, uy: Float, vx: Float, vy: Float, half: Float, alpha: Float, tone: Float, wet: Boolean) {
        if (half < .6f) return
        val lv = s.level(half * (if (brush.tip == Tip.BUBBLE || brush.tip == Tip.SPARK) 4.5f else 2f)); val n = lv.n; val ex = half * (kotlin.math.abs(ux) + kotlin.math.abs(vx)) + 1; val ey = half * (kotlin.math.abs(uy) + kotlin.math.abs(vy)) + 1
        val gx0 = floor(cx - ex).toInt(); val gy0 = floor(cy - ey).toInt(); val gx1 = ceil(cx + ex).toInt(); val gy1 = ceil(cy + ey).toInt()
        val k = n / (2 * half); val mid = n / 2f - .5f; val paint = lv.paint; val shade = lv.shade; val cores = lv.core
        fun Byte.u() = (toInt() and 255) * (1 / 255f)
        each(gx0, gy0, gx1, gy1) { w, ox, oy, lx0, ly0, lx1, ly1 ->
            val tones = w.tone ?: Pool.floats().also { w.tone = it }
            val m = w.mask
            for (yy in ly0 until ly1) for (xx in lx0 until lx1) {
                val rx = ox + xx + .5f - cx; val ry = oy + yy + .5f - cy
                val u = (rx * ux + ry * uy) * k + mid; val v = (rx * vx + ry * vy) * k + mid
                if (u < 0f || v < 0f || u >= n - 1 || v >= n - 1) continue
                val iu = u.toInt(); val iv = v.toInt(); val fu = u - iu; val fv = v - iv; val q = iv * n + iu
                val c = ((paint[q].u() * (1 - fu) + paint[q + 1].u() * fu) * (1 - fv) + (paint[q + n].u() * (1 - fu) + paint[q + n + 1].u() * fu) * fv) * alpha
                if (c <= .002f) continue
                val sh = (shade[q].u() * (1 - fu) + shade[q + 1].u() * fu) * (1 - fv) + (shade[q + n].u() * (1 - fu) + shade[q + n + 1].u() * fu) * fv
                val i = yy * TS + xx
                if (wet && m[i] > .02f) {
                    // wet paint runs into wet paint: no new rim, the tones just drift into each other
                    val core = (cores[q].u() * (1 - fu) + cores[q + 1].u() * fu) * (1 - fv) + (cores[q + n].u() * (1 - fu) + cores[q + n + 1].u() * fu) * fv
                    m[i] = max(max(m[i] * (1 - .3f * core), c * (.68f + .32f * core)), min(m[i] + (1 - m[i]) * c, .64f * alpha)); tones[i] += (tone * .72f + sh * .5f - .11f - tones[i]) * core * .62f
                    continue
                }
                val now = m[i] + (1 - m[i]) * c
                val to = tone * .72f + sh * .5f - .11f
                tones[i] += (to - tones[i]) * (c / now)
                m[i] = now
            }
            true
        }
    }

    private fun capsule(ax: Float, ay: Float, ra: Float, aa: Float, bx: Float, by: Float, rb: Float, ab: Float, tone: Float = -1f) {
        for (t in turns) capsuleAt(t.x(ax, ay), t.y(ax, ay), ra, aa, t.x(bx, by), t.y(bx, by), rb, ab, t.dx(nibC, nibS), t.dy(nibC, nibS), tone)
    }

    private fun capsuleAt(ax: Float, ay: Float, ra: Float, aa: Float, bx: Float, by: Float, rb: Float, ab: Float, cs: Float, sn: Float, tone: Float) {
        val rm = max(ra, rb) + 1f
        val gx0 = floor(min(ax, bx) - rm).toInt(); val gy0 = floor(min(ay, by) - rm).toInt()
        val gx1 = ceil(max(ax, bx) + rm).toInt(); val gy1 = ceil(max(ay, by) + rm).toInt()
        val dx = bx - ax; val dy = by - ay
        val l2 = dx * dx + dy * dy; val inv = if (l2 > 1e-9f) 1f / l2 else 0f
        val dr = rb - ra; val da = ab - aa
        val soft = brush.softness; val grain = brush.tip.grainy; val crayon = brush.tip == Tip.CRAYON
        val nib = brush.tip == Tip.NIB && !erase; val flat = 5.5f; val toned = brush.pressureOpacity
        // the flat nib is a circle seen in a stretched space: across it everything counts [flat] times as far
        val du = cs * dx + sn * dy; val dv = (cs * dy - sn * dx) * flat
        val invN = if (du * du + dv * dv > 1e-9f) 1f / (du * du + dv * dv) else 0f
        val g = if (grain) Grain.paper else EMPTY; val wax = if (crayon) Grain.wax else EMPTY
        val inner = min(ra, rb) * (1 - soft) - 1f
        each(gx0, gy0, gx1, gy1, if (nib || tone >= 0f) 2f else max(aa, ab)) { w, ox, oy, lx0, ly0, lx1, ly1 ->
            val ty = w.ty; val tx = w.tx; val m = w.mask; var changed = false
            if (inner > TS / 2 && !nib && tone < 0f && lx0 == 0 && ly0 == 0 && lx1 == TS && ly1 == TS) {
                // farthest corner from the line still well inside: the whole tile is done with this
                var far = 0f
                for (q in 0..3) { val px = ox + (q and 1) * TS - ax; val py = oy + (q shr 1) * TS - ay; val t = ((px * dx + py * dy) * inv).coerceIn(0f, 1f); far = max(far, hypot(px - t * dx, py - t * dy)) }
                if (far < inner) w.full = max(w.full, min(aa, ab))
            }
            val tones = if (tone >= 0f) w.tone ?: Pool.floats().also { w.tone = it } else null
            val sx = ox + 0.5f - ax
            for (yy in ly0 until ly1) {
                val py = oy + yy + 0.5f - ay
                var i = yy * TS + lx0
                val gi = if (grain) ((((ty and 1) shl 8) + yy) shl 9) + ((tx and 1) shl 8) else 0
                for (xx in lx0 until lx1) {
                    val px = sx + xx
                    if (nib) {
                        val u = cs * px + sn * py; val v = (cs * py - sn * px) * flat
                        var t = (u * du + v * dv) * invN
                        if (t < 0f) t = 0f else if (t > 1f) t = 1f
                        val eu = u - t * du; val ev = v - t * dv
                        val d = sqrt(eu * eu + ev * ev); val r = max(ra + t * dr, 1.2f)
                        // distance to the edge in real pixels
                        val slope = if (d > 1e-4f) sqrt(eu * eu + ev * ev * flat * flat) / d else 1f
                        var c = (r - d) / slope + 0.5f
                        if (c > 0f) {
                            if (soft > 0f) { c /= (r / flat * soft + 1f); if (c > 1f) c = 1f; c = c * c * (3f - 2f * c) } else if (c > 1f) c = 1f
                            c *= aa + t * da
                            if (c > m[i]) { m[i] = c; changed = true }
                        }
                        i++
                        continue
                    }
                    var t = (px * dx + py * dy) * inv
                    if (t < 0f) t = 0f else if (t > 1f) t = 1f
                    val ex = px - t * dx; val ey = py - t * dy
                    val d2 = ex * ex + ey * ey
                    val r = ra + t * dr
                    val re = r + 0.5f
                    if (d2 < re * re) {
                        val d = sqrt(d2)
                        var c = re - d
                        if (r < 0.5f) c = min(c, 1f) * (2 * r)
                        if (soft > 0f) {
                            c /= (r * soft + 1f)
                            if (c > 1f) c = 1f
                            c = c * c * (3f - 2f * c)
                        } else if (c > 1f) c = 1f
                        val a = aa + t * da
                        c *= if (grain) {
                            // graphite only reaches the tops of the paper grain until it is pressed in
                            if (crayon) {
                                // wax skips the hollows of the paper even when pressed hard
                                val wide = wax[gi + xx]
                                val v = (a * 0.95f + 0.22f - (wide * 0.72f + g[gi + xx] * 0.28f)) * 4.5f
                                if (v <= 0f) 0f else (if (v > 1f) 1f else v) * (if (toned) 0.7f + 0.3f * a else .96f)
                            } else {
                                val v = (a * 1.42f + 0.30f - g[gi + xx]) * 1.9f
                                if (v <= 0f) 0f else (if (v > 1f) 1f else v) * (if (toned) 0.42f + 0.58f * a else .92f)
                            }
                        } else a
                        if (c > m[i]) { if (tones != null) tones[i] += (tone - tones[i]) * ((c - m[i]) / c); m[i] = c; changed = true }
                    }
                    i++
                }
            }
            changed
        }
    }

    /** One length of trunk. The bark runs along the stroke and around it; [ends] says which ends are broken off (1 start, 2 end). */
    private fun bark(ax: Float, ay: Float, ra: Float, bx: Float, by: Float, rb: Float, ends: Int) {
        val len = hypot(bx - ax, by - ay); if (len < 1e-3f) return
        val ux = (bx - ax) / len; val uy = (by - ay) / len; val turn = if (dirX == 0f && dirY == 0f) 0f else kotlin.math.abs(dirX * uy - dirY * ux)
        val back = min(max(ra, rb) * turn, max(ra, rb)) + .8f; dirX = ux; dirY = uy
        for (t in turns) {
            val x0 = t.x(ax, ay); val y0 = t.y(ax, ay); val x1 = t.x(bx, by); val y1 = t.y(bx, by); val rm = max(ra, rb) * (if (ends != 0) 1.65f else 1.12f) + back + 1
            each(floor(min(x0, x1) - rm).toInt(), floor(min(y0, y1) - rm).toInt(), ceil(max(x0, x1) + rm).toInt(), ceil(max(y0, y1) + rm).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
                val tones = w.tone ?: Pool.floats().also { w.tone = it }; val kind = Math.round(brush.amount * 2)
                if (kind == Bark.OLD) Bark.paint(brush.softness, x0, y0, ra, x1, y1, rb, t.hand, trail, back, brush.size / 2, ends, barkAt, w.mask, tones, ox, oy, lx0, ly0, lx1, ly1)
                else Bark.trunk(kind, brush.softness, x0, y0, ra, x1, y1, rb, t.hand, trail, back, brush.size / 2, ends, barkAt, w.mask, tones, ox, oy, lx0, ly0, lx1, ly1)
                true
            }
        }
        trail += len
    }

    /** Wipes and redraws whatever a growing palm leaf has changed. */
    private fun unfold() {
        val o = palm.unfold() ?: return; val todo = HashMap<Long, IntArray>()
        for (t in turns) {
            val xs = floatArrayOf(t.x(o[0], o[1]), t.x(o[2], o[1]), t.x(o[0], o[3]), t.x(o[2], o[3])); val ys = floatArrayOf(t.y(o[0], o[1]), t.y(o[2], o[1]), t.y(o[0], o[3]), t.y(o[2], o[3]))
            val gx0 = floor(xs.min()).toInt() - 1; val gy0 = floor(ys.min()).toInt() - 1; val gx1 = ceil(xs.max()).toInt() + 1; val gy1 = ceil(ys.max()).toInt() + 1
            for (ty in (gy0 shr TS_SHIFT)..((gy1 - 1) shr TS_SHIFT)) for (tx in (gx0 shr TS_SHIFT)..((gx1 - 1) shr TS_SHIFT)) {
                val a = todo.getOrPut(tileKey(tx, ty)) { intArrayOf(TS, TS, 0, 0) }; val ox = tx * TS; val oy = ty * TS
                a[0] = min(a[0], max(gx0 - ox, 0)); a[1] = min(a[1], max(gy0 - oy, 0)); a[2] = max(a[2], min(gx1 - ox, TS)); a[3] = max(a[3], min(gy1 - oy, TS))
            }
        }
        val parts = todo.entries.mapNotNull { (k, a) -> workFor(keyX(k), keyY(k))?.let { Part(it, a[0], a[1], a[2], a[3]) } }
        spread(parts.size, parts.size > 1) { n ->
            val q = parts[n]; val w = q.w; val tones = w.tone ?: Pool.floats().also { w.tone = it }
            for (y in q.y0 until q.y1) { java.util.Arrays.fill(w.mask, y * TS + q.x0, y * TS + q.x1, 0f); java.util.Arrays.fill(tones, y * TS + q.x0, y * TS + q.x1, 0f) }
            for (t in turns) palm.paint(t, w.mask, tones, w.tx * TS, w.ty * TS, q.x0, q.y0, q.x1, q.y1)
            w.dirty(q.x0, q.y0, q.x1, q.y1)
        }
    }

    /** A tube of gel: round, dark at the rim, with a window's light running along the upper side and some gathering below. */
    private fun gloss(ax: Float, ay: Float, ra: Float, bx: Float, by: Float, rb: Float) {
        val dx = bx - ax; val dy = by - ay; val l2 = dx * dx + dy * dy; val inv = if (l2 > 1e-9f) 1 / l2 else 0f; val rm = max(ra, rb) + 1; val soft = brush.softness; val calm = 1 - .85f * soft
        fun step(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }
        each(floor(min(ax, bx) - rm).toInt(), floor(min(ay, by) - rm).toInt(), ceil(max(ax, bx) + rm).toInt(), ceil(max(ay, by) + rm).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
            val m = w.mask; val tones = w.tone ?: Pool.floats().also { w.tone = it }; val high = w.high ?: Pool.floats().also { w.high = it }; var changed = false
            for (yy in ly0 until ly1) for (xx in lx0 until lx1) {
                val px = ox + xx + .5f - ax; val py = oy + yy + .5f - ay; val t = ((px * dx + py * dy) * inv).coerceIn(0f, 1f); val r = ra + (rb - ra) * t
                val nx = (px - t * dx) / r; val ny = (py - t * dy) / r; val q = nx * nx + ny * ny; val e = (1 - q) * r; if (e <= -2f) continue
                val d = sqrt(q); val c = step(0f, 1f, ((1 - d) * r + .5f) / (1 + r * soft * .62f)); if (c <= 0f) continue
                val i = yy * TS + xx; if (c > m[i]) m[i] = c
                val front = 3 - q; if (front <= high[i]) continue; high[i] = front; changed = true   // of several pieces, the one whose middle is closest
                val light = (-.45f * nx - .62f * ny + .64f * sqrt(max(0f, 1 - q))).coerceIn(0f, 1f)
                val glow = step(.15f, .95f, ny * .80f + nx * .35f) * step(1.02f, .70f, d) * .30f
                val body = (.16f + .40f * light - .20f * calm * step(.72f, 1f, d) * (1 - .6f * step(.1f, .9f, ny)) + glow).coerceIn(0f, .72f)
                val face = if (d > 1e-4f) (-.52f * nx - .85f * ny) / d else 0f
                val shine = step(.36f - .16f * soft, .44f + .06f * soft, d) * step(.68f + .06f * soft, .60f - .10f * soft, d) * step(.28f, .62f, face) * .95f + step(.80f, .90f, d) * step(.985f, .93f, d) * step(.35f, .85f, nx * .55f + ny * .83f) * .45f * calm * calm
                tones[i] = body + (1 - body) * shine.coerceIn(0f, 1f)
            }
            changed
        }
    }

    /** Sweeps a row of hairs along the segment. Each hair keeps its place across the brush, which leaves streaks. */
    private fun bristle(ax: Float, ay: Float, ra: Float, pa: Float, bx: Float, by: Float, rb: Float, pb: Float) {
        val len = hypot(bx - ax, by - ay); val ux = (bx - ax) / len; val uy = (by - ay) / len
        // reach back over the previous piece just far enough to close the wedge on the outside of a bend
        val turn = if (dirX == 0f && dirY == 0f) 0f else kotlin.math.abs(dirX * uy - dirY * ux)
        val back = min(max(ra, rb) * turn, max(ra, rb)) + 0.8f
        dirX = ux; dirY = uy
        for (t in turns) bristleAt(t.x(ax, ay), t.y(ax, ay), ra, pa, t.x(bx, by), t.y(bx, by), rb, pb, back, t.hand)
    }

    private fun bristleAt(ax: Float, ay: Float, ra: Float, pa: Float, bx: Float, by: Float, rb: Float, pb: Float, back: Float, hand: Float) {
        val dx = bx - ax; val dy = by - ay; val len = hypot(dx, dy); val ux = dx / len; val uy = dy / len; val rm = max(ra, rb)
        val hairs = Grain.hairs; val paper = Grain.paper; val soft = brush.softness
        val ex = rm + back + 1f
        val gx0 = floor(min(ax, bx) - ex).toInt(); val gy0 = floor(min(ay, by) - ex).toInt()
        val gx1 = ceil(max(ax, bx) + ex).toInt(); val gy1 = ceil(max(ay, by) + ex).toInt()
        val finer = rm > 110f   // a very wide brush has more hairs, not thicker ones
        each(gx0, gy0, gx1, gy1) { w, ox, oy, lx0, ly0, lx1, ly1 ->
            val m = w.mask
            for (yy in ly0 until ly1) for (xx in lx0 until lx1) {
                val px = ox + xx + 0.5f - ax; val py = oy + yy + 0.5f - ay
                val along = px * ux + py * uy
                if (along < -back || along > len + 0.8f) continue
                val t = (along / len).coerceIn(0f, 1f)
                val r = ra + (rb - ra) * t; val side = (px * uy - py * ux) * hand; val d = kotlin.math.abs(side)
                if (d > r) continue
                var c = min(1f, (r - d) / (r * soft + 1f))
                val h = (side / r * 0.5f + 0.5f) * (HAIRS - 1)
                val k = h.toInt().coerceIn(0, HAIRS - 2); var high = hairs[k] + (hairs[k + 1] - hairs[k]) * (h - k)
                if (finer) { val g = h * 5.3f; val j = g.toInt(); val a = hairs[j % HAIRS]; high = high * .62f + (a + (hairs[(j + 1) % HAIRS] - a) * (g - j)) * .38f }
                val gi = ((oy + yy) and 511) * 512 + ((ox + xx) and 511)
                val press = pa + (pb - pa) * t
                val v = (press * 1.15f + 0.24f - high * 0.8f - paper[gi] * 0.34f) * 3.2f
                if (v <= 0f) continue
                c *= if (v > 1f) 1f else v
                val i = yy * TS + xx
                if (c > m[i]) m[i] = c
            }
            true
        }
    }

    /** One length of a lock of hair, or of thick paint. */
    private fun sweep(ax: Float, ay: Float, ra: Float, pa: Float, bx: Float, by: Float, rb: Float, pb: Float) {
        val len = hypot(bx - ax, by - ay); if (len < 1e-3f) return
        val ux = (bx - ax) / len; val uy = (by - ay) / len; val turn = if (dirX == 0f && dirY == 0f) 0f else kotlin.math.abs(dirX * uy - dirY * ux)
        val back = min(max(ra, rb) * turn, max(ra, rb)) + .8f; dirX = ux; dirY = uy
        for (t in turns) { val x0 = t.x(ax, ay); val y0 = t.y(ax, ay); val x1 = t.x(bx, by); val y1 = t.y(bx, by); if (brush.tip == Tip.VEIL) veilAt(x0, y0, ra, pa, x1, y1, rb, pb, back, t.hand) else if (brush.tip == Tip.OIL) oilAt(x0, y0, ra, pa, x1, y1, rb, pb, back, t.hand) else hairAt(x0, y0, ra, pa, x1, y1, rb, pb, back, t.hand) }
        trail += len
    }

    /** Lifts the brush: it goes on a little and ends in a point on its clear side. */
    private fun leave() {
        val ux = dirX; val uy = dirY; if (ux == 0f && uy == 0f || lastP < .08f) return
        val p = lastP; val l = radius(p) * (1.3f + .8f * p); val x = lastX; val y = lastY; val r = radius(p); val low = min(p, .42f)
        fun press(t: Float): Float { return if (t < .12f) p + (low - p) * t / .12f else { val u = 1 - (t - .12f) / .88f; low * (.25f * u + .75f * u * u * (3 - 2 * u)) } }
        for (i in 1..36) { val a = (i - 1) / 36f; val b = i / 36f; sweep(x + ux * l * a, y + uy * l * a, r, press(a), x + ux * l * b, y + uy * l * b, r, press(b)) }
        // loose hairs flick to the sides and take a few drops with them
        if (r < 4f) return
        for (i in 0 until 11) {
            val t = -.35f + .95f * dice.nextFloat(); val out = i % 4 != 3; val left = if (t < .15f) -.85f else -.85f + 1.45f * Weave.step(.12f, .95f, t); val way = if (out) -1f else 1f
            // they start inside the stroke, so that nothing hangs in the air
            val q = if (out) min(.75f, left + .30f + .35f * dice.nextFloat()) else .55f; val lean = (dice.nextFloat() - .30f) * .9f; val c = kotlin.math.cos(lean); val s = kotlin.math.sin(lean); val vx = uy * way * c + ux * s; val vy = -ux * way * c + uy * s
            val long = r * (if (out) .50f + .55f * dice.nextFloat() else .55f + .25f * dice.nextFloat()); val wide = long * (.14f + .16f * dice.nextFloat()); val bow = (dice.nextFloat() - .3f) * wide * 1.6f; val hazy = 1f + r * .035f; val cx = x + ux * l * t + uy * q * r; val cy = y + uy * l * t - ux * q * r
            dab(cx, cy, long * 1.15f + 1, .16f + .22f * dice.nextFloat(), true) { px, py -> val f = (px * vx + py * vy) / long; val g = kotlin.math.abs(py * vx - px * vy + bow * f * f); if (f < 0f || f > 1f) 0f else ((wide * (1 - f).pow(.8f) - g) / hazy + .3f).coerceIn(0f, 1f) * Weave.step(0f, .45f, f) }
        }
        for (i in 0 until 4) { val t = .1f + .8f * dice.nextFloat(); val q = -.9f + 1.1f * t + .5f * dice.nextFloat() - .3f; val s = max(.7f, r * (.018f + .035f * dice.nextFloat() * dice.nextFloat())); dab(x + ux * l * t + uy * q * r, y + uy * l * t - ux * q * r, s + 1, .22f + .22f * dice.nextFloat(), true) { px, py -> (s - hypot(px, py) + .5f).coerceIn(0f, 1f) } }
    }

    /** A wide wet brush with little paint: thin veils lie side by side, each with one clear edge. One side of the stroke is clear, too, the other one ends in short hairs. */
    private fun veilAt(ax: Float, ay: Float, ra: Float, pa: Float, bx: Float, by: Float, rb: Float, pb: Float, back: Float, hand: Float) {
        val dx = bx - ax; val dy = by - ay; val len = hypot(dx, dy); val ux = dx / len; val uy = dy / len; val rm = max(ra, rb); val ex = rm + back + 1f; val far = 1 / max(brush.size * .5f, 4f); val soft = brush.softness; val much = brush.amount
        each(floor(min(ax, bx) - ex).toInt(), floor(min(ay, by) - ex).toInt(), ceil(max(ax, bx) + ex).toInt(), ceil(max(ay, by) + ex).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
            val m = w.mask
            for (yy in ly0 until ly1) for (xx in lx0 until lx1) {
                val px = ox + xx + .5f - ax; val py = oy + yy + .5f - ay; val along = px * ux + py * uy; if (along < -back || along > len + .8f) continue
                val t = (along / len).coerceIn(0f, 1f); val r = ra + (rb - ra) * t; val side = (px * uy - py * ux) * hand; if (kotlin.math.abs(side) > r + .5f) continue
                val i = yy * TS + xx; val press = pa + (pb - pa) * t; val c = Dabs.veil(side / max(r, .5f), max(0f, trail + along), r, far, press, soft, much, barkAt); if (c > m[i]) m[i] = c
            }
            true
        }
    }

    /** Strands keep their place across the lock and their own tone; the lock is round as a whole, and where the pen lifts it splits into points. */
    private fun hairAt(ax: Float, ay: Float, ra: Float, pa: Float, bx: Float, by: Float, rb: Float, pb: Float, back: Float, hand: Float) {
        val dx = bx - ax; val dy = by - ay; val len = hypot(dx, dy); val ux = dx / len; val uy = dy / len; val rm = max(ra, rb); val ex = rm + back + 1f
        val strands = (brush.size * .30f).coerceIn(7f, 60f); val fog = Weave.fog; val soft = brush.softness; val part = brush.amount; val far = 150f / max(brush.size, 8f)
        // the side of the lock that faces the light from the upper left
        val lean = (-.50f * uy + .86f * ux) * hand
        each(floor(min(ax, bx) - ex).toInt(), floor(min(ay, by) - ex).toInt(), ceil(max(ax, bx) + ex).toInt(), ceil(max(ay, by) + ex).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
            val m = w.mask; val tones = w.tone ?: Pool.floats().also { w.tone = it }
            for (yy in ly0 until ly1) for (xx in lx0 until lx1) {
                val px = ox + xx + .5f - ax; val py = oy + yy + .5f - ay; val along = px * ux + py * uy; if (along < -back || along > len + .8f) continue
                val t = (along / len).coerceIn(0f, 1f); val r = ra + (rb - ra) * t; val side = (px * uy - py * ux) * hand; val d = kotlin.math.abs(side); if (d > r + .5f) continue
                val q = side / max(r, .5f); val h = (q * .5f + .5f) * strands; val at = trail + along
                val n0 = Weave.at(fog, h * 23f + barkAt, at * far * .22f + barkAt) - .5f; val n1 = Weave.at(fog, h * 61f + barkAt + 91, at * far * .10f) - .5f
                val press = pa + (pb - pa) * t; val open = 1 - Weave.step(.0f, .34f, press)
                var c = min(1f, (r + .5f - d) / (r * soft * .6f + 1f)); if (r < .5f) c *= 2 * r
                if (open > 0f) c *= 1 - open * Weave.step(.02f, .22f, n0 * .7f + n1 * .6f + .12f * kotlin.math.abs(q))
                val i = yy * TS + xx; if (c < m[i]) continue
                val q2 = q * q; tones[i] = (.52f + .15f * q * lean - .20f * q2 * q2 * (1 - .4f * soft) + (n0 * .85f + n1 * .45f) * part).coerceIn(0f, 1f); m[i] = c
            }
            true
        }
    }

    /** Thick paint: the bristles leave ridges that catch the light from the upper left, some of it is pushed to the sides, and where little is left the canvas shows. */
    private fun oilAt(ax: Float, ay: Float, ra: Float, pa: Float, bx: Float, by: Float, rb: Float, pb: Float, back: Float, hand: Float) {
        val dx = bx - ax; val dy = by - ay; val len = hypot(dx, dy); val ux = dx / len; val uy = dy / len; val rm = max(ra, rb); val ex = rm + back + 1f
        val hairs = (brush.size * .42f).coerceIn(6f, 74f); val fog = Weave.fog; val soft = brush.softness; val thick = .35f + 1.3f * brush.amount; val far = 120f / max(brush.size, 8f); val paper = Grain.paper
        val lean = (-.55f * uy + .83f * ux) * hand   // how much a slope towards the first side faces the light
        val size = brush.size * .5f
        each(floor(min(ax, bx) - ex).toInt(), floor(min(ay, by) - ex).toInt(), ceil(max(ax, bx) + ex).toInt(), ceil(max(ay, by) + ex).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
            val m = w.mask; val tones = w.tone ?: Pool.floats().also { w.tone = it }
            for (yy in ly0 until ly1) for (xx in lx0 until lx1) {
                val px = ox + xx + .5f - ax; val py = oy + yy + .5f - ay; val along = px * ux + py * uy; if (along < -back || along > len + .8f) continue
                val t = (along / len).coerceIn(0f, 1f); val r = ra + (rb - ra) * t; val side = (px * uy - py * ux) * hand; val at = trail + along; val a = at * far
                val rough = (Weave.at(fog, a * 1.6f + barkAt, (if (side > 0) 300f else 90f) + barkAt) - .5f) * .16f * r; val d = kotlin.math.abs(side); if (d > r + rough + .5f) continue
                val q = side / max(r, .5f); val h = (q * .5f + .5f) * hairs; fun ridge(z: Float) = Weave.at(fog, z * 19f + barkAt, a * .55f + barkAt + 40) * .62f + Weave.at(fog, z * 47f + 77, a * .30f + barkAt) * .38f
                val load = pa + (pb - pa) * t - .16f * min(at / (brush.size * 9f), 1f) - .55f * Weave.step(brush.size * .22f, 0f, at) * (1 - .5f * soft)   // the brush sets down, and slowly runs dry
                val n0 = ridge(h); val dry = (load * 1.5f + .30f - n0 * .55f - paper[((oy + yy) and 511) * 512 + ((ox + xx) and 511)] * .30f - .18f * q * q) * 5f; if (dry <= 0f) continue
                val c = min(1f, (r + rough + .5f - d) / (r * soft * .5f + 1f)) * min(1f, dry); val i = yy * TS + xx; if (c <= .002f || c < m[i] * .98f) continue
                val slope = (ridge(h + .33f) - n0) * lean; val rim = Weave.step(.80f, .97f, d / (r + rough))
                val mixed = Weave.at(fog, h * 5f + barkAt + 200, a * .16f + 60) - .5f
                tones[i] = (.50f + slope * 2.4f * thick * min(1f, size / 5f) + rim * .20f * thick * (if (side > 0) -lean else lean) * -1f + mixed * .42f + (n0 - .5f) * .16f).coerceIn(0f, 1f); m[i] = max(m[i], c)
            }
            true
        }
    }

    /** Lays blocks one after the other along the stroke; each comes down as soon as the pen has passed its middle. */
    private fun blocks(x: Float, y: Float, r: Float) {
        val dx = x - lastX; val dy = y - lastY; val len = hypot(dx, dy); val k = min(1f, len / max(r * .8f, 1f)); if (trail == 0f) { dirX = dx / len; dirY = dy / len } else { dirX += (dx / len - dirX) * k; dirY += (dy / len - dirY) * k }
        while (blockAt + blockLong / 2 <= trail + len) {
            val f = ((blockAt + blockLong / 2 - trail) / len).coerceIn(0f, 1f); val l = hypot(dirX, dirY).coerceAtLeast(1e-3f)
            block(lastX + dx * f, lastY + dy * f, dirX / l, dirY / l, r, blockLong / 2); blockAt += blockLong; blockLong = brush.size * (1.05f + .95f * dice.nextFloat())
        }
        trail += len
    }

    /** Lays sheets of iron one after the other along the stroke; each covers the end of the one before it. */
    private fun sheets(x: Float, y: Float, r: Float) {
        val dx = x - lastX; val dy = y - lastY; val len = hypot(dx, dy); val k = min(1f, len / max(r * .8f, 1f)); if (trail == 0f) { dirX = dx / len; dirY = dy / len } else { dirX += (dx / len - dirX) * k; dirY += (dy / len - dirY) * k }
        while (blockAt + blockLong / 2 <= trail + len) { val f = ((blockAt + blockLong / 2 - trail) / len).coerceIn(0f, 1f); val l = hypot(dirX, dirY).coerceAtLeast(1e-3f); sheet(lastX + dx * f, lastY + dy * f, dirX / l, dirY / l, r, blockLong / 2 + r * .10f); blockAt += blockLong; blockLong = brush.size * (1.2f + 1.1f * dice.nextFloat()) }
        trail += len
    }

    /** One sheet around (cx, cy), [long] to each end and [high] to each side: waves that never run quite straight, dents, rust and small holes in it, nails near the ends. */
    private fun sheet(cx: Float, cy: Float, dx0: Float, dy0: Float, high: Float, long: Float) {
        if (high < .8f || long < .8f) return; val turn = (dice.nextFloat() - .5f) * .05f; val dx = dx0 - dy0 * turn; val dy = dy0 + dx0 * turn; val rust = brush.amount; val fog = Weave.fog; val own = (dice.nextFloat() - .5f) * .15f; val sx = dice.nextFloat() * 512; val sy = dice.nextFloat() * 512; val k = 130f / max(brush.size, 12f)
        val across = brush.form == 1; val wave = high * 2 / (10.5f / brush.grainSize.coerceIn(.4f, 4f)); val soft = min(1f, wave / 3.2f)
        for (t in turns) {
            val x0 = t.x(cx, cy); val y0 = t.y(cx, cy); val ax = t.dx(dx, dy); val ay = t.dy(dx, dy); val ex = kotlin.math.abs(ax) * long + kotlin.math.abs(ay) * high + 2; val ey = kotlin.math.abs(ay) * long + kotlin.math.abs(ax) * high + 2; val lit = if ((if (across) ax + ay else ax - ay) < 0) -1f else 1f
            each(floor(x0 - ex).toInt(), floor(y0 - ey).toInt(), ceil(x0 + ex).toInt(), ceil(y0 + ey).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
                val m = w.mask; val tones = w.tone ?: Pool.floats().also { w.tone = it }
                for (yy in ly0 until ly1) for (xx in lx0 until lx1) {
                    val px = ox + xx + .5f - x0; val py = oy + yy + .5f - y0; val s = px * ax + py * ay; val v = py * ax - px * ay; val es = long - kotlin.math.abs(s); val ev = high - kotlin.math.abs(v); if (es < -1f || ev < -1f) continue
                    // along the waves and across them, in parts of this sheet
                    val a = (if (across) v else s) * k; val c0 = (if (across) s else v) * k; val bent = (Weave.at(fog, a * .55f + sx, c0 * .35f + sy) - .5f) * 7f / k; val at = (if (across) s else v) + bent; val phase = at / wave * 6.2832f; val ridge = kotlin.math.cos(phase); val slope = kotlin.math.sin(phase) * lit
                    val n0 = Weave.at(fog, a * 1.3f + sy, c0 * 1.7f + sx) - .5f; val n1 = Weave.at(fog, a * 3.1f + sx, c0 * 5.5f + sy) - .5f; val big = Weave.at(fog, a * .62f + sx + 90, c0 * .8f + sy + 40)
                    // torn and bent edges
                    val nick = high * (.012f + .11f * rust * Weave.step(.10f, .34f, n0)); val d = min(es, ev) - nick + (if (across == (es < ev)) 0f else ridge * wave * .05f)
                    var c = min(1f, d + .5f); if (c <= 0f) continue
                    val eaten = Weave.step(.70f, .77f, big + n1 * .22f + (rust - 1f) * .36f); if (rust > .3f && eaten > 0f) c *= 1 - eaten; if (c <= 0f) continue
                    val i = yy * TS + xx; if (c < .98f && c <= m[i]) continue; if (c > m[i]) m[i] = c
                    val dent = .72f + .56f * Weave.at(fog, a * .8f + 200, c0 * .8f + sx); val spots = Weave.step(.80f - .62f * rust, 1.02f - .62f * rust, big + n1 * .30f + (.5f - ridge * .5f) * .16f)
                    // nails sit on the ridges, close to the ends
                    val end = if (across) ev else es; val row = kotlin.math.abs(end - high * .16f); val on = kotlin.math.abs(at / wave - Math.round(at / wave)) * wave; val which = Math.round(at / wave); val nail = if (which % 3 == 0) hypot(row, on) / max(high * .022f, .9f) else 9f
                    var z = .60f + own + soft * dent * (.17f * ridge + .15f * slope) + n1 * .16f + n0 * .07f + (Weave.at(fog, a * 9f + sy, c0 * 8f + sx) - .5f) * (.07f + .22f * rust) - spots * (.19f + .10f * n1) - Weave.step(high * .05f + 1.2f, 0f, d) * .20f
                    if (nail < 1f) z = .22f else if (nail < 1.9f) z -= .10f
                    tones[i] = z.coerceIn(0f, 1f)
                }
                true
            }
        }
    }

    /** Which way things stand on a wall that runs along (dx, dy): upright, or towards the third vanishing point if there is one. */
    private fun upright(x: Float, y: Float, dx: Float, dy: Float): FloatArray {
        val g = doc.perspective; var ux = 0f; var uy = -1f
        if (g.count == 3) { val l = hypot(g.x[2] - x, g.y[2] - y); if (l > 1f) { ux = (g.x[2] - x) / l; uy = (g.y[2] - y) / l } }
        if (kotlin.math.abs(dx * uy - dy * ux) < .30f) { ux = dy; uy = -dx }
        return floatArrayOf(ux, uy)
    }

    /** One block with straight sides around (cx, cy), [long] to each end and [high] to each side: a joint around it, worn edges, and corners that have broken off. */
    private fun block(cx: Float, cy: Float, dx: Float, dy: Float, high: Float, long: Float) {
        val u = upright(cx, cy, dx, dy); val wear = brush.amount; val soft = brush.softness; val k = (150f / max(brush.size, 24f)).coerceIn(.55f, 1.7f); val fog = Weave.fog; val own = (dice.nextFloat() - .5f) * .16f; val sx = dice.nextFloat() * 512; val sy = dice.nextFloat() * 512
        val gap = min(high * .045f, 5f) + .4f; val a = long - gap; val b = high - gap; if (a < .6f || b < .6f) return
        val broken = FloatArray(4) { val q = dice.nextFloat(); if (q < wear * .7f) high * (.15f + .55f * dice.nextFloat()) * wear else high * .03f }
        for (t in turns) {
            val x0 = t.x(cx, cy); val y0 = t.y(cx, cy); val ax = t.dx(dx, dy); val ay = t.dy(dx, dy); val ux = t.dx(u[0], u[1]); val uy = t.dy(u[0], u[1]); val det = ax * uy - ay * ux; val flat = kotlin.math.abs(det)
            val ex = kotlin.math.abs(ax) * a + kotlin.math.abs(ux) * b + 1; val ey = kotlin.math.abs(ay) * a + kotlin.math.abs(uy) * b + 1
            each(floor(x0 - ex).toInt(), floor(y0 - ey).toInt(), ceil(x0 + ex).toInt(), ceil(y0 + ey).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
                val m = w.mask; val tones = w.tone ?: Pool.floats().also { w.tone = it }
                for (yy in ly0 until ly1) for (xx in lx0 until lx1) {
                    val gx = ox + xx + .5f; val gy = oy + yy + .5f; val px = gx - x0; val py = gy - y0; val s = (px * uy - py * ux) / det; val v = (ax * py - ay * px) / det
                    val es = (a - kotlin.math.abs(s)) * flat; val ev = (b - kotlin.math.abs(v)) * flat; if (es < -.5f || ev < -.5f) continue
                    val n0 = Weave.at(fog, gx * k * 2.2f + sx, gy * k * 2.2f + sy) - .5f; val corner = broken[(if (s > 0) 1 else 0) + (if (v > 0) 2 else 0)]
                    // the nearest side, less what has crumbled off it; corners go in one piece
                    val nick = high * .10f * wear * Weave.step(.12f, .38f, n0); val d = min(min(es, ev) - nick, (es + ev) * .72f - corner * (1f + .8f * n0))
                    val c = min(1f, (d + .5f) / (high * soft * .10f + 1f)); if (c <= 0f) continue
                    val i = yy * TS + xx; if (c <= m[i]) continue; m[i] = c
                    val rim = Weave.step(high * .07f + 1.6f, 0f, d); val top = if (es < ev) (if (s * (if (ax < 0) -1 else 1) < 0) .5f else -.6f) else if (v > 0) 1f else -1f
                    tones[i] = (Stone.tone(gx * k + sx, gy * k + sy, wear) + own + rim * .26f * top).coerceIn(0f, 1f)
                }
                true
            }
        }
    }

    /** One length of old concrete. Its marks belong to the place, not to the stroke, so that several strokes make one wall. */
    private fun stone(ax: Float, ay: Float, ra: Float, bx: Float, by: Float, rb: Float) {
        val dx0 = bx - ax; val dy0 = by - ay; if (dx0 * dx0 + dy0 * dy0 < 1e-6f) return
        for (t in turns) {
            val x0 = t.x(ax, ay); val y0 = t.y(ax, ay); val x1 = t.x(bx, by); val y1 = t.y(bx, by); val dx = x1 - x0; val dy = y1 - y0; val inv = 1 / (dx * dx + dy * dy); val rm = max(ra, rb) + 2; val wear = brush.amount; val soft = brush.softness
            val k = (150f / max(brush.size, 24f)).coerceIn(.55f, 1.7f); val fog = Weave.fog
            each(floor(min(x0, x1) - rm).toInt(), floor(min(y0, y1) - rm).toInt(), ceil(max(x0, x1) + rm).toInt(), ceil(max(y0, y1) + rm).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
                val m = w.mask; val tones = w.tone ?: Pool.floats().also { w.tone = it }; val high = w.high ?: Pool.floats().also { w.high = it }
                for (yy in ly0 until ly1) for (xx in lx0 until lx1) {
                    val gx = ox + xx + .5f; val gy = oy + yy + .5f; val px = gx - x0; val py = gy - y0; val s = ((px * dx + py * dy) * inv).coerceIn(0f, 1f); val r = ra + (rb - ra) * s; val d = hypot(px - s * dx, py - s * dy); if (d > r + .5f) continue
                    // the edge has crumbled away in flat chips
                    val bite = r * (.05f + .30f * wear) * Weave.step(.30f, .85f, Weave.at(fog, gx * k * 1.9f + 31, gy * k * 1.9f)); val c = min(1f, (r + .5f - bite - d) / (r * soft * .5f + 1f)); if (c <= 0f) continue
                    // what lies deepest inside the stroke so far decides, or the moving front would leave its mark
                    val i = yy * TS + xx; val deep = r - bite - d + 1f; if (deep <= high[i]) continue; val had = high[i]; high[i] = deep; if (c > m[i]) m[i] = c
                    val wide = r * .10f + 2f; if (had > wide + 1f) continue
                    val rim = Weave.step(wide, 0f, deep - 1f) * wear * .22f * (if ((px - s * dx) * .5f + (py - s * dy) * .8f < 0) 1f else -1f)
                    tones[i] = (Stone.tone(gx * k, gy * k, wear) + rim).coerceIn(0f, 1f)
                }
                true
            }
        }
    }

    /**
     * Light on the ground of shallow water, or the foam where a wave ends. Both are parts of a net that lies still while the
     * pen uncovers it. The surf has its firm edge to the right of the stroke and frays to the left.
     */
    private fun lace(ax: Float, ay: Float, ra: Float, bx: Float, by: Float, rb: Float) {
        val surf = brush.tip == Tip.SURF; val much = brush.amount; val soft = brush.softness; val flat = if (surf) 1.9f else 1f + 3.2f * much; val k = 150f / max(8f, brush.size) * (if (surf) 1.25f else 1f)
        for (t in turns) { val x0 = t.x(ax, ay); val y0 = t.y(ax, ay); val x1 = t.x(bx, by); val y1 = t.y(bx, by); val dx = x1 - x0; val dy = y1 - y0; val l2 = dx * dx + dy * dy; if (l2 < 1e-6f) continue; val inv = 1 / l2; val len = sqrt(l2); val rm = max(ra, rb) + 2; val hand = t.hand
            each(floor(min(x0, x1) - rm).toInt(), floor(min(y0, y1) - rm).toInt(), ceil(max(x0, x1) + rm).toInt(), ceil(max(y0, y1) + rm).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
                val m = w.mask
                for (yy in ly0 until ly1) for (xx in lx0 until lx1) {
                    val gx = ox + xx + .5f; val gy = oy + yy + .5f; val px = gx - x0; val py = gy - y0; val s = ((px * dx + py * dy) * inv).coerceIn(0f, 1f); val r = ra + (rb - ra) * s; val ex = px - s * dx; val ey = py - s * dy; val d = hypot(ex, ey) / r; if (d >= 1f) continue; val i = yy * TS + xx; val c: Float
                    if (surf) {
                        // -1 out at sea .. 1 up the beach
                        val side = (dx * ey - dy * ex) / len / r * hand; val wave = (Weave.at(Weave.fog, gx * k * .8f, gy * k * .8f) - .5f) * .55f; val at = side - .30f - wave; if (at > .11f) continue
                        val rim = Weave.step(.11f, .045f, at) * Weave.step(-.11f, -.03f, at); val back = (-at / 1.25f).coerceIn(0f, 1f); val holes = Coast.light(gx * k, gy * k * flat, (1.05f - back * 1.35f) * (.55f + .9f * much)); c = max(rim, holes * Weave.step(1f, .25f, back) * .92f) * Weave.step(1f, 1f - .25f - .5f * soft, d)
                    } else c = Coast.light(gx * k, gy * k * flat, .25f + .5f * Weave.at(Weave.fog, gx * k * .7f + 50, gy * k * .7f * flat)) * Weave.step(1f, 1f - max(.06f, soft), d)
                    if (c > m[i]) m[i] = c }
                true } }
    }

    /** The tile as it was before this stroke, in its new colors: going over a place twice in one stroke changes nothing more. */
    private fun enhanced(w: Work): IntArray { val o = Pool.ints(); val t = brush.enhances; Px.read(w.before!!, o); var last = 0; var to = 0; for (i in 0 until TS * TS) { val p = o[i]; if (p ushr 24 == 0) continue; if (p != last) { last = p; to = Px.premul(t.of(Px.toArgb(p) and 0xFFFFFF), p ushr 24) }; o[i] = to }; return o }

    private fun before(k: Long): Bitmap? { val o = work[k]; return if (o != null) o.base else doc.pixels(layer, k) }

    /** What the filter makes of the whole tile. The pen then only decides where it shows. */
    private fun filtered(w: Work): IntArray {
        val o = Pool.ints(); val k = tileKey(w.tx, w.ty); val r = reveal
        if (r == null) brush.filter.tile(k, o, ::before) else { val b = r[k]; if (b != null) Px.read(b, o) else w.base.let { if (it != null) Px.read(it, o) else java.util.Arrays.fill(o, 0) } }
        return o
    }

    /** The tile as it looks [shiftX], [shiftY] further on: on this layer, or with all layers together. */
    private fun cloned(w: Work): IntArray {
        val o = Pool.ints(); val ox = w.tx * TS + shiftX; val oy = w.ty * TS + shiftY
        if (brush.form == 1) { Px.read(Render.region(doc, android.graphics.RectF(ox.toFloat(), oy.toFloat(), (ox + TS).toFloat(), (oy + TS).toFloat()), TS, TS, true), o); return o }
        java.util.Arrays.fill(o, 0); val a = Pool.ints()
        for (j in 0..1) for (i in 0..1) { val tx = (ox shr TS_SHIFT) + i; val ty = (oy shr TS_SHIFT) + j; val b = before(tileKey(tx, ty)) ?: continue; Px.read(b, a); val dx = tx * TS - ox; val dy = ty * TS - oy; val x0 = max(0, dx); val x1 = min(TS, dx + TS); if (x0 >= x1) continue
            for (y in max(0, dy) until min(TS, dy + TS)) System.arraycopy(a, (y - dy) * TS + x0 - dx, o, y * TS + x0, x1 - x0) }
        Pool.give(a); return o
    }

    /** A thin line, and threads from here to what was drawn nearby. */
    private fun web(x: Float, y: Float, p: Float) {
        val r = radius(p) * 2; val thin = max(.35f, brush.size * .008f); val a = alpha(p)
        thread(lastX, lastY, x, y, thin * 1.7f, .8f * a); var some = 0
        for (i in knots.size - 3 downTo 0) { val k = knots[i]; val dx = k[0] - x; val dy = k[1] - y; val d = hypot(dx, dy); if (d > r || d < thin * 6) continue; if (dice.nextFloat() > (1 - d / r) * brush.amount * .62f) continue
            if (brush.form == 1) thread(x + dx * .28f, y + dy * .28f, k[0] - dx * .28f, k[1] - dy * .28f, thin, .22f * a) else thread(x, y, k[0], k[1], thin, .22f * a); if (++some >= 14) break }
        knots.add(floatArrayOf(x, y)); if (knots.size > 6000) knots.subList(0, 1500).clear()
    }

    /** A straight thread, laid upon the others. */
    private fun thread(ax: Float, ay: Float, bx: Float, by: Float, half: Float, a: Float) {
        for (t in turns) { val x0 = t.x(ax, ay); val y0 = t.y(ax, ay); val x1 = t.x(bx, by); val y1 = t.y(bx, by); val dx = x1 - x0; val dy = y1 - y0; val l = hypot(dx, dy); if (l < .01f) continue; val e = half + 1; val nx = -dy / l; val ny = dx / l
            each(floor(min(x0, x1) - e).toInt(), floor(min(y0, y1) - e).toInt(), ceil(max(x0, x1) + e).toInt(), ceil(max(y0, y1) + e).toInt()) { w, ox, oy, lx0, ly0, lx1, ly1 ->
                for (yy in ly0 until ly1) { val py = oy + yy + .5f - y0
                    // only the few pixels of this row that lie on the line
                    var from = lx0; var to = lx1; if (kotlin.math.abs(nx) > .05f) { val mid = x0 - py * ny / nx - ox; val wide = e / kotlin.math.abs(nx) + 1; from = max(lx0, floor(mid - wide).toInt()); to = min(lx1, ceil(mid + wide).toInt()) }
                    for (xx in from until to) { val px = ox + xx + .5f - x0; val on = (px * dx + py * dy) / l; if (on < 0f || on > l) continue; val c = half + .5f - kotlin.math.abs(px * nx + py * ny); if (c <= 0f) continue; val i = yy * TS + xx; w.mask[i] += (1 - w.mask[i]) * min(c, min(1f, half * 2)) * a } }
                true } }
    }

    /** Fills the outline drawn so far. */
    private fun fill() {
        val todo = HashSet<Long>()
        for (t in turns) { val xs = floatArrayOf(t.x(lasso.l, lasso.t), t.x(lasso.r, lasso.t), t.x(lasso.l, lasso.b), t.x(lasso.r, lasso.b)); val ys = floatArrayOf(t.y(lasso.l, lasso.t), t.y(lasso.r, lasso.t), t.y(lasso.l, lasso.b), t.y(lasso.r, lasso.b))
            for (ty in (floor(ys.min()).toInt() shr TS_SHIFT)..(ceil(ys.max()).toInt() shr TS_SHIFT)) for (tx in (floor(xs.min()).toInt() shr TS_SHIFT)..(ceil(xs.max()).toInt() shr TS_SHIFT)) if (todo.size < 1500) todo.add(tileKey(tx, ty)) }
        val parts = todo.mapNotNull { workFor(keyX(it), keyY(it)) }
        spread(parts.size, parts.size > 1) { n -> val w = parts[n]; java.util.Arrays.fill(w.mask, 0f); for (t in turns) lasso.fill(t, w.mask, w.tx * TS.toFloat(), w.ty * TS.toFloat()); w.dirty(0, 0, TS, TS) }
    }

    /** Wet paint: the brush picks up what it meets, mixes it with its own color and lays that down again. */
    private fun knead(x: Float, y: Float, r: Float, press: Float, dx: Float, dy: Float) {
        val pick = dice.nextFloat(); val turn = dice.nextFloat() * 6.2832f; val s = prints.getOrNull((pick * prints.size).toInt().coerceAtMost(prints.size - 1)); val ax = if (brush.stamp?.facing == Stamp.Facing.ANY) kotlin.math.cos(turn) else dy; val ay = if (brush.stamp?.facing == Stamp.Facing.ANY) kotlin.math.sin(turn) else -dx
        for ((i, t) in turns.withIndex()) kneadAt(i, t.x(x, y), t.y(x, y), r, press, s?.level(r * 2), t.dx(ax, ay), t.dy(ax, ay))
    }
    private fun kneadAt(which: Int, cx: Float, cy: Float, r: Float, press: Float, tip: Sprite.Level?, upX: Float, upY: Float) {
        val wet = brush.amount; val step = max(1, (r / 5).toInt()); val u = FloatArray(4); var n = 0; val near = max(1f, r * .7f)
        var yy = floor(cy - near).toInt(); while (yy <= cy + near) { var xx = floor(cx - near).toInt(); while (xx <= cx + near) { if (hypot(xx - cx, yy - cy) <= near) { n++; val w = workFor(xx shr TS_SHIFT, yy shr TS_SHIFT); if (w != null) { val p = w.own!![(yy and 255) * TS + (xx and 255)]; for (q in 0..3) u[q] += (p ushr (q * 8) and 255).toFloat() } }; xx += step }; yy += step }
        if (n == 0) return; for (q in 0..3) u[q] = u[q] / n
        // what the hairs hold follows slowly, the more slowly the wetter it is
        val h = held[which] ?: u.copyOf().also { held[which] = it }; val take = .10f + .55f * (1 - wet); for (q in 0..3) h[q] += (u[q] - h[q]) * take
        val own = floatArrayOf((cRB and 255).toFloat(), (cAG and 255).toFloat(), (cRB ushr 16 and 255).toFloat()); val ha = h[3]
        // on empty paper there is nothing to mix with: then it is all the pen's own color, except for the pure blender
        val k = if (wet >= .995f) 1f else wet * .93f * ha / 255; val keep = Math.pow(wet.toDouble(), 6.0).toFloat(); val al = ha * keep + 255 * (1 - keep)
        val c = FloatArray(4); for (q in 0..2) { val old = if (ha > .5f) h[q] * 255 / ha else own[q]; c[q] = (own[q] + (old - own[q]) * k) * al / 255 }; c[3] = al
        val flow = (.10f + .32f * press) * opacity * (if (tip != null) 1.5f else 1f); val soft = max(brush.softness, .02f)
        val gx0 = floor(cx - r - 1).toInt(); val gy0 = floor(cy - r - 1).toInt(); val gx1 = ceil(cx + r + 1).toInt(); val gy1 = ceil(cy + r + 1).toInt(); val rx = -upY; val ry = upX; val m = (tip?.n ?: 2) / (2 * r); val mid = (tip?.n ?: 2) / 2f - .5f
        each(gx0, gy0, gx1, gy1) { w, ox, oy, lx0, ly0, lx1, ly1 ->
            val o = w.own!!
            for (y in ly0 until ly1) for (x in lx0 until lx1) {
                val px = ox + x + .5f - cx; val py = oy + y + .5f - cy; val f: Float
                if (tip == null) { val d = hypot(px, py); if (d >= r) continue; val q = min(1f, (r - d) / max(1f, r * soft)); f = q * q * (3 - 2 * q) * flow }
                else { val a = (px * rx + py * ry) * m + mid; val b = -(px * upX + py * upY) * m + mid; if (a < 0f || b < 0f || a >= tip.n - 1 || b >= tip.n - 1) continue; val ia = a.toInt(); val ib = b.toInt(); val fa = a - ia; val fb = b - ib; val j = ib * tip.n + ia; fun t(z: Int) = (tip.paint[z].toInt() and 255) / 255f
                    f = min(1f, ((t(j) * (1 - fa) + t(j + 1) * fa) * (1 - fb) + (t(j + tip.n) * (1 - fa) + t(j + tip.n + 1) * fa) * fb) * flow) }
                if (f <= .001f) continue
                val i = y * TS + x; val p = o[i]; val z = ((Grain.noise[i].toInt() + left.toInt() * 37) and 255) / 256f; fun ch(q: Int): Int { val v = (p ushr (q * 8) and 255).toFloat(); return (v + (c[q] - v) * f + z).toInt() }
                val na = ch(3).coerceIn(0, 255); o[i] = na shl 24 or (ch(2).coerceIn(0, na) shl 16) or (ch(1).coerceIn(0, na) shl 8) or ch(0).coerceIn(0, na)
            }
            true
        }
    }

    /** Drags the paint under the finger along: puts down some of what it carries and picks up some of what it meets. */
    private fun smudge(cx: Float, cy: Float, r: Float, press: Float) { for ((i, t) in turns.withIndex()) smudgeAt(i, t.x(cx, cy), t.y(cx, cy), r, press) }

    private fun smudgeAt(which: Int, cx: Float, cy: Float, r: Float, press: Float) {
        val rad = max(ceil(r).toInt(), 1); val size = 2 * rad + 1
        val x0 = floor(cx).toInt() - rad; val y0 = floor(cy).toInt() - rad
        val old = held[which]; val oldSize = heldSize[which]
        val fresh = old == null || oldSize != size
        val h = if (fresh) FloatArray(size * size * 4) else old!!
        if (fresh && old != null) {
            // pressure changed the size: keep the carried paint, centered
            val o = (oldSize - size) / 2
            for (y in 0 until size) for (x in 0 until size) {
                val a = (x + o).coerceIn(0, oldSize - 1); val b = (y + o).coerceIn(0, oldSize - 1)
                for (q in 0 until 4) h[(y * size + x) * 4 + q] = old[(b * oldSize + a) * 4 + q]
            }
        }
        held[which] = h; heldSize[which] = size
        val first = old == null; val wider = if (steady && fresh && old != null && size > oldSize) (size - oldSize) / 2 else 0   // a finger that gets broader has nothing on its sides yet
        val pull = (0.35f + 0.64f * brush.amount) * opacity
        val inner = r * (1f - brush.softness); val span = max(r - inner, 1f)
        for (ty in (y0 shr TS_SHIFT)..((y0 + size - 1) shr TS_SHIFT)) for (tx in (x0 shr TS_SHIFT)..((x0 + size - 1) shr TS_SHIFT)) {
            val w = workFor(tx, ty)
            val ox = tx * TS; val oy = ty * TS
            val lx0 = max(x0 - ox, 0); val lx1 = min(x0 + size - ox, TS); val ly0 = max(y0 - oy, 0); val ly1 = min(y0 + size - oy, TS)
            for (yy in ly0 until ly1) for (xx in lx0 until lx1) {
                val p = if (w == null) 0 else w.own!![yy * TS + xx]
                val k = ((oy + yy - y0) * size + ox + xx - x0) * 4
                val c0 = (p and 255).toFloat(); val c1 = ((p ushr 8) and 255).toFloat(); val c2 = ((p ushr 16) and 255).toFloat(); val c3 = (p ushr 24).toFloat()
                if (first) { h[k] = c0; h[k + 1] = c1; h[k + 2] = c2; h[k + 3] = c3; continue }
                if (wider > 0 && (xx + ox - x0 < wider || yy + oy - y0 < wider || xx + ox - x0 >= size - wider || yy + oy - y0 >= size - wider)) { h[k] = c0; h[k + 1] = c1; h[k + 2] = c2; h[k + 3] = c3; continue }
                val dx = ox + xx + 0.5f - cx; val dy = oy + yy + 0.5f - cy
                val d = sqrt(dx * dx + dy * dy)
                if (d < r && w != null) {
                    var f = min(1f, (r - d) / span); f = f * f * (3f - 2f * f) * pull * (0.3f + 0.7f * press)
                    val n0 = c0 + (h[k] - c0) * f; val n1 = c1 + (h[k + 1] - c1) * f; val n2 = c2 + (h[k + 2] - c2) * f; val n3 = c3 + (h[k + 3] - c3) * f
                    // noise instead of plain rounding, otherwise faint leftovers would stick for ever
                    val z = ((Grain.noise[yy * TS + xx].toInt() + left.toInt() * 37) and 255) / 256f
                    val a = min(255, (n3 + z).toInt())
                    w.own!![yy * TS + xx] = (a shl 24) or (min(a, (n2 + z).toInt()) shl 16) or (min(a, (n1 + z).toInt()) shl 8) or min(a, (n0 + z).toInt())
                }
                val take = 1f - pull * 0.97f
                h[k] += (c0 - h[k]) * take; h[k + 1] += (c1 - h[k + 1]) * take; h[k + 2] += (c2 - h[k + 2]) * take; h[k + 3] += (c3 - h[k + 3]) * take
            }
            if (!first && lx0 < lx1 && ly0 < ly1) w?.dirty(lx0, ly0, lx1, ly1)
        }
    }

    private fun spray(cx: Float, cy: Float, r: Float, flow: Float) { for (t in turns) sprayAt(t.x(cx, cy), t.y(cx, cy), r, flow) }

    private fun sprayAt(cx: Float, cy: Float, r: Float, flow: Float) {
        val gx0 = floor(cx - r - 1).toInt(); val gy0 = floor(cy - r - 1).toInt()
        val gx1 = ceil(cx + r + 1).toInt(); val gy1 = ceil(cy + r + 1).toInt()
        val inner = r * (1f - brush.softness); val span = max(r - inner, 1f)
        each(gx0, gy0, gx1, gy1) { w, ox, oy, lx0, ly0, lx1, ly1 ->
            val m = w.mask
            for (yy in ly0 until ly1) {
                val dy = oy + yy + 0.5f - cy
                val h = r * r - dy * dy
                if (h <= 0f) continue
                val half = sqrt(h)
                val a = max(lx0, floor(cx - half).toInt() - ox); val b = min(lx1, ceil(cx + half).toInt() - ox)
                for (xx in a until b) {
                    val dx = ox + xx + 0.5f - cx
                    val d = sqrt(dx * dx + dy * dy)
                    if (d >= r) continue
                    var c = (r - d) / span
                    c = if (c >= 1f) 1f else c * c * (3f - 2f * c)
                    val i = yy * TS + xx
                    m[i] += (1f - m[i]) * c * flow
                }
            }
            true
        }
    }

    private var done = false
    /** Blends everything collected since the last call into the layer. Returns true if pixels changed. */
    fun flush(): Boolean {
        if (mixed) return active && morph!!.flush(); if (flows) return active && flow!!.flush()
        var any = false
        if (active && brush.tip == Tip.PALM) unfold()
        if (active && brush.tip == Tip.SHAPE && lasso.due(done)) fill()
        if (!level.isNaN() && brush.tip != Tip.MIRROR && !brush.tip.kneads) reflect()
        val dirty = work.values.filter { it.l < it.r && it.t < it.b }; if (dirty.isEmpty()) return any
        clock++; heard?.let { h -> for (w in dirty) h(tileKey(w.tx, w.ty), w.l, w.t, w.r, w.b) }
        spread(dirty.size, dirty.size > 2) { n ->
            val w = dirty[n]; val s = scratch.get()!!
            if (brush.tip.kneads && !erase) {   // has worked on its pixels already
                val g = guard
                if (g == null) Px.write(w.bmp, w.own!!)
                else { w.base.let { if (it != null) Px.read(it, s.base) else java.util.Arrays.fill(s.base, 0) }; System.arraycopy(w.own!!, 0, s.out, 0, TS * TS); g.limit(tileKey(w.tx, w.ty), s.base, s.out); Px.write(w.bmp, s.out) }
            }
            else {
                w.base.let { if (it != null) Px.read(it, s.base) else java.util.Arrays.fill(s.base, 0) }; Px.read(w.bmp, s.out)
                // a leaf that unfolds also leaves places behind
                if (brush.tip == Tip.PALM || brush.tip == Tip.SHAPE) for (y in w.t until w.b) System.arraycopy(s.base, y * TS + w.l, s.out, y * TS + w.l, w.r - w.l)
                when {
                    erase -> blendErase(w, s.base, s.out)
                    brush.tip == Tip.GLOW -> blendGlow(w, s.base, s.out)
                    brush.tip == Tip.BLUR || brush.tip == Tip.ENHANCE || brush.tip == Tip.FILTER || brush.tip == Tip.CLONE -> blendBlur(w, s.base, s.out)
                    brush.tip == Tip.MIRROR -> blendMirror(w, s.base, s.out)
                    blend != PenBlend.NORMAL -> blendMixed(w, s.base, s.out)
                    else -> blendPaint(w, s.base, s.out)
                }
                // plain paint has kept to the outline by itself, more exactly than can be done afterwards
                guard?.limit(tileKey(w.tx, w.ty), s.base, s.out, w.l, w.t, w.r, w.b, shaped && (erase || brush.tip.reworks))
                Px.write(w.bmp, s.out)
            }
            w.l = TS; w.t = TS; w.r = 0; w.b = 0; w.touched = true; w.used = clock
        }
        for (w in dirty) layer.touch(tileKey(w.tx, w.ty))
        rest()
        return true
    }

    private fun blendPaint(w: Work, base: IntArray, out: IntArray) {
        val mask = w.mask
        val o = opacity * 256f; var rb = cRB; var ag = cAG; val tones = w.tone; val crinkle = brush.tip == Tip.CRINKLE
        val dither = brush.tip == Tip.SPRAY || brush.softness > 0.3f; val wet = brush.tip == Tip.WATER; val shaded = wet || tones != null || w.echoTone != null; val settles = wet || brush.tip == Tip.LEAVES; val crust = brush.tip == Tip.CRUST; val dries = brush.tip.settles; val rough = brush.stamp?.paper ?: 0f
        val echo = w.echo; val below = w.ty * TS + .5f - level
        for (y in w.t until w.b) for (i in y * TS + w.l until y * TS + w.r) {
            var m = mask[i]; val wavy = echo != null && echo[i] > m; if (wavy) m = echo!![i]
            if (m <= 0f) continue
            if (shaded) { val s = shades[shadeAt(w, i, if (wavy) w.echoTone else tones)]; rb = s and 0xFF00FF; ag = (s ushr 8) and 0xFF00FF }
            if (wet) m = wash(m, w, i) else if (crinkle) { val h = bump(w, i); m *= kotlin.math.abs(h) * PAPER * brush.crinkle; val s = if (h > 0) -1 else 0; rb = if (h > 0) s and 0xFF00FF else cRB; ag = if (h > 0) 0xFF00FF else cAG }
            if (settles) m *= 1f - .30f * Grain.press[cell(w, i)]
            if (crust) { m *= scrap(w, i); if (m <= 0f) continue }
            if (dries) { m = settled(m, w, i); if (m <= 0f) continue }
            if (rough > 0f) { m = Krita.rough(m, rough, Grain.paper[cell(w, i)]); if (m <= 0f) continue }
            if (wavy) m *= Water.sheen(w.tx * TS + (i and 255) + .5f, below + y)
            val n = if (dither) Grain.noise[i].toInt() and 255 else 128
            val f = m * o
            val a = if (dither) (f + n / 256f).toInt().coerceAtMost(256) else (f + 0.5f).toInt()
            val inv = 256 - a; val b = base[i]; val r = n or (n shl 16)
            if (shaped) {
                // as much color as there is paint to carry it
                val ba = b ushr 24; if (ba == 0) continue
                val q = ba + (ba ushr 7); val qrb = ((rb * q) ushr 8) and 0xFF00FF; val qag = (((ag and 255) * q) ushr 8) or (ba shl 16)
                val x = (b and 0xFF00FF) * inv + qrb * a + r; val z = ((b ushr 8) and 0xFF00FF) * inv + qag * a + r
                out[i] = ((x ushr 8) and 0xFF00FF) or (z and 0xFF00FF.inv()); continue
            }
            val x = (b and 0xFF00FF) * inv + rb * a + r
            val z = ((b ushr 8) and 0xFF00FF) * inv + ag * a + r
            out[i] = ((x ushr 8) and 0xFF00FF) or (z and 0xFF00FF.inv())
        }
    }

    private fun cell(w: Work, i: Int) = (((w.ty and 1) shl 8) + (i shr TS_SHIFT)) * 512 + ((w.tx and 1) shl 8) + (i and 255)

    /** Every color has scraps of its own, so that two coats do not come off in the same places. */
    private var scrapAt = 0.0

    /** What is left of the old render here. It belongs to the place, so that several strokes make one wall. */
    private fun scrap(w: Work, i: Int): Float {
        val k = .5 / brush.grainSize; val u = ((w.tx.toDouble() * TS + (i and 255)) * k) + scrapAt; val v = ((w.ty.toDouble() * TS + (i shr TS_SHIFT)) * k) + scrapAt * .37; val x = (u - floor(u / 512) * 512).toFloat(); val y = (v - floor(v / 512) * 512).toFloat()
        val t = .92f - .84f * brush.amount; return Fields.step(t - .035f, t + .035f, Fields.tex(Fields.scraps, x, y))
    }

    /** The bump of the paper pen here, in the size it is set to. It lies where the texture of the whole sheet has it, too. */
    private fun bump(w: Work, i: Int): Float {
        val g = brush.grainSize; if (g == 1f) return Grain.press[cell(w, i)]
        return Grain.pressAt((w.tx.toDouble() * TS + (i and 255) + .5) / g - .5, (w.ty.toDouble() * TS + (i shr TS_SHIFT) + .5) / g - .5)
    }

    private fun shadeAt(w: Work, i: Int, t: FloatArray?): Int {
        val v = if (t != null) t[i] else if (broad) pigment(w, i, 190f) else Grain.cloud[(cell(w, i) + 131 * 512 + 77) and (512 * 512 - 1)]
        return (v * 255f).toInt().coerceIn(0, 255)
    }

    /** In a very wide wash the pigment drifts further, so that no pattern shows. */
    private fun pigment(w: Work, i: Int, shift: Float): Float {
        val x = w.tx * TS + (i and 255).toFloat(); val y = w.ty * TS + (i shr TS_SHIFT).toFloat(); val k = 190f / brush.size
        return Weave.at(Weave.fog, x * k + shift, y * k + shift * .6f) * .82f + Grain.cloud[(cell(w, i) + shift.toInt()) and (512 * 512 - 1)] * .18f
    }

    /** Pigment gathers at the rim of a wet stroke and settles unevenly inside it. */
    private fun wash(depth: Float, w: Work, i: Int): Float {
        val c = if (broad) pigment(w, i, 0f) else Grain.cloud[cell(w, i)]
        val x = depth * (0.72f + 0.56f * c) - max(0f, .045f - depth * .3f) * (1.4f + 3f * Grain.press[cell(w, i)]) * ragged   // an uneven rim
        if (x <= 0f) return 0f
        val rise = min(1f, x * crisp)
        val fall = min(1f, x * 4.2f); val far = ((x - .2f) * 1.5f).coerceIn(0f, 1f)
        return rise * (1f - .34f * fall - .16f * far) * (0.66f + 0.46f * c)
    }

    /** All pen blend modes other than normal, on the paint of this layer. */
    private fun blendMixed(w: Work, base: IntArray, out: IntArray) {
        val mask = w.mask; val mode = blend; val wet = brush.tip == Tip.WATER
        var s0 = cRB and 255; var s1 = cAG and 255; var s2 = (cRB ushr 16) and 255; val crinkle = brush.tip == Tip.CRINKLE; val shaded = wet || w.tone != null || w.echoTone != null; val c0 = s0; val c1 = s1; val c2 = s2
        val echo = w.echo; val below = w.ty * TS + .5f - level; val rough = brush.stamp?.paper ?: 0f
        for (y in w.t until w.b) for (i in y * TS + w.l until y * TS + w.r) {
            var m = mask[i]; val wavy = echo != null && echo[i] > m; if (wavy) m = echo!![i]
            if (m <= 0f) continue
            if (shaded) { val s = shades[shadeAt(w, i, if (wavy) w.echoTone else w.tone)]; s0 = s and 255; s1 = (s ushr 8) and 255; s2 = (s ushr 16) and 255 }
            if (wet) m = wash(m, w, i) else if (crinkle) { val h = bump(w, i); m *= kotlin.math.abs(h) * PAPER * brush.crinkle; s0 = if (h > 0) 255 else c0; s1 = if (h > 0) 255 else c1; s2 = if (h > 0) 255 else c2 }
            if (brush.tip == Tip.CRUST) m *= scrap(w, i) else if (brush.tip.settles) m = settled(m, w, i) else if (rough > 0f) m = Krita.rough(m, rough, Grain.paper[cell(w, i)])
            if (wavy) m *= Water.sheen(w.tx * TS + (i and 255) + .5f, below + y)
            val a = (m * opacity * 255f + 0.5f).toInt(); val b = base[i]; val ba = b ushr 24
            val b0 = b and 255; val b1 = (b ushr 8) and 255; val b2 = (b ushr 16) and 255
            if (shaped && mode != PenBlend.INSIDE) {
                if (ba == 0 || mode == PenBlend.BEHIND) continue
                fun ch(p: Int, s: Int) = min(ba, (mode.mix(min(255, (p * 255 + ba / 2) / ba), s) * ba / 255 * a + p * (255 - a) + 127) / 255)
                out[i] = (ba shl 24) or (ch(b2, s2) shl 16) or (ch(b1, s1) shl 8) or ch(b0, s0); continue
            }
            if (mode == PenBlend.BEHIND) {
                val f = a * (255 - ba)
                val na = min(255, ba + (f + 127) / 255)
                out[i] = (na shl 24) or (min(na, b2 + (f * s2 + 32512) / 65025) shl 16) or (min(na, b1 + (f * s1 + 32512) / 65025) shl 8) or min(na, b0 + (f * s0 + 32512) / 65025)
                continue
            }
            if (mode == PenBlend.INSIDE) {
                out[i] = (ba shl 24) or (lay(b2, s2 * ba, a, ba) shl 16) or (lay(b1, s1 * ba, a, ba) shl 8) or lay(b0, s0 * ba, a, ba)
                continue
            }
            if (ba == 0) { out[i] = (a shl 24) or ((s2 * a + 127) / 255 shl 16) or ((s1 * a + 127) / 255 shl 8) or (s0 * a + 127) / 255; continue }
            val na = min(255, a + (ba * (255 - a) + 127) / 255)
            fun ch(p: Int, s: Int): Int {
                val straight = min(255, (p * 255 + ba / 2) / ba)
                val mixed = ((255 - ba) * s + ba * mode.mix(straight, s))   // times 255
                return min(na, (mixed * a / 255 + p * (255 - a) + 127) / 255)
            }
            out[i] = (na shl 24) or (ch(b2, s2) shl 16) or (ch(b1, s1) shl 8) or ch(b0, s0)
        }
    }

    private fun lay(p: Int, s255: Int, a: Int, ba: Int) = min(ba, (s255 / 255 * a + p * (255 - a) + 127) / 255)

    private fun blendErase(w: Work, base: IntArray, out: IntArray) {
        val mask = w.mask; val o = opacity * 256f
        for (y in w.t until w.b) for (i in y * TS + w.l until y * TS + w.r) {
            val m = max(mask[i], w.echo?.get(i) ?: 0f)
            if (m <= 0f) continue
            val inv = 256 - (m * o + 0.5f).toInt(); val b = base[i]
            val x = (b and 0xFF00FF) * inv + 0x800080
            val z = ((b ushr 8) and 0xFF00FF) * inv + 0x800080
            out[i] = ((x ushr 8) and 0xFF00FF) or (z and 0xFF00FF.inv())
        }
    }

    private fun blendBlur(w: Work, base: IntArray, out: IntArray) {
        val blur = w.blur ?: (when (brush.tip) { Tip.ENHANCE -> enhanced(w); Tip.FILTER -> filtered(w); Tip.CLONE -> cloned(w); else -> blurred(w) }).also { w.blur = it }
        val mask = w.mask; val o = opacity * 256f
        for (y in w.t until w.b) for (i in y * TS + w.l until y * TS + w.r) {
            val m = max(mask[i], w.echo?.get(i) ?: 0f)
            if (m <= 0f) continue
            val a = (m * o + 0.5f).toInt(); val inv = 256 - a; val b = base[i]; val s = blur[i]
            val x = (b and 0xFF00FF) * inv + (s and 0xFF00FF) * a + 0x800080
            val z = ((b ushr 8) and 0xFF00FF) * inv + ((s ushr 8) and 0xFF00FF) * a + 0x800080
            out[i] = ((x ushr 8) and 0xFF00FF) or (z and 0xFF00FF.inv())
        }
    }

    /** Carries what was just painted above the waterline over to the water below it. */
    private fun reflect() {
        for (w in work.values.filter { it.l < it.r && it.t < it.b && it.ty * TS + it.t < level }) {
            val ax = w.tx * TS + w.l; val bx = w.tx * TS + w.r; val ay = w.ty * TS + w.t; val by = min(w.ty * TS + w.b, level.toInt()); val far = ceil(Water.sway(level - ay)).toInt() + 1
            val gx0 = ax - far; val gx1 = bx + far; val gy0 = 2 * level.toInt() - by; val gy1 = 2 * level.toInt() - ay
            for (ty in (gy0 shr TS_SHIFT)..((gy1 - 1) shr TS_SHIFT)) for (tx in (gx0 shr TS_SHIFT)..((gx1 - 1) shr TS_SHIFT)) {
                val e = workFor(tx, ty) ?: continue
                val ox = tx * TS; val oy = ty * TS; val lx0 = max(gx0 - ox, 0); val lx1 = min(gx1 - ox, TS); val ly0 = max(gy0 - oy, 0); val ly1 = min(gy1 - oy, TS)
                if (lx0 >= lx1 || ly0 >= ly1) continue
                val echo = e.echo ?: Pool.floats().also { e.echo = it }; val tones = if (w.tone != null) e.echoTone ?: Pool.floats().also { e.echoTone = it } else null
                for (yy in ly0 until ly1) {
                    val d = oy + yy + .5f - level; val sy = level.toInt() * 2 - 1 - oy - yy; val row = sy shr TS_SHIFT; val at = (sy and 255) * TS
                    var from = Int.MIN_VALUE; var src: Work? = null; var s0 = 0f; var s1 = 0f
                    for (xx in lx0 until lx1) {
                        // the push changes slowly along a row, every eighth pixel is enough
                        val k = xx and 7; if (k == 0 || xx == lx0) { s0 = Water.shift((ox + xx - k).toFloat(), d); s1 = Water.shift((ox + xx - k + 8).toFloat(), d) }
                        val sx = ox + xx + s0 + (s1 - s0) * k / 8f; val ix = floor(sx).toInt(); val f = sx - ix
                        var v = 0f; var t = 0f
                        for (q in 0..1) {
                            val gx = ix + q; val part = if (q == 0) 1 - f else f; if (part == 0f) continue
                            if (gx shr TS_SHIFT != from) { from = gx shr TS_SHIFT; src = work[tileKey(from, row)]?.takeIf { !it.asleep } }
                            val s = src ?: continue; val c = s.mask[at + (gx and 255)] * part; v += c; s.tone?.let { t += it[at + (gx and 255)] * c }
                        }
                        val i = yy * TS + xx; echo[i] = v; if (tones != null && v > 0f) tones[i] = t / v
                    }
                }
                e.dirty(lx0, ly0, lx1, ly1)
            }
        }
    }

    private fun blendMirror(w: Work, base: IntArray, out: IntArray) {
        val seen = w.blur ?: mirrored(w).also { w.blur = it }
        val mask = w.mask; val o = opacity * 256f; val below = w.ty * TS + .5f - level
        for (y in w.t until w.b) for (i in y * TS + w.l until y * TS + w.r) {
            val s = seen[i]; if (mask[i] <= 0f || s ushr 24 == 0) continue
            val a = (mask[i] * o * Water.sheen(w.tx * TS + (i and 255) + .5f, below + y) + 0.5f).toInt(); val inv = 256 - ((s ushr 24) * a + 127) / 255; val b = base[i]
            val x = (b and 0xFF00FF) * inv + (s and 0xFF00FF) * a + 0x800080
            val z = ((b ushr 8) and 0xFF00FF) * inv + ((s ushr 8) and 0xFF00FF) * a + 0x800080
            out[i] = ((x ushr 8) and 0xFF00FF) or (z and 0xFF00FF.inv())
        }
    }

    /** What this tile shows of everything visible above the waterline. */
    private fun mirrored(w: Work): IntArray {
        val out = Pool.ints(); java.util.Arrays.fill(out, 0)
        val ox = w.tx * TS; val oy = w.ty * TS; val line = level.toInt(); val y0 = max(oy, line); if (y0 >= oy + TS) return out
        val far = ceil(Water.sway((oy + TS - line).toFloat())).toInt() + 2; val left = ox - far; val wide = TS + 2 * far; val top = 2 * line - oy - TS; val high = 2 * line - y0 - top
        val pic = Render.region(doc, android.graphics.RectF(left.toFloat(), top.toFloat(), (left + wide).toFloat(), (top + high).toFloat()), wide, high, true)
        val px = IntArray(wide * high); Px.read(pic, px)
        for (yy in y0 - oy until TS) {
            val d = oy + yy + .5f - level; val row = (2 * line - 1 - oy - yy - top) * wide
            for (xx in 0 until TS) {
                val sx = ox + xx + Water.shift((ox + xx).toFloat(), d) - left; val ix = floor(sx).toInt().coerceIn(0, wide - 2); val f = ((sx - ix) * 256).toInt().coerceIn(0, 256)
                val a = px[row + ix]; val b = px[row + ix + 1]; if (a or b == 0) continue
                out[yy * TS + xx] = ((((a and 0xFF00FF) * (256 - f) + (b and 0xFF00FF) * f) ushr 8) and 0xFF00FF) or ((((a ushr 8) and 0xFF00FF) * (256 - f) + ((b ushr 8) and 0xFF00FF) * f) and 0xFF00FF.inv())
            }
        }
        return out
    }

    /** The tile as it was before the stroke, softened by three box blurs (close to a Gaussian). */
    private fun blurred(w: Work): IntArray {
        val rad = blurRadius; val pad = rad * 3; val size = TS + 2 * pad
        var a = IntArray(size * size); var b = IntArray(size * size)
        for (j in -1..1) for (i in -1..1) {
            val k = tileKey(w.tx + i, w.ty + j)
            val src: IntArray
            val own = work[k]
            val bmp = (if (own != null) own.base else doc.pixels(layer, k)) ?: continue
            src = Pool.ints(); Px.read(bmp, src)
            val ox = pad + i * TS; val oy = pad + j * TS
            val sx0 = max(0, -ox); val sx1 = min(TS, size - ox)
            for (y in max(0, -oy) until min(TS, size - oy)) System.arraycopy(src, y * TS + sx0, a, (oy + y) * size + ox + sx0, sx1 - sx0)
            Pool.give(src)
        }
        repeat(3) { boxTransposed(a, b, size, rad); boxTransposed(b, a, size, rad) }
        val out = Pool.ints()
        for (y in 0 until TS) System.arraycopy(a, (y + pad) * size + pad, out, y * TS, TS)
        return out
    }

    private fun boxTransposed(src: IntArray, dst: IntArray, s: Int, r: Int) {
        val div = 2 * r + 1; val half = div / 2; val mul = 65536 / div + 1
        for (y in 0 until s) {
            val row = y * s
            var c0 = 0; var c1 = 0; var c2 = 0; var c3 = 0
            for (x in 0..min(r, s - 1)) { val p = src[row + x]; c0 += p and 255; c1 += (p ushr 8) and 255; c2 += (p ushr 16) and 255; c3 += p ushr 24 }
            var o = y
            for (x in 0 until s) {
                dst[o] = (((c0 + half) * mul) ushr 16) or ((((c1 + half) * mul) ushr 16) shl 8) or
                        ((((c2 + half) * mul) ushr 16) shl 16) or ((((c3 + half) * mul) ushr 16) shl 24)
                o += s
                if (x + r + 1 < s) { val p = src[row + x + r + 1]; c0 += p and 255; c1 += (p ushr 8) and 255; c2 += (p ushr 16) and 255; c3 += p ushr 24 }
                if (x - r >= 0) { val p = src[row + x - r]; c0 -= p and 255; c1 -= (p ushr 8) and 255; c2 -= (p ushr 16) and 255; c3 -= p ushr 24 }
            }
        }
    }

    /** Finishes the stroke and returns the undo step, or null when nothing changed. */
    fun end(): Edit? {
        if (!active) return null
        if (mixed) { active = false; return morph!!.end() }; if (flows) { active = false; return flow!!.end(!patient) }
        if (n >= 2) { line(x1, y1, p1); if (brush.tip == Tip.VEIL && !erase && drawn) leave() }
        else if (n == 1 && !drawn) {
            if (brush.tip == Tip.SMUDGE && !erase || brush.tip == Tip.SHAPE) {}
            else if (brush.tip == Tip.MIX && !erase) repeat(4) { knead(x0, y0, radius(p0), alpha(p0), 0f, -1f) }
            else if (brush.tip == Tip.WEB) thread(x0 - .5f, y0, x0 + .5f, y0, max(.6f, brush.size * .012f), 1f)
            else if (brush.tip == Tip.STAMP) repeat(if (brush.stamp!!.scatter > .5f) 4 else if (brush.stamp!!.flow < .6f) 3 else 1) { print(x0, y0, radius(p0), alpha(p0), 0f, -1f) }
            else if (brush.tip.stamps && brush.tip != Tip.SPRAY && brush.tip != Tip.BLUR) repeat(if (brush.tip == Tip.LEAVES) 1 else if (brush.tip == Tip.CLOUD) 3 else 6) { print(x0, y0, radius(p0), alpha(p0), 0f, -1f) }
            else if (brush.tip.stamps) repeat(8) { spray(x0, y0, radius(p0), 0.12f * alpha(p0)) }
            else if (brush.tip == Tip.BARK) { val r = radius(p0); bark(x0, y0 + r * .5f, r, x0, y0 - r * .5f, r, 3) }
            else if (brush.tip == Tip.PALM) palm.sprout(x0, y0, radius(p0))
            else if (brush.tip == Tip.GLOSS) { val r = radius(p0); for (t in turns) gloss(t.x(x0, y0), t.y(x0, y0), r, t.x(x0, y0), t.y(x0, y0), r) }
            else if (brush.tip == Tip.IRON) sheet(x0, y0, 1f, 0f, radius(p0), radius(p0) * 1.5f)
            else if (brush.tip == Tip.CONCRETE && brush.form == 1) block(x0, y0, 1f, 0f, radius(p0), radius(p0) * 1.4f)
            else if (brush.tip == Tip.CONCRETE) stone(x0 - .5f, y0, radius(p0), x0 + .5f, y0, radius(p0))
            else if (brush.tip == Tip.HAIR || brush.tip == Tip.OIL || brush.tip == Tip.VEIL) { if (brush.tip == Tip.VEIL) trail = brush.size; sweep(x0, y0 - radius(p0) * .8f, radius(p0), p0, x0, y0 + radius(p0) * .8f, radius(p0) * .6f, p0 * .6f) }
            else if (brush.tip == Tip.BRISTLE) bristle(x0 - radius(p0) * .4f, y0, radius(p0), p0, x0 + radius(p0) * .4f, y0, radius(p0), p0)
            else capsule(x0, y0, radius(p0), alpha(p0), x0, y0, radius(p0), alpha(p0))
        }
        // the last sheet is cut to the length that is left
        if (brush.tip == Tip.IRON && n >= 2 && trail - blockAt > brush.size * .25f) { val l = hypot(dirX, dirY).coerceAtLeast(1e-3f); val half = (trail - blockAt) / 2; sheet(lastX - dirX / l * half, lastY - dirY / l * half, dirX / l, dirY / l, radius(lastP), half + radius(lastP) * .10f) }
        if (brush.tip == Tip.BARK && trail > 0f && n >= 2) { val q = max(1f, radius(lastP) * .04f); bark(lastX, lastY, radius(lastP), lastX + dirX * q, lastY + dirY * q, radius(lastP), 2) }
        done = true; flush(); done = false
        active = false
        val old = HashMap<Long, Bitmap?>()
        val all = work.entries.toList(); val same = BooleanArray(all.size); val blank = BooleanArray(all.size)
        spread(all.size, all.size > 4) { n ->
            val w = all[n].value; val q = scratch.get()!!; if (!w.touched) { same[n] = true; return@spread }
            w.before.let { if (it != null) Px.read(it, q.base) else java.util.Arrays.fill(q.base, 0) }; Px.read(w.bmp, q.out)
            same[n] = q.out.contentEquals(q.base); if (erase) blank[n] = q.out.all { it == 0 }
        }
        for ((n, e) in all.withIndex()) {
            val k = e.key; val w = e.value
            if (same[n]) layer.setBitmap(k, w.before) else { old[k] = w.before; if (blank[n]) layer.setBitmap(k, null) }
            w.release()
        }
        work.clear()
        return if (old.isEmpty()) null else TileEdit(layer, old)
    }

    fun cancel() {
        if (!active) return
        active = false; if (mixed) { morph!!.cancel(); return }; if (flows) { flow!!.cancel(); return }
        for ((k, w) in work) { layer.setBitmap(k, w.before); w.release() }
        work.clear()
    }

    /** Reuses the big per-tile arrays so that drawing causes no garbage collection hiccups. */
    private object Pool {
        private val i = ArrayDeque<IntArray>(); private val f = ArrayDeque<FloatArray>()
        @Synchronized fun ints(): IntArray = i.removeLastOrNull() ?: IntArray(TS * TS)
        @Synchronized fun floats(): FloatArray = f.removeLastOrNull()?.also { java.util.Arrays.fill(it, 0f) } ?: FloatArray(TS * TS)
        @Synchronized fun give(a: IntArray) { if (i.size < 96) i.addLast(a) }
        @Synchronized fun give(a: FloatArray) { if (f.size < 48) f.addLast(a) }
    }

    private class Scratch { val base = IntArray(TS * TS); val out = IntArray(TS * TS) }

    companion object {
        /** Makes the random shapes of today differ from yesterday's. */
        var salt = 0L
        /** For tests: how many tiles may keep their masks. */
        internal var limit = 0
        private val scratch = object : ThreadLocal<Scratch>() { override fun initialValue() = Scratch() }
        private val EMPTY = FloatArray(0); private const val HAIRS = Grain.HAIRS; private const val PAPER = .20f
        /** From one window to the next, in halves of the pen's width. */
        private const val PITCH = 1.35f }
}

/** Seamlessly repeating textures, generated once. */
object Grain {
    /** Works out every texture and stamp ahead of time, off the main thread, so that no pen hesitates on its first stroke. */
    fun warm() { paper; wax; hairs; press; noise; Clouds.warm(); Bark.warm(); Sprite.clumps; Sprite.waves; Sprite.wisps; Sprite.sparks; Sprite.bubble; Stone.warm(); Fields.scraps; Sprite.tufts; Sprite.leaf; Sprite.birds; sheet; Sprite.blades; Sprite.blossom; Sprite.heart; Sprite.dot; for (b in Brush.all(1f)) b.stamp?.let { Stamps.of(it) } }

    /** 512 x 512 paper heights, 0..1. */
    val paper: FloatArray by lazy {
        val s = 512; val rnd = Random(7)
        val a = FloatArray(s * s) { rnd.nextFloat() }
        val fine = soften(a); val coarse = soften(soften(soften(FloatArray(s * s) { rnd.nextFloat() })))
        val mix = FloatArray(s * s) { fine[it] + (coarse[it] - 0.5f) * 1.1f }
        even(mix)
    }

    /** Broader bumps for the crayon. */
    val wax: FloatArray by lazy { val rnd = Random(19); var a = FloatArray(512 * 512) { rnd.nextFloat() }; repeat(5) { a = soften(a) }; even(a) }

    private fun soften(src: FloatArray): FloatArray {
        val s = 512; val o = FloatArray(s * s)
        for (y in 0 until s) for (x in 0 until s) {
            var v = 0f
            for (j in -1..1) for (i in -1..1) v += src[((y + j) and 511) * s + ((x + i) and 511)] * (if (i == 0 && j == 0) 4f else if (i == 0 || j == 0) 2f else 1f)
            o[y * s + x] = v / 16f
        }
        return o
    }

    /** Spreads heights to a flat distribution so that pressure maps evenly to coverage. */
    private fun even(a: FloatArray): FloatArray {
        val order = a.sortedArray()
        return FloatArray(a.size) { i -> var q = order.binarySearch(a[i]); if (q < 0) q = -q - 1; q / a.size.toFloat() }
    }

    const val HAIRS = 96
    /** Length of each hair of the dry brush, 0 = longest. */
    val hairs: FloatArray by lazy { val r = Random(23); FloatArray(HAIRS) { val v = r.nextFloat(); v * v * 0.35f + v * 0.65f } }

    /** 512 x 512 seamless soft clouds, 0..1, for watercolor pigment. */
    val cloud: FloatArray by lazy {
        val s = 512; val out = FloatArray(s * s); val rnd = Random(31)
        for ((cells, weight) in listOf(8 to .5f, 16 to .3f, 32 to .2f)) {
            val grid = FloatArray(cells * cells) { rnd.nextFloat() }; val step = s / cells
            for (y in 0 until s) for (x in 0 until s) {
                val gx = x / step; val gy = y / step
                var fx = (x % step) / step.toFloat(); var fy = (y % step) / step.toFloat()
                fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy)
                fun at(a: Int, b: Int) = grid[(b % cells) * cells + a % cells]
                val top = at(gx, gy) + (at(gx + 1, gy) - at(gx, gy)) * fx; val low = at(gx, gy + 1) + (at(gx + 1, gy + 1) - at(gx, gy + 1)) * fx
                out[y * s + x] += (top + (low - top) * fy) * weight
            }
        }
        for (i in out.indices) out[i] = ((out[i] - .5f) * 1.7f + .5f).coerceIn(0f, 1f)
        out
    }

    /**
     * 512 x 512 seamless watercolor paper, lit from the upper left: above 0 where a bump catches the light, below 0
     * on its far side.
     */
    val press: FloatArray by lazy {
        val r = Random(12); val a = FloatArray(512 * 512) { r.nextFloat() - .5f }
        val small = box(box(box(a, 2), 2), 2); val wide = box(box(box(a, 5), 5), 5)
        val h = FloatArray(a.size) { small[it] - wide[it] * .8f }
        val o = FloatArray(a.size) { i -> val y = i shr 9; val x = i and 511; h[(((y + 2) and 511) shl 9) + ((x + 2) and 511)] - h[(((y - 1) and 511) shl 9) + ((x - 1) and 511)] }
        val mean = o.sumOf { kotlin.math.abs(it).toDouble() }.toFloat() / o.size
        FloatArray(o.size) { (o[it] / mean * .13f).coerceIn(-.5f, .5f) }
    }

    /** [press] between its points, for bumps of another size. */
    fun pressAt(x: Double, y: Double): Float {
        val x0 = kotlin.math.floor(x); val y0 = kotlin.math.floor(y); val fx = (x - x0).toFloat(); val fy = (y - y0).toFloat()
        val a = x0.toLong().toInt() and 511; val b = (a + 1) and 511; val t = (y0.toLong().toInt() and 511) shl 9; val u = (t + 512) and (512 * 512 - 1)
        val p = press; val top = p[t + a] + (p[t + b] - p[t + a]) * fx; val low = p[u + a] + (p[u + b] - p[u + a]) * fx
        return top + (low - top) * fy
    }

    /** The same paper as a picture to lay over a whole drawing: shadow and light only. */
    val sheet by lazy { lit(1f) }
    /** And once more with [ROUGH] times the contrast, for paper that is to be more crinkled than usual. */
    val rough by lazy { lit(ROUGH) }
    const val ROUGH = 4f

    private fun lit(times: Float): android.graphics.Bitmap {
        val px = IntArray(512 * 512) { val h = press[it]; val a = (kotlin.math.abs(h) * .13f * times * 255f + .5f).toInt(); (a shl 24) or if (h > 0) a * 0x10101 else 0 }
        return Px.bitmap(512, 512).apply { setHasMipMap(true); Px.write(this, px) }
    }

    /** Average over (2r + 1) squared pixels, seamless. */
    private fun box(src: FloatArray, r: Int): FloatArray {
        var a = src
        repeat(2) {
            val o = FloatArray(a.size); val n = 2 * r + 1f
            for (y in 0 until 512) { val row = y shl 9; var s = 0f; for (x in -r..r) s += a[row + (x and 511)]; for (x in 0 until 512) { o[(x shl 9) + y] = s / n; s += a[row + ((x + r + 1) and 511)] - a[row + ((x - r) and 511)] } }
            a = o
        }
        return a
    }

    /** One tile of rounding noise that keeps soft gradients free of visible steps. */
    val noise: ByteArray by lazy { ByteArray(TS * TS).also { Random(11).nextBytes(it) } }
}
