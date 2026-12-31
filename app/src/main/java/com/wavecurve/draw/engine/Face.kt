package com.wavecurve.draw.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What can be changed about a face, and on which page it is found. */
enum class Trait(val page: Int, val label: String, val lo: Float = -1f) {
    EYE(0, "Size"), TALL(0, "Height"), GAP(0, "Distance"), LEVEL(0, "Position"), SLANT(0, "Slant"), BROW(0, "Brows"),
    CHIN(1, "Chin length"), CHIN_WIDE(1, "Chin width"), JAW(1, "Jaw"), CHEEK(1, "Cheeks"), WIDE(1, "Face width"),
    NOSE(2, "Nose"), MOUTH(2, "Mouth width"), LIP(2, "Mouth height"),
    SKULL(3, "Skull"), EAR(3, "Ears", 0f), NECK(3, "Neck length"), NECK_WIDE(3, "Neck width");
    companion object { val PAGES = listOf("Eyes", "Chin", "Nose, mouth", "Head, neck") }
}

/** The two heads that all faces are made of. They are samples of VRoid Studio under CC0, cut out by tools/face/pack.py. In metres; x: to the viewer's right, y: up, z: to the viewer. */
object Heads {
    const val SKIN = 0; const val WHITE = 1; const val RIM = 2; const val LASH = 3; const val BROW = 4; const val IRIS = 5; const val MOUTH = 7; const val NECK = 8
    /** [run]: triangles [from] until [to] of one [part]. */
    class Run(val part: Int, val from: Int, val to: Int)
    /** Which points a mood moves, and how far. */
    class Move(val i: IntArray, val d: FloatArray)
    /** Where things are in a face at rest. */
    class Marks(f: FloatArray) {
        val eye = arrayOf(floatArrayOf(f[0], f[1], f[2]), floatArrayOf(f[3], f[4], f[5])); val rx = f[6]; val ry = f[7]; val chin = f[8]; val noseX = f[9]; val noseY = f[10]; val noseZ = f[11]; val top = f[12]; val back = f[13]; val front = f[14]
        val lips = f[15]; val curve = f[16]; val wide = f[17]; val ear = f[18]; val side = f[19]; val brow = f[20]; val pivot = arrayOf(floatArrayOf(f[21], f[22], f[23]), floatArrayOf(f[24], f[25], f[26]))
        /** The ball of the skull: how high, how far back, how large. */
        val ballR = (front - back) / 2 * 1.01f; val ballY = top - ballR; val ballZ = (front + back) / 2
        companion object { const val COUNT = 27 }
    }
    class Head(val at: Marks, val p: FloatArray, val uv: FloatArray, val part: ByteArray, val t: IntArray, val runs: List<Run>, val moves: List<Move>, val weld: IntArray) { val size get() = part.size }

    var all = emptyList<Head>(); private set
    /** What is painted on them, one beside the other: how dark it is, and how solid. */
    var dark = ByteArray(0); private set
    var solid = ByteArray(0); private set
    const val INK_W = 1024; const val INK_H = 1152

