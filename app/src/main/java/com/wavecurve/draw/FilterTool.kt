package com.wavecurve.draw

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.wavecurve.draw.engine.*
import com.wavecurve.draw.ui.*
import com.wavecurve.draw.ui.Aero.dp
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A filter on a whole layer, or on what is selected of it. As long as its panel is open, it can be changed, exchanged for
 * another one or taken back, and it always starts from what was there before. AquaDraw's own filters follow the
 * finger tile by tile; those of G'MIC want the picture in one piece and take their time.
 * With [pen], the layer stays as it is, and what comes out goes into the Filter pen.
 */
class Sieve(private val a: MainActivity, val pen: Boolean = false) {
    /** AquaDraw's own filter that lies on the layer. */
    var now: Filtering? = null; private set
    private var live: Live? = null

    /** The filter of G'MIC that was chosen last, and whether it is at work. */
    var recipe: Recipe? = null; var busy = false; private set
    /** G'MIC gets what is in sight, and not what is painted on the layer. */
    var sight = false
    private class Laid(val d: Document, val l: Layer, val from: Rect, val sight: Boolean, val was: HashMap<Long, Bitmap?>, val now: Map<Long, Bitmap?>, val name: String) { val serial = d.history.serial; val alive get() = d.history.serial == serial }
    private var laid: Laid? = null; private var run = 0   // only the latest result counts
    /** The panel wants to know when something begins or ends. */
    var onState: (() -> Unit)? = null

    val active get() = now != null && live?.alive == true || laid?.alive == true
    val name get() = now?.fx?.label ?: laid?.name

    // -- filters that follow the finger

    /** Lays [f] on the layer, or goes back to how it was. Call it again whenever [f] has been changed. */
    fun sift(f: Filtering?) {
        val d = a.doc ?: return; if (f != null && laid != null) takeBack(); now = f
        if (live?.alive != true) {
            live = null; if (f == null) return
            val l = a.paintable(); val all = HashMap<Long, Bitmap>(); if (l != null) for (k in l.tiles.keys.toList()) d.pixels(l, k)?.let { all[k] = it }
            if (l == null || all.isEmpty()) { now = null; if (l != null) a.say("Nothing is painted on this layer"); return }
            // blur and shadows reach out into empty space
            val s = d.selection; val g = Guard(d, l); val was = HashMap<Long, Bitmap?>()
            for (k in all.keys) for (j in -1..1) for (i in -1..1) { val q = tileKey(keyX(k) + i, keyY(k) + j); if (q !in was && s?.outside(q) != true && (q in all || !g.alpha)) was[q] = all[q] }
            if (was.isEmpty()) { now = null; return }
            d.history.push(TileEdit(l, HashMap(was)))
            live = a.follow(l, was) { val n = now?.copy(); { k -> val b = was[k]; if (n == null || b == null && !n.spreads) b else { val o = IntArray(TS * TS); n.tile(k, o) { all[it] }; val base = IntArray(TS * TS); if (b != null) Px.read(b, base); g.limit(k, base, o); picture(o) } } }
        }
        live!!.refresh(); onState?.invoke()
    }

    private fun picture(o: IntArray): Bitmap? = if (o.all { it == 0 }) null else Px.bitmap(TS, TS).apply { setHasMipMap(true); Px.write(this, o) }

    // -- G'MIC

