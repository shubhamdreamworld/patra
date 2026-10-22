package app.patra.core

import android.graphics.Bitmap
import android.graphics.Rect
import app.patra.data.OcrLine
import app.patra.data.OcrPage
import app.patra.data.OcrWord
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import kotlin.math.max
import kotlin.math.min

/**
 * On-device text recognition (ML Kit Text Recognition v2, models bundled in the app, so it
 * works offline). Each page is read twice — by the Latin model and by the Devanagari model —
 * and the two are merged line by line: Hindi/Marathi lines come from the Devanagari model,
 * everything else from the Latin model.
 */
object Ocr {
    private val latin by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val devanagari by lazy { TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build()) }

    /** The long side the page is read at: big enough for small print, small enough to be quick. */
    const val READ_SIDE = 2600

    suspend fun read(bitmap: Bitmap, rot: Int): OcrPage {
        val img = InputImage.fromBitmap(bitmap, 0)
        val lat = latin.process(img).await()
        val dev = devanagari.process(img).await()
        return merge(bitmap.width, bitmap.height, rot, lines(lat), lines(dev))
    }

    private class L(val box: Rect, val line: OcrLine)

    private fun lines(t: Text): List<L> = t.textBlocks.flatMap { b ->
        b.lines.mapNotNull { l ->
            val box = l.boundingBox ?: return@mapNotNull null
            val words = l.elements.mapNotNull { e ->
                val r = e.boundingBox ?: return@mapNotNull null
                OcrWord(e.text, r.left, r.top, r.width(), r.height())
            }
            if (words.isEmpty()) null else L(box, OcrLine(words))
        }
    }

    private fun hasDevanagari(s: String) = s.any { it in 'ऀ'..'ॿ' || it in '꣠'..'ꣿ' }

    private fun overlap(a: Rect, b: Rect): Float {
        val ix = max(0, min(a.right, b.right) - max(a.left, b.left))
        val iy = max(0, min(a.bottom, b.bottom) - max(a.top, b.top))
        val inter = ix.toFloat() * iy
        val small = min(a.width() * a.height(), b.width() * b.height()).coerceAtLeast(1)
        return inter / small
    }

    private fun merge(w: Int, h: Int, rot: Int, lat: List<L>, dev: List<L>): OcrPage {
        val hindi = dev.filter { hasDevanagari(it.line.text) }
        val kept = hindi + lat.filter { l -> hindi.none { overlap(it.box, l.box) > 0.4f } }
        // Reading order: top to bottom, then left to right for lines on the same row.
        val rows = mutableListOf<MutableList<L>>()
        for (l in kept.sortedBy { it.box.centerY() }) {
            val row = rows.lastOrNull()
            if (row != null && overlapY(row.last().box, l.box)) row += l else rows += mutableListOf(l)
        }
        return OcrPage(w, h, rot, rows.flatMap { r -> r.sortedBy { it.box.left } }.map { it.line })
    }

    private fun overlapY(a: Rect, b: Rect): Boolean {
        val iy = min(a.bottom, b.bottom) - max(a.top, b.top)
        return iy > 0.5f * min(a.height(), b.height())
    }
}
