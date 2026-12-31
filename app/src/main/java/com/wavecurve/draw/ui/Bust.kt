package com.wavecurve.draw.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import android.view.View
import com.wavecurve.draw.R
import com.wavecurve.draw.engine.Face
import com.wavecurve.draw.engine.Heads
import com.wavecurve.draw.engine.Portrait
import com.wavecurve.draw.engine.Visage
import com.wavecurve.draw.ui.Aero.dp
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The anime head on the canvas: shows it, and turns, moves and sizes it. Its pictures are drawn aside, like those of the [Figure]. */
class Bust(private val view: View) {
    /** What is held right now, one of [Figure.ORBIT], [Figure.MOVE] and [Figure.SIZE], or -1. */
    var held = -1

    private class Look(val version: Int, val scale: Float, val x: Float, val y: Float, val roll: Float, val w: Int, val h: Int)
    private var shot: Portrait.Shot? = null; private var seen: Look? = null; private var fine = false
    private var busy = false; private var still = false; private var portrait: Portrait? = null
    private val rest = Runnable { still = true; view.invalidate() }
    private val m = Matrix(); private val full = Matrix(); private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /** Lets go of its pictures when no head is shown. */
    fun sleep() { if (portrait != null) forget() }
    fun forget() { shot = null; seen = null; portrait = null; held = -1; view.removeCallbacks(rest) }

    private fun ask(f: Face, l: Look, best: Boolean) {
        if (busy) return
        busy = true; val copy = f.copy(); val pen = portrait ?: Portrait().also { portrait = it }; val more = dp(48f); val context = view.context.applicationContext
        Studio.later({ Heads.load(context); pen.draw(copy, l.scale, l.x, l.y, l.roll, RectF(-more, -more, l.w + more, l.h + more), dp(.95f) * copy.line, true, if (best) 2f else 1f, if (best) Portrait.MOST else 700_000f) }) { busy = false; if (portrait === pen) { shot = it; seen = l; fine = best }; view.invalidate() }
    }

    /** The middle of head and neck comes to ([x], [y]) on the screen, with [scale] pixels to one metre. */
    fun draw(c: Canvas, f: Face, x: Float, y: Float, scale: Float, roll: Float) {
        val want = Look(f.version, scale, x, y, roll, view.width, view.height); var s = seen
        val turned = s == null || s.version != f.version || s.scale != scale || s.roll != roll; val cut = shot?.whole == false && (turned || s!!.x != x || s.y != y || s.w != want.w || s.h != want.h)
        if (s == null || s.version != f.version || cut || shot == null && (s.x != x || s.y != y)) { still = false; view.removeCallbacks(rest); ask(f, want, false); s = seen }
        else if (turned || !fine) { if (still && !busy) { still = false; ask(f, want, true); s = seen } else { view.removeCallbacks(rest); view.postDelayed(rest, 130) } }
        val pic = shot ?: return; s ?: return
        // until the new picture is there, the last one is moved to where it belongs
        full.reset(); if (s.scale != scale || s.roll != roll || s.x != x || s.y != y) { full.postTranslate(-s.x, -s.y); full.postScale(scale / s.scale, scale / s.scale); full.postRotate(roll - s.roll); full.postTranslate(x, y) }
        pic.on(m); m.postConcat(full); val a = f.strength; p.style = Paint.Style.FILL
        fun put(b: Bitmap?, color: Int, k: Float) { b ?: return; p.color = color; p.alpha = Math.round(a * k * 255); c.drawBitmap(b, m, p) }
        put(pic.shade, Aero.t(SHADE), .62f); put(pic.thirds, THIRDS, .9f); put(pic.cross, CROSS, .9f)
        // a light rim keeps the lines readable on dark paint
        val o = dp(.75f); for (i in 0..3) { c.save(); c.translate(if (i % 2 == 0) -o else o, if (i < 2) -o else o); put(pic.lines, -1, .27f); c.restore() }
        put(pic.lines, Aero.t(LINE), 1f)
        if (pic.rings.isNotEmpty()) {
            p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; val k = scale / s.scale; p.strokeWidth = dp(1.3f) / k; c.save(); c.concat(full)
            for (r in pic.rings) { p.color = if (r.kind == Portrait.BALL) Aero.AQUA else BOX; p.alpha = Math.round(a * 220); p.pathEffect = null; c.drawPath(r.front, p); p.alpha = Math.round(a * 90); p.pathEffect = dash; c.drawPath(r.back, p) }
            p.pathEffect = null; p.style = Paint.Style.FILL; c.restore()
        }
        p.alpha = 255
    }
    private val dash = DashPathEffect(floatArrayOf(dp(4f), dp(5f)), 0f)

