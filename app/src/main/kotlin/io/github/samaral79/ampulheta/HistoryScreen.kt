package io.github.samaral79.ampulheta

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** Week, month and year, with arrows to go back in time. */
class HistoryScreen(private val context: Context, private val store: Store, private val apps: Apps) {
    var scale = Scale.WEEK
        private set
    private var period = Period.containing(scale, LocalDate.now())

    fun render(page: LinearLayout, rerender: () -> Unit) = with(context) {
        val today = LocalDate.now()
        page.addView(pageTitle(getString(R.string.tab_history)))

        // Week | Month | Year
        page.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(Palette.CARD, dp(10))
            setPadding(px(4), px(4), px(4), px(4))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(20) }
            for ((s, name) in listOf(Scale.WEEK to R.string.week, Scale.MONTH to R.string.month, Scale.YEAR to R.string.year)) {
                val on = s == scale
                addView(label(14f, if (on) Palette.TEXT else Palette.FAINT, if (on) 500 else 400).apply {
                    text = getString(name)
                    gravity = Gravity.CENTER
                    setPadding(0, px(8), 0, px(8))
                    if (on) background = rounded(Palette.RAISED, dp(6))
                    layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
                    setOnClickListener {
                        scale = s
                        period = Period.containing(s, today)
                        rerender()
                    }
                })
            }
        })

        // ‹  7 – 13 Dec  ›
        val canGoOn = !period.next().start.isAfter(today)
        page.addView(row().apply {
            setPadding(0, px(16), 0, px(4))
            addView(arrow("‹", true) { period = period.prev(); rerender() })
            addView(label(16f, Palette.TEXT, 500).apply {
                text = title(period)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            })
            addView(arrow("›", canGoOn) { period = period.next(); rerender() })
        })

        val estimates = if (scale == Scale.YEAR) store.estimates() else emptyMap()
        val summary = period.summarize(store.totals(period.start, period.end), estimates, today)
        val prev = period.prev()
        val before = prev.summarize(store.totals(prev.start, prev.end), estimates, today)

        page.addView(card().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(label(36f, Palette.TEXT, 500).apply {
                text = (if (summary.estimated) "≈ " else "") + duration(summary.total)
                gravity = Gravity.CENTER
            })
            addView(label(14f, Palette.DIM).apply {
                text = getString(R.string.per_day, duration(summary.average))
                gravity = Gravity.CENTER
                setPadding(0, px(8), 0, px(8))
            })
            val against = getString(
                when (scale) {
                    Scale.WEEK -> R.string.vs_last_week
                    Scale.MONTH -> R.string.vs_last_month
                    Scale.YEAR -> R.string.vs_last_year
                },
            )
            addView(changeLabel(change(summary.average, before.average), against).apply { gravity = Gravity.CENTER })

            addView(BarChartView(context).apply {
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(16) }
                val shown = summary.bars.filter { !it.future && it.value > 0 }
                val avg = if (scale == Scale.YEAR) {
                    if (shown.isEmpty()) -1 else shown.sumOf { it.value } / shown.size
                } else {
                    summary.average
                }
                set(
                    summary.bars.mapIndexed { i, b ->
                        BarChartView.Item(b.value, barLabel(i, b.start), b.future, b.estimated, tip(b))
                    },
                    average = avg,
                    highlight = summary.bars.indexOfFirst {
                        if (scale == Scale.YEAR) YearMonth.from(it.start) == YearMonth.from(today) else it.start == today
                    },
                )
            })
            if (summary.estimated) {
                addView(label(12f, Palette.FAINT).apply {
                    text = getString(R.string.estimated_note)
                    setLineSpacing(0f, 1.3f)
                    setPadding(0, px(12), 0, 0)
                })
            }
        })

        // Through the day: the average hour by hour, from the finished days with real data.
        val hourly = Stats.hourly(store.hours(period.start, period.end), today)
        if (hourly.any { it > 0 }) page.addView(card().apply {
            addView(cardTitle(getString(R.string.through_the_day)))
            val peak = hourly.indices.maxBy { hourly[it] }
            addView(BarChartView(context).apply {
                set(
                    (0 until 24).map { h ->
                        BarChartView.Item(hourly[h], if (h % 6 == 0) "${h}h" else null, tip = "${h}h · ${duration(hourly[h])}")
                    },
                    highlight = peak,
                )
            })
        })

        // In numbers, from finished days only.
        val days = store.totals(period.start, period.end)
        val extremes = Stats.extremes(days, today)
        if (extremes != null) page.addView(card().apply {
            addView(cardTitle(getString(R.string.in_numbers)))
            val dayName = DateTimeFormatter.ofPattern(getString(R.string.date_short))
            fun name(d: LocalDate) = d.format(dayName).replace(".", "")
            val (busiest, quietest) = extremes
            val (weekday, weekend) = Stats.weekdayWeekend(days, today)
            val counted = days.count { it.key.isBefore(today) && it.value > 0 }
            val unlocks = store.unlocks(period.start, minOf(today, period.end))
            addView(statGrid(listOf(
                duration(busiest.value) to getString(R.string.busiest_day, name(busiest.key)),
                // With a single finished day, it would be both the busiest and the quietest.
                if (quietest.key == busiest.key) "—" to getString(R.string.quietest)
                else duration(quietest.value) to getString(R.string.quietest_day, name(quietest.key)),
                (weekday?.let { duration(it) } ?: "—") to getString(R.string.weekdays),
                (weekend?.let { duration(it) } ?: "—") to getString(R.string.weekends),
                (if (counted > 0 && unlocks > 0) (unlocks / counted).toString() else "—") to getString(R.string.unlocks_per_day),
                store.longest(period.start, period.end).let { if (it > 0) duration(it) else "—" } to getString(R.string.longest_session),
            )))
        })

        val estimatedMonths = summary.bars.filter { it.estimated }.map { YearMonth.from(it.start) }
        page.addView(
            appsCard(
                apps,
                apps.top(store.apps(period.start, period.end, estimatedMonths)),
                getString(R.string.apps_period),
                if (estimatedMonths.isEmpty()) store.opens(period.start, period.end) else emptyMap(),
            ),
        )
    }

    private fun Context.arrow(text: String, enabled: Boolean, onClick: () -> Unit): TextView =
        label(24f, if (enabled) Palette.DIM else Palette.RAISED, 400).apply {
            this.text = text
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(px(48), px(44))
            if (enabled) setOnClickListener { onClick() }
        }

    private fun Context.title(p: Period): String = when (p.scale) {
        Scale.WEEK -> {
            val f = DateTimeFormatter.ofPattern(getString(R.string.date_short))
            "${p.start.format(f)} – ${p.end.minusDays(1).format(f)}"
        }
        Scale.MONTH -> p.start.format(DateTimeFormatter.ofPattern(getString(R.string.date_month)))
        Scale.YEAR -> p.start.year.toString()
    }.replaceFirstChar { it.uppercase() }

    private fun barLabel(i: Int, d: LocalDate): String? = when (scale) {
        Scale.WEEK -> d.format(DateTimeFormatter.ofPattern("EEE")).take(3).trimEnd('.').replaceFirstChar { it.uppercase() }
        Scale.MONTH -> if (i % 7 == 0) d.dayOfMonth.toString() else null
        Scale.YEAR -> d.format(DateTimeFormatter.ofPattern("MMMMM")).uppercase()
    }

    private fun Context.tip(b: Bar): String {
        val v = (if (b.estimated) "≈ " else "") + duration(b.value)
        return when (scale) {
            Scale.YEAR -> b.start.format(DateTimeFormatter.ofPattern("MMM")).trimEnd('.') + " · " + v
            else -> b.start.format(DateTimeFormatter.ofPattern(getString(R.string.date_short))) + " · " + v
        }
    }
}
