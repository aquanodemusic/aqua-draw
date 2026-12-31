package com.wavecurve.draw

import android.app.Activity
import android.content.res.Resources
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.ViewRoot
import android.widget.EditText
import com.wavecurve.draw.ui.Tool
import io.github.humbleui.skija.BackendRenderTarget
import io.github.humbleui.skija.Bitmap
import io.github.humbleui.skija.ColorAlphaType
import io.github.humbleui.skija.ColorType
import io.github.humbleui.skija.DirectContext
import io.github.humbleui.skija.ImageInfo
import io.github.humbleui.skija.Surface
import io.github.humbleui.skija.SurfaceOrigin
import java.io.File
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.hypot

/** The window on Windows. AquaDraw.exe (window/window.c) starts [main] and calls the other functions when something happens. */
object Frame {
    // what the window can do
    @JvmStatic external fun open(title: String, at: IntArray, hard: Boolean): Boolean
    @JvmStatic external fun pump(ms: Int): Boolean
    @JvmStatic external fun wake()
    @JvmStatic external fun swap()
    @JvmStatic external fun blit(px: Long, w: Int, h: Int)
    @JvmStatic external fun cursor(type: Int)
    @JvmStatic external fun minimize()
    @JvmStatic external fun full()
    @JvmStatic external fun place(): IntArray
    @JvmStatic external fun copy(s: String)
    @JvmStatic external fun paste(): String?
    @JvmStatic external fun show(path: String)
    @JvmStatic external fun tell(s: String)
    @JvmStatic external fun folder(which: Int): String?
    @JvmStatic external fun memory(): Long
    @JvmStatic external fun pick(pictures: Boolean, many: Boolean): Array<String>?

    private lateinit var root: ViewRoot; private var app: MainActivity? = null; private var w = 0; private var h = 0; private var known = false
    private var gl: DirectContext? = null; private var hard = false; private var target: BackendRenderTarget? = null; private var surface: Surface? = null; private var soft: Bitmap? = null; private var look = PointerIcon.TYPE_ARROW
    private lateinit var home: File; private var ended = false; private var small = false

    @JvmStatic fun main(line: String) {
        home = File(System.getProperty("aqua.home") ?: folder(2)?.let { "$it\\AquaDraw" } ?: "${System.getProperty("user.home")}\\AquaDraw"); System.setProperty("aqua.home", home.path); folder(0)?.let { System.setProperty("aqua.pictures", it) }; folder(1)?.let { System.setProperty("aqua.downloads", it) }; System.setProperty("aqua.memory", memory().toString())
        Looper.prepareMain { wake() }; root = ViewRoot { wake() }; EditText.copy = Consumer { copy(it) }; EditText.paste = java.util.function.Supplier { paste() ?: "" }
        val at = try { File(home, "window.txt").readText().trim().split(' ').map { it.toInt() }.toIntArray().takeIf { it.size == 5 } } catch (_: Exception) { null } ?: IntArray(5)
        hard = open("AquaDraw", at, "--software" !in line)
        Activity.host = object : Activity.Host {
            // the dialog has a loop of its own, so it waits until whoever asked is done
            override fun pick(pictures: Boolean, many: Boolean, got: Consumer<List<File>>) { android.os.Handler(Looper.getMainLooper()).post { got.accept(Frame.pick(pictures, many)?.map { File(it) } ?: emptyList()) } }
            override fun show(f: File) = Frame.show(f.path)
            override fun minimize() = Frame.minimize()
        }
        val a = MainActivity(); app = a; a.create()
        while (true) { val wait = turn(); if (!pump(if (wait < 0) 5000 else wait.coerceAtMost(5000).toInt())) break }
        end(); System.exit(0)   // whatever still runs in the background is not needed any more
    }

    /** For the tests, which have no window. */
    internal fun sit(r: ViewRoot, a: MainActivity) { root = r; app = a; known = true }

