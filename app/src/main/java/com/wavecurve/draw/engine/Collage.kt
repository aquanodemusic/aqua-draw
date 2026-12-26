package com.wavecurve.draw.engine

import java.util.Random
import java.util.stream.IntStream
import kotlin.math.*

/** Painted pictures and what has been cut out of them. Whoever starts the engine says where they are kept. */
object Pictures {
    /** A picture: red, green, blue and cover of every pixel. [scale]: how many of its pixels make one of the drawing it comes from. */
    class Img(val w: Int, val h: Int, val px: IntArray)
    /** Opens a picture by its name, made smaller by a whole number. */
    @Volatile var open: ((String, Int) -> Img?)? = null
    private val kept = HashMap<String, java.lang.ref.SoftReference<Img>>()
    /** Lets go of all of them, when nobody is looking for a place any more. */
    fun forget() { synchronized(kept) { kept.clear() }; Light.forget() }
    /** Small ones are kept as long as there is room, because one looks for a place for a while. */
    fun get(name: String, less: Int): Img { val k = "$name/$less"; if (less >= 2) synchronized(kept) { kept[k]?.get()?.let { return it } }; val i = open?.invoke(name, less) ?: error("no picture $name"); if (less >= 2) synchronized(kept) { kept[k] = java.lang.ref.SoftReference(i) }; return i }
}

/**
 * Water City, Lived-In Halls and Greenery. They are put together from painted pictures: sky, clouds, water, houses,
 * steel and leaves were cut out of them, and every seed arranges them anew. What is new about a place (what the water
 * mirrors, where shadows fall, which colors things have) is worked out here.
 */
internal class Collage(private val spec: Spec, private val w: Int, private val h: Int, private val fine: Boolean) {
    private val m = Palette.of(spec); private val own = Palette.of(Spec(spec.place, Mood.OWN)); private val rnd = Random(spec.seed * 5147L + spec.place.ordinal * 881L)
    private fun r(a: Float, b: Float) = a + (b - a) * rnd.nextFloat()
    private fun pick(p: Float) = rnd.nextFloat() < p
    private fun mix(a: Int, b: Int, k: Float) = Fields.mix(a, b, k)
    private val short = min(w, h).toFloat(); private val unit = short / 1000f

    /**
     * One of the pictures. [w], [h]: the size its places are measured in, [line]: height of the horizon, [x], [y]: what
     * to look at first, [points]: where its lines meet. Its mask tells what is near (red), further away (green) and far
     * away or water (blue).
     */
    class Base(val name: String, val w: Float, val h: Float, val line: Float, val x: Float, val y: Float, val sky: IntArray = IntArray(0), val points: FloatArray = floatArrayOf(-900f, 0f, 1700f, 0f, 350f, 3000f), val room: Room? = null)
    /** How much further than the picture that goes which lies behind it, as parts of its size. */
    class Room(val left: Float, val top: Float, val wide: Float, val high: Float)

    // ---------------------------------------------------------------- where one looks

    private val base: Base; private val free: Boolean; private val flip: Float
    /** Pixels of the picture for one pixel of the drawing, what is in the middle, and how it is tilted. */
    private val zoom: Float; private val midX: Float; private val midY: Float; private val ca: Float; private val sa: Float
    /** Size of what can be seen in all, in the measure of the drawings. */
    private val wide: Float; private val high: Float; private var line = 0f

    init {
        val n = spec.seed; val all = if (spec.place == Place.SUNKEN) CITY else if (spec.place == Place.HALL) HALLS else GREEN; val first = n in 1..all.size
        base = all[if (first) n - 1 else Fields.hash(n, 7, 3).and(4095) % all.size]; free = spec.place == Place.SUNKEN && !first; val turned = !first && Fields.at(n, 3, 9) < .5f; flip = if ((spec.sun > 0f) != turned) -1f else 1f
        val near = spec.near.coerceIn(.3f, 6f); val closer = if (first) 1f else 1f + .30f * Fields.at(n, 5, 9)
        if (free) { wide = 712f * w / short; high = 712f * h / short; line = high * r(.24f, .40f); zoom = short / 712f * near; midX = 0f; midY = high / 2 } else { val z = max(w / base.w, h / base.h) * closer; wide = w / z; high = h / z; zoom = z * near; line = base.line; val at = base.x.coerceIn(min(wide / 2, base.w / 2), max(base.w - wide / 2, base.w / 2)) + (if (first) 0f else (Fields.at(n, 6, 9) - .5f) * max(0f, base.w - wide) * .6f); midX = if (base.w > wide) at.coerceIn(wide / 2, base.w - wide / 2) else base.w / 2; midY = base.y.coerceIn(min(high / 2, base.h / 2), max(base.h - high / 2, base.h / 2)) }
        val a = spec.tilt * .0174533f; ca = cos(a); sa = sin(a)
    }
    /** Turning and looking up move the picture; [deep] is 1 for what stands at a usual distance, and more for what is close. */
    private fun panX(deep: Float) = keep(midX + spec.turn * flip * min(wide, high) / 52f * deep, scale(deep), w * abs(ca) + h * abs(sa), base.w)
    private fun panY(deep: Float) = keep(midY - spec.rise * min(wide, high) / 52f * deep, scale(deep), w * abs(sa) + h * abs(ca), base.h)
    /** Pictures end at their edges, unless they are to be tiled: then one can neither look past them nor go so far away that they get too small. */
    private val bound get() = !free && !spec.tile && !spec.deep
    private fun scale(deep: Float): Float { val z = if (deep > 1f) zoom * (1 + (deep - 1) * .5f * (spec.near - 1).coerceIn(-.5f, 1f)) else zoom; return if (!bound) z else max(z, max((w * abs(ca) + h * abs(sa)) / base.w, (w * abs(sa) + h * abs(ca)) / base.h)) }
    private fun keep(at: Float, z: Float, seen: Float, all: Float): Float { if (!bound) return at; val half = seen / 2 / z; return if (half * 2 >= all) all / 2 else at.coerceIn(half, all - half) }

    /** Something flat in the picture: [x], [y] of its upper left corner, [k] of its pixels to one of the drawing. */
    private inner class Cut(val img: Pictures.Img, val k: Float, var x: Float = 0f, var y: Float = 0f, var size: Float = 1f, var turned: Boolean = false, val twice: Int = 0) {
        val wide get() = img.w / k * size * (if (twice != 0) 2 else 1); val high get() = img.h / k * size
        /** Color at a point of the drawing, or 0. */
        fun at(px: Float, py: Float): Int {
            var u = (px - x) / wide; val v = (py - y) / high; if (u < 0f || u >= 1f || v < 0f || v >= 1f) return 0; if (turned) u = 1 - u
            // cut off by the edge of its picture: its mirror image goes on from there
            if (twice != 0) { u *= 2; if (twice > 0) { if (u > 1) u = 2 - u } else u = if (u < 1) 1 - u else u - 1 }
            return pixel(img, u * img.w - .5f, v * img.h - .5f)
        }
        /** Lowest solid row of every column, in pixels of the picture. */
        val foot: IntArray by lazy(LazyThreadSafetyMode.PUBLICATION) { IntArray(img.w) { c -> var j = img.h - 1; while (j >= 0 && (img.px[j * img.w + c] ushr 24) < 128) j--; j } }
        fun base(px: Float): Float { var u = (px - x) / wide; if (u < 0f || u >= 1f) return -1f; if (turned) u = 1 - u; if (twice != 0) { u *= 2; if (twice > 0) { if (u > 1) u = 2 - u } else u = if (u < 1) 1 - u else u - 1 }; val f = foot[(u * img.w).toInt().coerceIn(0, img.w - 1)]; return if (f < img.h * .3f) -1f else y + (f + 1f) / img.h * high }
        val low: Float by lazy(LazyThreadSafetyMode.PUBLICATION) { (foot.max() + 1f) / img.h }
        var moss = 0f; var gloss = 0f; var seed = 0
    }

