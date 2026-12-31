package com.wavecurve.draw

import android.content.Context
import com.wavecurve.draw.engine.Brush
import com.wavecurve.draw.engine.Smoother
import com.wavecurve.draw.engine.Spec
import com.wavecurve.draw.engine.TextStyle
import com.wavecurve.draw.ui.Panel
import com.wavecurve.draw.ui.Room
import com.wavecurve.draw.ui.Spot
import com.wavecurve.draw.ui.Theme
import org.json.JSONObject

/** A pen as the user left it, saved under a name. */
class Preset(val id: String, var name: String, val brush: String, var state: JSONObject, var color: Int?) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("brush", brush).put("state", state).also { o -> color?.let { o.put("color", it) } }
    companion object {
        fun of(o: JSONObject) = Preset(o.getString("id"), o.getString("name"), o.getString("brush"), o.getJSONObject("state"), if (o.has("color")) o.getInt("color") else null)
        fun newId() = "p" + java.lang.Long.toString(System.nanoTime(), 36)
    }
}

/** Everything that should be the same the next time the app opens. */
class Settings(c: Context, private val brushes: List<Brush>) {
    private val prefs = c.getSharedPreferences("draw", Context.MODE_PRIVATE)
    private val density = c.resources.displayMetrics.density

    var brush = "ballpoint"
    var color = 0xFF000000.toInt()
    val recent = ArrayList<Int>()
    var fillGap = 10f * density; var fillTolerance = .12f; var fillGrow = 2f; var fillAll = true; var fillShading = true; var fillOpacity = 1f
    /** Fill with a gradient: which of the looks in the panel, or -1 for [fillColors]. */
    var fillGradient = false; var fillRound = false; var fillPick = 1; var fillColors = listOf<Int>(); var fillAt = listOf<Float>()
    /** Holding still at the end of a stroke makes a clean shape of it. Off until somebody asks for it. */
    var straighten = false
    var lassoKind = 0; var exportKind = 0
    /** Draw always starts with these; changes last until it is closed. */
    var smoothMode = Smoother.Mode.INERTIA; var smooth = .7f
    var fingerDraws = true; var penKnown = false
    val text = TextStyle()
    var lastDrawing: String? = null
    val presets = ArrayList<Preset>()
    /** The preset every start begins with; null keeps whatever pen was used last. */
    var startup: String? = null
    var theme: Theme? = null
    /** The scenery that was looked at last, and whether light and fog get layers of their own. */
    var scene = Spec().apply { seed = 6 }; var sceneApart = true
    /** Which edition of the example drawings has been unpacked. */
    var examples = 0
    /** How large the panels have been pulled, by their names. */
    val rooms = HashMap<String, Room>()
    /** Where panels have been moved to: one place for all of them, and another one ("~") for a phone held sideways. */
    val spots = HashMap<String, Spot>()
    /** Where the image browser was last time. */
    var folder: String? = null; var byName = false

