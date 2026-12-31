package com.wavecurve.draw

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.wavecurve.draw.engine.*
import com.wavecurve.draw.ui.*
import com.wavecurve.draw.ui.Aero.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal fun percent(v: Float) = "${(v * 100).roundToInt()}%"

fun chip(a: MainActivity, s: String, on: Boolean = false, click: () -> Unit): TextView = label(a, s, 14f, true, if (on) Aero.ON else Aero.INK).apply {
    gravity = Gravity.CENTER; setPadding(dp(13), 0, dp(13), 0); background = Gel(if (on) Gel.Kind.AQUA else Gel.Kind.CLEAR, dp(18f)); isClickable = true; isFocusable = true
    setOnClickListener { click() }; layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, dp(36))
}

// -------------------------------------------------------------------- pens

/** Pens, presets, or how pressure works. */
private var penTab = 0
private var penScroll = 0; private var penRows = 2; private var mixScroll = 0; private var mixRows = 2
/** What is being looked for among the pens, null while nobody looks, and the only kind of pens to look at. */
internal var penFind: String? = null; private var findKind: Family? = null
private val FAMILIES = intArrayOf(R.drawable.ic_pen, R.drawable.ic_paintbrush, R.drawable.ic_crayon, R.drawable.ic_oil, R.drawable.ic_tone, R.drawable.ic_leaf, R.drawable.ic_blocks, R.drawable.ic_heart, R.drawable.ic_pointer, R.drawable.ic_filter)
/** How wide the picture of a pen is: five of them next to each other, or as many as fit if the panel has another width. */
private fun penWide(a: MainActivity): Int { val n = (a.panelContent / dp(if (a.panelContent < dp(300)) 62 else 66)).coerceIn(3, 5); return (a.panelContent - dp(6) * 4) / n - dp(2) }

/** Draws the pen previews in the background before they are first looked at. */
fun preparePens(a: MainActivity) {
    val w = penWide(a) - dp(4)   // as wide as in the panel
    if (w > 0) a.brushes.filter { !it.erases }.forEach { StrokeSample.show(ImageView(a), it, if (it === a.activePen) Aero.ON else Aero.INK, w, dp(34), dp(11f)) }
    StrokeSample.warm()
}

