package com.wavecurve.draw.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.wavecurve.draw.R
import com.wavecurve.draw.ui.Aero.dp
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

    fun icon(id: Int) { img = context.getDrawable(id)!!.mutate(); invalidate() }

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

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Aero.regular; textSize = dp(14f); color = Aero.INK }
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
        if (title != null) { c.drawText(title, 0f, dp(16f), text); c.drawText(format(value), width.toFloat(), dp(16f), num) }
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

/** Pill with a few exclusive choices, as text or icons. */
@SuppressLint("ViewConstructor")
class Segments(c: Context, private val names: List<String>, icons: List<Int>? = null, selected: Int, private val onPick: (Int) -> Unit) : LinearLayout(c) {
    var selected = selected
        set(v) { field = v; for (i in 0 until childCount) getChildAt(i).isSelected = i == v; tint() }

    init {
        background = Gel(Gel.Kind.CLEAR, dp(20f)); setPadding(dp(3), dp(3), dp(3), dp(3))
        names.forEachIndexed { i, n ->
            val v: View = if (icons != null) IconButton(c, icons[i], n, glyph = 20f) else label(c, n, 14.5f, true).apply {
                gravity = Gravity.CENTER; background = states(Gel(Gel.Kind.AQUA, dp(17f)), Gel(Gel.Kind.PRESSED, dp(17f)), null); isClickable = true; isFocusable = true
                contentDescription = n; maxLines = 1
            }
            v.setOnClickListener { this.selected = i; onPick(i) }
            addView(v, LayoutParams(0, dp(36), 1f))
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

/** Glass card with a title row and scrolling content. */
@SuppressLint("ViewConstructor")
class Panel(c: Context, title: String, maxHeight: Int, onClose: () -> Unit) : LinearLayout(c) {
    val body = LinearLayout(c).apply { orientation = VERTICAL; setPadding(dp(18), dp(2), dp(18), dp(16)) }
    val actions = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL }
    val titleView = label(c, title, 18f, true)
    private val limit get() = most - pinnedHeight
    private val most = maxHeight; private var pinned: View? = null; private var pinnedHeight = 0
    private val head = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(8), dp(8), dp(4)) }
    private var tabs: View? = null

    /** Puts a switch between two views where the title would be. */
    fun tabs(v: View?) {
        tabs?.let { head.removeView(it) }; tabs = v
        titleView.visibility = if (v == null) VISIBLE else GONE
        if (v != null) head.addView(v, 0, LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
    }

    /** Keeps a view in sight above the scrolling content. Where there is little height, it scrolls with the rest. */
    fun pin(v: View?, height: Int = 0) {
        pinned?.let { removeView(it) }; pinned = null; pinnedHeight = 0; if (v == null) return
        if (most < dp(300)) { add(v, 6, height); return }
        pinned = v; pinnedHeight = height + dp(8); addView(v, 1, LayoutParams(MATCH_PARENT, height).apply { leftMargin = dp(18); rightMargin = dp(18); topMargin = dp(2); bottomMargin = dp(6) })
    }

    init {
        orientation = VERTICAL; background = Glass(dp(24f)); Aero.shadow(this, 10f); isClickable = true
        titleView.maxLines = 1; titleView.ellipsize = TextUtils.TruncateAt.END
        head.addView(titleView, LayoutParams(0, WRAP_CONTENT, 1f)); head.addView(actions)
        head.addView(IconButton(c, R.drawable.ic_close, "Close", glyph = 20f).apply { setOnClickListener { onClose() } }, LayoutParams(dp(44), dp(44)))
        addView(head, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(object : ScrollView(c) {
            override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(min(limit, if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) limit else MeasureSpec.getSize(h)), MeasureSpec.AT_MOST))
        }.apply { isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(18)); isVerticalScrollBarEnabled = false; addView(body, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    fun add(v: View, top: Int = 0, height: Int = WRAP_CONTENT) { body.addView(v, LayoutParams(MATCH_PARENT, height).apply { topMargin = dp(top) }) }
}

fun row(c: Context, vararg v: View, gap: Int = 8, weights: FloatArray? = null): LinearLayout = LinearLayout(c).apply {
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
