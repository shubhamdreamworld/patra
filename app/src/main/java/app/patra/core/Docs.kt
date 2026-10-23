package app.patra.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import app.patra.data.Doc
import app.patra.data.DocKind
import app.patra.data.DocStore
import app.patra.data.OcrState
import app.patra.data.PageRef
import java.io.OutputStream

/** Document operations shared by the screens and the background workers. All do file I/O. */
object Docs {

    fun newName(context: Context, kind: DocKind): String {
        val stamp = java.text.SimpleDateFormat("d MMM yyyy HH.mm", java.util.Locale.getDefault()).format(java.util.Date())
        val label = context.getString(when (kind) {
            DocKind.IdCard -> app.patra.R.string.kind_id_card
            DocKind.Book -> app.patra.R.string.kind_book
            else -> app.patra.R.string.kind_scan
        })
        return "$label $stamp"
    }

    /** Adds pictures (scanner pages, gallery photos) to a document, creating it if [docId] is null. */
    fun addImages(context: Context, store: DocStore, docId: String?, uris: List<Uri>, kind: DocKind, name: String? = null): Doc {
        var doc = docId?.let { store.load(it) } ?: store.create(name ?: newName(context, kind), kind)
        val added = uris.mapNotNull { uri ->
            val img = Images.pageFromUri(context, uri) ?: return@mapNotNull null
            store.addPageJpeg(doc.id, img.jpeg, img.w, img.h)
        }
        val firstChanged = doc.pages.isEmpty()
        doc = store.save(doc.copy(pages = doc.pages + added, modified = now(), ocr = if (added.isEmpty()) doc.ocr else OcrState.None))
        if (firstChanged) store.refreshThumb(doc)
        return doc
    }

    fun addPageImages(context: Context, store: DocStore, kind: DocKind, images: List<PageImage>, name: String? = null): Doc {
        val doc = store.create(name ?: newName(context, kind), kind)
        val pages = images.map { store.addPageJpeg(doc.id, it.jpeg, it.w, it.h) }
        val saved = store.save(doc.copy(pages = pages, modified = now()))
        store.refreshThumb(saved)
        return saved
    }

    /** A PDF from the phone becomes a document (its pages as pictures, ready for every tool). */
    fun importPdf(context: Context, store: DocStore, uri: Uri, name: String, password: String?, progress: (Int, Int) -> Unit = { _, _ -> }): Doc {
        val doc = store.create(name, DocKind.Import)
        val pages = mutableListOf<PageRef>()
        try {
            Images.pdfPages(context, uri, password) { img, i, n ->
                pages += store.addPageJpeg(doc.id, img.jpeg, img.w, img.h)
                progress(i + 1, n)
            }
        } catch (e: Exception) {
            store.deleteForever(doc.id); throw e
        }
        val saved = store.save(doc.copy(pages = pages, modified = now()))
        store.refreshThumb(saved)
        return saved
    }

    fun rename(store: DocStore, id: String, name: String): Doc? {
        val d = store.load(id) ?: return null
        return store.save(d.copy(name = name.trim().ifEmpty { d.name }, modified = now()))
    }

    /** Saves a new page order / turns / removals. Pages no longer listed are deleted. */
    fun setPages(store: DocStore, id: String, pages: List<PageRef>): Doc? {
        val d = store.load(id) ?: return null
        val keep = pages.map { it.file }.toSet()
        d.pages.filter { it.file !in keep }.forEach { store.deletePageFile(id, it) }
        // A page that was turned is read again, so its text boxes match.
        val old = d.pages.associateBy { it.file }
        pages.forEach { p -> if (old[p.file]?.rot != p.rot) store.deleteOcr(id, p) }
        val ocr = if (pages.all { store.readOcr(id, it) != null }) d.ocr else if (d.ocr == OcrState.None) OcrState.None else OcrState.Queued
        val saved = store.save(d.copy(pages = pages, modified = now(), ocr = ocr))
        if (d.pages.firstOrNull() != pages.firstOrNull()) store.refreshThumb(saved)
        if (ocr == OcrState.Done) rebuildText(store, saved)
        return saved
    }

    /** Copies pages of other documents into a new one (merge, split). */
    fun copyPages(context: Context, store: DocStore, name: String, kind: DocKind, sources: List<Pair<String, PageRef>>): Doc {
        val doc = store.create(name, kind)
        val pages = sources.map { (srcId, p) ->
            val ref = store.addPageJpeg(doc.id, store.readPage(srcId, p), p.w, p.h, p.rot)
            store.readOcr(srcId, p)?.let { store.writeOcr(doc.id, ref, it) }
            ref
        }
        val allRead = pages.isNotEmpty() && pages.all { store.readOcr(doc.id, it) != null }
        val saved = store.save(doc.copy(pages = pages, modified = now(), ocr = if (allRead) OcrState.Done else OcrState.None))
        store.refreshThumb(saved)
        if (allRead) rebuildText(store, saved)
        return saved
    }

    fun merge(context: Context, store: DocStore, ids: List<String>, name: String): Doc {
        val docs = ids.mapNotNull { store.load(it) }
        return copyPages(context, store, name, DocKind.Scan, docs.flatMap { d -> d.pages.map { d.id to it } })
    }

