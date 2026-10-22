package app.patra.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A finished page image ready to store. */
class PageImage(val jpeg: ByteArray, val w: Int, val h: Int)

class PdfPasswordNeeded : Exception("This PDF is locked with a password")

object Images {

    /** Decodes [bytes] so its long side is about [maxSide] (never more), turned by [rot] degrees. */
    fun decode(bytes: ByteArray, maxSide: Int, rot: Int = 0, mutable: Boolean = false): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth <= 0) return null
        var sample = 1
        while (max(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inMutable = mutable }
        var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        val long = max(bmp.width, bmp.height)
        if (long > maxSide) {
            val s = maxSide.toFloat() / long
            val scaled = Bitmap.createScaledBitmap(bmp, (bmp.width * s).roundToInt().coerceAtLeast(1), (bmp.height * s).roundToInt().coerceAtLeast(1), true)
            if (scaled != bmp) bmp.recycle()
            bmp = scaled
        }
        return rotate(bmp, rot)
    }

    fun rotate(bmp: Bitmap, rot: Int): Bitmap {
        if (rot % 360 == 0) return bmp
        val m = Matrix().apply { postRotate(rot.toFloat()) }
        val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (r != bmp) bmp.recycle()
        return r
    }

    fun jpeg(bmp: Bitmap, quality: Int): ByteArray =
        ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()

    fun size(bytes: ByteArray): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        return o.outWidth to o.outHeight
    }

    private fun isJpeg(b: ByteArray) = b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()

    /**
     * A picture from the phone (scanner output or gallery) as a page: JPEGs that are upright and
     * not huge are kept byte for byte; anything else is turned upright, sized down and re-encoded.
     */
    fun pageFromUri(context: Context, uri: Uri, maxSide: Int = 4000): PageImage? {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val (w, h) = size(bytes)
        if (w <= 0) return null
        val upright = orientation == ExifInterface.ORIENTATION_NORMAL || orientation == ExifInterface.ORIENTATION_UNDEFINED
        if (isJpeg(bytes) && upright && max(w, h) <= maxSide) return PageImage(bytes, w, h)
        var bmp = decode(bytes, maxSide) ?: return null
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
        }
        if (!m.isIdentity) {
            val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (r != bmp) bmp.recycle(); bmp = r
        }
        val flat = onWhite(bmp)
        return PageImage(jpeg(flat, 90), flat.width, flat.height).also { flat.recycle() }
    }

    /** Transparent pictures (PNG) get a white background, as on paper. */
    private fun onWhite(bmp: Bitmap): Bitmap {
        if (!bmp.hasAlpha()) return bmp
        val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(bmp, 0f, 0f, null) }
        bmp.recycle()
        return out
    }

    /**
     * Turns each page of a PDF from the phone into a page picture, one page at a time
     * ([onPage] stores it before the next is drawn). Locked PDFs need [password].
     */
    fun pdfPages(context: Context, uri: Uri, password: String?, dpi: Int = 200, onPage: (PageImage, Int, Int) -> Unit) {
        var temp: File? = null
        val renderer: PdfRenderer = try {
            PdfRenderer(context.contentResolver.openFileDescriptor(uri, "r") ?: error("Can't open the file"))
        } catch (e: SecurityException) {
            if (password == null) throw PdfPasswordNeeded()
            // Unlock with PDFBox into a temporary copy, which Android's renderer can read.
            val t = File(context.cacheDir, "unlock_${System.nanoTime()}.pdf")
            try {
                context.contentResolver.openInputStream(uri)!!.use { input ->
                    PDDocument.load(input, password, MemoryUsageSetting.setupTempFileOnly()).use { d ->
                        d.isAllSecurityToBeRemoved = true
                        d.save(t)
                    }
                }
            } catch (e: InvalidPasswordException) { t.delete(); throw PdfPasswordNeeded() }
            temp = t
            PdfRenderer(ParcelFileDescriptor.open(t, ParcelFileDescriptor.MODE_READ_ONLY))
        }
        try {
            renderer.use { r ->
                for (i in 0 until r.pageCount) {
                    r.openPage(i).use { page ->
                        var s = dpi / 72f
                        val long = max(page.width, page.height) * s
                        if (long > 3300) s *= 3300 / long
                        val bw = (page.width * s).roundToInt().coerceAtLeast(1)
                        val bh = (page.height * s).roundToInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val img = PageImage(jpeg(bmp, 88), bw, bh)
                        bmp.recycle()
                        onPage(img, i, r.pageCount)
                    }
                }
            }
        } finally {
            temp?.delete()
        }
    }

    /**
     * ID card mode: front and back on one A4 sheet at their real size (85.6 x 54 mm), one above
     * the other, as offices ask for a photocopy. 300 dpi.
     */
    fun idCardSheet(cards: List<ByteArray>): PageImage {
        val dpi = 300f
        val mm = dpi / 25.4f
        val pageW = (210 * mm).roundToInt()
        val pageH = (297 * mm).roundToInt()
        val sheet = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val centres = if (cards.size == 1) listOf(0.28f) else listOf(0.28f, 0.62f)
        cards.take(2).forEachIndexed { i, bytes ->
            val bmp = decode(bytes, 2000) ?: return@forEachIndexed
            val landscape = bmp.width >= bmp.height
            val boxW = (if (landscape) 85.6f else 54f) * mm
            val boxH = (if (landscape) 54f else 85.6f) * mm
            val s = min(boxW / bmp.width, boxH / bmp.height)
            val w = bmp.width * s
            val h = bmp.height * s
            val cx = pageW / 2f
            val cy = pageH * centres[i]
            c.drawBitmap(bmp, null, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), paint)
            bmp.recycle()
        }
        val out = PageImage(jpeg(sheet, 92), pageW, pageH)
        sheet.recycle()
        return out
    }

    /**
     * Draws [signature] (transparent PNG) onto a page as shown. [box] is where it goes, as
     * fractions (0..1) of the shown page. The result is upright (turn 0).
     */
    fun stamp(page: ByteArray, rot: Int, signature: Bitmap, box: RectF): PageImage? {
        val bmp = decode(page, 4000, rot, mutable = true) ?: return null
        val canvas = Canvas(bmp)
        val dst = RectF(box.left * bmp.width, box.top * bmp.height, box.right * bmp.width, box.bottom * bmp.height)
        canvas.drawBitmap(signature, null, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        val out = PageImage(jpeg(bmp, 94), bmp.width, bmp.height)
        bmp.recycle()
        return out
    }

    /** Compression: smaller pictures and stronger JPEG. */
    fun recompress(page: ByteArray, rot: Int, maxSide: Int, quality: Int): PageImage? {
        val bmp = decode(page, maxSide, rot) ?: return null
        val out = PageImage(jpeg(bmp, quality), bmp.width, bmp.height)
        bmp.recycle()
        return out
    }
}
