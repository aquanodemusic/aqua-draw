package com.wavecurve.draw.engine

import java.util.stream.IntStream
import kotlin.math.*

/**
 * Looks into a [Hall] and paints what is to be seen from [eye] on [w] x [h] pixels. [air]: how thick the air is.
 */
internal class Look(private val hall: Hall, private val w: Int, private val h: Int, private val eye: Eye, private val fine: Boolean, private val air: Float, private val dyes: Dyes, private val stop: () -> Boolean) {
    /** Turns colors as they were painted into those that have been chosen. [low], [mid], [top]: the sky from the horizon up; [near], [far]: the air. */
    class Dyes(val low: Int, val mid: Int, val top: Int, val near: Int, val far: Int, val thing: (Int) -> Int, val leaf: (Int) -> Int, val water: (Int) -> Int, val cloud: (Int) -> Int)
    /** Where one stands and where one looks: ahead, and what one pixel to the right and one pixel down add to it. */
    class Eye(val x: Float, val y: Float, val z: Float, yaw: Float, pitch: Float, val focal: Float, ca: Float, sa: Float, val flip: Float) {
        val fx = sin(yaw) * cos(pitch); val fy = sin(pitch); val fz = cos(yaw) * cos(pitch); val ax: Float; val ay: Float; val az: Float; val bx: Float; val by: Float; val bz: Float
        init { val rx = cos(yaw); val rz = -sin(yaw); val ux = -sin(yaw) * sin(pitch); val uy = cos(pitch); val uz = -cos(yaw) * sin(pitch); ax = (rx * ca * flip + ux * sa) / focal; ay = uy * sa / focal; az = (rz * ca * flip + uz * sa) / focal; bx = (rx * sa * flip - ux * ca) / focal; by = -uy * ca / focal; bz = (rz * sa * flip - uz * ca) / focal }
        /** Where everything that runs in a direction seems to meet, measured from the middle of the picture. */
        fun meet(dx: Float, dy: Float, dz: Float, o: FloatArray, at: Int) { var d = dx * fx + dy * fy + dz * fz; if (abs(d) < .02f) d = if (d < 0) -.02f else .02f; val q = focal * focal / d; o[at] = (dx * ax + dy * ay + dz * az) * q; o[at + 1] = (dx * bx + dy * by + dz * bz) * q }
    }
    private val focal = eye.focal; private val ex = eye.x; private val ey = eye.y; private val ez = eye.z; private val flip = eye.flip; private val fx = eye.fx; private val fy = eye.fy; private val fz = eye.fz; private val ax = eye.ax; private val ay = eye.ay; private val az = eye.az; private val bx = eye.bx; private val by = eye.by; private val bz = eye.bz
    private val unit = min(w, h) / 1000f
    private class Halt : RuntimeException() { override fun fillInStackTrace() = this }
    private fun check() { if (stop()) throw Halt() }

    // ---------------------------------------------------------------- textures

    private class Tex(val mips: List<Pictures.Img>) { val mean: IntArray
        init { val l = mips.last(); val o = LongArray(3); for (c in l.px) { o[0] += (c ushr 16 and 255).toLong(); o[1] += (c ushr 8 and 255).toLong(); o[2] += (c and 255).toLong() }; mean = IntArray(3) { (o[it] / l.px.size).toInt() } } }
    private val texs = HashMap<String, Tex>()
    init { for (n in hall.faces.mapNotNullTo(HashSet()) { it.mat.texture }) { val m = arrayListOf(Pictures.get("t_$n", if (fine) 1 else 4)); while (min(m.last().w, m.last().h) > 6) { val i = m.last(); val u = i.w / 2; val v = i.h / 2; m.add(Pictures.Img(u, v, IntArray(u * v) { val x = it % u * 2; val y = it / u * 2; val a = i.px[y * i.w + x]; val b = i.px[y * i.w + x + 1]; val c = i.px[(y + 1) * i.w + x]; val d = i.px[(y + 1) * i.w + x + 1]; fun e(s: Int) = ((a ushr s and 255) + (b ushr s and 255) + (c ushr s and 255) + (d ushr s and 255) + 2) shr 2
        (e(16) shl 16) or (e(8) shl 8) or e(0) })) }; texs[n] = Tex(m) } }
    private fun fold(v: Float): Float { val r = v - 2 * floor(v / 2); return if (r > 1) 2 - r else r }
    private fun grain(t: Tex, u: Float, v: Float, texel: Float): Int { val m = t.mips; val first = m[0]; val level = (ln(max(1f, texel * first.w)) / .6931f + .3f).toInt().coerceIn(0, m.size - 1); val i = m[level]; val x = (fold(u) * i.w - .5f).coerceIn(0f, i.w - 1.001f); val y = (fold(v) * i.h - .5f).coerceIn(0f, i.h - 1.001f); val x0 = x.toInt(); val y0 = y.toInt(); val a = ((x - x0) * 256).toInt(); val b = ((y - y0) * 256).toInt(); val n = y0 * i.w + x0; val p = i.px[n]; val q = i.px[n + 1]; val r = i.px[n + i.w]; val s = i.px[n + i.w + 1]
        fun e(k: Int) = ((((p ushr k and 255) * (256 - a) + (q ushr k and 255) * a) * (256 - b) + ((r ushr k and 255) * (256 - a) + (s ushr k and 255) * a) * b) ushr 16)
            return (e(16) shl 16) or (e(8) shl 8) or e(0) }

