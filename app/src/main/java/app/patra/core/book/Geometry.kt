package app.patra.core.book

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** A point in pixels. */
data class Pt(val x: Double, val y: Double)

/** Four corners: top-left, top-right, bottom-right, bottom-left. */
data class Quad(val tl: Pt, val tr: Pt, val br: Pt, val bl: Pt) {
    fun scale(s: Double) = Quad(Pt(tl.x * s, tl.y * s), Pt(tr.x * s, tr.y * s), Pt(br.x * s, br.y * s), Pt(bl.x * s, bl.y * s))
    val width get() = (hypot(tr.x - tl.x, tr.y - tl.y) + hypot(br.x - bl.x, br.y - bl.y)) / 2
    val height get() = (hypot(bl.x - tl.x, bl.y - tl.y) + hypot(br.x - tr.x, br.y - tr.y)) / 2
    companion object {
        fun full(w: Int, h: Int) = Quad(Pt(0.0, 0.0), Pt(w.toDouble(), 0.0), Pt(w.toDouble(), h.toDouble()), Pt(0.0, h.toDouble()))
    }
}

object Geometry {

    /**
     * Finds the paper (one page or an open book) on a darker background: the biggest bright
     * region after Otsu thresholding, and its four extreme corners. Works on a small picture.
     * Returns null when no clear page is visible (then the whole photo is used).
     */
    fun findPage(g: Gray): Quad? {
        val b = Ops.blur(g, 2)
        val t = Ops.otsu(b)
        val w = g.w; val h = g.h
        val bright = BooleanArray(w * h) { b.at(it) > t }
        // Biggest 4-connected bright region.
        val label = IntArray(w * h)
        val stack = IntArray(w * h)
        var bestSize = 0; var next = 0
        val sizes = ArrayList<Int>()
        for (s in bright.indices) {
            if (!bright[s] || label[s] != 0) continue
            next++
            var sp = 0; var n = 0
            stack[sp++] = s; label[s] = next
            while (sp > 0) {
                val p = stack[--sp]; n++
                val x = p % w; val y = p / w
                if (x > 0 && bright[p - 1] && label[p - 1] == 0) { label[p - 1] = next; stack[sp++] = p - 1 }
                if (x < w - 1 && bright[p + 1] && label[p + 1] == 0) { label[p + 1] = next; stack[sp++] = p + 1 }
                if (y > 0 && bright[p - w] && label[p - w] == 0) { label[p - w] = next; stack[sp++] = p - w }
                if (y < h - 1 && bright[p + w] && label[p + w] == 0) { label[p + w] = next; stack[sp++] = p + w }
            }
            sizes += n
            if (n > bestSize) bestSize = n
        }
        // An open book's gutter shadow can cut the paper in two: take every big bright region.
        val keep = BooleanArray(next + 1)
        var total = 0
        sizes.forEachIndexed { i, n -> if (n >= bestSize / 4) { keep[i + 1] = true; total += n } }
        val area = w * h
        if (total < area * 0.15 || total > area * 0.97) return null
        // Extreme corners of the region.
        var tl = Pt(0.0, 0.0); var tr = tl; var br = tl; var bl = tl
        var sMin = Double.MAX_VALUE; var sMax = -Double.MAX_VALUE; var dMin = Double.MAX_VALUE; var dMax = -Double.MAX_VALUE
        for (y in 0 until h) for (x in 0 until w) {
            if (!keep[label[y * w + x]]) continue
            val s = (x + y).toDouble(); val d = (x - y).toDouble()
            if (s < sMin) { sMin = s; tl = Pt(x.toDouble(), y.toDouble()) }
            if (s > sMax) { sMax = s; br = Pt(x + 1.0, y + 1.0) }
            if (d > dMax) { dMax = d; tr = Pt(x + 1.0, y.toDouble()) }
            if (d < dMin) { dMin = d; bl = Pt(x.toDouble(), y + 1.0) }
        }
        val q = Quad(tl, tr, br, bl)
        if (q.width < w * 0.3 || q.height < h * 0.3) return null
        return q
    }

