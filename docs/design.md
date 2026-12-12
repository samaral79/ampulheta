# Ampulheta — design

An Android app that shows how long the phone was used today, and over the
week, month and year, with charts. Personal use first; no internet access.

## Screens

- **Today**: total screen time in a ring split by the top apps, unlock count,
  change vs. the daily average of the last 7 days, a 24-hour bar chart and the
  top apps (icon, time, bar).
- **History** with Week / Month / Year: bars per day (week, month) or per
  month (year), arrows to move between periods, total, daily average, change
  vs. the previous period, top apps of the period. Tapping a bar shows its value.

## Data

- Screen time = time between `SCREEN_INTERACTIVE` and `SCREEN_NON_INTERACTIVE`
  usage events. Unlocks = `KEYGUARD_HIDDEN`. App time = from
  `ACTIVITY_RESUMED` to `ACTIVITY_PAUSED`/`STOPPED`, only one app in front at a
  time, cut when the screen goes off. Spans are split at hour boundaries in
  the phone's time zone.
- Android keeps events for only ~7–10 days, so each day's totals are stored in
  a local SQLite database. They are synced when the app opens and by a periodic
  `JobScheduler` job (every 3 h, survives reboots).
- The first sync stores every full day the events still cover. Older months
  come from `INTERVAL_MONTHLY` usage stats (sum of foreground time) and are
  marked as estimates (≈).
- The launcher and System UI count towards the total but are left out of the
  top apps.

## Non-goals

Limits, blocking, notifications, cloud sync, widgets.

## Code layout (`app/src/main/kotlin/io/github/samaral79/ampulheta`)

- `Tally.kt`: pure logic, events → per-day stats. Unit-tested.
- `Store.kt`: SQLite (days, app time per day, monthly estimates).
- `Collector.kt`: reads `UsageStatsManager`, runs `Tally`, writes `Store`.
- `SyncJob.kt`: the periodic job.
- `Periods.kt`: week/month/year ranges and aggregation. Unit-tested.
- `MainActivity.kt`, `TodayView.kt`, `HistoryView.kt`: the screens, in code.
- `RingView.kt`, `BarChartView.kt`, `AppRow.kt`: drawn by hand on a `Canvas`.
