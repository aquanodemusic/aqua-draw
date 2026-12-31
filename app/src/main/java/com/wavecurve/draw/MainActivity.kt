package com.wavecurve.draw

import android.app.Activity
import android.app.ActivityManager
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.wavecurve.draw.engine.*
import com.wavecurve.draw.ui.*
import com.wavecurve.draw.ui.Aero.dp
import java.io.File
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The same code also makes the program for Windows, see the folder windows. */
internal val WINDOWS = Build.MANUFACTURER == "Windows"
/** Android hands a picture on to other apps, Windows shows the folder it lies in. */
private val SHARE = if (WINDOWS) "Show" else "Share"
/** Panels that one can go on drawing beside. */
private val STAYING = setOf("pen", "color", "layers", "smooth", "lasso", "fill")

class MainActivity : Activity(), CanvasView.Host {

    lateinit var canvas: CanvasView; private set
    lateinit var brushes: List<Brush>; private set
    lateinit var settings: Settings; private set
    lateinit var storage: Storage; private set
    val doc: Document? get() = canvas.doc

    private lateinit var root: FrameLayout
    private lateinit var ui: FrameLayout
    private lateinit var topLeft: LinearLayout; private lateinit var topRight: LinearLayout; private lateinit var zoomChip: TextView
    private lateinit var undo2B: IconButton; private lateinit var undo2: View
    private lateinit var undoB: IconButton; private lateinit var redoB: IconButton; private lateinit var handB: IconButton
    private lateinit var bottom: LinearLayout
    private lateinit var panelSpace: FrameLayout; private lateinit var strip: FrameLayout; private lateinit var dock: LinearLayout
    private lateinit var brushB: IconButton; private lateinit var orb: Orb
    private val toolButtons = HashMap<Tool, View>()
    private lateinit var note: LinearLayout; private lateinit var noteText: TextView; private lateinit var noteAction: TextView
    private var gallery: View? = null
    var panel: Panel? = null; private set
    private var panelId = ""
    /** Makes the content of the open panel, for when its size has changed; and which panel is about to be filled. */
    private var panelMake: ((Panel) -> Unit)? = null; private var filling = ""
    private var sheet: View? = null

