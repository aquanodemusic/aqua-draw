package com.wavecurve.draw.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.zip.Deflater
import java.util.zip.Inflater

/** Tiles are stored as deflated raw premultiplied RGBA: exact, and quick to write. */
object TileCodec {
    private val swap = Px.R != 0

    fun bytes(b: Bitmap): ByteArray {
        val raw = ByteArray(TS * TS * 4)
        b.copyPixelsToBuffer(ByteBuffer.wrap(raw))
        if (swap) swapRB(raw)
        return raw
    }

    private fun swapRB(a: ByteArray) { var i = 0; while (i < a.size) { val t = a[i]; a[i] = a[i + 2]; a[i + 2] = t; i += 4 } }

    fun write(file: File, raw: ByteArray) {
        val d = Deflater(Deflater.BEST_SPEED)
        d.setInput(raw); d.finish()
        val out = ByteArrayOutputStream(16384); val buf = ByteArray(16384)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        writeAtomic(file, out.toByteArray())
    }

    fun read(file: File): Bitmap? = try {
        val data = file.readBytes()
        val inf = Inflater(); inf.setInput(data)
        val raw = ByteArray(TS * TS * 4)
        var n = 0
        while (n < raw.size && !inf.finished()) { val k = inf.inflate(raw, n, raw.size - n); if (k == 0) break; n += k }
        inf.end()
        if (n != raw.size) null else {
            if (swap) swapRB(raw)
            Px.bitmap(TS, TS).apply { setHasMipMap(true); copyPixelsFromBuffer(ByteBuffer.wrap(raw)) }
        }
    } catch (e: Exception) { null }

    fun writeAtomic(file: File, data: ByteArray) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        // on storage for real before it takes the old one's place, or a dead battery could leave an empty file behind
        java.io.FileOutputStream(tmp).use { it.write(data); it.fd.sync() }
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }
}

class DrawingInfo(val id: String, val name: String, val modified: Long, val thumb: File)

/** Keeps drawings in the app's private folder: one directory per drawing, one file per tile. */
class Storage(val root: File) {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val pending = java.util.concurrent.atomic.AtomicInteger()
    /** True when no save is waiting or running. */
    val idle: Boolean get() = pending.get() == 0

    init { root.mkdirs() }

    fun list(): List<DrawingInfo> = (root.listFiles() ?: emptyArray()).mapNotNull { d ->
        val f = File(d, "drawing.json")
        if (!f.exists()) null else try {
            val o = JSONObject(f.readText())
            DrawingInfo(d.name, o.optString("name", "Drawing"), f.lastModified(), File(d, "thumb.jpg"))
        } catch (e: Exception) { null }
    }.sortedByDescending { it.modified }

    fun create(name: String): Document {
        val dir = File(root, "d" + System.currentTimeMillis().toString(36))
        return Document(dir, name).apply { layers.add(newLayer()); changed = true }
    }

    fun delete(id: String) { io.execute { File(root, id).deleteRecursively() } }

    fun rename(id: String, name: String, done: () -> Unit) = io.execute {
        val f = File(File(root, id), "drawing.json")
        try {
            val time = f.lastModified()
            TileCodec.writeAtomic(f, JSONObject(f.readText()).put("name", name).toString().toByteArray())
            f.setLastModified(time)
        } catch (_: Exception) {}
        main.post(done)
    }

    /** Makes a copy of a drawing, which then lives on its own. */
    fun duplicate(id: String, done: () -> Unit) = io.execute {
        val from = File(root, id); val to = File(root, "d" + System.currentTimeMillis().toString(36) + "c")
        try {
            val o = JSONObject(File(from, "drawing.json").readText())
            from.listFiles()?.forEach { if (it.name != "drawing.json" && !it.name.endsWith(".tmp")) it.copyRecursively(File(to, it.name), true) }
            // last, so that half a copy never shows up as a drawing
            TileCodec.writeAtomic(File(to, "drawing.json"), o.put("name", copyName(o.optString("name", "Drawing"))).toString(1).toByteArray())
        } catch (e: Exception) { android.util.Log.e("AquaDraw", "copy failed", e); to.deleteRecursively() }
        main.post(done)
    }

    private fun copyName(n: String): String {
        val stem = n.replace(Regex(" copy( \\d+)?$"), ""); val taken = list().map { it.name }.toSet(); var i = 1
        while (true) { val s = if (i == 1) "$stem copy" else "$stem copy $i"; if (s !in taken) return s; i++ }
    }

