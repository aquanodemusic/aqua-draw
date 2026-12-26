package com.wavecurve.draw.engine

import android.content.Context
import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A point or direction in space. x: to the figure's left, y: up, z: where it looks. */
class V3(@JvmField val x: Float, @JvmField val y: Float, @JvmField val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V3(x * k, y * k, z * k)
    infix fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length get() = sqrt(x * x + y * y + z * z)
    val unit get() = times(1 / max(length, 1e-6f))
}

/** A turn in space. */
class Quat(@JvmField val w: Float, @JvmField val x: Float, @JvmField val y: Float, @JvmField val z: Float) {
    operator fun times(o: Quat) = Quat(w * o.w - x * o.x - y * o.y - z * o.z, w * o.x + x * o.w + y * o.z - z * o.y, w * o.y - x * o.z + y * o.w + z * o.x, w * o.z + x * o.y - y * o.x + z * o.w)
    operator fun times(v: V3): V3 { val u = V3(x, y, z); val t = (u cross v) * 2f; return v + t * w + (u cross t) }
    val inverse get() = Quat(w, -x, -y, -z)
    val unit: Quat get() { val l = 1 / max(sqrt(w * w + x * x + y * y + z * z), 1e-6f); return Quat(w * l, x * l, y * l, z * l) }
    /** Only part of the turn. */
    fun part(t: Float): Quat { val q = if (w < 0) Quat(-w, -x, -y, -z) else this; return Quat(1 + (q.w - 1) * t, q.x * t, q.y * t, q.z * t).unit }

    companion object {
        val NONE = Quat(1f, 0f, 0f, 0f)
        fun about(axis: V3, radians: Float): Quat { val a = axis.unit; val s = sin(radians / 2); return Quat(cos(radians / 2), a.x * s, a.y * s, a.z * s) }
        /** The shortest turn from one direction to another. */
        fun between(a: V3, b: V3): Quat {
            val p = a.unit; val q = b.unit; val d = p dot q
            if (d < -.9999f) return about(if (abs(p.x) < .9f) p cross V3(1f, 0f, 0f) else p cross V3(0f, 1f, 0f), Math.PI.toFloat())
            val c = p cross q; return Quat(1 + d, c.x, c.y, c.z).unit
        }
    }
}

/** What both figures are made of: solid parts with balls in the joints, and ready poses. */
object Dolls {
    const val PELVIS = 0; const val BELLY = 1; const val CHEST = 2; const val NECK = 3; const val HEAD = 4
    const val ARM = 5; const val FORE = 6; const val HAND = 7; const val THIGH = 8; const val SHIN = 9; const val FOOT = 10
    /** The same part on the right side comes this much later. */
    const val RIGHT = 6; const val COUNT = 17
    val PARENT = intArrayOf(-1, 0, 1, 2, 3, 2, 5, 6, 0, 8, 9, 2, 11, 12, 0, 14, 15)

    /** [kind]: 0 limb, 1 torso, which bends softly, 2 ball, 3 head. [shape]: which shape of the hand this is, or -1. */
    class Part(val seg: Int, val kind: Int, val shape: Int, val v: FloatArray, val t: IntArray)
    /** [size]: how tall against the usual, [brow]: how far before its joint the face begins, [room]: how much more space it may take. The skin is only worked out once it is drawn. */
    class Body(val joint: Array<V3>, val eye: Float, val size: Float = 1f, val brow: Float = .75f, val room: Float = 1f, make: () -> List<Part>) { val parts by lazy(make); val most by lazy { parts.maxOf { it.v.size / 3 } } }
    class Stance(val turns: Array<Quat>, val hands: IntArray)

    var bodies = emptyList<Body>(); private set
    /** For both figures the same poses, fitted to each. */
    var stances = emptyList<List<Stance>>(); private set
    private var tailors = emptyList<Tailor>()

    fun body(male: Boolean, build: Build): Body { val i = if (male) 1 else 0; return if (build.plain) bodies[i] else tailors[i].make(build) }

