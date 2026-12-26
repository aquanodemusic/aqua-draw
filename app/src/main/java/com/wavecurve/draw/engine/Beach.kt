package com.wavecurve.draw.engine

import java.io.File
import java.util.Random
import kotlin.math.*

/**
 * A beach that is painted with nothing but the pens of this app: every cloud, wave and leaf is a stroke, laid down in the
 * order a painter would choose, from the sky to what is right in front. Everything follows from [spec].
 */
internal class Beach(private val spec: Spec, private val w: Int, private val h: Int, fine: Boolean) {
    private val m = Palette.of(spec); private val q = Random(spec.seed * 6151L + 17); private val first = spec.seed == 1
    private fun r(a: Float, b: Float) = a + (b - a) * q.nextFloat()
    private fun pick(p: Float) = q.nextFloat() < p
    private fun mix(a: Int, b: Int, k: Float) = Fields.mix(a, b, k)
    /** On the first beach things are where the picture it was made after has them. */
    private fun r(own: Float, a: Float, b: Float): Float { val v = r(a, b); return if (first) own else v }

    private class Stopped : RuntimeException() { override fun fillInStackTrace() = this }
    private var stop: () -> Boolean = { false }

    // ---------------------------------------------------------------- the easel

    private val ww = w.toFloat(); private val hh = h.toFloat(); /** Sizes of things are told in shares of the shorter side. */ private val s = min(w, h).toFloat()
    private val flip = (spec.sun > 0f) != (!first && Fields.at(spec.seed, 5, 21) < .4f)
    private val doc = Document(File("beach"), "Beach").apply { view.cx = ww / 2; view.cy = hh / 2 }
    private val engine = StrokeEngine(doc); private val pens = Brush.all(1f).associateBy { it.id }; private lateinit var layer: Layer
    /** Looking closer, tilting and turning the head move the paper under the brush. */
    private val near = spec.near.coerceIn(.5f, 3f); private val ca = cos(spec.tilt * .0174533f); private val sa = sin(spec.tilt * .0174533f); private val ox = spec.turn / 40f * s; private val oy = spec.rise / 40f * s; private val bare = !fine

