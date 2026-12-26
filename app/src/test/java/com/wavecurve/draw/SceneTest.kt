package com.wavecurve.draw

import android.graphics.*
import com.wavecurve.draw.engine.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.*

/**
 * The easel behind the example drawings: plays a list of strokes, lassos and gradients with the app's own pens.
 * What it reads is written by the scripts in tools/scenes. Only runs when it is told where to look:
 *
 *     SCENES=/folder ./gradlew testReleaseUnitTest --tests '*SceneTest*' --rerun
 *
 * It paints every NAME.json found there, saves the drawing to NAME/ and a picture to NAME.png, and keeps waiting for
 * changes until a file called "stop" appears.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class SceneTest {
    private val brushes = Brush.all(1f)
    private class Kept(val key: Int, val layer: Layer)
    private val cache = HashMap<String, List<Kept>>()
    /** The next stroke repeats the last one. */
    private var again = false

    private fun path(a: JSONArray) = Path().apply {
        for (i in 0 until a.length()) { val p = a.getJSONArray(i); moveTo(p.getDouble(0).toFloat(), p.getDouble(1).toFloat()); for (k in 2 until p.length() step 2) lineTo(p.getDouble(k).toFloat(), p.getDouble(k + 1).toFloat()); close() }
    }

    private fun color(s: String): Int = Color.parseColor(s)

    private fun gradient(o: JSONObject) = Backdrop().apply {
        val c = o.getJSONArray("c"); use(IntArray(c.length()) { color(c.getString(it)) }); o.optJSONArray("at")?.let { a -> at.clear(); for (i in 0 until a.length()) at.add(a.getDouble(i).toFloat()) }
        val l = o.getJSONArray("l"); x0 = l.getDouble(0).toFloat(); y0 = l.getDouble(1).toFloat(); x1 = l.getDouble(2).toFloat(); y1 = l.getDouble(3).toFloat(); round = o.optBoolean("round")
    }

    private fun op(d: Document, l: Layer, e: StrokeEngine, a: JSONArray) {
        when (a.getString(0)) {
            "sel" -> { val p = if (a.isNull(1)) null else path(a.getJSONArray(1)); if (p != null && a.optBoolean(3)) p.fillType = Path.FillType.EVEN_ODD
                val s = p?.let { Selection.of(it) }; val was = d.selection
                d.selection = when (a.optString(2)) { "add" -> if (was == null) s else if (s == null) was else was.with(s, Selection.Way.ADD); "take" -> if (s == null || was == null) was else was.with(s, Selection.Way.TAKE); "not" -> s?.inverted(); "and" -> if (s == null || was == null) null else was.with(was.with(s, Selection.Way.TAKE), Selection.Way.TAKE); else -> s ?: if (p != null) Selection.of(Path().apply { addRect(-9e3f, -9e3f, -8.999e3f, -8.999e3f, Path.Direction.CW) }) else null } }
            "lock" -> l.alphaLock = a.getBoolean(1)
            // the fill tool with a gradient, inside what is selected
            "grad" -> {
                val g = gradient(a.getJSONObject(1)); val alpha = a.optDouble(2, 1.0).toFloat(); val r = d.selection?.bounds?.let { RectF(it) } ?: RectF(0f, 0f, d.view.cx * 2, d.view.cy * 2); val guard = Guard(d, l)
                for (ty in floor(r.top / TS).toInt() until ceil(r.bottom / TS).toInt()) for (tx in floor(r.left / TS).toInt() until ceil(r.right / TS).toInt()) {
                    val k = tileKey(tx, ty); if (guard.shut(k)) continue
                    val before = d.pixels(l, k); val b = Px.bitmap(TS, TS).apply { setHasMipMap(true) }; val c = Canvas(b); if (before != null) c.drawBitmap(before, 0f, 0f, null)
                    val n = c.saveLayer(null, Paint().apply { this.alpha = (alpha * 255).roundToInt() }); g.paint(c, 1f, -tx * TS.toFloat(), -ty * TS.toFloat(), 0f, 0f, TS.toFloat(), TS.toFloat()); c.restoreToCount(n)
                    val was = IntArray(TS * TS); val now = IntArray(TS * TS); before?.let { Px.read(it, was) }; Px.read(b, now); guard.limit(k, was, now); if (now.all { it == 0 }) continue; Px.write(b, now); l.setBitmap(k, b)
                }
            }
            "tone" -> { val t = Tone(a.getDouble(1).toFloat(), a.getDouble(2).toFloat(), a.getDouble(3).toFloat()); val s = d.selection; for (k in l.tiles.keys.toList()) if (s?.outside(k) != true) l.setBitmap(k, t.tile(d.pixels(l, k)!!, s?.cover(k))) }
            "pose" -> {
                val q = d.pose; q.fromJson(a.getJSONObject(1)); q.solid = true; q.doll.ready(RuntimeEnvironment.getApplication())
                // taken by its joints, just as on the canvas: [grip, right, down] pulls, [grip, radians] turns
                a.getJSONObject(1).optJSONArray("moves")?.let { m -> for (i in 0 until m.length()) { val x = m.getJSONArray(i); val g = Doll.Grip.valueOf(x.getString(0)); if (x.length() == 2) q.doll.twist(g, x.getDouble(1).toFloat()) else repeat(10) { q.doll.pull(g, x.getDouble(1).toFloat() / 10 / q.unit, -x.getDouble(2).toFloat() / 10 / q.unit) } } }
                val s = Contour().draw(q.doll, q.unit, q.cx, q.cy, q.angle, null, max(q.unit * .05f, 1f), true, 2f)!!; val m = Matrix(); s.on(m); val ink = Paint(Paint.FILTER_BITMAP_FLAG).apply { this.color = color(a.getString(2)) }
                Render.stamp(d, l, Matrix(), RectF(s.x, s.y, s.x + s.lines.width * s.size, s.y + s.lines.height * s.size)) { it.drawBitmap(s.lines, m, ink) }
                val names = listOf("pelvis", "belly", "chest", "neck", "head", "arm", "fore", "hand", "thigh", "shin", "foot", "arm R", "fore R", "hand R"); println("POSE " + names.indices.joinToString(" ") { i -> val v = q.doll.seen(q.doll.place[i], q.unit, q.cx, q.cy, q.angle); "${names[i]}=${v.x.roundToInt()},${v.y.roundToInt()}" }); q.on = false
            }
            "s" -> {
                val b = brushes.first { it.id == a.getString(1) }; b.reset(1f); val o = a.optJSONObject(4) ?: JSONObject()
                b.size = a.getDouble(3).toFloat(); if (o.has("o")) b.opacity = o.getDouble("o").toFloat(); if (o.has("f")) b.softness = o.getDouble("f").toFloat(); if (o.has("a")) b.amount = o.getDouble("a").toFloat()
                b.form = o.optInt("form"); if (o.has("m")) b.blend = PenBlend.of(o.getString("m")); b.pressureOpacity = o.optBoolean("po"); if (!o.optBoolean("own")) b.curve.set(0f, 0f, .33f, .33f, .67f, .67f, 1f, 1f)
                val p = a.getJSONArray(5); val turns = if (o.has("mirror")) Symmetry().apply { mode = Symmetry.Mode.MIRROR; x = o.getDouble("mirror").toFloat() }.turns() else Turn.NONE
                fun f(i: Int) = p.getDouble(i).toFloat()
                if (b.tip == Tip.WARP) { val w = Warp(d); w.begin(l, b, turns, f(0), f(1), f(2), 0); for (i in 3 until p.length() step 3) w.move(f(i), f(i + 1), f(i + 2)); w.end(); w.settled(); return }
                // with "snap" the stroke keeps to the perspective guides, as it does on the canvas
                val dir = if (o.optBoolean("snap") && p.length() >= 6) d.perspective.direction(f(0), f(1), f(p.length() - 3) - f(0), f(p.length() - 2) - f(1)) else null
                e.begin(l, b, color(a.getString(2)), false, turns, if (o.has("level")) o.getDouble("level").toFloat() else Float.NaN, again = again)
                for (i in 0 until p.length() step 3) { var x = f(i); var y = f(i + 1); if (dir != null) { val t = (x - f(0)) * dir[0] + (y - f(1)) * dir[1]; x = f(0) + t * dir[0]; y = f(1) + t * dir[1] }; e.point(x, y, f(i + 2), 0f) }
                e.end()
            }
            else -> error("what is ${a.getString(0)}")
        }
    }

    private fun paint(name: String, o: JSONObject, dir: File): Document {
        val w = o.getInt("w"); val h = o.getInt("h"); val d = Document(File(dir, name), o.getString("title")); StrokeEngine.salt = 77
        d.paper = color(o.optString("paper", "#ffffff")); d.view.cx = w / 2f; d.view.cy = h / 2f
        o.optJSONObject("perspective")?.let { p -> val a = p.getJSONArray("points"); d.perspective.count = a.length() / 2; for (i in 0 until a.length() / 2) { d.perspective.x[i] = a.getDouble(i * 2).toFloat(); d.perspective.y[i] = a.getDouble(i * 2 + 1).toFloat() }; d.perspective.snap = p.optBoolean("snap"); d.perspective.strength = p.optDouble("strength", .3).toFloat() }
        val before = cache[name].orEmpty(); val now = ArrayList<Kept>(); var chain = 0; val all = o.getJSONArray("layers")
        for (i in 0 until all.length()) {
            val q = all.getJSONObject(i); val ops = q.getJSONArray("ops"); val text = ops.toString(); val own = text.hashCode() * 31 + q.toString().length
            // reflections show what lies below them, everything else stands on its own
            val key = if (text.contains("\"level\"")) chain * 31 + own else own; chain = chain * 31 + q.toString().hashCode()
            val had = before.firstOrNull { it.key == key }?.layer
            val l = d.newLayer(q.getString("name")); d.layers.add(l); d.active = i; val t0 = System.currentTimeMillis()
            if (had != null) for ((k, t) in had.tiles) l.setBitmap(k, t.bmp!!) else {
                val e = StrokeEngine(d); d.selection = null
                for (n in 0 until ops.length()) { val x = ops.getJSONArray(n); try { op(d, l, e, x) } catch (err: Throwable) { println("in ${q.getString("name")} op $n ${x.toString().take(120)}"); throw err } }
                d.selection = null; l.alphaLock = false; println("  ${l.name}: ${ops.length()} ops, ${System.currentTimeMillis() - t0} ms, ${l.tiles.size} tiles")
            }
            now.add(Kept(key, l)); l.opacity = q.optDouble("o", 1.0).toFloat(); l.blend = Blend.of(q.optString("blend")); l.clip = q.optBoolean("clip"); l.visible = q.optBoolean("on", true); l.alphaLock = q.optBoolean("lock"); q.optJSONObject("fill")?.let { l.fill = gradient(it) }
        }
        cache[name] = now; d.active = o.optInt("active", d.layers.size - 1); return d
    }

    @Test fun easel() {
        val at = System.getenv("SCENES"); assumeTrue(at != null); val dir = File(at!!); val seen = HashMap<String, Long>(); val until = System.currentTimeMillis() + 7_000_000; Grain.warm(); Sprite.settle()
        println("EASEL ready")
        while (System.currentTimeMillis() < until) {
            for (f in dir.listFiles { x -> x.name.endsWith(".json") }!!.sortedBy { it.name }) {
                if (seen[f.name] == f.lastModified()) continue; seen[f.name] = f.lastModified(); val name = f.name.removeSuffix(".json"); val t0 = System.currentTimeMillis()
                try {
                    val o = JSONObject(f.readText()); val d = paint(name, o, dir); val w = o.getInt("w"); val h = o.getInt("h"); val b = Render.region(d, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, false)
                    File(dir, "$name.tmp").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; File(dir, "$name.tmp").renameTo(File(dir, "$name.png"))
                    if (o.optBoolean("save")) { d.dir.deleteRecursively(); d.dir.mkdirs(); sort(name, o, d) }
                    o.optJSONObject("check")?.let { check(File(it.getString("dir")), w, h) }
                    System.gc(); System.runFinalization()   // pictures live outside the heap
                    File(dir, "$name.done").writeText("ok ${System.currentTimeMillis() - t0} ms")
                } catch (e: Throwable) { e.printStackTrace(); File(dir, "$name.done").writeText("FAILED $e\n" + e.stackTrace.take(8).joinToString("\n")) }
            }
            if (File(dir, "stop").exists()) return
            Thread.sleep(150)
        }
    }

    private fun flat(d: Document, w: Int, h: Int, f: File, only: (Layer) -> Boolean, clear: Boolean) {
        val was = d.layers.map { it.visible }; d.layers.forEach { it.visible = it.visible && only(it) }
        f.outputStream().use { Render.region(d, RectF(0f, 0f, w.toFloat(), h.toFloat()), w, h, clear).compress(Bitmap.CompressFormat.PNG, 100, it) }; d.layers.forEachIndexed { i, l -> l.visible = was[i] }
    }

    private fun sheet(d: Document, l: Layer, w: Int, h: Int, f: File) { val b = Px.bitmap(w, h); val c = Canvas(b); for ((k, _) in l.tiles) c.drawBitmap(d.pixels(l, k)!!, keyX(k) * TS.toFloat(), keyY(k) * TS.toFloat(), null); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    /** Mixes [from] into [to], tile by tile. */
    private fun lay(d: Document, from: Layer, to: Layer, p: Paint, grow: Boolean = true) {
        for ((k, t) in from.tiles) { val was = d.pixels(to, k); if (was == null && !grow) continue; val b = Px.bitmap(TS, TS); val c = Canvas(b); if (was != null) c.drawBitmap(was, 0f, 0f, null); c.drawBitmap(t.bmp!!, 0f, 0f, p); to.setBitmap(k, b) }
    }

    /**
     * Paints everything once more and sorts it by craft instead of by thing: what is outline, what is flat color. A line that
     * is painted over goes away in part, as it does in the picture. tools/scenes/split.py works out shading and light from that.
     */
    private fun sort(name: String, o: JSONObject, done: Document) {
        val w = o.getInt("w"); val h = o.getInt("h"); val split = o.getJSONObject("split"); val all = o.getJSONArray("layers"); val names = (0 until all.length()).map { all.getJSONObject(it).getString("name") }; val soft = split.getJSONArray("soft").let { a -> (0 until a.length()).map { a.getString(it) } }
        val groups = split.getJSONArray("groups").let { a -> (0 until a.length()).map { val g = a.getJSONArray(it); names.indexOf(g.getString(1))..names.indexOf(g.getString(2)) } }
        // the finished picture, up to each group, and the layers of light on top of it
        for ((n, g) in groups.withIndex()) { flat(done, w, h, File(done.dir, "upto$n.png"), { done.layers.indexOf(it) <= g.last }, false); if (n > 0) flat(done, w, h, File(done.dir, "group$n.png"), { done.layers.indexOf(it) in g }, true) }
        flat(done, w, h, File(done.dir, "all.png"), { true }, false); val over = JSONArray()
        for ((i, l) in done.layers.withIndex()) if (groups.none { i in it }) { sheet(done, l, w, h, File(done.dir, "own$i.png")); over.put(JSONObject().put("file", "own$i.png").put("name", l.name).put("visible", l.visible).put("opacity", l.opacity.toDouble()).put("blend", l.blend.name).put("after", groups.count { i > it.last })) }
        val g = done.perspective; val n0 = min(w, h).toFloat(); File(done.dir, "thumb.png").outputStream().use { Render.region(done, RectF((w - n0) / 2, 0f, (w + n0) / 2, n0), 480, 480, false).compress(Bitmap.CompressFormat.PNG, 100, it) }
        File(done.dir, "plan.json").writeText(JSONObject().put("name", done.name).put("w", w).put("h", h).put("paper", done.paper).put("over", over).put("groups", split.getJSONArray("groups")).put("guides", JSONObject().put("kept", g.count).put("strength", g.strength.toDouble()).put("points", JSONArray((0..2).flatMap { listOf(g.x[it].toDouble(), g.y[it].toDouble()) }))).toString())

        StrokeEngine.salt = 77; val d = Document(File(done.dir, "x"), "x"); d.view.cx = w / 2f; d.view.cy = h / 2f; d.perspective.count = g.count; for (i in 0..2) { d.perspective.x[i] = g.x[i]; d.perspective.y[i] = g.y[i] }
        val src = Paint(); val out = Paint().apply { blendMode = BlendMode.DST_OUT }; val into = Paint().apply { blendMode = BlendMode.DST_IN }; val px = IntArray(TS * TS); val qx = IntArray(TS * TS)
        fun lin(c: Double) = if (c <= .04045) c / 12.92 else ((c + .055) / 1.055).pow(2.4)
        fun lab(r: Double, gr: Double, b: Double): DoubleArray { val x = lin(r); val y = lin(gr); val z = lin(b); val l = cbrt(.4122214708 * x + .5363325363 * y + .0514459929 * z); val m = cbrt(.2119034982 * x + .6806995451 * y + .1073969566 * z); val s = cbrt(.0883024619 * x + .2817188376 * y + .6299787005 * z); return doubleArrayOf(.2104542553 * l + .7936177850 * m - .0040720468 * s, 1.9779984951 * l - 2.4285922050 * m + .4505937099 * s, .0259040371 * l + .7827717662 * m - .8086757660 * s) }
        /** The color of [t] where it covers, how firmly it does, and what [under] looks like there: color and cover. */
        fun look(t: Layer, under: Layer): DoubleArray {
            var a = 0.0; var r = 0.0; var gr = 0.0; var b = 0.0; var top = 0; var ua = 0.0; var ur = 0.0; var ug = 0.0; var ub = 0.0
            for ((k, q) in t.tiles) { Px.read(q.bmp!!, px); val u = d.pixels(under, k); if (u != null) Px.read(u, qx); for (i in 0 until TS * TS step 3) { val c = px[i]; val ca = c ushr 24; if (ca == 0) continue; if (ca > top) top = ca; val f = ca / 255.0; a += f; r += (c ushr Px.R) and 255; gr += (c ushr 8) and 255; b += (c ushr Px.B) and 255; if (u != null) { val e = qx[i]; ua += f * (e ushr 24) / 255.0; ur += f * ((e ushr Px.R) and 255); ug += f * ((e ushr 8) and 255); ub += f * ((e ushr Px.B) and 255) } } }
            if (a == 0.0) return DoubleArray(9); val v = a * 255; val m = max(ua, 1e-6) * 255; return doubleArrayOf(r / v, gr / v, b / v, a, top / 255.0, ur / m, ug / m, ub / m, ua / a)
        }
        for ((n, range) in groups.withIndex()) {
            val lines = Layer(9001, "lines"); val paint = Layer(9002, "paint"); val flats = Layer(9003, "flats"); val counts = HashMap<String, Int>()
            for (i in 0..range.last) {
                val q = all.getJSONObject(i); if (i < range.first) { if (n > 0 && d.layers.size <= i) d.layers.add(done.layers[i]); continue }
                val l = d.newLayer(q.getString("name")); if (d.layers.size > i) d.layers[i] = l else d.layers.add(l); d.active = i; val e = StrokeEngine(d); d.selection = null; val ops = q.getJSONArray("ops"); val strength = q.optDouble("o", 1.0).toFloat(); val gentle = q.getString("name") in soft
                for (k in 0 until ops.length()) {
                    val x = ops.getJSONArray(k); op(d, l, e, x); val kind = x.getString(0); if (kind != "s" && kind != "grad") continue
                    val c = if (kind == "s") x.optJSONObject(4) ?: JSONObject() else JSONObject(); val pen = if (kind == "s") x.getString(1) else ""; val reworks = pen == "blur" || pen == "smudge" || pen == "warp"
                    if (reworks) { again = true; op(d, lines, e, x); op(d, paint, e, x); again = false; continue }
                    // the same stroke with the same dice, by itself
                    val t = Layer(9009, "t"); again = true; op(d, t, e, x); again = false; if (t.tiles.isEmpty()) continue
                    if (l.alphaLock) for ((key, tile) in t.tiles) { val m = d.pixels(l, key); val b = Px.bitmap(TS, TS); val cc = Canvas(b); cc.drawBitmap(tile.bmp!!, 0f, 0f, null); if (m == null) b.eraseColor(0) else cc.drawBitmap(m, 0f, 0f, into); tile.bmp = b }
                    val m = look(t, paint); if (m[3] == 0.0) continue; val p = lab(m[0], m[1], m[2]); val u = lab(m[5], m[6], m[7]); val mixes = c.optString("m") in listOf("ADD", "SCREEN")
                    src.alpha = (strength * 255).roundToInt(); out.alpha = src.alpha
                    if (c.optBoolean("line") && (m[8] < .3 || p[0] < u[0] - .02)) { lay(d, t, lines, src); counts.merge("lines", 1, Int::plus); continue }
                    if (!mixes) lay(d, t, lines, out, false); lay(d, t, paint, Paint().apply { alpha = src.alpha; if (mixes) blendMode = BlendMode.valueOf(if (c.getString("m") == "ADD") "PLUS" else "SCREEN") })
                    // is it a color of its own, or only light and shade on what is there?
                    val f = look(t, flats); val b = lab(f[5], f[6], f[7]); val s = (p[0] / max(b[0], .05)).coerceIn(.5, 1.5); val off = hypot(p[1] - b[1] * s, p[2] - b[2] * s); val firm = c.optDouble("o", 1.0) * (if (kind == "grad") x.optDouble(2, 1.0) else 1.0) >= .9 && m[4] > .9
                    val huge = kind == "s" && pen == "round" && x.getDouble(3) > 60; val shape = (kind == "grad" || huge) && firm; val airy = pen == "airbrush"; val texture = pen in listOf("oil", "hair", "bristle", "concrete", "drip", "pencil", "ripple", "spatter")
                    // a paler stroke of nearly the same color, or one that is almost white, is light that falls on it
                    val pc = hypot(p[1], p[2]); val bc = hypot(b[1], b[2]); val turn = abs(Math.IEEEremainder(atan2(p[2], p[1]) - atan2(b[2], b[1]), 2 * PI)); val gleam = pen == "round" && (c.optDouble("o", 1.0) < .9 || x.getJSONArray(5).length() == 3) && p[0] > b[0] + .03 && (pc < .05 || turn < .6 && bc > .02)
                    val own = when { mixes -> false; shape -> true; gentle && (airy || pen == "cloud") -> true; pen == "windows" -> true; airy || gleam -> false; texture -> off > .075 && pen != "drip"; else -> off > .045 && (turn > .5 || min(pc, bc) < .03) || firm && abs(p[0] - b[0]) > .22 }
                    val tint = Paint().apply { alpha = src.alpha; colorFilter = PorterDuffColorFilter(Color.rgb((m[0] * 255).roundToInt().coerceIn(0, 255), (m[1] * 255).roundToInt().coerceIn(0, 255), (m[2] * 255).roundToInt().coerceIn(0, 255)), PorterDuff.Mode.SRC_IN) }
                    // skies and water keep their gradients, things get one flat color
                    if (own) lay(d, t, flats, if (gentle && kind != "s") src else tint) else lay(d, t, flats, tint.apply { blendMode = BlendMode.DST_OVER })
                    counts.merge(if (own) "flats" else "tones", 1, Int::plus)
                }
                d.selection = null; l.alphaLock = false
            }
            sheet(d, lines, w, h, File(done.dir, "lines$n.png")); sheet(d, paint, w, h, File(done.dir, "paint$n.png")); sheet(d, flats, w, h, File(done.dir, "flats$n.png")); println("  sorted $name $n: $counts")
        }
    }

    /** Puts the layers in [dir] together with the app's own renderer. */
    private fun check(dir: File, w: Int, h: Int) {
        val d = Document(dir, "check"); val o = JSONObject(File(dir, "drawing.json").readText()); val a = o.getJSONArray("layers"); d.paper = o.getInt("paper")
        for (i in 0 until a.length()) { val q = a.getJSONObject(i); val l = Layer(q.getInt("id"), q.getString("name")); l.visible = q.optBoolean("visible", true); l.clip = q.optBoolean("clip"); l.opacity = q.optDouble("opacity", 1.0).toFloat(); l.blend = Blend.of(q.optString("blend")); d.layers.add(l)
            val b = BitmapFactory.decodeFile(File(dir, "${l.id}.png").path, BitmapFactory.Options().apply { inScaled = false })!!; for (y in 0..(h - 1) / TS) for (x in 0..(w - 1) / TS) { val t = Px.bitmap(TS, TS); Canvas(t).drawBitmap(b, -x * TS.toFloat(), -y * TS.toFloat(), null); l.setBitmap(tileKey(x, y), t) } }
        flat(d, w, h, File(dir, "check.png"), { true }, false)
        // and up to each layer that is not held by another, to see where something is off
        for ((i, l) in d.layers.withIndex()) if (l.visible && !(i + 1 < d.layers.size && d.layers[i + 1].clip)) flat(d, w, h, File(dir, "check$i.png"), { d.layers.indexOf(it) <= i }, false)
    }
}
