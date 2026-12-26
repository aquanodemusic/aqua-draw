package com.wavecurve.draw.engine

import java.util.Random
import java.util.stream.IntStream
import kotlin.math.*

/**
 * A hall that has really been built, in meters: columns, beams, decks, stairs, huts, roofs, boats, sails and plants, one
 * piece after another, with water between them. One can stand anywhere in it and look anywhere. What walls and steel
 * look like comes from the painted pictures: pieces of their surfaces are kept as textures. Light is worked out: what the
 * sun reaches, how much of the sky each place sees, and what the water mirrors.
 *
 * X runs across the hall, Y up (the water lies at 0) and Z along it. [style]: 0 a dock, 1 a hall with wide decks, 2 a greenhouse.
 */
internal class Hall(private val seed: Int, private val style: Int, private val growth: Float, sun: Float) {
    /** Colors from the deepest shadow to full sun, and the [texture] that lies over them. [fit]: how it is laid, [size]: meters it covers. */
    class Mat(val texture: String?, val fit: Int, val size: Float, val deep: Int, val shade: Int, val mid: Int, val lit: Int, val much: Float = 1f)
    /** A flat piece: a corner, two edges, and with [tri] only half of it. [cut]: which shape is cut out of it. */
    class Face(val px: Float, val py: Float, val pz: Float, val ux: Float, val uy: Float, val uz: Float, val vx: Float, val vy: Float, val vz: Float, val mat: Mat, val cut: Int, val tri: Boolean, val open: Boolean, val tone: Float, val plant: Boolean) {
        val nx: Float; val ny: Float; val nz: Float; val ax: Float; val ay: Float; val az: Float; val bx: Float; val by: Float; val bz: Float
        /** Size of the edges, and how the texture lies: [swap] turns it, and it starts at [from] and is repeated so often. */
        val lu = sqrt(ux * ux + uy * uy + uz * uz); val lv = sqrt(vx * vx + vy * vy + vz * vz); var swap = false; var from = 0f; var tu = 1f; var tv = 1f; var ink = true
        /** Other normals at the three corners, where it belongs to something round. */
        var round: FloatArray? = null
        init { var x = uy * vz - uz * vy; var y = uz * vx - ux * vz; var z = ux * vy - uy * vx; val l = max(1e-9f, sqrt(x * x + y * y + z * z)); val s = 1 / (l * l)
            ax = (vy * z - vz * y) * s; ay = (vz * x - vx * z) * s; az = (vx * y - vy * x) * s; bx = (y * uz - z * uy) * s; by = (z * ux - x * uz) * s; bz = (x * uy - y * ux) * s; x /= l; y /= l; z /= l; nx = x; ny = y; nz = z }
    }
    val name = "$seed/$style/$growth/$sun"; val faces = ArrayList<Face>(); private val q = Random(seed * 6121L + style * 97); private fun r(a: Float, b: Float) = a + (b - a) * q.nextFloat()
        private fun pick(p: Float) = q.nextFloat() < p
    val half = r(8.4f, 10.6f); val bay = r(7.4f, 9.2f); val top = if (style == 1) r(12.5f, 14.5f) else r(11f, 13.5f); private val aisle = r(5.5f, 7.5f); val z0 = -3 * bay; val z1 = 6 * bay; private val deck = r(5.2f, 6.4f); val quay = r(.7f, 1f)
    /** Towards the sun. */
    val lx: Float; val ly: Float; val lz: Float
    init { val a = sun.coerceIn(-1f, 1f); val x = (if (a < 0) -1 else 1) * .86f; val z = .16f; val l = sqrt(x * x + 1 + z * z); lx = x / l; ly = 1 / l; lz = z / l; build() }

    // ---------------------------------------------------------------- pieces