    @Synchronized fun load(c: Context) {
        if (all.isNotEmpty()) return
        val b = c.assets.open("face.webp").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false }) }!!; val px = IntArray(INK_W * INK_H); b.getPixels(px, 0, INK_W, 0, 0, INK_W, INK_H); b.recycle()
        dark = ByteArray(px.size) { (px[it] ushr 16).toByte() }; solid = ByteArray(px.size) { (px[it] ushr 8).toByte() }
        val f = ByteBuffer.wrap(c.assets.open("face.bin").use { it.readBytes() }); f.position(4); all = List(f.get().toInt()) { head(f) }
    }

    private fun head(b: ByteBuffer): Head {
        fun u() = b.short.toInt() and 0xFFFF
        val at = Marks(FloatArray(Marks.COUNT) { b.float }); val n = u(); val p = FloatArray(n * 3); val uv = FloatArray(n * 2)
        for (a in 0..2) { var s = 0; for (i in 0 until n) { s = (s + b.short).toShort().toInt(); p[i * 3 + a] = s / 1e5f } }
        for (a in 0..1) { var s = 0; for (i in 0 until n) { s = (s + b.short) and 0xFFFF; uv[i * 2 + a] = s / 65535f } }
        val runs = ArrayList<Run>(); var t = IntArray(0)
        repeat(b.get().toInt()) { val k = b.get().toInt(); val m = u(); val q = IntArray(m * 3); var s = 0; for (i in 0 until m) { s = (s + b.short) and 0xFFFF; q[i * 3] = s }; for (a in 1..2) for (i in 0 until m) q[i * 3 + a] = (q[i * 3] + b.short) and 0xFFFF; runs.add(Run(k, t.size / 3, t.size / 3 + m)); t += q }
        val moves = List(MOVES) { val i = IntArray(u()); var s = 0; for (k in i.indices) { s = (s + b.short) and 0xFFFF; i[k] = s }; val d = FloatArray(i.size * 3); for (a in 0..2) for (k in i.indices) d[k * 3 + a] = b.short / 1e5f; Move(i, d) }
        return finer(at, p, uv, t, runs, moves)
    }

    /** The first of all points in the same place: they share their light, even where the skin was cut apart to be painted. */
    private fun weld(p: FloatArray, part: ByteArray): IntArray {
        val seen = HashMap<Long, Int>(); fun k(x: Float) = Math.round(x * 2e4f).toLong() and 0xFFFFF
        return IntArray(p.size / 3) { i -> seen.getOrPut(k(p[i * 3]) or (k(p[i * 3 + 1]) shl 20) or (k(p[i * 3 + 2]) shl 40) or (if (part[i].toInt() == SKIN || part[i].toInt() == NECK) 1L shl 60 else 0)) { i } }
    }
    private fun parts(n: Int, t: IntArray, runs: List<Run>) = ByteArray(n).also { q -> for (r in runs) for (i in r.from * 3 until r.to * 3) q[t[i]] = r.part.toByte() }

    /** Each triangle of the skin becomes four that bulge a little, so that the outline is round (Phong tessellation). */
    private fun finer(at: Marks, p: FloatArray, uv: FloatArray, t: IntArray, runs: List<Run>, moves: List<Move>): Head {
        val n0 = p.size / 3; val w = weld(p, parts(n0, t, runs)); val nor = FloatArray(p.size); fun fine(r: Run) = r.part == SKIN || r.part == NECK
        for (r in runs) if (fine(r)) for (i in r.from until r.to) lean(p, t[i * 3], t[i * 3 + 1], t[i * 3 + 2]) { x, y, z -> for (k in 0..2) { val g = w[t[i * 3 + k]] * 3; nor[g] += x; nor[g + 1] += y; nor[g + 2] += z } }
        val pp = ArrayList<Float>(p.size * 3); p.forEach { pp.add(it) }; val uu = ArrayList<Float>(uv.size * 3); uv.forEach { uu.add(it) }
        val mids = HashMap<Long, Int>(); val ends = ArrayList<IntArray>()
        fun mid(a: Int, b: Int): Int = mids.getOrPut(min(a, b).toLong() shl 20 or max(a, b).toLong()) {
            val na = w[a] * 3; val nb = w[b] * 3; val la = max(1e-12f, sqrt(nor[na] * nor[na] + nor[na + 1] * nor[na + 1] + nor[na + 2] * nor[na + 2])); val lb = max(1e-12f, sqrt(nor[nb] * nor[nb] + nor[nb + 1] * nor[nb + 1] + nor[nb + 2] * nor[nb + 2]))
            val m = FloatArray(3) { (p[a * 3 + it] + p[b * 3 + it]) / 2 }; var da = 0f; var db = 0f; var c = 0f; for (k in 0..2) { da += (m[k] - p[a * 3 + k]) * nor[na + k] / la; db += (m[k] - p[b * 3 + k]) * nor[nb + k] / lb; c += nor[na + k] / la * nor[nb + k] / lb }
            for (k in 0..2) pp.add(if (c > .35f) m[k] - (da * nor[na + k] / la + db * nor[nb + k] / lb) / 2 * .75f else m[k]); for (k in 0..1) uu.add((uv[a * 2 + k] + uv[b * 2 + k]) / 2); ends.add(intArrayOf(a, b)); n0 + ends.size - 1
        }
        val tt = ArrayList<Int>(t.size * 4); val rr = runs.map { r -> val from = tt.size / 3
            for (i in r.from until r.to) { val a = t[i * 3]; val b = t[i * 3 + 1]; val c = t[i * 3 + 2]; if (!fine(r)) { tt.add(a); tt.add(b); tt.add(c) } else { val x = mid(a, b); val y = mid(b, c); val z = mid(c, a); for (k in intArrayOf(a, x, z, x, b, y, z, y, c, x, y, z)) tt.add(k) } }
            Run(r.part, from, tt.size / 3) }
        val np = pp.toFloatArray(); val nt = tt.toIntArray(); val part = parts(np.size / 3, nt, rr)
        val all = moves.map { m -> val d = FloatArray(np.size); for (k in m.i.indices) for (a in 0..2) d[m.i[k] * 3 + a] = m.d[k * 3 + a]; for ((k, e) in ends.withIndex()) for (a in 0..2) d[(n0 + k) * 3 + a] = (d[e[0] * 3 + a] + d[e[1] * 3 + a]) / 2
            val i = (0 until np.size / 3).filter { abs(d[it * 3]) + abs(d[it * 3 + 1]) + abs(d[it * 3 + 2]) > 1e-4f }.toIntArray(); Move(i, FloatArray(i.size * 3) { d[i[it / 3] * 3 + it % 3] }) }
        return Head(at, np, uu.toFloatArray(), part, nt, rr, all, weld(np, part))
    }

    /** Where a triangle looks; longer, the larger it is. */
    internal inline fun lean(p: FloatArray, a: Int, b: Int, c: Int, use: (Float, Float, Float) -> Unit) {
        val i = a * 3; val j = b * 3; val k = c * 3; val ux = p[j] - p[i]; val uy = p[j + 1] - p[i + 1]; val uz = p[j + 2] - p[i + 2]; val vx = p[k] - p[i]; val vy = p[k + 1] - p[i + 1]; val vz = p[k + 2] - p[i + 2]
        use(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx)
    }

    // what the file holds, in its order
    const val FUN = 0; const val JOY = 1; const val ANGER = 2; const val SORROW = 3; const val SURPRISE = 4; const val SHUT_L = 5; const val SHUT_R = 6; const val GRIN = 7; const val A = 8; const val I = 9; const val U = 10; const val E = 11; const val O = 12
    private const val MOVES = 13
}