    /** Lets G'MIC work with [recipe] as it is set now. */
    fun brew() {
        val r = recipe ?: return; val d = a.doc ?: return; if (now != null) takeBack(); val old = laid?.takeIf { it.alive }
        val l = old?.l ?: a.paintable() ?: return; val q = old?.from?.takeIf { old.sight == sight } ?: place(d, l) ?: return
        val w = q.width(); val h = q.height(); val px = IntArray(w * h); val part = IntArray(TS * TS)
        for (ty in (q.top shr TS_SHIFT)..(q.bottom - 1 shr TS_SHIFT)) for (tx in (q.left shr TS_SHIFT)..(q.right - 1 shr TS_SHIFT)) {
            Px.read(before(d, l, tileKey(tx, ty)) ?: continue, part); val x0 = max(q.left, tx * TS); val x1 = min(q.right, (tx + 1) * TS)
            for (y in max(q.top, ty * TS) until min(q.bottom, (ty + 1) * TS)) System.arraycopy(part, (y - ty * TS) * TS + x0 - tx * TS, px, (y - q.top) * w + x0 - q.left, x1 - x0)
        }
        a.saveNow(false)   // the hungriest filters may be more than a phone can take
        busy = true; val mine = ++run; val name = r.spell.name; val inSight = sight; onState?.invoke()
        Gmic.apply(r.command(), px, w, h, File(a.cacheDir, "gmic"), { a.assets.open("gmic/commands.gmic").use { it.readBytes() } }) { p, err -> a.main.post {
            if (a.doc !== d || !busy || run != mine) return@post; busy = false
            if (p == null) { android.util.Log.w("AquaDraw", "G'MIC: $err"); a.say(if (err?.contains("memory") == true) "Not enough memory. Select a smaller part" else "This filter could not finish") }
            else if (p.w.toLong() * p.h > 6L * MOST) a.say("The result is too large") else lay(d, l, q, inSight, p, name)
            onState?.invoke()
        } }
    }

    fun stop() { if (!busy) return; busy = false; Gmic.halt(); onState?.invoke() }

    private fun before(d: Document, l: Layer, k: Long): Bitmap? { val o = laid?.takeIf { it.alive && it.l === l }; return if (o != null && k in o.was) o.was[k] else d.pixels(l, k) }

    /** What G'MIC is to work on: the selection, or what is painted, or what is in sight. */
    private fun place(d: Document, l: Layer): Rect? {
        val seen = Rect().also { a.canvas.visible().roundOut(it) }; val s = d.selection?.takeIf { !it.inverse }
        val r = if (s != null) Rect().also { s.extent.roundOut(it) } else if (sight) seen else d.contentBounds(l) ?: seen
        if (r.width().toLong() * r.height() > MOST && !r.intersect(seen) || r.width().toLong() * r.height() > MOST) { a.say("Zoom in or select a part, this is too much at once"); return null }
        return r.takeIf { it.width() > 1 && it.height() > 1 }
    }

    private fun lay(d: Document, l: Layer, q: Rect, inSight: Boolean, p: Gmic.Picture, name: String) {
        val g = Guard(d, l); val x0 = q.left + Math.floorDiv(q.width() - p.w, 2); val y0 = q.top + Math.floorDiv(q.height() - p.h, 2); val all = Rect(x0, y0, x0 + p.w, y0 + p.h); all.union(q)
        val keys = ArrayList<Long>(); for (ty in (all.top shr TS_SHIFT)..(all.bottom - 1 shr TS_SHIFT)) for (tx in (all.left shr TS_SHIFT)..(all.right - 1 shr TS_SHIFT)) tileKey(tx, ty).let { if (!g.shut(it)) keys.add(it) }
        val was = HashMap<Long, Bitmap?>(); for (k in keys) was[k] = before(d, l, k); val out = arrayOfNulls<Bitmap>(keys.size)
        java.util.stream.IntStream.range(0, keys.size).parallel().forEach { n ->
            val k = keys[n]; val ox = keyX(k) * TS; val oy = keyY(k) * TS; val base = IntArray(TS * TS); was[k]?.let { Px.read(it, base) }; val o = base.copyOf()
            for (y in 0 until TS) {
                val cy = oy + y; if (cy >= q.top && cy < q.bottom) { val f = max(0, q.left - ox); val t = min(TS, q.right - ox); if (f < t) java.util.Arrays.fill(o, y * TS + f, y * TS + t, 0) }
                if (cy >= y0 && cy < y0 + p.h) { val f = max(0, x0 - ox); val t = min(TS, x0 + p.w - ox); if (f < t) System.arraycopy(p.px, (cy - y0) * p.w + ox + f - x0, o, y * TS + f, t - f) }
            }
            g.limit(k, base, o); out[n] = picture(o)
        }
        if (pen) { a.canvas.awaiting = false; a.canvas.revealed = CanvasView.Revealed(l, name, HashMap<Long, Bitmap>().apply { for ((n, k) in keys.withIndex()) out[n]?.let { put(k, it) } }); return }
        takeBack(); if (was.isEmpty()) return
        for ((n, k) in keys.withIndex()) l.setBitmap(k, out[n]); d.history.push(TileEdit(l, HashMap(was)))
        laid = Laid(d, l, q, inSight, was, keys.withIndex().associate { (n, k) -> k to out[n] }, name); a.canvas.invalidate(); a.soon()
    }

