package com.wavecurve.draw

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class EngineTest {
    private val out = File(System.getProperty("java.io.tmpdir"), "drawshots").apply { mkdirs() }
    private fun save(b: Bitmap, n: String) = File(out, n).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun doc() = Document(File(RuntimeEnvironment.getApplication().filesDir, "t" + System.nanoTime()), "t").apply { layers.add(newLayer()) }
    private val brushes = Brush.all(3f)
    private fun brush(id: String) = brushes.first { it.id == id }

    private fun stroke(d: Document, b: Brush, color: Int, n: Int = 80, layer: Layer = d.activeLayer, tilt: Float = 0f, f: (Float) -> FloatArray): Edit? {
        val e = StrokeEngine(d); e.begin(layer, b, color)
        for (i in 0..n) { val p = f(i / n.toFloat()); e.point(p[0], p[1], p.getOrElse(2) { .6f }, tilt); if (i % 5 == 0) e.flush() }
        return e.end()?.also { d.history.push(it) }
    }
    private fun line(d: Document, b: Brush, c: Int, x0: Float, y0: Float, x1: Float, y1: Float, p: Float = .6f) = stroke(d, b, c, 30) { t -> floatArrayOf(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, p) }
    private fun at(d: Document, x: Int, y: Int) = Render.pick(d, x + .5f, y + .5f)

    @Test fun penSheet() {
        val d = doc(); var y = 60f
        for (b in brushes.filter { !it.erases && !it.tip.reworks && it.tip.ordinal <= Tip.BRISTLE.ordinal || it.tip == Tip.SPRAY }) {
            stroke(d, b, 0xFF0B4FC0.toInt()) { t -> floatArrayOf(60 + 620 * t, y + 24 * sin(t * 12), .03f + .97f * sin(t * PI.toFloat())) }
            if (b.id == "pencil") for (k in 0..9) line(d, b, 0xFF333333.toInt(), 720f + k * 9, y - 30, 700f + k * 9, y + 30, .1f + k * .1f)
            if (b.id == "marker") { line(d, b, 0xFFF57C00.toInt(), 720f, y - 20, 860f, y + 20); line(d, b, 0xFFF57C00.toInt(), 720f, y + 20, 860f, y - 20) }
            y += 100
        }
        // smudge across a color border
        d.activeLayer.let { l -> Render.stamp(d, l, android.graphics.Matrix(), RectF(60f, y, 860f, y + 90)) { c -> val q = android.graphics.Paint(); for (k in 0..7) { q.color = if (k % 2 == 0) 0xFF8E24AA.toInt() else 0xFFFFB300.toInt(); c.drawRect(60f + k * 100, y, 160f + k * 100, y + 90, q) } } }
        for (k in 0..3) stroke(d, brush("smudge").also { it.size = 40f }, 0) { t -> floatArrayOf(120f + k * 200 + 150 * t, y + 45, 1f) }; brush("smudge").reset(3f)
        y += 110
        // blur half of a hard bar
        for (k in 0..8) line(d, brush("fineliner"), Color.BLACK, 80f + k * 30, y, 80f + k * 30, y + 90)
        repeat(3) { stroke(d, brush("blur"), 0) { t -> floatArrayOf(190 + 170 * t, y + 45, 1f) } }
        // erase
        line(d, brush("ink"), 0xFF2E7D32.toInt(), 420f, y + 45, 860f, y + 45, 1f)
        line(d, brush("eraser"), 0, 640f, y, 640f, y + 90, 1f)
        save(Render.region(d, RectF(0f, 0f, 900f, y + 120), 900, (y + 120).toInt(), false), "pens.png")
        assertEquals(-1, at(d, 640, (y + 45).toInt()))
    }

    @Test fun newPenSheet() {
        val d = doc(); var y = 110f
        for ((id, c) in listOf("water" to 0xFF1E88E5, "spatter" to 0xFF0B4FC0, "cloud" to 0xFF5B7FA6, "crinkle" to 0xFF8B5A2B, "scatter" to 0xFFD81B60, "grass" to 0xFF558B2F, "leaves" to 0xFF2E7D32)) {
            val b = brush(id); if (id == "water") b.size = 100f
            if (id == "scatter") { for (k in 0..2) { b.amount = k / 2f; stroke(d, b, c.toInt(), 40) { t -> floatArrayOf(90 + k * 330 + 230 * t, y + 20 * sin(t * 5), .8f) } } }
            else stroke(d, b, c.toInt(), 120) { t -> floatArrayOf(80 + 900 * t, y + (if (id == "grass") 30f else 0f) + 38 * sin(t * 7), .35f + .65f * sin(t * PI.toFloat())) }
            b.reset(3f); y += 190
        }
        save(Render.region(d, RectF(0f, 0f, 1060f, y - 60), 1060, (y - 60).toInt(), false), "newpens.png")
    }

    @Test fun mandala() {
        StrokeEngine.salt = 0   // other tests leave dice of their own, and now and then these throw leaves that differ a little more
        val d = doc(); d.symmetry.apply { mode = Symmetry.Mode.KALEIDOSCOPE; sectors = 8; mirrored = true; x = 500f; y = 500f }
        val t = d.symmetry.turns(); assertEquals(16, t.size)
        fun s(id: String, c: Long, size: Float, f: (Float) -> FloatArray) { val b = brush(id); b.size = size; val e = StrokeEngine(d); e.begin(d.activeLayer, b, c.toInt(), false, t); for (i in 0..60) { val p = f(i / 60f); e.point(p[0], p[1], p[2], 0f) }; d.history.push(e.end()!!); b.reset(3f) }
        s("water", 0xFF8E24AA, 70f) { q -> floatArrayOf(500 + 90 * sin(q * 3.1f), 480 - 330 * q, .5f + .5f * sin(q * 3.1f)) }
        s("ink", 0xFF0B3654, 16f) { q -> floatArrayOf(500 + 110 * sin(q * 3.14f), 470 - 380 * q, sin(q * 3.14f)) }
        s("ballpoint", 0xFF0B4FC0, 9f) { q -> floatArrayOf(520 + 60 * sin(q * 6.3f), 250 - 120 * q + 30 * cos(q * 6.3f), .8f) }
        s("leaves", 0xFF2E7D32, 90f) { q -> floatArrayOf(500 + 130 * q, 440 - 330 * q - 60 * sin(q * 3f), .7f) }
        s("scatter", 0xFFD81B60, 60f) { q -> floatArrayOf(500 + 30 * q, 160 - 90 * q, .8f) }
        val b = Render.region(d, RectF(0f, 0f, 1000f, 1000f), 1000, 1000, false); save(b, "mandala.png")
        // every sector shows the same picture; compare blurred spots, single pixels differ by rounding
        fun spot(x: Float, y: Float): Int { var g = 0; for (j in -4..4) for (i in -4..4) g += Color.green(b.getPixel((x + i).toInt(), (y + j).toInt())); return g / 81 }
        var worst = 0
        for (r in listOf(120f, 200f, 290f, 380f)) for (a in 1..12) { val px = 500 + r * sin(a * .06f); val py = 500 - r * cos(a * .06f); val v = spot(px, py); for (q in t) worst = max(worst, abs(v - spot(q.x(px, py), q.y(px, py)))) }
        assertTrue("sectors differ by $worst", worst <= 26); assertTrue(d.history.undo())
    }

    @Test fun kneadingMovesPaintAndRestores() {
        val d = doc(); val p = brush("fineliner"); p.size = 6f
        for (k in 0..14) line(d, p, Color.BLACK, 100f + k * 30, 80f, 100f + k * 30, 520f, 1f)
        val a = RectF(0f, 0f, 640f, 600f); val before = Render.region(d, a, 640, 600, true)
        val w = Warp(d); val b = brush("warp"); b.size = 220f; b.amount = 0f
        fun knead(mode: Int, x0: Float, y0: Float, x1: Float, y1: Float, ms: Int = 0): Edit? {
            b.amount = mode / 4f; w.begin(d.activeLayer, b, Turn.NONE, x0, y0, 1f, 0)
            for (i in 1..20) { w.move(x0 + (x1 - x0) * i / 20, y0 + (y1 - y0) * i / 20, 1f); w.flush() }
            var t = 0; while (t < ms) { t += 16; w.tick(t.toLong()); w.flush() }
            return w.end()?.also { d.history.push(it); w.settled() }
        }
        assertNotNull(knead(0, 200f, 200f, 260f, 200f)); knead(1, 430f, 200f, 430f, 200f, 500); knead(3, 200f, 420f, 200f, 420f, 500); knead(2, 430f, 420f, 430f, 420f, 500)
        val bent = Render.region(d, a, 640, 600, true); save(Render.region(d, a, 640, 600, false), "warp.png"); assertFalse(before.sameAs(bent))
        // lines stay crisp after many passes: still fully black somewhere across the pushed line
        var dark = 255; for (x in 200..300) dark = min(dark, 255 - Color.alpha(bent.getPixel(x, 200))); assertTrue(dark < 12)
        repeat(4) { for (yy in listOf(150f, 300f, 450f)) for (xx in listOf(120f, 260f, 400f, 520f)) knead(4, xx, yy, xx, yy, 600) }
        val back = Render.region(d, a, 640, 600, true); var off = 0L; for (y in 0 until 600 step 3) for (x in 0 until 640 step 3) off += abs(Color.alpha(back.getPixel(x, y)) - Color.alpha(before.getPixel(x, y)))
        assertTrue("restored, average difference ${off / 42000.0}", off / 42000.0 < 1.0)
        while (d.history.canUndo && d.history.serial < 9999) { d.history.undo(); if (Render.region(d, a, 640, 600, true).sameAs(before)) return }
        fail("undo did not bring the original back")
    }

    @Test fun kneadingAgainLeavesTheRestBent() {
        val d = doc(); val p = brush("fineliner"); p.size = 6f; for (k in 0..14) line(d, p, Color.BLACK, 10f + k * 16, 10f, 10f + k * 16, 246f, 1f)
        val w = Warp(d); val b = brush("warp"); b.size = 70f; b.amount = 0f; val first = RectF(0f, 0f, 256f, 110f)
        fun push(y: Float) { w.begin(d.activeLayer, b, Turn.NONE, 100f, y, 1f, 0); for (i in 1..10) { w.move(100f + i * 3, y, 1f); w.flush() }; w.end()!!.let { d.history.push(it) }; w.settled() }
        val straight = Render.region(d, first, 256, 110, true); push(60f); val bent = Render.region(d, first, 256, 110, true); assertFalse(straight.sameAs(bent))
        // sixteen copies of a huge one: a frame may leave work for the next, the end of the stroke may not
        b.size = 900f; w.begin(d.activeLayer, b, Symmetry().apply { mode = Symmetry.Mode.KALEIDOSCOPE; sectors = 8; x = 5000f }.turns(), 4000f, 0f, 1f, 0); w.move(4020f, 10f, 1f); w.flush(); w.end(); assertFalse(w.pending); w.settled(); b.size = 70f
        push(200f); assertTrue("the first bend is still there", bent.sameAs(Render.region(d, first, 256, 110, true)))   // same tile, elsewhere
    }

    @Test fun kaleidoscopeStaysSymmetricWhenKneaded() {
        val d = doc(); val q = Symmetry().apply { mode = Symmetry.Mode.QUARTERS }; val e = StrokeEngine(d); val p = brush("ballpoint"); p.size = 14f
        e.begin(d.activeLayer, p, Color.BLACK, false, q.turns()); for (i in 0..80) e.point(40f + 3f * i, 60f + 120 * abs(sin(i * .1f)), .9f, 0f); e.end()
        e.begin(d.activeLayer, p, Color.BLUE, false, q.turns()); for (i in 0..80) e.point(20f + 2f * i, 20f + 2.6f * i, .9f, 0f); e.end(); p.reset(3f)
        fun off(b: Bitmap): Double { var s = 0L; for (y in 0 until 250 step 2) for (x in 0 until 500 step 2) { val v = Color.alpha(b.getPixel(x, y)); s += abs(v - Color.alpha(b.getPixel(499 - x, y))) + abs(v - Color.alpha(b.getPixel(x, 499 - y))) }; return s / 62500.0 }
        fun look() = Render.region(d, RectF(-250f, -250f, 250f, 250f), 500, 500, true)
        val before = look(); val base = off(before)
        val w = Warp(d); val b = brush("warp"); b.size = 260f
        for (m in listOf(0, 1, 3, 2)) { b.amount = m / 4f; w.begin(d.activeLayer, b, q.turns(), 90f, 70f, 1f, 0); for (i in 1..20) { w.move(90f - i * 5, 70f - i * 3, 1f); w.tick(i * 16L); w.flush() }; w.end()?.let { d.history.push(it) }; w.settled() }
        val after = look(); save(Render.region(d, RectF(-250f, -250f, 250f, 250f), 500, 500, false), "warp_mirror.png"); b.reset(3f)
        println("deform symmetry: %.2f before, %.2f after".format(base, off(after))); assertFalse(before.sameAs(after)); assertTrue(off(after) < base + 1.5)
    }

    @Test fun waterShowsWhatIsAboveIt() {
        fun ink(d: Document, level: Float) { val e = StrokeEngine(d); e.begin(d.activeLayer, brush("round").apply { size = 60f }, Color.BLACK, level = level); for (i in 0..20) { e.point(100f + i * 20, 180f, 1f, 0f); e.flush() }; assertNotNull(e.end()!!.also { d.history.push(it) }) }
        // while drawing: the same line again, as far below the waterline as it is above it
        val d = doc(); ink(d, 300f); assertEquals(Color.BLACK, at(d, 300, 180)); val seen = at(d, 300, 420); assertTrue("reflection ${Color.red(seen)}", Color.red(seen) in 20..200); assertEquals(-1, at(d, 300, 300)); assertEquals(-1, at(d, 300, 520))
        d.history.undo(); assertEquals(0, d.activeLayer.tiles.size)
        // afterwards, with the pen, even from another layer; nothing appears above the line
        ink(d, Float.NaN); assertEquals(-1, at(d, 300, 420)); val before = Render.region(d, RectF(0f, 0f, 600f, 300f), 600, 300, true)
        d.layers.add(d.newLayer()); d.active = 1; val e = StrokeEngine(d); e.begin(d.activeLayer, brush("mirror").apply { size = 300f }, Color.RED, level = 300f); for (i in 0..20) e.point(60f + i * 24, 380f, 1f, 0f); d.history.push(e.end()!!)
        assertTrue(Color.red(at(d, 300, 420)) in 20..220); assertTrue(before.sameAs(Render.region(d, RectF(0f, 0f, 600f, 300f), 600, 300, true))); d.history.undo(); assertEquals(-1, at(d, 300, 420))
        // light and shade are reflected, too, far below the painted tiles
        val g = doc(); val q = StrokeEngine(g); q.begin(g.activeLayer, brush("gloss").apply { size = 90f }, Color.RED, level = 900f); for (i in 0..20) { q.point(100f + i * 20, 180f, 1f, 0f); q.flush() }; q.end(); val tones = HashSet<Int>(); for (y in 1560..1680) tones.add(at(g, 300, y)); assertTrue("${tones.size} tones", tones.size > 25); brush("gloss").reset(3f)
        brush("round").reset(3f); brush("mirror").reset(3f)
    }

    @Test fun endlessStrokesPutTilesAway() {
        fun run(id: String, limit: Int): Pair<Bitmap, Document> {
            val d = doc(); line(d, brush("ink"), Color.RED, 100f, 100f, 1900f, 100f); StrokeEngine.limit = limit
            try { val e = StrokeEngine(d); val b = brush(id); val s = b.size; b.size = 300f; e.begin(d.activeLayer, b, Color.BLUE, level = if (id == "mirror") 150f else Float.NaN)
                // out and back again over tiles that have been put away meanwhile
                for (i in 0..120) { val t = if (i <= 60) i / 60f else 2 - i / 60f; e.point(100f + 1900 * t, 300f + 200 * sin(i * .1f), .9f, 0f); e.flush() }
                e.end()?.let { d.history.push(it) }; b.size = s } finally { StrokeEngine.limit = 0 }
            return Render.region(d, RectF(-200f, -200f, 2300f, 900f), 1250, 550, true) to d
        }
        val (a, _) = run("round", 0); val (b, d) = run("round", 6); var off = 0; for (y in 0 until 550) for (x in 0 until 1250) if (abs(Color.alpha(a.getPixel(x, y)) - Color.alpha(b.getPixel(x, y))) > 6) off++; println("put away: $off pixels differ"); assertTrue("only edge pixels may differ: $off", off < 3000)
        d.history.undo(); val back = Render.region(d, RectF(0f, 0f, 2000f, 600f), 1000, 300, true); val e = doc(); line(e, brush("ink"), Color.RED, 100f, 100f, 1900f, 100f); assertTrue("undo", back.sameAs(Render.region(e, RectF(0f, 0f, 2000f, 600f), 1000, 300, true)))
        for (id in listOf("cloud", "bark", "gloss", "leaves", "palm", "water", "blur", "mirror")) run(id, 5)
    }

    @Test fun noTwoCloudsAreAlike() {
        val d = doc(); val q = brush("cloud"); val e = StrokeEngine(d); val looks = ArrayList<Bitmap>()
        for (kind in 0..5) for (n in 0..1) {
            q.amount = kind / 5f; e.begin(d.activeLayer, q, 0xFF9CC4E6.toInt()); for (i in 0..30) e.point(300f + i * 12, 400f, .8f, 0f); val u = e.end()!!; d.history.push(u); val b = Render.region(d, RectF(0f, 0f, 1000f, 800f), 500, 400, true); looks.forEach { assertFalse(it.sameAs(b)) }; looks.add(b)
            var seen = 0; for (y in 0 until 400 step 4) for (x in 0 until 500 step 4) if (Color.alpha(b.getPixel(x, y)) > 20) seen++; assertTrue("kind $kind covers $seen", seen in 60..6000); d.history.undo(); assertEquals(0, d.activeLayer.tiles.size)
        }
        q.reset(3f)
    }

    @Test fun mirroredCloudsAndBarkMatch() {
        for (id in listOf("cloud", "gloss", "leaves", "palm")) {
            val d = doc(); val q = Symmetry().apply { mode = Symmetry.Mode.MIRROR }; val e = StrokeEngine(d); e.begin(d.activeLayer, brush(id), 0xFF5080C0.toInt(), false, q.turns()); for (i in 0..30) e.point(260f + i * 6, 200f + i * 3, .8f, 0f); e.end()
            val b = Render.region(d, RectF(-700f, -200f, 700f, 600f), 1400, 800, true); var off = 0L; var n = 0
            for (y in 0 until 800 step 5) for (x in 0 until 700 step 5) { off += abs(Color.alpha(b.getPixel(x, y)) - Color.alpha(b.getPixel(1399 - x, y))); n++ }; println("mirror $id: ${off / n.toDouble()}"); assertTrue("$id ${off / n.toDouble()}", off / n.toDouble() < 1.0)
        }
    }

    @Test fun backdropLiesBehindEverything() {
        val d = doc(); val s = d.sky; s.x0 = 100f; s.y0 = 0f; s.x1 = 100f; s.y1 = 400f; s.use(intArrayOf(Color.BLUE, Color.WHITE, Color.RED)); line(d, brush("round"), Color.BLACK, 60f, 200f, 500f, 200f, 1f)
        assertEquals(Color.BLUE, at(d, 50, -300)); assertEquals(Color.RED, at(d, 50, 700)); assertEquals(Color.BLACK, at(d, 300, 200)); assertTrue(Color.green(at(d, 600, 200)) > 240)
        assertEquals("not in transparent pictures", 0, Render.region(d, RectF(0f, 0f, 700f, 400f), 70, 40, true).getPixel(60, 20))
        s.water = true; s.shore = 200f; assertTrue("mirrored below", Color.blue(at(d, 600, 390)) > Color.red(at(d, 600, 390)) + 60); assertTrue(Color.green(at(d, 600, 190)) > 200)
        val i = s.add(); assertEquals(4, s.colors.size); assertTrue(s.at[i] in .2f..(.8f)); s.remove(i); assertEquals(3, s.colors.size)
        val copy = Backdrop().apply { fromJson(org.json.JSONObject(s.toJson().toString())) }; assertEquals(s.colors, copy.colors); assertEquals(s.at, copy.at); assertTrue(copy.on && copy.water); assertEquals(200f, copy.shore, 0f)
    }

    @Test fun gradientLayerIsALayerLikeAnyOther() {
        val d = doc(); d.paper = Color.WHITE; line(d, brush("round"), Color.BLACK, 0f, 100f, 400f, 100f, 1f)
        val l = d.newLayer("Gradient"); l.fill = Backdrop().apply { x0 = 0f; x1 = 0f; y0 = 0f; y1 = 400f; use(intArrayOf(Color.RED, Color.RED and 0xFFFFFF)) }; d.layers.add(l); d.active = 1
        // without end, fading out, over what lies below
        assertEquals(Color.RED, at(d, 100, -5000)); assertEquals(Color.WHITE, at(d, 100, 5000)); val mid = at(d, 5000, 200); assertTrue("half %x".format(mid), Color.red(mid) > 250 && Color.green(mid) in 115..140)
        assertTrue("see-through pictures keep the fading", Color.alpha(Render.region(d, RectF(600f, 200f, 601f, 201f), 1, 1, true).getPixel(0, 0)) in 115..140)
        // its opacity and way of mixing count
        l.opacity = .5f; assertTrue(Color.green(at(d, 900, -100)) in 120..135); l.opacity = 1f; l.blend = Blend.MULTIPLY; assertEquals(Color.BLACK, at(d, 200, 100)); l.blend = Blend.NORMAL
        // the eraser goes through it, paint lies on top of it
        val e = StrokeEngine(d); fun hole(): Edit { e.begin(d.holesOf(l), brush("eraser"), Color.BLACK, paints = true); for (i in 0..20) e.point(600f + i * 10, -300f, 1f, 0f); return e.end()!!.also { d.history.push(it) } }
        hole(); assertTrue(l.pierced); assertEquals(Color.WHITE, at(d, 700, -300)); assertEquals(Color.RED, at(d, 700, -400)); line(d, brush("round"), Color.BLUE, 600f, -300f, 800f, -300f, 1f); assertEquals(Color.BLUE, at(d, 700, -300)); d.history.undo()
        for (z in listOf(.05f, .2f, .5f, 1f, 2f)) { val r = Render.region(d, RectF(500f, -500f, 900f, -100f), (400 * z).toInt(), (400 * z).toInt(), false); assertEquals("zoom $z", Color.RED, r.getPixel(r.width / 2, 1)); if (z > .1f) assertTrue("zoom $z", Color.green(r.getPixel(r.width / 2, r.height / 2)) > 200) }
        d.history.undo(); assertFalse(l.pierced); d.history.redo(); assertTrue(l.pierced)
        // saved with everything
        val st = Storage(d.dir.parentFile!!); st.save(d, null); st.flush(); val back = st.load(d.dir.name, 99)!!; val a = RectF(-300f, -600f, 900f, 600f); val seen = Render.region(d, a, 1200, 1200, false)
        assertEquals(l.fill!!.colors, back.layers[1].fill!!.colors); assertTrue(back.layers[1].pierced); assertTrue(seen.sameAs(Render.region(back, a, 1200, 1200, false)))
        // as paint it looks the same, as far as it reaches, and it can be taken back
        fun far(x: Bitmap): Int { var w = 0; for (y in 0 until 1200 step 7) for (q in 0 until 1200 step 7) { val i = seen.getPixel(q, y); val k = x.getPixel(q, y); for (h in intArrayOf(0, 8, 16)) w = max(w, abs(((i ushr h) and 255) - ((k ushr h) and 255))) }; return w }
        d.history.push(Render.bake(d, l, a)); assertNull(l.fill); assertTrue(far(Render.region(d, a, 1200, 1200, false)) <= 2); d.history.undo(); assertNotNull(l.fill); assertTrue(seen.sameAs(Render.region(d, a, 1200, 1200, false)))
        val m = Render.mergeDown(d, l, d.layers[0], a); d.layers.removeAt(1); d.active = 0; assertTrue(far(Render.region(d, a, 1200, 1200, false)) <= 2); m.undo(d); d.layers.add(l); assertTrue(seen.sameAs(Render.region(d, a, 1200, 1200, false)))
        // paint joins a gradient below without ending it
        val top = d.newLayer(); d.layers.add(top); d.active = 2; line(d, brush("round"), Color.GREEN, 0f, -200f, 300f, -200f, 1f); Render.mergeDown(d, top, l, a); d.layers.remove(top); assertNotNull(l.fill); assertEquals(Color.GREEN, at(d, 150, -200)); assertEquals(Color.RED, at(d, 9000, -200))
    }

    @Test fun palmLeafUnfoldsCleanly() {
        val a = RectF(0f, 0f, 1000f, 800f)
        for (kind in 0..2) {
            val q = brush("palm"); q.amount = kind / 2f; val shots = ArrayList<Bitmap>()
            // however often the screen was refreshed on the way, the finished leaf is the same
            for (every in listOf(1, 7, 1000)) {
                val d = doc(); val e = StrokeEngine(d); e.begin(d.activeLayer, q, 0xFF2E8B45.toInt()); for (i in 0..60) { e.point(150f + i * 11, 600f - 380 * sin(i / 60f * 2), .9f, 0f); if (i % every == every - 1) e.flush() }; assertNotNull(e.end()); shots.add(Render.region(d, a, 1000, 800, true))
            }
            for (o in shots.drop(1)) { var off = 0; for (y in 0 until 800 step 3) for (x in 0 until 1000 step 3) if (abs(Color.alpha(o.getPixel(x, y)) - Color.alpha(shots[0].getPixel(x, y))) > 3) off++; assertTrue("kind $kind differs in $off places", off < 12) }
            var n = 0; for (y in 0 until 800 step 4) for (x in 0 until 1000 step 4) if (Color.alpha(shots[0].getPixel(x, y)) > 100) n++; assertTrue("kind $kind covers $n", n in 800..15000)
        }
        q@ for (id in listOf("palm")) {
            // over something, undone and cancelled: nothing stays behind
            val d = doc(); brush(id).reset(3f); line(d, brush("round"), Color.RED, 100f, 400f, 900f, 400f, 1f); val before = Render.region(d, a, 1000, 800, true)
            val e = StrokeEngine(d); e.begin(d.activeLayer, brush(id), Color.GREEN); for (i in 0..40) { e.point(200f + i * 12, 600f - i * 8, .9f, 0f); e.flush() }; e.cancel(); assertTrue(before.sameAs(Render.region(d, a, 1000, 800, true)))
            stroke(d, brush(id), Color.GREEN) { t -> floatArrayOf(200 + 500 * t, 600 - 400 * t, .9f) }; assertFalse(before.sameAs(Render.region(d, a, 1000, 800, true))); d.history.undo(); assertTrue(before.sameAs(Render.region(d, a, 1000, 800, true)))
            // a tap plants a whole leaf
            e.begin(d.activeLayer, brush(id), Color.GREEN); e.point(500f, 600f, .8f, 0f); assertNotNull(e.end()); assertFalse(before.sameAs(Render.region(d, a, 1000, 800, true)))
        }
    }

    @Test fun trunksDifferAndSoften() {
        val looks = ArrayList<Bitmap>()
        for (kind in 0..2) { val edge = ArrayList<Int>(); for (soft in listOf(0f, 1f)) { val d = doc(); val q = brush("bark"); q.size = 200f; q.amount = kind / 2f; q.softness = soft; line(d, q, 0xFF7A5A40.toInt(), 300f, 700f, 300f, 100f, 1f); val b = Render.region(d, RectF(0f, 0f, 600f, 800f), 600, 800, true); looks.forEach { assertFalse(it.sameAs(b)) }; looks.add(b); edge.add((0 until 300).count { Color.alpha(b.getPixel(it, 400)) in 10..245 }) }; assertTrue("kind $kind: $edge", edge[1] > edge[0] * 2) }
        brush("bark").reset(3f)
    }

    @Test fun posesAreThereAndPlain() {
        Poses.load(RuntimeEnvironment.getApplication()); assertEquals(78, Poses.count); val r = RectF(); var n = 0; var busts = 0
        for (i in 0 until Poses.count) { if (Poses.bust(i)) busts++; assertTrue((0..4).count { Poses.has(i, it) } >= 2); for (v in 0..4) { val p = Poses.path(i, v) ?: continue; n++; p.computeBounds(r, true); assertTrue("$i $v $r", r.left > -60 && r.top > -60 && r.right < 960 && r.bottom < 1260 && max(r.width(), r.height()) > 400) } }
        assertEquals(333, n); println("$busts of 78 upper bodies"); assertNull(Poses.path(500, 0))
        val p = Pose().apply { take(5); view = 0; cx = 12f; scale = .5f; flip = true }; val q = Pose().apply { fromJson(org.json.JSONObject(p.toJson().toString())) }; assertTrue(q.on && q.id == 5 && q.view == 0 && q.flip && q.cx == 12f && q.scale == .5f)
    }

    @Test fun stretchingKeepsTheOppositeSide() {
        for (flip in listOf(false, true)) for (turn in listOf(0f, 30f, -115f)) for (side in 0..3) {
            val f = FloatingImage(Px.bitmap(200, 100)); f.cx = 50f; f.cy = 70f; f.scale = 1.5f; f.angle = turn; f.flip = flip
            fun mid(i: Int): FloatArray { val p = when (i) { 0 -> floatArrayOf(100f, 0f); 1 -> floatArrayOf(200f, 50f); 2 -> floatArrayOf(100f, 100f); else -> floatArrayOf(0f, 50f) }; f.matrix.mapPoints(p); return p }
            val held = mid((side + 2) % 4); val from = mid(side); val out = floatArrayOf((from[0] - held[0]) * .4f, (from[1] - held[1]) * .4f)
            f.stretch(side, out[0], out[1]); val still = mid((side + 2) % 4); val now = mid(side)
            assertEquals(held[0], still[0], .01f); assertEquals(held[1], still[1], .01f); assertEquals(from[0] + out[0], now[0], .05f); assertEquals(from[1] + out[1], now[1], .05f)
            assertEquals(1.4f, if (side % 2 == 1) f.wide else f.tall, .001f); assertEquals(1f, if (side % 2 == 1) f.tall else f.wide, 0f)
        }
        // squeezed to a quarter in one direction only: still clean, nothing lost
        val d = doc(); val b = Px.bitmap(400, 100); b.eraseColor(Color.BLACK); val f = FloatingImage(b); f.cx = 200f; f.cy = 200f; f.stretch(1, -300f, 0f); f.prepare()
        Render.stamp(d, d.activeLayer, f.matrix, f.bounds) { f.draw(it) }; assertEquals(Color.BLACK, at(d, 50, 200)); assertEquals(Color.BLACK, at(d, 97, 160)); assertEquals(-1, at(d, 104, 200)); assertEquals(-1, at(d, 50, 255))
    }

    @Test fun paperTextureIsOnlyAnOverlay() {
        val d = doc(); line(d, brush("round"), 0xFF3080C0.toInt(), 60f, 200f, 500f, 200f, 1f); val a = RectF(0f, 0f, 512f, 512f); val plain = Render.region(d, a, 512, 512, false); val pick = Render.pick(d, 300f, 200f)
        d.grain = true; val rough = Render.region(d, a, 512, 512, false); assertFalse(plain.sameAs(rough)); assertEquals("the pipette sees the paint", pick, Render.pick(d, 300f, 200f))
        var sum = 0L; var most = 0; for (y in 0 until 512 step 3) for (x in 0 until 512 step 3) { val o = abs(Color.green(rough.getPixel(x, y)) - Color.green(plain.getPixel(x, y))); sum += o; most = max(most, o) }
        println("paper: average %.1f, most %d of 255".format(sum / (171.0 * 171), most)); assertTrue(most in 8..40)
        assertTrue(Render.region(d, a, 512, 512, true).sameAs(Render.region(d.apply { grain = false }, a, 512, 512, true)))
    }

    /** How much neighbours differ, and how much all of it does. */
    private fun rough(b: Bitmap): Pair<Double, Double> { val n = b.width; val g = Array(n) { y -> IntArray(n) { x -> Color.green(b.getPixel(x, y)) } }; val m = g.sumOf { it.sum() } / (n * n).toDouble(); var near = 0.0; var all = 0.0; for (y in 1 until n) for (x in 1 until n) { near += abs(g[y][x] - g[y][x - 1]); all += abs(g[y][x] - m) }; return near / (n * n) to all / (n * n) }

    @Test fun paperIsAsRoughAsOneLikes() {
        val a = RectF(-256f, -256f, 256f, 256f); val d = doc(); d.paper = 0xFF808080.toInt(); d.grain = true
        fun sheet(c: Float, g: Float): Bitmap { d.crinkle = c; d.grainSize = g; return Render.region(d, a, 512, 512, false).also { save(it, "paper_${c}_$g.png") } }
        fun pen(c: Float, g: Float): Bitmap { val e = doc(); e.paper = 0xFF808080.toInt(); val b = brush("crinkle"); b.size = 1400f; b.opacity = 1f; b.softness = 0f; b.crinkle = c; b.grainSize = g; val s = StrokeEngine(e); s.begin(e.activeLayer, b, Color.BLACK); s.point(-300f, 0f, 1f, 0f); s.point(300f, 0f, 1f, 0f); s.end(); return Render.region(e, a, 512, 512, false).also { save(it, "paperpen_${c}_$g.png") } }
        for ((n, f) in listOf<Pair<String, (Float, Float) -> Bitmap>>("sheet" to ::sheet, "pen" to ::pen)) {
            val usual = rough(f(1f, 1f)); val more = rough(f(3f, 1f)); val less = rough(f(.4f, 1f)); val large = rough(f(3f, 3f)); val fine = rough(f(3f, .5f)); println("$n usual $usual more $more less $less large $large fine $fine")
            assertTrue(n, more.second in usual.second * 2.4..usual.second * 3.6); assertTrue(n, less.second < usual.second * .7); assertTrue("$n: larger grains change more slowly", large.first < more.first * .55 && large.second > more.second * .7); assertTrue("$n: small ones faster", fine.first / fine.second > more.first / more.second * 1.2)
        }
        // the pen draws the very bumps that the sheet has
        for (g in listOf(1f, 2.3f)) { val s = sheet(3f, g); val p = pen(3f, g); var same = 0; var n = 0; for (y in 3 until 512 step 5) for (x in 3 until 512 step 5) { val u = Color.green(s.getPixel(x, y)) - 128; val v = Color.green(p.getPixel(x, y)) - 128; if (abs(u) > 5) { n++; if (u * v > 0) same++ } }; println("bumps in place at $g: $same of $n"); assertTrue(same > n * .97) }
    }

    @Test fun nothingBehindTheLayers() {
        val d = doc(); d.clear = true; d.paper = Color.BLACK; line(d, brush("round"), Color.BLACK, 100f, 100f, 400f, 100f, 1f); line(d, brush("round"), Color.BLACK, 400f, 100f, 400f, 400f, 1f); line(d, brush("round"), Color.BLACK, 400f, 400f, 100f, 400f, 1f); line(d, brush("round"), Color.BLACK, 100f, 400f, 100f, 100f, 1f)
        val a = RectF(0f, 0f, 512f, 512f); d.grain = true; d.crinkle = 4f; val b = Render.region(d, a, 512, 512, true); assertEquals("no texture on nothing", 0, b.getPixel(250, 250)); assertEquals(255, Color.alpha(b.getPixel(250, 100)))
        var bumps = 0; for (x in 120..380) if (b.getPixel(x, 100) != Color.BLACK) bumps++; assertTrue("but on the paint $bumps", bumps > 60)
        // black lines hold the color although the paper would be black, too
        val l = d.activeLayer; val res = FloodFill.run(d, l, 250f, 250f, android.graphics.Rect(0, 0, 512, 512), 0f, .12f, 2f, true, Color.RED, 1f, true); assertFalse(res.leaked); (res.edit as FloodFill.PendingFill).apply(); d.grain = false; val f = Render.region(d, a, 512, 512, true); assertEquals(Color.RED, f.getPixel(250, 250)); assertEquals("outside", 0, f.getPixel(50, 50))
        val t = Render.thumbnail(d, 280); val seen = HashSet<Int>(); for (x in 0 until 280) seen.add(t.getPixel(x, 2)); assertEquals(setOf(-1, 0xFFE1E7EB.toInt()), seen)
        d.grain = true; File(out, "clear.psd").outputStream().use { Psd.write(d, a, 512, 512, out, it) }
    }

    @Test fun liftedPieceKeepsEveryPixel() {
        val d = doc(); stroke(d, brush("water"), Color.BLUE) { t -> floatArrayOf(100 + 500 * t, 300 + 60 * sin(t * 8), .8f) }; line(d, brush("ink"), Color.BLACK, 100f, 500f, 600f, 520f, 1f)
        val a = RectF(0f, 0f, 700f, 700f); val before = Render.region(d, a, 700, 700, true)
        // whole layer out and back in: identical
        var f = Render.lift(d, d.activeLayer, null)!!; assertEquals(0, d.activeLayer.tiles.size); f.prepare(); val e = Render.stamp(d, d.activeLayer, f.matrix, f.bounds) { f.draw(it) }!!
        assertTrue(before.sameAs(Render.region(d, a, 700, 700, true))); e.undo(d); f.lift!!.cut.undo(d); assertTrue(before.sameAs(Render.region(d, a, 700, 700, true)))
        // lasso around the lower line, moved 100 px up
        val path = android.graphics.Path().apply { addRect(50f, 440f, 660f, 580f, android.graphics.Path.Direction.CW) }
        f = Render.lift(d, d.activeLayer, path)!!; f.cy -= 100; f.prepare(); Render.stamp(d, d.activeLayer, f.matrix, f.bounds) { f.draw(it) }
        assertEquals(-1, at(d, 350, 510)); assertEquals(Color.BLACK, at(d, 350, 410))
        assertNull("nothing inside", Render.lift(d, d.activeLayer, android.graphics.Path().apply { addRect(0f, 0f, 20f, 20f, android.graphics.Path.Direction.CW) }))
    }

    @Test fun screenDensityNeverScalesPixels() {
        val m = Bitmap::class.java.getDeclaredMethod("setDefaultDensity", Int::class.javaPrimitiveType).apply { isAccessible = true }
        val d = doc(); line(d, brush("round"), Color.BLACK, 60f, 60f, 900f, 900f, 1f); m.invoke(null, 560)
        try {
            line(d, brush("round"), Color.BLACK, 900f, 60f, 60f, 900f, 1f)
            val f = Render.lift(d, d.activeLayer, null)!!; f.prepare(); Render.stamp(d, d.activeLayer, f.matrix, f.bounds) { f.draw(it) }
            assertEquals(Color.BLACK, at(d, 200, 200)); assertEquals(Color.BLACK, at(d, 760, 200)); assertEquals(-1, at(d, 480, 200))
            val small = Render.region(d, RectF(0f, 0f, 960f, 960f), 96, 96, false); assertTrue(Color.green(small.getPixel(20, 20)) < 120); assertTrue(Color.green(small.getPixel(76, 20)) < 120); assertEquals(-1, small.getPixel(48, 20))
        } finally { m.invoke(null, 160) }
    }

    @Test fun hugeImagesAreShownSmaller() {
        val f = FloatingImage(Bitmap.createBitmap(6000, 4500, Bitmap.Config.ARGB_8888)); var size = 0
        f.draw(object : android.graphics.Canvas() { override fun drawBitmap(b: Bitmap, l: Float, t: Float, p: android.graphics.Paint?) { size = b.byteCount } })
        assertTrue("$size bytes", size in 1..60_000_000); assertEquals(6000f, f.w, 0f)
    }

    /** One stroke that crosses itself must have the same tone everywhere. */
    @Test fun noBuildUpInsideOneStroke() {
        val d = doc(); val m = brush("marker")
        stroke(d, m, Color.BLUE, 200) { t -> floatArrayOf(200 + 120 * cos(t * 9), 200 + 120 * sin(t * 9), 1f) }
        val seen = HashSet<Int>()
        for (k in 0..30) { val a = k * .2; seen.add(at(d, (200 + 120 * cos(a)).toInt(), (200 + 120 * sin(a)).toInt())) }
        assertTrue("tones $seen", seen.size <= 2)
    }

    private fun ringWithGap(d: Document, gapPx: Float, layer: Layer = d.activeLayer) {
        val r = 150f; val g = gapPx / r
        stroke(d, brush("ballpoint").also { it.size = 5.7f }, Color.BLACK, 160, layer) { t -> val a = g / 2 + (2 * PI.toFloat() - g) * t; floatArrayOf(300 + r * cos(a), 300 + r * sin(a), .7f) }
    }
    private fun fill(d: Document, x: Float, y: Float, gap: Float, c: Int, layer: Layer = d.activeLayer, view: Rect = Rect(0, 0, 700, 700)): FloodFill.Result {
        val r = FloodFill.run(d, layer, x, y, view, gap, .12f, 2f, true, c, 1f)
        (r.edit as? FloodFill.PendingFill)?.let { d.history.push(it.apply()) }
        return r
    }

    @Test fun fillClosesGaps() {
        val sky = 0xFF5CCBFF.toInt(); val b = ArrayList<Bitmap>()
        for (gap in listOf(0f, 14f, 28f, 60f)) {
            val d = doc(); ringWithGap(d, gap)
            val r = fill(d, 280f, 300f, 30f, sky)
            assertFalse("leaked at $gap", r.leaked)
            assertEquals("centre", sky, at(d, 300, 300)); assertEquals("outside $gap", -1, at(d, 520, 300)); assertEquals(-1, at(d, 60, 60))
            b.add(Render.region(d, RectF(120f, 120f, 480f, 480f), 360, 360, false))
        }
        val all = Bitmap.createBitmap(1440, 360, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(all); b.forEachIndexed { i, x -> c.drawBitmap(x, i * 360f, 0f, null) }
        save(all, "fill_gaps.png")
        // without gap closing the same shape leaks
        val d = doc(); ringWithGap(d, 28f)
        assertTrue(fill(d, 280f, 300f, 0f, sky).leaked)
    }

    @Test fun fillHasNoFringe() {
        // same layer: along a ray from the center outwards no pixel may be paler than fill, line and paper explain
        for (own in listOf(true, false)) for (above in listOf(true, false)) {
            val d = doc(); ringWithGap(d, 0f)
            if (!own) { val l = d.newLayer(); d.layers.add(if (above) 1 else 0, l); d.active = if (above) 1 else 0 }
            fill(d, 300f, 300f, 20f, Color.RED)
            for (k in 0 until 40) {
                val a = k * .157; var inside = true
                for (r in 100..170) {
                    val c = at(d, (300 + r * cos(a)).toInt(), (300 + r * sin(a)).toInt())
                    if (r < 144) assertEquals("own=$own above=$above r=$r", Color.RED, c)
                    if (Color.red(c) < 128) inside = false
                    // before the line: never white-ish. Beyond the line: never reddish.
                    if (inside && r < 150) assertTrue("fringe own=$own above=$above r=$r ${Integer.toHexString(c)}", Color.green(c) < if (!own && above) 76 else 60)
                    if (r > 156) assertTrue("spill own=$own above=$above r=$r ${Integer.toHexString(c)}", Color.green(c) == 255)
                }
            }
            save(Render.region(d, RectF(420f, 270f, 480f, 330f), 480, 480, false), "fringe_${own}_$above.png")
        }
    }

    @Test fun fillIgnoresSoftShading() {
        val d = doc(); val b = brush("airbrush"); b.size = 420f
        stroke(d, b, 0xFF5CCBFF.toInt()) { t -> floatArrayOf(600 * t, 420f, 1f) }; b.reset(3f)
        val l = d.newLayer(); d.layers.add(l); d.active = 1; ringWithGap(d, 12f)
        assertFalse(fill(d, 300f, 200f, 30f, Color.YELLOW).leaked)
        for (y in 170..430 step 10) assertEquals("y=$y", Color.YELLOW, at(d, 300, y))
        save(Render.region(d, RectF(100f, 100f, 500f, 500f), 400, 400, false), "shading.png")
    }

    @Test fun fillCornersAndRecolor() {
        val d = doc(); val p = brush("fineliner"); p.size = 5f
        for (s in listOf(floatArrayOf(100f, 100f, 500f, 140f), floatArrayOf(500f, 140f, 220f, 420f), floatArrayOf(220f, 420f, 100f, 100f))) line(d, p, Color.BLACK, s[0], s[1], s[2], s[3])
        assertFalse(fill(d, 250f, 200f, 40f, Color.YELLOW).leaked)
        assertEquals("sharp corner", Color.YELLOW, at(d, 440, 138))
        fill(d, 250f, 200f, 40f, Color.GREEN)
        assertEquals(Color.GREEN, at(d, 250, 200)); assertEquals(Color.GREEN, at(d, 440, 138)); assertEquals(-1, at(d, 400, 400))
        save(Render.region(d, RectF(60f, 60f, 560f, 460f), 1000, 800, false), "corners.png")
    }

    /** The pen's blend formulas must agree with the reference implementation in the graphics library. */
    @Test fun penBlendMatchesReference() {
        val ref = mapOf(PenBlend.MULTIPLY to android.graphics.BlendMode.MULTIPLY, PenBlend.SCREEN to android.graphics.BlendMode.SCREEN, PenBlend.OVERLAY to android.graphics.BlendMode.OVERLAY, PenBlend.DARKEN to android.graphics.BlendMode.DARKEN,
            PenBlend.LIGHTEN to android.graphics.BlendMode.LIGHTEN, PenBlend.DIFFERENCE to android.graphics.BlendMode.DIFFERENCE, PenBlend.BEHIND to android.graphics.BlendMode.DST_OVER, PenBlend.INSIDE to android.graphics.BlendMode.SRC_ATOP)
        for ((mode, want) in ref) for (under in listOf(0xFF3377CC.toInt(), 0x80CC7733.toInt(), 0)) {
            val d = doc(); Render.stamp(d, d.activeLayer, android.graphics.Matrix(), RectF(0f, 0f, 200f, 200f)) { c -> c.drawRect(0f, 0f, 200f, 200f, android.graphics.Paint().apply { color = under }) }
            val b = brush("marker"); b.opacity = .6f; b.softness = 0f; b.size = 60f; b.curve.set(0f, 1f, .3f, 1f, .6f, 1f, 1f, 1f); b.blend = mode; line(d, b, 0xFF22BB55.toInt(), 40f, 100f, 160f, 100f, 1f); b.reset(3f)
            val got = Render.region(d, RectF(100f, 100f, 101f, 101f), 1, 1, true).getPixel(0, 0)
            val r = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(r); c.drawColor(under, android.graphics.PorterDuff.Mode.SRC); c.drawPaint(android.graphics.Paint().apply { color = 0x9922BB55.toInt(); blendMode = want }); val exp = r.getPixel(0, 0)
            for (s in intArrayOf(0, 8, 16, 24)) assertTrue("$mode over ${Integer.toHexString(under)}: ${Integer.toHexString(got)} vs ${Integer.toHexString(exp)}", abs(((got ushr s) and 255) - ((exp ushr s) and 255)) <= 4 || (exp ushr 24) == 0)
        }
    }

    @Test fun layerBlendIsSavedAndMerged() {
        val d = doc(); Render.stamp(d, d.activeLayer, android.graphics.Matrix(), RectF(0f, 0f, 256f, 256f)) { it.drawColor(0xFF5CCBFF.toInt()) }
        val l = d.newLayer(); d.layers.add(l); l.blend = Blend.MULTIPLY; Render.stamp(d, l, android.graphics.Matrix(), RectF(0f, 0f, 256f, 256f)) { it.drawColor(0xFFFFB300.toInt()) }
        val seen = at(d, 100, 100); assertTrue(Color.red(seen) in 88..96 && Color.green(seen) in 138..147 && Color.blue(seen) <= 2)
        val st = Storage(d.dir.parentFile!!); st.save(d, null); st.flush(); val back = st.load(d.dir.name, 99)!!; assertEquals(Blend.MULTIPLY, back.layers[1].blend); assertEquals(seen, at(back, 100, 100))
        Render.mergeDown(d, l, d.layers[0], RectF(0f, 0f, 256f, 256f)); d.layers.remove(l); assertEquals(seen, at(d, 100, 100))
    }

    @Test fun undoRedoAndReloadAreExact() {
        val d = doc(); val a = RectF(-300f, -300f, 700f, 700f)
        val states = ArrayList<IntArray>()
        fun snap(x: Document = d): IntArray { val b = Render.region(x, a, 1000, 1000, true); return IntArray(1000 * 1000).also { b.getPixels(it, 0, 1000, 0, 0, 1000, 1000) } }
        states.add(snap())
        stroke(d, brush("airbrush"), Color.MAGENTA) { t -> floatArrayOf(-200 + 700 * t, 300 * sin(t * 6), t) }; states.add(snap())
        line(d, brush("eraser"), 0, -100f, -200f, 300f, 400f); states.add(snap())
        fill(d, 600f, 600f, 10f, Color.CYAN, view = Rect(-300, -300, 700, 700)); states.add(snap())
        val l = d.newLayer(); d.layers.add(1, l); d.active = 1; d.history.push(AddLayer(l, 1))
        line(d, brush("pencil"), Color.BLACK, 0f, 0f, 500f, 100f); l.opacity = .5f; states.add(snap())
        val e = Render.mergeDown(d, l, d.layers[0], RectF(0f, 0f, 256f, 256f)); d.layers.removeAt(1); d.active = 0; d.history.push(Group(listOf(e, RemoveLayer(l, 1))))
        val merged = snap(); var worst = 0
        for (i in merged.indices) for (s in intArrayOf(0, 8, 16, 24)) worst = max(worst, abs(((merged[i] ushr s) and 255) - ((states.last()[i] ushr s) and 255)))
        assertTrue("merge changed the picture by $worst", worst <= 2)
        val st = Storage(d.dir.parentFile!!); st.save(d, Render.thumbnail(d, 64)); st.flush()
        val back = st.load(d.dir.name, 3)!!   // tiny memory budget: most tiles are paged out
        assertTrue(back.layers.sumOf { q -> q.tiles.values.count { it.bmp != null } } <= 3)
        assertArrayEquals("reload", merged, snap(back))
        d.history.undo(); assertArrayEquals(states[4], snap())
        d.history.undo(); d.history.undo(); assertArrayEquals(states[3], snap())
        d.history.undo(); assertArrayEquals(states[2], snap()); d.history.undo(); assertArrayEquals(states[1], snap()); d.history.undo(); assertArrayEquals(states[0], snap())
        repeat(6) { d.history.redo() }; assertArrayEquals(merged, snap())
        // undone tiles must also vanish from storage
        while (d.history.undo()) {}; st.save(d, null); st.flush()
        assertEquals(0, st.load(d.dir.name, 99)!!.layers.sumOf { it.tiles.size })
    }

    @Test fun cancelLeavesNoTrace() {
        val d = doc(); line(d, brush("ink"), Color.BLACK, 10f, 10f, 400f, 300f)
        val a = RectF(0f, 0f, 512f, 512f); val before = Render.region(d, a, 512, 512, true)
        val e = StrokeEngine(d); e.begin(d.activeLayer, brush("airbrush"), Color.RED)
        for (i in 0..50) e.point(i * 8f, 200f, 1f, 0f); e.flush(); e.cancel()
        assertTrue(before.sameAs(Render.region(d, a, 512, 512, true)))
    }

    @Test fun smootherCalmsAndArrives() {
        for (m in Smoother.Mode.entries) for (s in listOf(.25f, .6f, 1f)) {
            val q = Smoother(3f); q.mode = m; q.strength = s
            val rnd = java.util.Random(3); val raw = ArrayList<FloatArray>(); val res = ArrayList<FloatArray>()
            for (i in 0..300) {
                val x = 100 + i * 4f; val y = 500 + (rnd.nextFloat() - .5f) * 14
                raw.add(floatArrayOf(x, y)); if (i == 0) q.begin(x, y, .5f, 0) else q.move(x, y, .5f, i * 4L) { a, b, _ -> res.add(floatArrayOf(a, b)) }
            }
            q.end { a, b, _ -> res.add(floatArrayOf(a, b)) }
            fun rough(p: List<FloatArray>): Double { val g = DoubleArray(300) { 0.0 }; val c = IntArray(300); p.forEach { val i = ((it[0] - 100) / 4).toInt().coerceIn(0, 299); g[i] += it[1].toDouble(); c[i]++ }; val v = g.indices.filter { c[it] > 0 }.map { g[it] / c[it] }.drop(20); return sqrt(v.zipWithNext { a, b -> (a - b).pow(2) }.average()) }
            val ratio = rough(res) / rough(raw)
            println("smoother $m $s roughness x%.3f, ends %.1f px from the pen".format(ratio, hypot(res.last()[0] - raw.last()[0], res.last()[1] - raw.last()[1])))
            assertTrue("$m $s $ratio", ratio < .55)
            if (m != Smoother.Mode.STRING) assertTrue(hypot(res.last()[0] - raw.last()[0], res.last()[1] - raw.last()[1]) < 1.5f)
        }
    }

    @Test fun curvesNeverOvershoot() {
        val c = PressureCurve(0f, .2f, .1f, .9f, .9f, .95f, 1f, .3f)
        var last = c(0f); for (i in 1..89) { val v = c(i / 100f); assertTrue(v >= last - 1e-4 && v <= .9501f); last = v }
        assertEquals(.2f, c(0f), 1e-4f); assertEquals(.3f, c(1f), 1e-4f)
    }

    @Test fun speed() {
        val d = doc()
        fun time(n: String, f: () -> Unit) { f(); val t = System.nanoTime(); f(); println("speed %-34s %.0f ms".format(n, (System.nanoTime() - t) / 1e6)) }
        time("ballpoint, 2000 px, 240 samples") { stroke(d, brush("ballpoint"), Color.BLACK, 240) { t -> floatArrayOf(2000 * t, 300 * sin(t * 9)) } }
        time("ink 300 px wide, 240 samples") { val b = brush("ink"); b.size = 300f; stroke(d, b, Color.BLACK, 240) { t -> floatArrayOf(2000 * t, 300 * sin(t * 9), 1f) }; b.reset(3f) }
        time("airbrush 400 px, 240 samples") { val b = brush("airbrush"); b.size = 400f; stroke(d, b, Color.RED, 240) { t -> floatArrayOf(2000 * t, 300 * sin(t * 9), 1f) }; b.reset(3f) }
        time("dry brush 200 px, 240 samples") { val b = brush("bristle"); b.size = 200f; stroke(d, b, Color.RED, 240) { t -> floatArrayOf(2000 * t, 300 * sin(t * 9), 1f) }; b.reset(3f) }
        for (id in listOf("cloud", "crinkle", "scatter", "grass", "leaves", "spatter")) time("$id 200 px, 240 samples") { val b = brush(id); b.size = 200f; stroke(d, b, Color.RED, 240) { t -> floatArrayOf(2000 * t, 300 * sin(t * 9), 1f) }; b.reset(3f) }
        time("ballpoint, 24 turns") { d.symmetry.apply { mode = Symmetry.Mode.KALEIDOSCOPE; sectors = 12 }; val e = StrokeEngine(d); e.begin(d.activeLayer, brush("ballpoint"), Color.RED, false, d.symmetry.turns()); for (i in 0..240) { e.point(200 + i * 4f, 300 * sin(i * .04f), 1f, 0f); if (i % 5 == 0) e.flush() }; e.end() }
        time("deform 300 px, 60 moves") { val w = Warp(d); val b = brush("warp"); b.size = 300f; w.begin(d.activeLayer, b, Turn.NONE, 300f, 0f, 1f, 0); for (i in 1..60) { w.move(300f + i * 6, 0f, 1f); w.flush() }; w.end(); b.reset(3f) }
        time("smudge 200 px, 240 samples") { val b = brush("smudge"); b.size = 200f; stroke(d, b, Color.RED, 240) { t -> floatArrayOf(2000 * t, 300 * sin(t * 9), 1f) }; b.reset(3f) }
        time("blur 200 px, 240 samples") { val b = brush("blur"); b.size = 200f; stroke(d, b, Color.RED, 240) { t -> floatArrayOf(2000 * t, 300 * sin(t * 9), 1f) }; b.reset(3f) }
        val e = doc(); ringWithGap(e, 10f)
        time("fill, 1440 x 3120 view") { fill(e, 300f, 300f, 30f, if (Math.random() < .5) Color.RED else Color.BLUE, view = Rect(-400, -1000, 1040, 2120)) }
    }

    // ---------------------------------------------------------------- the movable figure

    private fun dist(a: V3, b: V3) = (a - b).length
    private fun all(f: (Doll, String) -> Unit) { Dolls.load(RuntimeEnvironment.getApplication()); for (man in listOf(false, true)) for (k in Dolls.stances[0].indices) f(Doll().apply { male = man; take(k) }, "${if (man) "man" else "woman"} $k") }

    @Test fun figureStaysInOnePieceHoweverItIsPulled() {
        val r = java.util.Random(4)
        all { d, n ->
            val j = d.body.joint; assertEquals(2, Dolls.bodies.size); assertEquals(d.version, d.version)
            repeat(60) {
                val g = Doll.Grip.entries[r.nextInt(15)]; if (r.nextInt(4) == 0) d.twist(g, r.nextFloat() * 6 - 3) else d.pull(g, r.nextFloat() * 6 - 3, r.nextFloat() * 6 - 3); if (r.nextInt(9) == 0) d.orbit(r.nextFloat(), r.nextFloat() - .5f)
                for (i in 1 until Dolls.COUNT) { val p = Dolls.PARENT[i]; val l = dist(d.place[i], d.place[p]); assertFalse("$n $g", l.isNaN()); if (i != Dolls.ARM && i != Dolls.ARM + Dolls.RIGHT) assertEquals("$n $g $i", dist(j[i], j[p]), l, .01f) else assertTrue(kotlin.math.abs(l - dist(j[i], j[p])) < .8f) }
            }
        }
    }

    @Test fun figureFollowsThePen() = all { d, n ->
        d.yaw = .4f; d.pitch = .1f; val s = 40f
        fun at(g: Doll.Grip) = d.seen(d.spot(g), s, 500f, 500f, 30f)
        // a hand goes where it is pulled to as long as the arm is long enough, and the rest of the body does not mind
        val w = d.place[Dolls.HAND]; val sh = d.place[Dolls.ARM]; val foot = d.place[Dolls.FOOT]; val to = d.view * ((sh + w) * .5f); val from = d.view * w; d.pull(Doll.Grip.WRIST_L, to.x - from.x, to.y - from.y)
        val now = d.view * d.place[Dolls.HAND]; assertEquals(n, to.x, now.x, .12f); assertEquals(n, to.y, now.y, .12f); assertEquals(0f, dist(foot, d.place[Dolls.FOOT]), 0f); assertEquals(-1, d.stance)
        // pushing the hips down bends the knees; both feet stay where they are and keep their direction
        d.take(0); val l = d.place[Dolls.FOOT]; val q = d.world[Dolls.FOOT]; val r0 = d.place[Dolls.FOOT + Dolls.RIGHT]; val by = d.view.inverse * V3(.2f, -2f, 0f); assertNotNull(d.pull(Doll.Grip.PELVIS, .2f, -2f))
        assertEquals(n, 0f, dist(l - by, d.place[Dolls.FOOT]), .02f); assertEquals(n, 0f, dist(r0 - by, d.place[Dolls.FOOT + Dolls.RIGHT]), .02f); val z = V3(0f, 0f, 1f); assertEquals(0f, dist(q * z, d.world[Dolls.FOOT] * z), .01f)
        assertTrue("knees go forward", d.place[Dolls.SHIN].z > d.place[Dolls.FOOT].z)
        // the head comes along with the chest, and turning keeps things in place
        val e = at(Doll.Grip.HEAD); d.pull(Doll.Grip.CHEST, 1f, 0f); assertTrue(hypot(at(Doll.Grip.HEAD).x - e.x, at(Doll.Grip.HEAD).y - e.y) > 20); val k = d.place[Dolls.HAND]; val o = d.place[Dolls.ARM]; d.twist(Doll.Grip.ELBOW_L, 1f); assertEquals(0f, dist(k, d.place[Dolls.HAND]), .02f); assertEquals(0f, dist(o, d.place[Dolls.ARM]), .3f)
    }

    @Test fun figureIsKeptAndMirrored() = all { d, n ->
        d.pull(Doll.Grip.WRIST_R, 1f, 1f); d.twist(Doll.Grip.HEAD, .4f); d.shape(1, 2); d.yaw = .7f
        val b = Doll().apply { fromJson(org.json.JSONObject(d.toJson().toString())) }; assertEquals(d.male, b.male); assertEquals(2, b.hands[1]); for (i in 0 until Dolls.COUNT) assertEquals(n, 0f, dist(d.place[i], b.place[i]), .001f)
        d.mirror(); assertEquals(2, d.hands[0]); assertEquals(-.7f, d.yaw, 0f); val x = b.place[Dolls.HAND + Dolls.RIGHT]; val y = d.place[Dolls.HAND]; assertEquals(n, 0f, dist(V3(-x.x, x.y, x.z), y), .01f)
        d.mirror(); for (i in 0 until Dolls.COUNT) assertEquals(n, 0f, dist(d.place[i], b.place[i]), .01f)
        val c = d.copy(); assertEquals(0f, dist(c.place[Dolls.HEAD], d.place[Dolls.HEAD]), 0f); val p = d.place[Dolls.FOOT]; d.become(!d.male); assertNotEquals(0f, dist(p, d.place[Dolls.FOOT]), 1e-4f)
    }

    @Test fun figureIsDrawnAsCleanLines() {
        val pen = Contour()
        all { d, n ->
            val s = pen.draw(d, 20f, 0f, 0f, 0f, null, 2f)!!; assertTrue(s.whole); val b = Bitmap.createBitmap(s.lines.width, s.lines.height, Bitmap.Config.ARGB_8888); Canvas(b).drawBitmap(s.lines, 0f, 0f, Paint().apply { color = 0xFF000000.toInt() })
            val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height); val dark = px.count { it ushr 24 > 120 }; assertTrue("$n $dark", dark in 1500..9000); assertTrue("$n is filled in", dark < px.size * .2f)
            // nothing is cut off at the edges, and the frame for the little pictures fits
            for (x in 0 until b.width) assertTrue(n, px[x] ushr 24 == 0 && px[px.size - 1 - x] ushr 24 == 0); for (y in 0 until b.height) assertTrue(n, px[y * b.width] ushr 24 == 0)
            val f = pen.around(d); assertTrue(n, f.width() in 2f..20f && f.height() in 3f..25f)
        }
        // a small part of a huge figure, and something that is not there at all
        val d = Doll().apply { take(0) }; val part = pen.draw(d, 900f, 200f, 300f, 20f, RectF(0f, 0f, 500f, 700f), 5f, true, 2f)!!; assertFalse(part.whole); assertTrue(part.lines.width * part.size in 480f..520f); assertNull(pen.draw(d, 20f, 5000f, 0f, 0f, RectF(0f, 0f, 500f, 500f), 2f))
        val huge = pen.draw(d, 4000f, 0f, 0f, 0f, null, 200f, true, 2f)!!; assertTrue(huge.lines.width.toLong() * huge.lines.height < 9_000_000); assertTrue(huge.lines.height * huge.size > 60_000)
    }

    @Test fun figureCanHaveAnotherBuild() {
        Dolls.load(RuntimeEnvironment.getApplication()); val pen = Contour(); val r = java.util.Random(2)
        for (man in listOf(false, true)) {
            fun doll(b: Build, pose: Int = 34) = Doll().apply { male = man; build = b; take(pose); yaw = 0f; pitch = 0f }
            fun tall(b: Build) = pen.around(doll(b)).height()
            fun wide(b: Build, at: Int): Float { val d = doll(b); val y = d.body.joint[at].y; val v = d.body.parts.first { it.kind == 1 }.v; var w = 0f; for (i in v.indices step 3) if (kotlin.math.abs(v[i + 1] - y) < .4f) w = maxOf(w, v[i]); return w }
            fun leg(b: Build): Float { val d = doll(b); return d.place[Dolls.THIGH].y - d.place[Dolls.FOOT].y }
            fun head(b: Build) = doll(b).body.parts.first { it.kind == 3 }.v.let { v -> val y = v.indices.filter { it % 3 == 1 }.map { v[it] }; y.max() - y.min() }
            val p = Build(); assertTrue(p.plain); assertSame(Dolls.bodies[if (man) 1 else 0], doll(p).body)
            // each does what it says, a little, both ways, and leaves the rest alone
            assertTrue(tall(Build(height = 1f)) / tall(p) in 1.04f..1.12f); assertTrue(tall(Build(height = -1f)) / tall(p) in .88f..0.96f)
            assertTrue(leg(Build(legs = 1f)) / leg(p) in 1.10f..1.16f); assertTrue(leg(Build(legs = -1f)) / leg(p) in .84f..0.90f); assertEquals(head(p), head(Build(legs = 1f)), .01f)
            assertTrue(head(Build(head = 1f)) / head(p) in 1.12f..1.20f); assertTrue(head(Build(head = -1f)) / head(p) in .80f..0.88f); assertEquals(leg(p), leg(Build(head = 1f)), .001f)
            assertTrue(wide(Build(fat = 1f), Dolls.BELLY) > wide(p, Dolls.BELLY) * 1.05f); assertTrue(wide(Build(fat = -1f), Dolls.BELLY) < wide(p, Dolls.BELLY) * .99f); 
            fun arm(b: Build): Float { val d = doll(b).body; val o = d.joint[Dolls.ARM]; val u = (d.joint[Dolls.FORE] - o).unit; val v = d.parts.first { it.seg == Dolls.ARM && it.kind == 0 }.v; var sum = 0f; for (i in v.indices step 3) { val q = V3(v[i], v[i + 1], v[i + 2]) - o; sum += (q - u * (q dot u)).length }; return sum / (v.size / 3) }
            assertTrue("${arm(Build(muscle = -1f))} ${arm(p)} ${arm(Build(muscle = 1f))}", arm(Build(muscle = 1f)) > arm(p) * 1.02f && arm(Build(muscle = -1f)) < arm(p))
            // any mix stays a clean drawing in any pose: no holes in it, no stray points
            repeat(40) {
                val b = Build(r.nextFloat() * 2 - 1, r.nextFloat() * 2 - 1, r.nextFloat() * 2 - 1, r.nextFloat() * 2 - 1, r.nextFloat() * 2 - 1); val d = doll(b, it % 35); val s = pen.draw(d, 14f, 0f, 0f, 0f, null, 1.5f)!!
                val px = java.nio.ByteBuffer.allocate(s.lines.byteCount); s.lines.copyPixelsToBuffer(px); val w = s.lines.width; val h = s.lines.height; val step = s.lines.rowBytes
                for (x in 0 until w) assertTrue("$b $it", px.get(x).toInt() == 0 && px.get((h - 1) * step + x).toInt() == 0); for (y in 0 until h) assertTrue("$b $it", px.get(y * step).toInt() == 0 && px.get(y * step + w - 1).toInt() == 0)
                for ((q, o) in d.body.parts.zip(Dolls.bodies[if (man) 1 else 0].parts)) for (i in q.v.indices) assertTrue(!q.v[i].isNaN() && kotlin.math.abs(q.v[i] - o.v[i]) < 3f)
                val c = Doll().apply { fromJson(org.json.JSONObject(d.toJson().toString())) }; assertEquals(0f, dist(c.place[Dolls.FOOT], d.place[Dolls.FOOT]), .001f); assertEquals(b.fat, c.build.fat, 1e-4f)
                // it can still be pulled about, and pulling keeps its lengths
                val a = dist(d.place[Dolls.SHIN], d.place[Dolls.FOOT]); d.pull(Doll.Grip.ANKLE_L, 1f, 1f); d.pull(Doll.Grip.WRIST_R, 1f, 1f); assertEquals(a, dist(d.place[Dolls.SHIN], d.place[Dolls.FOOT]), .01f); assertEquals(b, d.build)
            }
        }
        // it keeps standing where it stands
        val q = Pose().apply { solid = true; doll.take(0); cx = 100f; cy = 200f; angle = 20f; scale = .5f }; fun foot() = listOf(Dolls.FOOT, Dolls.FOOT + Dolls.RIGHT).map { q.doll.seen(q.doll.place[it], q.unit, q.cx, q.cy, q.angle) }
        val f = foot(); q.reshape(Build(height = 1f, legs = 1f), -20f); val g = foot(); assertTrue(f.zip(g).any { (a, b) -> hypot(a.x - b.x, a.y - b.y) < .01f }); assertNotEquals(200f, q.cy, 5f)
    }
}
