package com.wavecurve.draw.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View
import com.wavecurve.draw.R

/** Colors, type and the glossy surfaces shared by the whole interface. */
object Aero {
    /** null is the original aqua look. */
    var theme: Theme? = null
        set(v) {
            field = v; version++
            INK = t(0xFF0B3654.toInt()); INK_SOFT = t(0xFF47708D.toInt()); AQUA = v?.line ?: 0xFF0E8FE0.toInt(); DEEP = t(0xFF0A5FA8.toInt()); ON = v?.on ?: -1
        }
    /** Grows with every theme change, so that surfaces know when to repaint. */
    var version = 0; private set
    var INK = 0xFF0B3654.toInt(); private set
    var INK_SOFT = 0xFF47708D.toInt(); private set
    var AQUA = 0xFF0E8FE0.toInt(); private set
    var DEEP = 0xFF0A5FA8.toInt(); private set
    /** Text and signs on accent-colored buttons. */
    var ON = -1; private set
    /** An interface color, given in the original blue, as the current theme wants it. */
    fun t(argb: Int): Int = theme?.map(argb) ?: argb
    const val WARN = 0xFFC73A2B.toInt()

    lateinit var regular: Typeface; private set
    lateinit var semibold: Typeface; private set
    var d = 1f; private set

    fun init(c: Context) {
        d = c.resources.displayMetrics.density
        regular = c.resources.getFont(R.font.selawik_regular)
        semibold = c.resources.getFont(R.font.selawik_semibold)
    }

    fun dp(v: Float): Float = v * d
    fun dp(v: Int): Int = Math.round(v * d)

    fun shadow(v: View, elevation: Float) {
        v.elevation = dp(elevation)
        v.outlineAmbientShadowColor = Aero.t(0xFF0A5A96.toInt())
        v.outlineSpotShadowColor = Aero.t(0xFF0A4C80.toInt())
    }
}

/** Frosted white-blue glass with a light band across the top, used for bars and panels. */
class Glass(private val radius: Float) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val gloss = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xE6FFFFFF.toInt(); strokeWidth = Aero.dp(1.2f) }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Aero.t(0x806FB4DB.toInt()); strokeWidth = Aero.dp(0.8f) }
    private val r = RectF(); private val band = Path(); private val clip = Path(); private var version = 0

    override fun onBoundsChange(b: Rect) {
        version = Aero.version; edge.color = Aero.t(0x806FB4DB.toInt())
        r.set(b); val h = r.height()
        fill.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(Aero.t(0xFAF8FDFF.toInt()), Aero.t(0xF7E6F6FE.toInt()), Aero.t(0xF7CDEBFB.toInt())), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
        val gh = minOf(h * 0.48f, Aero.dp(30f))
        gloss.shader = LinearGradient(0f, r.top, 0f, r.top + gh, 0xF2FFFFFF.toInt(), 0x40FFFFFF, Shader.TileMode.CLAMP)
        band.reset()
        band.moveTo(r.left, r.top); band.lineTo(r.right, r.top); band.lineTo(r.right, r.top + gh * 0.82f)
        band.quadTo(r.centerX(), r.top + gh * 1.18f, r.left, r.top + gh * 0.82f); band.close()
        clip.reset(); clip.addRoundRect(r, radius, radius, Path.Direction.CW)
    }

    override fun draw(c: Canvas) {
        if (version != Aero.version) onBoundsChange(bounds)
        c.drawRoundRect(r, radius, radius, fill)
        c.save(); c.clipPath(clip); c.drawPath(band, gloss); c.restore()
        val i = Aero.dp(1.2f)
        c.drawRoundRect(r.left + i, r.top + i, r.right - i, r.bottom - i, radius - i, radius - i, rim)
        val e = Aero.dp(0.4f)
        c.drawRoundRect(r.left + e, r.top + e, r.right - e, r.bottom - e, radius, radius, edge)
    }

    override fun getOutline(o: Outline) { o.setRoundRect(bounds, radius); o.alpha = 0.95f }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A wet, candy-like button surface. */
