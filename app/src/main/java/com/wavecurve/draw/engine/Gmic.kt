package com.wavecurve.draw.engine

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** One setting of a filter of G'MIC. */
class Dial(val kind: Kind, val label: String, val start: FloatArray, val text: String, val lo: Float, val hi: Float, val names: List<String>, val hidden: Boolean) {
    enum class Kind { INT, FLOAT, BOOL, CHOICE, COLOR, TEXT, VALUE, POINT, BUTTON, FILE }
    val shown get() = !hidden && kind != Kind.VALUE && kind != Kind.FILE
}

/** A filter of G'MIC as it describes itself. */
class Spell(val folder: String, val name: String, val command: String, val about: String, val dials: List<Dial>)

/** A [spell] and how it is set. */
class Recipe(val spell: Spell) {
    val v = Array(spell.dials.size) { spell.dials[it].start.copyOf() }; val text = Array(spell.dials.size) { spell.dials[it].text }

    /** The line that G'MIC understands. */
    fun command(): String = if (v.isEmpty()) spell.command else spell.command + " " + spell.dials.indices.joinToString(",") { i ->
        when (spell.dials[i].kind) { Dial.Kind.TEXT, Dial.Kind.FILE -> quoted(text[i]); Dial.Kind.VALUE -> text[i]; Dial.Kind.INT, Dial.Kind.BOOL, Dial.Kind.CHOICE, Dial.Kind.BUTTON -> Math.round(v[i][0]).toString(); else -> v[i].joinToString(",") { number(it) } } }

    private fun number(x: Float): String { val s = String.format(Locale.ROOT, "%.5f", x); return if ('.' in s) s.trimEnd('0').trimEnd('.') else s }

    companion object {
        /** Whatever is written there must reach the filter as text and nothing else. */
        fun quoted(s: String) = "\"" + s.map { when (it) { '"' -> "\\\""; '\\' -> "\\\\"; '$' -> "\\$"; '{' -> "\\{"; '}' -> "\\}"; '\n' -> "\\n"; else -> it.toString() } }.joinToString("") + "\""
    }
}

/**
 * Hundreds of filters by the makers of G'MIC (https://gmic.eu), which also come with Krita. They are written in a
 * language of their own, and what runs it is not Java: see tools/gmic. It is there for phones with 64 bits only; on
 * others [ready] says no. Everything happens on one thread, one filter after the other, and the last wish counts.
 */
object Gmic {
    class Picture(val px: IntArray, val w: Int, val h: Int)

    internal var load: () -> Unit = { System.loadLibrary("gmic") }
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(null, r, "gmic", 48L shl 20).apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }
    private val wish = AtomicInteger(); @Volatile private var open = false; @Volatile var running = false; private set

    val ready: Boolean by lazy { try { load(); progress(); true } catch (_: Throwable) { false } }

    @JvmStatic private external fun open(commands: ByteArray, home: ByteArray): ByteArray
    @JvmStatic private external fun run(command: ByteArray, px: IntArray, size: IntArray): Any?
    @JvmStatic private external fun progress(): Float
    @JvmStatic private external fun stop()

    /** 0 to 1, or less than 0 if the filter does not say. */
    fun far(): Float = if (ready && running) progress() / 100 else -1f

    /** Ends what is running, and forgets what was asked for. */
    fun halt() { wish.incrementAndGet(); if (ready && running) stop() }

    /**
     * Works on [w] x [h] premultiplied pixels in the order of [Px]. [done] is called from the thread of G'MIC with a picture
     * or with what went wrong, unless something else was asked for in the meantime.
     */
    fun apply(command: String, px: IntArray, w: Int, h: Int, home: File, commands: () -> ByteArray, done: (Picture?, String?) -> Unit) {
        halt(); val mine = wish.get(); fun late() = wish.get() != mine
        thread.execute {
            if (late()) return@execute; running = true
            var p: Picture? = null; var err: String? = null
            try {
                home.mkdirs()
                if (!open) { val m = open(commands(), home.path.toByteArray()); if (m.isNotEmpty()) err = String(m) else open = true }
                // it may have been called off before it had begun, when there was nothing to stop yet
                if (err == null && !late()) { val s = intArrayOf(w, h, Px.R); when (val r = run(command.toByteArray(), px, s)) { is IntArray -> p = Picture(r, s[0], s[1]); is ByteArray -> { err = String(r); open = false }; else -> err = "out of memory" } }
            } catch (_: OutOfMemoryError) { err = "out of memory"; open = false } catch (e: Throwable) { err = e.message ?: "failed"; open = false } finally { running = false; home.listFiles()?.forEach { it.deleteRecursively() } }
            if (!late()) done(p, err)
        }
    }

    /** For tests: waits until everything is done. */
    internal fun settle() { thread.submit {}.get() }

    fun read(json: String): List<Pair<String, List<Spell>>> {
        val all = JSONArray(json)
        return List(all.length()) { i -> val g = all.getJSONObject(i); val name = g.getString("n"); val f = g.getJSONArray("f"); name to List(f.length()) { j -> spell(name, f.getJSONObject(j)) } }.filter { it.second.isNotEmpty() }
    }

    private fun spell(folder: String, o: JSONObject): Spell {
        val p = o.getJSONArray("p")
        return Spell(folder, o.getString("n"), o.getString("c"), o.optString("d"), List(p.length()) { i ->
            val q = p.getJSONObject(i); val v = q.opt("v"); val nums = when (v) { is Number -> floatArrayOf(v.toFloat()); is Boolean -> floatArrayOf(if (v) 1f else 0f); is JSONArray -> FloatArray(v.length()) { v.getDouble(it).toFloat() }; else -> floatArrayOf(0f) }
            val names = q.optJSONArray("o"); Dial(Dial.Kind.valueOf(q.getString("t").uppercase(Locale.ROOT)), q.optString("n"), nums, v as? String ?: "", q.optDouble("a", 0.0).toFloat(), q.optDouble("b", 100.0).toFloat(), if (names == null) emptyList() else List(names.length()) { names.getString(it) }, q.optInt("h") == 1)
        })
    }
}
