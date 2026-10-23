package app.patra.core.book

import kotlin.math.abs

/**
 * Decides when to take the next photo of a book, from a stream of small preview frames.
 *
 * - **Steady**: the picture has hardly changed for [steadyMs] and the phone is not turning.
 * - **Page turned**: a big change happened over the middle of the picture (where a turning page
 *   sweeps) since the last photo.
 * - **New page**: when it is steady again, the picture's fingerprint (a difference hash)
 *   differs from the last photo's, so the same page is never taken twice.
 *
 * Feed it a [GW] x [GH] grid of brightness values (0..255) about 10–30 times a second.
 */
class AutoCapture(
    private val steadyMs: Long = 450,
    private val moveThreshold: Double = 4.0,
    private val turnThreshold: Double = 14.0,
    private val gyroLimit: Float = 0.25f,
    private val minHashDistance: Int = 10,
) {
    enum class Status { NoPage, Moving, HoldSteady, TurnPage, Capture }

    class Reading(val status: Status, val motion: Double, val centreMotion: Double, val hashDistance: Int, val steadyFor: Long)

    private var prev: FloatArray? = null
    private var lastMove = 0L
    private var turned = true // the first page needs no turn
    private var lastHash: Long? = null
    var captures = 0; private set

    /** Tells the detector a photo was taken by hand (so the same page is not taken again). */
    fun manualCapture(grid: FloatArray) {
        lastHash = dHash(grid); turned = false; captures++
    }

    fun feed(grid: FloatArray, timeMs: Long, gyro: Float): Reading {
        val p = prev
        prev = grid.copyOf()
        if (p == null) { lastMove = timeMs; return Reading(Status.Moving, 0.0, 0.0, 0, 0) }
        var all = 0.0; var centre = 0.0; var nc = 0
        for (y in 0 until GH) for (x in 0 until GW) {
            val d = abs(grid[y * GW + x] - p[y * GW + x]).toDouble()
            all += d
            // The middle cross (middle third of columns or of rows): where a turning page sweeps,
            // whichever way the phone is held.
            if (x in GW / 3 until GW * 2 / 3 || y in GH / 3 until GH * 2 / 3) { centre += d; nc++ }
        }
        all /= GW * GH; centre /= nc
        if (all > moveThreshold || gyro > gyroLimit) lastMove = timeMs
        if (centre > turnThreshold) turned = true
        val steadyFor = timeMs - lastMove
        val hash = dHash(grid)
        val dist = lastHash?.let { java.lang.Long.bitCount(it xor hash) } ?: 64
        // A dark or empty picture (lens covered, pointing at the floor) is not a page.
        var mean = 0.0; var sq = 0.0
        for (v in grid) { mean += v; sq += v.toDouble() * v }
        mean /= grid.size
        val sd = Math.sqrt((sq / grid.size - mean * mean).coerceAtLeast(0.0))
        val status = when {
            mean < 45 || sd < 8 -> Status.NoPage
            steadyFor < steadyMs -> Status.Moving
            !turned -> Status.TurnPage
            dist < minHashDistance -> Status.TurnPage
            else -> Status.Capture
        }
        if (status == Status.Capture) {
            lastHash = hash; turned = false; captures++
            lastMove = timeMs // wait for steadiness again before the next one
        }
        return Reading(if (status == Status.Moving && steadyFor > steadyMs / 3) Status.HoldSteady else status, all, centre, dist, steadyFor)
    }

    companion object {
        const val GW = 32
        const val GH = 24

        /** 64-bit difference hash: is each cell brighter than its right neighbour (9x8 cells)? */
        fun dHash(grid: FloatArray): Long {
            val cells = FloatArray(9 * 8)
            for (cy in 0 until 8) for (cx in 0 until 9) {
                val x0 = cx * GW / 9; val x1 = (cx + 1) * GW / 9
                val y0 = cy * GH / 8; val y1 = (cy + 1) * GH / 8
                var s = 0f; var n = 0
                for (y in y0 until y1) for (x in x0 until x1) { s += grid[y * GW + x]; n++ }
                cells[cy * 9 + cx] = if (n > 0) s / n else 0f
            }
            var h = 0L
            for (cy in 0 until 8) for (cx in 0 until 8) {
                if (cells[cy * 9 + cx] > cells[cy * 9 + cx + 1]) h = h or (1L shl (cy * 8 + cx))
            }
            return h
        }
    }
}
