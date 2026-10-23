package app.patra.data

import android.graphics.Bitmap
import app.patra.core.Images
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** How a store's files are kept on disk: as they are, or encrypted (the vault). */
interface FileCodec {
    fun encode(plain: ByteArray): ByteArray
    fun decode(stored: ByteArray): ByteArray

    object Plain : FileCodec {
        override fun encode(plain: ByteArray) = plain
        override fun decode(stored: ByteArray) = stored
    }
}

/**
 * Documents in one folder ([root]/<id>/...). The library and the vault are two stores that
 * differ only in their [codec], so every screen and tool works the same on both.
 * All calls do file I/O: call them off the main thread.
 */
class DocStore(val root: File, private val codecProvider: () -> FileCodec, private val trashDir: File? = null) {
    val codec get() = codecProvider()

    init { root.mkdirs() }

    fun dir(id: String) = File(root, id)
    private fun file(id: String, name: String) = File(dir(id), name)

    @Synchronized
    fun list(): List<Doc> = (root.listFiles() ?: emptyArray()).filter { it.isDirectory }.mapNotNull { load(it.name) }

    @Synchronized
    fun load(id: String): Doc? = runCatching {
        val f = file(id, DOC_JSON)
        if (!f.exists()) null else Doc.from(JSONObject(String(codec.decode(f.readBytes()))))
    }.getOrNull()

    @Synchronized
    fun save(doc: Doc): Doc {
        val sized = doc.copy(bytes = doc.pages.sumOf { File(dir(doc.id), "$PAGES/${it.file}").length() })
        dir(doc.id).mkdirs()
        writeAtomic(file(doc.id, DOC_JSON), codec.encode(sized.toJson().toString().toByteArray()))
        return sized
    }

    fun create(name: String, kind: DocKind): Doc {
        val now = System.currentTimeMillis()
        val id = "d" + now.toString(36) + UUID.randomUUID().toString().take(6)
        File(dir(id), PAGES).mkdirs()
        return save(Doc(id, name, now, now, kind, emptyList()))
    }

    /** Stores a JPEG as a new page file (not yet listed in the doc) and returns its reference. */
    fun addPageJpeg(id: String, jpeg: ByteArray, w: Int, h: Int, rot: Int = 0): PageRef = addPageFile(id, jpeg, w, h, rot, "jpg")

    /** A page picture of any kind: "jpg", or "png" for black-and-white book pages. */
    fun addPageFile(id: String, jpeg: ByteArray, w: Int, h: Int, rot: Int, ext: String): PageRef {
        val name = "p_" + UUID.randomUUID().toString().replace("-", "").take(16) + "." + ext
        File(dir(id), PAGES).mkdirs()
        writeAtomic(file(id, "$PAGES/$name"), codec.encode(jpeg))
        return PageRef(name, w, h, rot)
    }

    fun readPage(id: String, page: PageRef): ByteArray = codec.decode(file(id, "$PAGES/${page.file}").readBytes())

    fun pageSize(id: String, page: PageRef): Long = file(id, "$PAGES/${page.file}").length()

    fun deletePageFile(id: String, page: PageRef) {
        file(id, "$PAGES/${page.file}").delete()
        file(id, "$OCR/${page.file}.json").delete()
    }

    fun readOcr(id: String, page: PageRef): OcrPage? = runCatching {
        val f = file(id, "$OCR/${page.file}.json")
        if (!f.exists()) null else OcrPage.from(JSONObject(String(codec.decode(f.readBytes()))))
    }.getOrNull()

    fun writeOcr(id: String, page: PageRef, ocr: OcrPage) {
        File(dir(id), OCR).mkdirs()
        writeAtomic(file(id, "$OCR/${page.file}.json"), codec.encode(ocr.toJson().toString().toByteArray()))
    }

    fun deleteOcr(id: String, page: PageRef) { file(id, "$OCR/${page.file}.json").delete() }

    /** All recognised text of the document, page after page (for search and "Copy text"). */
    fun readText(id: String): String = runCatching {
        val f = file(id, TEXT)
        if (!f.exists()) "" else String(codec.decode(f.readBytes()))
    }.getOrDefault("")

    fun writeText(id: String, text: String) = writeAtomic(file(id, TEXT), codec.encode(text.toByteArray()))

    fun readThumb(id: String): ByteArray? = runCatching {
        val f = file(id, THUMB)
        if (!f.exists()) null else codec.decode(f.readBytes())
    }.getOrNull()

    /** Re-makes the thumbnail from the first page (call after the first page changed). */
    fun refreshThumb(doc: Doc) {
        val first = doc.pages.firstOrNull() ?: run { file(doc.id, THUMB).delete(); return }
        val bmp: Bitmap = Images.decode(readPage(doc.id, first), maxSide = 480, rot = first.rot) ?: return
        writeAtomic(file(doc.id, THUMB), codec.encode(Images.jpeg(bmp, 80)))
        bmp.recycle()
    }

    /** Moves a document to the trash (Undo puts it back; the trash is emptied later). */
    @Synchronized
    fun trash(id: String): Boolean {
        val t = trashDir ?: return dir(id).deleteRecursively()
        t.mkdirs()
        File(t, id).deleteRecursively()
        return dir(id).renameTo(File(t, id))
    }

    @Synchronized
    fun restore(id: String): Boolean {
        val t = trashDir ?: return false
        return File(t, id).renameTo(dir(id))
    }

    fun purge(id: String) { trashDir?.let { File(it, id).deleteRecursively() } }

    fun emptyTrash() { trashDir?.listFiles()?.forEach { it.deleteRecursively() } }

    @Synchronized
    fun deleteForever(id: String) { dir(id).deleteRecursively() }

    /** Every file of a document, relative to its folder (used to move it in or out of the vault). */
    fun files(id: String): List<String> {
        val base = dir(id)
        return base.walkTopDown().filter { it.isFile }.map { it.relativeTo(base).invariantSeparatorsPath }.toList()
    }

    fun deleteRawFile(id: String, rel: String) { file(id, rel).delete() }

    fun readRaw(id: String, rel: String): ByteArray = codec.decode(file(id, rel).readBytes())

    fun writeRaw(id: String, rel: String, bytes: ByteArray) {
        val f = file(id, rel)
        f.parentFile?.mkdirs()
        writeAtomic(f, codec.encode(bytes))
    }

    private fun writeAtomic(f: File, bytes: ByteArray) {
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    companion object {
        const val DOC_JSON = "doc.json"
        const val PAGES = "pages"
        const val OCR = "ocr"
        const val TEXT = "text.txt"
        const val THUMB = "thumb.jpg"
    }
}
