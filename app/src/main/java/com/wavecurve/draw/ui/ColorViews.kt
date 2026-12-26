package com.wavecurve.draw.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.MotionEvent
import android.view.View
import com.wavecurve.draw.ui.Aero.dp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Hue ring around a saturation / brightness square. */
@SuppressLint("ViewConstructor")
class ColorWheel(c: Context, color: Int, private val onColor: (Int, Boolean) -> Unit) : View(c) {
    private val hsv = FloatArray(3).also { Color.colorToHSV(color, it) }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val sq = RectF()
    private var part = 0
    var color: Int
        get() = Color.HSVToColor(hsv)
        set(v) {
            val h = hsv[0]; Color.colorToHSV(v, hsv)
            if (hsv[1] == 0f || hsv[2] == 0f) hsv[0] = h   // greys have no hue of their own
            invalidate()
        }

    init { contentDescription = "Color wheel" }

    override fun onMeasure(w: Int, h: Int) { val s = min(MeasureSpec.getSize(w), dp(236)); setMeasuredDimension(MeasureSpec.getSize(w), s) }

    private val cx get() = width / 2f
    private val cy get() = height / 2f
    private val outer get() = height / 2f - dp(4f)
    private val ring get() = dp(25f)

    override fun onDraw(c: Canvas) {
        val mid = outer - ring / 2
        p.style = Paint.Style.STROKE; p.strokeWidth = ring; p.color = -1
        p.shader = SweepGradient(cx, cy, IntArray(13) { Color.HSVToColor(floatArrayOf(it * 30f % 360f, 1f, 1f)) }, null)
        c.drawCircle(cx, cy, mid, p)
        // light on the ring
        p.strokeWidth = ring * .34f; p.shader = LinearGradient(0f, cy - outer, 0f, cy + outer * .3f, 0xB3FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, mid + ring * .2f, p)
        p.shader = null; p.strokeWidth = dp(1.2f); p.color = 0x99FFFFFF.toInt()
        c.drawCircle(cx, cy, outer, p); c.drawCircle(cx, cy, outer - ring, p)
        p.style = Paint.Style.FILL; p.color = -1
        val s = (outer - ring - dp(9f)) * .7071f
        sq.set(cx - s, cy - s, cx + s, cy + s)
        val pure = Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))
        p.shader = ComposeShader(LinearGradient(0f, sq.top, 0f, sq.bottom, -1, 0xFF000000.toInt(), Shader.TileMode.CLAMP),
            LinearGradient(sq.left, 0f, sq.right, 0f, -1, pure, Shader.TileMode.CLAMP), PorterDuff.Mode.MULTIPLY)
        c.drawRoundRect(sq, dp(7f), dp(7f), p); p.shader = null
        val a = Math.toRadians(hsv[0].toDouble())
        knob(c, cx + mid * cos(a).toFloat(), cy + mid * sin(a).toFloat(), dp(11f), pure)
        knob(c, sq.left + sq.width() * hsv[1], sq.bottom - sq.height() * hsv[2], dp(10f), color)
    }

    private fun knob(c: Canvas, x: Float, y: Float, r: Float, col: Int) {
        p.style = Paint.Style.FILL; p.color = col or (0xFF shl 24); c.drawCircle(x, y, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(4.4f); p.color = Aero.t(0x660A3350); c.drawCircle(x, y, r, p)
        p.strokeWidth = dp(2.8f); p.color = -1; c.drawCircle(x, y, r, p)
        p.style = Paint.Style.FILL
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val dx = e.x - cx; val dy = e.y - cy
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val q = hypot(dx, dy)
                part = if (q > outer + dp(14f)) 0 else if (q > outer - ring - dp(5f)) 1 else 2
                if (part == 0) return false
                parent.requestDisallowInterceptTouchEvent(true)
            }
        }
        if (part == 1) hsv[0] = ((Math.toDegrees(atan2(dy, dx).toDouble()) + 360) % 360).toFloat()
        else { hsv[1] = ((e.x - sq.left) / sq.width()).coerceIn(0f, 1f); hsv[2] = ((sq.bottom - e.y) / sq.height()).coerceIn(0f, 1f) }
        invalidate()
        onColor(color, e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL)
        return true
    }
}

/** A round, glossy drop of color. */
@SuppressLint("ViewConstructor")
class Orb(c: Context, color: Int, label: String, private val radius: Float) : View(c) {
    var color = color; set(v) { field = v; invalidate() }
    /** Shows how much a color lets through. */
    var glass = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { isClickable = true; isFocusable = true; contentDescription = label }

