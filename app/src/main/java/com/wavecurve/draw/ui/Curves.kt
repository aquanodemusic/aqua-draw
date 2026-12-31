package com.wavecurve.draw.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import com.wavecurve.draw.engine.Brush
import com.wavecurve.draw.engine.Document
import com.wavecurve.draw.engine.Grain
import com.wavecurve.draw.engine.Layer
import com.wavecurve.draw.engine.PressureCurve
import com.wavecurve.draw.engine.Render
import com.wavecurve.draw.engine.Smoother
import com.wavecurve.draw.engine.StrokeEngine
import com.wavecurve.draw.ui.Aero.dp
import java.io.File
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Editable pressure to thickness curve. The live pen pressure rides on it as a green bead. */
@SuppressLint("ViewConstructor")
class CurveEditor(c: Context, private val curve: PressureCurve, private val onEdit: (Boolean) -> Unit) : View(c) {
    /** Pressure to show on the curve, or -1. */
    var live = -1f; set(v) { field = v; invalidate() }
    /** What stands beside the first and the last point: how wide the pen is there. */
    var ends: (() -> Pair<String, String>)? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF(); private val path = Path()
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Aero.regular; textSize = dp(12f); color = Aero.INK_SOFT }
    private var grab = -1

    init { contentDescription = "Pressure to thickness curve" }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) MeasureSpec.getSize(h) else dp(172))
    private fun px(v: Float) = r.left + r.width() * v
    private fun py(v: Float) = r.bottom - r.height() * v

    override fun onDraw(c: Canvas) {
        r.set(dp(32f), dp(12f), width - dp(14f), height - dp(22f))
        p.style = Paint.Style.FILL; p.color = -1; p.shader = LinearGradient(0f, r.top, 0f, r.bottom, 0xFFFFFFFF.toInt(), Aero.t(0xFFEDF8FE.toInt()), Shader.TileMode.CLAMP)
        c.drawRoundRect(r, dp(8f), dp(8f), p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(.8f); p.color = Aero.t(0xFFC5E1EF.toInt())
        for (i in 1..3) { c.drawLine(px(i / 4f), r.top, px(i / 4f), r.bottom, p); c.drawLine(r.left, py(i / 4f), r.right, py(i / 4f), p) }
        p.color = Aero.t(0xFF8FC2DE.toInt()); c.drawRoundRect(r, dp(8f), dp(8f), p)
        path.reset()
        for (i in 0..80) { val x = i / 80f; if (i == 0) path.moveTo(px(0f), py(curve(0f))) else path.lineTo(px(x), py(curve(x))) }
        val under = Path(path).apply { lineTo(r.right, r.bottom); lineTo(r.left, r.bottom); close() }
        p.style = Paint.Style.FILL; p.color = -1; p.shader = LinearGradient(0f, r.top, 0f, r.bottom, Aero.t(0x8038B4F5.toInt()), Aero.t(0x1438B4F5), Shader.TileMode.CLAMP); c.drawPath(under, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(2.6f); p.color = Aero.AQUA; c.drawPath(path, p); p.style = Paint.Style.FILL
        for (i in 0 until 4) bead(c, px(curve.x[i]), py(curve.y[i]), dp(if (grab == i) 8f else 6.5f), p, grab == i)
        ends?.invoke()?.let { (a, b) -> t.color = Aero.INK; t.textAlign = Paint.Align.LEFT; val y0 = py(curve.y[0]); c.drawText(a, px(0f) + dp(11f), (if (curve.y[0] > .82f) y0 + dp(19f) else y0 - dp(8f)).coerceAtMost(r.bottom - dp(5f)), t); t.textAlign = Paint.Align.RIGHT; val y1 = py(curve.y[3]); c.drawText(b, px(1f) - dp(11f), (if (curve.y[3] > .82f) y1 + dp(19f) else y1 - dp(8f)).coerceAtMost(r.bottom - dp(5f)), t); t.color = Aero.INK_SOFT }
        if (live >= 0) bead(c, px(live), py(curve(live)), dp(5.5f), p, false, 0xFF69BE22.toInt())
        t.textAlign = Paint.Align.CENTER; c.drawText("pressure", r.centerX(), height - dp(6f), t)
        c.save(); c.rotate(-90f, dp(8f), r.centerY()); t.textAlign = Paint.Align.CENTER; c.drawText("thickness", dp(8f), r.centerY() + dp(4f), t); c.restore()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                grab = (0 until 4).minBy { hypot(px(curve.x[it]) - e.x, py(curve.y[it]) - e.y) }
                if (hypot(px(curve.x[grab]) - e.x, py(curve.y[grab]) - e.y) > dp(44f)) { grab = -1; return false }
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> { curve.move(grab, (e.x - r.left) / r.width(), (r.bottom - e.y) / r.height()); onEdit(false) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { grab = -1; onEdit(true) }
        }
        invalidate()
        return true
    }
}

/** Paints a sample stroke with the real engine: light, firm, light. */
object StrokeSample {
    private val done = android.util.LruCache<String, Bitmap>(230)
    private val work = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "samples").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** Prepares the textures in the background. */
    fun warm() { work.execute { Grain.warm() } }

    /** Shows the pen in [v] as soon as it is drawn; at once if it was shown before. */
    fun show(v: android.widget.ImageView, brush: Brush, color: Int, w: Int, h: Int, maxSize: Float) {
        val state = brush.toJson(); val key = "${brush.id} $color $w $h $maxSize $state"
        v.tag = key
        done.get(key)?.let { v.setImageBitmap(it); return }
        work.execute {
            if (v.tag != key) return@execute   // something else is wanted by now
            val b = done.get(key) ?: render(Brush.all(Aero.d).first { it.id == brush.id }.apply { fromJson(state) }, color, w, h, maxSize).also { done.put(key, it) }
            main.post { if (v.tag == key) v.setImageBitmap(b) }
        }
    }

    /** Waits for everything asked for so far. */
    internal fun settle() { work.submit {}.get() }

    fun render(brush: Brush, color: Int, w: Int, h: Int, maxSize: Float): Bitmap {
        val doc = Document(File("/"), ""); val l = Layer(1, ""); doc.layers.add(l)
        val size = brush.size
        if (brush.size > maxSize) brush.size = maxSize
        if (brush.tip.varied || brush.tip == com.wavecurve.draw.engine.Tip.SPATTER || brush.tip == com.wavecurve.draw.engine.Tip.CRINKLE) brush.size = h * .95f
        if (brush.tip == com.wavecurve.draw.engine.Tip.WARP) brush.size = h * 1.2f
        if (brush.tip == com.wavecurve.draw.engine.Tip.HAIR || brush.tip == com.wavecurve.draw.engine.Tip.OIL) brush.size = h * .55f
        if (brush.tip == com.wavecurve.draw.engine.Tip.CONCRETE) brush.size = h * .62f
        if (brush.tip == com.wavecurve.draw.engine.Tip.IRON) brush.size = h * .72f
        if (brush.tip == com.wavecurve.draw.engine.Tip.CRUST) brush.size = h * .72f
        if (brush.tip == com.wavecurve.draw.engine.Tip.VINE) brush.size = h * .5f
        when (brush.tip) { com.wavecurve.draw.engine.Tip.CUMULUS, com.wavecurve.draw.engine.Tip.CROWN, com.wavecurve.draw.engine.Tip.NET -> brush.size = h * .85f; com.wavecurve.draw.engine.Tip.SURF, com.wavecurve.draw.engine.Tip.FRUIT -> brush.size = h * 1.05f; else -> {} }
        if (brush.tip == com.wavecurve.draw.engine.Tip.WINDOWS) brush.size = h * .46f
        when (brush.tip) { com.wavecurve.draw.engine.Tip.WASH, com.wavecurve.draw.engine.Tip.SPRINKLE, com.wavecurve.draw.engine.Tip.STAIN -> brush.size = h * .8f; com.wavecurve.draw.engine.Tip.SPLASH -> brush.size = h * .75f; com.wavecurve.draw.engine.Tip.CANVAS, com.wavecurve.draw.engine.Tip.VEIL, com.wavecurve.draw.engine.Tip.GLOW -> brush.size = h * .5f; com.wavecurve.draw.engine.Tip.LINER -> brush.size = h * .3f; else -> {} }
        if (brush.tip == com.wavecurve.draw.engine.Tip.DRIP) brush.size = h * .62f
        if (brush.tip == com.wavecurve.draw.engine.Tip.BARK) brush.size = h * .42f
        if (brush.tip == com.wavecurve.draw.engine.Tip.GLOSS) brush.size = h * .34f
        if (brush.tip == com.wavecurve.draw.engine.Tip.PALM) brush.size = h * 1.05f
        when (brush.tip) {
            com.wavecurve.draw.engine.Tip.STAMP -> brush.size = h * when (brush.family) { com.wavecurve.draw.engine.Family.DRY, com.wavecurve.draw.engine.Family.THICK, com.wavecurve.draw.engine.Family.PAINT -> .62f; com.wavecurve.draw.engine.Family.SMALL -> if (brush.stamp!!.scatter > .5f) .42f else .72f; else -> .92f }
            com.wavecurve.draw.engine.Tip.TONE, com.wavecurve.draw.engine.Tip.HATCH, com.wavecurve.draw.engine.Tip.WEB -> brush.size = h * .85f
            com.wavecurve.draw.engine.Tip.MIX, com.wavecurve.draw.engine.Tip.FILTER, com.wavecurve.draw.engine.Tip.CLONE -> brush.size = h * .55f
            else -> {}
        }
        val e = StrokeEngine(doc)
        if (brush.tip.reworks || brush.erases) {
            // something to act on
            val under = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(under); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
            if (brush.tip == com.wavecurve.draw.engine.Tip.MIRROR) { val q = Path(); q.moveTo(w * .08f, h * .5f); q.lineTo(w * .33f, h * .12f); q.lineTo(w * .47f, h * .34f); q.lineTo(w * .60f, h * .2f); q.lineTo(w * .86f, h * .5f); q.close(); c.drawPath(q, p); c.drawCircle(w * .82f, h * .2f, h * .09f, p) }
            else if (brush.tip == com.wavecurve.draw.engine.Tip.WARP) { for (k in 0..2) c.drawRect(w * .06f, h * (.25f + .22f * k), w * .94f, h * (.31f + .22f * k), p) }
            else if (brush.tip == com.wavecurve.draw.engine.Tip.CLONE) { for (i in 0..4) { val t = i * 1.2566f - 1.5708f; c.drawCircle(w * .24f + h * .19f * cos(t), h * .5f + h * .19f * sin(t), h * .13f, p) }; e.shiftX = -w / 2; e.shiftY = 0 }
            else { var x = 0f; while (x < w) { c.drawRect(x, h * .2f, x + h * .11f, h * .8f, p); x += h * .24f } }
            Render.stamp(doc, l, android.graphics.Matrix(), RectF(0f, 0f, w.toFloat(), h.toFloat())) { it.drawBitmap(under, 0f, 0f, null) }
        }
        if (brush.tip == com.wavecurve.draw.engine.Tip.WARP) {
            val q = com.wavecurve.draw.engine.Warp(doc); val how = brush.amount; brush.amount = 0f
            q.begin(l, brush, com.wavecurve.draw.engine.Turn.NONE, w * .3f, h * .2f, 1f, 0)
            for (i in 0..12) q.move(w * .3f, h * (.2f + .04f * i), 1f); q.end(); q.settled()
            q.begin(l, brush, com.wavecurve.draw.engine.Turn.NONE, w * .7f, h * .8f, 1f, 0); for (i in 0..12) q.move(w * .7f, h * (.8f - .04f * i), 1f); q.end()
            brush.amount = how; brush.size = size
            return Render.region(doc, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, true)
        }
        if (brush.tip == com.wavecurve.draw.engine.Tip.MIRROR) {
            brush.size = h * 1.4f; e.begin(l, brush, color, level = h * .54f); e.point(0f, h * .8f, 1f, 0f); e.point(w * .5f, h * .8f, 1f, 0f); e.point(w.toFloat(), h * .8f, 1f, 0f); e.end(); brush.size = size
            return Render.region(doc, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, true)
        }
        if (brush.tip == com.wavecurve.draw.engine.Tip.CLONE) { brush.size = h * .8f; e.begin(l, brush, color); for (i in 0..6) e.point(w * (.72f + .01f * i), h * .5f, 1f, 0f); e.end(); brush.size = size; return Render.region(doc, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, true) }
        if (brush.tip == com.wavecurve.draw.engine.Tip.SHAPE) { e.begin(l, brush, color); for (i in 0..60) { val t = i * .10472f; val r = 1 + .16f * sin(t * 3 + .6f); e.point(w * .5f + w * .30f * r * cos(t), h * .5f + h * .33f * r * sin(t), 1f, 0f) }; e.end(); return Render.region(doc, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, true) }
        var ink = color
        if (brush.tip == com.wavecurve.draw.engine.Tip.CLOUD && Lch.of(color).l < .6f) { val q = Lch.of(color); ink = Lch(.70f, maxOf(q.c, .06f), q.h).argb() }   // bright enough to see the light on it
        if ((brush.tip == com.wavecurve.draw.engine.Tip.PALM || brush.tip == com.wavecurve.draw.engine.Tip.BARK) && Lch.of(color).l < .5f) { val q = Lch.of(color); ink = Lch(.52f, maxOf(q.c, .06f), q.h).argb() }
        if (brush.tip == com.wavecurve.draw.engine.Tip.CRINKLE) {
            // a tinted sheet, so that the bumps have something to show on
            val q = Lch.of(color); val under = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Lch(if (q.l > .8f) .90f else .74f, q.c * .8f, q.h).argb() }
            Render.stamp(doc, l, android.graphics.Matrix(), RectF(0f, 0f, w.toFloat(), h.toFloat())) { it.drawRoundRect(w * .12f, h * .1f, w * .88f, h * .9f, h * .16f, h * .16f, under) }
            val mix = brush.blend; brush.size = h * 1.6f; brush.blend = com.wavecurve.draw.engine.PenBlend.INSIDE
            repeat(3) { e.begin(l, brush, color); e.point(0f, h * .5f, 1f, 0f); e.point(w * .5f, h * .5f, 1f, 0f); e.point(w.toFloat(), h * .5f, 1f, 0f); e.end() }
            brush.size = size; brush.blend = mix; return Render.region(doc, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, true)
        }
        if (brush.tip == com.wavecurve.draw.engine.Tip.SPARK || brush.tip == com.wavecurve.draw.engine.Tip.BUBBLE) {
            // light needs something darker to show on
            val q = Lch.of(color); val under = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Lch(.50f, .10f, if (q.c > .02f) q.h else 235f).argb() }
            Render.stamp(doc, l, android.graphics.Matrix(), RectF(0f, 0f, w.toFloat(), h.toFloat())) { it.drawRoundRect(w * .12f, h * .1f, w * .88f, h * .9f, h * .16f, h * .16f, under) }
            l.alphaLock = true; brush.size = h * 1.1f
            repeat(3) { e.begin(l, brush, 0xFFBFEFFF.toInt()); for (i in 0..12) e.point(w * (.2f + .6f * i / 12), h * .5f, 1f, 0f); e.end() }
            brush.size = size; return Render.region(doc, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, true)
        }
        e.begin(l, brush, ink)
        val m = h * .36f; val n = 60
        for (i in 0..n) {
            val t = i / n.toFloat()
            if (brush.tip == com.wavecurve.draw.engine.Tip.PALM) { e.point(w * .10f + w * .82f * t, h * (.80f - .52f * sin(t * 2.3f)), 1f, 0f); continue }
            if (brush.tip == com.wavecurve.draw.engine.Tip.DRIP || brush.tip == com.wavecurve.draw.engine.Tip.WINDOWS) { e.point(w * .10f + w * .80f * t, h * (if (brush.tip == com.wavecurve.draw.engine.Tip.DRIP) .20f else .60f - .20f * t), 1f, 0f); continue }
            if (brush.tip == com.wavecurve.draw.engine.Tip.BARK) { e.point(w * .12f + w * .76f * t, h * (.5f + .10f * sin(t * 3.14f)), .95f - .3f * t, 0f); continue }
            e.point(m + (w - 2 * m) * t, h * (.5f - .22f * sin(t * 6.28f)), .04f + .96f * sin(t * 3.14159f), 0f)
        }
        e.end()
        // a glow only shows what it does where it has been painted over
        if (brush.tip == com.wavecurve.draw.engine.Tip.GLOW) repeat(3) { e.begin(l, brush, ink); for (i in 0..n) { val t = .25f + .5f * i / n; e.point(m + (w - 2 * m) * t, h * (.5f - .22f * sin(t * 6.28f)), .9f, 0f) }; e.end() }
        brush.size = size
        return Render.region(doc, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, true)
    }
}

