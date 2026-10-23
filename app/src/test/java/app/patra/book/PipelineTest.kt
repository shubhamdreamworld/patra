package app.patra.book

import app.patra.core.book.ColorMode
import app.patra.core.book.Pipeline
import app.patra.core.book.Rgb
import app.patra.core.book.SheetOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Runs the book pipeline on the PC. With -Dpatra.book=<photo.jpg> (and optionally
 * -Dpatra.out=<folder>) it processes a real photo and writes the pages out to look at.
 */
class PipelineTest {
    private fun load(f: File): Rgb {
        val b = ImageIO.read(f)
        val r = Rgb(b.width, b.height)
        b.getRGB(0, 0, b.width, b.height, r.px, 0, b.width)
        return r
    }

    private fun save(r: Rgb, f: File) {
        val b = BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB)
        b.setRGB(0, 0, r.w, r.h, r.px, 0, r.w)
        ImageIO.write(b, "png", f)
    }

    @Test fun spreadPhotoBecomesTwoCleanPages() {
        val path = System.getProperty("patra.book") ?: System.getenv("PATRA_BOOK")
        assumeTrue("no test photo given", path != null && File(path).exists())
        val out = File(System.getProperty("patra.out") ?: System.getenv("PATRA_OUT") ?: "build/book-out").apply { mkdirs() }
        val raw = load(File(path!!))
        for (mode in listOf(ColorMode.Grey, ColorMode.BW)) {
            val t0 = System.currentTimeMillis()
            val r = Pipeline.process(raw, SheetOptions(mode = mode)) { println(it) }
            println("$mode took ${System.currentTimeMillis() - t0} ms")
            assertTrue(r.spread)
            assertEquals(2, r.pages.size)
            r.pages.forEachIndexed { i, p -> save(p.img, File(out, "page-$mode-$i.png")) }
        }
        val flat = Pipeline.process(raw, SheetOptions(mode = ColorMode.Grey, flatten = false))
        flat.pages.forEachIndexed { i, p -> save(p.img, File(out, "page-noflatten-$i.png")) }
    }
}
