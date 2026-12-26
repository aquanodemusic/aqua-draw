package com.wavecurve.draw

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.storage.StorageManager
import android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION
import android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
import android.text.TextUtils
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.wavecurve.draw.ui.*
import com.wavecurve.draw.ui.Aero.dp
import java.io.File
import java.util.concurrent.Executors

/**
 * Browses the phone's real folders for images. It lists what is on disk instead of asking the gallery, so folders the
 * gallery leaves out (names starting with a dot, or marked with a .nomedia file) appear like any other.
 */
class Browser(private val a: MainActivity, private val close: () -> Unit, private val open: (File) -> Unit) : FrameLayout(a) {
    private class Item(val file: File, val dir: Boolean, val time: Long)

    private val main = Handler(Looper.getMainLooper())
    private val disk = Executors.newSingleThreadExecutor()
    private val decode = Executors.newFixedThreadPool(3)
    private val thumbs = object : LruCache<String, Bitmap>(48 * 1024) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount / 1024 }
    private var folder = File(a.settings.folder ?: Environment.getExternalStorageDirectory().path)
    private var items = emptyList<Item>()
    private var ticket = 0
    private val roots: List<Pair<String, File>>

    private val title = label(a, "", 17f, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.START }
    private val empty = label(a, "", 14.5f, color = Aero.INK_SOFT).apply { gravity = Gravity.CENTER; setPadding(dp(30), dp(30), dp(30), dp(30)) }
    private val grid = GridView(a)
    private val up: IconButton

    private val cells = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(i: Int) = items[i]
        override fun getItemId(i: Int) = i.toLong()

        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val cell = old as? Cell ?: Cell()
            cell.show(items[i])
            return cell
        }
    }

    init {
        background = android.graphics.drawable.LayerDrawable(arrayOf(android.graphics.drawable.ColorDrawable(-1), Glass(0f))); isClickable = true
        val storage = a.getSystemService(StorageManager::class.java).storageVolumes.mapNotNull { v -> v.directory?.let { (if (v.isPrimary) "Phone" else v.getDescription(a) ?: "Card") to it } }
        val home = Environment.getExternalStorageDirectory()
        roots = storage.ifEmpty { listOf("Phone" to home) }

        up = IconButton(a, R.drawable.ic_up_level, "Up one folder").apply { setOnClickListener { up() } }
        val sort = IconButton(a, R.drawable.ic_clock, "Newest first").apply {
            fun look() { icon(if (a.settings.byName) R.drawable.ic_sort_name else R.drawable.ic_clock); contentDescription = if (a.settings.byName) "Sorted by name" else "Newest first"; tooltipText = contentDescription }
            look(); setOnClickListener { a.settings.byName = !a.settings.byName; look(); go(folder) }
        }
        val head = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(8), dp(8), dp(4)) }
        val names = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(title) }
        head.addView(up, LinearLayout.LayoutParams(dp(46), dp(46))); head.addView(names, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(4) })
        head.addView(sort, LinearLayout.LayoutParams(dp(44), dp(46)))
        head.addView(IconButton(a, R.drawable.ic_close, "Close", glyph = 20f).apply { setOnClickListener { close() } }, LinearLayout.LayoutParams(dp(44), dp(46)))
        val chips = LinearLayout(a).apply { setPadding(dp(12), 0, dp(12), 0) }
        roots.forEachIndexed { i, (n, f) -> chips.addView(chip(a, n) { go(f) }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(36)).apply { if (i > 0) leftMargin = dp(6) }) }

        grid.apply {
            numColumns = GridView.AUTO_FIT; columnWidth = dp(104); stretchMode = GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing = dp(8); verticalSpacing = dp(8); setPadding(dp(12), dp(10), dp(12), dp(20)); clipToPadding = false; selector = android.graphics.drawable.ColorDrawable(0)
            adapter = cells
            setOnItemClickListener { _, _, i, _ -> val x = items[i]; if (x.dir) go(x.file) else { a.settings.folder = folder.path; open(x.file) } }
        }
        val page = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        page.addView(head); if (storage.size > 1) page.addView(hscroll(a, chips))
        page.addView(FrameLayout(a).apply { addView(grid, LayoutParams(MATCH_PARENT, MATCH_PARENT)); addView(empty, LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER)) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        addView(page, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        if (!folder.isDirectory) folder = home
        go(folder)
    }

    private fun isRoot(f: File) = roots.any { it.second == f } || f == Environment.getExternalStorageDirectory()

    /** One folder up; false when already at the top. */
    fun up(): Boolean {
        if (isRoot(folder)) return false
        folder.parentFile?.let { go(it) }
        return true
    }

    private fun go(to: File) {
        val mine = ++ticket
        val byName = a.settings.byName
        disk.execute {
            val list = to.listFiles()
            var peeks = 0
            val found = (list ?: emptyArray()).mapNotNull { f ->
                if (f.isDirectory) Item(f, true, f.lastModified())
                else if (isImage(f) { peeks++ < 4000 }) Item(f, false, f.lastModified()) else null
            }
            val order = compareByDescending<Item> { it.dir }.thenComparing(
                if (byName) compareBy<Item, String>(String.CASE_INSENSITIVE_ORDER) { it.file.name }
                else Comparator { x, y -> if (x.dir) x.file.name.compareTo(y.file.name, true) else y.time.compareTo(x.time) })
            val sorted = found.sortedWith(order)
            main.post {
                if (mine != ticket) return@post
                folder = to; items = sorted
                title.text = roots.firstOrNull { it.second == to }?.first ?: to.name
                up.isEnabled = !isRoot(to)
                val inside = to.path.contains("/Android/data") || to.path.contains("/Android/obb")
                empty.text = when { list == null || (sorted.isEmpty() && inside) -> "Private to another app"; sorted.isEmpty() -> "Empty"; else -> "" }
                cells.notifyDataSetChanged(); grid.setSelection(0)
                a.settings.folder = to.path
            }
        }
    }

    private inner class Cell : LinearLayout(a) {
        private val image = ImageView(a); private val name = label(a, "", 12f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE; gravity = Gravity.CENTER }
        private var showing = ""

        init {
            orientation = VERTICAL; layoutParams = AbsListView.LayoutParams(MATCH_PARENT, dp(128))
            image.clipToOutline = true; image.outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(12f)) }
            addView(image, LayoutParams(MATCH_PARENT, 0, 1f)); addView(name, LayoutParams(MATCH_PARENT, dp(20)).apply { topMargin = dp(4) })
        }

        fun show(x: Item) {
            val key = x.file.path + x.time
            showing = key; name.text = x.file.name; name.visibility = if (x.dir) VISIBLE else GONE; contentDescription = (if (x.dir) "Folder " else "Image ") + x.file.name
            image.alpha = if (x.dir && x.file.name.startsWith(".")) .62f else 1f
            if (x.dir) {
                image.background = Gel(Gel.Kind.CLEAR, dp(12f)); image.scaleType = ImageView.ScaleType.CENTER
                image.setImageDrawable(a.getDrawable(R.drawable.ic_folder)!!.mutate().apply { setTint(Aero.AQUA) })
                return
            }
            image.background = Checker(dp(7f)); image.scaleType = ImageView.ScaleType.CENTER_CROP
            val have = thumbs.get(key)
            image.setImageBitmap(have)
            if (have == null) decode.execute {
                if (showing != key) return@execute
                val b = try {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(x.file)) { d, info, _ ->
                        val s = maxOf(1f, minOf(info.size.width, info.size.height) / dp(110f))
                        d.setTargetSize((info.size.width / s).toInt().coerceAtLeast(1), (info.size.height / s).toInt().coerceAtLeast(1)); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                } catch (e: Throwable) { null }
                main.post { if (b != null) { thumbs.put(key, b); if (showing == key) image.setImageBitmap(b) } }
            }
        }
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); disk.shutdown(); decode.shutdownNow() }

    companion object {
        private val KNOWN = setOf("jpg", "jpeg", "jpe", "jfif", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "dng", "ico")
        private val OTHER = setOf("mp4", "mkv", "mov", "webm", "3gp", "mp3", "wav", "ogg", "opus", "m4a", "flac", "aac", "pdf", "zip", "apk", "txt", "json", "xml", "db", "html", "nomedia", "exo", "log")

        /** By name, or for unfamiliar names by the first bytes, so renamed and cached pictures are found as well. */
        fun isImage(f: File, mayPeek: () -> Boolean = { true }): Boolean {
            val ext = f.name.substringAfterLast('.', "").lowercase()
            if (ext in KNOWN) return true
            if (ext in OTHER || f.length() < 64 || !mayPeek()) return false
            return try {
                val b = ByteArray(12); f.inputStream().use { if (it.read(b) < 12) return false }
                fun at(i: Int, s: String) = s.indices.all { b[i + it] == s[it].code.toByte() }
                (b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte()) || at(1, "PNG") || at(0, "GIF8") || (at(0, "RIFF") && at(8, "WEBP")) || (at(4, "ftyp") && (at(8, "hei") || at(8, "mif1") || at(8, "avif")))
            } catch (e: Exception) { false }
        }

        fun allowed() = Environment.isExternalStorageManager(Environment.getExternalStorageDirectory())

        /** Opens Android's switch for it; false if this phone has no such page. */
        fun askAccess(a: MainActivity): Boolean = listOf(Intent(ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${a.packageName}")), Intent(ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            .any { try { a.startActivity(it); true } catch (e: Exception) { false } }
    }
}
