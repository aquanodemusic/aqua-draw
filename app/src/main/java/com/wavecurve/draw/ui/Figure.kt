package com.wavecurve.draw.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.View
import com.wavecurve.draw.R
import com.wavecurve.draw.engine.Contour
import com.wavecurve.draw.engine.Doll
import com.wavecurve.draw.engine.Dolls
import com.wavecurve.draw.engine.Pose
import com.wavecurve.draw.ui.Aero.dp
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Where outlines of the movable figure are drawn without holding anything up. */
object Studio {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "figure").apply { isDaemon = true } }
    /** The little pictures wait here, so that the figure itself never has to. */
    private val aside = Executors.newSingleThreadExecutor { Thread(it, "poses").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val main = Handler(Looper.getMainLooper())
    /** Everything at once instead, for tests. */
    var patient = false

    fun <T> later(make: () -> T, idly: Boolean = false, done: (T) -> Unit) { if (patient) done(make()) else (if (idly) aside else worker).execute { val r = make(); main.post { done(r) } } }

    private val small = LruCache<Int, Bitmap>(80); private val contour by lazy { Contour() }

    private val asked = HashSet<Int>(); private val waiting = HashMap<Int, ArrayList<() -> Unit>>()

    /** A little picture of one of the ready poses; null while it is still being made. */
    fun chip(male: Boolean, stance: Int, w: Int, h: Int, done: () -> Unit): Bitmap? {
        val key = ((w * 4096 + h) * 64 + stance) * 2 + (if (male) 1 else 0); small.get(key)?.let { return it }; if (!asked.add(key)) { waiting.getOrPut(key) { ArrayList() }.add(done); return null }
        later({
            val d = Doll().apply { this.male = male; take(stance) }; val b = contour.around(d); val k = min(w / b.width(), h / b.height()); val out = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
            contour.draw(d, k, w / 2f - b.centerX() * k, h / 2f - b.centerY() * k, 0f, null, dp(1.15f), false, 2f)?.let { s -> val m = Matrix(); s.on(m); Canvas(out).drawBitmap(s.lines, m, Paint(Paint.FILTER_BITMAP_FLAG)) }; out
        }, true) { small.put(key, it); asked.remove(key); done(); waiting.remove(key)?.forEach { f -> f() } }
        return if (patient) small.get(key) else null
    }
}

/** The movable figure on the canvas: shows it, and knows where to take hold of it. */
class Figure(private val view: View) {
    /** What was taken hold of last; the panel turns this part. */
    var grip: Doll.Grip? = null
    /** What is held right now: a grip counts from [GRIP] on. */
    var held = -1

    // -- the picture

    private class Look(val version: Int, val scale: Float, val x: Float, val y: Float, val roll: Float, val w: Int, val h: Int)
    private var shot: Contour.Shot? = null; private var seen: Look? = null; private var fine = false
    private var busy = false; private var still = false; private var contour: Contour? = null
    private val rest = Runnable { still = true; view.invalidate() }
    private val m = Matrix(); private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /** Lets go of its pictures when no figure is shown. */
    fun sleep() { if (contour != null) forget() }

    fun forget() { shot = null; seen = null; contour = null; grip = null; held = -1; view.removeCallbacks(rest) }

    private fun ask(d: Doll, l: Look, best: Boolean) {
        if (busy) return
        busy = true; val copy = d.copy(); val pen = contour ?: Contour().also { contour = it }; val more = dp(48f)
        Studio.later({ pen.draw(copy, l.scale, l.x, l.y, l.roll, RectF(-more, -more, l.w + more, l.h + more), dp(1.7f), true, if (best) 2f else 1f, if (best) Contour.MOST else 1_000_000f) }) { busy = false; if (contour === pen) { shot = it; seen = l; fine = best }; view.invalidate() }
    }

    /** The pelvis comes to ([x], [y]) on the screen, with [scale] pixels to one unit. */
    fun draw(c: Canvas, q: Pose, x: Float, y: Float, scale: Float, roll: Float, strength: Float) {
        q.doll.ready(view.context); val d = q.doll; val want = Look(d.version, scale, x, y, roll, view.width, view.height); var s = seen
        val turned = s == null || s.version != d.version || s.scale != scale || s.roll != roll; val cut = shot?.whole == false && (turned || s!!.x != x || s.y != y || s.w != want.w || s.h != want.h)
        val stale = s == null || s.version != d.version || cut || shot == null && (s.x != x || s.y != y)
        if (stale) { still = false; view.removeCallbacks(rest); ask(d, want, false); s = seen }
        else if (turned || !fine) { if (still && !busy) { still = false; ask(d, want, true); s = seen } else { view.removeCallbacks(rest); view.postDelayed(rest, 130) } }
        val pic = shot ?: return; s ?: return
        // until the new picture is there, the last one is moved to where it belongs
        pic.on(m); if (s.scale != scale || s.roll != roll || s.x != x || s.y != y) { m.postTranslate(-s.x, -s.y); m.postScale(scale / s.scale, scale / s.scale); m.postRotate(roll - s.roll); m.postTranslate(x, y) }
        // a light rim keeps the lines readable on dark paint
        p.color = -1; p.alpha = Math.round(strength * 70); val o = dp(.75f); for (i in 0..3) { c.save(); c.translate(if (i % 2 == 0) -o else o, if (i < 2) -o else o); c.drawBitmap(pic.lines, m, p); c.restore() }
        p.color = Aero.AQUA; p.alpha = Math.round(strength * 255); c.drawBitmap(pic.lines, m, p); p.alpha = 255
    }