    private fun put(px: Float, py: Float, pz: Float, ux: Float, uy: Float, uz: Float, vx: Float, vy: Float, vz: Float, m: Mat, cut: Int = 0, tri: Boolean = false, open: Boolean = false, tone: Float = 0f, plant: Boolean = false): Face {
        val f = Face(px, py, pz, ux, uy, uz, vx, vy, vz, m, cut, tri, open, tone, plant); f.from = q.nextFloat() * 7
        when (m.fit) { METERS -> { f.tu = f.lu / m.size; f.tv = f.lv / m.size }
            ALONG -> { f.swap = f.lv > f.lu; f.tu = max(f.lu, f.lv) / max(.05f, min(f.lu, f.lv)) / m.size; f.tv = .94f }
            TALL -> { f.swap = f.lv < f.lu; f.tu = .9f; f.tv = max(f.lu, f.lv) / max(.05f, min(f.lu, f.lv)) / m.size }
            else -> f.from = 0f }
        faces.add(f); return f }
    /** A box between two corners. [skip]: sides nobody sees, as letters x X y Y z Z. */
    private fun box(a0: Float, b0: Float, c0: Float, a1: Float, b1: Float, c1: Float, m: Mat, over: Mat = m, skip: String = "") {
        val x0 = min(a0, a1); val x1 = max(a0, a1); val y0 = min(b0, b1); val y1 = max(b0, b1); val za = min(c0, c1); val zb = max(c0, c1); val w = x1 - x0; val h = y1 - y0; val d = zb - za; val t = q.nextFloat()
        if ('z' !in skip) put(x0, y1, za, w, 0f, 0f, 0f, -h, 0f, m, tone = t).also { }; if ('Z' !in skip) put(x1, y1, zb, -w, 0f, 0f, 0f, -h, 0f, m, tone = t)
        if ('x' !in skip) put(x0, y1, zb, 0f, 0f, -d, 0f, -h, 0f, m, tone = t); if ('X' !in skip) put(x1, y1, za, 0f, 0f, d, 0f, -h, 0f, m, tone = t)
        if ('Y' !in skip) put(x0, y1, zb, w, 0f, 0f, 0f, 0f, -d, over, tone = t); if ('y' !in skip) put(x0, y0, za, w, 0f, 0f, 0f, 0f, d, m, tone = t) }
    /** Something long with four sides from one point to another. */
    private fun beam(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, wide: Float, high: Float, m: Mat, ink: Boolean = true) {
        val dx = bx - ax; val dy = by - ay; val dz = bz - az; val l = max(1e-4f, sqrt(dx * dx + dy * dy + dz * dz)); var sx = -dz / l; var sy = 0f; var sz = dx / l; var k = hypot(sx, sz); if (k < .05f) { sx = 1f; sz = 0f; k = 1f }; sx /= k; sz /= k
        val tx = (sy * dz - sz * dy) / l; val ty = (sz * dx - sx * dz) / l; val tz = (sx * dy - sy * dx) / l; val a = wide / 2; val b = high / 2; val t = q.nextFloat()
        /** The side that looks along [s]*side + [u]*up: its first corner, and what lies across it. */
        fun side(cx: Float, cy: Float, cz: Float, back: Boolean, vx: Float, vy: Float, vz: Float) { val f = if (back) put(bx + cx, by + cy, bz + cz, -dx, -dy, -dz, vx, vy, vz, m, tone = t) else put(ax + cx, ay + cy, az + cz, dx, dy, dz, vx, vy, vz, m, tone = t); f.ink = ink }
        side(sx * a + tx * b, sy * a + ty * b, sz * a + tz * b, true, -2 * b * tx, -2 * b * ty, -2 * b * tz); side(-sx * a + tx * b, -sy * a + ty * b, -sz * a + tz * b, false, -2 * b * tx, -2 * b * ty, -2 * b * tz)
        side(sx * a + tx * b, sy * a + ty * b, sz * a + tz * b, false, -2 * a * sx, -2 * a * sy, -2 * a * sz); side(-sx * a - tx * b, -sy * a - ty * b, -sz * a - tz * b, false, 2 * a * sx, 2 * a * sy, 2 * a * sz) }
    private fun bar(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, r: Float, m: Mat) = beam(ax, ay, az, bx, by, bz, r, r, m, false)
    /** A rope that hangs through. */
    private fun rope(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, sag: Float, m: Mat, r: Float = .045f, at: ((Float, Float, Float, Float) -> Unit)? = null) { val n = 9; fun p(i: Int): FloatArray { val t = i / n.toFloat(); return floatArrayOf(ax + (bx - ax) * t, ay + (by - ay) * t - sag * 4 * t * (1 - t), az + (bz - az) * t) }
        for (i in 0 until n) { val a = p(i); val b = p(i + 1); bar(a[0], a[1], a[2], b[0], b[1], b[2], r, m); if (at != null && i > 0) at(i / n.toFloat(), a[0], a[1], a[2]) } }
    /** A curved surface over a net of points. */
    private fun cloth(n: Int, m: Int, mat: Mat, tone: Float, p: (Float, Float) -> FloatArray) {
        val pts = Array((n + 1) * (m + 1)) { p((it % (n + 1)) / n.toFloat(), (it / (n + 1)) / m.toFloat()) }; fun at(i: Int, j: Int) = pts[j.coerceIn(0, m) * (n + 1) + i.coerceIn(0, n)]
        fun normal(i: Int, j: Int): FloatArray { val a = at(i + 1, j); val b = at(i - 1, j); val c = at(i, j + 1); val d = at(i, j - 1); val x = a[0] - b[0]; val y = a[1] - b[1]; val z = a[2] - b[2]; val u = c[0] - d[0]; val v = c[1] - d[1]; val w = c[2] - d[2]; val o = floatArrayOf(y * w - z * v, z * u - x * w, x * v - y * u); val l = max(1e-6f, sqrt(o[0] * o[0] + o[1] * o[1] + o[2] * o[2])); for (e in 0..2) o[e] /= l; return o }
        for (j in 0 until m) for (i in 0 until n) for (k in 0..1) { val i0 = if (k == 0) i else i + 1; val j0 = if (k == 0) j else j + 1; val i1 = if (k == 0) i + 1 else i; val j2 = if (k == 0) j + 1 else j; val a = at(i0, j0); val b = at(i1, j0); val c = at(i0, j2)
            val f = put(a[0], a[1], a[2], b[0] - a[0], b[1] - a[1], b[2] - a[2], c[0] - a[0], c[1] - a[1], c[2] - a[2], mat, 0, true, true, tone); f.ink = false; f.round = normal(i0, j0) + normal(i1, j0) + normal(i0, j2) } }

    // ---------------------------------------------------------------- plants

    /** One leaf that rises, bends over and hangs: [kind] is its outline, [way] where it leans to. */
    private fun leaf(x: Float, y: Float, z: Float, way: Float, up: Float, bend: Float, long: Float, wide: Float, kind: Int, tone: Float, m: Mat) {
        val n = if (kind == BROAD) 3 else 4; var a = up; val cx = sin(way); val cz = cos(way); val sx = cz; val sz = -cx; var px = x; var py = y; var pz = z; val l = long / n; val roll = r(-.35f, .35f)
        for (i in 0 until n) { val dx = cx * cos(a) * l; val dy = sin(a) * l; val dz = cz * cos(a) * l; val f = put(px - sx * wide / 2, py - roll * wide / 2, pz - sz * wide / 2, sx * wide, roll * wide, sz * wide, dx, dy, dz, m, kind + i * 16 + n * 256, false, true, tone, true); f.ink = false; px += dx; py += dy; pz += dz; a -= bend / n } }
    /** A plant at a place: a tuft of long leaves, a fern, a palm, or something with broad leaves. */
    private fun plant(x: Float, y: Float, z: Float, size: Float, form: Int = q.nextInt(4), to: Float = -9f) {
        val m = if (pick(.72f)) LEAF else if (pick(.6f)) COOL else GOLD; val n = when (form) { 0 -> 11; 1 -> 10; 2 -> 9; else -> 8 }
        for (i in 0 until n) { val way = if (to > -9f) to + r(-1.25f, 1.25f) else i * 2.4f + r(-.4f, .4f); val t = q.nextFloat(); when (form) {
            0 -> leaf(x, y, z, way, r(.9f, 1.5f), r(1.1f, 2.3f), size * r(.75f, 1.2f), size * r(.09f, .14f), BLADE, t, m)
            1 -> leaf(x, y, z, way, r(.6f, 1.25f), r(1f, 1.9f), size * r(.7f, 1.1f), size * r(.26f, .36f), FERN, t, m)
            2 -> leaf(x, y + size * .1f, z, way, r(.7f, 1.35f), r(1.3f, 2.2f), size * r(.95f, 1.3f), size * r(.42f, .55f), PALM, t, m)
            else -> leaf(x + sin(way) * size * .15f, y, z + cos(way) * size * .15f, way, r(.5f, 1.2f), r(.9f, 1.8f), size * r(.6f, .95f), size * r(.40f, .55f), BROAD, t, m) } } }
    /** What hangs down over an edge that faces [way]. */
    private fun hang(x: Float, y: Float, z: Float, way: Float, long: Float) { val m = if (pick(.8f)) LEAF else GOLD; for (i in 0 until 5) { val u = r(-.5f, .5f); leaf(x + cos(way) * u, y + r(-.05f, .1f), z - sin(way) * u, way + r(-.5f, .5f), r(.1f, .7f), r(1.7f, 2.2f), long * r(.5f, 1.1f), r(.22f, .4f), if (pick(.6f)) FERN else BLADE, q.nextFloat(), m) } }
    /** Small leaves that climb up or hang down, all over a flat place. */
    private fun ivy(x: Float, y: Float, z: Float, wx: Float, wz: Float, down: Float, much: Int) { for (i in 0 until much) { val u = q.nextFloat(); val v = q.nextFloat().pow(1.5f); val s = r(.22f, .42f); val way = atan2(wz, -wx) + (if (abs(wx) > abs(wz)) PI.toFloat() / 2 else 0f); leaf(x + wx * u, y - v * down, z + wz * u, way + r(-1.2f, 1.2f), r(-.5f, .5f), r(.6f, 1.2f), s, s * .8f, BROAD, q.nextFloat(), LEAF) } }