    // ---------------------------------------------------------------- light

    private val sun: Light.Beam; private val sky: List<Light.Beam>; init { val l = Light.of(hall, ez, fine, stop); check(); sun = l.sun; sky = l.sky }
    /** How much of the sky a place sees that looks along a normal. */
    private fun open(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float): Float { var s = 0f; var all = .001f; for (b in sky) { val c = nx * b.dx + ny * b.dy + nz * b.dz; if (c < .06f) continue; val k = sqrt(c); all += k; s += k * b.wide(x + nx * .22f, y + ny * .22f, z + nz * .22f) }; return if (all < .01f) .10f else s / all * min(1f, .40f + all * .28f) }

    // ---------------------------------------------------------------- colors

    private fun mix(a: Int, b: Int, k: Float) = Fields.mix(a, b, k)
    private fun ramp(m: Hall.Mat, l: Float): Int { val q = l.coerceIn(0f, 1f) * 3; return if (q < 1) mix(m.deep, m.shade, q) else if (q < 2) mix(m.shade, m.mid, q - 1) else mix(m.mid, m.lit, q - 2) }
    private fun fog(t: Float, y: Float): Float = ((1 - exp(-max(0f, t - 7) / (58f - 34f * air))) * (.78f + .36f * air) * (1 - .25f * Fields.step(4f, 16f, y))).coerceIn(0f, .96f)
    private fun haze(dx: Float, dz: Float): Int = mix(dyes.near, dyes.far, .62f * (dz * dz / (dx * dx + dz * dz)).pow(3) + .19f + .19f * dx * hall.lx / abs(hall.lx) / hypot(dx, dz))
    /** Clear colors, with more light in them, as they were painted. */
    private fun rich(c: Int): Int { val r = c ushr 16 and 255; val g = c ushr 8 and 255; val b = c and 255; val l = (r * 77 + g * 150 + b * 29) shr 8; fun q(v: Int): Int { val x = (l * 1.05f + (v - l) * 1.34f).coerceIn(0f, 255f) / 255f; return ((x + .30f * x * (1 - x)) * 255).toInt().coerceIn(0, 255) }; return (q(r) shl 16) or (q(g) shl 8) or q(b) }
    /** The color of a face where a look meets it, [t] away. [low]: only for the water, where less will do. */
    private fun shade(f: Hall.Face, dx: Float, dy: Float, dz: Float, t: Float, oy: Float, low: Boolean): Int {
        val hx = ex + dx * t; val hy = oy + dy * t; val hz = ez + dz * t; val rx = hx - f.px; val ry = hy - f.py; val rz = hz - f.pz; val s = rx * f.ax + ry * f.ay + rz * f.az; val v = rx * f.bx + ry * f.by + rz * f.bz; val m = f.mat
        var nx = f.nx; var ny = f.ny; var nz = f.nz; val r = f.round; if (r != null) { val q = 1 - s - v; nx = r[0] * q + r[3] * s + r[6] * v; ny = r[1] * q + r[4] * s + r[7] * v; nz = r[2] * q + r[5] * s + r[8] * v; val l = max(.01f, sqrt(nx * nx + ny * ny + nz * nz)); nx /= l; ny /= l; nz /= l }
        if (f.open && nx * dx + ny * dy + nz * dz > 0) { nx = -nx; ny = -ny; nz = -nz }
        val c = nx * hall.lx + ny * hall.ly + nz * hall.lz; val thin = f.open && (f.plant || r != null)
        // shadows have edges as if somebody had painted them
        val wob = Fields.noise(hx * 1.7f + hy, hz * 1.7f - hy, 5) - .5f; val e = .05f + if (thin) .05f else 0f; val face = if (thin) Fields.step(-.05f, .30f, abs(c)) * (if (c < 0) .72f else 1f) else Fields.step(.02f, .30f, c)
        val lit = if (face <= 0f) 0f else sun.at(hx + nx * e + wob * .16f, hy + ny * e, hz + nz * e + wob * .16f, if (thin) .35f else .12f) * face; val op = open(hx, hy, hz, nx, ny, nz)
        var l = .06f + .54f * op + .60f * lit + (Fields.fbm(hx * .42f + hy * .2f, hz * .42f + hy * .33f, 6, 3) - .47f) * .16f + (f.tone - .5f) * (if (f.plant) .34f else .07f)
        // light that comes back from the water, in a net of bright lines
        if (hy < 9f && !low) { val k = (1 - hy / 9f) * (if (ny < -.4f) 1f else .45f) * (1 - lit); val net = 1 - abs(2 * Fields.fbm(hx * .8f + hy * .5f, hz * .8f - hy * .5f, 7, 2) - 1); l += k * (.05f + .20f * Fields.step(.80f, .97f, net)) }
        if (f.plant) { val part = f.cut shr 4 and 15; val along = (part + v) / (f.cut shr 8); l += (along - .45f) * .22f; val a = abs(s * 2 - 1); if ((f.cut and 15) == Hall.BROAD) l += (if (s < .5f) .07f else -.07f) + (if (a < .05f) .16f else 0f) else if ((f.cut and 15) == Hall.BLADE) l += (if (s < .5f) .09f else -.06f) }
        else if (r != null) { val a = abs(Fields.noise(s * 2 + hx * 1.3f, v * 2 + hy * .8f + hz * 1.3f, 9) - .5f); l += .05f - a * .2f }
        var o = ramp(m, l); val tex = m.texture?.let { texs[it] }
        if (tex != null) { val u: Float; val y: Float; val k: Float; if (m.fit == Hall.TALL) { u = .05f + (if (f.swap) v else s) * f.tu; y = (if (f.swap) s else v) * f.tv + f.from; k = .9f / min(f.lu, f.lv) } else if (m.fit == Hall.ALONG) { u = (if (f.swap) v else s) * f.tu + f.from; y = .03f + (if (f.swap) s else v) * f.tv; k = f.tu / max(f.lu, f.lv) } else if (r != null) { u = (hz + hx * .4f) / m.size; y = -hy / m.size * tex.mips[0].w / tex.mips[0].h; k = 1 / m.size } else { u = s * f.tu + f.from; y = v * f.tv * tex.mips[0].w / tex.mips[0].h + f.from * .37f; k = 1 / m.size }
            val slant = max(.18f, abs(f.nx * dx + f.ny * dy + f.nz * dz) / sqrt(dx * dx + dy * dy + dz * dz)); val p = grain(tex, u, y, k * t / focal / sqrt(slant) * (if (low) 2f else 1f)); val g = m.much * (.62f + .55f * l.coerceIn(0f, 1f)); fun q(sh: Int, i: Int) = ((o ushr sh and 255) + ((p ushr sh and 255) - tex.mean[i]) * g).toInt().coerceIn(0, 255)
                o = (q(16, 0) shl 16) or (q(8, 1) shl 8) or q(0, 2) }
        // panes: a broad slanting shine, and darker towards the bottom
        if (m === Hall.LAMP || m === Hall.DUSK || m === Hall.GLASS) { val k = Fields.step(.47f, .53f, Fields.noise((s * 1.1f + v * .7f) * 2.6f + f.from * 9, 1f, 13)); o = mix(o, if (m === Hall.LAMP) 0xFFF9E0 else 0xDDFFFF, k * .5f); if (m === Hall.LAMP) o = mix(o, 0xC98A5A, Fields.step(.45f, 1f, v) * .45f) }
        // wet and a little green just above the water, with a bright line where it touches
        if (hy < .8f && !f.plant && hy > 0f) { val edge = .30f + .22f * Fields.noise(hx * 1.3f + hz * 1.3f, 3f, 11); o = mix(o, 0x14556A, .55f * Fields.step(edge + .18f, edge, hy)); if (hy < .07f) o = mix(o, 0xD9FFFF, .8f) }
        o = rich(o); return mix(if (f.plant) dyes.leaf(o) else dyes.thing(o), haze(dx, dz), fog(t, hy)) }

