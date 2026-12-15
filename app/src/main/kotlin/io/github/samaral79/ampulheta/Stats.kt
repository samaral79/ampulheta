package io.github.samaral79.ampulheta

import java.time.DayOfWeek
import java.time.LocalDate

/** Extra numbers for a period, from finished days only: today is still half done. */
object Stats {

    private fun finished(days: Map<LocalDate, Long>, today: LocalDate) =
        days.filter { it.key.isBefore(today) && it.value > 0 }

    /** The day with the most and the one with the least screen time, or null without finished days. */
    fun extremes(days: Map<LocalDate, Long>, today: LocalDate): Pair<Map.Entry<LocalDate, Long>, Map.Entry<LocalDate, Long>>? {
        val done = finished(days, today)
        if (done.isEmpty()) return null
        return done.maxBy { it.value } to done.minBy { it.value }
    }

    /** Average per weekday (Monday to Friday) and per weekend day, each null when there is none. */
    fun weekdayWeekend(days: Map<LocalDate, Long>, today: LocalDate): Pair<Long?, Long?> {
        val (weekend, weekday) = finished(days, today).entries.partition {
            it.key.dayOfWeek == DayOfWeek.SATURDAY || it.key.dayOfWeek == DayOfWeek.SUNDAY
        }
        fun avg(list: List<Map.Entry<LocalDate, Long>>) = if (list.isEmpty()) null else list.sumOf { it.value } / list.size
        return avg(weekday) to avg(weekend)
    }

    /** Average screen time in each hour of the day, over the finished days that have hours. */
    fun hourly(hours: Map<LocalDate, LongArray>, today: LocalDate): LongArray {
        val done = hours.filter { (d, h) -> d.isBefore(today) && h.sum() > 0 }
        val out = LongArray(24)
        if (done.isEmpty()) return out
        for (h in done.values) for (i in 0 until 24) out[i] += h[i]
        for (i in 0 until 24) out[i] /= done.size
        return out
    }
}