    // ---------------------------------------------------------------- larger things

    private fun railing(x0: Float, z0: Float, x1: Float, z1: Float, y: Float, m: Mat = WHITE) { val l = hypot(x1 - x0, z1 - z0); val n = max(1, (l / 1.9f).roundToInt()); for (i in 0..n) { val t = i / n.toFloat(); bar(x0 + (x1 - x0) * t, y, z0 + (z1 - z0) * t, x0 + (x1 - x0) * t, y + 1.05f, z0 + (z1 - z0) * t, .07f, m) }; for (h in floatArrayOf(1.05f, .7f, .36f)) bar(x0, y + h, z0, x1, y + h, z1, if (h > 1) .09f else .045f, m) }
    /** One pane in a wall, with a frame around it. [nx], [nz]: where it looks to. */
    private fun pane(x: Float, y: Float, z: Float, w: Float, h: Float, nx: Float, nz: Float, m: Mat = GLASS) { val sx = -nz; val sz = nx; val e = .06f; put(x + nx * e - sx * w / 2, y + h, z + nz * e - sz * w / 2, sx * w, 0f, sz * w, 0f, -h, 0f, m, open = true, tone = q.nextFloat()).ink = true
        fun f(u: Float, v: Float, u1: Float, v1: Float) = beam(x + sx * u + nx * e, y + v, z + sz * u + nz * e, x + sx * u1 + nx * e, y + v1, z + sz * u1 + nz * e, .10f, .10f, WHITE, false)
            f(-w / 2, 0f, w / 2, 0f); f(-w / 2, h, w / 2, h); f(-w / 2, 0f, -w / 2, h); f(w / 2, 0f, w / 2, h) }
    /** Where somebody lives: a small white house with a flat roof, and what has gathered around it. */
    private fun hut(x0: Float, z0: Float, wx: Float, wz: Float, y: Float, side: Int) { val h = r(2.3f, 2.9f); val x1 = x0 + wx; val zb = z0 + wz; box(x0, y, z0, x1, y + h, zb, HUT, WHITE); box(x0 - .22f, y + h, z0 - .22f, x1 + .22f, y + h + .16f, zb + .22f, WHITE)
        val face = if (side < 0) x1 else x0; val n = -side.toFloat(); pane(face, y + .9f, z0 + wz * .32f, wz * .34f, 1.05f, n, 0f, if (pick(.5f)) LAMP else DUSK); box(face, y, z0 + wz * .62f, face + n * .05f, y + 2f, z0 + wz * .84f, if (pick(.5f)) CORAL else TEAL); pane((x0 + x1) / 2, y + 1f, z0, wx * .42f, .95f, 0f, -1f, if (pick(.5f)) LAMP else DUSK)
        if (pick(.7f)) { val c = CLOTHS[q.nextInt(CLOTHS.size)]; val d = r(1.1f, 1.6f); cloth(4, 3, c, q.nextFloat()) { u, v -> floatArrayOf(face + n * d * v, y + h - .1f - .55f * v - .12f * v * abs(sin(u * PI.toFloat() * 3)), z0 + wz * u) } }
        if (pick(.6f)) { box(x0 + wx * .2f, y + h + .16f, z0 + wz * .2f, x0 + wx * .55f, y + h + .9f, z0 + wz * .5f, STEEL) }; if (pick(.6f)) railing(x0, z0, x1, z0, y + h + .16f); if (pick(.5f)) bar(x1 - .3f, y + h, zb - .3f, x1 - .3f, y + h + r(1.5f, 3f), zb - .3f, .06f, STEEL)
        for (i in 0..1) { val pz = z0 + wz * r(.02f, .98f); val px = face + n * r(.4f, .8f); pot(px, y, pz, r(.35f, .5f)) } }
    private fun pot(x: Float, y: Float, z: Float, s: Float) { box(x - s / 2, y, z - s / 2, x + s / 2, y + s, z + s / 2, if (pick(.4f)) CORAL else WHITE, SOIL); plant(x, y + s, z, s * r(1.8f, 2.8f)) }
    private fun trough(x0: Float, z0: Float, x1: Float, zb: Float, y: Float, h: Float, size: Float) { box(x0, y, z0, x1, y + h, zb, PLANTER, SOIL); val l = max(abs(x1 - x0), abs(zb - z0)); val n = max(2, (l / (size * .55f)).roundToInt()); for (i in 0 until n) { val t = (i + r(.2f, .8f)) / n; plant(x0 + (x1 - x0) * (if (abs(x1 - x0) > abs(zb - z0)) t else r(.2f, .8f)), y + h, z0 + (zb - z0) * (if (abs(x1 - x0) > abs(zb - z0)) r(.2f, .8f) else t), size * r(.7f, 1.25f)) } }
    private fun boat(x: Float, z: Float, way: Float, l: Float) { val c = cos(way); val s = sin(way); val m = CLOTHS[q.nextInt(CLOTHS.size)]; fun at(u: Float, y: Float, v: Float) = floatArrayOf(x + u * c + v * s, y, z - u * s + v * c)
        fun b(t: Float) = .78f * sin(PI.toFloat() * (.10f + .90f * t).coerceIn(0f, 1f)).coerceAtLeast(0f).pow(.65f) * (if (t < .1f) .9f else 1f)
        fun g(t: Float) = .48f + .42f * (2 * t - 1).pow(2)
        for (e in intArrayOf(-1, 1)) { cloth(10, 3, if (e > 0) WHITE else WHITE, .5f) { t, v -> at(e * b(t) * (.35f + .65f * v.pow(.6f)), -.12f + (g(t) + .12f) * v, (t - .5f) * l) }; cloth(10, 1, m, .4f) { t, v -> at(e * (b(t) + .03f), g(t) - .14f + .15f * v, (t - .5f) * l) } }
        for (t in floatArrayOf(.3f, .6f)) { val p = at(-b(t), .33f, (t - .5f) * l); val o = at(b(t), .33f, (t - .5f) * l); beam(p[0], p[1], p[2], o[0], o[1], o[2], .28f, .06f, SOIL) }; cloth(8, 1, SOIL, .3f) { t, v -> at((v * 2 - 1) * b(t) * .8f, .08f, (t - .5f) * l) } }
    private fun stairs(x: Float, y: Float, z: Float, to: Float, wide: Float, way: Int) { val n = 13; val l = (to - y) * 1.25f; for (i in 0 until n) { val t = (i + .5f) / n; box(x - wide / 2, y + (to - y) * t - .04f, z + way * l * t - .16f, x + wide / 2, y + (to - y) * t + .04f, z + way * l * t + .16f, WHITE) }
        for (e in floatArrayOf(-.5f, .5f)) { beam(x + e * wide, y, z, x + e * wide, to, z + way * l, .08f, .30f, STEEL); bar(x + e * wide, y + 1f, z, x + e * wide, to + 1f, z + way * l, .08f, WHITE); for (i in 0..5) { val t = i / 5f; bar(x + e * wide, y + (to - y) * t, z + way * l * t, x + e * wide, y + (to - y) * t + 1f, z + way * l * t, .05f, WHITE) } } }
    /** A sail between four points, pulled in between them. */
    private fun sail(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, m: Mat) { fun mix(p: FloatArray, o: FloatArray, t: Float) = FloatArray(3) { p[it] + (o[it] - p[it]) * t }
        val mid = FloatArray(3) { (a[it] + b[it] + c[it] + d[it]) / 4 }
        cloth(9, 9, m, q.nextFloat()) { u, v -> val p = mix(mix(a, b, u), mix(d, c, u), v); val e = max(4 * u * (1 - u) * (1 - 4 * v * (1 - v)), 4 * v * (1 - v) * (1 - 4 * u * (1 - u))); val o = mix(p, mid, .24f * e); o[1] -= .5f * 16 * u * (1 - u) * v * (1 - v); o } }