/** A small pad to try the pen on while tuning its curve. */
@SuppressLint("ViewConstructor")
class TryPad(c: Context, private val brush: Brush, source: Smoother, private val color: () -> Int, private val onPressure: (Float) -> Unit) : View(c) {
    private val doc = Document(File("/"), "").apply { layers.add(Layer(1, "")) }
    private val engine = StrokeEngine(doc)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hint = c.getDrawable(com.wavecurve.draw.R.drawable.ic_lines)!!.mutate().apply { setTint(Aero.INK_SOFT); alpha = 90 }
    private val back = FieldBack(); private var empty = true
    private val smoother = Smoother(Aero.d).apply { mode = source.mode; strength = source.strength }
    private val feed = Smoother.Out { x, y, p -> engine.point(x, y, p, 0f) }

    private val warp = com.wavecurve.draw.engine.Warp(doc)
    private val mirrors get() = brush.tip == com.wavecurve.draw.engine.Tip.MIRROR
    private val kneads get() = brush.tip == com.wavecurve.draw.engine.Tip.WARP
    private val works get() = brush.tip.reworks && !mirrors   // needs something to work on

    init { contentDescription = "Try the pen here"; clipToOutline = true; outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(12f)) } }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) MeasureSpec.getSize(h) else dp(84))

    override fun onDraw(c: Canvas) {
        back.setBounds(0, 0, width, height); back.draw(c)
        if (kneads) { if (warp.active) { warp.tick(android.os.SystemClock.uptimeMillis()); warp.flush(); if (warp.restless || warp.pending) postInvalidateOnAnimation() } } else { engine.flush(); if (engine.pending) postInvalidateOnAnimation() }
        if (empty) { val s = dp(15); hint.setBounds(width / 2 - s, height / 2 - s, width / 2 + s, height / 2 + s); hint.draw(c) }
        Render.layer(doc, doc.layers[0], c, RectF(0f, 0f, width.toFloat(), height.toFloat()), 1f, p)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val pen = e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
        fun pr(v: Float) = if (pen) v.coerceIn(0f, 1f) else .55f
        if (kneads) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent.requestDisallowInterceptTouchEvent(true)
                    if (empty) { empty = false; Render.stamp(doc, doc.layers[0], android.graphics.Matrix(), RectF(0f, 0f, width.toFloat(), height.toFloat())) { q -> p.color = Aero.INK; var x = dp(10f); while (x < width) { q.drawRect(x, dp(12f), x + dp(3f), height - dp(12f), p); x += dp(12f) } } }
                    warp.begin(doc.layers[0], brush, com.wavecurve.draw.engine.Turn.NONE, e.x, e.y, pr(e.pressure), e.eventTime)
                }
                MotionEvent.ACTION_MOVE -> warp.move(e.x, e.y, pr(e.pressure))
                else -> { warp.end(); warp.settled() }
            }
            invalidate(); return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true); requestUnbufferedDispatch(e)
                if (mirrors && empty) Render.stamp(doc, doc.layers[0], android.graphics.Matrix(), RectF(0f, 0f, width.toFloat(), height / 2f)) { q -> p.color = Aero.INK; for (k in 0..4) q.drawCircle(width * (.1f + .2f * k), height * (.34f - .07f * (k % 2)), height * .13f, p) }
                if (works && empty) { Render.stamp(doc, doc.layers[0], android.graphics.Matrix(), RectF(0f, 0f, width.toFloat(), height.toFloat())) { q -> p.color = Aero.INK; for (k in 0..8) q.drawCircle(width * (.06f + .11f * k), height * (.5f + .16f * (k % 2 * 2 - 1)), height * .2f, p) }; engine.shiftX = dp(24); engine.shiftY = dp(9) }
                empty = false; engine.begin(doc.layers[0], brush, color(), level = if (mirrors) height * .5f else Float.NaN); smoother.begin(e.x, e.y, pr(e.pressure), e.eventTime); engine.point(e.x, e.y, pr(e.pressure), 0f) }
            MotionEvent.ACTION_MOVE -> { for (i in 0 until e.historySize) smoother.move(e.getHistoricalX(i), e.getHistoricalY(i), pr(e.getHistoricalPressure(i)), e.getHistoricalEventTime(i), feed); smoother.move(e.x, e.y, pr(e.pressure), e.eventTime, feed) }
            MotionEvent.ACTION_UP -> { smoother.end(feed); engine.end() }
            MotionEvent.ACTION_CANCEL -> engine.cancel()
        }
        onPressure(if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) -1f else pr(e.pressure))
        invalidate(); return true
    }
}