    // -- both

    /** Everything as it was before. */
    fun takeBack() {
        val d = a.doc ?: return; now = null
        live?.let { if (it.alive) { it.refresh(); it.finish(); d.history.drop() } }; live = null
        laid?.let { o -> if (o.alive) { for ((k, b) in o.was) o.l.setBitmap(k, b); d.changed = true; d.history.drop() } }; laid = null
        a.canvas.invalidate(); a.soon(); onState?.invoke()
    }

    /** The filter stays, and nothing about it can be changed any more. */
    fun end() { val some = live != null || laid != null; stop(); live?.finish(); live = null; now = null; laid = null; if (some && a.showing("filter")) a.refreshPanel("filter") { filterPanel(a, it) } }

    /** The panel is closed. What is still missing of the filter follows on its own. */
    fun close() { stop(); onState = null; laid = null; if (live?.alive != true) { live = null; now = null } }

    /** Not everywhere at once: back to how it was, and the filter goes into a pen that brings it where one paints. */
    fun paintIn() {
        val f = now?.copy(); val o = laid?.takeIf { it.alive }; val b = a.brushes.first { it.tip == Tip.FILTER }; val what = name ?: return
        takeBack(); a.canvas.awaiting = false; if (f != null) { b.filter = f; a.canvas.revealed = null } else if (o != null) { a.steep.recipe = recipe; a.canvas.revealed = CanvasView.Revealed(o.l, o.name, o.now.entries.mapNotNull { (k, v) -> k to (v ?: return@mapNotNull null) }.toMap()) } else return
        a.closePanel(); a.pickTool(Tool.BRUSH); a.useBrush(b); a.say("$what appears where you paint")
    }

    companion object { /** How many pixels G'MIC gets at once. It needs room for many copies of them. */ private const val MOST = 4_200_000L }
}

private var filterTab = 0; private var filterScroll = 0; private var folder = 0; private var spellScroll = 0
private var wanted: String? = null
private val brewed = HashMap<String, Recipe>()
private var book: List<Pair<String, List<Spell>>>? = null
private fun book(a: MainActivity) = book ?: Gmic.read(a.assets.open("gmic/filters.json").use { it.readBytes().decodeToString() }).also { book = it }

/** What the Filter pen paints: one of AquaDraw's own filters, or what G'MIC makes of the layer. */
internal fun effectPart(a: MainActivity, p: Panel, b: Brush, again: () -> Unit) {
    val s = a.steep; val c = a.canvas; val brewed = c.awaiting || c.revealed != null
    p.add(Segments(a, listOf("Filters", "G'MIC"), selected = if (brewed) 1 else 0) { i ->
        s.stop(); c.revealed = null; c.awaiting = i == 1; if (i == 1 && s.recipe != null && Gmic.ready) s.brew(); again()
    }, 8)
    if (!brewed) { b.filter = b.filter.copy(); p.add(filterChips(a, 2, b.filter.fx, null) { fx -> b.filter = Filtering(fx); again() }, 8); knobs(a, p, b.filter) {}; return }
    val foot = FrameLayout(a)
    fun state() {
        foot.removeAllViews(); val r = c.revealed
        val v = if (s.busy) row(a, Meter(a, s), chip(a, "Stop") { s.stop() }, gap = 12, weights = floatArrayOf(1f, 0f)) else if (r != null) label(a, "${r.name} appears where you paint", 14f, true).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END } else if (s.recipe != null) chip(a, "Try again") { s.brew() } else return
        foot.addView(v, FrameLayout.LayoutParams(MATCH_PARENT, dp(36), Gravity.CENTER))
    }
    s.onState = { if (a.showing("pen")) state() }
    if (s.recipe != null) p.add(foot, 6, dp(36)); state(); gmicPart(a, p, s, again)
}

