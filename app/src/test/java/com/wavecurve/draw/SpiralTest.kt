package com.wavecurve.draw

import android.graphics.*
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.wavecurve.draw.engine.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.*

/** Copies inside each other: their geometry, and drawing them with the pen on the real screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-420dpi")
class SpiralTest {
    private lateinit var a: MainActivity; private var now = 0L; private var downAt = 0L
    private val out = File(System.getProperty("java.io.tmpdir"), "drawshots").apply { mkdirs() }
    @Before fun start() { a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); settle(); now = SystemClock.uptimeMillis(); a.canvas.smoother.strength = 0f }
    @After fun stop() { guide = 0 }

    private fun settle(n: Int = 8) = repeat(n) { shadowOf(Looper.getMainLooper()).idleFor(60, TimeUnit.MILLISECONDS); Thread.sleep(15) }
    private fun shot(n: String) { settle(); val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(out, "sp_$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun find(v: View, d: String): View? { if ((v.contentDescription?.toString() == d || (v as? android.widget.TextView)?.text?.toString() == d) && v.isShown) return v; if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), d)?.let { return it }; return null }
    private fun tap(d: String) { (find(a.window.decorView, d) ?: error("no '$d'")).performClick(); settle() }
    private fun send(action: Int, x: Float, y: Float, f: Float = .7f) {
        now += 5; if (action == 0) downAt = now
        val pp = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }); val pc = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = f; size = .1f })
        val e = MotionEvent.obtain(downAt, now, action, 1, pp, pc, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0); a.canvas.dispatchTouchEvent(e); e.recycle()
    }
    private fun move(x0: Float, y0: Float, x1: Float, y1: Float, lift: Boolean = true) { send(0, x0, y0); for (i in 1..12) send(2, x0 + (x1 - x0) * i / 12, y0 + (y1 - y0) * i / 12); if (lift) { send(1, x1, y1); settle(12) } }
    private fun line(f: (Float) -> FloatArray, lift: Boolean = true) { val p = f(0f); send(0, p[0], p[1]); for (i in 1..120) { val q = f(i / 120f); send(2, q[0], q[1], .35f + .5f * sin(i / 120f * 3.14f)) }; if (lift) { val q = f(1f); send(1, q[0], q[1]); settle(12) } }
    private fun spiral(f: Spiral.() -> Unit) = a.doc!!.spiral.apply { fromJson(org.json.JSONObject()); f() }

    @Test fun cornersLieOnTheSidesOfTheCopyBefore() {
        val s = Spiral().apply { form = Spiral.Form.POLYGON; corners = 6; copies = 30; step = .12f }; val o = s.figure(10f, 20f, 210f, 20f); val all = s.all(o); assertEquals(31, all.size)
        for (k in 1 until all.size) for (i in 0 until 6) { val p = all[k - 1]; val j = (i + 1) % 6; val q = all[k]; val dx = p[j * 2] - p[i * 2]; val dy = p[j * 2 + 1] - p[i * 2 + 1]
            val t = hypot(q[i * 2] - p[i * 2], q[i * 2 + 1] - p[i * 2 + 1]) / hypot(dx, dy); assertEquals(.12f, t, .005f); assertEquals(0f, (dx * (q[i * 2 + 1] - p[i * 2 + 1]) - dy * (q[i * 2] - p[i * 2])) / hypot(dx, dy), .05f) }
        s.aims = true; s.x = 90f; s.y = 60f; s.copies = 100; s.step = .3f; val w = com.wavecurve.draw.engine.Outline(s.all(o).last(), true, true); assertEquals(90f, w.cx, 3f); assertEquals(60f, w.cy, 3f)
    }

    @Test fun turnAndSizeAndColors() {
        val s = Spiral().apply { form = Spiral.Form.RECTANGLE; way = Spiral.Way.SPIN; copies = 10; turn = 9f; last = .2f }; val o = s.figure(0f, 0f, 300f, 200f); val all = s.all(o); assertEquals(11, all.size)
        assertEquals(o.size * .2f, Outline.spread(all.last()), .1f); val v = all.last(); val ang = Math.toDegrees(atan2(v[3] - v[1], v[2] - v[0]).toDouble()); assertEquals(90.0, ang, .1)
        fun near(x: Int, y: Int) = (0..2).all { abs((x shr it * 8 and 255) - (y shr it * 8 and 255)) <= 1 }
        for (p in Spiral.PAIRS) { s.first = p[0] or (255 shl 24); s.end = p[1] or (255 shl 24); assertTrue(near(s.first, s.color(0f))); assertTrue(near(s.end, s.color(1f))) }
        s.first = Spiral.PAIRS[0][0]; s.end = Spiral.PAIRS[0][1]; val h = FloatArray(3); Color.colorToHSV(s.color(.5f), h); assertTrue("not gray in the middle", h[1] > .35f)
        val t = Spiral().apply { fromJson(s.toJson()) }; assertEquals(s.toJson().toString(), t.toJson().toString())
        // almost square becomes square, and copies that would be specks are left out
        val q = s.figure(0f, 0f, 300f, 290f); assertEquals(q.pts[2] - q.pts[0], q.pts[5] - q.pts[3], .01f); s.copies = 100; s.last = .02f; s.copies = 100; assertTrue(s.all(s.figure(0f, 0f, 30f, 30f)).size < 100)
    }

    /** The four figures it was asked for, drawn on the screen. */
    @Test fun figures() {
        val d = a.doc!!; d.paper = 0xFF3A3A3A.toInt(); a.useBrush(a.brushes.first { it.id == "liner" }.apply { size = 5f }); val cx = a.canvas.width / 2f; val cy = a.canvas.height / 2f
        val f = listOf<Pair<Spiral.() -> Unit, FloatArray>>(
            Pair({ form = Spiral.Form.RECTANGLE; copies = 40; step = .08f }, floatArrayOf(-480f, -640f, -60f, -220f)),
            Pair({ form = Spiral.Form.POLYGON; corners = 6; copies = 4; way = Spiral.Way.SPIN; turn = 0f; last = .3f; join = true; aims = true; x = a.canvas.toX(cx + 300f, cy - 470f); y = a.canvas.toY(cx + 300f, cy - 470f) }, floatArrayOf(270f, -430f, 270f, -640f)),
            Pair({ form = Spiral.Form.POLYGON; corners = 6; copies = 36; step = .14f }, floatArrayOf(-270f, 200f, -270f, -20f)),
            Pair({ form = Spiral.Form.POLYGON; corners = 11; copies = 12; step = .2f }, floatArrayOf(270f, 200f, 270f, -20f)))
        for ((set, p) in f) { spiral { set(); first = -1; end = 0xFF7DF3F0.toInt() }; val n = d.history.serial; move(cx + p[0], cy + p[1], cx + p[2], cy + p[3]); assertFalse(a.canvas.busy); assertEquals("one step", n + 1, d.history.serial) }
        shot("figures"); repeat(4) { a.undo() }; assertEquals(0, d.layers.sumOf { l -> l.tiles.size })
    }

    @Test fun colorsRunFromFirstToLast() {
        val d = a.doc!!; a.useBrush(a.brushes.first { it.id == "liner" }.apply { size = 8f }); val cx = a.canvas.width / 2f; val cy = a.canvas.height / 2f
        spiral { form = Spiral.Form.RECTANGLE; way = Spiral.Way.SPIN; turn = 0f; copies = 8; last = .2f; first = 0xFF0000FF.toInt(); end = 0xFFFF0000.toInt() }
        move(cx - 300, cy - 300, cx + 300, cy + 300); val b = Render.pick(d, a.canvas.toX(cx, cy - 300), a.canvas.toY(cx, cy - 300)); val r = Render.pick(d, a.canvas.toX(cx, cy - 60), a.canvas.toY(cx, cy - 60)); assertTrue(Integer.toHexString(b), Color.blue(b) > 200 && Color.red(b) < 90); assertTrue(Integer.toHexString(r), Color.red(r) > 200 && Color.blue(r) < 90)
        a.undo(); d.spiral.look = Spiral.Look.FILL; move(cx - 300, cy - 300, cx + 300, cy + 300); val m = Render.pick(d, a.canvas.toX(cx, cy), a.canvas.toY(cx, cy)); assertTrue(Color.red(m) > 240 && Color.blue(m) < 10); a.undo()
        // too short to be a figure: nothing happens, and one can go on
        val n = d.history.serial; move(cx, cy, cx + 6, cy); assertEquals(n, d.history.serial); assertFalse(a.canvas.busy)
        // undoing while the copies still open up finishes them first
        d.spiral.look = Spiral.Look.LINES; d.spiral.copies = 60; move(cx - 300, cy - 300, cx + 300, cy + 300, false); send(1, cx + 300, cy + 300); a.settle(); assertFalse(a.canvas.busy); assertEquals(n + 1, d.history.serial)
        // everything about the spiral is kept with the drawing
        a.undo(); val e = d.spiral.toJson().toString(); a.saveNow(false); a.storage.flush(); val again = a.storage.load(d.dir.name, 99)!!; assertEquals(e, again.spiral.toJson().toString())
    }

    @Test fun gallery() {
        val d = a.doc!!; val cx = a.canvas.width / 2f; val cy = a.canvas.height / 2f; val v0 = 0f
        fun x(v: Float) = a.canvas.toX(cx + v, v0)
        fun y(v: Float) = a.canvas.toY(v0, cy + v)
        fun pen(id: String, s: Float) { a.useBrush(a.brushes.first { it.id == id }.apply { size = s }) }
        fun c(v: Int) = v or (255 shl 24)
        fun done(n: String) { shot(n); while (d.history.canUndo) a.undo(); d.symmetry.mode = Symmetry.Mode.OFF }
        pen("liner", 7f)
        spiral { form = Spiral.Form.FREE; way = Spiral.Way.SPIN; copies = 30; turn = 8f; last = .06f; thin = true; first = c(0x0B4F8A); end = c(0x25E0D0) }
        val blob = { t: Float -> val w = t * 6.283f; val r = 330 + 90 * sin(w * 3) + 30 * sin(w * 2 + 1); floatArrayOf(cx + r * cos(w), cy + r * sin(w)) }
        line(blob, false); shot("live"); val q = blob(1f); send(1, q[0], q[1]); done("free")
        spiral { form = Spiral.Form.FREE; way = Spiral.Way.SPIN; copies = 45; turn = 4f; last = .35f; first = c(0x5B2BB5); end = c(0x25E0D0) }; line({ t -> floatArrayOf(cx - 420 + 800 * t, cy + 200 * sin(t * 7)) }); done("open")
        spiral { form = Spiral.Form.STAR; corners = 7; way = Spiral.Way.SPIN; copies = 26; turn = 5f; last = .05f; look = Spiral.Look.FILL; first = c(0xFFC23C); end = c(0xE8386E) }; move(cx, cy, cx, cy - 430, false); shot("drag"); send(1, cx, cy - 430); done("star")
        spiral { form = Spiral.Form.RECTANGLE; copies = 34; step = .07f; look = Spiral.Look.BOTH; aims = true; x = x(150f); y = y(-120f); first = c(0x0A7FB0); end = c(0xA8F05A) }; pen("liner", 3f); move(cx - 420, cy - 420, cx + 420, cy + 420); done("tunnel")
        spiral { form = Spiral.Form.POLYGON; corners = 3; copies = 22; step = .09f; first = c(0x12B5D8); end = c(0xE0489A) }; d.symmetry.apply { mode = Symmetry.Mode.KALEIDOSCOPE; sectors = 6; mirrored = true; this.x = x(0f); this.y = y(0f) }; pen("liner", 4f); move(cx + 240, cy - 130, cx + 380, cy - 330, false); shot("mandala_drag"); send(1, cx + 380, cy - 330); done("mandala")
        spiral { form = Spiral.Form.CIRCLE; copies = 40; way = Spiral.Way.SPIN; last = .04f; turn = 0f; aims = true; x = x(60f); y = y(330f); first = c(0x0E7A5A); end = c(0xF2E24A) }; pen("glow", 26f); move(cx, cy, cx, cy - 420); done("glow")
        spiral { form = Spiral.Form.POLYGON; corners = 5; copies = 26; step = .1f; join = true; thin = true; first = c(0x243B9E); end = c(0xFF9BC0) }; pen("canvas", 22f); move(cx, cy, cx, cy - 430); done("oil")
        pen("ink", 14f); d.symmetry.mode = Symmetry.Mode.WATER
    }

    @Test fun roundAndSoft() {
        val s = Spiral().apply { form = Spiral.Form.POLYGON; corners = 6; copies = 5; round = 1f }; val k = s.copies(s.figure(0f, 0f, 200f, 0f)); val p = k.all[0]
        // as round as it gets, a hexagon is a circle inside its sides
        for (i in 0 until p.size / 2) assertEquals(200 * cos(PI.toFloat() / 6), hypot(p[i * 2], p[i * 2 + 1]), .1f); assertEquals(6, k.joints.size)
        val d = a.doc!!; val cx = a.canvas.width / 2f; val cy = a.canvas.height / 2f; a.useBrush(a.brushes.first { it.id == "liner" }.apply { size = 8f }); fun red(x: Float, y: Float) = 255 - Color.green(Render.pick(d, a.canvas.toX(cx + x, cy), a.canvas.toY(cx, cy + y)))
        for (l in Spiral.Look.entries) {
            spiral { form = Spiral.Form.RECTANGLE; way = Spiral.Way.SPIN; turn = 0f; copies = 1; last = .4f; look = l; blurEnd = 30f; first = 0xFFFF0000.toInt(); end = 0xFFFF0000.toInt() }; if (l != Spiral.Look.LINES) { d.spiral.end = 0xFF0000FF.toInt(); d.spiral.first = -1 }
            val n = d.history.serial; move(cx - 300, cy - 300, cx + 300, cy + 300); assertEquals(n + 1, d.history.serial)
            if (l == Spiral.Look.LINES) { assertTrue(red(0f, -300f) > 200); assertEquals("sharp", 0, red(0f, -280f)); assertTrue("soft ${red(0f, -140f)}", red(0f, -140f) in 8..200); assertTrue("still there ${red(0f, -120f)}", red(0f, -120f) > 70) } else { assertTrue(red(0f, 0f) > 250); assertTrue("soft edge ${red(0f, -120f)}", red(0f, -120f) in 60..200) }
            a.undo(); assertEquals(0, d.layers.sumOf { q -> q.tiles.size })
        }
        fun c(v: Int) = v or (255 shl 24)
        fun done(n: String) { shot(n); while (d.history.canUndo) a.undo() }
        spiral { form = Spiral.Form.STAR; corners = 5; copies = 30; way = Spiral.Way.SPIN; turn = 6f; last = .05f; round = .6f; blur = 26f; first = c(0x12B5D8); end = c(0xE0489A) }; move(cx, cy, cx, cy - 430); done("soft_star")
        spiral { form = Spiral.Form.POLYGON; corners = 3; copies = 30; step = .08f; round = .5f; blurEnd = 16f; first = c(0x0B4F8A); end = c(0x25E0D0) }; move(cx, cy, cx, cy - 430); done("soft_triangle")
        spiral { form = Spiral.Form.STAR; corners = 6; copies = 14; way = Spiral.Way.SPIN; turn = 12f; last = .08f; round = .9f; blur = 40f; blurEnd = 2f; look = Spiral.Look.FILL; first = c(0xFFC23C); end = c(0xE8386E) }; move(cx, cy, cx, cy - 430); done("soft_fill")
        spiral { form = Spiral.Form.RECTANGLE; copies = 26; step = .09f; round = .35f; blurEnd = 12f; join = true; look = Spiral.Look.BOTH; first = c(0x0A7FB0); end = c(0xA8F05A) }; val t = System.nanoTime(); move(cx - 400, cy - 400, cx + 400, cy + 400); println("soft copies: ${(System.nanoTime() - t) / 1000000} ms"); done("soft_both")
        // a selection keeps the haze inside
        a.choose(Selection.of(Path().apply { addRect(a.canvas.toX(cx, cy), -900f, 900f, 900f, Path.Direction.CW) })); spiral { form = Spiral.Form.CIRCLE; copies = 6; way = Spiral.Way.SPIN; last = .2f; blur = 40f; first = c(0xFF0000) }; move(cx, cy, cx, cy - 300); assertEquals(0, red(-20f, -300f)); assertTrue(red(20f, -300f) > 30)
    }

    @Test fun page() {
        val s = a.doc!!.spiral; tap("Perspective, figures and filters"); tap("Spiral"); shot("page_off"); tap("Rectangle"); shot("page"); tap("Turn and shrink"); tap("Polygon"); shot("page_turn"); s.round = .5f; s.blurEnd = 12f; tap("Star"); a.panel!!.body.let { (it.parent as android.widget.ScrollView).scrollTo(0, 5000) }; shot("page_soft"); tap("Polygon"); tap("Wander to a point"); assertTrue(s.aims); shot("page_point"); tap("Last color"); shot("page_color"); tap("Last color")
        repeat(3) { tap("Surprise me"); shot("page_dice$it") }; for (i in 0..300) { s.surprise(java.util.Random(i.toLong())); assertTrue(s.copies in 1..Spiral.MOST && s.corners in 3..12) }
        tap("Pose"); assertTrue(a.canvas.editPose); tap("Spiral"); tap("Off"); assertFalse(s.on)
    }
}