/** What a face can show, and how much of what goes into it. */
class Feeling(val label: String, vararg val of: Pair<Int, Float>) {
    companion object {
        val ALL = listOf(Feeling("Calm"), Feeling("Smile", Heads.FUN to 1f), Feeling("Laughing", Heads.JOY to 1f), Feeling("Angry", Heads.ANGER to 1f), Feeling("Sad", Heads.SORROW to 1f), Feeling("Surprised", Heads.SURPRISE to 1f), Feeling("Asleep", Heads.SHUT_L to 1f, Heads.SHUT_R to 1f),
            Feeling("Wink", Heads.SHUT_L to 1f, Heads.GRIN to 1f, Heads.A to .35f), Feeling("Ah", Heads.A to 1f), Feeling("Ee", Heads.I to 1f), Feeling("Oo", Heads.U to 1f), Feeling("Eh", Heads.E to 1f), Feeling("Oh", Heads.O to 1f))
    }
}

/** One of the faces to begin with. Traits that are not named stay in the middle. */
class Visage(val label: String, val male: Boolean, vararg val of: Pair<Trait, Float>) {
    companion object {
        val ALL = listOf(Visage("Girl", false), Visage("Boy", true),
            Visage("Child", false, Trait.EYE to .55f, Trait.TALL to .20f, Trait.GAP to .22f, Trait.LEVEL to -.38f, Trait.CHIN to -.62f, Trait.JAW to -.20f, Trait.CHEEK to .62f, Trait.WIDE to .12f, Trait.SKULL to .42f, Trait.NOSE to -.70f, Trait.MOUTH to -.25f, Trait.LIP to .18f, Trait.NECK_WIDE to -.45f, Trait.BROW to .20f),
            Visage("Grown-up F", false, Trait.EYE to -.38f, Trait.TALL to -.34f, Trait.GAP to -.06f, Trait.LEVEL to .22f, Trait.SLANT to .18f, Trait.CHIN to .46f, Trait.JAW to .12f, Trait.CHEEK to -.28f, Trait.WIDE to -.14f, Trait.NOSE to .48f, Trait.MOUTH to .16f, Trait.LIP to -.10f, Trait.NECK_WIDE to .08f),
            Visage("Grown-up M", true, Trait.EYE to -.48f, Trait.TALL to -.46f, Trait.LEVEL to .16f, Trait.SLANT to .10f, Trait.BROW to -.22f, Trait.CHIN to .34f, Trait.JAW to -.62f, Trait.CHEEK to -.22f, Trait.WIDE to .10f, Trait.NOSE to .52f, Trait.MOUTH to .26f, Trait.NECK_WIDE to .52f))
    }
}

