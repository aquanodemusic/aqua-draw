package com.wavecurve.draw.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.OverScroller
import android.widget.ScrollView
import android.widget.TextView
import com.wavecurve.draw.R
import com.wavecurve.draw.ui.Aero.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private fun states(selected: Drawable, pressed: Drawable, normal: Drawable?): StateListDrawable = StateListDrawable().apply {
    addState(intArrayOf(android.R.attr.state_selected), selected)
    addState(intArrayOf(android.R.attr.state_pressed), pressed)
    if (normal != null) addState(intArrayOf(), normal)
    setEnterFadeDuration(60); setExitFadeDuration(120)
}

/** Round-cornered icon button; turns into an aqua gel when selected. */
@SuppressLint("ViewConstructor")
class IconButton(c: Context, icon: Int, label: String, private val clear: Boolean = false, private val glyph: Float = 23f) : View(c) {
    private var img: Drawable = c.getDrawable(icon)!!.mutate()
    var tint = Aero.INK; set(v) { field = v; invalidate() }

    init {
        contentDescription = label; tooltipText = label
        isClickable = true; isFocusable = true
        val r = dp(13f); val i = dp(3)
        background = InsetDrawable(states(Gel(Gel.Kind.AQUA, r), Gel(Gel.Kind.PRESSED, r), if (clear) Gel(Gel.Kind.CLEAR, r) else null), i)
    }

    fun icon(id: Int) { icon(context.getDrawable(id)!!.mutate()) }
    fun icon(d: Drawable) { img = d; invalidate() }

    override fun onDraw(c: Canvas) {
        val s = dp(glyph) / 2; val x = width / 2f; val y = height / 2f
        img.setBounds((x - s).toInt(), (y - s).toInt(), (x + s).toInt(), (y + s).toInt())
        img.setTint(if (isSelected) Aero.ON else tint)
        img.alpha = if (isEnabled) 255 else 70
        img.draw(c)
    }

    override fun setEnabled(e: Boolean) { super.setEnabled(e); invalidate() }
    override fun setSelected(s: Boolean) { super.setSelected(s); invalidate() }
    override fun getAccessibilityClassName(): CharSequence = "android.widget.Button"
}

fun label(c: Context, s: CharSequence, size: Float = 15f, bold: Boolean = false, color: Int = Aero.INK): TextView = TextView(c).apply {
    text = s; textSize = size; typeface = if (bold) Aero.semibold else Aero.regular; setTextColor(color); includeFontPadding = false
}

/** Text button on a gel surface. */
fun gelButton(c: Context, s: String, kind: Gel.Kind, icon: Int = 0, onClick: () -> Unit): TextView = label(c, s, 15.5f, true, if (kind == Gel.Kind.CLEAR) Aero.INK else if (kind == Gel.Kind.AQUA) Aero.ON else -1).apply {
    gravity = Gravity.CENTER; minHeight = dp(46); setPadding(dp(18), 0, dp(18), dp(1))
    val r = dp(23f)
    background = states(Gel(Gel.Kind.AQUA, r), Gel(Gel.Kind.PRESSED, r), Gel(kind, r))
    if (kind != Gel.Kind.CLEAR) setShadowLayer(dp(1.5f), 0f, dp(0.8f), if (kind == Gel.Kind.LEAF) 0x99306B06.toInt() else Aero.t(0x99064E8A.toInt()))
    if (icon != 0) {
        val dr = c.getDrawable(icon)!!.mutate(); dr.setTint(currentTextColor); dr.setBounds(0, 0, dp(21), dp(21))
        tooltipText = s
        text = android.text.SpannableString("i").apply { setSpan(android.text.style.ImageSpan(dr, android.text.style.DynamicDrawableSpan.ALIGN_CENTER), 0, 1, 0) }
        contentDescription = s
    }
    isClickable = true; isFocusable = true; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
    setOnClickListener { onClick() }
}

