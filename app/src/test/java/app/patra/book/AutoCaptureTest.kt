package app.patra.book

import app.patra.core.book.AutoCapture
import app.patra.core.book.AutoCapture.Companion.GH
import app.patra.core.book.AutoCapture.Companion.GW
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class AutoCaptureTest {
    private fun page(seed: Int) = Random(seed).let { r -> FloatArray(GW * GH) { 120f + r.nextInt(120) } }
    private fun noisy(g: FloatArray, r: Random) = FloatArray(g.size) { g[it] + r.nextFloat() * 2 - 1 }

    @Test fun takesEachPageOnceAfterATurn() {
        val ac = AutoCapture()
        val r = Random(1)
        var t = 0L
        var shots = 0
        fun run(g: FloatArray, ms: Long, gyro: Float = 0f) {
            val end = t + ms
            while (t < end) { if (ac.feed(noisy(g, r), t, gyro).status == AutoCapture.Status.Capture) shots++; t += 66 }
        }
        val a = page(1); val b = page(2)
        run(a, 1500)                       // first page, held still
        assertEquals(1, shots)
        run(a, 2000)                       // still the same page: nothing more
        assertEquals(1, shots)
        run(a, 300, gyro = 1f)             // phone wobbles but the page was not turned
        run(a, 1500)
        assertEquals(1, shots)
        // Turning: the middle sweeps through (big changes), then the new page settles.
        for (i in 0 until 5) run(page(100 + i), 66)
        run(b, 1500)
        assertEquals(2, shots)
        run(b, 1500)
        assertEquals(2, shots)
    }
}
