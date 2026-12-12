package io.github.samaral79.ampulheta

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.TreeMap

/** The few usage events that matter, already translated from Android's codes. */
enum class Kind { SCREEN_ON, SCREEN_OFF, UNLOCK, APP_START, APP_STOP }

/** [cls] tells apart the screens (activities) of one app, so moving between them never drops time. */
data class Ev(val time: Long, val kind: Kind, val pkg: String? = null, val cls: String? = null) {
    val key get() = "$pkg/$cls"
}

class DayStats(val date: LocalDate) {
    var total = 0L
    val hours = LongArray(24)
    val apps = HashMap<String, Long>()
    var unlocks = 0
}

/** Turns a stream of usage events into time per day, per hour and per app. Pure, no Android. */
object Tally {

    /**
     * Counts everything between [from] and [to] (epoch ms). Events outside that window only set
     * the starting state. Every local day touched by the window gets an entry, even an empty one.
     */
    fun run(events: List<Ev>, from: Long, to: Long, zone: ZoneId): TreeMap<LocalDate, DayStats> {
        val days = TreeMap<LocalDate, DayStats>()
        var date = dateOf(from, zone)
        val lastDate = dateOf(maxOf(from, to - 1), zone)
        while (!date.isAfter(lastDate)) {
            days[date] = DayStats(date)
            date = date.plusDays(1)
        }
        fun day(d: LocalDate) = days.getOrPut(d) { DayStats(d) }

        val sorted = events.sortedBy { it.time }
        // Before the first screen event we can only guess: if it turns the screen off, it was on.
        var screenOn = sorted.firstOrNull { it.kind == Kind.SCREEN_ON || it.kind == Kind.SCREEN_OFF }
            ?.let { it.kind == Kind.SCREEN_OFF } ?: false
        // Open screens, oldest first; the app in front is the newest. A stop with no start before
        // it means that screen was already open.
        val open = LinkedHashMap<String, String>()
        sorted.firstOrNull { it.kind == Kind.APP_START || it.kind == Kind.APP_STOP }
            ?.takeIf { it.kind == Kind.APP_STOP && it.pkg != null }?.let { open[it.key] = it.pkg!! }

        var last = from
        fun flush(until: Long) {
            val end = until.coerceIn(from, to)
            if (screenOn && end > last) {
                val inFront = open.values.lastOrNull()
                forEachHour(last, end, zone) { d, h, ms ->
                    val s = day(d)
                    s.total += ms
                    s.hours[h] += ms
                    if (inFront != null) s.apps.merge(inFront, ms, Long::plus)
                }
            }
            last = maxOf(last, end)
        }

        for (e in sorted) {
            flush(e.time)
            when (e.kind) {
                Kind.SCREEN_ON -> screenOn = true
                Kind.SCREEN_OFF -> {
                    screenOn = false
                    open.clear() // Android stops every screen when it goes off; never keep a stale one.
                }
                Kind.UNLOCK -> if (e.time in from until to) day(dateOf(e.time, zone)).unlocks++
                Kind.APP_START -> e.pkg?.let { open.remove(e.key); open[e.key] = it }
                Kind.APP_STOP -> open.remove(e.key)
            }
        }
        flush(to)
        return days
    }

    /** Splits [start, end) at local hour boundaries and reports each piece. */
    fun forEachHour(start: Long, end: Long, zone: ZoneId, f: (LocalDate, Int, Long) -> Unit) {
        var a = start
        while (a < end) {
            val z = Instant.ofEpochMilli(a).atZone(zone)
            val nextHour = z.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
            val b = minOf(end, nextHour)
            f(z.toLocalDate(), z.hour, b - a)
            a = b
        }
    }

    fun dateOf(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
}