    // -- the handles

    private val move = view.context.getDrawable(R.drawable.ic_move)!!.mutate(); private val size = view.context.getDrawable(R.drawable.ic_scale)!!.mutate()

    /** Below the neck: to move it, and to make it larger or smaller. */
    private fun feet(x: Float, y: Float, scale: Float): FloatArray { val cy = min(y + .205f * scale + dp(8f), view.height - dp(40f)); val cx = x.coerceIn(dp(50f), max(dp(50f), view.width - dp(50f))); return floatArrayOf(cx - dp(22f), cy, cx + dp(22f), cy) }

    fun drawHandles(c: Canvas, x: Float, y: Float, scale: Float) {
        val f = feet(x, y, scale)
        for (i in 0..1) { if (held == (if (i == 0) Figure.SIZE else Figure.MOVE)) continue; bead(c, f[i * 2], f[i * 2 + 1], dp(14f), p, held >= 0); val g = if (i == 0) move else size; val h = dp(8f); g.setTint(-1); g.setBounds((f[i * 2] - h).toInt(), (f[i * 2 + 1] - h).toInt(), (f[i * 2] + h).toInt(), (f[i * 2 + 1] + h).toInt()); g.draw(c) }
    }

    /** What is under the pen. */
    fun take(px: Float, py: Float, x: Float, y: Float, scale: Float) { held = Figure.ORBIT; var best = dp(26f); val f = feet(x, y, scale); for (i in 0..1) { val l = hypot(px - f[i * 2], py - f[i * 2 + 1]); if (l < best) { best = l; held = if (i == 0) Figure.MOVE else Figure.SIZE } } }

    /** Turns the head like a ball under the finger, which went by ([dx], [dy]). */
    fun turn(f: Face, dx: Float, dy: Float, roll: Float) { val r = Math.toRadians(roll.toDouble()); val c = cos(r).toFloat(); val s = sin(r).toFloat(); val k = dp(115f); f.orbit((dx * c + dy * s) / k, (dy * c - dx * s) / k) }

    companion object { private val LINE = 0xFF0A5F9A.toInt(); private val SHADE = 0xFF1FA3EE.toInt(); val CROSS = 0xFFE8622C.toInt(); val THIRDS = 0xFF3E9E1F.toInt(); val BOX = 0xFF7A4FD0.toInt() }
}

/** One of the faces to begin with, to choose from. */
@SuppressLint("ViewConstructor")
class FaceChip(c: Context, private val which: Int) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Aero.semibold; textSize = dp(12f) }; private val name = Visage.ALL[which].label
    init { isClickable = true; isFocusable = true; contentDescription = name }
    override fun setSelected(on: Boolean) { super.setSelected(on); background = Gel(if (on) Gel.Kind.AQUA else Gel.Kind.CLEAR, dp(14f)) }
    override fun onDraw(c: Canvas) {
        p.color = if (isSelected) Aero.ON else Aero.INK; val w = p.measureText(name); p.textScaleX = min(1f, (width - dp(6f)) / w); c.drawText(name, width / 2f, height - dp(6f), p); p.textScaleX = 1f
        val b = picture(context, which, width - dp(8), height - dp(22)) { invalidate() } ?: return; c.drawBitmap(b, dp(4f), dp(3f), p)
    }

    private companion object {
        val small = LruCache<Int, Bitmap>(16); val asked = HashSet<Int>(); val waiting = HashMap<Int, ArrayList<() -> Unit>>(); val portrait by lazy { Portrait() }
        /** Null while it is still being made. */
        fun picture(c: Context, which: Int, w: Int, h: Int, done: () -> Unit): Bitmap? {
            val key = (w * 4096 + h) * 16 + which; small.get(key)?.let { return it }; if (!asked.add(key)) { waiting.getOrPut(key) { ArrayList() }.add(done); return null }; val context = c.applicationContext
            Studio.later({
                Heads.load(context); val f = Face().apply { become(Visage.ALL[which]); cross = false; ball = false; shade = 0f }; val k = min(w / .24f, h / .285f); val out = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
                portrait.draw(f, k, w / 2f, h * .60f, 0f, null, dp(.52f), false, 3f)?.let { s -> val m = Matrix(); s.on(m); Canvas(out).drawBitmap(s.lines, m, Paint(Paint.FILTER_BITMAP_FLAG)) }; out
            }, true) { small.put(key, it); asked.remove(key); done(); waiting.remove(key)?.forEach { f -> f() } }
            return if (Studio.patient) small.get(key) else null
        }
    }
}
