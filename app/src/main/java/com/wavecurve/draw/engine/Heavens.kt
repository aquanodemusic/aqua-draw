package com.wavecurve.draw.engine

import java.util.Random
import java.util.stream.IntStream
import kotlin.math.*

/**
 * Sky and clouds. A cloud is a pile of balls with smaller balls growing out of them, four times over, so that it looks
 * like cauliflower. Large balls decide where the great masses of light and shadow are, small ones draw the edges.
 * [eye]: right, up and ahead of the camera; [sun]: towards the sun.
 */
class Heavens(private val spec: Spec, private val w: Int, private val h: Int, private val focal: Float, private val eye: FloatArray, private val sun: FloatArray) {
    private val kind = if (spec.skies != Skies.WEATHER) spec.skies else if (spec.mood == Mood.STORM || spec.mood == Mood.HAZE) Skies.BANKS else Skies.TOWERS
    private val m = Palette.of(spec); private val rnd = Random(spec.seed * 31L + 5); private val unit = min(w, h) / 1000f
    private fun r(a: Float, b: Float) = a + (b - a) * rnd.nextFloat()
    private fun rows(f: (Int) -> Unit) = IntStream.range(0, h).parallel().forEach { f(it) }
    private fun mix(a: Int, b: Int, k: Float) = Fields.mix(a, b, k)

    /** How high above the horizon a point of the picture looks, as a sine. */
    private fun rise(x: Float, y: Float): Float { val u = (x - w * .5f) / focal; val v = (h * .5f - y) / focal; return (eye[7] + eye[1] * u + eye[4] * v) / sqrt(1 + u * u + v * v) }

    /** From the horizon up, laid on with a broad brush. */
    fun air(): IntArray {
        val o = IntArray(w * h)
        rows { y -> for (x in 0 until w) {
            val e = rise(x + .5f, y + .5f); val a = x / unit; val b = y / unit
            val brush = (Fields.tex(Fields.scraps, (a + b * .5f) * .16f, (b - a * .35f) * .34f) - .5f) * .05f + (Fields.fbm(a / 260f, b / 170f, spec.seed + 3, 3) - .5f) * .16f
            val t = (max(e, 0f) / .62f + brush * Fields.step(-.02f, .2f, e)).coerceIn(0f, 1f).pow(.72f); val g = Fields.at(x, y, 1) * .008f
            o[y * w + x] = 0xFF000000.toInt() or mix(m.skyLow, m.skyTop, t + g)
        } }
        return o
    }

    private class Balls { var n = 0; var f = FloatArray(1 shl 14); fun add(vararg v: Float) { if ((n + 1) * 9 > f.size) f = f.copyOf(f.size * 2); System.arraycopy(v, 0, f, n * 9, 9); n++ } }
    private val balls = Balls()

    /** Balls on a ball. [gx], [gy], [gz]: where the great mass faces here. */
    private fun grow(x: Float, y: Float, z: Float, rad: Float, level: Int, gx: Float, gy: Float, gz: Float, body: Float) {
        balls.add(x, y, z, rad, gx, gy, gz, body, level.toFloat()); if (level == 4 || rad < 2.1f * unit) return
        val n = intArrayOf(10, 8, 6, 5)[level]
        for (i in 0 until n) {
            // on the side one can see, and more of them on top
            var dx: Float; var dy: Float; var dz: Float; do { dx = r(-1f, 1f); dy = r(-1f, 1f); dz = r(-1f, 1f) } while (dx * dx + dy * dy + dz * dz > 1f || dz > .45f || dy < r(-1.1f, .5f)); val l = 1 / sqrt(dx * dx + dy * dy + dz * dz + 1e-6f); dx *= l; dy *= l; dz *= l
            val s = rad * r(.30f, .56f); val k = rad * r(.70f, .92f); val a = if (level == 0) .75f else .28f
            grow(x + dx * k, y + dy * k, z + dz * k, s, level + 1, gx * (1 - a) + dx * a, gy * (1 - a) + dy * a, gz * (1 - a) + dz * a, body)
        }
    }