    /** Reads a drawing completely. Call off the main thread. [budgetTiles] limits what stays in memory. */
    fun load(id: String, budgetTiles: Int): Document? {
        val dir = File(root, id)
        val o = try { JSONObject(File(dir, "drawing.json").readText()) } catch (e: Exception) { return null }
        val doc = Document(dir, o.optString("name", "Drawing"))
        doc.paper = o.optInt("paper", Color.WHITE); doc.grain = o.optBoolean("grain"); doc.crinkle = o.optDouble("crinkle", 1.0).toFloat(); doc.grainSize = o.optDouble("grainSize", 1.0).toFloat(); doc.clear = o.optBoolean("clear"); o.optJSONObject("sky")?.let { try { doc.sky.fromJson(it) } catch (_: Exception) {} }
        doc.nextLayerId = o.optInt("nextLayerId", 1); o.optJSONObject("pose")?.let { doc.pose.fromJson(it) }; o.optJSONObject("face")?.let { doc.face.fromJson(it) }
        doc.unseen = o.optBoolean("unseen")
        o.optJSONObject("view")?.let {
            doc.view.cx = it.optDouble("cx", 0.0).toFloat(); doc.view.cy = it.optDouble("cy", 0.0).toFloat()
            doc.view.zoom = it.optDouble("zoom", 1.0).toFloat(); doc.view.angle = it.optDouble("angle", 0.0).toFloat()
        }
        o.optJSONObject("perspective")?.let { p ->
            doc.perspective.count = p.optInt("count"); doc.perspective.kept = p.optInt("kept"); doc.perspective.snap = p.optBoolean("snap")
            doc.perspective.spacing = p.optDouble("spacing", 0.5).toFloat(); doc.perspective.strength = p.optDouble("strength", 0.5).toFloat()
            p.optJSONArray("points")?.let { a -> for (i in 0 until 3) { doc.perspective.x[i] = a.optDouble(i * 2, 0.0).toFloat(); doc.perspective.y[i] = a.optDouble(i * 2 + 1, 0.0).toFloat() } }
        }
        o.optJSONObject("symmetry")?.let { s ->
            doc.symmetry.mode = Symmetry.Mode.entries.getOrElse(s.optInt("mode")) { Symmetry.Mode.OFF }; doc.symmetry.sectors = s.optInt("sectors", 8).coerceIn(2, 24)
            doc.symmetry.mirrored = s.optBoolean("mirrored", true); doc.symmetry.x = s.optDouble("x", 0.0).toFloat(); doc.symmetry.y = s.optDouble("y", 0.0).toFloat()
        }
        o.optJSONObject("spiral")?.let { doc.spiral.fromJson(it) }
        val pool = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors().coerceIn(2, 6))
        var left = budgetTiles
        val keep = HashSet<String>()
        val a = o.optJSONArray("layers") ?: JSONArray()
        fun fetch(l: Layer) {
            keep.add(doc.layerDir(l).name)
            val files = doc.layerDir(l).listFiles { f -> f.name.endsWith(".t") } ?: emptyArray()
            for (chunk in files.toList().chunked(64)) {
                val jobs = chunk.map { f -> pool.submit(Callable { f to TileCodec.read(f) }) }
                for (j in jobs) {
                    val (f, b) = j.get()
                    val xy = f.name.removeSuffix(".t").split('_')
                    if (b == null || xy.size != 2) continue
                    val k = tileKey(xy[0].toInt(), xy[1].toInt())
                    l.setBitmap(k, b)
                    l.tiles[k]!!.saved = 1
                }
                l.refreshLevels()
                for (f in chunk) if (left-- <= 0) {
                    val xy = f.name.removeSuffix(".t").split('_')
                    l.tiles[tileKey(xy[0].toInt(), xy[1].toInt())]?.bmp = null
                }
            }
        }
        for (i in 0 until a.length()) {
            val lo = a.getJSONObject(i)
            val l = Layer(lo.getInt("id"), lo.optString("name", "Layer"))
            l.visible = lo.optBoolean("visible", true); l.locked = lo.optBoolean("locked"); l.clip = lo.optBoolean("clip"); l.alphaLock = lo.optBoolean("alphaLock"); l.opacity = lo.optDouble("opacity", 1.0).toFloat(); l.blend = Blend.of(lo.optString("blend"))
            lo.optJSONObject("fill")?.let { f -> l.fill = Backdrop().apply { try { fromJson(f) } catch (_: Exception) {} }.takeIf { it.on } }
            doc.layers.add(l); fetch(l)
            if (l.fill != null && lo.has("holes")) l.holes = Layer(lo.getInt("holes"), "").also { fetch(it) }
        }
        pool.shutdown()
        // layers that were deleted in an earlier session
        dir.listFiles()?.forEach { if (it.isDirectory && it.name.startsWith("layer_") && it.name !in keep) it.deleteRecursively() }
        if (doc.layers.isEmpty()) doc.layers.add(doc.newLayer())
        doc.active = o.optInt("active", 0)
        return doc
    }

    /**
     * Saves what changed. Only the list of tiles is made here, everything else happens in the background.
     * Call on the main thread.
     */
    fun save(doc: Document, thumb: Bitmap?, done: (() -> Unit)? = null) {
        val jobs = ArrayList<() -> Unit>()
        for (l in doc.sheets) {
            for (k in l.removed) { val f = doc.tileFile(l, keyX(k), keyY(k)); jobs.add { f.delete() } }
            l.removed.clear()
            for (t in l.tiles.values) if (t.saved != t.version) {
                val b = t.bmp ?: continue
                val f = doc.tileFile(l, t.tx, t.ty)
                t.saved = t.version
                jobs.add { TileCodec.write(f, TileCodec.bytes(b)) }   // a finished tile never changes, edits put a new one in its place
            }
        }
        val p = doc.perspective
        val o = JSONObject().put("name", doc.name).put("paper", doc.paper).put("grain", doc.grain).put("crinkle", doc.crinkle.toDouble()).put("grainSize", doc.grainSize.toDouble()).put("clear", doc.clear).also { if (doc.sky.colors.isNotEmpty()) it.put("sky", doc.sky.toJson()) }.put("nextLayerId", doc.nextLayerId).put("active", doc.active)
            .put("view", JSONObject().put("cx", doc.view.cx.toDouble()).put("cy", doc.view.cy.toDouble()).put("zoom", doc.view.zoom.toDouble()).put("angle", doc.view.angle.toDouble()))
            .put("perspective", JSONObject().put("count", p.count).put("kept", p.kept).put("snap", p.snap).put("spacing", p.spacing.toDouble()).put("strength", p.strength.toDouble())
                .put("points", JSONArray().also { a -> for (i in 0 until 3) { a.put(p.x[i].toDouble()); a.put(p.y[i].toDouble()) } }))
            .put("spiral", doc.spiral.toJson())
            .put("symmetry", JSONObject().put("mode", doc.symmetry.mode.ordinal).put("sectors", doc.symmetry.sectors).put("mirrored", doc.symmetry.mirrored).put("x", doc.symmetry.x.toDouble()).put("y", doc.symmetry.y.toDouble()))
            .put("layers", JSONArray().also { a -> for (l in doc.layers) a.put(JSONObject().put("id", l.id).put("name", l.name)
                .put("visible", l.visible).put("locked", l.locked).put("clip", l.clip).put("alphaLock", l.alphaLock).put("opacity", l.opacity.toDouble()).put("blend", l.blend.name).also { j -> l.fill?.let { j.put("fill", it.toJson()) }; l.holes?.let { j.put("holes", it.id) } }) }).also { if (doc.pose.on) it.put("pose", doc.pose.toJson()); if (doc.face.on) it.put("face", doc.face.toJson()) }
        val json = o.toString(1).toByteArray()
        doc.changed = false
        pending.incrementAndGet()
        io.execute {
            try {
                doc.dir.mkdirs()
                jobs.forEach { it() }
                TileCodec.writeAtomic(File(doc.dir, "drawing.json"), json)
                if (thumb != null) {
                    val out = ByteArrayOutputStream(); thumb.compress(Bitmap.CompressFormat.JPEG, 88, out)
                    TileCodec.writeAtomic(File(doc.dir, "thumb.jpg"), out.toByteArray())
                }
            } catch (e: Exception) { android.util.Log.e("Draw", "save failed", e) }
            finally { pending.decrementAndGet() }
            if (done != null) main.post(done)
        }
    }

    /** Runs [job] after everything queued so far, then [then] on the main thread. */
    fun <T> background(job: () -> T, then: (T) -> Unit) = io.execute { val r = job(); main.post { then(r) } }

    /** Waits until everything queued so far is on storage, but not forever. */
    fun flush(ms: Long = 4000) { try { io.submit {}.get(ms, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: java.util.concurrent.TimeoutException) {} }
}
