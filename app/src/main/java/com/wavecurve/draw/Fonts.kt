package com.wavecurve.draw

import android.graphics.Typeface
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.zip.ZipInputStream

/**
 * Fonts from outside: .ttf, .otf and .ttc files, also straight out of a .zip as most sites hand them out. They are copied into
 * the app, so the file they came from may go. Their order is the order in which they came.
 */
class Fonts(private val dir: File) {
    class Own(val file: File, val name: String, val face: Typeface)

    val all = ArrayList<Own>()

    init { dir.listFiles()?.sortedBy { it.name }?.forEach { f -> read(f)?.let { all.add(it) } } }

    private fun read(f: File): Own? = try {
        val face = if (sound(f)) Typeface.Builder(f).build() else null; if (face == null) null else Own(f, title(f) ?: f.nameWithoutExtension.substringAfter('_'), face)
    } catch (_: Throwable) { null }   // whatever is wrong with it, Android can not draw with it

    /** Copies what [from] holds under the name [name] into the app. An empty list: there was no font in it. They are not in [all] before [take]. */
    fun fetch(name: String, from: InputStream): List<Own> {
        val out = ArrayList<Own>(); val head = ByteArray(4); val s = java.io.BufferedInputStream(from); s.mark(8); var n = 0; while (n < 4) { val k = s.read(head, n, 4 - n); if (k < 0) break; n += k }; s.reset()
        if (head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) {
            val z = ZipInputStream(s); var left = 200
            while (true) { val e = z.nextEntry ?: break; val base = e.name.substringAfterLast('/'); if (e.isDirectory || base.startsWith(".") || KINDS.none { base.endsWith(it, true) }) continue; if (--left < 0) break; keep(base, z)?.let { out.add(it) } }
        } else keep(name, s)?.let { out.add(it) }
        return out
    }

    private fun keep(name: String, from: InputStream): Own? {
        val data = read(from, LARGEST + 1); if (data.size > LARGEST || data.size < 100) return null
        val here = dir.listFiles().orEmpty(); here.firstOrNull { it.length() == data.size.toLong() && it.readBytes().contentEquals(data) }?.let { f -> return Own(f, title(f) ?: f.name, read(f)?.face ?: return null) }   // it was brought before
        dir.mkdirs(); val number = (here.maxOfOrNull { it.name.substringBefore('_').toIntOrNull() ?: 0 } ?: 0) + 1
        val f = File(dir, "%05d_%s".format(java.util.Locale.ROOT, number, name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").takeLast(60).ifBlank { "font" })); f.writeBytes(data)
        val o = read(f); if (o == null) f.delete(); return o
    }

    /** Puts them at the end of [all], and says which of them are new there. */
    fun take(some: List<Own>): List<Own> { val new = some.filter { x -> all.none { it.file == x.file } }.distinctBy { it.file }; all.addAll(new); return new }

    fun remove(o: Own) { all.remove(o); o.file.delete() }

    companion object {
        private val KINDS = listOf(".ttf", ".otf", ".ttc", ".otc")
        private const val LARGEST = 48 shl 20

        /** At most [most] bytes of it. */
        private fun read(s: InputStream, most: Int): ByteArray { val o = java.io.ByteArrayOutputStream(); val b = ByteArray(16384); while (o.size() < most) { val n = s.read(b, 0, minOf(b.size, most - o.size())); if (n < 0) break; o.write(b, 0, n) }; return o.toByteArray() }

        /** Begins like a font and has tables that lie inside the file. Web fonts (woff) do not. */
        private fun sound(f: File): Boolean = f.inputStream().use { s -> val a = read(s, 12); if (a.size < 12) return false; val b = ByteBuffer.wrap(a); when (b.getInt(0)) { 0x00010000, 0x4F54544F, 0x74727565 -> b.getShort(4) in 4..200; 0x74746366 -> b.getInt(8) in 1..200; else -> false } }

        /** The name that the font gives itself. */
        internal fun title(f: File): String? = try { title(f.readBytes()) } catch (_: Exception) { null }
        internal fun title(data: ByteArray): String? {
            val b = ByteBuffer.wrap(data); val start = if (b.getInt(0) == 0x74746366) b.getInt(12) else 0; val n = b.getShort(start + 4).toInt() and 0xFFFF
            for (i in 0 until n) { val at = start + 12 + i * 16; if (b.getInt(at) != 0x6E616D65) continue   // "name"
                val t = b.getInt(at + 8); val count = b.getShort(t + 2).toInt() and 0xFFFF; val text = t + (b.getShort(t + 4).toInt() and 0xFFFF); val found = HashMap<Int, String>()
                for (k in 0 until count) { val r = t + 6 + k * 12; val platform = b.getShort(r).toInt(); val language = b.getShort(r + 4).toInt() and 0xFFFF; val id = b.getShort(r + 6).toInt(); val long = b.getShort(r + 8).toInt() and 0xFFFF; val from = text + (b.getShort(r + 10).toInt() and 0xFFFF)
                    if (id !in intArrayOf(1, 2, 4, 16, 17)) continue; val v = String(data, from, long, if (platform == 1) Charsets.ISO_8859_1 else Charsets.UTF_16BE).trim('\u0000', ' '); if (v.isNotEmpty() && (id !in found || platform == 3 && language == 0x409)) found[id] = v }
                val family = found[16] ?: found[1]; val style = found[17] ?: found[2]
                return found[4] ?: family?.let { if (style == null || style == "Regular") it else "$it $style" }
            }
            return null
        }
    }
}
