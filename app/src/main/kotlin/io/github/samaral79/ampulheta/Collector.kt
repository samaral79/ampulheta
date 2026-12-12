package io.github.samaral79.ampulheta

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Reads Android's usage events and keeps each day's totals in the [Store]. */
object Collector {
    private const val SYNCED = "synced"
    private const val ESTIMATED = "estimated"

    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    @Synchronized
    fun sync(context: Context) {
        if (!hasAccess(context)) return
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val store = Store.get(context)
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = Tally.dateOf(now, zone)

        // Redo the last stored day in full (it was probably cut short), and everything since.
        val lookback = today.minusDays(14)
        val last = store.meta(SYNCED)?.let(LocalDate::parse)
        val fromDate = if (last == null || last.isBefore(lookback)) lookback else last
        val from = fromDate.atStartOfDay(zone).toInstant().toEpochMilli()

        // A few hours before the window tell whether the screen was already on when it starts.
        val events = read(usm, from - 6 * 3_600_000L, now)
        val first = events.firstOrNull()?.time ?: return
        val days = Tally.run(events, from, now, zone).values
            // Days Android has already partly forgotten would come out too short: never store them.
            .filter { it.date.atStartOfDay(zone).toInstant().toEpochMilli() >= first }
        store.saveDays(days)
        store.setMeta(SYNCED, today.toString())

        if (store.meta(ESTIMATED) != today.toString()) {
            store.saveEstimates(monthly(usm, today, zone))
            store.setMeta(ESTIMATED, today.toString())
        }
    }

    private fun read(usm: UsageStatsManager, from: Long, to: Long): List<Ev> {
        val out = ArrayList<Ev>()
        val list = usm.queryEvents(from, to)
        val e = UsageEvents.Event()
        while (list.hasNextEvent()) {
            list.getNextEvent(e)
            val kind = when (e.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE -> Kind.SCREEN_ON
                UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                UsageEvents.Event.DEVICE_SHUTDOWN,
                UsageEvents.Event.DEVICE_STARTUP -> Kind.SCREEN_OFF
                UsageEvents.Event.KEYGUARD_HIDDEN -> Kind.UNLOCK
                UsageEvents.Event.ACTIVITY_RESUMED -> Kind.APP_START
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> Kind.APP_STOP
                else -> null
            } ?: continue
            out += Ev(e.timeStamp, kind, e.packageName, e.className)
        }
        return out
    }

    /** Android's own monthly totals per app, for the months before our days begin. */
    private fun monthly(usm: UsageStatsManager, today: LocalDate, zone: ZoneId): Map<YearMonth, Map<String, Long>> {
        val start = today.minusYears(2).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val out = HashMap<YearMonth, HashMap<String, Long>>()
        for (s in usm.queryUsageStats(UsageStatsManager.INTERVAL_MONTHLY, start, System.currentTimeMillis())) {
            val ms = s.totalTimeInForeground
            if (ms <= 0) continue
            val ym = YearMonth.from(Tally.dateOf((s.firstTimeStamp + s.lastTimeStamp) / 2, zone))
            out.getOrPut(ym) { HashMap() }.merge(s.packageName, ms, Long::plus)
        }
        return out
    }
}
