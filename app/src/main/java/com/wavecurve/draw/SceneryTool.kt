package com.wavecurve.draw

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.util.Log
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import com.wavecurve.draw.engine.*
import com.wavecurve.draw.ui.*
import com.wavecurve.draw.ui.Aero.dp
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.math.*

fun Spec.toJson(): JSONObject = JSONObject().put("place", place.name).put("mood", mood.name).put("seed", seed).put("skies", skies.name).also { o -> for ((k, v) in listOf("decay" to decay, "growth" to growth, "fog" to fog, "clouds" to clouds, "sun" to sun, "turn" to turn, "rise" to rise, "tilt" to tilt, "near" to near, "start" to start, "lie" to lie, "mist" to mist, "beams" to beams, "high" to high, "glow" to glow, "gloss" to gloss, "warm" to warm, "vivid" to vivid, "light" to light, "contrast" to contrast)) o.put(k, v.toDouble()); o.put("deep", deep); o.put("tile", tile); o.put("ahead", ahead.toDouble()); o.put("lift", lift.toDouble()); o.put("paint", JSONObject().also { q -> for (p in Part.entries) if (paint[p.ordinal] != 0) q.put(p.name, paint[p.ordinal]) }) }
fun specOf(o: JSONObject?): Spec {
    val s = Spec(); if (o == null) return s
    s.place = Place.entries.firstOrNull { it.name == o.optString("place") } ?: s.place; s.mood = Mood.entries.firstOrNull { it.name == o.optString("mood") } ?: s.mood; if (s.mood == Mood.AQUA && !o.has("paint")) s.mood = Mood.OWN; s.seed = o.optInt("seed", 1); s.skies = Skies.entries.firstOrNull { it.name == o.optString("skies") } ?: s.skies
    fun f(k: String, d: Float) = o.optDouble(k, d.toDouble()).toFloat()
    s.decay = f("decay", s.decay); s.growth = f("growth", s.growth); s.fog = f("fog", s.fog); s.clouds = f("clouds", s.clouds); s.sun = f("sun", s.sun); s.turn = f("turn", 0f); s.rise = f("rise", 0f); s.tilt = f("tilt", 0f); s.near = f("near", 1f); s.start = f("start", s.start); s.lie = f("lie", s.lie); s.mist = f("mist", s.mist); s.beams = f("beams", s.beams); s.high = f("high", 0f); s.glow = f("glow", s.glow); s.gloss = f("gloss", s.gloss); s.warm = f("warm", 0f); s.vivid = f("vivid", 0f); s.light = f("light", 0f); s.contrast = f("contrast", 0f); s.deep = o.optBoolean("deep") && s.place == Place.HALL; s.tile = o.optBoolean("tile"); s.ahead = o.optDouble("ahead", 0.0).toFloat(); s.lift = o.optDouble("lift", 0.0).toFloat()
    o.optJSONObject("paint")?.let { q -> for (p in Part.entries) s.paint[p.ordinal] = q.optInt(p.name) }; return s
}

/** Tells the engine where the painted pictures are. */
fun openPictures(c: Context) { val from = c.applicationContext.assets
    Pictures.open = { n, less -> val o = BitmapFactory.Options().apply { inSampleSize = less; inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false }; from.open("paint/$n.webp").use { BitmapFactory.decodeStream(it, null, o) }?.let { b -> val p = IntArray(b.width * b.height); b.getPixels(p, 0, b.width, 0, 0, b.width, b.height); Pictures.Img(b.width, b.height, p).also { b.recycle() } } } }

/** The scenery one is looking for while its panel is open. A small picture of it follows the finger, and a better one comes as soon as it rests. */
class SceneryTool(private val a: MainActivity) {
    val spec = a.settings.scene
    /** Small pictures of all places, in the light they were made for. */
    val small = HashMap<Place, Bitmap>(); @Volatile private var light: Mood? = null
    private val pool = Executors.newSingleThreadExecutor { r -> Thread(r, "scenery").apply { isDaemon = true } }
    @Volatile private var wanted = 0; @Volatile private var over = false; private var running = false; private var held = false
    /** How large the better picture is. Where memory is short it gets smaller, and nothing else happens. */
    @Volatile private var fine = 440
    /** Runs before each look; tests let something go wrong here. */
    internal var fault: () -> Unit = {}
    /** Called when one of the small pictures is ready. */
    var ready: () -> Unit = {}

