package com.wavecurve.draw.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.wavecurve.draw.ui.Aero.dp
import kotlin.math.abs

/** A row that can be pushed aside: to the right for one thing, to the left for another. */
@SuppressLint("ViewConstructor")
class SwipeRow(c: Context, val content: View, rightIcon: Int, leftIcon: Int, private val leftAllowed: Boolean, private val onSwipe: (Boolean) -> Unit) : FrameLayout(c) {
    private fun sign(icon: Int, tint: Int) = ImageView(context).apply { setImageDrawable(context.getDrawable(icon)!!.mutate().apply { setTint(tint) }); visibility = INVISIBLE; scaleType = ImageView.ScaleType.CENTER_INSIDE }
    private val onRight = sign(rightIcon, Aero.DEEP); private val onLeft = sign(leftIcon, Aero.WARN)
    private var x0 = 0f; private var y0 = 0f; private var sliding = false

    init {
        addView(onRight, LayoutParams(dp(26), dp(26), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(14) }); addView(onLeft, LayoutParams(dp(26), dp(26), Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = dp(14) })
        addView(content, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun slide(x: Float) { content.translationX = x; onRight.visibility = if (x > 0) VISIBLE else INVISIBLE; onLeft.visibility = if (x < 0) VISIBLE else INVISIBLE; val f = (abs(x) / (width * REACH)).coerceIn(0f, 1f); (if (x > 0) onRight else onLeft).apply { alpha = .3f + .7f * f; scaleX = .8f + .3f * f; scaleY = scaleX } }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; sliding = false }
            // sliders and scrolling rows inside answer sooner than this and keep the finger to themselves
            MotionEvent.ACTION_MOVE -> if (!sliding && abs(e.x - x0) > dp(14f) && abs(e.x - x0) > abs(e.y - y0) * 1.6f) { sliding = true; x0 = e.x; parent.requestDisallowInterceptTouchEvent(true); return true }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!sliding) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> { val x = e.x - x0; slide(if (x < 0 && !leftAllowed) x * .12f else x) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val x = content.translationX; sliding = false
                if (e.actionMasked == MotionEvent.ACTION_UP && abs(x) > width * REACH) { slide(0f); onSwipe(x > 0) } else content.animate().translationX(0f).setDuration(140).withEndAction { slide(0f) }.start()
            }
        }
        return true
    }

    companion object { const val REACH = .32f }
}

/** Lets rows be put into another order by a handle. */
class Reorder(private val rows: List<View>, private val gap: Int, private val drop: (row: Int, before: List<Int>) -> Unit) {
    private var at = -1; private var y0 = 0f; private var scroll0 = 0; private var last = 0f; private var tops = FloatArray(0); private var order = rows.indices.toList()
    private val scroller: ScrollView? by lazy { var p = rows.firstOrNull()?.parent; while (p != null && p !is ScrollView) p = p.parent; p as? ScrollView }

    /** The panel around may be drawn smaller or larger. */
    private val zoom: Float get() { var k = 1f; var p = scroller?.parent; while (p is View) { k *= p.scaleY; p = p.parent }; return k }

    @SuppressLint("ClickableViewAccessibility")
    fun handle(v: View, row: Int) = v.setOnTouchListener { _, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.parent.requestDisallowInterceptTouchEvent(true); at = row; y0 = e.rawY; last = y0; scroll0 = scroller?.scrollY ?: 0; tops = FloatArray(rows.size) { rows[it].top.toFloat() }; order = rows.indices.toList()
                rows[row].apply { elevation = dp(10f); alpha = .94f }; v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); v.post(creep)
            }
            MotionEvent.ACTION_MOVE -> { last = e.rawY; move() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val r = at; at = -1; val now = order
                rows.forEach { it.animate().cancel(); it.translationY = 0f }; rows[row].apply { elevation = 0f; alpha = 1f }
                if (r >= 0 && e.actionMasked == MotionEvent.ACTION_UP && now != rows.indices.toList()) drop(r, now)
            }
        }
        true
    }

    private fun move() {
        if (at < 0) return
        val me = rows[at]; val dy = (last - y0) / zoom + (scroller?.scrollY ?: 0) - scroll0; me.translationY = dy
        val mid = tops[at] + dy + me.height / 2; val others = rows.indices.filter { it != at }; val n = others.count { tops[it] + rows[it].height / 2 - (if (it > at) me.height + gap else 0) / 2 < mid }
        order = others.take(n) + at + others.drop(n)
        for ((place, i) in others.withIndex()) { val shift = if (i < at && place >= n) me.height + gap else if (i > at && place < n) -(me.height + gap) else 0; if (rows[i].tag != shift) { rows[i].tag = shift; rows[i].animate().translationY(shift.toFloat()).setDuration(120).start() } }
    }

    /** Near the upper or lower end the list moves along. */
    private val creep: Runnable = object : Runnable {
        override fun run() {
            val s = scroller ?: return; if (at < 0) return
            val o = IntArray(2); s.getLocationOnScreen(o); val top = last - o[1]; val low = o[1] + s.height * zoom - last; val by = if (top < dp(34f)) -dp(7) else if (low < dp(34f)) dp(7) else 0
            if (by != 0) { s.scrollBy(0, by); move() }
            s.postDelayed(this, 16)
        }
    }
}
