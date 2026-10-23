package app.patra.core.book

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Curve flattening for book pages, from the text itself (the idea of "page-dewarp", MIT,
 * re-done simply here): find the text lines, measure how far each one bends away from a
 * straight line along the page, and move every column up or down so the lines become straight.
 * The bend between lines is interpolated and smoothed. Straight slope is left to deskew.
 * Needs a few lines of text; otherwise nothing changes.
 */
object Dewarp {

    /** Number of columns the bend is measured in. */
    const val BINS = 64

    /** Bend of the page: for each small-picture row, the vertical shift in each column bin. */
    class Model(val h: Int, private val shifts: Array<DoubleArray>, val lines: Int, val maxShift: Double) {
        /** Vertical shift (small-picture pixels) at fraction [xf] (0..1) of the width, row [y]. */
        fun shift(xf: Double, y: Int): Double {
            val row = shifts[y.coerceIn(0, h - 1)]
            val p = (xf * BINS - 0.5).coerceIn(0.0, BINS - 1.0)
            val i = p.toInt(); val t = p - i
            return if (i >= BINS - 1) row[BINS - 1] else row[i] * (1 - t) + row[i + 1] * t
        }
    }

    /** A text line: its centre per bin (filled past its ends), mean bin, mean y and slope. */
    private class Line(val ym: Double, val c: DoubleArray, val mx: Double, val slope: Double, val height: Int) {
        lateinit var dev: DoubleArray
    }

    /** Measures the bend on a small grey page (about 1000–1400 px tall). */
    fun measure(g: Gray): Model? {
        val w = g.w; val h = g.h
        val flat = Ops.flattenGray(g)
        val ink = Ops.sauvola(flat, max(15, (h / 30) or 1), 0.25)
        Ops.despeckle(ink, w, h, max(4, (h / 400) * (h / 400)))
        // Smear ink sideways so each text line becomes one long blob.
        val gap = max(4, w / 50)
        val smear = BooleanArray(w * h)
        for (y in 0 until h) {
            var last = -10_000
            for (x in 0 until w) {
                if (ink[y * w + x]) {
                    if (x - last in 2..gap) for (k in last + 1 until x) smear[y * w + k] = true
                    smear[y * w + x] = true
                    last = x
                }
            }
        }
        // Blobs that look like text lines: long and thin.
        val label = IntArray(w * h)
        val stack = IntArray(w * h)
        val lines = ArrayList<Line>()
        var next = 0
        for (s in smear.indices) {
            if (!smear[s] || label[s] != 0) continue
            next++
            var sp = 0
            stack[sp++] = s; label[s] = next
            var minX = w; var maxX = 0; var minY = h; var maxY = 0
            while (sp > 0) {
                val p = stack[--sp]
                val x = p % w; val y = p / w
                minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
                if (x > 0 && smear[p - 1] && label[p - 1] == 0) { label[p - 1] = next; stack[sp++] = p - 1 }
                if (x < w - 1 && smear[p + 1] && label[p + 1] == 0) { label[p + 1] = next; stack[sp++] = p + 1 }
                if (y > 0 && smear[p - w] && label[p - w] == 0) { label[p - w] = next; stack[sp++] = p - w }
                if (y < h - 1 && smear[p + w] && label[p + w] == 0) { label[p + w] = next; stack[sp++] = p + w }
            }
            val bw = maxX - minX + 1; val bh = maxY - minY + 1
            if (bw < w * 0.3 || bh > h * 0.08 || bh < 3) continue
            // Centre of the blob in each column bin.
            val sum = DoubleArray(BINS); val cnt = IntArray(BINS)
            for (y in minY..maxY) for (x in minX..maxX) if (label[y * w + x] == next) {
                val b = x * BINS / w; sum[b] += y.toDouble(); cnt[b]++
            }
            val centre = DoubleArray(BINS) { if (cnt[it] > 0) sum[it] / cnt[it] else Double.NaN }
            lines += trace(centre, bh) ?: continue
        }
        if (lines.size < 3) return null
        // Blobs much taller than a typical line are two lines stuck together: their centre lies.
        val typical = lines.map { it.height }.sorted()[lines.size / 2]
        lines.removeAll { it.height > typical * 1.8 }
        if (lines.size < 3) return null
        lines.sortBy { it.ym }
        // Every line is measured against the page's common slope (deskew handles that one), so
        // lines that fan out (perspective near the spine) are straightened too.
        val common = lines.map { it.slope }.sorted()[lines.size / 2]
        for (l in lines) l.dev = DoubleArray(BINS) { b -> l.c[b] - (l.ym + common * (b - l.mx)) }
        // Median of three neighbouring lines, bin by bin, so one odd line does not bend the page.
        val devs = lines.indices.map { i ->
            DoubleArray(BINS) { b ->
                listOf(lines[max(0, i - 1)].dev[b], lines[i].dev[b], lines[min(lines.size - 1, i + 1)].dev[b]).sorted()[1]
            }
        }
        val shifts = Array(h) { DoubleArray(BINS) }
        for (y in 0 until h) {
            val j = lines.indexOfFirst { it.ym >= y }
            if (j == 0 || j < 0) { devs[if (j == 0) 0 else lines.size - 1].copyInto(shifts[y]); continue }
            val a = lines[j - 1]; val b = lines[j]
            val t = (y - a.ym) / (b.ym - a.ym).coerceAtLeast(1e-6)
            for (k in 0 until BINS) shifts[y][k] = devs[j - 1][k] + (devs[j][k] - devs[j - 1][k]) * t
        }
        // The bend changes smoothly from row to row (no tearing inside a line of text).
        val r = max(2, typical)
        for (k in 0 until BINS) {
            val col = DoubleArray(h) { shifts[it][k] }
            for (y in 0 until h) {
                var s = 0.0; var n = 0
                for (yy in max(0, y - r)..min(h - 1, y + r)) { s += col[yy]; n++ }
                shifts[y][k] = s / n
            }
        }
        var maxShift = 0.0
        for (row in shifts) for (v in row) maxShift = max(maxShift, abs(v))
        if (maxShift > h * 0.08) return null // implausible: leave the page alone
        return Model(h, shifts, lines.size, maxShift)
    }

