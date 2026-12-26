package com.wavecurve.draw.engine

import java.util.Random
import java.util.stream.IntStream
import kotlin.math.*

/** Where a scenery takes place. */
enum class Place(val label: String) { LAGOON("Lagoon"), ISLES("Island mountains"), CITY("Flooded city"), STREET("Overgrown street"), PLAIN("Plain"), FIELDS("White fields"), HILLS("Hills"), RUIN("Ruin"), SKY("Sky"), SUNKEN("Water City"), HALL("Lived-In Halls"), GARDEN("Greenery"), BEACH("Beach");
    /** Whether it is put together from painted pictures, by [Collage]. */
    val built get() = this == SUNKEN || this == HALL || this == GARDEN
    /** Whether it has colors of its own, which come first. */
    val colored get() = built || this == BEACH
    companion object { /** In the order they are offered. */ val shown get() = listOf(BEACH, SUNKEN, HALL, GARDEN, LAGOON, ISLES, CITY, STREET, PLAIN, FIELDS, HILLS, RUIN, SKY) } }

/** Colors of light, air and things at some hour and in some weather. [bloom]: of the blossoms, [sand]: of the beach, [shoal]: of shallow water. */
enum class Mood(val label: String, val skyTop: Int, val skyLow: Int, val fog: Int, val lit: Int, val lit2: Int, val shade: Int, val shade2: Int, val dark: Int,
                val grass: Int, val grass2: Int, val grassShade: Int, val leaf: Int, val leafShade: Int, val water: Int, val cloud: Int, val cloudMid: Int, val cloudShade: Int, val bloom: Int, val sand: Int, val shoal: Int) {
    AQUA("Aqua", 0x1F8EC1, 0xC9F3F1, 0x9FE0E6, 0xF6FEFC, 0xC4E9EB, 0x5F9FB2, 0x3E7F98, 0x14485C, 0xC9F26C, 0x7EDB72, 0x0E6463, 0x9DE870, 0x126666, 0x0F93AE, 0xFBFFFF, 0xCBF0F4, 0x7CC8DC, 0xFF6F7D, 0xFFF4DC, 0x7CEBDF),
    NOON("Noon", 0x2F5698, 0x86B4DC, 0xA9C9E2, 0xF1F8FB, 0xBCD0E0, 0x5C7A9C, 0x426080, 0x263A52, 0xC2E070, 0x8DBB5C, 0x1F5254, 0xA6CE70, 0x265654, 0x2F6E8C, 0xF7FAFC, 0xC7D5E8, 0x93A9CB, 0xF2707A, 0xFBF0DC, 0x7FCFDA),
    BRIGHT("Bright", 0x3F7F97, 0x8AD0DA, 0x8FCBD8, 0xF6FAF7, 0xDCEAEA, 0x6D9BB0, 0x4A7C95, 0x27505F, 0xB8E96B, 0x93DB62, 0x1B6460, 0xABE566, 0x25605F, 0x2F8C98, 0xF7FCFD, 0xC9EEF6, 0x7FC4DD, 0xFF7A6B, 0xFFF6E2, 0x86E6DE),
    HAZE("Haze", 0x93B4C2, 0xEFF7F7, 0xC2DBE1, 0xF6FCFA, 0xC3D2D7, 0x7A97A4, 0x5F7C8A, 0x2F4650, 0xDDE79C, 0xA5C07A, 0x24484B, 0xB4CF8A, 0x345854, 0x4C7E88, 0xF4F9F9, 0xCBDCE2, 0x9FB9C4, 0xE58186, 0xF6EEDD, 0xA6DAD8),
    LUSH("Lush", 0x6DB9BE, 0xEFFAF3, 0xB6E0DA, 0xF3F9EE, 0xC5D8CE, 0x708F92, 0x527074, 0x22403F, 0xDDF089, 0x94CC62, 0x1F504A, 0xC4E67C, 0x265C4C, 0x3F8084, 0xF6FAF6, 0xD0E0DA, 0xA0BCBA, 0xFF7F87, 0xF8F0DA, 0x9CE0CF),
    EVENING("Evening", 0x2C6C9C, 0xFFCBA4, 0xE0BDB6, 0xFFE8CC, 0xF0C2AA, 0x6186A0, 0x446A8A, 0x1B3A52, 0xF2DA7C, 0xA9C264, 0x15535E, 0xD6DA70, 0x1B5A60, 0x2F86A0, 0xFFF0DC, 0xF7BDA8, 0x9790B2, 0xFF6C6C, 0xFFE3C2, 0x8FD3C8),
    STORM("Storm", 0x5F7F8A, 0xD6E3E4, 0xACC4C8, 0xDCE8E2, 0xA5BAB6, 0x5E797F, 0x40585E, 0x18292E, 0x9DBF6A, 0x68965A, 0x1A3A37, 0x8FB664, 0x204238, 0x3C626A, 0xE6EDEE, 0xB5C6CA, 0x788F98, 0xD9707C, 0xDDDCCB, 0x86BDB8),
    /** Whatever suits the place best; where it has no colors of its own, those of [AQUA]. */
    OWN("As painted", 0x1F8EC1, 0xC9F3F1, 0x9FE0E6, 0xF6FEFC, 0xC4E9EB, 0x5F9FB2, 0x3E7F98, 0x14485C, 0xC9F26C, 0x7EDB72, 0x0E6463, 0x9DE870, 0x126666, 0x0F93AE, 0xFBFFFF, 0xCBF0F4, 0x7CC8DC, 0xFF6F7D, 0xFFF4DC, 0x7CEBDF);
    companion object { /** In the order they are offered. */ val shown get() = listOf(OWN) + entries.filter { it != OWN } }
}

/** Kinds of clouds; the first leaves it to the weather. */
enum class Skies(val label: String) { WEATHER("By weather"), TOWERS("Towers"), HEAPS("Heaps"), BANKS("Banks"), FLECKS("Flecks"), STREAKS("Streaks") }

/** Everything one can choose about a scenery. */
class Spec(var place: Place = Place.LAGOON, var mood: Mood = Mood.OWN, var seed: Int = 1) {
    /** 0..1: how ruined the buildings are, how overgrown, how thick the air. */
    var decay = .5f; var growth = .5f; var fog = .5f
    /** 0..1: how far away the fog begins, how high it lies (.5 as is usual for the place), how much mist drifts between things, and how much the sunbeams show. */
    var start = .15f; var lie = .5f; var mist = .4f; var beams = .35f
    /** 0..1: how much cloud there is. */
    var clouds = .5f; var skies = Skies.WEATHER
    /** Where the light comes from, -1 left .. 1 right. */
    var sun = -.55f
    /** Looking around, in degrees, and going closer. */
    var turn = 0f; var rise = 0f; var tilt = 0f; var near = 1f
    /** Lived-In Halls: whether one stands in a hall that has been built, instead of looking at a picture; how many meters one has gone ahead, and how much higher one stands. */
    var deep = false; var ahead = 0f; var lift = 0f
    /** Places made of pictures: whether these go on beyond their edges as their own mirror image. Else one never looks past an edge. */
    var tile = false
    /** -1..1: how high the sun stands, compared with what is usual for the place. 0..1: how much bright things shine beyond their edges, and how much walls shine. */
    var high = 0f; var glow = .5f; var gloss = .35f
    /** One color for each [Part], or 0 where it stays as it is; and -1..1 for everything together: colder or warmer, paler or richer, darker or brighter, softer or harder. */
    val paint = IntArray(Part.entries.size); var warm = 0f; var vivid = 0f; var light = 0f; var contrast = 0f
    /** Air and plants as they are painted in the pictures a place is made of. */
    fun calm() { val d = Spec(); decay = d.decay; growth = d.growth; fog = d.fog; start = d.start; lie = d.lie; mist = d.mist; beams = d.beams; clouds = d.clouds; skies = d.skies; high = 0f; glow = d.glow; gloss = d.gloss; sun = d.sun }
    /** Back to the colors of the mood. */
    fun plain() { paint.fill(0); warm = 0f; vivid = 0f; light = 0f; contrast = 0f }
    val painted get() = warm != 0f || vivid != 0f || light != 0f || contrast != 0f || paint.any { it != 0 }
    fun copy() = Spec(place, mood, seed).also { paint.copyInto(it.paint); it.warm = warm; it.vivid = vivid; it.light = light; it.contrast = contrast; it.high = high; it.glow = glow; it.gloss = gloss; it.decay = decay; it.growth = growth; it.fog = fog; it.clouds = clouds; it.sun = sun; it.turn = turn; it.rise = rise; it.tilt = tilt; it.near = near; it.deep = deep; it.ahead = ahead; it.lift = lift; it.tile = tile; it.start = start; it.lie = lie; it.mist = mist; it.beams = beams; it.skies = skies }

    /** Another one of the same kind. The halls are shown as they were painted, or one stands in one that has been built; both are equally likely. */
    fun other(q: Random) { seed = q.nextInt(100000); walk(q) }
    private fun walk(q: Random) {
        if (place != Place.HALL) { if (deep) { turn = 0f; rise = 0f; near = 1f }; deep = false; ahead = 0f; lift = 0f; return }
        deep = q.nextBoolean(); tilt = 0f; ahead = 0f; lift = 0f; if (!deep) { turn = 0f; rise = 0f; near = 1f + .2f * q.nextFloat(); return }
        turn = if (q.nextFloat() < .2f) q.nextFloat() * 360 - 180 else q.nextFloat() * 50 - 25; ahead = q.nextFloat() * 34 - 10; if (q.nextFloat() < .4f) { lift = 6f * q.nextFloat(); rise = -1.4f * lift * q.nextFloat() } else rise = 8f * q.nextFloat() - 2; near = 1f + .15f * q.nextFloat()
    }

    /** Shuffles everything, but only so far that it still looks like somewhere one would want to be. */
    fun surprise(q: Random) {
        fun f(a: Float, b: Float) = a + (b - a) * q.nextFloat()
        val old = mood; val all = listOf(Place.BEACH, Place.BEACH, Place.BEACH, Place.LAGOON, Place.LAGOON, Place.ISLES, Place.ISLES, Place.CITY, Place.SUNKEN, Place.SUNKEN, Place.HALL, Place.HALL, Place.GARDEN, Place.GARDEN, Place.STREET, Place.STREET, Place.PLAIN, Place.FIELDS, Place.FIELDS, Place.HILLS).filter { it != place }; place = all[q.nextInt(all.size)]
        val light = listOf(Mood.AQUA, Mood.AQUA, Mood.AQUA, Mood.BRIGHT, Mood.BRIGHT, Mood.NOON, Mood.LUSH, Mood.LUSH, Mood.EVENING, Mood.EVENING, Mood.HAZE, Mood.STORM).filter { it != mood }; mood = light[q.nextInt(light.size)]; if (place.colored && old != Mood.OWN && q.nextFloat() < .65f) mood = Mood.OWN
        seed = q.nextInt(1000000); decay = f(.2f, .95f); growth = f(.3f, .95f); fog = f(.25f, .72f); start = f(0f, .4f); lie = f(.3f, .7f); mist = f(.15f, .85f); beams = f(.1f, .75f); clouds = f(.3f, .95f); skies = Skies.entries[q.nextInt(Skies.entries.size)]
        sun = f(.3f, .8f) * (if (q.nextBoolean()) 1 else -1); turn = f(-9f, 9f); rise = f(-3f, 5f); tilt = if (q.nextFloat() < .6f) 0f else f(-7f, 7f); near = f(.85f, 1.35f); gloss = f(.1f, .8f); if (place.colored) { near = f(1f, 1.3f); rise *= .4f; turn *= .5f; fog = f(.4f, .7f); beams = f(.2f, .7f) }; if (place == Place.BEACH) { tilt = 0f; near = f(.95f, 1.12f); beams = f(0f, .5f); fog = f(.35f, .6f); mist = f(.2f, .5f); clouds = f(.4f, .9f); growth = f(.35f, .8f) }; walk(q)
    }
}

/** One finished layer: color and cover, not yet mixed. [clip]: held by the layer before it. */
class Plate(val name: String, val px: IntArray, val clip: Boolean = false)

/**
 * A made-up place, built from boxes that have been weathered cell by cell, with ground, water, plants, clouds and air.
 * [w] x [h] pixels are looked at from inside it. Everything follows from [spec]: the same numbers give the same place.
 */
class Scenery(val spec: Spec, val w: Int, val h: Int, private val fine: Boolean = true) {
    private val m = Palette.of(spec); private val rnd = Random(spec.seed * 7919L + spec.place.ordinal * 104729L)
    private fun r(a: Float, b: Float) = a + (b - a) * rnd.nextFloat()
    private fun pick(p: Float) = rnd.nextFloat() < p

    // ---------------------------------------------------------------- the eye
    private var ex = 0f; private var ey = 3f; private var ez = 0f
    private val rx: Float; private val ry: Float; private val rz: Float      // right
    private val ux: Float; private val uy: Float; private val uz: Float      // up
    private val fx: Float; private val fy: Float; private val fz: Float      // ahead
    val focal: Float
    /** Places that are built and painted in another way. */
    private val stage = if (spec.place.built) Collage(spec, w, h, fine) else null
    private val beach = if (spec.place == Place.BEACH) Beach(spec, w, h, fine) else null
    /** Towards the sun. */
    private val lx: Float; private val ly: Float; private val lz: Float
    /** The shorter side decides how large things get, so that a tall picture shows more height and a wide one more land. */
    private val unit = min(w, h) / 1000f

    private val blocks = ArrayList<Block>(); private val peaks = ArrayList<Peak>(); private val flora = ArrayList<() -> Unit>()
    private var ground = GRASS; private var hills = 0f; private var paved = false
    /** How far the fog lets one see, and how high it lies. */
    private var sight = 400f; private var fogTop = 45f
    /** Size of the patches of light that clouds leave on the ground; 0 for none. */
    private var patches = 0f; private var patchShare = .5f; private var frame = 0f; private var coast = 0f

