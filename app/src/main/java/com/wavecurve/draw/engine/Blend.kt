package com.wavecurve.draw.engine

import android.graphics.BlendMode

/** How a layer mixes with everything below it. */
enum class Blend(val label: String, val mode: BlendMode) {
    NORMAL("Normal", BlendMode.SRC_OVER),
    MULTIPLY("Multiply", BlendMode.MULTIPLY), DARKEN("Darken", BlendMode.DARKEN), BURN("Color burn", BlendMode.COLOR_BURN),
    SCREEN("Screen", BlendMode.SCREEN), LIGHTEN("Lighten", BlendMode.LIGHTEN), DODGE("Color dodge", BlendMode.COLOR_DODGE), ADD("Add", BlendMode.PLUS),
    OVERLAY("Overlay", BlendMode.OVERLAY), SOFT("Soft light", BlendMode.SOFT_LIGHT), HARD("Hard light", BlendMode.HARD_LIGHT),
    DIFFERENCE("Difference", BlendMode.DIFFERENCE), EXCLUSION("Exclusion", BlendMode.EXCLUSION),
    HUE("Hue", BlendMode.HUE), SATURATION("Saturation", BlendMode.SATURATION), COLOR("Color", BlendMode.COLOR), LUMINOSITY("Luminosity", BlendMode.LUMINOSITY);

    companion object { fun of(name: String?): Blend = entries.firstOrNull { it.name == name } ?: NORMAL }
}

/** How a pen mixes with the paint already on its own layer. */
enum class PenBlend(val label: String) {
    NORMAL("Normal"), MULTIPLY("Multiply"), SCREEN("Screen"), OVERLAY("Overlay"), ADD("Add"), DARKEN("Darken"), LIGHTEN("Lighten"), DIFFERENCE("Difference"),
    BEHIND("Behind"), INSIDE("Only on paint");

    /** Mixes one straight color channel [s] with the straight channel [b] below it, both 0..255. */
    fun mix(b: Int, s: Int): Int = when (this) {
        MULTIPLY -> (b * s + 127) / 255
        SCREEN -> b + s - (b * s + 127) / 255
        OVERLAY -> if (b < 128) (2 * b * s + 127) / 255 else 255 - (2 * (255 - b) * (255 - s) + 127) / 255
        ADD -> minOf(255, b + s)
        DARKEN -> minOf(b, s)
        LIGHTEN -> maxOf(b, s)
        DIFFERENCE -> Math.abs(b - s)
        else -> s
    }

    companion object { fun of(name: String?): PenBlend = entries.firstOrNull { it.name == name } ?: NORMAL }
}