fun penPanel(a: MainActivity, p: Panel) {
    val b = a.activePen
    p.titleView.text = if (b.erases) "Eraser" else "Pens"
    fun again() = a.refreshPanel("pen") { penPanel(a, it) }
    if (!b.erases) p.actions.addView(IconButton(a, R.drawable.ic_save_pen, "Save this pen as a preset", glyph = 20f).apply { setOnClickListener { savePreset(a) } }, LinearLayout.LayoutParams(dp(44), dp(44)))
    p.actions.addView(IconButton(a, R.drawable.ic_undo, "Reset this pen", glyph = 19f).apply { setOnClickListener {
        val from = a.preset?.takeIf { it.brush == b.id && !b.erases }
        if (from != null) b.fromJson(from.state) else b.reset(Aero.d)
        a.buildStrip(); again() } }, LinearLayout.LayoutParams(dp(44), dp(44)))

    if (b.erases) { if (penTab == 1) penTab = 0; p.tabs(Segments(a, listOf("Eraser", "Pressure"), selected = if (penTab == 2) 1 else 0) { penTab = it * 2; again() }) }
    else p.tabs(Segments(a, listOf("Pens", "Presets", "Pressure", "Mix"), selected = penTab, fit = true) { penTab = it; again() })
    if (penTab == 2) { pressurePart(a, p, b); return }
    val showPresets = penTab == 1; val mixing = penTab == 3 && !b.erases
    if (mixing && !b.mixes) { p.add(label(a, "${b.label} changes paint that is already there. Choose a pen that paints, then this one can be added to it.", 14f, false, Aero.INK_SOFT).apply { setPadding(dp(4), dp(6), dp(4), dp(8)) }, 4); return }
    if (!b.erases) {
        // rows that go on to the side, two of them unless the panel has another size; a little of the next pen always peeps in
        p.grows = true
        val gap = dp(5); val seeks = penFind != null && !showPresets; val w = if (seeks) (a.panelContent * .305f).toInt() else penWide(a); val strip = LinearLayout(a); var column: LinearLayout? = null; var chosen: View? = null
        val rows = if (a.panelHigh == 0) 2 else ((a.panelHigh - dp(if (p.narrow) 270 else 222) + (if (showPresets) dp(36) else 0)) / dp(if (showPresets || mixing || penFind != null) 63 else 48)).coerceIn(2, 8)
        val starts = java.util.EnumMap<Family, View>(Family::class.java)
        fun put(c: View, h: Int) {
            val col = column?.takeIf { it.childCount < rows } ?: LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }.also { column = it; strip.addView(it, LinearLayout.LayoutParams(w, WRAP_CONTENT).apply { rightMargin = gap }) }
            col.addView(c, LinearLayout.LayoutParams(w, h).apply { if (col.childCount > 0) topMargin = gap })
        }
        fun cell(name: String, sample: Brush, on: Boolean, ink: Int, star: Boolean, named: Boolean, use: () -> Unit) {
            val c = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = Gel(if (on) Gel.Kind.AQUA else Gel.Kind.CLEAR, dp(14f)); isClickable = true; isFocusable = true
                contentDescription = name + if (star) ", starting pen" else ""; tooltipText = name; isSelected = on; setPadding(dp(3), dp(4), dp(3), dp(4)); setOnClickListener { use() }
            }
            c.addView(ImageView(a).apply { StrokeSample.show(this, sample, if (on) Aero.ON else ink, w - dp(4), dp(34), dp(if (mixing) 18f else 11f)) }, LinearLayout.LayoutParams(w - dp(4), dp(34)))
            if (star) c.foreground = android.graphics.drawable.LayerDrawable(arrayOf(a.getDrawable(R.drawable.ic_heart_small)!!.mutate().apply { setTint(if (on) Aero.ON else 0xFFE0457B.toInt()) })).apply {
                setLayerSize(0, dp(11), dp(11)); setLayerGravity(0, Gravity.TOP or Gravity.END); setLayerInset(0, 0, dp(6), dp(6), 0)
            }
            if (named) c.addView(label(a, name, 12f, true, if (on) Aero.ON else Aero.INK).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; gravity = Gravity.CENTER })
            put(c, dp(if (named) 58 else 43)); if (on) chosen = column
        }
        fun fits(x: Brush) = !seeks || (findKind == null || x.family == findKind) && x.answers(penFind!!)
        fun fill() {
        strip.removeAllViews(); column = null; chosen = null; starts.clear()
        if (mixing) {
            // every pen as it looks together with the first one, those that change paint before all others
            val now = b.mate
            if (!seeks) cell("Alone", b.twin().apply { mate = null; runs = 0f }, now == null, Aero.INK, false, true) { b.mate = null; a.buildStrip(); again() }
            for (k in MIXED) a.brushes.filter { it.joins && it.family == k && fits(it) }.forEach { x ->
                val on = now?.pen?.id == x.id
                cell(x.label, b.twin().apply { mate = if (on) now else Mate.with(x); runs = 0f }, on, Aero.INK, false, true) { if (!on) { b.mate = Mate.with(x, now?.much ?: .6f, now?.wide ?: 1f); a.buildStrip(); again() } }; starts.getOrPut(k) { column!! }
            }
        } else if (!showPresets) a.brushes.filter { !it.erases && fits(it) }.forEach { x -> cell(x.label, x, x === b, Aero.INK, false, seeks) { a.useBrush(x); again() }; starts.getOrPut(x.family) { column!! } }
        else a.settings.presets.forEach { q ->
            val look = Brush.all(Aero.d).first { it.id == q.brush }.apply { fromJson(q.state) }
            cell(q.name, look, q === a.preset, q.color ?: Aero.INK, q.id == a.settings.startup, true) { a.usePreset(q); again() }
        }
        if (seeks && strip.childCount == 0) strip.addView(label(a, "No pen like that", 14f, color = Aero.INK_SOFT).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(a.panelContent, dp(58)))
        }
        fill()
        val side = hscroll(a, strip); side.overScrollMode = View.OVER_SCROLL_NEVER; if (seeks) side.minimumHeight = dp(58) * rows + gap * (rows - 1)   // it does not jump while one types
        // a slim bar with the kinds of pens: a tap goes there, and it shows where one is
        val kinds = ArrayList<IconButton>(); val order = if (mixing) MIXED else Family.entries; var aim: Family? = if (mixing) b.mate?.pen?.family ?: MIXED[0] else b.family
        fun mark(x: Int) { val here = if (seeks) findKind else aim ?: order.lastOrNull { (starts[it] ?: return@lastOrNull false).left <= x + w / 2 }; kinds.forEachIndexed { i, v -> val on = order[i] == here; if (v.isSelected != on) v.isSelected = on } }
        if (!showPresets) {
            val bar = LinearLayout(a); val each = max(dp(30), a.panelContent / (Family.entries.size + 1))
            bar.addView(IconButton(a, R.drawable.ic_search, "Search the pens", glyph = 17f).apply { isSelected = seeks; setOnClickListener { penFind = if (seeks) null else ""; findKind = null; again() } }, LinearLayout.LayoutParams(each, dp(32)))
            for (k in order) bar.addView(IconButton(a, FAMILIES[k.ordinal], k.label, glyph = 17f).apply { kinds.add(this); setOnClickListener {
                // while one looks for something, only this kind is shown
                if (seeks) { findKind = if (findKind == k) null else k; fill(); mark(0); side.scrollTo(0, 0); return@setOnClickListener }
                // the lenses lead straight to all effects by name
                if (k == Family.EFFECTS && !mixing && b.family != k) { a.useBrush(a.brushes.first { it.tip == Tip.FILTER }); again(); return@setOnClickListener }
                aim = k; mark(0); starts[k]?.let { side.smoothScrollTo(it.left, 0) } } }, LinearLayout.LayoutParams(each, dp(32)))
            p.add(hscroll(a, bar), 0)
            if (seeks) { val f = field(a, penFind!!, "Search ${a.brushes.count { !it.erases }} pens").apply { addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(e: android.text.Editable) { penFind = e.toString(); fill(); side.scrollTo(0, 0) }
                override fun beforeTextChanged(x: CharSequence?, i: Int, j: Int, k: Int) {}
                override fun onTextChanged(x: CharSequence?, i: Int, j: Int, k: Int) {} }) }; p.add(f, 6); if (penFind!!.isEmpty() && findKind == null) a.showKeyboard(f) }
        }
        side.setOnTouchListener { _, e -> if (e.actionMasked == android.view.MotionEvent.ACTION_MOVE) { aim = null; mark(side.scrollX) }; false }
        p.add(side, if (showPresets) 4 else if (seeks) 8 else 2)
        val at = if (mixing) mixScroll else penScroll; side.post { if ((if (mixing) mixRows else penRows) != rows) { if (mixing) mixRows = rows else penRows = rows } else side.scrollTo(at, 0); chosen?.let { if (it.left < side.scrollX || it.right > side.scrollX + side.width) side.scrollTo(it.left - w, 0) }; mark(side.scrollX); side.setOnScrollChangeListener { _, x, _, _, _ -> if (mixing) mixScroll = x else penScroll = x; mark(x) } }
        if (mixing) { mixPart(a, p, b, ::again); return }
        val now = a.preset
        if (showPresets && now != null) {
            fun act(i: Int, n: String, on: Boolean = false, f: () -> Unit) = IconButton(a, i, n, true, 19f).apply { isSelected = on; setOnClickListener { f() } }.size(dp(46), dp(46))
            val first = now.id == a.settings.startup
            p.add(row(a, View(a).size(1, 1),
                act(R.drawable.ic_heart, if (first) "AquaDraw starts with this pen" else "Start AquaDraw with this pen", first) { a.settings.startup = if (first) null else now.id; a.settings.save(); again() },
                act(R.drawable.ic_refresh, "Save the current settings into this preset") { now.state = b.toJson(); if (now.color != null) now.color = a.canvas.color; a.settings.save(); again(); a.say("Saved") },
                act(R.drawable.ic_edit, "Rename preset") { askName(a, now.name) { now.name = it; a.settings.save(); a.buildStrip(); again() } },
                act(R.drawable.ic_trash, "Delete preset") {
                    val at = a.settings.presets.indexOf(now); a.settings.presets.remove(now); if (first) a.settings.startup = null; a.preset = null; a.settings.save(); a.buildStrip(); again()
                    a.say("Deleted", "Undo") { a.settings.presets.add(at, now); if (first) a.settings.startup = now.id; a.settings.save(); again() }
                }, gap = 4, weights = floatArrayOf(1f, 0f, 0f, 0f, 0f)), 8)
        }
    }
    if (b.tip == Tip.FILTER) effectPart(a, p, b, ::again)
    val soft = if (b.tip == Tip.CLOUD || b.tip == Tip.GLOSS || b.tip == Tip.PALM || b.tip == Tip.BARK || b.tip == Tip.HAIR || b.tip == Tip.OIL || b.tip == Tip.CONCRETE || b.tip == Tip.CUMULUS || b.tip == Tip.CROWN || !b.tip.toned && b.tip != Tip.SPATTER && b.tip != Tip.WARP && b.tip != Tip.LINER && b.tip != Tip.LEAD && b.tip != Tip.WEB && b.tip != Tip.SHAPE && b.stamp == null) AeroSlider(a, "Softness", 0f, 1f, b.softness, format = ::percent).apply { onChange = { b.softness = it } } else null
    val firm = AeroSlider(a, if (b.tip.reworks) "Amount" else "Opacity", .02f, 1f, b.opacity, format = ::percent).apply { onChange = { b.opacity = it } }
    p.add(if (soft != null) row(a, firm, soft, gap = 20) else firm, 8)
    if (b.tip == Tip.BLUR || b.tip == Tip.SMUDGE) p.add(AeroSlider(a, if (b.tip == Tip.BLUR) "Strength" else "Length", 0f, 1f, b.amount, format = ::percent).apply { onChange = { b.amount = it } }, 2)
    fun degrees(v: Float) = "${v.roundToInt()}°"
    if (b.tip == Tip.STAMP || b.tip == Tip.MIX || b.tip == Tip.WEB) p.add(AeroSlider(a, if (b.tip == Tip.STAMP) "Density" else if (b.tip == Tip.MIX) "Wetness" else "Threads", 0f, 1f, b.amount, format = ::percent).apply { onChange = { b.amount = it } }, 2)
    if (b.tip == Tip.WEB) p.add(Segments(a, listOf("From point to point", "Sketchy"), selected = b.form) { b.form = it }, 8)
    if (b.tip == Tip.TONE || b.tip == Tip.HATCH) {
        p.add(if (b.tip == Tip.TONE) Segments(a, listOf("Dots", "Lines", "Crossed", "Sand"), selected = b.form) { b.form = it } else Segments(a, listOf("One way", "By pressure", "Crossed"), selected = b.form) { b.form = it }, 8)
        p.add(row(a, AeroSlider(a, if (b.tip == Tip.TONE) "Darkness" else "Line width", .05f, 1f, b.amount, format = ::percent).apply { onChange = { b.amount = it } },
            AeroSlider(a, if (b.tip == Tip.TONE) "Size of the dots" else "Distance", .3f, 5f, b.grainSize, true) { percent(it) }.apply { onChange = { b.grainSize = if (abs(it - 1f) < .06f) 1f else it } }, gap = 20), 2)
        p.add(AeroSlider(a, "Angle", 0f, 180f, b.angle, format = ::degrees).apply { onChange = { b.angle = it.roundToInt().toFloat() } }, 2)
    }
    if (b.tip == Tip.CLONE) { p.add(Segments(a, listOf("From this layer", "From all layers"), selected = b.form) { b.form = it }, 8); p.add(chip(a, "Choose what to copy") { a.canvas.aimClone(); a.closePanel(); a.say("Tap what should be copied") }, 8, dp(36)) }
    if (b.tip == Tip.CLOUD) p.add(Segments(a, listOf("Towering", "Heaps", "Silver lining", "Banks", "Scraps", "Mist"), listOf(R.drawable.ic_cl_tower, R.drawable.ic_cl_heap, R.drawable.ic_cl_silver, R.drawable.ic_cl_bank, R.drawable.ic_cl_scraps, R.drawable.ic_cl_mist), Math.round(b.amount * 5)) { b.amount = it / 5f; again() }, 8)
    if (b.tip == Tip.PALM) p.add(Segments(a, listOf("Palm", "Banana", "Areca"), listOf(R.drawable.ic_palm, R.drawable.ic_banana, R.drawable.ic_areca), Math.round(b.amount * 2)) { b.amount = it / 2f; again() }, 8)
    if (b.tip == Tip.BARK) p.add(Segments(a, listOf("Palm", "Jungle", "Old bark"), listOf(R.drawable.ic_tr_palm, R.drawable.ic_tr_jungle, R.drawable.ic_trunk), Math.round(b.amount * 2)) { b.amount = it / 2f; again() }, 8)
    if (b.tip == Tip.SCATTER) p.add(Segments(a, listOf("Dots", "Hearts", "Blossoms", "Birds"), listOf(R.drawable.ic_scatter, R.drawable.ic_heart, R.drawable.ic_flower, R.drawable.ic_bird), if (b.form == 1) 3 else Math.round(b.amount * 2)) { if (it == 3) b.form = 1 else { b.form = 0; b.amount = it / 2f }; again() }, 8)
    if (b.tip == Tip.HAIR || b.tip == Tip.WINDOWS || b.tip == Tip.OIL || b.tip == Tip.CONCRETE) p.add(AeroSlider(a, when (b.tip) { Tip.HAIR -> "Strands"; Tip.OIL -> "Thickness"; Tip.CONCRETE -> "Wear"; else -> if (b.form == 1) "Missing" else "Lit" }, 0f, 1f, b.amount, format = ::percent).apply { onChange = { b.amount = it } }, 2)
    if (b.tip == Tip.SPARK) p.add(Segments(a, listOf("Circles", "Squares", "Hexagons"), listOf(R.drawable.ic_sp_circle, R.drawable.ic_sp_square, R.drawable.ic_sp_hexagon), Math.round(b.amount * 2)) { b.amount = it / 2f; again() }, 8)
    if (b.tip == Tip.CONCRETE) p.add(Segments(a, listOf("Free", "Blocks"), listOf(R.drawable.ic_concrete, R.drawable.ic_blocks), b.form) { b.form = it }, 8)
    if (b.tip == Tip.CRUST) p.add(row(a, AeroSlider(a, "Cover", 0f, 1f, b.amount, format = ::percent).apply { onChange = { b.amount = it } }, AeroSlider(a, "Grain size", .5f, 4f, b.grainSize, true) { percent(it) }.apply { onChange = { b.grainSize = it } }, gap = 20), 2)
    if (b.tip == Tip.IRON) { p.add(row(a, AeroSlider(a, "Rust", 0f, 1f, b.amount, format = ::percent).apply { onChange = { b.amount = it } }, AeroSlider(a, "Width of the waves", .4f, 4f, b.grainSize, true) { percent(it) }.apply { onChange = { b.grainSize = it } }, gap = 20), 2); p.add(Segments(a, listOf("Waves along", "Waves across"), selected = b.form) { b.form = it }, 8) }
    if (b.tip == Tip.CUMULUS || b.tip == Tip.CROWN || b.tip == Tip.NET || b.tip == Tip.SURF) p.add(AeroSlider(a, when (b.tip) { Tip.CUMULUS -> "Sunlight"; Tip.CROWN -> "Size of the leaves"; Tip.NET -> "Lying flat"; else -> "Foam" }, 0f, 1f, b.amount, format = ::percent).apply { onChange = { b.amount = it } }, 2)
    if (b.tip == Tip.WASH || b.tip == Tip.VEIL || b.tip == Tip.LINER || b.tip == Tip.SPRINKLE || b.tip == Tip.STAIN || b.tip == Tip.SPLASH || b.tip == Tip.GLOW) p.add(AeroSlider(a, when (b.tip) { Tip.WASH -> "Pigment lines"; Tip.VEIL -> "Streaks"; Tip.LINER -> "Roughness"; Tip.SPRINKLE -> "Size of the dots"; Tip.STAIN -> "Size of the stains"; Tip.SPLASH -> "Drops"; else -> "Brightness" }, 0f, 1f, b.amount, format = ::percent).apply { onChange = { b.amount = it } }, 2)
    if (b.tip == Tip.FLOW) { p.add(row(a, AeroSlider(a, "How far it runs", 0f, 1f, b.amount, format = ::percent).apply { onChange = { b.amount = it } }, frillSlider(a, b), gap = 20), 2); p.add(gritSliders(a, b), 2); p.add(Segments(a, listOf("Into all paint", "Only into wet paint"), selected = b.form) { b.form = it }, 8) }
    if (b.tip == Tip.CANVAS) p.add(AeroSlider(a, "Size of the threads", .5f, 4f, b.grainSize, true) { percent(it) }.apply { onChange = { b.grainSize = if (abs(it - 1f) < .06f) 1f else it } }, 2)
    if (b.tip == Tip.ENHANCE) { p.add(Segments(a, listOf("Hue", "Saturation", "Brightness"), selected = b.form) { b.form = it }, 8); p.add(Segments(a, Brush.STEPS.map { "%+d %%".format(it) }, selected = Math.round(b.amount * (Brush.STEPS.size - 1))) { b.amount = it / (Brush.STEPS.size - 1f) }, 8) }
    if (b.tip == Tip.FRUIT) p.add(Segments(a, listOf("Single", "Berries", "Grapes"), selected = Math.round(b.amount * 2)) { b.amount = it / 2f; again() }, 8)
    if (b.tip == Tip.VINE) p.add(AeroSlider(a, "Hanging", 0f, 1f, b.amount, format = ::percent).apply { onChange = { b.amount = it } }, 2)
    if (b.tip == Tip.CRINKLE) p.add(grainSliders(a, b.crinkle, b.grainSize) { c, g -> b.crinkle = c; b.grainSize = g }, 4)
    if (b.tip == Tip.WINDOWS) p.add(Segments(a, listOf("Windows", "Balconies"), listOf(R.drawable.ic_windows, R.drawable.ic_balcony), b.form) { b.form = it; again() }, 8)
    if (b.tip == Tip.WARP) p.add(Segments(a, listOf("Push", "Grow", "Shrink", "Twirl", "Restore"), selected = Math.round(b.amount * 4)) { b.amount = it / 4f }, 8)
    if (b.tip == Tip.NIB) p.add(AeroSlider(a, "Angle", 0f, 1f, b.amount) { "${(it * 180).roundToInt()}°" }.apply { onChange = { b.amount = it } }, 2)
    b.mate?.let { m -> p.add(row(a, chip(a, "With ${m.pen.label}, ${percent(m.much)}") { penTab = 3; again() }, View(a).size(1, 1), weights = floatArrayOf(0f, 1f)), 8) }
    if (b.mixes) {
        p.add(AeroSwitch(a, "Runs like watercolor", null, b.runs > 0f) { b.runs = if (it) .5f else 0f; a.buildStrip(); again() }, 4)
        if (b.runs > 0f) { p.add(row(a, AeroSlider(a, "How far it runs", .02f, 1f, b.runs, format = ::percent).apply { onChange = { b.runs = it } }, frillSlider(a, b), gap = 20), 2); p.add(gritSliders(a, b), 2) }
    }
    if (!b.erases && !b.tip.reworks && b.tip != Tip.GLOW && b.tip != Tip.FLOW) {
        val modes = LinearLayout(a).apply { isBaselineAligned = false }
        fun fill() {
            modes.removeAllViews()
            PenBlend.entries.forEachIndexed { i, m -> modes.addView(chip(a, m.label, b.blend == m) { b.blend = m; fill() }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(34)).apply { if (i > 0) leftMargin = dp(6) }) }
        }
        fill()
        p.add(hscroll(a, modes), 8)
    }
}

/** The kinds of pens in the order in which they are offered as the second one. */
private val MIXED = listOf(Family.CHANGES, Family.EFFECTS) + (Family.entries - Family.CHANGES - Family.EFFECTS)

/** What the second pen does, and how much of it. */
private fun mixPart(a: MainActivity, p: Panel, b: Brush, again: () -> Unit) {
    val m = b.mate
    if (m == null) { p.add(label(a, "A second pen works on everything ${b.label} paints: it can blur, move or lend it its texture.", 14f, false, Aero.INK_SOFT).apply { setPadding(dp(4), 0, dp(4), dp(6)) }, 8); return }
    val q = m.pen; val wide = (a.panelContent - dp(10)) / 2; val look = ImageView(a).apply { contentDescription = "${b.label} with ${q.label}" }
    fun show() = StrokeSample.show(look, b, Aero.INK, wide, dp(58), dp(22f))
    fun done() { show(); a.buildStrip() }
    show()
    p.add(row(a, look, TryPad(a, b, a.canvas.smoother, { a.canvas.color }) {}, gap = 10), 8, dp(58))
    val much = AeroSlider(a, "How much", 0f, 1f, m.much, format = ::percent).apply { onChange = { m.much = it; show() }; onRelease = { done() } }
    p.add(if (m.sized) row(a, much, AeroSlider(a, "Width", Mate.SLIM, Mate.BROAD, m.wide, true, ::percent).apply { onChange = { m.wide = if (abs(it - 1f) < .06f) 1f else it; show() }; onRelease = { done() } }, gap = 20) else much, 4)
    when (q.tip) {
        Tip.FILTER -> { p.add(filterChips(a, 1, q.filter.fx, null) { fx -> q.filter = Filtering(fx); done(); again() }, 8); knobs(a, p, q.filter) { show() } }
        Tip.WARP -> p.add(Segments(a, listOf("Push", "Grow", "Shrink", "Twirl"), selected = (q.amount * 4).roundToInt().coerceAtMost(3)) { q.amount = it / 4f; done() }, 8)
        Tip.ENHANCE -> { p.add(Segments(a, listOf("Hue", "Saturation", "Brightness"), selected = q.form) { q.form = it; done() }, 8); p.add(Segments(a, listOf("Less", "More"), selected = if (q.amount >= .5f) 1 else 0) { q.amount = it.toFloat(); done() }, 8) }
        else -> {}
    }
}