    /** Something has changed. [moving]: and will go on changing. */
    fun changed(moving: Boolean = false) { wanted++; held = moving; next() }

    private fun shape(short: Int): Pair<Int, Int>? { val f = a.canvas.frame ?: return null; val k = short / min(f.width(), f.height()); return (f.width() * k).roundToInt().coerceIn(16, short * 4) to (f.height() * k).roundToInt().coerceIn(16, short * 4) }

    private fun next() {
        if (running || over) return; val n = wanted; val s = spec.copy(); val rough = shape(150) ?: return; val good = shape(fine) ?: return; running = true; val wait = held
        pool.execute {
            // whatever goes wrong with one look must never take the app and the drawing with it
            try {
                fault(); show(Scenery(s, rough.first, rough.second, false).picture { over }, rough, n)
                if (!wait && wanted == n) show(Scenery(s, good.first, good.second).picture { over || wanted != n }, good, n)
                if (!wait && wanted == n) thumbs(s.mood) { over || wanted != n }
            } catch (e: Throwable) { Log.e("AquaDraw", "scenery ${s.toJson()}", e); if (short(e)) fine = max(220, fine * 2 / 3) else a.runOnUiThread { if (!over) a.say("This view cannot be shown") } }
            a.runOnUiThread { running = false; if (wanted != n || (wait && !held)) next() }
        }
    }
    private fun show(px: IntArray?, size: Pair<Int, Int>, n: Int) { px ?: return; val b = bitmap(px, size.first, size.second); a.runOnUiThread { if (!over) { a.canvas.scene = b; a.canvas.invalidate() } } }

    private fun thumbs(m: Mood, stop: () -> Boolean) {
        val have = if (light == m) synchronized(small) { small.keys.toSet() } else emptySet(); if (light != m) { light = m; a.runOnUiThread { if (light == m) synchronized(small) { small.clear() } } }
        for (p in Place.shown) { if (p in have) continue; val s = Spec(p, m, if (p.colored) 1 else if (p == Place.LAGOON) 6 else 5); s.fog = .5f; val px = Scenery(s, 132, 96, true).picture(stop) ?: return; val b = bitmap(px, 132, 96); a.runOnUiThread { if (light == m) { synchronized(small) { small[p] = b }; ready() } } }
    }

    fun end() { over = true; pool.shutdown(); a.canvas.scene = null; Pictures.forget() }

