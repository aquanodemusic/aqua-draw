package com.wavecurve.draw

import android.graphics.*
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import com.wavecurve.draw.engine.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.*

/** The drawings that come with the app, guides that remember their points, and the pens made for those drawings. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-420dpi")
class ExamplesTest {
    private val out = File(System.getProperty("java.io.tmpdir"), "drawshots").apply { mkdirs() }
    private lateinit var a: MainActivity
    private fun settle(n: Int = 8) = repeat(n) { shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS); Thread.sleep(30) }
    private fun until(what: String, f: () -> Boolean) { val end = System.currentTimeMillis() + 60_000; while (!f()) { settle(1); assertTrue(what, System.currentTimeMillis() < end) }; settle() }
    private fun save(b: Bitmap, n: String) = File(out, n).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun shot(n: String) { settle(); val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); save(b, "ex_$n.png") }
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun named(d: String) = views(a.window.decorView).firstOrNull { it.isShown && (it.contentDescription?.toString() == d || (it as? android.widget.TextView)?.text?.toString() == d) }
    private fun tap(d: String) { (named(d) ?: error("no '$d'")).performClick(); settle() }

    @Test fun examplesComeIntoTheGalleryAndCanBeBroughtBack() {
        a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); settle(); assertEquals("Drawing 1", a.doc!!.name)
        until("unpacked") { a.settings.examples == Examples.EDITION }; assertTrue(Examples.missing(a.storage.root).isEmpty())
        a.openGallery(); until("open") { named("Open Flooded hall") != null }; shot("gallery")
        assertEquals("own drawings come first", listOf("Drawing 1", "Flooded hall", "Water City", "Florist by the sea"), a.storage.list().map { it.name })
        assertNull(named("Bring back the examples"))
        for ((n, layer) in listOf("Flooded hall" to "Hall: outlines", "Water City" to "Ocean glow", "Florist by the sea" to "Florist: colors")) {
            if (named("Open $n") == null) { a.openGallery(); until("gallery") { named("Open $n") != null } }
            tap("Open $n"); until(n) { a.doc!!.name == n && a.canvas.zoom < 1f }; val d = a.doc!!; assertTrue(d.layers.any { it.name == layer }); assertTrue(d.layers.size >= 10); assertEquals("one would paint on the colors first", "colors", d.activeLayer.name.substringAfter(": ")); settle(20); shot(n.replace(' ', '_'))
            // all of it is on the screen, and nothing lies over it
            val b = d.contentBounds()!!; val v = a.canvas.visible(); assertTrue("$b in $v", v.contains(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())); assertEquals(0, d.perspective.count); assertFalse(d.history.canUndo)
            // it can be painted on like any other
            val e = StrokeEngine(d); val pen = a.brushes.first { it.id == "oil" }; e.begin(d.activeLayer, pen, Color.RED); for (i in 0..20) e.point(400f + i * 10, 500f, 1f, 0f); d.history.push(e.end()!!); d.history.undo()
        }
        // the hall remembers the points it was drawn with
        a.openGallery(); until("gallery") { named("Open Flooded hall") != null }; tap("Open Flooded hall"); until("hall") { a.doc!!.name == "Flooded hall" }
        guide = 0; tap("Perspective, figures and filters"); tap("3"); assertEquals(3, a.doc!!.perspective.count); assertEquals(1560f, a.doc!!.perspective.x[0], .5f); assertEquals(1035f, a.doc!!.perspective.y[0], .5f); shot("points"); tap("Off"); a.closePanel()
        // deleted ones stay away until they are asked for
        a.openGallery(); until("gallery") { named("Delete Water City") != null }; tap("Delete Water City"); tap("Delete"); until("gone") { named("Open Water City") == null && named("Bring back the examples") != null }; shot("gone")
        tap("Bring back the examples"); until("back") { named("Open Water City") != null }; assertNull(named("Bring back the examples"))
        a.closeGallery(); a.fresh(); settle(); assertEquals("Drawing 2", a.doc!!.name)
    }

    @Test fun examplesLookAsPainted() {
        val c = RuntimeEnvironment.getApplication(); val root = File(c.filesDir, "ex" + System.nanoTime()); Examples.unpack(c, root, Examples.ALL); val st = Storage(root)
        for ((id, w, h) in listOf(Triple("hall", 1920, 1263), Triple("city", 1282, 1415), Triple("florist", 1152, 1728))) {
            val sum = mapOf("hall" to 3676434773L, "city" to 3971574734L, "florist" to 83438677L)
            val d = st.load("example_$id", 9999)!!; val b = Render.region(d, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, false); save(b, "ex_render_$id.png"); assertTrue(d.unseen)
            // nothing sticks out, and there are no holes
            val r = d.contentBounds()!!; assertTrue("$id $r", r.left >= 0 && r.top >= 0 && r.right <= w && r.bottom <= h && r.width() >= w - 2 && r.height() >= h - 2)
            // sorting their strokes into outlines, light, shading and color has not changed a single pixel of them
            val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h); val rgb = ByteArray(w * h * 3); for (i in px.indices) { rgb[i * 3] = Color.red(px[i]).toByte(); rgb[i * 3 + 1] = Color.green(px[i]).toByte(); rgb[i * 3 + 2] = Color.blue(px[i]).toByte() }
            assertEquals("$id is the same picture", sum[id], java.util.zip.CRC32().apply { update(rgb) }.value)
            val colors = d.layers.indices.filter { d.layers[it].name.endsWith(": colors") }; assertEquals(2, colors.size)
            for (i in colors) { val t = d.layers[i].name.substringBefore(":"); assertEquals(listOf("$t: shading", "$t: light", "$t: outlines"), d.layers.subList(i + 1, i + 4).map { it.name }); assertEquals(listOf(Blend.MULTIPLY to true, Blend.ADD to true, Blend.NORMAL to false), d.layers.subList(i + 1, i + 4).map { it.blend to it.clip }); assertEquals(i, d.baseOf(i + 2)) }
            println("EXAMPLE $id ${d.layers.size} layers, ${d.layers.sumOf { it.tiles.size }} tiles")
        }
    }

    @Test fun aNewEditionKeepsWhatWasPainted() {
        val c = RuntimeEnvironment.getApplication(); val root = File(c.filesDir, "ed" + System.nanoTime()); Examples.unpack(c, root, Examples.ALL); val known = Examples.ALL.associateWith { Examples.mark(Examples.dir(root, it)) }; val st = Storage(root)
        // one is only looked at, one is painted on, one was never opened
        fun gone(ms: Long) = Thread.sleep(ms)
        st.save(st.load("example_hall", 9999)!!, null); st.flush(); val d = st.load("example_city", 9999)!!; gone(3200)
        val e = StrokeEngine(d); e.begin(d.activeLayer, Brush.all(1f).first { it.id == "round" }.apply { size = 60f }, Color.RED); for (i in 0..20) e.point(500f + i * 10, 700f, 1f, 0f); d.history.push(e.end()!!); st.save(d, null); st.flush()
        val m = Examples.retire(root, known); assertEquals(Examples.ALL, m.again); assertEquals(setOf("example_city"), m.kept.keys); assertEquals(listOf("Water City (my version)"), st.list().map { it.name })
        val mine = st.load(m.kept["example_city"]!!, 9999)!!; assertEquals(d.layers.size, mine.layers.size); assertTrue(Render.region(d, RectF(400f, 600f, 800f, 800f), 400, 200, false).sameAs(Render.region(mine, RectF(400f, 600f, 800f, 800f), 400, 200, false)))
        // interrupted before anything was unpacked, it goes on where it was
        assertEquals(Examples.ALL, Examples.retire(root, known).again); Examples.unpack(c, root, m.again); assertEquals(4, st.list().size)
        // a deleted one does not come back by itself, and changed settings of a layer count as changed
        Examples.dir(root, "florist").deleteRecursively(); val h = st.load("example_hall", 9999)!!; h.layers[1].opacity = .5f; st.save(h, null); st.flush(); val n = Examples.retire(root, known); assertEquals(listOf("hall", "city"), n.again); assertEquals(setOf("example_hall"), n.kept.keys)
    }

    @Test fun anUpdateFindsTheLastDrawingAgain() {
        fun start() = Robolectric.buildActivity(MainActivity::class.java).setup().also { a = it.get(); settle() }
        var c = start(); until("unpacked") { a.settings.examples == Examples.EDITION }
        // as if it had been the first edition, with an example that was never saved again
        a.settings.examples = 1; a.settings.lastDrawing = "example_hall"; a.settings.save(); c.pause().stop().destroy()
        c = start(); until("the new one is opened") { a.doc?.name == "Flooded hall" }; until("all are here") { a.settings.examples == Examples.EDITION }; assertEquals(3, a.storage.list().count { Examples.of(it.id) }); assertFalse(a.storage.list().any { it.name.contains("my version") })
        a.toggle("layers") { layersPanel(a, it) }; settle(20); shot("layers"); a.closePanel()
        // now it has been saved, and it is not what the first edition looked like: it stays, and it is what opens
        c.pause(); a.storage.flush(); a.settings.examples = 1; a.settings.save(); c.stop().destroy()
        c = start(); until("mine is opened") { a.doc?.name == "Flooded hall (my version)" }; until("all are here") { a.settings.examples == Examples.EDITION }; assertEquals(3, a.storage.list().count { Examples.of(it.id) }); assertEquals(1, a.storage.list().count { it.name == "Flooded hall (my version)" })
    }

    /** With the drawings of the first edition at hand: OLD=/folder */
    @Test fun theFirstEditionIsKnown() {
        val old = System.getenv("OLD"); org.junit.Assume.assumeTrue(old != null); val root = File(RuntimeEnvironment.getApplication().filesDir, "old" + System.nanoTime())
        for (id in Examples.ALL) { Examples.unpack(root, id) { File(old!!, "$id.zip").inputStream() }; println("MARK $id ${Examples.mark(Examples.dir(root, id))}") }
        val st = Storage(root); for (id in Examples.ALL) st.save(st.load("example_$id", 9999)!!, null); st.flush(); println("MOVED ${Examples.retire(root).let { it.again to it.kept }}")
    }

    @Test fun guidesKeepTheirPoints() {
        val g = Perspective(); g.use(3, 0f, 0f, 1000f, 1000f); g.x[2] = 77f; g.y[2] = -900f; g.use(0, 0f, 0f, 1000f, 1000f); assertEquals(0, g.count); assertNull(g.direction(0f, 0f, 1f, 0f))
        g.use(3, 500f, 500f, 100f, 100f); assertEquals(3, g.count); assertEquals(77f, g.x[2]); assertEquals(-900f, g.y[2])
        g.use(2, 500f, 500f, 100f, 100f); assertEquals(2, g.count); assertEquals(460f, g.x[0]); g.layout(3, 0f, 0f, 1000f, 1000f); assertEquals("asked for new ones", 0f, g.x[2])
    }

    private fun doc() = Document(File(RuntimeEnvironment.getApplication().filesDir, "t" + System.nanoTime()), "t").apply { layers.add(newLayer()) }
    private fun paint(b: Brush, color: Int, w: Int, h: Int, d: Document = doc(), f: (Int) -> FloatArray): Bitmap { val e = StrokeEngine(d); e.begin(d.activeLayer, b, color); for (i in 0..60) { val p = f(i); e.point(p[0], p[1], p[2], 0f) }; e.end(); return Render.region(d, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, true) }

    @Test fun concreteComesInRectangularBlocks() {
        val b = Brush.all(1f).first { it.id == "concrete" }; b.size = 100f; b.amount = 0f; b.softness = 0f; b.curve.set(0f, 1f, .33f, 1f, .67f, 1f, 1f, 1f); b.form = 1
        val p = paint(b, 0xFFB0BCC0.toInt(), 700, 200) { floatArrayOf(20f + it * 11, 100f, 1f) }; save(p, "ex_blocks.png")
        // every column is either a joint or filled from the upper to the lower edge, and the upper edge is straight
        val tops = HashSet<Int>(); var joints = 0; var was = true
        for (x in 60 until 560) { val rows = (0 until 200).filter { Color.alpha(p.getPixel(x, it)) > 200 }; if (rows.isEmpty()) { if (was) joints++; was = false; continue }; was = true; if (rows.size < 80) continue; tops.add(rows.first()); assertEquals("no holes at $x", rows.size, rows.last() - rows.first() + 1) }
        assertTrue("$tops", tops.max() - tops.min() <= 3); assertTrue("$joints", joints in 2..6)
        // free form is round where the stroke ends, a block is not; both are kept with the pen
        val o = JSONObject(b.toJson().toString()); val c = Brush.all(1f).first { it.id == "concrete" }; assertEquals(0, c.form); c.fromJson(o); assertEquals(1, c.form); c.reset(1f); assertEquals(0, c.form); c.fromJson(JSONObject("{}")); assertEquals("older presets", 0, c.form)
    }

    @Test fun everyPenHasAPreviewOfItsOwn() {
        val pens = Brush.all(2.625f).filter { !it.erases }; val w = 190; val h = 90; val sheet = Bitmap.createBitmap(w * 8, h * 5, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); c.drawColor(0xFFE6F5FC.toInt()); val seen = HashSet<Int>()
        for ((i, b) in pens.withIndex()) { val p = com.wavecurve.draw.ui.StrokeSample.render(b, 0xFF0B3654.toInt(), w - 10, h - 10, 29f); val px = IntArray(p.width * p.height); p.getPixels(px, 0, p.width, 0, 0, p.width, p.height); assertTrue("${b.id} shows something", px.count { it ushr 24 > 10 } > 100); assertTrue("${b.id} looks like another", seen.add(px.contentHashCode())); c.drawBitmap(p, i % 8 * w + 5f, i / 8 * h + 5f, null) }
        save(sheet, "ex_previews.png")
    }

    @Test fun newPensDoWhatTheyAreFor() {
        val all = Brush.all(1f).associateBy { it.id }
        fun pen(id: String, size: Float, amount: Float = -1f) = all[id]!!.apply { reset(1f); this.size = size; if (amount >= 0) this.amount = amount; curve.set(0f, 1f, .33f, 1f, .67f, 1f, 1f, 1f) }
        fun cover(p: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int) = (y0 until y1).sumOf { y -> (x0 until x1).count { x -> Color.alpha(p.getPixel(x, y)) > 40 } }
        // drips run down and never up
        val drip = paint(pen("drip", 80f), Color.BLUE, 700, 300) { floatArrayOf(20f + it * 11, 100f, 1f) }; assertTrue(cover(drip, 0, 112, 700, 300) > 900); assertEquals(0, cover(drip, 0, 0, 700, 88))
        // windows leave wall between them, and stay out of the way above and below
        val win = paint(pen("windows", 40f, .5f), Color.CYAN, 700, 200) { floatArrayOf(20f + it * 11, 100f, 1f) }; val row = (40 until 640).map { Color.alpha(win.getPixel(it, 100)) > 128 }; assertTrue(row.zipWithNext().count { it.first != it.second } > 30); assertEquals(0, cover(win, 0, 0, 700, 78)); assertEquals(0, cover(win, 0, 122, 700, 200))
        // with three points they lean towards the third
        val d = doc(); d.perspective.count = 3; d.perspective.x[2] = 900f; d.perspective.y[2] = -2000f; val lean = paint(pen("windows", 60f, 0f), Color.CYAN, 400, 200, d) { floatArrayOf(20f + it * 5, 120f, 1f) }
        fun left(y: Int) = (0 until 400).first { Color.alpha(lean.getPixel(it, y)) > 128 }
        assertTrue("${left(104)} ${left(136)}", left(104) > left(136) + 8)
        // bubbles are clear in the middle, oil and hair cover well, sparkles come in three shapes
        assertTrue(cover(paint(pen("oil", 60f), Color.RED, 700, 200) { floatArrayOf(20f + it * 11, 100f, 1f) }, 100, 75, 600, 125) > 24000); assertTrue(cover(paint(pen("hair", 60f), Color.RED, 700, 200) { floatArrayOf(20f + it * 11, 100f, 1f) }, 100, 75, 600, 125) > 24500)
        for (k in 0..2) assertTrue(cover(paint(pen("spark", 160f, k / 2f), Color.CYAN, 700, 300) { floatArrayOf(20f + it * 11, 150f, 1f) }, 0, 0, 700, 300) > 300)
        val b = Sprite.bubble.level(256f)
        assertTrue((b.paint[128 * 256 + 128].toInt() and 255) < 40)
        for (k in 0..2) { val q = Sprite.sparks[k].level(256f)
            fun at(x: Int, y: Int) = q.paint[y * 256 + x].toInt() and 255
            assertTrue(at(128, 128) > 100); assertTrue("no points on shape $k", at(128, 14) < 60 && at(14, 128) < 60) }
    }
}
