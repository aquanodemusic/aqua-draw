package com.wavecurve.draw

import android.graphics.*
import com.wavecurve.draw.engine.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.*

/** Selections, layers that keep a shape, gradients in shapes, colors, clean shapes, bending and Photoshop files. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class NewToolsTest {
    private val out = File(System.getProperty("java.io.tmpdir"), "drawshots").apply { mkdirs() }
    private fun save(b: Bitmap, n: String) = File(out, n).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun doc() = Document(File(RuntimeEnvironment.getApplication().filesDir, "t" + System.nanoTime()), "t").apply { layers.add(newLayer()) }
    private val brushes = Brush.all(3f)
    private fun brush(id: String) = brushes.first { it.id == id }
    private fun line(d: Document, b: Brush, c: Int, x0: Float, y0: Float, x1: Float, y1: Float, l: Layer = d.activeLayer): Edit? {
        val e = StrokeEngine(d); e.begin(l, b, c); for (i in 0..30) { e.point(x0 + (x1 - x0) * i / 30, y0 + (y1 - y0) * i / 30, 1f, 0f); if (i % 5 == 0) e.flush() }; return e.end()?.also { d.history.push(it) }
    }
    private fun disc(d: Document, l: Layer, x: Float, y: Float, r: Float, c: Int) = Render.stamp(d, l, Matrix(), RectF(x - r, y - r, x + r, y + r)) { it.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }) }!!.also { d.history.push(it) }
    private fun at(d: Document, x: Int, y: Int) = Render.pick(d, x + .5f, y + .5f)
    private fun raw(d: Document, l: Layer, x: Int, y: Int): Int { val b = d.pixels(l, tileKey(x shr 8, y shr 8)) ?: return 0; val a = IntArray(TS * TS); Px.read(b, a); return Px.toArgb(a[(y and 255) * TS + (x and 255)]) }
    private fun alphas(d: Document, l: Layer) = l.tiles.keys.sorted().map { k -> val a = IntArray(TS * TS); Px.read(d.pixels(l, k)!!, a); a.map { it ushr 24 } }
    private fun near(a: Int, b: Int, by: Int = 6) = abs(Color.red(a) - Color.red(b)) <= by && abs(Color.green(a) - Color.green(b)) <= by && abs(Color.blue(a) - Color.blue(b)) <= by
    private fun circle(x: Float, y: Float, r: Float) = Path().apply { addCircle(x, y, r, Path.Direction.CW) }

    @org.junit.Before fun tips() { Stamps.open = { RuntimeEnvironment.getApplication().assets.open(it) } }

    @Test fun everyPenStaysInsideTheSelection() {
        for (b in brushes) {
            val d = doc(); disc(d, d.activeLayer, 300f, 300f, 260f, 0xFF3388CC.toInt()); val before = Render.region(d, RectF(0f, 0f, 700f, 700f), 700, 700, true)
            d.selection = Selection.of(circle(300f, 300f, 90f)); b.reset(3f); if (b.tip != Tip.WARP) b.size = max(b.size, 60f)
            if (b.tip == Tip.WARP) { val w = Warp(d); w.begin(d.activeLayer, b, Turn.NONE, 200f, 300f, 1f, 0); w.move(420f, 330f, 1f); w.end()?.let { d.history.push(it) } }
            else { val e = StrokeEngine(d); e.begin(d.activeLayer, b, Color.RED, level = if (b.tip == Tip.MIRROR) 290f else Float.NaN); for (i in 0..40) { e.point(120f + i * 9, 300f + 30 * sin(i / 5f), 1f, 0f); if (i % 4 == 0) e.flush() }; e.end()?.let { d.history.push(it) } }
            val now = Render.region(d, RectF(0f, 0f, 700f, 700f), 700, 700, true); var inside = 0
            for (y in 0 until 700 step 2) for (x in 0 until 700 step 2) { val far = hypot(x + .5f - 300, y + .5f - 300); val same = before.getPixel(x, y) == now.getPixel(x, y); if (far > 92) assertTrue("${b.id} at $x $y", same) else if (!same) inside++ }
            if (b.tip != Tip.BLUR && b.tip != Tip.SMUDGE && b.tip != Tip.WARP && b.tip != Tip.MIRROR && b.tip != Tip.FILTER && b.tip != Tip.CLONE && b.id != "k_blender") assertTrue("${b.id} paints inside", inside > 100)
        }
    }

    @Test fun everyPenKeepsTheShapeOfALockedLayer() {
        for (b in brushes.filter { !it.erases }) for (mode in if (b.tip.reworks) listOf(PenBlend.NORMAL) else listOf(PenBlend.NORMAL, PenBlend.MULTIPLY, PenBlend.BEHIND, PenBlend.INSIDE)) {
            val d = doc(); val l = d.activeLayer; disc(d, l, 300f, 300f, 150f, 0x903388CC.toInt()); l.alphaLock = true; val was = alphas(d, l); b.reset(3f); b.blend = mode; b.size = max(b.size, 60f)
            if (b.tip == Tip.WARP) { val w = Warp(d); w.begin(l, b, Turn.NONE, 200f, 300f, 1f, 0); w.move(480f, 330f, 1f); w.end() }
            else { val e = StrokeEngine(d); e.begin(l, b, Color.RED, level = if (b.tip == Tip.MIRROR) 290f else Float.NaN); for (i in 0..40) { e.point(80f + i * 11, 300f + 30 * sin(i / 5f), 1f, 0f); if (i % 4 == 0) e.flush() }; e.end() }
            assertEquals("${b.id} $mode", was, alphas(d, l))
        }
        // and it does shade: a soft red over blue inside the disc
        val d = doc(); val l = d.activeLayer; disc(d, l, 300f, 300f, 150f, 0xFF3388CC.toInt()); l.alphaLock = true; val b = brush("airbrush"); b.reset(3f); b.size = 200f; b.opacity = 1f; line(d, b, Color.RED, 160f, 300f, 440f, 300f)
        assertTrue(Color.red(at(d, 300, 300)) > 90); assertEquals(-1, at(d, 300, 130)); save(Render.region(d, RectF(100f, 100f, 500f, 500f), 400, 400, false), "locked.png")
    }

    /** Watercolor brush, Soft watercolor, Canvas oil, Liquid liner, Soft pencil, Sprinkles, Water stains, Glow and Splashes. */
    @Test fun ninePensForWetAndDryPaint() {
        assertEquals("as many as the readme says", 99, brushes.count { !it.erases })
        for (id in listOf("veil", "wash", "canvas", "liner", "lead", "sprinkle", "stain", "glow", "splash")) for (size in listOf(14f, 150f, 900f)) {
            val d = doc(); val b = brushes.first { it.id == id }; b.reset(1f); b.size = size; val e = StrokeEngine(d); val t = System.nanoTime(); e.begin(d.activeLayer, b, 0xFF1878A8.toInt()); for (i in 0..40) { e.point(200f + i * 15, 300f + 40 * sin(i / 6f), .9f, 0f); if (i % 5 == 0) e.flush() }; val done = e.end(); assertNotNull("$id $size", done); println("PEN $id $size ${(System.nanoTime() - t) / 1000000} ms")
            val p = Render.region(d, RectF(0f, 0f, 1000f, 600f), 500, 300, true); val px = IntArray(500 * 300).also { p.getPixels(it, 0, 500, 0, 0, 500, 300) }; assertTrue("$id $size shows", px.maxOf { it ushr 24 } > (if (id == "veil") 30 else 45)); done!!.undo(d); assertEquals("$id is taken back", 0, d.activeLayer.tiles.size); b.reset(1f)
        }
        // what the page with the pens shows of them
        val sheet = Bitmap.createBitmap(4 * 320, 2 * 170, Bitmap.Config.ARGB_8888); val c0 = Canvas(sheet); c0.drawColor(0xFFEAF7FF.toInt()); listOf("wash", "canvas", "liner", "lead", "sprinkle", "stain", "glow", "splash").forEachIndexed { i, id -> val b = brushes.first { it.id == id }; b.reset(2.8f); c0.drawBitmap(com.wavecurve.draw.ui.StrokeSample.render(b, 0xFF103A5C.toInt(), 300, 150, 31f), i % 4 * 320f + 10, i / 4 * 170f + 10, null); b.reset(1f) }; save(sheet, "new_pens.png")
        // the watercolor brush is crisp on one side and soft on the other, goes on a little when it is lifted, and a tap shows, too
        run { val d = doc(); val b = brushes.first { it.id == "veil" }; b.reset(1f); b.size = 100f; b.opacity = 1f; val e = StrokeEngine(d); e.begin(d.activeLayer, b, Color.BLACK); for (i in 0..30) e.point(200f, 100f + i * 10, .9f, 0f); e.end(); val p = Render.region(d, RectF(0f, 0f, 500f, 600f), 500, 600, true)
            fun a(x: Int, y: Int) = Color.alpha(p.getPixel(x, y))
            fun rim(x0: Int, x1: Int) = (min(x0, x1)..max(x0, x1)).count { x -> (200..300).map { a(x, it) }.average() in 12.0..90.0 }
            assertTrue("${rim(140, 200)} soft, ${rim(200, 260)} clear", rim(140, 200) > rim(200, 260) + 8); assertTrue((150..260).any { a(it, 440) > 20 }); assertTrue("a point", (150..260).count { a(it, 470) > 20 } < 45); assertEquals(0, (100..300).maxOf { a(it, 540) })
            val u = StrokeEngine(d); u.begin(d.activeLayer, b, Color.BLACK); u.point(400f, 200f, .9f, 0f); assertNotNull(u.end()); assertTrue(Color.alpha(Render.region(d, RectF(0f, 0f, 500f, 600f), 500, 600, true).getPixel(410, 200)) > 60); b.reset(1f) }
        // a glow is darkest at first and then gets brighter with everything that is painted over it, whatever the color
        for (c in listOf(0xFF000000, 0xFF0088B8, 0xFFD83A78)) { val d = doc(); val b = brushes.first { it.id == "glow" }; b.reset(1f); b.size = 90f; val e = StrokeEngine(d); val seen = ArrayList<Int>()
            for (n in 0..11) { e.begin(d.activeLayer, b, c.toInt()); for (i in 0..20) e.point(60f + i * 9, 128f, .9f, 0f); e.end(); val q = Render.region(d, RectF(0f, 0f, 300f, 256f), 300, 256, false).getPixel(150, 128); seen.add(Color.red(q) + Color.green(q) + Color.blue(q)) }
            println("GLOW $seen"); assertTrue("it begins darker than the paper: $seen", seen[0] < 660); assertTrue("softer than the pen itself: $seen", seen[0] > Color.red(c.toInt()) + Color.green(c.toInt()) + Color.blue(c.toInt()) + 40); for (n in 1 until seen.size) assertTrue("brighter every time: $seen", seen[n] >= seen[n - 1] - 2); assertTrue("until it is white: $seen", seen.last() > 750); b.reset(1f) }
        // over other paint it begins gently, too
        val d = doc(); disc(d, d.activeLayer, 150f, 128f, 100f, 0xFFB02020.toInt()); val b = brushes.first { it.id == "glow" }; b.reset(1f); b.size = 60f; b.opacity = .05f; val e = StrokeEngine(d); e.begin(d.activeLayer, b, 0xFF20C8E8.toInt()); e.point(140f, 128f, .5f, 0f); e.point(150f, 128f, .5f, 0f); e.end(); assertTrue(Color.red(at(d, 145, 128)) > 140); b.reset(1f)
    }

    @Test fun clippedLayersShowOnlyOnTheirBase() {
        val d = doc(); val low = d.activeLayer; disc(d, low, 150f, 150f, 100f, 0xFF3388CC.toInt()); val shade = d.newLayer(); d.layers.add(shade); shade.clip = true; disc(d, shade, 220f, 150f, 100f, Color.RED)
        val more = d.newLayer(); d.layers.add(more); more.clip = true; more.blend = Blend.MULTIPLY; disc(d, more, 150f, 220f, 100f, 0xFF808080.toInt()); val a = RectF(0f, 0f, 400f, 400f)
        save(Render.region(d, a, 400, 400, false), "clipped.png")
        assertEquals("off the base", -1, at(d, 290, 150)); assertEquals(0xFF3388CC.toInt(), at(d, 80, 130)); assertEquals(Color.RED, at(d, 210, 100)); assertTrue(near(at(d, 200, 180), 0xFF800000.toInt())); assertTrue(near(at(d, 100, 180), 0xFF1A4466.toInt()))
        // the edge is exactly as see-through as before
        fun cover() = Render.region(d, a, 400, 400, true).let { b -> IntArray(160000).also { b.getPixels(it, 0, 400, 0, 0, 400, 400) }.map { it ushr 24 } }
        val with = cover(); shade.visible = false; more.visible = false; val alone = cover(); shade.visible = true; more.visible = true; assertTrue((with zip alone).maxOf { abs(it.first - it.second) } <= 1)
        // hiding the base hides them, its opacity counts for all
        low.visible = false; assertEquals(-1, at(d, 210, 100)); low.visible = true; low.opacity = .5f; assertTrue(near(at(d, 210, 100), 0xFFFF8080.toInt())); low.opacity = 1f
        // zoomed out, in halves and in bands it is the same picture
        for (z in listOf(.2f, .5f, 2f, 3f)) { val n = (400 * z).toInt(); val r = Render.region(d, a, n, n, false); assertTrue("$z", near(r.getPixel((210 * z).toInt(), (100 * z).toInt()), Color.RED)); assertEquals("$z", -1, r.getPixel((290 * z).toInt(), (150 * z).toInt())) }
        // merging changes nothing one can see, and can be undone
        val seen = Render.region(d, a, 400, 400, false)
        fun far(b: Bitmap): Int { var m = 0; for (y in 0 until 400 step 2) for (x in 0 until 400 step 2) { val p = seen.getPixel(x, y); val q = b.getPixel(x, y); m = max(m, max(abs(Color.red(p) - Color.red(q)), max(abs(Color.green(p) - Color.green(q)), abs(Color.blue(p) - Color.blue(q))))) }; return m }
        d.active = 1; d.history.push(Render.merge(d, 1, a)!!); assertEquals(2, d.layers.size); assertTrue("one onto the base ${far(Render.region(d, a, 400, 400, false))}", far(Render.region(d, a, 400, 400, false)) <= 2)
        d.history.push(Render.merge(d, 1, a)!!); assertEquals(1, d.layers.size); assertTrue(far(Render.region(d, a, 400, 400, false)) <= 2); d.history.undo(); d.history.undo(); assertEquals(3, d.layers.size); assertEquals(0, far(Render.region(d, a, 400, 400, false)))
        val top = d.newLayer(); d.layers.add(top); disc(d, top, 60f, 60f, 40f, Color.GREEN); d.history.push(Render.merge(d, 3, a)!!); assertEquals("onto the whole pile", 1, d.layers.size); assertEquals(Color.GREEN, at(d, 40, 40)); assertEquals(Color.RED, at(d, 210, 100)); d.history.undo(); assertEquals(4, d.layers.size)
        // kept on storage
        val st = Storage(d.dir.parentFile!!); shade.alphaLock = true; st.save(d, null); st.flush(); val back = st.load(d.dir.name, 99)!!; assertEquals(d.layers.map { it.clip to it.alphaLock }, back.layers.map { it.clip to it.alphaLock })
        st.duplicate(d.dir.name) {}; st.duplicate(d.dir.name) {}; st.flush(); val names = st.list().map { it.name }.filter { it.startsWith("t copy") }.sorted(); assertEquals(listOf("t copy", "t copy 2"), names)
        val twin = st.load(st.list().first { it.name == "t copy" }.id, 99)!!; assertTrue(Render.region(d, a, 400, 400, false).sameAs(Render.region(twin, a, 400, 400, false)))
    }

    @Test fun selectionsJoinInvertAndLift() {
        val one = Selection.of(circle(300f, 300f, 200f))!!; val two = Selection.of(Path().apply { addRect(300f, 100f, 900f, 500f, Path.Direction.CW) })!!
        assertEquals(255, one[300, 300]); assertEquals(0, one[550, 300]); val sum = one.with(two, Selection.Way.ADD); assertEquals(255, sum[550, 300]); assertEquals(255, sum[150, 300])
        val less = one.with(two, Selection.Way.TAKE); assertEquals(0, less[350, 300]); assertEquals(255, less[250, 300]); val inv = one.inverted(); assertEquals(0, inv[300, 300]); assertEquals(255, inv[-5000, 9000])
        assertEquals(255, inv.with(one, Selection.Way.ADD)[300, 300]); assertEquals(0, inv.with(two, Selection.Way.TAKE)[800, 300]); assertEquals(255, inv.with(two, Selection.Way.TAKE)[800, 700]); assertTrue(two.with(two, Selection.Way.TAKE).empty)
        // the outline runs along the edge
        val m = PathMeasure(one.outline, false); val p = FloatArray(2); assertTrue("${m.length}", m.length in 1250f..1700f); for (i in 0..50) { m.getPosTan(m.length * i / 50, p, null); assertEquals(200f, hypot(p[0] - 300, p[1] - 300), 1.6f) }; assertTrue(one.extent.width() in 398f..402f)
        val ring = one.with(Selection.of(circle(300f, 300f, 80f))!!, Selection.Way.TAKE); val n = PathMeasure(ring.outline, false); var loops = 1; while (n.nextContour()) loops++; assertEquals("outside and hole", 2, loops)
        // half of a disc in hand
        val d = doc(); disc(d, d.activeLayer, 300f, 300f, 100f, Color.BLUE); val a = RectF(0f, 0f, 700f, 700f); val before = Render.region(d, a, 700, 700, true)
        val f = Render.lift(d, d.activeLayer, null, two)!!; assertEquals(-1, at(d, 350, 300)); assertEquals(Color.BLUE, at(d, 250, 300)); f.cx += 200; f.prepare(); val e = Render.stamp(d, d.activeLayer, f.matrix, f.bounds) { f.draw(it) }!!; assertEquals(Color.BLUE, at(d, 550, 300)); assertEquals(-1, at(d, 450, 300))
        e.undo(d); f.lift!!.cut.undo(d); assertTrue(before.sameAs(Render.region(d, a, 700, 700, true)))
        val c = Render.erase(d, d.activeLayer, inv)!!; c.undo(d); assertTrue(before.sameAs(Render.region(d, a, 700, 700, true)))
        // a shape found by tapping it
        val g = doc(); line(g, brush("round").also { it.reset(3f); it.size = 12f }, Color.BLACK, 100f, 100f, 400f, 100f); line(g, brush("round"), Color.BLACK, 400f, 100f, 400f, 400f); line(g, brush("round"), Color.BLACK, 400f, 400f, 100f, 400f); line(g, brush("round"), Color.BLACK, 100f, 400f, 100f, 112f)
        val (s, open) = FloodFill.area(g, g.activeLayer, 250f, 250f, Rect(0, 0, 600, 600), 30f, .12f, 2f, true, true); assertFalse(open); assertEquals(255, s!![250, 250]); assertEquals(255, s[110, 250]); assertEquals(0, s[50, 250]); assertEquals(0, s[450, 250])
    }

    @Test fun gradientFillsAShapeAndCanBeMoved() {
        for (own in listOf(true, false)) {
            val d = doc(); val ink = d.activeLayer; val pen = brush("round"); pen.reset(3f); pen.size = 12f
            for ((p, q) in listOf(100f to 100f to (400f to 100f), 400f to 100f to (400f to 400f), 400f to 400f to (100f to 400f), 100f to 400f to (100f to 100f))) line(d, pen, Color.BLACK, p.first, p.second, q.first, q.second)
            val l = if (own) ink else d.newLayer().also { d.layers.add(0, it) }; val g = Backdrop().apply { use(intArrayOf(Color.RED, Color.BLUE)) }
            val r = FloodFill.run(d, l, 250f, 250f, Rect(0, 0, 600, 600), 20f, .12f, 2f, true, Color.GREEN, 1f, true) { box -> assertTrue("$box", box.top in 95f..110f && box.bottom in 392f..407f); g.x0 = 250f; g.y0 = 100f; g.x1 = 250f; g.y1 = 400f; g }
            val e = (r.edit as FloodFill.PendingFill).apply(); d.history.push(e); assertFalse(r.leaked)
            assertTrue(near(at(d, 250, 112), Color.RED, 30)); assertTrue(near(at(d, 250, 388), Color.BLUE, 30)); assertEquals(-1, at(d, 250, 420)); assertTrue("line stays", near(at(d, 250, 100), Color.BLACK, 4)); save(Render.region(d, RectF(60f, 60f, 440f, 440f), 760, 760, false), "gradient_fill_$own.png")
            // pulled to the side: worked out anew from the untouched picture
            val live = Live(d, l, r.shade!!.old, { it.run() }, { Rect(0, 0, 600, 600) }, {}) { { k -> r.shade!!.tile(k, g, 1f) } }
            g.x0 = 100f; g.y0 = 250f; g.x1 = 400f; g.y1 = 250f; live.refresh(); live.finish(); assertTrue(near(at(d, 112, 250), Color.RED, 30)); assertTrue(near(at(d, 388, 250), Color.BLUE, 30)); assertTrue(near(at(d, 250, 120), at(d, 250, 380), 3))
            d.history.undo(); assertEquals(-1, at(d, 250, 250)); assertTrue(near(at(d, 250, 100), Color.BLACK, 4)); d.history.redo(); assertTrue(near(at(d, 112, 250), Color.RED, 30)); assertFalse(live.alive)
            // no pale rim between the line and a dark color
            for (x in 94..110) assertTrue("$own $x ${Integer.toHexString(at(d, x, 250))}", Color.green(at(d, x, 250)) < 40 || x < 95)
        }
    }

    @Test fun hueSaturationBrightness() {
        assertEquals(0x00FF00, Tone(hue = 120f).of(0xFF0000)); assertEquals(0x0000FF, Tone(hue = -120f).of(0xFF0000)); assertEquals(0xFF0000, Tone(hue = 360f).of(0xFF0000)); assertEquals(0x808080, Tone(saturation = -1f).of(0xFF0000)); assertEquals(0xFFFFFF, Tone(brightness = 1f).of(0x123456)); assertEquals(0, Tone(brightness = -1f).of(0x123456)); assertEquals(0x777777, Tone(hue = 77f, saturation = 1f).of(0x777777))
        for (c in listOf(0x3388CC, 0x0A0B0C, 0xFEFDFC, 0x7F0101)) { val q = Tone(hue = .0001f).of(c); for (s in listOf(0, 8, 16)) assertTrue(abs(((c shr s) and 255) - ((q shr s) and 255)) <= 1) }
        val d = doc(); disc(d, d.activeLayer, 100f, 100f, 60f, 0x80FF0000.toInt()); val k = tileKey(0, 0); val s = Selection.of(Path().apply { addRect(0f, 0f, 100f, 256f, Path.Direction.CW) })!!
        d.activeLayer.setBitmap(k, Tone(hue = 120f).tile(d.pixels(d.activeLayer, k)!!, s.cover(k))); assertEquals(0x80, raw(d, d.activeLayer, 80, 100) ushr 24); assertTrue(Color.green(raw(d, d.activeLayer, 80, 100)) > 250); assertTrue(Color.red(raw(d, d.activeLayer, 120, 100)) > 250)
    }

    private fun drawn(n: Int = 90, wobble: Float = 3f, f: (Float) -> Pair<Float, Float>): FloatArray { val r = java.util.Random(5); var wx = 0f; var wy = 0f; return FloatArray(n * 2).also { a -> for (i in 0 until n) { wx = wx * .8f + r.nextGaussian().toFloat() * wobble * .5f; wy = wy * .8f + r.nextGaussian().toFloat() * wobble * .5f; val (x, y) = f(i / (n - 1f)); a[i * 2] = x + wx; a[i * 2 + 1] = y + wy } } }
    private fun poly(vararg p: Pair<Float, Float>): (Float) -> Pair<Float, Float> = { t -> val s = t * (p.size - 1); val i = min(s.toInt(), p.size - 2); val f = s - i; (p[i].first + (p[i + 1].first - p[i].first) * f) to (p[i].second + (p[i + 1].second - p[i].second) * f) }

    @Test fun shakyShapesBecomeCleanOnes() {
        val line = Shape.of(drawn { 100 + 400 * it to 300 + 90 * it })!!; assertEquals(Shape.Kind.LINE, line.kind)
        val level = Shape.of(drawn(wobble = 2f) { 100 + 400 * it to 300 + 8 * it })!!; assertEquals("nearly level becomes level", level.points[1], level.points[3], .01f)
        val c = Shape.of(drawn { 300 + 150 * cos(it * 6.1f) to 300 + 140 * sin(it * 6.1f) })!!; assertEquals(Shape.Kind.CIRCLE, c.kind); for (i in 0 until c.points.size step 2) assertEquals(145f, hypot(c.points[i] - 300, c.points[i + 1] - 300), 8f)
        assertEquals(Shape.Kind.OVAL, Shape.of(drawn { 300 + 200 * cos(it * 6.2f) to 300 + 90 * sin(it * 6.2f) })!!.kind)
        val r = Shape.of(drawn(f = poly(100f, 100f, 505f, 110f, 500f, 300f, 95f, 292f, 102f, 108f)))!!; assertEquals(Shape.Kind.RECTANGLE, r.kind); assertEquals(8, r.points.size); assertTrue("upright", abs(r.points[1] - r.points[3]) < .1f || abs(r.points[0] - r.points[2]) < .1f)
        assertEquals(Shape.Kind.SQUARE, Shape.of(drawn(f = poly(100f, 100f, 300f, 105f, 296f, 300f, 103f, 298f, 100f, 104f)))!!.kind)
        assertEquals(Shape.Kind.TRIANGLE, Shape.of(drawn(f = poly(300f, 100f, 500f, 400f, 100f, 410f, 296f, 106f)))!!.kind)
        assertEquals(Shape.Kind.ARC, Shape.of(drawn(wobble = 1.5f) { 300 + 200 * cos(3.4f + it * 2.2f) to 400 + 200 * sin(3.4f + it * 2.2f) })!!.kind)
        assertNull("handwriting stays", Shape.of(drawn { 100 + 400 * it to 300 + 80 * sin(it * 20) })); val end = line.pulled(500f, 390f, 520f, 420f).points; assertEquals(line.points[2] + 20, end[2], .1f); assertEquals(line.points[0], end[0], 0f)
    }
    private fun poly(vararg v: Float) = poly(*Array(v.size / 2) { v[it * 2] to v[it * 2 + 1] })

    @Test fun piecesBendInSpace() {
        val d = doc(); val l = d.activeLayer; Render.stamp(d, l, Matrix(), RectF(100f, 100f, 400f, 300f)) { c -> val p = Paint(); for (j in 0..3) for (i in 0..5) { p.color = if ((i + j) % 2 == 0) 0xFF0B4FC0.toInt() else 0xFFFFB300.toInt(); c.drawRect(100f + i * 50, 100f + j * 50, 150f + i * 50, 150f + j * 50, p) } }
        val f = Render.lift(d, l, null)!!; fun corners() = floatArrayOf(0f, 0f, f.w, 0f, f.w, f.h, 0f, f.h).also { f.matrix.mapPoints(it) }
        val was = corners(); assertTrue(f.pullCorner(1, 30f, -40f)); val now = corners(); assertEquals(was[2] + 30, now[2], .2f); assertEquals(was[3] - 40, now[3], .2f); for (i in listOf(0, 1, 4, 5, 6, 7)) assertEquals(was[i], now[i], .2f)
        assertFalse("never folds over", f.pullCorner(0, 900f, 900f)); f.tilt(50f, 0f); val turned = corners(); assertTrue("the far side looks shorter", hypot(turned[2] - turned[4], turned[3] - turned[5]) < hypot(now[2] - now[4], now[3] - now[5]) * .95f)
        assertTrue(f.pullCorner(2, 25f, 10f)); val c = corners(); assertEquals("also while turned", turned[4] + 25, c[4], .5f); assertEquals(turned[0], c[0], .5f); f.angle = 20f; f.flip = true; val e = corners(); f.pullCorner(3, -20f, 5f); assertEquals(e[6] - 20, corners()[6], .5f)
        f.prepare(); assertNotNull(Render.stamp(d, l, f.matrix, f.bounds) { f.draw(it) }); save(Render.region(d, RectF(0f, 0f, 520f, 420f), 520, 420, false), "bent.png"); f.unbend(); assertFalse(f.bent)
    }

    @Test fun photoshopFile() {
        val d = doc(); d.paper = 0xFFFFF4DC.toInt(); d.activeLayer.name = "Körper ✿"; disc(d, d.activeLayer, 150f, 150f, 100f, 0xFF3388CC.toInt()); val s = d.newLayer("Shade"); d.layers.add(s); s.clip = true; s.blend = Blend.MULTIPLY; s.opacity = .6f; disc(d, s, 220f, 150f, 100f, Color.RED)
        val h = d.newLayer("Hidden"); h.visible = false; d.layers.add(h); disc(d, h, 320f, 260f, 30f, 0x80FF00FF.toInt()); h.alphaLock = true; val g = d.newLayer("Glow"); g.fill = Backdrop().apply { use(intArrayOf(0x60FFFF00, 0x00FFFF00)); y1 = 300f }; g.blend = Blend.SCREEN; d.layers.add(g); d.layers.add(d.newLayer("Empty"))
        val a = RectF(10f, 20f, 410f, 320f); File(out, "test.psd").outputStream().use { Psd.write(d, a, 400, 300, out, it) }; File(out, "test2.psd").outputStream().use { Psd.write(d, a, 800, 600, out, it) }; save(Render.region(d, a, 400, 300, false), "test_psd.png")
        // packing is what everyone else can unpack
        val r = java.util.Random(3); for (n in listOf(1, 2, 3, 127, 128, 129, 130, 500, 4000)) for (kind in 0..3) {
            val b = ByteArray(n) { if (kind == 0) 7 else if (kind == 1) r.nextInt().toByte() else if (kind == 2) (it / 5).toByte() else if (r.nextInt(4) == 0) r.nextInt().toByte() else 0 }; val o = ByteArray(n + n / 100 + 16); val m = Psd.squeeze(b, o); val u = ArrayList<Byte>(); var i = 0
            while (i < m) { val c = o[i++].toInt(); if (c >= 0) repeat(c + 1) { u.add(o[i++]) } else { repeat(1 - c) { u.add(o[i]) }; i++ } }; assertArrayEquals("$n $kind", b, u.toByteArray())
        }
    }
}
