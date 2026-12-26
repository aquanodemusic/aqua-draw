package com.wavecurve.draw.engine

import com.wavecurve.draw.R
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max

/**
 * Pressure to thickness transfer curve: four points joined by a monotone cubic, so it never
 * overshoots between them. x is pen pressure (0..1), y the share of the full pen width (0..1).
 */
class PressureCurve(vararg pts: Float) {
    val x = FloatArray(4)
    val y = FloatArray(4)
    private val lut = FloatArray(257)

    init { set(*pts) }

    fun set(vararg pts: Float) {
        for (i in 0 until 4) { x[i] = pts[i * 2]; y[i] = pts[i * 2 + 1] }
        rebuild()
    }

    fun get(): FloatArray = FloatArray(8) { if (it % 2 == 0) x[it / 2] else y[it / 2] }

    fun move(i: Int, nx: Float, ny: Float) {
        y[i] = ny.coerceIn(0f, 1f)
        if (i == 1) x[1] = nx.coerceIn(0.05f, x[2] - 0.08f)
        if (i == 2) x[2] = nx.coerceIn(x[1] + 0.08f, 0.95f)
        rebuild()
    }

    private fun rebuild() {
        val d = FloatArray(3) { (y[it + 1] - y[it]) / (x[it + 1] - x[it]) }
        val m = FloatArray(4)
        m[0] = d[0]; m[3] = d[2]
        for (i in 1..2) m[i] = if (d[i - 1] * d[i] <= 0) 0f else 2 * d[i - 1] * d[i] / (d[i - 1] + d[i])
        var s = 0
        for (i in 0..256) {
            val t = i / 256f
            while (s < 2 && t > x[s + 1]) s++
            val h = x[s + 1] - x[s]; val u = ((t - x[s]) / h).coerceIn(0f, 1f)
            val u2 = u * u; val u3 = u2 * u
            lut[i] = ((2 * u3 - 3 * u2 + 1) * y[s] + (u3 - 2 * u2 + u) * h * m[s] +
                    (-2 * u3 + 3 * u2) * y[s + 1] + (u3 - u2) * h * m[s + 1]).coerceIn(0f, 1f)
        }
    }

    operator fun invoke(p: Float): Float {
        val f = p.coerceIn(0f, 1f) * 256f
        val i = f.toInt().coerceAtMost(255)
        return lut[i] + (lut[i + 1] - lut[i]) * (f - i)
    }
}

/**
 * How a pen touches the paper. [stamps]: dabbed along the line instead of swept.
 * [reworks]: moves or softens paint that is already there instead of adding color.
 */
enum class Tip(val stamps: Boolean = false, val reworks: Boolean = false) {
    SOLID, GRAIN, CRAYON, NIB, WATER, CRINKLE, BRISTLE, BARK, GLOSS, PALM, HAIR, OIL, CONCRETE, CRUST, IRON, NET, SURF, WASH, CANVAS, LEAD, VEIL,
    SPRAY(stamps = true), SPATTER(stamps = true), CLOUD(stamps = true), SCATTER(stamps = true), VINE(stamps = true), GRASS(stamps = true), LEAVES(stamps = true), RIPPLE(stamps = true), WISP(stamps = true), SPARK(stamps = true), BUBBLE(stamps = true), DRIP(stamps = true), WINDOWS(stamps = true), CUMULUS(stamps = true), CROWN(stamps = true), FRUIT(stamps = true),
    LINER(stamps = true), SPRINKLE(stamps = true), STAIN(stamps = true), SPLASH(stamps = true), GLOW(stamps = true),
    BLUR(true, true), SMUDGE(true, true), WARP(true, true), MIRROR(reworks = true), ENHANCE(reworks = true);
    /** Prints that differ from each other in tone. */
    val varied get() = this == CLOUD || this == SCATTER || this == GRASS || this == LEAVES || this == RIPPLE || this == WISP || this == SPARK || this == BUBBLE || this == WINDOWS || this == VINE
    /** Every pixel carries a tone of its own. */
    val toned get() = varied || this == BARK || this == GLOSS || this == PALM || this == HAIR || this == OIL || this == CONCRETE || this == IRON || this == CUMULUS || this == CROWN || this == FRUIT
    /** What the paper does to the paint decides how much of it stays. */
    val settles get() = this == WASH || this == CANVAS || this == LEAD
    val grainy get() = this == GRAIN || this == CRAYON
}