    internal val main = Handler(Looper.getMainLooper())
    private val work = Executors.newSingleThreadExecutor()
    private var tileBudget = 2048
    private var historyBudget = 128L shl 20
    private var pendingImport: Uri? = null
    /** The preset the current pen came from, if any. */
    var preset: Preset? = null
    private var browser: Browser? = null
    private var wantsBrowser = false
    /** Fonts that were brought along; in [faces] they follow the [BUILT_IN] ones. */
    val fonts by lazy { Fonts(java.io.File(filesDir, "fonts")) }
    val faces: ArrayList<Typeface> by lazy { arrayListOf(Aero.regular, Typeface.SERIF, Typeface.MONOSPACE, Typeface.create("casual", 0), Typeface.create("cursive", 0), Typeface.create("sans-serif-condensed", 0)).also { l -> fonts.all.forEach { l.add(it.face) } } }

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(state: Bundle?) {
        openPictures(this); applicationContext.assets.let { from -> com.wavecurve.draw.engine.Stamps.open = { from.open(it) } }; super.onCreate(state)
        Poses.load(this); thread(isDaemon = true) { Dolls.load(applicationContext) }
        StrokeEngine.salt = System.nanoTime()
        Aero.init(this)
        val mem = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem
        tileBudget = (mem / 8 / (TS * TS * 4)).toInt().coerceIn(600, 8000)
        historyBudget = (mem / 24).coerceIn(96L shl 20, 512L shl 20)
        brushes = Brush.all(Aero.d)
        settings = Settings(this, brushes)
        storage = Storage(File(filesDir, "drawings"))
        Aero.theme = settings.theme
        settings.presets.firstOrNull { it.id == settings.startup }?.let { p ->
            brushes.firstOrNull { it.id == p.brush }?.let { b -> b.fromJson(p.state); settings.brush = b.id; preset = p; p.color?.let { settings.color = it } }
        }
        build()
        window.setDecorFitsSystemWindows(false)
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
        // a new edition of the examples: what was painted on them is kept, and the drawing seen last comes first
        val news = if (settings.examples >= Examples.EDITION) null else if (settings.examples == 0) Examples.Moved(Examples.missing(storage.root), emptyMap()) else Examples.retire(storage.root)
        news?.kept?.get(settings.lastDrawing)?.let { settings.lastDrawing = it }
        val last = settings.lastDrawing; val wait = Examples.short(last)?.takeIf { news != null && it in news.again }
        if (wait != null) say("Opening…", stay = true) else if (last != null) open(last) else fresh()
        if (news != null) unpackExamples(news.again.sortedByDescending { it == wait }) { if (it == wait) { hideNote.run(); open(last!!) } }
        takeIntent(intent)
        canvas.post { preparePens(this) }
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); takeIntent(i) }

    private fun takeIntent(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND) return
        @Suppress("DEPRECATION") val u = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)
        i.action = null
        if (u != null) { if (doc != null) importImage(u) else pendingImport = u }
    }

    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) hideBars() }

    private fun hideBars() {
        window.insetsController?.apply {
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            setSystemBarsAppearance(WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        }
    }

    override fun onResume() {
        super.onResume()
        if (wantsBrowser) { wantsBrowser = false; if (Browser.allowed()) openBrowser() else systemPicker() }
    }

    override fun onPause() {
        super.onPause()
        settle()
        if (canvas.floating?.lift != null) place()   // back into its layer before anything is written
        saveNow(true); settings.save()
    }

    override fun onStop() { super.onStop(); storage.flush() }   // once out of sight the app may be ended at any moment

    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= TRIM_MEMORY_UI_HIDDEN) freeMemory(tileBudget / 4) }

    /** Tiles may only leave memory once every queued save has really reached storage. */
    private fun freeMemory(keep: Int) { if (storage.idle) canvas.trim(keep) }

    @Deprecated("Deprecated in Java") override fun onBackPressed() = back()

    private fun back() {
        when {
            browser != null -> if (!browser!!.up()) closeBrowser()
            sheet != null -> closeSheet()
            canvas.floating != null -> cancelPlacing()
            canvas.frame != null -> if (scenery != null) endScenery() else endExport()
            panel != null -> closePanel()
            bare -> setBare(false)
            gallery != null -> closeGallery()
            else -> { saveNow(true); moveTaskToBack(true) }
        }
    }

    override fun onKeyDown(k: Int, e: KeyEvent): Boolean {
        if (currentFocus is android.widget.EditText) return super.onKeyDown(k, e)
        when {
            k == KeyEvent.KEYCODE_Z && e.isCtrlPressed -> { if (e.isShiftPressed) redo() else undo(); return true }
            k == KeyEvent.KEYCODE_Y && e.isCtrlPressed -> { redo(); return true }
        }
        return super.onKeyDown(k, e)
    }

    // ---------------------------------------------------------------- building the screen

    private fun pill(vararg v: View) = LinearLayout(this).apply {
        gravity = Gravity.CENTER; setPadding(dp(4), dp(3), dp(4), dp(3)); background = Glass(dp(21f)); Aero.shadow(this, 6f); isClickable = true
        v.forEach { addView(it, LinearLayout.LayoutParams(dp(39), dp(46))) }
    }

    private fun build() {
        root = FrameLayout(this)
        canvas = CanvasView(this, this)
        canvas.brush = brushes.firstOrNull { it.id == settings.brush && !it.erases } ?: brushes.first()
        canvas.eraser = brushes.first { it.erases }
        canvas.color = settings.color
        canvas.smoother.mode = settings.smoothMode; canvas.smoother.strength = settings.smooth
        canvas.fingerDraws = settings.fingerDraws; canvas.straightens = settings.straighten; canvas.fillsAlong = settings.fillGradient; canvas.lassoKind = CanvasView.LassoKind.entries[settings.lassoKind]
        root.addView(canvas, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.setOnApplyWindowInsetsListener { _, i ->
            val b = i.getInsets(WindowInsets.Type.displayCutout()); val ime = i.getInsets(WindowInsets.Type.ime()).bottom
            ui.setPadding(b.left, b.top, b.right, max(b.bottom, ime))
            gallery?.setPadding(b.left, b.top, b.right, b.bottom); browser?.setPadding(b.left, b.top, b.right, b.bottom)
            i
        }
        chrome()
        setContentView(root)
    }

    /** Bars, dock and notes. Built anew when the app color changes. */
    private fun chrome() {
        ui = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        root.addView(ui, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        undoB = IconButton(this, R.drawable.ic_undo, "Undo").apply { setOnClickListener { undo() } }
        redoB = IconButton(this, R.drawable.ic_redo, "Redo").apply { setOnClickListener { redo() } }
        topLeft = pill(IconButton(this, R.drawable.ic_gallery, "My drawings").apply { setOnClickListener { openGallery() } }, undoB, redoB,
            IconButton(this, R.drawable.ic_hide_ui, "Hide everything").apply { setOnClickListener { setBare(true) } })
        handB = IconButton(this, R.drawable.ic_hand, "Fingers only move the canvas").apply { setOnClickListener { setFingers(!canvas.fingerDraws, true) } }
        topRight = pill(handB,
            IconButton(this, R.drawable.ic_image_add, "Import image").apply { setOnClickListener { chooseImage() } },
            IconButton(this, R.drawable.ic_crop, "Save an area as image").apply { setOnClickListener { startExport() } },
            IconButton(this, R.drawable.ic_layers, "Layers").apply { setOnClickListener { toggle("layers") { layersPanel(this@MainActivity, it) } } })
        ui.addView(topLeft, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.START).apply { setMargins(dp(10), dp(8), 0, 0) })
        ui.addView(topRight, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.END).apply { setMargins(0, dp(8), dp(10), 0) })
        zoomChip = label(this, "100%", 13f, true, Aero.DEEP).apply {
            gravity = Gravity.CENTER; background = Glass(dp(15f)); isClickable = true; setPadding(dp(11), 0, dp(11), 0)
            // first tap straightens a turned canvas, the next one returns to 100 percent
            setOnClickListener { doc?.view?.let { if (it.angle != 0f) canvas.glide(it.cx, it.cy, it.zoom, 0f) else canvas.glide(it.cx, it.cy, 1f) } }
            setOnLongClickListener { showAll(); true }
        }
        ui.addView(zoomChip, FrameLayout.LayoutParams(WRAP_CONTENT, dp(30), Gravity.TOP or Gravity.START))

        // dock
        brushB = IconButton(this, R.drawable.ic_pen, "Pens").also { it.icon(look(canvas.brush)) }
        orb = Orb(this, canvas.color, "Color", 14.5f).apply { setOnClickListener { toggle("color") { colorPanel(this@MainActivity, it) } } }
        fun tool(t: Tool, v: IconButton): IconButton { toolButtons[t] = v; v.setOnClickListener { pickTool(t) }; return v }
        dock = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(dp(4), dp(4), dp(4), dp(4)); background = Glass(dp(26f)); Aero.shadow(this, 8f); isClickable = true }
        listOf(tool(Tool.BRUSH, brushB), tool(Tool.ERASER, IconButton(this, R.drawable.ic_eraser, "Eraser")), tool(Tool.FILL, IconButton(this, R.drawable.ic_fill, "Fill")), tool(Tool.LASSO, IconButton(this, R.drawable.ic_lasso, "Lasso")),
            tool(Tool.TEXT, IconButton(this, R.drawable.ic_text, "Text")), tool(Tool.PICK, IconButton(this, R.drawable.ic_pipette, "Pick a color from the canvas")), orb,
            IconButton(this, R.drawable.ic_smooth, "Line smoother").apply { setOnClickListener { toggle("smooth") { smoothPanel(this@MainActivity, it) } } },
            IconButton(this, R.drawable.ic_perspective, "Perspective, figures and filters").apply { setOnClickListener { openGuides() } }
        ).forEach { dock.addView(it, LinearLayout.LayoutParams(0, dp(48), 1f)) }

        strip = FrameLayout(this).apply { clipChildren = false }
        undo2B = IconButton(this, R.drawable.ic_undo, "Undo").apply { setOnClickListener { undo() } }
        undo2 = FrameLayout(this).apply { background = Glass(dp(23f)); Aero.shadow(this, 5f); addView(undo2B, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
        panelSpace = FrameLayout(this).apply { clipChildren = false }
        bottom = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; clipToPadding = false; clipChildren = false }
        bottom.addView(panelSpace, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f).apply { bottomMargin = dp(8) })
        bottom.addView(strip, LinearLayout.LayoutParams(MATCH_PARENT, dp(46)).apply { bottomMargin = dp(7) })
        bottom.addView(dock, LinearLayout.LayoutParams(MATCH_PARENT, dp(56)))
        ui.addView(bottom, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { setMargins(dp(10), dp(70), dp(10), dp(10)) })

        noteText = label(this, "", 14.5f); noteAction = label(this, "", 14.5f, true, Aero.DEEP).apply { setPadding(dp(14), dp(12), dp(4), dp(12)); isClickable = true }
        note = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), 0, dp(14), 0); minimumHeight = dp(44); background = Glass(dp(22f)); Aero.shadow(this, 8f); visibility = View.GONE; addView(noteText, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, 1f)); addView(noteAction) }
        ui.addView(note, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { setMargins(dp(14), dp(70), dp(14), 0) })

        ui.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob -> if (r - l != or - ol || b - t != ob - ot) ui.post { fitWidths() } }
        setFingers(canvas.fingerDraws, false)
        pickTool(canvas.tool); dress()
        undoable()
    }

    /** On tablets and in landscape the bars stay a comfortable width instead of stretching. */
    private fun fitWidths() {
        val w = ui.width - ui.paddingLeft - ui.paddingRight
        val lp = bottom.layoutParams as FrameLayout.LayoutParams
        // low, wide screens: dock and panels move to the right so that the drawing stays visible beside them
        val low = isLow()
        val want = if (low) dp(400) else if (w > dp(500)) dp(480) else MATCH_PARENT
        val side = Gravity.BOTTOM or if (low) Gravity.END else Gravity.CENTER_HORIZONTAL
        if (lp.width != want || lp.gravity != side) { lp.width = want; lp.gravity = side; bottom.layoutParams = lp }
        placeChip()
    }

    /** Room for content inside a panel. */
    val panelContent: Int get() = panelWide - dp(36)
    private val panelWide: Int get() { return if (isLow()) dp(400) else min(ui.width - ui.paddingLeft - ui.paddingRight - dp(20), dp(480)) }
    /** How much height for its content a panel has been given by hand, or 0. */
    val panelHigh: Int get() = roomOf(filling.ifEmpty { panelId }).let { dp(it.high / it.zoom).toInt() }

    // every panel keeps the size it was pulled to, and another one for a phone held sideways
    private fun roomKey(id: String) = if (isLow()) "$id~" else id
    private fun roomOf(id: String) = settings.rooms[roomKey(id)] ?: Room()

    /** Shows a panel in the size it had last time. */
    private fun show(p: Panel, id: String, make: (Panel) -> Unit): Sizer {
        panel = p; panelId = id
        // where hardly anything could be seen of it, nobody would know that it is open
        settings.spots[spotKey()]?.let { if (it.gone > .5f) settings.spots[spotKey()] = it.inside() }
        lateinit var s: Sizer
        s = Sizer(this, p, roomOf(id), { panelWide }, { android.graphics.Rect(ui.paddingLeft, ui.paddingTop, ui.width - ui.paddingRight, ui.height - ui.paddingBottom) }, { x, y -> drop(s, x, y) }, { settings.spots.remove(spotKey()); seat(s); settings.save() }) { r -> if (r.plain) settings.rooms.remove(roomKey(id)) else settings.rooms[roomKey(id)] = r; settings.save(); refill(); if (canvas.frame != null) p.post { frameIntoView() } }
        fill(p, id, make); seat(s); return s
    }

    // panels stand on the tool bar until somebody moves them; then all of them open where the last one was left
    private fun spotKey() = if (isLow()) "~" else ""
    private fun seat(s: Sizer) {
        val to = settings.spots[spotKey()]; s.spot = to; val home: ViewGroup = if (to != null) ui else panelSpace; if (s.parent === home) return
        (s.parent as? ViewGroup)?.removeView(s); s.elevation = if (to != null) dp(7f) else 0f   // above the buttons at the top, below what is being said
        if (to != null) ui.addView(s, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) else panelSpace.addView(s, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
    }
    /** A panel was let go at a point of the screen. Close to where it came from it snaps back into its place. */
    private fun drop(s: Sizer, x: Float, y: Float) {
        if (s.panel !== panel) return
        val p = s.panel; val at = IntArray(2); panelSpace.getLocationInWindow(at); val cx = at[0] - ui.paddingLeft + panelSpace.width / 2f; val low = (at[1] - ui.paddingTop + panelSpace.height).toFloat()
        val e = dp(4f); val hi = max(e, ui.width - ui.paddingLeft - ui.paddingRight - e - p.width); val deep = max(e, ui.height - ui.paddingTop - ui.paddingBottom - e - p.height)
        if (abs(x + p.width / 2f - cx) < dp(24f) && abs(y - max(dp(83f), low - p.height)) < dp(24f)) settings.spots.remove(spotKey())
        else settings.spots[spotKey()] = Spot(if (x < e - 1) (x - e) / p.width else if (x > hi + 1) 1 + (x - hi) / p.width else if (hi > e + 1) (x - e) / (hi - e) else .5f, y / Aero.d, if (y > deep + 1) (y - deep) / p.height else 0f)
        seat(s); settings.save(); if (canvas.frame != null) p.post { frameIntoView() }
    }
    private fun fill(p: Panel, id: String, make: (Panel) -> Unit) { filling = id; try { p.narrow = panelWide < dp(330); make(p) } finally { filling = "" }; panelMake = make }
    private fun refill() { val p = panel ?: return; refreshPanel(panelId, panelMake ?: return); p.requestLayout() }

    /** Between the bars where it fits; otherwise below them, and then only when there is something to reset. */
    private fun placeChip() {
        val turned = doc?.view?.angle?.let { it != 0f } == true
        val between = !turned && ui.width - ui.paddingLeft - ui.paddingRight >= dp(406)
        val show = topLeft.visibility == View.VISIBLE && (between || turned || zoomChip.text != "100%")
        zoomChip.visibility = if (show) View.VISIBLE else View.GONE
        val lp = zoomChip.layoutParams as FrameLayout.LayoutParams
        val x = if (between) dp(178) else dp(10); val y = if (between) dp(19) else dp(67); val w = if (between) dp(50) else WRAP_CONTENT
        zoomChip.setPadding(if (between) 0 else dp(12), 0, if (between) 0 else dp(12), 0)
        if (lp.leftMargin != x || lp.topMargin != y || lp.width != w) { lp.leftMargin = x; lp.topMargin = y; lp.width = w; zoomChip.layoutParams = lp }
    }

    /** Dresses the interface in another color. While the wheel is being dragged only surfaces follow; at the end everything is rebuilt. */
    fun wear(t: Theme?, final: Boolean, reopen: () -> Unit) {
        Aero.theme = t; settings.theme = t
        if (!final) { fun again(v: View) { v.invalidate(); if (v is android.view.ViewGroup) for (i in 0 until v.childCount) again(v.getChildAt(i)) }; again(ui); return }
        main.post { closePanel(); root.removeView(ui); chrome(); root.requestApplyInsets(); ui.post { fitWidths(); reopen() } }
        settings.save()
    }

    private fun isLow() = ui.height < dp(520) && ui.width > ui.height

    private var bars = true
    /** Nothing but the drawing, the undo button and the way back. */
    var bare = false; private set

    private fun setBars(on: Boolean) { bars = on; dress() }

    fun setBare(on: Boolean) { closePanel(); bare = on; dress(); buildStrip() }

    private fun dress() {
        val v = if (bars && !bare) View.VISIBLE else View.GONE
        topLeft.visibility = v; topRight.visibility = v; strip.visibility = if (bars) View.VISIBLE else View.GONE
        // the dock keeps its room, so that the undo button stays where the thumb knows it
        dock.visibility = if (!bars) View.GONE else if (bare) View.INVISIBLE else View.VISIBLE
        if (bars && !bare) fitWidths() else placeChip()
    }

    // ---------------------------------------------------------------- tools

    fun pickTool(t: Tool) {
        if (canvas.tool == t && toolButtons[t]!!.isSelected) {
            when (t) { Tool.BRUSH, Tool.ERASER -> toggle("pen") { penPanel(this, it) }; Tool.FILL -> toggle("fill") { fillPanel(this, it) }; Tool.LASSO -> toggle("lasso") { lassoPanel(this, it) }; else -> {} }
            return
        }
        if (t != Tool.FILL) settle()
        canvas.tool = t
        toolButtons.forEach { (k, v) -> v.isSelected = k == t }
        if (panelId == "pen" || panelId == "fill" || panelId == "lasso") closePanel()
        buildStrip()
    }

    fun useBrush(b: Brush) {
        canvas.brush = b; settings.brush = b.id; brushB.icon(look(b)); preset = null; buildStrip()
        if (b.tip == Tip.CLONE && !canvas.cloneReady) say("Tap what should be copied")
    }

    /** The picture of a pen for its button: an icon, or what its tip looks like. */
    private fun look(b: Brush): android.graphics.drawable.Drawable = (if (b.icon == 0) b.stamp?.let { Stamps.icon(it, dp(26)) }?.let { android.graphics.drawable.BitmapDrawable(resources, it) } else null) ?: getDrawable(if (b.icon != 0) b.icon else R.drawable.ic_paintbrush)!!.mutate()

    fun usePreset(p: Preset) {
        val b = brushes.firstOrNull { it.id == p.brush } ?: return
        b.fromJson(p.state); useBrush(b); preset = p; p.color?.let { useColor(it, true) }; buildStrip()
    }

    /** What the pen is called right now: its preset's name if it has one. */
    fun penName(b: Brush) = if (!b.erases && preset?.brush == b.id) preset!!.name else b.label

    val activePen: Brush get() = if (canvas.tool == Tool.ERASER) canvas.eraser else canvas.brush

    /** The slim bar above the dock: always the one setting that matters most for the current tool. */
    fun buildStrip() {
        strip.removeAllViews(); strip.visibility = if (bars) View.VISIBLE else View.GONE
        undo2.alpha = if (bare) .85f else 1f; strip.addView(undo2, FrameLayout.LayoutParams(dp(46), dp(46)))
        if (bare) {
            val back = IconButton(this, R.drawable.ic_show_ui, "Show the tools").apply { setOnClickListener { setBare(false) } }
            strip.addView(FrameLayout(this).apply { background = Glass(dp(23f)); Aero.shadow(this, 5f); alpha = .85f; addView(back, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }, FrameLayout.LayoutParams(dp(46), dp(46)).apply { leftMargin = dp(53) })
            return
        }
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = Glass(dp(23f)); Aero.shadow(this, 5f); isClickable = true }
        fun tune(open: () -> Unit) = IconButton(this, R.drawable.ic_tune, "More settings", glyph = 20f).apply { setOnClickListener { open() } }
        when (canvas.tool) {
            Tool.BRUSH, Tool.ERASER -> {
                val b = activePen
                row.setPadding(dp(15), 0, dp(3), 0)
                row.addView(label(this, penName(b), 14f, true).apply { maxWidth = dp(92); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { rightMargin = dp(7) })
                row.addView(sizeSlider(b, null), LinearLayout.LayoutParams(0, dp(44), 1f))
                row.addView(tune { toggle("pen") { penPanel(this, it) } }, LinearLayout.LayoutParams(dp(42), dp(42)))
            }
            Tool.FILL -> {
                row.setPadding(dp(4), 0, dp(3), 0)
                row.addView(IconButton(this, R.drawable.ic_gradient, "Fill with a gradient", glyph = 20f).apply { isSelected = settings.fillGradient; setOnClickListener { setGradient(!settings.fillGradient) } }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { rightMargin = dp(8) })
                row.addView(label(this, "Gaps", 14f, true), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { rightMargin = dp(7) })
                row.addView(gapSlider(null), LinearLayout.LayoutParams(0, dp(44), 1f))
                row.addView(tune { toggle("fill") { fillPanel(this, it) } }, LinearLayout.LayoutParams(dp(42), dp(42)))
            }
            Tool.LASSO -> {
                row.setPadding(dp(4), 0, dp(3), 0)
                row.addView(lassoKinds(this), LinearLayout.LayoutParams(0, dp(42), 1f))
                fun act(i: Int, n: String, f: () -> Unit) = row.addView(IconButton(this, i, n, glyph = 20f).apply { setOnClickListener { f() } }, LinearLayout.LayoutParams(dp(40), dp(42)))
                if (doc?.selection != null) { act(R.drawable.ic_transform, "Move, scale and bend the selection") { paintable()?.let { lift(it, null) } }; act(R.drawable.ic_close, "Deselect") { choose(null) } }
                act(R.drawable.ic_tune, "More settings") { toggle("lasso") { lassoPanel(this, it) } }
            }
            else -> return
        }
        strip.addView(row, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { leftMargin = dp(53) })
    }

    fun sizeSlider(b: Brush, title: String?) = AeroSlider(this, title, 1f, b.maxSize, b.size, true) { if (it < 9.95f) "%.1f px".format(it) else "${it.roundToInt()} px" }.apply {
        if (title == null) contentDescription = "Pen size"
        onChange = { b.size = it; canvas.sizePreview = it }
        onGrab = { canvas.sizePreview = if (it) b.size else null }
        onRelease = { canvas.sizePreview = null; Thread { Sprite.prepare(b.tip, b.size) }.start() }
    }

    fun gapSlider(title: String?) = AeroSlider(this, title, 0f, 160f, settings.fillGap, false) { if (it < .5f) "off" else "${it.roundToInt()} px" }.apply {
        if (title == null) contentDescription = "Close gaps up to"
        onChange = { settings.fillGap = if (it < .5f) 0f else it; canvas.sizePreview = it }
        onGrab = { canvas.sizePreview = if (it) settings.fillGap else null }
        onRelease = { canvas.sizePreview = null }
    }

    /** Makes the pen in use larger or smaller. */
    fun resize(k: Float) { val b = activePen; b.size = (b.size * k).coerceIn(1f, b.maxSize); buildStrip(); canvas.invalidate() }

    fun useColor(c: Int, final: Boolean) {
        val v = c or (0xFF shl 24)
        canvas.color = v; settings.color = v; orb.color = v
        if (final) settings.useColor(v)
        if (canvas.tool == Tool.ERASER) pickTool(Tool.BRUSH)
        if (live != null && settings.fillPick in 0..3) relook()
        canvas.invalidate()
    }

    fun setFingers(draw: Boolean, tell: Boolean) {
        canvas.fingerDraws = draw; settings.fingerDraws = draw
        handB.isSelected = !draw
        handB.contentDescription = if (draw) "Let fingers only move the canvas" else "Let fingers draw"; handB.tooltipText = handB.contentDescription
        if (tell) say(if (draw) "Fingers draw" else "Fingers move")
    }

    // ---------------------------------------------------------------- panels, sheets and notes

    /** The page behind the button for perspective that was open last. */
    fun openGuides(swap: Boolean = false) = if (guide == EFFECTS) toggle("filter", swap) { filterPanel(this, it) } else toggle("perspective", swap) { guidesPanel(this, it) }

    /** [swap]: it takes the place of another one that looks like a page of the same panel. */
    fun toggle(id: String, swap: Boolean = false, make: (Panel) -> Unit) {
        val same = panelId == id && panel != null
        if (same) (panel?.parent as? Sizer)?.let { if (it.tucked) { it.back(); return } }   // it is only out of sight
        closePanel()
        if (same || doc == null) return
        if (id != "fill" && id != "color") settle()
        val p = Panel(this, "", dp(if (id == "pen" || id == "layers") 440 else 400)) { closePanel() }
        canvas.watching = id == "filter"
        val holder = show(p, id, make)
        canvas.editPoints = id == "perspective" && guide < POSE; canvas.editPose = id == "perspective" && guide == POSE; canvas.editFace = id == "perspective" && guide == FACE; canvas.editSky = id == "sky" || canvas.fillSky != null; undoable()
        if (!swap) { holder.alpha = 0f; holder.translationY = dp(18f); holder.animate().alpha(1f).translationY(0f).setDuration(150).start() }
    }

    /** Rebuilds the open panel in place, keeping its scroll position natural for short lists. */
    fun refreshPanel(id: String, make: (Panel) -> Unit) {
        val p = panel ?: return
        if (panelId != id) return
        p.body.removeAllViews(); p.actions.removeAllViews(); p.tabs(null); p.pin(null); fill(p, id, make)
    }

    fun showing(id: String) = panel != null && panelId == id

    fun closePanel() {
        val p = panel ?: return; val was = panelId
        if (panelId == "color") settings.useColor(canvas.color)
        hideKeyboard(); (p.parent as? View)?.let { (it.parent as? ViewGroup)?.removeView(it) }; panel = null; panelId = ""; panelMake = null; canvas.editPoints = false; canvas.editPose = false; canvas.editFace = false; canvas.editSky = canvas.fillSky != null; canvas.skyLayer = null; undoable()
        if (was == "pen") penFind = null; if (was == "tone") endTone(); if (was == "filter") { sieve.close(); canvas.watching = false }
        settings.save()
    }

    fun openSheet(title: String, onCancel: () -> Unit = {}, make: (Panel) -> Unit) {
        closeSheet()
        val back = FrameLayout(this).apply { setBackgroundColor(Aero.t(0x40093A5C)); isClickable = true; setOnClickListener { onCancel(); closeSheet() } }
        val p = Panel(this, title, dp(520)) { onCancel(); closeSheet() }
        make(p)
        val w = resources.displayMetrics.widthPixels
        back.addView(p, FrameLayout.LayoutParams(min(w - dp(24), dp(440)), WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(64) })
        ui.addView(back, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); back.elevation = dp(20f)
        sheet = back
    }

    fun closeSheet() { sheet?.let { hideKeyboard(); ui.removeView(it) }; sheet = null }

    fun showKeyboard(v: View) { v.requestFocus(); v.postDelayed({ getSystemService(InputMethodManager::class.java).showSoftInput(v, 0) }, 120) }
    private fun hideKeyboard() { currentFocus?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0); it.clearFocus() } }

    private val hideNote = Runnable { note.animate().alpha(0f).setDuration(160).withEndAction { note.visibility = View.GONE }.start() }

    fun say(s: String, action: String? = null, stay: Boolean = false, run: () -> Unit = {}) {
        main.removeCallbacks(hideNote); note.animate().cancel()
        noteText.text = s; noteAction.visibility = if (action != null) View.VISIBLE else View.GONE
        if (action != null) { noteAction.text = action; noteAction.setOnClickListener { hideNote.run(); run() } }
        note.elevation = dp(30f); note.bringToFront(); note.alpha = 1f; note.visibility = View.VISIBLE
        note.announceForAccessibility(s)
        if (!stay) main.postDelayed(hideNote, if (action != null) 5200 else 2600)
    }

    override fun onEffect(r: CanvasView.Revealed?) {
        if (steep.busy) say("Still at work") else if (r != null) say("${r.name} was made for ${r.layer.name}", if (steep.recipe != null) "Make it here" else null) { steep.brew() }
        else say("Choose an effect first", "Effects") { if (!showing("pen")) toggle("pen") { penPanel(this, it) } }
    }
    override fun onMessage(s: String) { val l = doc?.activeLayer; if (s == LOCKED && l != null) say(s, "Unlock") { unlock(l) } else say(s) }
    private fun unlock(l: Layer) { val d = doc ?: return; if (l !in d.layers || !l.locked) return; settle(); d.history.push(Setting(true, false) { l.locked = it }); l.locked = false; d.active = d.layers.indexOf(l); afterChange(); refreshPanel("layers") { layersPanel(this, it) } }

    // ---------------------------------------------------------------- canvas callbacks

    /** A panel that has been moved out of the way stays open while one draws, unless it changes the drawing itself. */
    private val stays get() = settings.spots[spotKey()] != null && panelId in STAYING
    private val thumbs = Runnable { if (showing("layers") && !canvas.stroking) refreshPanel("layers") { layersPanel(this, it) } }
    override fun onCanvasTouched() { if (panel != null && !stays && !(panelId == "fill" && settings.fillGradient) && panelId != "perspective" && panelId != "sky" && canvas.frame == null) closePanel(); hideKeyboard() }

    override fun onSkyColor(i: Int) { if (canvas.fillSky != null) { fillStop = if (fillStop == i) -1 else i; if (panelId == "fill") refreshPanel("fill") { fillPanel(this, it) } else toggle("fill") { fillPanel(this, it) }; return }; skyColor = if (skyColor == i) -1 else i; refreshPanel("sky") { skyPanel(this, it) } }
    override fun onSkyPulled() = skyChanged(this)
    override fun onFigure() { doc?.changed = true; historyChanged(); refreshPanel("perspective") { guidesPanel(this, it) } }

    override fun onEdit(e: Edit) { settle(); doc?.history?.push(e); if (showing("layers")) { main.removeCallbacks(thumbs); main.postDelayed(thumbs, 500) } }

    override fun onNothing(x: Float, y: Float) {
        val d = doc ?: return; val s = d.selection
        if (s != null && s[Math.floor(x.toDouble()).toInt(), Math.floor(y.toDouble()).toInt()] < 128) say("Outside the selection", "Deselect") { choose(null) }
        else if (d.activeLayer.keepsShape) say("Transparency locked")
    }

    // ---------------------------------------------------------------- edits that can still be changed

    private var live: Live? = null; private var shade: FloodFill.Shade? = null
    /** What the panel for colors says now. */
    var tone = Tone(); private set
    val sieve = Sieve(this)
    /** What G'MIC makes for the Filter pen. */
    val steep = Sieve(this, true)
    private var toned: Live? = null; private var untoned: HashMap<Long, Bitmap?>? = null
    /** The darkest and the lightest tone of what would be recolored, before anything was done to it. */
    fun tones(): Pair<Float, Float> { span0?.let { return it }; val d = doc ?: return 0f to 1f; val l = d.activeLayer; val s = d.selection; return Duo.span(untoned ?: l.tiles.keys.filter { s?.outside(it) != true }.associateWith { d.pixels(l, it) }, s, l.fill?.takeIf { s == null }?.colors.orEmpty()).also { if (untoned != null) span0 = it } }
    private var span0: Pair<Float, Float>? = null
    /** Two colors: whether pale tones are pulled apart. */
    var enhance = true

    /** Whatever could still be changed stays as it is from here on. */
    fun settle() {
        canvas.finishCopies()
        live?.finish(); live = null; shade = null; fillStop = -1
        if (canvas.fillSky != null) { canvas.fillSky = null; canvas.editSky = panelId == "sky"; canvas.skyStop = -1; if (panelId == "fill") main.post { refreshPanel("fill") { fillPanel(this, it) } } }
        if (toned != null) endTone()
        sieve.end()
    }

    internal fun follow(l: Layer, was: HashMap<Long, Bitmap?>, make: () -> (Long) -> Bitmap?) =
        Live(doc!!, l, was, work, { android.graphics.Rect().also { canvas.visible().roundOut(it) } }, { canvas.invalidate(); soon() }, make)

    override fun onFillPulled() { live?.refresh() }

    /** The gradient of the last filled shape takes on what the panel says now. */
    fun relook() {
        val g = canvas.fillSky ?: return; val t = fillLook(this); g.colors.clear(); g.colors.addAll(t.colors); g.at.clear(); g.at.addAll(t.at)
        if (g.round != t.round) { g.round = t.round; shade?.let { span(g, it.box) } }
        canvas.invalidate(); live?.refresh()
    }

    /** Lays a gradient over a shape: from its upper to its lower edge, or from its middle outwards. */
    private fun span(g: Backdrop, b: RectF) {
        if (g.round) { g.x0 = b.centerX(); g.y0 = b.centerY(); g.x1 = b.centerX() + max(b.width(), b.height()) * .55f; g.y1 = b.centerY() }
        else { g.x0 = b.centerX(); g.y0 = b.top; g.x1 = b.centerX(); g.y1 = b.bottom }
    }

    fun setGradient(on: Boolean) { settle(); settings.fillGradient = on; canvas.fillsAlong = on; buildStrip(); refreshPanel("fill") { fillPanel(this, it) } }

    /** Hue, saturation, brightness and contrast of the active layer, or of what is selected on it; or two colors for all of it. */
    fun retone(t: Tone) {
        val d = doc ?: return; tone = t
        if (toned == null) {
            if (t.plain) return
            val l = paintable() ?: return; val s = d.selection; val was = HashMap<Long, Bitmap?>()
            for (k in l.tiles.keys.toList()) if (s?.outside(k) != true) was[k] = d.pixels(l, k)
            val f = l.fill?.takeIf { s == null }; val before = f?.colors?.toList()
            if (was.isEmpty() && f == null) return
            d.history.push(Group(listOfNotNull(TileEdit(l, HashMap(was)), f?.let { Swap(before!!, { it.colors.toList() }, { c -> it.colors.clear(); it.colors.addAll(c) }) })))
            recolor = if (f != null) { q -> f.colors.clear(); f.colors.addAll(before!!.map { q.argb(it) }) } else null
            untoned = was; toned = follow(l, was) { val now = tone; { k -> was[k]?.let { if (now.plain) it else now.tile(it, s?.cover(k)) } } }
        }
        recolor?.invoke(t); canvas.invalidate(); toned!!.refresh()
    }
    private var recolor: ((Tone) -> Unit)? = null

    fun endTone() {
        val l = toned ?: return; l.finish(); toned = null; untoned = null; span0 = null; recolor = null
        if (tone.plain && l.alive) doc?.history?.drop()
        tone = Tone(); refreshPanel("tone") { tonePanel(this, it) }
    }

    // ---------------------------------------------------------------- selecting

    /** How the next lasso joins the one before. */
    var lassoWay = Selection.Way.NEW

    fun choose(s: Selection?) {
        val d = doc ?: return; val was = d.selection; if (was === s) return
        settle(); d.history.push(Setting(was, s) { d.selection = it }); d.selection = s; selectionChanged()
    }

    private fun selectionChanged() { canvas.invalidate(); if (canvas.tool == Tool.LASSO) buildStrip(); refreshPanel("lasso") { lassoPanel(this, it) } }

    private fun join(make: () -> Pair<Selection?, Boolean>) {
        val d = doc ?: return; val was = d.selection; val way = lassoWay; settle(); canvas.busy = true
        work.execute {
            val (s, open) = try { make() } catch (e: OutOfMemoryError) { null to false }
            val sum = if (s == null) null else if (was == null) s.takeIf { way != Selection.Way.TAKE } else was.with(s, way)
            sum?.outline   // worked out here, so that the screen need not wait for it
            main.post { canvas.busy = false; if (s != null) { choose(sum?.takeIf { !it.empty }); if (open) say("Open area", "Undo") { undo() } }; canvas.invalidate() }
        }
    }

    override fun onLasso(path: android.graphics.Path) = join { Selection.of(path) to false }
    override fun onLassoAt(x: Float, y: Float) {
        val d = doc ?: return; val l = d.activeLayer; val s = settings; val r = android.graphics.Rect(); canvas.visible().roundOut(r)
        join { FloodFill.area(d, l, x, y, r, s.fillGap, s.fillTolerance, s.fillGrow, s.fillAll, s.fillShading) }
    }
    override fun onLassoCleared() { if (lassoWay == Selection.Way.NEW) choose(null) }

    /** What is selected, or the whole layer, on a layer of its own. */
    fun copyToLayer() {
        val d = doc ?: return; val l = d.activeLayer; settle()
        val f = Render.lift(d, l, null, d.selection) ?: return; f.lift!!.cut.undo(d); f.prepare()
        val n = d.newLayer("${l.name} copy"); val at = d.above(d.active); d.layers.add(at, n); d.active = at
        val e = Render.stamp(d, n, f.matrix, f.bounds) { f.draw(it) }; d.history.push(Group(listOfNotNull(AddLayer(n, at), e))); afterChange(); say("On a new layer")
    }

    fun eraseSelected() { val d = doc ?: return; val l = paintable() ?: return; val s = d.selection ?: return; if (l.keepsShape) { say("Transparency locked"); return }; Render.erase(d, l, s)?.let { onEdit(it) }; canvas.invalidate() }

    override fun onViewChanged() {
        val z = canvas.zoom; val a = (doc?.view?.angle ?: 0f).roundToInt()
        val s = if (z < .0995f) "%.1f%%".format(z * 100) else "${(z * 100).roundToInt()}%"
        zoomChip.text = if (doc?.view?.angle == 0f) s else "$s   $a°"
        zoomChip.contentDescription = if (a != 0) "Zoom $s, turned $a degrees. Tap to straighten" else "Zoom $s. Tap for 100 percent, hold to see everything"
        placeChip()
    }

    override fun onPenSeen() {
        if (settings.penKnown) return
        settings.penKnown = true
        if (canvas.fingerDraws) { setFingers(false, false); say("Fingers move") }
    }

    override fun onUndoGesture(redo: Boolean) { if (redo) redo() else undo() }

    override fun onPicked(color: Int, final: Boolean) {
        orb.color = color
        if (final) { useColor(color, true); pickTool(Tool.BRUSH); refreshPanel("color") { colorPanel(this, it) } }
    }

    /** While the movable figure or the head is being changed, undo and redo are about that first. */
    private val posed: Steps? get() = doc?.pose?.takeIf { canvas.editPose && it.on && it.solid } ?: doc?.face?.takeIf { canvas.editFace && it.on }

    fun undo() { settle(); if (canvas.busy || canvas.stroking || canvas.floating != null) return; if (posed?.undo() == true) { onFigure(); canvas.invalidate() } else { doc?.history?.undo(); afterChange() } }
    fun redo() { settle(); if (canvas.busy || canvas.stroking || canvas.floating != null) return; if (posed?.redo() == true) { onFigure(); canvas.invalidate() } else { doc?.history?.redo(); afterChange() } }

    fun afterChange() {
        canvas.invalidate(); refreshPanel("layers") { layersPanel(this, it) }; if (canvas.tool == Tool.LASSO) buildStrip(); refreshPanel("lasso") { lassoPanel(this, it) }
        refreshPanel("paper") { paperPanel(this, it) }
        if (panelId == "sky") { val l = canvas.skyLayer; if (l != null && (l.fill == null || l !in doc!!.layers)) closePanel() else { skySeen(null); refreshPanel("sky") { skyPanel(this, it) } } }
    }

    private fun undoable() { undoB.isEnabled = doc?.history?.canUndo == true || posed?.canUndo == true; undo2B.isEnabled = undoB.isEnabled; redoB.isEnabled = doc?.history?.canRedo == true || posed?.canRedo == true }

    private fun historyChanged() {
        undoable(); soon()
    }

    /** Saves in a moment. */
    fun soon() { main.removeCallbacks(autosave); main.postDelayed(autosave, 1500) }

    /** The active layer if it can be painted on; otherwise says why not. */
    fun paintable(): Layer? {
        val l = doc?.activeLayer ?: return null
        if (l.locked) { onMessage(LOCKED); return null }
        if (!l.visible) { say("Layer hidden"); return null }
        return l
    }

    override fun onFillAt(x: Float, y: Float, to: FloatArray?) {
        settle(); val d = doc ?: return; val l = paintable() ?: return
        val v = canvas.visible(); val r = android.graphics.Rect(); v.roundOut(r)
        canvas.busy = true
        val spin = Runnable { say("Filling…", stay = true) }
        main.postDelayed(spin, 250)
        val c = canvas.color; val s = settings
        val g = if (s.fillGradient) fillLook(this) else null
        work.execute {
            val res = try { FloodFill.run(d, l, x, y, r, s.fillGap, s.fillTolerance, s.fillGrow, s.fillAll, c, s.fillOpacity, s.fillShading, if (g == null) null else { box -> if (to != null) { g.x0 = x; g.y0 = y; g.x1 = to[0]; g.y1 = to[1] } else span(g, box); g }) } catch (e: OutOfMemoryError) { null }
            main.post {
                canvas.busy = false; main.removeCallbacks(spin)
                val e = (res?.edit as? FloodFill.PendingFill)?.apply()
                if (note.visibility == View.VISIBLE && noteText.text == "Filling…") hideNote.run()
                if (e != null) onEdit(e) else if (res != null) onNothing(x, y)
                val sh = res?.shade
                if (e != null && sh != null && g != null) {
                    shade = sh; live = follow(l, sh.old) { val now = g.copy(); val o = settings.fillOpacity; { k -> sh.tile(k, now, o) } }
                    canvas.fillSky = g; canvas.skyStop = -1; canvas.editSky = true; refreshPanel("fill") { fillPanel(this, it) }
                }
                if (res == null) say("Zoom in to fill")
                else if (e == null) {}
                else if (res.leaked && d.selection == null) say("Open area", "Undo") { undo() }
                canvas.invalidate()
            }
        }
    }

    // ---------------------------------------------------------------- text and images

    override fun onTextAt(x: Float, y: Float) {
        if (paintable() == null) return
        textSheet(this, null) { s ->
            canvas.floating = FloatingText(s, settings.text, canvas.color, dp(30f) / canvas.zoom, faces).also { it.cx = x; it.cy = y; it.angle = -doc!!.view.angle }
            startPlacing()
        }
    }

    override fun onFloatingTapped() { (canvas.floating as? FloatingText)?.let { editText(it) } }

    private fun editText(f: FloatingText) = textSheet(this, f.text) { s -> f.text = s; f.color = canvas.color; f.rebuild(); canvas.invalidate() }

    private fun chooseImage() {
        closePanel()
        // no words of our own: Android's switch explains itself, and without it the system dialog takes over
        if (Browser.allowed()) openBrowser() else if (Browser.askAccess(this)) wantsBrowser = true else systemPicker()
    }

    fun openBrowser() {
        if (browser != null) return
        val b = Browser(this, { closeBrowser() }) { f -> closeBrowser(); importImage { ImageDecoder.createSource(f) } }
        root.addView(b, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); b.elevation = dp(24f); browser = b
        root.requestApplyInsets()
    }

    private fun closeBrowser() { browser?.let { root.removeView(it) }; browser = null; settings.save() }

    /** Android's own file dialog, opened with internal storage visible. Works without any permission. */
    private fun systemPicker() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra("android.content.extra.SHOW_ADVANCED", true)
        try { @Suppress("DEPRECATION") startActivityForResult(i, 1) } catch (e: Exception) { say("No file picker found") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(code, result, data)
        if (code == 1 && result == RESULT_OK) data?.data?.let { if (doc != null) importImage(it) else pendingImport = it }
        if (code == 2 && result == RESULT_OK) importFonts(data?.clipData?.let { c -> List(c.itemCount) { c.getItemAt(it).uri } } ?: listOfNotNull(data?.data))
    }

    // -- fonts of one's own

    /** Called when there are other fonts than before. */
    var onFonts: (() -> Unit)? = null

    fun pickFonts() {
        // file managers disagree about what a font is, so everything that could be one is offered
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true).putExtra("android.content.extra.SHOW_ADVANCED", true)
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("font/*", "application/font-sfnt", "application/x-font-ttf", "application/x-font-otf", "application/x-font-opentype", "application/x-font-truetype", "application/vnd.ms-opentype", "application/zip", "application/x-zip-compressed", "application/octet-stream"))
        try { @Suppress("DEPRECATION") startActivityForResult(i, 2) } catch (e: Exception) { say("No file picker found") }
    }

    internal fun importFonts(from: List<Uri>) {
        if (from.isEmpty()) return; faces.size; say("Loading…", stay = true)
        work.execute {
            val got = from.flatMap { u -> try { val name = contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: u.lastPathSegment ?: "font"
                contentResolver.openInputStream(u)?.use { fonts.fetch(name, it) }.orEmpty() } catch (e: Exception) { emptyList() } }
            main.post {
                for (o in fonts.take(got)) faces.add(o.face)
                if (got.isEmpty()) say("No usable font in there (.ttf, .otf or .zip)") else { settings.text.font = faces.size - fonts.all.size + fonts.all.indexOfFirst { it.file == got[0].file }; settings.save(); say(if (got.size == 1) got[0].name else "${got.size} fonts") }
                onFonts?.invoke()
            }
        }
    }

    /** Takes a font away again. Text that was painted with it stays as it is. */
    fun removeFont(o: Fonts.Own) {
        val i = faces.size - fonts.all.size + fonts.all.indexOf(o); fonts.remove(o); faces.removeAt(i); val s = settings.text; if (s.font == i) s.font = 0 else if (s.font > i) s.font--
        settings.save(); onFonts?.invoke()
    }

    private fun importImage(u: Uri) = importImage { ImageDecoder.createSource(contentResolver, u) }
    /** A picture that lies in a file. */
    fun importFile(f: File) { if (doc != null) importImage { ImageDecoder.createSource(f) } }

    private fun importImage(source: () -> ImageDecoder.Source) {
        say("Opening…", stay = true)
        work.execute {
            val b = try {
                ImageDecoder.decodeBitmap(source()) { d, info, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    d.setTargetColorSpace(android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB))
                    val m = max(info.size.width, info.size.height)
                    if (m > 6000) d.setTargetSize((info.size.width * 6000f / m).roundToInt().coerceAtLeast(1), (info.size.height * 6000f / m).roundToInt().coerceAtLeast(1))
                }
            } catch (e: Throwable) { null }
            main.post { hideNote.run(); if (b == null) say("Can't open image") else placeImage(b) }
        }
    }

    fun placeImage(b: Bitmap) {
        val v = doc?.view ?: return
        val w = canvas.width / v.zoom; val h = canvas.height / v.zoom
        canvas.floating = FloatingImage(b).also { it.cx = v.cx; it.cy = v.cy; it.angle = -v.angle; it.scale = min(1f, min(w * .82f / b.width, h * .6f / b.height)) }
        startPlacing()
    }

    private var placeBar: View? = null; private var placeWays: View? = null

    /** Takes a piece of a layer, or all of it, in hand: move, scale, turn, flip, copy or delete it. */
    fun lift(l: Layer, path: android.graphics.Path?) {
        val d = doc ?: return
        settle(); val f = Render.lift(d, l, path, if (path == null) d.selection else null) ?: return
        canvas.floating = f; startPlacing()
    }

    private fun startPlacing() {
        settle(); closePanel(); setBars(false); canvas.bending = 0
        val f = canvas.floating!!
        val ways = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(5), dp(4), dp(5), dp(4)); background = Glass(dp(25f)); Aero.shadow(this, 8f); isClickable = true }
        ways.addView(Segments(this, listOf("Move, scale and turn", "Perspective: pull the corners", "Turn in 3D"), listOf(R.drawable.ic_transform, R.drawable.ic_quad, R.drawable.ic_rotate3d), 0) { canvas.bending = it; if (it == 2) say("Drag to turn it in space") else if (it == 1) say("Pull the corners") }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        ways.addView(IconButton(this, R.drawable.ic_undo, "Straighten it again", glyph = 19f).apply { setOnClickListener { f.unbend(); canvas.invalidate() } }, LinearLayout.LayoutParams(dp(44), dp(42)).apply { leftMargin = dp(4) })
        bottom.addView(ways, LinearLayout.LayoutParams(min(dp(260), bottom.width.takeIf { it > 0 } ?: dp(260)), WRAP_CONTENT).apply { bottomMargin = dp(8) }); placeWays = ways
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(6), dp(8), dp(6)); background = Glass(dp(29f)); Aero.shadow(this, 8f) }
        fun button(name: String, icon: Int, wide: Boolean = false, kind: Gel.Kind = Gel.Kind.CLEAR, run: (TextView) -> Unit) {
            lateinit var v: TextView
            v = gelButton(this, name, kind, icon) { run(v) }; v.setPadding(0, 0, 0, dp(1))
            bar.addView(v, LinearLayout.LayoutParams(0, dp(46), if (wide) 1.5f else 1f).apply { if (bar.childCount > 0) leftMargin = dp(6) })
        }
        button("Cancel", R.drawable.ic_close) { cancelPlacing() }
        if (f is FloatingText) button("Edit", R.drawable.ic_edit) { editText(f) }
        else button("Flip", R.drawable.ic_mirror) { f.flip = !f.flip; canvas.invalidate() }
        f.lift?.let { up ->
            button("Keep the original", R.drawable.ic_copy) { v ->
                up.copying = !up.copying; up.cut.undo(doc!!); v.background = Gel(if (up.copying) Gel.Kind.AQUA else Gel.Kind.CLEAR, dp(23f))
                canvas.invalidate()
            }
            button("Delete", R.drawable.ic_trash) { if (up.copying) up.cut.redo(doc!!); canvas.floating = null; endPlacing(); doc!!.history.push(up.cut); afterChange() }
        }
        button("Place", R.drawable.ic_check, true, Gel.Kind.LEAF) { place() }
        bottom.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)); placeBar = bar
    }

    private fun endPlacing() { if (canvas.bending > 0) hideNote.run(); canvas.floating = null; canvas.bending = 0; placeBar?.let { bottom.removeView(it) }; placeWays?.let { bottom.removeView(it) }; placeBar = null; placeWays = null; setBars(true); buildStrip() }
    fun cancelPlacing() {
        canvas.floating?.lift?.let { if (!it.copying) it.cut.undo(doc!!) }
        endPlacing(); canvas.invalidate()
    }

    fun place() {
        val d = doc ?: return; val f = canvas.floating ?: return
        val up = f.lift
        if (up != null) {
            (f as FloatingImage).prepare()
            val e = Render.stamp(d, up.layer, f.matrix, f.bounds) { f.draw(it) }
            val s = d.selection; d.selection = null   // the piece is no longer where it was selected
            d.history.push(Group(listOfNotNull(if (up.copying) null else up.cut, e, s?.let { Setting(it, null) { x: Selection? -> d.selection = x } })))
        } else if (f is FloatingImage) {
            f.prepare()
            val l = d.newLayer("Image ${d.nextLayerId}")
            // one goes on drawing above the image, on the layer one was on if nothing is on it yet
            val was = d.active; val here = d.activeLayer; val fresh = here.tiles.isEmpty() && here.fill == null && !here.clip && !here.locked && here.visible
            val at = if (fresh) was else d.above(was); val all = if (fresh) listOf(l) else listOf(l, d.newLayer()); d.layers.addAll(at, all); d.active = at + 1
            val e = Render.stamp(d, l, f.matrix, f.bounds) { f.draw(it) }; l.locked = true
            d.history.push(Group(listOfNotNull(AddLayers(all, at, was, at + 1), e))); endPlacing(); afterChange()
            say("The image is on a locked layer of its own", "Unlock") { unlock(l) }; return
        } else {
            val l = paintable() ?: return
            Render.stamp(d, l, f.matrix, f.bounds) { f.draw(it) }?.let { d.history.push(it) }
        }
        endPlacing(); afterChange()
    }

    /** The mannequin becomes ordinary lines in the pen color, on a layer of their own. */
    fun stampPose() {
        val d = doc ?: return; val q = d.pose; if (q.solid) { stampDoll(d, q); return }
        val lines = android.graphics.Path(); (q.path ?: return).transform(q.matrix, lines)
        val l = d.newLayer("Pose"); val at = d.above(d.active); d.layers.add(at, l); d.active = at; val r = RectF(); lines.computeBounds(r, true)
        val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND; strokeWidth = max(q.h * q.scale * .0028f, 1f); color = canvas.color }
        r.inset(-ink.strokeWidth, -ink.strokeWidth)
        val e = Render.stamp(d, l, android.graphics.Matrix(), r) { it.drawPath(lines, ink) }
        d.history.push(Group(listOfNotNull(AddLayer(l, at), e))); q.on = false; afterChange()
    }

    private fun stampDoll(d: Document, q: Pose) {
        q.doll.ready(this); val s = Contour().draw(q.doll, q.unit, q.cx, q.cy, q.angle, null, max(q.unit * .05f, 1f), true, 2f) ?: return
        val l = d.newLayer("Pose"); val at = d.above(d.active); d.layers.add(at, l); d.active = at; val m = android.graphics.Matrix(); s.on(m)
        val ink = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply { color = canvas.color or (0xFF shl 24) }
        val e = Render.stamp(d, l, android.graphics.Matrix(), RectF(s.x, s.y, s.x + s.lines.width * s.size, s.y + s.lines.height * s.size)) { it.drawBitmap(s.lines, m, ink) }
        d.history.push(Group(listOfNotNull(AddLayer(l, at), e))); q.on = false; afterChange()
    }

    /** The head becomes lines in the pen color, on a layer of their own and without its shadows and construction. */
    fun stampFace() {
        val d = doc ?: return; val f = d.face; Heads.load(this); val s = Portrait().draw(f, f.unit, f.cx, f.cy, f.angle, null, max(f.unit * .0011f * f.line, .8f), false, 2f) ?: return
        val l = d.newLayer("Face"); val at = d.above(d.active); d.layers.add(at, l); d.active = at; val m = android.graphics.Matrix(); s.on(m)
        val ink = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply { color = canvas.color or (0xFF shl 24) }
        val e = Render.stamp(d, l, android.graphics.Matrix(), RectF(s.x, s.y, s.x + s.lines.width * s.size, s.y + s.lines.height * s.size)) { it.drawBitmap(s.lines, m, ink) }
        d.history.push(Group(listOfNotNull(AddLayer(l, at), e))); f.on = false; afterChange()
    }

    // ---------------------------------------------------------------- export

    private var viewBefore: FloatArray? = null

    private fun startExport() {
        val d = doc ?: return
        settle(); closePanel()
        viewBefore = floatArrayOf(d.view.cx, d.view.cy, d.view.zoom, d.view.angle)
        val view = canvas.visible()
        val r = RectF(view)
        val content = d.contentBounds()?.let { RectF(it) }
        if (content != null) { val m = max(content.width(), content.height()) * .04f + 6f; content.inset(-m, -m); if (!r.intersect(content)) r.set(view) }
        if (r == view) r.inset(view.width() * .08f, view.height() * .16f)
        canvas.frameRatio = 0f; canvas.frame = r
        setBars(false)
        val p = Panel(this, "Export", dp(400)) { endExport() }
        show(p, "export") { exportPanel(this, it) }
        p.post { frameIntoView() }
    }

    /** The scenery that is being looked for, if any. */
    var scenery: SceneryTool? = null

    /** Opens a window into a made-up place. It is as large as what is on screen, within reason. */
    fun openScenery() {
        val d = doc ?: return; settle(); closePanel(); viewBefore = floatArrayOf(d.view.cx, d.view.cy, d.view.zoom, d.view.angle)
        val r = RectF(d.view.cx - canvas.width / 2f / d.view.zoom, d.view.cy - canvas.height / 2f / d.view.zoom, d.view.cx + canvas.width / 2f / d.view.zoom, d.view.cy + canvas.height / 2f / d.view.zoom)
        val long = max(r.width(), r.height()); val k = long.coerceIn(1000f, 2600f) / long; r.set(r.centerX() - r.width() * k / 2, r.centerY() - r.height() * k / 2, r.centerX() + r.width() * k / 2, r.centerY() + r.height() * k / 2)
        canvas.frameRatio = 0f; canvas.frame = r; canvas.looking = true; setBars(false); val t = SceneryTool(this); scenery = t; frameChanged = { t.changed(true) }
        val p = Panel(this, "Scenery", dp(400)) { endScenery() }; show(p, "scenery") { sceneryPanel(this, it) }; p.post { frameIntoView(); t.changed() }
    }

    fun endScenery() { scenery?.end(); scenery = null; canvas.looking = false; endExport() }

    override fun onLook(dx: Float, dy: Float, k: Float, turn: Float, end: Boolean) {
        val t = scenery ?: return; val f = canvas.frame ?: return; val s = t.spec; val wide = min(f.width(), f.height()) * (doc?.view?.zoom ?: 1f)
        // two fingers on the same spot have no distance
        if (!(dx.isFinite() && dy.isFinite() && k.isFinite() && k > 0f && turn.isFinite() && wide > 1f)) { if (end) t.changed(); return }
        s.turn = Math.IEEEremainder((s.turn - dx / wide * 52f / s.near).toDouble(), 360.0).toFloat(); s.rise = (s.rise + dy / wide * 52f / s.near).coerceIn(-30f, 40f); s.near = (s.near * k).coerceIn(.5f, 3f); s.tilt = (s.tilt - turn).coerceIn(-25f, 25f)
        t.changed(!end); if (end) refreshPanel("scenery") { sceneryPanel(this, it) }
    }

    /** Paints what is in the window, at full size, as layers above the one in use. */
    fun paintScenery() {
        val d = doc ?: return; val t = scenery ?: return; val s = t.spec.copy(); val f = RectF(canvas.frame ?: return); val apart = settings.sceneApart; endScenery(); settings.save()
        // one pixel of the picture is one of the canvas, unless that would be too many
        val left = floor(f.left); val top = floor(f.top); val fw = f.width().roundToInt().coerceAtLeast(16); val fh = f.height().roundToInt().coerceAtLeast(16); val full = min(1f, kotlin.math.sqrt(5.0e6f / (fw.toFloat() * fh)))
        canvas.busy = true; say("Painting…", stay = true)
        work.execute {
            val made = ArrayList<Layer>(); var err: String? = null; var lines: FloatArray? = null
            // where memory is short, a little smaller is better than nothing
            for (part in floatArrayOf(1f, .7f, .5f)) { made.clear(); err = null; val k = full * part; val w = (fw * k).roundToInt(); val h = (fh * k).roundToInt(); try {
                val m = android.graphics.Matrix().apply { setScale(fw / w.toFloat(), fh / h.toFloat()); postTranslate(left, top) }; val ink = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG); val all = RectF(0f, 0f, w.toFloat(), h.toFloat()); val place = Scenery(s, w, h)
                place.paint(apart) { q ->
                    val b = SceneryTool.bitmap(q.px, w, h); val l = d.newLayer(q.name).apply { clip = q.clip }; Render.stamp(d, l, m, all) { c -> c.drawBitmap(b, 0f, 0f, if (k < 1f) ink else null) }; b.recycle()
                    if (l.tiles.isNotEmpty() || !q.clip) made.add(l); main.post { say("Painting ${q.name.substringBefore(':').lowercase()}…", stay = true) }
                }
                lines = place.vanishing().also { v -> for (i in v.indices) v[i] /= k }; break
            } catch (e: Throwable) { android.util.Log.e("AquaDraw", "scenery ${s.toJson()}", e); made.clear(); if (SceneryTool.short(e)) err = "Too large" else { err = "Not painted"; break } } }
            main.post {
                canvas.busy = false; hideNote.run(); if (err != null) { say(err!!); return@post }
                val at = d.above(d.active); d.layers.addAll(at, made); d.active = d.layers.indexOf(made.last { !it.clip }); d.history.push(Group(made.mapIndexed { i, l -> AddLayer(l, at + i) }))
                // strokes can follow the walls: three points are waiting where these walls lead to
                val g = d.perspective; val v = lines; if (v != null && g.count == 0) { for (i in 0..2) { g.x[i] = left + v[i * 2]; g.y[i] = top + v[i * 2 + 1] }; g.kept = 3 }
                d.changed = true; soon(); afterChange(); say("Painted")
            }
        }
    }

    /** Moves the canvas so that the export frame sits in the free space above the panel. */
    fun frameIntoView() {
        val r = canvas.frame ?: return; val p = panel ?: return
        val at = IntArray(2); p.getLocationInWindow(at)
        val gap = dp(26f); val low = isLow()
        if (settings.spots[spotKey()] != null) { besidePanel(r, at[0].toFloat(), at[1].toFloat(), p.width, p.height, gap); return }
        val left = ui.paddingLeft + gap; val top = ui.paddingTop + gap
        val w = (if (low) at[0].toFloat() else canvas.width - ui.paddingRight.toFloat()) - gap - left
        val h = (if (low) canvas.height - ui.paddingBottom.toFloat() else at[1].toFloat()) - gap - top
        if (h < dp(80f) || w < dp(80f)) return
        val z = min(min(w / r.width(), h / r.height()), 8f)
        canvas.glide(r.centerX() + (canvas.width / 2f - (left + w / 2f)) / z, r.centerY() + (canvas.height / 2f - (top + h / 2f)) / z, z, 0f)
    }

    /** The same where the panel lies anywhere: on that side of it where the frame can be largest. */
    private fun besidePanel(r: RectF, x: Float, y: Float, w: Int, h: Int, gap: Float) {
        val a = RectF(ui.paddingLeft + gap, ui.paddingTop + gap, canvas.width - ui.paddingRight - gap, canvas.height - ui.paddingBottom - gap)
        fun fit(q: RectF) = min(min(q.width() / r.width(), q.height() / r.height()), 8f)
        val q = listOf(RectF(a.left, a.top, x - gap, a.bottom), RectF(x + w + gap, a.top, a.right, a.bottom), RectF(a.left, a.top, a.right, y - gap), RectF(a.left, y + h + gap, a.right, a.bottom)).filter { it.width() > dp(80f) && it.height() > dp(80f) }.maxByOrNull { fit(it) } ?: return
        val z = fit(q); canvas.glide(r.centerX() + (canvas.width / 2f - q.centerX()) / z, r.centerY() + (canvas.height / 2f - q.centerY()) / z, z, 0f)
    }

    fun endExport() {
        canvas.frame = null; closePanel(); setBars(true); frameChanged = null
        viewBefore?.let { canvas.glide(it[0], it[1], it[2], it[3]) }; viewBefore = null
    }
    var frameChanged: (() -> Unit)? = null
    override fun onFrameChanged() { frameChanged?.invoke() }

    /** Saves the framed part with all its layers for Photoshop and other drawing programs. Nothing leaves the phone. */
    fun exportPsd(w: Int, h: Int, share: Boolean) {
        val d = doc ?: return; val r = RectF(canvas.frame ?: return); settle()
        canvas.busy = true; say("Saving…", stay = true)
        work.execute {
            var err: String? = null; var uri: Uri? = null
            try {
                val name = "AquaDraw_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date()) + ".psd"
                val v = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, name); put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream"); put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/AquaDraw"); put(MediaStore.Downloads.IS_PENDING, 1) }
                val u = contentResolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v) ?: throw java.io.IOException("no entry"); uri = u
                contentResolver.openOutputStream(u)!!.use { Psd.write(d, r, w, h, cacheDir, it) }
                contentResolver.update(u, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            } catch (e: OutOfMemoryError) { err = "Too large" }
            catch (e: Exception) { android.util.Log.e("AquaDraw", "psd", e); err = "Not saved" }
            if (err != null) uri?.let { try { contentResolver.delete(it, null, null) } catch (_: Exception) {} }
            main.post {
                canvas.busy = false; if (err != null) { say(err); return@post }
                endExport(); val send = { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/vnd.adobe.photoshop").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) }
                say(if (WINDOWS) "Saved in Downloads\\AquaDraw" else "Saved in Download/AquaDraw", if (share) null else SHARE) { send() }; if (share) send()
            }
        }
    }

    fun export(w: Int, h: Int, png: Boolean, quality: Int, transparent: Boolean, share: Boolean) {
        val d = doc ?: return; val r = RectF(canvas.frame ?: return)
        canvas.busy = true; say("Saving…", stay = true)
        work.execute {
            var err: String? = null; var uri: Uri? = null
            try {
                val b = Render.region(d, r, w, h, png && transparent)
                val name = "AquaDraw_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date()) + if (png) ".png" else ".jpg"
                val v = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, if (png) "image/png" else "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AquaDraw"); put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val u = contentResolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v) ?: throw java.io.IOException("no entry")
                contentResolver.openOutputStream(u)!!.use { if (!b.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, quality, it)) throw java.io.IOException("encode") }
                contentResolver.update(u, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
                uri = u
            } catch (e: OutOfMemoryError) { err = "Too large" }
            catch (e: Exception) { android.util.Log.e("AquaDraw", "export", e); err = "Not saved" }
            main.post {
                canvas.busy = false
                if (err != null) { say(err); return@post }
                endExport()
                val send = {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(if (png) "image/png" else "image/jpeg").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
                }
                say(if (WINDOWS) "Saved in Pictures\\AquaDraw" else "Saved", if (share) null else SHARE) { send() }
                if (share) send()
            }
        }
    }

    fun showAll() {
        val b = doc?.contentBounds() ?: return
        val z = min(min((canvas.width - dp(40f)) / b.width(), (canvas.height - dp(230f)) / b.height()), 2f)
        canvas.glide(b.exactCenterX(), b.exactCenterY() + dp(20f) / z, z, 0f)
    }

    // ---------------------------------------------------------------- drawings

    private val autosave = object : Runnable {
        override fun run() { if (canvas.stroking || canvas.drying || canvas.busy || canvas.floating != null) main.postDelayed(this, 700) else saveNow(false) { freeMemory(tileBudget) } }
    }

    fun saveNow(withThumb: Boolean, done: (() -> Unit)? = null) {
        val d = doc
        main.removeCallbacks(autosave)
        if (d == null) { done?.invoke(); return }
        canvas.cancelStroke()
        storage.save(d, if (withThumb) Render.thumbnail(d, dp(170)) else null, done)
    }

    private fun show(d: Document) {
        sieve.end(); steep.stop(); live = null; shade = null; toned = null; untoned = null; span0 = null; tone = Tone(); canvas.fillSky = null
        d.history.budget = historyBudget; d.history.onChange = { historyChanged() }
        canvas.show(d); settings.lastDrawing = d.dir.name; settings.save(); historyChanged()
        pendingImport?.let { pendingImport = null; importImage(it) }
        if (d.unseen) { d.unseen = false; canvas.post { if (doc === d) showAll() } }
    }

    /** Puts the example drawings that are not there into the gallery, beside everything else that goes on. */
    fun unpackExamples(which: List<String> = Examples.missing(storage.root), ready: (String) -> Unit = {}) {
        thread(isDaemon = true, priority = Thread.NORM_PRIORITY - 1) {
            Examples.unpack(applicationContext, storage.root, which) { id -> main.post { if (!isDestroyed) ready(id) } }; val all = Examples.missing(storage.root).none { it in which }
            main.post { if (!isDestroyed) { if (all) { settings.examples = Examples.EDITION; settings.save() }; refreshGallery() } }
        }
    }

    fun fresh() { show(storage.create("Drawing ${storage.list().count { !Examples.of(it.id) } + 1}")) }

    fun open(id: String) {
        if (doc?.dir?.name == id) { closeGallery(); return }
        val slow = Runnable { say("Opening…", stay = true) }
        main.postDelayed(slow, 300)
        storage.background({ storage.load(id, tileBudget) }) { d ->
            main.removeCallbacks(slow); if (noteText.text == "Opening…") hideNote.run()
            if (d != null) show(d) else fresh()
            closeGallery()
        }
    }

    fun openGallery() {
        settle(); closePanel()
        saveNow(true) {
            if (gallery != null) return@saveNow
            val g = galleryView(this)
            root.addView(g, 1, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); gallery = g
            ui.visibility = View.INVISIBLE
            root.requestApplyInsets()
            g.alpha = 0f; g.animate().alpha(1f).setDuration(160).start()
        }
    }

    fun refreshGallery() { if (gallery != null) { root.removeView(gallery); gallery = null; val g = galleryView(this); root.addView(g, 1, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); gallery = g; root.requestApplyInsets() } }

    fun closeGallery() { gallery?.let { root.removeView(it) }; gallery = null; ui.visibility = View.VISIBLE }

    /** Sheets belong to the overlay, which is hidden behind the gallery; lift it while one is open there. */
    fun gallerySheet(title: String, make: (Panel) -> Unit) {
        val hidden = listOf(topLeft, topRight, zoomChip, bottom)
        hidden.forEach { it.alpha = 0f }
        ui.visibility = View.VISIBLE
        openSheet(title, make = make)
        sheet?.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) { hidden.forEach { it.alpha = 1f }; if (gallery != null) ui.visibility = View.INVISIBLE }
        })
    }

    fun deleteDrawing(id: String) {
        val current = doc?.dir?.name == id
        storage.delete(id)
        if (current) { val next = storage.list().firstOrNull { it.id != id }; canvasDetach(); if (next != null) storage.background({ storage.load(next.id, tileBudget) }) { d -> if (d != null) show(d) else fresh() } else fresh() }
        storage.background({}) { refreshGallery() }
    }

    /** Makes sure a deleted drawing is not written back by a late autosave. */
    private fun canvasDetach() { main.removeCallbacks(autosave); doc?.history?.onChange = null }

    fun duplicateDrawing(id: String) = storage.duplicate(id) { refreshGallery() }

    fun renameCurrent(id: String, name: String) { if (doc?.dir?.name == id) doc?.name = name; storage.rename(id, name) { refreshGallery() } }
}