/** An anime head that lies over the drawing to draw by, like a [Pose]. It never ends up in the picture unless it is made a layer. */
class Face : Floating(), Steps {
    override val w = 300f; override val h = 400f
    override val helper get() = true
    override fun draw(c: Canvas) {}
    var on = false; var strength = .85f

    var male = false; val traits = FloatArray(Trait.entries.size)
    /** Which [Feeling], how much of it, and how far the lids are down on top of that. */
    var mood = 0; var much = 1f; var lids = 0f
    /** Where the eyes look, from -1 to 1. */
    var look = 0f; var up = 0f
    /** Left and right are exchanged. */
    var other = false
    /** From where it is seen, and how close the eye is: 0 from afar. */
    var yaw = -.55f; var pitch = -.12f; var lens = .3f
    var cross = true; var thirds = false; var ball = true; var box = false
    /** How wide lines are, how strong the shadow is and from where the light comes, in degrees clockwise from above. */
    var line = 1f; var shade = .55f; var light = 310f
    /** Counts changes of what is seen. */
    var version = 0; private set
    fun touch() { version++ }

    /** Canvas pixels to one metre. */
    val unit get() = scale * 1000

    operator fun get(t: Trait) = traits[t.ordinal]
    operator fun set(t: Trait, v: Float) { traits[t.ordinal] = v; version++ }
    fun become(v: Visage) { male = v.male; traits.fill(0f); for ((t, x) in v.of) traits[t.ordinal] = x; version++ }
    /** Which of the ready faces this still is, or -1. */
    val visage get() = Visage.ALL.indexOfFirst { v -> v.male == male && Trait.entries.all { t -> abs(traits[t.ordinal] - (v.of.firstOrNull { it.first == t }?.second ?: 0f)) < .005f } }

    fun orbit(dx: Float, dy: Float) { yaw = Math.IEEEremainder((yaw + dx).toDouble(), 2 * PI).toFloat(); pitch = (pitch + dy).coerceIn(-1.4f, 1.4f); version++ }
    /** Left becomes right. */
    fun mirror() { yaw = -yaw; look = -look; other = !other; version++ }

    fun copy() = Face().also { it.fromJson(toJson()); it.version = version }

    // -- steps back and forth
    private val past = ArrayDeque<String>(); private val future = ArrayDeque<String>()
    override val canUndo get() = past.isNotEmpty(); override val canRedo get() = future.isNotEmpty()
    val state get() = look().toString()
    /** To be called with the [state] from before a change. */
    fun remember(before: String) { past.addLast(before); future.clear(); if (past.size > 200) past.removeFirst() }
    override fun undo(): Boolean { val s = past.removeLastOrNull() ?: return false; future.addLast(state); look(JSONObject(s)); return true }
    override fun redo(): Boolean { val s = future.removeLastOrNull() ?: return false; past.addLast(state); look(JSONObject(s)); return true }

    /** What the face itself is like, without from where it is seen. */
    private fun look(): JSONObject = JSONObject().put("male", male).put("traits", JSONArray(traits.map { it.toDouble() })).put("mood", mood).put("much", much.toDouble()).put("lids", lids.toDouble()).put("look", look.toDouble()).put("up", up.toDouble()).put("other", other)
    private fun look(o: JSONObject) {
        fun f(k: String, d: Float, lo: Float, hi: Float) = o.optDouble(k, d.toDouble()).toFloat().coerceIn(lo, hi)
        male = o.optBoolean("male"); val a = o.optJSONArray("traits"); for (t in Trait.entries) traits[t.ordinal] = (a?.optDouble(t.ordinal, 0.0) ?: 0.0).toFloat().coerceIn(t.lo, 1f)
        mood = o.optInt("mood").coerceIn(Feeling.ALL.indices); much = f("much", 1f, 0f, 1f); lids = f("lids", 0f, 0f, 1f); look = f("look", 0f, -1f, 1f); up = f("up", 0f, -1f, 1f); other = o.optBoolean("other"); version++
    }

    fun toJson(): JSONObject = look().put("on", on).put("strength", strength.toDouble()).put("yaw", yaw.toDouble()).put("pitch", pitch.toDouble()).put("lens", lens.toDouble()).put("cross", cross).put("thirds", thirds).put("ball", ball).put("box", box).put("line", line.toDouble()).put("shade", shade.toDouble()).put("light", light.toDouble())
        .put("cx", cx.toDouble()).put("cy", cy.toDouble()).put("scale", scale.toDouble()).put("angle", angle.toDouble())

