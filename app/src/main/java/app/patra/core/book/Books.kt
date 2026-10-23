package app.patra.core.book

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import app.patra.core.Images
import app.patra.core.Ocr
import app.patra.data.BookLayout
import app.patra.data.BookMeta
import app.patra.data.Doc
import app.patra.data.DocKind
import app.patra.data.DocStore
import app.patra.data.OcrState
import app.patra.data.PageRef
import app.patra.data.Sheet
import app.patra.data.SheetState
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.max

/**
 * Book mode on disk: a book is an ordinary document (kind Book) plus `book.json` (settings and
 * one entry per photo) and the photos themselves in `raw/`. Everything that changes a book goes
 * through [edit], so the background worker and the screens never overwrite each other.
 */
object Books {
    private val lock = Any()

    fun create(store: DocStore, title: String, author: String, layout: BookLayout, mode: ColorMode, rtl: Boolean): Doc {
        val doc = store.create(title, DocKind.Book)
        BookMeta.save(store, doc.id, BookMeta(title, author, layout, mode, rtl))
        return doc
    }

    fun meta(store: DocStore, id: String): BookMeta? = synchronized(lock) { BookMeta.load(store, id) }

    /** Changes the document and its book settings together. */
    fun <T> edit(store: DocStore, id: String, f: (Doc, BookMeta) -> Triple<Doc, BookMeta, T>): T? = synchronized(lock) {
        val d = store.load(id) ?: return null
        val m = BookMeta.load(store, id) ?: return null
        val (nd, nm, r) = f(d, m)
        if (nm !== m) BookMeta.save(store, id, nm)
        if (nd !== d) store.save(nd.copy(modified = System.currentTimeMillis()))
        r
    }

    /** Stores a new photo (or replaces the photo of [replace]); the worker will process it. */
    fun addPhoto(store: DocStore, id: String, jpeg: ByteArray, insertBefore: String? = null, replace: String? = null): String? {
        val rawName = "s_" + UUID.randomUUID().toString().replace("-", "").take(12) + ".jpg"
        store.writeRaw(id, "raw/$rawName", jpeg)
        return edit(store, id) { d, m ->
            if (replace != null) {
                val old = m.sheets.firstOrNull { it.id == replace } ?: return@edit Triple(d, m, null)
                runCatching { store.deleteRawFile(id, "raw/${old.raw}") }
                val sheets = m.sheets.map { if (it.id == replace) it.copy(raw = rawName, state = SheetState.Waiting, spine = null, spread = null) else it }
                Triple(d, m.copy(sheets = sheets), replace)
            } else {
                val sid = "sh" + UUID.randomUUID().toString().replace("-", "").take(10)
                Triple(d, m.copy(sheets = m.sheets + Sheet(sid, rawName, insertBefore = insertBefore)), sid)
            }
        }
    }

    /** New settings for one photo (spine, layout, colour, flattening): it is processed again. */
    fun redo(store: DocStore, id: String, sheetId: String, change: (Sheet) -> Sheet) {
        edit(store, id) { d, m ->
            Triple(d, m.copy(sheets = m.sheets.map { if (it.id == sheetId) change(it).copy(state = SheetState.Waiting) else it }), Unit)
        }
    }

    /** Runs the whole pipeline for one photo and puts its pages in place. */
    suspend fun process(store: DocStore, id: String, sheetId: String, log: (String) -> Unit = {}) {
        val m0 = meta(store, id) ?: return
        val sheet = m0.sheets.firstOrNull { it.id == sheetId } ?: return
        val raw = decodeUpright(store.readRaw(id, "raw/${sheet.raw}"), 4000) ?: run {
            markFailed(store, id, sheetId); return
        }
        val rgb = Rgb(raw.width, raw.height).also { raw.getPixels(it.px, 0, raw.width, 0, 0, raw.width, raw.height) }
        raw.recycle()
        val spread = sheet.spread ?: when (m0.layout) { BookLayout.Single -> false; BookLayout.Spread -> true; BookLayout.Auto -> null }
        val mode = sheet.mode ?: m0.mode
        val result = Pipeline.process(rgb, SheetOptions(spread = spread, spine = sheet.spine, flatten = sheet.flatten, mode = mode), log)
        // Reading order: right page first for right-to-left books.
        val pages = if (m0.rtl && result.spread) result.pages.reversed() else result.pages
        val refs = pages.map { p ->
            val bmp = Bitmap.createBitmap(p.img.px, p.img.w, p.img.h, Bitmap.Config.ARGB_8888)
            val bytes = ByteArrayOutputStream().also {
                if (p.bw) bmp.compress(Bitmap.CompressFormat.PNG, 100, it) else bmp.compress(Bitmap.CompressFormat.JPEG, 70, it)
            }.toByteArray()
            val ref = store.addPageFile(id, bytes, p.img.w, p.img.h, 0, if (p.bw) "png" else "jpg")
            // Text: read now, while the picture is in memory.
            runCatching {
                val ocrBmp = if (max(bmp.width, bmp.height) > Ocr.READ_SIDE) Images.decode(bytes, Ocr.READ_SIDE)!! else bmp
                store.writeOcr(id, ref, Ocr.read(ocrBmp, 0))
                if (ocrBmp !== bmp) ocrBmp.recycle()
            }.onFailure { log("ocr failed: $it") }
            bmp.recycle()
            ref to p.flags.map { it.name }
        }
        val flags = refs.flatMap { it.second }.distinct()
        edit(store, id) { d, m ->
            val sh = m.sheets.firstOrNull { it.id == sheetId } ?: return@edit Triple(d, m, Unit)
            val newRefs = refs.map { it.first }
            val list = d.pages.toMutableList()
            val oldIdx = list.indexOfFirst { it.file in sh.outs }
            list.filter { it.file in sh.outs }.forEach { store.deletePageFile(id, it) }
            list.removeAll { it.file in sh.outs }
            val at = when {
                oldIdx >= 0 -> oldIdx.coerceAtMost(list.size)
                sh.insertBefore != null -> list.indexOfFirst { it.file == sh.insertBefore }.let { if (it < 0) list.size else it }
                else -> list.size
            }
            list.addAll(at, newRefs)
            // Chapter marks follow the page that replaced them.
            val chapters = m.chapters.toMutableMap()
            sh.outs.forEachIndexed { i, old -> chapters.remove(old)?.let { name -> newRefs.getOrNull(i)?.let { chapters[it.file] = name } } }
            val newSheet = sh.copy(outs = newRefs.map { it.file }, state = SheetState.Done, flags = flags, insertBefore = null,
                foundSpread = result.spread, foundSpine = result.spine)
            val allRead = list.all { store.readOcr(id, it) != null }
            val nd = d.copy(pages = list, ocr = if (allRead) OcrState.Done else d.ocr)
            Triple(nd, m.copy(sheets = m.sheets.map { if (it.id == sheetId) newSheet else it }, chapters = chapters), Unit)
        }
        store.load(id)?.let { d ->
            if (d.pages.firstOrNull()?.file in refs.map { it.first.file }) store.refreshThumb(d)
            app.patra.core.Docs.rebuildText(store, d)
        }
    }

