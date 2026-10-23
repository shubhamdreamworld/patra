package app.patra.core

import app.patra.data.OcrPage
import app.patra.data.PageRef
import app.patra.data.PageSize
import com.tom_roush.fontbox.ttf.TTFParser
import com.tom_roush.fontbox.ttf.TrueTypeFont
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.CCITTFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColorSpace
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceGray
import com.tom_roush.pdfbox.pdmodel.PageMode
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitWidthDestination
import android.graphics.BitmapFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import java.io.Closeable
import java.io.File
import java.io.OutputStream
import java.security.SecureRandom
import java.util.Calendar

data class PdfOptions(
    val title: String,
    val pageSize: PageSize = PageSize.Auto,
    /** Adds the recognised text as an invisible layer, so the PDF can be searched and copied from. */
    val textLayer: Boolean = true,
    /** Opens only with this password (AES-256) when set. */
    val password: String? = null,
    val author: String? = null,
    /** Every page this size (points), pictures fitted inside: one page size for a whole book. */
    val fixedPage: Pair<Float, Float>? = null,
    /** Bookmarks: page index → title (chapters). */
    val outline: List<Pair<Int, String>> = emptyList(),
)

/**
 * Writes a PDF one page at a time. The page pictures are embedded as they are (JPEG, never
 * re-compressed). Kept behind this interface so the PDF library can be swapped later.
 */
interface PdfWriter : Closeable {
    fun addPage(jpeg: ByteArray, page: PageRef, ocr: OcrPage?)
    fun save(out: OutputStream)
}

object Pdfs {
    fun writer(options: PdfOptions): PdfWriter = PdfBoxWriter(options)
}

/**
 * PdfBox-Android (Apache-2.0). Uses a temporary file instead of memory for page data, so a
 * book of hundreds of pages does not run out of memory.
 */
private class PdfBoxWriter(private val options: PdfOptions) : PdfWriter {
    private val doc = PDDocument(MemoryUsageSetting.setupTempFileOnly())
    private val fonts = FontSet(doc)

    override fun addPage(jpeg: ByteArray, page: PageRef, ocr: OcrPage?) {
        val dw = page.shownW.toFloat()
        val dh = page.shownH.toFloat()
        val (pw, ph) = pageBox(dw, dh)
        val pdPage = PDPage(PDRectangle(pw, ph))
        doc.addPage(pdPage)
        // Fit the picture inside the page, centred.
        val s = minOf(pw / dw, ph / dh)
        val fw = dw * s
        val fh = dh * s
        val fx = (pw - fw) / 2
        val fy = (ph - fh) / 2
        val img = if (isPng(jpeg)) bwImage(jpeg) else JPEGFactory.createFromByteArray(doc, jpeg)
        PDPageContentStream(doc, pdPage).use { cs ->
            val m = when (page.rot) {
                90 -> Matrix(0f, -fh, fw, 0f, fx, fy + fh)
                180 -> Matrix(-fw, 0f, 0f, -fh, fx + fw, fy + fh)
                270 -> Matrix(0f, fh, -fw, 0f, fx + fw, fy)
                else -> Matrix(fw, 0f, 0f, fh, fx, fy)
            }
            cs.drawImage(img, m)
            if (options.textLayer && ocr != null && ocr.lines.isNotEmpty()) textLayer(cs, ocr, fx, fy, fw, fh)
        }
    }

    private fun pageBox(dw: Float, dh: Float): Pair<Float, Float> {
        options.fixedPage?.let { return it }
        val portrait = dh >= dw
        return when (options.pageSize) {
            PageSize.A4 -> if (portrait) 595.28f to 841.89f else 841.89f to 595.28f
            PageSize.Letter -> if (portrait) 612f to 792f else 792f to 612f
            PageSize.Auto -> {
                val w = if (portrait) 595.28f else 841.89f
                w to w * dh / dw
            }
        }
    }

    /** Invisible text exactly over each word, so selecting and searching find the right spot. */
    private fun textLayer(cs: PDPageContentStream, ocr: OcrPage, fx: Float, fy: Float, fw: Float, fh: Float) {
        val sx = fw / ocr.w
        val sy = fh / ocr.h
        cs.beginText()
        cs.setRenderingMode(RenderingMode.NEITHER)
        for (line in ocr.lines) for ((i, word) in line.words.withIndex()) {
            val runs = fonts.runs(if (i < line.words.lastIndex) word.text + " " else word.text)
            if (runs.isEmpty()) continue
            val size = (word.h * sy).coerceIn(1f, 400f)
            val natural = runs.sumOf { (f, t) -> (f.getStringWidth(t) / 1000f * size).toDouble() }.toFloat()
            if (natural <= 0f) continue
            // A word and the space after it span up to the next word.
            val next = line.words.getOrNull(i + 1)
            val target = (if (next != null && next.x > word.x + word.w) next.x - word.x else word.w) * sx
            val x = fx + word.x * sx
            val baseline = fy + fh - (word.y + word.h) * sy + 0.2f * word.h * sy
            cs.setHorizontalScaling((target / natural * 100f).coerceIn(5f, 2000f))
            cs.setTextMatrix(Matrix.getTranslateInstance(x, baseline))
            for ((f, t) in runs) {
                cs.setFont(f, size)
                cs.showText(t)
            }
        }
        cs.endText()
    }