    init {
        val p = if (stage != null || beach != null) floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f) else plan()
        val yaw = Math.toRadians((p[0] + spec.turn).toDouble()).toFloat(); val pitch = Math.toRadians((p[1] + spec.rise).toDouble().coerceIn(-80.0, 80.0)).toFloat(); val roll = Math.toRadians((p[2] + spec.tilt).toDouble()).toFloat()
        focal = p[3] * min(w, h).toFloat() * spec.near.pow(.5f)
        fx = sin(yaw) * cos(pitch); fy = sin(pitch); fz = cos(yaw) * cos(pitch)
        val ax = cos(yaw); val az = -sin(yaw)                                       // level right
        val bx = -sin(yaw) * sin(pitch); val by = cos(pitch); val bz = -cos(yaw) * sin(pitch)
        val c = cos(roll); val s = sin(roll)
        rx = ax * c + bx * s; ry = by * s; rz = az * c + bz * s; ux = bx * c - ax * s; uy = by * c; uz = bz * c - az * s
        // going closer moves the eye, too, but never into anything
        val go = (spec.near.pow(.5f) - 1f) * p[4]; ex += sin(yaw) * go; ez += cos(yaw) * go
        val a = p[0] * PI.toFloat() / 180 + spec.sun * 1.75f; val e = (p[5] + spec.high * .62f).coerceIn(.06f, 1.48f); lx = sin(a) * cos(e); ly = sin(e); lz = cos(a) * cos(e) * p[6]
    }

    // ---------------------------------------------------------------- places

    /** Sets everything up. Returns yaw, pitch, roll, focal length, how far one may walk, height of the sun, and 1 if it stands ahead or -1 behind. */
    private fun plan(): FloatArray = when (spec.place) {
        Place.RUIN -> {
            ey = 24f; ground = NONE; sight = 900f; fogTop = 60f
            tower(0f, 170f, r(34f, 58f), r(80f, 135f), r(16f, 24f), r(-38f, 38f), r(-5f, 5f), r(-4f, 4f), 2, rnd.nextInt(5)); floatArrayOf(0f, 9f, 0f, 1.25f, 90f, .72f, -1f)
        }
        Place.PLAIN -> {
            ey = 2.6f; sight = 330f; fogTop = 55f; patches = 70f; patchShare = .62f; frame = 11f
            val side = if (pick(.5f)) 1 else -1
            // one giant that fills the sky, leaning, and another behind it
            tower(side * r(38f, 62f), r(175f, 215f), r(150f, 190f), r(170f, 215f), r(26f, 36f), side * r(-34f, -16f), side * r(9f, 19f), r(-9f, 3f), 1, 1 + rnd.nextInt(2), 8f)
            tower(-side * r(75f, 120f), r(250f, 330f), r(95f, 140f), r(150f, 230f), r(26f, 34f), side * r(10f, 34f), -side * r(4f, 15f), 0f, 0, rnd.nextInt(5), 8f)
            if (pick(.6f)) tower(side * r(190f, 260f), r(300f, 380f), r(80f, 110f), r(160f, 260f), 30f, r(-20f, 20f), r(-8f, 8f), 0f, 0, 1, 8f)
            rubble(14, 26f, 120f); meadow(1f)
            for (i in 0 until 3) { val x = side * r(-34f, 30f); val z = r(42f, 100f); if (abs(x) > 5f) flora.add { if (i == 0) tree(x, 0f, z, r(5f, 11f), 2) else palm(x, 0f, z, r(7f, 13f), 2) } }
            for (i in 0 until 5) pole(-side * (15f + i * 11f), 38f + i * 26f, r(6f, 8.5f), r(-14f, 14f))
            floatArrayOf(0f, 9.5f, r(-3f, 3f), .92f, 26f, .62f, -1f)
        }
        Place.LAGOON -> {
            ey = 3.4f; ground = LAGOON; sight = 520f; fogTop = 46f; val side = if (pick(.5f)) 1 else -1; coast = side.toFloat()
            // the giants stand in deeper water behind the reef
            tower(-side * r(44f, 66f), r(190f, 230f), r(64f, 92f), r(120f, 165f), r(26f, 32f), -side * r(12f, 34f), -side * r(5f, 15f), r(-5f, 3f), 1, rnd.nextInt(5), 6f)
            tower(side * r(70f, 105f), r(250f, 320f), r(52f, 78f), r(105f, 160f), 26f, side * r(8f, 34f), side * r(-6f, 6f), 0f, 0, rnd.nextInt(5), 5f); tower(-side * r(150f, 210f), r(330f, 420f), r(60f, 90f), r(110f, 170f), 28f, r(-34f, 34f), r(-6f, 6f), 0f, 0, rnd.nextInt(5), 5f)
            if (pick(.7f)) tower(side * r(2f, 26f), r(420f, 560f), r(40f, 60f), r(120f, 190f), 26f, r(-30f, 30f), r(-5f, 5f), 0f, 0, rnd.nextInt(5))
            if (pick(.55f)) { peaks.add(Peak(side * r(60f, 260f), r(620f, 820f), r(150f, 230f), r(110f, 230f), r(.1f, .7f), 0)); forest(peaks.last()) }
            slab(-side * r(16f, 26f), -2.2f, r(58f, 84f), r(8f, 13f), r(5f, 8f), r(4f, 7f), side * r(8f, 38f), side * r(-16f, 16f), r(-6f, 6f), 2, GRASS); rubble(12, 16f, 90f)
            isle(70, 3.4f, 120f, 1f); lilies(300); meadow(.9f)
            // one palm so close that its crown hangs into the picture
            val px = side * r(6.2f, 8f); flora.add { palm(px, .3f, 11.5f, r(8.2f, 9.6f), 2, -side * .30f) }
            floatArrayOf(0f, 8.5f, r(-2f, 2f), .84f, 18f, .82f, -1f)
        }
        Place.ISLES -> {
            ey = 5f; ground = LAGOON; sight = 780f; fogTop = 70f; val side = if (pick(.5f)) 1 else -1; coast = side.toFloat()
            // a great one that takes up half the sky, others behind it, and needles of rock closer by
            peaks.add(Peak(-side * r(60f, 120f), r(420f, 520f), r(150f, 200f), r(190f, 290f), r(.1f, .45f), 0)); peaks.add(Peak(side * r(170f, 260f), r(560f, 720f), r(150f, 210f), r(150f, 260f), r(.2f, .8f), 0)); if (pick(.7f)) peaks.add(Peak(-side * r(330f, 430f), r(620f, 820f), r(140f, 200f), r(130f, 230f), r(.2f, .8f), 0))
            for (i in 0 until 3) { val z = r(170f, 330f); peaks.add(Peak((if (i == 0) side else -side) * r(.08f, .42f) * z, z, r(15f, 32f), r(40f, 92f), 1f, 1)) }; if (pick(.6f)) peaks.add(Peak(-side * r(20f, 30f), r(82f, 110f), r(8f, 13f), r(17f, 30f), 1f, 2))
            if (pick(.65f)) tower(side * r(26f, 60f), r(250f, 330f), r(34f, 52f), r(66f, 110f), 22f, r(-30f, 30f), r(-11f, 11f), r(-4f, 4f), 1, rnd.nextInt(5), 5f); if (pick(.5f)) tower(-side * r(90f, 150f), r(330f, 390f), r(30f, 44f), r(60f, 100f), 22f, r(-30f, 30f), r(-9f, 9f), 0f, 1, rnd.nextInt(5), 5f)
            for (p in peaks) forest(p); isle(60, 3.4f, 110f, 1f); meadow(.9f); if (pick(.6f)) { val px = side * r(6.4f, 8.4f); flora.add { palm(px, .3f, 12f, r(8f, 9.6f), 2, -side * .28f) } }
            floatArrayOf(0f, 10f, r(-2f, 2f), .86f, 20f, .78f, -1f)
        }
        Place.CITY -> {
            ey = 5.5f; ground = WATER; sight = 420f; fogTop = 40f; val side = if (pick(.5f)) 1 else -1
            tower(side * r(52f, 60f), r(76f, 92f), r(34f, 44f), r(88f, 112f), 24f, side * r(-28f, -14f), side * r(2f, 6f), r(-2f, 3f), 2, 1)
            tower(side * r(48f, 66f), r(140f, 170f), r(40f, 54f), r(92f, 125f), 22f, side * r(-24f, -8f), side * r(-3f, 5f), 0f, 1, rnd.nextInt(5))
            tower(-side * r(42f, 54f), r(150f, 190f), r(38f, 52f), r(76f, 108f), 24f, side * r(20f, 38f), -side * r(2f, 9f), r(-3f, 3f), 1, rnd.nextInt(5))
            tower(-side * r(120f, 150f), r(250f, 310f), r(50f, 80f), r(110f, 160f), 26f, side * r(8f, 30f), r(-3f, 3f), 0f, 0, rnd.nextInt(5))
            tower(side * r(0f, 24f), r(330f, 430f), r(40f, 60f), r(90f, 140f), 26f, r(-30f, 30f), r(-3f, 3f), 0f, 0, rnd.nextInt(5))
            for (i in 0 until 4) tower(r(-300f, 300f), r(430f, 620f), r(40f, 70f), r(70f, 160f), 28f, r(-40f, 40f), r(-4f, 4f), 0f, 0, rnd.nextInt(5))
            // a quay close by, green on top
            slab(-side * 21f, -2.6f, 27f, 17f, 4f, 7.5f, side * r(4f, 13f), 0f, 0f, 2, GRASS); for (i in 0 until 5) { val x = -side * r(10f, 34f); val z = r(24f, 31f); flora.add { bush(x, 1.4f, z, r(.5f, 1.3f), r(.4f, 1f), 2) } }
            val tx = -side * r(15f, 19f); flora.add { palm(tx, 1.4f, 27f, r(8f, 11f), 2, side * .22f); palm(tx - side * 4f, 1.4f, 29f, r(6f, 9f), 2); banana(tx + side * 2f, 1.4f, 25.5f, 2.2f, 2); broad(tx + side * 4f, 1.4f, 24.5f, 1f, 2); blossoms(tx + side * 5f, 1.4f, 25f, .8f, 2) }; lilies(2600); rubble(6, 34f, 100f)
            floatArrayOf(0f, 11.5f, 0f, .86f, 20f, .8f, -1f)
        }
        Place.STREET -> {
            ey = 2.2f; ground = GRASS; paved = true; sight = 250f; fogTop = 70f; patches = 21f; patchShare = .66f; frame = 5.5f
            for (s in intArrayOf(-1, 1)) for (i in 0 until 4) { val z = 30f + i * r(40f, 48f); tower(s * r(27f, 33f), z, r(34f, 42f), r(66f, 118f), 24f, s * (90f + r(-9f, 9f)) - 90f * (1 - s), s * r(-1f, 8f), r(-4f, 4f), if (i < 2) 2 else 1, rnd.nextInt(5)) }
            tower(r(-12f, 12f), 250f, 60f, r(130f, 170f), 26f, r(-14f, 14f), r(-5f, 5f), 0f, 0, 1); tower(r(-60f, 60f), 340f, 70f, r(150f, 220f), 26f, r(-14f, 14f), r(-5f, 5f), 0f, 0, 0)
            rubble(26, 12f, 90f); for (s in intArrayOf(-1, 1)) for (i in 0 until 4) { val z = 17f + i * r(17f, 26f); val x = s * r(10.5f, 15f); val t = r(9f, 16f); flora.add { tree(x, 0f, z, t, if (z < 75f) 2 else 1) } }
            for (i in 0 until 4) { val x = r(7f, 13f) * (if (i % 2 == 0) 1 else -1); val z = r(12f, 46f); flora.add { palm(x, 0f, z, r(4f, 8f), 2) } }
            for (i in 0 until 34) { val x = r(3.6f, 14f) * (if (pick(.5f)) 1 else -1); val z = r(7f, 80f); val b = r(.5f, 1.7f); flora.add { when (i % 5) { 0 -> fern(x, 0f, z, b * 1.1f, 2); 1 -> broad(x, 0f, z, b * .9f, 2); 2 -> banana(x, 0f, z, b * 1.6f + .8f, 2); else -> { bush(x, 0f, z, b, b * .8f, 2); if (i % 2 == 0) blossoms(x, 0f, z, b, 2) } } } }
            meadow(.8f); floatArrayOf(0f, 13f, 0f, .74f, 14f, 1.0f, -1f)
        }
        Place.FIELDS -> {
            ey = r(9f, 15f); sight = 460f; fogTop = r(16f, 30f); ground = NONE; val side = if (pick(.5f)) 1 else -1; val all = r(6f, 22f) * side
            fun white(x: Float, y: Float, z: Float, a: Float, high: Float, b: Float, yaw: Float, lean: Float, g: Int) { slab(x, y, z, a, high, b, yaw, lean, 0f, g, STONE); blocks.last().clean = true }
            fun lawn(x: Float, y: Float, z: Float, a: Float, b: Float, thick: Float, yaw: Float, g: Int) { slab(x, y - thick, z, a, thick, b, yaw, 0f, 0f, g, GRASS); blocks.last().clean = true }
            // lawns in steps, near ones low so that one looks over them
            val rows = 6; var z = r(20f, 26f)
            for (i in 0 until rows) { val s = if (i % 2 == 0) -side else side; val y = if (i == 0) r(3.5f, 6.5f) else r(-3f, 7.5f) + i * .5f; val a = r(15f, 27f) * (1 + i * .55f); val x = s * (a * r(.25f, .75f)); lawn(x, y, z + a * .25f, a, a * r(.35f, .7f), if (pick(.4f)) r(2f, 5f) else r(14f, 30f), all + r(-3f, 3f), if (i < 3) 2 else if (i < 5) 1 else 0)
                // on some of them stands a wall, thin and very large, and its shadow falls over the grass
                if (i > 0 || pick(.4f)) { val high = r(8f, 17f) * (1 + i * .45f); val long = a * r(.3f, .85f); if (pick(.72f)) white(x + s * r(-.3f, .5f) * a, y - 1f, z + a * r(.3f, .65f), long, high, r(.5f, 1.2f), all + (if (pick(.25f)) 90f else 0f) + r(-4f, 4f), if (pick(.25f)) r(-7f, 7f) else 0f, if (i < 2) 2 else if (i < 4) 1 else 0) }
                z *= r(1.42f, 1.68f) }
            lawn(0f, -4f, 420f, 420f, 150f, 20f, 0f, 0); lawn(0f, -r(11f, 16f), 110f, 190f, 104f, 9f, all * .5f, 1)
            // what is left of something immense: pillars without an end, beams across the sky
            for (i in 0 until 3 + rnd.nextInt(4)) { val d = r(55f, 260f); val t = d * r(.035f, .07f); white((if (i % 2 == 0) -side else side) * d * r(.08f, .62f), -30f, d, t, 30f + d * 1.9f, t * r(.7f, 1.3f), r(0f, 60f), r(-10f, 10f), if (d < 90f) 1 else 0) }
            for (i in 0 until rnd.nextInt(3)) { val d = r(60f, 150f); white(side * r(-20f, 20f), d * r(.38f, .62f), d, d * 1.4f, d * r(.05f, .10f), d * .06f, all + r(-24f, 24f), r(-9f, 9f), 1) }
            // small red marks, so that one sees how large all of it is
            for (i in 0 until 4) { val b = blocks.filter { it.top == GRASS && it.group > 0 }.let { it[rnd.nextInt(it.size)] }; val u = r(-.7f, .7f) * b.hx; val v = r(-.6f, .3f) * b.hz; val x = b.cx + b.a[0] * u + b.a[6] * v; val y = b.cy + b.hy; val q = b.cz + b.a[2] * u + b.a[8] * v; val t = r(1.6f, 2.8f); flora.add { stick(x, y - .1f, q, x, y + t, q, .07f, mix(m.bloom, m.shade2, .45f), m.bloom, b.group); stick(x - .3f, y + t, q, x + .3f, y + t, q, .16f, mix(m.bloom, m.dark, .5f), m.bloom, b.group) } }
            for (i in 0 until 10) { val x = side * r(7f, 44f); val q = r(20f, 42f); val t = r(3f, 5.6f); flora.add { bush(x, -9f + (q - 20f) * .2f, q, t, t * .95f, 2) } }; val px = -side * r(9f, 13f); if (pick(.5f)) flora.add { palm(px, r(1f, 2f), 24f, 9f, 2) }
            meadow(1.1f); floatArrayOf(0f, r(-4f, 3f), side * r(-7f, 8f), .92f, 8f, r(.42f, .72f), -1f)
        }
        Place.HILLS -> {
            ey = 9f; hills = 1f; sight = 300f; fogTop = 34f; patches = 66f; patchShare = .52f; frame = 9f; val side = if (pick(.5f)) 1 else -1
            tower(side * r(70f, 105f), r(170f, 215f), r(66f, 90f), r(80f, 125f), 26f, side * r(-34f, -12f), side * r(5f, 16f), r(-6f, 5f), 1, rnd.nextInt(5), 14f); if (pick(.7f)) tower(-side * r(120f, 190f), r(330f, 420f), r(80f, 120f), r(150f, 210f), 30f, side * r(6f, 30f), r(-7f, 7f), 0f, 0, 1, 20f)
            for (i in 0 until 7) { val x = -side * (14f + i * 9f); val z = 40f + i * 21f; pole(x, z, 8f, r(-12f, 12f)) }
            for (i in 0 until 9) { val x = r(-60f, 60f); val z = r(30f, 130f); flora.add { if (it(x, z) > .7f) tree(x, hill(x, z), z, r(4f, 9f), 2) else if (it(x, z) > .35f) palm(x, hill(x, z), z, r(6f, 11f), 2) else bush(x, hill(x, z), z, r(.8f, 2f), r(.6f, 1.6f), 2) } }
            meadow(1.2f); floatArrayOf(0f, 4f, 0f, .92f, 22f, .6f, -1f)
        }
        Place.SUNKEN, Place.HALL, Place.GARDEN, Place.BEACH -> error("built elsewhere")
        Place.SKY -> { ground = NONE; ey = 0f; sight = 1e9f; floatArrayOf(0f, 17f, 0f, .95f, 0f, .75f, -1f) }
    }
    private fun it(x: Float, z: Float) = Fields.at(x.toInt(), z.toInt(), spec.seed)

    /** A building of many floors that has seen better days. [x], [z]: where it stands. [group]: 0 far, 1 between, 2 near. */
    private fun tower(x: Float, z: Float, wide: Float, high: Float, deep: Float, yaw: Float, lean: Float, nod: Float, group: Int, look: Int, sunk: Float = 3f) {
        val floor = r(2.9f, 3.5f); val bay = r(3.4f, 5.6f); val nx = max(2, (wide / bay).roundToInt()); val ny = max(3, (high / floor).roundToInt()); val nz = max(2, (deep / 6f).roundToInt())
        blocks.add(Block(x, high / 2 - sunk, z, wide / 2, high / 2, deep / 2, yaw, lean, nod, group, STONE, look, nx, ny, nz, rnd.nextInt(9999)).apply { ruin(spec.decay) })
        // stairs and lifts stand out at the side, and things on the roof
        val b = blocks.last()
        if (pick(.75f)) { val s = if (pick(.5f)) 1 else -1; val t = high * r(.96f, 1.07f); blocks.add(b.beside(s * wide * r(.24f, .5f), (t - high) / 2, -deep / 2 - 1.4f, r(3f, 4.6f), t / 2, 2.4f, 4, spec.decay, rnd.nextInt(9999))) }
        for (i in 0 until 3) if (pick(.6f)) { val t = r(2f, 5f); blocks.add(b.beside(r(-.38f, .38f) * wide, high / 2 + t, r(-.2f, .2f) * deep, r(2.4f, 6f), t, r(2f, 4f), 4, 0f, rnd.nextInt(9999))) }
    }

    private fun slab(x: Float, y: Float, z: Float, wide: Float, high: Float, deep: Float, yaw: Float, lean: Float, nod: Float, group: Int, top: Int) { blocks.add(Block(x, y + high / 2, z, wide, high / 2, deep, yaw, lean, nod, group, top, 4, 0, 0, 0, rnd.nextInt(9999))) }
    private fun rubble(n: Int, near: Float, far: Float) { for (i in 0 until n) { val z = r(near, far); val x = r(-.7f, .7f) * z; val s = r(.5f, 1.6f) * (.6f + z / 60f); if (z < 20f && abs(x) < 4f) continue; val a = s * r(.8f, 2.4f); val b = s * r(.35f, .9f); val c = s * r(.6f, 1.5f); blocks.add(Block(x, hill(x, z) + s * .15f, z, a, b, c, r(0f, 90f), r(-26f, 26f), r(-18f, 18f), if (z > 70f) 1 else 2, STONE, PLAIN, 9, max(3, (b / a * 10).toInt()), 7, rnd.nextInt(9999)).apply { ruin(.75f) }) } }
    private fun pole(x: Float, z: Float, high: Float, lean: Float) { val t = tan(Math.toRadians(lean.toDouble())).toFloat(); flora.add { val y = hill(x, z); stick(x, y - .3f, z, x + t * high, y + high, z, .17f, m.dark, m.shade2, 2) } }
    private fun meadow(much: Float) { flora.add { blades(much) } }

    // ---------------------------------------------------------------- the ground

    /** Height of the land. */
    private fun hill(x: Float, z: Float): Float {
        if (hills == 0f) return 0f
        val a = Fields.fbm(x / 130f + 3f, z / 150f + 7f, spec.seed, 3) - .5f; val v = (1 - Fields.step(0f, 46f, hypot(x, z - 4f))); val b = (Fields.noise(x / 21f, z / 21f, spec.seed + 5) - .5f) * 2.2f
        return hills * ((a * 92f + Fields.step(120f, 420f, z) * 26f + b) * (1 - v) + (ey - 11.5f) * v)
    }

    /** How far a spot of the lagoon rises out of the water: above 0 is beach, above .1 things grow. One stands on the shore of a long isle. */
    private fun shore(x: Float, z: Float): Float {
        val n = (Fields.fbm(x / 34f + 5, z / 30f, spec.seed + 51, 4) - .5f) * .9f * (.3f + .7f * Fields.step(12f, 50f, z)) + (Fields.noise(x / 5f, z / 7f, spec.seed + 52) - .5f) * .05f
        val home = 1 - Fields.step(2f, 23f, abs(x * coast - 13f - z * .17f + (Fields.noise(z / 15f, 3f, spec.seed) - .5f) * 9f)); return n - .17f + home * .42f * (1 - Fields.step(60f, 130f, z)) }

    /** Palms, broad leaves and flowers wherever the lagoon lets them grow. */
    private fun isle(n: Int, near: Float, far: Float, much: Float) { flora.add { for (i in 0 until n * 5) { val z = near * exp(rnd.nextFloat() * ln(far / near)); val x = r(-.75f, .75f) * z * w / min(w, h) + (if (z < 20f) coast * 5f else 0f); val g = shore(x, z); val q = rnd.nextFloat(); val s = rnd.nextFloat(); if (g < .10f || hypot(x, z) < 6.5f || (z < 24f && x * coast < 1.2f + z * .26f * min(1f, w.toFloat() / h))) continue; if (rnd.nextFloat() > spec.growth * .9f + .2f) continue
        val y = min(.5f, g); val group = if (z > 95f) 1 else 2; if (q < .24f && z > 14f) palm(x, y, z, 6f + s * 8f, group) else if (q < .38f) banana(x, y, z, 1.6f + s * 2f, group) else if (q < .60f) broad(x, y, z, .8f + s * 1.0f, group) else if (q < .74f) fern(x, y, z, .7f + s, group) else if (q < .82f && z > 24f) tree(x, y, z, 5f + s * 6f, group) else { bush(x, y, z, .7f + s * 1.5f, .6f + s * 1.1f, group); blossoms(x, y, z, .7f + s * 1.5f, group) } } } }

    /** One weathered box. It turns by [yaw], leans sideways and nods forward, in degrees. */
    private inner class Block(val cx: Float, val cy: Float, val cz: Float, val hx: Float, val hy: Float, val hz: Float, val yaw: Float, val lean: Float, val nod: Float, val group: Int, val top: Int, val look: Int, val nx: Int, val ny: Int, val nz: Int, val seed: Int) {
        val a = FloatArray(9)          // its own right, up and depth in the world
        val cells = if (nx > 0) ByteArray(nx * ny * nz) { 1 } else null
        val sx = if (nx > 0) 2 * hx / nx else 1f; val sy = if (nx > 0) 2 * hy / ny else 1f; val sz = if (nx > 0) 2 * hz / nz else 1f
        val reach = sqrt(hx * hx + hy * hy + hz * hz)
        /** How many texels of weathering there are to a meter: huge walls have huge scraps. */
        val scale = if (hy < 8f) 4.2f else 2.4f / (hy / 22f).coerceIn(.5f, 1.9f)
        /** Nothing grows on it, and hardly anything has come off. */
        var clean = false
        /** Every so many bays there is a strip of stairs. */
        val strip = 6 + seed % 6
        var l0 = 0f; var l1 = 0f; var l2 = 0f     // the sun as the box sees it

        init {
            val y = Math.toRadians(yaw.toDouble()); val l = Math.toRadians(lean.toDouble()); val n = Math.toRadians(nod.toDouble())
            val c = cos(y).toFloat(); val s = sin(y).toFloat(); val cl = cos(l).toFloat(); val sl = sin(l).toFloat(); val cn = cos(n).toFloat(); val sn = sin(n).toFloat()
            // first lean in its own plane, then nod, then turn
            val r0 = cl; val r1 = -sl; val u0 = sl; val u1 = cl
            fun put(i: Int, x: Float, yy: Float, z: Float) { val y1 = yy * cn - z * sn; val z1 = yy * sn + z * cn; a[i] = x * c + z1 * s; a[i + 1] = y1; a[i + 2] = -x * s + z1 * c }
            put(0, r0, r1, 0f); put(3, u0, u1, 0f); put(6, 0f, 0f, 1f)
        }

        /** Another box in the frame of this one. */
        fun beside(x: Float, y: Float, z: Float, bx: Float, by: Float, bz: Float, look: Int, decay: Float, seed: Int): Block {
            val q = Block(cx + a[0] * x + a[3] * y + a[6] * z, cy + a[1] * x + a[4] * y + a[7] * z, cz + a[2] * x + a[5] * y + a[8] * z, bx, by, bz, yaw, lean, nod, group, STONE, look, max(1, (bx / 1.7f).roundToInt()), max(2, (by * 2 / 3.2f).roundToInt()), max(1, (bz / 1.7f).roundToInt()), seed)
            if (decay > 0f) q.ruin(decay * .5f); return q
        }

        /** Takes cells out: great bites at the edges and the roof, with bare floors and columns where they end. */
        fun ruin(much: Float) {
            val c = cells ?: return; val q = Random(seed.toLong()); val n = (much * 9f).roundToInt()
            for (i in 0 until n) {
                // most of it goes where wind and water get at it first
                val at = q.nextInt(10); val bx = if (at < 5) (if (q.nextBoolean()) 0f else nx.toFloat()) else q.nextFloat() * nx; val by = if (at in 3..7) ny * (1.02f - q.nextFloat() * .1f) else ny * (.12f + .85f * q.nextFloat()); val bz = if (q.nextFloat() < .72f) 0f else q.nextFloat() * nz
                val size = (.35f + q.nextFloat().pow(2) * 1.25f) * (.45f + much); val rx = nx * .20f * size + 1f; val ry = ny * .13f * size + 1.2f; val rz = nz * (.5f + q.nextFloat() * .7f)
                for (k in 0 until nz) for (j in 0 until ny) for (o in 0 until nx) {
                    val d = sqrt(sq((o + .5f - bx) / rx) + sq((j + .5f - by) / ry) + sq((k + .5f - bz) / rz)) + (Fields.at(o + k * 31, j, seed + i) - .5f) * .55f + (Fields.noise(o * .4f + k, j * .22f, seed + i) - .5f) * .7f
                    val w = k * nx * ny + j * nx + o; if (d < .72f) c[w] = 0 else if (d < 1.02f && c[w].toInt() == 1) c[w] = 2
                }
            }
            // single flats that have fallen out
            for (w in c.indices) if (c[w].toInt() == 1 && Fields.at(w, 3, seed) < much * .05f) c[w] = 2
            // nothing hangs in the air
            for (k in 0 until nz) for (j in 1 until ny) for (o in 0 until nx) { val w = k * nx * ny + j * nx + o; if (c[w].toInt() != 0 && c[w - nx].toInt() == 0 && !(o > 0 && c[w - 1].toInt() == 1) && !(o < nx - 1 && c[w + 1].toInt() == 1) && !(k < nz - 1 && c[w + nx * ny].toInt() == 1)) c[w] = 0 }
        }

        fun light() { l0 = lx * a[0] + ly * a[1] + lz * a[2]; l1 = lx * a[3] + ly * a[4] + lz * a[5]; l2 = lx * a[6] + ly * a[7] + lz * a[8] }

        /** Whether a ray meets the box before [t.t]; if so, [t] knows where. */
        fun meets(t: Ray, ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float, shadow: Boolean): Boolean {
            val px = ox - cx; val py = oy - cy; val pz = oz - cz
            val m0 = -(px * dx + py * dy + pz * dz); val e = px * px + py * py + pz * pz - m0 * m0; if (e > reach * reach || (m0 < 0 && px * px + py * py + pz * pz > reach * reach)) return false
            val o0 = px * a[0] + py * a[1] + pz * a[2]; val o1 = px * a[3] + py * a[4] + pz * a[5]; val o2 = px * a[6] + py * a[7] + pz * a[8]
            val d0 = dx * a[0] + dy * a[1] + dz * a[2]; val d1 = dx * a[3] + dy * a[4] + dz * a[5]; val d2 = dx * a[6] + dy * a[7] + dz * a[8]
            var near = 1e-3f; var far = t.t; var axis = -1
            for (i in 0..2) {
                val o = if (i == 0) o0 else if (i == 1) o1 else o2; val d = if (i == 0) d0 else if (i == 1) d1 else d2; val hh = if (i == 0) hx else if (i == 1) hy else hz
                if (abs(d) < 1e-7f) { if (abs(o) > hh) return false; continue }
                val q = 1f / d; var u = (-hh - o) * q; var v = (hh - o) * q; if (u > v) { val x = u; u = v; v = x }
                if (u > near) { near = u; axis = i }; if (v < far) far = v; if (near > far) return false
            }
            val c = cells
            if (c == null) { if (axis < 0) return shadow; t.t = near; t.block = this; t.axis = axis; t.a0 = o0 + d0 * near; t.a1 = o1 + d1 * near; t.a2 = o2 + d2 * near; t.d0 = d0; t.d1 = d1; t.d2 = d2; t.inside = false; t.bare = false; return true }
            // from cell to cell
            val g0 = (o0 + d0 * near + hx) / sx; val g1 = (o1 + d1 * near + hy) / sy; val g2 = (o2 + d2 * near + hz) / sz
            var i = floor(g0).toInt().coerceIn(0, nx - 1); var j = floor(g1).toInt().coerceIn(0, ny - 1); var k = floor(g2).toInt().coerceIn(0, nz - 1)
            val si = if (d0 > 0) 1 else -1; val sj = if (d1 > 0) 1 else -1; val sk = if (d2 > 0) 1 else -1
            val ti = if (abs(d0) < 1e-7f) 1e30f else sx / abs(d0); val tj = if (abs(d1) < 1e-7f) 1e30f else sy / abs(d1); val tk = if (abs(d2) < 1e-7f) 1e30f else sz / abs(d2)
            var ni = if (ti > 1e29f) 1e30f else near + (if (si > 0) (i + 1 - g0) else (g0 - i)) * ti; var nj = if (tj > 1e29f) 1e30f else near + (if (sj > 0) (j + 1 - g1) else (g1 - j)) * tj; var nk = if (tk > 1e29f) 1e30f else near + (if (sk > 0) (k + 1 - g2) else (g2 - k)) * tk
            var at = near; var first = true; if (axis < 0) axis = 1
            while (true) {
                val s = c[k * nx * ny + j * nx + i].toInt()
                if (s == 1) { t.t = at; t.block = this; t.axis = axis; t.a0 = o0 + d0 * at; t.a1 = o1 + d1 * at; t.a2 = o2 + d2 * at; t.d0 = d0; t.d1 = d1; t.d2 = d2; t.i = i; t.j = j; t.k = k; t.inside = !first; t.bare = false; return true }
                val end = min(ni, min(nj, nk))
                if (s == 2) {
                    // the floor is still there, and a column or two
                    var best = min(end, far); var ax = -1
                    fun box(x0: Float, x1: Float, y0: Float, y1: Float, z0: Float, z1: Float) {
                        var u = at; var v = best; var q = axis
                        fun cut(o: Float, d: Float, lo: Float, hi: Float, n: Int) { if (abs(d) < 1e-7f) { if (o < lo || o > hi) v = -1f; return }; var p = (lo - o) / d; var r = (hi - o) / d; if (p > r) { val x = p; p = r; r = x }; if (p > u) { u = p; q = n }; if (r < v) v = r }
                        cut(o0, d0, x0, x1, 0); cut(o1, d1, y0, y1, 1); cut(o2, d2, z0, z1, 2); if (u < v && u < best) { best = u; ax = q }
                    }
                    val x0 = -hx + i * sx; val y0 = -hy + j * sy; val z0 = -hz + k * sz; val ragged = Fields.at(i, j * 7 + k, seed)
                    box(x0, x0 + sx * (if (ragged < .3f) .55f + ragged else 1f), y0, y0 + sy * .11f, z0 + (if (ragged > .6f) sz * .22f else 0f), z0 + sz)
                    box(x0, x0 + min(.5f, sx * .13f), y0, y0 + sy * (if (ragged > .8f) .5f else 1f), z0 + sz * .1f, z0 + sz * .1f + .55f)
                    if (ragged < .45f) box(x0 + sx * .1f, x0 + sx, y0, y0 + sy * (if (ragged < .2f) .4f else .95f), z0 + sz * .82f, z0 + sz * .9f)
                    if (ax >= 0) { t.t = best; t.block = this; t.axis = ax; t.a0 = o0 + d0 * best; t.a1 = o1 + d1 * best; t.a2 = o2 + d2 * best; t.d0 = d0; t.d1 = d1; t.d2 = d2; t.i = i; t.j = j; t.k = k; t.inside = true; t.bare = true; return true }
                }
                if (end >= far) return false
                at = end; first = false
                if (ni <= nj && ni <= nk) { i += si; if (i < 0 || i >= nx) return false; ni += ti; axis = 0 } else if (nj <= nk) { j += sj; if (j < 0 || j >= ny) return false; nj += tj; axis = 1 } else { k += sk; if (k < 0 || k >= nz) return false; nk += tk; axis = 2 }
            }
        }
    }

    /** A mountain. [steep]: 0 a volcano with long slopes, 1 a needle of rock with walls all around. */
    private inner class Peak(val cx: Float, val cz: Float, val wide: Float, val high: Float, val steep: Float, val group: Int) {
        val seed = rnd.nextInt(9999); val reach = wide * 1.32f; val top = high * 1.22f
        fun height(x: Float, z: Float): Float {
            val u = (x - cx) / wide; val v = (z - cz) / wide; var d = u * u + v * v; if (d > 1.74f) return -9f; d = sqrt(d) + (Fields.fbm(u * 1.9f + seed, v * 1.9f, seed, 3) - .5f) * .85f; if (d >= 1f) return -9f
            val q = 1 - d; val slope = q.pow(1.35f) * 1.12f; val w = min(1f, q * 2.6f); val wall = (1 - (1 - w) * (1 - w) * (1 - w)) * (.74f + .26f * q); val b = slope + (wall - slope) * steep
            // water has cut ridges and gullies into it
            val a = 1 - abs(2 * Fields.noise(u * 5.2f + 3, v * 5.2f + seed, seed + 1) - 1); val c = 1 - abs(2 * Fields.noise(u * 12f, v * 12f + seed, seed + 2) - 1); return high * b * (.80f + .24f * a + .10f * c) - 1.5f
        }
        fun meets(t: Ray, ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float, shadow: Boolean): Boolean {
            val px = ox - cx; val pz = oz - cz; val a = dx * dx + dz * dz; var near = .01f; var far = t.t
            if (a > 1e-9f) { val b = px * dx + pz * dz; val c = px * px + pz * pz - reach * reach; val e = b * b - a * c; if (e <= 0f) return false; val q = sqrt(e); near = max(near, (-b - q) / a); far = min(far, (-b + q) / a) } else if (px * px + pz * pz > reach * reach) return false
            if (dy > 1e-6f) { near = max(near, (-3f - oy) / dy); far = min(far, (top - oy) / dy) } else if (dy < -1e-6f) { near = max(near, (top - oy) / dy); far = min(far, (-3f - oy) / dy) }; if (near >= far) return false
            val n = if (shadow) 26 else 74; val least = (far - near) / n; var s = near + least * .5f; var last = near
            while (s < far) { val e = oy + dy * s - height(ox + dx * s, oz + dz * s); if (e < 0f) { if (shadow) return true; var lo = last; var hi = s; repeat(7) { val c = (lo + hi) / 2; if (oy + dy * c < height(ox + dx * c, oz + dz * c)) hi = c else lo = c }; t.t = hi; t.block = this; return true }; last = s; s += max(least, e * .30f) }
            return false
        }
        /** Jungle, and bare rock where it is too steep for it. */
        fun look(t: Ray, x: Float, y: Float, z: Float) {
            val px = t.t / focal; val e = max(wide * .010f, px * 1.2f); val nx = height(x - e, z) - height(x + e, z); val nz = height(x, z - e) - height(x, z + e); val l = 1 / sqrt(nx * nx + nz * nz + 4 * e * e); val n0 = nx * l; val n1 = 2 * e * l; val n2 = nz * l; val face = n0 * lx + n1 * ly + n2 * lz
            val a = atan2(n2, n0) * wide * .3f; val q = Fields.tex(Fields.scraps, a * 1.4f + seed, y * 2.2f / (1 + high / 90f)); val rock = Fields.step(.44f, .30f, n1 + (Fields.fbm(x / wide * 4, y / wide * 5 + z / wide * 2, seed + 4, 3) - .5f) * .42f + (spec.growth - .5f) * -.22f + (if (y < 3f) -.25f else 0f)); val dab = foliage((x + z * .4f) * .35f + y * .1f, (z - x * .4f) * .35f - y * .42f, px * .35f); val big = Fields.fbm(x / wide * 5 + 3, z / wide * 5 + y / wide * 3, seed + 6, 3)
            t.shade(mix(m.leafShade, m.shade2, .16f)); t.tone(1 + (dab - .5f) * .42f + (big - .5f) * .5f); t.lit(mix(mix(m.leaf, m.grass2, dab), m.leafShade, .22f + (big - .5f) * .7f)); t.toneLit(1 + (dab - .6f) * .4f)
            if (rock > 0f) { val r0 = t.r0; val g0 = t.g0; val b0 = t.b0; val r1 = t.r1; val g1 = t.g1; val b1 = t.b1; t.shade(m.shade2); t.shadeTo(m.shade, Fields.step(.35f, .6f, q)); t.lit(m.lit); t.litTo(m.lit2, 1 - Fields.step(.3f, .5f, q)); t.litTo(m.shade, (1 - Fields.step(.10f, .22f, q)) * .7f)
                t.r0 = r0 + (t.r0 - r0) * rock; t.g0 = g0 + (t.g0 - g0) * rock; t.b0 = b0 + (t.b0 - b0) * rock; t.r1 = r1 + (t.r1 - r1) * rock; t.g1 = g1 + (t.g1 - g1) * rock; t.b1 = b1 + (t.b1 - b1) * rock }
            t.s = if (face > .02f) sun(t, x + n0 * e * .7f, y + n1 * e * .7f + .1f, z + n2 * e * .7f) * Fields.step(.04f, .30f, face + (dab - .5f) * .22f * (1 - rock)) else 0f
        }
    }

    /** Treetops along the slopes, so that their outline is made of leaves. */
    private fun forest(p: Peak) { flora.add {
        val far = hypot(p.cx, p.cz) - p.wide; val size = max(2.2f, 4.2f * unit * far.coerceAtLeast(40f) / focal); val n = (p.wide * p.high / (size * size) * (.14f + spec.growth * .40f)).toInt().coerceAtMost(2400)
        for (i in 0 until n) { val a = r(0f, 6.283f); val q = sqrt(rnd.nextFloat()) * p.wide; val x = p.cx + cos(a) * q; val z = p.cz + sin(a) * q; val lone = rnd.nextFloat(); if (z > p.cz + p.wide * .35f) continue; val y = p.height(x, z); if (y < 1f) continue; val e = p.wide * .012f; val st = hypot(p.height(x + e, z) - y, p.height(x, z + e) - y) / e; if (st > 3.2f && lone < .8f || y < -5f) continue; if (lone > .965f && size < 4f) palm(x, y, z, r(8f, 13f), p.group) else tuft(x, y + size * .1f, z, size * r(.6f, 1.25f), .8f, p.group, .8f) }
    } }

    /** What one ray finds, and what that looks like. Each thread has its own. */
    private class Ray {
        var t = 1e9f; var block: Any? = null; var axis = 0; var a0 = 0f; var a1 = 0f; var a2 = 0f; var d0 = 0f; var d1 = 0f; var d2 = 0f; var i = 0; var j = 0; var k = 0; var inside = false; var bare = false
        // colors in shadow and in the sun, how much of the sun gets here, and the air in between
        var r0 = 0f; var g0 = 0f; var b0 = 0f; var r1 = 0f; var g1 = 0f; var b1 = 0f; var s = 0f; var f = 0f; var wet = 0f; var cover = 0f
        fun shade(c: Int, k: Float = 1f) { r0 = (c ushr 16 and 255) * k; g0 = (c ushr 8 and 255) * k; b0 = (c and 255) * k }
        fun lit(c: Int, k: Float = 1f) { r1 = (c ushr 16 and 255) * k; g1 = (c ushr 8 and 255) * k; b1 = (c and 255) * k }
        fun shadeTo(c: Int, a: Float) { r0 += ((c ushr 16 and 255) - r0) * a; g0 += ((c ushr 8 and 255) - g0) * a; b0 += ((c and 255) - b0) * a }
        fun litTo(c: Int, a: Float) { r1 += ((c ushr 16 and 255) - r1) * a; g1 += ((c ushr 8 and 255) - g1) * a; b1 += ((c and 255) - b1) * a }
        fun tone(k: Float) { r0 *= k; g0 *= k; b0 *= k }
        fun toneLit(k: Float) { r1 *= k; g1 *= k; b1 *= k }
        val probe by lazy(LazyThreadSafetyMode.NONE) { Ray() }
    }

    private fun sq(v: Float) = v * v

    /** Whether the sun reaches a point: nothing stands in between, and no cloud. */
    private fun sun(t: Ray, x: Float, y: Float, z: Float): Float {
        var s = 1f
        if (patches > 0f) { val q = y / ly; val u = (x - lx * q) / patches; val v = (z - lz * q) / patches; s = Fields.step(1 - patchShare - .06f, 1 - patchShare + .03f, Fields.fbm(u * .55f, v, spec.seed + 77, 3) * 1.5f - .25f); if (s <= 0f) return 0f }
        val p = t.probe
        for (b in blocks) { p.t = 1e9f; if (b.meets(p, x, y, z, lx, ly, lz, true)) return 0f }
        for (b in peaks) { p.t = 1e9f; if (b.meets(p, x, y, z, lx, ly, lz, true)) return 0f }
        return s
    }

    /** The fog of this place, pressed to the ground or reaching over the roofs. */
    private val high = 10f.pow((spec.lie - .5f) * 2.6f)

    private fun air(t: Ray, x: Float, y: Float, z: Float) {
        // clear up to where it begins, and then thicker and thicker
        val from = spec.start * spec.start * sight * 1.3f; val far = sqrt(sq(x - ex) + sq(y - ey) + sq(z - ez)); val d = if (from < 1f) far else { val o = max(0f, far - from * .5f); o * o / (o + from * .5f) }; val top = fogTop * high; val a = ey / top; val b = max(y, 0f) / top
        val low = if (abs(b - a) < 1e-3f) exp(-a) else (exp(-a) - exp(-b)) / (b - a)
        val thick = spec.fog * spec.fog * 4f; t.f = (1 - exp(-d / sight * thick * (.32f + 1.25f * low))).coerceIn(0f, 1f)
    }

    /** Old concrete: two tones in scraps, in shadow and in light. [u], [v] in meters. */
    private fun stone(t: Ray, u: Float, v: Float, b: Block, much: Float) {
        val q = Fields.tex(Fields.scraps, u * b.scale + b.seed, v * b.scale + b.seed * 3); val o = Fields.tex(Fields.scraps, u * b.scale * .23f + 91, v * b.scale * .23f + b.seed)
        val x = q * .72f + o * .28f; val e = Fields.step(.50f, .60f, x)
        t.shade(m.shade2); t.shadeTo(m.shade, .45f + .55f * e); t.shadeTo(m.lit2, e * Fields.step(.62f, .9f, x) * .35f * much)
        t.lit(m.lit); t.litTo(m.lit2, (1 - Fields.step(.24f, .40f, x)) * (.35f + .65f * much)); t.litTo(m.shade, (1 - Fields.step(.06f, .16f, x)) * .7f * much)
    }

    /** How green a spot is: below 0 bare, above 1 thick. */
    private fun green(b: Block, u: Float, v: Float, up: Float, fromTop: Float): Float {
        val n = Fields.fbm(u / 15f + b.seed, v / 24f, b.seed + 9, 4)
        if (b.clean) return -1f + .7f * spec.growth * exp(-fromTop / 1.2f) * n
        if (b.cells == null && b.hy > 6f) return spec.growth * .8f - 1.05f + (n - .5f) * 2f + 1.5f * exp(-(t0(b, v)) / 6f)
        if (b.hy < 8f) return spec.growth * .9f - .74f + (Fields.fbm(u / 2.4f + b.seed, v / 1.6f, b.seed + 9, 3) - .5f) * 2.1f + up * .95f + .75f * exp(-fromTop / (.4f + 1.1f * n))
        return spec.growth * 1.35f - .72f + (n - .5f) * 2.5f + up * .75f + .5f * exp(-fromTop / 9f) * (.4f + spec.growth)
    }

    /** Leaves on a surface, small ones close by and larger dabs further off. */
    private fun foliage(u: Float, v: Float, px: Float): Float { val k = Fields.step(.02f, .09f, px); val a = if (k < 1f) Fields.tex(Fields.leaves, u * 13f, v * 13f) else 0f; val c = if (k > 0f) Fields.tex(Fields.leaves, u * 2.6f, v * 2.6f) else 0f; return a + (c - a) * k }

    /** Height above the foot of a box. */
    private fun t0(b: Block, v: Float) = v + b.hy

    /** What the ray sees on a box. */
    private fun look(t: Ray, ox: Float, oy: Float, oz: Float) {
        val b = t.block as Block; val ax = t.axis; val neg = (if (ax == 0) t.d0 else if (ax == 1) t.d1 else t.d2) > 0; val sign = if (neg) -1f else 1f
        // coordinates on the face: along, up, and into the wall
        val u: Float; val v: Float; val du: Float; val dv: Float; val dn: Float; val lu: Float; val lv: Float; val ln: Float
        if (ax == 2) { u = t.a0 + b.hx; v = t.a1 + b.hy; du = t.d0; dv = t.d1; dn = abs(t.d2); lu = b.l0; lv = b.l1; ln = -b.l2 * sign } else if (ax == 0) { u = t.a2 + b.hz; v = t.a1 + b.hy; du = t.d2; dv = t.d1; dn = abs(t.d0); lu = b.l2; lv = b.l1; ln = -b.l0 * sign } else { u = t.a0 + b.hx; v = t.a2 + b.hz; du = t.d0; dv = t.d2; dn = abs(t.d1); lu = b.l0; lv = b.l2; ln = -b.l1 * sign }
        val wx = ox; val wy = oy; val wz = oz
        val n0 = b.a[ax * 3] * sign; val n1 = b.a[ax * 3 + 1] * sign; val n2 = b.a[ax * 3 + 2] * sign; val px = t.t / focal
        val facing = -ln                                                              // of the sun
        if (ax == 1 && !neg && b.top == GRASS) { grass(t, wx, wz, px, wy); t.s = if (facing > .02f) sun(t, wx + n0 * .05f, wy + n1 * .05f, wz + n2 * .05f) else 0f; return }
        stone(t, u, v, b, if (b.clean) spec.decay * .16f else spec.decay); if (b.clean) { t.litTo(m.lit, .6f); t.shadeTo(m.shade, .45f) }
        var open = 1f; var inner = false; var deep = 0f; val fl = b.sy; val bay = if (ax == 2) b.sx else b.sz
        if (b.cells != null && ax != 1 && !t.bare) {
            val cu = if (ax == 2) t.i else t.k; val a = u - cu * bay; val q = v - t.j * fl; val id = Fields.at(cu + (if (neg) 0 else 71), t.j + ax * 997, b.seed)
            // the narrow sides are mostly plain, with one column of windows
            val kind = if (t.inside) INNER else if (b.look == PLAIN) PLAIN else if (ax == 0) (if (cu == b.nz / 2) WINDOWS else PLAIN) else if (b.nx > 7 && (cu + b.seed) % b.strip == 0) (if (b.seed % 3 == 0) PLAIN else WINDOWS) else b.look
            val clear = (fl / (px * 3f)).coerceIn(0f, 1f); val lost = Fields.step(.50f, .66f, Fields.fbm(u / 34f + b.seed, v / 46f, b.seed + 21, 3)); val detail = Fields.step(.25f, .8f, clear) * (1 - lost * (.35f + .5f * spec.decay))
            if (detail > 0f && kind != PLAIN) {
                val broken = id < spec.decay * .22f; val side: Float; val sill: Float; val lintel: Float; val depth: Float; var glass0 = .16f; var glass1 = .84f; var glassTop = .72f
                when (kind) {
                    BALCONIES -> { side = .13f; sill = if (broken) .05f else 1.08f; lintel = .30f; depth = if (broken) 3f else 1.5f }
                    GALLERY -> { side = if (cu % 5 == 0) .16f else 0f; sill = if (broken) .05f else .98f; lintel = .26f; depth = 1.7f }
                    WINDOWS -> { side = bay * .24f; sill = .95f; lintel = fl - 2.35f; depth = if (broken) 1.4f else .34f; glass0 = 0f; glass1 = 1f; glassTop = 1f }
                    FRAME -> { side = .34f; sill = .42f; lintel = .42f; depth = 2.1f; glass0 = .05f; glass1 = .95f; glassTop = .95f }
                    else -> { side = 0f; sill = .34f; lintel = .12f; depth = 0f }
                }
                val hi = fl - lintel
                if (kind == INNER) { if (q < sill || q > hi) { t.tone(1 + .10f * detail) } else { t.tone(1 - .30f * detail); t.toneLit(1 - .12f * detail); if (id < .3f && a > bay * .3f && a < bay * .66f && q < 2.3f) t.shadeTo(m.dark, .8f * detail) } }
                else if (a > side && a < bay - side && q > sill && q < hi) {
                    // into the recess, to whatever comes first
                    inner = true; var s = depth / max(dn, 1e-4f); var what = 0
                    if (dv > 1e-5f) { val x = (hi - q) / dv; if (x < s) { s = x; what = 1 } } else if (dv < -1e-5f) { val x = q / -dv; if (x < s) { s = x; what = 2 } }
                    if (side > 0f || kind != GALLERY) { if (du > 1e-5f) { val x = (bay - side - a) / du; if (x < s) { s = x; what = 3 } } else if (du < -1e-5f) { val x = (a - side) / -du; if (x < s) { s = x; what = 3 } } }
                    val a1 = a + du * s; val q1 = q + dv * s; deep = dn * s; val back = deep / depth
                    // the way back out towards the sun
                    if (ln < -1e-4f) { val x = deep / -ln; val a2 = a1 + lu * x; val q2 = q1 + lv * x; open = if (a2 > side - (if (kind == GALLERY) 9f else 0f) && a2 < bay - side + (if (kind == GALLERY) 9f else 0f) && q2 > sill && q2 < hi) 1f else 0f } else open = 0f
                    val dim = if (what == 1) .60f else if (what == 2) .92f else .86f - .24f * back; t.tone(1 + (dim - 1) * detail); t.toneLit(1 + (max(dim, .8f) - 1) * detail)
                    if (what == 0) { val g = (a1 - side) / (bay - 2 * side); if (g > glass0 && g < glass1 && (q1 - .05f) / (hi - .05f) < glassTop) { val closed = Fields.at(cu, t.j + 40, b.seed + 3) < .25f && !broken; t.shadeTo(m.dark, (if (closed) .22f else .82f) * detail); t.litTo(m.dark, (if (closed) .12f else .62f) * detail) } }
                    open = 1 - detail + open * detail
                } else {
                    val edge = q >= hi; val rail = q <= sill && kind != WINDOWS && kind != FRAME; val e = if (edge) .13f else if (rail) (id - .5f) * .16f else -.04f; t.tone(1 + e * detail); t.toneLit(1 + min(0f, e) * detail)
                    // the slab above casts a line of shadow on the parapet
                    if (rail && q > sill - .1f) t.tone(1 + .12f * detail)
                }
            }
            if (kind != PLAIN && detail < 1f) { val dim = if (kind == INNER) .85f else .84f; t.tone(1 + (dim - 1) * (1 - detail)); t.toneLit(1 - .1f * (1 - detail)) }
            if (kind == PLAIN && px < .12f) { val j = min(q, fl - q); val i = min(a, bay - a); if (j < .07f || (i < .06f && cu % 2 == 0)) t.tone(.86f) }
        }
        // which way it faces: the sky is brighter above, and the side away from the sun is darkest
        if (n1 > .35f) t.tone(1.12f) else if (n1 < -.35f) t.tone(.66f) else t.tone(.90f + .16f * (n0 * lx + n2 * lz + .3f) + .06f * n1)
        t.toneLit(if (facing < .35f) .93f else 1f)
        if (t.bare) t.tone(if (ax == 1 && neg) .8f else 1.05f)
        // moss and creepers
        if (n1 > -.4f && deep < .6f) {
            val top = 2 * b.hy - (t.a1 + b.hy); val g = green(b, if (ax == 0) t.a2 + 500 else t.a0, t.a1, max(0f, n1), top); val q = foliage(u + b.seed, v, px); val e = Fields.step(-.05f, .07f, g + (q - .5f) * .55f)
            if (e > 0f) { t.shadeTo(m.leafShade, e * .92f); t.tone(1 + (q - .45f) * .5f * e); t.litTo(mix(mix(m.leaf, m.grass2, q), m.leafShade, if (n1 > .4f) 0f else .30f), e); t.toneLit(1 + (q - .75f) * .55f * e) }
        }
        t.s = if (facing > .015f && open > 0f) open * sun(t, wx + n0 * .06f, wy + n1 * .06f, wz + n2 * .06f) else 0f
        // light grazes a wall that hardly faces it
        t.s *= Fields.step(.0f, .10f, facing)
    }

    private fun mix(a: Int, b: Int, k: Float) = Fields.mix(a, b, k)

    /** Grass, or old paving with grass and puddles. [px]: size of a pixel there, in meters. */
    private fun grass(t: Ray, x: Float, z: Float, px: Float, y: Float) {
        val far = Fields.step(.02f, .5f, px); val n = Fields.fbm(x / 26f, z / 26f, spec.seed + 4, 3); val s = Fields.noise(x / 9f, z / 1.7f, spec.seed + 6)
        val q = Fields.tex(Fields.leaves, x * 5f, z * 5f) * (1 - far) + .5f * far; val k = ((n - .5f) * 2.4f + (s - .5f) * .7f + .42f).coerceIn(0f, 1f)
        t.lit(mix(m.grass, m.grass2, k)); t.toneLit(1 + (q - .5f) * .22f); t.shade(m.grassShade); t.shadeTo(m.leafShade, k * .7f); t.tone(1 + (q - .5f) * .4f + (n - .5f) * .35f); t.wet = 0f
        if (!paved || y > .5f) return
        // slabs of paving that show through, wet where they have sunk
        val g = Fields.fbm(x / 7f + 40, z / 11f, spec.seed + 8, 4) + (q - .5f) * .16f + abs(x) * .011f + (spec.growth - .5f) * .16f; val bare = 1 - Fields.step(.47f, .52f, g); t.cover = bare; if (bare <= 0f) return
        val a = x / 3.1f + .37f; val b = z / 3.1f; val j = min(abs(a - round(a)), abs(b - round(b))) * 3.1f; val id = Fields.at(floor(a + .5f).toInt(), floor(b + .5f).toInt(), 3); val o = Fields.tex(Fields.scraps, x * 9f, z * 9f)
        val r0 = t.r0; val g0 = t.g0; val b0 = t.b0; val r1 = t.r1; val g1 = t.g1; val b1 = t.b1
        t.shade(m.shade2); t.shadeTo(m.shade, (id * .6f + Fields.step(.5f, .6f, o) * .4f)); t.lit(m.lit); t.litTo(m.lit2, (1 - Fields.step(.2f, .4f, o)) * .8f + id * .15f)
        val line = 1 - Fields.step(.05f, .05f + max(.05f, px), j); t.shadeTo(m.dark, line * .5f); t.litTo(m.leafShade, line * .55f)
        t.r0 = r0 + (t.r0 - r0) * bare; t.g0 = g0 + (t.g0 - g0) * bare; t.b0 = b0 + (t.b0 - b0) * bare; t.r1 = r1 + (t.r1 - r1) * bare; t.g1 = g1 + (t.g1 - g1) * bare; t.b1 = b1 + (t.b1 - b1) * bare
        t.wet = bare * Fields.step(.47f, .52f, Fields.fbm(x / 7f + 11, z / 9f, spec.seed + 31, 3) - (1 - bare) * .1f)
    }

    // ---------------------------------------------------------------- one sheet of the picture

    /** What was seen in one pass: color in shadow with its cover, color in the sun with how much of it, the air, and how far away. */
    private inner class Sheet { val base = IntArray(w * h); val lit = IntArray(w * h); val air = ByteArray(w * h); val z = FloatArray(w * h) { 1e9f }; val wet = if (true) ByteArray(w * h) else null }

    /**
     * Rays that are not in use. They belong to this scenery and go with it. (They must not be kept by the threads: a ray
     * remembers what it hit, and with that the whole place, and threads live as long as the app does.)
     */
    private val idle = java.util.concurrent.ConcurrentLinkedQueue<Ray>()
    private inline fun withRay(f: (Ray) -> Unit) { val t = idle.poll() ?: Ray(); f(t); idle.add(t) }
    private fun rows(f: (Int) -> Unit) { IntStream.range(0, h).parallel().forEach { if (!stop()) f(it) }; check() }
    private fun b(v: Float) = if (v <= 0f) 0 else if (v >= 255f) 255 else (v + .5f).toInt()

    /** Follows the ray through a point of the picture. [flip]: as water shows it. [who]: which group, or -1 for all boxes, or -2 for the ground. */
    private fun see(t: Ray, x: Float, y: Float, flip: Boolean, who: Int, list: Array<Block>, box: IntArray): Boolean {
        val u = (x - w * .5f) / focal; val v = (h * .5f - y) / focal; var dx = fx + rx * u + ux * v; var dy = fy + ry * u + uy * v; var dz = fz + rz * u + uz * v; val l = 1 / sqrt(dx * dx + dy * dy + dz * dz); dx *= l; dy *= l; dz *= l
        if (flip) dy = -dy; val oy = if (flip) -ey else ey
        t.t = 1e9f; t.block = null; t.wet = 0f
        if (who != -2) {
            val xi = x.toInt(); val yi = y.toInt()
            for (n in list.indices) { if (xi < box[n * 4] || xi > box[n * 4 + 2] || yi < box[n * 4 + 1] || yi > box[n * 4 + 3]) continue; val b = list[n]; if (who < 0 || b.group == who) b.meets(t, ex, oy, ez, dx, dy, dz, false) }
            for (b in peaks) if (who < 0 || b.group == who) b.meets(t, ex, oy, ez, dx, dy, dz, false)
            if (t.block == null) return false
            val px = ex + dx * t.t; val py = oy + dy * t.t; val pz = ez + dz * t.t; val floor = if (hills > 0f) -1e9f else if (ground == NONE) -1e9f else 0f; if (py < floor) return false
            if (flip && py < 0f) return false
            val o = t.block; if (o is Peak) o.look(t, px, py, pz) else look(t, px, py, pz); air(t, px, py, pz); return true
        }
        val d = land(ex, oy, ez, dx, dy, dz); if (d < 0f) return false
        t.t = d; val px = ex + dx * d; val pz = ez + dz * d; val py = oy + dy * d
        if (ground == WATER) { t.shade(m.water); t.lit(m.lit); t.s = 0f; t.wet = 1f }
        else if (ground == LAGOON) {
            val g = shore(px, pz); val pix = d / focal
            if (g > 0f) {
                // sand, damp at the edge, with grass further up
                val q = Fields.fbm(px / 2.2f, pz / 1.1f, 71, 3); val fine = Fields.tex(Fields.leaves, px * 9f, pz * 9f) - .5f; val up = Fields.step(.075f, .115f, g + (q - .5f) * .09f + fine * .02f * (1 - Fields.step(.02f, .2f, pix)))
                grass(t, px, pz, pix, 0f); val r0 = t.r0; val g0 = t.g0; val b0 = t.b0; val r1 = t.r1; val g1 = t.g1; val b1 = t.b1; val damp = 1 - Fields.step(.004f, .03f, g)
                t.shade(mix(m.sand, m.shade, .58f)); t.lit(m.sand); t.tone(1 + (q - .5f) * .14f); t.toneLit(1 + (q - .5f) * .10f + fine * .03f); t.shadeTo(mix(m.shoal, m.shade2, .5f), damp * .5f); t.litTo(mix(m.sand, m.shoal, .55f), damp * .7f)
                t.r0 += (r0 - t.r0) * up; t.g0 += (g0 - t.g0) * up; t.b0 += (b0 - t.b0) * up; t.r1 += (r1 - t.r1) * up; t.g1 += (g1 - t.g1) * up; t.b1 += (b1 - t.b1) * up; t.s = sun(t, px, .06f, pz)
            } else {
                // clear water: sand shines through where it is shallow, and light dances on the bottom
                val deep = Fields.step(.01f, .27f, -g); var c = mix(mix(m.sand, m.shoal, .62f), m.shoal, Fields.step(0f, .035f, -g)); c = mix(c, m.water, deep); val here = sun(t, px, .06f, pz)
                val k = 1 - Fields.step(.02f, .16f, pix); if (k > 0f) { val a = Fields.noise(px / .9f + Fields.noise(px / .5f, pz / .6f, 5) * .8f, pz / .62f, 81); val b = Fields.noise(px / .55f, pz / .42f + Fields.noise(px, pz, 6), 82); val net = (1 - abs(a * 2 - 1)).pow(5) * .7f + (1 - abs(b * 2 - 1)).pow(6) * .5f; c = mix(c, m.cloud, net * k * (1 - deep * .75f) * .75f * (.25f + .75f * here)) }
                c = mix(c, mix(m.water, m.leafShade, .45f), (1 - here) * .42f); val foam = 1 - Fields.step(.003f, .011f, abs(-g - .007f - .004f * Fields.noise(px / 1.4f, pz, 7))); c = mix(c, m.cloud, foam * .8f)
                t.shade(c); t.lit(m.lit); t.s = 0f; t.wet = 1f; t.cover = deep
            }
        } else { grass(t, px, pz, d / focal, 0f); t.s = sun(t, px, py + .06f, pz) * front(px, pz); if (hills > 0f) { val e = .8f; val nx = hill(px - e, pz) - hill(px + e, pz); val nz = hill(px, pz - e) - hill(px, pz + e); val c = (nx * lx + 2 * e * ly + nz * lz) / sqrt(nx * nx + 4 * e * e + nz * nz); t.s *= Fields.step(.25f, .5f, c); t.tone(.8f + .45f * c) } }
        air(t, px, py, pz); return true
    }

    /** The place where one stands lies in the shade, and its edge is as crooked as that of a treetop. */
    private fun front(x: Float, z: Float): Float { if (frame <= 0f) return 1f; val d = hypot(x - ex, (z - ez)); return Fields.step(frame, frame * 1.10f, d + (Fields.fbm(x / frame * 1.3f, z / frame * .5f, 91, 3) - .5f) * frame * .9f) }

    /** How far it is to the ground, or less than 0. */
    private fun land(ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float): Float {
        if (ground == NONE) return -1f
        if (hills == 0f) return if (dy < -1e-4f) -oy / dy else -1f
        var t = 1f; var last = 0f
        while (t < 900f) { val e = oy + dy * t - hill(ox + dx * t, oz + dz * t); if (e < 0f) { var a = last; var b = t; repeat(7) { val c = (a + b) / 2; if (oy + dy * c < hill(ox + dx * c, oz + dz * c)) b = c else a = c }; return b }; last = t; t += max(.4f + t * .012f, e * .42f) }
        return -1f
    }

    /** Hands move a little: straight edges wander by a pixel or so. */
    private fun wobbleX(x: Int, y: Int) = (Fields.noise(x / (46f * unit), y / (120f * unit), 3) - .5f) * 2.2f * unit
    private fun wobbleY(x: Int, y: Int) = (Fields.noise(x / (120f * unit), y / (46f * unit), 4) - .5f) * 2.2f * unit

    private fun pass(s: Sheet, who: Int, flip: Boolean) {
        val list = blocks.toTypedArray(); val box = IntArray(list.size * 4)
        for ((n, q) in list.withIndex()) {
            var x0 = 1e9f; var y0 = 1e9f; var x1 = -1e9f; var y1 = -1e9f; var behind = false; val o = FloatArray(3)
            for (c in 0 until 8) { val a = if (c and 1 == 0) -q.hx else q.hx; val b = if (c and 2 == 0) -q.hy else q.hy; val e = if (c and 4 == 0) -q.hz else q.hz; if (!shows(q.cx + q.a[0] * a + q.a[3] * b + q.a[6] * e, q.cy + q.a[1] * a + q.a[4] * b + q.a[7] * e, q.cz + q.a[2] * a + q.a[5] * b + q.a[8] * e, flip, o)) { behind = true; break }; x0 = min(x0, o[0]); y0 = min(y0, o[1]); x1 = max(x1, o[0]); y1 = max(y1, o[1]) }
            if (behind) { box[n * 4] = 0; box[n * 4 + 1] = 0; box[n * 4 + 2] = w; box[n * 4 + 3] = h } else { box[n * 4] = x0.toInt() - 4; box[n * 4 + 1] = y0.toInt() - 4; box[n * 4 + 2] = x1.toInt() + 4; box[n * 4 + 3] = y1.toInt() + 4 }
        }
        rows { y ->
            withRay { t -> for (x in 0 until w) if (see(t, x + .5f + wobbleX(x, y), y + .5f + wobbleY(x, y), flip, who, list, box)) keep(s, y * w + x, t) }
        }
        if (!fine || flip) return
        // where neighbours differ, more rays
        val hard = ByteArray(w * h)
        rows { y -> for (x in 0 until w) { val i = y * w + x; var d = 0; if (x > 0) d = max(d, differ(s, i, i - 1)); if (x < w - 1) d = max(d, differ(s, i, i + 1)); if (y > 0) d = max(d, differ(s, i, i - w)); if (y < h - 1) d = max(d, differ(s, i, i + w)); if (d > 14) hard[i] = 1 } }
        rows { y ->
            withRay { t -> val a = FloatArray(10)
            for (x in 0 until w) { val i = y * w + x; if (hard[i].toInt() == 0) continue; a.fill(0f); var n = 0; var near = 1e9f
                for (q in 0 until 4) { val ox = if (q and 1 == 0) .25f else .75f; val oy = if (q and 2 == 0) .25f else .75f; if (!see(t, x + ox + wobbleX(x, y) + (oy - .5f) * .25f, y + oy + wobbleY(x, y) - (ox - .5f) * .25f, false, who, list, box)) continue
                    n++; a[0] += t.r0; a[1] += t.g0; a[2] += t.b0; a[3] += t.r1; a[4] += t.g1; a[5] += t.b1; a[6] += t.s; a[7] += t.f; a[8] += t.wet; near = min(near, t.t) }
                if (n == 0) { s.base[i] = 0; s.lit[i] = 0; s.z[i] = 1e9f; continue }
                val k = 1f / n; t.r0 = a[0] * k; t.g0 = a[1] * k; t.b0 = a[2] * k; t.r1 = a[3] * k; t.g1 = a[4] * k; t.b1 = a[5] * k; t.s = a[6] * k; t.f = a[7] * k; t.wet = a[8] * k; t.t = near; keep(s, i, t, n * 255 / 4) } }
        }
    }
    private fun keep(s: Sheet, i: Int, t: Ray, cover: Int = 255) { s.base[i] = (cover shl 24) or (b(t.r0) shl 16) or (b(t.g0) shl 8) or b(t.b0); s.lit[i] = (b(t.s * 255) shl 24) or (b(t.r1) shl 16) or (b(t.g1) shl 8) or b(t.b1); s.air[i] = b(t.f * 255).toByte(); s.z[i] = t.t; s.wet!![i] = b(t.wet * 255).toByte() }
    private fun differ(s: Sheet, i: Int, j: Int): Int {
        val a = s.base[i]; val b = s.base[j]; if ((a ushr 24) != (b ushr 24)) return 255; if (a == 0) return 0
        val la = s.lit[i]; val lb = s.lit[j]; val d = max(abs((a ushr 8 and 255) - (b ushr 8 and 255)), max(abs((la ushr 24) - (lb ushr 24)) / 2, if (la ushr 24 > 40) abs((la ushr 8 and 255) - (lb ushr 8 and 255)) else 0)); return d
    }

    /** Where a point of the world is in the picture: x, y and how far ahead. */
    private fun shows(x: Float, y: Float, z: Float, flip: Boolean, o: FloatArray): Boolean {
        val px = x - ex; val py = (if (flip) -y else y) - ey; val pz = z - ez; val c = px * fx + py * fy + pz * fz; if (c < .3f) return false
        o[0] = w * .5f + focal * (px * rx + py * ry + pz * rz) / c; o[1] = h * .5f - focal * (px * ux + py * uy + pz * uz) / c; o[2] = c; return true
    }

    // ---------------------------------------------------------------- plants, stroke by stroke

    /** Leaves, blades and sticks: short strokes with two colors each, laid into the sheet of their group. */
    private class Strokes { var n = 0; var f = FloatArray(1 shl 14); var c = IntArray(1 shl 13)
        fun add(x0: Float, y0: Float, x1: Float, y1: Float, w: Float, z: Float, kind: Float, wy: Float, shade: Int, lit: Int, sa: Int) {
            if ((n + 1) * 8 > f.size) f = f.copyOf(f.size * 2); if ((n + 1) * 3 > c.size) c = c.copyOf(c.size * 2)
            val i = n * 8; f[i] = x0; f[i + 1] = y0; f[i + 2] = x1; f[i + 3] = y1; f[i + 4] = w; f[i + 5] = z; f[i + 6] = kind; f[i + 7] = wy; val j = n * 3; c[j] = shade; c[j + 1] = lit; c[j + 2] = sa; n++
        }
    }
    private var strokes = Array(3) { Strokes() }; private var mirrored = false
    private val p0 = FloatArray(3); private val p1 = FloatArray(3); private val eye = Ray()

    /** One leaf (kind 0), blade of grass (1) or stick (2) from one point of the world to another. [s]: how much sun it gets. */
    private fun stroke(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, wide: Float, shade: Int, lit: Int, s: Float, kind: Int, group: Int) {
        if (!shows(x0, y0, z0, mirrored, p0) || !shows(x1, y1, z1, mirrored, p1)) return
        val r = wide * focal / p0[2]; if (max(p0[0], p1[0]) < -r || min(p0[0], p1[0]) > w + r || max(p0[1], p1[1]) < -r || min(p0[1], p1[1]) > h + r) return
        air(eye, x0, y0, z0); val yy = if (mirrored) -y0 else y0; strokes[group].add(p0[0], p0[1], p1[0], p1[1], r, sqrt(sq(x0 - ex) + sq(yy - ey) + sq(z0 - ez)), kind.toFloat(), 0f, shade, lit, (b(s * 255) shl 8) or b(eye.f * 255))
    }
    private fun stick(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, wide: Float, shade: Int, lit: Int, group: Int) = stroke(x0, y0, z0, x1, y1, z1, wide, shade, lit, sun(eye, (x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2) * .8f, 2, group)

    private class Dice(private var s: Long) { fun next(): Float { s = s * 6364136223846793005L + 1442695040888963407L; return ((s ushr 40).toInt() and 0xFFFFFF) / 16777216f } }

    /** A round tuft of leaves, light on the side of the sun. */
    private fun tuft(x: Float, y: Float, z: Float, rad: Float, flat: Float, group: Int, lush: Float = 1f, hang: Float = 0f) {
        // these throw their own dice: how many leaves there are depends on how large the picture is, and nothing else may
        val own = Dice(rnd.nextLong()); fun r(a: Float, b: Float) = a + (b - a) * own.next()
        if (!shows(x, y, z, mirrored, p0)) return; val far = p0[2]; val big = rad * focal / far; if (p0[0] < -big * 2 || p0[0] > w + big * 2 || p0[1] < -big * 2 || p0[1] > h + big * 2 || big < .5f) return
        // leaves never get too small to be seen as strokes
        val leaf = max(.045f + rad * .085f, 2.6f * unit.coerceAtLeast(.5f) * far / focal); val n = (8.5f * rad * rad / (leaf * leaf) * lush).toInt().coerceIn(4, 1400); val here = sun(eye, x + lx * rad, y + ly * rad * flat, z + lz * rad)
        val tone = own.next(); val core = mix(m.leafShade, m.dark, .35f)
        for (i in 0 until 7) { val a = i * 2.4f; val k = rad * .42f; val bx = x + cos(a) * k; val by = y + sin(a) * k * flat; stroke(bx - rad * .3f, by, z + rad * .3f, bx + rad * .3f, by + r(-.2f, .2f) * rad, z + rad * .3f, rad * .30f, core, mix(m.leafShade, m.leaf, .35f), here * .5f, 0, group) }
        for (i in 0 until n) {
            // on a ball, a few of them inside
            val c = r(-1f, 1f); val a = r(0f, 6.283f); val q = sqrt(1 - c * c); val nx = q * cos(a); val nz = q * sin(a); val ny = c; val k = rad * (1 - own.next().pow(3) * .45f) * (.86f + .3f * own.next())
            val g = nx * lx + ny * ly * 1.25f + nz * lz + r(-.34f, .34f); val s = here * Fields.step(.05f, .3f, g); val v = own.next(); val d = r(0f, 6.283f); val l = leaf * r(.7f, 1.35f)
            val bx = x + nx * k; val by = y + ny * k * flat; val bz = z + nz * k; val sh = mix(mix(m.leafShade, m.dark, (.42f - ny * .45f + v * .22f).coerceIn(0f, .8f)), m.grass2, max(0f, ny) * .16f * v); val li = mix(m.leaf, m.grass2, (v * .8f + tone * .3f - .1f).coerceIn(0f, 1f))
            stroke(bx, by, bz, bx + cos(d) * l, by + sin(d) * l * .6f - l * hang, bz + sin(d) * l * .4f, l * .27f, sh, li, s, 0, group)
        }
    }

    private fun bush(x: Float, y: Float, z: Float, wide: Float, high: Float, group: Int) { val n = (3 + wide * 1.6f).toInt().coerceAtMost(11); for (i in 0 until n) { val a = r(0f, 6.283f); val q = sqrt(rnd.nextFloat()) * wide * .7f; val s = wide * r(.32f, .56f); tuft(x + cos(a) * q, y + high * r(.18f, .72f) * (1 - q / wide * .5f), z + sin(a) * q, s, min(1f, high / wide), group) } }

    /** Trunk, branches, and a crown of tufts with sky between them. */
    private fun tree(x: Float, y: Float, z: Float, high: Float, group: Int) {
        val lean = r(-.16f, .16f); val tx = x + lean * high; val top = y + high * .55f; val bark = mix(m.dark, m.shade2, .25f); val pale = mix(m.lit2, m.shade, .5f); var ax = x; var ay = y - .2f; var az = z
        for (i in 1..5) { val q = i / 5f; val bx = x + lean * high * q * q + r(-.03f, .03f) * high; val by = y + high * .55f * q; stick(ax, ay, az, bx, by, z, high * (.026f - .013f * q), bark, pale, group); ax = bx; ay = by }
        val n = (11 + high * .8f).toInt().coerceAtMost(26)
        for (i in 0 until n) {
            val a = i * 2.4f + r(-.4f, .4f); val q = sqrt((i + .5f) / n); val rad = high * .36f * q; val cx = tx + cos(a) * rad; val cy = top + high * (.42f - .42f * q * q) * r(.6f, 1.12f); val cz = z + sin(a) * rad * .8f; val s = high * r(.10f, .19f)
            stick(ax, ay, az, (ax + cx) / 2, (ay + cy) / 2 + high * .02f, (az + cz) / 2, high * .016f, bark, pale, group); stick((ax + cx) / 2, (ay + cy) / 2 + high * .02f, (az + cz) / 2, cx, cy, cz, high * .009f, bark, pale, group)
            tuft(cx, cy, cz, s, .72f, group, .95f); tuft(cx + r(-.8f, .8f) * s, cy + r(-.5f, .3f) * s, cz + r(-.8f, .8f) * s, s * .66f, .7f, group, .8f)
        }
    }

    /** A slender trunk, bent by the wind, and a crown of feathers that hang at the ends. */
    private fun palm(x: Float, y: Float, z: Float, high: Float, group: Int, bend: Float = r(-.28f, .28f)) {
        var ax = x; var ay = y - .2f; val bark = mix(m.dark, m.shade2, .45f); for (i in 1..11) { val q = i / 11f; val bx = x + bend * high * q * q; val by = y + high * q * (1 - abs(bend) * .12f); val s = sun(eye, bx, by, z); stroke(ax, ay, z, bx, by, z, high * (.0085f - .0035f * q) + .045f + (if (i == 1) .05f else 0f), if (i % 2 == 0) bark else mix(bark, m.dark, .3f), mix(m.lit2, m.sand, .5f), s * .8f, 2, group); ax = bx; ay = by }
        val n = 17; val len = high * .20f + 1.7f; val here = sun(eye, ax + lx * 2, ay + 1.5f, z + lz * 2); val turn = r(0f, 6f)
        for (i in 0 until n) {
            val a = turn + i * 2.39996f; val up = if (i < 5) r(.7f, 1.25f) else r(-.1f, .8f); val dx = cos(a); val dz = sin(a); var px = ax; var py = ay; var pz = z; val l = len * r(.82f, 1.12f); val steps = 26; val young = i < 5
            for (k in 1..steps) {
                val q = k / steps.toFloat(); val nx = ax + dx * l * q * (1 - .12f * q); val ny = ay + l * (up * q - (up * .55f + .78f) * q * q); val nz = z + dz * l * q * (1 - .12f * q); stroke(px, py, pz, nx, ny, nz, .022f + .02f * (1 - q), mix(m.leafShade, m.leaf, .25f), m.grass, here, 2, group)
                val leaf = l * .27f * sin(PI.toFloat() * (.14f + .80f * q)) + .06f
                for (side in intArrayOf(-1, 1)) { val face = side * (dx * lz - dz * lx) * -.6f + ly * .75f - q * .25f + r(-.22f, .22f); val v = rnd.nextFloat(); val fall = .30f + .55f * q + r(-.1f, .1f)
                    stroke(nx, ny, nz, nx - dz * side * leaf * .78f + dx * leaf * .55f, ny - leaf * fall, nz + dx * side * leaf * .78f + dz * leaf * .55f, .020f + leaf * .040f, mix(mix(m.leafShade, m.dark, v * .4f), m.leaf, if (young) .18f else .04f), mix(m.leaf, m.grass2, v * .9f), here * Fields.step(.2f, .42f, face), 0, group) }
                px = nx; py = ny; pz = nz
            }
        }
        for (i in 0 until 5) { val a = i * 1.3f; stroke(ax + cos(a) * .14f, ay - .16f, z + sin(a) * .14f, ax + cos(a) * .15f, ay - .20f, z + sin(a) * .14f, .11f, mix(m.dark, m.leafShade, .5f), mix(m.leaf, m.sand, .4f), here * .7f, 2, group) }
    }

    /** Great paddles, torn by the wind along their veins. */
    private fun banana(x: Float, y: Float, z: Float, high: Float, group: Int) {
        val here = sun(eye, x + lx, y + high * 1.2f, z + lz); for (i in 0 until 3) stick(x + (i - 1) * .1f, y - .1f, z, x + (i - 1) * .06f, y + high * .5f, z, .09f, mix(m.leafShade, m.leaf, .3f), m.leaf, group)
        val n = 8; val turn = r(0f, 6f)
        for (i in 0 until n) {
            val a = turn + i * 2.39996f; val dx = cos(a); val dz = sin(a); val up = r(.9f, 1.9f); val l = high * r(.65f, .95f); val steps = 24; val y0 = y + high * .45f; var px = x; var py = y0; var pz = z; val torn = rnd.nextInt(99)
            for (k in 1..steps) {
                val q = k / steps.toFloat(); val nx = x + dx * l * q; val ny = y0 + l * (up * q - (up * .62f + .30f) * q * q); val nz = z + dz * l * q; val half = l * .19f * sin(PI.toFloat() * (.10f + .88f * q).pow(.8f)).coerceAtLeast(.05f)
                if (q > .14f) for (side in intArrayOf(-1, 1)) { val gap = Fields.at(k / 3, side + 3, torn) < .20f; val f = if (gap) .80f else 1f; val face = side * (dx * lz - dz * lx) * -.7f + ly * .7f + r(-.03f, .03f); val v = rnd.nextFloat() * .5f
                    stroke(nx, ny, nz, nx - dz * side * half * f + dx * half * .35f, ny - half * (.18f + .3f * q) * (if (gap) 1.7f else 1f), nz + dx * side * half * f + dz * half * .35f, l / steps * 1.05f, mix(m.leafShade, m.leaf, .10f + v * .05f), mix(m.leaf, m.grass, v * .45f), here * Fields.step(.15f, .4f, face), 1 + 4, group) }
                stroke(px, py, pz, nx, ny, nz, .02f, mix(m.leafShade, m.leaf, .5f), m.grass, here, 2, group); px = nx; py = ny; pz = nz
            }
        }
    }

    /** Low plants with leaves as large as plates. */
    private fun broad(x: Float, y: Float, z: Float, rad: Float, group: Int) {
        val here = sun(eye, x + lx, y + rad, z + lz); val n = 15; val turn = r(0f, 6f)
        for (i in 0 until n) {
            val a = turn + i * 2.39996f; val q = sqrt((i + 1f) / n); val dx = cos(a); val dz = sin(a); val bx = x + dx * rad * q * .8f; val by = y + rad * (1.15f - .75f * q) * r(.8f, 1.1f); val bz = z + dz * rad * q * .8f; val l = rad * r(.42f, .62f); stroke(x, y, z, bx, by, bz, .016f, m.leafShade, m.leaf, here * .5f, 2, group)
            val ex1 = bx + dx * l; val ey1 = by - l * .32f; val ez1 = bz + dz * l; val v = rnd.nextFloat(); val face = ly * .7f + dx * lx * .5f + dz * lz * .5f + r(-.25f, .2f); val s = here * Fields.step(.2f, .45f, face)
            stroke(bx, by, bz, ex1, ey1, ez1, l * .36f, mix(m.leafShade, m.leaf, v * .14f), mix(m.leaf, m.grass2, v * .8f), s, 0, group); stroke(bx, by + .012f, bz, ex1, ey1 + .012f, ez1, max(.008f, l * .025f), mix(m.leafShade, m.leaf, .4f), m.grass, s, 1, group)
        }
    }

    /** Hibiscus and the like. */
    private fun blossoms(x: Float, y: Float, z: Float, rad: Float, group: Int) { val n = 3 + rnd.nextInt(7); for (i in 0 until n) { val a = r(0f, 6.283f); val q = rad * r(.4f, 1f); val bx = x + cos(a) * q; val by = y + rad * r(.35f, .95f); val bz = z - abs(sin(a)) * q * .9f; val s = sun(eye, bx, by + .1f, bz - .1f); val l = r(.05f, .10f); for (k in 0 until 5) { val c = k * 1.257f + a; stroke(bx, by, bz, bx + cos(c) * l * 1.5f, by + sin(c) * l * 1.5f, bz - .03f, l * .8f, mix(m.bloom, m.shade2, .45f), mix(m.bloom, m.cloud, k * .05f), s, 0, group) }; stroke(bx, by, bz - .05f, bx + .01f, by, bz - .05f, l * .3f, mix(m.grass, m.shade2, .3f), m.grass, s, 2, group) } }

    private fun fern(x: Float, y: Float, z: Float, rad: Float, group: Int) {
        val here = sun(eye, x, y + rad, z)
        for (i in 0 until 9) { val a = i * 2.39996f + r(-.2f, .2f); val dx = cos(a); val dz = sin(a); val up = r(.7f, 1.5f); for (k in 1..13) { val q = k / 13f; val nx = x + dx * rad * q; val ny = y + rad * (up * q - .9f * q * q); val nz = z + dz * rad * q; val l = rad * .3f * (1 - q * .8f); for (s in intArrayOf(-1, 1)) { val v = rnd.nextFloat(); stroke(nx, ny, nz, nx - dz * s * l + dx * l * .3f, ny - l * .2f, nz + dx * s * l + dz * l * .3f, rad * .045f, mix(m.leafShade, m.dark, v * .4f), mix(m.leaf, m.grass2, v), here * (if (v + up * .3f > .55f) 1f else 0f), 0, group) } } }
    }

    /** Grass where one is close enough to see it: it takes the color of the ground it stands on, so that shadows get an edge of blades. */
    private fun blades(much: Float) {
        if (mirrored) return; val t = Ray(); val n = (46000 * much * (w.toFloat() * h / (1000f * unit * 1000f * unit)).coerceIn(.6f, 1.9f)).toInt()
        val tops = if (ground == LAGOON && true) emptyList() else blocks.filter { it.top == GRASS }
        for (i in 0 until n) {
            var x: Float; var y: Float; var z: Float; val g: Int
            if (tops.isNotEmpty()) { val b = tops[rnd.nextInt(tops.size)]; val a = r(-1f, 1f) * b.hx; val c = r(-1f, 1f) * b.hz; x = b.cx + b.a[0] * a + b.a[3] * b.hy + b.a[6] * c; y = b.cy + b.a[1] * a + b.a[4] * b.hy + b.a[7] * c; z = b.cz + b.a[2] * a + b.a[5] * b.hy + b.a[8] * c; g = b.group; if (g == 0) continue }
            else { val q = 2.5f * exp(rnd.nextFloat() * 3.7f); val a = r(-1.05f, 1.05f) * w / focal * .62f; x = ex + (fx + rx * a) * q; z = ez + (fz + rz * a) * q; y = hill(x, z); g = GROUND; if (ground == LAGOON && shore(x, z) + (Fields.fbm(x / 2.2f, z / 1.1f, 71, 3) - .5f) * .09f < .10f) continue }
            val far = max(.5f, (x - ex) * fx + (y - ey) * fy + (z - ez) * fz); val tall = r(.16f, .5f) * (if (Fields.noise(x / 5f, z / 5f, 8) > .62f) 1.8f else 1f); if (tall * focal / far < 2f * unit) continue
            t.cover = 0f; grass(t, x, z, .001f, y); if (t.wet > .2f || t.cover > .35f) continue; val s = sun(t, x, y + .08f, z) * front(x, z); val v = r(-.12f, .16f)
            val sh = col(t.r0 * (1 + v), t.g0 * (1 + v), t.b0 * (1 + v)); val li = col(t.r1 * (1 + v), t.g1 * (1 + v), t.b1 * (1 + v * .8f)); val lean = r(-.35f, .5f) * tall
            if (i % 41 == 0 && !paved && Fields.noise(x / 6f, z / 6f, 12) > .55f) { val c = if (i % 3 == 0) m.grass else m.cloud; stroke(x + lean, y + tall, z, x + lean + .012f, y + tall, z, max(.016f, 1.0f * unit * far / focal), mix(c, m.grassShade, .45f), c, s, 2, g) }
            stroke(x, y - .03f, z, x + lean, y + tall, z + r(-.1f, .1f), max(.012f + tall * .03f, .55f * unit * far / focal), sh, li, s, 1, g)
        }
    }
    private fun col(r: Float, g: Float, bb: Float) = (b(r) shl 16) or (b(g) shl 8) or b(bb)

    private fun lilies(n: Int) { flora.add { if (!mirrored) for (i in 0 until n) { val z = 9f * exp(rnd.nextFloat() * 2f); val x = r(-.6f, .6f) * z; if (Fields.fbm(x / 9f, z / 6f, spec.seed, 3) < .54f || (ground == LAGOON && shore(x, z) > -.05f)) continue; val s = r(.10f, .30f); val v = rnd.nextFloat(); val here = sun(eye, x, .1f, z); stroke(x - s, .02f, z, x + s, .02f, z, s * ey / hypot(z, ey), mix(m.leafShade, m.grassShade, v), mix(m.leaf, m.grass2, v), here, 3, GROUND) } } }

    /** Creepers and small trees on the boxes themselves, where it is green enough. */
    private fun creepers() {
        for (q in blocks) {
            if (q.cells == null || q.hy < 8f) continue; val far = sqrt(sq(q.cx - ex) + sq(q.cz - ez)); val area = 4 * q.hx * q.hy; val c = q.cells; val size = max(.75f, 5f * unit * far / focal)
            val n = (area / (size * size) * .30f * (.3f + spec.growth * 1.3f)).toInt().coerceAtMost(5200)
            for (i in 0 until n) {
                val face = rnd.nextInt(10); val u: Float; val v: Float; val d: Float; var up = 0f; val front = if ((ex - q.cx) * q.a[6] + (ey - q.cy) * q.a[7] + (ez - q.cz) * q.a[8] < 0) -1f else 1f; val side = if ((ex - q.cx) * q.a[0] + (ey - q.cy) * q.a[1] + (ez - q.cz) * q.a[2] < 0) -1f else 1f
                if (face < 6) { u = r(-1f, 1f) * q.hx; v = r(-1f, 1f) * q.hy; d = front * q.hz } else if (face < 8) { u = side * q.hx; v = r(-1f, 1f) * q.hy; d = r(-1f, 1f) * q.hz } else { u = r(-1f, 1f) * q.hx; v = q.hy; d = r(-1f, 1f) * q.hz; up = 1f }
                // it holds on to whatever is still standing
                val ci = ((u + q.hx) / q.sx).toInt().coerceIn(0, q.nx - 1); var cj = ((v + q.hy) / q.sy).toInt().coerceIn(0, q.ny - 1); val ck = ((d + q.hz) / q.sz).toInt().coerceIn(0, q.nz - 1); var yy = v; if (up > 0f) while (cj > 0 && c[ck * q.nx * q.ny + cj * q.nx + ci].toInt() == 0) { cj--; yy -= q.sy }
                val st = c[ck * q.nx * q.ny + cj * q.nx + ci].toInt(); if (st == 0) continue; if (st == 2) up = .6f
                val g = green(q, if (face in 6..7) d + 500 else u, yy, up, q.hy - yy) + r(-.25f, .1f); if (g < .02f) continue
                val x = q.cx + q.a[0] * u + q.a[3] * yy + q.a[6] * d; val y = q.cy + q.a[1] * u + q.a[4] * yy + q.a[7] * d; val z = q.cz + q.a[2] * u + q.a[5] * yy + q.a[8] * d; if (y < .3f && ground != NONE) continue
                if (up > 0f && i % 9 == 0 && size < 2.5f && g > .3f) { if (i % 2 == 0) palm(x, y, z, r(4f, 8f), q.group) else tree(x, y, z, r(3f, 7.5f), q.group) }
                else tuft(x, y - size * .2f, z, size * r(.55f, 1.25f) * (.7f + g.coerceAtMost(1f) * .6f), .85f, q.group, .5f, .35f)
                if (i % 31 == 0 && size < 2f) blossoms(x, y - .4f, z, size * .8f, q.group)
                if (i % 23 == 0 && g > .1f && y > 7f) { var ay = y; var k = 0; val len = r(3f, 14f); while (k < 14 && ay > 1.2f) { val by = ay - len / 14; stroke(x, ay, z, x + r(-.12f, .12f), by, z, .05f, m.leafShade, m.leaf, 0f, 2, q.group); if (k % 2 == 0) tuft(x, by, z, .4f, 1f, q.group, .5f, .5f); ay = by; k++ } }
            }
        }
    }

    /** Lays the strokes of a group into its sheet, nearest on top. */
    private fun lay(s: Sheet, q: Strokes) {
        if (q.n == 0) return; val order = LongArray(q.n) { ((1e6f - q.f[it * 8 + 5]).toRawBits().toLong() shl 32) or it.toLong() }; order.sort(); val f = q.f; val c = q.c; val bands = 16
        IntStream.range(0, bands).parallel().forEach { band ->
            val top = h * band / bands; val end = h * (band + 1) / bands
            for (o in order) {
                val i = (o and 0xFFFFFFFFL).toInt(); val e = i * 8; val x0 = f[e]; val y0 = f[e + 1]; val x1 = f[e + 2]; val y1 = f[e + 3]; val kind = f[e + 6].toInt(); var r = f[e + 4]; var thin = 1f; if (r < .55f) { thin = max(.35f, r / .55f); r = .55f }; val z = f[e + 5]
                val ya = max(top, floor(min(y0, y1) - r - 1).toInt()); val yb = min(end - 1, ceil(max(y0, y1) + r + 1).toInt()); if (ya > yb) continue; val xa = max(0, floor(min(x0, x1) - r - 1).toInt()); val xb = min(w - 1, ceil(max(x0, x1) + r + 1).toInt())
                val dx = x1 - x0; val dy = y1 - y0; val l2 = dx * dx + dy * dy + 1e-4f; val sh = c[i * 3]; val li = c[i * 3 + 1]; val sa = c[i * 3 + 2]; val sun = sa ushr 8; val air = sa and 255
                for (y in ya..yb) for (x in xa..xb) {
                    val p = x + .5f - x0; val g = y + .5f - y0; val t = ((p * dx + g * dy) / l2); val k = t.coerceIn(0f, 1f); val a = p - dx * k; val b2 = g - dy * k; val d = sqrt(a * a + b2 * b2)
                    val wide = when (kind) { 0 -> r * sqrt(max(0f, 1 - sq(2 * k - .85f) / 1.32f)); 1 -> r * (1 - k * .85f); 5 -> r * (1 - sq(max(0f, k - .72f) / .28f) * .75f); 3 -> r * sqrt(max(0f, 1 - sq(2 * k - 1))); else -> r }
                    val cover = (wide - d + .5f).coerceIn(0f, 1f) * thin; if (cover <= .02f) continue
                    val n = y * w + x; if (s.z[n] < z * .9985f - .05f) continue
                    val was = s.base[n]; val oa = was ushr 24; val q1 = (cover * 256).toInt(); if (q1 >= 250 || oa == 0) { s.base[n] = ((if (oa == 0) (cover * 255).toInt() else 255) shl 24) or sh; s.lit[n] = (sun shl 24) or li; s.air[n] = air.toByte(); s.wet!![n] = 0; if (cover > .5f) s.z[n] = z }
                    else { val na = oa + ((255 - oa) * q1 shr 8); s.base[n] = (na shl 24) or over(was, sh, q1); val ol = s.lit[n]; s.lit[n] = (((ol ushr 24) + (((sun - (ol ushr 24)) * q1) shr 8)) shl 24) or over(ol, li, q1); val oair = s.air[n].toInt() and 255; s.air[n] = (oair + (((air - oair) * q1) shr 8)).toByte(); s.wet!![n] = ((s.wet[n].toInt() and 255) * (256 - q1) shr 8).toByte(); if (q1 > 128) s.z[n] = min(s.z[n], z) }
                }
            }
        }
    }
    private fun over(a: Int, b: Int, k: Int): Int { val rb = (a and 0xFF00FF) + ((((b and 0xFF00FF) - (a and 0xFF00FF)) * k) shr 8); val g = (a and 0xFF00) + ((((b and 0xFF00) - (a and 0xFF00)) * k) shr 8); val r0 = (a ushr 16 and 255); val b0 = a and 255; val r1 = b ushr 16 and 255; val b1 = b and 255; return ((r0 + ((r1 - r0) * k shr 8)) shl 16) or (g and 0xFF00) or (b0 + ((b1 - b0) * k shr 8)) }

    // ---------------------------------------------------------------- finished layers

    private class Stopped : RuntimeException() { override fun fillInStackTrace() = this }
    private var stop: () -> Boolean = { false }; private var apart = true
    private fun check() { if (stop()) throw Stopped() }

    /**
     * Hands over all layers from the back to the front, one by one. [apart]: sunlight and fog as layers of their own.
     * False if [stop] said that nobody wants them any more.
     */
    fun paint(apart: Boolean = true, stop: () -> Boolean = { false }, out: (Plate) -> Unit): Boolean { if (stage != null) return stage.paint(apart, stop, out); if (beach != null) return beach.paint(stop, out); this.stop = stop; this.apart = apart; return try { work(out); true } catch (e: Stopped) { false } }

    /** Everything in one picture, or nothing if it was stopped. */
    fun picture(stop: () -> Boolean = { false }): IntArray? {
        val o = IntArray(w * h)
        return if (paint(false, stop) { p -> rows { y -> for (n in y * w until (y + 1) * w) { val c = p.px[n]; val a = c ushr 24; if (a == 0) continue; val u = o[n]; val b = u ushr 24; if (a == 255 || b == 0) { o[n] = c; continue }
            val all = a + b * (255 - a) / 255; val k = a * 256 / all; o[n] = (all shl 24) or over(u, c, k) } } }) o else null
    }

    private fun work(give: (Plate) -> Unit) {
        val out = object { fun add(p: Plate) { check(); give(p) } }
        for (b in blocks) b.light(); Fields.warm(); check()
        val sky = Heavens(spec, w, h, focal, floatArrayOf(rx, ry, rz, ux, uy, uz, fx, fy, fz), floatArrayOf(lx, ly, lz)); val bare = spec.place == Place.RUIN
        val air = if (bare) IntArray(0) else sky.air(); val clouds = if (bare) IntArray(0) else sky.clouds()
        if (!bare) { out.add(Plate("Sky", air)); out.add(Plate("Clouds", clouds)) }
        if (spec.place == Place.SKY) return
        val wet = ground == WATER || ground == LAGOON || paved; var mirror: IntArray? = null
        val seed = rnd.nextLong()
        fun grow() { strokes = Array(4) { Strokes() }; for ((i, f) in flora.withIndex()) { rnd.setSeed(seed + i * 7907L); f(); check() }; rnd.setSeed(seed - 1); creepers(); check() }
        if (wet) { mirrored = true; grow(); val s = Sheet(); pass(s, -1, true); for (q in 0..2) lay(s, strokes[q]); mirrored = false; mirror = IntArray(w * h); val i = mirror; rows { y -> for (x in 0 until w) { val n = y * w + x; i[n] = blend(s, n, sky.mirrored(x, y, air, clouds)) } } }
        grow()
        if (ground != NONE) { val s = Sheet(); pass(s, -2, false); mirror?.let { shine(s, it) }; lay(s, strokes[GROUND]); see(s); add(out::add, s, if (ground == WATER || ground == LAGOON) "Water" else if (hills > 0f) "Hills" else "Ground") }
        for (g in 0..2) {
            if (blocks.none { it.group == g } && peaks.none { it.group == g } && strokes[g].n == 0) continue
            val s = Sheet(); pass(s, g, false)
            if (hills > 0f) hide(s)
            lay(s, strokes[g]); strokes[g] = Strokes(); see(s); add(out::add, s, if (bare) "Ruin" else arrayOf("Far", "Middle", "Near")[g])
            if (!bare && g < 2 && spec.mist > .02f && (blocks.any { it.group == g } || peaks.any { it.group == g })) out.add(Plate(if (g == 0) "Mist, far" else "Mist", mist(g)))
        }
        if (!bare && spec.beams > .02f) out.add(Plate("Sunbeams", beams()))
        rnd.setSeed(seed - 2); if (!bare) out.add(Plate("Birds", birds()))
    }

    /** Mist that lies in front of a group of buildings, as banks with a ragged top. */
    private fun mist(g: Int): IntArray {
        val o = IntArray(w * h); val near = min(blocks.filter { it.group == g && it.cells != null }.ifEmpty { blocks.filter { it.group == g } }.minOfOrNull { max(20f, hypot(it.cx - ex, it.cz - ez) - it.reach * .45f) } ?: 1e9f, peaks.filter { it.group == g }.minOfOrNull { max(30f, hypot(it.cx - ex, it.cz - ez) - it.wide) } ?: 1e9f); val top = (9f + near * .075f) * high.pow(.6f); val c = mix(m.fog, m.cloud, .62f); val s = spec.seed + 300 + g; val wide = 18f + near * .22f
        rows { y -> for (x in 0 until w) {
            val u = (x + .5f - w * .5f) / focal; val v = (h * .5f - y - .5f) / focal; val dx = fx + rx * u + ux * v; val dy = fy + ry * u + uy * v; val dz = fz + rz * u + uz * v; val k = near / max(1e-3f, hypot(dx, dz)); val e = ey + dy * k; if (e > top * 2.6f || e < -near * .2f) continue
            val a = atan2(dx, dz) * near; val n = Fields.fbm(a / wide, e / (wide * .34f), s, 5); val b = Fields.fbm(a / wide * .35f + 7, e / wide * .3f, s + 9, 3); val lip = top * (.15f + 2.1f * n * b * 1.7f); val body = 1 - Fields.step(lip * .25f, lip * 1.25f, max(e, 0f)); val foot = if (e < 0f) Fields.step(-near * .10f, 0f, e) else 1f
            val q = spec.mist * 1.15f * body * foot * (.35f + .9f * b); if (q > .004f) o[y * w + x] = ((min(.94f, q) * 255).toInt() shl 24) or c
        } }
        return o
    }

    /** How far one sees, for every few pixels. */
    private val grain = max(3, (min(w, h) / 130f).roundToInt()); private val gw = w / grain + 2; private val gh = h / grain + 2; private val depth = FloatArray(gw * gh) { 1e9f }
    private fun see(s: Sheet) { for (j in 0 until gh) for (i in 0 until gw) { val n = min(h - 1, j * grain) * w + min(w - 1, i * grain); if (s.base[n] ushr 24 > 128) depth[j * gw + i] = min(depth[j * gw + i], s.z[n]) } }

    /** Light on the dust in the air: along every ray, how much of the way lies in the sun. */
    private fun beams(): IntArray {
        val q = FloatArray(gw * gh); val far = min(sight * .8f, 300f); val steps = 22
        IntStream.range(0, gh).parallel().forEach { j -> withRay { t -> if (!stop()) for (i in 0 until gw) {
            val u = (i * grain - w * .5f) / focal; val v = (h * .5f - j * grain) / focal; var dx = fx + rx * u + ux * v; var dy = fy + ry * u + uy * v; var dz = fz + rz * u + uz * v; val l = 1 / sqrt(dx * dx + dy * dy + dz * dz); dx *= l; dy *= l; dz *= l
            val end = min(depth[j * gw + i], far); var sum = 0f; var all = 0f; val o = Fields.at(i, j, 77)
            for (k in 0 until steps) { val d = 5f + (end - 5f) * (k + o) / steps; val a = 1 - .55f * d / far; all += a; if (sun(t, ex + dx * d, ey + dy * d, ez + dz * d) > 0f) sum += a }
            // the closer things are, the less air there is to shine
            q[j * gw + i] = sum / all * Fields.step(0f, far * .8f, end) * (.72f + .28f * (dx * lx + dy * ly + dz * lz))
        } } }
        check(); var a = q; repeat(2) { val b = FloatArray(a.size); for (j in 0 until gh) for (i in 0 until gw) { var s = 0f; var n = 0f; for (y in -1..1) for (x in -1..1) { val c = i + x; val d = j + y; if (c < 0 || d < 0 || c >= gw || d >= gh) continue; val k = if (x == 0 && y == 0) 4f else if (x == 0 || y == 0) 2f else 1f; s += a[d * gw + c] * k; n += k }; b[j * gw + i] = s / n }; a = b }
        // what shines everywhere alike is no beam
        val sorted = a.sortedArray(); val low = sorted[a.size * 6 / 10] * .88f; val c = mix(m.lit, m.grass, .12f); val o = IntArray(w * h)
        rows { y -> val gy = y / grain.toFloat(); val j = gy.toInt(); val v = gy - j; for (x in 0 until w) { val gx = x / grain.toFloat(); val i = gx.toInt(); val u = gx - i; val n = j * gw + i; val p = a[n] + (a[n + 1] - a[n]) * u; val b = a[n + gw] + (a[n + gw + 1] - a[n + gw]) * u; val k = ((p + (b - p) * v - low) * spec.beams * 1.9f).coerceIn(0f, .75f) + (Fields.at(x, y, 9) - .5f) * .006f; if (k > .004f) o[y * w + x] = ((k * 255).toInt() shl 24) or c } }
        return o
    }

    /** A flock far away, white against whatever is dark. */
    private fun birds(): IntArray {
        val o = Sheet(); val q = Strokes(); val cx = w * r(.25f, .75f); val cy = h * r(.22f, .5f); val n = 26 + rnd.nextInt(30)
        for (i in 0 until n) { val a = rnd.nextGaussian().toFloat(); val b = rnd.nextGaussian().toFloat(); val x = cx + (a + b * .5f) * 95f * unit; val y = cy + (b - a * .3f) * 38f * unit; val s = r(2.2f, 5.5f) * unit * (if (i % 11 == 0) 1.9f else 1f); val up = r(-.5f, .9f); val d = r(-.35f, .35f); for (k in intArrayOf(-1, 1)) q.add(x, y, x + k * s, y - s * up + k * s * d, s * .24f, 1f, 0f, 0f, m.cloud, m.cloud, 0) }
        lay(o, q); return o.base
    }

    /** What lies behind the hills cannot be seen. */
    private fun hide(s: Sheet) = rows { y -> for (x in 0 until w) { val n = y * w + x; if (s.base[n] == 0) continue; val u = (x + .5f - w * .5f) / focal; val v = (h * .5f - y - .5f) / focal; var dx = fx + rx * u + ux * v; var dy = fy + ry * u + uy * v; var dz = fz + rz * u + uz * v; val l = 1 / sqrt(dx * dx + dy * dy + dz * dz); dx *= l; dy *= l; dz *= l; val d = land(ex, ey, ez, dx, dy, dz); if (d in 0f..s.z[n]) { s.base[n] = 0; s.lit[n] = 0; s.z[n] = d } } }

    /** The sheet over something, as one color. */
    private fun blend(s: Sheet, n: Int, under: Int): Int { val a = s.base[n] ushr 24; return if (a == 0) under else over(under, blend(s, n), a + (a shr 7)) }
    private fun blend(s: Sheet, n: Int): Int { val c = over(s.base[n], s.lit[n], (s.lit[n] ushr 24) + (s.lit[n] ushr 31)); val f = s.air[n].toInt() and 255; return over(c, m.fog, f + (f shr 7)) }

    /** Water takes its color from what it mirrors, broken up by small waves. */
    private fun shine(s: Sheet, mirror: IntArray) = rows { y ->
        for (x in 0 until w) {
            val n = y * w + x; val wet = (s.wet!![n].toInt() and 255) / 255f; if (wet <= 0f) continue
            val far = s.z[n]; val u = (x + .5f - w * .5f) / focal; val v = (h * .5f - y - .5f) / focal; val px = ex + (fx + rx * u + ux * v) * far; val pz = ez + (fz + rz * u + uz * v) * far; val calm = if (paved) .16f else 1f
            // long low waves, and short ones close by; far away they lie so close together that the picture smears
            val k = 1 / (1 + far / 60f); val a = (Fields.noise(px / 2.6f, pz / .55f, 21) - .5f) * k + (Fields.noise(px / 7f, pz / 1.7f, 22) - .5f) * .9f; val e = (Fields.noise(px / 1.1f + 9, pz / .3f, 23) - .5f) * k * k
            val dx = (a * 9f + e * 14f) * unit * calm; val dy = (a * 20f + e * 14f) * unit * calm; val smear = (2f + 11f * Fields.step(14f, 90f, far)) * unit * calm; var rr = 0; var gg = 0; var bb = 0
            for (q in -2..2) { val sx = (x + dx + q * smear * .14f).toInt().coerceIn(0, w - 1); val sy = (y + dy + q * smear * .5f).toInt().coerceIn(0, h - 1); val c = mirror[sy * w + sx]; rr += c ushr 16 and 255; gg += c ushr 8 and 255; bb += c and 255 }
            val c = ((rr / 5) shl 16) or ((gg / 5) shl 8) or (bb / 5)
            // looked at steeply, one sees into it
            val dn = abs((fy + ry * u + uy * v) / sqrt(1 + u * u + v * v)); val into = if (ground == LAGOON) (.34f + 1.25f * dn).coerceIn(0f, .90f) else (.20f + .55f * dn).coerceIn(0f, .75f); var r = over(c, if (paved) m.water else s.base[n] and 0xFFFFFF, (into * 256).toInt())
            // glints
            val g = Fields.step(.80f, .86f, Fields.noise(px / 3.2f, pz / .34f, 25) * .7f + Fields.noise(px / .9f, pz / .16f, 26) * .3f) * calm; if (g > 0f) r = over(r, m.cloud, (g * 150).toInt())
            s.base[n] = (s.base[n] and 0xFF000000.toInt()) or over(s.base[n], r, (wet * 256).toInt()); s.lit[n] = (((s.lit[n] ushr 24) * (1 - wet)).toInt() shl 24) or (s.lit[n] and 0xFFFFFF); s.air[n] = ((s.air[n].toInt() and 255) * (1 - wet * .55f)).toInt().toByte()
        }
    }

    private fun add(out: (Plate) -> Unit, s: Sheet, name: String) {
        check()
        // paint is never quite even
        rows { y -> for (x in 0 until w) { val n = y * w + x; if (s.base[n] ushr 24 == 0) continue; val k = 1f + (Fields.tex(Fields.scraps, (x + y * .3f) / unit * .7f, (y - x * .1f) / unit * .9f) - .5f) * .022f + (Fields.at(x, y, 6) - .5f) * .04f; s.base[n] = (s.base[n] and 0xFF000000.toInt()) or col((s.base[n] ushr 16 and 255) * k, (s.base[n] ushr 8 and 255) * k, (s.base[n] and 255) * k); s.lit[n] = (s.lit[n] and 0xFF000000.toInt()) or col((s.lit[n] ushr 16 and 255) * k, (s.lit[n] ushr 8 and 255) * k, (s.lit[n] and 255) * k) } }
        if (!apart) { out(Plate(name, IntArray(w * h) { n -> val a = s.base[n]; if (a ushr 24 == 0) 0 else (a and 0xFF000000.toInt()) or blend(s, n) })); return }
        // nothing is kept where there is nothing to hold it
        out(Plate(name, s.base)); rows { y -> for (n in y * w until (y + 1) * w) if (s.base[n] ushr 24 == 0) { s.lit[n] = 0; s.air[n] = 0 } }; out(Plate("$name: sunlight", s.lit, true)); val f = m.fog; out(Plate("$name: fog", IntArray(w * h) { val a = s.air[it].toInt() and 255; if (a == 0) 0 else (a shl 24) or f }, true))
    }

    /** Where lines that run along, up and into the main building meet, in pixels: three pairs of x and y. */
    fun vanishing(): FloatArray {
        if (stage != null) return stage.vanishing(); if (beach != null) return beach.vanishing()
        val b = blocks.firstOrNull { it.cells != null } ?: blocks.firstOrNull(); val o = FloatArray(6)
        for (i in 0..2) { val j = if (i == 0) 0 else if (i == 1) 6 else 3; val x = b?.a?.get(j) ?: if (i == 0) 1f else 0f; val y = b?.a?.get(j + 1) ?: if (i == 2) 1f else 0f; val z = b?.a?.get(j + 2) ?: if (i == 1) 1f else 0f
            var c = x * fx + y * fy + z * fz; if (abs(c) < .02f) c = if (c < 0) -.02f else .02f; o[i * 2] = w * .5f + focal * (x * rx + y * ry + z * rz) / c; o[i * 2 + 1] = h * .5f - focal * (x * ux + y * uy + z * uz) / c }
        return o
    }

    private companion object {
        const val NONE = 0; const val GRASS = 1; const val WATER = 2; const val STONE = 3; const val LAGOON = 5; const val GROUND = 3
        const val WINDOWS = 0; const val BALCONIES = 1; const val GALLERY = 2; const val FRAME = 3; const val PLAIN = 4; const val INNER = 5
    }
}
