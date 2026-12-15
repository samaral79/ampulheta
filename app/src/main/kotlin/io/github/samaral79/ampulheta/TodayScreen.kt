package io.github.samaral79.ampulheta

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Today: the ring, unlocks, hours and apps. */
fun Context.buildToday(page: LinearLayout, store: Store, apps: Apps) {
    val today = LocalDate.now()
    val day = store.day(today) ?: DayStats(today)
    val week = store.totals(today.minusDays(7), today).values.filter { it > 0 }
    val average = if (week.isEmpty()) 0L else week.sum() / week.size
    // Compare with the same part of the day: at 1 am a full day's average says nothing.
    val now = LocalTime.now()
    val sameTime = (1..7L).mapNotNull { store.day(today.minusDays(it)) }.filter { it.total > 0 }
        .map { d -> (0 until now.hour).sumOf { d.hours[it] } + d.hours[now.hour] * now.minute / 60 }
    val averageSoFar = if (sameTime.isEmpty()) 0L else sameTime.sum() / sameTime.size

    page.addView(pageTitle(getString(R.string.tab_today)))
    page.addView(label(14f, Palette.DIM).apply {
        text = today.format(DateTimeFormatter.ofPattern(getString(R.string.date_today))).replaceFirstChar { it.uppercase() }
        setPadding(0, px(8), 0, px(12))
    })

    val top = apps.top(day.apps)

    // The ring, split by the five most used apps; everything else is grey.
    page.addView(card().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        val ring = RingView(context)
        val segments = ArrayList<Pair<Float, Int>>()
        if (day.total > 0) {
            var used = 0L
            top.take(Palette.APPS.size).forEachIndexed { i, (_, ms) ->
                segments += ms.toFloat() / day.total to Palette.APPS[i]
                used += ms
            }
            if (day.total > used) segments += (day.total - used).toFloat() / day.total to Palette.OTHER
        }
        ring.set(segments, duration(day.total), getString(R.string.screen_time))
        addView(ring)
        addView(changeLabel(change(day.total, averageSoFar), getString(R.string.vs_average)).apply {
            gravity = Gravity.CENTER
            setPadding(0, px(16), 0, 0)
        })
        addView(View(context).apply {
            setBackgroundColor(Palette.LINE)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, px(1)).apply { topMargin = px(20) }
        })
        addView(row().apply {
            setPadding(0, px(20), 0, 0)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            addView(stat(day.unlocks.toString(), getString(R.string.unlocks)))
            addView(stat(if (average > 0) duration(average) else "—", getString(R.string.average_7)))
            val peak = day.hours.indices.maxByOrNull { day.hours[it] }?.takeIf { day.hours[it] > 0 }
            addView(stat(peak?.let { "${it}h" } ?: "—", getString(R.string.peak_hour)))
        })
    })

    // Sessions: when the day started, how often and how long the screen was on.
    page.addView(card().apply {
        addView(cardTitle(getString(R.string.sessions_title)))
        val time = DateTimeFormatter.ofPattern("HH:mm")
        addView(statGrid(listOf(
            (if (day.first > 0) java.time.Instant.ofEpochMilli(day.first).atZone(java.time.ZoneId.systemDefault()).format(time) else "—") to
                getString(R.string.first_use),
            (if (day.sessions > 0) day.sessions.toString() else "—") to getString(R.string.sessions),
            (if (day.longest > 0) duration(day.longest) else "—") to getString(R.string.longest_session),
            (if (day.sessions > 0) duration(day.total / day.sessions) else "—") to getString(R.string.per_session),
        )))
    })

    // By hour.
    page.addView(card().apply {
        addView(cardTitle(getString(R.string.by_hour)))
        val hour = now.hour
        addView(BarChartView(context).apply {
            set(
                (0 until 24).map { h ->
                    BarChartView.Item(
                        day.hours[h],
                        if (h % 6 == 0) "${h}h" else null,
                        future = h > hour,
                        tip = "${h}h · ${duration(day.hours[h])}",
                    )
                },
                highlight = hour,
            )
        })
    })

    page.addView(appsCard(apps, top, getString(R.string.apps_today), day.opens))
}

/** The list of apps, the first five in the ring's colours. */
fun Context.appsCard(apps: Apps, top: List<Pair<String, Long>>, title: String, opens: Map<String, Int> = emptyMap()): LinearLayout = card().apply {
    addView(cardTitle(title))
    if (top.isEmpty()) {
        addView(label(14f, Palette.FAINT).apply { text = getString(R.string.no_data) })
        return@apply
    }
    val max = top.first().second
    top.take(15).forEachIndexed { i, (pkg, ms) ->
        addView(appRow(apps, pkg, ms, max, Palette.APPS.getOrElse(i) { Palette.BAR }, opens[pkg] ?: 0))
    }
}