/** Filters for the whole layer. */
fun filterPanel(a: MainActivity, p: Panel) {
    val s = a.sieve; fun again() = a.refreshPanel("filter") { filterPanel(a, it) }
    p.titleView.text = if (a.doc?.selection != null) "Filter for the selection" else "Filters"; p.grows = filterTab == 1
    p.tabs(guideTabs(a, EFFECTS))
    p.actions.addView(IconButton(a, R.drawable.ic_undo, "Take the filter back", glyph = 19f).apply { setOnClickListener { s.stop(); s.takeBack(); if (filterTab == 1) s.recipe = null; again() } }, LinearLayout.LayoutParams(dp(44), dp(44)))
    // what can be done with it, or how far it is; always in the same place
    val foot = FrameLayout(a); val full = if (filterTab == 1) s.recipe != null && Gmic.ready else s.now != null
    val held = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(Segments(a, listOf("Filters", "G'MIC"), selected = filterTab) { filterTab = it; again() }); if (full) addView(foot, LinearLayout.LayoutParams(MATCH_PARENT, dp(38)).apply { topMargin = dp(6) }) }
    p.pin(held, dp(if (full) 86 else 42))
    fun state() {
        foot.removeAllViews(); val on = s.active
        val v = if (s.busy) row(a, Meter(a, s), chip(a, "Stop") { s.stop() }, gap = 12, weights = floatArrayOf(1f, 0f))
            else if (on) row(a, chip(a, "Paint it in") { s.paintIn() }.apply { background = Gel(Gel.Kind.CLEAR, dp(18f)); tooltipText = "Only where you paint" }, chip(a, "Done", true) { a.closePanel() }, gap = 8)
            else if (filterTab == 1 && s.recipe != null) chip(a, "Try again") { s.brew() } else return
        foot.addView(v, FrameLayout.LayoutParams(MATCH_PARENT, dp(36), Gravity.CENTER))
    }
    s.onState = { if (a.showing("filter")) state() }
    state(); if (filterTab == 1) { gmicPart(a, p, s, ::again); return }
    p.add(filterChips(a, 2, s.now?.fx, null) { fx -> if (s.now?.fx == fx) s.takeBack() else s.sift(Filtering(fx).also { f -> kept[fx]?.let { k -> k.v.copyInto(f.v); f.color = k.color } }); again() }, 4)
    val f = s.now; if (f == null) { p.add(label(a, "Tap a filter to see it on the ${if (a.doc?.selection != null) "selection" else "layer"}. ${if (WINDOWS) "The mouse moves" else "Fingers move"} the canvas meanwhile.", 13f, color = Aero.INK_SOFT), 8); return }
    knobs(a, p, f) { kept[f.fx] = f.copy(); s.sift(f) }
}
/** How each filter was set last. */
private val kept = HashMap<Fx, Filtering>()

/** All filters side by side in some rows. [extra] is the name of one more, which comes first and is the chosen one. */
internal fun filterChips(a: MainActivity, rows: Int, now: Fx?, extra: String?, pick: (Fx) -> Unit): View {
    val strip = LinearLayout(a); var col: LinearLayout? = null; var chosen: View? = null
    fun put(v: View, on: Boolean) { val c = col?.takeIf { it.childCount < rows } ?: LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }.also { col = it; strip.addView(it, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { rightMargin = dp(6) }) }; c.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, dp(34)).apply { if (c.childCount > 0) topMargin = dp(6) }); if (on) chosen = c }
    if (extra != null) put(chip(a, extra, true) {}, true)
    for (fx in Fx.entries) put(chip(a, fx.label, extra == null && fx == now) { pick(fx) }, extra == null && fx == now)
    val side = hscroll(a, strip); val at = filterScroll
    side.post { side.scrollTo(at, 0); chosen?.let { if (it.left < at || it.right > at + side.width) side.scrollTo(it.left - dp(40), 0) }; side.setOnScrollChangeListener { _, x, _, _, _ -> filterScroll = x } }
    return side
}

