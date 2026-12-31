package com.wavecurve.draw.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.ceil

/** An image or text that can still be moved, scaled and turned before it becomes pixels. */
abstract class Floating {
    var cx = 0f; var cy = 0f
    var scale = 1f
    /** Extra width and height on top of [scale]. */
    var wide = 1f; var tall = 1f
    var angle = 0f   // degrees
    var flip = false
    /** Set when this was taken out of a layer and has to go back there. */
    var lift: Lift? = null
    abstract val w: Float
    abstract val h: Float
    abstract fun draw(c: Canvas)
    /** It only helps to draw and stays with the drawing, instead of being placed once. */
    open val helper get() = false

    /** How far each corner (clockwise from the upper left) is pulled out of place, as shares of width and height. */
    val pull = FloatArray(8)
    /** Turned in space around its upright and its level axis, degrees. */
    var turnY = 0f; var turnX = 0f
    val bent get() = turnX != 0f || turnY != 0f || pull.any { it != 0f }

    fun unbend() { pull.fill(0f); turnX = 0f; turnY = 0f }

    /** Seen from a little distance, turned in space: a flat point of the picture. */
    private fun seen(x: Float, y: Float, o: FloatArray, i: Int) {
        val a = Math.toRadians(turnY.toDouble()); val b = Math.toRadians(turnX.toDouble()); val sw = scale * wide; val sh = scale * tall
        val px = (x - w / 2) * sw; val py = (y - h / 2) * sh   // in true proportions, however it was stretched
        val x1 = px * Math.cos(a); val z1 = px * Math.sin(a); val y2 = py * Math.cos(b) - z1 * Math.sin(b); val z2 = py * Math.sin(b) + z1 * Math.cos(b)
        val eye = 2.4 * Math.hypot(w * sw.toDouble(), h * sh.toDouble()); val k = eye / (eye + z2)
        o[i] = (x1 * k / sw).toFloat() + w / 2; o[i + 1] = (y2 * k / sh).toFloat() + h / 2
    }

    private fun quad(): FloatArray { val o = FloatArray(8); for (i in 0 until 4) seen((if (i == 1 || i == 2) w else 0f) + pull[i * 2] * w, (if (i >= 2) h else 0f) + pull[i * 2 + 1] * h, o, i * 2); return o }

    private fun fits(q: FloatArray): Boolean {
        // all corners must turn the same way, or it would fold over itself
        for (i in 0 until 4) { val j = (i + 1) % 4; val k = (i + 2) % 4; if ((q[j * 2] - q[i * 2]) * (q[k * 2 + 1] - q[j * 2 + 1]) - (q[j * 2 + 1] - q[i * 2 + 1]) * (q[k * 2] - q[j * 2]) < w * h * .012f) return false }
        return true
    }

    private fun flat() = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)

    /** Moves corner [i] by a distance on the canvas, unless the picture would fold. */
    fun pullCorner(i: Int, dx: Float, dy: Float): Boolean {
        val at = floatArrayOf(quad()[i * 2], quad()[i * 2 + 1]); val m = placed(); m.mapPoints(at); at[0] += dx; at[1] += dy
        val back = Matrix(); if (!m.invert(back)) return false; back.mapPoints(at)
        if (turnX != 0f || turnY != 0f) { val o = FloatArray(8); val f = flat(); for (k in 0 until 4) seen(f[k * 2], f[k * 2 + 1], o, k * 2); val space = Matrix(); val inv = Matrix(); if (!space.setPolyToPoly(f, 0, o, 0, 4) || !space.invert(inv)) return false; inv.mapPoints(at) }
        val ox = pull[i * 2]; val oy = pull[i * 2 + 1]
        pull[i * 2] = at[0] / w - (if (i == 1 || i == 2) 1f else 0f); pull[i * 2 + 1] = at[1] / h - (if (i >= 2) 1f else 0f)
        if (fits(quad())) return true
        pull[i * 2] = ox; pull[i * 2 + 1] = oy; return false
    }

    fun tilt(dy: Float, dx: Float) {
        val a = turnY; val b = turnX; turnY = (turnY + dy).coerceIn(-80f, 80f); turnX = (turnX + dx).coerceIn(-80f, 80f)
        if (!fits(quad())) { turnY = a; turnX = b }
    }

    val matrix: Matrix get() {
        val m = placed(); if (!bent) return m
        val q = Matrix(); if (q.setPolyToPoly(flat(), 0, quad(), 0, 4)) m.preConcat(q); return m
    }

    /** Where it lies, before any bending. */
    private fun placed() = Matrix().apply {
        postTranslate(-w / 2, -h / 2); postScale(scale * (if (flip) -wide else wide), scale * tall); postRotate(angle); postTranslate(cx, cy)
    }
    val bounds: RectF get() = RectF(0f, 0f, w, h)

    /** Drags one side (0 top, 1 right, 2 bottom, 3 left, as the picture itself counts them) by a distance on the canvas; the opposite side stays where it is. */
    fun stretch(side: Int, dx: Float, dy: Float) {
        val turn = Math.toRadians(angle.toDouble()); val c = Math.cos(turn).toFloat(); val s = Math.sin(turn).toFloat(); val across = side % 2 == 1
        val ux = if (across) c else -s; val uy = if (across) s else c
        val way = (if (side == 1 || side == 2) 1f else -1f) * (if (across && flip) -1f else 1f)
        val old = if (across) w * scale * wide else h * scale * tall; val new = maxOf(old + (dx * ux + dy * uy) * way, 3f); val half = (new - old) / 2 * way
        if (across) wide *= new / old else tall *= new / old
        cx += ux * half; cy += uy * half
    }
}