    private var errors = 0
    /** One thing that goes wrong shouldn't cost anybody a drawing. */
    private inline fun safe(what: () -> Unit) { try { what() } catch (e: Throwable) { if (errors++ < 200) { System.err.println("-- ${java.util.Date()}"); e.printStackTrace() }; if (errors == 1 && app == null) throw e } }

    /** Does what is due and draws. Returns how long there is nothing to do. */
    private fun turn(): Long { var wait = -1L; safe { wait = Looper.run() }; if (known && !small && app != null && root.wantsFrame()) { safe { paint() }; return if (root.wantsFrame()) 0 else Looper.run().let { if (it < 0) -1 else it } }; return wait }

    private fun paint() {
        root.prepare()
        if (hard) {
            val c = gl ?: DirectContext.makeGL().also { gl = it }; val s = surface ?: run { val t = BackendRenderTarget.makeGL(w, h, 0, 8, 0, 0x8058); target = t; Surface.wrapBackendRenderTarget(c, t, SurfaceOrigin.BOTTOM_LEFT, ColorType.RGBA_8888, null)!!.also { surface = it } }
            root.draw(Canvas(s.canvas, w, h)); c.flushAndSubmit(s); swap()
        } else {
            val b = soft ?: Bitmap().apply { allocPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.PREMUL)); soft = this }
            root.draw(Canvas(io.github.humbleui.skija.Canvas(b), w, h)); blit(b.peekPixels()!!.addr, w, h)
        }
        val p = root.pointer(); if (p != look) { look = p; cursor(p) }
    }

    @JvmStatic fun size(width: Int, height: Int, dpi: Int) {
        if (width == w && height == h && known) { root.redrawAll(); return }
        if (!known) { val m = Resources.ONE.displayMetrics; m.density = dpi / 96f; m.scaledDensity = m.density; m.densityDpi = dpi * 160 / 96 }
        known = true; small = false; w = width; h = height; surface?.close(); surface = null; target?.close(); target = null; soft?.close(); soft = null; root.resize(w, h)
    }
    /** While the window is being moved or resized. */
    @JvmStatic fun tick() { turn() }

    // -- pens and fingers

    private class Down(val id: Int, val tool: Int, var at: MotionEvent.Point)
    private val downs = ArrayList<Down>(); private var since = 0L; private var pen = false; private val gone = HashSet<Int>()
    private fun ms(nanos: Long) = android.os.SystemClock.uptimeMillis() - (System.nanoTime() - nanos) / 1_000_000
    private fun send(action: Int, t: Long, buttons: Int, meta: Int, before: (MotionEvent) -> Unit = {}) { val e = MotionEvent.of(action, since, t, IntArray(downs.size) { downs[it].id }, IntArray(downs.size) { downs[it].tool }, Array(downs.size) { MotionEvent.Point().apply { val p = downs[it].at; x = p.x; y = p.y; pressure = p.pressure; tilt = p.tilt; orientation = p.orientation } }, buttons, meta); before(e); safe { root.touch(e) } }

    /** [action]: 0 down, 1 up, 2 moves, 3 taken away, 7 above the glass. [d]: x, y, pressure, tilt and direction, one after the other, the oldest first. */
    @JvmStatic fun pointer(action: Int, id: Int, tool: Int, d: FloatArray, t: LongArray, buttons: Int, meta: Int) {
        fun at(i: Int) = MotionEvent.Point(d[i * 5], d[i * 5 + 1], d[i * 5 + 2]).apply { tilt = d[i * 5 + 3]; orientation = d[i * 5 + 4] }
        val n = t.size; val time = ms(t[n - 1]); val isPen = tool != MotionEvent.TOOL_TYPE_FINGER
        if (action == 7) { if (isPen) safe { root.hover(MotionEvent.of(MotionEvent.ACTION_HOVER_MOVE, time, time, intArrayOf(id), intArrayOf(tool), arrayOf(at(n - 1)), buttons, meta)) }; return }
        val i = downs.indexOfFirst { it.id == id }
        when (action) {
            0 -> {
                if (i >= 0) return
                // a pen comes before a hand that rests on the glass
                if (!isPen && pen) { gone.add(id); return }
                if (isPen && downs.isNotEmpty()) { send(MotionEvent.ACTION_CANCEL, time, 0, meta); downs.forEach { gone.add(it.id) }; downs.clear() }
                if (mouse) return
                pen = isPen; val a = at(n - 1); if (isPen && a.pressure <= 0f) a.pressure = .01f; if (downs.isEmpty()) since = time; downs.add(Down(id, tool, a)); val k = downs.size - 1; send(if (k == 0) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN or (k shl 8), time, buttons, meta)
            }
            2 -> { if (i < 0) return; val now = downs[i]; now.at = at(n - 1); send(MotionEvent.ACTION_MOVE, time, buttons, meta) { e -> if (downs.size == 1) for (k in 0 until n - 1) e.before(arrayOf(at(k)), ms(t[k])) } }
            1 -> { if (i < 0) { gone.remove(id); return }; downs[i].at = MotionEvent.Point(d[(n - 1) * 5], d[(n - 1) * 5 + 1], if (isPen) 0f else 1f); send(if (downs.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP or (i shl 8), time, buttons, meta); downs.removeAt(i); if (downs.isEmpty()) pen = false }
            else -> { gone.remove(id); if (i < 0) return; send(MotionEvent.ACTION_CANCEL, time, buttons, meta); downs.forEach { if (it.id != id) gone.add(it.id) }; downs.clear(); pen = false }
        }
    }

    // -- the mouse

    private var mouse = false; private var space = false; private var panX = 0f; private var panY = 0f; private var pans = false
    @JvmStatic fun mouse(action: Int, d: FloatArray, t: LongArray, meta: Int) {
        val n = t.size; val x = d[(n - 1) * 2]; val y = d[(n - 1) * 2 + 1]; val time = ms(t[n - 1]); if (downs.isNotEmpty() && downs[0].tool != MotionEvent.TOOL_TYPE_MOUSE) return
        if (action == 0 && space) { pan(0, x, y); return }; if (pans) { if (action == 2) pan(2, x, y) else if (action != 7) pan(1, x, y); return }
        when (action) {
            7 -> safe { root.hover(MotionEvent.of(MotionEvent.ACTION_HOVER_MOVE, time, time, intArrayOf(0), intArrayOf(MotionEvent.TOOL_TYPE_MOUSE), arrayOf(MotionEvent.Point(x, y, 0f)), 0, meta)) }
            0 -> { downs.clear(); downs.add(Down(0, MotionEvent.TOOL_TYPE_MOUSE, MotionEvent.Point(x, y, 1f))); mouse = true; since = time; send(MotionEvent.ACTION_DOWN, time, 1, meta) }
            2 -> if (mouse) { downs[0].at = MotionEvent.Point(x, y, 1f); send(MotionEvent.ACTION_MOVE, time, 1, meta) { e -> for (k in 0 until n - 1) e.before(arrayOf(MotionEvent.Point(d[k * 2], d[k * 2 + 1], 1f)), ms(t[k])) } }
            else -> if (mouse) { downs[0].at = MotionEvent.Point(x, y, 1f); send(if (action == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_CANCEL, time, 0, meta); downs.clear(); mouse = false }
        }
    }
    /** The other mouse buttons, or the space bar and the left one, move the paper. */
    @JvmStatic fun pan(what: Int, x: Float, y: Float) { if (what == 0) { pans = true; panX = x; panY = y } else if (what == 1) pans = false else if (pans) { safe { app?.canvas?.takeIf { it.doc != null }?.pan(x - panX, y - panY) }; panX = x; panY = y } }
    @JvmStatic fun wheel(x: Float, y: Float, v: Float, h: Float, meta: Int) = safe { root.wheel(x, y, v, h, meta) }
    @JvmStatic fun leave() = safe { root.hover(null) }

    // -- keys

    private val codes = mapOf(0x08 to KeyEvent.KEYCODE_DEL, 0x09 to KeyEvent.KEYCODE_TAB, 0x0D to KeyEvent.KEYCODE_ENTER, 0x20 to KeyEvent.KEYCODE_SPACE, 0x23 to KeyEvent.KEYCODE_MOVE_END, 0x24 to KeyEvent.KEYCODE_MOVE_HOME, 0x25 to KeyEvent.KEYCODE_DPAD_LEFT, 0x26 to KeyEvent.KEYCODE_DPAD_UP, 0x27 to KeyEvent.KEYCODE_DPAD_RIGHT, 0x28 to KeyEvent.KEYCODE_DPAD_DOWN, 0x2E to KeyEvent.KEYCODE_FORWARD_DEL)
    /** [k] is one of Windows' own key numbers. True: that was for us. */
    @JvmStatic fun key(down: Boolean, k: Int, meta: Int): Boolean {
        val a = app ?: return false; val writes = root.focus is EditText
        if (k == 0x20 && !writes) { space = down; return true }; if (!down) return false; var used = true
        safe {
            if (k == 0x7A) full() else if (k == 0x1B) a.goBack()
            else { val c = codes[k] ?: if (k in 0x41..0x5A) KeyEvent.KEYCODE_A + k - 0x41 else 0; used = c != 0 && root.key(c, meta)
                if (!used) used = c != 0 && a.onKeyDown(c, KeyEvent(KeyEvent.ACTION_DOWN, c, meta))
                if (!used && !writes && meta and (KeyEvent.META_CTRL_ON or KeyEvent.META_ALT_ON) == 0 && a.doc != null) used = quick(a, k) }
        }
        return used
    }
    /** Single letters for what is needed most. */
    private fun quick(a: MainActivity, k: Int): Boolean {
        when (k) {
            0x42 -> a.pickTool(Tool.BRUSH); 0x45 -> a.pickTool(Tool.ERASER); 0x47 -> a.pickTool(Tool.FILL); 0x4C -> a.pickTool(Tool.LASSO); 0x54 -> a.pickTool(Tool.TEXT); 0x49 -> a.pickTool(Tool.PICK)
            0xDB, 0xBC, 0xBD, 0x6D -> a.resize(1 / 1.15f); 0xDD, 0xBE, 0xBB, 0x6B -> a.resize(1.15f)
            else -> return false
        }
        return true
    }
    private var high = 0
    @JvmStatic fun typed(c: Int) = safe { if (c in 0xD800..0xDBFF) high = c else { val s = if (c in 0xDC00..0xDFFF && high != 0) String(charArrayOf(high.toChar(), c.toChar())) else c.toChar().toString(); high = 0; if (c >= 32 && c != 127) root.typed(s) } }

    // -- the rest

    @JvmStatic fun focus(on: Boolean, minimized: Boolean) = safe { space = false; if (minimized) { small = true; app?.pause() } else if (on) small = false; root.redrawAll() }
    /** Pictures and fonts that are dropped on the window. */
    @JvmStatic fun drop(files: Array<String>) = safe { val a = app ?: return; val f = files.map { File(it) }; val fonts = f.filter { it.extension.lowercase() in listOf("ttf", "otf", "zip") }; if (fonts.isNotEmpty()) a.importFonts(fonts.map { android.net.Uri.fromFile(it) }) else f.firstOrNull()?.let { a.importFile(it) } }
    @JvmStatic fun end() { if (ended) return; ended = true; safe { app?.pause() }; safe { app?.stop() }; safe { val p = place(); home.mkdirs(); File(home, "window.txt").writeText(p.joinToString(" ")) } }
}