/** Everything that can be set about a filter, two sliders next to each other. */
internal fun knobs(a: MainActivity, p: Panel, f: Filtering, change: () -> Unit) {
    val pair = ArrayList<View>()
    fun flush() { if (pair.isNotEmpty()) p.add(if (pair.size == 2) row(a, pair[0], pair[1], gap = 20) else pair[0], 4); pair.clear() }
    f.fx.knobs.forEachIndexed { i, k ->
        if (k.names.isEmpty()) { pair.add(AeroSlider(a, k.label, k.lo, k.hi, f.v[i], k.lo >= 1f && k.hi / k.lo >= 20f) { x -> if (k.unit == "px" && x < 9.95f) "%.1f px".format(x) else if (k.unit == "px") "${x.roundToInt()} px" else "${x.roundToInt()}${k.unit}" }.apply { onChange = { f.v[i] = it; change() } }); if (pair.size == 2) flush() }
        else { flush(); p.add(row(a, label(a, k.label, 14f, true).size(dp(74), WRAP_CONTENT), Segments(a, k.names.toList(), selected = f.v[i].roundToInt()) { f.v[i] = it.toFloat(); change() }, gap = 6, weights = floatArrayOf(0f, 1f)), 6) }
    }
    flush(); if (f.fx.colored) p.add(colorLine(a, if (f.fx == Fx.CLEAR) "Color that goes" else "Color", f.color or (0xFF shl 24)) { c, _ -> f.color = c and 0xFFFFFF; change() }, 6)
}

/** A color with a wheel that unfolds when it is tapped. */
internal fun colorLine(a: MainActivity, name: String, color: Int, change: (Int, Boolean) -> Unit): View {
    val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }; val orb = Orb(a, color, name, 15f); var wheel: ColorWheel? = null
    orb.setOnClickListener { val w = wheel; if (w != null) { box.removeView(w); wheel = null } else { wheel = ColorWheel(a, orb.color) { c, last -> orb.color = c or (0xFF shl 24); change(orb.color, last) }.also { box.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) } } }
    box.addView(row(a, label(a, name, 14f, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, chip(a, "Pen color") { val c = a.canvas.color or (0xFF shl 24); orb.color = c; wheel?.color = c; change(c, true) }, orb.size(dp(42), dp(40)), gap = 8, weights = floatArrayOf(1f, 0f, 0f)))
    return box
}

// -------------------------------------------------------------------- G'MIC

