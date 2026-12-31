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

/** Two pens in one stroke. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MorphTest {
    private val out = File(System.getProperty("java.io.tmpdir"), "drawshots").apply { mkdirs() }
    private fun save(b: Bitmap, n: String) = File(out, n).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun doc() = Document(File(RuntimeEnvironment.getApplication().filesDir, "t" + System.nanoTime()), "t").apply { layers.add(newLayer()) }
    private fun picture(d: Document, w: Int, h: Int, bare: Boolean = false) = Render.region(d, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, bare)
    private fun pen(id: String) = Brush.all(2f).first { it.id == id }.apply { reset(2f) }
    private fun Brush.with(id: String, much: Float, wide: Float = 1f, set: Brush.() -> Unit = {}) = apply { mate = Mate.with(pen(id).apply(set), much, wide) }
    private fun Bitmap.px() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    private fun stroke(e: StrokeEngine, d: Document, b: Brush, color: Int, w: Int, h: Int, every: Int = 3, erase: Boolean = false, turns: List<Turn> = Turn.NONE): Edit? {
        e.begin(d.activeLayer, b, color, erase, turns); val n = 80
        for (k in 0..n) { val u = k / n.toFloat(); e.point(w * (.12f + .76f * u), h * (.5f - .2f * sin(u * 6.28f)), .25f + .75f * sin(u * 3.1416f), 0f); if (every > 0 && k % every == 0) e.flush() }
        return e.end()
    }

    @Before fun tips() { Stamps.open = { RuntimeEnvironment.getApplication().assets.open(it) } }

    @Test fun mixesOnOneSheet() {
        val w = 430; val h = 230; val firsts = listOf("leaves" to 0xFF2E7D4F, "round" to 0xFF1B6CA8, "oil" to 0xFFC8553D, "grass" to 0xFF3E7C2E)
        val seconds = listOf<Pair<String, Brush.() -> Unit>>("" to {}, "smudge" to {}, "k_blender" to {}, "k_wetbristle" to {}, "blur" to {}, "warp" to {}, "warp" to { amount = .75f }, "k_filter" to { filter = Filtering(Fx.HALFTONE) }, "enhance" to { form = 0 },
            "crayon" to {}, "oil" to {}, "bristle" to {}, "leaves" to {}, "scatter" to {}, "concrete" to {}, "crinkle" to {}, "k_hatch" to {}, "water" to {}, "cloud" to {}, "palm" to {})
        for (much in listOf(.35f, .7f, 1f)) {
            val sheet = Bitmap.createBitmap(firsts.size * w, seconds.size * h, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); c.drawColor(-1); val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f }
            seconds.forEachIndexed { j, (id, set) -> firsts.forEachIndexed { i, (a, color) ->
                val d = doc(); val b = pen(a); b.size = if (a == "round") 60f else 110f; if (id.isNotEmpty() && Brush.all(1f).none { it.id == id }) return@forEachIndexed
                if (id.isNotEmpty()) b.with(id, much, 1f, set); val from = System.nanoTime(); val edit = stroke(StrokeEngine(d), d, b, color.toInt(), w, h); val ms = (System.nanoTime() - from) / 1e6; assertNotNull("$a + $id", edit)
                if (much == .7f) println("%-8s + %-14s %.0f ms".format(a, id, ms))
                c.drawBitmap(picture(d, w, h), (i * w).toFloat(), (j * h).toFloat(), null); c.drawText("$a + $id", i * w + 8f, j * h + 22f, t)
            } }
            save(sheet, "morph-${(much * 100).toInt()}.png")
        }
    }

    private fun off(a: Bitmap, b: Bitmap): Pair<Int, Double> { val x = a.px(); val y = b.px(); var most = 0; var sum = 0.0; for (i in x.indices) { val q = Px.diff(x[i], y[i]); most = max(most, q); sum += q }; return most to sum / x.size }

    /** However often the screen asks for the stroke in between, the picture in the end is the same. */
    @Test fun lookingDoesNotChangeIt() {
        val w = 900; val h = 420
        for ((id, form) in listOf("crayon" to 0f, "oil" to 0f, "leaves" to 0f, "blur" to 0f, "k_filter" to 0f, "enhance" to 0f, "warp" to 0f, "warp" to .75f, "smudge" to 1f, "k_blender" to 1f)) for (first in listOf("leaves", "oil")) {
            fun run(every: Int): Bitmap { val d = doc(); val b = pen(first); b.size = 150f; b.with(id, .6f) { if (id == "warp") amount = form; if (id == "k_filter") filter = Filtering(Fx.WAVE) }; assertNotNull(stroke(StrokeEngine(d), d, b, 0xFF2E7D4F.toInt(), w, h, every)); return picture(d, w, h) }
            val still = run(0); val seen = run(1); val (most, mean) = off(still, seen); println("%-7s + %-10s most %d, mean %.3f".format(first, id, most, mean))
            val drags = id == "smudge" || id == "k_blender"; assertTrue("$first + $id: $most $mean", if (drags) mean < 1.6 else most <= 3); if (drags) { save(still, "morph-still-$first-$id.png"); save(seen, "morph-seen-$first-$id.png") }
        }
    }

    /** One step back brings everything back, a stroke that is given up leaves nothing, and nothing gets outside of a selection. */
    @Test fun undoSelectionAndOutline() {
        val w = 600; val h = 400
        fun ground(d: Document) = Render.stamp(d, d.activeLayer, Matrix(), RectF(0f, 0f, 600f, 400f)) { c -> c.drawRect(60f, 60f, 330f, 340f, Paint().apply { color = 0xFFFFD166.toInt() }) }
        for (id in listOf("smudge", "blur", "warp", "crayon", "k_filter")) {
            val d = doc(); ground(d); val was = picture(d, w, h).px(); val b = pen("leaves"); b.size = 160f; b.with(id, .7f); val e = StrokeEngine(d)
            val edit = stroke(e, d, b, 0xFF2E7D4F.toInt(), w, h)!!; assertFalse(e.active); d.history.push(edit); val now = picture(d, w, h).px(); assertFalse(id, was.contentEquals(now))
            // the yellow ground is still there, neither smeared nor bent
            assertEquals(id, 0xFFFFD166.toInt(), now[70 * w + 70]); d.history.undo(); assertArrayEquals(id, was, picture(d, w, h).px()); d.history.redo(); assertArrayEquals(id, now, picture(d, w, h).px()); d.history.undo()
            e.begin(d.activeLayer, b, Color.RED); for (k in 0..20) { e.point(80f + 20 * k, 200f, 1f, 0f); e.flush() }; e.cancel(); assertArrayEquals("$id given up", was, picture(d, w, h).px())
            // colors only
            d.activeLayer.alphaLock = true; stroke(e, d, b, 0xFF2E7D4F.toInt(), w, h); val bare = picture(d, w, h, true).px(); d.activeLayer.alphaLock = false; assertEquals(id, 0, bare[200 * w + 420] ushr 24); assertEquals(id, 255, bare[200 * w + 200] ushr 24); assertTrue(id, (0 until w * h).any { bare[it] ushr 24 == 255 && Px.diff(bare[it], 0xFFFFD166.toInt()) > 40 })
            // inside of a selection only
            val s = doc(); s.selection = Selection.of(Path().apply { addRect(150f, 0f, 400f, 400f, Path.Direction.CW) }); stroke(StrokeEngine(s), s, b, 0xFF2E7D4F.toInt(), w, h); val held = picture(s, w, h, true).px()
            for (y in 0 until h) for (x in 0 until w) if (x < 149 || x > 401) assertEquals("$id $x $y", 0, held[y * w + x]); assertTrue(id, held.any { it != 0 })
        }
        // as an eraser the mix takes paint away
        val d = doc(); ground(d); assertNotNull(stroke(StrokeEngine(d), d, pen("round").apply { size = 90f }.with("smudge", .5f), Color.BLACK, w, h, erase = true)); val p = picture(d, w, h, true).px(); assertEquals(0, p[(400 * .5f - 400 * .2f * sin(.2f * 6.28f) / 1f).toInt() * w + (600 * (.12f + .76f * .2f)).toInt()] ushr 24)
    }

    /** All the ways a pen can lie on the paint below. */
    @Test fun blendsAndCopies() {
        val w = 430; val h = 230; val sheet = Bitmap.createBitmap(4 * w, 3 * h, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); c.drawColor(-1); val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f }
        PenBlend.entries.forEachIndexed { i, m ->
            // with a second pen that does nothing the result is that of the first alone
            fun run(mix: Boolean): Bitmap { val d = doc(); Render.stamp(d, d.activeLayer, Matrix(), RectF(0f, 0f, 430f, 230f)) { q -> q.drawRect(0f, 60f, 215f, 180f, Paint().apply { color = 0xFFE8A33D.toInt() }); q.drawRect(215f, 60f, 330f, 180f, Paint().apply { color = 0x805060D0.toInt() }) }
                val b = pen("round"); b.size = 70f; b.opacity = .8f; b.blend = m; if (mix) b.with("enhance", 0f); stroke(StrokeEngine(d), d, b, 0xFF1B8C6C.toInt(), w, h); return picture(d, w, h) }
            val (most, _) = off(run(false), run(true)); assertTrue("$m $most", most <= 4); c.drawBitmap(run(true), (i % 4 * w).toFloat(), (i / 4 * h).toFloat(), null); c.drawText(m.label, i % 4 * w + 8f, i / 4 * h + 22f, t)
        }
        val s = Symmetry().apply { mode = Symmetry.Mode.QUARTERS; x = 215f; y = 115f }; listOf("smudge", "warp").forEachIndexed { i, id -> val d = doc(); val b = pen("leaves"); b.size = 60f; b.with(id, .7f); stroke(StrokeEngine(d), d, b, 0xFF2E7D4F.toInt(), w, h, turns = s.turns()); c.drawBitmap(picture(d, w, h), ((2 + i) * w).toFloat(), 2f * h, null) }
        save(sheet, "morph-blends.png")
    }

    /** The mix belongs to the pen: it is saved with it and goes with a preset. */
    @Test fun staysWithThePen() {
        val b = pen("leaves").with("warp", .45f, 1.5f) { amount = .75f }; val o = org.json.JSONObject(b.toJson().toString()); val q = pen("leaves"); q.fromJson(o)
        val m = q.mate!!; assertEquals("warp", m.pen.id); assertEquals(.45f, m.much, 1e-4f); assertEquals(1.5f, m.wide, 1e-4f); assertEquals(.75f, m.pen.amount, 1e-4f); assertNull(m.pen.mate)
        val t = q.twin(); t.mate!!.much = .1f; t.size = 3f; assertEquals(.45f, m.much, 1e-4f); assertNotEquals(3f, q.size); assertEquals(q.stamp, t.stamp); q.fromJson(pen("leaves").toJson()); assertNull(q.mate); t.reset(2f); assertNull(t.mate)
        // what changes paint or takes it away is never the first one, and an unknown pen is left out
        assertFalse(pen("smudge").mixes); assertFalse(pen("eraser").mixes); assertFalse(pen("mirror").joins); o.getJSONObject("mate").put("id", "gone"); q.fromJson(o); assertNull(q.mate)
        val d = doc(); val e = StrokeEngine(d); e.begin(d.activeLayer, pen("smudge").with("leaves", 1f), Color.RED); e.point(5f, 5f, 1f, 0f); e.point(50f, 5f, 1f, 0f); assertNull(e.end())
    }

    /** Every pen together with several others, wide and quick, and a mere touch. */
    @Test fun everyPairWorks() {
        val all = Brush.all(2f).onEach { it.reset(2f) }; val slow = ArrayList<Pair<Double, String>>()
        for (a in all.filter { it.mixes }) for (m in listOf("smudge", "blur", "warp", "crayon")) {
            val d = doc(); a.mate = Mate.with(pen(m), .8f, 1.3f); val e = StrokeEngine(d); val from = System.nanoTime(); stroke(e, d, a, 0xFF2E7D4F.toInt(), 700, 400, 4); slow.add((System.nanoTime() - from) / 1e6 to "${a.id} + $m")
            e.begin(d.activeLayer, a, Color.BLUE); e.point(300f, 200f, .7f, 0f); e.flush(); e.end()
        }
        for (m in all.filter { it.joins }) { val d = doc(); val a = pen("round"); a.size = 80f; a.mate = Mate.with(m, .8f); val from = System.nanoTime(); stroke(StrokeEngine(d), d, a, 0xFF2E7D4F.toInt(), 700, 400, 4); slow.add((System.nanoTime() - from) / 1e6 to "round + ${m.id}") }
        slow.sortByDescending { it.first }; println("slowest: " + slow.take(8).joinToString { "%s %.0f ms".format(it.second, it.first) })
        for (m in listOf("smudge", "blur", "warp", "oil")) { val d = doc(); val a = pen("leaves"); a.size = 900f; a.mate = Mate.with(pen(m), .8f); val e = StrokeEngine(d); e.begin(d.activeLayer, a, Color.GREEN); var worst = 0.0; for (k in 0..60) { e.point(300f + 40 * k, 700f + 200 * sin(k / 9f), .8f, 0f); val t = System.nanoTime(); e.flush(); worst = max(worst, (System.nanoTime() - t) / 1e6) }; val t = System.nanoTime(); assertNotNull(e.end()); println("900 px leaves + %s: worst frame %.0f ms, end %.0f ms, %d tiles".format(m, worst, (System.nanoTime() - t) / 1e6, d.activeLayer.tiles.size)) }
    }
}