/** Groove filled with blue liquid and a glass bead on top. Logarithmic when [log] is set. */
@SuppressLint("ViewConstructor")
class AeroSlider(c: Context, private val title: String?, private val lo: Float, private val hi: Float, value: Float,
                 private val log: Boolean = false, private val format: (Float) -> String) : View(c) {
    var onChange: ((Float) -> Unit)? = null
    var onRelease: ((Float) -> Unit)? = null
    var onGrab: ((Boolean) -> Unit)? = null
    private var pos = toPos(value)
    var value: Float
        get() = toValue(pos)
        set(v) { pos = toPos(v); invalidate() }

    private val text = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Aero.regular; textSize = dp(14f); color = Aero.INK }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Aero.semibold; textSize = dp(14f); color = Aero.DEEP; textAlign = Paint.Align.RIGHT }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF()
    private var downX = 0f; private var downY = 0f; private var grabbed = false

    init { isFocusable = true; contentDescription = title }

    private fun toPos(v: Float): Float = if (log) ((ln(v.coerceIn(lo, hi)) - ln(lo)) / (ln(hi) - ln(lo))) else ((v - lo) / (hi - lo)).coerceIn(0f, 1f)
    private fun toValue(p: Float): Float = if (log) exp(ln(lo) + p * (ln(hi) - ln(lo))) else lo + p * (hi - lo)

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), dp(if (title != null) 54 else 44))

    private val bead get() = dp(8.5f)
    private val numW get() = if (title == null) dp(58f) else 0f
    private fun left() = bead + dp(1f)
    private fun right() = width - bead - dp(1f) - numW

    override fun onDraw(c: Canvas) {
        val y = if (title != null) dp(37f) else height / 2f
        if (title != null) { val now = format(value); c.drawText(TextUtils.ellipsize(title, text, width - num.measureText(now) - dp(5f), TextUtils.TruncateAt.END).toString(), 0f, dp(16f), text); c.drawText(now, width.toFloat(), dp(16f), num) }
        else c.drawText(format(value), width - dp(2f), y + dp(5f), num)
        val h = dp(3.6f); val x = left() + (right() - left()) * pos
        p.color = 0xFF000000.toInt()
        r.set(left() - bead * .6f, y - h, right() + bead * .6f, y + h)
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, Aero.t(0xFFA9CFE4.toInt()), Aero.t(0xFFEAF7FD.toInt()), Shader.TileMode.CLAMP)
        c.drawRoundRect(r, h, h, p)
        r.right = x
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(Aero.t(0xFF8FE0FF.toInt()), Aero.t(0xFF1FA0EE.toInt()), Aero.t(0xFF0B7FD6.toInt())), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, h, h, p)
        r.inset(dp(2f), dp(1f)); r.bottom = y - dp(0.4f)
        p.shader = null; p.color = 0x73FFFFFF; if (r.width() > 0) c.drawRoundRect(r, h, h, p)
        bead(c, x, y, bead, p, isPressed || grabbed)
        if (isFocused && !isInTouchMode) { p.style = Paint.Style.STROKE; p.strokeWidth = dp(2f); p.color = Aero.AQUA; c.drawCircle(x, y, bead + dp(3f), p); p.style = Paint.Style.FILL }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        fun put() {
            pos = ((e.x - left()) / (right() - left())).coerceIn(0f, 1f)
            invalidate(); onChange?.invoke(value)
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; grabbed = false; return true }
            MotionEvent.ACTION_MOVE -> {
                if (!grabbed && Math.abs(e.x - downX) > dp(4f) && Math.abs(e.x - downX) > Math.abs(e.y - downY)) {
                    grabbed = true; parent.requestDisallowInterceptTouchEvent(true); onGrab?.invoke(true)
                }
                if (grabbed) put()
            }
            MotionEvent.ACTION_UP -> { if (!grabbed) onGrab?.invoke(true); put(); grabbed = false; onRelease?.invoke(value); onGrab?.invoke(false); invalidate() }
            MotionEvent.ACTION_CANCEL -> { if (grabbed) { onRelease?.invoke(value); onGrab?.invoke(false) }; grabbed = false; invalidate() }
        }
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(i: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(i)
        i.className = "android.widget.SeekBar"; i.text = format(value)
        i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(a: Int, args: android.os.Bundle?): Boolean {
        val s = when (a) { AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> .05f; AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -.05f; else -> return super.performAccessibilityAction(a, args) }
        nudge(s); return true
    }

    override fun onKeyDown(k: Int, e: android.view.KeyEvent): Boolean = when (k) {
        android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { nudge(.02f); true }
        android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { nudge(-.02f); true }
        else -> super.onKeyDown(k, e)
    }

    private fun nudge(s: Float) { pos = (pos + s).coerceIn(0f, 1f); invalidate(); onChange?.invoke(value); onRelease?.invoke(value) }
}