    /** Splits into parts; [cuts] are page counts where a new part begins (e.g. [3] = 1–3, 4–end). */
    fun split(context: Context, store: DocStore, id: String, cuts: List<Int>): List<Doc> {
        val d = store.load(id) ?: return emptyList()
        val bounds = (listOf(0) + cuts.filter { it in 1 until d.pages.size }.distinct().sorted() + d.pages.size)
        return bounds.zipWithNext().mapIndexed { i, (a, b) ->
            val label = if (b - a == 1) "${a + 1}" else "${a + 1}–$b"
            copyPages(context, store, "${d.name} (${context.getString(app.patra.R.string.pages_short)} $label)", d.kind, d.pages.subList(a, b).map { id to it })
        }
    }

    enum class Compression(val maxSide: Int, val quality: Int) { Small(1600, 55), Medium(2200, 70), High(3000, 85) }

    fun compress(context: Context, store: DocStore, id: String, level: Compression): Doc? {
        val d = store.load(id) ?: return null
        val doc = store.create("${d.name} (${context.getString(app.patra.R.string.compressed)})", d.kind)
        val pages = d.pages.mapNotNull { p ->
            val img = Images.recompress(store.readPage(id, p), p.rot, level.maxSide, level.quality) ?: return@mapNotNull null
            // Keep the text if it was read: scale is relative, so the same boxes still fit.
            val ref = store.addPageJpeg(doc.id, img.jpeg, img.w, img.h)
            store.readOcr(id, p)?.let { if (it.rot == p.rot) store.writeOcr(doc.id, ref, it.copy(rot = 0)) }
            ref
        }
        val allRead = pages.isNotEmpty() && pages.all { store.readOcr(doc.id, it) != null }
        val saved = store.save(doc.copy(pages = pages, modified = now(), ocr = if (allRead) OcrState.Done else OcrState.None))
        store.refreshThumb(saved)
        if (allRead) rebuildText(store, saved)
        return saved
    }

    /** Burns the signature into one page (the page becomes upright, its text is kept). */
    fun sign(store: DocStore, id: String, index: Int, signature: Bitmap, box: RectF): Doc? {
        val d = store.load(id) ?: return null
        val p = d.pages.getOrNull(index) ?: return null
        val img = Images.stamp(store.readPage(id, p), p.rot, signature, box) ?: return null
        val ref = store.addPageJpeg(id, img.jpeg, img.w, img.h)
        store.readOcr(id, p)?.let { if (it.rot == p.rot) store.writeOcr(id, ref, it.copy(rot = 0)) }
        store.deletePageFile(id, p)
        val pages = d.pages.toMutableList().also { it[index] = ref }
        val saved = store.save(d.copy(pages = pages, modified = now()))
        if (index == 0) store.refreshThumb(saved)
        return saved
    }

    /** Reads the text of every page that has not been read yet (or was turned since). */
    suspend fun ocr(store: DocStore, id: String, progress: (Int, Int) -> Unit = { _, _ -> }): Doc? {
        var d = store.load(id) ?: return null
        d = store.save(d.copy(ocr = OcrState.Queued))
        d.pages.forEachIndexed { i, p ->
            val have = store.readOcr(id, p)
            if (have == null || have.rot != p.rot) {
                val bmp = Images.decode(store.readPage(id, p), Ocr.READ_SIDE, p.rot)
                if (bmp != null) {
                    val page = Ocr.read(bmp, p.rot)
                    bmp.recycle()
                    store.writeOcr(id, p, page)
                }
            }
            progress(i + 1, d.pages.size)
        }
        // The pages may have changed while reading: save the state on the latest version.
        val latest = store.load(id) ?: return null
        val done = latest.pages.all { store.readOcr(id, it) != null }
        val saved = store.save(latest.copy(ocr = if (done) OcrState.Done else OcrState.Queued))
        rebuildText(store, saved)
        return saved
    }

    fun rebuildText(store: DocStore, d: Doc) {
        store.writeText(d.id, d.pages.mapNotNull { store.readOcr(d.id, it)?.text }.joinToString("\n\n"))
    }

    /** Streams the document into a PDF, one page in memory at a time. */
    fun writePdf(store: DocStore, d: Doc, options: PdfOptions, out: OutputStream, progress: (Int, Int) -> Unit = { _, _ -> }) {
        Pdfs.writer(options).use { w ->
            d.pages.forEachIndexed { i, p ->
                val ocr = if (options.textLayer) store.readOcr(d.id, p)?.takeIf { it.rot == p.rot } else null
                w.addPage(store.readPage(d.id, p), p, ocr)
                progress(i + 1, d.pages.size)
            }
            w.save(out)
        }
    }

    /** One page as a JPEG, upright (pages that were turned are re-encoded once). */
    fun pageJpeg(store: DocStore, id: String, p: PageRef): ByteArray {
        val bytes = store.readPage(id, p)
        if (p.rot == 0 && !p.file.endsWith(".png")) return bytes
        val bmp = Images.decode(bytes, 6000, p.rot) ?: return bytes
        return Images.jpeg(bmp, 92).also { bmp.recycle() }
    }

    private fun now() = System.currentTimeMillis()
}
