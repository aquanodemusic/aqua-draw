package com.wavecurve.draw.engine

import kotlin.math.*

/** Things in a scenery that can be given a color of their own. [key]: which of the colors stands for all of them. */
enum class Part(val label: String, internal val key: Int, internal val all: IntArray) {
    SUN("Sunlight", 31, intArrayOf(3, 4, 8, 9, 11, 14, 17, 18, 20, 23, 25, 28, 30)),
    SHADE("Shadows", 32, intArrayOf(5, 6, 7, 10, 12, 16, 21, 22, 24, 26, 27, 29)),
    SKY("Sky", 0, intArrayOf(0, 1)),
    CLOUD("Clouds", 14, intArrayOf(14, 15, 16)),
    STONE("Concrete", 3, intArrayOf(3, 4, 5, 6)),
    STEEL("Steel", 20, intArrayOf(20, 21, 22, 23, 24)),
    LEAF("Foliage", 11, intArrayOf(11, 12)),
    GRASS("Grass, moss", 8, intArrayOf(8, 9, 10)),
    WATER("Water", 13, intArrayOf(13, 19, 27)),
    FOG("Fog", 2, intArrayOf(2)),
    SOIL("Earth, sand", 25, intArrayOf(18, 25, 26)),
    BLOOM("Flowers", 17, intArrayOf(17))
}

/** The colors a scenery is painted with: those of its mood, or its own, and then whatever has been changed about them. */
class Palette private constructor(private val c: IntArray) {
    val skyTop get() = c[0]; val skyLow get() = c[1]; val fog get() = c[2]
    /** Concrete in the sun and in the shade, and the darkest dark. */
    val lit get() = c[3]; val lit2 get() = c[4]; val shade get() = c[5]; val shade2 get() = c[6]; val dark get() = c[7]
    val grass get() = c[8]; val grass2 get() = c[9]; val grassShade get() = c[10]; val leaf get() = c[11]; val leafShade get() = c[12]
    val water get() = c[13]; val cloud get() = c[14]; val cloudMid get() = c[15]; val cloudShade get() = c[16]; val bloom get() = c[17]; val sand get() = c[18]
    /** Shallow water, and water that lies in the shade. */
    val shoal get() = c[19]; val deep get() = c[27]
    val steel get() = c[20]; val steelShade get() = c[21]; val steelDark get() = c[22]; val hull get() = c[23]; val hullShade get() = c[24]
    val soil get() = c[25]; val soilShade get() = c[26]; val white get() = c[28]; val whiteShade get() = c[29]; val rust get() = c[30]

    internal operator fun get(i: Int) = c[i]
    /** What stands for a part, for showing it. */
    fun of(p: Part) = c[p.key]

    private fun paint(p: Part, color: Int) {
        val a = lab(c[p.key]); val b = lab(color); val k = b[0] / max(.05f, a[0])
        if (p == Part.SUN) { for (i in p.all) c[i] = multiply(c[i], c[p.key], color); c[p.key] = color; return }
        // lighter and darker shades keep their distance, and take on as much of the new color as they have light
        for (i in p.all) { val q = lab(c[i]); val t = if (p == Part.SHADE) .5f + .5f * k else k; val l = (q[0] * t).coerceIn(0f, 1f); val much = (l / max(.05f, b[0])).coerceIn(.35f, 1.15f); c[i] = rgb(l, q[1] + (b[1] - a[1]) * much, q[2] + (b[2] - a[2]) * much) }
        c[p.key] = color
    }

    private fun tune(warm: Float, vivid: Float, light: Float, contrast: Float) {
        if (warm == 0f && vivid == 0f && light == 0f && contrast == 0f) return
        for (i in c.indices) { val q = lab(c[i]); val v = if (vivid < 0) 1 + vivid else 1 + vivid * 1.1f; val l = ((q[0] - .62f) * (1 + contrast * .55f) + .62f + light * .22f).coerceIn(0f, 1f); c[i] = rgb(l, q[1] * v + warm * .022f, q[2] * v + warm * .058f) }
    }