/** Slider thumb and canvas handle: a flat drop of color with a white rim and just a hint of light. */
fun bead(c: Canvas, x: Float, y: Float, r: Float, p: Paint, active: Boolean, tint: Int = Aero.AQUA) {
    p.style = Paint.Style.FILL; p.shader = null
    p.color = Aero.t(0x2E0A4C80); c.drawCircle(x, y + dp(.8f), r + dp(.6f), p)
    p.color = -1; c.drawCircle(x, y, r, p)
    val i = r - dp(if (active) 1.2f else 1.9f)
    p.shader = LinearGradient(0f, y - i, 0f, y + i, mix(tint, -1, .22f), tint, Shader.TileMode.CLAMP); c.drawCircle(x, y, i, p)
    p.shader = null
}

fun mix(a: Int, b: Int, t: Float): Int {
    fun m(s: Int) = (((a ushr s) and 255) + (((b ushr s) and 255) - ((a ushr s) and 255)) * t).roundToInt()
    return (m(24) shl 24) or (m(16) shl 16) or (m(8) shl 8) or m(0)
}

/** Pill with a few exclusive choices, as text or icons. With [fit], long words get more room than short ones. */
@SuppressLint("ViewConstructor")
class Segments(c: Context, private val names: List<String>, icons: List<Int>? = null, selected: Int, fit: Boolean = false, private val onPick: (Int) -> Unit) : LinearLayout(c) {
    var selected = selected
        set(v) { field = v; for (i in 0 until childCount) getChildAt(i).isSelected = i == v; tint() }

    init {
        background = Gel(Gel.Kind.CLEAR, dp(20f)); setPadding(dp(3), dp(3), dp(3), dp(3)); isBaselineAligned = false
        names.forEachIndexed { i, n ->
            val v: View = if (icons != null) IconButton(c, icons[i], n, glyph = 20f) else label(c, n, 14.5f, true).apply {
                gravity = Gravity.CENTER; background = states(Gel(Gel.Kind.AQUA, dp(17f)), Gel(Gel.Kind.PRESSED, dp(17f)), null); isClickable = true; isFocusable = true
                contentDescription = n; maxLines = 1; setPadding(dp(3), 0, dp(3), 0); setAutoSizeTextTypeUniformWithConfiguration(9, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            }
            v.setOnClickListener { this.selected = i; onPick(i) }
            addView(v, LayoutParams(0, dp(36), if (fit && v is TextView) v.paint.measureText(n) + dp(18f) else 1f))
        }
        this.selected = selected
    }

    private fun tint() { for (i in 0 until childCount) (getChildAt(i) as? TextView)?.setTextColor(if (i == selected) Aero.ON else Aero.INK) }
}

/** Label with a gel switch; green when on. */
@SuppressLint("ViewConstructor")
class AeroSwitch(c: Context, private val title: String, private val hint: String?, on: Boolean, private val onToggle: (Boolean) -> Unit) : View(c) {
    var on = on; set(v) { field = v; anim = if (v) 1f else 0f; invalidate() }
    private var anim = if (on) 1f else 0f
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Aero.regular; textSize = dp(15f); color = Aero.INK }
    private val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Aero.regular; textSize = dp(12.5f); color = Aero.INK_SOFT }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF()
    private val off = Gel(Gel.Kind.PRESSED, dp(14f)); private val green = Gel(Gel.Kind.LEAF, dp(14f))

    init {
        isClickable = true; isFocusable = true; contentDescription = title
        setOnClickListener {
            val to = !this.on; val from = anim; field(to)
            android.animation.ValueAnimator.ofFloat(from, if (to) 1f else 0f).apply { duration = 140; addUpdateListener { anim = it.animatedValue as Float; invalidate() }; start() }
            onToggle(to)
        }
    }
    private fun field(v: Boolean) { val a = anim; on = v; anim = a }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), dp(if (hint != null) 52 else 44))

    override fun onDraw(c: Canvas) {
        val y = height / 2f; val sw = dp(50f)
        if (hint == null) c.drawText(title, 0f, y + dp(5f), text)
        else {
            c.drawText(title, 0f, y - dp(3f), text)
            c.drawText(TextUtils.ellipsize(hint, android.text.TextPaint(sub), width - sw - dp(12f), TextUtils.TruncateAt.END).toString(), 0f, y + dp(14f), sub)
        }
        val l = (width - sw).toInt(); val t = (y - dp(14f)).toInt()
        val g = if (anim > .5f) green else off
        g.setBounds(l, t, width, t + dp(28)); g.draw(c)
        p.shader = null; p.style = Paint.Style.FILL; p.color = 0x26000000; c.drawCircle(l + dp(14f) + (sw - dp(28f)) * anim, y + dp(.8f), dp(10.4f), p)
        p.color = -1; c.drawCircle(l + dp(14f) + (sw - dp(28f)) * anim, y, dp(10f), p)
    }

    override fun onInitializeAccessibilityNodeInfo(i: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(i); i.className = "android.widget.Switch"; i.isCheckable = true
        @Suppress("DEPRECATION") i.isChecked = on
    }
}

