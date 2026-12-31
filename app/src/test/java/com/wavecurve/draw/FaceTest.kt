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

/** The head to draw faces by. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class FaceTest {
    private val out = File(System.getProperty("java.io.tmpdir"), "drawshots").apply { mkdirs() }
    private fun save(b: Bitmap, n: String) = File(out, n).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private val pen = Portrait()

    @Before fun load() = Heads.load(RuntimeEnvironment.getApplication())

    /** Puts a face on a picture the way the canvas does. */
    private fun show(c: Canvas, f: Face, x: Float, y: Float, scale: Float, line: Float = 1.6f, fine: Float = 2f) {
        val s = pen.draw(f, scale, x, y, f.angle, null, line, true, fine)!!; val m = Matrix(); s.on(m); val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun put(b: Bitmap?, color: Int) { p.color = color; b?.let { c.drawBitmap(it, m, p) } }
        put(s.shade, 0x991FA3EE.toInt()); put(s.thirds, 0xFF3E9E1F.toInt()); put(s.cross, 0xFFE8622C.toInt()); put(s.lines, 0xFF0A4A7A.toInt())
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f; for (r in s.rings) { p.color = if (r.kind == Portrait.BALL) 0xFF0E8FE0.toInt() else 0xFF7A4FD0.toInt(); c.drawPath(r.front, p); p.alpha = 70; c.drawPath(r.back, p) }
    }

    private fun sheet(name: String, cols: Int, cell: Int, all: List<Pair<String, Face>>) {
        val rows = (all.size + cols - 1) / cols; val b = Bitmap.createBitmap(cols * cell, rows * (cell * 5 / 4), Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(-1); val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f }
        all.forEachIndexed { i, (n, f) -> val x = i % cols * cell; val y = i / cols * (cell * 5 / 4); show(c, f, x + cell / 2f, y + cell * .64f, cell * 2.7f); c.drawText(n, x + 10f, y + 26f, t) }; save(b, name)
    }

    @Test fun facesAndMoods() {
        val faces = ArrayList<Pair<String, Face>>()
        for (v in Visage.ALL) faces.add(v.label to Face().apply { become(v); ball = false })
        for (v in Visage.ALL) faces.add(v.label to Face().apply { become(v); yaw = 0f; pitch = 0f; thirds = true })
        for (v in Visage.ALL) faces.add(v.label to Face().apply { become(v); yaw = -1.5708f; pitch = 0f; box = true })
        sheet("face_all.png", 5, 420, faces)
        sheet("face_moods.png", 7, 340, listOf(false, true).flatMap { m -> Feeling.ALL.mapIndexed { i, q -> q.label to Face().apply { male = m; mood = i; ball = false; yaw = -.42f } } })
        sheet("face_traits.png", 6, 340, Trait.entries.flatMap { t -> listOf(t.lo, 1f).map { v -> "${t.label} $v" to Face().apply { this[t] = v; ball = false; cross = false; yaw = -.45f } } })
        sheet("face_views.png", 6, 360, Face.VIEWS.map { (n, y, p) -> n to Face().apply { yaw = y; pitch = p } })
    }

    @Test fun howLong() {
        val f = Face(); repeat(4) { pen.draw(f, 2600f, 500f, 600f, 0f, null, 2.4f, true) }; for ((fine, n) in listOf(1f to 12, 2f to 6)) { val from = System.nanoTime(); var s: Portrait.Shot? = null; repeat(n) { f.orbit(.01f, 0f); s = pen.draw(f, 2600f, 500f, 600f, 0f, null, 2.4f, true, fine) }; println("FACE x$fine ${s!!.lines.width}x${s!!.lines.height} %.1f ms".format((System.nanoTime() - from) / 1e6 / n)) }
        val h = Heads.all[0]; val a = FloatArray(h.size * 3); val from = System.nanoTime(); repeat(20) { f.shape(h, a, FloatArray(h.size * 3)) }; println("FACE shape ${h.size} points %.1f ms".format((System.nanoTime() - from) / 1e6 / 20))
    }
}
