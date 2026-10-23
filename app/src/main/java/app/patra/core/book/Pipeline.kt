package app.patra.core.book

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ColorMode { Color, Grey, BW }

/** Warnings shown as red badges in the review grid. */
enum class Flag { Blurry, Skewed, NoPage, OddSize }

data class SheetOptions(
    /** null = decide from the picture. */
    val spread: Boolean? = null,
    /** Spine position as a fraction of the straightened width; null = find it. */
    val spine: Double? = null,
    val flatten: Boolean = true,
    val mode: ColorMode = ColorMode.Grey,
    /** Long side of each finished page, in pixels (about 250 dpi for a normal book). */
    val maxSide: Int = 2400,
)

class PageOut(val img: Rgb, val bw: Boolean, val flags: Set<Flag>, val skew: Double, val curveLines: Int, val curveShift: Double)

class SheetOut(val pages: List<PageOut>, val spread: Boolean, val spine: Double)

/**
 * One photo → finished page(s): find the paper, straighten it, split an open book at the
 * spine, flatten the curve, fix the slant, crop to the text with even margins, and clean up
 * the light (colour / grey / black-and-white). Pure Kotlin, one sheet at a time.
 */
object Pipeline {

    /**
     * Just the straightened photo, small (for choosing the spine by hand). The spine fraction on
     * it is the same as in [process]. Also returns whether it looks like an open book.
     */
    fun straighten(raw: Rgb, maxSide: Int): Pair<Rgb, Boolean> {
        val f = max(1, ceil(max(raw.w, raw.h) / 900.0).toInt())
        val quad = Geometry.findPage(raw.shrink(f).gray())?.scale(f.toDouble())
        val q = quad ?: Quad.full(raw.w, raw.h)
        val s = min(1.0, maxSide / max(q.width, q.height))
        val img = Geometry.warp(raw, q, max(1, (q.width * s).roundToInt()), max(1, (q.height * s).roundToInt()))
        return img to Geometry.looksLikeSpread(quad, raw.w, raw.h)
    }

    fun process(raw: Rgb, o: SheetOptions, log: (String) -> Unit = {}): SheetOut {
        // 1. Find the paper on a small copy.
        val f = max(1, ceil(max(raw.w, raw.h) / 900.0).toInt())
        val small = raw.shrink(f).gray()
        val quad = Geometry.findPage(small)?.scale(f.toDouble())
        val spread = o.spread ?: Geometry.looksLikeSpread(quad, raw.w, raw.h)
        log("page quad=${quad != null} spread=$spread")

        // 2. Straighten it (perspective) at a sensible size.
        val q = quad ?: Quad.full(raw.w, raw.h)
        val capW = if (spread) o.maxSide * 2 else o.maxSide
        val s = min(1.0, min(capW / q.width, o.maxSide * 1.1 / q.height))
        val pw = max(1, (q.width * s).roundToInt()); val ph = max(1, (q.height * s).roundToInt())
        val page = if (quad == null && s >= 0.999) raw else Geometry.warp(raw, q, pw, ph)

        // 3. Split an open book at the spine.
        val parts: List<Rgb>
        var spine = 0.5
        if (spread) {
            val sf = max(1, page.w / 800)
            spine = o.spine ?: Geometry.findSpine(page.shrink(sf).gray())
            val cut = (page.w * spine).roundToInt().coerceIn(page.w / 4, page.w * 3 / 4)
            val trim = max(1, page.w / 200) // the fold itself
            parts = listOf(page.crop(0, 0, max(1, cut - trim), page.h), page.crop(min(page.w - 1, cut + trim), 0, page.w, page.h))
            log("spine=${"%.3f".format(spine)}")
        } else parts = listOf(page)

        val out = parts.map { finishPage(it, o, quad == null, log) }
        return SheetOut(out, spread, spine)
    }