private fun gmicPart(a: MainActivity, p: Panel, s: Sieve, again: () -> Unit) {
    if (!Gmic.ready) { p.add(label(a, if (WINDOWS) "The file gmic.dll is missing. The other filters work without it." else "G'MIC needs a phone with a 64-bit ARM processor. The other filters work everywhere.", 14f, color = Aero.INK_SOFT), 10); return }
    val all = book(a); val r = s.recipe
    val find = wanted; val folders = LinearLayout(a); var here: View? = null
    folders.addView(IconButton(a, R.drawable.ic_search, "Search the filters", true, 17f).apply { isSelected = find != null; setOnClickListener { wanted = if (find == null) "" else null; again() } }, LinearLayout.LayoutParams(dp(40), dp(36)))
    all.forEachIndexed { i, (n, _) -> folders.addView(chip(a, n, find == null && i == folder) { wanted = null; folder = i; spellScroll = 0; again() }.also { if (i == folder) here = it }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(34)).apply { leftMargin = dp(6); topMargin = dp(1) }) }
    val top = hscroll(a, folders); top.post { here?.let { top.scrollTo(it.left - dp(60), 0) } }; p.add(top, 2)

    val list = FrameLayout(a)
    val rows = (if (r == null) 3 else 1) + max(0, (a.panelHigh - dp(400)) / dp(40))
    fun fill() {
        val w = wanted; val some = if (w == null) all[folder.coerceIn(all.indices)].second else all.flatMap { it.second }.filter { x -> w.split(' ').all { x.name.contains(it, true) || x.folder.contains(it, true) || it.length > 3 && x.about.contains(it, true) } }.let { if (w.isBlank()) emptyList() else it.take(60) }
        list.removeAllViews(); if (some.isEmpty()) { list.addView(label(a, if (w.isNullOrBlank()) "What are you looking for?" else "Nothing like that", 14f, color = Aero.INK_SOFT).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(MATCH_PARENT, dp(36))); return }
        val strip = LinearLayout(a); var chosen: View? = null
        for (few in some.chunked(rows)) { val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
            few.forEachIndexed { i, x -> col.addView(chip(a, x.name, x === r?.spell) { s.stop(); s.recipe = brewed.getOrPut(x.name) { Recipe(x) }; if (s.pen) { a.canvas.revealed = null; a.canvas.awaiting = true }; again(); s.brew() }.also { if (x === r?.spell) chosen = col }, LinearLayout.LayoutParams(MATCH_PARENT, dp(34)).apply { if (i > 0) topMargin = dp(6) }) }
            strip.addView(col, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { rightMargin = dp(6) }) }
        val side = hscroll(a, strip); val at = spellScroll; side.post { side.scrollTo(at, 0); chosen?.let { if (it.left < side.scrollX || it.right > side.scrollX + side.width) side.scrollTo(it.left - dp(40), 0) }; side.setOnScrollChangeListener { _, x, _, _, _ -> spellScroll = x } }; list.addView(side)
    }
    if (find != null) { val f = field(a, find, "Search ${all.sumOf { it.second.size }} filters").apply { addTextChangedListener(object : android.text.TextWatcher {
        override fun afterTextChanged(e: android.text.Editable) { wanted = e.toString().trim(); spellScroll = 0; fill() }
        override fun beforeTextChanged(x: CharSequence?, i: Int, j: Int, k: Int) {}
        override fun onTextChanged(x: CharSequence?, i: Int, j: Int, k: Int) {} }) }; p.add(f, 8); if (find.isEmpty() && r == null) a.showKeyboard(f) }
    fill(); p.add(list, 8)
    if (r == null) { p.add(label(a, "G'MIC works on ${if (a.doc?.selection != null) "the selection" else "the layer"} and may take a few seconds.${if (s.pen) " After that it appears where you paint." else ""}", 13f, color = Aero.INK_SOFT), 8); return }
    if (r.spell.about.isNotEmpty()) p.add(label(a, r.spell.about, 13f, color = Aero.INK_SOFT).apply { maxLines = 4; ellipsize = android.text.TextUtils.TruncateAt.END }, 6)
    if (a.doc?.selection == null) p.add(Segments(a, listOf("What is painted", "What is in sight"), selected = if (s.sight) 1 else 0) { s.sight = it == 1; s.brew() }, 8)
    dials(a, p, r) { s.brew() }
}