    /** One heap: [x], [base] in pixels of a level picture around the horizon; y grows upwards. */
    private fun heap(x: Float, base: Float, wide: Float, high: Float, z: Float, tower: Boolean, body: Float) {
        val n = if (tower) 11 else 8
        for (i in 0 until n) {
            val q = (i + r(0f, .8f)) / n
            if (tower) { val girth = wide * (.50f - .20f * q + .10f * sin(q * 9f + body)) ; val s = girth * r(.52f, .78f); grow(x + r(-1f, 1f) * (girth - s) * 1.25f, base + high * q * .9f, z + r(-.3f, .3f) * wide, s, 0, r(-.3f, .3f), .2f + q * .4f, -.6f, body) }
            else { val a = (q - .5f) * 2; val s = high * (.62f - .34f * a * a) * r(.62f, 1f); grow(x + a * wide * .5f, base + s * r(.25f, .75f), z + r(-.2f, .2f) * wide, s, 0, a * .4f, .4f, -.6f, body) }
        }
    }

    fun clouds(): IntArray {
        val o = IntArray(w * h); val much = spec.clouds; if (much < .02f) return o
        val span = w / focal * focal; val low = kind == Skies.BANKS
        // far heaps along the horizon, then larger ones, then one that towers over everything
        if (low) {
            // banks that roll over the land, each paler than the one before it
            for (k in 0 until 3) { val n = (4 + much * 4).toInt(); for (i in 0 until n) heap((i + r(-.2f, 1.2f)) / n * span * 1.3f - span * .65f, r(-.03f, .05f) * focal + k * .02f * focal, r(.3f, .6f) * focal, r(.10f, .22f) * focal * (.5f + much) * (1.25f - k * .28f), 3000f - k * 900f + r(0f, 300f), false, 10f + k * 14f + i * .1f) }
        }
        if (kind == Skies.HEAPS || kind == Skies.FLECKS) {
            // all at the same height, so that they draw together towards the horizon
            val small = kind == Skies.FLECKS; var z = if (small) 1.15f else 1.5f
            while (z < (if (small) 15f else 13f)) {
                val step = if (small) .115f + z * .012f else .80f + z * .05f; var x = -span / focal * z * .75f - r(0f, step)
                while (x < span / focal * z * .75f) {
                    val a = x + r(-.35f, .35f) * step; val b = z * (1 + r(-.03f, .03f) * (if (small) 1f else 3f)); x += step; val n = Fields.fbm(a * (if (small) .42f else .30f) + 9, b * (if (small) .9f else .5f), spec.seed + 71, 3); if (n < (if (small) .72f else .66f) - much * .42f) continue
                    val px = a / b * focal; val py = focal / b * (if (small) .62f else .46f); val s = focal / b * (if (small) .058f else .24f) * (.55f + 1.5f * (n - .3f)) * r(.7f, 1.2f)
                    if (small) grow(px, py, b * 150, s, if (b > 6f) 4 else if (b > 3f) 3 else 2, r(-.4f, .4f), .6f, -.6f, 90f) else heap(px, py, s * r(1.6f, 2.6f), s * r(.6f, 1.05f), b * 150, false, 90f)
                }
                z *= if (small) 1.055f else 1.22f
            }
        }
        val field = kind == Skies.HEAPS || kind == Skies.FLECKS || kind == Skies.STREAKS
        val far = if (low || kind == Skies.FLECKS) 0 else (3 + much * 5).toInt(); for (i in 0 until far) heap((i + r(.1f, .9f)) / far * span * 1.3f - span * .65f, r(-.02f, .05f) * focal, r(.16f, .34f) * focal, r(.05f, .11f) * focal * (.7f + much), 3000f + r(0f, 500f), false, i.toFloat())
        val mid = if (low || field) 0 else (1 + much * 4).toInt(); for (i in 0 until mid) heap((i + r(.1f, .9f)) / mid * span * 1.2f - span * .6f, r(.03f, .14f) * focal, r(.24f, .5f) * focal, r(.10f, .20f) * focal * (.6f + much * .8f), 1600f + r(0f, 500f), false, 20f + i)
        if ((much > .3f || kind == Skies.TOWERS && spec.skies != Skies.WEATHER) && !low && !field) { val x = r(-.24f, .24f) * span; heap(x, .06f * focal, r(.34f, .46f) * focal * (.6f + much * .7f), r(.52f, .74f) * focal * (.45f + much * .9f), 700f, true, 50f); if (much > .55f) heap(x + (if (x > 0) -1 else 1) * r(.4f, .55f) * span, .05f * focal, r(.24f, .34f) * focal, r(.24f, .4f) * focal, 900f, true, 60f) }
        // turned and tilted with the camera: the level picture is laid onto the real one
        val roll = atan2(eye[1], eye[4]); val c = cos(roll); val s = sin(roll); val down = tan(asin(eye[7].coerceIn(-.98f, .98f))) * focal; val n = balls.n; val f = balls.f; val z = FloatArray(w * h) { 1e9f }; val who = IntArray(w * h) { -1 }
        val warpA = FloatArray(w * h); val warpB = FloatArray(w * h)
        rows { y -> for (x in 0 until w) { val a = x / unit; val b = y / unit; warpA[y * w + x] = (Fields.noise(a / 34f, b / 34f, 41) - .5f) * 1.3f + (Fields.noise(a / 11f, b / 11f, 42) - .5f) * .8f; warpB[y * w + x] = (Fields.noise(a / 34f, b / 34f, 43) - .5f) * 1.3f + (Fields.noise(a / 11f, b / 11f, 44) - .5f) * .8f } }
        val sx = FloatArray(n); val sy = FloatArray(n); for (i in 0 until n) { val a = f[i * 9]; val b = f[i * 9 + 1] - down; sx[i] = w * .5f + a * c + b * s; sy[i] = h * .5f - (b * c - a * s) }
        val bands = 12
        IntStream.range(0, bands).parallel().forEach { band ->
            val top = h * band / bands; val end = h * (band + 1) / bands
            for (i in 0 until n) {
                val rad = f[i * 9 + 3]; val reach = rad * 1.4f; val ya = max(top, (sy[i] - reach).toInt()); val yb = min(end - 1, (sy[i] + reach).toInt()); if (ya > yb) continue; val xa = max(0, (sx[i] - reach).toInt()); val xb = min(w - 1, (sx[i] + reach).toInt()); val cz = f[i * 9 + 2]; val press = if (kind == Skies.FLECKS && f[i * 9 + 7] == 90f) 1.8f else 1f; val e = min(rad * .34f, 13f * unit)
                for (y in ya..yb) for (x in xa..xb) { val p = y * w + x; val dx = x + .5f - sx[i] + warpA[p] * e; val dy = (y + .5f - sy[i]) * press + warpB[p] * e; val d = dx * dx + dy * dy; if (d >= rad * rad) continue; val q = cz - sqrt(rad * rad - d); if (q < z[p]) { z[p] = q; who[p] = i } }
            }
        }
        // light from the side of the sun and from above, a little from behind the viewer
        val side = sun[0] * eye[0] + sun[1] * eye[1] + sun[2] * eye[2]; val lq = 1 / sqrt(side * side + .62f * .62f + .26f * .26f); val l0 = side * lq; val l1 = .62f * lq; val l2 = -.26f * lq
        rows { y -> for (x in 0 until w) {
            val p = y * w + x; val i = who[p]; if (i < 0) continue; val rad = f[i * 9 + 3]; val e = min(rad * .34f, 13f * unit); val dx = (x + .5f - sx[i] + warpA[p] * e) / rad; val dy = -((y + .5f - sy[i]) * (if (kind == Skies.FLECKS && f[i * 9 + 7] == 90f) 1.8f else 1f) + warpB[p] * e) / rad; val dz = -sqrt(max(0f, 1 - dx * dx - dy * dy))
            val gx = f[i * 9 + 4]; val gy = f[i * 9 + 5]; val gz = f[i * 9 + 6]; val gl = 1 / sqrt(gx * gx + gy * gy + gz * gz + 1e-6f)
            val one = dx * l0 + dy * l1 + dz * l2; val great = (gx * l0 + gy * l1 + gz * l2) * gl; val a = x / unit; val b = y / unit
            val dry = Fields.tex(Fields.scraps, a * .7f + b * .5f, b * .9f) - .5f; val lv = f[i * 9 + 8]; val v = great * .84f + one * (if (lv < .5f) .46f else if (lv < 1.5f) .38f else if (lv < 2.5f) .25f else if (lv < 3.5f) .13f else .07f) + dry * .15f
            var col = mix(m.cloudShade, m.cloudMid, Fields.step(-.42f, .26f, v)); col = mix(col, m.cloud, Fields.step(.16f, .58f, v)); if (v < .3f) col = mix(col, m.skyTop, Fields.step(.55f, 1f, 1 + dz) * .22f)
            // it dissolves towards the bottom, and distance takes its colors
            val body = f[i * 9 + 7]; val up = rise(x + .5f, y + .5f); val away = if (body < 20f) .55f else if (body < 50f) .28f else 0f; col = mix(col, m.skyLow, away + (1 - Fields.step(-.02f, .16f, up)) * .45f)
            val soft = Fields.fbm(a / 60f, b / 34f, 45, 3); val low = kind == Skies.BANKS; val foot = if (low) Fields.step(-.02f, .10f, up - (soft - .5f) * .12f) * .92f else Fields.step(.0f, .11f, up - .015f - (soft - .5f) * .16f)
            val edge = min(1f, (1 - sqrt(min(1f, dx * dx + dy * dy))) * rad / (1.1f * unit) + .25f); val alpha = foot * edge * (if (kind == Skies.FLECKS && body == 90f) .9f else 1f)
            o[p] = ((alpha * 255).toInt() shl 24) or col
        } }
        // edges against the sky are painted, not cut: one round of smoothing where cover changes
        val q = o.copyOf(); rows { y -> if (y > 0 && y < h - 1) for (x in 1 until w - 1) { val p = y * w + x; val a = q[p] ushr 24; var sum = 0; var rr = 0; var gg = 0; var bb = 0; var same = true; for (j in -1..1) for (i in -1..1) { val t = q[p + j * w + i]; val k = t ushr 24; if (abs(k - a) > 40) same = false; sum += k; rr += (t ushr 16 and 255) * k; gg += (t ushr 8 and 255) * k; bb += (t and 255) * k }; if (!same && sum > 0) o[p] = ((sum / 9) shl 24) or ((rr / sum) shl 16) or ((gg / sum) shl 8) or (bb / sum) } }
        veil(o, much); return o
    }