    // ---------------------------------------------------------------- pictures

    /** Where everything lies in the picture; [oy] is the height of the eye, below the water for what is mirrored in it. */
    private fun spots(oy: Float, up: Float): Pair<List<Spot>, List<Spot>> { val a = ArrayList<Spot>(); val b = ArrayList<Spot>(); val fyy = fy * up; val ayy = ay * up; val byy = by * up; val q = focal * focal; val cx = w / 2f; val cy = h / 2f; val xs = FloatArray(12); val ys = FloatArray(12); val zs = FloatArray(12); val hs = FloatArray(12); val xt = FloatArray(12); val yt = FloatArray(12); val zt = FloatArray(12); val ht = FloatArray(12)
        hall.faces.forEachIndexed { i, f -> val d = f.nx * (f.px - ex) + f.ny * (f.py - oy) + f.nz * (f.pz - ez); if (abs(d) < 1e-4f || !f.open && d > 0) return@forEachIndexed
            var n = if (f.tri) 3 else 4; for (e in 0 until n) { val s = if (e == 1 || e == 2 && !f.tri) 1f else 0f; val t = if (e >= 2) 1f else 0f; val y = f.py + f.uy * s + f.vy * t; val x0 = f.px + f.ux * s + f.vx * t - ex; val y0 = y - oy; val z0 = f.pz + f.uz * s + f.vz * t - ez; zs[e] = x0 * fx + y0 * fyy + z0 * fz; xs[e] = (x0 * ax + y0 * ayy + z0 * az) * q; ys[e] = (x0 * bx + y0 * byy + z0 * bz) * q; hs[e] = y }
            // nothing behind the eye, and nothing under water
            for (way in 0..1) { var k = 0; for (e in 0 until n) { val o = if (e + 1 == n) 0 else e + 1; val p = if (way == 0) zs[e] - .12f else hs[e]; val r = if (way == 0) zs[o] - .12f else hs[o]; if (p >= 0) { xt[k] = xs[e]; yt[k] = ys[e]; zt[k] = zs[e]; ht[k] = hs[e]; k++ }; if ((p >= 0) != (r >= 0)) { val m = p / (p - r); xt[k] = xs[e] + (xs[o] - xs[e]) * m; yt[k] = ys[e] + (ys[o] - ys[e]) * m; zt[k] = zs[e] + (zs[o] - zs[e]) * m; ht[k] = hs[e] + (hs[o] - hs[e]) * m; k++ } }; n = k; for (e in 0 until n) { xs[e] = xt[e]; ys[e] = yt[e]; zs[e] = zt[e]; hs[e] = ht[e] }; if (n < 3) return@forEachIndexed }
            if (f.plant && (f.px - ex).pow(2) + (f.py - ey).pow(2) + (f.pz - ez).pow(2) < 1.7f) return@forEachIndexed
            val px = FloatArray(n) { xs[it] / zs[it] + cx }; val py = FloatArray(n) { ys[it] / zs[it] + cy }; val ia = (f.nx * ax + f.ny * ayy + f.nz * az) / d; val ib = (f.nx * bx + f.ny * byy + f.nz * bz) / d; val ic = (f.nx * fx + f.ny * fyy + f.nz * fz) / d; val s = Spot(i, n, px, py, ia, ib, ic - ia * cx - ib * cy); if (s.y1 < -4 || s.y0 > h + 4 || px.max() < -4 || px.min() > w + 4) return@forEachIndexed; (if (f.plant) b else a).add(s) }
        return a to b }

