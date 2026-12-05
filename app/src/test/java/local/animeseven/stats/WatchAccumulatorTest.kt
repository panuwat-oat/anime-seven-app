package local.animeseven.stats

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchAccumulatorTest {
    private val out = ArrayList<Pair<Long, Float>>()
    private fun acc(period: Long = 60_000L) = WatchAccumulator({ s, r -> out.add(s to r) }, period)

    /** Plays [ms] of wall time in 500 ms ticks starting at [from]; returns the end time. */
    private fun WatchAccumulator.play(from: Long, ms: Long, counting: Boolean = true, rate: Float = 1f): Long {
        var t = from
        while (t < from + ms) { t += 500; tick(t, counting, rate) }
        return t
    }

    @Test fun emitsEverySixtySecondsOfPlayback() {
        val a = acc()
        a.tick(0, true, 1f)
        a.play(0, 125_000)
        assertEquals(listOf(60L to 1f, 60L to 1f), out)
        a.flush()
        assertEquals(3, out.size)
        assertEquals(5L, out[2].first)
    }

    @Test fun pausedOrBufferingOrAdTimeIsNotCounted() {
        val a = acc()
        var t = a.play(0, 10_000)
        t = a.play(t, 30_000, counting = false)
        a.play(t, 5_000)
        a.flush()
        assertEquals(listOf(14L to 1f), out) // the first tick after a resume only re-arms
    }

    @Test fun rateChangeFlushesTheOldSpanFirst() {
        val a = acc()
        var t = a.play(0, 20_000)
        t = a.play(t, 10_000, rate = 1.5f)
        a.flush()
        assertEquals(listOf(20L to 1f, 10L to 1.5f), out)
    }

    @Test fun aSuspendedProcessDoesNotLookLikePlayback() {
        val a = acc()
        a.tick(0, true, 1f)
        a.tick(500, true, 1f)
        a.tick(600_000, true, 1f) // ten minutes later: capped
        a.flush()
        assertEquals(listOf(3L to 1f), out) // 500 ms + 2 s cap = 2.5 s
    }

    @Test fun leftoversUnderOneSecondAreKept() {
        val a = acc()
        a.tick(0, true, 1f)
        a.tick(500, true, 1f)
        a.flush()
        assertEquals(0, out.size)
        a.tick(1000, true, 1f)
        a.flush()
        assertEquals(listOf(1L to 1f), out)
    }
}