    /** Thin high cloud, drawn out by the wind. */
    private fun veil(o: IntArray, much: Float) = rows { y -> for (x in 0 until w) {
        val p = y * w + x; val under = o[p] ushr 24; if (under > 250) continue; val a = x / unit; val b = y / unit; val e = rise(x + .5f, y + .5f); if (e < .05f) continue
        val u = a * .9f + b * .35f; val v = b - a * .28f; val n = Fields.fbm(u / 330f, v / 62f, spec.seed + 61, 5) * .75f + Fields.tex(Fields.scraps, u * .18f, v * .55f) * .16f; val long = if (kind == Skies.STREAKS) .10f else 0f; val k = Fields.step(.52f - long, .80f - long, n) * (if (long > 0) .95f else if (kind == Skies.FLECKS) .2f else .55f) * (if (long > 0) .4f + much * .6f else much) * Fields.step(.05f, .3f, e); if (k < .01f) continue
        val na = k + under / 255f * (1 - k); val col = if (under == 0) m.cloud else mix(m.cloud, o[p], under / 255f / na); o[p] = ((na * 255).toInt() shl 24) or (col and 0xFFFFFF)
    } }

    /** Color of the sky as still water shows it at a point of the picture. */
    fun mirrored(x: Int, y: Int, air: IntArray, clouds: IntArray): Int {
        val u = (x + .5f - w * .5f) / focal; val v = (h * .5f - y - .5f) / focal; val dx = eye[6] + eye[0] * u + eye[3] * v; val dy = -(eye[7] + eye[1] * u + eye[4] * v); val dz = eye[8] + eye[2] * u + eye[5] * v
        val c = max(.05f, dx * eye[6] + dy * eye[7] + dz * eye[8]); val px = (w * .5f + focal * (dx * eye[0] + dy * eye[1] + dz * eye[2]) / c).toInt().coerceIn(0, w - 1); val py = (h * .5f - focal * (dx * eye[3] + dy * eye[4] + dz * eye[5]) / c).toInt().coerceIn(0, h - 1)
        val p = py * w + px; val k = clouds[p]; return mix(air[p], k, (k ushr 24) / 255f)
    }
}