    /** Paints the hall into [body] and its plants into [leaves], or all of it into [body]. [k]: so many pixels become one. */
    private fun paint(body: IntArray, leaves: IntArray?, ow: Int, oh: Int, k: Int, up: Float) {
        val oy = ey * up; val (hard, soft) = spots(oy, up); check(); val ss = if (fine && k == 1) 2 else if (k == 1) 2 else 1; val f0 = hall.faces; val kk = ss / k.toFloat(); val pad = ceil(4.5f * unit / k + 3).toInt(); val band = 48; val nets = ThreadLocal.withInitial { Net((ow + 2 * pad) * ss, (band + 2 * pad) * ss) to Net((ow + 2 * pad) * ss, (band + 2 * pad) * ss) }; val fyy = fy * up; val ayy = ay * up; val byy = by * up; val cx = w / 2f; val cy = h / 2f
        IntStream.range(0, (oh + band - 1) / band).parallel().forEach { q -> if (stop()) return@forEach; val (na, nb) = nets.get(); na.clear(); nb.clear(); val top = (q * band - pad) * k.toFloat(); val left = -pad * k.toFloat(); val low = top + (band + 2 * pad) * k
            for (s in hard) if (s.y1 >= top && s.y0 <= low) fill(s, na, kk, left, top) { _, _, _ -> false }
            for (s in soft) if (s.y1 >= top && s.y0 <= low) { val f = f0[s.f]; fill(s, if (leaves == null) na else nb, kk, left, top) { x, y, z -> val u = x - cx; val v = y - cy; val t = 1 / z; val px = ex + (fx + ax * u + bx * v) * t - f.px; val py = oy + (fyy + ayy * u + byy * v) * t - f.py; val pz = ez + (fz + az * u + bz * v) * t - f.pz; !cut(f.cut, px * f.ax + py * f.ay + pz * f.az, px * f.bx + py * f.by + pz * f.bz) } }
            val ids = IntArray(ss * ss); val nn = na.w
            for (y in q * band until min(oh, (q + 1) * band)) for (x in 0 until ow) {
                // a hand is never quite steady
                val wx: Int; val wy: Int; if (k == 1) { val z = 34 * unit; wx = ((Fields.noise(x / z, y / z, 21) - .5f) * 3.2f * unit * ss).roundToInt(); wy = ((Fields.noise(x / z, y / z, 22) - .5f) * 3.2f * unit * ss).roundToInt() } else { wx = 0; wy = 0 }
                val gx = (x + pad) * ss + wx; val gy = (y - q * band + pad) * ss + wy
                for (way in 0..(if (leaves == null) 0 else 1)) { val net = if (way == 0) na else nb; var r = 0; var g = 0; var b = 0; var al = 0; var done = 0
                    for (e in 0 until ss * ss) { val n = (gy + e / ss) * nn + gx + e % ss; val id = net.id[n]; if (id < 0 || way == 1 && na.z[n] >= net.z[n]) continue; var seen = false; for (o in 0 until done) if (ids[o] == id) seen = true; if (seen) continue; ids[done++] = id; var much = 0; var mx = 0; var my = 0; var sum = 0f; for (o in e until ss * ss) { val i = (gy + o / ss) * nn + gx + o % ss; if (net.id[i] == id && (way == 0 || na.z[i] < net.z[i])) { much++; mx += o % ss; my += o / ss; sum += net.z[i] } }
                        val t = much / sum; val u = ((gx + mx / much.toFloat() + .5f) / ss - pad) * k - cx; val v = ((gy + my / much.toFloat() + .5f) / ss - pad + q * band) * k - cy; val dx = fx + ax * u + bx * v; val dy = fyy + ayy * u + byy * v; val dz = fz + az * u + bz * v; val f = f0[id]; var c = shade(f, dx, dy, dz, t, oy, k > 1)
                        if (k == 1 && way == 0 && f.ink) { val rr = (unit * ss * (.55f + 9f / (t + 3f))).coerceIn(1f, (pad - 2f) * ss); val ga = f.nx * dx + f.ny * dy + f.nz * dz; var line = 0; var fold = 0; for (o in 0..7) { val i = (gy + my / much + (SY[o] * rr).roundToInt()) * nn + gx + mx / much + (SX[o] * rr).roundToInt(); val d2 = net.id[i]; if (d2 == id) continue; if (d2 < 0) { line++; continue }; val u2 = u + SX[o] * rr / ss; val v2 = v + SY[o] * rr / ss; val z = (f.nx * (fx + ax * u2 + bx * v2) + f.ny * (fyy + ayy * u2 + byy * v2) + f.nz * (fz + az * u2 + bz * v2)) / (ga * t); val z2 = net.z[i]; if (z2 < z * .965f) line++ else if (z2 < z * 1.03f) { val p = f0[d2]; if (p.nx * f.nx + p.ny * f.ny + p.nz * f.nz < .8f) fold++ } }
                            val fade = 1 - .85f * fog(t, 0f); val lum = (c ushr 16 and 255) + (c ushr 8 and 255) * 2; if (line > 0) c = mix(c, mix(f.mat.deep, 0x06202F, .5f), min(1f, line / 2.6f) * .74f * fade) else if (fold > 0) c = if (lum > 600) mix(c, 0xFFFFFF, min(1f, fold / 3f) * .7f) else mix(c, mix(f.mat.deep, 0x06202F, .4f), min(1f, fold / 3f) * .55f * fade) }
                        r += (c ushr 16 and 255) * much; g += (c ushr 8 and 255) * much; b += (c and 255) * much; al += much }
                    if (al > 0) (if (way == 0) body else leaves!!)[y * ow + x] = ((al * 255 / (ss * ss)) shl 24) or ((r / al) shl 16) or ((g / al) shl 8) or (b / al) } } }; check() }

