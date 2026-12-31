package com.wavecurve.draw

import android.graphics.*
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import com.wavecurve.draw.engine.*
import com.wavecurve.draw.ui.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.*

/** Pictures of every panel, for looking at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-420dpi")
class ShotsTest {
    private lateinit var a: MainActivity
    private val out = File(System.getProperty("java.io.tmpdir"), "drawshots").apply { mkdirs() }
    private fun settle() { com.wavecurve.draw.ui.StrokeSample.settle(); repeat(8) { shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS); Thread.sleep(30) } }
    private fun shot(n: String) { settle(); val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(out, "ui_$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun find(v: View, d: String): View? { if (v.contentDescription?.toString() == d && v.isShown) return v; if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), d)?.let { return it }; return null }
    private fun tap(d: String) { (find(a.window.decorView, d) ?: error("no '$d'")).performClick(); settle() }

    private fun stroke(id: String, c: Long, l: Layer, size: Float = 0f, n: Int = 90, f: (Float) -> FloatArray) {
        val d = a.doc!!; val b = Brush.all(2.625f).first { it.id == id }; if (size > 0) b.size = size
        val e = StrokeEngine(d); e.begin(l, b, c.toInt()); for (i in 0..n) { val p = f(i / n.toFloat()); e.point(p[0], p[1], p.getOrElse(2) { .65f }, 0f) }; e.end()?.let { d.history.push(it) }
    }
    private fun fill(l: Layer, x: Float, y: Float, c: Long) { (FloodFill.run(a.doc!!, l, x, y, Rect(-540, -1170, 540, 1170), 30f, .12f, 3f, true, c.toInt(), 1f).edit as? FloodFill.PendingFill)?.let { a.doc!!.history.push(it.apply()) } }

    private fun scene() {
        val d = a.doc!!; val sky = d.activeLayer; sky.name = "Sky"
        stroke("airbrush", 0xFF5CCBFF, sky, 420f) { floatArrayOf(-420 + 840 * it, -480f, 1f) }; stroke("airbrush", 0xFF8EDCFF, sky, 420f) { floatArrayOf(420 - 840 * it, -250f, .8f) }
        val ink = d.newLayer("Ink"); d.layers.add(ink); d.active = 1
        fun wave(y: Float, h: Float, ph: Float) = stroke("ink", 0xFF0B3654, ink, 15f) { floatArrayOf(-430 + 860 * it, y - h * sin(it * 9 + ph), .35f + .6f * sin(it * 3.14f)) }
        wave(120f, 60f, 0f); wave(300f, 46f, 1.4f)
        stroke("ink", 0xFF0B3654, ink, 13f) { floatArrayOf(-430f + 6 * sin(it * 5), 120 + 360 * it, .6f) }; stroke("ink", 0xFF0B3654, ink, 13f) { floatArrayOf(430f, 70 + 410 * it, .6f) }; stroke("ink", 0xFF0B3654, ink, 13f) { floatArrayOf(-430 + 850 * it, 480f + 8 * sin(it * 7), .6f) }
        stroke("ballpoint", 0xFF0B3654, ink, 9f, 140) { val t = .25f + it * 5.95f; floatArrayOf(-230 + 95 * cos(t), -430 + 95 * sin(t), .8f) }
        for (k in 0..8) stroke("ballpoint", 0xFFF57C00, ink, 8f, 12) { val t = k * .698f; val r = 125 + 55 * it; floatArrayOf(-230 + r * cos(t), -430 + r * sin(t), 1 - it) }
        val col = d.newLayer("Color"); d.layers.add(1, col); d.active = 1
        fill(col, 0f, 220f, 0xFF43B4EE); fill(col, 0f, 420f, 0xFF0B74C6); fill(col, -230f, -430f, 0xFFFFE04A)
        for (k in 0..5) stroke("airbrush", 0xFFFFFFFF, col, 70f, 20) { floatArrayOf(-330f + k * 130 + 60 * it, 190f + 30 * sin(k * 2f), .9f) }
        for (k in 0..3) stroke("pencil", 0xFF47708D, ink, 9f, 30) { floatArrayOf(130f + k * 22 + 130 * it, -420f + k * 26 - 20 * sin(it * 3.1f), .3f + .1f * k) }
        d.active = 2; a.canvas.invalidate()
    }

    @Test @Config(qualifiers = "w892dp-h412dp-land-420dpi") fun wide() {
        a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); settle(); scene(); shot("land"); tap("Pens"); shot("land_pens"); a.closePanel(); tap("Save an area as image"); shot("land_export")
    }

    @Test fun themes() {
        a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); settle(); scene()
        for ((n, t) in Theme.NAMED) if (n in listOf("Sky", "Mint", "Leaf", "Forest", "Sand", "Brown", "Cocoa", "Teal")) { a.wear(t, true) { a.toggle("color") { appColorPanel(a, it) } }; shot("theme_$n") }
        a.closePanel(); a.lift(a.doc!!.layers[1], null); a.canvas.floating!!.stretch(2, 0f, -160f); a.canvas.invalidate(); shot("lift"); a.cancelPlacing(); a.canvas.glide(0f, 0f, 1.2f, 24f); shot("turned"); a.openGallery(); shot("gallery_theme")
    }

    @Test fun all() {
        a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); settle(); scene()
        shot("main"); tap("Pens"); shot("pens"); a.panel!!.body.let { (it.parent as android.widget.ScrollView).scrollTo(0, 5000) }; shot("pens2")
        a.closePanel(); a.useBrush(a.brushes.first { it.id == "blur" }); tap("Pens"); shot("pens_blur"); a.closePanel(); a.useBrush(a.brushes[0])
        tap("Pens"); tap("Presets"); tap("Default, starting pen"); shot("presets"); tap("Save this pen as a preset"); shot("savepreset"); a.closeSheet(); a.closePanel()
        tap("Color"); shot("color"); tap("App"); shot("appcolor"); tap("Color"); tap("Layers"); shot("layers"); tap("Blend mode Normal"); shot("blend"); a.closePanel(); tap("Line smoother"); shot("smooth")
        tap("Perspective, figures and filters"); tap("2"); shot("perspective"); tap("3"); shot("perspective3"); a.doc!!.perspective.count = 0; tap("Mirror"); tap("Kaleidoscope"); shot("mirror"); tap("Water"); shot("water"); a.closePanel(); tap("Layers"); tap("Background sky"); shot("sky0"); tap("Sunset"); tap("Water below"); tap("Color 3"); shot("sky"); tap("Color 3"); a.closePanel(); shot("skyon"); a.doc!!.sky.on = false; a.useBrush(a.brushes.first { it.tip == Tip.CLOUD }); tap("Pens"); shot("pens_cloud"); a.closePanel(); a.useBrush(a.brushes[0]); tap("Perspective, figures and filters"); a.doc!!.symmetry.mode = Symmetry.Mode.OFF; a.closePanel()
        tap("Layers"); tap("Add gradient layer"); shot("gradient"); tap("Color 2"); shot("gradient2"); a.closePanel(); tap("Layers"); shot("layers_gradient"); a.closePanel(); while (a.doc!!.layers.size > 3) a.undo()
        guide = POSE; tap("Perspective, figures and filters"); shot("pose0"); tap("Pose 1"); shot("pose"); tap("Upper body"); shot("pose_bust"); a.closePanel(); shot("pose_draw"); a.doc!!.pose.on = false; guide = 0
        for (id in listOf("palm", "bark", "concrete", "oil", "hair", "windows", "spark", "wash", "canvas", "sprinkle", "splash", "glow", "liner")) { a.useBrush(a.brushes.first { it.id == id }); tap("Pens"); shot("pens_$id"); a.closePanel() }
        a.useBrush(a.brushes.first { it.tip == Tip.WARP }); tap("Pens"); shot("pens_warp"); a.closePanel(); a.useBrush(a.brushes.first { it.tip == Tip.SCATTER }); tap("Pens"); shot("pens_scatter"); a.closePanel(); a.useBrush(a.brushes[0])
        tap("Fill"); tap("Fill"); shot("fill"); a.pickTool(Tool.BRUSH); a.closePanel()
        tap("Save an area as image"); shot("export"); a.endExport()
        a.pickTool(Tool.TEXT); a.onTextAt(0f, -100f); shot("text"); a.closeSheet()
        a.canvas.floating = FloatingText("Hello waves", TextStyle(4), 0xFF0B4FC0.toInt(), 110f, a.faces).also { it.cy = -120f; it.angle = -8f; it.cx = 40f }
        a.javaClass.getDeclaredMethod("startPlacing").apply { isAccessible = true }.invoke(a); shot("place"); a.place()
        a.canvas.pan(0f, 0f); a.canvas.glide(0f, 0f, .06f); shot("far"); a.canvas.glide(-230f, -430f, 14f); shot("near"); a.canvas.glide(0f, 0f, 1f); settle()
        a.openGallery(); shot("gallery"); a.closeGallery(); a.fresh(); settle(); a.openGallery(); shot("gallery2")
        tap("Delete Drawing 1"); shot("delete")
    }

    private fun more(n: String) {
        a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); settle(); scene(); shot("${n}_main"); a.pickTool(Tool.LASSO); a.choose(Selection.of(Path().apply { addOval(-360f, -560f, -90f, -290f, Path.Direction.CW); addRect(-300f, 200f, 300f, 420f, Path.Direction.CW) })); shot("${n}_lasso"); tap("More settings"); shot("${n}_lassopanel"); a.closePanel()
        a.lift(a.doc!!.layers[1], null); a.canvas.floating!!.let { it.pullCorner(1, -40f, 90f); it.pullCorner(2, -30f, -60f) }; tap("Perspective: pull the corners"); shot("${n}_quad"); tap("Turn in 3D"); a.canvas.floating!!.let { it.unbend(); it.tilt(48f, 20f) }; a.canvas.invalidate(); shot("${n}_turn3d"); a.place(); shot("${n}_placed"); a.undo(); a.choose(null); a.pickTool(Tool.BRUSH)
        tap("Pens"); tap("Pressure"); shot("${n}_pressure"); tap("Pens"); a.closePanel(); com.wavecurve.draw.ui.Studio.patient = true; guide = POSE; tap("Perspective, figures and filters"); tap("Woman"); tap("Pose 1"); shot("${n}_figure"); tap("Hands and turning"); shot("${n}_hands"); tap("Build"); shot("${n}_build"); tap("Poses"); a.closePanel(); a.doc!!.pose.on = false; guide = FACE; tap("Perspective, figures and filters"); shot("${n}_face0"); tap("Grown-up F"); shot("${n}_face"); for (t in listOf("Shape", "Mood", "View", "Lines")) { tap(t); shot("${n}_face_$t") }; tap("Faces"); a.closePanel(); shot("${n}_face_draw"); guide = 0
        a.doc!!.face.on = false; tap("Layers"); shot("${n}_layers"); a.closePanel(); a.openGallery(); shot("${n}_gallery")
    }
    @Test fun more() = more("m")
    @Test @Config(qualifiers = "w360dp-h780dp-480dpi") fun narrow() = more("n")
    @Test @Config(qualifiers = "w892dp-h412dp-land-420dpi") fun low() = more("w")
}