/** Runs a deliberately shaky line through the real smoother: grey in, blue out. */
@SuppressLint("ViewConstructor")
class SmoothPreview(c: Context, private val source: Smoother) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val back = FieldBack()
    init { contentDescription = "Smoothing preview" }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), dp(104))

    override fun onDraw(c: Canvas) {
        back.setBounds(0, 0, width, height); back.draw(c)
        val rnd = java.util.Random(5); val raw = Path(); val out = Path()
        val s = Smoother(Aero.d); s.mode = source.mode; s.strength = source.strength
        val n = 130; var jx = 0f; var jy = 0f
        for (i in 0..n) {
            val t = i / n.toFloat()
            jx = jx * .55f + (rnd.nextFloat() - .5f) * dp(4.6f); jy = jy * .55f + (rnd.nextFloat() - .5f) * dp(7.5f)
            val x = dp(20f) + (width - dp(40f)) * t + jx; val y = height * (.5f - .29f * sin(t * 9.4f)) + jy
            if (i == 0) { raw.moveTo(x, y); s.begin(x, y, 1f, 0); out.moveTo(x, y) }
            else { raw.lineTo(x, y); s.move(x, y, 1f, i * 9L) { a, b, _ -> out.lineTo(a, b) } }
        }
        s.end { a, b, _ -> out.lineTo(a, b) }
        p.strokeWidth = dp(3.4f); p.color = Aero.AQUA; c.drawPath(out, p)
        p.strokeWidth = dp(1f); p.color = Aero.t(0xFF8096A6.toInt()); c.drawPath(raw, p)
    }
}

