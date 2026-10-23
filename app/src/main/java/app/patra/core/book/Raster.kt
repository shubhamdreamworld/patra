package app.patra.core.book

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Plain-Kotlin pictures for the book pipeline (no Android classes, so the algorithms can be
 * tested on the PC). [Rgb] holds 0xAARRGGBB pixels, [Gray] holds 0..255 values.
 */
class Rgb(val w: Int, val h: Int, val px: IntArray = IntArray(w * h)) {
    operator fun get(x: Int, y: Int) = px[y * w + x]

    fun gray(): Gray {
        val g = Gray(w, h)
        for (i in px.indices) {
            val c = px[i]
            g.v[i] = ((((c shr 16) and 255) * 77 + ((c shr 8) and 255) * 150 + (c and 255) * 29) shr 8).toByte()
        }
        return g
    }

    fun crop(x0: Int, y0: Int, x1: Int, y1: Int): Rgb {
        val cw = (x1 - x0).coerceAtLeast(1); val ch = (y1 - y0).coerceAtLeast(1)
        val out = Rgb(cw, ch)
        for (y in 0 until ch) System.arraycopy(px, (y + y0) * w + x0, out.px, y * cw, cw)
        return out
    }

    /** Area-average downscale by an integer [f]. */
    fun shrink(f: Int): Rgb {
        if (f <= 1) return this
        val ow = w / f; val oh = h / f
        val out = Rgb(ow, oh)
        val n = f * f
        for (oy in 0 until oh) for (ox in 0 until ow) {
            var r = 0; var g = 0; var b = 0
            for (dy in 0 until f) {
                val row = (oy * f + dy) * w + ox * f
                for (dx in 0 until f) { val c = px[row + dx]; r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255 }
            }
            out.px[oy * ow + ox] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
        }
        return out
    }
}

class Gray(val w: Int, val h: Int, val v: ByteArray = ByteArray(w * h)) {
    operator fun get(x: Int, y: Int) = v[y * w + x].toInt() and 255
    operator fun set(x: Int, y: Int, value: Int) { v[y * w + x] = value.coerceIn(0, 255).toByte() }
    fun at(i: Int) = v[i].toInt() and 255

    fun shrink(f: Int): Gray {
        if (f <= 1) return this
        val ow = w / f; val oh = h / f
        val out = Gray(ow, oh)
        val n = f * f
        for (oy in 0 until oh) for (ox in 0 until ow) {
            var s = 0
            for (dy in 0 until f) { val row = (oy * f + dy) * w + ox * f; for (dx in 0 until f) s += v[row + dx].toInt() and 255 }
            out.v[oy * ow + ox] = (s / n).toByte()
        }
        return out
    }

    fun toRgb(): Rgb {
        val o = Rgb(w, h)
        for (i in v.indices) { val g = v[i].toInt() and 255; o.px[i] = (0xFF shl 24) or (g shl 16) or (g shl 8) or g }
        return o
    }
}

/** Integral image (summed-area table) of values and of squares, for fast box sums. */
class Integral(g: Gray) {
    val w = g.w; val h = g.h
    private val s = LongArray((w + 1) * (h + 1))
    private val sq = LongArray((w + 1) * (h + 1))

    init {
        for (y in 0 until h) {
            var row = 0L; var rowSq = 0L
            for (x in 0 until w) {
                val v = g.at(y * w + x).toLong()
                row += v; rowSq += v * v
                val i = (y + 1) * (w + 1) + (x + 1)
                s[i] = s[i - (w + 1)] + row
                sq[i] = sq[i - (w + 1)] + rowSq
            }
        }
    }

    private fun box(t: LongArray, x0: Int, y0: Int, x1: Int, y1: Int): Long {
        val a = max(0, x0); val b = max(0, y0); val c = min(w, x1); val d = min(h, y1)
        return t[d * (w + 1) + c] - t[b * (w + 1) + c] - t[d * (w + 1) + a] + t[b * (w + 1) + a]
    }

    fun count(x0: Int, y0: Int, x1: Int, y1: Int) = ((min(w, x1) - max(0, x0)) * (min(h, y1) - max(0, y0))).coerceAtLeast(1)
    fun mean(x0: Int, y0: Int, x1: Int, y1: Int) = box(s, x0, y0, x1, y1).toDouble() / count(x0, y0, x1, y1)
    fun meanSq(x0: Int, y0: Int, x1: Int, y1: Int) = box(sq, x0, y0, x1, y1).toDouble() / count(x0, y0, x1, y1)
}

