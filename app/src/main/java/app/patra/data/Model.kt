package app.patra.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * One page of a document: a JPEG file in the document's folder plus how to show it.
 * [w]/[h] are the stored image's pixel size; [rot] is a clockwise turn (0, 90, 180, 270)
 * applied when the page is shown or exported, so turning a page never re-compresses it.
 */
data class PageRef(val file: String, val w: Int, val h: Int, val rot: Int = 0) {
    /** Width and height as the page is shown (after the turn). */
    val shownW get() = if (rot % 180 == 0) w else h
    val shownH get() = if (rot % 180 == 0) h else w

    fun toJson() = JSONObject().put("file", file).put("w", w).put("h", h).put("rot", rot)

    companion object {
        fun from(o: JSONObject) = PageRef(o.getString("file"), o.getInt("w"), o.getInt("h"), o.optInt("rot", 0))
    }
}

enum class DocKind { Scan, IdCard, Import, Book }

enum class OcrState { None, Queued, Done, Failed }

/**
 * A document is a folder: `doc.json` (this), `pages/<file>.jpg`, `ocr/<file>.json` and
 * `thumb.jpg`. A finished PDF is never the master copy; PDFs and JPGs are made on export,
 * page by page, so a long document (a 300-page book) never has to fit in memory.
 */
data class Doc(
    val id: String,
    val name: String,
    val created: Long,
    val modified: Long,
    val kind: DocKind,
    val pages: List<PageRef>,
    val ocr: OcrState = OcrState.None,
    val bytes: Long = 0,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("v", 1).put("id", id).put("name", name).put("created", created).put("modified", modified)
        .put("kind", kind.name).put("ocr", ocr.name).put("bytes", bytes)
        .put("pages", JSONArray().apply { pages.forEach { put(it.toJson()) } })

    companion object {
        fun from(o: JSONObject): Doc {
            val arr = o.getJSONArray("pages")
            return Doc(
                id = o.getString("id"),
                name = o.getString("name"),
                created = o.getLong("created"),
                modified = o.getLong("modified"),
                kind = runCatching { DocKind.valueOf(o.getString("kind")) }.getOrDefault(DocKind.Scan),
                pages = List(arr.length()) { PageRef.from(arr.getJSONObject(it)) },
                ocr = runCatching { OcrState.valueOf(o.optString("ocr")) }.getOrDefault(OcrState.None),
                bytes = o.optLong("bytes"),
            )
        }
    }
}

/** A recognised word with its box, in the coordinates of [OcrPage.w] x [OcrPage.h]. */
data class OcrWord(val text: String, val x: Int, val y: Int, val w: Int, val h: Int)

data class OcrLine(val words: List<OcrWord>) {
    val text get() = words.joinToString(" ") { it.text }
}

/**
 * The text found on one page, measured on the page as shown ([rot] tells which turn it was
 * read at; a page turned later is read again). Boxes are in a [w] x [h] pixel space.
 */
data class OcrPage(val w: Int, val h: Int, val rot: Int, val lines: List<OcrLine>) {
    val text get() = lines.joinToString("\n") { it.text }

    fun toJson(): JSONObject = JSONObject().put("w", w).put("h", h).put("rot", rot).put("lines", JSONArray().apply {
        lines.forEach { line ->
            put(JSONArray().apply {
                line.words.forEach { put(JSONArray().put(it.text).put(it.x).put(it.y).put(it.w).put(it.h)) }
            })
        }
    })

    companion object {
        fun from(o: JSONObject): OcrPage {
            val ls = o.getJSONArray("lines")
            return OcrPage(o.getInt("w"), o.getInt("h"), o.optInt("rot"), List(ls.length()) { i ->
                val ws = ls.getJSONArray(i)
                OcrLine(List(ws.length()) { j ->
                    val a = ws.getJSONArray(j)
                    OcrWord(a.getString(0), a.getInt(1), a.getInt(2), a.getInt(3), a.getInt(4))
                })
            })
        }
    }
}