    /** 3x3 homography mapping the unit rectangle (0..W, 0..H) to [q]. */
    private fun homography(q: Quad, W: Double, H: Double): DoubleArray {
        // Square-to-quad (Heckbert), then scale.
        val x0 = q.tl.x; val y0 = q.tl.y; val x1 = q.tr.x; val y1 = q.tr.y
        val x2 = q.br.x; val y2 = q.br.y; val x3 = q.bl.x; val y3 = q.bl.y
        val dx1 = x1 - x2; val dx2 = x3 - x2; val dx3 = x0 - x1 + x2 - x3
        val dy1 = y1 - y2; val dy2 = y3 - y2; val dy3 = y0 - y1 + y2 - y3
        val a: Double; val b: Double; val c: Double; val d: Double; val e: Double; val f: Double; val g: Double; val h: Double
        if (abs(dx3) < 1e-9 && abs(dy3) < 1e-9) {
            a = x1 - x0; b = x3 - x0; c = x0; d = y1 - y0; e = y3 - y0; f = y0; g = 0.0; h = 0.0
        } else {
            val den = dx1 * dy2 - dx2 * dy1
            g = (dx3 * dy2 - dx2 * dy3) / den
            h = (dx1 * dy3 - dx3 * dy1) / den
            a = x1 - x0 + g * x1; b = x3 - x0 + h * x3; c = x0
            d = y1 - y0 + g * y1; e = y3 - y0 + h * y3; f = y0
        }
        // (u, v) in unit square → divide by W, H.
        return doubleArrayOf(a / W, b / H, c, d / W, e / H, f, g / W, h / H, 1.0)
    }

    /** Straightens the quad [q] of [src] into a [outW] x [outH] rectangle (bilinear). */
    fun warp(src: Rgb, q: Quad, outW: Int, outH: Int): Rgb {
        val m = homography(q, outW.toDouble(), outH.toDouble())
        val out = Rgb(outW, outH)
        for (y in 0 until outH) {
            val v = y + 0.5
            for (x in 0 until outW) {
                val u = x + 0.5
                val z = m[6] * u + m[7] * v + m[8]
                val sx = (m[0] * u + m[1] * v + m[2]) / z - 0.5
                val sy = (m[3] * u + m[4] * v + m[5]) / z - 0.5
                out.px[y * outW + x] = sample(src, sx, sy)
            }
        }
        return out
    }

    /** Bilinear sample with white outside the picture. */
    fun sample(src: Rgb, sx: Double, sy: Double): Int {
        if (sx < -1 || sy < -1 || sx > src.w || sy > src.h) return -1
        val x0 = floor(sx).toInt(); val y0 = floor(sy).toInt()
        val ax = sx - x0; val ay = sy - y0
        fun p(x: Int, y: Int) = if (x < 0 || y < 0 || x >= src.w || y >= src.h) -1 else src.px[y * src.w + x]
        val c00 = p(x0, y0); val c10 = p(x0 + 1, y0); val c01 = p(x0, y0 + 1); val c11 = p(x0 + 1, y0 + 1)
        var out = 0xFF shl 24
        for (shift in intArrayOf(16, 8, 0)) {
            val v = ((c00 shr shift) and 255) * (1 - ax) * (1 - ay) + ((c10 shr shift) and 255) * ax * (1 - ay) +
                ((c01 shr shift) and 255) * (1 - ax) * ay + ((c11 shr shift) and 255) * ax * ay
            out = out or (v.roundToInt().coerceIn(0, 255) shl shift)
        }
        return out
    }

    /** Turns the picture by [deg] degrees (small angles, for deskew); corners filled white. */
    fun rotate(src: Rgb, deg: Double): Rgb {
        if (abs(deg) < 0.05) return src
        val t = Math.toRadians(deg)
        val c = cos(t); val s = sin(t)
        val cx = src.w / 2.0; val cy = src.h / 2.0
        val out = Rgb(src.w, src.h)
        for (y in 0 until src.h) for (x in 0 until src.w) {
            val dx = x + 0.5 - cx; val dy = y + 0.5 - cy
            // Inverse rotation: where in the source does this pixel come from?
            val sx = c * dx + s * dy + cx - 0.5
            val sy = -s * dx + c * dy + cy - 0.5
            out.px[y * src.w + x] = sample(src, sx, sy)
        }
        return out
    }

    /**
     * The spine of an open book: the darkest, emptiest vertical band near the middle (the gutter
     * shadow). Returns its x as a fraction of the width.
     */
    fun findSpine(g: Gray): Double {
        val prof = Ops.smooth(Ops.columnProfile(g), max(2, g.w / 100))
        val lo = (g.w * 0.35).toInt(); val hi = (g.w * 0.65).toInt()
        var best = g.w / 2; var bestV = Double.MAX_VALUE
        for (x in lo until hi) {
            // Prefer the middle a little, so two equally dark columns resolve to the centre.
            val v = prof[x] + abs(x - g.w / 2.0) / g.w * 20
            if (v < bestV) { bestV = v; best = x }
        }
        return best / g.w.toDouble()
    }

    /** Is this capture an open book (two pages side by side)? Wide pages are. */
    fun looksLikeSpread(q: Quad?, w: Int, h: Int): Boolean {
        val ww = q?.width ?: w.toDouble(); val hh = q?.height ?: h.toDouble()
        return ww / hh > 1.05
    }

    fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t
    @Suppress("unused") fun minOf3(a: Double, b: Double, c: Double) = min(a, min(b, c))
}