    // ---------------------------------------------------------------- sky and water

    private class Cloud(val i: Pictures.Img, val at: Float, val y: Float, val size: Float, val turned: Boolean)
    private val clouds = ArrayList<Cloud>().also { l -> val q = java.util.Random(77); val names = arrayOf("k1", "k2", "k6", "k7", "k3", "k1", "k4"); for (n in 0 until 9) l.add(Cloud(Pictures.get(names[n % names.size], if (fine) 2 else 4), n / 9f * 6.283f + q.nextFloat() * .5f, .02f + .55f * q.nextFloat(), .7f + .7f * q.nextFloat(), q.nextBoolean())) }
    private fun heaven(dx: Float, dy: Float, dz: Float, much: Float): Int { val e = max(0f, dy / hypot(dx, dz)); val a = atan2(dx, dz); var c = if (e < .35f) mix(dyes.low, dyes.mid, e / .35f) else if (e < 1.1f) mix(dyes.mid, dyes.top, (e - .35f) / .75f) else mix(dyes.top, mix(dyes.top, mix(dyes.top, 0x0070C0, .5f), .5f), min(1f, (e - 1) / 2)); if (much > .02f) for (k in clouds) { var d = a - k.at; d -= 6.2832f * floor(d / 6.2832f + .5f); val u = d / k.size + .5f; val v = 1 - (e - k.y) / (k.size * k.i.h / k.i.w); if (u <= 0f || u >= 1f || v <= 0f || v >= 1f) continue; val i = k.i; val p = i.px[(v * i.h).toInt().coerceAtMost(i.h - 1) * i.w + ((if (k.turned) 1 - u else u) * i.w).toInt().coerceAtMost(i.w - 1)]; c = mix(c, dyes.cloud(mix(p and 0xFFFFFF, 0xF4FFFF, .35f)), (p ushr 24) / 255f * min(1f, much * 1.7f)) }; return c }

    /** Paints everything there is, one layer after another. */
    fun paint(cloudy: Float, out: (String, IntArray) -> Unit): Boolean = try {
        val o = IntArray(w * h); rows { y -> for (x in 0 until w) { val u = x + .5f - w / 2f; val v = y + .5f - h / 2f; o[y * w + x] = OPAQUE or heaven(fx + ax * u + bx * v, max(0f, fy + ay * u + by * v), fz + az * u + bz * v, cloudy) } }; out("Sky", o)
        val k = if (fine) 2 else 1; val mw = (w + k - 1) / k; val mh = (h + k - 1) / k; val glass = IntArray(mw * mh); paint(glass, null, mw, mh, if (k == 1) 1 else k, -1f); out("Water", water(glass, mw, mh, k, cloudy))
        val body = IntArray(w * h); val leaves = IntArray(w * h); paint(body, leaves, w, h, 1, 1f); out("Hall", body); if (leaves.any { it ushr 24 > 8 }) out("Plants", leaves); true
    } catch (e: Halt) { false }
    private fun rows(f: (Int) -> Unit) { IntStream.range(0, h).parallel().forEach { if (!stop()) f(it) }; check() }

