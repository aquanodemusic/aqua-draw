package com.wavecurve.draw.engine

import android.graphics.Bitmap

interface Edit {
    fun undo(d: Document)
    fun redo(d: Document)
    val bytes: Long
}

/** Remembers the previous bitmap of every tile an edit touched. Undo and redo are the same swap. */
class TileEdit(val layer: Layer, private val other: HashMap<Long, Bitmap?>) : Edit {
    override val bytes: Long get() = other.values.count { it != null } * (TS * TS * 4L)
    val keys: Set<Long> get() = other.keys

    /** Takes in an edit of the same layer that came right after this one, so that both are undone at once. */
    fun join(later: TileEdit) { for ((k, b) in later.other) if (k !in other) other[k] = b }

    private fun swap(d: Document) {
        for (k in other.keys.toList()) {
            val now = d.pixels(layer, k)
            layer.setBitmap(k, other[k])
            other[k] = now
        }
    }

    override fun undo(d: Document) = swap(d)
    override fun redo(d: Document) = swap(d)
}

class AddLayer(private val layer: Layer, private val index: Int) : Edit {
    override val bytes = 0L
    override fun undo(d: Document) { d.layers.remove(layer); d.active = index - 1 }
    override fun redo(d: Document) { d.layers.add(index.coerceAtMost(d.layers.size), layer); d.active = index }
}

/** Several new layers next to each other, and which layer one draws on before ([was]) and after ([now]). */
class AddLayers(private val all: List<Layer>, private val at: Int, private val was: Int, private val now: Int) : Edit {
    override val bytes = 0L
    override fun undo(d: Document) { d.layers.removeAll(all); d.active = was }
    override fun redo(d: Document) { d.layers.addAll(at.coerceAtMost(d.layers.size), all); d.active = now }
}

class RemoveLayer(private val layer: Layer, private val index: Int) : Edit {
    override val bytes get() = (layer.tiles.size + (layer.holes?.tiles?.size ?: 0)) * (TS * TS * 4L)
    override fun undo(d: Document) { d.layers.add(index.coerceAtMost(d.layers.size), layer); d.active = index }
    override fun redo(d: Document) { d.layers.remove(layer); d.active = index - 1 }
}

class MoveLayer(private val from: Int, private val to: Int) : Edit {
    override val bytes = 0L
    private fun move(d: Document, a: Int, b: Int) { d.layers.add(b, d.layers.removeAt(a)); d.active = b }
    override fun undo(d: Document) = move(d, to, from)
    override fun redo(d: Document) = move(d, from, to)
}

class LayerOpacity(private val layer: Layer, private val from: Float, private val to: Float) : Edit {
    override val bytes = 0L
    override fun undo(d: Document) { layer.opacity = from }
    override fun redo(d: Document) { layer.opacity = to }
}

class LayerBlend(private val layer: Layer, private val from: Blend, private val to: Blend) : Edit {
    override val bytes = 0L
    override fun undo(d: Document) { layer.blend = from }
    override fun redo(d: Document) { layer.blend = to }
}

/** Any plain setting that went from one value to another. */
class Setting<T>(private val from: T, private val to: T, private val put: (T) -> Unit) : Edit {
    override val bytes = 0L
    override fun undo(d: Document) = put(from)
    override fun redo(d: Document) = put(to)
}

/** A value that may still have changed after the step was recorded. */
class Swap<T>(private var other: T, private val get: () -> T, private val put: (T) -> Unit) : Edit {
    override val bytes = 0L
    private fun flip() { val now = get(); put(other); other = now }
    override fun undo(d: Document) = flip()
    override fun redo(d: Document) = flip()
}

/** A gradient taken from a layer, once it has become paint. */
class LayerFill(private val layer: Layer, private val fill: Backdrop?, private val holes: Layer?) : Edit {
    override val bytes get() = (holes?.tiles?.size ?: 0) * (TS * TS * 4L)
    override fun undo(d: Document) { layer.fill = fill; layer.holes = holes }
    override fun redo(d: Document) { layer.fill = null; layer.holes = null }
}

/** A gradient that was changed. */
class Recolor(private val target: Backdrop, private val from: String, private val to: String) : Edit {
    override val bytes = 0L
    override fun undo(d: Document) = target.fromJson(org.json.JSONObject(from))
    override fun redo(d: Document) = target.fromJson(org.json.JSONObject(to))
}

class Group(private val edits: List<Edit>) : Edit {
    override val bytes get() = edits.sumOf { it.bytes }
    override fun undo(d: Document) { for (e in edits.asReversed()) e.undo(d) }
    override fun redo(d: Document) { for (e in edits) e.redo(d) }
}

class History(private val doc: Document) {
    private val past = ArrayDeque<Edit>()
    private val future = ArrayDeque<Edit>()
    /** Memory the history may hold on to; the oldest steps are forgotten beyond it. */
    var budget = 256L * 1024 * 1024
    var onChange: (() -> Unit)? = null
    /** Changes with every step in either direction. */
    var serial = 0; private set

    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    /** Records an edit that has already been applied. */
    fun push(e: Edit) {
        past.addLast(e)
        future.clear()
        var sum = past.sumOf { it.bytes }
        while (past.size > 1 && (sum > budget || past.size > 400)) sum -= past.removeFirst().bytes
        doc.changed = true; serial++
        onChange?.invoke()
    }

    fun undo(): Boolean {
        val e = past.removeLastOrNull() ?: return false
        e.undo(doc); future.addLast(e); doc.changed = true; serial++; onChange?.invoke()
        return true
    }

    fun redo(): Boolean {
        val e = future.removeLastOrNull() ?: return false
        e.redo(doc); past.addLast(e); doc.changed = true; serial++; onChange?.invoke()
        return true
    }

    /** Forgets the last step, which has turned out to change nothing. */
    fun drop() { past.removeLastOrNull(); serial++; onChange?.invoke() }

    fun clear() { past.clear(); future.clear(); onChange?.invoke() }
}