    @Synchronized fun load(c: Context) {
        if (bodies.isNotEmpty()) return
        val b = ByteBuffer.wrap(c.assets.open("doll.bin").use { it.readBytes() }); b.position(4); val n = b.get().toInt(); val poses = b.get().toInt(); val all = ArrayList<Body>(); val st = ArrayList<List<Stance>>()
        repeat(n) {
            val j = Array(COUNT) { V3(b.float, b.float, b.float) }; val eye = b.float
            val parts = List(b.get().toInt()) {
                val seg = b.get().toInt(); val kind = b.get().toInt(); val shape = b.get().toInt(); val nv = b.short.toInt() and 0xFFFF; val nt = b.short.toInt() and 0xFFFF; val v = FloatArray(nv * 3); val t = IntArray(nt * 3)
                for (a in 0..2) { var s = 0; for (i in 0 until nv) { s += b.short; v[i * 3 + a] = s / 800f } }
                var s = 0; for (i in 0 until nt) { s += b.short.toInt() and 0xFFFF; t[i * 3] = s }; for (a in 1..2) for (i in 0 until nt) t[i * 3 + a] = t[i * 3] + (b.short.toInt() and 0xFFFF)
                Part(seg, kind, shape, v, t)
            }
            all.add(Body(j, eye) { parts })
            st.add(List(poses) { val h = intArrayOf(b.get().toInt(), b.get().toInt()); Stance(Array(COUNT) { Quat(b.short / 32000f, b.short / 32000f, b.short / 32000f, b.short / 32000f).unit }, h) })
        }
        val s = ByteBuffer.wrap(c.assets.open("build.bin").use { it.readBytes() }); s.position(4); tailors = all.map { Tailor(it, s) }
        stances = st; bodies = all
    }
}

/**
 * A figure in some pose. Each part knows how it is turned against the one it hangs on; from that everything else follows.
 * The pelvis is the origin.
 */
class Doll {
    var male = false
    /** Which of the ready poses this still is, or -1. */
    var stance = 0
    val turn = Array(Dolls.COUNT) { Quat.NONE }
    /** Shape of the left and of the right hand: 0 relaxed, 1 flat, 2 fist, 3 pointing. */
    val hands = intArrayOf(0, 0)
    /** From where it is seen. */
    var yaw = -.5f; var pitch = .08f
    /** Counts changes. */
    var version = 0; private set

    /** In the world: how each part is turned, and where its joint is. */
    val world = Array(Dolls.COUNT) { Quat.NONE }
    val place = Array(Dolls.COUNT) { V3(0f, 0f, 0f) }
    var body = Dolls.Body(Array(Dolls.COUNT) { V3(0f, 0f, 0f) }, 0f) { emptyList() }; private set
    private var made: Pair<Boolean, Build>? = null
    /** What it is built like. */
    var build = Build(); set(v) { if (field != v) { field = v; settle() } }
    /** From space to the screen: x right, y up, z towards the viewer. */
    val view get() = Quat.about(V3(1f, 0f, 0f), pitch) * Quat.about(V3(0f, 1f, 0f), yaw)

    /** Loads the figures if that has not happened yet. */
    fun ready(c: Context) { Dolls.load(c); if (!known) settle() }

    fun copy() = Doll().also { it.male = male; it.build = build; it.body = body; it.made = made; it.stance = stance; it.yaw = yaw; it.pitch = pitch; it.hands[0] = hands[0]; it.hands[1] = hands[1]; for (i in turn.indices) it.turn[i] = turn[i]; it.settle() }

    /** Walks the viewer around. */
    fun orbit(dx: Float, dy: Float) { yaw = Math.IEEEremainder((yaw + dx).toDouble(), 2 * Math.PI).toFloat(); pitch = (pitch + dy).coerceIn(-1.5f, 1.5f); version++ }

    fun shape(side: Int, which: Int) { hands[side] = which; stance = -1; version++ }

