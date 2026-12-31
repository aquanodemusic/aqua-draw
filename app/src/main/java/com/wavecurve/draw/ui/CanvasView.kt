package com.wavecurve.draw.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.View
import com.wavecurve.draw.engine.*
import com.wavecurve.draw.ui.Aero.dp
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** What is said when somebody draws on a locked layer. */
const val LOCKED = "Layer locked"

enum class Tool { BRUSH, ERASER, FILL, LASSO, TEXT, PICK }

@SuppressLint("ViewConstructor")
class CanvasView(c: Context, private val host: Host) : View(c) {

    interface Host {
        fun onCanvasTouched()
        /** The Filter pen has no effect for this layer: none at all, or [r], which belongs to another one. */
        fun onEffect(r: Revealed?)
        fun onEdit(e: Edit)
        /** [to]: where the color should have become the last one of the gradient, if the pen was drawn along. */
        fun onFillAt(x: Float, y: Float, to: FloatArray? = null)
        /** The gradient of a shape that was just filled is being pulled about. */
        fun onFillPulled()
        fun onTextAt(x: Float, y: Float)
        fun onPicked(color: Int, final: Boolean)
        fun onFloatingTapped()
        fun onSkyColor(i: Int)
        fun onSkyPulled()
        /** The movable figure was taken hold of, or its pose has changed. */
        fun onFigure()
        fun onLasso(path: android.graphics.Path)
        /** The shape around a point is to be selected. */
        fun onLassoAt(x: Float, y: Float)
        fun onLassoCleared()
        /** A stroke that left nothing behind, although it was painted. */
        fun onNothing(x: Float, y: Float)
        fun onViewChanged()
        fun onFrameChanged()
        /** Looking around in a scenery: how far the finger went, how much closer, how far tilted. [end]: it has let go. */
        fun onLook(dx: Float, dy: Float, k: Float, turn: Float, end: Boolean)
        fun onUndoGesture(redo: Boolean)
        fun onPenSeen()
        fun onMessage(s: String)
    }

    var doc: Document? = null
        private set
    private var engine: StrokeEngine? = null
    private var piercer: StrokeEngine? = null; private var piercing = false   // the eraser at work on a gradient
    private var warp: Warp? = null
    private var turns = Turn.NONE
    val smoother = Smoother(Aero.d)
    lateinit var brush: Brush
    lateinit var eraser: Brush
    var color = 0xFF14202B.toInt()
    var tool = Tool.BRUSH; set(v) { field = v; hover = null; invalidate() }
    var fingerDraws = true
    /** The drawing is only looked at: whatever touches it moves it, and a tap ends that. */
    var watching = false
    var busy = false

    /** Image or text being placed; pen and fingers move it instead of drawing. */
    var floating: Floating? = null; set(v) { field = v; invalidate() }
    /** Export frame in canvas coordinates. */
    var frame: RectF? = null; set(v) { field = v; invalidate() }
    var frameRatio = 0f
    /** Vanishing points can be dragged while this is on. */
    var editPoints = false; set(v) { field = v; invalidate() }
    /** The sky can be pulled into shape on the canvas. */
    var editSky = false; set(v) { field = v; invalidate() }
    /** The layer whose gradient that is; null for the one behind everything. */
    var skyLayer: Layer? = null; set(v) { field = v; invalidate() }
    /** The gradient inside a shape that was just filled. */
    var fillSky: Backdrop? = null; set(v) { field = v; invalidate() }
    private val sky get() = fillSky ?: skyLayer?.fill ?: doc!!.sky
    /** Filling draws a gradient along the pen. */
    var fillsAlong = false
    enum class LassoKind { FREE, RECT, OVAL, AREA }
    var lassoKind = LassoKind.FREE
    /** What the handles of a floating piece do: move and scale, pull corners, or turn it in space. */
    var bending = 0; set(v) { field = v; invalidate() }
    /** Holding still at the end of a stroke makes a clean shape of it. */
    var straightens = false
    /** The mannequin can be moved while this is on. */
    var editPose = false; set(v) { field = v; if (!v) figure.grip = null; invalidate() }
    val figure by lazy { Figure(this) }
    /** The same for the anime head. */
    var editFace = false; set(v) { field = v; invalidate() }
    private val bust by lazy { Bust(this) }
    /** What pen and fingers move instead of drawing. */
    private val held: Floating? get() = floating ?: doc?.pose?.takeIf { editPose && it.on } ?: doc?.face?.takeIf { editFace && it.on }
    var skyStop = -1; set(v) { field = v; invalidate() }
    /** Shows the pen size in the middle of the screen while a size slider moves. */
    var sizePreview: Float? = null; set(v) { field = v; invalidate() }

    // screen = rotate((canvas - center) * zoom) + size / 2
    private val view get() = doc!!.view
    val zoom get() = doc?.view?.zoom ?: 1f
    /** Canvas origin on screen before rotation; use it inside [turned]. */
    private fun ox() = width / 2f - view.cx * view.zoom
    private fun oy() = height / 2f - view.cy * view.zoom
    private var turnedBy = 0f; private var ca = 1f; private var sa = 0f
    private fun trig() { val a = view.angle; if (a != turnedBy) { turnedBy = a; val r = Math.toRadians(a.toDouble()); ca = cos(r).toFloat(); sa = sin(r).toFloat() } }

    /** A distance on screen as a distance on the canvas. */
    private fun dX(x: Float, y: Float): Float { trig(); return (ca * x + sa * y) / view.zoom }
    private fun dY(x: Float, y: Float): Float { trig(); return (ca * y - sa * x) / view.zoom }
    fun toX(x: Float, y: Float) = view.cx + dX(x - width / 2f, y - height / 2f)
    fun toY(x: Float, y: Float) = view.cy + dY(x - width / 2f, y - height / 2f)
    fun sx(x: Float, y: Float): Float { trig(); return ((x - view.cx) * ca - (y - view.cy) * sa) * view.zoom + width / 2f }
    fun sy(x: Float, y: Float): Float { trig(); return ((x - view.cx) * sa + (y - view.cy) * ca) * view.zoom + height / 2f }

    /** The upright canvas area that covers the whole screen. */
    fun visible(): RectF {
        trig()
        val hw = (abs(ca) * width + abs(sa) * height) / 2 / view.zoom; val hh = (abs(sa) * width + abs(ca) * height) / 2 / view.zoom
        return RectF(view.cx - hw, view.cy - hh, view.cx + hw, view.cy + hh)
    }
    private inline fun turned(c: Canvas, block: () -> Unit) {
        if (view.angle == 0f) { block(); return }
        c.save(); c.rotate(view.angle, width / 2f, height / 2f); block(); c.restore()
    }

    fun show(d: Document) {
        finishCopies(); cancelStroke(); floating = null; frame = null; fillSky = null; editSky = false; figure.forget(); bust.forget()
        doc = d; engine = StrokeEngine(d).apply { patient = true }; piercer = StrokeEngine(d); piercing = false; skyLayer = null; warp = Warp(d); hover = null; cloneAt = null; cloneBy = null; revealed = null; shore = Float.NaN
        invalidate(); host.onViewChanged()
    }

    init {
        isFocusable = true
        defaultFocusHighlightEnabled = false   // it would tint the whole drawing
        contentDescription = "Canvas"
        pointerIcon = PointerIcon.getSystemIcon(c, PointerIcon.TYPE_NULL)
    }

    // ---------------------------------------------------------------- drawing the screen