    companion object {
        /** Whether something failed because memory ran out, on whichever thread that was. */
        fun short(e: Throwable): Boolean = generateSequence(e) { it.cause.takeIf { c -> c !== it } }.take(8).any { it is OutOfMemoryError }
        fun bitmap(px: IntArray, w: Int, h: Int): Bitmap = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}

private var sceneTab = 0
/** What is being colored: one of the parts, or -1 for everything. */
private var scenePart = -1

/** Scrolls so far that what is chosen can be seen. */
private fun <T : View> T.showing(v: View): T { post { scrollTo(max(0, v.left - dp(96)), 0) }; return this }

/** Everything there is to choose about a scenery. */
fun sceneryPanel(a: MainActivity, p: Panel) {
    val t = a.scenery ?: return; val s = t.spec
    fun again() = a.refreshPanel("scenery") { sceneryPanel(a, it) }
    p.tabs(Segments(a, listOf("Place", "Color", "Nature", "Air", "View"), selected = sceneTab) { sceneTab = it; again() })
    fun slider(n: String, lo: Float, hi: Float, v: Float, log: Boolean = false, show: (Float) -> String, put: (Float) -> Unit) = AeroSlider(a, n, lo, hi, v, log, show).apply { onChange = { put(it); t.changed(true) }; onRelease = { t.changed() } }
    fun near(v: Float, w: Float) = if (abs(v) < w) 0f else v
    when (sceneTab) {
        0 -> {
            val places = LinearLayout(a); val chips = Place.shown.map { q -> PlaceChip(a, q, t.small[q], s.mood).apply { isSelected = s.place == q; setOnClickListener { if (q.colored && s.mood == Mood.AQUA) s.mood = Mood.OWN; if (q.colored && !s.place.colored) s.calm(); if (q.colored && q != s.place) s.seed = 1; s.place = q; s.deep = false; s.turn = 0f; s.rise = 0f; s.tilt = 0f; s.near = 1f; t.changed(); again() } } }
            chips.forEachIndexed { i, c -> places.addView(c, LinearLayout.LayoutParams(dp(92), dp(86)).apply { if (i > 0) leftMargin = dp(6) }) }
            t.ready = { chips.forEach { c -> t.small[c.place]?.let { c.picture = it } } }
            p.add(hscroll(a, places).showing(chips.first { it.isSelected }), 2)
            val moods = LinearLayout(a); Mood.shown.forEachIndexed { i, m -> moods.addView(MoodChip(a, m, Palette.of(Spec(s.place, m))).apply { isSelected = s.mood == m; setOnClickListener { s.mood = m; t.changed(); again() } }, LinearLayout.LayoutParams(dp(58), dp(58)).apply { if (i > 0) leftMargin = dp(4) }) }
            p.add(hscroll(a, moods).showing(moods.getChildAt(Mood.shown.indexOf(s.mood))), 8)
        }
        1 -> colors(a, p, s, t, ::again, ::slider)
        2 -> {
            val grow = slider("Overgrowth", 0f, 1f, s.growth, show = ::percent) { s.growth = it }
            p.add(if (s.place == Place.SUNKEN) row(a, slider("Glossy walls", 0f, 1f, s.gloss, show = ::percent) { s.gloss = it }, grow, gap = 20) else if (s.place.colored) grow else row(a, slider("Decay", 0f, 1f, s.decay, show = ::percent) { s.decay = it }, grow, gap = 20))
        }
        3 -> {
            p.add(row(a, slider("Fog", 0f, 1f, s.fog, show = ::percent) { s.fog = it }, slider("Begins", 0f, 1f, s.start, show = { if (it < .03f) "here" else if (it > .75f) "far away" else percent(it) }) { s.start = it }, gap = 20))
            p.add(row(a, slider("Height", 0f, 1f, s.lie, show = ::percent) { s.lie = it }, slider("Mist", 0f, 1f, s.mist, show = ::percent) { s.mist = it }, gap = 20), 4)
            p.add(row(a, slider("Sunbeams", 0f, 1f, s.beams, show = ::percent) { s.beams = it }, slider("Clouds", 0f, 1f, s.clouds, show = ::percent) { s.clouds = it }, gap = 20), 4)
            if (s.deep) p.add(slider("Glow", 0f, 1f, s.glow, show = ::percent) { s.glow = it }, 4)
            if (!s.place.colored) { val kinds = LinearLayout(a); Skies.entries.forEachIndexed { i, k -> kinds.addView(chip(a, k.label, s.skies == k) { s.skies = k; t.changed(); again() }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(34)).apply { if (i > 0) leftMargin = dp(6) }) }
            p.add(hscroll(a, kinds).showing(kinds.getChildAt(s.skies.ordinal)), 4) }
        }
        else -> {
            val from = slider("Light from", -1f, 1f, s.sun, show = { if (abs(it) < .08f) "behind" else if (it < 0) "left" else "right" }) { s.sun = it }; val high = slider("Sun", -1f, 1f, s.high, show = { if (it < -.1f) "lower" else if (it > .1f) "higher" else "as usual" }) { s.high = near(it, .1f) }
            val closer = slider("Closer", .5f, 3f, s.near, true, { "%.1f×".format(it) }) { s.near = it }
            if (s.place == Place.HALL) p.add(AeroSwitch(a, "Stand inside in 3D", null, s.deep) { s.deep = it; s.tilt = 0f; s.near = 1f; s.rise = 0f; s.turn = 0f; s.ahead = 0f; s.lift = 0f; t.changed(); again() })
            if (s.place.colored) p.add(AeroSwitch(a, "Seen in a mirror", null, s.sun > 0f) { s.sun = abs(s.sun) * (if (it) 1 else -1); t.changed() }) else p.add(row(a, from, high, gap = 20))
            if (s.place.built && !s.deep && (s.place != Place.SUNKEN || s.seed in 1..5)) p.add(AeroSwitch(a, "Tile beyond the edges", null, s.tile) { s.tile = it; t.changed() })
            fun tilt() = slider("Tilt", -25f, 25f, s.tilt, show = { "${near(it, 1f).roundToInt()}°" }) { s.tilt = near(it, 1f) }
            fun up() = slider("Look up", -30f, 40f, s.rise, show = { "${near(it, 1.5f).roundToInt()}°" }) { s.rise = near(it, 1.5f) }
            // only the places that are painted with their own light have a glow; in a built hall there is more to choose, so it is found with the air
            p.add(if (s.deep) row(a, closer, tilt(), gap = 20) else if (s.place.built) row(a, closer, slider("Glow", 0f, 1f, s.glow, show = ::percent) { s.glow = it }, gap = 20) else closer, 4)
            if (s.deep) { p.add(row(a, slider("Walk ahead", -20f, 42f, s.ahead, show = { "${near(it, .8f).roundToInt()} m" }) { s.ahead = near(it, .8f) }, slider("Height", 0f, 9f, s.lift, show = { "%.1f m".format(1.9f + near(it, .2f)) }) { s.lift = near(it, .2f) }, gap = 20), 4)
                p.add(row(a, slider("Turn around", -180f, 180f, s.turn, show = { "${near(it, 2f).roundToInt()}°" }) { s.turn = near(it, 2f) }, up(), gap = 20), 4) }
            else p.add(row(a, tilt(), up(), gap = 20), 4)
        }
    }
    p.add(AeroSwitch(a, "Light and fog on their own layers", null, a.settings.sceneApart) { a.settings.sceneApart = it }, 6)
    val all = IconButton(a, R.drawable.ic_shuffle, "Surprise me", glyph = 22f).apply { setOnClickListener { s.surprise(java.util.Random()); t.changed(); again() }; layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)) }
    val other = IconButton(a, R.drawable.ic_dice, "Another one", glyph = 22f).apply { setOnClickListener { s.other(java.util.Random()); t.changed(); if (s.place == Place.HALL) again() }; layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)) }
    p.add(row(a, all, other, gelButton(a, "Paint it", Gel.Kind.LEAF, R.drawable.ic_check) { a.paintScenery() }, gap = 6, weights = floatArrayOf(0f, 0f, 1f)), 8)
    // each page is of another height, and the picture makes room for it
    p.post { p.post { if (a.scenery === t) a.frameIntoView() } }
}