    init {
        try {
            val o = JSONObject(prefs.getString("state", "{}")!!)
            brush = o.optString("brush", brush); color = o.optInt("color", color)
            o.optJSONArray("recent")?.let { a -> for (i in 0 until a.length()) recent.add(a.getInt(i)) }
            fillGap = o.optDouble("fillGap", fillGap.toDouble()).toFloat(); fillTolerance = o.optDouble("fillTolerance", fillTolerance.toDouble()).toFloat()
            fillGrow = o.optDouble("fillGrow", fillGrow.toDouble()).toFloat(); fillAll = o.optBoolean("fillAll", fillAll); fillShading = o.optBoolean("fillShading", true); fillOpacity = o.optDouble("fillOpacity", 1.0).toFloat()
            fingerDraws = o.optBoolean("fingerDraws", true); penKnown = o.optBoolean("penKnown")
            text.font = o.optInt("font"); text.bold = o.optBoolean("bold"); text.italic = o.optBoolean("italic"); text.align = o.optInt("align")
            fillGradient = o.optBoolean("fillGradient"); fillRound = o.optBoolean("fillRound"); fillPick = o.optInt("fillPick", 1); straighten = o.optInt("version") >= 7 && o.optBoolean("straighten"); lassoKind = o.optInt("lassoKind").coerceIn(0, 3); exportKind = o.optInt("exportKind").coerceIn(0, 2)
            val fc = o.optJSONArray("fillColors"); val fa = o.optJSONArray("fillAt"); if (fc != null && fa != null && fc.length() >= 2 && fc.length() == fa.length()) { fillColors = List(fc.length()) { fc.getInt(it) }; fillAt = List(fa.length()) { fa.getDouble(it).toFloat() } }
            lastDrawing = if (o.has("last")) o.getString("last") else null
            val version = o.optInt("version", if (o.has("presets")) 2 else if (o.has("brushes")) 1 else 3)
            if (o.has("themeHue")) { val h = o.getDouble("themeHue").toFloat(); val d = o.getDouble("themeDepth").toFloat(); theme = if (version < 3) Theme.from11(h, d) else Theme(h, d) }
            folder = if (o.has("folder")) o.getString("folder") else null; byName = o.optBoolean("byName"); examples = o.optInt("examples"); o.optJSONObject("scene")?.let { scene = specOf(it) }; sceneApart = o.optBoolean("sceneApart", true)
            o.optJSONObject("rooms")?.let { r -> for (k in r.keys()) r.optJSONArray(k)?.takeIf { it.length() == 5 }?.let { n -> val q = List(5) { n.optDouble(it, 0.0).toFloat().coerceIn(if (it < 2) -4000f else 0f, 4000f) }; rooms[k] = Room(q[0], q[1], q[2], q[3], q[4].coerceIn(Panel.SMALLEST, Panel.LARGEST)) } }
            o.optJSONObject("spots")?.let { r -> for (k in r.keys()) r.optJSONArray(k)?.takeIf { it.length() in 2..3 }?.let { n -> spots[k] = Spot(n.optDouble(0, 1.0).toFloat().coerceIn(-1f, 2f), n.optDouble(1, 0.0).toFloat().coerceIn(0f, 8000f), n.optDouble(2, 0.0).toFloat().coerceIn(0f, 1f)) } }
            val ball = brushes.first { it.id == "ballpoint" }; val standard = ball.toJson()
            o.optJSONObject("brushes")?.let { b -> brushes.forEach { x -> b.optJSONObject(x.id)?.let(x::fromJson) } }
            if (version < 4) brushes.forEach { if (it.id == "cloud" || it.id == "leaves" || it.id == "crinkle") it.reset(density) else if (it.id == "water" && kotlin.math.abs(it.opacity - .55f) < .001f) it.opacity = .75f }   // painted anew in 1.3, so their old settings no longer fit
            if (version < 5) brushes.first { it.id == "cloud" }.reset(density)   // and the clouds once more in 1.4
            if (version < 6) brushes.first { it.id == "bark" }.reset(density)   // softer since 1.5
            o.optJSONArray("presets")?.let { list -> for (i in 0 until list.length()) presets.add(Preset.of(list.getJSONObject(i))) }; presets.removeAll { q -> brushes.none { it.id == q.brush } }   // of pens that are no longer there
            startup = if (o.has("startup")) o.getString("startup") else null
            if (version < 3 || !o.has("presets")) {
                // From here on pressure drives thickness only, and the ballpoint is where everything starts.
                // One that was already tuned by hand (its thin end pulled down) is taken over exactly as it is.
                brushes.forEach { it.pressureOpacity = false }
                presets.forEach { it.state.put("pressureOpacity", false); if (it.name == "My fineliner") it.name = "Fineliner" }
                val tuned = version < 3 && ball.curve.get()[1] < .45f
                if (!tuned) ball.fromJson(standard)
                val p = Preset(Preset.newId(), "Default", "ballpoint", ball.toJson(), null)
                presets.add(0, p); startup = p.id
            }
        } catch (_: Exception) {}
    }

    fun useColor(c: Int) { recent.remove(c); recent.add(0, c); while (recent.size > 8) recent.removeAt(recent.size - 1) }

    fun save() {
        val o = JSONObject().put("brush", brush).put("color", color).put("recent", org.json.JSONArray(recent))
            .put("fillGap", fillGap.toDouble()).put("fillTolerance", fillTolerance.toDouble()).put("fillGrow", fillGrow.toDouble()).put("fillAll", fillAll).put("fillShading", fillShading).put("fillOpacity", fillOpacity.toDouble())
            .put("version", 7).put("fingerDraws", fingerDraws).put("penKnown", penKnown)
            .put("font", text.font).put("bold", text.bold).put("italic", text.italic).put("align", text.align)
            .put("brushes", JSONObject().also { b -> brushes.forEach { b.put(it.id, it.toJson()) } })
        o.put("fillGradient", fillGradient).put("fillRound", fillRound).put("fillPick", fillPick).put("straighten", straighten).put("lassoKind", lassoKind).put("exportKind", exportKind)
            .put("fillColors", org.json.JSONArray(fillColors)).put("fillAt", org.json.JSONArray(fillAt.map { it.toDouble() }))
        lastDrawing?.let { o.put("last", it) }
        o.put("presets", org.json.JSONArray().also { a -> presets.forEach { a.put(it.toJson()) } }); startup?.let { o.put("startup", it) }
        theme?.let { o.put("themeHue", it.hue.toDouble()).put("themeDepth", it.depth.toDouble()) }
        folder?.let { o.put("folder", it) }; o.put("byName", byName).put("examples", examples).put("scene", scene.toJson()).put("sceneApart", sceneApart)
        if (spots.isNotEmpty()) o.put("spots", JSONObject().also { r -> for ((k, v) in spots) r.put(k, org.json.JSONArray(listOf(v.side.toDouble(), v.top.toDouble(), v.below.toDouble()))) })
        o.put("rooms", JSONObject().also { r -> for ((k, v) in rooms) r.put(k, org.json.JSONArray(listOf(v.left, v.right, v.below, v.high, v.zoom).map { it.toDouble() })) })
        prefs.edit().putString("state", o.toString()).apply()
    }
}