    private fun water(glass: IntArray, mw: Int, mh: Int, k: Int, cloudy: Float): IntArray { val o = IntArray(w * h); val one = focal / 1000f
        rows { y -> for (x in 0 until w) { val u = x + .5f - w / 2f; val v = y + .5f - h / 2f; val dx = fx + ax * u + bx * v; val dy = fy + ay * u + by * v; val dz = fz + az * u + bz * v; val flat = hypot(dx, dz); if (dy > -.0008f * flat) continue; val t = ey / -dy; val hx = ex + dx * t; val hz = ez + dz * t
            // long low strokes, larger the closer they are
            val q = -dy / flat * 1000; val su = atan2(dx, dz) * 1000; val big = .35f + 1.5f * min(1f, q / 620f); val wx = (Fields.noise(su / (95f * big), q / (7f * big), 71) - .5f) * 22f * big + (Fields.noise(su / (30f * big), q / (2.6f * big), 72) - .5f) * 8f * big; val wy = (Fields.noise(su / (120f * big), q / (9f * big), 73) - .5f) * 40f * big + (Fields.noise(su / (36f * big), q / (3f * big), 74) - .5f) * 12f * big; val calm = min(1f, q / 40f + .15f)
            val px = (x + wx * one * calm * flip) / k; val py = max(0f, (y + wy * one * calm) / k); val i = min(mh - 1, py.toInt()) * mw + px.toInt().coerceIn(0, mw - 1); val g = glass[i]; val a = g ushr 24; val up = -dy + wy / 1000f * .5f; var c = if (a < 255) heaven(dx, max(.01f, up), dz, cloudy) else 0; if (a > 0) c = if (a == 255) g and 0xFFFFFF else mix(c, g and 0xFFFFFF, a / 255f); c = (((c ushr 16 and 255) * 80 / 100) shl 16) or (((c ushr 8 and 255) * 97 / 100) shl 8) or (c and 255)
            val far = Fields.step(0f, 1f, q / 700f); val lit = if (t < 90) sun.at(hx + wx * .02f, .02f, hz + wy * .02f, .15f) else .5f; val op = if (t < 60) open(hx, .02f, hz, 0f, 1f, 0f) else .7f; val broad = Fields.fbm(hx * .16f, hz * .30f, 78, 3) - .47f; var own = mix(0x0E769A, 0x34DDE8, (op * .75f + lit * .42f + broad * .7f).coerceIn(0f, 1f)); if (lit > 0) own = mix(own, 0x8AF8F2, lit * .42f)
            val net = 1 - abs(2 * Fields.fbm(hx * 1.15f + wx * .03f, hz * 1.15f, 75, 3) - 1); own = mix(own, 0xC2FFF8, (.25f + .75f * lit) * Fields.step(.82f, .97f, net) * .55f * far); own = dyes.water(own) and 0xFFFFFF
            val s = -dy / sqrt(flat * flat + dy * dy); val mirror = (.30f + .62f * (1 - s).pow(3)).coerceIn(0f, .88f); var r = mix(own, c, mirror); val lum = ((c ushr 8 and 255) - 165) / 90f; val spark = Fields.noise(su / (22f * big), q / (1.7f * big), 76); if (spark > .72f) r = mix(r, 0xF4FFFF, Fields.step(.72f, .80f, spark) * lum.coerceIn(0f, 1f) * .7f); r = mix(r, haze(dx / flat, dz / flat), fog(t, 0f) * .55f); o[y * w + x] = OPAQUE or r } }; return o }

    /** The nearest thing at every point of a part of a picture. */
    class Net(val w: Int, val h: Int) { val z = FloatArray(w * h); val id = IntArray(w * h); fun clear() { z.fill(0f); id.fill(-1) } }
    /** A face as it lies in a picture: its outline, and how near it is ([a] x + [b] y + [c]). */
    class Spot(val f: Int, val n: Int, val xs: FloatArray, val ys: FloatArray, val a: Float, val b: Float, val c: Float) { var y0 = 1e9f; var y1 = -1e9f; init { for (i in 0 until n) { y0 = min(y0, ys[i]); y1 = max(y1, ys[i]) } } }