/** From a calm outline of running paint to a ragged one. */
private fun gritSliders(a: MainActivity, b: Brush) = row(a, AeroSlider(a, "Graininess", 0f, 1f, b.grit, format = ::percent).apply { onChange = { b.grit = it } }, AeroSlider(a, "Grain size", .5f, 6f, b.gritSize, true) { percent(it) }.apply { onChange = { b.gritSize = if (abs(it - 1f) < .06f) 1f else it } }, gap = 20)
private fun frillSlider(a: MainActivity, b: Brush) = AeroSlider(a, "Frilly edge", 0f, 1f, b.frill, format = ::percent).apply { onChange = { b.frill = it } }

/** The two things that make a paper: how strong its bumps are and how large. The same for a whole sheet and for the pen. */
private fun grainSliders(a: MainActivity, crinkle: Float, grain: Float, grab: (Boolean) -> Unit = {}, change: (Float, Float) -> Unit): View {
    fun near(v: Float) = if (abs(v - 1f) < .06f) 1f else v
    var c = crinkle; var g = grain
    return row(a, AeroSlider(a, "Crinkle", .1f, Grain.ROUGH, c) { percent(near(it)) }.apply { onGrab = grab; onChange = { c = near(it); change(c, g) } },
        AeroSlider(a, "Grain size", .5f, 4f, g, true) { percent(near(it)) }.apply { onGrab = grab; onChange = { g = near(it); change(c, g) } }, gap = 20)
}

/** How thick the pen gets when it is pressed, with a place to try it. */
private fun pressurePart(a: MainActivity, p: Panel, b: Brush) {
    val presets = LinearLayout(a).apply { isBaselineAligned = false }
    val list = listOf(
        "Default" to null, "Even" to floatArrayOf(0f, 0f, .33f, .33f, .67f, .67f, 1f, 1f), "Soft touch" to floatArrayOf(0f, .1f, .2f, .55f, .55f, .9f, 1f, 1f),
        "Firm touch" to floatArrayOf(0f, .04f, .45f, .16f, .8f, .55f, 1f, 1f), "S curve" to floatArrayOf(0f, .08f, .3f, .2f, .7f, .85f, 1f, 1f), "Constant" to floatArrayOf(0f, 1f, .33f, 1f, .67f, 1f, 1f, 1f))
    fun px(v: Float) = if (v < .55f) "0 px" else if (v < 9.95f) "%.1f px".format(v) else "${v.roundToInt()} px"
    var bend = b.bend(); var light: AeroSlider? = null; var full: AeroSlider? = null
    val editor = CurveEditor(a, b.curve) { bend = b.bend(); light?.value = max(.5f, b.lightest); full?.value = max(.5f, b.fullest); if (it) a.buildStrip() }.apply { ends = { px(b.lightest) to px(b.fullest) } }
    val fresh = Brush.all(Aero.d).first { it.id == b.id }.curve
    list.forEachIndexed { i, (n, c) -> presets.addView(CurveChip(a, n, if (c == null) fresh else PressureCurve(*c)).apply { setOnClickListener { if (c == null) b.resetCurve() else b.curve.set(*c); bend = b.bend(); light?.value = max(.5f, b.lightest); full?.value = max(.5f, b.fullest); editor.invalidate() } }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { if (i > 0) leftMargin = dp(6) }) }
    p.add(presets, 4)
    p.add(editor, 6, dp(132))
    // from how many pixels to how many
    val most = min(b.maxSize, max(600f, b.size * 1.5f))
    light = AeroSlider(a, "Lightest touch", .5f, most, max(.5f, b.lightest), true, ::px).apply { onChange = { b.span(if (it < .55f) 0f else it, b.fullest, bend); editor.invalidate() }; onRelease = { a.buildStrip() } }
    full = AeroSlider(a, "Full pressure", .5f, most, max(.5f, b.fullest), true, ::px).apply { onChange = { b.span(b.lightest, it, bend); editor.invalidate() }; onRelease = { a.buildStrip() } }
    p.add(row(a, light!!, full!!, gap = 20), 4)
    p.add(TryPad(a, b, a.canvas.smoother, { if (b.erases) Aero.INK_SOFT else a.canvas.color }) { editor.live = it }, 6, dp(58))
    if (!b.tip.reworks && b.tip != Tip.FLOW && b.tip != Tip.WATER && b.tip != Tip.CRINKLE && b.tip != Tip.BRISTLE && b.tip != Tip.BARK && b.tip != Tip.GLOSS && b.tip != Tip.PALM && b.tip != Tip.HAIR && b.tip != Tip.OIL && b.tip != Tip.CONCRETE && b.tip != Tip.CRUST && b.tip != Tip.IRON && b.tip != Tip.WASH && b.tip != Tip.VEIL && b.tip != Tip.SHAPE) p.add(AeroSwitch(a, "Pressure opacity", null, b.pressureOpacity) { b.pressureOpacity = it }, 2)
}

private fun savePreset(a: MainActivity) = a.openSheet("Preset") { p ->
    val b = a.canvas.brush; var color = false; var first = false
    val size = if (b.size < 9.95f) "%.1f".format(b.size) else "${b.size.roundToInt()}"
    val name = field(a, "${b.label} $size px", "Name")
    p.add(ImageView(a).apply { StrokeSample.show(this, b, a.canvas.color, a.panelContent - dp(20), dp(54), dp(20f)) }, 0, dp(54))
    p.add(name, 6)
    p.add(AeroSwitch(a, "Color", null, color) { color = it }, 8)
    p.add(AeroSwitch(a, "Start pen", null, first) { first = it })
    p.add(gelButton(a, "Save", Gel.Kind.LEAF, R.drawable.ic_check) {
        val q = Preset(Preset.newId(), name.text.toString().trim().ifEmpty { b.label }, b.id, b.toJson(), if (color) a.canvas.color else null)
        a.settings.presets.add(q); if (first) a.settings.startup = q.id
        a.preset = q; a.settings.save(); penTab = 1; a.closeSheet(); a.buildStrip(); a.refreshPanel("pen") { penPanel(a, it) }; a.say("Saved")
    }, 10)
}

/** Which color of the fill's gradient is being changed, or -1. */
var fillStop = -1

/** Gradients to fill with. The first few go along with the pen color. */
private fun fillLooks(a: MainActivity): List<Pair<String, IntArray>> {
    val ink = a.canvas.color or (0xFF shl 24); val c = Lch.of(ink); val other = a.settings.recent.firstOrNull { it or (0xFF shl 24) != ink } ?: -1
    return listOf("Fading" to intArrayOf(ink, ink and 0xFFFFFF), "Lighter" to intArrayOf(ink, Lch(c.l + (1 - c.l) * .62f, c.c * .62f, c.h).argb()),
        "Darker" to intArrayOf(ink, Lch(c.l * .52f, c.c * .8f, c.h).argb()), "The last two colors" to intArrayOf(ink, other or (0xFF shl 24))) + Backdrop.LOOKS
}

/** The gradient the fill tool uses now; where it lies comes later. */
fun fillLook(a: MainActivity): Backdrop {
    val s = a.settings; val g = Backdrop(); val l = fillLooks(a)
    if (s.fillPick < 0 && s.fillColors.size >= 2) { g.use(s.fillColors.toIntArray()); g.at.clear(); g.at.addAll(s.fillAt) } else g.use(l[s.fillPick.coerceIn(l.indices)].second)
    g.round = s.fillRound; return g
}

fun fillPanel(a: MainActivity, p: Panel) {
    val s = a.settings
    fun again() = a.refreshPanel("fill") { fillPanel(a, it) }
    p.tabs(Segments(a, listOf("Color", "Gradient"), selected = if (s.fillGradient) 1 else 0) { a.setGradient(it == 1) })
    if (s.fillGradient) {
        val g = fillLook(a); if (fillStop >= g.colors.size) fillStop = -1; a.canvas.skyStop = fillStop
        /** Takes over what was changed by hand. */
        fun own() { s.fillPick = -1; s.fillColors = g.colors.toList(); s.fillAt = g.at.toList(); a.relook() }
        p.actions.addView(IconButton(a, R.drawable.ic_mirror, "Turn the colors around", glyph = 20f).apply { setOnClickListener { g.colors.reverse(); val t = g.at.map { 1 - it }.reversed(); g.at.clear(); g.at.addAll(t); own(); again() } }, LinearLayout.LayoutParams(dp(44), dp(44)))
        p.actions.addView(IconButton(a, R.drawable.ic_sun, "Round, like a glow", glyph = 20f).apply { isSelected = s.fillRound; setOnClickListener { s.fillRound = !s.fillRound; a.relook(); again() } }, LinearLayout.LayoutParams(dp(44), dp(44)))
        val looks = LinearLayout(a); val cell = (a.panelContent - dp(12)) / 8
        fillLooks(a).forEachIndexed { i, (n, look) -> looks.addView(SkySwatch(a, look, 0, n).apply { isSelected = s.fillPick == i; setOnClickListener { s.fillPick = i; fillStop = -1; a.relook(); again() } }, LinearLayout.LayoutParams(cell, dp(50))) }
        p.add(hscroll(a, looks), 2)
        val stops = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        g.colors.forEachIndexed { i, c -> stops.addView(Orb(a, c, "Color ${i + 1}", 13f).apply { glass = true; isSelected = i == fillStop; setOnClickListener { fillStop = if (fillStop == i) -1 else i; again() } }, LinearLayout.LayoutParams(0, dp(42), 1f)) }
        stops.addView(IconButton(a, R.drawable.ic_plus, "Add a color", true, 18f).apply { isEnabled = g.colors.size < 7; setOnClickListener { fillStop = g.add(); own(); again() } }, LinearLayout.LayoutParams(dp(40), dp(40)))
        if (fillStop >= 0 && g.colors.size > 2) stops.addView(IconButton(a, R.drawable.ic_trash, "Remove this color", true, 18f).apply { setOnClickListener { g.remove(fillStop); fillStop = -1; own(); again() } }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { leftMargin = dp(4) })
        p.add(stops, 4)
        if (fillStop >= 0) {
            val i = fillStop; val orb = stops.getChildAt(i) as Orb
            fun set(c: Int) { g.colors[i] = c; orb.color = c; own() }
            p.add(AeroSlider(a, "Opacity", 0f, 1f, (g.colors[i] ushr 24) / 255f, format = ::percent).apply { onChange = { v -> set((g.colors[i] and 0xFFFFFF) or ((v * 255).roundToInt() shl 24)) } }, 2)
            p.add(ColorWheel(a, g.colors[i] or (0xFF shl 24)) { c, _ -> set((c and 0xFFFFFF) or (g.colors[i] and (0xFF shl 24))) }, 2)
            return
        }
    }
    val gaps = a.gapSlider("Gaps").also { g -> val old = g.onRelease; g.onRelease = { old?.invoke(it); a.buildStrip() } }
    p.add(row(a, gaps, AeroSlider(a, "Tolerance", 0f, .6f, s.fillTolerance, format = ::percent).apply { onChange = { s.fillTolerance = it } }, gap = 20), 4)
    p.add(row(a, AeroSlider(a, "Overlap", 1f, 12f, s.fillGrow) { "${it.roundToInt()} px" }.apply { onChange = { s.fillGrow = it } },
        AeroSlider(a, "Opacity", .05f, 1f, s.fillOpacity, format = ::percent).apply { onChange = { s.fillOpacity = it; a.onFillPulled() } }, gap = 20), 2)
    p.add(row(a, AeroSwitch(a, "Ignore shading", null, s.fillShading) { s.fillShading = it }, AeroSwitch(a, "All layers", null, s.fillAll) { s.fillAll = it }, gap = 20), 2)
}

// -------------------------------------------------------------------- lasso

/** The shapes a lasso can have. */
fun lassoKinds(a: MainActivity) = Segments(a, listOf("Lasso", "Rectangle lasso", "Oval lasso", "Area lasso: tap a shape"), listOf(R.drawable.ic_lasso, R.drawable.ic_rect_lasso, R.drawable.ic_oval_lasso, R.drawable.ic_area_lasso), a.settings.lassoKind) {
    a.settings.lassoKind = it; a.canvas.lassoKind = CanvasView.LassoKind.entries[it]; if (it == 3) a.say("Tap a shape to select it"); a.refreshPanel("lasso") { p -> lassoPanel(a, p) }
}