    // ---------------------------------------------------------------- the hall

    private fun build() {
        val w = half; val n0 = -3; val n1 = 6; val out = w + aisle; val col = when (style) { 0 -> STEEL_COLUMN; 1 -> BLUE_COLUMN; else -> DARK_COLUMN }; val main = when (style) { 0 -> BEAM; 1 -> GIRDER; else -> GALLERY }
        val thick = when (style) { 0 -> r(1.05f, 1.35f); 1 -> r(1.1f, 1.4f); else -> r(.75f, 1f) }; val wall = when (style) { 0 -> arrayOf(WALL, SHIP, WALL, GRID); 1 -> arrayOf(PIER, GRID, WALL, PIER); else -> arrayOf(ROOM, WALL, ROOM, GRID) }
        for (side in intArrayOf(-1, 1)) { val s = side.toFloat(); val x = s * w
            // the quay, with a pale edge, and rooms behind it
            box(x - s * 1.5f, -1f, z0, s * out, quay, z1, if (style == 1) STONE else PLANTER, FLOOR, "y"); box(x - s * 1.62f, quay - .02f, z0, x - s * 1.2f, quay + .13f, z1, WHITE)
            for (i in n0..n1) { val z = i * bay; box(x - thick / 2, quay, z - thick / 2, x + thick / 2, top, z + thick / 2, col, skip = "yY"); val b = thick * r(.85f, 1.1f); val h = r(.9f, 1.7f); box(x - b, quay, z - b, x + b, quay + h, z + b, if (style == 1) STONE else HUT, WHITE); box(x - b - .1f, quay + h, z - b - .1f, x + b + .1f, quay + h + .12f, z + b + .1f, WHITE)
                // where they carry the beam they get wider
                for (e in intArrayOf(-1, 1)) beam(x, top - 1.9f, z + e * thick * .4f, x, top + .1f, z + e * 1.9f, thick * .55f, .4f, col) }
            box(x - .55f, top, z0, x + .55f, top + 1.45f, z1, main); for (y in floatArrayOf(top, top + 1.45f)) box(x - .78f, y - .09f, z0, x + .78f, y + .09f, z1, STEEL)
            // the deck
            for (i in n0 until n1) { val a = i * bay; val b = a + bay; val missing = pick(if (style == 1) .06f else .13f); val inner = x - s * (if (style == 1) 1.0f else .8f)
                if (!missing) { box(inner, deck - .62f, a, s * out, deck, b, DECK, FLOOR, "zZ"); box(inner - s * .06f, deck - .02f, a, inner + s * .2f, deck + .12f, b, WHITE, skip = "zZ"); box(inner - s * .06f, deck - .70f, a, inner + s * .3f, deck - .58f, b, WHITE, skip = "zZ"); railing(inner + s * .1f, a, inner + s * .1f, b, deck + .1f)
                    for (e in 0..2) box(inner + s * .3f, deck - .95f, a + bay * (e + .5f) / 3 - .12f, s * out, deck - .6f, a + bay * (e + .5f) / 3 + .12f, STEEL, skip = "Y"); beam(x + s * .3f, deck - 2.2f, a, x + s * 2.6f, deck - .6f, a, .25f, .3f, STEEL) }
                val m = wall[q.nextInt(wall.size)]; val back = x + s * aisle * r(.62f, 1f); val shut = pick(.80f)
                if (shut) { box(back, quay, a, s * out, deck - .62f, b, m, skip = "yY"); val nx = -s; if (pick(.55f)) pane(back, quay + .9f, a + bay * r(.25f, .4f), r(1.2f, 2.2f), r(1.2f, 1.9f), nx, 0f, if (pick(.45f)) LAMP else GLASS); if (pick(.5f)) { val z = a + bay * r(.6f, .8f); box(back, quay, z - .55f, back + nx * .06f, quay + 2.2f, z + .55f, if (pick(.5f)) DARK else TEAL) }; if (pick(.6f)) { val y = r(2.8f, 3.8f); beam(back + nx * .12f, y, a, back + nx * .12f, y, b, .14f, .14f, STEEL) } }
                // above it: open, a wall with windows, or another floor
                val high = q.nextFloat(); val u = if (style == 1) .25f else .38f
                if (high < u) { val k = x + s * aisle * r(.7f, 1f); val h = if (pick(.5f)) top else deck + r(2.6f, 3.6f); box(k, deck, a, s * out, h, b, m, skip = "y"); for (e in 0 until 2 + q.nextInt(2)) pane(k, deck + 1f, a + bay * (.2f + .28f * e), r(1.1f, 1.6f), min(h - deck - 1.6f, r(1.3f, 2.4f)), -s, 0f, if (pick(.3f)) LAMP else GLASS); if (h < top - 1) railing(k + s * .1f, a, k + s * .1f, b, h) }
                else if (high < u + .25f) hut(if (side < 0) x - 3.6f - r(0f, .8f) else x + .9f + r(0f, .8f), a + r(.8f, 1.6f), r(2.5f, 3.1f), r(3.2f, 4.6f), deck, side)
                for (e in intArrayOf(0, 1)) box(s * out - .3f, deck, a + e * bay / 2 - .15f, s * out + .3f, top, a + e * bay / 2 + .15f, STEEL, skip = "yY")
            }
            box(s * out - .4f, top - .2f, z0, s * out + .4f, top + .7f, z1, main); if (style == 1 || pick(.6f)) { val y = deck + r(4f, 4.8f); if (y < top - 1.6f) { val a = q.nextInt(4) - 1; val b = a + 2 + q.nextInt(3); box(x + s * .2f, y - .4f, a * bay, s * out, y, min(n1, b) * bay, DECK, FLOOR); box(x + s * .1f, y, a * bay, x + s * .35f, y + .1f, min(n1, b) * bay, WHITE); railing(x + s * .3f, a * bay, x + s * .3f, min(n1, b) * bay, y) } }
            // people live here
            for (i in -1 until n1) { val a = i * bay; val p = q.nextFloat(); if (p < .42f) hut(if (side < 0) x - 1.4f - 2.4f else x + 1.4f, a + r(1.4f, 2.2f), 2.4f, r(3f, min(4.6f, bay - 3.4f)), quay, side) else if (p < .62f) stairs(x + s * 1.5f, quay, if (pick(.5f)) a + 1.4f else a + bay - 1.4f, deck, 1.1f, 1).also { } else if (p < .75f) { for (e in 0..2) { val c = r(.6f, 1f); val z = a + r(1.5f, bay - 1.5f); val k = x + s * r(-.9f, 1.5f); box(k - c / 2, quay, z - c / 2, k + c / 2, quay + c * r(.7f, 1.1f), z + c / 2, if (pick(.5f)) SOIL else HUT) } } }
            // a crane way
            if (style == 0) bar(x - s * 1.6f, top - .6f, z0, x - s * 1.6f, top - .6f, z1, .2f, STEEL)
        }
        roof(); ends(); if (style == 0) dock(); life(); green(); outside()
    }

