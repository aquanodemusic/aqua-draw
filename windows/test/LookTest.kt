package com.wavecurve.draw

import android.app.Activity
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewRoot
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File

/** The whole program without a window, on any computer: what it shows goes into a picture. */
class LookTest {
    companion object { lateinit var a: MainActivity; lateinit var root: ViewRoot; var up = false; val home = File(System.getProperty("java.io.tmpdir"), "aqua-windows").apply { deleteRecursively(); mkdirs() } }
    private val out = File(System.getProperty("java.io.tmpdir"), "winshots").apply { mkdirs() }

    @Before fun start() {
        if (up) { if (root.focus is android.widget.EditText) a.goBack(); a.cancelPlacing(); a.pickTool(com.wavecurve.draw.ui.Tool.BRUSH); a.closePanel(); settle(200); return }; up = true; System.setProperty("aqua.home", home.path); System.setProperty("aqua.pictures", File(home, "Pictures").path); System.setProperty("aqua.downloads", File(home, "Downloads").path)
        Looper.prepareMain {}; root = ViewRoot {}; root.resize(1280, 800); a = MainActivity()
        Activity.host = object : Activity.Host { override fun pick(p: Boolean, m: Boolean, got: java.util.function.Consumer<List<File>>) = got.accept(listOf(File(out, "import.png"))); override fun show(f: File) { println("show $f") }; override fun minimize() {} }
        a.create(); settle(4000)
    }
    private fun settle(ms: Long = 400) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) { val w = Looper.run(); if (root.wantsFrame()) { root.prepare(); draw() } else Thread.sleep(if (w < 0) 5 else w.coerceIn(0, 5)) } }
    private var screen: Bitmap? = null
    private fun draw() { val s = screen?.takeIf { it.width == root.width() && it.height == root.height() } ?: Bitmap.createBitmap(root.width(), root.height(), Bitmap.Config.ARGB_8888).also { screen = it }; root.draw(Canvas(s)) }
    private fun shot(n: String) { settle(); root.prepare(); draw(); File(out, "$n.png").outputStream().use { screen!!.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun find(v: View, d: String): View? { if ((v.contentDescription?.toString() == d || v is TextView && v.text.toString() == d) && v.isShown) return v; if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), d)?.let { return it }; return null }
    private fun mouse(k: Int, x: Float, y: Float, from: Long) { val t = android.os.SystemClock.uptimeMillis(); root.touch(MotionEvent.of(k, from, t, intArrayOf(0), intArrayOf(MotionEvent.TOOL_TYPE_MOUSE), arrayOf(MotionEvent.Point(x, y, 1f)), if (k == 1) 0 else 1, 0)) }
    private fun drag(vararg p: Pair<Float, Float>) { val t = android.os.SystemClock.uptimeMillis(); mouse(0, p[0].first, p[0].second, t); for (i in 1 until p.size) for (k in 1..12) { mouse(2, p[i - 1].first + (p[i].first - p[i - 1].first) * k / 12, p[i - 1].second + (p[i].second - p[i - 1].second) * k / 12, t); settle(6) }; mouse(1, p.last().first, p.last().second, t); settle(120) }
    /** With the mouse, the way a person does it. */
    private fun tap(d: String) { val v = find(root.content, d) ?: error("no '$d'"); val at = IntArray(2); v.getLocationInWindow(at); val x = at[0] + v.width / 2f; val y = at[1] + v.height / 2f; val t = android.os.SystemClock.uptimeMillis(); mouse(0, x, y, t); settle(20); mouse(1, x, y, t); settle(370) }

    private fun point(k: Int, id: Int, tool: Int, x: Float, y: Float, p: Float = 1f, buttons: Int = 0, vararg before: FloatArray) { val t = System.nanoTime(); val n = before.size + 1; Frame.pointer(k, id, tool, FloatArray(n * 5) { val s = if (it / 5 < before.size) before[it / 5] else floatArrayOf(x, y, p); s.getOrElse(it % 5) { 0f } }, LongArray(n) { t - (n - 1 - it) * 2_000_000L }, buttons, 0) }
    private fun ink(x: Float, y: Float) = (-40..40).count { android.graphics.Color.green(com.wavecurve.draw.engine.Render.pick(a.doc!!, a.canvas.toX(x, y + it), a.canvas.toY(x, y + it))) < 128 }
    private fun press(k: Int, meta: Int = 0) { Frame.key(true, k, meta); Frame.key(false, k, meta); settle(120) }

    /** A pen with pressure, fingers, the hand beside the pen, and keys, the way Windows tells about them. */
    @Test fun pensFingersAndKeys() {
        Frame.sit(root, a); a.fresh(); settle(600); a.useBrush(a.brushes.first { it.id == "ink" }); a.canvas.brush.size = 40f; a.canvas.eraser.size = 90f; a.canvas.smoother.strength = 0f; val c = a.canvas; val zoom = c.zoom
        fun stroke(y: Float, p: Float, tool: Int = 2, buttons: Int = 0) { point(7, 5, tool, 300f, y, 0f); point(0, 5, tool, 300f, y, p, buttons); for (i in 1..30) { point(2, 5, tool, 300f + i * 20, y, p, buttons, floatArrayOf(300f + i * 20 - 14, y, p), floatArrayOf(300f + i * 20 - 7, y, p)); settle(4) }; point(1, 5, tool, 900f, y, 0f, buttons); settle(150) }
        stroke(200f, .15f); stroke(320f, .95f); val thin = ink(600f, 200f); val thick = ink(600f, 320f); println("pressure: $thin and $thick px"); assertTrue(thin in 1..14 && thick > thin * 2)
        stroke(320f, .9f, 4); assertTrue("the other end of the pen erases", ink(600f, 320f) < thick / 2); press(0x5A, 4096); assertEquals("Ctrl+Z", thick, ink(600f, 320f)); stroke(320f, .9f, 2, 32); assertTrue("so does its button", ink(600f, 320f) < thick / 2); press(0x5A, 4096); assertEquals(thick, ink(600f, 320f)); press(0x5A, 4096 or 1); assertTrue("Ctrl+Shift+Z", ink(600f, 320f) < thick / 2); press(0x5A, 4096)
        // the hand is on the glass before the pen, and moves while it draws
        point(0, 9, 1, 700f, 600f); point(0, 5, 2, 300f, 450f, .9f); for (i in 1..30) { point(2, 5, 2, 300f + i * 20, 450f, .9f); point(2, 9, 1, 700f + i, 600f); settle(4) }; point(0, 10, 1, 760f, 620f); point(1, 10, 1, 760f, 620f); point(1, 5, 2, 900f, 450f, 0f); point(1, 9, 1, 730f, 600f); settle(200); assertTrue(ink(600f, 450f) > 14); assertEquals("nothing where the hand was", 0, ink(715f, 600f)); assertEquals(zoom, c.zoom, .001f); shot("pen")
        // two fingers zoom, and leave no lines
        settle(400); point(0, 1, 1, 500f, 400f); point(0, 2, 1, 700f, 400f); for (i in 1..20) { point(2, 1, 1, 500f - i * 5, 400f); point(2, 2, 1, 700f + i * 5, 400f); settle(4) }; point(1, 1, 1, 400f, 400f); point(1, 2, 1, 800f, 400f); settle(200); assertEquals(2f * zoom, c.zoom, .15f)
        Frame.wheel(600f, 400f, -5f, 0f, 0); settle(100); assertTrue(c.zoom < 1.1f * zoom); val x = c.toX(0f, 0f); Frame.pan(0, 600f, 400f); Frame.pan(2, 700f, 450f); Frame.pan(1, 700f, 450f); assertEquals("the right button moves the paper", x - 100 / c.zoom, c.toX(0f, 0f), 1f)
        press(0x45); assertEquals(com.wavecurve.draw.ui.Tool.ERASER, c.tool); press(0x42); assertEquals(com.wavecurve.draw.ui.Tool.BRUSH, c.tool); val s = c.brush.size; press(0xDD); assertTrue(c.brush.size > s * 1.1f)
        // a mouse draws with an even width
        a.canvas.glide(0f, 0f, 1f); settle(300); fun move(k: Int, vararg p: Float) { Frame.mouse(k, p, LongArray(p.size / 2) { System.nanoTime() - (p.size / 2 - 1 - it) * 1_000_000L }, 0) }; move(7, 300f, 560f); move(0, 300f, 560f); for (i in 1..30) { move(2, 300f + i * 20 - 10, 560f, 300f + i * 20, 560f); settle(4) }; move(1, 900f, 560f); settle(150); assertTrue(ink(600f, 560f) > 10); shot("mouse")
        // text: typed, marked and replaced, copied and put in again
        var clip = ""; android.widget.EditText.copy = java.util.function.Consumer { clip = it }; android.widget.EditText.paste = java.util.function.Supplier { clip }; press(0x54); move(0, 640f, 300f); move(1, 640f, 300f); settle(500); val f = root.focus as android.widget.EditText; press(0x41, 4096); press(0x08); "Hallo Welt".forEach { Frame.typed(it.code) }; assertEquals("Hallo Welt", f.text.toString()); press(0x41, 4096); press(0x43, 4096); assertEquals("Hallo Welt", clip); press(0x23); press(0x0D); press(0x56, 4096); Frame.typed(0xD83D); Frame.typed(0xDE0A); assertEquals("Hallo Welt\nHallo Welt😊", f.text.toString()); press(0x08); press(0x25, 1); press(0x25, 1); press(0x2E); assertEquals("Hallo Welt\nHallo We", f.text.toString()); shot("text2"); press(0x1B); settle(200); a.pickTool(com.wavecurve.draw.ui.Tool.BRUSH)
    }

    /** Pictures come out as files, and files come in. */
    @Test fun filesInAndOut() {
        Frame.sit(root, a); a.fresh(); settle(500); drag(300f to 300f, 700f to 500f); tap("Save an area as image"); shot("export"); tap("Save"); settle(2500); val pic = File(home, "Pictures/AquaDraw").listFiles().orEmpty(); assertEquals(1, pic.size); assertTrue(pic[0].length() > 2000); shot("saved"); pic[0].copyTo(File(out, "import.png"), true)
        tap("Import image"); settle(1500); assertNotNull(a.canvas.floating); shot("imported"); a.cancelPlacing(); a.saveNow(false); a.settings.save(); a.storage.flush(); android.content.Context.flush(); assertTrue(File(home, "settings").listFiles()!!.isNotEmpty()); assertTrue(File(home, "files/drawings").listFiles()!!.size > 1)
    }

    /** Two pens in one, chosen and drawn with the mouse. */
    @Test fun mixes() {
        Frame.sit(root, a); a.fresh(); settle(500); a.useBrush(a.brushes.first { it.id == "leaves" }); a.canvas.brush.size = 90f; a.useColor(0xFF2E7D4F.toInt(), true); tap("Pens"); tap("Mix"); tap("Smudge"); assertEquals("smudge", a.canvas.brush.mate!!.pen.id); shot("mix")
        tap("Close"); drag(200f to 250f, 500f to 180f, 1000f to 300f); a.canvas.brush.mate = com.wavecurve.draw.engine.Mate.with(a.brushes.first { it.id == "warp" }, .8f); drag(200f to 450f, 500f to 380f, 1000f to 500f); assertNotNull(a.doc!!.contentBounds()); shot("mixed"); a.canvas.brush.mate = null
    }

    /** A panel is carried to the side by the bar at its top, and stays there while one draws. */
    @Test fun moves() {
        Frame.sit(root, a); a.fresh(); settle(500); a.useBrush(a.brushes.first { it.id == "ink" }); tap("Pens"); val at = IntArray(2); fun left(): Int { a.panel!!.getLocationInWindow(at); return at[0] }; val home = left(); val x = home + a.panel!!.width / 2f; val y = at[1] + 5f
        drag(x to y, x + root.width() - 4 - home - a.panel!!.width to y - 250f); assertEquals("at the right edge", root.width() - 4, left() + a.panel!!.width); drag(150f to 200f, 700f to 420f); assertNotNull("still open", a.panel); assertNotNull(a.doc!!.contentBounds()); tap("Color"); assertEquals(root.width() - 4, left() + a.panel!!.width); shot("moved")
        // out of the window, and back with one click
        val m = left() + a.panel!!.width / 2f; drag(m to at[1] + 5f, root.width() - 14f to at[1] + 5f); assertEquals("hardly anything is left of it", root.width() - kotlin.math.max(36f, a.panel!!.width * .2f), left().toFloat(), 3f); shot("moved_out"); val s = android.os.SystemClock.uptimeMillis(); mouse(0, root.width() - 9f, at[1] + 60f, s); settle(20); mouse(1, root.width() - 9f, at[1] + 60f, s); settle(500); assertEquals(root.width() - 4, left() + a.panel!!.width)
        val q = left() + a.panel!!.width / 2f; val t = at[1] + 5f; repeat(2) { val now = android.os.SystemClock.uptimeMillis(); mouse(0, q, t, now); settle(20); mouse(1, q, t, now); settle(60) }; settle(300); assertEquals("two clicks bring it back", home, left())
    }

    /** A pen is looked for with the keys, and its watercolor runs on after the mouse has been let go. */
    @Test fun runs() {
        Frame.sit(root, a); a.fresh(); settle(500); a.useBrush(a.brushes.first { it.id == "round" }); tap("Pens"); (find(a.panel!!, "Pens") as View).performClick(); settle(300); tap("Search the pens"); settle(300); "flowing".forEach { Frame.typed(it.code) }; settle(300); shot("search"); tap("Flowing watercolor"); assertEquals("flow", a.canvas.brush.id); tap("Close")
        a.canvas.brush.size = 90f; a.useColor(0xFF1B6CA8.toInt(), true); drag(200f to 250f, 500f to 180f, 1000f to 300f); assertTrue(a.canvas.drying); a.useColor(0xFFF2C230.toInt(), true); drag(300f to 120f, 600f to 330f, 900f to 420f); assertTrue(a.canvas.drying); settle(9000); shot("runs"); assertFalse(a.canvas.drying); assertTrue(a.doc!!.history.canUndo)
        // so does that of another pen, if it is told to
        a.useBrush(a.brushes.first { it.id == "leaves" }.apply { size = 90f; runs = .6f; grit = .7f }); a.useColor(0xFF2E7D4F.toInt(), true); drag(200f to 480f, 600f to 430f, 1000f to 470f); assertTrue(a.canvas.drying); settle(9000); tap("Pens"); shot("runs_other"); assertFalse(a.canvas.drying); a.brushes.first { it.id == "leaves" }.reset(1f)
    }

    /** Makes window/aquadraw.ico out of the app's own icon, if ICON says where to. */
    @Test fun icon() {
        val to = System.getenv("ICON").orEmpty(); org.junit.Assume.assumeTrue(to.isNotEmpty()); val sizes = intArrayOf(16, 20, 24, 32, 40, 48, 64, 128, 256); val back = a.getDrawable(R.drawable.icon_bg)!!; val front = a.getDrawable(R.drawable.icon_fg)!!
        val all = sizes.map { n -> val k = n * 4; val b = Bitmap.createBitmap(k, k, Bitmap.Config.ARGB_8888); val c = Canvas(b); val m = k * .04f; c.clipPath(android.graphics.Path().apply { addRoundRect(android.graphics.RectF(m, m, k - m, k - m), k * .2f, k * .2f, android.graphics.Path.Direction.CW) })
            val w = (k * 108 / 72f).toInt(); val o = (w - k) / 2; for (d in listOf(back, front)) { d.setBounds(-o, -o, w - o, w - o); d.draw(c) }; b.setHasMipMap(true); val s = Bitmap.createScaledBitmap(b, n, n, true); java.io.ByteArrayOutputStream().also { s.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() }
        val h = java.nio.ByteBuffer.allocate(6 + 16 * all.size).order(java.nio.ByteOrder.LITTLE_ENDIAN).putShort(0).putShort(1).putShort(all.size.toShort()); var at = h.capacity(); for ((i, p) in all.withIndex()) { h.put(sizes[i].toByte()).put(sizes[i].toByte()).put(0).put(0).putShort(1).putShort(32).putInt(p.size).putInt(at); at += p.size }
        File(to).outputStream().use { f -> f.write(h.array()); all.forEach { f.write(it) } }
    }

    @Test fun looks() {
        shot("start"); println("density ${Resources.ONE.displayMetrics.density}, ${a.brushes.size} pens")
        fun wave(y: Float) = drag(*Array(9) { 300f + it * 70 to y + if (it % 2 == 0) 0f else 60f })
        wave(150f); for ((i, id) in listOf("watercolor", "k_impasto", "leaves", "cloud").withIndex()) a.brushes.firstOrNull { it.id == id }?.let { a.useColor(intArrayOf(0xFF1E88E5.toInt(), 0xFFE53935.toInt(), 0xFF43A047.toInt(), 0xFF7E57C2.toInt())[i], true); a.useBrush(it); wave(230f + i * 90) }
        shot("strokes"); tap("Pens"); shot("pens"); tap("Pressure"); shot("pressure"); tap("Pens"); tap("Close"); tap("Color"); shot("color"); tap("Close"); tap("Layers"); shot("layers"); tap("Filters and G'MIC"); shot("filters"); tap("Halftone"); shot("halftone"); tap("Take the filter back"); tap("Close")
        com.wavecurve.draw.ui.Studio.patient = true; guide = FACE; tap("Perspective, figures and filters"); tap("Girl"); shot("face"); tap("Shape"); shot("face_shape"); tap("Remove"); tap("Pose"); tap("Woman"); tap("Pose 1"); shot("figure"); tap("Remove"); tap("Close")
        tap("My drawings"); settle(1500); shot("gallery"); a.closeGallery(); a.pickTool(com.wavecurve.draw.ui.Tool.TEXT); drag(700f to 400f, 700f to 400f); settle(500); shot("text"); root.typed("Hello Windows"); shot("typed")
    }
}