    /** One stroke: points as x, y and pressure, which is the width of the pen there, from 0 to 1. */
    private fun stroke(pen: String, color: Int, size: Float, pts: FloatArray, a: Float? = null, f: Float? = null, o: Float = 1f, form: Int = 0, blend: PenBlend = PenBlend.NORMAL) {
        if (stop()) throw Stopped(); val b = pens.getValue(pen); b.reset(1f); b.size = (size * near).coerceIn(.5f, b.maxSize); if (a != null) b.amount = a; if (f != null) b.softness = f; b.opacity = o.coerceIn(0f, 1f); b.form = form; b.blend = blend; b.pressureOpacity = false; b.curve.set(0f, 0f, .33f, .33f, .67f, .67f, 1f, 1f); if (b.opacity <= .004f) return
        val n = pts.size / 3; if (n == 0) return; engine.begin(layer, b, color or OPAQUE); val back = flip && pen == "surf"; val mx = ww / 2; val my = hh * .55f
        for (i in 0 until n) { val k = (if (back) n - 1 - i else i) * 3; val x = (if (flip) ww - pts[k] else pts[k]) - ox * (if (flip) -1 else 1) - mx; val y = pts[k + 1] + oy - my; engine.point(mx + (x * ca - y * sa) * near, my + (x * sa + y * ca) * near, pts[k + 2], 0f) }
        engine.end()
    }
    private fun dab(pen: String, color: Int, size: Float, x: Float, y: Float, a: Float? = null, f: Float? = null, o: Float = 1f, form: Int = 0) = stroke(pen, color, size, floatArrayOf(x, y, 1f, x + size * .04f, y, 1f), a, f, o, form)
    /** A smooth curve through some points; [press] gets the way along it. */
    private fun curve(vararg p: Float, press: (Float) -> Float = { 1f }): FloatArray {
        val n = p.size / 2; val steps = max(3, 90 / n); val o = FloatArray(((n - 1) * steps + 1) * 3); fun px(i: Int) = p[i.coerceIn(0, n - 1) * 2]
            fun py(i: Int) = p[i.coerceIn(0, n - 1) * 2 + 1]
        for (j in 0..(n - 1) * steps) { val i = min(n - 2, j / steps); val t = j / steps.toFloat() - i; val t2 = t * t; val t3 = t2 * t; fun c(a: Float, b: Float, c: Float, d: Float) = .5f * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t2 + (3 * b - a - 3 * c + d) * t3)
            o[j * 3] = c(px(i - 1), px(i), px(i + 1), px(i + 2)); o[j * 3 + 1] = c(py(i - 1), py(i), py(i + 1), py(i + 2)); o[j * 3 + 2] = press(j / ((n - 1f) * steps)) }
        return o
    }
    private fun level(y: Float, wave: Float = 0f): FloatArray = curve(-.12f * ww - s * .3f, y, ww * .3f, y - wave, ww * .7f, y + wave, ww * 1.12f + s * .3f, y)

    /** Hands a finished layer over. */
    private fun on(name: String, out: (Plate) -> Unit, clip: Boolean = false, work: () -> Unit) {
        layer = doc.newLayer(name); doc.layers.clear(); doc.layers.add(layer); work(); val px = IntArray(w * h); val t = IntArray(TS * TS)
        for (k in layer.tiles.keys.toList()) { val x0 = keyX(k) * TS; val y0 = keyY(k) * TS; if (x0 >= w || y0 >= h || x0 + TS <= 0 || y0 + TS <= 0) continue; (doc.pixels(layer, k) ?: continue).getPixels(t, 0, TS, 0, 0, TS, TS); for (y in max(0, -y0) until min(TS, h - y0)) for (x in max(0, -x0) until min(TS, w - x0)) { val c = t[y * TS + x]; if (c ushr 24 != 0) px[(y0 + y) * w + x0 + x] = c } }
        doc.layers.clear(); layer.tiles.clear(); if (stop()) throw Stopped(); if (px.any { it != 0 }) out(Plate(name, px, clip))
    }

    // ---------------------------------------------------------------- the place

    private val line = hh * r(.735f, .60f, .74f).let { if (w > h) it * .92f else if (h > w * 1.6f) it * .90f else it }; private val room = hh - line; private val tall = min(line, s * 1.5f)
    private val grow = spec.growth; private val much = spec.clouds
    /** The waterline, from the horizon to the right edge or to the lower one; first x as a distance from the right edge, then y below the horizon. */
    private val shore: FloatArray
    init {
        val k = max(1f, room / (.262f * s) * .82f); val wide = r(1f, .75f, 1.35f); val o = floatArrayOf(.50f, .004f, .385f, .013f, .295f, .038f, .245f, .075f, .215f, .110f, .160f, .146f, .080f, .186f, -.03f, .238f, -.20f, .31f)
        shore = FloatArray(o.size) { i -> val j = i / 2; val wob = if (first || j == 0) 0f else r(-.02f, .02f); if (i % 2 == 0) ww - s * (o[i] * wide + wob) else line + s * (o[i] * (1 + (k - 1) * Fields.step(0f, .2f, o[i])) + wob * .3f) }
    }
    private fun shoreAt(t: Float): FloatArray { val p = coast; val n = p.size / 3; val i = (t * (n - 1)).toInt().coerceIn(0, n - 1); return floatArrayOf(p[i * 3], p[i * 3 + 1]) }
    private val coast = curve(*shore)
    /** The waterline moved inland by a share of the beach ([f]), or out to sea where that is below 0. */
    private fun along(f: Float, size: (Float) -> Float = { 1f }): FloatArray { val n = coast.size / 3; return FloatArray(coast.size) { i -> val j = i / 3; val t = j / (n - 1f); val x = coast[j * 3]; val y = coast[j * 3 + 1]; when (i % 3) { 0 -> if (f >= 0) x + (ww + s * .12f - x) * f else x + s * f * (.25f + t); 1 -> if (f >= 0) y + (line + s * .012f + (y - line) * .72f - y) * f else y - s * f * (.02f + .35f * t); else -> size(t) } } }

    fun paint(stop: () -> Boolean, out: (Plate) -> Unit): Boolean { this.stop = stop; return try { all(out); true } catch (e: Stopped) { false } }

    private fun all(out: (Plate) -> Unit) {
        on("Sky", out) { sky() }
        if (much > .04f) { on("High clouds", out) { high() }; on("Clouds", out) { clouds() } }
        on("Sea", out) { sea() }; on("Light in the water", out) { shine() }
        on("Headland", out) { headland() }
        on("Forest", out) { forest() }
        on("Sand", out) { sand() }; on("Surf", out) { surf() }
        if (grow > .22f) on("Tree", out) { tree() }
        if (r(1f, 0f, 1f) > .35f) on("Hut", out) { hut() }
        on("Undergrowth", out) { undergrowth() }
        on("Palm in front", out) { front() }
        val fog = max(0f, spec.fog - .5f) * 2 + max(0f, spec.mist - .4f) * .8f; if (fog > .02f) on("Haze", out) { for (i in 0..4) stroke("round", mix(m.fog, m.cloud, .3f), s * (.10f + .10f * i), level(line + s * (.06f - .05f * i) * (1 + spec.lie)), f = 1f, o = fog * (.42f - .06f * i)) }
        val beams = max(0f, spec.beams - .10f); if (beams > .02f) on("Sunbeams", out) { beams(beams) }
    }

    private fun sky() {
        val n = 15; val step = line / (n - 1.5f)
        for (i in 0..n) { val t = (i / (n - 1f)).coerceAtMost(1f); val c = if (t < .55f) mix(m.skyTop, mix(m.skyTop, m.skyLow, .45f), t / .55f) else mix(mix(m.skyTop, m.skyLow, .45f), m.skyLow, (t - .55f) / .45f); stroke("round", c, step * 3.4f, level(step * (i - .8f)), f = if (i == 0) 0f else .85f) }
        // the sun stands outside, on the side the sea is on
        for (i in 0..3) dab("airbrush", mix(m.skyLow, 0xFFFFFF, .55f), s * (1.25f - i * .26f), s * .02f, tall * .02f + (line - tall) * .2f, f = 1f, o = .34f)
    }

    private fun high() {
        repeat((3 + 7 * much).toInt()) { val y = line * r(.10f, .62f); val x = ww * r(-.1f, .9f); val l = s * r(.30f, .75f); val up = l * r(-.22f, .10f); stroke("wisp", m.cloud, s * r(.05f, .13f), curve(x, y, x + l * .5f, y + up * .4f, x + l, y + up) { sin(it * PI.toFloat()).pow(.6f) }, o = r(.35f, .8f)) }
    }

    /** One great billow: a body in the shade, a soft shadow that rounds it, and on its shoulder smaller ones that the sun reaches. [sun]: how much of it, 0 to 1. */
    private fun billow(x: Float, y: Float, z: Float, sun: Float) {
        val white = m.cloud; val dim = mix(m.cloud, m.cloudShade, .62f + .38f * (1 - sun)); val a0 = r(3.0f, 3.5f); val a1 = r(5.2f, 5.9f); fun arc(k: Float, from: Float, to: Float, press: (Float) -> Float): FloatArray { val o = FloatArray(17 * 3); for (n in 0..16) { val t = n / 16f; val a = from + (to - from) * t; o[n * 3] = x + cos(a) * z * k * 1.12f; o[n * 3 + 1] = y + sin(a) * z * k * .92f + z * .06f; o[n * 3 + 2] = press(t) }; return o }
        stroke("cumulus", dim, z * 2.05f, curve(x - z * .40f, y + z * .16f, x, y - z * .06f, x + z * .44f, y + z * .20f) { .75f + .25f * sin(it * PI.toFloat()) }, a = .12f + .25f * sun, f = .45f)
        stroke("airbrush", mix(m.cloudShade, m.shade, .30f), z * 1.5f, curve(x - z * .25f, y + z * .50f, x + z * .3f, y + z * .38f, x + z * .75f, y + z * .34f), f = 1f, o = .52f - .22f * sun)
        if (sun > .12f) { stroke("cumulus", mix(dim, white, .45f + .5f * sun), z * r(.88f, 1.15f), arc(.56f, a0, a1) { t -> .50f + .50f * sin(t * PI.toFloat()).pow(.6f) }, a = .50f + .45f * sun, f = .4f)
            if (pick(.45f)) stroke("cumulus", mix(dim, white, .30f + .6f * sun), z * r(.62f, .85f), arc(r(.16f, .36f), a0 + .1f, a1 - r(.1f, .8f)) { t -> .35f + .65f * sin(t * PI.toFloat()) }, a = .45f + .4f * sun, f = .6f) }
    }
    /** Billows of all sizes in one heap that rises from [foot], the far ones first. */
    private fun heap(cx: Float, foot: Float, wide: Float, high: Float, lean: Float, sun: Float = 1f) {
        val n = (2.2f + 1.5f * high / (s * .5f)).roundToInt().coerceIn(2, 5); val all = ArrayList<FloatArray>(); val sway = FloatArray(n) { r(-.07f, .07f) }; val fat = FloatArray(n) { r(.82f, 1.2f) }; val step = high * .86f / max(1, n - 1)
        for (k in 0 until n) { val t = k / max(1f, n - 1f); val half = wide * .5f * (.20f + .80f * t.pow(.85f)) * fat[k]; val y = foot - high * .86f * (1 - t); val mid = cx + (lean * (1 - t) + sway[k]) * wide; val size = max(step * .72f, high * (.19f + .06f * t)); val many = max(1, (half * 2 / (size * 1.25f)).roundToInt()).coerceAtMost(if (high < s * .22f) 2 else 4)
            // whatever is big enough stands so close that no sky is left between them, and among them small ones of all sizes
            for (i in 0 until many) { val u = if (many == 1) 0f else (i / (many - 1f)) * 2 - 1; val gap = if (many == 1) half * .9f else half * 1.7f / (many - 1); val z = max(size * r(.86f, 1.45f), gap * .62f); all.add(floatArrayOf(mid + u * (half - z * .45f).coerceAtLeast(0f), y + r(-.04f, .05f) * high + u * u * high * .04f, z, (sun * (1.05f - .46f * t - .20f * u) + r(-.18f, .15f)).coerceIn(.05f, 1f))) }
        }
        all.sortBy { it[1] }; for (b in all) billow(b[0], b[1], b[2], b[3])
        // its foot is flat and gray, and frays
        stroke("round", mix(m.cloudShade, m.skyLow, .12f), high * .12f + s * .02f, curve(cx - wide * .54f, foot + high * .015f, cx, foot - high * .01f, cx + wide * .52f, foot + high * .02f) { .55f + .45f * sin(it * PI.toFloat()) }, f = 1f, o = .75f); stroke("airbrush", mix(m.cloudShade, m.skyLow, .35f), high * .16f + s * .03f, curve(cx - wide * .5f, foot + high * .05f, cx + wide * .5f, foot + high * .05f) { sin(it * PI.toFloat()).pow(.5f) }, f = 1f, o = .55f)
    }

    private fun clouds() {
        val top = min(line * .96f, s * 1.32f); val size = .62f + .76f * much
        // far away and low, where the air makes them pale
        val c = mix(m.cloudShade, m.skyLow, .45f); stroke("airbrush", c, s * .20f, level(line - s * .13f), f = 1f, o = .6f * min(1f, much * 1.5f))
        repeat((1 + 2 * much).toInt()) { val x = ww * r(.0f, 1f); val l = s * r(.25f, .45f); val y = line - s * r(.10f, .16f); stroke("cumulus", mix(m.cloud, c, r(.45f, .7f)), s * r(.16f, .24f), curve(x - l, y + s * .01f, x - l * .2f, y - s * .02f, x + l, y + s * .012f) { .45f + .55f * sin(it * PI.toFloat()) }, a = .45f, f = .8f, o = .85f) }
        val kind = if (first) 0 else q.nextInt(5); val low = line - s * .12f
        when (kind) {
            // a tower that fills half the sky, with others at its feet
            0, 1 -> { val x = ww * r(.36f, .20f, .62f)
                heap(x + s * r(.40f, .32f, .55f), low - s * .02f, s * r(.62f, .4f, .7f) * size, top * r(.50f, .34f, .60f) * size, r(-.05f, -.2f, .2f), .85f)
                heap(x - s * r(.44f, .36f, .60f), low - s * .02f, s * r(.56f, .4f, .7f) * size, top * r(.40f, .28f, .52f) * size, r(.10f, -.2f, .2f), .9f)
                heap(x + s * .03f, low, s * r(.72f, .5f, .84f) * size, top * r(.92f, .66f, .95f) * min(1.02f, size), r(.12f, -.18f, .18f))
                heap(x - s * r(.22f, .1f, .4f), low + s * .015f, s * r(.62f, .45f, .75f) * size, top * r(.27f, .20f, .34f) * size, r(-.05f, -.1f, .1f), .95f) }
            // a wall from side to side
            2 -> { val n = 4 + (w / h.toFloat() * 2).toInt(); for (i in (0 until n).shuffled(q)) heap(ww * ((i + .5f) / n + r(-.05f, .05f)), low - s * r(-.01f, .04f), ww / n * r(1.2f, 1.9f), top * r(.30f, .72f) * size, r(-.2f, .2f), r(.75f, 1f)); heap(ww * r(.2f, .7f), low + s * .02f, s * r(.6f, .9f), top * .22f * size, 0f, .9f) }
            // single ones of all sizes, small ones far away and large ones above
            3 -> { val n = (3 + 3 * much).toInt(); for (i in 0 until n) { val t = (i + .5f) / n; val z = s * (.18f + .46f * t * t) * r(.7f, 1.3f) * size; heap(ww * r(-.05f, 1.05f), low - (top * .84f) * t.pow(1.15f) + r(-.04f, .04f) * s, z * r(1.2f, 1.9f), z * r(.65f, 1.0f), r(-.2f, .2f), r(.85f, 1f)) } }
            // two towers and open sky between them
            else -> { val x = ww * r(.10f, .24f); heap(x, low, s * r(.55f, .75f) * size, top * r(.62f, .9f) * min(1.05f, size), r(-.05f, .2f)); heap(ww * r(.70f, .92f), low, s * r(.5f, .7f) * size, top * r(.45f, .78f) * size, r(-.2f, .05f), .85f); heap(ww * r(.36f, .56f), low + s * .015f, s * r(.45f, .7f) * size, top * r(.16f, .28f) * size, r(-.1f, .1f), .9f) }
        }
        // shreds that have come off, combed out by the wind
        repeat((3 + 6 * much).toInt()) { val x = ww * r(-.05f, .95f); val y = line - top * r(.30f, .98f); val l = s * r(.05f, .16f); stroke("wisp", m.cloud, s * r(.025f, .06f), curve(x - l, y + s * .012f, x, y, x + l, y - s * r(-.01f, .03f)) { sin(it * PI.toFloat()).pow(.5f) }, o = r(.7f, 1f)) }
        // flat gray banks below, and haze over the horizon
        for (i in 0..2) { val x = ww * r(-.1f, .3f); val y = line - s * (.112f - .032f * i); stroke("round", mix(m.cloudShade, m.shade, .12f + .12f * i), s * (.05f + .02f * i), curve(x - s * .2f, y, x + ww * .3f, y - s * .008f, x + ww * r(.6f, .9f), y + s * .004f) { .45f + .55f * abs(sin(it * 5.3f + i)) }, f = 1f, o = .62f * min(1f, much * 1.6f)) }
        stroke("round", mix(m.skyLow, m.fog, .5f), s * .10f, level(line - s * .008f), f = 1f, o = .85f)
    }

    private fun sea() {
        val n = 16; for (i in 0..n) { val t = i / n.toFloat(); val y = line + room * t.pow(1.5f); val d = room * ((min(1f, t + 1f / n)).pow(1.5f) - max(0f, t - 1f / n).pow(1.5f)); val c = if (t < .35f) mix(m.deep, m.water, t / .35f) else mix(m.water, m.shoal, ((t - .35f) / .65f).pow(.9f) * .80f); val z = max(s * .012f, d * 1.5f); stroke("round", c, z, level(y + z * .5f), f = if (i == 0) .04f else .55f) }
        // long patches of deeper and of lighter water
        repeat(34) { val t = r(.03f, 1f); val y = line + room * t * t + s * .006f; val l = s * r(.10f, .42f) * (.4f + t); val x = ww * r(-.1f, 1.1f); val dark = pick(.5f); stroke("ripple", if (dark) mix(m.deep, m.water, .35f + .4f * t) else mix(m.shoal, 0xFFFFFF, .25f), s * (.018f + .13f * t * t), curve(x - l, y, x, y + s * .004f, x + l, y) { sin(it * PI.toFloat()).pow(.5f) }, o = if (dark) .55f else .50f) }
    }

    private fun shine() {
        val white = mix(m.shoal, 0xFFFFFF, .72f)
        for (i in 0..4) { val t = .34f + .185f * i; val y = line + room * t; val z = s * (.10f + .42f * t * t); stroke("net", white, z, curve(-s * .1f, y, ww * .35f, y + z * .1f, ww * .72f, y - z * .05f, ww * 1.1f, y) { 1f }, a = .95f - .45f * t, f = .9f, o = .06f + .50f * t * t * t) }
        // close to the beach one sees the ground
        stroke("net", white, s * .22f, along(-.30f) { .02f + .98f * Fields.step(.1f, .9f, it) }, a = .62f, f = .9f, o = .50f)
        repeat(9) { val t = r(.05f, .9f); dab("ripple", 0xFFFFFF, s * (.03f + .12f * t), ww * r(0f, .75f), line + room * t * t, o = .75f) }
    }

    private val air = mix(mix(m.skyLow, m.skyTop, .50f), m.shoal, .25f)
    /** Leaves in one heap: the dark ones below, the ones in the sun on top. [air]: how much of the sky lies between. */
    private fun bush(x: Float, y: Float, rx: Float, ry: Float, air: Float, leaf: Float = .5f, fresh: Float = 0f) {
        val sun = mix(mix(m.leaf, m.grass, fresh), this.air, air); val dark = mix(mix(m.leafShade, m.leaf, .22f), this.air, air * .85f); val z = min(rx, ry)
        stroke("crown", dark, z * 1.35f, curve(x - rx * .62f, y + ry * .34f, x, y + ry * .22f, x + rx * .66f, y + ry * .36f) { .8f + .2f * sin(it * 3.1f) }, a = leaf)
        stroke("crown", mix(dark, sun, .55f), z * 1.2f, curve(x - rx * .62f, y - ry * .05f, x + rx * .05f, y - ry * .20f, x + rx * .62f, y - ry * .02f) { .75f + .25f * sin(it * 3.1f) }, a = leaf)
        stroke("crown", sun, z * .92f, curve(x - rx * .58f, y - ry * .30f, x - rx * .10f, y - ry * .56f, x + rx * .42f, y - ry * .40f) { .65f + .35f * sin(it * 3.1f) }, a = leaf)
    }

    /** The same from far away, where one does not see single leaves any more, only calm shapes in few tones. */
    private fun grove(x: Float, y: Float, rx: Float, ry: Float, far: Float) {
        val sun = mix(mix(m.leaf, m.grass, .30f), air, far); val dark = mix(mix(m.leafShade, m.leaf, .30f), air, far * .95f); val calm = .55f + .35f * far
        stroke("round", mix(dark, sun, .12f), ry * 1.0f, curve(x - rx * .85f, y + ry * .42f, x - rx * .4f, y + ry * .16f, x, y + ry * .12f, x + rx * .4f, y + ry * .16f, x + rx * .85f, y + ry * .42f) { .45f + .55f * sin(it * PI.toFloat()).pow(.6f) }, f = .06f)
        stroke("crown", mix(dark, sun, .28f), ry * 1.35f, curve(x - rx * .75f, y + ry * .20f, x, y - ry * .02f, x + rx * .75f, y + ry * .22f) { .7f + .3f * sin(it * PI.toFloat()) }, a = .75f, f = calm)
        stroke("crown", mix(dark, sun, .62f), ry * .95f, curve(x - rx * .70f, y - ry * .10f, x, y - ry * .38f, x + rx * .66f, y - ry * .08f) { .6f + .4f * sin(it * PI.toFloat()) }, a = .7f, f = calm)
        stroke("crown", sun, ry * .62f, curve(x - rx * .62f, y - ry * .32f, x - rx * .10f, y - ry * .62f, x + rx * .42f, y - ry * .40f) { .55f + .45f * abs(sin(it * 6f + x)) }, a = .65f, f = calm)
    }

    private fun palm(x: Float, y: Float, high: Float, lean: Float, far: Float, fruit: Boolean) {
        val tx = x + lean * high; val ty = y - high; val trunk = mix(mix(m.soil, m.shade, .18f), air, far); stroke("bark", trunk, high * .060f, curve(x, y, x + lean * high * .30f, y - high * .5f, tx, ty) { 1f - .38f * it }, a = 0f, f = .3f)
        val l = high * r(.40f, .50f); val n = 9 + q.nextInt(3); val all = (0 until n).map { i -> val a = (i + r(-.25f, .25f)) / n * 6.2832f; floatArrayOf(cos(a), sin(a) * .62f - .32f, r(.85f, 1.1f)) }.sortedBy { it[1] }
        for ((i, d) in all.withIndex()) { val k = i / (n - 1f); val e = l * d[2]; val c = mix(mix(m.leafShade, m.leaf, .35f + .5f * (1 - abs(k - .55f))), air, far); stroke("palm", c, e * .52f, curve(tx, ty, tx + d[0] * e * .42f, ty + d[1] * e * .55f - e * .05f, tx + d[0] * e * .80f, ty + d[1] * e * .78f + e * .13f, tx + d[0] * e * 1.02f, ty + d[1] * e * .88f + e * .36f) { min(1f, .55f + it) }, a = 0f, f = .25f) }
        if (fruit) dab("fruit", mix(m.bloom, air, far * .7f), high * .16f, tx, ty + high * .045f, a = .5f)
    }

    private fun headland() {
        val x = ww * r(.12f, .05f, .30f); val l = s * r(.34f, .22f, .5f) * (if (w > h) 1.3f else 1f); val high = s * r(.085f, .045f, .11f); val air = .40f
        val n = 6; for (i in 0 until n) { val t = (i + .5f) / n; val z = high * (.35f + .75f * sin((.25f + .75f * t) * PI.toFloat() * .8f)); grove(x + l * t, line - z * .48f, l / n * 1.0f, z * .74f, air + .06f * (1 - t)) }
        for (i in 0..1) stroke("oil", mix(mix(m.soil, m.sand, .20f + .35f * i), this.air, .25f), s * (.016f - .006f * i), curve(x - l * .02f, line - s * (.004f + .004f * i), x + l * .5f, line - s * (.006f + .004f * i), x + l * 1.03f, line - s * (.004f + .004f * i)) { .45f + .55f * abs(sin(it * 19f + i)) }, a = .8f)
        stroke("round", mix(m.deep, m.leafShade, .35f), s * .012f, curve(x - l * .02f, line + s * .007f, x + l * .5f, line + s * .009f, x + l * 1.04f, line + s * .007f) { sin(it * PI.toFloat()).pow(.4f) }, f = .7f, o = .5f)
    }

    private fun forest() {
        val from = coast[0]; val wide = ww - from + s * .1f; val k = .45f + .85f * grow
        for (row in 0..2) { val air = floatArrayOf(.52f, .34f, .16f)[row]; val n = 5 + row; for (i in 0 until n) { val t = (i + .5f + r(-.2f, .2f)) / n; val z = s * (.10f + .20f * t) * (1.15f - .22f * row) * k; val foot = line + s * (.004f + .010f * row) * (1 + t); val bx = from + wide * (t * (1.02f - .05f * row) + .02f + .05f * row); if (row < 2) grove(bx, foot - z * .60f, wide / n * 1.0f, z * .80f, air) else bush(bx, foot - z * .62f, wide / n * .95f, z * .80f, air, .55f, .4f) }
            if (row < 2) repeat((1 + 3 * grow).toInt()) { val t = r(.08f, .85f); palm(from + wide * t, line + s * .01f, s * (.13f + .17f * t) * r(.9f, 1.25f) * (1 + .12f * row), r(-.16f, .10f), air * .7f, pick(.5f)) } }
        // it is dark between the trunks
        stroke("round", mix(m.leafShade, m.dark, .35f), s * .035f, curve(from + s * .06f, line + s * .004f, from + wide * .5f, line + s * .004f, ww + s * .1f, line + s * .004f), f = 1f, o = .55f)
    }

    private fun sand() {
        val light = m.sand; val dim = mix(m.sand, m.soil, .30f)
        val n = 9; for (i in n downTo 0) { val f = .03f + .97f * i / n; stroke("round", mix(light, dim, .55f * f), s * .26f, along(f) { t -> (.06f + .94f * t.pow(1.1f)) * (if (i == 0) .30f else 1f) }, f = if (i == 0) .05f else .5f) }
        // wet where the waves have been
        stroke("round", mix(dim, m.shoal, .25f), s * .060f, along(.028f) { .15f + .85f * it }, f = .7f, o = .70f)
        repeat(9) { val f = r(.12f, .9f); stroke("spatter", if (pick(.5f)) mix(dim, m.soil, .5f) else mix(light, 0xFFFFFF, .6f), s * .10f, along(f) { t -> .1f + .7f * t }, o = .5f) }
        // hollows, long and flat
        repeat(8) { val t = r(.35f, .95f); val p = shoreAt(t); val x = p[0] + s * r(.10f, .40f); val y = p[1] - s * r(-.02f, .05f); val l = s * r(.03f, .10f); stroke("round", mix(dim, m.soil, .25f), s * .014f, curve(x - l, y, x, y + s * .004f, x + l, y + s * .001f) { sin(it * PI.toFloat()) }, f = 1f, o = .55f) }
        repeat(3 + q.nextInt(4)) { val t = r(.30f, .95f); val p = shoreAt(t); stone(p[0] + s * r(.05f, .34f), p[1] - s * r(-.01f, .04f), s * r(.010f, .026f) * (.4f + t)) }
    }
    private fun stone(x: Float, y: Float, z: Float) {
        val c = mix(m.shade, m.soil, .45f); stroke("round", mix(m.soil, m.shade, .5f), z * .9f, curve(x - z * .6f, y + z * .42f, x + z * 1.5f, y + z * .46f), f = 1f, o = .40f)
        stroke("round", mix(c, m.dark, .45f), z * 1.0f, curve(x - z * .55f, y + z * .10f, x, y, x + z * .6f, y + z * .14f) { .72f + .28f * sin(it * 3.1f) }, f = .12f); stroke("round", mix(c, m.lit, .35f), z * .55f, curve(x - z * .55f, y - z * .02f, x - z * .1f, y - z * .20f, x + z * .35f, y - z * .06f) { .55f + .45f * sin(it * 3.1f) }, f = .8f, o = .85f)
        if (pick(.7f)) stroke("crown", mix(m.leaf, m.leafShade, .2f), z * .52f, curve(x - z * .4f, y - z * .30f, x + z * .30f, y - z * .32f), a = .2f)
    }

    private fun surf() {
        // shallow water gets paler towards the sand
        for (i in 0..3) stroke("round", mix(m.shoal, 0xFFFFFF, .10f + .12f * i), s * (.22f - .045f * i), along(-.20f + .05f * i) { .12f + .88f * it }, f = 1f, o = .42f)
        stroke("surf", 0xFFFFFF, s * .10f, back(along(-.15f)) { t -> .02f + .88f * t }, a = .10f, f = .8f, o = .50f)
        stroke("surf", 0xFFFFFF, s * .115f, back(along(-.035f)) { t -> .16f + .84f * t }, a = .50f, f = .4f, o = .97f)
        stroke("round", 0xFFFFFF, s * .012f, along(-.005f) { .25f + .75f * it * (.7f + .3f * sin(it * 40f)) }, f = .3f, o = .8f)
    }
    /** The same line from the other end: the surf has its edge on the right of the stroke. */
    private fun back(p: FloatArray, press: (Float) -> Float): FloatArray { val n = p.size / 3; return FloatArray(p.size) { i -> val j = n - 1 - i / 3; if (i % 3 == 2) press(j / (n - 1f)) else p[j * 3 + i % 3] } }

    private fun undergrowth() {
        val n = (5 + 8 * grow).toInt(); for (i in 0 until n) { val t = i / (n - 1f); val x = coast[0] + s * .10f + (ww - coast[0]) * (t * 1.02f); val y = line + s * (.006f + .115f * t.pow(1.6f)) + s * r(-.006f, .006f); val z = s * (.030f + .085f * t) * (.6f + .7f * grow) * r(.8f, 1.2f)
            stroke("round", mix(m.soil, m.leafShade, .45f), z * .5f, curve(x - z * 1.2f, y + z * .28f, x + z * 1.2f, y + z * .30f), f = 1f, o = .45f); bush(x, y - z * .28f, z * 1.25f, z * .80f, .06f, .45f, .55f); if (pick(.55f)) stroke("fruit", m.bloom, z * .85f, curve(x - z * .5f, y - z * .30f, x + z * .7f, y - z * .22f), a = .5f)
            if (pick(.35f)) for (k in 0..4) { val a = -2.6f + k * .52f + r(-.1f, .1f); val l = z * r(1.1f, 1.7f); stroke("palm", mix(m.grass, m.leafShade, .25f), l * .30f, curve(x, y - z * .2f, x + cos(a) * l * .5f, y - z * .2f + sin(a) * l * .6f, x + cos(a) * l, y - z * .2f + sin(a) * l * .75f), a = .5f, f = .2f) } }
        stroke("grass", mix(m.grass, m.leafShade, .3f), s * .035f, curve(coast[0] + s * .16f, line + s * .022f, ww - s * .1f, line + s * .10f, ww + s * .05f, line + s * .14f), o = .8f)
    }

    private fun hut() {
        fun one(x: Float, y: Float, z: Float, air: Float) {
            val wood = mix(m.soil, m.fog, air); val dark = mix(mix(m.soilShade, m.soil, .2f), m.fog, air); val straw = mix(mix(m.soil, m.sand, .42f), m.fog, air); val eave = y - z * .92f; val ridge = eave - z * .62f
            stroke("round", mix(m.soilShade, m.leafShade, .4f), z * .30f, curve(x - z * .8f, y + z * .05f, x + z * .9f, y + z * .05f), f = 1f, o = .5f)
            for (d in floatArrayOf(-.62f, .62f)) stroke("bark", dark, z * .085f, curve(x + d * z * .82f, y - z * .06f, x + d * z * .78f, eave), a = .5f)
            for (i in 0..2) stroke("oil", if (i == 0) dark else wood, z * .085f, curve(x - z * .95f, y - z * (.20f - .075f * i), x + z * .98f, y - z * (.19f - .075f * i)), a = .25f)
            for (d in floatArrayOf(-.86f, -.05f, .88f)) stroke("bark", wood, z * .105f, curve(x + d * z, y + z * .10f, x + d * z * .97f, y - z * .5f, x + d * z * .96f, eave), a = .5f)
            stroke("round", dark, z * .16f, curve(x - z * 1.05f, eave - z * .02f, x + z * 1.06f, eave - z * .02f), f = .3f, o = .9f)
            // straw, combed down from the ridge in two layers
            for (row in 0..1) { val c = if (row == 0) mix(straw, dark, .40f) else straw; val count = 15; for (i in 0 until count) { val t = i / (count - 1f) * 2 - 1; val x1 = x + t * z * (1.22f - .16f * row); val x0 = x + t * z * .50f; stroke("hair", mix(c, if (i % 3 == 0) dark else m.sand, .14f), z * .22f, curve(x0, ridge + z * r(-.03f, .03f), (x0 + x1) / 2, (ridge + eave) / 2 - z * .03f, x1, eave + z * (.12f - .22f * row) + z * r(-.04f, .05f)) { 1f - .25f * it }, a = .6f) } }
            stroke("bark", mix(wood, straw, .4f), z * .08f, curve(x - z * .56f, ridge, x + z * .56f, ridge - z * .01f), a = .5f)
        }
        val two = r(1f, 0f, 1f) > .5f; if (two) one(ww - s * r(.20f, .16f, .30f), line - s * .022f, s * .062f, .30f); one(ww - s * r(.035f, .0f, .16f), line + s * .028f, s * r(.135f, .10f, .15f), .04f)
    }

    private fun tree() {
        val x = ww - s * r(.075f, .02f, .16f); val y = line - s * .012f; val high = s * r(.47f, .36f, .54f) * (.75f + .35f * grow); val top = y - high; val c = mix(m.soilShade, m.soil, .22f)
        val lean = -r(.10f, .04f, .16f) * s; stroke("bark", c, s * .072f, curve(x, y + s * .02f, x - s * .008f, y - high * .35f, x + lean * .45f, y - high * .62f, x + lean, top) { 1f - .55f * it }, a = 1f, f = .2f)
        for (i in 0..4) { val a = y - high * (.45f + .10f * i); val d = if (i % 2 == 0) -1 else 1; val l = s * r(.12f, .22f); stroke("bark", c, s * .032f, curve(x + lean * .3f, a, x + lean * .3f + d * l * .5f, a - l * .38f, x + lean * .3f + d * l, a - l * .55f) { 1f - .7f * it }, a = 1f, f = .2f) }
        // the crown grows in heaps, from the back to the front and from below to the sun
        val wide = s * r(.385f, .30f, .46f) * (.7f + .45f * grow); val heaps = ArrayList<FloatArray>(); val n = (9 + 9 * grow).toInt(); for (i in 0 until n) { val a = i * 2.39996f; val f = sqrt((i + .5f) / n); heaps.add(floatArrayOf(x + lean * .9f + cos(a) * f * wide * .82f, top + s * .04f + sin(a) * f * wide * .54f, wide * r(.22f, .33f))) }
        heaps.sortBy { -it[1] + r(-.02f, .02f) * s }; for ((i, b) in heaps.withIndex()) { val up = ((top - b[1]) / (wide * .54f)).coerceIn(-1f, 1f); bush(b[0], b[1], b[2] * 1.12f, b[2] * .74f, .02f + .03f * (1 - up), .30f, .72f + .28f * up); if (i % 3 == 1 && spec.growth > .25f) stroke("fruit", if (i % 2 == 0) m.bloom else mix(m.bloom, 0xFFB03A, .45f), b[2] * .55f, curve(b[0] - b[2] * .5f, b[1] + b[2] * .35f, b[0] + b[2] * .4f, b[1] + b[2] * .42f), a = if (i % 2 == 0) .5f else .1f) }
    }

    /** What hangs into the picture from above, close to one's eyes. */
    private fun front() {
        val x = ww + s * r(.0f, -.02f, .05f); val y = line - tall * r(.86f, .72f, .95f) * (if (h > w * 1.5f) .82f else 1f); val l = s * r(.40f, .34f, .50f) * (.7f + .5f * grow); val c = mix(m.leafShade, m.leaf, .45f)
        stroke("bark", mix(m.soil, m.dark, .35f), s * .055f, curve(x + s * .06f, y + s * .42f, x + s * .015f, y + s * .20f, x - s * .035f, y) { 1f - .2f * it }, a = 0f, f = .25f)
        for ((i, a) in floatArrayOf(-2.75f, -.7f, -1.75f, 2.95f, 2.45f, 2.02f, .9f, 1.45f).withIndex()) { val b = a + (if (first) 0f else r(-.16f, .16f)); val e = l * r(.85f, 1.1f); val dx = cos(b); val dy = sin(b) * .8f; val px = x - s * .035f; stroke("palm", if (i % 2 == 0) c else mix(c, m.leaf, .45f), e * .46f, curve(px, y, px + dx * e * .40f, y + dy * e * .42f - e * .06f, px + dx * e * .76f, y + dy * e * .74f + e * .05f, px + dx * e * 1.0f, y + dy * e * .9f + e * .26f) { min(1f, .5f + it) }, a = 0f, f = .2f) }
        if (grow > .3f) { stroke("fruit", mix(m.bloom, 0x6A1748, .72f), s * .20f, curve(x - s * .075f, y + s * .035f, x - s * .01f, y + s * .075f), a = 1f) }
    }

    private fun beams(k: Float) {
        val x0 = -s * .10f; val y0 = (line - tall) * .2f - s * .10f; for (i in 0..5) { val a = .30f + i * .20f + r(-.05f, .05f); val l = s * r(.7f, 1.25f); stroke("round", mix(m.white, m.skyLow, .2f), s * r(.10f, .24f), curve(x0, y0, x0 + cos(a) * l * .5f, y0 + sin(a) * l * .5f, x0 + cos(a) * l, y0 + sin(a) * l) { .12f + .88f * it }, f = 1f, o = k * r(.12f, .30f)) }
    }

    /** Where lines that run across, along and up meet, in pixels: two of them on the horizon. */
    fun vanishing(): FloatArray = floatArrayOf(-.6f * ww, line, 1.6f * ww, line, ww / 2, hh * 9)

    private companion object { const val OPAQUE = 0xFF shl 24 }
}
