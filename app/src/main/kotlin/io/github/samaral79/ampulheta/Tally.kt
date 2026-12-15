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
    /** Times the screen was turned on; a session that crosses midnight counts for the day it began. */
    var sessions = 0
    /** The longest time the screen stayed on in one go. */
    var longest = 0L
    /** When the screen was first on that day (epoch ms), or 0. */
    var first = 0L
    /** How many times each app was brought to the front. */
    val opens = HashMap<String, Int>()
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
                var at = last
                forEachHour(last, end, zone) { d, h, ms ->
                    val s = day(d)
                    s.total += ms
                    s.hours[h] += ms
                    if (s.first == 0L) s.first = at
                    if (inFront != null) s.apps.merge(inFront, ms, Long::plus)
                    at += ms
                }
            }
            last = maxOf(last, end)
        }

        // The last app that was in front. Android often reports the old screen stopped before the
        // new one started, so moving inside an app must not count as opening it again.
        var lastFront: String? = open.values.lastOrNull()

        // The session in progress, if the screen is on.
        var sessionStart: Long? = if (screenOn) from else null
        fun endSession(at: Long) {
            val start = sessionStart ?: return
            sessionStart = null
            val len = at.coerceIn(from, to) - start
            if (len <= 0) return
            val s = day(dateOf(start, zone))
            s.sessions++
            s.longest = maxOf(s.longest, len)
        }

        for (e in sorted) {
            flush(e.time)
            val inWindow = e.time in from until to
            when (e.kind) {
                Kind.SCREEN_ON -> if (!screenOn) {
                    screenOn = true
                    sessionStart = e.time.coerceIn(from, to)
                }
                Kind.SCREEN_OFF -> {
                    if (screenOn) endSession(e.time)
                    screenOn = false
                    open.clear() // Android stops every screen when it goes off; never keep a stale one.
                    lastFront = null
                }
                Kind.UNLOCK -> if (inWindow) day(dateOf(e.time, zone)).unlocks++
                Kind.APP_START -> e.pkg?.let { pkg ->
                    if (screenOn && inWindow && lastFront != pkg) {
                        day(dateOf(e.time, zone)).opens.merge(pkg, 1, Int::plus)
                    }
                    lastFront = pkg
                    open.remove(e.key)
                    open[e.key] = pkg
                }
                Kind.APP_STOP -> open.remove(e.key)
            }
        }
        flush(to)
        if (screenOn) endSession(to)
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