    private fun pixel(i: Pictures.Img, x: Float, y: Float): Int {
        val a = floor(x).toInt(); val b = floor(y).toInt(); val u = ((x - a) * 256).toInt(); val v = ((y - b) * 256).toInt(); val x0 = a.coerceIn(0, i.w - 1); val x1 = (a + 1).coerceIn(0, i.w - 1); val y0 = b.coerceIn(0, i.h - 1) * i.w; val y1 = (b + 1).coerceIn(0, i.h - 1) * i.w; val c0 = i.px[y0 + x0]; val c1 = i.px[y0 + x1]; val c2 = i.px[y1 + x0]; val c3 = i.px[y1 + x1]
        val k0 = (256 - u) * (256 - v); val k1 = u * (256 - v); val k2 = (256 - u) * v; val k3 = u * v; val a0 = c0 ushr 24; val a1 = c1 ushr 24; val a2 = c2 ushr 24; val a3 = c3 ushr 24; val cover = (a0 * k0 + a1 * k1 + a2 * k2 + a3 * k3) ushr 16; if (cover == 0) return 0
        if (a0 == 255 && a1 == 255 && a2 == 255 && a3 == 255) { fun c(s: Int) = ((c0 ushr s and 255) * k0 + (c1 ushr s and 255) * k1 + (c2 ushr s and 255) * k2 + (c3 ushr s and 255) * k3) ushr 16
            return (255 shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0) }
        val q0 = a0 * (k0 shr 4); val q1 = a1 * (k1 shr 4); val q2 = a2 * (k2 shr 4); val q3 = a3 * (k3 shr 4); val all = max(1, q0 + q1 + q2 + q3); fun c(s: Int) = (((c0 ushr s and 255).toLong() * q0 + (c1 ushr s and 255).toLong() * q1 + (c2 ushr s and 255).toLong() * q2 + (c3 ushr s and 255).toLong() * q3) / all).toInt()
            return (cover shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }

    // ---------------------------------------------------------------- colors

    /** Turns the colors of one kind of thing into those that have been chosen: a table of 17 steps for red, green and blue. */
    private inner class Dye(part: Part) {
        private val t: IntArray?
        init {
            val (l, s) = when (part) { Part.STONE -> 3 to 6; Part.STEEL -> 20 to 22; Part.LEAF -> 11 to 12; Part.GRASS -> 8 to 10; Part.WATER -> 19 to 27; Part.SKY -> 1 to 0; Part.CLOUD -> 14 to 16; Part.SOIL -> 25 to 26; else -> 3 to 6 }
            if (own[l] == m[l] && own[s] == m[s] && (part != Part.WATER || own[13] == m[13])) t = null else {
                val a = Palette.lab(own[l]); val b = Palette.lab(m[l]); val c = Palette.lab(own[s]); val d = Palette.lab(m[s]); val mid = if (part == Part.WATER) Palette.lab(own[13]) to Palette.lab(m[13]) else null
                t = IntArray(17 * 17 * 17) { i -> val q = Palette.lab((min(255, i / 289 * 16) shl 16) or (min(255, i / 17 % 17 * 16) shl 8) or min(255, i % 17 * 16)); val k = ((q[0] - c[0]) / (if (abs(a[0] - c[0]) < .05f) .05f else a[0] - c[0])).coerceIn(0f, 1f); var dl = (d[0] / max(.05f, c[0])) * (1 - k) + (b[0] / max(.05f, a[0])) * k; var da = (d[1] - c[1]) * (1 - k) + (b[1] - a[1]) * k; var db = (d[2] - c[2]) * (1 - k) + (b[2] - a[2]) * k
                    if (mid != null) { val e = 1 - abs(k * 2 - 1); val (o, n) = mid; dl += (n[0] / max(.05f, o[0]) - dl) * e; da += (n[1] - o[1] - da) * e; db += (n[2] - o[2] - db) * e }
                    val lum = (q[0] * dl).coerceIn(0f, 1f); val much = min(1f, .25f + q[0] * 1.3f) * (1 - .88f * Fields.step(.90f, .985f, q[0]) * (1 - Fields.step(.03f, .09f, hypot(q[1], q[2])))) * (if (part == Part.WATER) .86f else 1f); Palette.rgb(lum, q[1] + da * much, q[2] + db * much) }
            }
        }
        val idle get() = t == null
        fun of(c: Int): Int { val t = t ?: return c; val r = c ushr 16 and 255; val g = c ushr 8 and 255; val b = c and 255; val i = r shr 4; val j = g shr 4; val k = b shr 4; val u = r and 15; val v = g and 15; val x = b and 15; val o = (i * 17 + j) * 17 + k; var s = 0
            for (sh in intArrayOf(16, 8, 0)) { fun e(p: Int) = t[p] ushr sh and 255
                val a = (e(o) * (16 - x) + e(o + 1) * x) * (16 - v) + (e(o + 17) * (16 - x) + e(o + 18) * x) * v; val d = (e(o + 289) * (16 - x) + e(o + 290) * x) * (16 - v) + (e(o + 306) * (16 - x) + e(o + 307) * x) * v; s = s or (((a * (16 - u) + d * u + 2048) shr 12) shl sh) }
            return (c and 0xFF000000.toInt()) or s }
    }
    private val dyes = HashMap<Part, Dye>(); private fun dye(p: Part) = dyes.getOrPut(p) { Dye(p) }
    private fun green(c: Int): Int { val r = c ushr 16 and 255; val g = c ushr 8 and 255; val b = c and 255; return (min(g - b - 4, (g - r) * 2 + 6) * 14).coerceIn(0, 256) }
    private fun brown(c: Int): Int { val r = c ushr 16 and 255; val g = c ushr 8 and 255; val b = c and 255; return (min(r - g - 3, (g - b) * 2 + 8) * 16).coerceIn(0, 256) }
    private fun over(a: Int, b: Int, k: Int): Int { fun c(s: Int) = (a ushr s and 255) + ((((b ushr s and 255) - (a ushr s and 255)) * k) shr 8)
        return (c(16) shl 16) or (c(8) shl 8) or c(0) }
    /** Everything in its new color: leaves by their green, earth by its brown, and the rest as [main]. */
    private fun tint(px: IntArray, main: Part, leaf: Part? = Part.LEAF, earth: Boolean = false) { val a = dye(main); val b = leaf?.let { dye(it) }; val c = if (earth) dye(Part.SOIL) else null; if (a.idle && (b == null || b.idle) && (c == null || c.idle)) return
        rows { y -> for (n in y * w until (y + 1) * w) { val p = px[n]; if (p ushr 24 == 0) continue; var o = a.of(p) and 0xFFFFFF; if (b != null) { val k = green(p); if (k > 0) o = over(o, b.of(p), k) }; if (c != null) { val k = brown(p); if (k > 0) o = over(o, c.of(p), k) }; px[n] = (p and 0xFF000000.toInt()) or o } } }

    // ---------------------------------------------------------------- work

    private class Stopped : RuntimeException() { override fun fillInStackTrace() = this }
    private var stop: () -> Boolean = { false }
    private fun check() { if (stop()) throw Stopped() }
    private fun rows(f: (Int) -> Unit) { IntStream.range(0, h).parallel().forEach { if (!stop()) f(it) }; check() }
    fun paint(apart: Boolean, stop: () -> Boolean, out: (Plate) -> Unit): Boolean { this.stop = stop; return try { val o = Out(apart, out); if (free) city(o) else if (spec.deep && spec.place == Place.HALL) inside(o) else still(o); true } catch (e: Stopped) { false } }

    /** Takes the layers, puts fog on them, and remembers how the whole looks, only smaller. */
    private inner class Out(val apart: Boolean, val give: (Plate) -> Unit) {
        val grain = max(2, (short / 180f).roundToInt()); val gw = w / grain + 1; val gh = h / grain + 1; val rough = IntArray(gw * gh)
        fun add(name: String, px: IntArray, far: Float = 0f, foot: Float = .5f) {
            check(); val thick = max(0f, spec.fog - .5f) * 2; val fog = if (far <= 0f || thick < .02f) null else IntArray(w * h).also { o -> val f = m.fog; val from = .1f + spec.start * .8f; rows { y -> for (x in 0 until w) { val n = y * w + x; if (px[n] ushr 24 == 0) continue; val v = 1 - abs((y / h.toFloat() - foot) * (2.6f - 1.8f * spec.lie)).coerceIn(0f, 1f); val k = (thick * far * (.55f + .75f * v) * (.75f + .5f * Fields.fbm(x / unit / 300f, y / unit / 120f, spec.seed + 3, 3)) * (1.2f - from)).coerceIn(0f, .95f); o[n] = ((k * 255).toInt() shl 24) or f } } }
            rows { y -> if (y % grain == 0 && y / grain < gh) for (i in 0 until gw) { val n = y * w + min(w - 1, i * grain); var c = px[n]; val a = c ushr 24; if (a == 0) continue; if (fog != null) c = over(c, fog[n], fog[n] ushr 24); val t = y / grain * gw + i; rough[t] = over(rough[t], c, a + (a shr 7)) } }
            if (fog != null && !apart) rows { y -> for (n in y * w until (y + 1) * w) if (px[n] ushr 24 > 0) px[n] = (px[n] and 0xFF000000.toInt()) or over(px[n], fog[n], (fog[n] ushr 24) + 1) }
            give(Plate(name, px)); if (fog != null && apart) give(Plate("$name: fog", fog, true))
        }
    }

    /** For every point: where it lies in the drawing. */
    private inline fun each(deep: Float, crossinline f: (n: Int, x: Float, y: Float) -> Unit) { val cx = panX(deep); val cy = panY(deep); val k = 1 / scale(deep); rows { j -> for (i in 0 until w) { val u = (i + .5f - w * .5f) * k; val v = (j + .5f - h * .5f) * k; f(j * w + i, cx + (u * ca + v * sa) * flip, cy - u * sa + v * ca) } } }
    private fun less(k: Float): Int { val q = k / zoom; var n = 1; while (n * 2 <= q * 1.15f && n < 16) n *= 2; return if (fine) n else min(16, max(n, 2)) }

    /** One of the pictures as it was painted, taken apart into layers. */
    private fun still(out: Out) {
        val b = base; val city = spec.place == Place.SUNKEN; val s = less(if (b.name == "l1") 2f else 3f); val img = Pictures.get(b.name, s); check(); val mask = Pictures.get(b.name + "_m", max(1, s / 2)); val room = b.room; val back = Pictures.get(b.name + (if (room != null) "_q" else "_b"), if (room != null) max(1, s / 2) else 1); val kx = img.w / b.w; val ky = img.h / b.h; val mx = mask.w / b.w; val my = mask.h / b.h; val bx = back.w / b.w / (room?.wide ?: 1f); val by = back.h / b.h / (room?.high ?: 1f); val bu = (room?.left ?: 0f) * b.w; val bv = (room?.top ?: 0f) * b.h; check()
        // beyond its edge the picture goes on as its own mirror image
        fun fx(x: Float): Float { val q = 2 * b.w; var t = x % q; if (t < 0) t += q; return if (t > b.w) q - t else t }
        fun fy(y: Float): Float { val q = 2 * b.h; var t = y % q; if (t < 0) t += q; return if (t > b.h) q - t else t }
        fun paint(x: Float, y: Float) = pixel(img, fx(x) * kx - .5f, fy(y) * ky - .5f) or OPAQUE
            fun parts(x: Float, y: Float) = pixel(mask, fx(x) * mx - .5f, fy(y) * my - .5f) or OPAQUE
            fun behind(x: Float, y: Float) = pixel(back, (fx(x) + bu) * bx - .5f, (fy(y) + bv) * by - .5f) or OPAQUE
        val hall = spec.place == Place.HALL; val main = if (hall) Part.STEEL else Part.STONE; val grow = spec.growth
        if (city) {
            val sky = IntArray(w * h); val clouds = IntArray(w * h); val much = spec.clouds * 2
            each(1f) { n, x, y -> val yy = fy(y); if (yy > b.line + 3) { sky[n] = clear(b, b.line) or OPAQUE; return@each }; val p = parts(x, y); val solid = max(p ushr 16 and 255, max(p ushr 8 and 255, p and 255)); val c = if (solid > 6) mix(paint(x, y), behind(x, y), solid / 60f) else paint(x, y); val s0 = clear(b, yy); sky[n] = s0 or OPAQUE
                val r0 = s0 ushr 16 and 255; val a0 = (((c ushr 16 and 255) - r0 - 5) / max(30f, 240f - r0)).coerceIn(0f, 1f); val dark = (((s0 and 255) - (c and 255)) / 60f).coerceIn(0f, 1f); val a1 = max(a0, dark); if (a1 < .015f) return@each; fun un(sh: Int) = (((c ushr sh and 255) - (s0 ushr sh and 255) * (1 - a1)) / a1).toInt().coerceIn(0, 255)
                    clouds[n] = (((a1 * min(1f, much)) * 255).toInt() shl 24) or (un(16) shl 16) or (un(8) shl 8) or un(0) }
            tint(sky, Part.SKY, null); tint(clouds, Part.CLOUD, null); out.add("Sky", sky, .25f, .6f); out.add("Clouds", clouds)
            if (much > 1.15f) { val o = IntArray(w * h); val more = heavens((much - 1f) * 1.3f, b.line, b.w * .5f, false); each(1f) { n, x, y -> o[n] = if (y < b.line) stack(more, x, y) else 0 }; tint(o, Part.CLOUD, null); out.add("More clouds", o) }
            val water = IntArray(w * h); each(1f) { n, x, y -> if (fy(y) < b.line - 1f) return@each; val p = parts(x, y); val solid = max(p ushr 16 and 255, max(p ushr 8 and 255, p and 255)); val edge = ((fy(y) - b.line + 1f) * zoom).coerceIn(0f, 1f); val c = if (solid > 6) mix(paint(x, y), behind(x, y), solid / 60f) else paint(x, y); water[n] = ((edge * 255).toInt() shl 24) or (c and 0xFFFFFF) }
            tint(water, Part.WATER, Part.GRASS); out.add("Water", water, .5f, base.line / base.h)
        } else {
            // what one sees through and past everything else
            val sky = IntArray(w * h); val other = if (seedSky) heavens(.7f, b.line + 20f, b.w * .5f, false) else null; val own1 = if (spec.place == Place.GARDEN) Pictures.get(b.name + "_s", max(1, s / 2)) else null
            each(1f) { n, x, y -> val p = parts(x, y); val c = if ((p ushr 16 and 255) > 6) mix(paint(x, y), behind(x, y), (p ushr 16 and 255) / 60f) else paint(x, y); var o = c and 0xFFFFFF; if (other != null) { val g = mix(m.skyLow, m.skyTop, Fields.step(b.line, b.line - b.h * .75f, y)); val q = stack(other, x, y); o = mix(g, q, (q ushr 24) / 255f) }; sky[n] = o or OPAQUE }
            if (other == null) tint(sky, Part.SKY, null); out.add("Sky", sky, .2f)
            run { val water = IntArray(w * h); each(1f) { n, x, y -> val p = parts(x, y); val k = p and 255; if (k < 4) return@each; val f = p ushr 16 and 255; val c = if (f > 6) mix(paint(x, y), behind(x, y), f / 60f) else paint(x, y); water[n] = (k shl 24) or (c and 0xFFFFFF) }; tint(water, Part.WATER, null); out.add(if (hall) "Water" else "Ocean", water, .5f)
                if (!hall && spec.seed !in 1..9 && Fields.at(spec.seed, 13, 9) < .7f) { val l = ArrayList<Cut>(); val q = Random(spec.seed * 17L); val all = (MID + FAR + TALL).shuffled(q); for (i in 0..2 + q.nextInt(3)) { val t = all[i]; val z = .10f + .22f * q.nextFloat(); val c = Cut(load(t, max(s, 2)), 3f / max(s, 2), 0f, 0f, z, q.nextBoolean()); c.x = 380f + q.nextFloat() * 420f; c.y = b.line + (t.y1 - line(t.from)) * z - c.high; l.add(c) }; val o = IntArray(w * h); each(1f) { n, x, y -> var v = stack(l, x, y); if (v == 0 && y > b.line) { for (t in l) { val foot = t.base(x); if (foot > 0f && y >= foot && y < foot + t.high * .5f) { val p2 = t.at(x + (Fields.noise(x / 8f, y / .9f, 5) - .5f) * 2f, 2 * foot - y); if (p2 ushr 24 > 60) v = (((p2 ushr 24) * 110 / 255) shl 24) or (p2 and 0xFFFFFF) } } }; o[n] = v }; tint(o, Part.STONE, Part.GRASS); out.add("Water City", o, .8f) } }
            val body = IntArray(w * h); each(1f) { n, x, y -> val p = parts(x, y); val f = p ushr 16 and 255; val c = if (f > 6) mix(paint(x, y), behind(x, y), f / 60f) else paint(x, y)
                val k = if (hall) p ushr 8 and 255 else { val q = pixel(own1!!, fx(x) * own1.w / b.w - .5f, fy(y) * own1.h / b.h - .5f) and 255; 255 - max(q, p and 255) }; if (k < 4) return@each; body[n] = (k shl 24) or (c and 0xFFFFFF) }
            tint(body, main, Part.LEAF, !hall); out.add(if (hall) "Hall" else "Terrace", body, .55f)
        }
        for (g in (if (city) intArrayOf(2, 1, 0) else if (hall) intArrayOf(0) else intArrayOf(1, 0))) {
            val deep = if (city) floatArrayOf(1.06f, 1f, 1f)[g] else if (g == 0) 1.08f else 1.03f; val sh = 16 - g * 8; val o = IntArray(w * h); var any = false; val leaves = !city && g == 0 && b.name != "l2"; val keep = if (leaves) Fields.step(.02f, .30f, grow) else 1f
            each(deep) { n, x, y -> val k = parts(x, y) ushr sh and 255; if (k < 4) return@each; any = true; o[n] = ((k * keep).toInt() shl 24) or (paint(x, y) and 0xFFFFFF) }
            if (!any) continue; if (city) finish(o) { n -> n }; tint(o, if (hall && b.name == "l2") Part.STEEL else Part.STONE, if (city) Part.GRASS else Part.LEAF); out.add(if (city) arrayOf("Near", "Middle", "Far")[g] else if (g == 1) "Column" else if (leaves) "Leaves in front" else "In front", o, if (city) floatArrayOf(.10f, .40f, .75f)[g] else .06f)
        }
        extras(out)
    }
    /** The same hall, but one has walked on in it, or around its middle, and looks at it from there. */
    /** Which way one looks in a hall when one has just come in. */
    private val yaw = (if (Fields.at(spec.seed, 31, 9) < .5f) -1f else 1f) * (7f + 13f * Fields.at(spec.seed, 32, 9))
    /** Where one stands in a hall that has been built. */
    private val eye: Look.Eye by lazy(LazyThreadSafetyMode.PUBLICATION) { val g = .0174533f; Look.Eye(-yaw / 20f * 1.4f, 1.9f + spec.lift.coerceIn(0f, 9f), spec.ahead.coerceIn(-20f, 42f), (yaw + spec.turn) * g, ((if (h > w * 1.15f) 11f else 8f) + spec.rise).coerceIn(-60f, 75f) * g, .72f * sqrt(w.toFloat() * h) * spec.near.coerceIn(.3f, 6f), ca, sa, flip) }
    /** How high the horizon is on the drawing, in pixels. */
    private val level: Float get() { val e = eye; return h * .5f + (if (abs(e.fy) > 1e-4f) e.fy / hypot(e.fx, e.fz) * e.focal else 0f) }

    private fun inside(out: Out) {
        val hall = Light.hall(spec.seed, when (base.name) { "l2" -> 0; "l1" -> 1; else -> 2 }, spec.growth, if (yaw < 0) .5f else -.5f); check()
        val steel = dye(Part.STEEL); val leaf = dye(Part.LEAF); val water = dye(Part.WATER); val cloud = dye(Part.CLOUD); fun of(d: Dye): (Int) -> Int = if (d.idle) { c -> c } else { c -> d.of(c) and 0xFFFFFF }
        // under its own sky the hall is as pale and blue as in the pictures; any other sky brings its own colors
        val same = own.skyTop == m.skyTop && own.skyLow == m.skyLow; val dyes = if (same) Look.Dyes(0xF2FFFF, 0xC4FAFD, 0x7CE6F8, 0xBDF4F9, 0xF0FFFF, of(steel), of(leaf), of(water), of(cloud)) else Look.Dyes(m.skyLow, mix(m.skyLow, m.skyTop, .55f), m.skyTop, mix(m.fog, m.skyLow, .35f), mix(m.skyLow, m.white, .35f), of(steel), of(leaf), of(water), of(cloud))
        val look = Look(hall, w, h, eye, fine, spec.fog, dyes, stop)
        if (!look.paint(spec.clouds) { n, px -> when (n) { "Sky" -> out.add(n, px, .2f); "Water", "Hall" -> out.add(n, px, .35f); else -> out.add(n, px, .2f) } }) throw Stopped()
        extras(out)
    }
    /** Whether the hall or the terrace stands under another sky. */
    private val seedSky = spec.seed !in 1..9 && spec.place == Place.GARDEN && Fields.at(spec.seed, 12, 9) < .75f

    /** The clear sky of a picture at a height. */
    private fun clear(b: Base, y: Float): Int { val t = (y / b.line * 8 - .5f).coerceIn(0f, 7f); val i = min(6, t.toInt()); return mix(b.sky[i], b.sky[i + 1], t - i) }

    /** Clouds along the horizon and above it. */
    private fun heavens(much: Float, line: Float, mid: Float, over: Boolean): List<Cut> {
        val o = ArrayList<Cut>(); if (much < .03f) return o; val s = less(3f); val q = Random(spec.seed * 31L + 5); fun f(a: Float, b: Float) = a + (b - a) * q.nextFloat()
            fun cloud(n: String, z: Float, x: Float, y: Float) { val i = Pictures.get(n, s); val c = Cut(i, 3f / s, 0f, 0f, z, q.nextBoolean()); c.x = x - c.wide / 2; c.y = y - c.high; o.add(c) }
        val reach = wide * 1.6f; var x = mid - reach; val low = arrayOf("k3", "k4", "k5", "k9", "k3"); while (x < mid + reach) { if (q.nextFloat() < .45f + much * .6f) { val n = low[q.nextInt(low.size)]; cloud(n, f(.65f, 1.25f) * (.75f + .5f * much), x, line + 2f) }; x += f(90f, 230f) }
        val high = arrayOf("k1", "k2", "k6", "k7", "k8"); val n = (much * (if (over) 8 else 6)).roundToInt(); for (i in 0 until n) cloud(high[q.nextInt(high.size)], f(.6f, 1.2f), mid + (i + f(-.4f, .4f) - n / 2f) / max(1, n) * wide * 2.4f, line - f(90f, max(140f, line * .75f)))
        return o
    }
    private fun stack(l: List<Cut>, x: Float, y: Float): Int { var o = 0; for (c in l) { val p = c.at(x, y); val a = p ushr 24; if (a == 0) continue; val u = o ushr 24; if (a == 255 || u == 0) { o = p; continue }; val all = a + u * (255 - a) / 255; o = (all shl 24) or over(o, p, a * 256 / all) }; return o }

    // ---------------------------------------------------------------- a new city

    /** Something that stands in the water in one of the pictures: where, and where the horizon was. [twice]: it was cut off on the right (1) or on the left (-1). */
    private class Thing(val from: String, val ch: Int, val x0: Int, val y0: Int, val x1: Int, val y1: Int, val twice: Int = 0, val right: Boolean = false) { /** The same house may be cut out in more than one way. */ val house get() = from + ch + "/" + (x0 + x1) / 90 }
    private fun line(n: String) = CITY.first { it.name == n }.line
    private fun load(t: Thing, s: Int): Pictures.Img { val b = CITY.first { it.name == t.from }; val img = Pictures.get(t.from, s); val mask = Pictures.get(t.from + "_m", max(1, s / 2)); val kx = img.w / b.w; val ky = img.h / b.h; val x0 = (t.x0 * kx).toInt(); val y0 = (t.y0 * ky).toInt(); val ww = ((t.x1 - t.x0) * kx).toInt().coerceAtMost(img.w - x0); val hh = ((t.y1 - t.y0) * ky).toInt().coerceAtMost(img.h - y0); val sh = 16 - t.ch * 8
        val o = IntArray(ww * hh); IntStream.range(0, hh).parallel().forEach { j -> for (i in 0 until ww) { val a = pixel(mask, (x0 + i + .5f) / img.w * mask.w - .5f, (y0 + j + .5f) / img.h * mask.h - .5f) ushr sh and 255; if (a > 3) o[j * ww + i] = (a shl 24) or (img.px[(y0 + j) * img.w + x0 + i] and 0xFFFFFF) } }; check(); return Pictures.Img(ww, hh, o) }

    private fun city(out: Out) {
        val s = less(3f); val side = if (pick(.5f)) 1 else -1; val half = wide / 2; val things = ArrayList<Cut>(); val made = HashMap<Thing, Pictures.Img>(); val used = HashSet<String>()
        /** One that is not there yet. */
        fun other(l: List<Thing>): Thing { val n = l.filter { it.house !in used }.ifEmpty { l }; val t = n[rnd.nextInt(n.size)]; used.add(t.house); return t }
        /** Puts it so that [at] is its middle, or, at a side, how much of it can be seen there; its size says how far away it is. */
        fun put(t: Thing, size: Float, at: Float, edge: Int = 0): Cut { val c = Cut(made.getOrPut(t) { load(t, s) }, 3f / s, 0f, 0f, size, if (edge != 0) false else pick(.5f), t.twice); val foot = (t.y1 - line(t.from)) * size; c.y = line + foot - c.high; val one = c.wide / (if (t.twice != 0) 2 else 1); c.x = if (edge > 0) half - one * at else if (edge < 0) -half - c.wide + one * at else at - c.wide / 2; if (edge != 0 && t.twice == 0) c.turned = (edge > 0) != t.right; c.seed = rnd.nextInt(999); things.add(c); return c }
        val room = high - line; fun fits(t: Thing, a: Float, b: Float): Float = min(r(a, b), room * .96f / (t.y1 - line(t.from)))
        // one close by on one side, one that rises on the other, and whatever stands between and behind them
        val close = other(CLOSE); val rise = other(TALL); val z1 = fits(close, .85f, 1.25f); val z2 = fits(rise, .70f, 1.15f)
        fun seen(t: Thing, z: Float, most: Float): Float = min(r(.72f, 1f), most * wide / ((t.x1 - t.x0) * z))
        put(close, z1, seen(close, z1, .46f), -side); put(rise, z2, if (pick(.5f)) r(1.05f, 1.35f) else seen(rise, z2, .44f), side)
        val free = ArrayList<Float>(); for (i in 0 until 1 + rnd.nextInt(2)) { val t = other(MID); val x = r(-.22f, .22f) * wide - side * i * .1f * wide; if (free.all { abs(it - x) > 120f }) { free.add(x); put(t, fits(t, .45f, 1.05f), x) } }
        for (i in 0 until 2 + rnd.nextInt(3)) { val t = other(if (pick(.55f)) FAR else MID); put(t, if (t in FAR) r(.6f, 1.3f) else r(.12f, .34f), r(-.55f, .55f) * wide) }
        if (pick(.40f)) put(SKYLINE, r(.7f, 1.2f), r(.7f, 1f), -side); if (pick(.35f)) put(WALL, r(.7f, 1.1f), side * r(-.1f, .3f) * wide)
        if (pick(.75f)) { val t = SLABS[rnd.nextInt(SLABS.size)]; val z = min(r(.9f, 1.25f), room * 1.12f / (t.y1 - line(t.from))); put(t, z, seen(t, z, .40f), side) }
        // there is more to both sides, for whoever turns around
        for (k in intArrayOf(-1, 1)) for (i in 0..3) { val t = if (pick(.4f)) TALL[rnd.nextInt(TALL.size)] else MID[rnd.nextInt(MID.size)]; put(t, fits(t, .25f, .95f), k * (half + wide * (.35f + i * .45f + r(-.1f, .1f)))) }
        things.sortBy { it.y + it.low * it.high }; check()
        val dice = Random(spec.seed * 71L); for (c in things) { val q = dice.nextFloat(); c.moss = if (q < .45f) .25f + .75f * dice.nextFloat() else 0f; c.gloss = if (q >= .45f) .5f + .5f * dice.nextFloat() else .15f }
        // the sky, in the colors one of the pictures had
        val b = CITY[rnd.nextInt(4)]; val sky = IntArray(w * h); each(1f) { n, _, y -> val t = max(0f, (line - y) / (712f * .46f)); sky[n] = mix(clear(b, b.line * (1 - min(1f, t))), 0x0276DC, .55f * Fields.step(.55f, 2.1f, t)) or OPAQUE }
        val clouds = heavens(spec.clouds * 1.4f, line, 0f, false); val o1 = IntArray(w * h); each(1f) { n, x, y -> if (y < line + 1) o1[n] = stack(clouds, x, y) }
        tint(sky, Part.SKY, null); out.add("Sky", sky, .25f, .6f); tint(o1, Part.CLOUD, null); out.add("Clouds", o1)
        water(out, b, things, clouds, side)
        for ((name, from, to, fog) in listOf(Band("Far", 0f, 62f, .8f), Band("Middle", 62f, 190f, .42f), Band("Near", 190f, 1e9f, .12f))) {
            val l = things.filter { val f = it.y + it.low * it.high - line; f >= from && f < to }; if (l.isEmpty()) continue; val deep = if (name == "Near") 1.06f else 1f; val o = IntArray(w * h); val who = ByteArray(w * h)
            each(deep) { n, x, y -> var c = 0; var i = 0; for (t in l) { i++; val p = t.at(x, y); val k = p ushr 24; if (k == 0) continue; val u = c ushr 24; if (k == 255 || u == 0) { c = p; who[n] = i.toByte() } else { val all = k + u * (255 - k) / 255; c = (all shl 24) or over(c, p, k * 256 / all); if (k > 128) who[n] = i.toByte() } }; o[n] = c }
            finish(o, l, who, deep); tint(o, Part.STONE, Part.GRASS); out.add(name, o, fog, 1 - (midY - line) / high - .0f)
        }
        extras(out)
    }
    private data class Band(val name: String, val from: Float, val to: Float, val fog: Float)

    /** Soft moss and shining walls, as much as has been asked for: with the moss of the pictures, and with the sky. */
    private fun finish(o: IntArray, l: List<Cut>? = null, who: ByteArray? = null, deep: Float = 1f, f: ((Int) -> Int)? = null) {
        val grow = spec.growth; val shine = spec.gloss; val patch = if (grow > .5f || l != null && grow > .12f) soft() else null; if (patch == null && shine < .02f) return; val k = 3f / less(3f); val s1 = m.skyLow; val s2 = m.skyTop
        each(deep) { n, x, y -> val p = o[n]; if (p ushr 24 < 40) return@each; val t = if (l != null) l[max(0, who!![n] - 1)] else null; var c = p and 0xFFFFFF; val lum = ((c ushr 16 and 255) * 77 + (c ushr 8 and 255) * 150 + (c and 255) * 29) shr 8; val gr = green(p); val seed = t?.seed ?: 3
            // glossy: sky slides over the walls in broad slanting strokes, more of it on glass
            val glass = if ((c and 255) - (c ushr 16 and 255) > 45 && lum < 120) 1f else 0f; val g = shine * (if (t != null) t.gloss else .45f) * (1 - gr / 256f); if (g > .02f) { val z = if (t != null) t.size.coerceIn(.3f, 1.2f) else 1f; val bar = Fields.step(.50f, .60f, Fields.noise((x + y * .62f) / (46f * z) + seed, y / (240f * z), 64)); val e = Fields.fbm(x / (150f * z) + seed, y / (60f * z), 65, 3); val a = g * (.16f + .30f * bar + .16f * glass); c = mix(c, mix(s2, s1, .45f + .55f * e), a); if (bar > 0f) c = mix(c, m.white, g * bar * .10f) }
            if (patch != null) { val much = if (t != null) t.moss * (.25f + grow * 1.1f) else (grow - .5f) * 1.7f; if (much > .02f) { val z = if (t != null) t.size.coerceIn(.35f, 1.3f) else 1f; val up = if (t != null) ((y - t.y) / t.high).coerceIn(0f, 1f) else .5f; val q = Fields.fbm(x / (52f * z) + seed, y / (44f * z), 57, 4) + (.5f - up) * .26f + (Fields.noise(x / (6f * z), y / (6f * z), 58) - .5f) * .16f; val a = Fields.step(.76f - much * .34f, .84f - much * .34f, q)
                if (a > 0f) { fun fold(v: Float, m: Int): Float { val r = v % (2 * m); val u = if (r < 0) r + 2 * m else r; return if (u > m) 2 * m - u else u }; val u = fold((x + seed * 13) * k / z, patch.w - 2); val v = fold((y + seed * 7) * k / z, patch.h - 2); val i = pixel(patch, u, v); val moss = if (i ushr 24 > 200) i else 0xFF2F6B3C.toInt(); val ml = max(20, ((moss ushr 16 and 255) * 77 + (moss ushr 8 and 255) * 150 + (moss and 255) * 29) shr 8)
                    // it lies in the same light as the wall below it, and is thickest in the middle
                    val lit = (.45f + .75f * lum / 170f).coerceIn(.40f, 1.45f) * (.80f + .35f * a); fun ch(s: Int) = ((moss ushr s and 255) * lit * (.6f + .4f * 78f / ml)).toInt().coerceIn(0, 255)
                        c = over(c, (ch(16) shl 16) or (ch(8) shl 8) or ch(0), (a * 246).toInt()) } } }
            o[n] = (p and 0xFF000000.toInt()) or c }
    }

    /** A piece of the green hill of the terrace. */
    private fun soft(): Pictures.Img { val i = Pictures.get("g1", less(3f)); val k = i.w / 1024f; val x0 = (384 * k).toInt(); val y0 = (652 * k).toInt(); val ww = (96 * k).toInt(); val hh = (40 * k).toInt(); return Pictures.Img(ww, hh, IntArray(ww * hh) { val p = i.px[(y0 + it / ww) * i.w + x0 + it % ww]; val r = p ushr 16 and 255; val g = p ushr 8 and 255; val b = p and 255; OPAQUE or ((r * 74 / 100) shl 16) or ((g * 92 / 100) shl 8) or min(255, b + 22) }) }

    /** Clear water: the sky in it, the houses in it, their shadows on it, and now and then a street below it. */
    private fun water(out: Out, b: Base, things: List<Cut>, clouds: List<Cut>, side: Int) {
        val o = IntArray(w * h); val seen = IntArray(w * h); val dark = IntArray(w * h); val s = less(3f); val room = high - line; val tone = spec.seed + 40; val street = if (pick(.38f)) Cut(Pictures.get("u1", s), 3f / s, 0f, 0f, r(1f, 1.5f), pick(.5f)).also { it.x = r(-.34f, .10f) * wide; it.y = line + room * r(.42f, .60f) } else null
        val path = if (pick(.5f)) Cut(Pictures.get("u2", s), 3f / s, 0f, 0f, r(1f, 1.6f)).also { it.x = r(-.30f, .10f) * wide; it.y = line - 1f } else null; val tones = if (b.name == "w1") null else Pictures.get(b.name + "_b", 16); val far = mix(own.water, own.skyTop, .15f); val deep = own.deep; val shoal = own.shoal
        each(1f) { n, x, y -> val q = y - line; if (q < -1f) return@each; val t = (q / room).coerceIn(0f, 1.4f); val e = Fields.fbm(x / 420f, q / 95f, tone, 4); val e2 = Fields.fbm(x / 160f + 7, q / 30f, tone + 1, 3)
            var c = mix(mix(far, shoal, .26f * Fields.step(.10f, 0f, t)), mix(far, shoal, .16f), Fields.step(.02f, .30f, t)); c = mix(c, deep, (.05f + .25f * t) * Fields.step(.30f, .72f, e)); c = mix(c, shoal, .30f * Fields.step(.52f, .80f, e2) * (1 - .5f * t)); tones?.let { i -> val u = ((x / 712f + 8.5f) % 2f).let { if (it > 1) 2 - it else it }; val v = b.line / b.h + (1 - b.line / b.h) * min(1f, t); c = mix(c, pixel(i, u * i.w - .5f, v * i.h - .5f) or OPAQUE, .50f) }
            street?.at(x, y)?.let { p -> val k = p ushr 24; if (k > 0) c = over(c, p, k * 215 shr 8) }
            // clouds, a little longer than above and torn by long low waves
            val wave = (Fields.noise(x / 70f, q / 5.5f, tone + 2) - .5f) * (4f + q * .055f) + (Fields.noise(x / 24f, q / 2.1f, tone + 3) - .5f) * (1.5f + q * .012f); val p = stack(clouds, x + wave * 1.1f, line - q * .92f + wave * .35f); val k = p ushr 24; if (k > 8) { val v = mix(p, mix(far, shoal, .35f), .20f + .16f * t); c = over(c, v, (k * (205 - 70 * min(1f, t)) / 255).toInt()) }
            val glint = Fields.noise(x / 26f, q / 1.5f, tone + 5) * .7f + Fields.noise(x / 8f, q / .8f, tone + 6) * .3f; if (glint > .80f) c = mix(c, 0xFFFFFF, Fields.step(.80f, .88f, glint) * .40f * (1 - t * .6f)); path?.at(x, y)?.let { val a = it ushr 24; if (a > 0) c = over(c, 0xFFFFFF, a) }
            o[n] = ((((q + 1f) * zoom).coerceIn(0f, 1f) * 255).toInt() shl 24) or (c and 0xFFFFFF) }
        tint(o, Part.WATER, null); out.add("Water", o, .5f, 1 - (midY - line) / high)
        // houses upside down, darker close to the wall and fading with their height
        val water = own.water; each(1f) { n, x, y -> val q = y - line; if (q < 0f) return@each; var c = 0; for (t in things) { val wave = (Fields.noise(x / 60f, y / 5f, t.seed) - .5f) * 5f + (Fields.noise(x / 18f, y / 2f, t.seed + 1) - .5f) * 2.2f; val near = t.base(x); if (near < 0f || y < near - 1f) continue; val d = y - near; val rip = wave * (d / 60f).coerceIn(.08f, 1.5f); val foot = t.base(x + rip); if (foot < 0f) continue; val src = foot - (y - foot) * 1.02f; if (src < t.y) continue; val p = t.at(x + rip, src); if (p ushr 24 < 30) continue; val far0 = (d / max(30f, t.high * .85f)).coerceIn(0f, 1f); val below = Fields.step(46f * t.size, 0f, d); var v = mix(p, water, .24f + .22f * far0); v = mix(v, deep, .30f * below + .10f); val a = ((p ushr 24) * (.86f - .42f * far0 * far0)).toInt(); val u = c ushr 24; val all = a + u * (255 - a) / 255; c = (all shl 24) or over(c, v, a * 256 / max(1, all)) }; seen[n] = c }
        tint(seen, Part.WATER, null); out.add("Reflections", seen, .4f, .5f)
        // shadows fall to one side and towards the viewer
        val fall = ArrayList<FloatArray>(); for (t in things) { if (t.y + t.low * t.high - line < 40f) continue; val x0 = t.x + t.wide * .04f; val x1 = t.x + t.wide * .96f; val xm = (0..40).map { t.x + t.wide * (it + .5f) / 41 }.maxByOrNull { t.base(it) } ?: continue; val a = t.base(x0 + 2).let { if (it < 0) t.y + t.high * t.low * .97f else it }; val c = t.base(x1 - 2).let { if (it < 0) t.y + t.high * t.low * .97f else it }; val m0 = t.base(xm); val l = min(t.high, 260f * t.size) * r(.45f, .75f); val dx = side * l * .95f; val dy = l * .34f; fall.add(floatArrayOf(x0, a, xm, m0, x1, c, x1 + dx, c + dy, xm + dx, m0 + dy, x0 + dx, a + dy)) }
        each(1f) { n, x, y -> if (y < line + 4) return@each; var a = 0f; val ex = x + (Fields.noise(x / 9f, y / 3f, tone + 8) - .5f) * 1.6f; for (f in fall) { if (inside(f, ex, y)) { a = 1f; break } }; if (a > 0f) dark[n] = (150 shl 24) or deep }
        tint(dark, Part.WATER, null); if (fall.isNotEmpty()) out.add("Shadows on the water", soften(dark), .4f, .5f)
    }
    /** Whether a point lies in the outline that two rows of three points make: a wall's foot and where its top throws its shadow. */
    private fun inside(f: FloatArray, x: Float, y: Float): Boolean { fun part(i: Int, j: Int, k: Int, l: Int): Boolean { var s = 0; val q = intArrayOf(i, j, k, l); for (n in 0..3) { val a = q[n]; val b = q[(n + 1) % 4]; val d = (f[b * 2] - f[a * 2]) * (y - f[a * 2 + 1]) - (f[b * 2 + 1] - f[a * 2 + 1]) * (x - f[a * 2]); val g = if (d > 0) 1 else -1; if (s == 0) s = g else if (s != g) return false }; return true }; return part(0, 1, 4, 5) || part(1, 2, 3, 4) || part(0, 2, 3, 5) }
    private fun soften(p: IntArray): IntArray { val r = max(1, (1.6f * zoom).roundToInt()); if (!fine) return p; val c = p.firstOrNull { it != 0 }?.and(0xFFFFFF) ?: return p; var a = IntArray(p.size) { p[it] ushr 24 }; for (way in 0..1) { val o = IntArray(a.size); val n = if (way == 0) w else h; val lines = if (way == 0) h else w; val step = if (way == 0) 1 else w; val s = a; IntStream.range(0, lines).parallel().forEach { l -> val at = if (way == 0) l * w else l; var t = 0; for (i in -r..r) t += s[at + i.coerceIn(0, n - 1) * step]; for (i in 0 until n) { o[at + i * step] = t / (2 * r + 1); t += s[at + min(n - 1, i + r + 1) * step] - s[at + max(0, i - r) * step] } }; a = o }; return IntArray(p.size) { if (a[it] == 0) 0 else (a[it] shl 24) or c } }

    // ---------------------------------------------------------------- what comes in front of everything

    private fun extras(out: Out) {
        val n = spec.seed; val mist = max(0f, spec.mist - .4f) / .6f; if (mist > .03f) { val o = IntArray(w * h); val c = mix(m.fog, m.cloud, .5f); val at = if (spec.place == Place.SUNKEN) line else base.line; val k0 = min(wide, high) / short; fun drift(i: Int, x: Float, y: Float) { val v = 1 - abs(y - at) / (120f + 160f * spec.lie); if (v <= 0f) return; val e = Fields.fbm(x / 210f, y / 46f, n + 21, 5); val k = mist * Fields.step(.30f, .85f, e * (.5f + .7f * v)) * Fields.step(0f, .5f, v); if (k > .01f) o[i] = ((k * 215).toInt() shl 24) or c }
            if (spec.deep) { val l = level; rows { y -> for (x in 0 until w) drift(y * w + x, x * k0, (y - l) * k0 + at) } } else each(1f) { i, x, y -> drift(i, x, y) }; out.add("Mist", o) }
        val beams = max(0f, spec.beams - .35f) / .65f; if (beams > .03f) { val o = IntArray(w * h); val sx = w * (if (flip < 0) .12f else .88f); val sy = -h * .12f; rows { y -> for (x in 0 until w) { val dx = x - sx; val dy = y - sy; val a = atan2(dy, dx) * 9f; val q = Fields.fbm(a, 3f, n + 31, 3); val k = beams * Fields.step(.48f, .78f, q) * (1 - (hypot(dx, dy) / (h * 1.15f)).coerceIn(0f, 1f)); if (k > .01f) o[y * w + x] = ((k * 150).toInt() shl 24) or m.white } }; out.add("Sunbeams", o) }
        // leaves from other pictures grow into this one, always from the edges of the drawing; a hall that has been built has plants of its own
        val grow = spec.growth; val lush = Fields.at(n, 15, 9); val s = less(3f)
        if (spec.place != Place.SUNKEN && !spec.deep && (n !in 1..HALLS.size && lush < grow * .9f || grow > .72f)) { val l = ArrayList<Cut>(); val kinds = if (base.name == "l1") intArrayOf(2, 3) else if (base.name == "g1") intArrayOf(0, 1) else intArrayOf(0, 1, 2, 3); val z = min(w, h) / 1000f; val count = 1 + (if (grow > .6f) 1 else 0); val from = Fields.hash(n, 16, 3).and(255)
            for (i in 0 until count) { val k = kinds[(from + i) % kinds.size]; val sideOf = if (i == 0) (if (Fields.at(n, 17, 9) < .5f) 1 else -1) else -(if (Fields.at(n, 17, 9) < .5f) 1 else -1); val (name, x0, y0, x1, y1, right) = LEAVES[k]; val img = leaves(name, x0, y0, x1, y1, s); val c = Cut(img, img.w / (x1 - x0).toFloat(), 0f, 0f, z * (if (name == "l1") .78f else 1.02f), (sideOf > 0) != right); c.x = if (sideOf > 0) w - c.wide * .985f else -c.wide * .015f; c.y = h - c.high * .985f; l.add(c) }
            val o = IntArray(w * h); rows { y -> for (x in 0 until w) o[y * w + x] = stack(l, x + .5f, y + .5f) }; tint(o, Part.STONE, Part.LEAF); out.add("More leaves", o, .05f) }
        val glow = max(0f, spec.glow - .5f) * 2; if (glow > .02f) out.give(Plate("Glow", shine(out, glow)))
    }
    private data class Leaves(val name: String, val x0: Int, val y0: Int, val x1: Int, val y1: Int, val right: Boolean)
    private fun leaves(name: String, x0: Int, y0: Int, x1: Int, y1: Int, s: Int): Pictures.Img { val b = (HALLS + GREEN).first { it.name == name }; val img = Pictures.get(name, s); val mask = Pictures.get(name + "_m", max(1, s / 2)); val k = img.w / b.w; val a = (x0 * k).toInt(); val c = (y0 * k).toInt(); val ww = ((x1 - x0) * k).toInt().coerceAtMost(img.w - a); val hh = ((y1 - y0) * k).toInt().coerceAtMost(img.h - c); val o = IntArray(ww * hh); IntStream.range(0, hh).parallel().forEach { j -> for (i in 0 until ww) { val q = pixel(mask, (a + i + .5f) / img.w * mask.w - .5f, (c + j + .5f) / img.h * mask.h - .5f) ushr 16 and 255; if (q > 3) o[j * ww + i] = (q shl 24) or (img.px[(c + j) * img.w + a + i] and 0xFFFFFF) } }; check(); return Pictures.Img(ww, hh, o) }

    /** Bright things shine beyond their edges. */
    private fun shine(out: Out, much: Float): IntArray {
        val gw = out.gw; val gh = out.gh; fun soft(q: FloatArray, r: Int): FloatArray { var s = q; repeat(2) { for (way in 0..1) { val o = FloatArray(s.size); val n = if (way == 0) gw else gh; val lines = if (way == 0) gh else gw; val from = s
            for (l in 0 until lines) { fun at(i: Int) = from[if (way == 0) l * gw + i.coerceIn(0, n - 1) else i.coerceIn(0, n - 1) * gw + l]
                var t = 0f; for (i in -r..r) t += at(i); for (i in 0 until n) { o[if (way == 0) l * gw + i else i * gw + l] = t / (2 * r + 1); t += at(i + r + 1) - at(i - r) } }; s = o } }; return s }
        val a = FloatArray(gw * gh) { val c = out.rough[it]; Fields.step(.74f, .97f, ((c ushr 16 and 255) * .3f + (c ushr 8 and 255) * .59f + (c and 255) * .11f) / 255f) }; val rad = max(1, (min(gw, gh) * .05f).roundToInt()); val close = soft(a, rad); val far = soft(close, rad * 3); val c = mix(m.white, m.fog, .3f); val o = IntArray(w * h)
        rows { y -> val fy = y / out.grain.toFloat(); val j = min(gh - 2, fy.toInt()); val v = (fy - j).coerceAtMost(1f); for (x in 0 until w) { val fx = x / out.grain.toFloat(); val i = min(gw - 2, fx.toInt()); val u = (fx - i).coerceAtMost(1f); fun at(q: FloatArray): Float { val n = j * gw + i; val p = q[n] + (q[n + 1] - q[n]) * u; val b = q[n + gw] + (q[n + gw + 1] - q[n + gw]) * u; return p + (b - p) * v }; val k = ((at(close) + at(far)) * .5f * much).coerceIn(0f, .85f) + (Fields.at(x, y, 9) - .5f) * .006f; if (k > .004f) o[y * w + x] = ((k * 255).toInt() shl 24) or c } }; return o
    }

    val focal get() = if (spec.deep) eye.focal else zoom * 712f
    /** Where lines that run across, along and up meet, in pixels. */
    fun vanishing(): FloatArray { if (spec.deep) { val o = FloatArray(6); eye.meet(1f, 0f, 0f, o, 0); eye.meet(0f, 0f, 1f, o, 2); eye.meet(0f, 1f, 0f, o, 4); for (i in 0..2) { o[i * 2] += w * .5f; o[i * 2 + 1] += h * .5f }; return o }; val p = base.points; val o = FloatArray(6); for (i in 0..2) { val x = (if (free) (if (i == 0) -900f else if (i == 1) 900f else 0f) else p[i * 2]); val y = if (i < 2) (if (free || p[i * 2 + 1] == 0f) line else p[i * 2 + 1]) else (if (free) high * 4 else p[5]); val u = (x - panX(1f)) * flip; val v = y - panY(1f); o[i * 2] = w * .5f + (u * ca - v * sa) * scale(1f); o[i * 2 + 1] = h * .5f + (u * sa + v * ca) * scale(1f) }; return o }

    private companion object {
        const val OPAQUE = 0xFF shl 24
        val CITY = listOf(
            Base("w3", 712f, 936f, 285f, 250f, 400f, intArrayOf(0x00A5FB, 0x02AEFD, 0x07BDFF, 0x0ACAFF, 0x17D8FF, 0x41E1FF, 0x68E7FF, 0x95EFFE)), Base("w5", 712f, 846f, 226f, 356f, 340f, intArrayOf(0x02B6FD, 0x06C1FF, 0x2DD2FF, 0x41E1FF, 0x56F0FF, 0x6BFCFF, 0x8EFFFF, 0xA4F5FD)),
            Base("w4", 712f, 936f, 360f, 300f, 430f, intArrayOf(0x0388E7, 0x0391F1, 0x029AF8, 0x0BA9FD, 0x17B8FF, 0x25C9FF, 0x77ECFF, 0xA1EEFE)), Base("w2", 712f, 936f, 213f, 430f, 330f, intArrayOf(0x00CAFF, 0x39D7FF, 0x5EE5FF, 0x76EEFF, 0x8BF6FF, 0xA2FFFF, 0xC3FFFF, 0xBFF9FD)),
            Base("w1", 712f, 786f, -40f, 300f, 393f, IntArray(8) { 0xBFE4F4 })
        )
        val HALLS = listOf(
            Base("l3", 768f, 512f, 389f, 376f, 256f, points = floatArrayOf(-1130f, 389f, 337f, 389f, 367f, -1730f), room = Room(.2004f, .1399f, 1.4001f, 1.2798f)),
            Base("l2", 1280f, 842f, 710f, 480f, 421f, points = floatArrayOf(-2400f, 710f, 965f, 710f, 560f, -2300f), room = Room(.2202f, .1397f, 1.4405f, 1.3387f)),
            Base("l1", 1728f, 1152f, 954f, 760f, 576f, points = floatArrayOf(-700f, 954f, 2300f, 954f, 864f, -2600f), room = Room(.2196f, .1399f, 1.4398f, 1.2798f)))
        val GREEN = listOf(Base("g1", 1024f, 1024f, 595f, 690f, 512f, points = floatArrayOf(-1500f, 595f, 1290f, 595f, 512f, 9000f)))
        val CLOSE = listOf(Thing("w5", 0, 0, 325, 226, 608, -1), Thing("w3", 0, 0, 405, 164, 750, -1), Thing("w4", 0, 0, 600, 260, 896, -1), Thing("w2", 0, 0, 458, 100, 752, -1))
        val TALL = listOf(Thing("w4", 0, 512, 150, 712, 580, right = true), Thing("w3", 1, 566, 204, 712, 492, right = true), Thing("w5", 1, 503, 32, 712, 336, right = true), Thing("w3", 1, 492, 204, 712, 492, right = true))
        val MID = listOf(Thing("w4", 1, 216, 152, 388, 484), Thing("w3", 1, 47, 246, 192, 375), Thing("w2", 0, 148, 458, 260, 612), Thing("w5", 1, 503, 32, 712, 336), Thing("w4", 1, 384, 206, 494, 434), Thing("w3", 1, 566, 204, 712, 492))
        val FAR = listOf(Thing("w4", 2, 104, 316, 190, 394), Thing("w5", 2, 62, 184, 146, 292), Thing("w3", 2, 322, 261, 354, 292))
        val SLABS = listOf(Thing("w5", 0, 533, 530, 712, 706, 1), Thing("w2", 0, 550, 590, 712, 756, 1))
        val SKYLINE = Thing("w2", 2, 0, 80, 280, 230, -1); val WALL = Thing("w2", 1, 226, 198, 540, 328)
        val LEAVES = listOf(Leaves("l1", 1226, 0, 1728, 1152, true), Leaves("l1", 0, 400, 706, 1152, false), Leaves("g1", 760, 280, 1024, 1024, true), Leaves("g1", 0, 640, 500, 1024, false))
    }
}
