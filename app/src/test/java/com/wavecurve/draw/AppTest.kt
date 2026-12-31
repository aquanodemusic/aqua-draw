package com.wavecurve.draw

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import com.wavecurve.draw.engine.*
import com.wavecurve.draw.ui.Tool
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit

/** Drives the real screen with synthetic pen and finger events. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-420dpi")
class AppTest {
    private lateinit var c: ActivityController<MainActivity>
    private lateinit var a: MainActivity
    private val out = File(System.getProperty("java.io.tmpdir"), "drawshots").apply { mkdirs() }
    private var now = 0L

    @Before fun start() { c = Robolectric.buildActivity(MainActivity::class.java).setup(); a = c.get(); settle(); now = SystemClock.uptimeMillis(); a.canvas.smoother.strength = 0f }
    @After fun stop() { c.pause().stop().destroy() }

    private fun settle(ms: Long = 400) { repeat(6) { shadowOf(Looper.getMainLooper()).idleFor(ms / 6, TimeUnit.MILLISECONDS); Thread.sleep(25) } }
    private fun shot(n: String) { settle(); val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(out, n).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    private class P(val x: Float, val y: Float, val pressure: Float = 1f)
    private var downAt = 0L
    private fun send(action: Int, tool: Int, pts: List<P>, button: Int = 0) {
        now += 5; if (action == MotionEvent.ACTION_DOWN || action == 211) downAt = now
        val pp = Array(pts.size) { MotionEvent.PointerProperties().apply { id = it; toolType = tool } }
        val pc = Array(pts.size) { MotionEvent.PointerCoords().apply { x = pts[it].x; y = pts[it].y; pressure = pts[it].pressure; size = .1f } }
        val e = MotionEvent.obtain(downAt, now, action, pts.size, pp, pc, 0, button, 1f, 1f, 0, 0, if (tool == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, 0)
        a.canvas.dispatchTouchEvent(e); e.recycle()
    }
    private fun pen(vararg p: P, button: Int = 0, samsung: Boolean = false) {
        val t = MotionEvent.TOOL_TYPE_STYLUS
        send(if (samsung) 211 else 0, t, listOf(p[0]), button)
        for (i in 1 until p.size) for (k in 1..12) { val f = k / 12f; send(if (samsung) 213 else 2, t, listOf(P(p[i - 1].x + (p[i].x - p[i - 1].x) * f, p[i - 1].y + (p[i].y - p[i - 1].y) * f, p[i - 1].pressure + (p[i].pressure - p[i - 1].pressure) * f)), button) }
        send(if (samsung) 212 else 1, t, listOf(p.last()), button)
        settle(60)
    }
    private fun colorAt(x: Float, y: Float) = Render.pick(a.doc!!, a.canvas.toX(x, y), a.canvas.toY(x, y))
    private fun tiles() = a.doc!!.layers.sumOf { it.tiles.size }
    /** Ink thickness along a vertical cut. */
    private fun thickness(x: Float, y: Float) = (-60..60).sumOf { (255 - Color.green(colorAt(x, y + it))) / 255.0 }

    @Test fun pressureMakesInkThicker() {
        a.useBrush(a.brushes.first { it.id == "ink" })
        pen(P(100f, 500f, .1f), P(900f, 500f, .1f)); pen(P(100f, 800f, .95f), P(900f, 800f, .95f))
        val thin = thickness(500f, 500f); val thick = thickness(500f, 800f)
        println("ink brush: %.1f px at 10%% pressure, %.1f px at 95%%".format(thin, thick)); assertTrue(thick > thin * 8)
        // and the curve really is what decides
        a.canvas.brush.curve.set(0f, 1f, .33f, 1f, .67f, 1f, 1f, 1f); pen(P(100f, 1100f, .1f), P(900f, 1100f, .1f))
        assertTrue(thickness(500f, 1100f) > thick * .95)
    }

    @Test fun penPreviewsAreDrawnInTheBackground() {
        fun images(v: View): List<android.widget.ImageView> = if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { images(v.getChildAt(it)) } else if (v is android.widget.ImageView && v.tag is String) listOf(v) else emptyList()
        com.wavecurve.draw.ui.StrokeSample.settle()
        a.useBrush(a.brushes.first { it.id == "ballpoint" }); a.brushes.forEach { it.softness = .123f }   // unknown looks, nothing cached
        val t = System.nanoTime(); a.toggle("pen") { penPanel(a, it) }; val open = (System.nanoTime() - t) / 1e6
        // the picture must not notice the previews being drawn at the same time
        pen(P(100f, 300f), P(900f, 300f)); pen(P(100f, 330f), P(900f, 330f))
        assertTrue(Color.green(colorAt(500f, 300f)) < 80); assertTrue(Color.green(colorAt(500f, 330f)) < 80); assertEquals(-1, colorAt(500f, 400f))
        a.closePanel(); a.toggle("pen") { penPanel(a, it) }; com.wavecurve.draw.ui.StrokeSample.settle(); settle()
        val all = images(a.window.decorView); println("pen panel opened in %.0f ms, %d previews".format(open, all.size))
        assertEquals(99, all.size); all.forEach { assertNotNull(it.drawable) }
        val b = a.brushes.first { it.id == "ink" }; val shown = all.first { (it.tag as String).startsWith("ink ") }
        val now = (shown.drawable as android.graphics.drawable.BitmapDrawable).bitmap
        assertTrue(now.sameAs(com.wavecurve.draw.ui.StrokeSample.render(b, com.wavecurve.draw.ui.Aero.INK, now.width, now.height, com.wavecurve.draw.ui.Aero.d * 11f)))
    }

    @Test fun sPenButtonErasesInBothDialects() {
        pen(P(100f, 600f), P(900f, 600f)); assertTrue(Color.green(colorAt(300f, 600f)) < 80)
        pen(P(300f, 500f), P(300f, 700f), button = MotionEvent.BUTTON_STYLUS_PRIMARY); assertEquals(-1, colorAt(300f, 600f))
        pen(P(600f, 500f), P(600f, 700f), samsung = true); assertEquals(-1, colorAt(600f, 600f))
        assertTrue(Color.green(colorAt(450f, 600f)) < 80)
    }

    @Test fun palmAndFingersBehave() {
        val f = MotionEvent.TOOL_TYPE_FINGER
        // before a pen was ever seen, one finger draws
        send(0, f, listOf(P(200f, 700f))); for (i in 1..20) send(2, f, listOf(P(200f + i * 20, 700f))); send(1, f, listOf(P(600f, 700f))); settle(60)
        assertTrue(a.doc!!.history.canUndo); a.undo()
        // after the pen appears, a finger only pans
        pen(P(100f, 600f), P(900f, 600f)); assertFalse(a.canvas.fingerDraws)
        val x = a.canvas.toX(0f, 0f); val n = tiles()
        // right after the pen, touches are taken for the resting hand
        send(0, f, listOf(P(200f, 700f))); for (i in 1..20) send(2, f, listOf(P(200f + i * 10, 700f))); send(1, f, listOf(P(400f, 700f)))
        assertEquals(x, a.canvas.toX(0f, 0f), 0f); now += 400
        send(0, f, listOf(P(200f, 700f))); for (i in 1..20) send(2, f, listOf(P(200f + i * 10, 700f))); send(1, f, listOf(P(400f, 700f)))
        assertEquals(n, tiles()); assertTrue(a.canvas.toX(0f, 0f) < x - 100)
        // a second pointer during a pen stroke must not disturb it
        val t = MotionEvent.TOOL_TYPE_STYLUS
        send(0, t, listOf(P(100f, 900f))); send(5 or (1 shl 8), t, listOf(P(110f, 900f), P(700f, 1500f))); for (i in 1..20) send(2, t, listOf(P(100f + i * 20, 900f), P(700f, 1500f)))
        assertTrue(a.canvas.stroking); send(6 or (1 shl 8), t, listOf(P(500f, 900f), P(700f, 1500f))); send(1, t, listOf(P(500f, 900f)))
        assertTrue(Color.green(colorAt(300f, 900f)) < 80)
    }

    @Test fun twoFingerTapUndoesAndPinchZooms() {
        val f = MotionEvent.TOOL_TYPE_FINGER
        pen(P(100f, 600f), P(900f, 600f)); assertTrue(a.doc!!.history.canUndo); now += 400
        send(0, f, listOf(P(400f, 900f))); send(5 or (1 shl 8), f, listOf(P(400f, 900f), P(600f, 900f))); send(6 or (1 shl 8), f, listOf(P(400f, 900f), P(600f, 900f))); send(1, f, listOf(P(400f, 900f)))
        assertFalse(a.doc!!.history.canUndo); assertEquals(0, tiles())
        val wx = a.canvas.toX(500f, 0f); val wy = a.canvas.toY(0f, 900f)
        send(0, f, listOf(P(400f, 900f))); send(5 or (1 shl 8), f, listOf(P(400f, 900f), P(600f, 900f))); for (i in 1..10) send(2, f, listOf(P(400f - i * 10, 900f), P(600f + i * 10, 900f)))
        assertEquals(2f, a.canvas.zoom, .01f); assertEquals("stays under the fingers", wx, a.canvas.toX(500f, 0f), 1f); assertEquals(wy, a.canvas.toY(0f, 900f), 1f)
        send(6 or (1 shl 8), f, listOf(P(300f, 900f), P(700f, 900f))); send(1, f, listOf(P(300f, 900f)))
    }

    @Test fun startsWithDefaultPenAndInertia() {
        fun check() {
            val b = a.canvas.brush; assertEquals("ballpoint", b.id); assertEquals("Default", a.penName(b)); assertFalse(b.pressureOpacity); assertEquals(Math.round(7.1f * 2.625f).toFloat(), b.size, .1f)
            assertEquals(.21f, b.curve(0f), .01f); assertEquals(Smoother.Mode.INERTIA, a.canvas.smoother.mode); assertEquals(.7f, a.canvas.smoother.strength, 0f); assertTrue(a.brushes.none { it.pressureOpacity })
        }
        a.canvas.smoother.strength = a.settings.smooth; check()
        a.canvas.brush.size = 80f; a.canvas.smoother.strength = .1f; a.useBrush(a.brushes.first { it.id == "marker" }); c.pause().stop(); a.storage.flush()
        c = Robolectric.buildActivity(MainActivity::class.java).setup(); a = c.get(); repeat(4) { settle(300) }; check()
    }

    /** What version 1.1 left on the phone: a hand-tuned ballpoint, a preset called "My fineliner", an own app color. */
    @Test fun takesOverTheTunedBallpointFromVersion11() {
        val old = org.json.JSONObject("""{"brush":"ballpoint","color":-16777216,"smoothMode":0,"smooth":0.25,"startup":"p1","themeHue":228,"themeDepth":0.3,
            "presets":[{"id":"p1","name":"My fineliner","brush":"fineliner","state":{"size":12,"pressureOpacity":true}}],
            "brushes":{"ballpoint":{"size":20.3,"opacity":1,"softness":0,"pressureOpacity":false,"amount":0,"curve":[0,0.2,0.28,0.8,0.65,0.93,1,1]},"pencil":{"size":9,"pressureOpacity":true}}}""")
        a.getSharedPreferences("draw", 0).edit().putString("state", old.toString()).commit()
        val b = Brush.all(2.8125f); val s = Settings(a, b); val p = s.presets.first { it.id == s.startup }
        assertEquals(listOf("Default", "Fineliner"), s.presets.map { it.name }); assertEquals("ballpoint", p.brush); assertEquals(20.3, p.state.getDouble("size"), .01); assertEquals(.8, p.state.getJSONArray("curve").getDouble(3), .001)
        assertTrue(b.none { it.pressureOpacity }); assertFalse(s.presets[1].state.getBoolean("pressureOpacity")); assertEquals(Smoother.Mode.INERTIA, s.smoothMode); assertEquals(228f, s.theme!!.hue, 0f)
        s.save(); assertEquals("only once", 2, Settings(a, Brush.all(2.8125f)).presets.size)
    }

    @Test fun repaintedPensStartFreshOthersStay() {
        val old = Brush.all(2.8125f); old.first { it.id == "cloud" }.opacity = .85f; old.first { it.id == "leaves" }.size = 113f; old.first { it.id == "water" }.apply { opacity = .55f; size = 99f }; old.first { it.id == "ink" }.size = 77f
        val state = org.json.JSONObject().put("version", 3).put("presets", org.json.JSONArray().put(org.json.JSONObject().put("id", "p1").put("name", "Default").put("brush", "ballpoint").put("state", old[0].toJson()))).put("startup", "p1").put("brushes", org.json.JSONObject().also { o -> old.forEach { if (it.id !in listOf("ripple", "wisp", "mirror")) o.put(it.id, it.toJson()) } })
        a.getSharedPreferences("draw", 0).edit().putString("state", state.toString()).commit()
        val now = Brush.all(2.8125f); val s = com.wavecurve.draw.Settings(a, now); fun b(id: String) = now.first { it.id == id }
        assertEquals(1f, b("cloud").opacity, 0f); assertEquals(.8f, b("cloud").softness, 0f); assertEquals(Math.round(52 * a.resources.displayMetrics.density).toFloat(), b("leaves").size, 0f); assertEquals(.75f, b("water").opacity, 0f); assertEquals(99f, b("water").size, 0f); assertEquals(77f, b("ink").size, 0f); assertEquals(listOf("Default"), s.presets.map { it.name })
        b("leaves").size = 60f; s.save(); val again = Brush.all(2.8125f); com.wavecurve.draw.Settings(a, again); assertEquals("only once", 60f, again.first { it.id == "leaves" }.size, 0f)
    }

    @Test fun waterLineAndPaperAreSaved() {
        a.doc!!.symmetry.mode = Symmetry.Mode.WATER; a.doc!!.symmetry.y = a.canvas.toY(0f, 800f); a.doc!!.grain = true; a.useBrush(a.brushes.first { it.id == "round" }); pen(P(200f, 600f), P(800f, 600f))
        assertTrue(Color.green(colorAt(500f, 1000f)) in 10..220); c.pause().stop()
        val d = com.wavecurve.draw.engine.Storage(File(a.filesDir, "drawings")).let { it.load(it.list().first().id, 500) }!!
        assertTrue(d.grain); assertEquals(Symmetry.Mode.WATER, d.symmetry.mode); c.start().resume()
    }

    @Test fun skyIsPulledIntoShapeOnTheCanvas() {
        a.toggle("sky") { skyPanel(a, it) }; val s = a.doc!!.sky; val c = a.canvas; s.x0 = c.toX(500f, 200f); s.y0 = c.toY(500f, 200f); s.x1 = s.x0; s.y1 = c.toY(500f, 1000f); s.use(Backdrop.LOOKS[0].second); a.refreshPanel("sky") { skyPanel(a, it) }
        fun drag(x0: Float, y0: Float, x1: Float, y1: Float) { val t = MotionEvent.TOOL_TYPE_FINGER; send(0, t, listOf(P(x0, y0))); for (i in 1..10) send(2, t, listOf(P(x0 + (x1 - x0) * i / 10, y0 + (y1 - y0) * i / 10))); send(1, t, listOf(P(x1, y1))); settle(60) }
        drag(500f, 1000f, 500f, 1200f); assertEquals(c.toY(500f, 1200f), s.y1, 1f); drag(500f, 700f, 520f, 900f); assertEquals(.7f, s.at[1], .02f); drag(500f, 200f, 800f, 260f); assertEquals(c.toX(800f, 260f), s.x0, 1f)
        assertEquals("nothing was painted", 0, tiles()); drag(500f, 1200f, 500f, 1200f); assertEquals("a tap picks the color", 2, skyColor); skyColor = -1; a.closePanel(); pen(P(200f, 1500f), P(800f, 1500f)); assertTrue(tiles() > 0)
        c2(); val again = com.wavecurve.draw.engine.Storage(File(a.filesDir, "drawings")).let { it.load(it.list().first().id, 500) }!!; assertTrue(again.sky.on); assertEquals(s.colors, again.sky.colors); this.c.start().resume()
    }
    private fun c2() { c.pause().stop() }

    private fun find(v: View, d: String): View? { if ((v.contentDescription?.toString() == d || v is android.widget.TextView && v.text.toString() == d) && v.isShown) return v; if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), d)?.let { return it }; return null }
    private fun tap(d: String) { (find(a.window.decorView, d) ?: error("no '$d'")).performClick(); settle(60) }

    @Test fun gradientLayerIsMadeShapedAndErased() {
        val d = a.doc!!; pen(P(100f, 500f), P(900f, 500f)); a.useColor(Color.RED, true); tap("Layers"); tap("Add gradient layer")
        val l = d.activeLayer; assertEquals(2, d.layers.size); assertNotNull(l.fill); assertEquals(l, a.canvas.skyLayer); assertFalse(d.sky.on); assertTrue(Color.green(colorAt(500f, 150f)) < 12); assertEquals(-1, colorAt(500f, 1800f)); assertTrue("shines through", Color.red(colorAt(500f, 500f)) in 90..200)
        // pulled on the canvas, one undo step each
        val c = a.canvas; val s = l.fill!!; pen(P(c.sx(s.x1, s.y1), c.sy(s.x1, s.y1)), P(c.sx(s.x1, s.y1), c.sy(s.x1, s.y1) + 300)); val now = s.y1; a.undo(); assertEquals(300 / c.zoom, now - s.y1, 6f); a.redo(); assertEquals(now, s.y1, .01f)
        // a color of it made half clear
        tap("Color 1"); assertEquals(0, skyColor); val slider = find(a.window.decorView, "Opacity") as com.wavecurve.draw.ui.AeroSlider; slider.onChange!!(.5f); slider.onRelease!!(.5f); assertEquals(128, s.colors[0] ushr 24); a.undo(); assertEquals(255, s.colors[0] ushr 24)
        a.closePanel(); assertNull(c.skyLayer)
        // the eraser takes it away without ending it
        a.pickTool(Tool.ERASER); val n = l.tiles.size; pen(P(200f, 220f), P(800f, 220f)); assertTrue(l.pierced); assertEquals(n, l.tiles.size); assertEquals(-1, colorAt(500f, 220f)); a.undo(); assertFalse(l.pierced); assertTrue(Color.green(colorAt(500f, 220f)) < 60); a.redo()
        a.pickTool(Tool.BRUSH); a.toggle("layers") { layersPanel(a, it) }; tap("Duplicate layer"); assertTrue(d.activeLayer.pierced); assertNotSame(l.fill, d.activeLayer.fill); a.undo(); assertEquals(2, d.layers.size)
        tap("Change the gradient"); tap("Turn into paint"); assertNull(l.fill); assertTrue(l.tiles.isNotEmpty()); a.undo(); assertNotNull(l.fill); a.closePanel()
        // taking the layer back closes what belongs to it
        a.toggle("layers") { layersPanel(a, it) }; tap("Change the gradient"); repeat(12) { if (d.layers.size > 1) a.undo() }; assertEquals(1, d.layers.size); assertNull(a.panel)
    }

    @Test fun poseLiesOverTheDrawing() {
        val d = a.doc!!; val q = d.pose; guide = POSE; tap("Perspective, figures and filters"); assertTrue(a.canvas.editPose); tap("Whole figure"); tap("Pose 3"); assertTrue(q.on); assertEquals(2, q.id)
        val x = q.cx; val y = q.cy; val cx = a.canvas.sx(x, y); val cy = a.canvas.sy(x, y); pen(P(cx, cy), P(cx + 120, cy + 60)); assertEquals(x + 120 / a.canvas.zoom, q.cx, 4f); assertEquals("nothing is painted", 0, tiles()); assertFalse(d.history.canUndo)
        val v = (0..4).first { it != q.view && Poses.has(q.id, it) }; tap("View and opacity"); tap(Poses.VIEWS[v]); assertEquals(v, q.view); tap("Flip"); assertTrue(q.flip); a.closePanel(); assertFalse(a.canvas.editPose)
        // drawing goes on underneath, and the figure is not part of the picture
        assertNull(d.contentBounds()); pen(P(100f, 1500f), P(900f, 1500f)); assertTrue(tiles() > 0); val b = d.contentBounds()!!; assertTrue(b.height() < 60)
        a.saveNow(false); a.storage.flush(); val back = a.storage.load(d.dir.name, 99)!!; assertTrue(back.pose.on); assertEquals(q.cx, back.pose.cx, .01f); assertEquals(v, back.pose.view)
        tap("Perspective, figures and filters"); tap("Make it a layer"); assertFalse(q.on); assertEquals(2, d.layers.size); assertTrue(d.activeLayer.tiles.isNotEmpty()); assertTrue(d.contentBounds()!!.height() > 300); a.undo(); assertEquals(1, d.layers.size); guide = 0
    }

    @Test fun figureCanBeMoved() {
        com.wavecurve.draw.ui.Studio.patient = true; val d = a.doc!!; val q = d.pose; val c = a.canvas; guide = POSE; tap("Perspective, figures and filters"); tap("Woman"); tap("Pose 1"); assertTrue(q.on && q.solid); assertFalse(q.doll.male)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(2, java.util.concurrent.TimeUnit.SECONDS); a.storage.flush(); assertTrue("saved by itself", a.storage.load(d.dir.name, 99)!!.pose.solid)
        fun at(g: Doll.Grip) = q.doll.seen(q.doll.spot(g), q.unit * c.zoom, c.sx(q.cx, q.cy), c.sy(q.cx, q.cy), q.angle + d.view.angle)
        // a hand is pulled up; it follows the pen, and nothing is painted
        val w = at(Doll.Grip.WRIST_R); pen(P(w.x, w.y), P(w.x - 60, w.y - 150)); val n = at(Doll.Grip.WRIST_R); assertEquals(w.x - 60, n.x, 6f); assertEquals(w.y - 150, n.y, 6f); assertEquals(Doll.Grip.WRIST_R, c.figure.grip); assertEquals(0, tiles()); assertFalse(d.history.canUndo)
        tap("Hands and turning"); tap("Fist"); assertEquals(2, q.doll.hands[1]); assertEquals(0, q.doll.hands[0]); tap("Undo"); assertEquals(0, q.doll.hands[1]); tap("Undo"); assertEquals(w.x, at(Doll.Grip.WRIST_R).x, 1f); assertEquals("the ready pose is known again", 0, q.doll.stance); tap("Redo"); assertEquals(n.x, at(Doll.Grip.WRIST_R).x, 1f)
        // beside it, the whole figure is turned; a tap there lets go of the hand
        val y = q.doll.yaw; pen(P(80f, 700f), P(400f, 700f)); assertTrue(q.doll.yaw > y + .5f); assertEquals(Doll.Grip.WRIST_R, c.figure.grip); pen(P(80f, 700f)); assertNull(c.figure.grip)
        val r = q.doll.world[Dolls.FOOT]; tap("Man"); assertTrue(q.doll.male); assertEquals("he takes over her pose", r.w, q.doll.world[Dolls.FOOT].w, .001f); tap("Poses"); tap("Pose 9"); assertEquals(8, q.doll.stance); tap("Flip"); assertEquals(-1, q.doll.stance)
        // its build has sliders of its own; the middle holds on, undo takes a change back
        tap("Build"); fun slide(n: String, x: Float) { val v = find(a.window.decorView, n)!!; val t = android.os.SystemClock.uptimeMillis(); fun ev(k: Int, px: Float) { val e = MotionEvent.obtain(t, t, k, px, v.height * .7f, 0); v.dispatchTouchEvent(e); e.recycle() }; ev(0, v.width / 2f); for (i in 1..8) ev(2, v.width * (.5f + (x - .5f) * i / 8)); ev(1, v.width * x); settle(60) }
        slide("Legs", .95f); assertTrue(q.doll.build.legs > .8f); slide("Muscle", .8f); assertTrue(q.doll.build.muscle > .4f); tap("Undo"); assertEquals(0f, q.doll.build.muscle, 0f); assertTrue(q.doll.build.legs > .8f); slide("Legs", .52f); assertEquals("the middle holds on", 0f, q.doll.build.legs, 0f); slide("Fat", .9f); tap("Poses"); tap("Pose 9"); assertTrue("a new pose keeps the build", q.doll.build.fat > .6f)
        // turned paper and zoom do not matter to the pen
        d.view.angle = 40f; d.view.zoom = 1.4f; val k = at(Doll.Grip.KNEE_L); val ankle = q.doll.place[Dolls.FOOT] - q.doll.place[Dolls.SHIN]; pen(P(k.x, k.y), P(k.x + 25, k.y - 20)); assertEquals(k.x + 25, at(Doll.Grip.KNEE_L).x, 8f); assertEquals(k.y - 20, at(Doll.Grip.KNEE_L).y, 8f); assertEquals(ankle.length, (q.doll.place[Dolls.FOOT] - q.doll.place[Dolls.SHIN]).length, .01f)
        val h = at(Doll.Grip.PELVIS); pen(P(h.x, h.y), P(h.x + 10, h.y + 40)); assertEquals(h.y + 40, at(Doll.Grip.PELVIS).y, 6f); d.view.angle = 0f; d.view.zoom = 1f; a.closePanel(); assertNull(c.figure.grip)
        // it is kept with the drawing, is not part of it, and becomes lines when asked to
        assertNull(d.contentBounds()); a.saveNow(false); a.storage.flush(); val back = a.storage.load(d.dir.name, 99)!!.pose; assertTrue(back.on && back.solid && back.doll.male); assertEquals(q.doll.place[Dolls.HAND].x, back.doll.place[Dolls.HAND].x, .001f)
        tap("Perspective, figures and filters"); tap("Make it a layer"); assertFalse(q.on); assertEquals(2, d.layers.size); assertTrue(d.contentBounds()!!.height() > 300); tap("Undo"); assertEquals(1, d.layers.size); guide = 0
    }

    @Test fun faceLiesOverTheDrawing() {
        com.wavecurve.draw.ui.Studio.patient = true; val d = a.doc!!; val f = d.face; val c = a.canvas; guide = FACE; tap("Perspective, figures and filters"); assertTrue(c.editFace); assertFalse(f.on); shot("faceapp_0.png"); tap("Girl"); assertTrue(f.on); shot("faceapp_1.png")
        for ((i, n) in listOf("Girl", "Boy", "Child", "Grown-up F", "Grown-up M").withIndex()) { tap(n); assertEquals(i, f.visage) }
        shot("faceapp_2.png"); tap("Undo"); assertEquals(3, f.visage); tap("Undo"); tap("Undo"); assertEquals(1, f.visage); tap("Redo"); assertEquals(2, f.visage); assertFalse(d.history.canUndo)
        fun slide(n: String, x: Float) { val v = find(a.window.decorView, n) ?: error("no '$n'"); val t = SystemClock.uptimeMillis(); fun ev(k: Int, px: Float) { val e = MotionEvent.obtain(t, t, k, px, v.height * .7f, 0); v.dispatchTouchEvent(e); e.recycle() }; ev(0, v.width / 2f); for (i in 1..8) ev(2, v.width * (.5f + (x - .5f) * i / 8)); ev(1, v.width * x); settle(60) }
        // every part of the face has its sliders, and undo takes a change back
        tap("Shape"); for ((k, n) in Trait.PAGES.withIndex()) { tap(n); for (t in Trait.entries.filter { it.page == k }) { val was = f[t]; val to = if (was > .3f) .3f else .9f; slide(t.label, to); assertNotEquals(t.label, was, f[t], .1f); tap("Undo"); assertEquals(t.label, was, f[t], .001f) }; shot("faceapp_shape$k.png") }
        slide("Neck length", .9f); assertTrue(f[Trait.NECK] > .6f); slide("Neck length", .52f); assertEquals("the middle holds on", 0f, f[Trait.NECK], 0f); slide("Neck length", .8f); assertEquals(-1, f.visage)
        tap("Mood"); shot("faceapp_mood0.png"); tap("Laughing"); assertEquals(2, f.mood); slide("Look sideways", .9f); assertTrue(f.look > .5f); slide("Lids", .3f); shot("faceapp_mood.png")
        // the pen turns it; the beads below move and size it. Nothing is painted
        val y = f.yaw; val w = c.width / 2f; pen(P(w, 300f), P(w + 200, 300f)); assertTrue("${f.yaw} from $y", kotlin.math.abs(f.yaw - y) > .4f); val dp = com.wavecurve.draw.ui.Aero.d; fun x(): Float { return c.sx(f.cx, f.cy) }; fun yy(): Float { return c.sy(f.cx, f.cy) }
        fun foot() = minOf(yy() + .205f * f.unit * c.zoom + 8 * dp, c.height - 40 * dp)
        val x0 = x(); val y0 = yy(); pen(P(x0 - 22 * dp, foot()), P(x0 - 22 * dp + 60, foot() - 40)); assertEquals(x0 + 60, x(), 6f); assertEquals(y0 - 40, yy(), 6f); val s = f.scale; pen(P(x() + 22 * dp, foot()), P(x() + 22 * dp, foot() - 120)); assertTrue(f.scale < s * .9f); assertEquals(0, tiles()); assertFalse(d.history.canUndo)
        tap("View"); tap("Side"); assertEquals(-1.5708f, f.yaw, .001f); shot("faceapp_view.png"); slide("Turn", .5f); assertEquals(0f, f.yaw, .15f); tap("Three quarters"); tap("Lines"); tap("Box"); assertTrue(f.box); tap("Thirds"); slide("Line width", .8f); shot("faceapp_lines.png"); val o = f.other; tap("Flip"); assertNotEquals(o, f.other)
        a.closePanel(); assertFalse(c.editFace); shot("faceapp_draw.png")
        // drawing goes on underneath, and the head is not part of the picture, but kept with it
        assertNull(d.contentBounds()); pen(P(100f, 1500f), P(900f, 1500f)); assertTrue(tiles() > 0); assertTrue(d.contentBounds()!!.height() < 60); a.saveNow(false); a.storage.flush(); val back = a.storage.load(d.dir.name, 99)!!.face; assertTrue(back.on && back.box); assertEquals(f.cx, back.cx, .01f); assertEquals(f[Trait.NECK], back[Trait.NECK], .001f); assertEquals(2, back.mood)
        tap("Perspective, figures and filters"); assertTrue(c.editFace); tap("Make it a layer"); assertFalse(f.on); assertEquals(2, d.layers.size); assertEquals("Face", d.activeLayer.name); assertTrue(d.contentBounds()!!.height() > 300); a.closePanel(); shot("faceapp_layer.png"); tap("Undo"); assertEquals(1, d.layers.size); guide = 0
    }

    /** A quick stroke the way an S Pen reports it: every 4 ms, pressed within [rise], let go within [fall] while the hand still moves. */
    private fun flick(y: Float, speed: Float, ms: Int, rise: Int, fall: Int, top: Float = .55f): List<Double> {
        val t = MotionEvent.TOOL_TYPE_STYLUS; fun p(k: Int) = minOf(1f, .1f + k / rise.toFloat()) * minOf(1f, (ms - k) / fall.toFloat()) * top
        now += 400; send(0, t, listOf(P(100f, y, p(0)))); for (k in 4 until ms step 4) { now -= 1; send(2, t, listOf(P(100f + k * speed, y, p(k)))) }; send(1, t, listOf(P(100f + ms * speed, y, 0f))); settle(80)
        val end = 100f + ms * speed; return (0..20).map { thickness(100f + (end - 100f) * it / 20, y) }
    }

    @Test fun noSpikesWhereThePenLifts() {
        val b = a.brushes.first { it.id == "ballpoint" }; b.reset(com.wavecurve.draw.ui.Aero.d); b.size = 40f; a.useBrush(b); var y = 300f
        for ((mode, s) in listOf(Smoother.Mode.INERTIA to .7f, Smoother.Mode.INERTIA to 1f, Smoother.Mode.AVERAGE to .5f, Smoother.Mode.STRING to .3f, Smoother.Mode.INERTIA to 0f)) for ((speed, ms) in listOf(3f to 140, 5f to 120, 1f to 500)) {
            a.canvas.smoother.mode = mode; a.canvas.smoother.strength = s; val w = flick(y, speed, ms, 24, 24); println("$mode $s, $speed px/ms: " + w.map { it.toInt() }); y += 90f
            // the string stops short of the pen, everything else arrives
            val line = w.filter { it > 1 }; val full = line.max(); assertTrue(line.size > 14); assertTrue("$mode $s $speed ends at ${line.last()} of $full", line.dropLast(1).takeLast(8).min() > full * .7)
            assertTrue("no blob at the start", line.take(3).max() <= full + 1)
        }
        // slowly let go, it still becomes thin
        a.canvas.smoother.mode = Smoother.Mode.INERTIA; a.canvas.smoother.strength = .7f; val w = flick(y, .8f, 900, 24, 500, .9f); println("let go slowly: " + w.map { it.toInt() }); assertTrue(w[18] < w[8] * .72)
        // and a tap is a full dot
        val x = 500f; y += 90f; now += 400; val t = MotionEvent.TOOL_TYPE_STYLUS; send(0, t, listOf(P(x, y, .1f))); send(2, t, listOf(P(x, y, .9f))); send(1, t, listOf(P(x, y, 0f))); settle(60); assertTrue("dot ${thickness(x, y)}", thickness(x, y) > 34)
    }

    @Test fun pensReachTwoThousandPixels() {
        for (id in listOf("ballpoint", "cloud", "bark", "smudge")) { val b = a.brushes.first { it.id == id }; val s = a.sizeSlider(b, null); s.onChange!!(b.maxSize); assertEquals(if (id == "smudge") 600f else 2000f, b.size, 0f) }
        a.useBrush(a.brushes.first { it.id == "ballpoint" }); pen(P(300f, 1000f, 1f), P(700f, 1000f, 1f)); assertTrue(Color.green(colorAt(100f, 300f)) < 60); a.undo(); assertEquals(0, tiles())
    }

    @Test fun thinPiecesCanBeMovedAndStretched() {
        a.useBrush(a.brushes.first { it.id == "ballpoint" }); pen(P(300f, 900f), P(700f, 900f)); a.lift(a.doc!!.activeLayer, null); val f = a.canvas.floating!!; val y = f.cy
        fun drag(x0: Float, y0: Float, x1: Float, y1: Float) { val t = MotionEvent.TOOL_TYPE_STYLUS; send(0, t, listOf(P(x0, y0))); for (i in 1..10) send(2, t, listOf(P(x0 + (x1 - x0) * i / 10, y0 + (y1 - y0) * i / 10))); send(1, t, listOf(P(x1, y1))) }
        drag(500f, 900f, 500f, 1000f); assertEquals(1f, f.tall, 0f); assertEquals(100f / a.canvas.zoom, f.cy - y, 1f)
        val wide = f.wide; drag(500f + f.w / 2 * f.scale * a.canvas.zoom, 1000f, 900f, 1000f); assertTrue("${f.wide}", f.wide > wide * 1.3f); assertEquals(1f, f.tall, 0f); a.place(); assertTrue(Color.green(colorAt(850f, 1000f)) < 80)
    }

    @Test fun lassoSelectsAndMovesOnlyWhatItCircles() {
        pen(P(200f, 700f), P(800f, 700f)); pen(P(200f, 1200f), P(800f, 1200f)); val d = a.doc!!; val steps = d.history.serial
        a.pickTool(Tool.LASSO); fun loop() = pen(P(120f, 600f), P(900f, 600f), P(900f, 820f), P(120f, 820f), P(120f, 610f))
        loop(); settle()
        assertNotNull(d.selection); assertNull(a.canvas.floating); assertTrue("nothing has moved yet", Color.green(colorAt(500f, 700f)) < 60); assertEquals(steps + 1, d.history.serial)
        // painting only works inside, and the app says so
        a.pickTool(Tool.BRUSH); pen(P(500f, 500f), P(500f, 1000f)); assertTrue(Color.green(colorAt(500f, 780f)) < 60); assertEquals(-1, colorAt(500f, 900f)); assertEquals(-1, colorAt(500f, 540f)); a.undo()
        val n = d.history.serial; pen(P(200f, 1500f), P(800f, 1500f)); assertEquals("nothing outside", n, d.history.serial); tap2("Deselect"); assertNull(d.selection); a.undo(); assertNotNull(d.selection)
        a.pickTool(Tool.LASSO); tap("Move, scale and bend the selection"); val f = a.canvas.floating!!; assertNotNull(f.lift); assertEquals("hole", -1, colorAt(500f, 700f))
        send(0, MotionEvent.TOOL_TYPE_STYLUS, listOf(P(500f, 700f))); for (i in 1..20) send(2, MotionEvent.TOOL_TYPE_STYLUS, listOf(P(500f, 700f + i * 10))); send(1, MotionEvent.TOOL_TYPE_STYLUS, listOf(P(500f, 900f)))
        val before = d.history.serial; a.place(); assertTrue(Color.green(colorAt(500f, 900f)) < 60); assertEquals(-1, colorAt(500f, 700f)); assertTrue("the other line stays", Color.green(colorAt(500f, 1200f)) < 60)
        assertNull(d.selection); assertEquals("one step", before + 1, d.history.serial); a.undo(); assertNotNull(d.selection); assertTrue(Color.green(colorAt(500f, 700f)) < 60); assertEquals(-1, colorAt(500f, 900f))
        // cancel puts everything back; leaving the app in the middle loses nothing
        tap("Move, scale and bend the selection"); a.cancelPlacing(); assertTrue(Color.green(colorAt(500f, 700f)) < 60); a.choose(null)
        a.lift(d.activeLayer, null); assertEquals(0, tiles()); c.pause(); assertNull(a.canvas.floating); assertTrue(Color.green(colorAt(500f, 700f)) < 60); c.resume()
        // other shapes, joined and taken away
        a.pickTool(Tool.LASSO); tap("Rectangle lasso"); pen(P(200f, 300f), P(600f, 600f)); settle(); val c = a.canvas; fun sel(x: Float, y: Float) = d.selection!![c.toX(x, y).toInt(), c.toY(x, y).toInt()]
        assertEquals(255, sel(210f, 310f)); assertEquals(0, sel(620f, 400f))
        a.lassoWay = Selection.Way.TAKE; tap("Oval lasso"); pen(P(300f, 350f), P(500f, 550f)); settle(); assertEquals(0, sel(400f, 450f)); assertEquals(255, sel(310f, 360f)); a.lassoWay = Selection.Way.NEW
        tap("More settings"); tap("Select everything else"); assertEquals(255, sel(400f, 450f)); assertEquals(0, sel(310f, 360f)); tap("Copy to a new layer"); assertEquals(2, d.layers.size); a.undo(); tap("Clear what is selected"); assertEquals(-1, colorAt(500f, 1200f)); a.undo(); assertTrue(Color.green(colorAt(500f, 1200f)) < 60); tap("Deselect"); a.closePanel()
        // a tap picks the area
        a.pickTool(Tool.BRUSH); a.settings.fillGap = 60f; pen(P(200f, 1300f), P(800f, 1300f), P(800f, 1700f), P(200f, 1700f), P(200f, 1300f)); a.pickTool(Tool.LASSO); tap("Area lasso: tap a shape"); pen(P(500f, 1500f)); calm(); assertEquals(255, sel(500f, 1500f)); assertEquals(0, sel(500f, 1800f)); tap("Lasso")
    }
    private fun tap2(text: String) { fun f(v: View): View? { if (v is android.widget.TextView && v.text.toString() == text && v.isShown) return v; if (v is android.view.ViewGroup) for (i in 0 until v.childCount) f(v.getChildAt(i))?.let { return it }; return null }; f(a.window.decorView)!!.performClick(); settle(60) }

    /** Until everything in the background is done. */
    private fun calm() { var n = 0; do { settle() } while (a.canvas.busy && n++ < 40); settle() }

    @Test fun gradientIsDrawnIntoAShape() {
        pen(P(200f, 500f), P(800f, 500f), P(800f, 1100f), P(200f, 1100f), P(200f, 500f)); val d = a.doc!!; a.useColor(Color.RED, true); a.settings.fillColors = listOf(Color.RED, Color.BLUE); a.settings.fillAt = listOf(0f, 1f); a.settings.fillPick = -1; a.settings.fillGap = 0f
        a.pickTool(Tool.FILL); tap("Fill with a gradient"); assertTrue(a.canvas.fillsAlong); val n = d.history.serial; pen(P(300f, 800f), P(700f, 800f)); calm(); assertEquals(n + 1, d.history.serial); val g = a.canvas.fillSky!!
        assertTrue(Color.red(colorAt(230f, 800f)) > 240 && Color.blue(colorAt(230f, 800f)) < 20); assertTrue(Color.blue(colorAt(770f, 800f)) > 240 && Color.red(colorAt(770f, 800f)) < 20); assertEquals(-1, colorAt(500f, 1200f)); shot("ui_gradientfill.png")
        // its end is pulled further down: same step, new picture
        val k = a.canvas; pen(P(k.sx(g.x1, g.y1), k.sy(g.x1, g.y1)), P(300f, 1080f)); calm(); assertEquals(n + 1, d.history.serial); assertTrue(Color.blue(colorAt(700f, 1070f)) > 200); assertTrue(Color.red(colorAt(700f, 540f)) > 240)
        // the panel changes it as well; then undo takes all of it back at once
        tap("More settings"); tap("Round, like a glow"); calm(); assertTrue(g.round); shot("ui_gradientpanel.png"); a.undo(); assertNull(a.canvas.fillSky); assertEquals(-1, colorAt(500f, 800f)); a.redo(); assertNotEquals(-1, colorAt(500f, 800f)); a.closePanel()
        // a tap lays it from top to bottom; the next stroke leaves it as it is
        a.undo(); a.settings.fillRound = false; pen(P(500f, 800f)); calm(); assertTrue(Color.red(colorAt(500f, 530f)) > 200); assertTrue(Color.blue(colorAt(500f, 1070f)) > 200); a.pickTool(Tool.BRUSH); assertNull(a.canvas.fillSky); pen(P(300f, 1300f), P(700f, 1300f)); assertTrue(Color.blue(colorAt(500f, 1070f)) > 200); a.setGradient(false)
    }

    @Test fun colorsOfALayerAreTuned() {
        a.useColor(Color.RED, true); a.useBrush(a.brushes.first { it.id == "round" }); a.canvas.brush.size = 80f; pen(P(200f, 700f), P(800f, 700f)); val d = a.doc!!; val n = d.history.serial; a.toggle("tone") { tonePanel(a, it) }
        fun s(x: String) = find(a.window.decorView, x) as com.wavecurve.draw.ui.AeroSlider
        s("Hue").onChange!!(120f); settle(); assertEquals(Color.GREEN, colorAt(500f, 700f)); s("Hue").onChange!!(-120f); settle(); assertEquals(Color.BLUE, colorAt(500f, 700f)); shot("ui_tone.png")
        s("Brightness").onChange!!(1f); a.closePanel(); assertEquals("finished at once", -1, colorAt(500f, 700f)); assertEquals(n + 1, d.history.serial); a.undo(); assertEquals(Color.RED, colorAt(500f, 700f))
        a.toggle("tone") { tonePanel(a, it) }; s("Hue").onChange!!(50f); s("Hue").onChange!!(0f); a.closePanel(); settle(); assertEquals(Color.RED, colorAt(500f, 700f)); a.undo(); assertEquals("back at zero it was no step", 0, tiles())
    }

    @Test fun holdingStillStraightens() {
        val t = MotionEvent.TOOL_TYPE_STYLUS; a.useBrush(a.brushes.first { it.id == "round" })
        fun draw(hold: Boolean, y: Float) { send(0, t, listOf(P(200f, y))); for (i in 1..60) send(2, t, listOf(P(200f + i * 10, y + 14 * kotlin.math.sin(i / 6f)))); if (hold) settle(700); send(1, t, listOf(P(800f, y + 14 * kotlin.math.sin(10f)))); settle(60) }
        assertFalse("off until it is asked for", a.canvas.straightens); draw(true, 300f); assertTrue(Color.green(colorAt(294f, 314f)) < 100)
        tap("Line smoother"); shot("ui_smooth.png"); tap("Shape recognition"); assertTrue(a.canvas.straightens && a.settings.straighten); a.closePanel()
        draw(false, 500f); assertTrue("stays as drawn", Color.green(colorAt(294f, 500f + 14f)) < 100); val n = a.doc!!.history.serial
        draw(true, 800f); assertEquals("one step", n + 1, a.doc!!.history.serial); for (x in listOf(210f, 294f, 480f, 700f)) { val m = (-60..60).filter { Color.green(colorAt(x, 800f + it)) < 100 }; assertTrue("$x", m.isNotEmpty()); val level = (m.first() + m.last()) / 2f; assertTrue("$x $level", kotlin.math.abs(level) < 9) }
        a.canvas.straightens = false; draw(true, 1100f); assertTrue(Color.green(colorAt(294f, 1114f)) < 100)
        // a circle, resized before the pen lifts
        a.canvas.straightens = true; fun q(i: Int, r: Float) = P(500f + r * kotlin.math.cos(i / 60f * 6.2f), 1500f + r * kotlin.math.sin(i / 60f * 6.2f))
        send(0, t, listOf(q(0, 150f))); for (i in 1..60) send(2, t, listOf(q(i, 150f + 6 * kotlin.math.sin(i.toFloat())))); settle(700); send(2, t, listOf(q(60, 200f))); settle(60); send(1, t, listOf(q(60, 200f))); settle(60)
        assertTrue(Color.green(colorAt(300f, 1500f)) < 100); assertTrue(Color.green(colorAt(500f, 1700f)) < 100); assertEquals(-1, colorAt(350f, 1500f)); a.undo(); assertEquals(-1, colorAt(300f, 1500f)); shot("ui_straight.png")
    }

    @Test fun hiddenInterfaceKeepsUndoWhereItWas() {
        fun place(d: String): List<Int> { val v = find(a.window.decorView, d)!!; val o = IntArray(2); v.getLocationInWindow(o); return o.toList() }
        fun low(v: View, d: String, all: ArrayList<View> = ArrayList()): ArrayList<View> { if (v.contentDescription?.toString() == d && v.isShown) all.add(v); if (v is android.view.ViewGroup) for (i in 0 until v.childCount) low(v.getChildAt(i), d, all); return all }
        fun at(v: View) = IntArray(2).also { v.getLocationInWindow(it) }.toList()
        pen(P(200f, 700f), P(800f, 700f)); val was = at(low(a.window.decorView, "Undo").maxBy { at(it)[1] }); tap("Hide everything"); val left = low(a.window.decorView, "Undo"); assertEquals(1, left.size); assertEquals(was, at(left[0])); for (n in listOf("Layers", "Pens", "Eraser", "My drawings", "Redo")) assertNull(n, find(a.window.decorView, n)); shot("ui_bare.png")
        // one can draw where the dock was
        val h = a.canvas.height; pen(P(300f, h - 60f), P(800f, h - 60f)); assertTrue(Color.green(colorAt(500f, h - 60f)) < 80); tap("Undo"); assertEquals(-1, colorAt(500f, h - 60f)); tap("Show the tools"); assertNotNull(find(a.window.decorView, "Layers")); assertEquals(was, at(low(a.window.decorView, "Undo").maxBy { at(it)[1] }))
    }

    @Test fun layerSettingsCanBeUndone() {
        val d = a.doc!!; pen(P(200f, 700f), P(800f, 700f)); tap("Layers"); tap("Add layer"); val l = d.activeLayer
        fun flips(name: String, get: () -> Any) { val was = get(); tap(name); assertNotEquals(name, was, get()); a.undo(); assertEquals(name, was, get()) }
        flips("Hide layer") { d.layers.map { it.visible } }; flips("Lock layer") { l.locked }; flips("Clip to the layer below") { l.clip }; flips("Lock transparency") { l.alphaLock }; flips("Merge with the layer below") { d.layers.size }; flips("Duplicate layer") { d.layers.size }; flips("Delete layer") { d.layers.size }
        // clipped paint shows only on the line; without the base it stands on its own
        tap("Clip to the layer below"); a.closePanel(); a.useColor(Color.RED, true); a.canvas.brush.size = 200f; pen(P(300f, 700f), P(600f, 700f)); assertEquals(-1, colorAt(450f, 640f)); assertTrue(Color.red(colorAt(450f, 700f)) > 240); d.active = 0; tap("Layers"); shot("ui_clip.png"); tap("Delete layer"); assertFalse(d.activeLayer.clip); assertTrue(Color.red(colorAt(450f, 640f)) > 240 && Color.green(colorAt(450f, 640f)) < 20); a.undo(); assertTrue(d.layers[1].clip); assertEquals(-1, colorAt(450f, 640f))
        // the texture has a panel of its own, as the sky does
        tap("Paper texture"); assertTrue(d.grain); val sizes = find(a.window.decorView, "Grain size") as com.wavecurve.draw.ui.AeroSlider; val steps = d.history.serial
        sizes.onGrab!!(true); for (v in listOf(1.5f, 2f, 3f)) sizes.onChange!!(v); sizes.onGrab!!(false); assertEquals(3f, d.grainSize); assertEquals("one step", steps + 1, d.history.serial); shot("ui_texture.png"); a.undo(); assertEquals(1f, d.grainSize); a.undo(); assertFalse(d.grain); assertNull(find(a.window.decorView, "Grain size")); tap("Layers")
        // paper: one step for a whole pull on the wheel
        val n = d.history.serial; tap("Paper color"); (find(a.window.decorView, "#C62828"))!!.performClick(); assertEquals(0xFFC62828.toInt(), d.paper); assertEquals(n + 1, d.history.serial); a.undo(); assertEquals(-1, d.paper)
    }

    @Test fun paperOneCanLookThrough() {
        val d = a.doc!!; a.useBrush(a.brushes.first { it.id == "round" }); a.canvas.brush.size = 120f; a.useColor(0xFFE04060.toInt(), true); pen(P(200f, 700f), P(800f, 700f)); d.sky.use(Backdrop.LOOKS[0].second); d.grain = true; d.crinkle = 3f
        assertFalse(d.bare); tap("Layers"); tap("Paper color"); shot("ui_paper.png"); tap("Transparent"); assertTrue(d.bare); assertFalse("a sky would cover it", d.sky.on); shot("ui_paper_clear.png"); a.closePanel()
        val screen = Bitmap.createBitmap(a.canvas.width, a.canvas.height, Bitmap.Config.ARGB_8888); settle(); a.canvas.draw(Canvas(screen)); val seen = HashSet<Int>(); for (x in 100..260 step 7) seen.add(screen.getPixel(x, 1100)); assertEquals("two kinds of squares, untouched by the texture $seen", setOf(-1, 0xFFE1E7EB.toInt()), seen); assertTrue(Color.red(colorAt(500f, 700f)) > 180); shot("ui_clear.png")
        tap("Layers"); shot("ui_clear_layers.png"); a.closePanel(); tap("Save an area as image"); val s = find(a.window.decorView, "PNG"); assertNotNull(s); s!!.performClick(); shot("ui_clear_export.png"); a.closePanel(); a.canvas.frame = null; settle()
        a.undo(); assertTrue(d.sky.on); assertFalse(d.bare); a.redo(); assertTrue(d.bare); a.storage.save(d, Render.thumbnail(d, 200)); a.storage.flush(); val back = a.storage.load(d.dir.name, 99)!!; assertTrue(back.bare); assertEquals(3f, back.crinkle); assertEquals(1f, back.grainSize)
    }

    @Test fun paperPenHasTheOptionsOfThePaper() {
        val b = a.brushes.first { it.id == "crinkle" }; a.useBrush(b); a.canvas.brush.size = 500f; a.useColor(0xFF5A4632.toInt(), true); a.doc!!.paper = 0xFFE9DCC3.toInt(); tap("Pens"); fun s(n: String) = find(a.window.decorView, n) as com.wavecurve.draw.ui.AeroSlider
        s("Crinkle").onChange!!(4f); s("Grain size").onChange!!(2.5f); assertEquals(4f, b.crinkle); assertEquals(2.5f, b.grainSize); val p = Brush.all(1f).first { it.id == "crinkle" }; p.fromJson(b.toJson()); assertEquals(4f, p.crinkle); assertEquals(2.5f, p.grainSize)
        pen(P(200f, 500f), P(900f, 500f)); a.closePanel(); tap("Pens"); settle(200); shot("ui_paperpen.png"); a.closePanel(); a.useBrush(a.brushes.first { it.id == "round" }); tap("Pens"); assertNull(find(a.window.decorView, "Grain size"))
    }

    @Test fun shapeRecognitionIsOffAfterAnUpdate() {
        val p = a.getSharedPreferences("draw", 0); a.settings.straighten = true; a.settings.save()
        fun now() = Settings(a, a.brushes).straighten
        assertTrue(now())
        p.edit().putString("state", org.json.JSONObject(p.getString("state", "")!!).put("version", 6).toString()).commit(); assertFalse("it was on without having been asked for", now())
    }

    @Test fun layersAreDraggedAndSwiped() {
        val d = a.doc!!; repeat(3) { val l = d.newLayer(); d.layers.add(l) }; d.layers[2].clip = true; d.active = 0; val (l1, l2, l3, l4) = d.layers.toList(); tap("Layers")
        fun ev(v: View, k: Int, x: Float, y: Float) { val o = IntArray(2); v.getLocationOnScreen(o); val e = MotionEvent.obtain(now, ++now, k, x + o[0], y + o[1], 0); e.offsetLocation(-o[0].toFloat(), -o[1].toFloat()); v.dispatchTouchEvent(e); e.recycle() }
        fun grips(v: View, all: ArrayList<View> = ArrayList()): ArrayList<View> { if (v.contentDescription == "Drag to another place") all.add(v); if (v is android.view.ViewGroup) for (i in 0 until v.childCount) grips(v.getChildAt(i), all); return all }
        // the top one goes to the very bottom
        val g = grips(a.window.decorView); assertEquals(4, g.size); ev(g[0], 0, 5f, 5f); for (i in 1..20) ev(g[0], 2, 5f, 5f + i * 60); shot("ui_drag.png"); ev(g[0], 1, 5f, 1205f); settle(); assertEquals(listOf(l4, l1, l2, l3), d.layers.toList()); assertEquals(l1, d.activeLayer); a.undo(); assertEquals(listOf(l1, l2, l3, l4), d.layers.toList())
        // one that holds another takes it along
        d.active = 0; val h = grips(a.window.decorView); ev(h[2], 0, 5f, 5f); for (i in 1..10) ev(h[2], 2, 5f, 5f - i * 60); ev(h[2], 1, 5f, -595f); settle(); assertEquals(listOf(l1, l4, l2, l3), d.layers.toList()); a.undo(); settle()
        // pushed to the right it is doubled, to the left it is gone
        fun row(name: String) = generateSequence(find(a.window.decorView, name) ?: find(a.window.decorView, "$name, selected")!!) { it.parent as? View }.first { it is com.wavecurve.draw.ui.SwipeRow }
        fun push(name: String, by: Float) { val v = row(name); ev(v, 0, 300f, 40f); for (i in 1..10) ev(v, 2, 300f + by * i / 10, 40f); ev(v, 1, 300f + by, 40f); settle() }
        push(l4.name, 500f); assertEquals(5, d.layers.size); a.undo(); settle(); push(l4.name, -500f); assertEquals(3, d.layers.size); a.undo(); settle(); assertEquals(4, d.layers.size); push(l4.name, 100f); assertEquals(4, d.layers.size)
    }

    @Test fun mirrorDrawsBothSides() {
        a.canvas.smoother.strength = 0f; val g = a.doc!!.symmetry; g.mode = Symmetry.Mode.MIRROR; g.x = a.canvas.toX(540f, 0f); g.y = a.canvas.toY(0f, 1000f)
        pen(P(200f, 700f), P(400f, 900f)); assertTrue(Color.green(colorAt(300f, 800f)) < 60); assertTrue(Color.green(colorAt(780f, 800f)) < 60); a.undo(); assertEquals(0, tiles())
    }

    @Test fun twistTurnsTheCanvas() {
        val f = MotionEvent.TOOL_TYPE_FINGER
        fun twist(deg: Int) {
            fun at(d: Double) = listOf(P((540 - 250 * Math.cos(Math.toRadians(d))).toFloat(), (1100 - 250 * Math.sin(Math.toRadians(d))).toFloat()), P((540 + 250 * Math.cos(Math.toRadians(d))).toFloat(), (1100 + 250 * Math.sin(Math.toRadians(d))).toFloat()))
            now += 400
            send(0, f, at(0.0).take(1)); send(5 or (1 shl 8), f, at(0.0)); val n = Math.abs(deg); for (i in 1..n) send(2, f, at(i * Math.signum(deg.toDouble())))
            send(6 or (1 shl 8), f, at(deg.toDouble())); send(1, f, at(deg.toDouble()).take(1))
        }
        val wx = a.canvas.toX(540f, 1100f); val wy = a.canvas.toY(540f, 1100f)
        twist(5); assertEquals("small wobble is ignored", 0f, a.doc!!.view.angle, 0f)
        twist(47); assertEquals(40f, a.doc!!.view.angle, 1.5f); assertEquals("zoom stays", 1f, a.canvas.zoom, .01f)
        assertEquals("turns around the fingers", wx, a.canvas.toX(540f, 1100f), 1f); assertEquals(wy, a.canvas.toY(540f, 1100f), 1f)
        // drawing on the turned canvas lands under the pen
        pen(P(200f, 700f, .9f), P(900f, 760f, .9f)); assertTrue(Color.green(colorAt(550f, 730f)) < 60); assertEquals(-1, colorAt(550f, 800f))
        // screen shows it there as well
        val v = Bitmap.createBitmap(a.canvas.width, a.canvas.height, Bitmap.Config.ARGB_8888); a.canvas.draw(Canvas(v)); assertTrue(Color.green(v.getPixel(550, 730)) < 60); assertEquals(-1, v.getPixel(550, 800))
        twist(-45); assertEquals("clicks in when nearly straight", 0f, a.doc!!.view.angle, 0f)
    }

    @Test fun presetsKeepAPenAsItWas() {
        val b = a.brushes.first { it.id == "ink" }; a.useBrush(b); b.size = 44f; b.blend = PenBlend.MULTIPLY; b.curve.set(0f, .3f, .2f, .4f, .6f, .5f, 1f, .9f)
        val q = Preset("x", "Mine", "ink", b.toJson(), Color.RED); a.settings.presets.add(q)
        b.reset(3f); a.usePreset(q)
        assertEquals(44f, a.canvas.brush.size, .01f); assertEquals(PenBlend.MULTIPLY, a.canvas.brush.blend); assertEquals(.3f, a.canvas.brush.curve(0f), .01f); assertEquals(Color.RED, a.canvas.color)
        val again = Settings(a, Brush.all(3f)); a.settings.save(); shadowOf(Looper.getMainLooper()).idle(); assertEquals(2, Settings(a, Brush.all(3f)).presets.size); assertNotNull(again)
    }

    @Test fun browserFindsHiddenFolders() {
        org.robolectric.shadows.ShadowEnvironment.setExternalStorageState("mounted")
        val home = android.os.Environment.getExternalStorageDirectory(); val dir = File(home, ".secret/refs").apply { mkdirs() }; File(home, ".secret/.nomedia").createNewFile()
        val b = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        File(dir, "pose.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; File(dir, "pose.png").copyTo(File(dir, "cached_without_ending"), true); File(dir, "note.txt").writeText("x".repeat(200))
        assertTrue(Browser.isImage(File(dir, "cached_without_ending"))); assertFalse(Browser.isImage(File(dir, "note.txt")))
        a.settings.folder = home.path; a.openBrowser(); repeat(3) { settle() }
        fun grid(v: View): android.widget.GridView? { if (v is android.widget.GridView) return v; if (v is android.view.ViewGroup) for (i in 0 until v.childCount) grid(v.getChildAt(i))?.let { return it }; return null }
        val g = grid(a.window.decorView)!!
        fun names() = (0 until g.count).map { val x = g.adapter.getItem(it)!!; x.javaClass.getDeclaredField("file").apply { isAccessible = true }.get(x) as File }
        fun tap(n: String) { val i = names().indexOfFirst { it.name == n }; assertTrue("$n in ${names()}", i >= 0); g.performItemClick(g.getChildAt(i), i, 0); repeat(3) { settle() } }
        tap(".secret"); shot("ui_browser_hidden.png"); tap("refs"); assertEquals(setOf("pose.png", "cached_without_ending"), names().map { it.name }.toSet()); shot("ui_browser.png")
        tap("pose.png"); assertNotNull("image is being placed", a.canvas.floating); assertEquals(120f, a.canvas.floating!!.w, 0f)
        // the image lies on a locked layer of its own, below the empty layer one was on, and drawing leaves it alone
        val doc = a.doc!!; val was = doc.layers.size; val mine = doc.activeLayer; a.place(); repeat(2) { settle() }; assertEquals(was + 1, doc.layers.size); assertSame(mine, doc.activeLayer); val image = doc.layers[doc.active - 1]; assertTrue(image.locked && image.tiles.isNotEmpty() && mine.tiles.isEmpty()); val before = image.tiles.values.map { it.bmp }
        pen(P(400f, 1000f), P(700f, 1000f)); settle(); assertTrue(mine.tiles.isNotEmpty()); assertEquals(before, image.tiles.values.map { it.bmp })
        // where something has been drawn already, a new layer comes above the next one; one step takes both back
        a.placeImage(Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }); a.place(); settle(); assertEquals(was + 3, doc.layers.size); assertTrue(doc.activeLayer !== mine && doc.activeLayer.tiles.isEmpty() && doc.layers[doc.active - 1].locked); a.undo(); assertEquals(was + 1, doc.layers.size); assertSame(mine, doc.activeLayer); a.redo(); assertEquals(was + 3, doc.layers.size); assertTrue(doc.layers[doc.active - 1].locked)
    }

    @Test fun importAsksAndroidOnceThenFallsBack() {
        fun find(v: View): View? { if (v.contentDescription?.toString() == "Import image") return v; if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }; return null }
        shadowOf(a.getSystemService(android.app.AppOpsManager::class.java)).setMode("android:manage_external_storage", android.os.Process.myUid(), a.packageName, android.app.AppOpsManager.MODE_ERRORED)
        assertFalse(Browser.allowed()); while (shadowOf(a).nextStartedActivity != null) {}
        find(a.window.decorView)!!.performClick(); settle()
        assertEquals(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, shadowOf(a).nextStartedActivity.action)
        c.pause().resume(); settle()
        assertEquals("without access the system dialog opens", android.content.Intent.ACTION_OPEN_DOCUMENT, shadowOf(a).nextStartedActivity.action)
    }

    @Test fun strokesSnapToVanishingPoint() {
        val g = a.doc!!.perspective; g.count = 1; g.x[0] = a.canvas.toX(540f, 0f); g.y[0] = a.canvas.toY(0f, 600f); g.snap = true
        pen(P(140f, 1400f), P(260f, 1130f), P(330f, 1050f), P(420f, 820f))   // roughly aimed at the point
        // the true line from start to vanishing point
        for (t in listOf(.2f, .4f, .6f)) { val x = 140 + 400 * t; val y = 1400 - 800 * t; assertTrue("on the line at $t", Color.green(colorAt(x, y)) < 110) }
    }

    @Test fun lockedLayerStaysUntouched() {
        a.doc!!.activeLayer.locked = true; pen(P(100f, 600f), P(900f, 600f)); assertEquals(0, tiles()); assertFalse(a.doc!!.history.canUndo)
        a.onFillAt(0f, 0f); settle(); assertEquals(0, tiles())
        a.doc!!.activeLayer.locked = false; a.doc!!.activeLayer.visible = false; pen(P(100f, 600f), P(900f, 600f)); assertEquals(0, tiles())
    }

    @Test fun undoneChangesAreSavedToo() {
        // a piece moves away and comes back; every step is written, and what is on storage is always what was seen
        a.canvas.smoother.strength = 0f; pen(P(200f, 700f), P(1000f, 700f)); pen(P(200f, 1200f), P(1000f, 1200f)); a.saveNow(false); a.lift(a.doc!!.activeLayer, null); a.canvas.floating!!.stretch(1, -500f, 0f); a.place(); a.saveNow(false); a.undo(); val seen = Render.region(a.doc!!, android.graphics.RectF(-700f, -1300f, 700f, 1300f), 700, 1300, false); a.saveNow(false)
        c.pause().stop(); val d = com.wavecurve.draw.engine.Storage(File(a.filesDir, "drawings")).let { it.load(it.list().first().id, 500) }!!
        assertTrue(seen.sameAs(Render.region(d, android.graphics.RectF(-700f, -1300f, 700f, 1300f), 700, 1300, false))); c.start().resume()
    }

    @Test fun drawingSurvivesRestart() {
        pen(P(100f, 600f), P(900f, 700f)); a.brushes.first { it.id == "marker" }.size = 33f
        val before = a.doc!!.layers[0].tiles.size; val id = a.doc!!.dir.name; a.doc!!.activeLayer.opacity = .7f
        c.pause().stop(); a.storage.flush()
        c = Robolectric.buildActivity(MainActivity::class.java).setup(); a = c.get(); repeat(8) { settle(300) }
        assertEquals(id, a.doc!!.dir.name); assertEquals(before, a.doc!!.layers[0].tiles.size); assertEquals(.7f, a.doc!!.activeLayer.opacity, .001f); assertEquals(33f, a.brushes.first { it.id == "marker" }.size, .01f)
    }
}