    private fun roof() { val w = half; val y = top + 1.45f
        when (style) {
            0 -> { for (i in -3..6) { val z = i * bay; box(-w, top + .15f, z - .42f, w, top + 1.35f, z + .42f, BEAM, skip = "xX"); for (h in floatArrayOf(top + .12f, top + 1.38f)) box(-w, h - .08f, z - .62f, w, h + .08f, z + .62f, STEEL, skip = "xX") }
                val rise = r(3f, 4.6f); for (i in -6..12) { val z = i * bay / 2; for (s in intArrayOf(-1, 1)) { beam(s * w, y, z, 0f, y + rise, z, .16f, .34f, STEEL); if (i % 2 == 0) { bar(s * w * .5f, top + 1.3f, z, s * w * .5f, y + rise / 2, z, .14f, STEEL); bar(s * w * .5f, top + 1.3f, z, 0f, y + rise, z, .1f, STEEL); bar(s * w * .95f, y, z, s * w * .5f, y + rise * .5f, z + bay / 2, .06f, STEEL) } } }
                for (k in 0..4) for (s in intArrayOf(-1, 1)) { if (k == 0 && s > 0) continue; val t = k / 4f; beam(s * w * t, y + rise * (1 - t) + .1f, z0, s * w * t, y + rise * (1 - t) + .1f, z1, .14f, .2f, if (k == 2) STEEL else WHITE) }
                for (i in -3 until 6) for (s in intArrayOf(-1, 1)) if (pick(.14f)) { val a = if (pick(.5f)) 0f else .5f; sheet(floatArrayOf(s * w * a, y + rise * (1 - a) + .3f, i * bay), floatArrayOf(s * w * (a + .5f), y + rise * (.5f - a) + .3f, i * bay), bay, LOUVRE) }
                // beams below the beams, now and then
                for (s in floatArrayOf(-.33f, .33f)) beam(s * w, top - .02f, z0, s * w, top - .02f, z1, .3f, .3f, STEEL) }
            1 -> { for (i in -3..6) { if (i % 2 != 0 && pick(.5f)) continue; val z = i * bay; box(-w, top + .1f, z - .7f, w, top + 1.4f, z + .7f, GIRDER, skip = "xX"); for (e in floatArrayOf(-.8f, .8f)) box(-w, top, z + e - .1f, w, top + .22f, z + e + .1f, WHITE, skip = "xX"); railing(-w, z - .75f, w, z - .75f, top + 1.4f); railing(-w, z + .75f, w, z + .75f, top + 1.4f); for (k in 1..5) box(-w + 2 * w * k / 6 - .1f, top + .02f, z - .7f, -w + 2 * w * k / 6 + .1f, top + .2f, z + .7f, STEEL) }
                for (s in intArrayOf(-1, 1)) { railing(s * (w - .7f), z0, s * (w - .7f), z1, top + 1.5f); for (i in -6..12) { val z = i * bay / 2; beam(s * w, top + 1.4f, z, s * (w + aisle), top + 4f, z, .2f, .3f, WHITE) }; for (k in 0..4) { val t = k / 4f; bar(s * (w + aisle * t), top + 1.4f + 2.6f * t + .2f, z0, s * (w + aisle * t), top + 1.4f + 2.6f * t + .2f, z1, .14f, WHITE) } } }
            else -> { val rise = w * r(.62f, .85f); val n = 14; fun p(i: Int): FloatArray { val a = PI.toFloat() * i / n; return floatArrayOf(-cos(a) * (w + .1f), y + sin(a).pow(.9f) * rise) }
                for (i in -6..12) { val z = i * bay / 2; val big = i % 2 == 0; for (k in 0 until n) { val a = p(k); val b = p(k + 1); beam(a[0], a[1], z, b[0], b[1], z, if (big) .28f else .14f, if (big) .42f else .22f, if (big) STEEL else WHITE); if (big && k in 1..n - 2) { bar(a[0] * .93f, a[1] - .7f, z, b[0] * .93f, b[1] - .7f, z, .1f, STEEL); bar(a[0], a[1], z, b[0] * .93f, b[1] - .7f, z, .07f, STEEL) } } }
                for (i in -24..48) { if (i % 4 == 0) continue; val z = i * bay / 8; for (k in 0 until n) { val a = p(k); val b = p(k + 1); bar(a[0], a[1], z, b[0], b[1], z, .05f, WHITE) } }
                for (k in 1 until n) { val a = p(k); bar(a[0], a[1] + .1f, z0, a[0], a[1] + .1f, z1, if (k % 3 == 0) .2f else .09f, WHITE) } }
        } }
    private fun sheet(a: FloatArray, b: FloatArray, l: Float, m: Mat) { put(a[0], a[1], a[2], b[0] - a[0], b[1] - a[1], b[2] - a[2], 0f, 0f, l, m, open = true, tone = q.nextFloat()) }

