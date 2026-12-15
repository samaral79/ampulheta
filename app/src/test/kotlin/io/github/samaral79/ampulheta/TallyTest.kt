package io.github.samaral79.ampulheta

import io.github.samaral79.ampulheta.Kind.APP_START
import io.github.samaral79.ampulheta.Kind.APP_STOP
import io.github.samaral79.ampulheta.Kind.SCREEN_OFF
import io.github.samaral79.ampulheta.Kind.SCREEN_ON
import io.github.samaral79.ampulheta.Kind.UNLOCK
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class TallyTest {
    private val zone = ZoneId.of("Europe/Lisbon")
    private val min = 60_000L

    private fun t(day: Int, h: Int, m: Int = 0, month: Int = 12) =
        LocalDateTime.of(2026, month, day, h, m).atZone(zone).toInstant().toEpochMilli()

    private fun d(day: Int, month: Int = 12) = LocalDate.of(2026, month, day)

    @Test
    fun spanInsideOneHour() {
        val r = Tally.run(listOf(Ev(t(10, 9, 10), SCREEN_ON), Ev(t(10, 9, 40), SCREEN_OFF)), t(10, 0), t(11, 0), zone)
        assertEquals(30 * min, r.getValue(d(10)).total)
        assertEquals(30 * min, r.getValue(d(10)).hours[9])
    }

    @Test
    fun spanSplitAtHourBoundary() {
        val r = Tally.run(listOf(Ev(t(10, 9, 50), SCREEN_ON), Ev(t(10, 10, 20), SCREEN_OFF)), t(10, 0), t(11, 0), zone)
        val day = r.getValue(d(10))
        assertEquals(10 * min, day.hours[9])
        assertEquals(20 * min, day.hours[10])
        assertEquals(30 * min, day.total)
    }

    @Test
    fun spanAcrossMidnightGoesToBothDays() {
        val r = Tally.run(listOf(Ev(t(10, 23, 45), SCREEN_ON), Ev(t(11, 0, 15), SCREEN_OFF)), t(10, 0), t(12, 0), zone)
        assertEquals(15 * min, r.getValue(d(10)).total)
        assertEquals(15 * min, r.getValue(d(10)).hours[23])
        assertEquals(15 * min, r.getValue(d(11)).total)
        assertEquals(15 * min, r.getValue(d(11)).hours[0])
    }

    @Test
    fun screenAlreadyOnAtStartCountsFromStart() {
        val r = Tally.run(listOf(Ev(t(10, 0, 5), SCREEN_OFF)), t(10, 0), t(11, 0), zone)
        assertEquals(5 * min, r.getValue(d(10)).total)
    }

    @Test
    fun screenStillOnCountsUntilEnd() {
        val r = Tally.run(listOf(Ev(t(10, 22, 0), SCREEN_ON)), t(10, 0), t(10, 22, 30), zone)
        assertEquals(30 * min, r.getValue(d(10)).total)
    }

    @Test
    fun appTimeStopsAtScreenOffAndSwitch() {
        val events = listOf(
            Ev(t(10, 9, 0), SCREEN_ON),
            Ev(t(10, 9, 0), APP_START, "a"),
            Ev(t(10, 9, 10), APP_START, "b"),
            Ev(t(10, 9, 10), APP_STOP, "a"),
            Ev(t(10, 9, 30), SCREEN_OFF),
            Ev(t(10, 9, 40), APP_STOP, "b"),
        )
        val day = Tally.run(events, t(10, 0), t(11, 0), zone).getValue(d(10))
        assertEquals(10 * min, day.apps["a"])
        assertEquals(20 * min, day.apps["b"])
        assertEquals(30 * min, day.total)
    }

    @Test
    fun movingBetweenScreensOfOneAppKeepsCounting() {
        // The new screen can be reported open before the old one is reported stopped.
        val events = listOf(
            Ev(t(10, 9, 0), SCREEN_ON),
            Ev(t(10, 9, 0), APP_START, "a", "Main"),
            Ev(t(10, 9, 10), APP_START, "a", "Detail"),
            Ev(t(10, 9, 10), APP_STOP, "a", "Main"),
            Ev(t(10, 9, 30), SCREEN_OFF),
        )
        val day = Tally.run(events, t(10, 0), t(11, 0), zone).getValue(d(10))
        assertEquals(30 * min, day.apps["a"])
    }

    @Test
    fun goingBackToAnEarlierAppCountsForIt() {
        val events = listOf(
            Ev(t(10, 9, 0), SCREEN_ON),
            Ev(t(10, 9, 0), APP_START, "a"),
            Ev(t(10, 9, 10), APP_START, "b"),
            Ev(t(10, 9, 20), APP_STOP, "b"),
            Ev(t(10, 9, 30), SCREEN_OFF),
        )
        val day = Tally.run(events, t(10, 0), t(11, 0), zone).getValue(d(10))
        assertEquals(20 * min, day.apps["a"])
        assertEquals(10 * min, day.apps["b"])
    }

    @Test
    fun appAlreadyInFrontAtStart() {
        val events = listOf(Ev(t(10, 0, 20), APP_STOP, "a"), Ev(t(10, 0, 30), SCREEN_OFF))
        val day = Tally.run(events, t(10, 0), t(11, 0), zone).getValue(d(10))
        assertEquals(20 * min, day.apps["a"])
        assertEquals(30 * min, day.total)
    }

    @Test
    fun appIgnoredWhileScreenOff() {
        val events = listOf(
            Ev(t(10, 8, 0), SCREEN_OFF),
            Ev(t(10, 8, 10), APP_START, "alarm"),
            Ev(t(10, 8, 20), SCREEN_ON),
            Ev(t(10, 8, 25), SCREEN_OFF),
        )
        val day = Tally.run(events, t(10, 0), t(11, 0), zone).getValue(d(10))
        assertEquals(5 * min, day.apps["alarm"])
    }

    @Test
    fun unlocksCountedPerDay() {
        val events = listOf(Ev(t(10, 9), UNLOCK), Ev(t(10, 12), UNLOCK), Ev(t(11, 1), UNLOCK))
        val r = Tally.run(events, t(10, 0), t(12, 0), zone)
        assertEquals(2, r.getValue(d(10)).unlocks)
        assertEquals(1, r.getValue(d(11)).unlocks)
    }

    @Test
    fun everyDayInRangeIsPresentEvenWhenEmpty() {
        val r = Tally.run(emptyList(), t(10, 0), t(13, 0), zone)
        assertEquals(listOf(d(10), d(11), d(12)), r.keys.toList())
        assertEquals(0L, r.getValue(d(11)).total)
    }

    @Test
    fun dstSpringForwardCountsRealTime() {
        // In Lisbon, 2026-03-29 01:00 jumps to 02:00.
        val events = listOf(Ev(t(29, 0, 30, 3), SCREEN_ON), Ev(t(29, 3, 30, 3), SCREEN_OFF))
        val r = Tally.run(events, t(29, 0, 0, 3), t(30, 0, 0, 3), zone)
        assertEquals(120 * min, r.getValue(d(29, 3)).total)
    }

    @Test
    fun eventsOutsideWindowAreClipped() {
        val events = listOf(Ev(t(9, 23, 0), SCREEN_ON), Ev(t(10, 0, 30), SCREEN_OFF), Ev(t(9, 23, 30), UNLOCK))
        val r = Tally.run(events, t(10, 0), t(11, 0), zone)
        assertEquals(30 * min, r.getValue(d(10)).total)
        assertEquals(0, r.getValue(d(10)).unlocks)
        assertEquals(setOf(d(10)), r.keys)
    }

    @Test
    fun sessionsAndLongest() {
        val events = listOf(
            Ev(t(10, 9, 0), SCREEN_ON), Ev(t(10, 9, 10), SCREEN_OFF),
            Ev(t(10, 10, 0), SCREEN_ON), Ev(t(10, 10, 0), SCREEN_ON), Ev(t(10, 10, 30), SCREEN_OFF),
        )
        val day = Tally.run(events, t(10, 0), t(11, 0), zone).getValue(d(10))
        assertEquals(2, day.sessions)
        assertEquals(30 * min, day.longest)
    }

    @Test
    fun sessionAcrossMidnightCountsForTheDayItBegan() {
        val events = listOf(Ev(t(10, 23, 30), SCREEN_ON), Ev(t(11, 0, 45), SCREEN_OFF))
        val r = Tally.run(events, t(10, 0), t(12, 0), zone)
        assertEquals(1, r.getValue(d(10)).sessions)
        assertEquals(75 * min, r.getValue(d(10)).longest)
        assertEquals(0, r.getValue(d(11)).sessions)
    }

    @Test
    fun sessionStillOnCountsUntilNow() {
        val day = Tally.run(listOf(Ev(t(10, 22, 0), SCREEN_ON)), t(10, 0), t(10, 22, 20), zone).getValue(d(10))
        assertEquals(1, day.sessions)
        assertEquals(20 * min, day.longest)
    }

    @Test
    fun firstUseIsTheEarliestScreenTimeOfEachDay() {
        val events = listOf(
            Ev(t(10, 7, 42), SCREEN_ON), Ev(t(10, 8, 0), SCREEN_OFF),
            Ev(t(10, 23, 50), SCREEN_ON), Ev(t(11, 0, 10), SCREEN_OFF),
        )
        val r = Tally.run(events, t(10, 0), t(12, 0), zone)
        assertEquals(t(10, 7, 42), r.getValue(d(10)).first)
        assertEquals(t(11, 0, 0), r.getValue(d(11)).first)
    }

    @Test
    fun opensCountEachTimeAnAppComesToTheFront() {
        val events = listOf(
            Ev(t(10, 9, 0), SCREEN_ON),
            Ev(t(10, 9, 0), APP_START, "a", "Main"),
            Ev(t(10, 9, 5), APP_START, "a", "Detail"), // same app, another screen
            Ev(t(10, 9, 10), APP_START, "b"),
            Ev(t(10, 9, 20), SCREEN_OFF),
            Ev(t(10, 9, 30), SCREEN_ON),
            Ev(t(10, 9, 30), APP_START, "b"), // back after unlocking
            Ev(t(10, 9, 40), APP_START, "a", "Main"),
        )
        val day = Tally.run(events, t(10, 0), t(11, 0), zone).getValue(d(10))
        assertEquals(2, day.opens["a"])
        assertEquals(2, day.opens["b"])
    }

    @Test
    fun movingInsideAnAppIsNotAnotherOpen() {
        // Android reports the old screen stopped before the new one starts.
        val events = listOf(
            Ev(t(10, 9, 0), SCREEN_ON),
            Ev(t(10, 9, 0), APP_START, "w", "Main"),
            Ev(t(10, 9, 1), APP_STOP, "w", "Main"),
            Ev(t(10, 9, 1), APP_START, "w", "Home"),
            Ev(t(10, 9, 2), APP_STOP, "w", "Home"),
            Ev(t(10, 9, 2), APP_START, "w", "Chat"),
            Ev(t(10, 9, 5), APP_STOP, "w", "Chat"),
            Ev(t(10, 9, 5), APP_START, "launcher"),
            Ev(t(10, 9, 6), APP_STOP, "launcher"),
            Ev(t(10, 9, 6), APP_START, "w", "Main"),
        )
        val day = Tally.run(events, t(10, 0), t(11, 0), zone).getValue(d(10))
        assertEquals(2, day.opens["w"])
        assertEquals(1, day.opens["launcher"])
    }
}
