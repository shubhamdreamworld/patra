package app.patra

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Patra promises English and Hindi screens. This test fails when `values/strings.xml` and
 * `values-hi/strings.xml` diverge: a key present in one file but not the other, a plural missing
 * a quantity, or a translation whose format placeholders (`%1$s`, `%d`…) differ from the English.
 *
 * Strings marked `translatable="false"` in English are exempt (they must then NOT be in Hindi).
 */
class StringsParityTest {
    private val res = sequenceOf("app/src/main/res", "src/main/res").map(::File).first { it.isDirectory }
    private val en = parse(File(res, "values/strings.xml"))
    private val hi = parse(File(res, "values-hi/strings.xml"))

    private data class Entry(val kind: String, val translatable: Boolean, val text: String, val quantities: Set<String>)

    /** Keyed "kind/name": a <string> and a <plurals> may share a name (R.string.pages vs R.plurals.pages). */
    private fun parse(file: File): Map<String, Entry> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val out = LinkedHashMap<String, Entry>()
        val children = doc.documentElement.childNodes
        for (i in 0 until children.length) {
            val e = children.item(i) as? Element ?: continue
            if (e.tagName !in setOf("string", "plurals", "string-array")) continue
            val name = e.getAttribute("name")
            val quantities = if (e.tagName == "plurals") {
                val items = e.getElementsByTagName("item")
                (0 until items.length).map { (items.item(it) as Element).getAttribute("quantity") }.toSet()
            } else emptySet()
            val text = if (e.tagName == "plurals") {
                val items = e.getElementsByTagName("item")
                (0 until items.length).joinToString("\n") { items.item(it).textContent }
            } else e.textContent
            val key = "${e.tagName}/$name"
            assertTrue("$file: duplicate key $key", out.put(key, Entry(e.tagName, e.getAttribute("translatable") != "false", text, quantities)) == null)
        }
        return out
    }

    private fun placeholders(s: String) = Regex("%(\\d+\\$)?[sdf]").findAll(s).map { it.value }.toSortedSet()

    @Test fun everyEnglishStringHasHindi() {
        val missing = en.filter { it.value.translatable && it.key !in hi }.keys
        assertEquals("Missing from values-hi/strings.xml: $missing", emptySet<String>(), missing)
    }

    @Test fun hindiHasNoStrayKeys() {
        val stray = hi.keys.filter { it !in en }
        val untranslatable = hi.keys.filter { en[it]?.translatable == false }
        assertEquals("In values-hi but not in values: $stray", emptyList<String>(), stray)
        assertEquals("translatable=\"false\" strings must not be translated: $untranslatable", emptyList<String>(), untranslatable)
    }

    @Test fun sameKindAndPlaceholders() {
        for ((k, e) in en) {
            val h = hi[k] ?: continue
            assertEquals("$k: <${e.kind}> in English but <${h.kind}> in Hindi", e.kind, h.kind)
            assertEquals("$k: format placeholders differ", placeholders(e.text), placeholders(h.text))
        }
    }

    @Test fun pluralsHaveTheSameQuantities() {
        for ((k, e) in en) {
            if (e.kind != "plurals") continue
            val h = hi[k] ?: continue
            // Hindi uses the same CLDR categories as English (one, other).
            assertEquals("$k: plural quantities differ", e.quantities, h.quantities)
        }
    }

    @Test fun nothingIsLeftUntranslated() {
        // A Hindi entry identical to the English one is fine only when it has no letters
        // (e.g. "A4", "PDF", "%1$s → %2$s") or is a proper name kept in Latin script.
        val allowed = setOf("pdf_settings", "page_size_a4", "page_size_letter", "zip_of_pages", "compressed_done")
        val same = en.filter { (k, e) -> hi[k]?.text == e.text && e.text.any { it.isLetter() } && k.substringAfter('/') !in allowed }.keys
        assertEquals("Hindi strings that are still English: $same", emptySet<String>(), same)
    }
}
