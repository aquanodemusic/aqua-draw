package com.wavecurve.draw

import android.graphics.*
import com.wavecurve.draw.engine.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.*

/** Watercolor that runs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PuddleTest {
    @Before fun tips() { Stamps.open = { RuntimeEnvironment.getApplication().assets.open(it) } }
    private val out = File(System.getProperty("java.io.tmpdir"), "drawshots").apply { mkdirs() }
    private fun save(b: Bitmap, n: String) = File(out, n).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun doc() = Document(File(RuntimeEnvironment.getApplication().filesDir, "t" + System.nanoTime()), "t").apply { layers.add(newLayer()) }
    private fun picture(d: Document, w: Int, h: Int, bare: Boolean = false) = Render.region(d, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, bare)
    private fun pen(size: Float, flow: Float = .5f, all: Boolean = true) = Brush.all(2f).first { it.id == "flow" }.apply { reset(2f); this.size = size; amount = flow; form = if (all) 0 else 1 }
    private fun Bitmap.px() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    /** Paints and records a stroke, and lets it dry. */
    private fun StrokeEngine.stroke(d: Document, b: Brush, color: Long, n: Int = 60, turns: List<Turn> = Turn.NONE, at: (Float) -> FloatArray): Edit? {
        begin(d.activeLayer, b, color.toInt(), false, turns); for (k in 0..n) { val q = at(k / n.toFloat()); point(q[0], q[1], q[2], 0f) }; val e = end(); if (e != null) d.history.push(e); settled(); return e
    }

    @Test fun puddles() {
        val w = 520; val h = 360; val sheet = Bitmap.createBitmap(4 * w, 5 * h, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); c.drawColor(-1); val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f }; var i = 0
        fun show(name: String, f: (Document, StrokeEngine) -> Unit) { val d = doc(); val e = StrokeEngine(d); val from = System.nanoTime(); f(d, e); println("%-22s %.0f ms".format(name, (System.nanoTime() - from) / 1e6)); c.drawBitmap(picture(d, w, h), (i % 4 * w).toFloat(), (i / 4 * h).toFloat(), null); c.drawText(name, i % 4 * w + 8f, i / 4 * h + 22f, t); i++ }
        fun wave(u: Float) = floatArrayOf(60 + 400 * u, 180 - 70 * sin(u * 6.28f), .3f + .7f * sin(u * 3.14f))
        fun across(u: Float) = floatArrayOf(90 + 340 * u, 60 + 240 * u, .9f)
        fun shapes(d: Document) = Render.stamp(d, d.activeLayer, Matrix(), RectF(0f, 0f, 520f, 360f)) { q -> val p = Paint(Paint.ANTI_ALIAS_FLAG); p.color = 0xFFF2C230.toInt(); q.drawCircle(160f, 180f, 80f, p); p.color = 0xFFD8434E.toInt(); q.drawRect(290f, 90f, 440f, 270f, p); p.color = 0xFF14213D.toInt(); p.textSize = 90f; q.drawText("Aqua", 150f, 330f, p) }
        for (f in listOf(0f, .5f, 1f)) show("flow $f") { d, e -> e.stroke(d, pen(80f, f), 0xFF1B6CA8, at = ::wave) }
        show("small pen") { d, e -> e.stroke(d, pen(26f), 0xFF1B6CA8, at = ::wave) }
        for (f in listOf(0f, .5f, 1f)) show("blue, then yellow $f") { d, e -> e.stroke(d, pen(80f, f), 0xFF1B6CA8, at = ::wave); e.stroke(d, pen(70f, f), 0xFFF2C230, at = ::across) }
        show("red beside blue") { d, e -> for ((y, k) in listOf(120f to 0xFF1B6CA8, 185f to 0xFFD8434E, 250f to 0xFFF2C230)) e.stroke(d, pen(80f, .7f), k) { u -> floatArrayOf(70 + 380 * u, y + 8 * sin(u * 9), .8f) } }
        for (f in listOf(.2f, .5f, 1f)) show("over shapes $f") { d, e -> shapes(d); e.stroke(d, pen(80f, f), 0xFF1B6CA8, at = ::wave) }
        show("only wet paint") { d, e -> shapes(d); e.stroke(d, pen(80f, .7f, false), 0xFF1B6CA8, at = ::wave); e.stroke(d, pen(70f, .7f, false), 0xFF2E8B57, at = ::across) }
        show("clear water") { d, e -> shapes(d); val b = pen(90f, .8f); b.opacity = .02f; e.stroke(d, b, 0xFF1B6CA8, at = ::wave) }
        show("white and pale on dark") { d, e -> Render.stamp(d, d.activeLayer, Matrix(), RectF(0f, 0f, 520f, 360f)) { q -> q.drawColor(0xFF14213D.toInt()) }; e.stroke(d, pen(80f, .5f, false), 0xFFFFFFFF, at = ::wave); e.stroke(d, pen(70f, .5f, false), 0xFFFFD9E8, at = ::across) }
        show("wide pen") { d, e -> e.stroke(d, pen(220f), 0xFF2E7D4F) { u -> floatArrayOf(150 + 220 * u, 180f, .8f) } }
        show("dots") { d, e -> val r = java.util.Random(4); for (k in 0..11) { val x = 60 + 400 * r.nextFloat(); val y = 50 + 260 * r.nextFloat(); e.stroke(d, pen(60f + 60 * r.nextFloat(), .8f), longArrayOf(0xFF1B6CA8, 0xFFD8434E, 0xFFF2C230, 0xFF7E57C2)[k % 4], 1) { floatArrayOf(x, y, .9f) } } }
        show("marker line below") { d, e -> val m = Brush.all(2f).first { it.id == "ballpoint" }.apply { reset(2f); size = 9f }; for (y in listOf(90f, 150f, 210f, 270f)) { val q = StrokeEngine(d); q.begin(d.activeLayer, m, 0xFF7B1FA2.toInt()); q.point(60f, y, 1f, 0f); q.point(260f, y + 20, 1f, 0f); q.point(460f, y, 1f, 0f); q.end()?.let { d.history.push(it) } }; e.stroke(d, pen(90f, .8f), 0xFF26A69A, at = ::across) }
        save(sheet, "puddles.png")
    }

    /** Other pens whose paint runs, first each of them alone, then at three strengths, over shapes. */
    @Test fun otherPensRun() {
        val w = 430; val h = 230; val pens = listOf("leaves" to 0xFF2E7D4F, "oil" to 0xFFC8553D, "ballpoint" to 0xFF1B3A6B, "pencil" to 0xFF333333, "grass" to 0xFF3E7C2E, "k_charcoal" to 0xFF2B2B2B, "marker" to 0xFF1B6CA8, "scatter" to 0xFFD8434E, "k_hatch" to 0xFF1B3A6B, "palm" to 0xFF2E7D4F)
        val sheet = Bitmap.createBitmap(5 * w, pens.size * h, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); c.drawColor(-1); val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f }
        pens.forEachIndexed { j, (id, color) -> listOf(0f, .2f, .5f, 1f, -.5f).forEachIndexed { i, r ->
            val d = doc(); if (r < 0) Render.stamp(d, d.activeLayer, Matrix(), RectF(0f, 0f, 430f, 230f)) { q -> q.drawCircle(140f, 115f, 70f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = 0xFFF2C230.toInt() }); q.drawRect(240f, 60f, 340f, 180f, Paint().apply { this.color = 0xFF7EC8E3.toInt() }) }
            val b = Brush.all(2f).first { it.id == id }.apply { reset(2f); size = if (id == "ballpoint" || id == "pencil") 12f else if (id == "marker") 40f else 90f; runs = abs(r) }; val from = System.nanoTime()
            assertNotNull("$id $r", StrokeEngine(d).stroke(d, b, color, 60) { u -> floatArrayOf(50 + 330 * u, 115 - 45 * sin(u * 6.28f), .3f + .7f * sin(u * 3.14f)) }); if (r > 0) println("%s %.1f: %.0f ms".format(id, r, (System.nanoTime() - from) / 1e6))
            c.drawBitmap(picture(d, w, h), (i * w).toFloat(), (j * h).toFloat(), null); c.drawText("$id $r", i * w + 8f, j * h + 22f, t) } }
        save(sheet, "puddles-pens.png")
    }

    /** From a calm outline to a ragged one. */
    @Test fun edges() {
        val w = 430; val h = 230; val sheet = Bitmap.createBitmap(4 * w, 2 * h, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); c.drawColor(-1); val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f }; val rims = ArrayList<Int>()
        listOf(.4f, .9f).forEachIndexed { j, f -> listOf(0f, .1f, .4f, 1f).forEachIndexed { i, q -> val d = doc(); val b = pen(80f, f); b.frill = q; StrokeEngine(d).stroke(d, b, 0xFF1B6CA8) { u -> floatArrayOf(60 + 310 * u, 115f - 30 * sin(u * 6.28f), .9f) }; val p = picture(d, w, h)
            c.drawBitmap(p, (i * w).toFloat(), (j * h).toFloat(), null); c.drawText("edge $q", i * w + 8f, j * h + 22f, t); val x = p.px(); var n = 0; for (y in 1 until h) for (k in 1 until w) { val on = Color.red(x[y * w + k]) < 225; if (on != Color.red(x[y * w + k - 1]) < 225 || on != Color.red(x[(y - 1) * w + k]) < 225) n++ }; if (j == 0) rims.add(n) } }
        save(sheet, "puddles-edges.png"); println("length of the outline: $rims"); val last = sheet.px(); assertEquals("nothing overflows", 0, (0 until h).count { y -> Color.blue(last[(h + y) * sheet.width + 3 * w + w / 2]) < 60 }); assertTrue("$rims", rims[0] < rims[2] && rims[1] < rims[3])
    }

    /** From smooth water to rough paper. A new grain must not change what has been painted with another one. */
    @Test fun grain() {
        val w = 430; val h = 230; val sheet = Bitmap.createBitmap(4 * w, 2 * h, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); c.drawColor(-1); val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f }; val rough = ArrayList<Float>()
        listOf("flow", "oil").forEachIndexed { j, id -> listOf(0f to 1f, Brush.GRIT to 1f, .7f to 1f, 1f to 3f).forEachIndexed { i, (g, z) -> val d = doc(); val b = Brush.all(2f).first { it.id == id }.apply { reset(2f); size = 90f; if (id != "flow") runs = .6f; grit = g; gritSize = z }; StrokeEngine(d).stroke(d, b, 0xFF1B6CA8) { u -> floatArrayOf(60 + 310 * u, 115f - 30 * sin(u * 6.28f), .9f) }; val p = picture(d, w, h)
            c.drawBitmap(p, (i * w).toFloat(), (j * h).toFloat(), null); c.drawText("$id grain $g, size $z", i * w + 8f, j * h + 22f, t); val x = p.px(); var sum = 0f; for (y in 100..130) for (k in 180..240) sum += abs(Color.red(x[y * w + k]) - Color.red(x[y * w + k + 1])); if (j == 0) rough.add(sum / 1891) } }
        save(sheet, "puddles-grain.png"); println("from pixel to pixel: $rough"); assertTrue("$rough", rough[0] < .5f && rough[1] > rough[0] * 3 && rough[2] > rough[1] * 1.5f)
        val d = doc(); val e = StrokeEngine(d); e.stroke(d, pen(60f, .3f), 0xFF1B6CA8) { u -> floatArrayOf(30 + 180 * u, 40f, .9f) }; val was = picture(d, w, h).px(); e.stroke(d, pen(60f, .3f).apply { grit = 1f }, 0xFFD8434E) { u -> floatArrayOf(30 + 180 * u, 190f, .9f) }; val now = picture(d, w, h).px(); for (y in 0..90) for (x in 0 until w) assertEquals("$x $y", was[y * w + x], now[y * w + x])
    }

    /** The paper is made of tiles, and nothing may show where they meet. */
    @Test fun noSeams() {
        val w = 1400; val h = 1000
        for ((id, live) in listOf("flow" to false, "flow" to true, "round" to true)) {
            val d = doc(); val b = Brush.all(2f).first { it.id == id }.apply { reset(2f); size = 450f; if (id == "flow") amount = .8f else runs = .8f; grit = 0f }; val e = StrokeEngine(d).apply { patient = live }
            for ((j, color) in listOf(0xFF1B6CA8, 0xFFD8434E).withIndex()) { e.begin(d.activeLayer, b, color.toInt()); for (k in 0..40) { e.point(330f + 18 * k, 340f + 130 * j + 40 * sin(k / 5f), .9f, 0f); if (live) { Thread.sleep(8); e.flush() } }; e.lift(); if (live) repeat(150) { Thread.sleep(5); e.flush() }; assertNotNull(e.end()?.also { x -> d.history.push(x) }); e.settled() }
            val x = picture(d, w, h).px(); fun v(i: Int) = Color.red(x[i]) + Color.green(x[i]) + Color.blue(x[i])
            // second differences across: what is left when light and shade change smoothly
            fun bend(at: (Int) -> Boolean, step: Int): Float { var sum = 0f; var n = 0; for (y in 200 until 620) for (k in 300 until 1000) { if (!at(if (step == 1) k else y)) continue; val i = y * w + k; sum += abs(v(i - 2 * step) - v(i - step) - v(i) + v(i + step)); n++ }; return sum / n }
            val here = bend({ it % 256 == 0 }, 1); val else_ = bend({ it % 256 in 60..190 && it % 16 == 0 }, 1); val down = bend({ it % 256 == 0 }, w); val elsewhere = bend({ it % 256 in 60..190 && it % 16 == 0 }, w); println("seams $id $live: $here, else $else_; down $down, else $elsewhere"); assertTrue(here < else_ * 1.5f + .3f); assertTrue(down < elsewhere * 1.5f + .3f); save(picture(d, w, h), "seams-$id-$live.png")
        }
    }

    /** The option belongs to the pen, is off by itself, and goes together with a second pen, undo and an outline. */
    @Test fun runningIsAnOption() {
        for (b in Brush.all(2f)) { b.reset(2f); assertEquals(b.id, b.id == "flow", b.liquid) }
        val w = 600; val h = 400; val b = Brush.all(2f).first { it.id == "leaves" }.apply { reset(2f); size = 120f; runs = .6f; frill = .7f; grit = .8f; gritSize = 2f }; val q = Brush.all(2f).first { it.id == "leaves" }; q.fromJson(org.json.JSONObject(b.toJson().toString())); assertEquals(.6f, q.runs, 1e-4f); assertEquals(.7f, q.frill, 1e-4f); assertEquals(.8f, q.grit, 1e-4f); assertEquals(2f, q.gritSize, 1e-4f); q.reset(2f); assertFalse(q.liquid)
        for (mate in listOf(null, "smudge", "oil")) {
            val d = doc(); ground(d); val was = picture(d, w, h).px(); val e = StrokeEngine(d).apply { patient = true }; b.mate = mate?.let { m -> Mate.with(Brush.all(2f).first { it.id == m }.apply { reset(2f) }, .5f) }
            e.begin(d.activeLayer, b, 0xFF2E7D4F.toInt()); for (k in 0..40) { val p = line(k / 40f); e.point(p[0], p[1], p[2], 0f); e.flush() }; e.lift(); val fresh = picture(d, w, h).px(); assertTrue(e.pending); repeat(80) { Thread.sleep(9); e.flush() }; val later = picture(d, w, h).px(); assertFalse("$mate runs", fresh.contentEquals(later)); val edit = e.end(); assertNotNull(edit); d.history.push(edit!!); e.settled(); val now = picture(d, w, h).px(); d.history.undo(); assertArrayEquals("$mate", was, picture(d, w, h).px()); d.history.redo(); assertArrayEquals(now, picture(d, w, h).px()); d.history.undo()
            e.begin(d.activeLayer, b, Color.RED); for (k in 0..20) { e.point(80f + 20 * k, 200f, 1f, 0f); e.flush() }; e.cancel(); assertArrayEquals("$mate given up", was, picture(d, w, h).px())
            d.selection = Selection.of(Path().apply { addRect(150f, 0f, 400f, 400f, Path.Direction.CW) }); e.begin(d.activeLayer, b, Color.RED); for (k in 0..40) { val p = line(k / 40f); e.point(p[0], p[1], p[2], 0f) }; e.patient = false; assertNotNull(e.end()); val held = picture(d, w, h).px(); for (y in 0 until h) for (x in 0 until w) if (x < 149 || x > 401) assertEquals("$x $y", was[y * w + x], held[y * w + x])
        }
        // paint that is still wet from the first stroke runs into the second, whichever pen brought it
        val d = doc(); val e = StrokeEngine(d); b.mate = null; e.stroke(d, b, 0xFF1B6CA8, at = ::line); val one = picture(d, w, h).px(); e.stroke(d, pen(70f, .8f), 0xFFF2C230) { u -> floatArrayOf(300f, 60 + 280 * u, .9f) }; assertFalse(one.contentEquals(picture(d, w, h).px())); d.history.undo(); assertArrayEquals(one, picture(d, w, h).px())
    }

    private fun ground(d: Document) = Render.stamp(d, d.activeLayer, Matrix(), RectF(0f, 0f, 600f, 400f)) { c -> c.drawRect(60f, 60f, 330f, 340f, Paint().apply { color = 0xFFFFD166.toInt() }) }
    private fun line(u: Float) = floatArrayOf(100 + 400 * u, 200f, .9f)

    @Test fun undoSelectionAndOutline() {
        val w = 600; val h = 400; val d = doc(); ground(d); val was = picture(d, w, h).px(); val e = StrokeEngine(d); val b = pen(80f, .7f)
        e.stroke(d, b, 0xFF1B6CA8, at = ::line); val one = picture(d, w, h).px(); assertFalse(was.contentEquals(one)); assertEquals("far away nothing changes", was[20 * w + 20], one[20 * w + 20])
        // the second stroke wets the first one again, and each is a step of its own
        e.stroke(d, b, 0xFFD8434E) { u -> floatArrayOf(300f, 90 + 220 * u, .9f) }; val two = picture(d, w, h).px(); assertFalse(one.contentEquals(two)); d.history.undo(); assertArrayEquals(one, picture(d, w, h).px()); d.history.undo(); assertArrayEquals(was, picture(d, w, h).px()); d.history.redo(); d.history.redo(); assertArrayEquals(two, picture(d, w, h).px()); d.history.undo(); d.history.undo()
        // given up
        e.begin(d.activeLayer, b, Color.RED); for (k in 0..20) { e.point(80f + 20 * k, 200f, 1f, 0f); e.flush() }; e.cancel(); assertArrayEquals(was, picture(d, w, h).px())
        // colors only
        d.activeLayer.alphaLock = true; e.stroke(d, b, 0xFF1B6CA8, at = ::line); val bare = picture(d, w, h, true).px(); d.activeLayer.alphaLock = false; assertEquals(0, bare[200 * w + 420] ushr 24); assertEquals(255, bare[200 * w + 200] ushr 24); assertNotEquals(0xFFFFD166.toInt(), bare[200 * w + 200]); d.history.undo()
        // inside of a selection only
        d.selection = Selection.of(Path().apply { addRect(150f, 0f, 400f, 400f, Path.Direction.CW) }); e.stroke(d, b, 0xFF1B6CA8, at = ::line); val held = picture(d, w, h).px(); for (y in 0 until h) for (x in 0 until w) if (x < 149 || x > 401) assertEquals("$x $y", was[y * w + x], held[y * w + x]); assertFalse(held.contentEquals(was)); d.selection = null; d.history.undo()
        // as an eraser it takes away
        b.opacity = 1f; e.begin(d.activeLayer, b, 0, true); for (k in 0..20) e.point(80f + 20 * k, 200f, 1f, 0f); assertNotNull(e.end()); assertEquals(0, picture(d, w, h, true).px()[200 * w + 200] ushr 24)
    }

    /** What touches runs together, and what does not stays clean. */
    @Test fun colorsRunTogether() {
        val w = 600; val h = 400; fun below(d: Document, e: StrokeEngine, gap: Float, all: Boolean): IntArray { e.stroke(d, pen(80f, .8f, all), 0xFFD8434E) { u -> floatArrayOf(100 + 400 * u, 140 + gap, .9f) }; return picture(d, w, h).px() }
        fun two(gap: Float, all: Boolean, again: Boolean): Int { val d = doc(); var e = StrokeEngine(d); e.stroke(d, pen(80f, .8f), 0xFF1B6CA8) { u -> floatArrayOf(100 + 400 * u, 140f, .9f) }; if (!again) { d.history.push(LayerOpacity(d.activeLayer, 1f, 1f)); if (!all) e = StrokeEngine(d) }
            val now = below(d, e, gap, all); val o = doc(); val alone = below(o, StrokeEngine(o), gap, all); val from = (140 + gap).toInt(); var n = 0; for (y in from - 5..from + 25) for (x in 150..450) if (Color.red(alone[y * w + x]) - Color.red(now[y * w + x]) > 12) n++; return n }
        val near = two(72f, true, true); val dry = two(72f, true, false); val far = two(200f, true, true); val only = two(72f, false, false); println("blue in the red stroke, below the blue one: in the same puddle $near, dry $dry, far away $far, only wet paint $only")
        assertTrue("$near", near > 1500); assertTrue("$dry", dry > 1500); assertEquals(0, far); assertTrue("$only", only < dry * .25f)
    }

    /** Wide pens, many copies, and how long one picture of the screen takes. */
    @Test fun staysQuick() {
        for ((size, copies) in listOf(80f to 1, 400f to 1, 1500f to 1, 60f to 8)) {
            val d = doc(); val e = StrokeEngine(d).apply { patient = true }; val s = Symmetry().apply { if (copies > 1) { mode = Symmetry.Mode.KALEIDOSCOPE; x = 800f; y = 600f; sectors = copies } }; e.begin(d.activeLayer, pen(size, .8f), 0xFF1B6CA8.toInt(), false, s.turns()); var worst = 0.0; var sum = 0.0; var n = 0
            for (k in 0..240) { if (k <= 60) e.point(200f + 20 * k, 500f + 200 * sin(k / 9f), .8f, 0f); Thread.sleep(4); val t = System.nanoTime(); e.flush(); val ms = (System.nanoTime() - t) / 1e6; worst = max(worst, ms); sum += ms; n++ }
            assertNotNull(e.end()); println("%.0f px, %d copies: %.1f ms on average, %.0f at worst, %d tiles".format(size, copies, sum / n, worst, d.activeLayer.tiles.size))
        }
    }
}