/** The hole a lifted piece left behind in [layer]. While [copying], the original stays where it was. */
class Lift(val layer: Layer, val cut: TileEdit) { var copying = false }

class FloatingImage(private var bmp: Bitmap) : Floating() {
    override val w = bmp.width.toFloat()
    override val h = bmp.height.toFloat()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private var stepX = 1f; private var stepY = 1f

    private var final = false

    init { bmp.density = Bitmap.DENSITY_NONE }

    /** Screens refuse to draw very large bitmaps, so while it is being placed a smaller stand-in is shown. */
    private val shown: Bitmap by lazy {
        val m = maxOf(bmp.width, bmp.height)
        if (m <= 2600) bmp else Bitmap.createScaledBitmap(bmp, (bmp.width * 2600L / m).toInt().coerceAtLeast(1), (bmp.height * 2600L / m).toInt().coerceAtLeast(1), true).apply { density = Bitmap.DENSITY_NONE }
    }

    override fun draw(c: Canvas) {
        c.save()
        if (final) { c.scale(stepX, stepY); c.drawBitmap(bmp, 0f, 0f, paint) } else { c.scale(w / shown.width, h / shown.height); c.drawBitmap(shown, 0f, 0f, paint) }
        c.restore()
    }

    /** Halves the picture until the final size is close, which avoids shimmer when shrinking a lot. */
    fun prepare() {
        final = true
        // moved but not resized or turned: land on whole pixels, which keeps every one of them exactly as it was
        if (!bent && scale == 1f && wide == 1f && tall == 1f && angle % 360f == 0f) { cx = Math.round(cx - w / 2) + w / 2; cy = Math.round(cy - h / 2) + h / 2 }
        while (true) {
            val x = scale * wide * stepX <= 0.5f && bmp.width > 2; val y = scale * tall * stepY <= 0.5f && bmp.height > 2; if (!x && !y) break
            val b = Px.bitmap(if (x) (bmp.width + 1) / 2 else bmp.width, if (y) (bmp.height + 1) / 2 else bmp.height)
            Canvas(b).drawBitmap(bmp, null, RectF(0f, 0f, bmp.width / (if (x) 2f else 1f), bmp.height / (if (y) 2f else 1f)), paint)
            bmp = b; if (x) stepX *= 2f; if (y) stepY *= 2f
        }
    }
}

class TextStyle(var font: Int = 0, var bold: Boolean = false, var italic: Boolean = false, var align: Int = 0)

class FloatingText(var text: String, val style: TextStyle, var color: Int, private val px: Float, private val faces: List<Typeface>) : Floating() {
    private lateinit var layout: StaticLayout
    override var w = 1f; private set
    override var h = 1f; private set

    /** Room for strokes that reach out of their letters, as those of handwriting do. */
    private var outX = 0f; private var outY = 0f

    init { rebuild() }

    fun rebuild() {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        tp.textSize = px; tp.color = color
        val want = (if (style.bold) Typeface.BOLD else 0) or (if (style.italic) Typeface.ITALIC else 0)
        val face = Typeface.create(faces[style.font.coerceIn(faces.indices)], want)
        tp.typeface = face
        if (style.bold && !face.isBold) tp.isFakeBoldText = true
        if (style.italic && !face.isItalic) tp.textSkewX = -0.22f
        val width = text.split('\n').maxOf { ceil(tp.measureText(it)) }.toInt().coerceAtLeast(1) + (px * 0.12f).toInt()
        val al = when (style.align) { 1 -> Layout.Alignment.ALIGN_CENTER; 2 -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_NORMAL }
        layout = StaticLayout.Builder.obtain(text, 0, text.length, tp, width).setAlignment(al).setIncludePad(true).build()
        val lines = text.split('\n'); val r = android.graphics.Rect(); outX = 0f; outY = 0f
        for ((i, s) in lines.withIndex()) {
            if (s.isEmpty()) continue; tp.getTextBounds(s, 0, s.length, r); val k = if (i < layout.lineCount) i else layout.lineCount - 1; val y = layout.getLineBaseline(k)
            outX = maxOf(outX, -r.left.toFloat(), r.right - tp.measureText(s) - px * .1f); outY = maxOf(outY, -(y + r.top).toFloat(), (y + r.bottom - layout.height).toFloat())
        }
        w = width + 2 * outX; h = layout.height + 2 * outY
    }

    override fun draw(c: Canvas) { c.save(); c.translate(outX, outY); layout.draw(c); c.restore() }
}
