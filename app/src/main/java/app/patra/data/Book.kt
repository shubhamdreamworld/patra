package app.patra.data

import app.patra.core.book.ColorMode
import org.json.JSONArray
import org.json.JSONObject

enum class BookLayout { Auto, Single, Spread }
enum class SheetState { Waiting, Done, Failed }

/**
 * One photo taken in Book mode. Its finished pages ([outs], page file names) are in the
 * document's page list; the photo itself stays in `raw/` so every step can be run again
 * (other spine, colour, flattening on/off).
 */
data class Sheet(
    val id: String,
    val raw: String,
    val spread: Boolean? = null,
    val spine: Double? = null,
    val flatten: Boolean = true,
    val mode: ColorMode? = null,
    val outs: List<String> = emptyList(),
    val state: SheetState = SheetState.Waiting,
    val flags: List<String> = emptyList(),
    /** For a new photo: put its pages before this page file (null = at the end). */
    val insertBefore: String? = null,
    /** What the pipeline found (shown in the spine screen). */
    val foundSpread: Boolean = false,
    val foundSpine: Double = 0.5,
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("raw", raw).put("flatten", flatten)
        .put("state", state.name).put("outs", JSONArray(outs)).put("flags", JSONArray(flags))
        .put("foundSpread", foundSpread).put("foundSpine", foundSpine)
        .apply {
            spread?.let { put("spread", it) }; spine?.let { put("spine", it) }; mode?.let { put("mode", it.name) }
            insertBefore?.let { put("insertBefore", it) }
        }

    companion object {
        fun from(o: JSONObject) = Sheet(
            id = o.getString("id"), raw = o.getString("raw"),
            spread = if (o.has("spread")) o.getBoolean("spread") else null,
            spine = if (o.has("spine")) o.getDouble("spine") else null,
            flatten = o.optBoolean("flatten", true),
            mode = if (o.has("mode")) runCatching { ColorMode.valueOf(o.getString("mode")) }.getOrNull() else null,
            outs = o.optJSONArray("outs")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList(),
            state = runCatching { SheetState.valueOf(o.getString("state")) }.getOrDefault(SheetState.Waiting),
            flags = o.optJSONArray("flags")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList(),
            insertBefore = if (o.has("insertBefore")) o.getString("insertBefore") else null,
            foundSpread = o.optBoolean("foundSpread"), foundSpine = o.optDouble("foundSpine", 0.5),
        )
    }
}

/** Book settings and sheets, stored as `book.json` next to `doc.json`. */
data class BookMeta(
    val title: String,
    val author: String = "",
    val layout: BookLayout = BookLayout.Auto,
    val mode: ColorMode = ColorMode.Grey,
    val rtl: Boolean = false,
    /** Page file → chapter name (a PDF bookmark starts there). */
    val chapters: Map<String, String> = emptyMap(),
    val sheets: List<Sheet> = emptyList(),
) {
    fun sheetOf(pageFile: String) = sheets.firstOrNull { pageFile in it.outs }
    val waiting get() = sheets.count { it.state == SheetState.Waiting }

    fun toJson(): JSONObject = JSONObject().put("v", 1).put("title", title).put("author", author)
        .put("layout", layout.name).put("mode", mode.name).put("rtl", rtl)
        .put("chapters", JSONObject().apply { chapters.forEach { (k, v) -> put(k, v) } })
        .put("sheets", JSONArray().apply { sheets.forEach { put(it.toJson()) } })

    companion object {
        const val FILE = "book.json"

        fun from(o: JSONObject): BookMeta {
            val ch = o.optJSONObject("chapters")
            val sh = o.optJSONArray("sheets")
            return BookMeta(
                title = o.optString("title"), author = o.optString("author"),
                layout = runCatching { BookLayout.valueOf(o.getString("layout")) }.getOrDefault(BookLayout.Auto),
                mode = runCatching { ColorMode.valueOf(o.getString("mode")) }.getOrDefault(ColorMode.Grey),
                rtl = o.optBoolean("rtl"),
                chapters = ch?.keys()?.asSequence()?.associateWith { ch.getString(it) } ?: emptyMap(),
                sheets = sh?.let { a -> List(a.length()) { Sheet.from(a.getJSONObject(it)) } } ?: emptyList(),
            )
        }

        fun load(store: DocStore, id: String): BookMeta? = runCatching {
            from(JSONObject(String(store.readRaw(id, FILE))))
        }.getOrNull()

        fun save(store: DocStore, id: String, meta: BookMeta) = store.writeRaw(id, FILE, meta.toJson().toString().toByteArray())
    }
}