    /** Both ends: a tall wall with large windows, or glass. */
    private fun ends() { val w = half; val out = w + aisle; for (e in intArrayOf(0, 1)) { val z = if (e == 0) z0 - .2f else z1 + .2f; val n = if (e == 0) 1f else -1f; val y = top + 1.4f
        if (style != 2) { box(-out, -1f, z, out, y, z - n * .6f, END, skip = "yY"); box(-w, 0f, z + n * 1.6f, w, quay, z, PLANTER, FLOOR, "y"); box(-w, quay, z + n * 1.7f, w, quay + .13f, z + n * 1.4f, WHITE)
            // the windows stand in front of the wall, with thin bars
            for (k in -1..1) { val c = k * w * .62f; val ww = w * .40f; val lo = quay + 2.6f; val hi = top - 2.2f; put(c - n * ww / 2 * -1, hi, z + n * .08f, -n * ww, 0f, 0f, 0f, lo - hi, 0f, BRIGHT, open = true, tone = .5f); for (i in 0..4) bar(c - ww / 2 + ww * i / 4, lo, z + n * .12f, c - ww / 2 + ww * i / 4, hi, z + n * .12f, if (i % 4 == 0) .16f else .06f, STEEL); val rows = 6; for (i in 0..rows) bar(c - ww / 2, lo + (hi - lo) * i / rows, z + n * .12f, c + ww / 2, lo + (hi - lo) * i / rows, z + n * .12f, if (i % rows == 0) .16f else .06f, STEEL) } }
        else { box(-out, -1f, z, out, quay + 1.4f, z - n * .6f, HUT, WHITE, "y"); for (i in 0..14) { val x = -w + 2 * w * i / 14; val hi = y + sin(acos((x / w).coerceIn(-1f, 1f))).pow(.9f) * w * .7f; bar(x, quay, z, x, hi, z, if (i % 7 == 0) .4f else .12f, if (i % 7 == 0) STEEL else WHITE) }; for (k in 1..7) { val h = k / 7f * (top + w * .6f); val ww = if (h < y) w else w * sqrt(max(0f, 1 - ((h - y) / (w * .72f)).pow(2))); bar(-ww, h, z, ww, h, z, if (k == 4) .4f else .1f, WHITE) }; for (s in intArrayOf(-1, 1)) box(s * w, 0f, z, s * out, top, z - n * .5f, ROOM, skip = "y") }
    } }

    /** What only a dock has: the side of a ship, and a dark house that hangs from the roof. */
    private fun dock() { val s = if (pick(.5f)) 1f else -1f; val w = half; val a = r(.3f, 1f) * bay; val l = r(1.7f, 2.5f) * bay; val inn = s * w * r(.44f, .56f)
        // the house of the crane
        val y = top - r(3.6f, 5f); box(inn, y, a, s * (w - .7f), top + .1f, a + l, LOUVRE, DARK); for (e in 0..5) box(inn - s * .1f, y, a + l * e / 5 - .12f, inn, top, a + l * e / 5 + .12f, DARK, skip = "yY"); box(inn - s * .9f, y - .12f, a, s * (w - .7f), y, a + l, STEEL); railing(inn - s * .8f, a, inn - s * .8f, a + l, y)
        // a ship lies on the other side of the same quay
        val z = a + l * r(.2f, .5f) + bay; val hull = s * (w - 1.7f); val b = hull - s * 3.2f; val long = 2.2f * bay; cloth(12, 4, SHIP, .3f) { u, v -> val k = Fields.step(0f, .35f, u); floatArrayOf(hull + (b - hull) * k * (.72f + .28f * v), -.3f + 4.4f * v + .9f * (1 - k) * v, z + long * u) }
        cloth(12, 1, WHITE, .5f) { u, v -> val k = Fields.step(0f, .35f, u); floatArrayOf(hull + (b - hull) * k - s * .04f, 3.75f + .9f * (1 - k) + .35f * v, z + long * u) }; box(b + s * .3f, 3.7f, z + long * .40f, hull, 3.9f, z + long, FLOOR); box(b + s * .7f, 3.9f, z + long * .5f, hull, 6.5f, z + long * .9f, HUT, WHITE); for (e in 0..3) pane(b + s * .7f, 4.7f, z + long * (.55f + e * .1f), 1.1f, .95f, -s, 0f, LAMP); railing(b + s * .8f, z + long * .5f, b + s * .8f, z + long * .9f, 6.5f)
    }

