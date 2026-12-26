package com.wavecurve.draw.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Drawings that come with the app. Each lies in assets/examples as a zip: the usual drawing.json, a small picture, and
 * every layer as one WebP image, exact to the pixel. They are unpacked into ordinary drawings, which can be changed,
 * copied and deleted.
 */
object Examples {
    /** To be raised when there are new ones. */
    const val EDITION = 2
    val ALL = listOf("hall", "city", "florist")
    private const val MARK = "example_"

    fun of(id: String) = id.startsWith(MARK)
    fun dir(root: File, id: String) = File(root, MARK + id)
    /** The short name of a drawing's folder, if it is an example. */
    fun short(folder: String?) = folder?.takeIf { of(it) }?.removePrefix(MARK)

    /** What the drawings of edition 1, which was sorted by things and not yet by craft, look like when nobody has changed them. */
    private val FIRST = mapOf("hall" to -221134106, "city" to 1064316242, "florist" to -27780858)

    /** Sums up the layers of a drawing and how many tiles it has. Looking at it or renaming its folder leaves this alone. */
    internal fun mark(dir: File): Int {
        val o = JSONObject(File(dir, "drawing.json").readText()); val a = o.getJSONArray("layers"); val s = StringBuilder(o.getString("name")).append(o.optInt("paper")).append(o.optBoolean("grain")).append(o.optJSONObject("sky")?.optBoolean("on") == true).append(o.has("pose"))
        if (o.optBoolean("clear") || o.optDouble("crinkle", 1.0) != 1.0 || o.optDouble("grainSize", 1.0) != 1.0) s.append("paper")
        for (i in 0 until a.length()) { val l = a.getJSONObject(i); for (k in listOf("id", "name", "visible", "locked", "clip", "alphaLock", "blend")) s.append('|').append(l.opt(k)); s.append('|').append(Math.round(l.optDouble("opacity", 1.0) * 100)).append(l.has("fill")) }
        return s.append(tiles(dir).size).toString().hashCode()
    }
    private fun tiles(dir: File) = dir.listFiles { d -> d.isDirectory && d.name.startsWith("layer_") }.orEmpty().flatMap { it.listFiles { t -> t.name.endsWith(".t") }.orEmpty().toList() }

    /** Nobody has painted on it: the layers are as they were, and all tiles were written in one go. When in doubt, somebody has. */
    private fun untouched(dir: File, mark: Int?): Boolean {
        if (File(dir, "drawing.json").lastModified() in STAMP - 3_600_000L..STAMP) return true   // not even opened
        if (mark(dir) != mark) return false
        val t = tiles(dir).map { it.lastModified() }.sorted(); return (1 until t.size).none { t[it] - t[it - 1] > 3000 }
    }

    /** [again]: which ones are to be unpacked now. [kept]: those that were painted on, by their old folder and the one they have now. */
    class Moved(val again: List<String>, val kept: Map<String, String>)

    /** Makes room for a new edition. What was changed becomes a drawing like any other; what was deleted stays away. */
    fun retire(root: File, known: Map<String, Int> = FIRST): Moved {
        val again = ArrayList<String>(); val kept = HashMap<String, String>()
        for ((n, id) in ALL.withIndex()) {
            val dir = dir(root, id); if (!dir.isDirectory) continue
            again.add(id); val f = File(dir, "drawing.json"); if (!f.exists()) continue   // this was interrupted before
            val mine = try { !untouched(dir, known[id]) } catch (e: Exception) { true }
            // the empty folder tells that it is still to come
            if (!mine) { f.delete(); continue }
            val to = File(root, "d" + java.lang.Long.toString(System.currentTimeMillis(), 36) + "e$n")
            if (!dir.renameTo(to)) { again.remove(id); continue }
            kept[dir.name] = to.name; dir.mkdirs()
            try { val g = File(to, "drawing.json"); val time = g.lastModified(); val o = JSONObject(g.readText()); TileCodec.writeAtomic(g, o.put("name", o.optString("name") + " (my version)").toString(1).toByteArray()); g.setLastModified(time) } catch (_: Exception) {}
        }
        return Moved(again, kept)
    }

    fun missing(root: File) = ALL.filter { !File(File(root, MARK + it), "drawing.json").exists() }

    private const val STAMP = 1_000_000_000_000L

    /** Unpacks [which] into [root] and calls [done] after each. They count as older than anything drawn here, so they come after it in the gallery. */
    fun unpack(c: Context, root: File, which: List<String>, done: (String) -> Unit = {}) { for (id in which) { unpack(root, id) { c.assets.open("examples/$id.zip") }; done(id) } }

    internal fun unpack(root: File, id: String, open: () -> InputStream) {
        val dir = dir(root, id)
        try {
            dir.deleteRecursively(); var json: ByteArray? = null; val images = HashMap<Int, Bitmap>()
            ZipInputStream(open().buffered()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break; val data = z.readBytes()
                    when {
                        e.name == "drawing.json" -> json = data
                        e.name == "thumb.jpg" -> TileCodec.writeAtomic(File(dir, e.name), data)
                        e.name.endsWith(".webp") -> { val b = BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inScaled = false; inPremultiplied = false; inPreferredConfig = Bitmap.Config.ARGB_8888 }) ?: error(e.name); images[e.name.removeSuffix(".webp").toInt()] = b }
                    }
                    // one at a time, they are large
                    for ((k, b) in images) tiles(b, File(dir, "layer_$k")); images.values.forEach { it.recycle() }; images.clear()
                }
            }
            // last, so that half a drawing never shows up
            val f = File(dir, "drawing.json"); TileCodec.writeAtomic(f, JSONObject(String(json!!)).toString(1).toByteArray()); f.setLastModified(STAMP - ALL.indexOf(id) * 60_000L)
        } catch (e: Throwable) { android.util.Log.e("AquaDraw", "example $id", e); dir.deleteRecursively() }
    }

    /**
     * Cuts a layer, whose upper left corner is canvas point (0, 0), into tiles. Empty ones are left out. Color is mixed with
     * its cover here: what reads WebP rounds down when it does that, and the picture would come out a shade too dark.
     */
    private fun tiles(b: Bitmap, into: File) {
        val w = b.width; val h = b.height; val all = IntArray(w * h); Px.read(b, all); val t = Px.bitmap(TS, TS); val px = IntArray(TS * TS)
        for (ty in 0..(h - 1) / TS) for (tx in 0..(w - 1) / TS) {
            java.util.Arrays.fill(px, 0); var any = false
            for (y in 0 until minOf(TS, h - ty * TS)) for (x in 0 until minOf(TS, w - tx * TS)) {
                val p = all[(ty * TS + y) * w + tx * TS + x]; val a = p ushr 24; if (a == 0) continue
                any = true; px[y * TS + x] = if (a == 255) p else (a shl 24) or (((p ushr 16 and 255) * a + 127) / 255 shl 16) or (((p ushr 8 and 255) * a + 127) / 255 shl 8) or ((p and 255) * a + 127) / 255
            }
            if (any) { Px.write(t, px); TileCodec.write(File(into, "${tx}_$ty.t"), TileCodec.bytes(t)) }
        }
    }
}