fun field(c: Context, value: String, hintText: String, number: Boolean = false): EditText = EditText(c).apply {
    setText(value); hint = hintText; textSize = 16f; typeface = Aero.regular; setTextColor(Aero.INK); setHintTextColor(Aero.t(0xFF6F93AA.toInt()))
    background = FieldBack(); setPadding(dp(12), dp(9), dp(12), dp(9)); minHeight = dp(44)
    setSingleLine(true); setSelectAllOnFocus(true); imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
    if (number) inputType = InputType.TYPE_CLASS_NUMBER
}

class FieldBack : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF()
    override fun draw(c: Canvas) {
        r.set(bounds); r.inset(dp(.6f), dp(.6f)); val q = dp(12f)
        p.style = Paint.Style.FILL; p.color = -1; p.shader = LinearGradient(0f, r.top, 0f, r.top + dp(14f), Aero.t(0xFFDCEEF8.toInt()), -1, Shader.TileMode.CLAMP); c.drawRoundRect(r, q, q, p)
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = dp(1.2f); p.color = Aero.t(0xFF7DB6D6.toInt()); c.drawRoundRect(r, q, q, p)
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/**
 * Glass card with a title row and scrolling content. What is inside always keeps its layout: [zoom] draws it smaller or
 * larger, and what does not fit in is reached with a bar at the bottom or with one at the right.
 */
@SuppressLint("ViewConstructor")
class Panel(c: Context, title: String, maxHeight: Int, onClose: () -> Unit) : ViewGroup(c) {
    val body = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(2), dp(18), dp(16)) }
    val actions = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL }
    val titleView = label(c, title, 18f, true)
    private val limit get() = (if (cap > 0) max((cap / zoom).toInt(), usual) else usual) - pinnedHeight
    private val usual = maxHeight
    private val most get() = if (cap > 0) (cap / zoom).toInt() - dp(56) else usual
    /** How high it may be altogether, if somebody has pulled it to a size of its own; else 0. */
    var cap = 0; set(v) { if (field != v) { field = v; requestLayout() } }
    /** How large everything in it is drawn, from [SMALLEST] to [LARGEST]. */
    var zoom = 1f; set(v) { if (field != v) { field = v; background = Glass(dp(24f) * min(1f, v)); requestLayout() } }
    /** How wide its content is laid out, before it is drawn smaller or larger; 0: as wide as the panel is. */
    var full = 0; set(v) { if (field != v) { field = v; requestLayout() } }
    /** Can make use of any height, so that pulling it larger than its content makes sense. */
    var grows = false
    /** Too narrow for tabs beside the buttons: they get a line of their own. */
    var narrow = false
    /** How high it would like to be. */
    fun natural(): Float { val rest = (0 until inner.childCount).filter { inner.getChildAt(it) !== scroll }.sumOf { inner.getChildAt(it).height + ((inner.getChildAt(it).layoutParams as LinearLayout.LayoutParams).run { topMargin + bottomMargin }) }; return (rest + min(body.height, usual)) * zoom + foot }

    private val inner = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; pivotX = 0f; pivotY = 0f }
    private val scroll = object : ScrollView(c) {
        override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(min(limit, if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) limit else MeasureSpec.getSize(h)), MeasureSpec.AT_MOST))
        override fun onScrollChanged(x: Int, y: Int, x0: Int, y0: Int) { super.onScrollChanged(x, y, x0, y0); this@Panel.invalidate() }
    }
    private var pinned: View? = null; private var pinnedHeight = 0
    private val head = object : LinearLayout(c) {
        // nothing peeps out behind the button that closes it
        override fun drawChild(c: Canvas, v: View, t: Long): Boolean { if (v === close || close.translationX > -1) return super.drawChild(c, v, t); c.save(); c.clipRect(0f, 0f, close.x + dp(8f), height.toFloat()); val more = super.drawChild(c, v, t); c.restore(); return more }
    }.apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(8), dp(8), dp(4)) }
    private val close: IconButton = IconButton(c, R.drawable.ic_close, "Close", glyph = 20f).apply { setOnClickListener { onClose() } }
    private var tabs: View? = null

    /** Puts a switch between two views where the title would be. */
    fun tabs(v: View?) {
        tabs?.let { (it.parent as? ViewGroup)?.removeView(it) }; tabs = v
        titleView.visibility = if (v == null || narrow) VISIBLE else GONE
        if (v != null && narrow) { inner.addView(v, 1, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { leftMargin = dp(14); rightMargin = dp(14); bottomMargin = dp(6) }); return }
        if (v != null) head.addView(v, 0, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
    }

    /** Keeps a view in sight above the scrolling content. Where there is little height, it scrolls with the rest. */
    fun pin(v: View?, height: Int = 0) {
        pinned?.let { inner.removeView(it) }; pinned = null; pinnedHeight = 0; if (v == null) return
        if (most < dp(300)) { add(v, 6, height); return }
        pinned = v; pinnedHeight = height + dp(8); inner.addView(v, if (narrow && tabs != null) 2 else 1, LinearLayout.LayoutParams(MATCH_PARENT, height).apply { leftMargin = dp(18); rightMargin = dp(18); topMargin = dp(2); bottomMargin = dp(6) })
    }

    init {
        background = Glass(dp(24f)); Aero.shadow(this, 10f); isClickable = true
        titleView.maxLines = 1; titleView.ellipsize = TextUtils.TruncateAt.END
        head.addView(titleView, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); head.addView(actions); head.addView(close, LinearLayout.LayoutParams(dp(44), dp(44)))
        inner.addView(head, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        scroll.apply { isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(18)); isVerticalScrollBarEnabled = false; addView(body, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
        inner.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)); addView(inner)
    }

    fun add(v: View, top: Int = 0, height: Int = WRAP_CONTENT) { body.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, height).apply { topMargin = dp(top) }) }

    // -- its size

    /** Room for the bar at the bottom, and for the one at the right while the content is wider than the panel. */
    private var foot = 0; private val side get() = if (foot > 0 && deep) dp(17) else 0
    private val deep get() = body.height > scroll.height + 1

    override fun onMeasure(w: Int, h: Int) {
        val wide = MeasureSpec.getSize(w); val lay = if (full > 0) full else wide; foot = if (wide < lay * zoom - 1.5f) dp(17) else 0
        val high = min(if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else MeasureSpec.getSize(h), if (cap > 0) cap else Int.MAX_VALUE)
        inner.measure(MeasureSpec.makeMeasureSpec(lay, MeasureSpec.EXACTLY), if (high == Int.MAX_VALUE) MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED) else MeasureSpec.makeMeasureSpec(max(0, ((high - foot) / zoom).toInt()), MeasureSpec.AT_MOST))
        setMeasuredDimension(wide, min(high, Math.round(inner.measuredHeight * zoom) + foot))
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { inner.layout(0, 0, inner.measuredWidth, inner.measuredHeight); inner.scaleX = zoom; inner.scaleY = zoom; slide(gone) }

    // -- scrolling sideways, and the bars

    /** How far the content has been moved to the left. */
    private var gone = 0f; private val far get() = if (foot == 0) 0f else max(0f, inner.width * zoom - (width - side))
    private fun slide(to: Float) {
        gone = to.coerceIn(0f, far); inner.translationX = -gone
        // the button that closes it always stays at hand
        val off = min(0f, (gone - far) / zoom); close.translationX = off; close.background = if (off < -1) floating else flat; head.invalidate(); invalidate()
    }
    private val flat = close.background; private val floating = InsetDrawable(Gel(Gel.Kind.CLEAR, dp(13f)), dp(3))

    private var held = 0; private var grip = 0f; private var lastX = 0f; private var downX = 0f; private var downY = 0f
    private val slop = ViewConfiguration.get(c).scaledTouchSlop * 1.7f
    private val run = OverScroller(c); private var pace: VelocityTracker? = null

    /** Where a bar lies: from where to where, and between them the part that is shown. */
    private fun bar(down: Boolean): FloatArray? {
        val e = dp(20f) * min(1f, zoom)
        if (down) { if (!deep) return null; val a = scroll.top * zoom + dp(3f); val b = height - max(foot.toFloat(), e); if (b - a < dp(24f)) return null; val l = b - a; val n = max(dp(22f), l * scroll.height / body.height).coerceAtMost(l); val at = a + (l - n) * scroll.scrollY / max(1, body.height - scroll.height); return floatArrayOf(a, b, at, at + n) }
        if (far < 1f) return null
        val b = width - max(side.toFloat(), e); val l = b - e; val n = max(dp(22f), l * (width - side) / (inner.width * zoom)).coerceAtMost(l); val at = e + (l - n) * gone / far; return floatArrayOf(e, b, at, at + n)
    }
    private val inset get() = if (foot > 0) dp(9.5f) else dp(9f) * min(1f, zoom)

    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }; private val clip = Path(); private val box = RectF()
    override fun dispatchDraw(c: Canvas) {
        if (foot > 0) { val i = dp(1.4f); val r = dp(24f) * min(1f, zoom) - i; box.set(i, i, width - i, height - i); clip.reset(); clip.addRoundRect(box, r, r, Path.Direction.CW); c.save(); c.clipPath(clip); c.clipRect(0f, 0f, width - side.toFloat(), height - foot.toFloat()); super.dispatchDraw(c); c.restore() }
        else super.dispatchDraw(c)
        for (down in booleanArrayOf(true, false)) {
            val q = bar(down) ?: continue; val w = dp(4.2f) * (if (foot > 0) 1f else min(1f, .4f + .6f * zoom)); val h = w / 2; pen.strokeWidth = w; val on = held == (if (down) 1 else 2)
            for (k in 0..1) { val a = q[k * 2] + h; val b = q[k * 2 + 1] - h; pen.color = if (on && k == 1) Aero.AQUA else Aero.INK_SOFT; pen.alpha = if (k == 0) 30 else if (on) 255 else 135; if (down) c.drawLine(width - inset, a, width - inset, b, pen) else c.drawLine(a, height - inset, b, height - inset, pen) }
        }
    }

    /** What is under a finger: 1 the bar at the right, 2 the one at the bottom. */
    private fun under(x: Float, y: Float): Int { val r = max(inset + dp(7f), dp(13f)); if (x > width - r) bar(true)?.let { if (y > it[0] && y < it[1] + dp(6f)) return 1 }; if (y > height - r) bar(false)?.let { if (x > it[0] - dp(6f) && x < it[1] + dp(6f)) return 2 }; return 0 }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { run.abortAnimation(); held = under(e.x, e.y); downX = e.x; downY = e.y; lastX = e.x; return held != 0 }
            MotionEvent.ACTION_MOVE -> if (wandered(e)) return true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> held = 0
        }
        return false
    }
    private fun wandered(e: MotionEvent): Boolean { if (held == 0 && far > 0 && abs(e.x - downX) > slop && abs(e.x - downX) > abs(e.y - downY) * 1.3f) { held = 3; lastX = e.x; pace = VelocityTracker.obtain(); parent?.requestDisallowInterceptTouchEvent(true) }; return held == 3 }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        pace?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { if (held == 1 || held == 2) { parent?.requestDisallowInterceptTouchEvent(true); val q = bar(held == 1); val v = if (held == 1) e.y else e.x; if (q != null) { grip = if (v < q[2] || v > q[3]) (q[3] - q[2]) / 2 else v - q[2]; pull(v) }; invalidate() } }
            MotionEvent.ACTION_MOVE -> { if (held == 1) pull(e.y) else if (held == 2) pull(e.x) else if (held == 3) slide(gone - (e.x - lastX)) else wandered(e); lastX = e.x }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (held == 3) pace?.let { it.computeCurrentVelocity(1000); val v = it.xVelocity; if (abs(v) > dp(80f)) { run.fling(gone.toInt(), 0, -v.toInt(), 0, 0, far.toInt(), 0, 0); postInvalidateOnAnimation() } }
                pace?.recycle(); pace = null; held = 0; invalidate()
            }
        }
        return true
    }
    /** Brings the held bar to where the finger is. */
    private fun pull(to: Float) { val q = bar(held == 1) ?: return; val way = (q[1] - q[0]) - (q[3] - q[2]); if (way < 1) return; val t = ((to - grip - q[0]) / way).coerceIn(0f, 1f); if (held == 1) scroll.scrollTo(0, (t * (body.height - scroll.height)).roundToInt()) else slide(t * far) }
    override fun computeScroll() { if (run.computeScrollOffset()) { slide(run.currX.toFloat()); postInvalidateOnAnimation() } }
    /** A wheel moves it sideways as well, by itself or together with Shift. */
    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_SCROLL || far <= 0) return super.onGenericMotionEvent(e)
        val v = e.getAxisValue(MotionEvent.AXIS_HSCROLL); val by = if (v != 0f) v else if (e.metaState and KeyEvent.META_SHIFT_ON != 0 || !deep) -e.getAxisValue(MotionEvent.AXIS_VSCROLL) else 0f; if (by == 0f) return super.onGenericMotionEvent(e); slide(gone + by * dp(48f)); return true
    }

    companion object { const val SMALLEST = .4f; const val LARGEST = 1.6f }
}

