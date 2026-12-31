package com.wavecurve.draw

import android.graphics.*
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.wavecurve.draw.engine.*
import com.wavecurve.draw.ui.*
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

/**
 * Filters for layers and as a pen, G'MIC, panels of any size, and own fonts, all in the running app. G'MIC itself is only
 * tried out if its library for this computer lies where GMIC_HOST says (tools/gmic/build.sh with the word check makes it).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-420dpi")
class WorkshopTest {
    private lateinit var a: MainActivity
    private val out = File(System.getProperty("java.io.tmpdir"), "drawshots").apply { mkdirs() }
    private fun settle() { StrokeSample.settle(); repeat(8) { shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS); Thread.sleep(20) } }
    private fun shot(n: String) { settle(); val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(out, "new_$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun find(v: View, d: String): View? { if ((v.contentDescription?.toString() == d || v is android.widget.TextView && v.text.toString() == d) && v.isShown) return v; if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), d)?.let { return it }; return null }
    private fun tap(d: String) { (find(a.window.decorView, d) ?: error("no '$d'")).performClick(); settle() }
    private fun drag(v: View, x0: Float, y0: Float, x1: Float, y1: Float) { touch(v, x0, y0, x1, y1); settle() }
    private fun touch(v: View, x0: Float, y0: Float, x1: Float, y1: Float) { val t = SystemClock.uptimeMillis(); fun go(w: Int, x: Float, y: Float, n: Int) { v.dispatchTouchEvent(MotionEvent.obtain(t, t + n * 16L, w, x, y, 0)) }; go(MotionEvent.ACTION_DOWN, x0, y0, 0); for (i in 1..10) go(MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 10, y0 + (y1 - y0) * i / 10, i); go(MotionEvent.ACTION_UP, x1, y1, 11) }
    /** The panel with the pens, on its first page. */
    private fun openPens() { if (a.panel != null) a.closePanel(); a.toggle("pen") { penPanel(a, it) }; settle(); (find(a.panel!!, "Pens") as? android.widget.TextView)?.performClick(); settle() }
    private fun start() { a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); settle() }

    private fun scene() {
        val d = a.doc!!; Render.stamp(d, d.activeLayer, Matrix(), RectF(-420f, -900f, 420f, 100f)) { c -> val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(0f, -900f, 0f, 100f, 0xFF3FA9F5.toInt(), 0xFFFFE7C4.toInt(), Shader.TileMode.CLAMP); c.drawRoundRect(-420f, -900f, 420f, 100f, 60f, 60f, p); p.shader = null
            p.color = 0xFFF25C54.toInt(); c.drawCircle(-150f, -600f, 150f, p); p.color = 0xFFFFD166.toInt(); c.drawCircle(-90f, -660f, 66f, p); p.color = 0xFF2D6A4F.toInt(); val q = Path(); q.moveTo(0f, 0f); q.lineTo(200f, -560f); q.lineTo(400f, 0f); q.close(); c.drawPath(q, p)
            p.color = 0xFF14213D.toInt(); p.textSize = 130f; c.drawText("Aqua", -380f, -230f, p); p.style = Paint.Style.STROKE; p.strokeWidth = 9f; for (i in 0..7) c.drawLine(-380f + i * 100, 40f, -330f + i * 100, -90f, p) }!!.let { d.history.push(it) }; a.canvas.invalidate(); settle()
    }
    private fun pixels() = Render.region(a.doc!!, RectF(-512f, -1024f, 512f, 256f), 256, 320, true).let { b -> IntArray(256 * 320).also { b.getPixels(it, 0, 256, 0, 0, 256, 320) } }

    @Test fun penPanels() {
        start(); scene(); openPens(); shot("pens")
        tap("Nature"); repeat(5) { settle() }; shot("pens_nature")
        for (id in listOf("k_filter", "k_tone", "k_hatch", "k_clone", "k_web", "k_chalk", "k_wet")) { a.useBrush(a.brushes.first { it.id == id }); openPens(); shot("pens_$id") }
    }

    /** The page where a second pen is chosen. */
    @Test fun mixingPens() {
        start(); a.useBrush(a.brushes.first { it.id == "leaves" }); openPens(); tap("Mix"); shot("mix_none"); assertNotNull(find(a.panel!!, "Alone")); tap("Smudge"); val b = a.activePen; assertEquals("smudge", b.mate!!.pen.id); shot("mix_smudge")
        tap("Deform"); assertEquals("warp", b.mate!!.pen.id); tap("Twirl"); assertEquals(.75f, b.mate!!.pen.amount, 0f); shot("mix_deform"); tap("Filter"); shot("mix_filter"); tap("Blur"); shot("mix_blur"); tap("Smudge")
        a.closePanel(); a.canvas.color = 0xFF2E7D4F.toInt(); val v = a.canvas; drag(v, v.width * .15f, v.height * .4f, v.width * .85f, v.height * .52f); assertTrue(a.doc!!.activeLayer.tiles.isNotEmpty()); shot("mix_drawn")
        a.toggle("pen") { penPanel(a, it) }; settle(); tap("Pens"); assertNotNull(find(a.panel!!, "With Smudge, 60%")); shot("mix_pens"); tap("With Smudge, 60%"); assertNotNull(find(a.panel!!, "Alone")); tap("Alone"); assertNull(b.mate)
        a.useBrush(a.brushes.first { it.id == "blur" }); if (a.panel != null) a.closePanel(); a.toggle("pen") { penPanel(a, it) }; settle(); shot("mix_blurfirst"); (find(a.panel!!, "Pens") as View).performClick(); a.closePanel()
    }

    /** An edge hides some of a panel, which is scrolled to instead; a corner scales all of it; two taps bring back its usual size. */
    @Test fun panelsCanBePulled() {
        start(); scene(); openPens(); fun p(): Panel { return a.panel!! }; val holder = p().parent as View; val w = p().width; val h = p().height
        fun inner() = p().getChildAt(0)
        fun scroll() = p().body.parent as android.widget.ScrollView
        // from the right: narrower, nothing inside gets smaller, and the bar at the bottom moves it
        drag(holder, p().right - 1f, p().top + h / 2f, p().right - 301f, p().top + h / 2f); assertEquals(w - 300f, p().width.toFloat(), 12f); assertEquals(w, inner().width); assertEquals(1f, inner().scaleX, 0f); assertEquals(0f, inner().translationX, 0f); assertEquals("the height follows the content", 0f, a.settings.rooms["pen"]!!.high, .1f); shot("pulled_right")
        val y = p().bottom - 9.5f * Aero.d; drag(holder, p().left + p().width * .4f, y, p().left + p().width * .9f, y); assertEquals("all the way", w - p().width.toFloat(), -inner().translationX, 50f); shot("pulled_right_end"); drag(holder, p().left + p().width * .6f, y, p().left.toFloat(), y); assertEquals(0f, inner().translationX, 1f)
        // a finger moves it too, and the button that closes it can always be reached
        val m = p().top + 20 * Aero.d; drag(holder, p().left + 400f, m, p().left + 200f, m); assertTrue("${inner().translationX}", inner().translationX < -100); val x = find(p(), "Close")!!; val at = IntArray(2); val me = IntArray(2); x.getLocationInWindow(at); p().getLocationInWindow(me); assertTrue(at[0] > me[0] && at[0] + x.width <= me[0] + p().width + 1)
        // back out again, and then lower
        drag(holder, p().right - 1f, p().top + h / 2f, p().right + 400f, p().top + h / 2f); assertEquals(w, p().width); assertEquals(0f, inner().translationX, 0f); assertNull(a.settings.rooms["pen"])
        drag(holder, p().left + w * .3f, p().top + 1f, p().left + w * .3f, p().top + 301f); assertEquals(h - 300f, p().height.toFloat(), 14f); assertEquals(1f, p().zoom, 0f); assertTrue(p().body.height > scroll().height + 100); shot("pulled_low")
        val b = p().right - 9f * Aero.d; drag(holder, b, p().top + 70 * Aero.d, b, p().bottom - 5f); assertEquals("the bar at the right", p().body.height - scroll().height, scroll().scrollY); shot("pulled_low_end")
        val low = p().height; a.closePanel(); tap("Pens"); assertEquals("remembered", low.toFloat(), p().height.toFloat(), 3f); val again = p().parent as View; fun reset() { val s = p().parent as View; repeat(2) { touch(s, p().left + p().width / 2f, p().top + 2f, p().left + p().width / 2f, p().top + 2f) }; settle() }
        reset(); shot("pulled_back"); assertNull(a.settings.rooms["pen"]); assertEquals(w, p().width); assertEquals(h.toFloat(), p().height.toFloat(), 3f); again.hashCode()
        fun edges(): IntArray { p().getLocationInWindow(me); return intArrayOf(me[0], me[1], me[0] + p().width, me[1] + p().height) }
        // a corner: everything shrinks alike, and the corner on the other side stays where it is
        for ((n, c) in listOf(floatArrayOf(0f, 0f), floatArrayOf(1f, 0f), floatArrayOf(1f, 1f), floatArrayOf(0f, 1f)).withIndex()) {
            val s = p().parent as View; val was = edges(); val x0 = if (c[0] == 0f) p().left + 8f else p().right - 8f; val y0 = if (c[1] == 0f) p().top + 8f else p().bottom - 8f; val k = .35f
            drag(s, x0, y0, x0 + (if (c[0] == 0f) k else -k) * w, y0 + (if (c[1] == 0f) k else -k) * h); assertEquals("corner $n", 1 - k, p().zoom, .03f); assertEquals(w * p().zoom, p().width.toFloat(), 3f); assertEquals(h * p().zoom, p().height.toFloat(), 6f); assertEquals("nothing to scroll sideways", 0f, inner().translationX, 0f); assertEquals(w, inner().width); assertEquals(p().zoom, inner().scaleY, 0f)
            val now = edges(); for (e in intArrayOf(if (c[0] == 0f) 2 else 0, if (c[1] == 0f) 3 else 1)) assertEquals("corner $n, edge $e", was[e].toFloat(), now[e].toFloat(), 6f); if (n == 0 || n == 2) shot("pulled_corner$n")
            // what is in it still works
            if (n == 0) { val v = find(p(), "Presets")!!; val q = IntArray(2); v.getLocationInWindow(q); s.getLocationInWindow(me); drag(s, q[0] - me[0] + v.width * .3f, q[1] - me[1] + v.height * .3f, q[0] - me[0] + v.width * .3f, q[1] - me[1] + v.height * .3f); assertNotNull(find(p(), "Default, starting pen")); (find(p(), "Pens") as View).performClick(); settle() }
            reset(); assertEquals(1f, p().zoom, 0f); assertEquals(w, p().width)
        }
        // both at once, kept for the next time
        val s = p().parent as View; drag(s, p().left + 8f, p().top + 8f, p().left + 8f + .3f * w, p().top + 8f + .3f * h); val z = p().zoom; drag(s, p().right - 1f, p().top + p().height / 2f, p().right - 200f, p().top + p().height / 2f); assertEquals(z, p().zoom, 0f); assertEquals(w * z - 200, p().width.toFloat(), 14f); shot("pulled_both"); a.settings.save(); assertEquals(z, Settings(a, Brush.all(Aero.d)).rooms["pen"]!!.zoom, .001f)
    }

    private fun box(): Rect { val at = IntArray(2); val p = a.panel!!; p.getLocationInWindow(at); return Rect(at[0], at[1], at[0] + p.width, at[1] + p.height) }
    /** Drags the open panel by its bar, which lies in the middle of what one sees of it. */
    private fun carry(dx: Float, dy: Float) { val b = box(); val root = a.window.decorView; val x = (max(b.left, 0) + min(b.right, root.width)) / 2f; drag(root, x, b.top + 5 * Aero.d, x + dx, b.top + 5 * Aero.d + dy) }
    private fun put(x: Float?, y: Float?) { repeat(4) { val b = box(); val dx = if (x == null) 0f else x - b.left; val dy = if (y == null) 0f else y - b.top; if (abs(dx) > 1 || abs(dy) > 1) carry(dx, dy) } }

    /** The bar at the top moves a panel anywhere, all others open there as well, and close to its old place it snaps back. */
    private fun moving(name: String) {
        start(); scene(); val root = a.window.decorView
        fun p(): Panel = a.panel!!
        openPens(); shot("moved_${name}_home"); val home = box(); val w = home.width(); val h = home.height(); println("$name $home of ${root.width} x ${root.height}, d ${Aero.d}"); val e = 4 * Aero.d; put(e, e)
        assertEquals("up to the edge", e, box().left.toFloat(), 2f); assertEquals(e, box().top.toFloat(), 2f); assertEquals(w.toFloat(), p().width.toFloat(), 2f); assertTrue("as high as before, or higher where the bars were in its way", if (name == "sideways") p().height >= h - 3 else abs(p().height - h) <= 3); shot("moved_${name}_corner"); assertEquals(1f, p().zoom, 0f); assertNull("its size is its own", a.settings.rooms["pen"])
        // the buttons in it work, and so does the paper beside it
        tap("Pressure"); assertEquals(e, box().top.toFloat(), 2f); (find(p(), "Pens") as View).performClick(); settle(); val n = a.doc!!.history.canUndo; a.undo(); settle(); assertFalse(a.doc!!.history.canUndo); assertTrue(n); a.useBrush(a.brushes.first { it.id == "round" }); val y = box().bottom + 60f; drag(root, root.width * .3f, y, root.width * .7f, y); assertTrue("draws below the panel", a.doc!!.history.canUndo); assertNotNull("which stays open", a.panel)
        // another one opens in the same place, and it stays there for the next start
        put(root.width - e - w, box().top + if (name == "sideways") 40f else 500f); assertEquals("the right edge", root.width - e, box().right.toFloat(), 2f); val top = box().top; tap("Layers"); assertEquals("the same edge", root.width - e, box().right.toFloat(), 2f); assertEquals(top.toFloat(), box().top.toFloat(), 2f); val y2 = box().bottom + 50f; drag(root, root.width * .3f, y2, root.width * .7f, y2); repeat(4) { settle() }; assertTrue(a.showing("layers")); shot("moved_${name}_layers"); a.settings.save(); val s = Settings(a, Brush.all(Aero.d)).spots.values.first(); assertEquals(1f, s.side, .001f); assertEquals(top / Aero.d, s.top, 1f)
        // pulled at the left it gets narrower, at a corner everything grows, and the other side stays
        openPens(); var b = box(); drag(root, b.left + 2f, b.exactCenterY(), b.left + 202f, b.exactCenterY()); assertEquals(b.right.toFloat(), box().right.toFloat(), 2f); assertEquals(b.width() - 200f, p().width.toFloat(), 4f); assertEquals(1f, p().zoom, 0f); shot("moved_${name}_narrow")
        put(max(e, box().left - 300f), null); b = box(); drag(root, b.right - 2f, b.exactCenterY(), b.right + 198f, b.exactCenterY()); assertEquals(b.left.toFloat(), box().left.toFloat(), 2f); assertEquals(w.toFloat(), p().width.toFloat(), 4f)
        b = box(); drag(root, b.left + 8f, b.top + 8f, b.left + 8f + .3f * b.width(), b.top + 8f + .3f * b.height()); assertEquals(.7f, p().zoom, .03f); assertEquals(b.right.toFloat(), box().right.toFloat(), 4f); assertEquals(b.bottom.toFloat(), box().bottom.toFloat(), 6f); assertEquals(w * p().zoom, p().width.toFloat(), 4f); shot("moved_${name}_small")
        b = box(); drag(root, b.left + b.width() * .25f, b.top + 1f, b.left + b.width() * .25f, b.top + 81f); assertEquals("lower from above", b.bottom.toFloat(), box().bottom.toFloat(), 4f); assertEquals(b.height() - 80f, p().height.toFloat(), 6f)
        // two taps bring back its size and its place
        b = box(); repeat(2) { touch(root, b.exactCenterX(), b.top + 6f, b.exactCenterX(), b.top + 6f) }; settle(); assertEquals(home, box()); assertTrue(a.settings.spots.isEmpty()); assertNull(a.settings.rooms["pen"])
        carry(-60f, -400f); assertNotEquals(home, box()); val far = box(); repeat(3) { if (a.settings.spots.isNotEmpty()) carry(home.left - box().left + 9f, home.top - box().top - 12f) }; assertEquals("snaps back", home, box()); assertTrue(a.settings.spots.isEmpty())
        // saving a part of the drawing: the frame keeps clear of the panel
        put(e, null); a.closePanel(); tap("Save an area as image"); settle(); shot("moved_${name}_export"); val f = a.canvas.frame!!; val v = a.doc!!.view; val c = a.canvas; b = box(); val fr = RectF((f.left - v.cx) * v.zoom + c.width / 2f, (f.top - v.cy) * v.zoom + c.height / 2f, (f.right - v.cx) * v.zoom + c.width / 2f, (f.bottom - v.cy) * v.zoom + c.height / 2f); assertFalse("$fr $b", RectF.intersects(fr, RectF(b)))
    }
    /** A panel can be pushed out of the screen until a fifth of it is left, keeps its size, and comes back. */
    private fun leaving(name: String) {
        start(); scene(); val root = a.window.decorView; val d = Aero.d; val e = 4 * d; val wide = root.width; val high = root.height; fun p(): Panel { return a.panel!! }
        fun toEdge(k: Int) { val b = box(); val x = (max(b.left, 0) + min(b.right, wide)) / 2f; carry(if (k > 0) wide - 14 * d - x else 14 * d - x, 0f) }
        openPens(); put(e, e); val w = p().width; val h = p().height; val strip = max(w * .2f, 36 * d); val low = max(h * .2f, 36 * d); fun same() { assertEquals(w, p().width); assertEquals(h, p().height); assertEquals(1f, p().zoom, 0f); assertNull(a.settings.rooms["pen"]) }
        // to the right, in one go, and drawing goes on where it was
        val inside = wide - e - w; if (inside > e + 1) put(inside, null); toEdge(1); assertEquals("out at the right", wide - strip, box().left.toFloat(), 3f); same(); shot("out_${name}_right"); val steps = a.doc!!.history.serial; drag(root, wide * .3f, high * .4f, wide * .6f, high * .4f); assertNotEquals("the paper is free", steps, a.doc!!.history.serial); assertNotNull(a.panel)
        a.settings.save(); val kept = Settings(a, Brush.all(d)).spots.values.first(); assertEquals(1 - strip / w, kept.gone, .03f); assertTrue(kept.side > 1.5f)
        // what is left of it can be pulled at anywhere
        val y = min(box().top + 120 * d, box().bottom - 20 * d); var x = box().left; drag(root, wide - 9 * d, y, wide - 9 * d - w * .5f, y); assertEquals("follows the finger", x - w * .5f, box().left.toFloat(), 4f); same(); shot("out_${name}_half")
        // half of it works as usual
        val v = find(p(), "Presets")!!; val q = IntArray(2); v.getLocationInWindow(q); drag(root, q[0] + v.width * .4f, q[1] + v.height * .5f, q[0] + v.width * .4f, q[1] + v.height * .5f); assertNull("another page", find(p(), "Search")); (find(p(), "Pens") as View).performClick(); settle(); x = box().left
        // to the left, and a tap brings it back
        put(e, null); toEdge(-1); assertEquals("out at the left", strip - w, box().left.toFloat(), 3f); same(); shot("out_${name}_left"); drag(root, 9 * d, y, 9 * d, y); settle(); assertEquals("back again", e, box().left.toFloat(), 2f); same()
        // at the bottom, and its button brings it back; the next time that closes it
        val top = box().top; carry(0f, high - 3 * d - top); assertEquals("out at the bottom", high - low, box().top.toFloat(), 3f); same(); shot("out_${name}_bottom"); a.toggle("pen") { penPanel(a, it) }; settle(); assertNotNull(a.panel); assertTrue("all of it", box().bottom <= high - e + 2); same()
        // at the top it stops, or one could not take hold of it any more
        carry(0f, -3000f); assertEquals(e, box().top.toFloat(), 2f)
        // a little way out, the next panel opens there as well; far out, all of it is shown
        put(e, null); put(-.3f * w, null); assertEquals(-.3f * w, box().left.toFloat(), 4f); a.closePanel(); tap("Layers"); assertEquals("as far out", -.3f, (box().left - e) / p().width, .03f); toEdge(-1); assertTrue(box().right < p().width * .3f); a.closePanel(); openPens(); assertEquals("in sight", e, box().left.toFloat(), 2f); same()
        // two taps on the bar still bring it home
        val b = box(); repeat(2) { touch(root, b.exactCenterX(), b.top + 6f, b.exactCenterX(), b.top + 6f) }; settle(); assertTrue(a.settings.spots.isEmpty()); a.closePanel()
    }
    @Test fun panelsGoOutOfTheScreen() = leaving("phone")
    @Test @Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-hdpi") fun panelsGoOutOfTheScreenOnATablet() = leaving("tablet")
    @Test @Config(sdk = [35], qualifiers = "w880dp-h400dp-land-xhdpi") fun panelsGoOutOfTheScreenSideways() = leaving("sideways")

    @Test fun panelsCanBeMoved() = moving("phone")
    @Test @Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-hdpi") fun panelsCanBeMovedOnATablet() = moving("tablet")
    @Test @Config(sdk = [35], qualifiers = "w880dp-h400dp-land-xhdpi") fun panelsCanBeMovedSideways() = moving("sideways")

    /** No panel falls apart when it is small, narrow and low all at once. */
    @Test fun everyPanelCanBeSmall() {
        start(); scene(); a.brushes.first { it.id == "k_tone" }.let { a.useBrush(it) }; val room = Room(20f, 200f, 0f, 170f, .7f); for (id in listOf("pen", "layers", "tone", "color", "perspective", "filter", "fill", "lasso", "smooth")) a.settings.rooms[id] = room
        fun check(n: String) { settle(); val p = a.panel ?: error("no panel for $n"); val s = p.parent as View; assertEquals(n, s.width - 220 * Aero.d, p.width.toFloat(), 3f); assertTrue("$n is ${p.height / Aero.d} high", p.height <= 171 * Aero.d); assertEquals(n, s.width, p.getChildAt(0).width); assertEquals(n, .7f, p.getChildAt(0).scaleX, 0f); shot("small_$n") }
        openPens(); check("pens"); tap("Pressure"); check("pressure"); tap("Color"); check("color"); tap("Layers"); check("layers"); tap("Filters and G'MIC"); tap("Filters"); tap("Halftone"); check("filters"); tap("Take the filter back"); a.closePanel()
        tap("Line smoother"); check("smooth"); guide = POSE; tap("Perspective, figures and filters"); check("pose"); tap("Pose 1"); check("pose1"); a.doc!!.pose.on = false; tap("Face"); check("face"); tap("Child"); check("face1"); for (t in listOf("Shape", "Mood", "View", "Lines")) { tap(t); check("face_$t") }; tap("Faces"); a.doc!!.face.on = false; guide = 0; a.closePanel(); a.pickTool(Tool.FILL); a.toggle("fill") { fillPanel(a, it) }; check("fill"); a.closePanel(); a.toggle("tone") { tonePanel(a, it) }; check("tone")
    }

    @Test fun filtersFollowTheFinger() {
        start(); val d = a.doc!!; tap("Layers"); tap("Filters and G'MIC"); tap("Filters"); tap("Blur"); assertFalse(a.sieve.active); assertFalse("nothing to filter", d.history.canUndo); a.closePanel()
        scene(); val was = pixels(); tap("Layers"); shot("layers"); tap("Filters and G'MIC"); shot("filters"); tap("Halftone"); assertTrue("at work", a.sieve.active); shot("filters_halftone"); var n = 0; while (was.contentEquals(pixels()) && n++ < 40) settle(); println("halftone after $n more rounds"); assertFalse("changed", was.contentEquals(pixels()))
        tap("Blur"); shot("filters_blur"); val soft = pixels(); assertFalse(was.contentEquals(soft)); tap("Take the filter back"); assertArrayEquals(was, pixels()); assertTrue(d.history.canUndo)
        tap("Drop shadow"); tap("Done"); settle(); val now = pixels(); assertFalse(was.contentEquals(now)); a.undo(); settle(); assertArrayEquals("one step", was, pixels()); a.redo(); assertArrayEquals(now, pixels()); a.undo()
        // only what is selected, and exactly the same elsewhere
        a.choose(Selection.of(Path().apply { addCircle(-150f, -600f, 90f, Path.Direction.CW) })); tap("Layers"); tap("Filters and G'MIC"); tap("Negative"); settle(); val part = pixels(); for (y in 0 until 320) for (x in 0 until 256) { val far = hypot(x * 4 + 2 - 512f + 150, y * 4 + 2 - 1024f + 600); if (far > 96) assertEquals(was[y * 256 + x], part[y * 256 + x]) else if (far < 80) assertNotEquals(was[y * 256 + x], part[y * 256 + x]) }
        shot("filters_selection"); tap("Take the filter back"); a.closePanel(); a.choose(null)
        // and with a pen: nothing changes but where one paints, and there it is what the filter makes of the whole layer
        tap("Layers"); tap("Filters and G'MIC"); tap("Negative"); settle(); val all = pixels(); tap("Paint it in"); assertArrayEquals(was, pixels()); assertEquals(Tip.FILTER, a.canvas.brush.tip); a.canvas.brush.size = 300f; a.canvas.brush.softness = 0f
        val e = a.canvas; drag(e, e.width / 2f - 150, e.height / 2f - 600, e.width / 2f - 150, e.height / 2f - 590); val some = pixels(); var same = 0; for (i in was.indices) if (was[i] != some[i]) same++; assertTrue("$same", same in 1000..12000); val at = ((1024 - 600) / 4) * 256 + (512 - 150) / 4; assertEquals(all[at], some[at]); shot("filters_painted")
    }

    @Test fun clonePen() {
        start(); scene(); a.useBrush(a.brushes.first { it.tip == Tip.CLONE }); a.canvas.brush.size = 200f; a.canvas.brush.softness = 0f; val v = a.canvas; val was = pixels(); val cx = v.width / 2f; val cy = v.height / 2f
        drag(v, cx - 150, cy - 600, cx - 150, cy - 600); assertArrayEquals("the first tap only aims", was, pixels()); drag(v, cx + 200, cy + 200, cx + 200, cy + 210); val now = pixels()
        fun at(x: Int, y: Int) = ((1024 + y) / 4) * 256 + (512 + x) / 4
        assertEquals(was[at(-150, -600)], now[at(200, 200)]); assertEquals(0, was[at(200, 200)]); shot("clone")
    }

    /** Pens are found by their name, by their kind, and by what else they may be called. */
    @Test fun pensCanBeSearched() {
        fun hits(w: String) = Brush.all(1f).filter { !it.erases && it.answers(w) }.map { it.id }.toSet()
        assertTrue("${hits("watercolor")}", hits("watercolor").containsAll(listOf("water", "wash", "veil", "stain", "splash", "flow", "k_blots", "k_eroded"))); assertEquals(hits("watercolor"), hits("WaterColour")); assertTrue(hits("nature").containsAll(listOf("cloud", "leaves", "k_snow"))); assertEquals(setOf("flow"), hits("flowing water")); assertTrue(hits("leaf plant").contains("leaves")); assertTrue(hits("xyz").isEmpty()); assertEquals(Brush.all(1f).count { !it.erases }, hits(" ").size); assertTrue("smudge" in hits("smear")); assertTrue(hits("g'mic") == setOf("k_filter"))
        start(); openPens(); tap("Search the pens"); shot("search_all"); val f = find(a.panel!!, "") ?: run { var e: View? = null; fun look(v: View) { if (v is android.widget.EditText) e = v; if (v is ViewGroup) for (i in 0 until v.childCount) look(v.getChildAt(i)) }; look(a.panel!!); e!! }; (f as android.widget.EditText).setText("watercolor"); settle(); shot("search_water"); assertNotNull(find(a.panel!!, "Flowing watercolor")); assertNull(find(a.panel!!, "Ballpoint"))
        f.setText("dots"); settle(); shot("search_dots"); tap("Manga"); shot("search_dots_manga"); assertNotNull(find(a.panel!!, "Screentone")); assertNull(find(a.panel!!, "Sprinkles")); tap("Manga"); assertNotNull(find(a.panel!!, "Sprinkles")); f.setText(""); tap("Nature"); shot("search_nature"); assertNull(find(a.panel!!, "Ballpoint")); tap("Grass"); assertEquals("grass", a.activePen.id); assertNotNull("still looking", penFind)
        tap("Search the pens"); assertNull(penFind); tap("Search the pens"); a.closePanel(); assertNull(penFind); openPens(); tap("Mix"); tap("Search the pens"); shot("search_mix"); (find(a.panel!!, "Pens") as View).performClick(); a.closePanel()   // the page is remembered, also by the other tests
    }

    /** Watercolor goes on running after the pen has been lifted, and whatever else one does lets it dry first. */
    @Test fun watercolorRuns() {
        start(); a.useBrush(a.brushes.first { it.id == "flow" }); val c = a.canvas; c.color = 0xFF1B6CA8.toInt(); c.brush.size = 120f; val d = a.doc!!; val none = pixels(); openPens(); shot("flow_pen"); a.closePanel()
        fun frames(n: Int) { val b = Bitmap.createBitmap(c.width, c.height, Bitmap.Config.ARGB_8888); val q = Canvas(b); repeat(n) { c.draw(q); Thread.sleep(8); shadowOf(Looper.getMainLooper()).idleFor(8, TimeUnit.MILLISECONDS) } }
        fun paint(y: Float) { touch(c, c.width * .2f, y, c.width * .8f, y); shadowOf(Looper.getMainLooper()).idle() }
        paint(c.height * .4f); assertTrue(c.drying); assertFalse(d.history.canUndo); val first = pixels(); frames(30); val later = pixels(); assertFalse("it runs", first.contentEquals(later)); assertTrue(c.drying)
        // undo takes back all of it
        a.undo(); assertFalse(c.drying); assertArrayEquals(none, pixels()); a.redo(); val back = pixels(); assertFalse(none.contentEquals(back)); assertFalse(first.contentEquals(back)); a.undo(); assertArrayEquals(none, pixels()); a.redo(); assertArrayEquals(back, pixels())
        // the next stroke runs into the first one while that is still wet
        paint(c.height * .4f); c.color = 0xFFD8434E.toInt(); paint(c.height * .4f + 90f); assertTrue(c.drying); frames(1200); assertFalse("dry in the end", c.drying); shot("flow_two"); assertTrue(d.history.canUndo); val all = pixels(); a.undo(); assertFalse(all.contentEquals(pixels())); a.redo()
        // another pen, saving
        paint(c.height * .6f); assertTrue(c.drying); a.useBrush(a.brushes.first { it.id == "round" }); paint(c.height * .7f); assertFalse(c.drying); a.undo(); a.useBrush(a.brushes.first { it.id == "flow" }); paint(c.height * .75f); assertTrue(c.drying); val now = pixels(); a.toggle("layers") { layersPanel(a, it) }; assertFalse(c.drying); assertArrayEquals(now, pixels())
    }

    /** Any pen that paints can run like watercolor. This is off by itself, and shows only then what can be set. */
    @Test fun otherPensRunLikeWatercolor() {
        start(); a.useBrush(a.brushes.first { it.id == "leaves" }); val c = a.canvas; c.color = 0xFF2E7D4F.toInt(); c.brush.size = 110f; val d = a.doc!!;
        fun paint(y: Float) { touch(c, c.width * .2f, y, c.width * .8f, y); shadowOf(Looper.getMainLooper()).idle() }
        paint(c.height * .3f); assertFalse(c.drying); assertTrue(d.history.canUndo); openPens(); shot("runs_off"); c.brush.runs = .5f; c.brush.grit = .6f; a.closePanel(); openPens(); shot("runs_on"); a.closePanel()
        paint(c.height * .5f); assertTrue(c.drying); val b = Bitmap.createBitmap(c.width, c.height, Bitmap.Config.ARGB_8888); val q = Canvas(b); repeat(900) { c.draw(q); Thread.sleep(6); shadowOf(Looper.getMainLooper()).idleFor(8, TimeUnit.MILLISECONDS) }; assertFalse("dry in the end", c.drying); shot("runs_painted")
        // pens that only change what is there do not have it
        for (id in listOf("smudge", "blur", "k_filter")) { a.useBrush(a.brushes.first { it.id == id }); assertFalse(id, c.brush.mixes) }
        a.useBrush(a.brushes.first { it.id == "leaves" }); c.brush.reset(2f)
    }

    /** The effects lie where one looks for them: with the pens for painting, and behind the perspective button for a whole layer. */
    @Test fun effectsAreEasyToFind() {
        val lib = System.getenv("GMIC_HOST")?.let { File(it) }?.takeIf { it.exists() }; Assume.assumeNotNull(lib); Gmic.load = { System.load(lib!!.path) }
        fun wait() { var n = 0; while (a.steep.busy && n++ < 300) { Thread.sleep(50); shadowOf(Looper.getMainLooper()).idle() } }
        start(); scene(); val was = pixels(); val c = a.canvas; fun paint() = drag(c, c.width / 2f - 200, c.height / 2f - 600, c.width / 2f - 100, c.height / 2f - 600)
        a.useBrush(a.brushes.first { it.id == "round" }); openPens(); shot("effects_pens"); tap("Effects"); assertEquals(Tip.FILTER, c.brush.tip); shot("effects_filters"); tap("Halftone"); assertEquals(Fx.HALFTONE, c.brush.filter.fx)
        tap("G'MIC"); shot("effects_gmic"); a.closePanel(); paint(); assertArrayEquals("nothing chosen yet", was, pixels()); tap("Effects"); assertNotNull(a.panel)
        tap("Artistic"); (find(a.window.decorView, "Cartoon") ?: error("no cartoon")).performClick(); shadowOf(Looper.getMainLooper()).idle(); assertTrue(a.steep.busy); wait(); settle(); assertNotNull(c.revealed); assertArrayEquals("the layer stays as it is", was, pixels()); shot("effects_ready")
        a.closePanel(); c.brush.size = 260f; c.brush.softness = 0f; paint(); val some = pixels(); assertFalse(was.contentEquals(some)); val at = ((1024 - 600) / 4) * 256 + (512 - 150) / 4; assertNotEquals(was[at], some[at]); assertEquals("only where one paints", was[at + 256 * 100], some[at + 256 * 100]); shot("effects_painted"); a.undo(); settle(); assertArrayEquals(was, pixels())
        // on another layer it is made anew
        val d = a.doc!!; d.layers.add(d.newLayer()); d.active = 1; Render.stamp(d, d.activeLayer, Matrix(), RectF(-420f, -900f, 420f, 100f)) { q -> q.drawRect(-400f, -800f, 400f, 0f, Paint().apply { color = 0xFF3366CC.toInt() }) }; paint(); shot("effects_other"); tap("Make it here"); wait(); settle(); assertSame(d.activeLayer, c.revealed!!.layer); d.layers.removeAt(1); d.active = 0
        openPens(); tap("Filters"); assertNull(c.revealed); assertFalse(c.awaiting); assertEquals(Fx.HALFTONE, c.brush.filter.fx); a.closePanel()
        // for the whole layer
        guide = 0; tap("Perspective, figures and filters"); assertTrue(a.showing("perspective")); shot("effects_guides"); tap("Filters and G'MIC"); assertTrue(a.showing("filter")); shot("effects_layer"); tap("Halftone"); assertTrue(a.sieve.active); shot("effects_layer_on"); tap("Mirror"); assertTrue(a.showing("perspective")); assertFalse(was.contentEquals(pixels()))
        tap("Filters and G'MIC"); a.closePanel(); tap("Perspective, figures and filters"); assertTrue("opens where it was left", a.showing("filter")); tap("Perspective, figures and filters"); assertNull(a.panel); guide = 0
    }

    @Test fun gmic() {
        val lib = System.getenv("GMIC_HOST")?.let { File(it) }?.takeIf { it.exists() }; Assume.assumeNotNull(lib); Gmic.load = { System.load(lib!!.path) }
        start(); scene(); val d = a.doc!!; val was = pixels(); fun wait() { repeat(400) { if (!a.sieve.busy) return; shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS); Thread.sleep(50) } }
        tap("Layers"); tap("Filters and G'MIC"); tap("G'MIC"); assertTrue(Gmic.ready); shot("gmic"); tap("Artistic"); shot("gmic_artistic"); (find(a.window.decorView, "Cartoon") ?: error("no cartoon")).performClick(); shadowOf(Looper.getMainLooper()).idle(); assertTrue(a.sieve.busy)
        val v = a.window.decorView; shot("gmic_busy"); wait(); settle(); assertFalse(a.sieve.busy); assertTrue(a.sieve.active); val now = pixels(); assertFalse(was.contentEquals(now)); shot("gmic_done")
        a.sieve.brew(); wait(); settle(); assertArrayEquals("always from the start", now, pixels())
        tap("Paint it in"); assertArrayEquals(was, pixels()); assertNotNull(a.canvas.revealed); val c = a.canvas; a.canvas.brush.size = 260f; a.canvas.brush.softness = 0f; drag(c, c.width / 2f - 200, c.height / 2f - 600, c.width / 2f - 100, c.height / 2f - 600); val some = pixels(); val at = ((1024 - 600) / 4) * 256 + (512 - 150) / 4; assertEquals(now[at], some[at]); assertEquals(was[at + 256 * 100], some[at + 256 * 100]); shot("gmic_painted"); tap("Pens"); shot("gmic_pen"); a.closePanel(); a.undo(); assertArrayEquals(was, pixels()); v.isShown
        // whatever is called off leaves nothing behind
        tap("Layers"); tap("Filters and G'MIC"); a.sieve.brew(); assertTrue(a.sieve.busy); a.sieve.stop(); Gmic.settle(); settle(); assertArrayEquals(was, pixels()); assertFalse(a.sieve.active); a.closePanel()
        // text goes in as text
        val q = Recipe(Spell("", "", "x", "", listOf(Dial(Dial.Kind.TEXT, "", floatArrayOf(0f), "a\"b\$1{2}\\", 0f, 1f, emptyList(), false), Dial(Dial.Kind.FLOAT, "", floatArrayOf(.5f), "", 0f, 1f, emptyList(), false)))); assertEquals("x \"a\\\"b\\$1\\{2\\}\\\\\",0.5", q.command()); assertEquals(1, d.layers.size)
    }

    /** The two fonts that come with AquaDraw stand in for some from outside: one by itself, both in a zip among other things. */
    @Test fun ownFonts() {
        start(); val c = a.applicationContext; fun raw(i: Int): ByteArray { return c.resources.openRawResource(i).use { it.readBytes() } }; val one = raw(R.font.selawik_regular); val two = raw(R.font.selawik_semibold)
        fun file(n: String, b: ByteArray) = File(c.cacheDir, n).apply { writeBytes(b) }.let { android.net.Uri.fromFile(it) }
        val zip = java.io.ByteArrayOutputStream().also { o -> java.util.zip.ZipOutputStream(o).use { z -> for ((n, b) in listOf("readme.txt" to "hello".toByteArray(), "__MACOSX/._x.ttf" to one, "fonts/One.ttf" to one, "fonts/Two.TTF" to two, "fonts/broken.otf" to ByteArray(4000) { 7 })) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(b); z.closeEntry() } } }.toByteArray()
        val first = a.faces.size; a.pickTool(Tool.TEXT); a.onTextAt(0f, -100f); settle(); assertNull(find(a.window.decorView, "Remove this font"))
        a.importFonts(listOf(file("a.ttf", one))); settle(); assertEquals(first + 1, a.faces.size); assertEquals(first, a.settings.text.font); val name = a.fonts.all[0].name; println("FONT $name"); assertTrue(name, name.contains("elawi", true)); shot("fonts")
        a.importFonts(listOf(file("b.zip", zip), file("c.woff", "wOFF".toByteArray() + ByteArray(500)))); settle(); assertEquals("the one that was here is not taken twice", first + 2, a.faces.size); shot("fonts_zip")
        // still there the next time, in the same order
        assertEquals(a.fonts.all.map { it.name }, Fonts(File(c.filesDir, "fonts")).all.map { it.name })
        a.settings.text.font = first + 1; a.onFonts!!(); a.removeFont(a.fonts.all[0]); assertEquals(first, a.settings.text.font); settle(); tap("Remove this font"); assertEquals(first, a.faces.size); assertEquals(0, a.settings.text.font); assertEquals(0, File(c.filesDir, "fonts").list()!!.size)
        a.importFonts(listOf(file("d.ttf", ByteArray(3000)))); settle(); assertEquals(first, a.faces.size); shot("fonts_none")
    }
}
