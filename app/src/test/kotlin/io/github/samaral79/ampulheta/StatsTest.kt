package io.github.samaral79.ampulheta

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class StatsTest {
    private val h = 3_600_000L
    private val today = LocalDate.of(2026, 12, 16) // a Wednesday
    private fun d(day: Int) = LocalDate.of(2026, 12, day)

    @Test
    fun extremesLeaveOutTodayAndEmptyDays() {
        val days = mapOf(d(12) to 2 * h, d(13) to 0L, d(14) to 9 * h, d(15) to 4 * h, today to 1 * h)
        val (best, worst) = Stats.extremes(days, today)!!
        assertEquals(d(14), best.key)
        assertEquals(9 * h, best.value)
        assertEquals(d(12), worst.key)
        assertNull(Stats.extremes(mapOf(today to h), today))
    }

    @Test
    fun weekdaysAndWeekendsAreAveragedApart() {
        // 12 and 13 are Saturday and Sunday.
        val days = mapOf(d(12) to 6 * h, d(13) to 8 * h, d(14) to 2 * h, d(15) to 4 * h, today to 10 * h)
        assertEquals(3 * h to 7 * h, Stats.weekdayWeekend(days, today))
        assertEquals(3 * h to null, Stats.weekdayWeekend(mapOf(d(14) to 2 * h, d(15) to 4 * h), today))
    }

    @Test
    fun hourlyAveragesFinishedDays() {
        val a = LongArray(24).also { it[9] = 20 * 60_000L; it[22] = 40 * 60_000L }
        val b = LongArray(24).also { it[9] = 40 * 60_000L }
        val now = LongArray(24).also { it[9] = 60 * 60_000L }
        val out = Stats.hourly(mapOf(d(14) to a, d(15) to b, today to now), today)
        val expected = LongArray(24).also { it[9] = 30 * 60_000L; it[22] = 20 * 60_000L }
        assertArrayEquals(expected, out)
    }
}