    companion object {
        // ---------------------------------------------------------------- outlines of leaves

        /** Whether a leaf covers a point of its strip: [s] across, 0..1, and [t] along the piece. */
        fun cut(kind: Int, s: Float, t0: Float): Boolean { val part = kind shr 4 and 15; val all = kind shr 8; val t = (part + t0) / all; val a = abs(s * 2 - 1); return when (kind and 15) {
            Hall.BLADE -> a < min(1f, (1 - t) * 1.9f).pow(.8f) * (.45f + .55f * min(1f, t * 4))
            Hall.FERN -> { if (a < .05f) return true; val e = (min(1f, t * 5 + .25f)) * (1 - t).pow(.75f); if (a > e) return false; val k = t * 17 - a * 2.2f; val f = k - floor(k); f < .66f - .35f * a / max(.05f, e) }
            Hall.PALM -> { if (a < .03f) return true; if (t < .12f) return false; val e = min(1f, (t - .08f) * 4) * (1 - t * t * .9f); if (a > e) return false; val k = t * 15 - a * 4.6f; val f = k - floor(k); f < .60f * (1 - (a / e).pow(3)) + .04f }
            else -> { val e = sin(PI.toFloat() * min(1f, t * .92f + .10f).pow(.75f)).coerceAtLeast(0f).pow(.7f); if (a > e) return false; if (a < .22f) return true; val k = t * 6.2f - a * 1.1f; val f = k - floor(k); f > .13f * Fields.step(.25f, .6f, a) || f < 0f } } }

        // ---------------------------------------------------------------- what covers what

        /** Fills an outline; [k] points to one pixel, the first one at [ox], [oy]. */
        inline fun fill(s: Spot, net: Net, k: Float, ox: Float, oy: Float, hole: (Float, Float, Float) -> Boolean) {
            val j0 = max(0, ceil((s.y0 - oy) * k - .5f).toInt()); val j1 = min(net.h - 1, floor((s.y1 - oy) * k - .5f).toInt())
            for (j in j0..j1) { val y = (j + .5f) / k + oy; var l = 1e9f; var r = -1e9f; for (i in 0 until s.n) { val e = if (i + 1 == s.n) 0 else i + 1; val ya = s.ys[i]; val yb = s.ys[e]; if ((ya <= y) == (yb <= y)) continue; val x = s.xs[i] + (s.xs[e] - s.xs[i]) * (y - ya) / (yb - ya); if (x < l) l = x; if (x > r) r = x }
                if (l > r) continue; val i0 = max(0, ceil((l - ox) * k - .5f).toInt()); val i1 = min(net.w - 1, floor((r - ox) * k - .5f).toInt()); if (i0 > i1) continue; var x = (i0 + .5f) / k + ox; val dx = 1 / k; var z = s.a * x + s.b * y + s.c; val dz = s.a * dx; var n = j * net.w + i0
                for (i in i0..i1) { if (z > net.z[n] && !hole(x, y, z)) { net.z[n] = z; net.id[n] = s.f }; n++; x += dx; z += dz } } }

        private const val OPAQUE = 0xFF shl 24; private val SX = floatArrayOf(1f, .7f, 0f, -.7f, -1f, -.7f, 0f, .7f); private val SY = floatArrayOf(0f, .7f, 1f, .7f, 0f, -.7f, -1f, -.7f)
    }
}

/** What the sun and seven parts of the sky reach in a [Hall], around the place where somebody stands. */
internal class Light private constructor(hall: Hall, ez: Float, fine: Boolean, stop: () -> Boolean) {
    val sun = Beam(hall, ez, hall.lx, hall.ly, hall.lz, if (fine) 2048 else 1024, true, stop)
    val sky = arrayOf(floatArrayOf(.05f, 1f, .02f), floatArrayOf(.75f, .75f, .1f), floatArrayOf(-.75f, .75f, -.1f), floatArrayOf(.1f, .6f, .8f), floatArrayOf(-.1f, .6f, -.8f), floatArrayOf(.97f, .28f, .2f), floatArrayOf(-.97f, .28f, -.2f)).map { val l = sqrt(it[0] * it[0] + it[1] * it[1] + it[2] * it[2]); Beam(hall, ez, it[0] / l, it[1] / l, it[2] / l, if (fine) 512 else 256, false, stop) }