    /** Smooths a line's centres, fills the bins past its ends, and measures its slope. */
    private fun trace(centre: DoubleArray, height: Int): Line? {
        val idx = centre.indices.filter { !centre[it].isNaN() }
        if (idx.size < BINS / 4) return null
        val sm = DoubleArray(BINS) { Double.NaN }
        for (i in idx) {
            var s = 0.0; var n = 0
            for (j in max(0, i - 1)..min(BINS - 1, i + 1)) if (!centre[j].isNaN()) { s += centre[j]; n++ }
            sm[i] = s / n
        }
        val mx = idx.average(); val my = idx.map { sm[it] }.average()
        var sxy = 0.0; var sxx = 0.0
        for (i in idx) { sxy += (i - mx) * (sm[i] - my); sxx += (i - mx) * (i - mx) }
        val slope = if (sxx > 0) sxy / sxx else 0.0
        val first = idx.first(); val last = idx.last()
        val filled = DoubleArray(BINS) { b ->
            val i = b.coerceIn(first, last)
            if (sm[i].isNaN()) sm[idx.minBy { abs(it - i) }] else sm[i]
        }
        return Line(my, filled, mx, slope, height)
    }

    /** Applies the bend measured on a small picture ([scale] = full / small) to the full page. */
    fun apply(src: Rgb, m: Model, scale: Double): Rgb {
        val out = Rgb(src.w, src.h)
        for (y in 0 until src.h) {
            val ys = (y / scale).toInt()
            for (x in 0 until src.w) {
                val dy = m.shift((x + 0.5) / src.w, ys) * scale
                out.px[y * src.w + x] = Geometry.sample(src, x.toDouble(), y + dy)
            }
        }
        return out
    }
}