fun lassoPanel(a: MainActivity, p: Panel) {
    val d = a.doc ?: return; val s = a.settings; p.titleView.text = "Lasso"; val some = d.selection != null
    p.add(Segments(a, listOf("New", "Add", "Take away"), selected = a.lassoWay.ordinal) { a.lassoWay = Selection.Way.entries[it] }, 2)
    val tools = LinearLayout(a)
    fun act(i: Int, n: String, on: Boolean = some, f: () -> Unit) = tools.addView(IconButton(a, i, n, glyph = 21f).apply { isEnabled = on; if (on) setOnClickListener { f() } }, LinearLayout.LayoutParams(0, dp(46), 1f))
    act(R.drawable.ic_transform, "Move, scale and bend the selection") { a.closePanel(); a.paintable()?.let { a.lift(it, null) } }
    act(R.drawable.ic_copy_plus, "Copy to a new layer") { a.copyToLayer() }
    act(R.drawable.ic_adjust, "Colors: hue, saturation, brightness, contrast, duochrome") { a.toggle("tone") { tonePanel(a, it) } }
    act(R.drawable.ic_filter, "Filters and G'MIC") { a.toggle("filter") { filterPanel(a, it) } }
    act(R.drawable.ic_invert, "Select everything else") { a.choose(d.selection!!.inverted()) }
    act(R.drawable.ic_trash, "Clear what is selected") { a.eraseSelected() }
    act(R.drawable.ic_close, "Deselect") { a.choose(null) }
    p.add(tools, 6)
    if (s.lassoKind == 3) p.add(row(a, a.gapSlider("Gaps"), AeroSlider(a, "Tolerance", 0f, .6f, s.fillTolerance, format = ::percent).apply { onChange = { s.fillTolerance = it } }, gap = 20), 2)
}

// -------------------------------------------------------------------- hue, saturation, brightness, contrast, two colors

private var toneTab = 0
/** Which of the two colors is being changed: 0 the dark one, 1 the light one, -1 neither. */
private var duoPick = -1
private val DUOS = listOf("Black and white" to intArrayOf(0x000000, 0xFFFFFF), "Ink and paper" to intArrayOf(0x16324A, 0xFFFBF0), "Deep sea and foam" to intArrayOf(0x064663, 0xD9FFF8), "Lagoon and sand" to intArrayOf(0x0A8FA8, 0xFFF3D6), "Jungle and lime" to intArrayOf(0x0B4A3C, 0xDDF77A), "Plum and peach" to intArrayOf(0x4A1E5C, 0xFFD3B0), "Night and coral" to intArrayOf(0x1B2A5E, 0xFF8F7A), "Cocoa and cream" to intArrayOf(0x4A2C22, 0xFFEFD9))

fun tonePanel(a: MainActivity, p: Panel) {
    val d = a.doc ?: return; p.titleView.text = if (d.selection != null) "Colors of the selection" else "Colors of ${d.activeLayer.name}"
    fun again() = a.refreshPanel("tone") { tonePanel(a, it) }
    p.tabs(Segments(a, listOf("Adjust", "Duochrome"), selected = toneTab) { toneTab = it; duoPick = -1; again() })
    p.actions.addView(IconButton(a, R.drawable.ic_undo, "Back to the original colors", glyph = 19f).apply { setOnClickListener { a.retone(Tone()); again() } }, LinearLayout.LayoutParams(dp(44), dp(44)))
    if (toneTab == 1) return duoPanel(a, p, ::again)
    val t = a.tone; var h = t.hue; var s = t.saturation; var b = t.brightness; var c = t.contrast
    fun go() = a.retone(Tone(h, s, b, c, a.tone.duo))
    fun signed(v: Float) = (v * 100).roundToInt().let { if (it > 0) "+$it" else "$it" }
    /** Zero in the middle is easy to find again. */
    fun near(v: Float, w: Float) = if (abs(v) < w) 0f else v
    p.add(AeroSlider(a, "Hue", -180f, 180f, h) { "${near(it, 4f).roundToInt()}°" }.apply { onChange = { h = near(it, 4f); go() } })
    p.add(AeroSlider(a, "Saturation", -1f, 1f, s) { signed(near(it, .03f)) }.apply { onChange = { s = near(it, .03f); go() } }, 2)
    p.add(AeroSlider(a, "Brightness", -1f, 1f, b) { signed(near(it, .03f)) }.apply { onChange = { b = near(it, .03f); go() } }, 2)
    p.add(AeroSlider(a, "Contrast", -1f, 1f, c) { signed(near(it, .03f)) }.apply { onChange = { c = near(it, .03f); go() } }, 2)
}

/** Everything in two colors. */
private fun duoPanel(a: MainActivity, p: Panel, again: () -> Unit) {
    val now = a.tone.duo; val ink = a.canvas.color and 0xFFFFFF
    fun use(dark: Int, light: Int, balance: Float = a.tone.duo?.balance ?: .5f, hard: Float = a.tone.duo?.hard ?: .25f) { val s = if (a.enhance) a.tones() else 0f to 1f; val t = a.tone; a.retone(Tone(t.hue, t.saturation, t.brightness, t.contrast, Duo(dark, light, s.first, s.second, balance, hard))) }
    val looks = LinearLayout(a); val cell = (a.panelContent - dp(12)) / 7
    for ((n, c) in DUOS + ("The pen color and white" to intArrayOf(ink, 0xFFFFFF))) looks.addView(SkySwatch(a, intArrayOf(c[1] or (0xFF shl 24), c[0] or (0xFF shl 24)), 0, n).apply { isSelected = now != null && now.dark == c[0] && now.light == c[1]; setOnClickListener { duoPick = -1; use(c[0], c[1]); again() } }, LinearLayout.LayoutParams(cell, dp(50)))
    p.add(hscroll(a, looks), 2); if (now == null) { p.add(label(a, "Tap two colors", 14f, false, Aero.INK_SOFT).apply { gravity = Gravity.CENTER }, 8, dp(28)); return }
    val two = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
    for ((i, n) in listOf("Dark", "Light").withIndex()) { two.addView(Orb(a, (if (i == 0) now.dark else now.light) or (0xFF shl 24), n, 15f).apply { glass = true; isSelected = duoPick == i; setOnClickListener { duoPick = if (duoPick == i) -1 else i; again() } }, LinearLayout.LayoutParams(dp(48), dp(46))); two.addView(label(a, n, 14.5f, duoPick == i, Aero.INK), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6) }) }
    two.addView(IconButton(a, R.drawable.ic_mirror, "Swap the two colors", true, 19f).apply { setOnClickListener { use(now.light, now.dark); again() } }, LinearLayout.LayoutParams(dp(44), dp(44))); p.add(two, 4)
    if (duoPick >= 0) { val i = duoPick; val orb = two.getChildAt(i * 2) as Orb; p.add(ColorWheel(a, (if (i == 0) now.dark else now.light) or (0xFF shl 24)) { c, _ -> orb.color = c or (0xFF shl 24); val q = a.tone.duo!!; if (i == 0) use(c and 0xFFFFFF, q.light) else use(q.dark, c and 0xFFFFFF) }, 2); return }
    p.add(row(a, AeroSlider(a, "Balance", .1f, .9f, 1 - now.balance, format = { v -> ((v - .5f) * 250).roundToInt().let { if (abs(it) < 4) "even" else if (it > 0) "+$it" else "$it" } }).apply { onChange = { v -> val q = a.tone.duo!!; use(q.dark, q.light, balance = if (abs(v - .5f) < .016f) .5f else 1 - v) } },
        AeroSlider(a, "Hardness", 0f, 1f, now.hard, format = ::percent).apply { onChange = { v -> val q = a.tone.duo!!; use(q.dark, q.light, hard = v) } }, gap = 20), 4)
    p.add(AeroSwitch(a, "Enhance", "Pale tones are pulled apart until they reach both colors", a.enhance) { a.enhance = it; val q = a.tone.duo!!; use(q.dark, q.light) }, 4)
}

// -------------------------------------------------------------------- color

fun colorPanel(a: MainActivity, p: Panel, target: Int = a.canvas.color, title: String = "Color", apply: (Int, Boolean) -> Unit = { c, f -> a.useColor(c, f) }) {
    p.titleView.text = title
    val before = target
    val paperMode = title != "Color"
    if (!paperMode) p.tabs(Segments(a, listOf("Pen", "App"), selected = 0) { if (it == 1) a.refreshPanel("color") { q -> appColorPanel(a, q) } })
    if (!paperMode) p.actions.addView(IconButton(a, R.drawable.ic_pipette, "Pick from the canvas", glyph = 20f).apply { setOnClickListener { a.closePanel(); if (a.canvas.tool != Tool.PICK) a.pickTool(Tool.PICK) } }, LinearLayout.LayoutParams(dp(44), dp(44)))
    var typing = false
    lateinit var hex: EditText; lateinit var now: Orb
    val wheel = ColorWheel(a, target) { c, f -> now.color = c; if (!typing) hex.setText("%06X".format(c and 0xFFFFFF)); apply(c, f) }
    now = Orb(a, target, "Current color", 15f)
    fun set(c: Int) { wheel.color = c; now.color = c; if (!typing) hex.setText("%06X".format(c and 0xFFFFFF)); apply(c, true) }
    hex = field(a, "%06X".format(target and 0xFFFFFF), "RRGGBB").apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        filters = arrayOf(android.text.InputFilter { src, st, en, _, _, _ -> src.subSequence(st, en).filter { it.isDigit() || it.uppercaseChar() in 'A'..'F' || it == '#' }.toString().replace("#", "").uppercase() }, android.text.InputFilter.LengthFilter(6))
        contentDescription = "Color as hex number"
        addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(e: Editable) { if (!hasFocus() || e.length != 6) return; typing = true; set(Color.parseColor("#$e")); typing = false }
            override fun beforeTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}
            override fun onTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}
        })
    }
    p.add(wheel, if (paperMode) 8 else 0)
    val old = Orb(a, before, "Previous color", 15f).apply { setOnClickListener { set(before) } }
    p.add(row(a, now.size(dp(40), dp(40)), old.size(dp(40), dp(40)), label(a, "#", 16f, true, Aero.INK_SOFT), hex, gap = 6, weights = floatArrayOf(0f, 0f, 0f, 1f)), 10)
    val cell = a.panelContent / 8
    if (a.settings.recent.isNotEmpty()) {
        val r = LinearLayout(a); a.settings.recent.forEach { c -> r.addView(Orb(a, c, "#%06X".format(c and 0xFFFFFF), min(13.5f, cell / Aero.d * .4f)).apply { setOnClickListener { set(c) } }, LinearLayout.LayoutParams(cell, dp(42))) }
        p.add(r, 8)
        p.add(View(a).apply { setBackgroundColor(Aero.t(0xFFB5D9EB.toInt())) }, 4, dp(1))
    }
    for (line in PALETTE.toList().chunked(8)) {
        val r = LinearLayout(a); line.forEach { c -> r.addView(Orb(a, c, "#%06X".format(c and 0xFFFFFF), min(13.5f, cell / Aero.d * .4f)).apply { setOnClickListener { set(c) } }, LinearLayout.LayoutParams(cell, dp(42))) }
        p.add(r, 2)
    }
}

private val PALETTE = longArrayOf(
    0xFF000000, 0xFF2B3640, 0xFF4B5B68, 0xFF8C9BA6, 0xFFB4C0C8, 0xFFD5DEE4, 0xFFF1F5F7, 0xFFFFFFFF,
    0xFF2E1A0F, 0xFF4A2C17, 0xFF6B4226, 0xFF8B5A2B, 0xFFA9714B, 0xFFC68E5F, 0xFFDDB892, 0xFFF0DFC8,
    0xFF2D0A4E, 0xFF4A148C, 0xFF6A1B9A, 0xFF8E24AA, 0xFFAB47BC, 0xFF7E57C2, 0xFFB39DDB, 0xFFE1BEE7,
    0xFFC62828, 0xFFEF5350, 0xFFFF8A65, 0xFFF57C00, 0xFFFFB300, 0xFFFFE04A, 0xFFF48FB1, 0xFFD81B60,
    0xFF0B4FC0, 0xFF1391F0, 0xFF5CCBFF, 0xFFBCEBFF, 0xFF00897B, 0xFF2E7D32, 0xFF7CC832, 0xFFCDEB8B).map { it.toInt() }.toIntArray()

/** The wheel that colors Draw itself. */
fun appColorPanel(a: MainActivity, p: Panel) {
    p.titleView.text = "Color"
    fun reopen() = a.toggle("color") { appColorPanel(a, it) }
    p.tabs(Segments(a, listOf("Pen", "App"), selected = 1) { if (it == 0) a.refreshPanel("color") { q -> colorPanel(a, q) } })
    p.add(ThemeWheel(a) { t, end -> a.wear(t, end) { reopen() } })
    val cell = a.panelContent / 6
    for (line in Theme.NAMED.chunked(6)) {
        val r = LinearLayout(a)
        line.forEach { (n, t) ->
            r.addView(Orb(a, t?.accent ?: 0xFF0E8FE0.toInt(), n, 14f).apply { isSelected = t?.hue == Aero.theme?.hue && t?.depth == Aero.theme?.depth; setOnClickListener { a.wear(t, true) { reopen() } } }, LinearLayout.LayoutParams(cell, dp(46)))
        }
        p.add(r, 4)
    }
}

// -------------------------------------------------------------------- layers

private var blendOpen = false