    private fun finishPage(src: Rgb, o: SheetOptions, noPage: Boolean, log: (String) -> Unit): PageOut {
        val flags = mutableSetOf<Flag>()
        if (noPage) flags += Flag.NoPage
        var img = src
        // Small grey copy (~1200 px tall) for measuring.
        fun smallOf(r: Rgb): Pair<Gray, Int> { val k = max(1, r.h / 1200); return r.shrink(k).gray() to k }
        var (sg, k) = smallOf(img)
        // Cut away the dark gutter shadow and dark edges left over from the background.
        Ops.darkEdges(sg)?.let { b ->
            img = img.crop(b[0] * k, b[1] * k, (b[2] * k).coerceAtMost(img.w), (b[3] * k).coerceAtMost(img.h))
            val r = smallOf(img); sg = r.first; k = r.second
        }
        val sharp = Ops.sharpness(sg)
        if (sharp < 40) flags += Flag.Blurry

        // 4. Flatten the curve.
        var lines = 0; var shift = 0.0
        if (o.flatten) {
            // Twice: the second pass removes what the first one left.
            repeat(2) {
                val m = Dewarp.measure(sg)
                log("dewarp pass lines=${m?.lines} shift=${m?.maxShift?.let { "%.1f".format(it) }}")
                if (m != null && m.maxShift >= 1.0) {
                    img = Dewarp.apply(img, m, k.toDouble())
                    lines = max(lines, m.lines); shift += m.maxShift * k
                    val r = smallOf(img); sg = r.first; k = r.second
                }
            }
        }

        // 5. Fix the slant.
        val flatSmall = Ops.flattenGray(sg)
        val ink = Ops.sauvola(flatSmall, max(15, (sg.h / 30) or 1), 0.3)
        val angle = Ops.skewAngle(ink, sg.w, sg.h)
        if (abs(angle) >= 4.9) flags += Flag.Skewed
        if (abs(angle) >= 0.1) {
            img = Geometry.rotate(img, -angle)
            val r = smallOf(img); sg = r.first; k = r.second
        }

        // 6. Crop to the text, with even margins (8 % of the text height, at least 4 % of the page).
        val ink2 = Ops.sauvola(Ops.flattenGray(sg), max(15, (sg.h / 30) or 1), 0.3)
        Ops.despeckle(ink2, sg.w, sg.h, max(6, (sg.h / 300) * (sg.h / 300)))
        // The text box in the cropped page, so the margins can be cleaned to plain paper later.
        var text: IntArray? = null
        Ops.contentBox(ink2, sg.w, sg.h)?.let { b ->
            val m = max(((b[3] - b[1]) * 0.08).roundToInt(), (sg.h * 0.04).roundToInt())
            val x0 = ((b[0] - m) * k).coerceAtLeast(0); val y0 = ((b[1] - m) * k).coerceAtLeast(0)
            val x1 = ((b[2] + m) * k).coerceAtMost(img.w); val y1 = ((b[3] + m) * k).coerceAtMost(img.h)
            if (x1 - x0 > img.w / 4 && y1 - y0 > img.h / 4) {
                img = img.crop(x0, y0, x1, y1)
                val pad = m * k / 3
                text = intArrayOf(b[0] * k - x0 - pad, b[1] * k - y0 - pad, b[2] * k - x0 + pad, b[3] * k - y0 + pad)
            }
        }

        // 7. Light and colour.
        val bw = o.mode == ColorMode.BW
        img = when (o.mode) {
            ColorMode.Color -> Ops.flattenRgb(img)
            ColorMode.Grey -> Ops.stretch(Ops.flattenGray(img.gray())).toRgb()
            ColorMode.BW -> {
                val g = Ops.flattenGray(img.gray())
                val b = Ops.sauvola(g, max(25, (g.h / 40) or 1), 0.34)
                Ops.despeckle(b, g.w, g.h, max(3, (g.h / 1000) * (g.h / 1000) * 3))
                val o2 = Gray(g.w, g.h)
                for (i in b.indices) o2.v[i] = if (b[i]) 0 else 255.toByte()
                o2.toRgb()
            }
        }
        // Margins: plain paper (removes page edges, shadows and specks outside the text).
        text?.let { t ->
            if (o.mode != ColorMode.Color) for (y in 0 until img.h) for (x in 0 until img.w) {
                if (x < t[0] || y < t[1] || x >= t[2] || y >= t[3]) img.px[y * img.w + x] = -1
            }
        }
        log("page ${img.w}x${img.h} sharp=${"%.0f".format(sharp)} skew=${"%.1f".format(angle)} lines=$lines shift=${"%.1f".format(shift)}")
        return PageOut(img, bw, flags, angle, lines, shift)
    }
}
