package com.wavecurve.draw.engine

import android.graphics.Bitmap
import android.graphics.Color
import java.nio.IntBuffer

/**
 * Helpers for raw premultiplied pixels exactly as they sit in bitmap memory.
 * Working on that memory directly avoids the rounding losses of get/setPixels.
 */
object Px {
    /** Bit position of red / blue inside a native pixel int (differs between phones and the test host). */
    val R: Int
    val B: Int

    init {
        val b = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.RED)
        val a = IntArray(1)
        b.copyPixelsToBuffer(IntBuffer.wrap(a))
        if (a[0] and 0xFF == 0xFF) { R = 0; B = 16 } else { R = 16; B = 0 }
    }

    /**
     * An empty image that counts in pixels only. Images normally carry the screen density of the moment they were made
     * in and are scaled when drawn into one of another density, which happens when the display size setting changes.
     */
    fun bitmap(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { density = Bitmap.DENSITY_NONE }

    /** Opaque ARGB color to a native premultiplied pixel with the given alpha (0..255). */
    fun premul(argb: Int, alpha: Int = 255): Int {
        val r = (Color.red(argb) * alpha + 127) / 255
        val g = (Color.green(argb) * alpha + 127) / 255
        val b = (Color.blue(argb) * alpha + 127) / 255
        return (alpha shl 24) or (g shl 8) or (r shl R) or (b shl B)
    }

    /** Native premultiplied pixel to straight ARGB. */
    fun toArgb(p: Int): Int {
        val a = p ushr 24
        if (a == 0) return 0
        fun un(c: Int) = ((c * 255 + a / 2) / a).coerceAtMost(255)
        return Color.argb(a, un((p ushr R) and 255), un((p ushr 8) and 255), un((p ushr B) and 255))
    }

    /** Largest per-channel difference of two native pixels, 0..255. */
    fun diff(a: Int, b: Int): Int {
        var m = Math.abs((a and 255) - (b and 255))
        m = Math.max(m, Math.abs(((a ushr 8) and 255) - ((b ushr 8) and 255)))
        m = Math.max(m, Math.abs(((a ushr 16) and 255) - ((b ushr 16) and 255)))
        return Math.max(m, Math.abs((a ushr 24) - (b ushr 24)))
    }

    fun read(b: Bitmap, into: IntArray) { b.copyPixelsToBuffer(IntBuffer.wrap(into)) }
    fun write(b: Bitmap, from: IntArray) { b.copyPixelsFromBuffer(IntBuffer.wrap(from)) }
}