    override fun save(out: OutputStream) {
        doc.documentInformation.apply {
            title = options.title
            producer = "Patra"
            creator = "Patra"
            options.author?.takeIf { it.isNotBlank() }?.let { author = it }
            creationDate = Calendar.getInstance()
        }
        options.password?.takeIf { it.isNotEmpty() }?.let { pw ->
            val owner = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            val policy = StandardProtectionPolicy(owner, pw, AccessPermission())
            policy.encryptionKeyLength = 256
            doc.protect(policy)
        }
        if (options.outline.isNotEmpty()) {
            val outline = PDDocumentOutline()
            for ((index, name) in options.outline) {
                val page = doc.pages.takeIf { index in 0 until it.count }?.get(index) ?: continue
                val dest = PDPageFitWidthDestination().apply { this.page = page; top = page.mediaBox.height.toInt() }
                outline.addLast(PDOutlineItem().apply { title = name; destination = dest })
            }
            outline.openNode()
            doc.documentCatalog.documentOutline = outline
            doc.documentCatalog.pageMode = PageMode.USE_OUTLINES
        }
        doc.save(out)
    }

    private fun isPng(b: ByteArray) = b.size > 8 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()

    /**
     * A black-and-white page as a CCITT Group 4 image (lossless, typically 30–60 KB a page).
     * PdfBox-Android's own entry point only accepts a kind of bitmap it cannot read, so the bits
     * are packed here and handed to its encoder; if that ever fails, lossless Flate is used.
     */
    private fun bwImage(png: ByteArray): PDImageXObject {
        val bmp = BitmapFactory.decodeByteArray(png, 0, png.size)
        try {
            val w = bmp.width; val h = bmp.height
            val stride = (w + 7) / 8
            val bits = ByteArray(stride * h)
            val row = IntArray(w)
            for (y in 0 until h) {
                bmp.getPixels(row, 0, w, 0, y, w, 1)
                for (x in 0 until w) {
                    val c = row[x]
                    val lum = (((c shr 16) and 255) * 77 + ((c shr 8) and 255) * 150 + (c and 255) * 29) shr 8
                    if (lum < 128) bits[y * stride + (x shr 3)] = (bits[y * stride + (x shr 3)].toInt() or (0x80 ushr (x and 7))).toByte()
                }
            }
            return try {
                val m = CCITTFactory::class.java.getDeclaredMethod("prepareImageXObject",
                    PDDocument::class.java, ByteArray::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, PDColorSpace::class.java)
                m.isAccessible = true
                m.invoke(null, doc, bits, w, h, PDDeviceGray.INSTANCE) as PDImageXObject
            } catch (e: Exception) {
                android.util.Log.w("Patra", "G4 failed, using Flate", e)
                LosslessFactory.createFromImage(doc, bmp)
            }
        } finally { bmp.recycle() }
    }

    override fun close() = doc.close()
}

/**
 * Fonts for the invisible text: a Latin font from PDFBox itself plus the phone's own Noto fonts
 * for Indian scripts (loaded only when a page needs them). Only the letters used are embedded.
 * Shaping is not needed: the text is never drawn, it only has to carry the right Unicode.
 */
private class FontSet(private val doc: PDDocument) {
    private class F(val ttf: TrueTypeFont?, val pd: PDType0Font) {
        fun has(cp: Int) = ttf?.unicodeCmapLookup?.getGlyphId(cp)?.let { it > 0 } ?: true
    }

    private val loaded = mutableListOf<F>()
    private val tried = mutableSetOf<String>()

    init {
        runCatching {
            val stream = PDFBoxResourceLoader.getStream("com/tom_roush/pdfbox/resources/ttf/LiberationSans-Regular.ttf")
            val ttf = TTFParser().parse(stream)
            loaded += F(ttf, PDType0Font.load(doc, ttf, true))
        }
    }

    private fun fontFor(cp: Int): F? {
        loaded.firstOrNull { it.has(cp) }?.let { return it }
        val script = scriptOf(cp) ?: return null
        if (!tried.add(script)) return null
        val dir = File("/system/fonts")
        val files = (dir.listFiles() ?: emptyArray())
            .filter { it.name.contains(script) && it.name.endsWith(".ttf") && it.name.startsWith("NotoSans") }
            .sortedBy { n -> listOf("-Regular", "-VF", "UI").indexOfFirst { n.name.contains(it) }.let { if (it < 0) 9 else it } }
        for (f in files) {
            val font = runCatching {
                val ttf = TTFParser().parse(f)
                F(ttf, PDType0Font.load(doc, ttf, true))
            }.getOrNull() ?: continue
            loaded += font
            if (font.has(cp)) return font
        }
        return loaded.firstOrNull { it.has(cp) }
    }

    private fun scriptOf(cp: Int): String? = when (cp) {
        in 0x0900..0x097F, in 0xA8E0..0xA8FF -> "Devanagari"
        in 0x0A00..0x0A7F -> "Gurmukhi"
        in 0x0980..0x09FF -> "Bengali"
        in 0x0A80..0x0AFF -> "Gujarati"
        in 0x0B80..0x0BFF -> "Tamil"
        in 0x0C00..0x0C7F -> "Telugu"
        else -> null
    }

    /** Splits [s] into pieces that one font can show; letters no font has are left out. */
    fun runs(s: String): List<Pair<PDType0Font, String>> {
        val out = mutableListOf<Pair<PDType0Font, String>>()
        var cur: F? = null
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            i += Character.charCount(cp)
            if (cp == 0x200C || cp == 0x200D) continue // zero-width joiners: no glyph needed
            val f = (if (cur?.has(cp) == true) cur else fontFor(cp)) ?: continue
            if (f !== cur && sb.isNotEmpty()) { out += cur!!.pd to sb.toString(); sb.clear() }
            cur = f
            sb.appendCodePoint(cp)
        }
        if (sb.isNotEmpty() && cur != null) out += cur.pd to sb.toString()
        return out
    }
}