/** Colors worth trying for each part. */
private val ideas = mapOf(
    Part.SUN to intArrayOf(0xFFFFFF, 0xFFF3D6, 0xFFE0A8, 0xFFC48A, 0xFFB4B4, 0xD8F6FF, 0xC8FFE9, 0xE4D6FF),
    Part.SHADE to intArrayOf(0x2F7894, 0x2A5F9E, 0x4A4A8C, 0x6B4A86, 0x2C6E62, 0x5E7678, 0x3A3F4A, 0x7A4A4A),
    Part.SKY to intArrayOf(0x008CEE, 0x43C6F0, 0x7DF3F7, 0x9CC9D8, 0xFFB68A, 0xE88BB0, 0x5A4FB0, 0x16335E),
    Part.CLOUD to intArrayOf(0xFFFFFF, 0xEAF7FF, 0xFFE9D2, 0xFFD2D8, 0xF3E8FF, 0xD8E0F0, 0xB9C7CE, 0x8F9BA8),
    Part.STONE to intArrayOf(0xF0F6F4, 0xDCE5E6, 0xE6D3BE, 0xC9BFAE, 0xB7C4B4, 0x9FB4C4, 0xC9A59A, 0x6F7C82),
    Part.STEEL to intArrayOf(0x8AFDFA, 0x4FC3D9, 0xF8FFFF, 0xFF8A5C, 0xF2C94C, 0x7CBF6B, 0xD9534F, 0x6C7FB5),
    Part.LEAF to intArrayOf(0x78BE50, 0xC9F03A, 0x3FA65A, 0x1FA58A, 0x8FB35A, 0xE8A33D, 0xE0574F, 0xF5A3C7),
    Part.GRASS to intArrayOf(0x8FCB3A, 0xC9F26C, 0x5AAB76, 0x7AA88A, 0x4F7F5A, 0xD9C765, 0xC98F4A, 0xE6B7D0),
    Part.WATER to intArrayOf(0x2FB4DC, 0x2FC4D2, 0x3FE0C8, 0x1C7FD0, 0x3A5FB8, 0x5E9C8A, 0x7C6FC4, 0x2A4A5E),
    Part.FOG to intArrayOf(0xBFF0FA, 0xF4FFFF, 0xDCEEF0, 0xFFE2C8, 0xF6C9D2, 0xCFC4F0, 0xC8E8CC, 0x9FB4BE),
    Part.SOIL to intArrayOf(0xAF8062, 0xD9B98C, 0xF6EBD2, 0x8A5A40, 0x6B5A4E, 0xC96F4A, 0x9A9A8A, 0xE8D4E0),
    Part.BLOOM to intArrayOf(0xFF6F7D, 0xFFFFFF, 0xFFD23F, 0xFF8A3D, 0xE05AA8, 0xA46BE8, 0x5AA9FF, 0xFF3B4E))

