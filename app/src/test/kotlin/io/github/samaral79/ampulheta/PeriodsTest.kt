package io.github.samaral79.ampulheta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class PeriodsTest {
    private val h = 3_600_000L
    private val today = LocalDate.of(2026, 12, 12) // a Saturday

    @Test
    fun weekStartsOnMonday() {
        val p = Period.containing(Scale.WEEK, today)
        assertEquals(LocalDate.of(2026, 12, 7), p.start)
        assertEquals(LocalDate.of(2026, 12, 14), p.end)
        assertEquals(LocalDate.of(2026, 11, 30), p.prev().start)
        assertEquals(LocalDate.of(2026, 12, 14), p.next().start)
    }

    @Test
    fun monthAndYearRanges() {
        assertEquals(LocalDate.of(2026, 2, 1), Period.containing(Scale.MONTH, LocalDate.of(2026, 2, 17)).start)
        assertEquals(28, Period.containing(Scale.MONTH, LocalDate.of(2026, 2, 17)).bars(emptyMap(), emptyMap(), today).size)
        val y = Period.containing(Scale.YEAR, today)
        assertEquals(LocalDate.of(2026, 1, 1), y.start)
        assertEquals(LocalDate.of(2027, 1, 1), y.end)
    }

    @Test
    fun averageIgnoresFutureAndMissingDays() {
        val days = mapOf(LocalDate.of(2026, 12, 8) to 2 * h, LocalDate.of(2026, 12, 9) to 4 * h)
        val s = Period.containing(Scale.WEEK, today).summarize(days, emptyMap(), today)
        assertEquals(6 * h, s.total)
        assertEquals(3 * h, s.average)
        assertEquals(7, s.bars.size)
        assertTrue(s.bars[6].future) // Sunday the 13th
        assertFalse(s.bars[5].future) // today
    }

    @Test
    fun averageLeavesOutTodayWhileItIsHalfDone() {
        val days = mapOf(LocalDate.of(2026, 12, 10) to 4 * h, LocalDate.of(2026, 12, 11) to 6 * h, today to 1 * h)
        val s = Period.containing(Scale.WEEK, today).summarize(days, emptyMap(), today)
        assertEquals(11 * h, s.total)
        assertEquals(5 * h, s.average)
        assertEquals(1 * h, Period.containing(Scale.WEEK, today).summarize(mapOf(today to 1 * h), emptyMap(), today).average)
    }

    @Test
    fun yearUsesEstimateForMonthsBeforeTheDays() {
        val days = mapOf(LocalDate.of(2026, 12, 10) to 3 * h, LocalDate.of(2026, 12, 11) to 5 * h)
        val est = mapOf(YearMonth.of(2026, 11) to 90 * h, YearMonth.of(2026, 12) to 100 * h)
        val s = Period.containing(Scale.YEAR, today).summarize(days, est, today)
        val nov = s.bars[10]
        val dec = s.bars[11]
        assertEquals(90 * h, nov.value)
        assertTrue(nov.estimated)
        // December has real days but they start mid-month and add up to less than the estimate.
        assertEquals(100 * h, dec.value)
        assertTrue(dec.estimated)
        assertTrue(s.estimated)
        assertEquals(190 * h, s.total)
        assertEquals(190 * h / (30 + 12), s.average)
    }

    @Test
    fun yearPrefersRealDaysWhenTheyCoverTheMonth() {
        val days = (1..30).associate { LocalDate.of(2026, 11, it) to 2 * h }
        val est = mapOf(YearMonth.of(2026, 11) to 70 * h)
        val nov = Period.containing(Scale.YEAR, today).summarize(days, est, today).bars[10]
        assertEquals(60 * h, nov.value)
        assertFalse(nov.estimated)
    }

    @Test
    fun changeVersusPreviousPeriod() {
        assertEquals(0.5, change(3 * h, 2 * h)!!, 1e-9)
        assertEquals(null, change(3 * h, 0))
    }
}