/** A pen with its settings. [dp] sizes make a pen look equally thick on every screen by default. */
class Brush(
    val id: String, val label: String, val icon: Int, val tip: Tip, val erases: Boolean,
    private val dp: Float, private val defOpacity: Float, private val defSoftness: Float,
    private val defPressureOpacity: Boolean, val opacityFloor: Float, private val defAmount: Float,
    private vararg val defCurve: Float
) {
    var size = dp            // diameter at full pressure, canvas pixels (set by reset)
    var opacity = defOpacity
    var softness = defSoftness
    var pressureOpacity = defPressureOpacity
    /** Blur or smudge strength 0..1; angle of the calligraphy nib (0..180 degrees); shape of the scatter pen and of the sparkles; kind of deformation; how much strands of hair differ; how thick oil paint lies; how worn concrete is; how many windows are lit; how strongly pigment gathers; how large dots, stains and drops are; how soon a glow gets bright. */
    var amount = defAmount
    var blend = PenBlend.NORMAL
    /** Concrete as one surface that follows the pen (0), or in rectangular blocks (1). Windows (0) or balconies (1). Birds (1) instead of what [amount] says for the scatter pen. */
    var form = 0
    /** For the paper pen: how strongly its bumps show, and how large they are. 1 is how they were made, as for the paper of a drawing. */
    var crinkle = 1f; var grainSize = 1f
    val curve = PressureCurve(*defCurve)

    fun reset(density: Float) {
        size = Math.round(dp * density).toFloat().coerceAtLeast(1f)
        opacity = defOpacity; softness = defSoftness; pressureOpacity = defPressureOpacity; amount = defAmount; blend = PenBlend.NORMAL; form = if (tip == Tip.ENHANCE) 1 else 0; crinkle = 1f; grainSize = 1f
        curve.set(*defCurve)
    }

    /** The smudge finger carries all the paint under it around, which has its limits. */
    val maxSize get() = if (tip == Tip.SMUDGE) 600f else MAX_SIZE

    /** What the enhancing pen does to the colors below it. [form]: hue (0), saturation (1) or brightness (2); [amount]: by which of the [STEPS]. */
    val enhances: Tone get() { val v = STEPS[Math.round(amount * (STEPS.size - 1)).coerceIn(STEPS.indices)] / 100f; return when (form) { 0 -> Tone(hue = v * 360); 1 -> Tone(saturation = v); else -> Tone(brightness = v) } }

    fun resetCurve() = curve.set(*defCurve)

    /** How wide the pen is at the lightest touch and at full pressure, in pixels of the canvas. */
    val lightest get() = size * curve.y[0]
    val fullest get() = size * curve.y[3]
    /** The way the curve takes between its two ends, as shares of the difference between them. */
    fun bend(): FloatArray { val a = curve.y[0]; val d = curve.y[3] - a; return if (abs(d) < .02f) floatArrayOf(curve.x[1], curve.x[2]) else floatArrayOf((curve.y[1] - a) / d, (curve.y[2] - a) / d) }
    /** Sets both widths and keeps the [bend] between them. The pen may also get thinner under pressure. */
    fun span(light: Float, full: Float, bend: FloatArray = bend()) {
        val s = max(light, full).coerceIn(.5f, maxSize); val a = (light / s).coerceIn(0f, 1f); val b = (full / s).coerceIn(0f, 1f); size = s
        curve.set(0f, a, curve.x[1], (a + (b - a) * bend[0]).coerceIn(0f, 1f), curve.x[2], (a + (b - a) * bend[1]).coerceIn(0f, 1f), 1f, b)
    }

    fun alphaAt(p: Float): Float = if (pressureOpacity) opacityFloor + (1 - opacityFloor) * p else 1f

    fun toJson(): JSONObject = JSONObject().put("size", size.toDouble()).put("opacity", opacity.toDouble())
        .put("softness", softness.toDouble()).put("pressureOpacity", pressureOpacity).put("amount", amount.toDouble()).put("blend", blend.name).put("form", form).put("crinkle", crinkle.toDouble()).put("grainSize", grainSize.toDouble())
        .put("curve", JSONArray().also { a -> curve.get().forEach { a.put(it.toDouble()) } })

    fun fromJson(o: JSONObject) {
        size = o.optDouble("size", size.toDouble()).toFloat()
        opacity = o.optDouble("opacity", opacity.toDouble()).toFloat()
        softness = o.optDouble("softness", softness.toDouble()).toFloat()
        pressureOpacity = o.optBoolean("pressureOpacity", pressureOpacity)
        amount = o.optDouble("amount", amount.toDouble()).toFloat()
        blend = PenBlend.of(o.optString("blend")); form = o.optInt("form"); crinkle = o.optDouble("crinkle", 1.0).toFloat(); grainSize = o.optDouble("grainSize", 1.0).toFloat()
        o.optJSONArray("curve")?.let { a -> if (a.length() == 8) curve.set(*FloatArray(8) { a.getDouble(it).toFloat() }) }
    }

    companion object {
        const val MAX_SIZE = 2000f
        /** By how many percent the enhancing pen changes colors with one stroke. */
        val STEPS = intArrayOf(-10, -5, 5, 10)

        fun all(density: Float): List<Brush> = listOf(
            // id, name, icon, tip, erases, size in dp, opacity, softness, pressure drives opacity, least opacity, amount, curve
            Brush("ballpoint", "Ballpoint", R.drawable.ic_pen, Tip.SOLID, false, 7.1f, 1f, 0f, false, .62f, 0f, 0f, .21f, .3f, .76f, .65f, .92f, 1f, 1f),
            Brush("round", "Round", R.drawable.ic_round, Tip.SOLID, false, 8f, 1f, 0f, false, .62f, 0f, 0f, .94f, .33f, .97f, .67f, .99f, 1f, 1f),
            Brush("pencil", "Pencil", R.drawable.ic_pencil, Tip.GRAIN, false, 3.2f, .9f, .25f, false, .12f, 0f, 0f, .40f, .35f, .62f, .7f, .86f, 1f, 1f),
            Brush("lead", "Soft pencil", R.drawable.ic_lead, Tip.LEAD, false, 5.2f, .85f, .1f, false, .4f, 0f, 0f, .70f, .33f, .82f, .67f, .94f, 1f, 1f),
            Brush("fineliner", "Fineliner", R.drawable.ic_fineliner, Tip.SOLID, false, 4.27f, 1f, 0f, false, .5f, 0f, 0f, .05f, .32f, .995f, .64f, 1f, 1f, 1f),
            Brush("liner", "Liquid liner", R.drawable.ic_liner, Tip.LINER, false, 20f, .8f, 0f, true, .05f, .35f, 0f, .30f, .33f, .55f, .67f, .80f, 1f, 1f),
            Brush("ink", "Ink brush", R.drawable.ic_brush, Tip.SOLID, false, 9f, 1f, 0f, false, .5f, 0f, 0f, .03f, .35f, .20f, .72f, .62f, 1f, 1f),
            Brush("nib", "Calligraphy", R.drawable.ic_nib, Tip.NIB, false, 8f, 1f, 0f, false, .5f, .22f, 0f, .55f, .33f, .78f, .67f, .93f, 1f, 1f),
            Brush("marker", "Marker", R.drawable.ic_marker, Tip.SOLID, false, 13f, .42f, .06f, false, .5f, 0f, 0f, .85f, .33f, .92f, .67f, .97f, 1f, 1f),
            Brush("water", "Watercolor", R.drawable.ic_droplet, Tip.WATER, false, 24f, .75f, .55f, false, 1f, 0f, 0f, .35f, .33f, .62f, .67f, .85f, 1f, 1f),
            Brush("wash", "Soft watercolor", R.drawable.ic_wash, Tip.WASH, false, 72f, .9f, .75f, false, 1f, .5f, 0f, .60f, .33f, .78f, .67f, .92f, 1f, 1f),
            Brush("veil", "Watercolor brush", R.drawable.ic_veil, Tip.VEIL, false, 34f, .25f, .5f, false, 1f, .5f, 0f, .35f, .33f, .72f, .67f, .92f, 1f, 1f),
            Brush("stain", "Water stains", R.drawable.ic_stain, Tip.STAIN, false, 60f, .75f, .15f, false, .3f, .5f, 0f, .30f, .33f, .60f, .67f, .85f, 1f, 1f),
            Brush("splash", "Splashes", R.drawable.ic_splash, Tip.SPLASH, false, 90f, .30f, .5f, false, .3f, .5f, 0f, .40f, .33f, .65f, .67f, .85f, 1f, 1f),
            Brush("bristle", "Dry brush", R.drawable.ic_paintbrush, Tip.BRISTLE, false, 16f, .95f, .08f, false, 1f, 0f, 0f, .55f, .33f, .75f, .67f, .92f, 1f, 1f),
            Brush("oil", "Oil paint", R.drawable.ic_oil, Tip.OIL, false, 30f, 1f, .1f, false, 1f, .55f, 0f, .55f, .33f, .75f, .67f, .92f, 1f, 1f),
            Brush("canvas", "Canvas oil", R.drawable.ic_canvas, Tip.CANVAS, false, 40f, .85f, .7f, true, .25f, 0f, 0f, .75f, .33f, .86f, .67f, .95f, 1f, 1f),
            Brush("crayon", "Crayon", R.drawable.ic_crayon, Tip.CRAYON, false, 7f, 1f, .15f, false, .25f, 0f, 0f, .60f, .33f, .78f, .67f, .92f, 1f, 1f),
            Brush("airbrush", "Airbrush", R.drawable.ic_spray, Tip.SPRAY, false, 44f, .85f, 1f, false, .06f, 0f, 0f, .80f, .33f, .88f, .67f, .95f, 1f, 1f),
            Brush("spatter", "Spray", R.drawable.ic_spray, Tip.SPATTER, false, 48f, 1f, 0f, false, .2f, 0f, 0f, .45f, .33f, .70f, .67f, .88f, 1f, 1f),
            Brush("sprinkle", "Sprinkles", R.drawable.ic_sprinkle, Tip.SPRINKLE, false, 52f, .48f, .5f, false, .3f, .4f, 0f, .60f, .33f, .78f, .67f, .92f, 1f, 1f),
            Brush("cloud", "Cloud", R.drawable.ic_cloud, Tip.CLOUD, false, 90f, 1f, .8f, false, .15f, 0f, 0f, .45f, .33f, .70f, .67f, .88f, 1f, 1f),
            Brush("cumulus", "Billows", R.drawable.ic_cumulus, Tip.CUMULUS, false, 110f, 1f, .5f, false, 1f, .5f, 0f, .45f, .33f, .70f, .67f, .88f, 1f, 1f),
            Brush("crinkle", "Paper", R.drawable.ic_crinkle, Tip.CRINKLE, false, 56f, .8f, .35f, false, 1f, 0f, 0f, .60f, .33f, .78f, .67f, .92f, 1f, 1f),
            Brush("concrete", "Concrete", R.drawable.ic_concrete, Tip.CONCRETE, false, 60f, 1f, .1f, false, 1f, .5f, 0f, .60f, .33f, .78f, .67f, .92f, 1f, 1f),
            Brush("crust", "Weathered", R.drawable.ic_crust, Tip.CRUST, false, 70f, .85f, .15f, false, 1f, .45f, 0f, .60f, .33f, .78f, .67f, .92f, 1f, 1f),
            Brush("iron", "Corrugated iron", R.drawable.ic_iron, Tip.IRON, false, 90f, 1f, 0f, false, 1f, .5f, 0f, .60f, .33f, .78f, .67f, .92f, 1f, 1f),
            Brush("scatter", "Scatter", R.drawable.ic_scatter, Tip.SCATTER, false, 56f, .9f, 0f, false, .3f, .5f, 0f, .40f, .33f, .65f, .67f, .85f, 1f, 1f),
            Brush("grass", "Grass", R.drawable.ic_sprout, Tip.GRASS, false, 44f, .85f, 0f, false, .3f, 0f, 0f, .30f, .33f, .60f, .67f, .85f, 1f, 1f),
            Brush("leaves", "Foliage", R.drawable.ic_leaf, Tip.LEAVES, false, 52f, .9f, 0f, false, .3f, 0f, 0f, .35f, .33f, .65f, .67f, .85f, 1f, 1f),
            Brush("crown", "Tree crown", R.drawable.ic_crown, Tip.CROWN, false, 70f, 1f, 0f, false, 1f, .5f, 0f, .35f, .33f, .65f, .67f, .85f, 1f, 1f),
            Brush("fruit", "Fruit", R.drawable.ic_fruit, Tip.FRUIT, false, 60f, 1f, 0f, false, 1f, .5f, 0f, .40f, .33f, .65f, .67f, .85f, 1f, 1f),
            Brush("vine", "Vines", R.drawable.ic_vine, Tip.VINE, false, 46f, 1f, 0f, false, .3f, .5f, 0f, .40f, .33f, .65f, .67f, .85f, 1f, 1f),
            Brush("palm", "Palm leaf", R.drawable.ic_palm, Tip.PALM, false, 84f, 1f, .35f, false, 1f, 0f, 0f, .50f, .33f, .72f, .67f, .90f, 1f, 1f),
            Brush("bark", "Trunk", R.drawable.ic_trunk, Tip.BARK, false, 36f, 1f, .35f, false, 1f, 0f, 0f, .30f, .33f, .62f, .67f, .85f, 1f, 1f),
            Brush("gloss", "Glossy", R.drawable.ic_gloss, Tip.GLOSS, false, 18f, 1f, .4f, false, 1f, 0f, 0f, .35f, .33f, .72f, .67f, .92f, 1f, 1f),
            Brush("glow", "Glow", R.drawable.ic_glow, Tip.GLOW, false, 40f, 1f, 1f, false, .3f, .5f, 0f, .60f, .33f, .78f, .67f, .92f, 1f, 1f),
            Brush("hair", "Hair", R.drawable.ic_hair, Tip.HAIR, false, 26f, 1f, .15f, false, 1f, .5f, 0f, .06f, .33f, .62f, .67f, .90f, 1f, 1f),
            Brush("ripple", "Ripples", R.drawable.ic_waves, Tip.RIPPLE, false, 70f, .85f, 0f, false, .3f, 0f, 0f, .45f, .33f, .70f, .67f, .88f, 1f, 1f),
            Brush("net", "Water light", R.drawable.ic_net, Tip.NET, false, 90f, .85f, .5f, false, 1f, .5f, 0f, .45f, .33f, .70f, .67f, .88f, 1f, 1f),
            Brush("surf", "Surf", R.drawable.ic_surf, Tip.SURF, false, 80f, .95f, .3f, false, 1f, .5f, 0f, .55f, .33f, .75f, .67f, .92f, 1f, 1f),
            Brush("wisp", "Wind", R.drawable.ic_wind, Tip.WISP, false, 80f, .9f, 0f, false, .2f, 0f, 0f, .45f, .33f, .70f, .67f, .88f, 1f, 1f),
            Brush("spark", "Sparkles", R.drawable.ic_spark, Tip.SPARK, false, 60f, 1f, 0f, false, .3f, 0f, 0f, .40f, .33f, .65f, .67f, .85f, 1f, 1f),
            Brush("bubble", "Bubbles", R.drawable.ic_bubble, Tip.BUBBLE, false, 64f, .95f, 0f, false, .3f, 0f, 0f, .40f, .33f, .65f, .67f, .85f, 1f, 1f),
            Brush("drip", "Drips", R.drawable.ic_drip, Tip.DRIP, false, 40f, 1f, 0f, false, .5f, 0f, 0f, .35f, .33f, .62f, .67f, .85f, 1f, 1f),
            Brush("windows", "Windows", R.drawable.ic_windows, Tip.WINDOWS, false, 22f, 1f, 0f, false, .5f, .3f, 0f, .70f, .33f, .85f, .67f, .94f, 1f, 1f),
            Brush("mirror", "Reflection", R.drawable.ic_reflect, Tip.MIRROR, false, 100f, 1f, .5f, false, 1f, 0f, 0f, .75f, .33f, .85f, .67f, .94f, 1f, 1f),
            Brush("smudge", "Smudge", R.drawable.ic_pointer, Tip.SMUDGE, false, 18f, 1f, .7f, false, .35f, .7f, 0f, .60f, .33f, .74f, .67f, .88f, 1f, 1f),
            Brush("enhance", "Enhance", R.drawable.ic_enhance, Tip.ENHANCE, false, 40f, 1f, .5f, false, 1f, 1f, 0f, .75f, .33f, .85f, .67f, .94f, 1f, 1f),
            Brush("blur", "Blur", R.drawable.ic_blur, Tip.BLUR, false, 30f, 1f, 1f, false, .15f, .45f, 0f, .60f, .33f, .74f, .67f, .88f, 1f, 1f),
            Brush("warp", "Deform", R.drawable.ic_waves, Tip.WARP, false, 90f, 1f, 0f, false, .3f, 0f, 0f, .75f, .33f, .85f, .67f, .94f, 1f, 1f),
            Brush("eraser", "Eraser", R.drawable.ic_eraser, Tip.SOLID, true, 14f, 1f, 0f, false, .5f, 0f, 0f, .45f, .33f, .65f, .67f, .85f, 1f, 1f),
        ).onEach { it.reset(density) }
    }
}