    companion object {
        fun of(s: Spec): Palette {
            val own = s.mood == Mood.OWN; val p = Palette(if (own && s.place == Place.SUNKEN) CITY.copyOf() else if (own && s.place == Place.HALL) HALLS.copyOf() else if (own && s.place == Place.GARDEN) GREEN.copyOf() else if (own && s.place == Place.BEACH) BEACH.copyOf() else of(s.mood))
            if (own && s.place == Place.HALL) p.tune(0f, .10f, .015f, .16f)
            for (q in Part.entries) if (s.paint[q.ordinal] != 0) p.paint(q, s.paint[q.ordinal] and 0xFFFFFF)
            p.tune(s.warm, s.vivid, s.light, s.contrast); return p
        }

        private fun of(m: Mood): IntArray { val mix = Fields::mix
            return intArrayOf(m.skyTop, m.skyLow, m.fog, m.lit, m.lit2, m.shade, m.shade2, m.dark, m.grass, m.grass2, m.grassShade, m.leaf, m.leafShade, m.water, m.cloud, m.cloudMid, m.cloudShade, m.bloom, m.sand, m.shoal,
                mix(m.shoal, m.lit, .30f), mix(m.water, m.shade2, .42f), mix(mix(m.water, m.shade2, .42f), m.dark, .6f), mix(m.shade, m.water, .4f), mix(m.shade2, m.dark, .4f), mix(0xA87F5C, m.sand, .18f), mix(0x4A382C, m.dark, .30f), mix(m.water, m.dark, .55f), m.cloud, m.shade, mix(m.bloom, m.dark, .35f), m.lit, m.shade) }

        private val CITY = intArrayOf(0x009EF2, 0xA2F2FF, 0xBFF0FA, 0xF2F7F4, 0xCADBDC, 0x4A98B4, 0x286F8B, 0x08283A, 0x7DB944, 0x3F8A48, 0x0F4644, 0x78BE50, 0x0E4A46, 0x2AB4D8, 0xFFFFFF, 0xE2F6FD, 0xA3D9EF, 0xFF6F7D, 0xEFF5EE, 0xA7F4FE,
            0x86E6F4, 0x2C86A6, 0x0C3D58, 0x4A9DBB, 0x1D546E, 0xA58B72, 0x4A4038, 0x004A86, 0xFBFFFF, 0x6FB4CB, 0x8A5A40, 0xFFFFFF, 0x5F98AD)
        private val HALLS = intArrayOf(0x86F6F8, 0xFAFFFF, 0xF4FFFF, 0xF4F8F3, 0xD2E4E5, 0x86B2C4, 0x5C8DA6, 0x0B1A2C, 0xC2EA3A, 0x7CC43C, 0x1F6458, 0xC9F03A, 0x2B7A58, 0x2FC4D2, 0xFFFFFF, 0xE9FEFE, 0xB5EFF3, 0xFF7A6B, 0xF6F4E6, 0x9CFDFC,
            0x8AFDFA, 0x1F9AB8, 0x0B4866, 0x3FA6C0, 0x185C7C, 0xA87F5C, 0x4A382C, 0x0B5876, 0xF8FFFF, 0x78CFDD, 0xE0683E, 0xFFFFFF, 0x2993AF)
        private val GREEN = intArrayOf(0x45B3C8, 0xE6F6FA, 0xDCEEF0, 0xD0E2E1, 0xAFC8C7, 0x627A7C, 0x46595C, 0x15262C, 0x93CC3C, 0x5C9626, 0x223F18, 0x8ED034, 0x234813, 0x5ED8EA, 0xFFFFFF, 0xEAF3F7, 0xB9D3DE, 0xFF7466, 0xE9DCC4, 0xA8F4F7,
            0x9FC9CC, 0x4F7074, 0x20343A, 0x6E8E92, 0x33484E, 0xAF8062, 0x4B362B, 0x2C93AB, 0xF3FBFB, 0x8FB0B4, 0x9A5A3C, 0xFFFFFF, 0x5E7678)

        private val BEACH = intArrayOf(0x3F74B8, 0xAEDCF2, 0xCDE9F5, 0xFFF8E6, 0xE6DCC6, 0x7C9CC4, 0x5A7BA6, 0x1D2F38, 0xA3CF72, 0x64AC58, 0x1F544C, 0x72B565, 0x1D5A4E, 0x3FA6C6, 0xFFFFFF, 0xDDE7F4, 0x9FB6DA, 0xE0502C, 0xF8E8C6, 0x93E6D6,
            0x9FC9CC, 0x4F7074, 0x20343A, 0x6E8E92, 0x33484E, 0x9A6E4A, 0x43322A, 0x2E79BA, 0xFFFFFF, 0x9FB6DA, 0x9A5A3C, 0xFFFFFF, 0x5F86AE)

        private fun lin(v: Int): Float { val x = v / 255f; return if (x <= .04045f) x / 12.92f else ((x + .055f) / 1.055f).pow(2.4f) }
        private fun out(v: Float): Int { val x = v.coerceIn(0f, 1f); return ((if (x <= .0031308f) x * 12.92f else 1.055f * x.pow(1 / 2.4f) - .055f) * 255 + .5f).toInt() }
        /** Lightness, and two axes from green to red and from blue to yellow, all of them as the eye sees them (Oklab). */
        internal fun lab(c: Int): FloatArray {
            val r = lin(c ushr 16 and 255); val g = lin(c ushr 8 and 255); val b = lin(c and 255); val l = cbrt(.4122215f * r + .5363325f * g + .0514460f * b); val m = cbrt(.2119035f * r + .6806995f * g + .1073970f * b); val s = cbrt(.0883025f * r + .2817188f * g + .6299787f * b)
            return floatArrayOf(.2104543f * l + .7936178f * m - .0040721f * s, 1.9779985f * l - 2.4285922f * m + .4505937f * s, .0259040f * l + .7827718f * m - .8086758f * s)
        }
        internal fun rgb(l: Float, a: Float, b: Float): Int {
            val x = l + .3963378f * a + .2158038f * b; val y = l - .1055613f * a - .0638542f * b; val z = l - .0894842f * a - 1.2914855f * b; val u = x * x * x; val v = y * y * y; val w = z * z * z
            return (out(4.0767417f * u - 3.3077116f * v + .2309699f * w) shl 16) or (out(-1.2684380f * u + 2.6097574f * v - .3413194f * w) shl 8) or out(-.0041960f * u - .7034186f * v + 1.7076147f * w)
        }
        private fun multiply(c: Int, was: Int, now: Int): Int { var o = 0; for (k in intArrayOf(16, 8, 0)) { val q = (now ushr k and 255) / max(24f, (was ushr k and 255).toFloat()); o = o or (((c ushr k and 255) * q).toInt().coerceIn(0, 255) shl k) }; return o }
    }
}