fun layersPanel(a: MainActivity, p: Panel) {
    val d = a.doc ?: return
    p.titleView.text = "Layers"
    fun again() = a.afterChange()
    fun icon(i: Int, n: String, on: Boolean = true, click: () -> Unit) = IconButton(a, i, n, glyph = 20f).apply { isEnabled = on; if (on) setOnClickListener { click() } }
    p.actions.addView(icon(R.drawable.ic_plus, "Add layer") {
        val l = d.newLayer(); val at = d.above(d.active)
        d.layers.add(at, l); d.active = at; d.history.push(AddLayer(l, at)); again()
    }, LinearLayout.LayoutParams(dp(44), dp(44)))
    p.actions.addView(icon(R.drawable.ic_scenery, "Paint a scenery") { a.openScenery() }, 0, LinearLayout.LayoutParams(dp(44), dp(44)))
    p.actions.addView(icon(R.drawable.ic_gradient, "Add gradient layer") {
        val l = d.newLayer("Gradient"); val at = d.above(d.active); val ink = a.canvas.color or (0xFF shl 24)
        l.fill = Backdrop().apply { spread(a, this); use(intArrayOf(ink, ink and 0xFFFFFF)) }
        d.layers.add(at, l); d.active = at; d.history.push(AddLayer(l, at)); a.canvas.invalidate(); openSky(a, l)
    }, 0, LinearLayout.LayoutParams(dp(44), dp(44)))

    val area = d.contentBounds()?.let { RectF(it) } ?: RectF(0f, 0f, 100f, 100f)
    val side = max(area.width(), area.height()) * 1.06f
    area.set(area.centerX() - side / 2, area.centerY() - side / 2, area.centerX() + side / 2, area.centerY() + side / 2)

    /** A setting of a layer that can be taken back like any stroke. */
    fun <T> set(from: T, to: T, put: (T) -> Unit) { if (from != to) { put(to); d.history.push(Setting(from, to, put)) }; again() }
    fun duplicate(i: Int) {
        val l = d.layers[i]; val n = d.newLayer("${l.name} copy"); n.opacity = l.opacity; n.blend = l.blend; n.clip = l.clip; n.alphaLock = l.alphaLock
        // pixels are never changed in place, so both layers can share the same bitmaps
        for ((k, t) in l.tiles) d.pixels(l, t)?.let { n.setBitmap(k, it) }
        n.fill = l.fill?.copy(); l.holes?.let { o -> val q = d.holesOf(n); for ((k, t) in o.tiles) d.pixels(o, t)?.let { q.setBitmap(k, it) } }
        val at = if (l.clip) i + 1 else d.above(i); d.layers.add(at, n); d.active = at; d.history.push(AddLayer(n, at)); again()
    }
    fun remove(i: Int) {
        val l = d.layers[i]; if (d.layers.size < 2 || l.locked) return
        // what it held stands on its own from now on
        val free = if (l.clip) emptyList() else d.layers.subList(i + 1, d.above(i)).toList(); free.forEach { it.clip = false }
        d.layers.removeAt(i); d.active = i - 1; d.history.push(Group(free.map { f -> Setting(true, false) { f.clip = it } } + RemoveLayer(l, i))); again()
        a.say("Deleted", "Undo") { a.undo() }
    }
    val rows = ArrayList<View>(); val order = d.layers.indices.reversed().toList(); val gap = dp(5)
    val reorder = Reorder(rows, gap) { row, now ->
        val was = d.layers.toList(); val l = was[order[row]]; val held = if (l.clip) emptyList() else was.subList(order[row] + 1, d.above(order[row])).toList(); val on = d.activeLayer
        // a layer takes along what it holds
        val rest = now.map { was[order[it]] }.filter { it !in held }.reversed().toMutableList(); rest.addAll(rest.indexOf(l) + 1, held)
        val put = { x: List<Layer> -> val c = d.activeLayer; d.layers.clear(); d.layers.addAll(x); d.active = x.indexOf(c) }
        if (rest != was) { put(rest); d.active = rest.indexOf(on); d.history.push(Setting(was, rest.toList(), put)) }; again()
    }
    for ((n, i) in order.withIndex()) {
        val l = d.layers[i]; val on = i == d.active; val held = d.baseOf(i) >= 0
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; isClickable = true; setPadding(dp(6), dp(5), dp(2), dp(5))
            background = Gel(if (on) Gel.Kind.PRESSED else Gel.Kind.CLEAR, dp(15f)); contentDescription = l.name + if (on) ", selected" else ""
            setOnClickListener { if (d.active != i) { a.settle(); d.active = i; again() } }
        }
        val th = dp(40); val bmp = Bitmap.createBitmap(th, th, Bitmap.Config.ARGB_8888)
        // a gradient has no end, so its picture shows the stretch where its colors are
        val part = l.fill?.let { f -> val r = max(kotlin.math.hypot(f.x1 - f.x0, f.y1 - f.y0), 1f) * .55f; val mx = if (f.round) f.x0 else (f.x0 + f.x1) / 2; val my = if (f.round) f.y0 else (f.y0 + f.y1) / 2; val q = if (f.round) r * 2 else r; RectF(mx - q, my - q, mx + q, my + q) } ?: area
        Render.layer(d, l, Canvas(bmp), part, th / part.width(), Paint().apply { isFilterBitmap = true })
        val thumb = ImageView(a).apply { setImageBitmap(bmp); background = Checker(dp(5f)); clipToOutline = true; outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(9f)) } }
        val names = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        names.addView(label(a, l.name, 15f, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        fun about() = listOfNotNull(l.blend.label.takeIf { l.blend != Blend.NORMAL }, percent(l.opacity).takeIf { l.opacity < .995f }).joinToString("  ")
        val sub = label(a, about(), 12.5f, color = Aero.t(0xFF35607E.toInt())).apply { visibility = if (text.isEmpty()) View.GONE else View.VISIBLE }
        names.addView(sub, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(2) })
        val top = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        fun mark(icon: Int, what: String, tint: Int = Aero.INK_SOFT) = top.addView(ImageView(a).apply { setImageDrawable(a.getDrawable(icon)!!.mutate().apply { setTint(tint) }); contentDescription = what; scaleType = ImageView.ScaleType.FIT_CENTER }, LinearLayout.LayoutParams(dp(16), dp(16)).apply { rightMargin = dp(5) })
        if (held) mark(R.drawable.ic_clip, "Clipped to the layer below", Aero.AQUA)
        top.addView(thumb, LinearLayout.LayoutParams(th, th)); top.addView(names, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(10) })
        if (on) top.addView(IconButton(a, R.drawable.ic_edit, "Rename layer", glyph = 16f).apply { tint = Aero.INK_SOFT; setOnClickListener { askName(a, l.name) { set(l.name, it) { x -> l.name = x } } } }, LinearLayout.LayoutParams(dp(36), dp(40)))
        else { if (l.keepsShape) mark(R.drawable.ic_alpha, "Transparency locked"); if (l.locked) mark(R.drawable.ic_lock, "Locked", Aero.WARN) }
        top.addView(icon(if (l.visible) R.drawable.ic_eye else R.drawable.ic_eye_off, if (l.visible) "Hide layer" else "Show layer") { set(l.visible, !l.visible) { l.visible = it } }.also { if (!l.visible) it.tint = Aero.INK_SOFT }, LinearLayout.LayoutParams(dp(40), dp(40)))
        val grip = IconButton(a, R.drawable.ic_grip, "Drag to another place", glyph = 19f).apply { tint = Aero.INK_SOFT; isEnabled = d.layers.size > 1 }
        if (d.layers.size > 1) reorder.handle(grip, n)
        top.addView(grip, LinearLayout.LayoutParams(dp(34), dp(40)))
        box.addView(top)
        if (on) {
            var from = l.opacity
            val mix = LinearLayout(a).apply { gravity = Gravity.BOTTOM }
            mix.addView(AeroSlider(a, "Opacity", 0f, 1f, l.opacity, format = ::percent).apply {
                onGrab = { if (it) from = l.opacity }
                onChange = { l.opacity = it; sub.text = about(); sub.visibility = if (sub.text.isEmpty()) View.GONE else View.VISIBLE; a.canvas.invalidate() }
                onRelease = { if (from != l.opacity) { d.history.push(LayerOpacity(l, from, l.opacity)); from = l.opacity } }
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            mix.addView(chip(a, l.blend.label + if (blendOpen) "  ▴" else "  ▾") { blendOpen = !blendOpen; again() }.apply { contentDescription = "Blend mode ${l.blend.label}" }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(34)).apply { leftMargin = dp(14); bottomMargin = dp(3) })
            box.addView(mix, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(4), dp(4), dp(8), 0) })
            if (blendOpen) {
                val line = LinearLayout(a); var chosen: View? = null
                Blend.entries.forEachIndexed { k, m -> val c = chip(a, m.label, l.blend == m) { if (l.blend != m) { d.history.push(LayerBlend(l, l.blend, m)); l.blend = m }; again() }.apply { textSize = 13f }; if (l.blend == m) chosen = c; line.addView(c, LinearLayout.LayoutParams(WRAP_CONTENT, dp(34)).apply { if (k > 0) leftMargin = dp(5) }) }
                val scroll = hscroll(a, line); scroll.post { chosen?.let { scroll.scrollTo(it.left - dp(60), 0) } }
                box.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(4), dp(5), dp(4), dp(3)) })
            }
            val tools = LinearLayout(a); val low = if (i == 0) null else if (l.clip) d.layers[i - 1] else d.layers[d.baseOf(i - 1).let { if (it >= 0) it else i - 1 }]
            listOf(
                if (l.fill != null) icon(R.drawable.ic_gradient, "Change the gradient", !l.locked && l.visible) { openSky(a, l) }
                else icon(R.drawable.ic_transform, "Move, scale, turn and bend this layer", !l.locked && l.visible) { a.closePanel(); a.lift(l, null) },
                icon(R.drawable.ic_clip, if (l.clip) "Show the whole layer again" else "Clip to the layer below", i > 0) { set(l.clip, !l.clip) { l.clip = it }; if (l.clip) a.say("Shows only on what lies below") }.apply { isSelected = l.clip },
                icon(R.drawable.ic_alpha, if (l.alphaLock) "Unlock transparency" else "Lock transparency", l.fill == null) { set(l.alphaLock, !l.alphaLock) { l.alphaLock = it }; if (l.alphaLock) a.say("Paint stays inside what is painted") }.apply { isSelected = l.keepsShape },
                icon(if (l.locked) R.drawable.ic_lock else R.drawable.ic_lock_open, if (l.locked) "Unlock layer" else "Lock layer") { set(l.locked, !l.locked) { l.locked = it } }.apply { isSelected = l.locked },
                icon(R.drawable.ic_adjust, "Colors: hue, saturation, brightness, contrast, duochrome", !l.locked && l.visible) { a.toggle("tone") { tonePanel(a, it) } },
                icon(R.drawable.ic_filter, "Filters and G'MIC", !l.locked && l.visible) { a.toggle("filter") { filterPanel(a, it) } },
                icon(R.drawable.ic_copy, "Duplicate layer") { duplicate(i) },
                icon(R.drawable.ic_merge, "Merge with the layer below", low != null && !l.locked && !low.locked) { Render.merge(d, i, a.canvas.visible())?.let { d.history.push(it) }; again() },
                icon(R.drawable.ic_trash, "Delete layer", d.layers.size > 1 && !l.locked) { remove(i) }
            ).forEach { tools.addView(it, LinearLayout.LayoutParams(0, dp(42), 1f)) }
            box.addView(tools, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { rightMargin = dp(4) })
        }
        val slide = SwipeRow(a, box, R.drawable.ic_copy, R.drawable.ic_trash, d.layers.size > 1 && !l.locked) { right -> if (right) duplicate(i) else remove(i) }
        rows.add(slide)
        p.body.addView(slide, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = if (n == 0) 0 else gap; if (held) leftMargin = dp(16) })
    }
    val paper = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(2), dp(6), dp(2)); background = Gel(Gel.Kind.CLEAR, dp(15f)); isClickable = true; contentDescription = "Paper color" }
    paper.addView(Orb(a, if (d.bare) 0 else d.paper, "Paper color", 14f).apply { isClickable = false; glass = true }, LinearLayout.LayoutParams(dp(38), dp(42)))
    val named = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(label(a, "Paper", 15f, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }); if (d.bare) addView(label(a, "Transparent", 12.5f, color = Aero.t(0xFF35607E.toInt()))) }
    paper.addView(named, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(12) })
    paper.addView(IconButton(a, R.drawable.ic_sky, "Background sky", true, 20f).apply { isSelected = d.sky.on; setOnClickListener { openSky(a, null) } }, LinearLayout.LayoutParams(dp(42), dp(42)).apply { rightMargin = dp(4) })
    paper.addView(IconButton(a, R.drawable.ic_crinkle, "Paper texture", true, 19f).apply { isSelected = d.grain; setOnClickListener { if (!d.grain) set(false, true) { d.grain = it }; paperTab = 1; a.toggle("paper") { paperPanel(a, it) } } }, LinearLayout.LayoutParams(dp(42), dp(42)))
    paper.setOnClickListener { paperTab = 0; a.toggle("paper") { paperPanel(a, it) } }
    p.add(paper, 6)
}

