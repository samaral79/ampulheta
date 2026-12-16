# Ampulheta

A screen time tracker for Android. See how long you used your phone today, and
over the week, month and year, with charts and the apps that took the most time.
No ads, no account, and no internet permission: nothing leaves your phone.

## What it shows

**Today**
- Total screen time in a ring split by your five most used apps
- Unlocks, your 7-day average and your busiest hour
- How today compares with the last 7 days at the same time of day
- Your first use of the day, the number of sessions, the longest one and the time per session
- A bar chart by hour, and every app you used with how many times you opened it

**History**, by week, month or year
- A bar per day (or per month in the year view); tap a bar to see its value
- Total, daily average, and the change from the previous period
- Your average hour by hour over the period
- The days with the most and the least use, weekdays against weekends,
  unlocks per day and the longest session
- The most used apps of that period, with how many times you opened each
- Arrows to go back in time

## How it counts

- **Screen time** is the time the screen is on.
- **App time** is the time an app is in front.
- **Unlocks** count each time you get past the lock screen.
- A **session** runs from the screen turning on until it turns off.
- An app is **opened** each time it comes to the front from another app or after unlocking.
  Moving between screens inside the same app doesn't count.

Android only keeps detailed usage for about a week, so Ampulheta stores each
day on your phone. It does this when you open it and every few hours in the
background. On the first run it picks up the days Android still has. Months
before that come from Android's monthly totals and are marked as estimates (≈).

The home screen and the system bars count towards your total, but are left out
of the app lists.

## Installing

1. Download `Ampulheta-<version>.apk` from the
   [latest release](https://github.com/samaral79/ampulheta/releases/latest) and open it.
2. Allow installing from your browser or file manager if Android asks.
3. Open Ampulheta, tap **Open settings**, find Ampulheta in the list and turn on usage access.

Needs Android 13 or newer.

## Building

```bash
./gradlew testDebugUnitTest assembleDebug
```

Kotlin with plain Android views and no libraries. The counting logic is in
`Tally.kt` and `Periods.kt`, and both are unit-tested.

## License

GPL-3.0