    override fun onDraw(c: Canvas) {
        val x = width / 2f; val y = height / 2f; val r = dp(radius) * (if (isPressed) .92f else 1f)
        p.shader = null; p.style = Paint.Style.FILL
        p.color = Aero.t(0x260A4C80); c.drawCircle(x, y + dp(.8f), r + dp(1.6f), p)
        p.color = -1; c.drawCircle(x, y, r + dp(1.6f), p)
        if (glass && color ushr 24 != 255) { p.color = 0xFFC9D6DE.toInt(); c.drawArc(x - r, y - r, x + r, y + r, 135f, 180f, true, p); p.color = color; c.drawCircle(x, y, r, p) }
        else { p.color = color or (0xFF shl 24); c.drawCircle(x, y, r, p) }
        // only a breath of light at the top, so that the color itself is easy to judge
        p.shader = LinearGradient(0f, y - r, 0f, y, 0x3DFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP); c.drawCircle(x, y, r, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(.8f); p.color = Aero.t(0x4D0A3350); c.drawCircle(x, y, r, p)
        if (isSelected) { p.strokeWidth = dp(2.2f); p.color = Aero.AQUA; c.drawCircle(x, y, r + dp(3.4f), p) }
        p.style = Paint.Style.FILL
    }
    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
}

/** A small window onto a sky, or onto plain paper. */
@SuppressLint("ViewConstructor")
class SkySwatch(c: Context, look: IntArray?, paper: Int, label: String) : View(c) {
    private val sky = look?.let { com.wavecurve.draw.engine.Backdrop().apply { use(it) } }; private val flat = paper
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF(); private val clip = android.graphics.Path()
    init { isClickable = true; isFocusable = true; contentDescription = label; tooltipText = label }

    override fun onDraw(c: Canvas) {
        val q = dp(10f); r.set(dp(3.5f), dp(4f), width - dp(3.5f), height - dp(4f)); if (isPressed) r.inset(dp(1f), dp(1f))
        clip.rewind(); clip.addRoundRect(r, q, q, android.graphics.Path.Direction.CW); c.save(); c.clipPath(clip)
        if (sky != null) { if (sky.clear) c.drawColor(-1); sky.y0 = r.top; sky.y1 = r.bottom; sky.paint(c, 1f, 0f, 0f, r.left, r.top, r.right, r.bottom) } else c.drawColor(flat)
        c.restore(); p.style = Paint.Style.STROKE; p.strokeWidth = dp(1f); p.color = Aero.t(0x590A3350); c.drawRoundRect(r, q, q, p)
        if (sky == null) { p.color = Aero.INK_SOFT; p.strokeWidth = dp(1.5f); val x = r.centerX(); val y = r.centerY(); val s = dp(4.5f); c.drawLine(x - s, y - s, x + s, y + s, p); c.drawLine(x + s, y - s, x - s, y + s, p) }
        if (isSelected) { r.inset(-dp(2f), -dp(2f)); p.strokeWidth = dp(2.2f); p.color = Aero.AQUA; c.drawRoundRect(r, q + dp(2f), q + dp(2f), p) }
        p.style = Paint.Style.FILL
    }
    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
}

/** One figure to choose from. */
@SuppressLint("ViewConstructor")
class PoseChip(c: Context, private val id: Int) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }; private val q = android.graphics.Path(); private val m = android.graphics.Matrix(); private val r = RectF()
    init { isClickable = true; isFocusable = true; contentDescription = "Pose ${id + 1}" }
    override fun setSelected(on: Boolean) { super.setSelected(on); background = Gel(if (on) Gel.Kind.AQUA else Gel.Kind.CLEAR, dp(14f)) }
    override fun onDraw(c: Canvas) {
        val P = com.wavecurve.draw.engine.Poses; val path = P.path(id, if (P.has(id, 1)) 1 else (0..4).first { P.has(id, it) }) ?: return
        path.computeBounds(r, true); val k = min((width - dp(10f)) / r.width(), (height - dp(10f)) / r.height()); m.setTranslate(-r.centerX(), -r.centerY()); m.postScale(k, k); m.postTranslate(width / 2f, height / 2f); path.transform(m, q)
        p.strokeWidth = dp(1.1f); p.color = if (isSelected) Aero.ON else Aero.INK; c.drawPath(q, p)
    }
}
