package com.wavecurve.draw.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import com.wavecurve.draw.ui.Aero.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How much room is left free beside and below a panel, and how high it may be (0: as high as it likes), all in dp; and how large everything in it is drawn. */
class Room(val left: Float = 0f, val right: Float = 0f, val below: Float = 0f, val high: Float = 0f, val zoom: Float = 1f) {
    val plain get() = abs(left) < 1f && abs(right) < 1f && below < 1f && high < 1f && abs(zoom - 1f) < .01f
}

/**
 * Where on the screen a panel lies that has been moved: [side] goes from 0 at the left to 1 at the right, [top] is how far
 * down it is, in dp. It may be pushed out of the screen: by so much of its width [side] is below 0 or above 1, and by so much
 * of its height it is out at the bottom ([below]).
 */
class Spot(val side: Float, val top: Float, val below: Float = 0f) {
    /** The part of the panel that is out of sight. */
    val gone get() = 1 - (1 - max(0f, max(-side, side - 1))) * (1 - below)
    /** The closest place with all of it in sight. */
    fun inside() = Spot(side.coerceIn(0f, 1f), top)
}

/**
 * Holds a panel and lets it be pulled larger or smaller. A corner scales everything in it; an edge changes how much of it
 * is shown, and the rest is scrolled to. The bar at the top moves it, also out of the screen until only a strip of it is
 * left, which can be pulled at anywhere and comes back with a tap. Next to the panel, fingers reach whatever lies behind. Tapping an edge or the bar twice gives the panel back its usual size and place.
 *
 * With a [spot], it fills the whole [area] and the panel lies anywhere in it; else it is as wide as the panel can be and
 * stands on the bar below. [usual] tells how wide a panel is when nobody has pulled it.
 */