object Ops {

    /** Box blur with radius [r] (integral image). */
    fun blur(g: Gray, r: Int): Gray {
        val ii = Integral(g)
        val o = Gray(g.w, g.h)
        for (y in 0 until g.h) for (x in 0 until g.w) o.v[y * g.w + x] = ii.mean(x - r, y - r, x + r + 1, y + r + 1).roundToInt().toByte()
        return o
    }

    /** Otsu's threshold (0..255). */
    fun otsu(g: Gray): Int {
        val hist = IntArray(256)
        for (i in g.v.indices) hist[g.at(i)]++
        val total = g.v.size.toDouble()
        var sum = 0.0
        for (i in 0..255) sum += i * hist[i].toDouble()
        var sumB = 0.0; var wB = 0.0; var best = 0.0; var t = 128
        for (i in 0..255) {
            wB += hist[i]; if (wB == 0.0) continue
            val wF = total - wB; if (wF == 0.0) break
            sumB += i * hist[i].toDouble()
            val mB = sumB / wB; val mF = (sum - sumB) / wF
            val between = wB * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; t = i }
        }
        return t
    }

    /**
     * Even lighting: estimates the paper's brightness everywhere (bright-biased large blur) and
     * divides by it, so shadows and uneven light vanish and the paper becomes white.
     * Returns the background as a small picture plus its scale factor.
     */
    fun background(g: Gray): Pair<Gray, Int> {
        val f = max(1, max(g.w, g.h) / 160)
        val ow = max(1, g.w / f); val oh = max(1, g.h / f)
        val small = Gray(ow, oh)
        // Bright-biased: the 90th brightest of each block, so text does not darken the paper.
        val vals = IntArray(f * f)
        for (oy in 0 until oh) for (ox in 0 until ow) {
            var n = 0
            for (dy in 0 until f) for (dx in 0 until f) {
                val x = ox * f + dx; val y = oy * f + dy
                if (x < g.w && y < g.h) vals[n++] = g[x, y]
            }
            vals.sort(0, n)
            small[ox, oy] = vals[(n * 9 / 10).coerceAtMost(n - 1)]
        }
        // Grow bright areas a little more, then smooth.
        val grown = Gray(ow, oh)
        for (y in 0 until oh) for (x in 0 until ow) {
            var m = 0
            for (dy in -1..1) for (dx in -1..1) {
                val xx = (x + dx).coerceIn(0, ow - 1); val yy = (y + dy).coerceIn(0, oh - 1)
                m = max(m, small[xx, yy])
            }
            grown[x, y] = m
        }
        return blur(grown, 3) to f
    }

    /** Background value at full-size pixel (x, y), bilinear from the small background. */
    fun bgAt(bg: Gray, f: Int, x: Int, y: Int): Int {
        val fx = ((x + 0.5f) / f - 0.5f).coerceIn(0f, (bg.w - 1).toFloat())
        val fy = ((y + 0.5f) / f - 0.5f).coerceIn(0f, (bg.h - 1).toFloat())
        val x0 = fx.toInt(); val y0 = fy.toInt()
        val x1 = min(x0 + 1, bg.w - 1); val y1 = min(y0 + 1, bg.h - 1)
        val ax = fx - x0; val ay = fy - y0
        val top = bg[x0, y0] * (1 - ax) + bg[x1, y0] * ax
        val bot = bg[x0, y1] * (1 - ax) + bg[x1, y1] * ax
        return (top * (1 - ay) + bot * ay).roundToInt().coerceAtLeast(1)
    }

    fun flattenGray(g: Gray): Gray {
        val (bg, f) = background(g)
        val o = Gray(g.w, g.h)
        for (y in 0 until g.h) for (x in 0 until g.w) o[x, y] = g[x, y] * 255 / bgAt(bg, f, x, y)
        return o
    }

    fun flattenRgb(img: Rgb): Rgb {
        val (bg, f) = background(img.gray())
        val o = Rgb(img.w, img.h)
        for (y in 0 until img.h) for (x in 0 until img.w) {
            val c = img[x, y]
            val b = bgAt(bg, f, x, y)
            val r = min(255, ((c shr 16) and 255) * 255 / b)
            val gg = min(255, ((c shr 8) and 255) * 255 / b)
            val bl = min(255, (c and 255) * 255 / b)
            o.px[y * img.w + x] = (0xFF shl 24) or (r shl 16) or (gg shl 8) or bl
        }
        return o
    }

    /** Stretches contrast so the darkest 1 % becomes black (grey mode). */
    fun stretch(g: Gray): Gray {
        val hist = IntArray(256)
        for (i in g.v.indices) hist[g.at(i)]++
        var acc = 0; var lo = 0
        val target = g.v.size / 100
        for (i in 0..255) { acc += hist[i]; if (acc >= target) { lo = i; break } }
        lo = lo.coerceAtMost(160)
        val o = Gray(g.w, g.h)
        for (i in g.v.indices) {
            val t = ((g.at(i) - lo).coerceAtLeast(0) * 255 / (255 - lo).coerceAtLeast(1)).coerceIn(0, 255)
            // A light curve keeps faint strokes visible while the paper stays white.
            val v = (255.0 * Math.pow(t / 255.0, 1.25)).roundToInt()
            // Near-white becomes white: no grey haze or paper texture.
            o.v[i] = (if (v > 222) 255 else v).toByte()
        }
        return o
    }

    /**
     * Sauvola binarisation (integral images): ink where the pixel is darker than
     * mean * (1 + k * (sd / 128 - 1)) in a window around it. true = ink.
     */
    fun sauvola(g: Gray, window: Int, k: Double = 0.3): BooleanArray {
        val ii = Integral(g)
        val r = window / 2
        val out = BooleanArray(g.w * g.h)
        for (y in 0 until g.h) for (x in 0 until g.w) {
            val m = ii.mean(x - r, y - r, x + r + 1, y + r + 1)
            val sd = sqrt(max(0.0, ii.meanSq(x - r, y - r, x + r + 1, y + r + 1) - m * m))
            val t = m * (1 + k * (sd / 128.0 - 1))
            out[y * g.w + x] = g[x, y] < t
        }
        return out
    }

    /** Removes ink specks smaller than [minArea] pixels (4-connected). */
    fun despeckle(ink: BooleanArray, w: Int, h: Int, minArea: Int): Int {
        val seen = BooleanArray(ink.size)
        val stack = IntArray(ink.size)
        val comp = IntArray(ink.size)
        var removed = 0
        for (start in ink.indices) {
            if (!ink[start] || seen[start]) continue
            var sp = 0; var n = 0
            stack[sp++] = start; seen[start] = true
            while (sp > 0) {
                val p = stack[--sp]; comp[n++] = p
                val x = p % w; val y = p / w
                if (x > 0 && ink[p - 1] && !seen[p - 1]) { seen[p - 1] = true; stack[sp++] = p - 1 }
                if (x < w - 1 && ink[p + 1] && !seen[p + 1]) { seen[p + 1] = true; stack[sp++] = p + 1 }
                if (y > 0 && ink[p - w] && !seen[p - w]) { seen[p - w] = true; stack[sp++] = p - w }
                if (y < h - 1 && ink[p + w] && !seen[p + w]) { seen[p + w] = true; stack[sp++] = p + w }
            }
            if (n < minArea) { for (i in 0 until n) ink[comp[i]] = false; removed++ }
        }
        return removed
    }

    /** Sharpness: variance of the Laplacian (low = blurred). */
    fun sharpness(g: Gray): Double {
        var sum = 0.0; var sumSq = 0.0; var n = 0
        for (y in 1 until g.h - 1) for (x in 1 until g.w - 1) {
            val l = (4 * g[x, y] - g[x - 1, y] - g[x + 1, y] - g[x, y - 1] - g[x, y + 1]).toDouble()
            sum += l; sumSq += l * l; n++
        }
        if (n == 0) return 0.0
        val m = sum / n
        return sumSq / n - m * m
    }

    /**
     * Skew by projection profile: the angle (degrees, within ±[range]) at which ink rows line up
     * best. [ink] is a binarised small page.
     */
    fun skewAngle(ink: BooleanArray, w: Int, h: Int, range: Double = 5.0, step: Double = 0.2): Double {
        val xs = ArrayList<Int>(); val ys = ArrayList<Int>()
        val mx = w / 20; val my = h / 20
        for (y in my until h - my) for (x in mx until w - mx) if (ink[y * w + x]) { xs += x; ys += y }
        if (xs.size < 200) return 0.0
        var best = 0.0; var bestScore = -1.0
        val bins = h * 2
        var a = -range
        while (a <= range + 1e-9) {
            val t = Math.toRadians(a)
            val s = Math.sin(t); val c = Math.cos(t)
            val hist = IntArray(bins)
            for (i in xs.indices) {
                val yy = (-xs[i] * s + ys[i] * c + h * 0.5).toInt()
                if (yy in 0 until bins) hist[yy]++
            }
            var score = 0.0
            for (v in hist) score += v.toDouble() * v
            if (score > bestScore) { bestScore = score; best = a }
            a += step
        }
        return best
    }

    /** Bounding box of the ink (ignoring a thin border, where page edges and shadows live). */
    fun contentBox(ink: BooleanArray, w: Int, h: Int): IntArray? {
        val bx = w / 40; val by = h / 40
        val rowInk = IntArray(h); val colInk = IntArray(w)
        for (y in by until h - by) for (x in bx until w - bx) if (ink[y * w + x]) { rowInk[y]++; colInk[x]++ }
        val minRow = max(2, w / 300); val minCol = max(2, h / 300)
        var top = -1; var bottom = -1; var left = -1; var right = -1
        for (y in 0 until h) if (rowInk[y] >= minRow) { if (top < 0) top = y; bottom = y }
        for (x in 0 until w) if (colInk[x] >= minCol) { if (left < 0) left = x; right = x }
        if (top < 0 || left < 0 || right - left < w / 10 || bottom - top < h / 20) return null
        return intArrayOf(left, top, right + 1, bottom + 1)
    }

    /** Mean brightness of each column over the middle rows (for finding the spine). */
    fun columnProfile(g: Gray): DoubleArray {
        val y0 = g.h / 8; val y1 = g.h - g.h / 8
        return DoubleArray(g.w) { x -> var s = 0L; for (y in y0 until y1) s += g[x, y]; s.toDouble() / (y1 - y0) }
    }

    fun smooth(a: DoubleArray, r: Int): DoubleArray = DoubleArray(a.size) { i ->
        var s = 0.0; var n = 0
        for (j in max(0, i - r)..min(a.size - 1, i + r)) { s += a[j]; n++ }
        s / n
    }

    /**
     * Box without the dark bands at the edges (gutter shadow, table): columns and rows much darker
     * than the paper are trimmed, at most 15 % from each side. null = nothing to trim.
     */
    fun darkEdges(g: Gray): IntArray? {
        val cols = DoubleArray(g.w) { x -> var s = 0L; for (y in g.h / 6 until g.h - g.h / 6) s += g[x, y]; s.toDouble() / (g.h - g.h / 3) }
        val rows = DoubleArray(g.h) { y -> var s = 0L; for (x in g.w / 6 until g.w - g.w / 6) s += g[x, y]; s.toDouble() / (g.w - g.w / 3) }
        val paper = cols.sorted()[g.w * 3 / 4]
        val dark = paper * 0.72
        var l = 0; while (l < g.w * 0.15 && cols[l] < dark) l++
        var r = g.w; while (r > g.w * 0.85 && cols[r - 1] < dark) r--
        val paperR = rows.sorted()[g.h * 3 / 4] * 0.72
        var t = 0; while (t < g.h * 0.15 && rows[t] < paperR) t++
        var b = g.h; while (b > g.h * 0.85 && rows[b - 1] < paperR) b--
        if (l == 0 && t == 0 && r == g.w && b == g.h) return null
        // A little more, past the soft edge of the shadow.
        val px = g.w / 100; val py = g.h / 100
        return intArrayOf(if (l > 0) l + px else 0, if (t > 0) t + py else 0, if (r < g.w) r - px else g.w, if (b < g.h) b - py else g.h)
    }

    fun clamp255(v: Int) = if (v < 0) 0 else if (v > 255) 255 else v

    @Suppress("unused") fun absDiff(a: Int, b: Int) = abs(a - b)
}