/** What can be colored, and how. */
private fun colors(a: MainActivity, p: Panel, s: Spec, t: SceneryTool, again: () -> Unit, slider: (String, Float, Float, Float, Boolean, (Float) -> String, (Float) -> Unit) -> AeroSlider) {
    val now = Palette.of(s); val line = LinearLayout(a); val parts = Part.entries.filter { it != Part.STEEL || s.place.built }; if (scenePart >= 0 && Part.entries[scenePart] !in parts) scenePart = -1; var chosen: PartChip? = null
    fun put(n: Int, c: PartChip) { c.isSelected = scenePart == n; if (c.isSelected) chosen = c; c.setOnClickListener { scenePart = n; again() }; line.addView(c, LinearLayout.LayoutParams(dp(64), dp(58)).apply { if (line.childCount > 0) leftMargin = dp(2) }) }
    put(-1, PartChip(a, "Everything", intArrayOf(now.skyTop, now.lit, now.leaf, now.water), s.warm != 0f || s.vivid != 0f || s.light != 0f || s.contrast != 0f)); for (q in parts) put(q.ordinal, PartChip(a, q.label, intArrayOf(now.of(q)), s.paint[q.ordinal] != 0)); p.add(hscroll(a, line).showing(chosen!!), 2)
    fun signed(v: Float) = if (abs(v) < .02f) "0" else "%+d".format((v * 100).roundToInt())
    if (scenePart < 0) {
        fun one(n: String, v: Float, f: (Float) -> Unit) = slider(n, -1f, 1f, v, false, ::signed) { f(if (abs(it) < .03f) 0f else it) }
        p.add(row(a, one("Warmth", s.warm) { s.warm = it }, one("Richness", s.vivid) { s.vivid = it }, gap = 20), 6); p.add(row(a, one("Brightness", s.light) { s.light = it }, one("Contrast", s.contrast) { s.contrast = it }, gap = 20), 4)
        if (s.painted) p.add(chip(a, "All colors as painted") { s.plain(); t.changed(); again() }, 8, dp(34)); return
    }
    val part = Part.entries[scenePart]; val i = part.ordinal; val hsv = FloatArray(3); Color.colorToHSV(now.of(part) or OPAQUE, hsv)
    fun use(c: Int) { s.paint[i] = c or OPAQUE; t.changed(); again() }
    val some = LinearLayout(a).apply { gravity = android.view.Gravity.CENTER_VERTICAL }; if (s.paint[i] != 0) some.addView(chip(a, "As painted") { s.paint[i] = 0; t.changed(); again() }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(34)).apply { rightMargin = dp(6) })
    some.addView(chip(a, "Color of the pen") { use(a.settings.color) }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(34)).apply { rightMargin = dp(4) }); for (c in ideas.getValue(part)) some.addView(Drop(a, c, "%s %06X".format(part.label, c)).apply { setOnClickListener { use(c) } }, LinearLayout.LayoutParams(dp(38), dp(38))); p.add(hscroll(a, some), 6)
    fun mix() { s.paint[i] = Color.HSVToColor(hsv); chosen?.show(s.paint[i]) }
    p.add(row(a, slider("Hue", 0f, 360f, hsv[0], false, { "${it.roundToInt()}°" }) { hsv[0] = it.coerceIn(0f, 359.9f); mix() }, slider("Richness", 0f, 1f, hsv[1], false, ::percent) { hsv[1] = it; mix() }, slider("Light", 0f, 1f, hsv[2], false, ::percent) { hsv[2] = it; mix() }, gap = 14), 4)
}