    /** How far the light of one direction gets. */
    class Beam(private val hall: Hall, ez: Float, val dx: Float, val dy: Float, val dz: Float, val size: Int, hard: Boolean, stop: () -> Boolean) {
        private val ux: Float; private val uy: Float; private val uz: Float; private val vx: Float; private val vy: Float; private val vz: Float; private val k: Float; private val x0: Float; private val y0: Float; val net = FloatArray(size * size); private val far = 200f
        init { val a = if (abs(dy) > .95f) floatArrayOf(1f, 0f, 0f) else floatArrayOf(0f, 1f, 0f); var x = a[1] * dz - a[2] * dy; var y = a[2] * dx - a[0] * dz; var z = a[0] * dy - a[1] * dx; val l = sqrt(x * x + y * y + z * z); x /= l; y /= l; z /= l; ux = x; uy = y; uz = z; vx = dy * z - dz * y; vy = dz * x - dx * z; vz = dx * y - dy * x
            var a0 = 1e9f; var a1 = -1e9f; var b0 = 1e9f; var b1 = -1e9f; val r = hall.half + 9f; for (i in 0..7) { val px = if (i and 1 == 0) -r else r; val py = if (i and 2 == 0) 0f else hall.top + 6; val pz = if (i and 4 == 0) max(hall.z0, ez - 45) - 2 else min(hall.z1, ez + 70f) + 2; val p = px * ux + py * uy + pz * uz; val q = px * vx + py * vy + pz * vz; a0 = min(a0, p); a1 = max(a1, p); b0 = min(b0, q); b1 = max(b1, q) }; k = size / max(a1 - a0, b1 - b0); x0 = a0; y0 = b0
            val spots = ArrayList<Look.Spot>(); hall.faces.forEachIndexed { i, f -> if (!hard && f.plant && i % 3 != 0) return@forEachIndexed; val m = f.nx * dx + f.ny * dy + f.nz * dz; if (abs(m) < .004f) return@forEachIndexed; if (f.mat === Hall.GLASS || f.mat === Hall.BRIGHT) return@forEachIndexed; val n = if (f.tri) 3 else 4; val xs = FloatArray(n); val ys = FloatArray(n); val zs = FloatArray(n); for (e in 0 until n) { val s = if (e == 1 || e == 2 && !f.tri) 1f else 0f; val t = if (e >= 2) 1f else 0f; val px = f.px + f.ux * s + f.vx * t; val py = f.py + f.uy * s + f.vy * t; val pz = f.pz + f.uz * s + f.vz * t; xs[e] = px * ux + py * uy + pz * uz; ys[e] = px * vx + py * vy + pz * vz; zs[e] = px * dx + py * dy + pz * dz + far }
                val a = -(f.nx * ux + f.ny * uy + f.nz * uz) / m; val b = -(f.nx * vx + f.ny * vy + f.nz * vz) / m; val s = Look.Spot(i, n, xs, ys, a, b, zs[0] - a * xs[0] - b * ys[0]); if (s.y1 > y0 && s.y0 < y0 + size / k) spots.add(s) }
            // in strips, so that several can be drawn at once
            val strips = 8; val hh = size / strips; IntStream.range(0, strips).parallel().forEach { q -> if (stop()) return@forEach; val part = Look.Net(size, hh); part.clear(); val oy = y0 + q * hh / k; for (s in spots) { if (s.y1 < oy || s.y0 > oy + hh / k) continue; val f = hall.faces[s.f]; if (f.cut == 0) Look.fill(s, part, k, x0, oy) { _, _, _ -> false } else Look.fill(s, part, k, x0, oy) { x, y, z -> val e = z - far; val px = x * ux + y * vx + e * dx - f.px; val py = x * uy + y * vy + e * dy - f.py; val pz = x * uz + y * vz + e * dz - f.pz; !Look.cut(f.cut, px * f.ax + py * f.ay + pz * f.az, px * f.bx + py * f.by + pz * f.bz) } }; System.arraycopy(part.z, 0, net, q * hh * size, part.z.size) } }
        /** 1 where nothing is in the way, 0 where something is. */
        fun at(px: Float, py: Float, pz: Float, bias: Float): Float = ask((px * ux + py * uy + pz * uz - x0) * k - .5f, (px * vx + py * vy + pz * vz - y0) * k - .5f, px * dx + py * dy + pz * dz + far + bias)
        private fun ask(x: Float, y: Float, z: Float): Float { val i = floor(x).toInt(); val j = floor(y).toInt(); if (i < 0 || j < 0 || i >= size - 1 || j >= size - 1) return 1f; val u = x - i; val v = y - j; val n = j * size + i; val a = net; return (if (a[n] <= z) (1 - u) * (1 - v) else 0f) + (if (a[n + 1] <= z) u * (1 - v) else 0f) + (if (a[n + size] <= z) (1 - u) * v else 0f) + (if (a[n + size + 1] <= z) u * v else 0f) }
        /** The same for a place and what is around it. */
        fun wide(px: Float, py: Float, pz: Float): Float { val x = (px * ux + py * uy + pz * uz - x0) * k - .5f; val y = (px * vx + py * vy + pz * vz - y0) * k - .5f; val z = px * dx + py * dy + pz * dz + far + .16f; val r = .6f * k; return (ask(x - r, y - r * .4f, z) + ask(x + r * .4f, y - r, z) + ask(x + r, y + r * .4f, z) + ask(x - r * .4f, y + r, z)) * .25f } }

    companion object {
        private var kept: java.lang.ref.SoftReference<Pair<String, Light>>? = null; private var built: java.lang.ref.SoftReference<Pair<String, Hall>>? = null
        /** While one only looks around, the light stays as it is. */
        fun of(hall: Hall, ez: Float, fine: Boolean, stop: () -> Boolean): Light { val at = (ez / 12f).roundToInt() * 12f; val key = "${hall.name}/$at/$fine"; synchronized(this) { kept?.get()?.let { if (it.first == key) return it.second } }; val l = Light(hall, at, fine, stop); if (!stop() && !fine) synchronized(this) { kept = java.lang.ref.SoftReference(key to l) }; return l }
        fun hall(seed: Int, style: Int, growth: Float, sun: Float): Hall { val key = "$seed/$style/$growth/$sun"; synchronized(this) { built?.get()?.let { if (it.first == key) return it.second } }; val b = Hall(seed, style, growth, sun); synchronized(this) { built = java.lang.ref.SoftReference(key to b) }; return b }
        fun forget() { synchronized(this) { kept = null; built = null } }
    }
}