/** The wheel for the interface color: hue around it, airy in the middle, earthy at the rim, so browns are on it too. */
@SuppressLint("ViewConstructor")
class ThemeWheel(c: Context, private val onPick: (Theme, Boolean) -> Unit) : View(c) {
    var theme: Theme? = Aero.theme; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var disc: Bitmap? = null

    init { contentDescription = "App color wheel" }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), dp(212))
    private val radius get() = height / 2f - dp(6f)

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = radius
        val b = disc ?: paintDisc().also { disc = it }
        p.shader = android.graphics.BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(android.graphics.Matrix().apply { setScale(2 * r / b.width, 2 * r / b.height); postTranslate(cx - r, cy - r) }) }
        p.style = Paint.Style.FILL; p.color = -1; c.drawCircle(cx, cy, r, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(2f); p.color = 0xCCFFFFFF.toInt(); c.drawCircle(cx, cy, r, p)
        val t = theme ?: Theme(245f, .42f)
        val a = Math.toRadians(t.hue.toDouble()); val q = r * .97f * place(t.depth)
        val x = cx + q * kotlin.math.cos(a).toFloat(); val y = cy + q * sin(a).toFloat()
        p.style = Paint.Style.FILL; p.color = 0x33000000; c.drawCircle(x, y + dp(1f), dp(12f), p); p.color = -1; c.drawCircle(x, y, dp(11.5f), p)
        p.color = if (theme == null) 0xFF0E8FE0.toInt() else t.accent; c.drawCircle(x, y, dp(8.5f), p)
    }

    // clear colors get most of the disc, the deep ones the outer rim
    private fun depth(q: Float) = Math.pow((q / .97).coerceIn(0.0, 1.0), 2.7).toFloat()
    private fun place(depth: Float) = Math.pow(depth.toDouble(), 1 / 2.7).toFloat()

    private fun paintDisc(): Bitmap {
        val n = 220; val px = IntArray(n * n); val m = n / 2f
        for (y in 0 until n) for (x in 0 until n) {
            val dx = x + .5f - m; val dy = y + .5f - m; val q = hypot(dx, dy) / m
            if (q < 1.03f) px[y * n + x] = Theme(Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat(), depth(q)).accent
        }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val dx = e.x - width / 2f; val dy = e.y - height / 2f; val q = hypot(dx, dy) / radius
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { if (q > 1.1f) return false; parent.requestDisallowInterceptTouchEvent(true) }
        val t = Theme(Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat(), depth(q))
        theme = t
        onPick(t, e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL)
        return true
    }
}