    private fun life() { val w = half
        // ropes from side to side, with lamps, flags or washing
        for (i in 0 until 3 + q.nextInt(3)) { val z = r(.6f, 5f) * bay; val y = r(deck + 1f, top - 1f); val z2 = z + r(-1f, 1f) * bay; val what = q.nextInt(3); rope(-w, y, z, w, y + r(-1f, 1f), z2, r(.6f, 1.8f), STEEL, .035f) { t, x, yy, zz -> when (what) { 0 -> { box(x - .12f, yy - .42f, zz - .12f, x + .12f, yy - .12f, zz + .12f, GLOW) }; 1 -> { box(x - .07f, yy - .30f, zz - .07f, x + .07f, yy - .12f, zz + .07f, GLOW) }; else -> if (pick(.6f)) { val m = CLOTHS[q.nextInt(CLOTHS.size)]; val hh = r(.8f, 1.3f); cloth(3, 3, m, t) { u, v -> floatArrayOf(x + (u - .5f) * .95f, yy - hh * v, zz + .10f * sin(u * 7 + v * 3 + x)) } } } } }
        for (i in 0 until (if (style == 2) 2 + q.nextInt(2) else q.nextInt(3))) { val z = r(1.3f, 4.4f) * bay; val s = if (pick(.5f)) 1f else -1f; val x0 = s * w; val m = if (i == 0) AQUA else CLOTHS[q.nextInt(CLOTHS.size)]; if (pick(.5f)) sail(floatArrayOf(x0, r(8f, 10f), z), floatArrayOf(x0 - s * w * r(.45f, .8f), r(6.5f, 9f), z + r(-1f, 2f)), floatArrayOf(x0 - s * w * r(.35f, .65f), r(2.8f, 4.4f), z + bay * r(.7f, 1.1f)), floatArrayOf(x0, r(5f, 7f), z + bay), m)
            else sail(floatArrayOf(x0, r(8f, 10f), z), floatArrayOf(x0, r(7f, 9f), z + bay), floatArrayOf(x0 - s * r(3f, 5f), r(4f, 5.4f), z + bay * .9f), floatArrayOf(x0 - s * r(3f, 5f), r(4f, 5.4f), z + bay * .1f), m) }
        for (i in 0..2) { val s = if (i % 2 == 0) 1f else -1f; boat(s * (w - r(2.7f, 3.6f)), r(.7f, 4.4f) * bay, r(-.3f, .3f) + (if (pick(.5f)) 3.14f else 0f), r(3.6f, 5f)) }
        // a way across
        if (style == 1 || pick(.45f)) { val z = (2 + q.nextInt(3)) * bay + bay * .5f; val y = if (style == 1 && pick(.6f)) deck else quay + .05f; box(-w + .7f, y - .35f, z - 1f, w - .7f, y, z + 1f, DECK, FLOOR, "xX"); for (e in floatArrayOf(-1f, 1f)) { box(-w + .7f, y - .02f, z + e - .1f, w - .7f, y + .12f, z + e + .1f, WHITE, skip = "xX"); railing(-w + .8f, z + e, w - .8f, z + e, y + .1f) }; if (y < 2) for (k in -1..1) box(k * w * .5f - .3f, -1f, z - .6f, k * w * .5f + .3f, y - .3f, z + .6f, STONE, skip = "yY") else for (k in intArrayOf(-1, 1)) { bar(k * w * .4f, y, z - 1f, k * w * .4f, top, z - 1f, .09f, STEEL); bar(k * w * .4f, y, z + 1f, k * w * .4f, top, z + 1f, .09f, STEEL) } }
    }

    private fun green() { val w = half; val g = growth.coerceIn(0f, 1f); if (g < .03f) return; val much = (.35f + 1.3f * g) * (if (style == 2) 1.9f else if (style == 1) 1.4f else .8f)
        fun some(n: Float) = (n * much).toInt() + (if (pick(n * much % 1f)) 1 else 0)
        for (side in intArrayOf(-1, 1)) { val s = side.toFloat(); val x = s * w; for (i in -2 until 6) { val a = i * bay
            repeat(some(.55f)) { val l = r(1.8f, 3.4f); val z = a + r(1.2f, bay - 1.2f - l); trough(x - s * 1.1f, z, x - s * .3f, z + l, quay, r(.4f, .7f), r(.9f, 1.7f)) }
            repeat(some(.5f)) { val l = r(1.5f, 3.5f); val z = a + r(.8f, bay - .8f - l); trough(x - s * .5f, z, x + s * .15f, z + l, deck, .45f, r(.8f, 1.3f)) }
            repeat(some(1.6f)) { hang(x - s * .9f, deck + .1f, a + r(.5f, bay - .5f), if (side > 0) -1.57f else 1.57f, r(1.1f, 2.6f)) }; repeat(some(1.1f)) { hang(x - s * .65f, top + (if (pick(.5f)) 0f else 1.4f), a + r(.5f, bay - .5f), if (side > 0) -1.57f else 1.57f, r(1.2f, 3f)) }
            repeat(some(.45f)) { ivy(x - s * .62f, top - r(0f, 3f), a - .5f, 0f, 1f, r(2f, 6f), (26 * (.5f + g)).toInt()) }; repeat(some(.35f)) { pot(x - s * r(.2f, 1f), quay, a + r(1.3f, bay - 1.3f), r(.5f, .8f)) } }
        }
        // islands of plants in the water, one of them close
        for (i in 0 until some(if (style == 0) 1f else 2f)) { val s = if (pick(.5f)) 1f else -1f; val z = if (i == 0) r(.55f, 1.1f) * bay else r(1.4f, 4.5f) * bay; val x = s * r(.50f, .66f) * w; val a = r(1f, 1.8f); val b = r(1f, 2.2f); box(x - a, -1f, z - b, x + a, .55f, z + b, PLANTER, SOIL, "y"); box(x - a - .08f, .5f, z - b - .08f, x + a + .08f, .62f, z - b + .1f, WHITE); for (k in 0 until 9) plant(x + r(-.75f, .75f) * a, .55f, z + r(-.75f, .75f) * b, r(1f, 2.3f)); for (k in 0 until 14) { val u = r(-1f, 1f); val v = r(-1f, 1f); val e = if (abs(u) > abs(v)) floatArrayOf(sign(u), v) else floatArrayOf(u, sign(v)); plant(x + e[0] * a * .88f, .5f, z + e[1] * b * .88f, r(.5f, .95f), if (pick(.6f)) 3 else 1, atan2(e[0], e[1])) } }
    }

