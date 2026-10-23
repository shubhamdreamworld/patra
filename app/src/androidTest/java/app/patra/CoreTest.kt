package app.patra

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.patra.core.Docs
import app.patra.core.Images
import app.patra.core.PdfOptions
import app.patra.core.Pdfs
import app.patra.data.DocKind
import app.patra.data.DocStore
import app.patra.data.FileCodec
import app.patra.data.OcrLine
import app.patra.data.OcrPage
import app.patra.data.OcrWord
import app.patra.data.Vault
import app.patra.data.VaultLockedException
import app.patra.data.moveDoc
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.SecureRandom

/** Runs on the phone: vault encryption, the page store and the PDF writer. */
@RunWith(AndroidJUnit4::class)
class CoreTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(ctx.cacheDir, "test-lib").apply { deleteRecursively() }
    private val vaultName = "test-vault"

    @After fun cleanup() {
        root.deleteRecursively()
        File(ctx.filesDir, vaultName).deleteRecursively()
    }

    private fun pageJpeg(): ByteArray {
        val b = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { drawColor(Color.WHITE) }
        return Images.jpeg(b, 85).also { b.recycle() }
    }

    @Test fun vaultEncryptsAtRestAndMovesBothWays() {
        val lib = DocStore(root, { FileCodec.Plain })
        val jpeg = pageJpeg()
        var doc = lib.create("Secret", DocKind.Scan)
        val p = lib.addPageJpeg(doc.id, jpeg, 600, 800)
        doc = lib.save(doc.copy(pages = listOf(p)))
        lib.writeText(doc.id, "PAN ABCDE1234F")

        val vault = Vault(ctx, vaultName)
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        vault.openWithKeyForTest(key)
        moveDoc(doc.id, lib, vault.store)
        assertNull(lib.load(doc.id))
        assertNotNull(vault.store.load(doc.id))
        assertArrayEquals(jpeg, vault.store.readPage(doc.id, p))
        assertEquals("PAN ABCDE1234F", vault.store.readText(doc.id))

        // On disk nothing is readable: no JPEG header, no JSON, no text.
        val dir = vault.store.dir(doc.id)
        val onDisk = File(dir, "pages/${p.file}").readBytes()
        assertFalse(onDisk[0] == 0xFF.toByte() && onDisk[1] == 0xD8.toByte())
        assertFalse(String(File(dir, "doc.json").readBytes(), Charsets.ISO_8859_1).contains("Secret"))
        assertFalse(String(File(dir, "text.txt").readBytes(), Charsets.ISO_8859_1).contains("ABCDE"))

        vault.lock()
        try { vault.store.readPage(doc.id, p); fail("read while locked") } catch (e: VaultLockedException) { }

        vault.openWithKeyForTest(key)
        moveDoc(doc.id, vault.store, lib)
        assertArrayEquals(jpeg, lib.readPage(doc.id, p))
        assertEquals("Secret", lib.load(doc.id)!!.name)
    }

    @Test fun wrongKeyCannotRead() {
        val vault = Vault(ctx, vaultName)
        vault.openWithKeyForTest(ByteArray(32) { 1 })
        val d = vault.store.create("x", DocKind.Scan)
        vault.openWithKeyForTest(ByteArray(32) { 2 })
        assertNull(vault.store.load(d.id))
    }

    @Test fun pdfHasSearchableTextAndPassword() {
        val page = app.patra.data.PageRef("p.jpg", 600, 800, 0)
        val ocr = OcrPage(600, 800, 0, listOf(
            OcrLine(listOf(OcrWord("Hello", 50, 100, 120, 30), OcrWord("PINEAPPLE", 190, 100, 200, 30))),
            OcrLine(listOf(OcrWord("नमस्ते", 50, 200, 150, 40), OcrWord("दुनिया", 220, 200, 150, 40))),
        ))
        val out = File(ctx.cacheDir, "t.pdf")
        Pdfs.writer(PdfOptions("Test", password = "patratest1")).use { w ->
            w.addPage(pageJpeg(), page, ocr)
            w.addPage(pageJpeg(), page.copy(rot = 90), null)
            out.outputStream().use { w.save(it) }
        }
        try { PDDocument.load(out).close(); fail("opened without password") } catch (e: InvalidPasswordException) { }
        PDDocument.load(out, "patratest1").use { d ->
            assertEquals(2, d.numberOfPages)
            val text = PDFTextStripper().getText(d)
            assertTrue(text, text.contains("PINEAPPLE"))
            assertTrue(text, text.contains("नमस्ते"))
            val box = d.getPage(1).mediaBox
            assertTrue("turned page is landscape", box.width > box.height)
        }
    }

    @Test fun mergeSplitCompress() {
        val lib = DocStore(root, { FileCodec.Plain })
        fun make(n: Int): String {
            val d = lib.create("d$n", DocKind.Scan)
            val pages = (1..n).map { lib.addPageJpeg(d.id, pageJpeg(), 600, 800) }
            return lib.save(d.copy(pages = pages)).id
        }
        val a = make(2); val b = make(3)
        val m = Docs.merge(ctx, lib, listOf(a, b), "m")
        assertEquals(5, m.pages.size)
        val parts = Docs.split(ctx, lib, m.id, listOf(2))
        assertEquals(listOf(2, 3), parts.map { it.pages.size })
        val small = Docs.compress(ctx, lib, m.id, Docs.Compression.Small)!!
        assertEquals(5, small.pages.size)
        assertTrue(small.pages.all { maxOf(it.w, it.h) <= 1600 })
    }
}

