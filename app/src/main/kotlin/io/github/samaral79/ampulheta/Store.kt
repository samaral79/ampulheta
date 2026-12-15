package io.github.samaral79.ampulheta

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.LocalDate
import java.time.YearMonth

/** Days kept on the phone, because Android forgets usage events after about a week. */
class Store private constructor(context: Context) :
    SQLiteOpenHelper(context, "ampulheta.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE day (date TEXT PRIMARY KEY, total INTEGER NOT NULL, unlocks INTEGER NOT NULL, hours TEXT NOT NULL, " +
                "sessions INTEGER NOT NULL DEFAULT 0, longest INTEGER NOT NULL DEFAULT 0, first INTEGER NOT NULL DEFAULT 0)",
        )
        db.execSQL(
            "CREATE TABLE app_day (date TEXT NOT NULL, pkg TEXT NOT NULL, ms INTEGER NOT NULL, " +
                "opens INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (date, pkg))",
        )
        db.execSQL("CREATE TABLE month_est (ym TEXT NOT NULL, pkg TEXT NOT NULL, ms INTEGER NOT NULL, PRIMARY KEY (ym, pkg))")
        db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE day ADD COLUMN sessions INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE day ADD COLUMN longest INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE day ADD COLUMN first INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE app_day ADD COLUMN opens INTEGER NOT NULL DEFAULT 0")
        }
        // Count again the days Android still has, so they get the new numbers (v2) and the fixed
        // count of app opens (v3).
        if (oldVersion < 3) db.delete("meta", "key = ?", arrayOf("synced"))
    }

    @Synchronized
    fun saveDays(days: Collection<DayStats>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (d in days) {
                val date = d.date.toString()
                db.insertWithOnConflict("day", null, ContentValues().apply {
                    put("date", date)
                    put("total", d.total)
                    put("unlocks", d.unlocks)
                    put("hours", d.hours.joinToString(","))
                    put("sessions", d.sessions)
                    put("longest", d.longest)
                    put("first", d.first)
                }, SQLiteDatabase.CONFLICT_REPLACE)
                db.delete("app_day", "date = ?", arrayOf(date))
                for (pkg in d.apps.keys + d.opens.keys) {
                    db.insert("app_day", null, ContentValues().apply {
                        put("date", date); put("pkg", pkg); put("ms", d.apps[pkg] ?: 0L); put("opens", d.opens[pkg] ?: 0)
                    })
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun saveEstimates(months: Map<YearMonth, Map<String, Long>>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("month_est", null, null)
            for ((ym, apps) in months) for ((pkg, ms) in apps) {
                db.insert("month_est", null, ContentValues().apply {
                    put("ym", ym.toString()); put("pkg", pkg); put("ms", ms)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Totals per day in [from, to). */
    fun totals(from: LocalDate, to: LocalDate): Map<LocalDate, Long> =
        readableDatabase.rawQuery(
            "SELECT date, total FROM day WHERE date >= ? AND date < ?", arrayOf(from.toString(), to.toString()),
        ).use { c ->
            buildMap { while (c.moveToNext()) put(LocalDate.parse(c.getString(0)), c.getLong(1)) }
        }

    fun day(date: LocalDate): DayStats? =
        readableDatabase.rawQuery(
            "SELECT total, unlocks, hours, sessions, longest, first FROM day WHERE date = ?", arrayOf(date.toString()),
        ).use { c ->
            if (!c.moveToFirst()) return null
            DayStats(date).apply {
                total = c.getLong(0)
                unlocks = c.getInt(1)
                parseHours(c.getString(2)).copyInto(hours)
                sessions = c.getInt(3)
                longest = c.getLong(4)
                first = c.getLong(5)
                apps.putAll(apps(date, date.plusDays(1), emptyList()))
                opens.putAll(opens(date, date.plusDays(1)))
            }
        }

    private fun parseHours(text: String) = LongArray(24).also { out ->
        text.split(",").forEachIndexed { i, v -> if (i < 24) out[i] = v.toLongOrNull() ?: 0 }
    }

    /** Time per hour of each day in [from, to). */
    fun hours(from: LocalDate, to: LocalDate): Map<LocalDate, LongArray> =
        readableDatabase.rawQuery(
            "SELECT date, hours FROM day WHERE date >= ? AND date < ?", arrayOf(from.toString(), to.toString()),
        ).use { c ->
            buildMap { while (c.moveToNext()) put(LocalDate.parse(c.getString(0)), parseHours(c.getString(1))) }
        }

    /** Times each app was opened in [from, to). */
    fun opens(from: LocalDate, to: LocalDate): Map<String, Int> =
        readableDatabase.rawQuery(
            "SELECT pkg, SUM(opens) FROM app_day WHERE date >= ? AND date < ? GROUP BY pkg HAVING SUM(opens) > 0",
            arrayOf(from.toString(), to.toString()),
        ).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) }
        }

    /** The longest session in [from, to). */
    fun longest(from: LocalDate, to: LocalDate): Long =
        readableDatabase.rawQuery(
            "SELECT COALESCE(MAX(longest), 0) FROM day WHERE date >= ? AND date < ?", arrayOf(from.toString(), to.toString()),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }

    fun unlocks(from: LocalDate, to: LocalDate): Int =
        readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(unlocks), 0) FROM day WHERE date >= ? AND date < ?", arrayOf(from.toString(), to.toString()),
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    fun estimates(): Map<YearMonth, Long> =
        readableDatabase.rawQuery("SELECT ym, SUM(ms) FROM month_est GROUP BY ym", null).use { c ->
            buildMap { while (c.moveToNext()) put(YearMonth.parse(c.getString(0)), c.getLong(1)) }
        }

    /** Time per app in [from, to), plus the estimates of [estimatedMonths], which stand in for their days. */
    fun apps(from: LocalDate, to: LocalDate, estimatedMonths: Collection<YearMonth>): Map<String, Long> {
        val out = HashMap<String, Long>()
        val db = readableDatabase
        db.rawQuery(
            "SELECT pkg, SUM(ms) FROM app_day WHERE date >= ? AND date < ? GROUP BY pkg", arrayOf(from.toString(), to.toString()),
        ).use { c -> while (c.moveToNext()) out.merge(c.getString(0), c.getLong(1), Long::plus) }
        for (ym in estimatedMonths) {
            // The estimate replaces the month's own days, so drop those first.
            db.rawQuery(
                "SELECT pkg, SUM(ms) FROM app_day WHERE date >= ? AND date < ? GROUP BY pkg",
                arrayOf(ym.atDay(1).toString(), ym.plusMonths(1).atDay(1).toString()),
            ).use { c -> while (c.moveToNext()) out.merge(c.getString(0), -c.getLong(1), Long::plus) }
            db.rawQuery("SELECT pkg, ms FROM month_est WHERE ym = ?", arrayOf(ym.toString())).use { c ->
                while (c.moveToNext()) out.merge(c.getString(0), c.getLong(1), Long::plus)
            }
        }
        return out.filterValues { it > 0 }
    }

    fun meta(key: String): String? =
        readableDatabase.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    fun setMeta(key: String, value: String) {
        writableDatabase.insertWithOnConflict("meta", null, ContentValues().apply {
            put("key", key); put("value", value)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    companion object {
        @Volatile private var instance: Store? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: Store(context.applicationContext).also { instance = it }
        }
    }
}
