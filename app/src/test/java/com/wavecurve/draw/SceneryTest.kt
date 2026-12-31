package com.wavecurve.draw

import android.graphics.*
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.wavecurve.draw.engine.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.*

/** Made-up places: that they come out the same every time and at every size, and how they get onto the canvas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-420dpi")
class SceneryTest {
    private val out = File(System.getProperty("java.io.tmpdir"), "drawshots").apply { mkdirs() }
    private lateinit var a: MainActivity
    @org.junit.Before fun paints() = openPictures(org.robolectric.RuntimeEnvironment.getApplication())
    private fun settle(n: Int = 8) = repeat(n) { shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS); Thread.sleep(30) }
    private fun until(what: String, f: () -> Boolean) { val end = System.currentTimeMillis() + 120_000; while (!f()) { settle(1); assertTrue(what, System.currentTimeMillis() < end) }; settle() }
    private fun save(b: Bitmap, n: String) = File(out, n).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun shot(n: String) { settle(); val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); save(b, "sc_$n.png") }
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun named(d: String) = views(a.window.decorView).firstOrNull { it.isShown && (it.contentDescription?.toString() == d || (it as? android.widget.TextView)?.text?.toString() == d) }
    private fun tap(d: String) { (named(d) ?: error("no '$d'")).performClick(); settle() }
    /** Average difference of two pictures after both have been made small. */
    private fun apart(p: IntArray, w: Int, h: Int, q: IntArray, v: Int, u: Int): Double {
        fun small(x: IntArray, a: Int, b: Int): Bitmap { var s = Bitmap.createBitmap(x, a, b, Bitmap.Config.ARGB_8888); while (s.width > 60) s = Bitmap.createScaledBitmap(s, max(30, s.width / 2), max(30, s.height / 2), true); return Bitmap.createScaledBitmap(s, 30, 30, true) }
        val a = small(p, w, h); val b = small(q, v, u); var d = 0.0; for (y in 0 until 30) for (x in 0 until 30) { val i = a.getPixel(x, y); val j = b.getPixel(x, y); d += abs(Color.red(i) - Color.red(j)) + abs(Color.green(i) - Color.green(j)) + abs(Color.blue(i) - Color.blue(j)) }; return d / 2700
    }

    @Test fun aPlaceIsTheSameAtEverySize() {
        for (p in Place.entries) {
            val s = Spec(p, Mood.AQUA, 11); val one = Scenery(s, 200, 260).picture()!!; assertArrayEquals("$p", one, Scenery(s, 200, 260).picture()!!)
            val d = apart(one, 200, 260, Scenery(s, 500, 650).picture()!!, 500, 650); val other = apart(one, 200, 260, Scenery(Spec(p, Mood.AQUA, 12), 200, 260).picture()!!, 200, 260); println("SCENE $p size %.1f, other seed %.1f".format(d, other)); assertTrue("$p $d", d < 9); assertTrue("$p has something new $d $other", other > d * 1.4)
        }
        // it stops when nobody waits for it, and nothing goes wrong with extreme wishes
        assertNull(Scenery(Spec(), 400, 400).picture { true }); var n = 0; assertNull(Scenery(Spec(Place.STREET), 300, 300).picture { n++ > 400 })
        for (p in Place.entries) for (v in listOf(0f, 1f)) { val s = Spec(p, Mood.entries[(p.ordinal * 3 + v.toInt()) % Mood.entries.size], 77); s.decay = v; s.growth = v; s.fog = v; s.clouds = v; s.start = v; s.lie = v; s.mist = v; s.beams = v; s.sun = v * 2 - 1; s.near = if (v == 0f) .5f else 3f; s.tilt = v * 50 - 25; s.rise = v * 70 - 30; s.turn = v * 170; assertNotNull(Scenery(s, 90, 160).picture()); assertNotNull(Scenery(s, 160, 40).picture()) }
    }

    /** Looking for a place makes hundreds of them. None may stay behind once its picture is there, on whatever thread it was painted. */
    @Test fun nothingStaysBehind() {
        val dice = java.util.Random(5); val seen = ArrayList<java.lang.ref.WeakReference<Scenery>>()
        fun look(i: Int) { val s = Spec(); s.surprise(dice); s.place = Place.entries[i % Place.entries.size]; val q = Scenery(s, 120, 150); var n = 0; q.picture { i % 5 == 4 && n++ > 200 }; seen.add(java.lang.ref.WeakReference(q)) }
        for (i in 0 until 48) look(i)
        var left = 99; for (i in 0 until 20) { System.gc(); Thread.sleep(50); left = seen.count { it.get() != null }; if (left == 0) break }; assertEquals("sceneries still held", 0, left)
    }

    /** Whatever goes wrong with one look, the window and the drawing are still there, and the next look is fine. */
    @Test fun aLookThatFailsIsNotTheEnd() {
        a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); settle(); a.openScenery(); until("a first look") { a.canvas.scene != null }
        val t = a.scenery!!; t.fault = { throw OutOfMemoryError("not enough") }; a.canvas.scene = null; repeat(3) { t.changed(); settle(4) }; assertNull(a.canvas.scene); t.fault = { error("something else") }; t.changed(); settle(6); assertNotNull(a.scenery)
        t.fault = {}; t.changed(); until("a look again") { a.canvas.scene != null }; a.onLook(Float.NaN, 0f, Float.POSITIVE_INFINITY, Float.NaN, false); a.onLook(3f, 2f, 0f, 0f, true); assertTrue(t.spec.turn.isFinite() && t.spec.near in .5f..3f)
        val before = a.doc!!.layers.size; a.endScenery(); settle(); assertNull(a.scenery); assertEquals(before, a.doc!!.layers.size); assertFalse(a.canvas.busy)
    }

    /** Each part can be given a color of its own, in every place, and nothing else changes with it. */
    @Test fun everyPartTakesItsColor() {
        fun mean(px: IntArray): IntArray { val o = LongArray(3); for (c in px) { o[0] += Color.red(c); o[1] += Color.green(c); o[2] += Color.blue(c) }; return IntArray(3) { (o[it] / px.size).toInt() } }
        for (q in Part.entries) { val s = Spec(Place.HALL); s.paint[q.ordinal] = 0xFFC04080.toInt(); val p = Palette.of(s); assertEquals(q.label, 0xC04080, p.of(q) and 0xFFFFFF); val was = Palette.of(Spec(Place.HALL)); for (o in Part.entries) if (o != q && q != Part.SUN && q != Part.SHADE) assertEquals("$q leaves $o", was.of(o), p.of(o)) }
        for ((place, part) in listOf(Place.SUNKEN to Part.WATER, Place.SUNKEN to Part.STONE, Place.HALL to Part.STEEL, Place.GARDEN to Part.LEAF, Place.LAGOON to Part.LEAF, Place.CITY to Part.SKY, Place.STREET to Part.SUN)) { val s = Spec(place, Mood.OWN, 1); val a = mean(Scenery(s, 120, 160).picture()!!); s.paint[part.ordinal] = 0xFFE04040.toInt(); val b = mean(Scenery(s, 120, 160).picture()!!); println("SCENE $place $part ${a.toList()} ${b.toList()}"); assertTrue("$place $part gets redder", (b[0] - b[1]) - (a[0] - a[1]) > 6) }
        val s = Spec(Place.SUNKEN); val a = mean(Scenery(s, 120, 160).picture()!!); s.warm = 1f; val b = mean(Scenery(s, 120, 160).picture()!!); assertTrue("warmer", (b[0] - b[2]) - (a[0] - a[2]) > 12); s.warm = 0f; s.light = -1f; assertTrue("darker", mean(Scenery(s, 120, 160).picture()!!)[1] < a[1] - 12); s.plain(); assertFalse(s.painted); assertArrayEquals(Scenery(Spec(Place.SUNKEN), 120, 160).picture()!!, Scenery(s, 120, 160).picture()!!)
    }

    @Test fun layersAddUpToThePicture() {
        val s = Spec(Place.CITY, Mood.AQUA, 7); val w = 240; val h = 320; val whole = Scenery(s, w, h).picture()!!; val d = Document(File(out, "x"), "x"); val names = ArrayList<String>()
        Scenery(s, w, h).paint { p -> val l = d.newLayer(p.name).apply { clip = p.clip }; val b = SceneryTool.bitmap(p.px, w, h); Render.stamp(d, l, Matrix(), RectF(0f, 0f, 240f, 320f)) { it.drawBitmap(b, 0f, 0f, null) }; d.layers.add(l); names.add(p.name) }
        println("SCENE $names"); assertTrue(names.containsAll(listOf("Sky", "Clouds", "Water", "Water: fog", "Near", "Near: sunlight", "Near: fog", "Mist", "Birds")))
        val got = IntArray(w * h).also { Render.region(d, RectF(0f, 0f, 240f, 320f), w, h, true).getPixels(it, 0, w, 0, 0, w, h) }; var worst = 0; var sum = 0L; for (i in got.indices) for (k in listOf(0, 8, 16)) { val q = abs((got[i] ushr k and 255) - (whole[i] ushr k and 255)); worst = max(worst, q); sum += q }
        // places made of painted pictures come in layers, too
        for ((p, want) in listOf(Place.SUNKEN to listOf("Sky", "Clouds", "Water", "Near", "Middle", "Far"), Place.HALL to listOf("Sky", "Water", "Hall", "Leaves in front"), Place.GARDEN to listOf("Sky", "Ocean", "Terrace", "Column", "Leaves in front"))) { val q = ArrayList<String>(); Scenery(Spec(p, Mood.OWN, if (p == Place.HALL) 3 else 1), 240, 160).paint { q.add(it.name) }; assertTrue("$p $q", q.containsAll(want)) }
        val q = ArrayList<String>(); val fog = Spec(Place.SUNKEN, Mood.OWN, 77); fog.fog = .9f; fog.mist = .9f; fog.beams = .9f; fog.glow = .9f; Scenery(fog, 120, 160).paint { q.add(it.name) }; assertTrue("$q", q.containsAll(listOf("Reflections", "Shadows on the water", "Near: fog", "Mist", "Sunbeams", "Glow")))
        println("SCENE layers: average ${sum / (3.0 * w * h)}, most $worst"); assertTrue("$worst", worst <= 12 && sum < 2L * 3 * w * h)
    }

    @Test fun aSceneryIsChosenAndPainted() {
        a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); settle(); val d = a.doc!!; val before = d.layers.size; val view = d.view.zoom
        tap("Layers"); shot("layers"); tap("Paint a scenery"); until("a first look") { a.canvas.scene != null && a.canvas.scene!!.width > 300 }; until("small pictures") { a.scenery!!.small.size == Place.entries.size }; shot("place")
        val f = a.canvas.frame!!; assertTrue("above the panel", a.canvas.sy(f.centerX(), f.bottom) < named("Paint it")!!.let { v -> IntArray(2).also(v::getLocationInWindow)[1] })
        // looking around with one finger
        val was = a.canvas.scene; val x = a.canvas.sx(f.centerX(), f.centerY()); val y = a.canvas.sy(f.centerX(), f.centerY()); fun ev(k: Int, px: Float) { val t = SystemClock.uptimeMillis(); val e = MotionEvent.obtain(t, t, k, px, y, 0); a.canvas.dispatchTouchEvent(e); e.recycle() }
        ev(0, x); for (i in 1..8) ev(2, x + i * 12f); ev(1, x + 96f); assertTrue("${a.scenery!!.spec.turn}", a.scenery!!.spec.turn < -4f); assertEquals("the frame stays", f, a.canvas.frame); until("a new look") { a.canvas.scene !== was && a.canvas.scene!!.width > 300 }
        tap("Lived-In Halls"); tap("View"); assertNotNull(named("Tile beyond the edges")); assertFalse(a.scenery!!.spec.tile); tap("Stand inside in 3D"); assertTrue(a.scenery!!.spec.deep); assertNull(named("Tile beyond the edges")); assertNotNull(named("Walk ahead")); until("a hall") { a.canvas.scene!!.width > 300 }; settle(60); shot("walk"); tap("Place"); tap("Overgrown street"); assertFalse(a.scenery!!.spec.deep); tap("Lush"); assertEquals(Place.STREET, a.scenery!!.spec.place); assertEquals(0f, a.scenery!!.spec.turn, 0f); tap("Another one"); a.scenery!!.spec.seed = 5; tap("Color"); tap("Foliage"); tap("Foliage E8A33D"); assertEquals(0xFFE8A33D.toInt(), a.scenery!!.spec.paint[Part.LEAF.ordinal]); shot("color"); (named("Hue") as com.wavecurve.draw.ui.AeroSlider).let { it.onChange!!(180f); it.onRelease!!(180f) }; assertEquals(180f, FloatArray(3).also { Color.colorToHSV(a.scenery!!.spec.paint[Part.LEAF.ordinal], it) }[0], 3f); tap("As painted"); assertEquals(0, a.scenery!!.spec.paint[Part.LEAF.ordinal]); tap("Foliage E8A33D"); tap("Everything"); (named("Warmth") as com.wavecurve.draw.ui.AeroSlider).let { it.onChange!!(.5f); it.onRelease!!(.5f) }; shot("everything"); tap("Air"); (named("Mist") as com.wavecurve.draw.ui.AeroSlider).let { it.onChange!!(.7f); it.onRelease!!(.7f) }; until("street") { a.canvas.scene!!.width > 300 && a.scenery!!.small.size == Place.entries.size }; settle(20); shot("air"); tap("View"); shot("view"); tap("Nature"); shot("nature")
        // and onto the canvas with it
        tap("Paint it"); assertNull(a.scenery); assertNull(a.canvas.frame); until("painted") { !a.canvas.busy }; assertEquals("the view is as before", view, d.view.zoom, .001f); val made = d.layers.drop(before); println("SCENE painted ${made.map { it.name + " " + it.tiles.size }}"); assertTrue(made.size > 12); assertTrue(made.first { it.name == "Near: fog" }.clip); shot("painted")
        val b = d.contentBounds()!!; assertTrue("$b", abs(b.width() - f.width()) < 260 && abs(b.height() - f.height()) < 260); tap("Layers"); shot("painted_layers"); a.closePanel()
        // three points wait where the walls lead to
        assertEquals(3, d.perspective.kept); assertEquals(0, d.perspective.count); guide = 0; tap("Perspective, figures and filters"); tap("3"); assertEquals(3, d.perspective.count); shot("points"); tap("Off"); a.closePanel()
        a.undo(); assertEquals("one step", before, d.layers.size); a.redo(); assertEquals(before + made.size, d.layers.size)
        // it remembers what was looked at last
        a.settings.save(); assertEquals(Place.STREET, Settings(a, a.brushes).scene.place); assertEquals(.7f, Settings(a, a.brushes).scene.mist, .001f); assertEquals(.5f, Settings(a, a.brushes).scene.warm, .001f); assertEquals(0xFFE8A33D.toInt(), Settings(a, a.brushes).scene.paint[Part.LEAF.ordinal])
        a.openScenery(); settle(); val seen = HashSet<String>(); repeat(12) { val old = a.scenery!!.spec.copy(); tap("Surprise me"); val now = a.scenery!!.spec; assertTrue(now.place != old.place && now.mood != old.mood && now.seed != old.seed); seen.add("${now.place} ${now.mood}") }; assertTrue("$seen", seen.size > 6); until("surprise") { a.canvas.scene != null }; settle(60); shot("surprise"); tap("Place"); tap("Lagoon"); tap("Air"); tap("Flecks"); assertEquals(Skies.FLECKS, a.scenery!!.spec.skies); settle(20); shot("flecks")
        @Suppress("DEPRECATION") a.onBackPressed(); settle(); assertNull(a.scenery); assertNull(a.canvas.frame); assertFalse(a.canvas.looking); assertNotNull(named("Layers"))
    }

    /** The halls are shown as they were painted, or one stands in one that has been built, and both about equally often. */
    @Test fun hallsCanBeWalkedAround() {
        val dice = java.util.Random(3); var deep = 0; val s = Spec(Place.HALL); repeat(400) { s.other(dice); if (s.deep) deep++ else { assertEquals(0f, s.turn, 0f); assertEquals(0f, s.ahead, 0f) } }; assertTrue("$deep of 400", deep in 160..240)
        for (seed in 1..3) { fun look(turn: Float, ahead: Float = 0f) = Spec(Place.HALL, Mood.OWN, seed).also { it.deep = true; it.turn = turn; it.ahead = ahead }
            val here = Scenery(look(0f), 240, 160).picture()!!; val again = Scenery(look(0f), 240, 160).picture()!!; val left = Scenery(look(-30f), 240, 160).picture()!!; val on = Scenery(look(0f, 12f), 240, 160).picture()!!; assertArrayEquals(here, again)
            assertTrue(apart(here, 240, 160, left, 240, 160) > 7); assertTrue(apart(here, 240, 160, on, 240, 160) > 5); assertTrue(here.all { it ushr 24 == 255 }); save(SceneryTool.bitmap(Scenery(look(0f), 480, 320).picture()!!, 480, 320), "sc_hall$seed.png")
            val v = Scenery(look(0f), 240, 160).vanishing(); assertTrue(v.all { it.isFinite() }); assertTrue("along the hall: ${v[2]}", v[2] in -60f..300f); assertTrue("upwards: ${v[5]}", v[5] < -200f || v[5] > 360f) }
        val names = ArrayList<String>(); Scenery(Spec(Place.HALL, Mood.OWN, 1).also { it.deep = true }, 240, 160).paint { names.add(it.name) }; assertEquals(listOf("Sky", "Water", "Hall", "Plants"), names)
        val q = java.util.Random(8); repeat(24) { n -> val z = Spec(Place.HALL, Mood.entries[n % Mood.entries.size], q.nextInt(9999)); z.deep = true; z.turn = q.nextFloat() * 360 - 180; z.rise = q.nextFloat() * 70 - 30; z.near = .5f + 2.5f * q.nextFloat(); z.tilt = q.nextFloat() * 50 - 25; z.ahead = q.nextFloat() * 62 - 20; z.lift = q.nextFloat() * 9; z.growth = q.nextFloat(); assertTrue("hall ${z.seed}", Scenery(z, 110, 230, n % 2 == 0).picture()!!.all { it ushr 24 == 255 }) }
        val z = Spec(Place.HALL, Mood.OWN, 9); z.deep = true; z.ahead = 14f; z.lift = 3f; z.tile = true; val r = specOf(z.toJson()); assertTrue(r.deep && r.tile); assertEquals(14f, r.ahead, .01f); assertEquals(3f, r.lift, .01f)
    }

    /** Pictures end at their edges unless they are to be tiled, and plants grow in from the edges of the drawing however one has stretched, moved or tilted it. */
    @Test fun picturesEndAtTheirEdges() {
        for ((w, h) in listOf(160 to 320, 320 to 140)) for (near in listOf(.5f, 1f, 1.7f)) for (turn in listOf(-40f, 0f, 40f)) {
            fun look(tile: Boolean) = Spec(Place.HALL, Mood.OWN, 2).also { it.near = near; it.turn = turn; it.rise = turn / 2; it.growth = .8f; it.tile = tile }
            var more: IntArray? = null; Scenery(look(false), w, h).paint { if (it.name == "More leaves") more = it.px }; val m = more!!; fun full(x: Int, y: Int): Boolean { return m[y * w + x] ushr 24 > 100 }; fun row(y: Int): Int { return (0 until w).count { full(it, y) } }
            assertTrue("they stand on the lower edge", row(h - 1) > w / 8); assertTrue("and come from the sides", (0 until h).any { full(0, it) } || (0 until h).any { full(w - 1, it) })
            // nothing green stands free in the middle: whatever is covered there goes on to an edge
            val seen = BooleanArray(w * h); val todo = ArrayDeque<Int>(); fun go(x: Int, y: Int) { if (x in 0 until w && y in 0 until h && !seen[y * w + x] && full(x, y)) { seen[y * w + x] = true; todo.add(y * w + x) } }; for (x in 0 until w) go(x, h - 1); for (y in 0 until h) { go(0, y); go(w - 1, y) }; while (todo.isNotEmpty()) { val n = todo.removeFirst(); for (dx in -1..1) for (dy in -1..1) go(n % w + dx, n / w + dy) }; val free = m.indices.count { m[it] ushr 24 > 100 && !seen[it] }; assertTrue("$free free at $w x $h, $near, $turn", free < w * h / 200)
            if (near < 1f) assertTrue(apart(Scenery(look(false), w, h).picture()!!, w, h, Scenery(look(true), w, h).picture()!!, w, h) > 3) }
    }

    /** On phones red and blue lie the other way round in memory than on the machine that runs this, so the beach must not take them from there. */
    @Test fun theBeachAsksForColorsNotForMemory() { val f = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }; for (n in listOf("Beach", "Collage", "Hall", "Look", "Coast")) assertFalse(n, File(f, "com/wavecurve/draw/engine/$n.kt").readText().contains("Px.read(")) }

    /** Pens for sky, trees and shore, the pen that enhances, two colors, and the width of a pen from the lightest touch to full pressure. */
    @Test fun pensForTheBeachAndColors() {
        val d = Document(File(out, "b"), "b").apply { layers.add(newLayer()); paper = 0xFF5E9AD8.toInt() }; val l = d.activeLayer; val all = Brush.all(1f); val e = StrokeEngine(d)
        listOf("cumulus" to 0xFFFFFFFF, "crown" to 0xFF6FB35A, "fruit" to 0xFFD8402E, "net" to 0xFFEFFFFA, "surf" to 0xFFFFFFFF).forEachIndexed { n, (id, c) -> val b = all.first { it.id == id }; val had = l.tiles.size; b.reset(1f); b.size = 150f; e.begin(l, b, c.toInt()); for (i in 0..50) e.point(100f + i * 16, 100f + n * 180 + 20 * sin(i / 8f), .9f, 0f); val done = e.end(); assertNotNull(id, done); done!!.undo(d); assertEquals("$id is taken back", had, l.tiles.size); done.redo(d); assertTrue(l.tiles.isNotEmpty()) }
        save(Render.region(d, RectF(0f, 0f, 1000f, 950f), 1000, 950, false), "sc_coast.png")
        // one stroke is one step, however often it goes over the same place
        val f = Document(File(out, "f"), "f").apply { layers.add(newLayer()) }; val g = StrokeEngine(f); fun at(x: Int, y: Int) = Render.region(f, RectF(0f, 0f, 256f, 256f), 256, 256, true).getPixel(x, y)
        val round = all.first { it.id == "round" }; round.size = 200f; g.begin(f.activeLayer, round, 0xFF406080.toInt()); g.point(80f, 128f, 1f, 0f); g.point(180f, 128f, 1f, 0f); g.end()
        val pen = all.first { it.id == "enhance" }; pen.reset(1f); pen.softness = 0f; pen.size = 60f; fun over(form: Int, step: Int, times: Int = 1): Int { pen.form = form; pen.amount = step / 3f; g.begin(f.activeLayer, pen, Color.RED); repeat(times) { g.point(90f, 128f, 1f, 0f); g.point(170f, 128f, 1f, 0f) }; val u = g.end()!!; val c = at(130, 128); u.undo(f); return c }
        val was = at(130, 128); assertEquals(Tone(brightness = .1f).argb(was), over(2, 3)); assertEquals(over(2, 3), over(2, 3, 3)); assertEquals(Tone(brightness = -.05f).argb(was), over(2, 1)); assertEquals(Tone(hue = 18f).argb(was), over(0, 2)); val q = over(1, 3); assertTrue(Color.blue(q) - Color.red(q) > Color.blue(was) - Color.red(was)); assertEquals(was, at(130, 128)); assertEquals("nothing where nothing was", 0, over(2, 3).let { at(250, 250) })
        // white and pale gray become white and black
        val tile = IntArray(TS * TS) { if (it % TS < 100) 0xFFFAFAFA.toInt() else 0xFFC8C8C8.toInt() }; val b = Px.bitmap(TS, TS).also { Px.write(it, tile) }; val s = Duo.span(mapOf(0L to b), null); val two = Tone(duo = Duo(0x000000, 0xFFFFFF, s.first, s.second)); assertEquals(0xFFFFFF, two.of(0xFAFAFA)); assertEquals(0x000000, two.of(0xC8C8C8)); assertEquals(0xE1E1E1.let { two.of(it) and 255 }.toFloat(), 128f, 40f); assertEquals(0x112233, Tone(duo = Duo(0x112233, 0xFFEEDD)).of(0)); assertTrue(two.plain.not() && Tone().plain)
        assertEquals(0x000000, Tone(contrast = 1f).of(0)); assertEquals(0xFFFFFF, Tone(contrast = 1f).of(0xFFFFFF)); assertTrue(Color.red(Tone(contrast = .5f).of(0x404040)) < 0x40 && Color.red(Tone(contrast = .5f).of(0xC0C0C0)) > 0xC0); assertEquals(0x808080, Tone(contrast = -1f).of(0x203040))
        // from so many pixels to so many
        val w = all.first { it.id == "ballpoint" }; w.span(3f, 24f); assertEquals(3f, w.lightest, .01f); assertEquals(24f, w.fullest, .01f); assertEquals(24f, w.size, .01f); w.span(30f, 6f); assertEquals(30f, w.lightest, .01f); assertEquals(6f, w.fullest, .01f); val k = StrokeEngine(f); k.begin(f.activeLayer, w, 0); assertEquals(30f, k.width(0f), .1f); assertEquals(6f, k.width(1f), .1f); k.cancel()
    }

    /** Sheets of iron: with every kind of wave, more or less rust, on a tap and at the end of a stroke. */
    @Test fun corrugatedIron() {
        val d = Document(File(out, "i"), "i").apply { layers.add(newLayer()); paper = 0xFF1A2420.toInt() }; val b = Brush.all(3f).first { it.id == "iron" }; val l = d.activeLayer
        fun run(size: Float, color: Long, rust: Float, waves: Float, form: Int, vararg p: Float): Edit? { b.size = size; b.amount = rust; b.grainSize = waves; b.form = form; val e = StrokeEngine(d); e.begin(l, b, color.toInt()); if (p.size == 2) e.point(p[0], p[1], .95f, 0f) else for (i in 0..60) { val t = i / 60f; e.point(p[0] + (p[2] - p[0]) * t, p[1] + (p[3] - p[1]) * t, .95f, 0f) }; return e.end() }
        assertNotNull(run(260f, 0xFF8A5C44, .75f, 1f, 1, 40f, 160f, 1060f, 120f)); assertNotNull(run(250f, 0xFF6E4C3C, .5f, 1f, 0, 60f, 420f, 1060f, 380f)); assertNotNull(run(230f, 0xFF9FC4C8, .35f, 1.3f, 0, 30f, 670f, 700f, 640f)); assertNotNull(run(230f, 0xFFB9BDB8, .1f, .7f, 1, 780f, 660f, 1080f, 640f)); assertNotNull(run(200f, 0xFF3FA7B8, .6f, 1f, 0, 200f, 900f)); assertNotNull("a short stroke", run(200f, 0xFFD9B24C, .4f, 1f, 1, 600f, 900f, 680f, 896f))
        val r = RectF(0f, 0f, 1100f, 1020f); save(Render.region(d, r, 1100, 1020, false), "sc_iron.png"); val clear = Document(File(out, "j"), "j").apply { layers.add(newLayer()) }; val e = StrokeEngine(clear); b.size = 300f; b.amount = .3f; b.form = 0; b.grainSize = 1f; e.begin(clear.activeLayer, b, 0xFF996655.toInt()); for (i in 0..40) e.point(200f + i * 15f, 300f, .95f, 0f); e.end()
        val p = Render.region(clear, RectF(0f, 0f, 1000f, 600f), 1000, 600, true); assertTrue(Color.alpha(p.getPixel(500, 300)) > 250); var turns = 0; var was = 0; for (y in 180 until 420) { val v = Color.red(p.getPixel(500, y)) - (Color.red(p.getPixel(500, min(599, y + 6)))); val s = if (v > 3) 1 else if (v < -3) -1 else was; if (s != was && was != 0) turns++; was = s }; assertTrue("it goes up and down: $turns", turns >= 10)
    }

    @Test fun pensForRuins() {
        val d = Document(File(out, "y"), "y").apply { layers.add(newLayer()); paper = 0xFF7FA9B8.toInt() }; val all = Brush.all(3f); val l = d.activeLayer
        fun run(id: String, size: Float, color: Long, amount: Float, form: Int = 0, vararg p: Float) { val b = all.first { it.id == id }; b.size = size; b.amount = amount; b.form = form; val e = StrokeEngine(d); e.begin(l, b, color.toInt()); for (k in 0 until p.size / 2 - 1) for (i in 0..40) { val t = i / 40f; e.point(p[k * 2] + (p[k * 2 + 2] - p[k * 2]) * t, p[k * 2 + 1] + (p[k * 2 + 3] - p[k * 2 + 1]) * t, .95f, 0f) }; val u = e.end(); assertNotNull(id, u); d.history.push(u!!) }
        run("round", 420f, 0xFF52788C, 0f, 0, 260f, 260f, 900f, 260f); run("crust", 420f, 0xFFDDEBEE, .45f, 0, 260f, 260f, 900f, 260f); run("crust", 300f, 0xFF35586B, .3f, 0, 300f, 300f, 860f, 200f)
        for (i in 0..4) run("windows", 60f, 0xFF9CC4CF, .3f, 1, 150f, 620f + i * 62f, 1000f, 560f + i * 74f)
        run("vine", 120f, 0xFF4FA05A, .6f, 0, 120f, 110f, 620f, 70f, 1010f, 130f); run("vine", 60f, 0xFF7CCB62, .2f, 0, 140f, 580f, 700f, 540f); run("scatter", 300f, 0xFFFFFFFF, .5f, 1, 700f, 1050f, 1000f, 1000f)
        save(Render.region(d, RectF(0f, 0f, 1130f, 1180f), 1130, 1180, false), "sc_pens.png")
        // two strokes over the same place show the same scraps
        val e = Document(File(out, "z"), "z").apply { layers.add(newLayer()) }; val b = all.first { it.id == "crust" }; b.size = 1500f; b.amount = .5f; b.opacity = 1f; fun stroke() { val s = StrokeEngine(e); s.begin(e.activeLayer, b, Color.BLACK); s.point(400f, 500f, 1f, 0f); s.point(600f, 500f, 1f, 0f); s.end() }
        stroke(); val r = RectF(0f, 0f, 1000f, 1000f); val one = Render.region(e, r, 500, 500, true); var ink = 0; for (y in 0 until 500) for (x in 0 until 500) if (Color.alpha(one.getPixel(x, y)) > 128) ink++; assertTrue("half of it is covered: $ink", ink in 87500..162500); stroke(); val two = Render.region(e, r, 500, 500, true); var off = 0; for (y in 0 until 500) for (x in 0 until 500) if (abs(Color.alpha(one.getPixel(x, y)) - Color.alpha(two.getPixel(x, y))) > 128) off++; assertTrue("$off", off < 6000)
    }
}