    fun fromJson(o: JSONObject) {
        fun f(k: String, d: Float, lo: Float = -1e7f, hi: Float = 1e7f) = o.optDouble(k, d.toDouble()).toFloat().coerceIn(lo, hi)
        look(o); on = o.optBoolean("on"); strength = f("strength", .85f, 0f, 1f); yaw = f("yaw", -.55f, -4f, 4f); pitch = f("pitch", -.12f, -1.4f, 1.4f); lens = f("lens", .3f, 0f, 1f); cross = o.optBoolean("cross", true); thirds = o.optBoolean("thirds"); ball = o.optBoolean("ball", true); box = o.optBoolean("box")
        line = f("line", 1f, .3f, 3f); shade = f("shade", .55f, 0f, 1f); light = f("light", 310f, 0f, 360f); cx = f("cx", 0f); cy = f("cy", 0f); scale = f("scale", 1f, .005f, 200f); angle = f("angle", 0f)
    }

    // -- the shape

    /** Where every point of the head is now ([at]) and where the skin looks there ([nor]): first the mood, then the proportions. */
    fun shape(h: Heads.Head, at: FloatArray, nor: FloatArray) {
        System.arraycopy(h.p, 0, at, 0, h.p.size); val m = h.at; val mix = FloatArray(h.moves.size)
        for ((k, v) in Feeling.ALL[mood].of) mix[if (!other) k else if (k == Heads.SHUT_L) Heads.SHUT_R else if (k == Heads.SHUT_R) Heads.SHUT_L else k] = v * much
        mix[Heads.SHUT_L] = max(mix[Heads.SHUT_L], lids); mix[Heads.SHUT_R] = max(mix[Heads.SHUT_R], lids)
        for ((k, v) in mix.withIndex()) if (v != 0f) { val q = h.moves[k]; for (i in q.i.indices) for (a in 0..2) at[q.i[i] * 3 + a] += q.d[i * 3 + a] * v }

        val eye = get(Trait.EYE); val gap = get(Trait.GAP); val level = get(Trait.LEVEL); val slant = get(Trait.SLANT); val brow = get(Trait.BROW); val jaw = get(Trait.JAW); val chinW = get(Trait.CHIN_WIDE); val cheek = get(Trait.CHEEK); val wide = get(Trait.WIDE); val nose = get(Trait.NOSE); val mouth = get(Trait.MOUTH); val lip = get(Trait.LIP); val skull = get(Trait.SKULL); val ear = get(Trait.EAR); val neck = get(Trait.NECK); val neckW = get(Trait.NECK_WIDE)
        val eyeY = m.eye[0][1]; val low = m.lips - .004f; val grow = 1 + get(Trait.CHIN) * .5f; val drop = (m.chin - low) * (grow - 1); val sw = 1 + eye * .34f; val sh = sw * (1 + get(Trait.TALL) * .34f); val high = eyeY + m.ry * 1.8f
        val cg = cos(look * .38f); val sg = sin(look * .38f); val ch = cos(up * .30f); val su = sin(up * .30f)
        for (i in 0 until h.size) {
            val j = i * 3; val part = h.part[i].toInt(); val bx = h.p[j]; val by = h.p[j + 1]; val bz = h.p[j + 2]; var x = at[j]; var y = at[j + 1]; var z = at[j + 2]; val right = bx >= 0; val s = if (right) 1f else -1f; val e = m.eye[if (right) 1 else 0]
            val skin = part == Heads.SKIN; val throat = part == Heads.NECK; val inside = part == Heads.MOUTH
            if (part == Heads.IRIS) { val o = m.pivot[if (right) 1 else 0]; val px = x - o[0]; val py = y - o[1]; val pz = z - o[2]; val z1 = pz * cg - px * sg; x = o[0] + px * cg + pz * sg; y = o[1] + py * ch + z1 * su; z = o[2] + z1 * ch - py * su }
            if (part == Heads.BROW) {
                val ox = x; x = e[0] + (x - e[0]) * (1 + eye * .16f) + s * gap * .008f; y += level * .012f + (sh - 1) * m.ry * .95f + brow * .010f + (1 - abs(x) / .05f) * min(0f, brow) * .008f + s * (x - e[0]) * slant * .16f; z += .0008f - m.curve * (x * x - ox * ox) * .9f
            } else if (!throat && !inside) {
                // around the eyes the skin comes along, further away less and less
                val d = hypot((bx - e[0]) / (m.rx * 1.25f), (by - e[1]) / (m.ry * 1.25f)); val k = if (skin) (1 - step(1.25f, 2.7f, d)) * step(-.01f, .03f, bz) else 1f
                if (k > 0) { val px = x - e[0]; val py = y - e[1]; val a = s * slant * .22f; val c = cos(a); val n = sin(a); val qx = px * sw; val qy = py * sh; val ox = x; x += (qx * c - qy * n + s * gap * .0095f - px) * k; y += (qx * n + qy * c + level * .014f - py) * k; z -= m.curve * (x * x - ox * ox) * .9f * k }
            }
            if (skin) { val g = bell((by - m.noseY) / .013f) * bell(bx / .010f) * step(.02f, .05f, bz); z += nose * .0085f * g; y -= nose * .004f * g }
            if (skin || inside) { val g = bell((by - m.lips) / .013f) * bell(bx / .028f) * (if (inside) 1f else step(.02f, .05f, bz)); val ox = x; x *= 1 + mouth * .45f * g; z -= m.curve * (x * x - ox * ox) * g * .8f; y += lip * .0085f * g }
            // chin and jaw; the neck goes along with them
            if (skin || inside || throat) {
                val f = if (throat) 1f else step(-.03f, .03f, bz); if (by < low && !inside) y += (if (by > m.chin) (by - low) * (grow - 1) else drop) * f
                if (!throat) { val t = step(eyeY - .012f, m.chin, by) * f; x *= 1 - jaw * (if (jaw > 0) .30f else .22f) * t * (1 - .35f * t) * (if (jaw < 0) step(0f, .02f, abs(bx)) else 1f) }
                if (skin) { x *= 1 + chinW * (if (chinW > 0) .55f else .42f) * step(m.noseY, m.chin + .006f, by) * f; val g = bell((by - (eyeY - .034f)) / .024f) * step(-.02f, .02f, bz); x *= 1 + cheek * .13f * g; z += cheek * .002f * g * step(.015f, .03f, abs(bx)) }
            }
            if (skin && ear > 0 && abs(bx) > m.wide * .80f) { val k = step(m.ear - .002f, m.ear + .030f, by) * step(m.wide * .80f, m.wide * .95f, abs(bx)) * ear; y += .011f * k; x += s * .009f * k; z -= .007f * k }
            if (!throat && by > high) y += (by - high) * skull * .20f; if (!throat && bz < 0) z *= 1 + skull * .08f
            if (throat) {
                val t = step(m.chin + .01f, m.chin - .03f, by); x *= 1 + neckW * .26f * t; z = -.02f + (z + .02f) * (1 + neckW * .16f * t)
                val from = m.chin + .006f; if (by < from) y += (by - from) * neck * (if (neck > 0) .95f else .55f)
            } else x *= 1 + wide * .12f
            at[j] = x; at[j + 1] = y; at[j + 2] = z
        }
        // light needs to know which way the skin looks
        java.util.Arrays.fill(nor, 0, h.p.size, 0f); val t = h.t; val w = h.weld
        for (i in 0 until t.size / 3) Heads.lean(at, t[i * 3], t[i * 3 + 1], t[i * 3 + 2]) { x, y, z -> for (k in 0..2) { val g = w[t[i * 3 + k]] * 3; nor[g] += x; nor[g + 1] += y; nor[g + 2] += z } }
        for (i in 0 until h.size) { val g = w[i] * 3; val j = i * 3; if (g == j) { val l = 1 / max(1e-12f, sqrt(nor[j] * nor[j] + nor[j + 1] * nor[j + 1] + nor[j + 2] * nor[j + 2])); nor[j] *= l; nor[j + 1] *= l; nor[j + 2] *= l } else { nor[j] = nor[g]; nor[j + 1] = nor[g + 1]; nor[j + 2] = nor[g + 2] } }
    }

    companion object {
        /** From [a] to [b], in either direction, softly from 0 to 1. */
        internal fun step(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }
        private fun bell(x: Float) = exp(-x * x)
        /** Views to choose from: sideways, up or down, in radians. */
        val VIEWS = listOf(Triple("Front", 0f, 0f), Triple("Three quarters", -.61f, -.07f), Triple("Side", -(PI / 2).toFloat(), 0f), Triple("From below", -.49f, -.49f), Triple("From above", .52f, .45f), Triple("Over the shoulder", -2.23f, -.10f))
    }
}