/** Views side by side. Sliders and switches get below each other where it is too narrow for them. */
fun row(c: Context, vararg v: View, gap: Int = 8, weights: FloatArray? = null): LinearLayout = object : LinearLayout(c) {
    private val stacks = v.size > 1 && v.all { it is AeroSlider || it is AeroSwitch }
    override fun onMeasure(w: Int, h: Int) {
        val on = if (stacks && MeasureSpec.getSize(w) < dp(230)) VERTICAL else HORIZONTAL
        if (on != orientation) { orientation = on; for (i in 0 until childCount) (getChildAt(i).layoutParams as LayoutParams).run { width = if (on == VERTICAL) MATCH_PARENT else 0; weight = if (on == VERTICAL) 0f else 1f; leftMargin = if (on == VERTICAL || i == 0) 0 else dp(gap) } }
        super.onMeasure(w, h)
    }
}.apply {
    gravity = Gravity.CENTER_VERTICAL
    v.forEachIndexed { i, x ->
        val wt = weights?.get(i) ?: 1f
        val given = x.layoutParams
        addView(x, LinearLayout.LayoutParams(if (wt > 0f) 0 else given?.width ?: WRAP_CONTENT, given?.height ?: WRAP_CONTENT, wt).apply { if (i > 0) leftMargin = dp(gap) })
    }
}

fun hscroll(c: Context, content: View): HorizontalScrollView = HorizontalScrollView(c).apply {
    isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = true; setFadingEdgeLength(dp(16)); addView(content, ViewGroup.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
}

fun View.size(w: Int, h: Int): View { layoutParams = ViewGroup.LayoutParams(w, h); return this }

/** Wraps its children onto as many lines as needed. */
class Flow(c: Context, private val gap: Int) : ViewGroup(c) {
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws); var x = 0; var y = 0; var line = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i); val lp = v.layoutParams
            v.measure(getChildMeasureSpec(ws, 0, lp.width), getChildMeasureSpec(hs, 0, lp.height))
            if (x > 0 && x + v.measuredWidth > w) { x = 0; y += line + gap; line = 0 }
            x += v.measuredWidth + gap; line = max(line, v.measuredHeight)
        }
        setMeasuredDimension(w, y + line)
    }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l; var x = 0; var y = 0; var line = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (x > 0 && x + v.measuredWidth > w) { x = 0; y += line + gap; line = 0 }
            v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
            x += v.measuredWidth + gap; line = max(line, v.measuredHeight)
        }
    }
}