    private val tilePaint = Paint().apply { isAntiAlias = false }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Aero.semibold; textAlign = Paint.Align.CENTER }
    private val dst = Rect(); private val src = Rect()
    private val squares by lazy { Render.squares(dp(9f).toInt()) }
    private var tick = 0L

    override fun onDraw(c: Canvas) {
        val d = doc ?: return
        tick++
        if (drying) { engine!!.flush(); if (engine!!.pending) postInvalidateOnAnimation() else post { dried() } }
        if (stroking && warping) { warp!!.tick(SystemClock.uptimeMillis()); warp!!.flush() }
        else if (stroking && !spanning) {
            if (shape == null) smoother.idle(SystemClock.uptimeMillis(), feed) else if (reshaped) redraw()
            engine!!.flush(); if (piercing) piercer!!.flush(); if (engine!!.pending) postInvalidateOnAnimation()
        }
        // see-through paper: the squares are not part of the picture, so nothing may mix with them
        val bare = d.bare
        if (bare) { c.drawPaint(squares); c.saveLayer(null, null) } else c.drawColor(d.paper)
        if (d.sky.on) turned(c) { val s = visible(); val z = view.zoom; d.sky.paint(c, z, ox(), oy(), s.left * z + ox() - 1, s.top * z + oy() - 1, s.right * z + ox() + 1, s.bottom * z + oy() + 1) }
        val f = floating
        for (q in Render.piles(d.shown)) {
            turned(c) { Render.pile(c, q, Math.round(q.base.opacity * 255), q.base.blend.mode) { l, a, m -> drawLayer(c, d, l, a, m) } }
            // a new picture will get a layer of its own, right above this one
            if (f != null && f.lift == null && f is FloatingImage && (d.activeLayer === q.base || d.activeLayer in q.held)) turned(c) { drawPiece(c, f) }
        }
        if (d.grain) turned(c) { val s = visible(); val z = view.zoom; Render.paper(c, d, z, ox(), oy(), s.left * z + ox(), s.top * z + oy(), s.right * z + ox(), s.bottom * z + oy(), bare) }
        if (bare) c.restore()
        if (stroking && shape == null && !spanning) drawTail(c)
        if (stroking && spins) drawCopies(c, doc!!.spiral)
        if (d.pose.on) drawPose(c, d.pose); if (!d.pose.on || !d.pose.solid) figure.sleep()
        d.face.let { f -> if (f.on) bust.draw(c, f, sx(f.cx, f.cy), sy(f.cx, f.cy), f.unit * view.zoom, f.angle + view.angle) else bust.sleep() }
        drawPerspective(c, d.perspective)
        drawSymmetry(c, d.symmetry)
        if (d.spiral.on && d.spiral.aims) { val x = sx(d.spiral.x, d.spiral.y); val y = sy(d.spiral.x, d.spiral.y); if (editPoints) bead(c, x, y, dp(11.5f), p, grabbed == 31) else { p.shader = null; p.style = Paint.Style.FILL; p.color = Aero.AQUA; p.alpha = 150; c.drawCircle(x, y, dp(3f), p); p.alpha = 255 } }
        if (editSky && sky.on) drawSky(c, sky)
        if (floating == null && frame == null) d.selection?.let { drawSelection(c, it) }
        drawLasso(c)
        if (mode == Mode.ALONG && travelled > dp(8f)) drawAlong(c)
        held?.let { if (it is Pose && it.solid) figure.drawHandles(c, it.doll, sx(it.cx, it.cy), sy(it.cx, it.cy), it.unit * view.zoom, it.angle + view.angle) else if (it is Face) bust.drawHandles(c, sx(it.cx, it.cy), sy(it.cx, it.cy), it.unit * view.zoom) else drawFloating(c, it) }
        frame?.let { r -> scene?.let { b -> p.shader = null; p.alpha = 255; p.isFilterBitmap = true; c.drawBitmap(b, null, RectF(sx(r.left, r.top), sy(r.left, r.top), sx(r.right, r.bottom), sy(r.right, r.bottom)), p) }; drawFrame(c, r) }
        drawPointer(c)
        if (stroking && !spanning && (if (warping) warp!!.restless || warp!!.pending else shape == null && smoother.lag > 0.5f)) postInvalidateOnAnimation()
    }

    private fun drawPiece(c: Canvas, f: Floating) { c.save(); c.translate(ox(), oy()); c.scale(view.zoom, view.zoom); c.concat(f.matrix); f.draw(c); c.restore() }

    private fun drawLayer(c: Canvas, d: Document, l: Layer, alpha: Int, blend: android.graphics.BlendMode) {
        val z = view.zoom; val ox = ox(); val oy = oy()
        tilePaint.alpha = alpha
        tilePaint.isFilterBitmap = z < 3f && (z != 1f || view.angle != 0f)
        val f = l.fill
        // what is being placed is shown as part of the layer it will land on
        val piece = floating?.takeIf { l === d.activeLayer && (it.lift != null || it !is FloatingImage) }
        if (blend != android.graphics.BlendMode.SRC_OVER || piece != null && alpha < 255 || f != null && (alpha < 255 || l.pierced || f.water && f.clear)) {
            // mix the finished layer in one go rather than tile by tile
            mixPaint.alpha = alpha; mixPaint.blendMode = blend; tilePaint.alpha = 255
            c.saveLayer(null, mixPaint); drawFill(c, d, l, z, ox, oy); drawTiles(c, d, l, z, ox, oy); piece?.let { drawPiece(c, it) }; c.restore()
        } else { drawFill(c, d, l, z, ox, oy); drawTiles(c, d, l, z, ox, oy); piece?.let { drawPiece(c, it) } }
    }

    private fun drawFill(c: Canvas, d: Document, l: Layer, z: Float, ox: Float, oy: Float) {
        val f = l.fill ?: return; val s = visible()
        f.paint(c, z, ox, oy, s.left * z + ox - 1, s.top * z + oy - 1, s.right * z + ox + 1, s.bottom * z + oy + 1)
        if (l.pierced) { cutPaint.isFilterBitmap = tilePaint.isFilterBitmap; drawTiles(c, d, l.holes!!, z, ox, oy, cutPaint) }
    }

    private val cutPaint = Paint().apply { blendMode = android.graphics.BlendMode.DST_OUT }

    private val mixPaint = Paint()

    private fun drawTiles(c: Canvas, d: Document, l: Layer, z: Float, ox: Float, oy: Float, tilePaint: Paint = this.tilePaint) {
        val seen = visible()
        val vl = seen.left * z + ox; val vt = seen.top * z + oy; val vr = seen.right * z + ox; val vb = seen.bottom * z + oy
        if (z <= 0.3f) {
            l.refreshLevels()
            val deep = z <= 0.075f
            val span = if (deep) TS * 16f else TS * 4f
            for ((k, b) in if (deep) l.level2 else l.level1) {
                dst.set(Math.round(keyX(k) * span * z + ox), Math.round(keyY(k) * span * z + oy), Math.round((keyX(k) + 1) * span * z + ox), Math.round((keyY(k) + 1) * span * z + oy))
                if (dst.right > vl && dst.bottom > vt && dst.left < vr && dst.top < vb) c.drawBitmap(b, null, dst, tilePaint)
            }
            return
        }
        val s = TS * z
        val x0 = floor((vl - ox) / s).toInt(); val x1 = floor((vr - ox) / s).toInt()
        val y0 = floor((vt - oy) / s).toInt(); val y1 = floor((vb - oy) / s).toInt()
        val corners = view.angle != 0f
        for (ty in y0..y1) for (tx in x0..x1) {
            val k = tileKey(tx, ty)
            val t = l.tiles[k] ?: continue
            t.lastUsed = tick
            dst.set(Math.round(tx * s + ox), Math.round(ty * s + oy), Math.round((tx + 1) * s + ox), Math.round((ty + 1) * s + oy))
            if (corners && c.quickReject(dst.left.toFloat(), dst.top.toFloat(), dst.right.toFloat(), dst.bottom.toFloat())) continue
            val b = t.bmp
            if (b != null) c.drawBitmap(b, null, dst, tilePaint)
            else {
                pageIn(d, l, t)
                val low = l.level1[tileKey(tx shr 2, ty shr 2)] ?: continue
                src.set((tx and 3) * 64, (ty and 3) * 64, (tx and 3) * 64 + 64, (ty and 3) * 64 + 64)
                c.drawBitmap(low, src, dst, tilePaint)
            }
        }
    }

    // -- memory: tiles far from view live on storage only

    private val loader = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private fun pageIn(d: Document, l: Layer, t: Tile) {
        if (t.loading) return
        t.loading = true; val v = t.version; val f = d.tileFile(l, t.tx, t.ty)
        loader.execute {
            val b = TileCodec.read(f)
            main.post { t.loading = false; if (t.bmp == null && t.version == v && b != null) { t.bmp = b; if (d === doc) invalidate() } }
        }
    }

    /** Lets go of the longest unseen, already saved tiles once there are more than [budget]. */
    fun trim(budget: Int) {
        val d = doc ?: return
        if (stroking || busy) return
        val loaded = d.sheets.flatMap { l -> l.tiles.values.filter { it.bmp != null } }
        var over = loaded.size - budget
        if (over <= 0) return
        d.sheets.forEach { it.refreshLevels() }
        for (t in loaded.filter { it.saved == it.version && it.lastUsed < tick }.sortedBy { it.lastUsed }) { if (over-- <= 0) break; t.bmp = null }
    }

    // ---------------------------------------------------------------- strokes

    var stroking = false; private set
    private var warping = false
    private var shore = Float.NaN; private var shoreSerial = -1   // waterline of the reflection pen
    private var active: Brush? = null
    private var tilt = 0f
    private var nibX = 0f; private var nibY = 0f; private var nibP = 0f
    private var penX = 0f; private var penY = 0f
    // perspective snapping: the direction is decided after a short first movement
    private var snapping = false; private var snapDir: FloatArray? = null
    private var startX = 0f; private var startY = 0f

    private val feed = Smoother.Out { x, y, pr ->
        nibX = x; nibY = y; nibP = pr; if (spins) { drawn.add(toX(x, y)); drawn.add(toY(x, y)); drawn.add(pr) }
        engine!!.point(toX(x, y), toY(x, y), pr, tilt); if (piercing) piercer!!.point(toX(x, y), toY(x, y), pr, tilt)
    }

    private fun startStroke(e: MotionEvent, i: Int, erase: Boolean): Boolean {
        val d = doc ?: return false
        val l = d.activeLayer
        if (l.locked) { host.onMessage(LOCKED); return false }
        if (!l.visible) { host.onMessage("Layer hidden"); return false }
        if (erase && l.keepsShape) { host.onMessage("Transparency locked"); return false }
        dried(); val b = if (erase) eraser else brush
        if (b.tip == Tip.FILTER) { val r = revealed; if (if (r == null) awaiting else r.layer !== l) { host.onEffect(r); return false }; engine!!.reveal = r?.tiles }
        if (b.tip == Tip.CLONE) { val q = cloneAt ?: return false; fresh = cloneBy == null; val by = cloneBy ?: intArrayOf(Math.round(q[0] - toX(e.getX(i), e.getY(i))), Math.round(q[1] - toY(e.getX(i), e.getY(i)))).also { cloneBy = it }; engine!!.shiftX = by[0]; engine!!.shiftY = by[1] }
        pressed = 0f; active = b; stroking = true; shape = null; trace.clear(); tracing = false; main.removeCallbacks(still)
        warping = b.tip == Tip.WARP; turns = d.symmetry.turns()
        penX = e.getX(i); penY = e.getY(i); startX = penX; startY = penY
        spins = d.spiral.on && !b.erases && !b.tip.reworks && b.tip != Tip.MIRROR && !b.liquid; spanning = spins && d.spiral.figure; drawn.clear()
        if (spanning) { firmness.clear(); nibP = pressure(e, i, e.getPressure(i)); firmness.add(nibP); return true }
        if (warping) {
            val pr = pressure(e, i, e.getPressure(i)); nibX = penX; nibY = penY; nibP = pr; snapping = false
            smoother.begin(penX, penY, pr, e.eventTime)
            warp!!.begin(l, b, turns, toX(penX, penY), toY(penX, penY), pr, e.eventTime)
            return true
        }
        if (b.tip == Tip.MIRROR) {
            // the pen first touches down on the waterline; going on below it keeps that line
            val y = toY(penX, penY)
            if (d.symmetry.level.isNaN()) { if (shore.isNaN() || shoreSerial != d.history.serial || y < shore) shore = y } else shore = d.symmetry.level
        }
        engine!!.begin(l, b, if (spins && d.spiral.look == Spiral.Look.LINES) d.spiral.first else color, false, turns, if (b.tip == Tip.MIRROR) shore else d.symmetry.level)
        piercing = b.erases && l.fill != null; if (piercing) piercer!!.begin(d.holesOf(l), b, 0xFF000000.toInt(), false, turns, d.symmetry.level, true)
        tilt = tiltOf(e.getAxisValue(MotionEvent.AXIS_TILT, i))
        snapping = d.perspective.snap && d.perspective.count > 0 && !b.tip.reworks; snapDir = null
        val pr = pressure(e, i, e.getPressure(i))
        nibX = penX; nibY = penY; nibP = pr
        tracing = straightens && !b.erases && !b.tip.reworks && !snapping; if (tracing) { run = 0f; restX = penX; restY = penY; note(penX, penY, pr) }
        smoother.begin(penX, penY, pr, e.eventTime); if (spins) { drawn.add(toX(penX, penY)); drawn.add(toY(penX, penY)); drawn.add(pr) }
        engine!!.point(toX(penX, penY), toY(penX, penY), pr, tilt); if (piercing) piercer!!.point(toX(penX, penY), toY(penX, penY), pr, tilt)
        return true
    }

    private fun tiltOf(rad: Float) = ((rad - 0.55f) / 0.55f).coerceIn(0f, 1f)
    private fun pressure(e: MotionEvent, i: Int, v: Float) = if (e.getToolType(i) == MotionEvent.TOOL_TYPE_STYLUS || e.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER) v.coerceIn(0f, 1f) else 0.55f

    private var pressed = 0f   // the last real pressure

    private fun moveStroke(e: MotionEvent, i: Int, lifting: Boolean = false) {
        for (h in 0 until e.historySize) {
            tilt = tiltOf(e.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i, h))
            sample(e.getHistoricalX(i, h), e.getHistoricalY(i, h), pressure(e, i, e.getHistoricalPressure(i, h)), e.getHistoricalEventTime(h))
        }
        tilt = tiltOf(e.getAxisValue(MotionEvent.AXIS_TILT, i))
        val q = pressure(e, i, e.getPressure(i))
        sample(e.getX(i), e.getY(i), if (lifting) max(q, pressed) else q, e.eventTime)
        postInvalidateOnAnimation()
    }

    private fun sample(x: Float, y: Float, pr: Float, time: Long) {
        pressed = pr
        if (spanning) { penX = x; penY = y; if (pr > .02f) firmness.add(pr); return }
        if (warping) {
            // kneading follows the pen directly; the liquid itself is smooth enough
            penX = x; penY = y; nibX = x; nibY = y; nibP = pr; smoother.begin(x, y, pr, time)
            warp!!.tick(time); warp!!.move(toX(x, y), toY(x, y), pr)
            return
        }
        shape?.let { s ->
            // small tremors while lifting change nothing any more
            if (!pulling && hypot(x - restX, y - restY) < dp(9f)) return
            pulling = true; shapeNow = s.pulled(toX(restX, restY), toY(restX, restY), toX(x, y), toY(x, y)); reshaped = true; return
        }
        if (tracing) {
            run += hypot(x - penX, y - penY); note(x, y, pr)
            if (hypot(x - restX, y - restY) > dp(4f)) { restX = x; restY = y; main.removeCallbacks(still); main.postDelayed(still, HOLD) }
        }
        var px = x; var py = y
        if (snapping) {
            if (snapDir == null) {
                if (hypot(x - startX, y - startY) < dp(9f)) { penX = x; penY = y; return }
                // guides live on the canvas, strokes on the screen
                snapDir = doc!!.perspective.direction(toX(startX, startY), toY(startX, startY), dX(x - startX, y - startY), dY(x - startX, y - startY))
                    ?.let { floatArrayOf(it[0] * ca - it[1] * sa, it[0] * sa + it[1] * ca) }
            }
            snapDir?.let { val a = (x - startX) * it[0] + (y - startY) * it[1]; px = startX + a * it[0]; py = startY + a * it[1] }
        }
        penX = px; penY = py
        smoother.move(px, py, pr, time, feed)
    }

    private fun endStroke() {
        if (!stroking) return
        if (warping) { stroking = false; warp!!.end()?.let { host.onEdit(it) }; warp!!.settled(); invalidate(); return }
        if (spanning) {
            stroking = false; spanning = false; val d = doc!!; invalidate(); if (hypot(penX - startX, penY - startY) < dp(12f)) return
            firmness.sort(); unfold(span(d.spiral), firmness[firmness.size / 2].coerceAtLeast(.15f), null); return
        }
        main.removeCallbacks(still); if (shape == null) smoother.end(feed) else if (reshaped) redraw()
        val clean = shapeNow.takeIf { shape != null }; shape = null; stroking = false
        if (spins) {
            val s = doc!!.spiral; val o = clean?.let { Outline(it.points, it.closed, it.closed && it.kind != Shape.Kind.CIRCLE && it.kind != Shape.Kind.OVAL) } ?: Outline.drawn(drawn)
            if (o != null) {
                // under the first line there may be areas, then it is painted once more on top of them
                val plain = s.look == Spiral.Look.LINES && !s.join && s.haze(0f) == 0f; val e = if (plain) engine!!.end() as? TileEdit else { engine!!.cancel(); null }
                unfold(o, evenly.takeIf { clean != null } ?: .55f, e); return
            }
        }
        // watercolor goes on running for a while
        engine!!.lift(); if (active?.liquid == true && engine!!.pending) { drying = true; invalidate(); return }
        val e = engine!!.end(); val holes = if (piercing) piercer!!.end() else null; piercing = false
        if (e != null && holes != null) host.onEdit(Group(listOf(e, holes))) else (e ?: holes)?.let { host.onEdit(it) } ?: host.onNothing(toX(penX, penY), toY(penX, penY))
        if (active?.tip == Tip.MIRROR) shoreSerial = doc!!.history.serial
        invalidate()
    }

    // -- copies inside each other
    private var spins = false; private var spanning = false; private val drawn = ArrayList<Float>(); private val firmness = ArrayList<Float>()
    private var unfolding: Unfolding? = null
    private fun span(s: Spiral) = s.figure(toX(startX, startY), toY(startX, startY), toX(penX, penY), toY(penX, penY), view.angle)

    private fun unfold(o: Outline, even: Float, begun: TileEdit?) {
        val d = doc ?: return; val b = active ?: return
        unfolding = Unfolding(d, d.activeLayer, d.spiral, o, b, color, even, turns, d.symmetry.level, engine!!, begun); busy = true; postOnAnimation(petal); invalidate()
    }
    /** As many copies as fit into one picture of the screen, so that one sees them open up. */
    private val petal = object : Runnable { override fun run() { val u = unfolding ?: return; val t = SystemClock.uptimeMillis(); do u.next() while (!u.done && SystemClock.uptimeMillis() - t < 9); if (u.done) finishCopies() else postOnAnimation(this); invalidate() } }

    /** The pen has been lifted, but its watercolor still runs. */
    var drying = false; private set
    /** From now on it stays as it is. The next stroke can wet it again. */
    private fun dried() { if (!drying) return; drying = false; val e = engine!!; e.end()?.let { host.onEdit(it) }; e.settled(); invalidate() }

    /** Paints whatever copies are still missing at once, and stops what still runs. */
    fun finishCopies() { dried(); val u = unfolding ?: return; unfolding = null; removeCallbacks(petal); while (!u.done) u.next(); busy = false; u.result()?.let { host.onEdit(it) } ?: host.onNothing(toX(penX, penY), toY(penX, penY)); invalidate() }

    private val petals = android.graphics.Path()
    /** Thin lines that show where the copies will be. */
    private fun drawCopies(c: Canvas, s: Spiral) {
        val from = if (spanning) { if (hypot(penX - startX, penY - startY) < dp(6f)) return; span(s) } else shapeNow.takeIf { shape != null }?.let { Outline(it.points, it.closed, it.closed && it.kind != Shape.Kind.CIRCLE && it.kind != Shape.Kind.OVAL) } ?: Outline.drawn(drawn) ?: return
        val set = s.copies(from, dp(2f) / view.zoom); val o = set.o; val all = set.all; val skip = if (o.corners) 1 else max(1, o.n / 90); val sum = all.size * turns.size; val every = max(1, sum / 400)
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = dp(1.1f); p.strokeCap = Paint.Cap.ROUND
        for (k in all.indices) { if (k % every != 0 && k != all.size - 1) continue; val a = all[k]; p.color = s.color(k / max(1, all.size - 1).toFloat())
            for (t in turns) { petals.rewind(); var i = 0; while (i < o.n) { val wx = t.x(a[i * 2], a[i * 2 + 1]); val wy = t.y(a[i * 2], a[i * 2 + 1]); if (i == 0) petals.moveTo(sx(wx, wy), sy(wx, wy)) else petals.lineTo(sx(wx, wy), sy(wx, wy)); i += skip }; if (o.closed) petals.close(); c.drawPath(petals, p) } }
        p.style = Paint.Style.FILL
    }

    // -- a clean shape instead of the drawn one, once the pen holds still
    private var tracing = false; private val trace = ArrayList<Float>(); private var run = 0f
    private var restX = 0f; private var restY = 0f
    private var shape: Shape? = null; private var shapeNow: Shape? = null; private var reshaped = false; private var pulling = false
    private var evenly = .5f   // the pressure it is drawn with
    private val still = Runnable { straighten() }
    private fun note(x: Float, y: Float, p: Float) { trace.add(toX(x, y)); trace.add(toY(x, y)); trace.add(p) }

    private fun straighten() {
        if (!stroking || warping || !tracing || shape != null || run < dp(36f)) return
        val n = trace.size / 3; val s = Shape.of(FloatArray(n * 2) { trace[it / 2 * 3 + it % 2] }, view.angle) ?: return
        val firm = List(n) { trace[it * 3 + 2] }.sorted(); evenly = firm[n / 2]
        shape = s; shapeNow = s; pulling = false; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); redraw(); invalidate()
    }

    private fun redraw() {
        val d = doc ?: return; val b = active ?: return; val e = engine!!; reshaped = false
        e.cancel(); e.begin(d.activeLayer, b, if (spins && d.spiral.look == Spiral.Look.LINES) d.spiral.first else color, false, turns, d.symmetry.level, again = true)
        shapeNow!!.walk((b.size * b.curve(evenly) * .05f).coerceIn(1f, 10f)) { x, y -> e.point(x, y, evenly, tilt) }
    }

    fun cancelStroke() { main.removeCallbacks(still); shape = null; if (stroking) { stroking = false; if (fresh && active?.tip == Tip.CLONE) cloneBy = null; if (spanning) spanning = false else if (warping) warp!!.cancel() else { engine!!.cancel(); if (piercing) piercer!!.cancel(); piercing = false }; invalidate() } }

    /** Bridges the gap between finished pixels and the pen so that drawing feels immediate. */
    private fun drawTail(c: Canvas) {
        val b = active ?: return; val e = engine!!
        if (warping) { for (t in turns) { val x = t.x(toX(nibX, nibY), toY(nibX, nibY)); val y = t.y(toX(nibX, nibY), toY(nibX, nibY)); ring(c, sx(x, y), sy(x, y), b.size * b.curve(nibP) * view.zoom / 2) }; return }
        val soft = b.erases || b.mate != null || b.liquid || b.tip.stamps || b.tip.reworks || b.tip == Tip.BARK || b.tip == Tip.GLOSS || b.tip == Tip.PALM || b.tip == Tip.HAIR || b.tip == Tip.OIL || b.tip == Tip.CONCRETE || b.tip == Tip.IRON || b.tip == Tip.NET || b.tip == Tip.SURF || b.tip == Tip.VEIL || b.tip == Tip.WEB || b.tip == Tip.SHAPE || b.tip.settles
        if (b.tip == Tip.MIRROR) turned(c) { p.style = Paint.Style.STROKE; p.strokeWidth = dp(1f); p.color = Aero.AQUA; p.alpha = 130; val y = shore * view.zoom + oy(); val s = visible(); c.drawLine(s.left * view.zoom + ox(), y, s.right * view.zoom + ox(), y, p); p.alpha = 255 }
        if (!soft && !(snapping && snapDir == null)) {
            p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
            p.color = color; p.alpha = (b.opacity * b.alphaAt(nibP) * (if (b.tip.grainy || b.tip == Tip.BRISTLE || b.tip == Tip.WATER || b.tip == Tip.CRINKLE) .5f else 1f) * 255).toInt()
            p.strokeWidth = max(e.width(nibP) * view.zoom * (if (b.tip == Tip.NIB) .3f else 1f), .8f)
            val wx = toX(nibX, nibY); val wy = toY(nibX, nibY)
            for (t in turns) {
                val ax = t.x(e.tipX, e.tipY); val ay = t.y(e.tipX, e.tipY); val bx = t.x(wx, wy); val by = t.y(wx, wy)
                c.drawLine(sx(ax, ay), sy(ax, ay), sx(bx, by), sy(bx, by), p)
            }
            if (smoother.lag < dp(5f)) c.drawLine(nibX, nibY, penX, penY, p)
        }
        if (smoother.lag >= dp(5f)) {
            p.style = Paint.Style.STROKE; p.strokeWidth = dp(1.2f); p.color = Aero.t(0x8C2BA6F0.toInt())
            c.drawLine(nibX, nibY, penX, penY, p)
            c.drawCircle(nibX, nibY, max(e.width(nibP) * view.zoom / 2, dp(3f)), p)
        }
        if (soft) ring(c, nibX, nibY, e.width(nibP) * view.zoom / 2)
        p.style = Paint.Style.FILL
    }

    private fun ring(c: Canvas, x: Float, y: Float, r: Float) {
        p.shader = null; p.style = Paint.Style.STROKE
        p.strokeWidth = dp(2.2f); p.color = 0x99FFFFFF.toInt(); c.drawCircle(x, y, max(r, dp(2f)), p)
        p.strokeWidth = dp(1f); p.color = Aero.t(0xB30A3350.toInt()); c.drawCircle(x, y, max(r, dp(2f)), p)
        p.style = Paint.Style.FILL
    }

    // -- the clone pen: the place it was given first, and how far from the pen it looks
    private var cloneAt: FloatArray? = null; private var cloneBy: IntArray? = null; private var fresh = false
    /** The next tap chooses what the clone pen copies. */
    fun aimClone() { cloneAt = null; cloneBy = null; invalidate() }
    val cloneReady get() = cloneAt != null

    /** A finished picture of a layer that the filter pen brings to light, instead of a filter of its own. */
    class Revealed(val layer: Layer, val name: String, val tiles: Map<Long, android.graphics.Bitmap>)
    var revealed: Revealed? = null
    /** The Filter pen has been set to G'MIC, but no effect has been worked out yet. */
    var awaiting = false

    private fun drawSource(c: Canvas) {
        if (tool != Tool.BRUSH || brush.tip != Tip.CLONE) return; val q = cloneAt ?: return; val by = cloneBy; val h = hover
        val x = if (by != null && stroking) toX(nibX, nibY) + by[0] else if (by != null && h != null) toX(h[0], h[1]) + by[0] else q[0]; val y = if (by != null && stroking) toY(nibX, nibY) + by[1] else if (by != null && h != null) toY(h[0], h[1]) + by[1] else q[1]
        val u = sx(x, y); val v = sy(x, y); val r = dp(9f); p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        for (n in 0..1) { p.strokeWidth = dp(if (n == 0) 3.4f else 1.5f); p.color = if (n == 0) 0xB3FFFFFF.toInt() else Aero.AQUA; c.drawLine(u - r, v, u + r, v, p); c.drawLine(u, v - r, u, v + r, p); c.drawCircle(u, v, r * .62f, p) }
        p.style = Paint.Style.FILL
    }

    private var hover: FloatArray? = null
    private var hoverErases = false
    private var pick: FloatArray? = null
    private var pickColor = 0

    private fun drawPointer(c: Canvas) {
        sizePreview?.let { ring(c, width / 2f, height * .4f, it * zoom / 2) }
        pick?.let { q ->
            val r = dp(38f); val y = q[1] - dp(74f)
            p.shader = null; p.style = Paint.Style.FILL; p.color = Aero.t(0x400A3350); c.drawCircle(q[0], y + dp(2f), r + dp(4f), p)
            p.color = -1; c.drawCircle(q[0], y, r + dp(3f), p)
            p.color = pickColor; c.drawCircle(q[0], y, r, p)
            p.color = color or (0xFF shl 24); c.drawArc(q[0] - r, y - r, q[0] + r, y + r, 0f, 180f, true, p)
            ring(c, q[0], q[1], dp(4f))
        }
        if (floating == null && frame == null) drawSource(c)
        val h = hover ?: return
        if (stroking || floating != null || frame != null) return
        when (tool) {
            Tool.BRUSH, Tool.ERASER -> {
                val b = if (tool == Tool.ERASER || hoverErases) eraser else brush
                val r = if (b.tip == Tip.SHAPE) 0f else b.size * (if (b.tip == Tip.WARP) .9f else 1f) * zoom / 2
                if (r > dp(3f)) ring(c, h[0], h[1], r) else { p.color = if (b.erases) Aero.INK else color or (0xFF shl 24); p.style = Paint.Style.FILL; c.drawCircle(h[0], h[1], max(r, dp(1.2f)), p) }
            }
            else -> { p.color = Aero.t(0xB30A3350.toInt()); p.strokeWidth = dp(1.2f); val a = dp(7f); c.drawLine(h[0] - a, h[1], h[0] + a, h[1], p); c.drawLine(h[0], h[1] - a, h[0], h[1] + a, p) }
        }
    }

    // ---------------------------------------------------------------- perspective

    private val tints = intArrayOf(0xFF0E8FE0.toInt(), 0xFFE8622C.toInt(), 0xFF3E9E1F.toInt())
    private val rays = FloatArray(4 * 400)

    private fun drawPerspective(c: Canvas, g: Perspective) {
        if (g.count == 0) return
        val cx = width / 2f; val cy = height / 2f; val diag = hypot(cx, cy)
        val want = dp(26f + (1 - g.spacing) * 110f)
        val turn = Math.toRadians(view.angle.toDouble())
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = dp(.9f)
        for (i in 0 until g.count) {
            val vx = sx(g.x[i], g.y[i]); val vy = sy(g.x[i], g.y[i])
            // angular step in powers of two, chosen so that rays keep a similar distance on screen
            val dist = max(hypot(vx - cx, vy - cy), diag * .5f)
            val n = 2f.pow(Math.round(log2(2 * PI.toFloat() * dist / want))).toInt().coerceIn(16, 1 shl 15)
            val step = 2 * PI / n
            var a0 = 0; var a1 = n - 1
            val away = hypot(vx - cx, vy - cy)
            if (away > diag) {
                val mid = atan2((cy - vy).toDouble(), (cx - vx).toDouble()); val half = Math.asin((diag / away).toDouble())
                a0 = floor((mid - half - turn) / step).toInt(); a1 = ceil((mid + half - turn) / step).toInt()
            }
            var m = 0
            for (k in a0..min(a1, a0 + 399)) if (clip(vx, vy, cos(k * step + turn).toFloat(), sin(k * step + turn).toFloat(), rays, m)) m += 4
            p.color = tints[i]; p.alpha = (30 + g.strength * 150).toInt()
            c.drawLines(rays, 0, m, p)
        }
        p.strokeWidth = dp(1.4f); p.color = Aero.DEEP; p.alpha = (50 + g.strength * 170).toInt()
        val ax = sx(g.x[0], g.y[0]); val ay = sy(g.x[0], g.y[0])
        val hx = if (g.count == 1) ca else sx(g.x[1], g.y[1]) - ax; val hy = if (g.count == 1) sa else sy(g.x[1], g.y[1]) - ay
        val hl = hypot(hx, hy).coerceAtLeast(1e-3f)
        val far = 4 * diag + hypot(ax - cx, ay - cy)
        if (clip(ax - hx / hl * far, ay - hy / hl * far, hx / hl, hy / hl, rays, 0)) c.drawLines(rays, 0, 4, p)
        p.style = Paint.Style.FILL
        for (i in 0 until g.count) if (editPoints) {
            bead(c, sx(g.x[i], g.y[i]), sy(g.x[i], g.y[i]), dp(11.5f), p, grabbed == 20 + i, tints[i])
        } else { p.color = tints[i]; p.alpha = 200; c.drawCircle(sx(g.x[i], g.y[i]), sy(g.x[i], g.y[i]), dp(3.5f), p) }
        p.alpha = 255
    }

    /** Clips a ray to the screen; writes its two ends into [out] at [at]. */
    private fun clip(x: Float, y: Float, dx: Float, dy: Float, out: FloatArray, at: Int): Boolean {
        var t0 = 0f; var t1 = Float.MAX_VALUE
        for (k in 0..1) {
            val o = if (k == 0) x else y; val d = if (k == 0) dx else dy; val hi = if (k == 0) width.toFloat() else height.toFloat()
            if (abs(d) < 1e-7f) { if (o < 0 || o > hi) return false } else {
                val a = -o / d; val b = (hi - o) / d
                t0 = max(t0, min(a, b)); t1 = min(t1, max(a, b))
            }
        }
        if (t0 >= t1) return false
        out[at] = x + dx * t0; out[at + 1] = y + dy * t0; out[at + 2] = x + dx * t1; out[at + 3] = y + dy * t1
        return true
    }

    // ---------------------------------------------------------------- kaleidoscope and lasso

    private fun drawSymmetry(c: Canvas, g: Symmetry) {
        if (!g.on) return
        val x = sx(g.x, g.y); val y = sy(g.x, g.y); val turn = Math.toRadians(view.angle.toDouble())
        var m = 0
        for (a in g.axes()) if (m < rays.size - 4 && clip(x, y, cos(a + turn).toFloat(), sin(a + turn).toFloat(), rays, m)) m += 4
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = dp(1f); p.color = Aero.AQUA; p.alpha = if (editPoints) 130 else 60
        c.drawLines(rays, 0, m, p); p.style = Paint.Style.FILL
        if (editPoints) bead(c, x, y, dp(11.5f), p, grabbed == 30) else { p.alpha = 150; c.drawCircle(x, y, dp(3f), p) }
        p.alpha = 255
    }

    private fun drawSky(c: Canvas, s: Backdrop) {
        p.shader = null; p.style = Paint.Style.STROKE
        fun line(ax: Float, ay: Float, bx: Float, by: Float) { p.strokeWidth = dp(3f); p.color = 0x99FFFFFF.toInt(); c.drawLine(ax, ay, bx, by, p); p.strokeWidth = dp(1.4f); p.color = Aero.AQUA; c.drawLine(ax, ay, bx, by, p) }
        if (s.water) { val far = (width + height) / view.zoom; val mx = toX(width / 2f, height / 2f); line(sx(mx - far, s.shore), sy(mx - far, s.shore), sx(mx + far, s.shore), sy(mx + far, s.shore)) }
        line(sx(s.x0, s.y0), sy(s.x0, s.y0), sx(s.x1, s.y1), sy(s.x1, s.y1)); p.style = Paint.Style.FILL
        for (i in s.colors.indices) bead(c, sx(s.x(i), s.y(i)), sy(s.x(i), s.y(i)), dp(if (i == skyStop) 13f else 10.5f), p, grabbed == 40 + i, overWhite(s.colors[i]))
        if (s.water) { val q = shoreBead(s); bead(c, q[0], q[1], dp(9f), p, grabbed == 60) }
    }

    private fun overWhite(c: Int): Int { val a = c ushr 24; var o = 0xFF shl 24; for (s in intArrayOf(0, 8, 16)) o = o or ((((c ushr s) and 255) * a + 255 * (255 - a)) / 255 shl s); return o }

    /** The waterline is taken hold of where it passes the left quarter of the screen. */
    private fun shoreBead(s: Backdrop): FloatArray { val x = toX(width * .22f, height / 2f); return floatArrayOf(sx(x, s.shore), sy(x, s.shore)) }

    private val loop = ArrayList<Float>()
    private var endX = 0f; private var endY = 0f   // where the pen is while something is drawn from corner to corner

    /** The line a gradient will follow. */
    private fun drawAlong(c: Canvas) {
        val ax = sx(loop[0], loop[1]); val ay = sy(loop[0], loop[1]); p.shader = null; p.style = Paint.Style.STROKE
        p.strokeWidth = dp(3f); p.color = 0x99FFFFFF.toInt(); c.drawLine(ax, ay, endX, endY, p); p.strokeWidth = dp(1.4f); p.color = Aero.AQUA; c.drawLine(ax, ay, endX, endY, p)
        bead(c, ax, ay, dp(8f), p, false, color or (0xFF shl 24)); bead(c, endX, endY, dp(8f), p, true)
    }

    private val ants = android.graphics.Path(); private val stripes = Array(6) { DashPathEffect(floatArrayOf(dp(6f), dp(6f)), dp(12f) * it / 6) }
    private var antsAt = 0L

    /** The edge of the selection: light and dark dashes that wander, so that they show on any color. */
    private fun drawSelection(c: Canvas, s: Selection) {
        toScreen.setTranslate(-view.cx, -view.cy); toScreen.postScale(view.zoom, view.zoom); toScreen.postRotate(view.angle); toScreen.postTranslate(width / 2f, height / 2f); s.outline.transform(toScreen, ants)
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeJoin = Paint.Join.ROUND; p.strokeCap = Paint.Cap.BUTT
        p.strokeWidth = dp(2.4f); p.color = 0xE6FFFFFF.toInt(); c.drawPath(ants, p)
        val now = SystemClock.uptimeMillis(); p.strokeWidth = dp(1.5f); p.color = Aero.DEEP; p.pathEffect = stripes[(now / 110 % 6).toInt()]; c.drawPath(ants, p); p.pathEffect = null; p.style = Paint.Style.FILL
        if (now - antsAt >= 100) { antsAt = now; postInvalidateDelayed(110) }
    }

    private fun lassoPath() = android.graphics.Path().apply {
        if (lassoKind == LassoKind.FREE) { freeform(this); return@apply }
        // upright on screen, however the paper is turned
        val ax = sx(loop[0], loop[1]); val ay = sy(loop[0], loop[1]); val r = RectF(min(ax, endX), min(ay, endY), max(ax, endX), max(ay, endY))
        if (lassoKind == LassoKind.RECT) addRect(r, android.graphics.Path.Direction.CW) else addOval(r, android.graphics.Path.Direction.CW)
        toScreen.setTranslate(-view.cx, -view.cy); toScreen.postScale(view.zoom, view.zoom); toScreen.postRotate(view.angle); toScreen.postTranslate(width / 2f, height / 2f); val back = Matrix(); toScreen.invert(back); transform(back)
    }

    private fun freeform(q: android.graphics.Path) = q.apply { for (i in 0 until loop.size step 2) if (i == 0) moveTo(loop[0], loop[1]) else lineTo(loop[i], loop[i + 1]); close() }

    private fun drawLasso(c: Canvas) {
        if (mode != Mode.LASSO || loop.size < 4) return
        val q = android.graphics.Path(); if (lassoKind != LassoKind.FREE) { val ax = sx(loop[0], loop[1]); val ay = sy(loop[0], loop[1]); val r = RectF(min(ax, endX), min(ay, endY), max(ax, endX), max(ay, endY)); if (lassoKind == LassoKind.RECT) q.addRect(r, android.graphics.Path.Direction.CW) else q.addOval(r, android.graphics.Path.Direction.CW) }
        else for (i in 0 until loop.size step 2) { val x = sx(loop[i], loop[i + 1]); val y = sy(loop[i], loop[i + 1]); if (i == 0) q.moveTo(x, y) else q.lineTo(x, y) }
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = dp(3f); p.color = 0xB3FFFFFF.toInt(); c.drawPath(q, p)
        p.strokeWidth = dp(1.6f); p.color = Aero.AQUA; p.pathEffect = dash; c.drawPath(q, p); p.pathEffect = null; p.style = Paint.Style.FILL
    }

    // ---------------------------------------------------------------- mannequin

    private val outline = android.graphics.Path(); private val toScreen = Matrix()

    private fun drawPose(c: Canvas, q: Pose) {
        if (q.solid) { figure.draw(c, q, sx(q.cx, q.cy), sy(q.cx, q.cy), q.unit * view.zoom, q.angle + view.angle, q.strength); return }
        val path = q.path ?: return
        toScreen.set(q.matrix); toScreen.postTranslate(-view.cx, -view.cy); toScreen.postScale(view.zoom, view.zoom); toScreen.postRotate(view.angle); toScreen.postTranslate(width / 2f, height / 2f); path.transform(toScreen, outline)
        // a light rim keeps the line readable on dark paint
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = dp(3.2f); p.color = -1; p.alpha = Math.round(q.strength * 90); c.drawPath(outline, p)
        p.strokeWidth = dp(1.6f); p.color = Aero.AQUA; p.alpha = Math.round(q.strength * 255); c.drawPath(outline, p)
        p.alpha = 255; p.style = Paint.Style.FILL
    }

    // ---------------------------------------------------------------- image / text placement

    private val m = Matrix()
    private val dash = DashPathEffect(floatArrayOf(dp(7f), dp(5f)), 0f)

    private fun corners(f: Floating): FloatArray {
        val a = floatArrayOf(0f, 0f, f.w, 0f, f.w, f.h, 0f, f.h)
        f.matrix.mapPoints(a)
        for (i in 0 until 4) { val x = a[i * 2]; val y = a[i * 2 + 1]; a[i * 2] = sx(x, y); a[i * 2 + 1] = sy(x, y) }
        return a
    }

    /** Corners of the frame with the handles. It keeps some room around small pieces, so that there is always a middle to move them by. */
    private fun grips(f: Floating): FloatArray {
        val a = corners(f)
        for ((q, r) in listOf(intArrayOf(0, 1, 3, 2) to 0f, intArrayOf(0, 3, 1, 2) to 90f)) {
            var dx = a[q[1] * 2] - a[q[0] * 2]; var dy = a[q[1] * 2 + 1] - a[q[0] * 2 + 1]; val l = hypot(dx, dy); val more = (dp(88f) - l) / 2; if (more <= 0) continue
            if (l > .01f) { dx /= l; dy /= l } else { val t = Math.toRadians((f.angle + view.angle + r).toDouble()); dx = cos(t).toFloat(); dy = sin(t).toFloat() }
            for (k in 0..3) { val way = if (k == 0 || k == 2) -more else more; a[q[k] * 2] += dx * way; a[q[k] * 2 + 1] += dy * way }
        }
        return a
    }

    private fun rotator(a: FloatArray): FloatArray {
        val mx = (a[0] + a[2]) / 2; val my = (a[1] + a[3]) / 2
        val dx = a[0] - a[6]; val dy = a[1] - a[7]; val l = hypot(dx, dy).coerceAtLeast(1f)
        return floatArrayOf(mx + dx / l * dp(40f), my + dy / l * dp(40f), mx, my)
    }

    private fun drawFloating(c: Canvas, f: Floating) {
        val a = grips(f)
        p.shader = null; p.style = Paint.Style.STROKE
        for (pass in 0..1) {
            p.strokeWidth = dp(if (pass == 0) 3f else 1.5f); p.color = if (pass == 0) 0xB3FFFFFF.toInt() else Aero.AQUA; p.pathEffect = if (pass == 0) null else dash
            for (i in 0 until 4) { val j = (i + 1) % 4; c.drawLine(a[i * 2], a[i * 2 + 1], a[j * 2], a[j * 2 + 1], p) }
        }
        p.pathEffect = null
        if (bending > 0 && f !is Pose) {
            // a grid makes the slant readable
            val g = FloatArray(4); val m = f.matrix; p.strokeWidth = dp(.9f); p.color = Aero.AQUA; p.alpha = 110
            for (i in 1..3) for (k in 0..1) {
                val q = i / 4f; if (k == 0) { g[0] = f.w * q; g[1] = 0f; g[2] = f.w * q; g[3] = f.h } else { g[0] = 0f; g[1] = f.h * q; g[2] = f.w; g[3] = f.h * q }
                m.mapPoints(g); c.drawLine(sx(g[0], g[1]), sy(g[0], g[1]), sx(g[2], g[3]), sy(g[2], g[3]), p)
            }
            p.alpha = 255
            if (bending == 1) { for (i in 0 until 4) bead(c, a[i * 2], a[i * 2 + 1], dp(9.5f), p, grabbed == i); for (i in 0 until 4) bead(c, (a[i * 2] + a[(i * 2 + 2) % 8]) / 2, (a[i * 2 + 1] + a[(i * 2 + 3) % 8]) / 2, dp(6f), p, grabbed == 10 + i) }
            else { m.mapPoints(g, floatArrayOf(f.w / 2, f.h / 2, 0f, 0f)); bead(c, sx(g[0], g[1]), sy(g[0], g[1]), dp(11f), p, grabbed == 9) }
            p.style = Paint.Style.FILL; return
        }
        val r = rotator(a)
        p.color = Aero.AQUA; c.drawLine(r[2], r[3], r[0], r[1], p)
        for (i in 0 until 4) bead(c, a[i * 2], a[i * 2 + 1], dp(8f), p, grabbed == i)
        for (i in 0 until 4) bead(c, (a[i * 2] + a[(i * 2 + 2) % 8]) / 2, (a[i * 2 + 1] + a[(i * 2 + 3) % 8]) / 2, dp(5.5f), p, grabbed == 10 + i)
        bead(c, r[0], r[1], dp(8.5f), p, grabbed == 8, 0xFF69BE22.toInt())
    }

    // ---------------------------------------------------------------- export frame

    private fun drawFrame(c: Canvas, r: RectF) {
        val l = sx(r.left, r.top); val t = sy(r.left, r.top); val rr = sx(r.right, r.bottom); val b = sy(r.right, r.bottom)
        p.shader = null; p.style = Paint.Style.FILL; p.color = Aero.t(0x73093A5C)
        c.drawRect(0f, 0f, width.toFloat(), t, p); c.drawRect(0f, b, width.toFloat(), height.toFloat(), p)
        c.drawRect(0f, t, l, b, p); c.drawRect(rr, t, width.toFloat(), b, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(2f); p.color = -1; c.drawRect(l, t, rr, b, p)
        p.strokeWidth = dp(.8f); p.color = Aero.AQUA; c.drawRect(l - dp(1.4f), t - dp(1.4f), rr + dp(1.4f), b + dp(1.4f), p)
        p.style = Paint.Style.FILL
        val mx = (l + rr) / 2; val my = (t + b) / 2
        val xs = floatArrayOf(l, rr, rr, l, mx, rr, mx, l); val ys = floatArrayOf(t, t, b, b, t, my, b, my)
        for (i in 0 until 8) if (i < 4 || (i % 2 == 0 && rr - l > dp(90f)) || (i % 2 == 1 && b - t > dp(90f))) bead(c, xs[i], ys[i], dp(if (i < 4) 8f else 6f), p, grabbed == i)
    }

    private fun dragFrame(h: Int, dx: Float, dy: Float) {
        val r = frame ?: return
        val least = dp(24f) / view.zoom
        if (h == 9) { r.offset(dx, dy); return }
        val left = h == 0 || h == 3 || h == 7; val right = h == 1 || h == 2 || h == 5
        val top = h == 0 || h == 1 || h == 4; val bottom = h == 2 || h == 3 || h == 6
        if (left) r.left = min(r.left + dx, r.right - least)
        if (right) r.right = max(r.right + dx, r.left + least)
        if (top) r.top = min(r.top + dy, r.bottom - least)
        if (bottom) r.bottom = max(r.bottom + dy, r.top + least)
        if (frameRatio > 0f) {
            if (h == 4 || h == 6) { val w = r.height() * frameRatio; val m = r.centerX(); r.left = m - w / 2; r.right = m + w / 2 }
            else { val hh = r.width() / frameRatio; if (top) r.top = r.bottom - hh else if (bottom) r.bottom = r.top + hh else { val m = r.centerY(); r.top = m - hh / 2; r.bottom = m + hh / 2 } }
        }
    }

    // ---------------------------------------------------------------- input

    private enum class Mode { NONE, AIM, STROKE, PAN, PINCH, TAP, PICK, HANDLE, LASSO, ALONG, IGNORE }

    private var mode = Mode.NONE
    private var grabbed = -1
    private var pointer = 0
    private var lastX = 0f; private var lastY = 0f
    private var downX = 0f; private var downY = 0f; private var downTime = 0L
    private var travelled = 0f; private var fingers = 0
    private var pinchX = 0f; private var pinchY = 0f; private var pinchD = 0f; private var pinchA = 0f
    private var lastPen = 0L
    private var penEver = false

    private fun isPen(t: Int) = t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (doc == null || busy) return true
        // Samsung reports 211..214 instead of down / up / move / cancel while the S Pen button is held
        val button = e.action in 211..214 || e.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY) != 0
        val act = when (e.action) { 211 -> MotionEvent.ACTION_DOWN; 212 -> MotionEvent.ACTION_UP; 213 -> MotionEvent.ACTION_MOVE; 214 -> MotionEvent.ACTION_CANCEL; else -> e.actionMasked }
        when (act) {
            MotionEvent.ACTION_DOWN -> down(e, button)
            MotionEvent.ACTION_POINTER_DOWN -> pointerDown(e)
            MotionEvent.ACTION_MOVE -> move(e)
            MotionEvent.ACTION_POINTER_UP -> pointerUp(e)
            MotionEvent.ACTION_UP -> up(e)
            MotionEvent.ACTION_CANCEL -> { cancelStroke(); pick = null; loop.clear(); if (figure.held >= 0) letGo(); bust.held = -1; mode = Mode.NONE; grabbed = -1; invalidate() }
        }
        return true
    }

    private fun down(e: MotionEvent, button: Boolean) {
        val pen = isPen(e.getToolType(0)); val mouse = e.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE
        if (pen) {
            requestUnbufferedDispatch(e)
            lastPen = e.eventTime; hover = null
            if (!penEver) { penEver = true; host.onPenSeen() }
        }
        pointer = e.getPointerId(0)
        lastX = e.x; lastY = e.y; downX = e.x; downY = e.y; downTime = e.eventTime; travelled = 0f; fingers = 1
        grabbed = -1
        if (watching) { mode = Mode.PAN; return }
        host.onCanvasTouched()

        // a hand resting on the glass while the pen is close by
        if (!pen && !mouse && penEver && e.eventTime - lastPen < 250) { mode = Mode.NONE; return }

        held?.let { f ->
            if (f is Pose && f.solid) { figure.take(f.doll, e.x, e.y, sx(f.cx, f.cy), sy(f.cx, f.cy), f.unit * view.zoom, f.angle + view.angle); before = f.state; mode = Mode.HANDLE; invalidate(); return }
            if (f is Face) { bust.take(e.x, e.y, sx(f.cx, f.cy), sy(f.cx, f.cy), f.unit * view.zoom); mode = Mode.HANDLE; invalidate(); return }
            val a = grips(f); val r = rotator(a)
            var best = dp(28f); grabbed = 9; if (bending == 2 && f !is Pose) { mode = Mode.HANDLE; return }
            fun near(i: Int, x: Float, y: Float) { val l = hypot(e.x - x, e.y - y); if (l < best) { best = l; grabbed = i } }
            if (bending == 0 || f is Pose) near(8, r[0], r[1]); for (i in 0 until 4) near(i, a[i * 2], a[i * 2 + 1]); for (i in 0 until 4) near(10 + i, (a[i * 2] + a[(i * 2 + 2) % 8]) / 2, (a[i * 2 + 1] + a[(i * 2 + 3) % 8]) / 2)
            mode = Mode.HANDLE; return
        }
        frame?.let { r ->
            val l = sx(r.left, r.top); val t = sy(r.left, r.top); val rr = sx(r.right, r.bottom); val b = sy(r.right, r.bottom); val mx = (l + rr) / 2; val my = (t + b) / 2
            val xs = floatArrayOf(l, rr, rr, l, mx, rr, mx, l); val ys = floatArrayOf(t, t, b, b, t, my, b, my)
            val near = (0 until 8).minBy { hypot(e.x - xs[it], e.y - ys[it]) }
            grabbed = if (hypot(e.x - xs[near], e.y - ys[near]) < dp(30f)) near else if (e.x in l..rr && e.y in t..b) 9 else -1
            mode = if (grabbed >= 0) Mode.HANDLE else Mode.PAN
            return
        }
        if (editSky && sky.on) {
            val s = sky; var best = dp(34f)
            for (i in s.colors.indices) { val l = hypot(sx(s.x(i), s.y(i)) - e.x, sy(s.x(i), s.y(i)) - e.y); if (l < best) { best = l; grabbed = 40 + i } }
            if (s.water) { val q = shoreBead(s); if (hypot(q[0] - e.x, q[1] - e.y) < best) grabbed = 60 }
            if (grabbed >= 0) { mode = Mode.HANDLE; return }
        }
        if (editPoints) {
            val q = doc!!.symmetry
            if (q.on && hypot(sx(q.x, q.y) - e.x, sy(q.x, q.y) - e.y) < dp(34f)) { grabbed = 30; mode = Mode.HANDLE; return }
            val o = doc!!.spiral; if (o.on && o.aims && hypot(sx(o.x, o.y) - e.x, sy(o.x, o.y) - e.y) < dp(34f)) { grabbed = 31; mode = Mode.HANDLE; return }
            val g = doc!!.perspective
            val i = (0 until g.count).minByOrNull { hypot(sx(g.x[it], g.y[it]) - e.x, sy(g.x[it], g.y[it]) - e.y) }
            if (i != null && hypot(sx(g.x[i], g.y[i]) - e.x, sy(g.x[i], g.y[i]) - e.y) < dp(34f)) { grabbed = 20 + i; mode = Mode.HANDLE; return }
        }
        if (!pen && !mouse && !fingerDraws) { mode = Mode.PAN; return }
        val erase = button || e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER
        mode = when {
            erase || tool == Tool.ERASER -> if (startStroke(e, 0, true)) Mode.STROKE else Mode.IGNORE
            tool == Tool.BRUSH && brush.tip == Tip.CLONE && cloneAt == null -> Mode.AIM
            tool == Tool.BRUSH -> if (startStroke(e, 0, false)) Mode.STROKE else Mode.IGNORE
            tool == Tool.PICK -> { sampleColor(e.x, e.y); Mode.PICK }
            tool == Tool.FILL && fillsAlong -> { loop.clear(); loop.add(toX(e.x, e.y)); loop.add(toY(e.x, e.y)); endX = e.x; endY = e.y; Mode.ALONG }
            tool == Tool.LASSO && lassoKind == LassoKind.AREA -> Mode.TAP
            tool == Tool.LASSO -> { endX = e.x; endY = e.y; loop.clear(); loop.add(toX(e.x, e.y)); loop.add(toY(e.x, e.y)); Mode.LASSO }
            else -> Mode.TAP
        }
        invalidate()
    }

    private fun pointerDown(e: MotionEvent) {
        fingers = max(fingers, e.pointerCount)
        if (isPen(e.getToolType(0))) return   // a resting palm never interrupts the pen
        when (mode) {
            Mode.STROKE -> if (e.eventTime - downTime < 260 || travelled < dp(20f)) { cancelStroke(); startPinch(e) }
            Mode.PAN, Mode.TAP, Mode.AIM, Mode.PINCH, Mode.IGNORE, Mode.PICK -> { pick = null; startPinch(e) }
            Mode.LASSO, Mode.ALONG -> if (e.eventTime - downTime < 260 || travelled < dp(20f)) { loop.clear(); startPinch(e) }
            Mode.HANDLE -> if (held != null || frame != null) startPinch(e)
            else -> {}
        }
    }

    private fun startPinch(e: MotionEvent) {
        if (figure.held >= 0) letGo(); bust.held = -1
        mode = Mode.PINCH
        if (e.pointerCount < 2) return
        pinchX = (e.getX(0) + e.getX(1)) / 2; pinchY = (e.getY(0) + e.getY(1)) / 2
        pinchD = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)).coerceAtLeast(1f)
        pinchA = atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0))
        twist = 0f; twisting = false; free = view.angle
    }

    // turning starts only after a clear twist, so that plain zooming keeps the paper steady
    private var twist = 0f; private var twisting = false; private var free = 0f

    private fun turnBy(radians: Float) {
        val a = Math.toDegrees(Math.IEEEremainder(radians.toDouble(), 2 * PI)).toFloat()
        if (!twisting) {
            twist += a
            if (abs(twist) < 7f) return
            twisting = true
            return
        }
        free += a
        var to = Math.IEEEremainder(free.toDouble(), 360.0).toFloat()
        val quarter = Math.round(to / 90f) * 90f
        if (abs(to - quarter) < 3.5f) to = if (quarter == -180f) 180f else quarter
        if (to != view.angle && to % 90f == 0f) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        view.angle = to
    }

    private fun move(e: MotionEvent) {
        val i = e.findPointerIndex(pointer).coerceAtLeast(0)
        val x = e.getX(i); val y = e.getY(i)
        if (e.pointerCount == 1 || mode != Mode.PINCH) travelled += hypot(x - lastX, y - lastY)
        when (mode) {
            Mode.STROKE -> moveStroke(e, i)
            Mode.PAN -> if (travelled > dp(8f)) pan(x - lastX, y - lastY)
            Mode.PINCH -> if (e.pointerCount >= 2) {
                val nx = (e.getX(0) + e.getX(1)) / 2; val ny = (e.getY(0) + e.getY(1)) / 2
                val nd = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)).coerceAtLeast(1f)
                val na = atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0))
                travelled += hypot(nx - pinchX, ny - pinchY) + abs(nd - pinchD)
                val f = held; if (f?.helper == true) doc!!.changed = true
                if (f != null) {
                    val wx = toX(pinchX, pinchY); val wy = toY(pinchX, pinchY); val k = nd / pinchD; val r = na - pinchA
                    val dx = (f.cx - wx) * k; val dy = (f.cy - wy) * k
                    f.cx = toX(nx, ny) + dx * cos(r) - dy * sin(r); f.cy = toY(nx, ny) + dx * sin(r) + dy * cos(r)
                    f.scale = (f.scale * k).coerceIn(.005f, 200f); f.angle += Math.toDegrees(r.toDouble()).toFloat()
                    invalidate()
                } else if (looking) host.onLook(nx - pinchX, ny - pinchY, nd / pinchD, Math.toDegrees(Math.IEEEremainder((na - pinchA).toDouble(), 2 * PI)).toFloat(), false)
                else zoomBy(nd / pinchD, nx, ny, nx - pinchX, ny - pinchY, if (frame == null) na - pinchA else 0f)
                pinchX = nx; pinchY = ny; pinchD = nd; pinchA = na
            }
            Mode.PICK -> sampleColor(x, y)
            Mode.LASSO -> {
                for (h in 0 until e.historySize) { val hx = e.getHistoricalX(i, h); val hy = e.getHistoricalY(i, h); loop.add(toX(hx, hy)); loop.add(toY(hx, hy)) }
                loop.add(toX(x, y)); loop.add(toY(x, y)); endX = x; endY = y; invalidate()
            }
            Mode.ALONG -> { endX = x; endY = y; invalidate() }
            Mode.HANDLE -> handle(x, y)
            else -> {}
        }
        lastX = x; lastY = y
    }

    private fun handle(x: Float, y: Float) {
        val dx = dX(x - lastX, y - lastY); val dy = dY(x - lastX, y - lastY)
        val f = held; if (f?.helper == true) doc!!.changed = true
        if (f is Face) {
            val cx = sx(f.cx, f.cy); val cy = sy(f.cx, f.cy)
            when (bust.held) {
                Figure.MOVE -> { f.cx += dx; f.cy += dy }
                Figure.SIZE -> f.scale = (f.scale * hypot(x - cx, y - cy) / hypot(lastX - cx, lastY - cy).coerceAtLeast(1f)).coerceIn(.005f, 200f)
                Figure.ORBIT -> if (travelled > dp(4f)) bust.turn(f, x - lastX, y - lastY, f.angle + view.angle)
            }
        } else if (f is Pose && f.solid) {
            val cx = sx(f.cx, f.cy); val cy = sy(f.cx, f.cy)
            when (figure.held) {
                -1 -> {}
                Figure.MOVE -> { f.cx += dx; f.cy += dy }
                Figure.SIZE -> f.scale = (f.scale * hypot(x - cx, y - cy) / hypot(lastX - cx, lastY - cy).coerceAtLeast(1f)).coerceIn(.005f, 200f)
                else -> if (travelled > dp(4f)) figure.pull(f.doll, x, y, x - lastX, y - lastY, cx, cy, f.unit * view.zoom, f.angle + view.angle)?.let { f.cx += dX(it[0], it[1]); f.cy += dY(it[0], it[1]) }
            }
        } else if (f != null) {
            val cx = sx(f.cx, f.cy); val cy = sy(f.cx, f.cy)
            if (bending == 2 && f !is Pose) {
                // as if the pen were turning a card: along the card's own directions
                val t = Math.toRadians(-f.angle.toDouble()); val c = cos(t).toFloat(); val s = sin(t).toFloat(); val k = .42f * view.zoom / Aero.d
                f.tilt((dx * c - dy * s) * k * (if (f.flip) -1f else 1f), (dx * s + dy * c) * k)
            } else if (bending == 1 && f !is Pose && grabbed != 9) {
                if (grabbed < 4) f.pullCorner(grabbed, dx, dy) else { f.pullCorner(grabbed - 10, dx, dy); f.pullCorner((grabbed - 9) % 4, dx, dy) }
            } else when (grabbed) {
                9 -> { f.cx += dx; f.cy += dy }
                in 10..13 -> f.stretch(grabbed - 10, dx, dy)
                8 -> {
                    val a = Math.toDegrees((atan2(y - cy, x - cx) - atan2(lastY - cy, lastX - cx)).toDouble()).toFloat()
                    f.angle += a
                }
                else -> f.scale = (f.scale * hypot(x - cx, y - cy) / hypot(lastX - cx, lastY - cy).coerceAtLeast(1f)).coerceIn(.005f, 200f)
            }
        } else if (frame != null && looking && grabbed == 9) host.onLook(x - lastX, y - lastY, 1f, 0f, false)
        else if (frame != null) { dragFrame(grabbed, dx, dy); host.onFrameChanged() }
        else if (grabbed >= 40) { pullSky(grabbed, x, y); doc!!.changed = true; if (fillSky != null) host.onFillPulled() }
        else if (grabbed == 30) { val g = doc!!.symmetry; g.x += dx; g.y += dy; if (g.mode == Symmetry.Mode.WATER && doc!!.sky.water) doc!!.sky.shore = g.y; doc!!.changed = true }
        else if (grabbed == 31) { val g = doc!!.spiral; g.x += dx; g.y += dy; doc!!.changed = true }
        else if (grabbed >= 20) { val g = doc!!.perspective; g.x[grabbed - 20] += dx; g.y[grabbed - 20] += dy; doc!!.changed = true }
        invalidate()
    }

    /** What is seen in the frame while a scenery is being chosen; [looking]: a finger in there looks around. */
    var scene: Bitmap? = null; var looking = false
    private var before = ""

    /** The figure is let go of. A tap chooses a part, or none. */
    private fun letGo() {
        val q = doc!!.pose; val h = figure.held; val g = if (h >= Figure.GRIP) Doll.Grip.entries[h - Figure.GRIP] else null; figure.held = -1
        if (g != null && q.state != before) q.remember(before)
        if (g != null || h == Figure.ORBIT && travelled < dp(8f)) figure.grip = g
        host.onFigure(); invalidate()
    }

    private fun pullSky(what: Int, x: Float, y: Float) {
        val s = sky; val cx = toX(x, y); val cy = toY(x, y); val i = what - 40; val last = s.colors.size - 1
        when {
            what == 60 -> { s.shore = cy; doc!!.symmetry.let { if (it.mode == Symmetry.Mode.WATER) it.y = cy } }
            i == 0 -> { s.x0 = cx; s.y0 = cy }
            i >= last -> { s.x1 = cx; s.y1 = cy }
            else -> { val dx = s.x1 - s.x0; val dy = s.y1 - s.y0; s.at[i] = (((cx - s.x0) * dx + (cy - s.y0) * dy) / (dx * dx + dy * dy).coerceAtLeast(1f)).coerceIn(s.at[i - 1] + .01f, s.at[i + 1] - .01f) }
        }
        // straight up and down is what a sky mostly wants
        if (i == 0 || i == last) { if (abs(s.x1 - s.x0) < dp(9f) / view.zoom) { if (i == 0) s.x0 = s.x1 else s.x1 = s.x0 } }
    }

    private fun pointerUp(e: MotionEvent) {
        if (mode == Mode.STROKE) { if (e.getPointerId(e.actionIndex) == pointer) { endStroke(); mode = Mode.IGNORE }; return }
        if (mode == Mode.PINCH) {
            // carry on with the remaining fingers without a jump
            val left = (0 until e.pointerCount).filter { it != e.actionIndex }
            if (left.size >= 2) {
                val a = left[0]; val b = left[1]
                pinchX = (e.getX(a) + e.getX(b)) / 2; pinchY = (e.getY(a) + e.getY(b)) / 2
                pinchD = hypot(e.getX(a) - e.getX(b), e.getY(a) - e.getY(b)).coerceAtLeast(1f); pinchA = atan2(e.getY(b) - e.getY(a), e.getX(b) - e.getX(a))
            } else { pointer = e.getPointerId(left[0]); lastX = e.getX(left[0]); lastY = e.getY(left[0]) }
        }
    }

    private fun up(e: MotionEvent) {
        if (looking && (mode == Mode.HANDLE || mode == Mode.PINCH)) host.onLook(0f, 0f, 1f, 0f, true)
        when (mode) {
            Mode.STROKE -> { moveStroke(e, 0, true); endStroke() }
            Mode.TAP -> if (hypot(e.x - downX, e.y - downY) < dp(24f)) { val x = toX(e.x, e.y); val y = toY(e.x, e.y); when (tool) { Tool.FILL -> host.onFillAt(x, y); Tool.LASSO -> host.onLassoAt(x, y); else -> host.onTextAt(x, y) } }
            Mode.LASSO -> { val far = if (lassoKind == LassoKind.FREE) travelled else min(abs(endX - downX), abs(endY - downY)) * 4; val q = lassoPath(); loop.clear(); if (far > dp(24f)) host.onLasso(q) else if (travelled < dp(12f)) host.onLassoCleared() }
            Mode.ALONG -> { val x = loop[0]; val y = loop[1]; loop.clear(); host.onFillAt(x, y, if (hypot(e.x - downX, e.y - downY) > dp(14f)) floatArrayOf(toX(e.x, e.y), toY(e.x, e.y)) else null) }
            Mode.PAN -> if (watching && travelled < dp(8f)) host.onCanvasTouched()
            Mode.AIM -> { cloneAt = floatArrayOf(toX(e.x, e.y), toY(e.x, e.y)); cloneBy = null; host.onMessage("Now paint where the copy should go") }
            Mode.PICK -> { sampleColor(e.x, e.y); pick = null; host.onPicked(pickColor, true) }
            Mode.PINCH -> if (held?.helper == true) host.onFigure() else if (e.eventTime - downTime < 320 && travelled < dp(16f) && held == null && frame == null) {
                if (fingers == 2) host.onUndoGesture(false) else if (fingers == 3) host.onUndoGesture(true)
            }
            Mode.HANDLE -> if (figure.held >= 0) letGo() else if (held?.helper == true) { bust.held = -1; host.onFigure(); invalidate() } else if (grabbed in 40..59 && travelled < dp(8f)) host.onSkyColor(grabbed - 40) else if (grabbed >= 40) { if (fillSky != null) host.onFillPulled() else host.onSkyPulled() } else if (floating != null && grabbed == 9 && travelled < dp(8f) && e.eventTime - downTime < 300) {
                val a = corners(floating!!); val r = RectF(a[0], a[1], a[0], a[1]); for (i in 1 until 4) r.union(a[i * 2], a[i * 2 + 1])
                if (r.contains(e.x, e.y)) host.onFloatingTapped()
            }
            else -> {}
        }
        if (isPen(e.getToolType(0))) lastPen = e.eventTime
        mode = Mode.NONE; grabbed = -1
        invalidate()
    }

    override fun onHoverEvent(e: MotionEvent): Boolean {
        val out = e.actionMasked == MotionEvent.ACTION_HOVER_EXIT
        if (isPen(e.getToolType(0))) { lastPen = e.eventTime; hoverErases = e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY != 0 || e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER }
        hover = if (out || doc == null) null else floatArrayOf(e.x, e.y)
        invalidate()
        return true
    }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_SCROLL && doc != null) {
            zoomBy(1.15f.pow(e.getAxisValue(MotionEvent.AXIS_VSCROLL)), e.x, e.y, 0f, 0f); return true
        }
        return super.onGenericMotionEvent(e)
    }

    private fun sampleColor(x: Float, y: Float) {
        pick = floatArrayOf(x, y); pickColor = Render.pick(doc!!, toX(x, y), toY(x, y))
        host.onPicked(pickColor, false); invalidate()
    }

    fun pan(dx: Float, dy: Float) { val x = dX(dx, dy); val y = dY(dx, dy); view.cx -= x; view.cy -= y; host.onViewChanged(); invalidate() }

    /** Scales and turns around the fingers: the canvas point under them stays under them. */
    private fun zoomBy(k: Float, fx: Float, fy: Float, dx: Float, dy: Float, turn: Float = 0f) {
        val wx = toX(fx - dx, fy - dy); val wy = toY(fx - dx, fy - dy)
        view.zoom = (view.zoom * k).coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (turn != 0f) turnBy(turn)
        view.cx = wx - dX(fx - width / 2f, fy - height / 2f); view.cy = wy - dY(fx - width / 2f, fy - height / 2f)
        host.onViewChanged(); invalidate()
    }

    /** Glides to a zoom level, center and angle. */
    fun glide(cx: Float, cy: Float, z: Float, angle: Float = view.angle) {
        val v = view; val a0 = v.angle; val da = Math.IEEEremainder((angle - a0).toDouble(), 360.0).toFloat(); val x0 = v.cx; val y0 = v.cy; val z0 = v.zoom; val z1 = z.coerceIn(MIN_ZOOM, MAX_ZOOM)
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260; interpolator = android.view.animation.DecelerateInterpolator(1.6f)
            addUpdateListener { val t = it.animatedValue as Float; v.zoom = z0 * (z1 / z0).pow(t); v.cx = x0 + (cx - x0) * t; v.cy = y0 + (cy - y0) * t; v.angle = if (t >= 1f) angle else a0 + da * t; host.onViewChanged(); invalidate() }
            start()
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (changed) systemGestureExclusionRects = listOf(Rect(0, 0, width, height))
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); loader.shutdown() }

    companion object { private const val HOLD = 480L; const val MIN_ZOOM = .02f; const val MAX_ZOOM = 64f }
}