    private fun markFailed(store: DocStore, id: String, sheetId: String) {
        edit(store, id) { d, m -> Triple(d, m.copy(sheets = m.sheets.map { if (it.id == sheetId) it.copy(state = SheetState.Failed) else it }), Unit) }
    }

    /** Removes pages; a photo whose pages are all gone is removed too. */
    fun deletePages(store: DocStore, id: String, files: Set<String>) {
        edit(store, id) { d, m ->
            d.pages.filter { it.file in files }.forEach { store.deletePageFile(id, it) }
            val sheets = m.sheets.mapNotNull { s ->
                val outs = s.outs - files
                if (s.outs.isNotEmpty() && outs.isEmpty()) { runCatching { store.deleteRawFile(id, "raw/${s.raw}") }; null } else s.copy(outs = outs)
            }
            Triple(d.copy(pages = d.pages.filter { it.file !in files }), m.copy(sheets = sheets, chapters = m.chapters - files), Unit)
        }
        store.load(id)?.let { store.refreshThumb(it); app.patra.core.Docs.rebuildText(store, it) }
    }

    fun setPages(store: DocStore, id: String, pages: List<PageRef>) {
        edit(store, id) { d, m ->
            // Turned pages are read again later (the text boxes follow the picture).
            val old = d.pages.associateBy { it.file }
            pages.forEach { p -> if (old[p.file]?.rot != p.rot) store.deleteOcr(id, p) }
            Triple(d.copy(pages = pages), m, Unit)
        }
        store.load(id)?.let { store.refreshThumb(it) }
    }

    fun setChapter(store: DocStore, id: String, file: String, name: String?) {
        edit(store, id) { d, m ->
            Triple(d, m.copy(chapters = if (name.isNullOrBlank()) m.chapters - file else m.chapters + (file to name.trim())), Unit)
        }
    }

    fun setSettings(store: DocStore, id: String, f: (BookMeta) -> BookMeta) {
        edit(store, id) { d, m ->
            val n = f(m)
            Triple(if (n.title != d.name && n.title.isNotBlank()) d.copy(name = n.title) else d, n, Unit)
        }
    }

    /** PDF settings for a book: one page size (the typical page shape, A5 wide), chapter bookmarks, author. */
    fun pdfOptions(store: DocStore, doc: Doc, base: app.patra.core.PdfOptions): app.patra.core.PdfOptions {
        val m = meta(store, doc.id) ?: return base
        val aspects = doc.pages.map { it.shownH.toFloat() / it.shownW }.sorted()
        val aspect = if (aspects.isEmpty()) 1.414f else aspects[aspects.size / 2]
        val w = 420f
        val outline = doc.pages.mapIndexedNotNull { i, p -> m.chapters[p.file]?.let { i to it } }
        return base.copy(title = m.title.ifBlank { doc.name }, author = m.author, fixedPage = w to w * aspect, outline = outline)
    }

    /** A photo from the camera or the gallery, upright, at most [maxSide] pixels long. */
    fun decodeUpright(bytes: ByteArray, maxSide: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth <= 0) return null
        var sample = 1
        while (max(o.outWidth, o.outHeight) / sample > maxSide) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val deg = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90; ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270; else -> 0
        }
        if (deg == 0) return bmp
        val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
        if (r != bmp) bmp.recycle()
        return r
    }
}