/** Button that shows a pressure curve instead of naming it. */
@SuppressLint("ViewConstructor")
class CurveChip(c: Context, name: String, private val curve: PressureCurve) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(2f); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    init { contentDescription = name; tooltipText = name; isClickable = true; isFocusable = true; background = Gel(Gel.Kind.CLEAR, dp(12f)) }
    override fun onDraw(c: Canvas) {
        val x0 = dp(11f); val x1 = width - dp(11f); val y0 = height - dp(9f); val y1 = dp(9f)
        path.reset(); for (i in 0..24) { val t = i / 24f; val x = x0 + (x1 - x0) * t; val y = y0 + (y1 - y0) * curve(t); if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
        p.color = Aero.INK; c.drawPath(path, p)
    }
}

/** Shows what a figure turns into when it is repeated inside itself. */
@SuppressLint("ViewConstructor")
class SpiralView(c: Context, private val s: com.wavecurve.draw.engine.Spiral) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }; private val back = FieldBack()
    /** How small this picture is compared to a figure on the canvas. */
    private val SMALL = .3f
    init { contentDescription = "Preview of the copies"; setLayerType(LAYER_TYPE_SOFTWARE, null) }
    override fun onDraw(c: Canvas) {
        back.setBounds(0, 0, width, height); back.draw(c); val r = height * .43f; val mx = width / 2f; val my = height / 2f
        val from = when (s.form) {
            com.wavecurve.draw.engine.Spiral.Form.RECTANGLE -> s.figure(mx - r * 1.35f, my - r, mx + r * 1.35f, my + r)
            com.wavecurve.draw.engine.Spiral.Form.FREE -> { val t = ArrayList<Float>(); for (i in 0..120) { val w = i / 120f * 6.2832f; val q = r * (.80f + .20f * sin(w * 3 + .6f) + .07f * sin(w * 2)); t.add(mx + q * 1.25f * kotlin.math.cos(w)); t.add(my + q * sin(w)); t.add(.6f) }; com.wavecurve.draw.engine.Outline.drawn(t)!! }
            else -> s.figure(mx, my, mx, my - r)
        }
        // the point it wanders to lies on the canvas; here it only hints at it
        val x = s.x; val y = s.y; s.x = mx + r * .55f; s.y = my - r * .3f; val set = s.copies(from, dp(1f)); val o = set.o; val all = set.all; s.x = x; s.y = y; fun t(k: Int) = k / maxOf(1, all.size - 1).toFloat()
        fun soften(k: Int) { val b = s.haze(t(k)) * SMALL; p.maskFilter = if (b > .2f) android.graphics.BlurMaskFilter(b, android.graphics.BlurMaskFilter.Blur.NORMAL) else null }
        c.save(); c.clipRect(dp(2f), dp(2f), width - dp(2f), height - dp(2f)); val fills = s.look != com.wavecurve.draw.engine.Spiral.Look.LINES
        if (fills) { p.style = Paint.Style.FILL; for ((k, a) in all.withIndex()) { p.color = s.color(t(k)); soften(k); c.drawPath(o.path(a, true), p) } }
        p.style = Paint.Style.STROKE; fun wide(k: Int) = dp(if (fills) .8f else 1.3f) * (if (s.thin) 1 - .8f * t(k) else 1f) + s.haze(t(k)) * SMALL * .5f
        val ink = Aero.INK
        if (s.join) { val j = set.joints; for (k in 1 until all.size) { p.strokeWidth = wide(k); p.color = if (fills) ink else s.color(t(k)); soften(k); for (i in j) c.drawLine(all[k - 1][i * 2], all[k - 1][i * 2 + 1], all[k][i * 2], all[k][i * 2 + 1], p) } }
        if (s.look != com.wavecurve.draw.engine.Spiral.Look.FILL) for ((k, a) in all.withIndex()) { p.strokeWidth = wide(k); p.color = if (fills) ink else s.color(t(k)); soften(k); c.drawPath(o.path(a), p) }
        p.maskFilter = null; c.restore()
    }
}