    /** Pale towers far away. */
    private fun outside() { for (i in 0 until 16) { val s = if (i % 2 == 0) 1f else -1f; val x = s * r(half + aisle + 9f, 62f); val z = r(-4f, 9f) * bay; val a = r(2f, 5.5f); val h = r(12f, 46f); box(x - a, -1f, z - a, x + a, h, z + a, if (pick(.5f)) PIER else WALL); if (pick(.5f)) box(x - a - .7f, h * .72f, z - a - .7f, x + a + .7f, h * .72f + 1f, z + a + .7f, WHITE); if (pick(.6f)) for (k in 0..3) beam(x - a + 2 * a * k / 3, h, z, x - a + 2 * a * k / 3, h + r(2f, 7f), z, .3f, .3f, STEEL) } }

    companion object {
        const val METERS = 0; const val ALONG = 1; const val TALL = 2; const val WHOLE = 3
        const val BLADE = 1; const val FERN = 2; const val PALM = 3; const val BROAD = 4
        val STEEL = Mat("beam2", ALONG, 6.4f, 0x0F3F55, 0x1F718D, 0x43B4C8, 0x93FBFA, .8f); val BEAM = Mat("beam", ALONG, 6.4f, 0x114860, 0x1F7F9E, 0x43B8CE, 0x92FBFB); val GIRDER = Mat("rail", ALONG, 5.1f, 0x1C4A60, 0x4682A0, 0x86C0D2, 0xE6FFFC); val GALLERY = Mat("gall", ALONG, 5.1f, 0x173B62, 0x2F6E9C, 0x5FB3CF, 0xC8FAFA)
        val STEEL_COLUMN = Mat("col2", TALL, 5.3f, 0x113F57, 0x1E738E, 0x3DB0C5, 0x86FCFC); val BLUE_COLUMN = Mat("blue", TALL, 4f, 0x173F62, 0x2F6F9B, 0x6BB6D4, 0xF4FFFA); val DARK_COLUMN = Mat("dark", TALL, 5.3f, 0x12305A, 0x25629A, 0x4AA3CB, 0xBDF6FA)
        val DECK = Mat("deck", ALONG, 4.8f, 0x0E3348, 0x1C5A74, 0x3FA6B8, 0xB5F8F6); val FLOOR = Mat("stone", METERS, 5f, 0x23485E, 0x5B97A8, 0xB4D8DC, 0xFDFCF0, .6f); val WALL = Mat("wall", METERS, 6f, 0x0D3247, 0x1B5E77, 0x3AA0B5, 0xA2F0F2); val SHIP = Mat("ship", METERS, 6.5f, 0x0B2440, 0x174466, 0x3183A6, 0x93DDEA); val GRID = Mat("grid", METERS, 7f, 0x0E3550, 0x1E607F, 0x46A2B8, 0xBDF3F1); val PIER = Mat("pier", METERS, 6f, 0x134A70, 0x2A7FA6, 0x6CC3D8, 0xDDFBFB); val ROOM = Mat("room", METERS, 6.5f, 0x0C2444, 0x1A4C78, 0x3A86AE, 0xA9E6EE)
        val HUT = Mat("hut", METERS, 4.6f, 0x33547A, 0x7D9BBE, 0xCBDAE8, 0xFFFAF2); val WHITE = Mat(null, METERS, 1f, 0x4A7C93, 0x9CC9D2, 0xE2F6F5, 0xFFFFFF, 0f); val PLANTER = Mat("planter", ALONG, 2.3f, 0x27444F, 0x55808A, 0xA0BFBD, 0xFFF3D8); val STONE = Mat("planter", METERS, 5f, 0x2A4C5A, 0x5F95A0, 0xB4D3D0, 0xFFF8E4, .8f); val END = Mat("wall", METERS, 14f, 0x7CC9D6, 0xA9E9EE, 0xD2FBFC, 0xF4FFFF, .30f)
        val LOUVRE = Mat("louvre", METERS, 4.5f, 0x050C20, 0x0C1E3C, 0x1B4468, 0x4A96B2); val DARK = Mat("louvre", METERS, 5f, 0x061226, 0x0E2944, 0x1F5370, 0x63B6C8, .4f); val TEAL = Mat("col2", TALL, 5.3f, 0x0E4A55, 0x16808A, 0x2FBDBE, 0x8AF7EC); val CORAL = Mat("hut2", METERS, 3f, 0x7A3444, 0xC4605E, 0xF08A74, 0xFFC4A0, .6f); val SOIL = Mat("planter", METERS, 3f, 0x1C2A2C, 0x3B4E44, 0x7B7358, 0xCDB788, .7f)
        val GLASS = Mat(null, METERS, 1f, 0x86D9E4, 0xB5F2F5, 0xDFFFFF, 0xFFFFFF, 0f); val BRIGHT = Mat(null, METERS, 1f, 0xF4FFFF, 0xFAFFFF, 0xFFFFFF, 0xFFFFFF, 0f); val DUSK = Mat(null, METERS, 1f, 0x133B52, 0x23657F, 0x4FA9BE, 0xBDF6F6, 0f); val LAMP = Mat(null, METERS, 1f, 0xF6C46A, 0xFFD88A, 0xFFE9B4, 0xFFF8DC, 0f); val GLOW = Mat(null, METERS, 1f, 0xFFD98C, 0xFFE6A8, 0xFFF2CC, 0xFFFFFF, 0f)
        val AQUA = Mat(null, METERS, 1f, 0x0C7E93, 0x16B3C2, 0x2FE0E4, 0x9AFFFB, 0f); val CREAM = Mat(null, METERS, 1f, 0x5E9FB4, 0x9FD2DC, 0xE4F6F3, 0xFFFFFA, 0f); val ROSE = Mat(null, METERS, 1f, 0x7A4A62, 0xBE7780, 0xF0A392, 0xFFDCC8, 0f); val SUNNY = Mat(null, METERS, 1f, 0x8C7A2E, 0xD0B63A, 0xF6DE55, 0xFFF6A8, 0f); val CLOTHS = arrayOf(AQUA, CREAM, AQUA, CREAM, CREAM, AQUA, ROSE)
        val LEAF = Mat(null, METERS, 1f, 0x0E3A36, 0x1E6A48, 0x86C42A, 0xEAFA3C, 0f); val COOL = Mat(null, METERS, 1f, 0x0B3440, 0x18685E, 0x46B57A, 0xC4F67A, 0f); val GOLD = Mat(null, METERS, 1f, 0x24421F, 0x5B8A22, 0xB6D420, 0xF8FC4E, 0f)
    }
}