/** Color (0) or texture (1) of the paper. */
private var paperTab = 0

/** What lies under all layers: a color or nothing, and how rough it is. */
fun paperPanel(a: MainActivity, p: Panel) {
    val d = a.doc ?: return; p.titleView.text = "Paper"
    fun again() = a.refreshPanel("paper") { paperPanel(a, it) }
    p.tabs(Segments(a, listOf("Color", "Texture"), selected = paperTab) { paperTab = it; again() })
    fun shown() { d.changed = true; a.canvas.invalidate() }
    if (paperTab == 1) {
        p.add(AeroSwitch(a, "Paper texture", null, d.grain) { d.history.push(Setting(d.grain, it) { x -> d.grain = x }); d.grain = it; shown(); again() })
        if (!d.grain) return
        var was = d.crinkle to d.grainSize; fun put(x: Pair<Float, Float>) { d.crinkle = x.first; d.grainSize = x.second }
        // one step for a whole pull
        p.add(grainSliders(a, d.crinkle, d.grainSize, { on -> val now = d.crinkle to d.grainSize; if (!on && now != was) d.history.push(Setting(was, now, ::put)); was = now }) { c, g -> put(c to g); shown() }, 6)
        return
    }
    p.add(AeroSwitch(a, "Transparent", "Nothing lies behind the layers", d.bare) {
        val sky = d.sky.on; d.history.push(Group(listOf(Setting(d.clear, it) { x -> d.clear = x }, Setting(sky, sky && !it) { x -> d.sky.on = x })))
        d.clear = it; if (it) d.sky.on = false; shown(); again()
    })
    if (d.bare) return
    var was = d.paper
    colorPanel(a, p, d.paper, "Paper") { c, end ->
        d.paper = c or (0xFF shl 24); shown()
        if (end && was != d.paper) { d.history.push(Setting(was, d.paper) { x -> d.paper = x }); was = d.paper }
    }
}

/** Which color of the sky is being changed, or -1. */
var skyColor = -1

/** The gradient as it was after the last step that can be undone. */
private var skyWas: Pair<Backdrop, String>? = null
fun skySeen(s: Backdrop?) { skyWas = s?.let { it to it.toJson().toString() } }

/** Makes one undo step of whatever was done to the gradient since the last one. */
fun skyChanged(a: MainActivity) {
    val (s, was) = skyWas ?: return; val now = s.toJson().toString(); a.doc?.changed = true
    if (now != was) { a.doc?.history?.push(Recolor(s, was, now)); skyWas = s to now }
}

/** Lays a gradient over the free part of the screen, from top to bottom. */
private fun spread(a: MainActivity, s: Backdrop) {
    val d = a.doc ?: return
    a.canvas.let { c -> val x = c.width / 2f; s.x0 = c.toX(x, c.height * .10f); s.y0 = c.toY(x, c.height * .10f); s.x1 = c.toX(x, c.height * .55f); s.y1 = c.toY(x, c.height * .55f); s.shore = if (d.symmetry.level.isNaN()) s.y1 else d.symmetry.level }
}

/** Opens the gradient of [l], or the one behind everything. */
fun openSky(a: MainActivity, l: Layer?) {
    skyColor = -1; skySeen(null); a.closePanel(); a.canvas.skyLayer = l; a.toggle("sky") { a.canvas.skyLayer = l; skyPanel(a, it) }
}

/** A gradient, behind everything or on a layer. Its colors and direction are pulled about on the canvas while this is open. */
fun skyPanel(a: MainActivity, p: Panel) {
    val d = a.doc ?: return; val l = a.canvas.skyLayer; val s = l?.fill ?: d.sky; p.titleView.text = if (l != null) "Gradient" else "Sky"
    if (skyWas?.first !== s) skySeen(s)
    fun again() { skyChanged(a); a.canvas.invalidate(); a.refreshPanel("sky") { skyPanel(a, it) } }
    if (skyColor >= s.colors.size) skyColor = -1
    a.canvas.skyStop = skyColor
    fun tool(i: Int, n: String, on: Boolean = false, f: () -> Unit) = p.actions.addView(IconButton(a, i, n, glyph = 20f).apply { isSelected = on; setOnClickListener { f() } }, LinearLayout.LayoutParams(dp(44), dp(44)))
    if (s.on) {
        if (l != null) tool(R.drawable.ic_paintbrush, "Turn into paint") { d.history.push(Render.bake(d, l, a.canvas.visible())); a.closePanel(); a.canvas.invalidate(); a.toggle("layers") { layersPanel(a, it) } }
        tool(R.drawable.ic_sun, "Round, like a glow", s.round) { s.round = !s.round; again() }
        tool(R.drawable.ic_reflect, "Water below", s.water) { s.water = !s.water; if (s.water) { val c = a.canvas; if (!d.symmetry.level.isNaN()) s.shore = d.symmetry.level else { val y = c.toY(c.width / 2f, c.height * .5f); if (s.shore !in c.toY(0f, 0f)..c.toY(0f, c.height * .62f)) s.shore = y } }; again() }
        tool(R.drawable.ic_fit, "Fit to view") { spread(a, s); again() }
    }
    val r = LinearLayout(a); val cell = a.panelContent / 9
    if (l == null) r.addView(SkySwatch(a, null, if (d.clear) 0xFFE1E7EB.toInt() else d.paper, "No sky").apply { isSelected = !s.on; setOnClickListener { s.on = false; skyColor = -1; again() } }, LinearLayout.LayoutParams(cell, dp(58)))
    val ink = a.canvas.color or (0xFF shl 24)
    for ((n, look) in (if (l != null) listOf("Fading" to intArrayOf(ink, ink and 0xFFFFFF)) else emptyList()) + Backdrop.LOOKS)
        r.addView(SkySwatch(a, look, 0, n).apply { isSelected = s.looksLike(look); setOnClickListener { if (s.colors.isEmpty()) spread(a, s); s.use(look); skyColor = -1; again() } }, LinearLayout.LayoutParams(cell, dp(58)))
    p.add(r)
    if (!s.on) return
    val stops = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
    s.colors.forEachIndexed { i, c -> stops.addView(Orb(a, c, "Color ${i + 1}", 14f).apply { glass = true; isSelected = i == skyColor; setOnClickListener { skyColor = if (skyColor == i) -1 else i; again() } }, LinearLayout.LayoutParams(0, dp(46), 1f)) }
    stops.addView(IconButton(a, R.drawable.ic_plus, "Add a color", true, 18f).apply { isEnabled = s.colors.size < 7; setOnClickListener { skyColor = s.add(); again() } }, LinearLayout.LayoutParams(dp(42), dp(42)))
    if (skyColor >= 0 && s.colors.size > 2) stops.addView(IconButton(a, R.drawable.ic_trash, "Remove this color", true, 18f).apply { setOnClickListener { s.remove(skyColor); skyColor = -1; again() } }, LinearLayout.LayoutParams(dp(42), dp(42)).apply { leftMargin = dp(4) })
    p.add(stops, 6)
    if (skyColor >= 0) {
        val i = skyColor; val orb = stops.getChildAt(i) as Orb
        fun set(c: Int, done: Boolean) { s.colors[i] = c; orb.color = c; a.canvas.invalidate(); if (done) skyChanged(a) }
        if (l != null) p.add(AeroSlider(a, "Opacity", 0f, 1f, (s.colors[i] ushr 24) / 255f, format = ::percent).apply { onChange = { v -> set((s.colors[i] and 0xFFFFFF) or ((v * 255).roundToInt() shl 24), false) }; onRelease = { skyChanged(a) } }, 6)
        p.add(ColorWheel(a, s.colors[i] or (0xFF shl 24)) { c, end -> set((c and 0xFFFFFF) or (s.colors[i] and (0xFF shl 24)), end) }, 4)
    }
}

fun askName(a: MainActivity, value: String, inGallery: Boolean = false, done: (String) -> Unit) {
    val make = { p: Panel ->
        val f = field(a, value, "")
        val ok = { val s = f.text.toString().trim(); a.closeSheet(); if (s.isNotEmpty()) done(s) }
        f.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { ok(); true } else false }
        p.add(f); p.add(gelButton(a, "Save", Gel.Kind.LEAF, R.drawable.ic_check) { ok() }, 12); a.showKeyboard(f)
    }
    if (inGallery) a.gallerySheet("Name", make) else a.openSheet("Name", make = make)
}

// -------------------------------------------------------------------- smoother

fun smoothPanel(a: MainActivity, p: Panel) {
    val s = a.canvas.smoother
    p.titleView.text = "Smoother"
    val view = SmoothPreview(a, s)
    p.add(Segments(a, listOf("Average", "Inertia", "String"), selected = s.mode.ordinal) { s.mode = Smoother.Mode.entries[it]; a.settings.smoothMode = s.mode; view.invalidate() })
    p.add(AeroSlider(a, "Strength", 0f, 1f, s.strength) { if (it < .005f) "off" else percent(it) }.apply { onChange = { s.strength = it; a.settings.smooth = it; view.invalidate() } }, 12)
    p.add(view, 8)
    p.add(AeroSwitch(a, "Shape recognition", "Hold the pen still to get a clean shape", a.settings.straighten) { a.settings.straighten = it; a.canvas.straightens = it }, 6)
}

// -------------------------------------------------------------------- perspective

/** Which of the guides is open: vanishing points, mirror, or mannequin. */
var guide = 0
internal const val POSE = 3; internal const val FACE = 4; internal const val EFFECTS = 5

/** The pages behind the button for perspective. The filters have a panel of their own, which looks like one more page. */
internal fun guideTabs(a: MainActivity, now: Int): View = Segments(a, listOf("Perspective", "Mirror", "Spiral", "Pose", "Face", "Filters and G'MIC"), listOf(R.drawable.ic_perspective, R.drawable.ic_mirror, R.drawable.ic_spiral, R.drawable.ic_pose, R.drawable.ic_face, R.drawable.ic_filter), now) {
    guide = it; swirl = -1
    if (it == now) {} else if (it == EFFECTS || now == EFFECTS) a.openGuides(true)
    else { a.canvas.editPoints = it < POSE; a.canvas.editPose = it == POSE; a.canvas.editFace = it == FACE; a.refreshPanel("perspective") { q -> guidesPanel(a, q) } }
}

fun guidesPanel(a: MainActivity, p: Panel) {
    if (guide > FACE) guide = 0; p.tabs(guideTabs(a, guide))
    when (guide) { 0 -> perspectivePanel(a, p); 1 -> mirrorPanel(a, p); 2 -> spiralPanel(a, p); POSE -> posePanel(a, p); else -> facePanel(a, p) }
}

private var poseScroll = 0
/** Which figures can be chosen from: woman or man that can be moved, or pictures of a whole figure or of its upper body. */
private var poseKind = 0
/** Poses to choose from, or how it is turned and holds its hands, or its build. */
private var posePart = 0