/** A round dab of one color. */
@SuppressLint("ViewConstructor")
private class Drop(c: Context, private val color: Int, name: String) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { isClickable = true; isFocusable = true; contentDescription = name }
    override fun onDraw(c: Canvas) { val r = dp(13f) * (if (isPressed) .9f else 1f); p.style = Paint.Style.FILL; p.color = color or OPAQUE; c.drawCircle(width / 2f, height / 2f, r, p); p.style = Paint.Style.STROKE; p.strokeWidth = dp(1f); p.color = Aero.t(0x590A3350); c.drawCircle(width / 2f, height / 2f, r, p) }
    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
}

/** Something that can be colored, with the colors it has now. [changed]: they are no longer those of the mood. */
@SuppressLint("ViewConstructor")
private class PartChip(c: Context, private val name: String, private var colors: IntArray, private var changed: Boolean) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF()
    init { isClickable = true; isFocusable = true; contentDescription = name }
    fun show(color: Int) { colors = intArrayOf(color); changed = true; invalidate() }
    override fun onDraw(c: Canvas) {
        val x = width / 2f; val y = dp(21f); val q = dp(16f) * (if (isPressed) .93f else 1f); r.set(x - q, y - q, x + q, y + q); p.style = Paint.Style.FILL; colors.forEachIndexed { i, v -> p.color = v or OPAQUE; if (colors.size == 1) c.drawCircle(x, y, q, p) else c.drawArc(r, -90f + 360f * i / colors.size, 360f / colors.size + .5f, true, p) }
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(1f); p.color = Aero.t(0x590A3350); c.drawCircle(x, y, q, p); if (isSelected) { p.strokeWidth = dp(2.4f); p.color = Aero.AQUA; c.drawCircle(x, y, q + dp(2.4f), p) }
        p.style = Paint.Style.FILL; if (changed) { p.color = Aero.AQUA; c.drawCircle(x + q * .78f, y - q * .78f, dp(4f), p) }
        p.color = Aero.INK; p.typeface = if (isSelected) Aero.semibold else Aero.regular; p.textAlign = Paint.Align.CENTER; p.textSize = dp(12f); val wide = p.measureText(name); if (wide > width - dp(1f)) p.textSize *= (width - dp(1f)) / wide; c.drawText(name, x, height - dp(4f), p)
    }
    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
}

