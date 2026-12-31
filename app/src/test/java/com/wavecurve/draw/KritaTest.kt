package com.wavecurve.draw

import android.graphics.*
import com.wavecurve.draw.engine.*
import com.wavecurve.draw.ui.Aero
import com.wavecurve.draw.ui.StrokeSample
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

/** The pens and filters that came over from Krita. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class KritaTest {
    private val out = File(System.getProperty("java.io.tmpdir"), "drawshots").apply { mkdirs() }
    private fun save(b: Bitmap, n: String) = File(out, n).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun doc() = Document(File(RuntimeEnvironment.getApplication().filesDir, "t" + System.nanoTime()), "t").apply { layers.add(newLayer()) }
    private fun picture(d: Document, w: Int, h: Int, bare: Boolean = false) = Render.region(d, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, bare)

    @Before fun tips() { Stamps.open = { RuntimeEnvironment.getApplication().assets.open(it) } }

    /** Something to look at: paper, shapes and strokes. */
    private fun scene(d: Document, l: Layer = d.activeLayer) = Render.stamp(d, l, Matrix(), RectF(0f, 0f, 520f, 380f)) { c ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, 380f, 0xFF7CC8F0.toInt(), 0xFFFFE7C4.toInt(), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 520f, 380f, p); p.shader = null
        p.color = 0xFFF25C54.toInt(); c.drawCircle(150f, 150f, 80f, p); p.color = 0xFFFFD166.toInt(); c.drawCircle(180f, 120f, 36f, p)
        p.color = 0xFF2D6A4F.toInt(); val q = Path(); q.moveTo(250f, 330f); q.lineTo(360f, 90f); q.lineTo(480f, 330f); q.close(); c.drawPath(q, p)
        p.color = 0xFF14213D.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = 5f; for (i in 0..7) c.drawLine(40f + i * 60, 340f, 70f + i * 60, 280f, p)
        p.style = Paint.Style.FILL; p.textSize = 54f; c.drawText("Aqua", 60f, 270f, p)
    }

    @Test fun allPensOnOneSheet() {
        val pens = Brush.all(3f).filter { it.id.startsWith("k_") }; val w = 460; val h = 230; val cols = 5; val rows = (pens.size + cols - 1) / cols
        val sheet = Bitmap.createBitmap(cols * w, rows * h, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); c.drawColor(-1); val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f }
        pens.forEachIndexed { i, b ->
            val d = doc(); b.reset(2f)
            if (b.tip.reworks) scene(d)
            val e = StrokeEngine(d); if (b.tip == Tip.CLONE) { e.shiftX = -170; e.shiftY = 20 }
            val from = System.nanoTime(); e.begin(d.activeLayer, b, 0xFF1B4F72.toInt()); val n = 70
            for (k in 0..n) { val u = k / n.toFloat(); e.point(50f + 360 * u, 115f - 50 * sin(u * 6.28f), .15f + .85f * sin(u * 3.1416f), 0f); if (k % 6 == 0) e.flush() }
            val edit = e.end(); val ms = (System.nanoTime() - from) / 1e6; assertNotNull(b.id, edit); println("%-12s %.0f ms".format(b.id, ms))
            c.drawBitmap(picture(d, w, h), (i % cols * w).toFloat(), (i / cols * h).toFloat(), null); c.drawText(b.label, i % cols * w + 8f, i / cols * h + 22f, t)
        }
        save(sheet, "krita-pens.png")
        // and what the panel shows of all pens
        val all = Brush.all(3f).filter { !it.erases }; val pw = 200; val ph = 102; val small = Bitmap.createBitmap(10 * 210, (all.size + 9) / 10 * 130, Bitmap.Config.ARGB_8888); val s = Canvas(small); s.drawColor(0xFFEAF7FF.toInt()); t.textSize = 16f
        all.forEachIndexed { i, b -> b.reset(3f); s.drawBitmap(StrokeSample.render(b, 0xFF0A3350.toInt(), pw, ph, 33f), i % 10 * 210f, i / 10 * 130f, null); s.drawText(b.label, i % 10 * 210f + 6, i / 10 * 130f + 120, t) }
        save(small, "krita-samples.png")
    }

    @Test fun allFiltersOnOneSheet() {
        val w = 520; val h = 380; val all = Fx.entries; val cols = 5; val sheet = Bitmap.createBitmap(cols * w / 2 * 2, (all.size + cols - 1) / cols * h, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); c.drawColor(-1); val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 26f; color = -1; setShadowLayer(4f, 0f, 0f, Color.BLACK) }
        all.forEachIndexed { i, fx ->
            val d = doc(); scene(d); val l = d.activeLayer; val f = Filtering(fx); val from = System.nanoTime()
            val keys = l.tiles.keys.toList(); val was = keys.associateWith { d.pixels(l, it) }; val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val q = Canvas(b); q.drawColor(-1)
            val b2 = Bitmap.createBitmap(TS, TS, Bitmap.Config.ARGB_8888); val px = IntArray(TS * TS); var n = 0
            for (k in keys) { f.tile(k, px) { was[it] }; Px.write(b2, px); q.drawBitmap(b2, keyX(k) * TS.toFloat(), keyY(k) * TS.toFloat(), null); n++ }
            println("%-10s %.1f ms per tile".format(fx, (System.nanoTime() - from) / 1e6 / n))
            c.drawBitmap(b, (i % cols * w).toFloat(), (i / cols * h).toFloat(), null); c.drawText(fx.label, i % cols * w + 12f, i / cols * h + 32f, t)
        }
        save(sheet, "krita-filters.png")
    }
}