/** Everything that can be set about a filter of G'MIC. Works once the finger has let go. */
private fun dials(a: MainActivity, p: Panel, r: Recipe, go: () -> Unit) {
    val pair = ArrayList<View>(); fun flush() { if (pair.isNotEmpty()) p.add(if (pair.size == 2) row(a, pair[0], pair[1], gap = 20) else pair[0], 4); pair.clear() }
    fun slide(name: String, lo: Float, hi: Float, now: Float, whole: Boolean, set: (Float) -> Unit) {
        val fine = hi - lo; val v = AeroSlider(a, name, lo, max(hi, lo + .001f), now) { if (whole) "${it.roundToInt()}" else (if (fine <= 3f) "%.2f" else if (fine <= 30f) "%.1f" else "%.0f").format(it) }.apply { onChange = { set(if (whole) it.roundToInt().toFloat() else it) }; onRelease = { go() } }
        // long names need a line of their own
        if (name.length > 15 || a.panelContent < dp(300)) { flush(); p.add(v, 4) } else { pair.add(v); if (pair.size == 2) flush() }
    }
    r.spell.dials.forEachIndexed { i, d -> if (!d.shown) return@forEachIndexed; val v = r.v[i]
        when (d.kind) {
            Dial.Kind.INT, Dial.Kind.FLOAT -> slide(d.label, d.lo, d.hi, v[0], d.kind == Dial.Kind.INT) { v[0] = it }
            Dial.Kind.POINT -> { slide("${d.label} →", 0f, 100f, v[0], false) { v[0] = it }; slide("${d.label} ↓", 0f, 100f, v[1], false) { v[1] = it } }
            Dial.Kind.BOOL -> { flush(); p.add(AeroSwitch(a, d.label, null, v[0] > .5f) { v[0] = if (it) 1f else 0f; go() }, 4) }
            Dial.Kind.CHOICE -> { flush(); val line = LinearLayout(a); var on: View? = null; val side = hscroll(a, line)
                fun fill() { line.removeAllViews(); d.names.forEachIndexed { n, x -> line.addView(chip(a, x, n == v[0].roundToInt()) { v[0] = n.toFloat(); fill(); go() }.also { if (n == v[0].roundToInt()) on = it }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(32)).apply { if (n > 0) leftMargin = dp(5) }) } }
                fill(); side.post { on?.let { side.scrollTo(it.left - dp(30), 0) } }; p.add(label(a, d.label, 14f, true), 8); p.add(side, 4) }
            Dial.Kind.COLOR -> { flush(); val q3 = List(3) { v.getOrElse(it) { v[0] }.roundToInt().coerceIn(0, 255) }; val c = 0xFF shl 24 or (q3[0] shl 16) or (q3[1] shl 8) or q3[2]
                p.add(colorLine(a, d.label, c) { q, last -> v[0] = (q ushr 16 and 255).toFloat(); if (v.size > 2) { v[1] = (q ushr 8 and 255).toFloat(); v[2] = (q and 255).toFloat() }; if (last) go() }, 6)
                if (v.size == 4) slide("How dense", 0f, 100f, v[3] / 2.55f, true) { v[3] = it * 2.55f } }
            Dial.Kind.TEXT -> { flush(); p.add(label(a, d.label, 14f, true), 8); p.add(field(a, r.text[i], "").apply { setOnEditorActionListener { _, _, _ -> go(); a.canvas.requestFocus(); false }; addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(e: android.text.Editable) { r.text[i] = e.toString() }
                override fun beforeTextChanged(x: CharSequence?, m: Int, j: Int, k: Int) {}
                override fun onTextChanged(x: CharSequence?, m: Int, j: Int, k: Int) {} }) }, 4) }
            Dial.Kind.BUTTON -> { flush(); p.add(chip(a, d.label) { v[0] = 1f; go(); v[0] = 0f }, 8) }
            else -> {}
        }
    }
    flush()
}

/** Shows how far a filter is, or that it is busy at all. */
@SuppressLint("ViewConstructor")
private class Meter(a: MainActivity, private val s: Sieve) : View(a) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = dp(5f) }
    init { contentDescription = "Working" }
    override fun onDraw(c: Canvas) {
        val y = height / 2f; val x0 = dp(6f); val x1 = width - dp(6f); p.color = Aero.t(0x330A3350); c.drawLine(x0, y, x1, y, p); p.color = Aero.AQUA
        val f = Gmic.far(); if (f in .01f..1f) c.drawLine(x0, y, x0 + (x1 - x0) * f, y, p) else { val t = (android.os.SystemClock.uptimeMillis() % 1400) / 1400f; val m = x0 + (x1 - x0) * (.5f - .5f * kotlin.math.cos(t * 6.2832f)); val w = (x1 - x0) * .11f; c.drawLine(max(x0, m - w), y, min(x1, m + w), y, p) }
        if (s.busy) postInvalidateOnAnimation()
    }
}