/** A place to choose, as a small picture. */
@SuppressLint("ViewConstructor")
class PlaceChip(c: Context, val place: Place, first: Bitmap?, private val mood: Mood) : View(c) {
    var picture = first; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val r = RectF(); private val clip = Path()
    init { isClickable = true; isFocusable = true; contentDescription = place.label }
    override fun onDraw(c: Canvas) {
        val q = dp(12f); r.set(dp(3f), dp(3f), width - dp(3f), height - dp(21f)); if (isPressed) r.inset(dp(1f), dp(1f)); clip.rewind(); clip.addRoundRect(r, q, q, Path.Direction.CW); c.save(); c.clipPath(clip)
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, mood.skyTop or OPAQUE, mood.skyLow or OPAQUE, Shader.TileMode.CLAMP); c.drawRect(r, p); p.shader = null
        picture?.let { b -> val k = max(r.width() / b.width, r.height() / b.height); val w = b.width * k; val h = b.height * k; c.drawBitmap(b, null, RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2), p) }
        c.restore(); p.style = Paint.Style.STROKE; p.strokeWidth = dp(1f); p.color = Aero.t(0x590A3350); c.drawRoundRect(r, q, q, p)
        if (isSelected) { r.inset(-dp(1.6f), -dp(1.6f)); p.strokeWidth = dp(2.4f); p.color = Aero.AQUA; c.drawRoundRect(r, q + dp(1.6f), q + dp(1.6f), p) }
        p.style = Paint.Style.FILL; p.color = Aero.INK; p.typeface = if (isSelected) Aero.semibold else Aero.regular; p.textAlign = Paint.Align.CENTER; p.textSize = dp(12.5f); val wide = p.measureText(place.label); if (wide > width - dp(2f)) p.textSize *= (width - dp(2f)) / wide; c.drawText(place.label, width / 2f, height - dp(5f), p)
    }
    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
}

/** An hour and its weather, as sky, land and water. */
@SuppressLint("ViewConstructor")
class MoodChip(c: Context, private val mood: Mood, private val m: Palette) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val clip = Path()
    init { isClickable = true; isFocusable = true; contentDescription = mood.label; tooltipText = mood.label }
    override fun onDraw(c: Canvas) {
        val x = width / 2f; val rad = dp(17f) * (if (isPressed) .93f else 1f); val y = dp(21f); clip.rewind(); clip.addCircle(x, y, rad, Path.Direction.CW); c.save(); c.clipPath(clip)
        p.shader = LinearGradient(0f, y - rad, 0f, y + rad * .3f, m.skyTop or OPAQUE, m.skyLow or OPAQUE, Shader.TileMode.CLAMP); c.drawRect(x - rad, y - rad, x + rad, y + rad, p)
        p.shader = LinearGradient(0f, y + rad * .3f, 0f, y + rad, m.shoal or OPAQUE, m.water or OPAQUE, Shader.TileMode.CLAMP); c.drawRect(x - rad, y + rad * .3f, x + rad, y + rad, p); p.shader = null
        p.color = m.lit or OPAQUE; c.drawRect(x - rad * .15f, y - rad * .55f, x + rad * .32f, y + rad * .3f, p); p.color = m.shade or OPAQUE; c.drawRect(x + rad * .12f, y - rad * .55f, x + rad * .32f, y + rad * .3f, p); p.color = m.leaf or OPAQUE; c.drawCircle(x - rad * .55f, y + rad * .22f, rad * .30f, p); p.color = m.leafShade or OPAQUE; c.drawCircle(x - rad * .30f, y + rad * .34f, rad * .20f, p)
        c.restore(); p.style = Paint.Style.STROKE; p.strokeWidth = dp(1f); p.color = Aero.t(0x590A3350); c.drawCircle(x, y, rad, p); if (isSelected) { p.strokeWidth = dp(2.4f); p.color = Aero.AQUA; c.drawCircle(x, y, rad + dp(2.4f), p) }
        p.style = Paint.Style.FILL; p.color = Aero.INK; p.typeface = if (isSelected) Aero.semibold else Aero.regular; p.textAlign = Paint.Align.CENTER; p.textSize = dp(12f); val wide = p.measureText(mood.label); if (wide > width - dp(1f)) p.textSize *= (width - dp(1f)) / wide; c.drawText(mood.label, x, height - dp(4f), p)
    }
    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
}
private const val OPAQUE = 0xFF shl 24