/** Book pages: black-and-white pages go into the PDF as CCITT Group 4 and still look right. */
@RunWith(AndroidJUnit4::class)
class BookPdfTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun bwPageIsGroup4AndRendersBlack() {
        val w = 800; val h = 1100
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(b).apply {
            drawColor(Color.WHITE)
            drawRect(100f, 100f, 400f, 300f, android.graphics.Paint().apply { color = Color.BLACK })
        }
        val png = java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val out = File(ctx.cacheDir, "bw.pdf")
        Pdfs.writer(PdfOptions("Book", fixedPage = 420f to 577f, outline = listOf(0 to "Chapter 1"), author = "A. Writer")).use { wr ->
            wr.addPage(png, app.patra.data.PageRef("p.png", w, h, 0), null)
            out.outputStream().use { wr.save(it) }
        }
        PDDocument.load(out).use { d ->
            assertEquals(420f, d.getPage(0).mediaBox.width, 0.5f)
            assertEquals("Chapter 1", d.documentCatalog.documentOutline.firstChild.title)
            assertEquals("A. Writer", d.documentInformation.author)
            val res = d.getPage(0).resources
            val name = res.xObjectNames.first()
            val img = res.getXObject(name) as com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
            assertEquals("CCITTFaxDecode", img.cosObject.getCOSName(com.tom_roush.pdfbox.cos.COSName.FILTER).name)
            assertTrue("G4 page is small: ${out.length()}", out.length() < 20_000)
        }
        // Draw it with Android's renderer: the black box is black, the paper white.
        android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(out, android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
            r.openPage(0).use { p ->
                val bmp = Bitmap.createBitmap(420, 577, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                p.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                // Page fitted: the picture is 800x1100 in a 420x577 page (scale ~0.525).
                val inBox = bmp.getPixel((250 * 0.525).toInt(), (200 * 0.525).toInt())
                val paper = bmp.getPixel((600 * 0.525).toInt(), (800 * 0.525).toInt())
                assertTrue("box should be black: ${Integer.toHexString(inBox)}", Color.red(inBox) < 60)
                assertTrue("paper should be white: ${Integer.toHexString(paper)}", Color.red(paper) > 200)
            }
        }
    }
}