@SuppressLint("ViewConstructor")
class Sizer(c: Context, val panel: Panel, room: Room, private val usual: () -> Int, private val area: () -> Rect, private val onDrop: (Float, Float) -> Unit, private val onReset: () -> Unit, private val onDone: (Room) -> Unit) : FrameLayout(c) {
    var spot: Spot? = null; set(v) { field = v; if (v != null) b = 0f; panel.animate().cancel(); panel.translationX = 0f; panel.translationY = 0f; place(); requestLayout(); invalidate() }
    private var x0 = 0f; private var y0 = 0f   // where the panel was when a finger took hold of it
    private var l = dp(room.left); private var r = dp(room.right); private var b = dp(room.below); private var high = dp(room.high)
    private var edges = 0; private var downX = 0f; private var downY = 0f; private var atX = 0f; private var atY = 0f; private var from = Room(); private var w0 = 0f; private var h0 = 0f; private var moved = false; private var tapped = 0L
    private val slop = ViewConfiguration.get(c).scaledTouchSlop * .6f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }; private val box = RectF()

    init {
        clipChildren = false; clipToPadding = false; setWillNotDraw(false)
        addView(panel, LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM)); panel.cap = high.toInt(); panel.zoom = room.zoom; place()
        contentDescription = null
    }

    private fun place() {
        val lp = panel.layoutParams as LayoutParams; val top = dp(OUT).toInt()
        lp.setMargins(l.toInt(), top, r.toInt(), b.toInt()); panel.layoutParams = lp
    }

    override fun onMeasure(w: Int, h: Int) {
        if (spot != null) {
            val wide = MeasureSpec.getSize(w); val high = MeasureSpec.getSize(h); val gap = dp(EDGE).toInt(); val most = usual().toFloat(); panel.full = most.toInt()
            val q = (most - l - r).coerceIn(min(dp(MIN_WIDE), wide - 2f * gap), max(1f, min(most * panel.zoom, wide - 2f * gap)))
            panel.measure(MeasureSpec.makeMeasureSpec(q.roundToInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(max(0, high - 2 * gap), MeasureSpec.AT_MOST)); setMeasuredDimension(wide, high); return
        }
        // a turned screen or a keyboard may leave less than there once was
        val wide = MeasureSpec.getSize(w).toFloat(); panel.full = wide.toInt()
        if (edges == 0 && wide > 0) { val beside = l + r; val g = min(max(max(0f, beside), wide - wide * panel.zoom), max(0f, wide - dp(MIN_WIDE))); if (abs(g - beside) > .5f) { if (beside > 0) { l *= g / beside; r *= g / beside } else { l = g / 2; r = g / 2 }; place() } }
        if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED && edges == 0) { val free = MeasureSpec.getSize(h) - dp(OUT) - dp(MIN_HIGH); if (b > max(0f, free)) { b = max(0f, free); place() } }
        super.onMeasure(w, h)
    }

    override fun onLayout(changed: Boolean, x0: Int, y0: Int, x1: Int, y1: Int) {
        val s = spot
        if (s == null) super.onLayout(changed, x0, y0, x1, y1)
        else {
            val e = dp(EDGE); val w = panel.measuredWidth; val h = panel.measuredHeight; val lo = min(e, max(0f, (width - w) / 2f)); val hi = max(e, width - e - w); val deep = max(e, height - e - h)
            // while it is being pulled, the other side stays where it is
            val x = if (!moved || edges and 15 == 0) (if (s.side < 0) lo + s.side * w else if (s.side > 1) hi + (s.side - 1) * w else (e + (width - 2 * e - w) * s.side).coerceIn(lo, hi)) else if (edges and 1 != 0) this.x0 + w0 - w else this.x0
            val y = if (!moved || edges and 15 == 0) (if (s.below > 0) deep + s.below * h else (s.top * Aero.d).coerceIn(e, deep)) else if (edges and 2 != 0) this.y0 + h0 - h else this.y0
            val left = x.coerceIn(min(e, stays(w) - w), max(e, width - stays(w))).roundToInt(); val top = y.coerceIn(e, max(e, height - stays(h))).roundToInt(); panel.layout(left, top, left + w, top + h)
        }
        // a pull at the side must not be taken for Android's gesture for going back
        val e = dp(IN).toInt() + dp(6); systemGestureExclusionRects = if (thin()) listOf(Rect(max(0, panel.left), panel.top, min(width, panel.right), min(panel.bottom, panel.top + dp(200)))) else listOf(Rect(panel.left - e, panel.top, panel.left + e, panel.bottom), Rect(panel.right - e, panel.top, panel.right + e, panel.bottom))
    }

    /** So much of a panel always stays on the screen, a fifth and never less than a finger needs. */
    private fun stays(size: Int) = min(size.toFloat(), max(size * .2f, dp(STRIP)))

    /** From where to where one sees the panel, sideways, and whether some of it is out of the screen. */
    private val seen = FloatArray(2); private val at = IntArray(2)
    private fun look(): Boolean {
        val a = area(); getLocationInWindow(at); val x = panel.left + panel.translationX; val y = panel.bottom + panel.translationY; seen[0] = max(x, (a.left - at[0]).toFloat()); seen[1] = min(x + panel.width, (a.right - at[0]).toFloat())
        return x < seen[0] - 1 || x + panel.width > seen[1] + 1 || y > a.bottom - at[1] + 1
    }
    /** Only a strip is left of it, too little for using what is in it. */
    private fun thin() = spot != null && look() && (seen[1] - seen[0] < max(dp(THIN), panel.width * .25f) || height - panel.top < max(dp(THIN), panel.height * .25f))
    /** Hardly anything of it can be seen. */
    val tucked get() = spot?.let { it.gone > .5f } == true || thin()

    /** Comes back into the screen by itself. */
    fun back() {
        val x = panel.left.toFloat(); val y = panel.top.toFloat(); val e = dp(EDGE); val to = x.coerceIn(min(e, max(0f, (width - panel.width) / 2f)), max(e, width - e - panel.width)); val up = y.coerceIn(e, max(e, height - e - panel.height)); onDrop(to, up); if (spot == null) return
        panel.translationX = x - to; panel.translationY = y - up; panel.animate().translationX(0f).translationY(0f).setDuration(180).start(); invalidate()
    }

    /** Which edges lie under a finger: 1 left, 2 top, 4 right, 8 bottom; or 16, the bar that moves it all. */
    private fun edges(x: Float, y: Float): Int {
        val a = panel.left; val t = panel.top; val z = panel.right; val d = panel.bottom; val i = dp(IN); val o = dp(OUT) + 1; val far = dp(CORNER); val k = min(1f, panel.zoom)
        if (x < a - o || x > z + o || y < t - o || y > d + o) return 0
        if (thin()) return MOVE
        look(); if (y < t + dp(IN_TOP + 2) * max(.7f, k) && abs(x - (seen[0] + seen[1]) / 2f) < min(dp(GRIP) * max(.75f, k), (seen[1] - seen[0]) / 4f)) return MOVE
        // the hint of an arc in a corner can be taken hold of as well
        val c = dp(ARC) * max(.7f, k); if ((x < a + c || x > z - c) && (y < t + c || y > d - c)) return (if (x < a + c) 1 else 4) or (if (y < t + c) 2 else 8)
        var e = (if (x < a + i) 1 else if (x > z - i) 4 else 0) or (if (y < t + dp(IN_TOP) * max(.6f, k)) 2 else if (y > d - i) 8 else 0); if (e == 0) return 0
        // near a corner both of its edges move
        if (e and 10 != 0) { if (x < a + far) e = e or 1 else if (x > z - far) e = e or 4 }
        if (e and 5 != 0) { if (y < t + far) e = e or 2 else if (y > d - far) e = e or 8 }
        return e
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = e.actionMasked == MotionEvent.ACTION_DOWN && edges(e.x, e.y) != 0

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { edges = edges(e.x, e.y); if (edges == 0) return false; panel.animate().cancel(); panel.translationX = 0f; panel.translationY = 0f; downX = e.rawX; downY = e.rawY; atX = e.x; atY = e.y; from = Room(l, r, b, high, panel.zoom); w0 = panel.width.toFloat(); h0 = panel.height.toFloat(); x0 = panel.left.toFloat(); y0 = panel.top.toFloat(); moved = false; parent?.requestDisallowInterceptTouchEvent(true); invalidate() }
            MotionEvent.ACTION_MOVE -> { val dx = e.rawX - downX; val dy = e.rawY - downY; if (!moved && max(abs(dx), abs(dy)) < slop) return true; moved = true; if (edges == MOVE) move(dx, dy) else if (spot != null) stretch(dx, dy) else pull(dx, dy) }
            MotionEvent.ACTION_UP -> {
                if (moved) { if (edges == MOVE) drop() else done() }
                else if (thin()) back()
                else { val now = e.eventTime; if (now - tapped < ViewConfiguration.getDoubleTapTimeout() + 100) { tapped = 0; l = 0f; r = 0f; b = 0f; high = 0f; panel.cap = 0; panel.zoom = 1f; place(); done(); onReset() } else tapped = now }
                edges = 0; invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { if (moved) { if (edges == MOVE) { panel.translationX = 0f; panel.translationY = 0f } else done() }; edges = 0; invalidate() }
        }
        return true
    }

    /** The whole panel follows the finger. Its top always stays on the screen, as this is where one takes hold of it. */
    private fun move(dx: Float, dy: Float) {
        getLocationInWindow(at); val a = area(); val e = dp(EDGE); val x = at[0] + x0; val y = at[1] + y0; val fx = at[0] + atX; val fy = at[1] + atY; val w = panel.width; val h = panel.height; val top = a.top + e
        panel.translationX = slide(dx, x, a.left + e, max(a.left + e, a.right - e - w), a.left - w + stays(w), a.right - stays(w), fx - a.left, a.right - fx) - x
        panel.translationY = slide(dy, y, top, max(top, a.bottom - e - h), top, max(top, a.bottom - stays(h)), fy - a.top, a.bottom - fy) - y; invalidate()
    }

    /**
     * Where a finger that has gone [d] takes one side of the panel from [at]. Between [lo] and [hi] all of it is on the screen,
     * and there it stops for a moment. Further on it goes out, but not beyond [least] and [most], and so fast that the finger
     * is at the edge of the screen, [before] or [after] where it started, when the panel is as far out as it can be.
     */
    private fun slide(d: Float, at: Float, lo: Float, hi: Float, least: Float, most: Float, before: Float, after: Float): Float {
        val v = at + d; if (v < lo && d < 0) return -slide(-d, -at, -hi, -lo, -most, -least, after, before)
        if (v > hi && d > 0) {
            val from = max(at, hi); val used = from - at + if (at > hi) 0f else dp(14f); if (d <= used) return from
            return min(most, from + (d - used) * max(1f, (most - from) / max(dp(24f), after - dp(14f) - used)))
        }
        val near = dp(5f); return if (abs(v - hi) < near) hi else if (abs(v - lo) < near) lo else v
    }
    private fun drop() { getLocationInWindow(at); val a = area(); val x = at[0] + x0 + panel.translationX - a.left; val y = at[1] + y0 + panel.translationY - a.top; post { onDrop(x, y) } }

    /** The same as [pull] for a panel that lies anywhere. */
    private fun stretch(dx: Float, dy: Float) {
        val e = dp(EDGE); val most = usual().toFloat(); val z = from.zoom; val right = edges and 4 != 0; val below = edges and 8 != 0; val beside = if (right) width - e - x0 else x0 + w0 - e; val along = if (below) height - e - y0 else y0 + h0 - e
        if (edges and 5 != 0 && edges and 10 != 0) {
            var k = 1 + ((if (right) dx else -dx) * w0 + (if (below) dy else -dy) * h0) / (w0 * w0 + h0 * h0); if (abs(k * z - 1) < .025f) k = 1 / z
            k = k.coerceIn(min(1f, max(Panel.SMALLEST / z, dp(MIN_WIDE) / w0)), max(1f, min(min(beside / w0, along / h0), Panel.LARGEST / z))); panel.zoom = z * k
            if (right) r = most - from.left - w0 * k else l = most - from.right - w0 * k
            if (from.high > 0) { high = from.high * k; panel.cap = high.toInt() }
        } else {
            if (edges and 5 != 0) { val w = (w0 + if (right) dx else -dx).coerceIn(min(w0, dp(MIN_WIDE)), max(w0, min(most * panel.zoom, beside))); if (right) r = from.right + w0 - w else l = from.left + w0 - w }
            if (edges and 10 != 0) { val least = min(h0, dp(MIN_HIGH) * min(1f, panel.zoom)); high = (h0 + if (below) dy else -dy).coerceIn(least, max(least, along)); panel.cap = high.toInt() }
        }
        requestLayout()
    }

    private fun pull(dx: Float, dy: Float) {
        val wide = width.toFloat(); val free = (parent as? android.view.View)?.let { roomAbove() } ?: height.toFloat()
        if (edges and 5 != 0 && edges and 10 != 0) { scale(dx, dy, wide, free); return }
        // never wider than what is in it
        val most = wide * panel.zoom; if (edges and 1 != 0) l = (from.left + dx).coerceIn(min(from.left, max(0f, wide - r - most)), max(from.left, wide - r - dp(MIN_WIDE)))
        if (edges and 4 != 0) r = (from.right - dx).coerceIn(min(from.right, max(0f, wide - l - most)), max(from.right, wide - l - dp(MIN_WIDE)))
        val least = min(h0, dp(MIN_HIGH) * min(1f, panel.zoom))
        if (edges and 8 != 0) { b = (from.below - dy).coerceIn(0f, from.below + h0 - least); high = h0 + from.below - b }
        if (edges and 2 != 0) high = (h0 - dy).coerceIn(least, max(least, free - b - dp(OUT)))
        if (edges and 10 != 0) panel.cap = high.toInt(); place()
    }

    /** A corner follows the finger along the diagonal, and the corner on the other side stays where it is. */
    private fun scale(dx: Float, dy: Float, wide: Float, free: Float) {
        val right = edges and 4 != 0; val below = edges and 8 != 0; val z = from.zoom
        val most = min(min((wide - (if (right) from.left else from.right)) / w0, Panel.LARGEST / z), (if (below) from.below + h0 else max(h0, free - from.below - dp(OUT))) / h0)
        var k = 1 + ((if (right) dx else -dx) * w0 + (if (below) dy else -dy) * h0) / (w0 * w0 + h0 * h0)
        if (abs(k * z - 1) < .025f) k = 1 / z
        k = k.coerceIn(min(1f, max(Panel.SMALLEST / z, dp(MIN_WIDE) / w0)), max(1f, most)); panel.zoom = z * k; val w = w0 * k
        if (right) r = wide - from.left - w else l = wide - from.right - w
        if (below) b = max(0f, from.below + h0 * (1 - k)); if (from.high > 0) { high = from.high * k; panel.cap = high.toInt() }; place()
    }

    /** How far up a panel can reach: as far as the bar it lives in may grow. */
    private fun roomAbove(): Float { var v: android.view.View = this; val at = IntArray(2); getLocationInWindow(at); val low = at[1] + height; while (v.parent is android.view.View) { v = v.parent as android.view.View; if (v.height > height + dp(200f)) break }; v.getLocationInWindow(at); return (low - at[1] - v.paddingTop - dp(70f)).coerceAtLeast(height.toFloat()) }

    private fun done() {
        // pulled out as far as its content goes: from now on it follows the content again
        if (high > 0f && !panel.grows && high >= panel.natural() - 2) { high = 0f; panel.cap = 0; requestLayout() }
        if (spot != null) {
            // where it lies after the last pull, even if that has not been laid out yet
            if (isLayoutRequested) { measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)); layout(left, top, right, bottom) }
            onDrop(panel.left.toFloat(), panel.top.toFloat())
        }
        onDone(Room(l / Aero.d, r / Aero.d, b / Aero.d, high / Aero.d, panel.zoom))
    }

    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        // a bar to pull at, and a hint of an arc in every corner
        val a = panel.alpha; if (a <= 0f) return; c.save(); c.translate(panel.translationX, panel.translationY); box.set(panel.left.toFloat(), panel.top.toFloat(), panel.right.toFloat(), panel.bottom.toFloat())
        val k = min(1f, panel.zoom); p.style = Paint.Style.STROKE; p.strokeWidth = dp(3.6f) * k; p.color = if (edges == MOVE) Aero.AQUA else Aero.INK_SOFT; p.alpha = ((if (edges == MOVE) 255 else 120) * a).toInt(); look(); val m = (seen[0] + seen[1]) / 2 - panel.translationX; val half = min(dp(20f) * k, (seen[1] - seen[0]) * .3f); c.drawLine(m - half, box.top + dp(5.5f) * k, m + half, box.top + dp(5.5f) * k, p)
        if (edges == 2) { box.inset(dp(30f), 0f); p.color = Aero.AQUA; p.alpha = (255 * a).toInt(); p.strokeWidth = dp(2f); c.drawLine(box.left, box.top + dp(1f), box.right, box.top + dp(1f), p); box.inset(-dp(30f), 0f) }
        val q = dp(5f) * k; val e = dp(19f) * 2 * k; box.inset(q, q); p.strokeWidth = dp(2.4f) * max(.7f, k)
        for ((n, w) in intArrayOf(3, 6, 12, 9).withIndex()) { val on = edges and w == w; p.color = if (on) Aero.AQUA else Aero.INK_SOFT; p.alpha = ((if (on) 255 else 80) * a).toInt(); val x = if (n == 0 || n == 3) box.left else box.right - e; val y = if (n < 2) box.top else box.bottom - e; arc.set(x, y, x + e, y + e); c.drawArc(arc, 180f + n * 90f + 22f, 46f, false, p) }
        c.restore(); if (edges == 0 && (panel.translationX != 0f || panel.translationY != 0f)) postInvalidateOnAnimation()
    }
    private val arc = RectF()

    companion object { private const val IN = 7f; private const val IN_TOP = 11f; private const val OUT = 13f; private const val CORNER = 30f; private const val ARC = 17f; private const val MIN_WIDE = 128f; private const val MIN_HIGH = 96f; private const val EDGE = 4f; private const val GRIP = 36f; private const val MOVE = 16; private const val STRIP = 36f; private const val THIN = 72f }
}
