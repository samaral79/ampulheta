package io.github.samaral79.ampulheta

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

enum class Scale { WEEK, MONTH, YEAR }

/** One bar: a day (week, month) or a month (year). */
data class Bar(val start: LocalDate, val value: Long, val estimated: Boolean, val future: Boolean)

data class Summary(
    val bars: List<Bar>,
    val total: Long,
    /** Per day, over the days that have data. */
    val average: Long,
    val estimated: Boolean,
)

/** [start, end) — a calendar week (Monday first), month or year. */
data class Period(val scale: Scale, val start: LocalDate) {
    val end: LocalDate = when (scale) {
        Scale.WEEK -> start.plusWeeks(1)
        Scale.MONTH -> start.plusMonths(1)
        Scale.YEAR -> start.plusYears(1)
    }

    fun prev() = containing(scale, start.minusDays(1))
    fun next() = Period(scale, end)
    operator fun contains(d: LocalDate) = !d.isBefore(start) && d.isBefore(end)

    /** Bars with their values, using monthly [estimates] only for the year view. */
    fun bars(days: Map<LocalDate, Long>, estimates: Map<YearMonth, Long>, today: LocalDate): List<Bar> =
        summarize(days, estimates, today).bars

    fun summarize(days: Map<LocalDate, Long>, estimates: Map<YearMonth, Long>, today: LocalDate): Summary {
        val bars = ArrayList<Bar>()
        var counted = 0L
        if (scale == Scale.YEAR) {
            for (m in 1..12) {
                val ym = YearMonth.of(start.year, m)
                val first = ym.atDay(1)
                val future = first.isAfter(today)
                val inMonth = days.filterKeys { YearMonth.from(it) == ym }
                val sum = inMonth.values.sum()
                val est = estimates[ym]
                val earliest = inMonth.keys.minOrNull()
                val useEstimate = est != null && sum < est && (earliest == null || earliest.isAfter(first))
                if (useEstimate) {
                    val lastDay = if (YearMonth.from(today) == ym) today.dayOfMonth else ym.lengthOfMonth()
                    counted += lastDay
                    bars += Bar(first, est!!, estimated = true, future = future)
                } else {
                    counted += inMonth.size
                    bars += Bar(first, sum, estimated = false, future = future)
                }
            }
        } else {
            var d = start
            while (d.isBefore(end)) {
                val v = days[d]
                if (v != null) counted++
                bars += Bar(d, v ?: 0L, estimated = false, future = d.isAfter(today))
                d = d.plusDays(1)
            }
        }
        val total = bars.sumOf { it.value }
        // Today is only half done: leave it out of the average, unless it is all there is.
        val todayValue = days[today]
        val average = when {
            todayValue != null && today in this && counted > 1 && bars.none { it.estimated && YearMonth.from(it.start) == YearMonth.from(today) } ->
                (total - todayValue) / (counted - 1)
            counted > 0 -> total / counted
            else -> 0L
        }
        return Summary(bars, total, average, bars.any { it.estimated })
    }

    companion object {
        fun containing(scale: Scale, d: LocalDate) = Period(
            scale,
            when (scale) {
                Scale.WEEK -> d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                Scale.MONTH -> d.withDayOfMonth(1)
                Scale.YEAR -> d.withDayOfYear(1)
            },
        )
    }
}

/** Relative change from [before] to [now], or null when there is nothing to compare with. */
fun change(now: Long, before: Long): Double? = if (before <= 0) null else (now - before).toDouble() / before