    /** A point on the screen, when the pelvis is at ([cx], [cy]), and how much nearer things look larger there. */
    fun seen(p: V3, scale: Float, cx: Float, cy: Float, roll: Float): V3 {
        val q = view * p; val k = EYE / (EYE - q.z); val r = Math.toRadians(roll.toDouble()); val c = cos(r).toFloat() * scale * k; val s = sin(r).toFloat() * scale * k
        return V3(cx + q.x * c + q.y * s, cy + q.x * s - q.y * c, k)
    }

    /** Everything stays inside this. */
    fun bounds(scale: Float, cx: Float, cy: Float, roll: Float): RectF {
        val out = RectF(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (i in 0 until Dolls.COUNT) { val q = seen(place[i], scale, cx, cy, roll); val m = scale * q.z * body.room * (if (i == Dolls.HEAD || i >= Dolls.ARM && (i - Dolls.ARM) % 3 == 2) 2.3f else 1.7f); out.left = min(out.left, q.x - m); out.top = min(out.top, q.y - m); out.right = max(out.right, q.x + m); out.bottom = max(out.bottom, q.y + m) }
        return out
    }

    fun take(which: Int) { val s = Dolls.stances[if (male) 1 else 0][which]; for (i in turn.indices) turn[i] = s.turns[i]; hands[0] = s.hands[0]; hands[1] = s.hands[1]; stance = which; settle() }

    fun become(man: Boolean) { if (male == man) return; male = man; if (stance >= 0) take(stance) else settle() }

    private var known = false

    /** Works out where everything is. */
    fun settle() {
        known = Dolls.bodies.isNotEmpty(); if (!known) { version++; return }
        val want = male to build; if (made != want) { body = Dolls.body(male, build); made = want }
        val j = body.joint; world[0] = turn[0]; place[0] = V3(0f, 0f, 0f)
        for (i in 1 until Dolls.COUNT) {
            val p = Dolls.PARENT[i]; world[i] = (world[p] * turn[i]).unit; place[i] = place[p] + world[p] * (j[i] - j[p])
            if (i == Dolls.ARM || i == Dolls.ARM + Dolls.RIGHT) {
                // a raised arm lifts its shoulder
                val e = (world[Dolls.CHEST].inverse * (world[i] * (j[i + 1] - j[i]))).unit; val lift = max(0f, e.y + .25f); place[i] = place[i] + world[Dolls.CHEST] * V3((if (i == Dolls.ARM) -.22f else .22f) * lift, .40f * lift, 0f)
            }
        }
        version++
    }

    /** Gives part [i] a new turn in the world; what hangs on it comes along. */
    private fun set(i: Int, q: Quat) { val p = Dolls.PARENT[i]; turn[i] = if (p < 0) q.unit else (world[p].inverse * q).unit; stance = -1; settle() }

    private fun way(i: Int) = place[i + 1] - place[i]

    /** Bends the limb that starts with part [a] so that its end comes to [goal]; the end keeps its own direction if [steady]. */
    private fun reach(a: Int, goal: V3, steady: Boolean) {
        val arm = a == Dolls.ARM || a == Dolls.ARM + Dolls.RIGHT; val left = a < Dolls.ARM + Dolls.RIGHT; val end = world[a + 2]
        repeat(if (arm) 3 else 1) {   // the shoulder moves a little with the arm
            val o = place[a]; val l1 = way(a).length; val l2 = way(a + 1).length; val d = goal - o; val l = d.length.coerceIn(abs(l1 - l2) + .08f, (l1 + l2) * .999f); val u = d.unit
            // keep bending to the side it bends to now; a straight limb bends the natural way
            val now = way(a) - u * (way(a) dot u); val rest = if (arm) world[Dolls.CHEST] * V3(if (left) .5f else -.5f, -.45f, -.75f) else world[Dolls.PELVIS] * V3(if (left) .12f else -.12f, 0f, 1f)
            val side = now * (1 / max(l1, .1f)) + rest * .10f; val pole = (side - u * (side dot u)).unit
            val c = (l1 * l1 + l * l - l2 * l2) / (2 * l1 * l); val knee = u * (l1 * c) + pole * (l1 * sqrt(max(0f, 1 - c * c)))
            val second = u * l - knee; val q2 = Quat.between(way(a + 1), second) * world[a + 1]; set(a, Quat.between(way(a), knee) * world[a]); set(a + 1, q2)
        }
        if (steady) set(a + 2, end)
    }

    /** What can be taken hold of. */
    enum class Grip(val part: Int, val small: Boolean = false) {
        PELVIS(Dolls.PELVIS), CHEST(Dolls.CHEST), HEAD(Dolls.HEAD),
        ELBOW_L(Dolls.FORE), WRIST_L(Dolls.HAND), FINGERS_L(Dolls.HAND, true), KNEE_L(Dolls.SHIN), ANKLE_L(Dolls.FOOT), TOES_L(Dolls.FOOT, true),
        ELBOW_R(Dolls.FORE + Dolls.RIGHT), WRIST_R(Dolls.HAND + Dolls.RIGHT), FINGERS_R(Dolls.HAND + Dolls.RIGHT, true), KNEE_R(Dolls.SHIN + Dolls.RIGHT), ANKLE_R(Dolls.FOOT + Dolls.RIGHT), TOES_R(Dolls.FOOT + Dolls.RIGHT, true);
        val left get() = part < Dolls.ARM + Dolls.RIGHT
        val hand get() = part == Dolls.HAND || part == Dolls.HAND + Dolls.RIGHT
    }

    private fun tip(g: Grip): V3 { val s = if (g.left) 1f else -1f; return if (g.hand) V3(s * .50f, -.98f, 1.10f) else V3(s * .02f, -.42f, 1.45f) }

    /** Where a grip is, in space. */
    fun spot(g: Grip): V3 = when (g) {
        Grip.HEAD -> place[Dolls.HEAD] + world[Dolls.HEAD] * V3(0f, .55f, .25f)
        Grip.CHEST -> place[Dolls.CHEST] + world[Dolls.CHEST] * V3(0f, body.joint[Dolls.ARM].y - body.joint[Dolls.CHEST].y - .55f, .35f)
        Grip.PELVIS -> world[0] * V3(0f, 0f, .4f)
        else -> if (g.small) place[g.part] + world[g.part] * tip(g) else place[g.part]
    }

    /** Pulls a grip by a distance on the screen, in units of the figure. Returns how far the whole figure has moved along. */
    fun pull(g: Grip, dx: Float, dy: Float): FloatArray? {
        val v = view; val back = v.inverse; val by = back * V3(dx, dy, 0f)
        // turns what starts at o so that p follows the pen, towards and away from the viewer as far as needed
        fun aim(o: V3, p: V3): Quat {
            val a = v * (p - o); val l = a.length; val x = a.x + dx; val y = a.y + dy; val r = hypot(x, y); val z = if (r < l) sqrt(l * l - r * r) * (if (a.z < 0) -1 else 1) else 0f
            return Quat.between(p - o, back * V3(x, y, z))
        }
        when (g) {
            Grip.PELVIS -> {
                // the feet stay where they are
                val l = place[Dolls.FOOT] - by; val r = place[Dolls.FOOT + Dolls.RIGHT] - by; reach(Dolls.THIGH, l, true); reach(Dolls.THIGH + Dolls.RIGHT, r, true); return floatArrayOf(dx, dy)
            }
            Grip.CHEST -> { val q = aim(place[Dolls.BELLY], spot(g)); val half = q.part(.5f); set(Dolls.BELLY, half * world[Dolls.BELLY]); set(Dolls.CHEST, half * world[Dolls.CHEST]) }
            Grip.HEAD -> {
                // like a ball under the finger: sideways it looks around, up and down it nods
                val q = Quat.about(back * V3(0f, 1f, 0f), dx * .55f) * Quat.about(back * V3(1f, 0f, 0f), -dy * .55f); set(Dolls.NECK, q.part(.4f) * world[Dolls.NECK]); set(Dolls.HEAD, q.part(.6f) * world[Dolls.HEAD])
            }
            Grip.ELBOW_L, Grip.ELBOW_R, Grip.KNEE_L, Grip.KNEE_R -> { val a = g.part - 1; set(a, aim(place[a], place[g.part]) * world[a]) }
            Grip.WRIST_L, Grip.WRIST_R -> reach(g.part - 2, place[g.part] + by, false)
            Grip.ANKLE_L, Grip.ANKLE_R -> reach(g.part - 2, place[g.part] + by, true)
            else -> set(g.part, aim(place[g.part], spot(g)) * world[g.part])
        }
        return null
    }

    /** Turns a part around itself. Elbows and knees swing around the line from one end of their limb to the other. */
    fun twist(g: Grip, radians: Float) {
        val i = g.part
        when (g) {
            Grip.PELVIS -> set(0, Quat.about(V3(0f, 1f, 0f), radians) * world[0])
            Grip.CHEST -> { val q = Quat.about(place[Dolls.NECK] - place[Dolls.BELLY], radians); set(Dolls.BELLY, q.part(.4f) * world[Dolls.BELLY]); set(Dolls.CHEST, q.part(.6f) * world[Dolls.CHEST]) }
            Grip.HEAD -> { val q = Quat.about(world[Dolls.NECK] * V3(0f, 1f, .1f), radians); set(Dolls.HEAD, q * world[Dolls.HEAD]) }
            Grip.ELBOW_L, Grip.ELBOW_R, Grip.KNEE_L, Grip.KNEE_R -> { val q = Quat.about(place[i + 1] - place[i - 1], radians); set(i - 1, q * world[i - 1]) }
            else -> { val axis = if (g.small) world[i] * tip(g) else if (g.hand) way(i - 1) else V3(0f, 1f, 0f); set(i, Quat.about(axis, radians) * world[i]) }
        }
    }

    /** Left becomes right. */
    fun mirror() {
        fun m(q: Quat) = Quat(q.w, q.x, -q.y, -q.z)
        val old = turn.copyOf()
        for (i in turn.indices) turn[i] = m(old[if (i < Dolls.ARM) i else if (i < Dolls.ARM + Dolls.RIGHT) i + Dolls.RIGHT else i - Dolls.RIGHT])
        val h = hands[0]; hands[0] = hands[1]; hands[1] = h; yaw = -yaw; stance = -1; settle()
    }

    fun toJson(): JSONObject = JSONObject().put("male", male).put("stance", stance).put("yaw", yaw.toDouble()).put("pitch", pitch.toDouble()).put("hands", JSONArray(hands.toList())).put("build", JSONArray(listOf(build.height, build.legs, build.head, build.fat, build.muscle).map { it.toDouble() })).put("turn", JSONArray().also { a -> for (q in turn) { a.put(q.w.toDouble()); a.put(q.x.toDouble()); a.put(q.y.toDouble()); a.put(q.z.toDouble()) } })

    /** With [viewToo] false, only the pose is taken over. */
    fun fromJson(o: JSONObject, viewToo: Boolean = true) {
        male = o.optBoolean("male"); stance = o.optInt("stance", -1); if (viewToo) { yaw = o.optDouble("yaw", -.5).toFloat(); pitch = o.optDouble("pitch", .08).toFloat() }
        o.optJSONArray("hands")?.let { for (i in 0..1) hands[i] = it.optInt(i).coerceIn(0, 3) }
        val b = o.optJSONArray("build"); val f = FloatArray(5) { (b?.optDouble(it, 0.0) ?: 0.0).toFloat().coerceIn(-1f, 1f) }; build = Build(f[0], f[1], f[2], f[3], f[4])
        val a = o.optJSONArray("turn"); if (a != null && a.length() == turn.size * 4) for (i in turn.indices) turn[i] = Quat(a.getDouble(i * 4).toFloat(), a.getDouble(i * 4 + 1).toFloat(), a.getDouble(i * 4 + 2).toFloat(), a.getDouble(i * 4 + 3).toFloat()).unit
        settle()
    }

    companion object {
        /** How far away the eye is, in units of the figure, which is about 17 tall. */
        const val EYE = 60f
        const val TALL = 18f
    }
}