    // -- the handles

    private val move = view.context.getDrawable(R.drawable.ic_move)!!.mutate(); private val size = view.context.getDrawable(R.drawable.ic_scale)!!.mutate()
    private fun few(scale: Float) = scale < dp(11f)

    /** Below the figure: to move it, and to make it larger or smaller. */
    private fun feet(d: Doll, x: Float, y: Float, scale: Float, roll: Float): FloatArray { val b = d.bounds(scale, x, y, roll); val cy = min(b.bottom + dp(6f), view.height - dp(40f)); val cx = x.coerceIn(dp(50f), maxOf(dp(50f), view.width - dp(50f))); return floatArrayOf(cx - dp(22f), cy, cx + dp(22f), cy) }

    fun drawHandles(c: Canvas, d: Doll, x: Float, y: Float, scale: Float, roll: Float) {
        for (g in Doll.Grip.entries.sortedBy { (d.view * d.spot(it)).z }) {
            if (g.small && few(scale) || held >= 0 && held != GRIP + g.ordinal) continue   // the others step aside while one is being pulled
            val s = d.seen(d.spot(g), scale, x, y, roll); bead(c, s.x, s.y, dp(if (g.small) 5f else if (g.ordinal < 3) 8f else 6.5f), p, held >= 0, if (g == grip) 0xFF69BE22.toInt() else Aero.AQUA)
        }
        if (held >= 0 && held != MOVE && held != SIZE) return
        val f = feet(d, x, y, scale, roll)
        for (i in 0..1) { if (held == (if (i == 0) SIZE else MOVE)) continue; bead(c, f[i * 2], f[i * 2 + 1], dp(14f), p, held >= 0); val g = if (i == 0) move else size; val h = dp(8f); g.setTint(-1); g.setBounds((f[i * 2] - h).toInt(), (f[i * 2 + 1] - h).toInt(), (f[i * 2] + h).toInt(), (f[i * 2 + 1] + h).toInt()); g.draw(c) }
    }

    private var offX = 0f; private var offY = 0f

    /** What is under the pen. */
    fun take(d: Doll, px: Float, py: Float, x: Float, y: Float, scale: Float, roll: Float) {
        held = ORBIT; var best = dp(26f); val f = feet(d, x, y, scale, roll)
        for (i in 0..1) { val l = hypot(px - f[i * 2], py - f[i * 2 + 1]); if (l < best) { best = l; held = if (i == 0) MOVE else SIZE } }
        for (g in Doll.Grip.entries) { if (g.small && few(scale)) continue; val s = d.seen(d.spot(g), scale, x, y, roll); val l = hypot(px - s.x, py - s.y) + (if (g.small) dp(2f) else 0f); if (l < best) { best = l; held = GRIP + g.ordinal; offX = s.x - px; offY = s.y - py } }
    }

    /** Pulls the held part to the pen at ([px], [py]), which came by ([dx], [dy]). Returns how far the whole figure moves on the screen, if it does. */
    fun pull(d: Doll, px: Float, py: Float, dx: Float, dy: Float, x: Float, y: Float, scale: Float, roll: Float): FloatArray? {
        val r = Math.toRadians(roll.toDouble()); val c = cos(r).toFloat(); val s = sin(r).toFloat()
        if (held < GRIP) { val k = dp(115f); d.orbit((dx * c + dy * s) / k, (dy * c - dx * s) / k); return null }
        val g = Doll.Grip.entries[held - GRIP]; val at = d.seen(d.spot(g), scale, x, y, roll)
        // the part comes to where the pen is; the head turns by as much as the pen moves
        val mx = if (g == Doll.Grip.HEAD) dx else px + offX - at.x; val my = if (g == Doll.Grip.HEAD) dy else py + offY - at.y; val k = scale * at.z
        return if (d.pull(g, (mx * c + my * s) / k, (mx * s - my * c) / k) != null) floatArrayOf(mx, my) else null
    }

    companion object { const val ORBIT = 0; const val MOVE = 1; const val SIZE = 2; const val GRIP = 3 }
}

/** One of the ready poses of the movable figure to choose from. */
@SuppressLint("ViewConstructor")
class DollChip(c: Context, private val male: Boolean, private val stance: Int) : View(c) {
    private val p = Paint(Paint.FILTER_BITMAP_FLAG)
    init { isClickable = true; isFocusable = true; contentDescription = "Pose ${stance + 1}" }
    override fun setSelected(on: Boolean) { super.setSelected(on); background = Gel(if (on) Gel.Kind.AQUA else Gel.Kind.CLEAR, dp(14f)) }
    override fun onDraw(c: Canvas) { val e = dp(5); val b = Studio.chip(male, stance, width - 2 * e, height - 2 * e) { invalidate() } ?: return; p.color = if (isSelected) Aero.ON else Aero.INK; c.drawBitmap(b, e.toFloat(), e.toFloat(), p) }
}