private fun posePanel(a: MainActivity, p: Panel) {
    val d = a.doc ?: return; val q = d.pose; Poses.load(a); val doll = q.doll; val solid = q.on && q.solid
    if (solid && poseKind < 2) poseKind = if (doll.male) 1 else 0
    fun changed() { d.changed = true; a.soon(); a.canvas.invalidate() }
    fun again() { changed(); a.refreshPanel("perspective") { guidesPanel(a, it) } }
    /** Changes the movable figure in a way that can be undone. */
    fun move(f: () -> Unit) { val s = q.state; f(); if (q.state != s) q.remember(s); changed(); a.onFigure() }
    fun tool(i: Int, n: String, f: () -> Unit) = p.actions.addView(IconButton(a, i, n, glyph = 20f).apply { setOnClickListener { f() } }, LinearLayout.LayoutParams(dp(44), dp(44)))
    if (q.on) {
        tool(R.drawable.ic_mirror, "Flip") { if (solid) move { doll.mirror() } else { q.flip = !q.flip; changed() } }
        tool(R.drawable.ic_layers, "Make it a layer") { a.stampPose(); again() }
        tool(R.drawable.ic_trash, "Remove") { q.on = false; again() }
    }
    val movable = poseKind < 2; if (posePart == 2 && !(solid && movable) || !q.on) posePart = 0
    val kinds = Segments(a, listOf("Woman", "Man", "Whole figure", "Upper body"), listOf(R.drawable.ic_woman, R.drawable.ic_man, R.drawable.ic_pose, R.drawable.ic_bust), poseKind) {
        if (it != poseKind) poseScroll = 0
        poseKind = it; if (solid && it < 2) move { doll.become(it == 1) } else again()
    }
    // who, and beside it what about them
    val parts = if (!q.on || solid != movable) null else if (movable) Segments(a, listOf("Poses", "Hands and turning", "Build"), listOf(R.drawable.ic_pose, R.drawable.ic_hand, R.drawable.ic_tune), posePart) { posePart = it; again() }
        else Segments(a, listOf("Poses", "View and opacity"), listOf(R.drawable.ic_pose, R.drawable.ic_tune), min(posePart, 1)) { posePart = it; again() }
    if (parts != null) p.add(row(a, kinds, parts, gap = 6, weights = floatArrayOf(4f, if (movable) 3f else 2f))) else p.add(kinds)
    if (parts != null && movable && posePart == 2) {
        doll.ready(a); var before = ""
        fun build(n: String, value: Float, put: Build.(Float) -> Build) = AeroSlider(a, n, -1f, 1f, value) { "" }.also { s ->
            s.onGrab = { on -> if (on) before = q.state }
            s.onChange = { v -> val w = if (abs(v) < .07f) 0f else v; if (w == 0f) s.value = 0f; q.reshape(doll.build.put(w), d.view.angle); changed() }
            s.onRelease = { if (before.isNotEmpty() && q.state != before) { q.remember(before); a.onFigure() }; before = "" }
        }
        val b = doll.build
        p.add(row(a, build("Height", b.height) { copy(height = it) }, build("Legs", b.legs) { copy(legs = it) }, build("Head", b.head) { copy(head = it) }, gap = 14), 4)
        p.add(row(a, build("Fat", b.fat) { copy(fat = it) }, build("Muscle", b.muscle) { copy(muscle = it) }, gap = 14)); return
    }
    fun opacity() = AeroSlider(a, "Opacity", .1f, 1f, q.strength, format = ::percent).apply { onChange = { q.strength = it; changed() } }
    if (parts != null && movable && posePart == 1) {
        doll.ready(a); val g = a.canvas.figure.grip; val side = if (g?.hand == true) (if (g.left) 0 else 1) else -1; val now = if (side >= 0) doll.hands[side] else if (doll.hands[0] == doll.hands[1]) doll.hands[0] else -1
        p.add(Segments(a, listOf("Relaxed", "Flat", "Fist", "Pointing"), listOf(R.drawable.ic_grab, R.drawable.ic_hand, R.drawable.ic_fist, R.drawable.ic_pointer), now) { h -> move { for (i in 0..1) if (side < 0 || side == i) doll.shape(i, h) } }, 6)
        // turns the part that was touched last around itself, or else the whole figure
        var from = 0f; var before = ""
        val turn = AeroSlider(a, "Turn", -1f, 1f, 0f) { "" }
        turn.onGrab = { on -> if (on) { from = 0f; before = q.state } }
        turn.onChange = { v -> val by = (v - from) * Math.PI.toFloat(); from = v; if (g != null) doll.twist(g, by) else doll.orbit(by, 0f); changed() }
        turn.onRelease = { turn.value = 0f; from = 0f; if (g != null && before.isNotEmpty() && q.state != before) { q.remember(before); a.onFigure() }; before = "" }
        p.add(row(a, turn, opacity(), gap = 20), 2); return
    } else if (parts != null && !movable && posePart == 1) {
        val seen = Segments(a, Poses.VIEWS, selected = q.view) { if (Poses.has(q.id, it)) { q.view = it; again() } }
        for (v in 0 until 5) if (!Poses.has(q.id, v)) seen.getChildAt(v).apply { isEnabled = false; alpha = .3f }
        p.add(seen, 6); p.add(opacity(), 2); return
    }
    /** It first stands in the free space above this panel, or on a wide screen beside it. */
    fun place(tall: Float) {
        val c = a.canvas; val side = (c.width - dp(480)) / 2f; val wide = side > dp(230); val x = if (wide) side * .56f else c.width / 2f; val y = c.height * (if (wide) .5f else .24f)
        q.cx = c.toX(x, y); q.cy = c.toY(x, y); q.scale = c.height * (if (wide) .62f else tall) / c.zoom / q.h; q.wide = 1f; q.tall = 1f; q.angle = -d.view.angle; q.flip = false
    }
    val cw = dp(54); val ch = dp(70); val grid = LinearLayout(a); val rows = 1
    fun chips(which: List<Int>, make: (Int) -> View) = which.chunked(rows).forEach { few ->
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        for (i in few) col.addView(make(i), LinearLayout.LayoutParams(cw, ch).apply { rightMargin = dp(5); bottomMargin = dp(5) })
        grid.addView(col)
    }
    if (poseKind < 2) { Dolls.load(a); val male = poseKind == 1
        chips(Dolls.stances[0].indices.toList()) { i -> DollChip(a, male, i).apply { isSelected = solid && doll.stance == i; setOnClickListener {
            if (!q.on) place(.31f)
            if (solid) move { doll.take(i) } else { doll.male = male; doll.take(i); q.solid = true; q.on = true; q.wide = 1f; q.tall = 1f; again() }
        } } }
    } else chips((0 until Poses.count).filter { Poses.bust(it) == (poseKind == 3) }) { i -> PoseChip(a, i).apply { isSelected = q.on && !q.solid && q.id == i; setOnClickListener { if (!q.on) place(.29f); q.take(i); again() } } }
    val s = android.widget.HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; isHorizontalFadingEdgeEnabled = true; setFadingEdgeLength(dp(16)); addView(grid); setOnScrollChangeListener { _, x, _, _, _ -> poseScroll = x } }
    val at = poseScroll; s.post { s.scrollTo(at, 0) }
    p.add(s, 6, (ch + dp(5)) * rows)
}

private fun mirrorPanel(a: MainActivity, p: Panel) {
    val d = a.doc ?: return; val g = d.symmetry
    fun changed() { d.changed = true; a.canvas.invalidate() }
    fun again() = a.refreshPanel("perspective") { guidesPanel(a, it) }
    if (g.on) p.actions.addView(IconButton(a, R.drawable.ic_fit, "Center", glyph = 20f).apply { setOnClickListener { g.x = d.view.cx; g.y = d.view.cy; changed() } }, LinearLayout.LayoutParams(dp(44), dp(44)))
    p.add(Segments(a, listOf("Off", "Mirror", "Four quarters", "Kaleidoscope", "Water"), listOf(R.drawable.ic_close, R.drawable.ic_mirror, R.drawable.ic_quarters, R.drawable.ic_flower, R.drawable.ic_reflect), g.mode.ordinal) {
        // the center starts in the free space above this panel
        if (!g.on) { g.x = a.canvas.toX(a.canvas.width / 2f, a.canvas.height * .36f); g.y = a.canvas.toY(a.canvas.width / 2f, a.canvas.height * .36f) }
        g.mode = Symmetry.Mode.entries[it]; changed(); again()
    })
    if (g.mode == Symmetry.Mode.KALEIDOSCOPE) {
        p.add(AeroSlider(a, "Sectors", 2f, 24f, g.sectors.toFloat()) { "${it.roundToInt()}" }.apply { onChange = { g.sectors = it.roundToInt(); changed() } }, 10)
        p.add(AeroSwitch(a, "Mirrored", null, g.mirrored) { g.mirrored = it; changed() }, 4)
    }
}

/** Which of the two colors of the spiral is being chosen, -1 for none. */
private var swirl = -1

private fun spiralPanel(a: MainActivity, p: Panel) {
    val d = a.doc ?: return; val g = d.spiral; val look = SpiralView(a, g)
    fun changed() { d.changed = true; look.invalidate(); a.canvas.invalidate() }
    fun again() { changed(); a.refreshPanel("perspective") { guidesPanel(a, it) } }
    fun tool(i: Int, n: String, f: () -> Unit) = p.actions.addView(IconButton(a, i, n, glyph = 20f).apply { setOnClickListener { f() } }, LinearLayout.LayoutParams(dp(44), dp(44)))
    /** Where the copies wander to starts in the free space above this panel. */
    fun aim() { g.x = a.canvas.toX(a.canvas.width / 2f, a.canvas.height * .22f); g.y = a.canvas.toY(a.canvas.width / 2f, a.canvas.height * .22f) }
    if (g.on && g.aims) tool(R.drawable.ic_fit, "Bring the point back into view") { aim(); changed() }
    tool(R.drawable.ic_dice, "Surprise me") { g.surprise(java.util.Random()); swirl = -1; again() }
    p.add(Segments(a, listOf("Off", "Freehand", "Rectangle", "Polygon", "Star", "Circle"), listOf(R.drawable.ic_close, R.drawable.ic_signature, R.drawable.ic_sp_square, R.drawable.ic_sp_hexagon, R.drawable.ic_triangle, R.drawable.ic_sp_circle), g.form.ordinal) { g.form = Spiral.Form.entries[it]; again() })
    if (!g.on) return
    if (swirl < 0) p.pin(look, dp(92))
    val two = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }; val orbs = arrayOfNulls<Orb>(2)
    for ((i, n) in listOf("First", "Last").withIndex()) { orbs[i] = Orb(a, if (i == 0) g.first else g.end, "$n color", 15f).apply { glass = true; isSelected = swirl == i; setOnClickListener { swirl = if (swirl == i) -1 else i; again() } }; two.addView(orbs[i], LinearLayout.LayoutParams(dp(46), dp(46))); two.addView(label(a, n, 14.5f, swirl == i, Aero.INK), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(2); rightMargin = dp(8) }) }
    two.addView(IconButton(a, R.drawable.ic_mirror, "Swap the two colors", true, 19f).apply { setOnClickListener { val c = g.first; g.first = g.end; g.end = c; again() } }, LinearLayout.LayoutParams(dp(42), dp(44)))
    two.addView(Segments(a, listOf("Lines", "Areas", "Both"), selected = g.look.ordinal) { g.look = Spiral.Look.entries[it]; changed() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(4) }); p.add(two, 4)
    if (swirl >= 0) { val i = swirl; p.add(ColorWheel(a, if (i == 0) g.first else g.end) { c, _ -> val q = c or (0xFF shl 24); orbs[i]!!.color = q; if (i == 0) g.first = q else g.end = q; changed() }, 2); return }
    fun slider(n: String, lo: Float, hi: Float, v: Float, show: (Float) -> String, set: (Float) -> Unit) = AeroSlider(a, n, lo, hi, v, format = show).apply { onChange = { set(it); changed() } }
    fun degrees(v: Float) = (v * 2).roundToInt() / 2f
    fun small(v: Float) = Math.round(v * 200) / 200f
    p.add(Segments(a, listOf("Corners slide", "Turn and shrink"), selected = g.way.ordinal xor 1) { g.way = Spiral.Way.entries[it xor 1]; again() }, 4)
    val copies = slider("Copies", 1f, Spiral.MOST.toFloat(), g.copies.toFloat(), { "${it.roundToInt()}" }) { g.copies = it.roundToInt() }
    val all = arrayListOf<View>(copies)
    if (g.form == Spiral.Form.POLYGON || g.form == Spiral.Form.STAR) all.add(slider("Corners", 3f, 12f, g.corners.toFloat(), { "${it.roundToInt()}" }) { g.corners = it.roundToInt() })
    if (g.way == Spiral.Way.SLIDE) all.add(slider("Slide", -.5f, .5f, g.step, { "${(small(it) * 1000).roundToInt() / 10f}%" }) { g.step = small(it) })
    else { all.add(slider("Turn", -45f, 45f, g.turn, { "${degrees(it)}°" }) { g.turn = degrees(it) }); all.add(slider("Last copy", .02f, 1.5f, g.last, ::percent) { g.last = if (abs(it - 1) < .02f) 1f else it }) }
    if (g.figure && g.form != Spiral.Form.CIRCLE) all.add(slider("Round corners", 0f, 1f, g.round, ::percent) { g.round = it })
    for (two in all.chunked(2)) p.add(if (two.size == 2) row(a, two[0], two[1], gap = 20) else two[0], 4)
    p.add(row(a, slider("Blur start", 0f, Spiral.SOFT, g.blur, { "${it.roundToInt()} px" }) { g.blur = it.roundToInt().toFloat() }, slider("Blur end", 0f, Spiral.SOFT, g.blurEnd, { "${it.roundToInt()} px" }) { g.blurEnd = it.roundToInt().toFloat() }, gap = 20), 4)
    p.add(row(a, AeroSwitch(a, "Join corners", null, g.join) { g.join = it; changed() }, AeroSwitch(a, "Get thinner", null, g.thin) { g.thin = it; changed() }, gap = 20), 2)
    p.add(AeroSwitch(a, "Wander to a point", null, g.aims) { g.aims = it; if (it) aim(); again() }, 0)
}

private fun perspectivePanel(a: MainActivity, p: Panel) {
    val d = a.doc ?: return; val g = d.perspective
    fun again() = a.refreshPanel("perspective") { guidesPanel(a, it) }
    fun lay(n: Int, fresh: Boolean = false) { val v = d.view; val w = a.canvas.width / v.zoom; val h = a.canvas.height / v.zoom; if (fresh) g.layout(n, v.cx, v.cy, w, h) else g.use(n, v.cx, v.cy, w, h); d.changed = true; a.canvas.invalidate() }
    p.add(Segments(a, listOf("Off", "1", "2", "3"), selected = g.count) { if (it != g.count) lay(it); again() })
    if (g.count == 0) return
    p.actions.addView(IconButton(a, R.drawable.ic_fit, "Bring the points back into view", glyph = 20f).apply { setOnClickListener { lay(g.count, true) } }, LinearLayout.LayoutParams(dp(44), dp(44)))
    p.add(AeroSwitch(a, "Snap", null, g.snap) { g.snap = it; d.changed = true }, 6)
    p.add(AeroSlider(a, "Density", 0f, 1f, g.spacing, format = ::percent).apply { onChange = { g.spacing = it; a.canvas.invalidate() } }, 6)
    p.add(AeroSlider(a, "Opacity", 0f, 1f, g.strength, format = ::percent).apply { onChange = { g.strength = it; a.canvas.invalidate() } }, 4)
}

