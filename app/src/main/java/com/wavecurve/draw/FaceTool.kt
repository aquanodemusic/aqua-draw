package com.wavecurve.draw

import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import com.wavecurve.draw.engine.*
import com.wavecurve.draw.ui.*
import com.wavecurve.draw.ui.Aero.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/** Which page of the panel is open, and which part of the face its sliders are about. */
private var facePage = 0; private var traitPage = 0; private var moodScroll = 0

/** The anime head to draw faces by: who it is, its proportions, its mood, from where it is seen, and what it shows. */
internal fun facePanel(a: MainActivity, p: Panel) {
    val d = a.doc ?: return; val f = d.face
    fun changed() { f.touch(); d.changed = true; a.soon(); a.canvas.invalidate() }
    fun again() { changed(); a.refreshPanel("perspective") { guidesPanel(a, it) } }
    /** Changes the face in a way that can be undone. */
    fun move(g: () -> Unit) { val s = f.state; g(); if (f.state != s) f.remember(s); changed(); a.onFigure() }
    fun tool(i: Int, n: String, g: () -> Unit) = p.actions.addView(IconButton(a, i, n, glyph = 20f).apply { setOnClickListener { g() } }, LinearLayout.LayoutParams(dp(44), dp(44)))
    if (f.on) {
        tool(R.drawable.ic_mirror, "Flip") { move { f.mirror() } }
        tool(R.drawable.ic_layers, "Make it a layer") { a.stampFace(); again() }
        tool(R.drawable.ic_trash, "Remove") { f.on = false; again() }
        p.add(Segments(a, listOf("Faces", "Shape", "Mood", "View", "Lines"), selected = facePage) { facePage = it; again() })
    } else facePage = 0

    val few = a.panelContent < dp(300); var before = ""
    /** Sliders side by side. */
    fun sliders(vararg s: View) = s.toList().chunked(if (few || s.size == 4) 2 else 3).forEach { p.add(row(a, *it.toTypedArray(), gap = 14), 4) }
    /** One that changes the face itself, which is a step to undo once it is let go of. With [middle], it catches at zero. */
    fun trait(n: String, lo: Float, hi: Float, now: Float, middle: Boolean = false, say: (Float) -> String = { "" }, put: (Float) -> Unit) = AeroSlider(a, n, lo, hi, now, format = say).also { s ->
        s.onGrab = { on -> if (on) before = f.state }
        s.onChange = { v -> val w = if (middle && abs(v) < .07f) 0f else v; if (middle && w == 0f) s.value = 0f; put(w); changed() }
        s.onRelease = { if (before.isNotEmpty() && f.state != before) { f.remember(before); a.onFigure() }; before = "" }
    }
    /** And one that only changes how it is shown. */
    fun plain(n: String, lo: Float, hi: Float, now: Float, say: (Float) -> String, put: (Float) -> Unit) = AeroSlider(a, n, lo, hi, now, format = say).apply { onChange = { put(it); changed() } }
    fun degrees(v: Float) = "${v.roundToInt()}°"

    when (facePage) {
        0 -> {
            val line = LinearLayout(a); val now = if (f.on) f.visage else -1
            for (i in Visage.ALL.indices) line.addView(FaceChip(a, i).apply { isSelected = i == now; setOnClickListener {
                if (!f.on) { place(a, f); f.on = true; f.become(Visage.ALL[i]); again() } else move { f.become(Visage.ALL[i]) } } }, (if (few) LinearLayout.LayoutParams(dp(68), dp(92)) else LinearLayout.LayoutParams(0, dp(92), 1f)).apply { if (i > 0) leftMargin = dp(5) })
            p.add(if (few) hscroll(a, line) else line, if (f.on) 8 else 0)
        }
        1 -> {
            p.add(Segments(a, if (few) Trait.PAGES.map { it.substringBefore(',') } else Trait.PAGES, selected = traitPage) { traitPage = it; again() }, 6)
            sliders(*Trait.entries.filter { it.page == traitPage }.map { t -> trait(t.label, t.lo, 1f, f[t], t.lo < 0) { f[t] = it } }.toTypedArray())
        }
        2 -> {
            val line = LinearLayout(a); var on: View? = null
            Feeling.ALL.forEachIndexed { i, m -> line.addView(chip(a, m.label, i == f.mood) { move { f.mood = i } }.also { if (i == f.mood) on = it }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(36)).apply { if (i > 0) leftMargin = dp(6) }) }
            val side = hscroll(a, line); val at = moodScroll; side.post { side.scrollTo(at, 0); on?.let { if (it.left < at || it.right > at + side.width) side.scrollTo(it.left - dp(40), 0) }; side.setOnScrollChangeListener { _, x, _, _, _ -> moodScroll = x } }; p.add(side, 8)
            p.add(row(a, trait("Look sideways", -1f, 1f, f.look, true) { f.look = it }, trait("Look up", -1f, 1f, f.up, true) { f.up = it }, gap = 18), 4)
            p.add(row(a, trait("How much", 0f, 1f, f.much, say = ::percent) { f.much = it }, trait("Lids", 0f, 1f, f.lids, say = ::percent) { f.lids = it }, gap = 18), 4)
        }
        3 -> {
            val line = LinearLayout(a)
            Face.VIEWS.forEachIndexed { i, (n, y, x) -> line.addView(chip(a, n, abs(f.yaw - y) < .02f && abs(f.pitch - x) < .02f) { f.yaw = y; f.pitch = x; f.angle = -d.view.angle; again() }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(36)).apply { if (i > 0) leftMargin = dp(6) }) }
            p.add(hscroll(a, line), 8); val k = (180 / PI).toFloat()
            sliders(plain("Turn", -180f, 180f, f.yaw * k, ::degrees) { f.yaw = it / k }, plain("Tilt", -80f, 80f, f.pitch * k, ::degrees) { f.pitch = it / k },
                plain("Lean", -60f, 60f, Math.IEEEremainder((f.angle + d.view.angle).toDouble(), 360.0).toFloat().coerceIn(-60f, 60f), ::degrees) { f.angle = it - d.view.angle },
                plain("Perspective", 0f, 1f, f.lens, ::percent) { f.lens = it }, plain("Opacity", .1f, 1f, f.strength, ::percent) { f.strength = it })
        }
        else -> {
            // each kind of line in its own color
            fun kind(n: String, color: Int, on: Boolean, set: (Boolean) -> Unit) = chip(a, n, on) { set(!on); again() }.apply { setPadding(dp(8), 0, dp(10), 0); compoundDrawablePadding = dp(5); setCompoundDrawablesRelativeWithIntrinsicBounds(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color); setStroke(dp(1.5f).roundToInt(), -1); setSize(dp(12), dp(12)) }, null, null, null) }
            val line = LinearLayout(a); listOf(kind("Cross", Bust.CROSS, f.cross) { f.cross = it }, kind("Thirds", Bust.THIRDS, f.thirds) { f.thirds = it }, kind("Ball", Aero.AQUA, f.ball) { f.ball = it }, kind("Box", Bust.BOX, f.box) { f.box = it }).forEachIndexed { i, v -> line.addView(v, LinearLayout.LayoutParams(WRAP_CONTENT, dp(36)).apply { if (i > 0) leftMargin = dp(6) }) }
            p.add(hscroll(a, line), 8)
            sliders(plain("Line width", .4f, 2.5f, f.line, ::percent) { f.line = it }, plain("Shadow", 0f, 1f, f.shade, ::percent) { f.shade = it }, plain("Light from", 0f, 360f, f.light, ::degrees) { f.light = it })
        }
    }
}

/** It first appears in the free space above this panel, or on a wide screen beside it. */
private fun place(a: MainActivity, f: Face) {
    val c = a.canvas; val at = IntArray(2); a.panel?.getLocationInWindow(at); val side = at[0].toFloat(); val wide = side > dp(230); val x = if (wide) side * .56f else c.width / 2f; val y = c.height * (if (wide) .5f else .25f)
    f.cx = c.toX(x, y); f.cy = c.toY(x, y); f.scale = c.height * (if (wide) .62f else .38f) / c.zoom / f.h; f.angle = -a.doc!!.view.angle
}
