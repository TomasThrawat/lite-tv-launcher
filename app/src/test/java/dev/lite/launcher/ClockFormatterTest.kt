package dev.lite.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for [ClockFormatter.nextMinuteDelay].
 *
 * The format/span pipeline needs Android framework types, so only the pure
 * minute-boundary scheduling math is tested here.
 */
class ClockFormatterTest {

    companion object {
        private const val MIN = 60_000L
        private const val CUSHION = 50L
    }

    @Test
    fun nextMinuteDelay_atEpoch_isAFullMinutePlusCushion() {
        // At 0 ms, the next boundary is 60 000 ms away, plus the cushion.
        assertEquals(MIN + CUSHION, ClockFormatter.nextMinuteDelay(0L))
    }

    @Test
    fun nextMinuteDelay_justBeforeBoundary_isCushionPlusRemainder() {
        // 100 ms before the boundary plus 50 ms cushion = 150 ms.
        val now = MIN - 100L
        assertEquals(150L, ClockFormatter.nextMinuteDelay(now))
    }

    @Test
    fun nextMinuteDelay_oneMillisecondBeforeBoundary_isOnePlusCushion() {
        // The cushion prevents firing twice in the same minute.
        val now = MIN - 1L
        assertEquals(1L + CUSHION, ClockFormatter.nextMinuteDelay(now))
    }

    @Test
    fun nextMinuteDelay_atBoundary_isFullMinutePlusCushion() {
        // At a boundary, the next tick is a full minute later.
        val now = 60 * MIN
        assertEquals(MIN + CUSHION, ClockFormatter.nextMinuteDelay(now))
    }

    @Test
    fun nextMinuteDelay_justAfterBoundary_isAlmostAFullMinute() {
        // 1 ms past the boundary: 60 000 - 1 + 50 ms.
        val now = 60 * MIN + 1L
        assertEquals(MIN - 1L + CUSHION, ClockFormatter.nextMinuteDelay(now))
    }

    @Test
    fun nextMinuteDelay_arbitraryEpochSecond() {
        // 17:23:42.731; the next tick is at :24:00.050.
        val now = 17 * 3600_000L + 23 * MIN + 42_731L
        assertEquals(17_319L, ClockFormatter.nextMinuteDelay(now))
    }

    @Test
    fun nextMinuteDelay_alwaysWithinOneMinuteWindow() {
        // Check the scheduling contract over a dense range of times.
        for (now in 0 until 5 * MIN step 250L) {
            val d = ClockFormatter.nextMinuteDelay(now)
            assertTrue("delay must be > 0 at now=$now", d > 0)
            assertTrue("delay must be <= MIN+CUSHION at now=$now", d <= MIN + CUSHION)
        }
    }

    @Test
    fun nextMinuteDelay_landsAtOrAfterBoundary() {
        // The scheduled arrival must be in the next minute.
        val now = MIN - 1L
        val delay = ClockFormatter.nextMinuteDelay(now)
        val arriveAt = now + delay
        assertTrue("arrival $arriveAt must be >= $MIN", arriveAt >= MIN)
    }
}