// -------------------------------------------------------------------- text

fun textSheet(a: MainActivity, old: String?, done: (String) -> Unit) = a.openSheet("Text") { p ->
    val s = a.settings.text
    val box = field(a, old ?: "", "").apply {
        isSingleLine = false; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        minLines = 2; maxLines = 5; textSize = 20f; gravity = Gravity.TOP; setSelectAllOnFocus(false); setSelection(text.length)
    }
    fun style() {
        box.typeface = android.graphics.Typeface.create(a.faces[s.font.coerceIn(a.faces.indices)], (if (s.bold) 1 else 0) or (if (s.italic) 2 else 0))
        box.gravity = Gravity.TOP or when (s.align) { 1 -> Gravity.CENTER_HORIZONTAL; 2 -> Gravity.END; else -> Gravity.START }
    }
    style()
    p.add(box)
    val fonts = LinearLayout(a).apply { isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL }; val side = hscroll(a, fonts); var throwAway: View? = null
    fun fill() {
        fonts.removeAllViews()
        fonts.addView(IconButton(a, R.drawable.ic_font_add, "Load fonts (ttf, otf, zip)", true, 20f).apply { setOnClickListener { a.pickFonts() } }, LinearLayout.LayoutParams(dp(46), dp(40)))
        // the latest of one's own come first
        val own = a.fonts.all; val first = a.faces.size - own.size; var chosen: View? = null
        for (i in own.indices.reversed()) fonts.addView(chip(a, own[i].name, s.font == first + i) { s.font = first + i; fill(); style() }.apply { typeface = own[i].face; textSize = 17f; maxLines = 1; maxWidth = dp(190); ellipsize = android.text.TextUtils.TruncateAt.END; contentDescription = own[i].name; tooltipText = own[i].name; if (s.font == first + i) chosen = this }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(38)).apply { leftMargin = dp(6) })
        listOf("Clean", "Serif", "Typewriter", "Casual", "Script", "Narrow").forEachIndexed { i, n ->
            fonts.addView(chip(a, "Aa", s.font == i) { s.font = i; fill(); style() }.apply { typeface = a.faces[i]; textSize = 17f; contentDescription = n; tooltipText = n; if (s.font == i) chosen = this }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(38)).apply { leftMargin = dp(6) })
        }
        throwAway?.visibility = if (s.font >= first) View.VISIBLE else View.GONE
        side.post { chosen?.let { if (it.left < side.scrollX || it.right > side.scrollX + side.width) side.scrollTo(it.left - dp(52), 0) } }
    }
    p.add(side, 10)
    val bold = IconButton(a, R.drawable.ic_bold, "Bold", true, 19f).apply { isSelected = s.bold; setOnClickListener { s.bold = !s.bold; isSelected = s.bold; style() } }
    val ital = IconButton(a, R.drawable.ic_italic, "Italic", true, 19f).apply { isSelected = s.italic; setOnClickListener { s.italic = !s.italic; isSelected = s.italic; style() } }
    val al = Segments(a, listOf("Left", "Center", "Right"), listOf(R.drawable.ic_align_left, R.drawable.ic_align_center, R.drawable.ic_align_right), s.align) { s.align = it; style() }
    throwAway = IconButton(a, R.drawable.ic_trash, "Remove this font", true, 19f).apply { setOnClickListener { a.fonts.all.getOrNull(s.font - (a.faces.size - a.fonts.all.size))?.let { a.removeFont(it) } } }
    p.add(row(a, bold.size(dp(46), dp(46)), ital.size(dp(46), dp(46)), al, throwAway!!.size(dp(46), dp(46)), gap = 6, weights = floatArrayOf(0f, 0f, 1f, 0f)), 10)
    fill(); a.onFonts = { fill(); style() }
    p.add(gelButton(a, "Done", Gel.Kind.LEAF, R.drawable.ic_check) { val t = box.text.toString().trimEnd(); if (!t.isBlank()) { a.closeSheet(); done(t) } }, 12)
    a.showKeyboard(box)
}

// -------------------------------------------------------------------- export

fun exportPanel(a: MainActivity, p: Panel) {
    val c = a.canvas
    var kind = a.settings.exportKind; var quality = 95; var clear = a.doc?.bare == true; var scale = 1f; var custom = false; var quiet = false
    val wide = field(a, "", "Width", true).apply { contentDescription = "Width in pixels"; gravity = Gravity.CENTER }
    val high = field(a, "", "Height", true).apply { contentDescription = "Height in pixels"; gravity = Gravity.CENTER }
    val sizes = LinearLayout(a); val extra = FrameLayout(a)
    val limit = 16000f

    fun sync() {
        val r = c.frame ?: return
        if (custom) wide.text.toString().toFloatOrNull()?.let { if (it > 0) scale = it / r.width() }
        scale = min(scale, limit / max(r.width(), r.height()))
        quiet = true
        if (!custom || !wide.hasFocus()) wide.setText((r.width() * scale).roundToInt().coerceAtLeast(1).toString())
        if (!custom || !high.hasFocus()) high.setText((r.height() * scale).roundToInt().coerceAtLeast(1).toString())
        quiet = false
    }
    fun chips() {
        sizes.removeAllViews()
        listOf(.5f to "½×", 1f to "1×", 2f to "2×", 4f to "4×").forEachIndexed { i, (v, n) ->
            sizes.addView(chip(a, n, !custom && scale == v) { custom = false; scale = v; wide.clearFocus(); high.clearFocus(); sync(); chips() }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { if (i > 0) leftMargin = dp(6) })
        }
    }
    fun watch(f: EditText, isWide: Boolean) = f.addTextChangedListener(object : TextWatcher {
        override fun afterTextChanged(e: Editable) {
            if (quiet) return
            val v = e.toString().toFloatOrNull() ?: return; val r = c.frame ?: return
            if (v <= 0) return
            custom = true; scale = min(v / (if (isWide) r.width() else r.height()), limit / max(r.width(), r.height()))
            quiet = true; (if (isWide) high else wide).setText(((if (isWide) r.height() else r.width()) * scale).roundToInt().coerceAtLeast(1).toString()); quiet = false
            chips()
        }
        override fun beforeTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}
        override fun onTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}
    })
    watch(wide, true); watch(high, false)
    fun options() {
        extra.removeAllViews()
        extra.addView(if (kind == 2) label(a, "With all layers, blend modes and clipping", 14f, color = Aero.INK_SOFT).apply { gravity = Gravity.CENTER_VERTICAL } else if (kind == 1) AeroSwitch(a, "Transparent", null, clear) { clear = it }
        else AeroSlider(a, "Quality", 40f, 100f, quality.toFloat()) { "${it.roundToInt()}" }.apply { onChange = { quality = it.roundToInt() } }, FrameLayout.LayoutParams(MATCH_PARENT, dp(54)))
    }
    val shapes = LinearLayout(a)
    fun ratios() {
        shapes.removeAllViews()
        listOf(0f to "Free", 1f to "1:1", 4 / 3f to "4:3", 3 / 4f to "3:4", 16 / 9f to "16:9", 9 / 16f to "9:16", 210 / 297f to "A4", 297 / 210f to "A4 ↔").forEachIndexed { i, (v, n) ->
            shapes.addView(chip(a, n, c.frameRatio == v) {
                c.frameRatio = v
                c.frame?.let { r -> if (v > 0f) { val area = r.width() * r.height(); val w = kotlin.math.sqrt(area * v); val h = w / v; r.set(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2) } }
                ratios(); sync(); a.frameIntoView(); c.invalidate()
            }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(36)).apply { if (i > 0) leftMargin = dp(6) })
        }
    }
    fun save(share: Boolean) {
        val w = wide.text.toString().toIntOrNull() ?: 0; val h = high.text.toString().toIntOrNull() ?: 0
        if (w < 1 || h < 1) return
        if (kind == 2) a.exportPsd(w.coerceAtMost(limit.toInt()), h.coerceAtMost(limit.toInt()), share)
        else a.export(w.coerceAtMost(limit.toInt()), h.coerceAtMost(limit.toInt()), kind == 1, quality, clear, share)
    }
    p.actions.addView(IconButton(a, R.drawable.ic_fit, "Frame the whole drawing", glyph = 20f).apply { setOnClickListener { a.doc?.contentBounds()?.let { b -> val r = RectF(b); val m = max(r.width(), r.height()) * .03f + 4f; r.inset(-m, -m); c.frameRatio = 0f; c.frame = r; ratios(); sync(); a.frameIntoView() } } }, LinearLayout.LayoutParams(dp(44), dp(44)))
    p.add(Segments(a, listOf("JPG", "PNG", "PSD"), selected = kind) { kind = it; a.settings.exportKind = it; options() })
    p.add(hscroll(a, shapes), 10)
    p.add(row(a, wide, label(a, "×", 17f, true, Aero.INK_SOFT), high, label(a, "px", 14f, true, Aero.INK_SOFT), gap = 8, weights = floatArrayOf(1f, 0f, 1f, 0f)), 10)
    p.add(sizes, 8)
    p.add(extra, 8)
    p.add(row(a, gelButton(a, if (WINDOWS) "Save and show" else "Share", Gel.Kind.CLEAR, if (WINDOWS) R.drawable.ic_folder else R.drawable.ic_share) { save(true) }, gelButton(a, "Save", Gel.Kind.LEAF, R.drawable.ic_download) { save(false) }, gap = 10), 10)
    ratios(); options(); sync(); chips()
    a.frameChanged = { sync() }
}

// -------------------------------------------------------------------- gallery

fun galleryView(a: MainActivity): View {
    val holder = FrameLayout(a).apply { background = Sky(); isClickable = true }
    val page = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    val head = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(18), dp(14), dp(12)) }
    head.addView(label(a, "Gallery", 26f, true, -1).apply { setShadowLayer(dp(3f), 0f, dp(1f), Aero.t(0x990A4C80.toInt())) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    head.addView(gelButton(a, "New drawing", Gel.Kind.LEAF, R.drawable.ic_plus) { a.closeGallery(); a.fresh() }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(46)))
    page.addView(head)
    val grid = Flow(a, dp(12))
    val total = a.resources.displayMetrics.widthPixels - dp(32)
    val cols = max(2, total / dp(190)); val w = (total - dp(12) * (cols - 1)) / cols
    for (x in a.storage.list()) {
        val card = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; background = Glass(dp(20f)); Aero.shadow(this, 6f); isClickable = true; isFocusable = true; contentDescription = "Open ${x.name}"; setPadding(dp(8), dp(8), dp(8), dp(4)); setOnClickListener { a.open(x.id) } }
        card.addView(ImageView(a).apply {
            BitmapFactory.decodeFile(x.thumb.path)?.let { setImageBitmap(it) }; setBackgroundColor(-1); scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true; outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(13f)) }
        }, LinearLayout.LayoutParams(MATCH_PARENT, w - dp(16)))
        val foot = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        card.addView(label(a, x.name, 14f, true).apply { setPadding(dp(4), dp(8), dp(4), 0); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        foot.addView(IconButton(a, R.drawable.ic_edit, "Rename ${x.name}", glyph = 17f).apply { setOnClickListener { askName(a, x.name, true) { a.renameCurrent(x.id, it) } } }, LinearLayout.LayoutParams(0, dp(42), 1f))
        foot.addView(IconButton(a, R.drawable.ic_copy, "Duplicate ${x.name}", glyph = 17f).apply { setOnClickListener { isEnabled = false; a.duplicateDrawing(x.id) } }, LinearLayout.LayoutParams(0, dp(42), 1f))
        foot.addView(IconButton(a, R.drawable.ic_trash, "Delete ${x.name}", glyph = 17f).apply {
            setOnClickListener { a.gallerySheet("Delete?") { p ->
                p.add(row(a, gelButton(a, "Cancel", Gel.Kind.CLEAR) { a.closeSheet() }, gelButton(a, "Delete", Gel.Kind.AQUA) { a.closeSheet(); a.deleteDrawing(x.id) }, gap = 10), 4)
            } }
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        card.addView(foot)
        grid.addView(card, w, WRAP_CONTENT)
    }
    val gone = Examples.missing(a.storage.root)
    if (gone.isNotEmpty() && a.settings.examples >= Examples.EDITION) grid.addView(chip(a, "Bring back the examples") { a.unpackExamples() }.apply { setOnClickListener { isEnabled = false; alpha = .5f; a.unpackExamples() } }, WRAP_CONTENT, dp(40))
    val scroll = ScrollView(a).apply { clipToPadding = false; clipChildren = false; setPadding(dp(16), dp(4), dp(16), dp(30)); isVerticalScrollBarEnabled = false; addView(grid, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
    grid.clipChildren = false
    page.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    holder.addView(page, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    return holder
}