class Gel(private val kind: Kind, private val radius: Float) : Drawable() {
    enum class Kind { AQUA, LEAF, CLEAR, PRESSED }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val gloss = Paint(Paint.ANTI_ALIAS_FLAG); private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Aero.dp(1f) }
    private val r = RectF(); private val clip = Path(); private var version = 0

    override fun onBoundsChange(b: Rect) {
        version = Aero.version
        r.set(b); val i = Aero.dp(0.5f); r.inset(i, i)
        val cols = when (kind) {
            Kind.AQUA -> intArrayOf(Aero.t(0xFF6FD3FF.toInt()), Aero.t(0xFF27A8F2.toInt()), Aero.t(0xFF0A82DC.toInt()), Aero.t(0xFF2FB6F7.toInt()))
            Kind.LEAF -> intArrayOf(0xFFB5E86A.toInt(), 0xFF76C52B.toInt(), 0xFF4FA312.toInt(), 0xFF86D43A.toInt())
            Kind.CLEAR -> intArrayOf(0xFFFFFFFF.toInt(), Aero.t(0xFFEAF7FE.toInt()), Aero.t(0xFFD5EEFB.toInt()), Aero.t(0xFFF0FAFF.toInt()))
            Kind.PRESSED -> intArrayOf(Aero.t(0xFFB9E4F9.toInt()), Aero.t(0xFFA6DBF6.toInt()), Aero.t(0xFF97D3F2.toInt()), Aero.t(0xFFB4E2F8.toInt()))
        }
        edge.color = when (kind) { Kind.AQUA -> Aero.t(0xFF0A6DB9.toInt()); Kind.LEAF -> 0xFF3F8A0C.toInt(); else -> Aero.t(0xFF93C7E4.toInt()) }
        fill.shader = LinearGradient(0f, r.top, 0f, r.bottom, cols, floatArrayOf(0f, .5f, .54f, 1f), Shader.TileMode.CLAMP)
        val strong = kind == Kind.AQUA || kind == Kind.LEAF
        gloss.shader = LinearGradient(0f, r.top, 0f, r.centerY(), if (strong) 0xB3FFFFFF.toInt() else 0xCCFFFFFF.toInt(), if (strong) 0x26FFFFFF else 0x33FFFFFF, Shader.TileMode.CLAMP)
        glow.shader = RadialGradient(r.centerX(), r.bottom, maxOf(r.width() * 0.5f, 1f), if (strong) Aero.t(0x80E0FFFF.toInt()) else 0x00FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        clip.reset(); clip.addRoundRect(r, radius, radius, Path.Direction.CW)
    }

    override fun draw(c: Canvas) {
        if (version != Aero.version) onBoundsChange(bounds)
        c.drawRoundRect(r, radius, radius, fill)
        c.save(); c.clipPath(clip); c.drawRect(r.left, r.centerY(), r.right, r.bottom, glow); c.restore()
        val i = Aero.dp(1.4f)
        val rr = (radius - i).coerceAtLeast(1f)
        c.drawRoundRect(r.left + i, r.top + i, r.right - i, r.centerY() + Aero.dp(0.5f), rr, minOf(rr, r.height() * 0.4f), gloss)
        c.drawRoundRect(r, radius, radius, edge)
    }

    override fun getOutline(o: Outline) { o.setRoundRect(bounds, radius); o.alpha = 1f }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Sky, a soft wave of water and a few drifting bubbles: the backdrop of the gallery. */
class Sky : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun draw(c: Canvas) {
        val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
        p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(Aero.t(0xFF4FB9F2.toInt()), Aero.t(0xFFA9E1FB.toInt()), Aero.t(0xFFEFFBFF.toInt())), floatArrayOf(0f, .45f, .8f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * .82f, h * .02f, w * .9f, 0xCCFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        wave(c, w, h, .80f, .030f, .3f, 0x59FFFFFF, Aero.t(0x3387D8F8))
        wave(c, w, h, .84f, .036f, 2.2f, Aero.t(0x8C6FCDF5.toInt()), Aero.t(0xB32E9FE0.toInt()))
        wave(c, w, h, .895f, .026f, 4.4f, Aero.t(0xCC43B4EE.toInt()), Aero.t(0xF20B74C6.toInt()))
        for (b in BUBBLES) bubble(c, b[0] * w, b[1] * h, b[2] * w)
        p.shader = null
    }

    private fun wave(c: Canvas, w: Float, h: Float, y: Float, a: Float, ph: Float, top: Int, bottom: Int) {
        path.reset(); path.moveTo(0f, h)
        for (i in 0..48) { val t = i / 48f; path.lineTo(t * w, h * (y - a * Math.sin(t * 5.6 + ph).toFloat())) }
        path.lineTo(w, h); path.close()
        p.shader = LinearGradient(0f, h * (y - a), 0f, h, top, bottom, Shader.TileMode.CLAMP)
        c.drawPath(path, p)
    }

    private fun bubble(c: Canvas, x: Float, y: Float, r: Float) {
        p.shader = RadialGradient(x, y, r, intArrayOf(0x08FFFFFF, 0x1FFFFFFF, 0x99FFFFFF.toInt()), floatArrayOf(0f, .78f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, p)
        p.shader = RadialGradient(x - r * .38f, y - r * .42f, r * .34f, 0xE6FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawCircle(x - r * .38f, y - r * .42f, r * .34f, p)
    }

    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE

    private companion object {
        val BUBBLES = arrayOf(floatArrayOf(.90f, .17f, .055f), floatArrayOf(.70f, .085f, .024f), floatArrayOf(.08f, .74f, .045f),
            floatArrayOf(.20f, .79f, .020f), floatArrayOf(.93f, .70f, .030f), floatArrayOf(.52f, .93f, .026f), floatArrayOf(.76f, .90f, .045f))
    }
}

/** Grey squares that stand for "transparent". */
class Checker(private val cell: Float) : Drawable() {
    private val a = Paint().apply { color = Color.WHITE }; private val b = Paint().apply { color = Aero.t(0xFFDDE6EC.toInt()) }
    override fun draw(c: Canvas) {
        c.drawRect(bounds, a)
        var y = 0
        while (y * cell < bounds.height()) {
            var x = y % 2
            while (x * cell < bounds.width()) {
                c.drawRect(bounds.left + x * cell, bounds.top + y * cell, minOf(bounds.left + (x + 1) * cell, bounds.right.toFloat()), minOf(bounds.top + (y + 1) * cell, bounds.bottom.toFloat()), b)
                x += 2
            }
            y++
        }
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
}
