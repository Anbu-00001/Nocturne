package io.github.anbu00001.nocturne.ui

import io.github.anbu00001.nocturne.core.sleep.SleepSource
import io.github.anbu00001.nocturne.data.NightEntity
import io.github.anbu00001.nocturne.data.SleepReportEntity
import io.github.anbu00001.nocturne.data.answered
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class NightStateTest {
    private val nights = (8..17).map { entity("2026-12-%02d".format(it)) }

    private fun state(at: String, rows: List<NightEntity> = nights, reports: List<SleepReportEntity> = emptyList(), picked: LocalDate? = null, answers: Map<LocalDate, Answer> = emptyMap()) =
        NightState.of(rows, reports.associateBy { it.dateOfNight }, ist(at), 330, picked, answers)

    private fun NightState.days() = week.map { it.date.dayOfMonth }

    @Test
    fun theMorningShowsLastNightAtTheEndOfItsWeek() {
        val morning = state("2026-12-18T10:30")
        assertFalse(morning.evening || morning.windowOpen || morning.picked)
        assertEquals(LocalDate.parse("2026-12-17"), morning.night!!.drawn.date)
        assertEquals(LocalDate.parse("2026-12-18"), morning.today)
        assertEquals((11..17).toList(), morning.days())
        assertTrue(morning.week.all { it.night != null })
        assertTrue(morning.night!!.canConfirm)
        assertFalse(morning.night!!.canUndo)
    }

    @Test
    fun theEveningOpensThreeHoursBeforeTheUsualSleepAndKeepsLastNightAtHand() {
        assertFalse(state("2026-12-18T20:09").windowOpen)
        val evening = state("2026-12-18T20:10")
        assertTrue(evening.windowOpen && evening.evening)
        assertEquals(LocalDate.parse("2026-12-17"), evening.night!!.drawn.date)
        val picked = state("2026-12-18T22:00", picked = LocalDate.parse("2026-12-15"))
        assertTrue(picked.windowOpen && picked.picked)
        assertEquals(15, picked.night!!.drawn.date.dayOfMonth)
        assertEquals("the strip stays still while its own days are tapped", (11..17).toList(), picked.days())
    }

    @Test
    fun wakingBeforeTheUsualTimeEndsTheEveningOnceTheNightHasTimes() {
        assertTrue(state("2026-12-19T06:30").evening)
        val awake = state("2026-12-19T06:30", nights + entity("2026-12-18"))
        assertFalse(awake.evening || awake.late)
        assertTrue("the colours wait for the usual waking", awake.windowOpen)
    }

    /** Who usually wakes after noon has a window still open then, and by the calendar here a new night has begun. */
    @Test
    fun aLongMorningPastNoonIsNoEvening() {
        val late = (8..17).map { entity("2026-12-%02d".format(it), onset = "06:00", wake = "13:30").copy(eveningWindowStartMinute = 3 * 60, eveningWindowEndMinute = 13 * 60 + 30) }
        assertTrue(state("2026-12-18T03:10", late.dropLast(1)).evening)
        assertTrue(state("2026-12-18T11:50", late.dropLast(1)).evening)
        for (rows in listOf(late, late.dropLast(1))) {
            val afterNoon = state("2026-12-18T12:20", rows)
            assertFalse(afterNoon.evening || afterNoon.late)
            assertTrue("the colours wait for the usual waking", afterNoon.windowOpen)
        }
        assertTrue(state("2026-12-19T03:10", late).evening)
    }

    /** From four o'clock on whoever looks may be still up or up again, and what is asked must allow for both. */
    @Test
    fun anEveningIsLateOnceTheNewDayHasBegun() {
        assertFalse(state("2026-12-18T22:00").late)
        assertFalse(state("2026-12-19T03:59").late)
        assertTrue(state("2026-12-19T04:00").run { evening && late })
        assertFalse("the day is no evening", state("2026-12-19T10:00").late)
    }

    @Test
    fun anOldNightBringsItsOwnWeek() {
        val old = state("2026-12-18T10:30", rows = (3..17).map { entity("2026-12-%02d".format(it)) }, picked = LocalDate.parse("2026-12-05"))
        assertEquals((2..8).toList(), old.days())
        assertNull("a day without a night keeps its place", old.week.first().night)
        assertEquals(6, old.week.count { it.night != null })
    }

    @Test
    fun aTapShowsBeforeTheDatabaseHasIt() {
        val date = LocalDate.parse("2026-12-17")
        val asked = drawn("2026-12-17")
        val tapped = state("2026-12-18T10:30", answers = mapOf(date to Answer.Times(asked.onsetTs!!, asked.wakeTs!!)))
        assertTrue(tapped.night!!.drawn.theirs && tapped.night!!.canUndo && !tapped.night!!.canConfirm)
        assertTrue("in the strip as well", tapped.week.last().night!!.theirs)
        val estimate = entity("2026-12-17").let { it.copy(inferredSleepOnset = it.estimatedSleepOnset, inferredWakeTime = it.estimatedWakeTime, inferredConfidence = 0.55) }
        val confirmed = nights.dropLast(1) + estimate.answered(estimate.estimatedSleepOnset, estimate.estimatedWakeTime)
        val report = SleepReportEntity("2026-12-17", 1, 2, 330, 0, confirmed = true)
        assertTrue(state("2026-12-18T10:30", confirmed, listOf(report)).night!!.canUndo)
        val undone = state("2026-12-18T10:30", confirmed, listOf(report), answers = mapOf(date to Answer.TakenBack())).night!!
        assertTrue(!undone.drawn.theirs && undone.canConfirm && !undone.canUndo)
        assertEquals(asked.span, undone.drawn.span)
        assertEquals("only the night it is about", 1, tapped.week.count { it.night!!.theirs })
    }

    @Test
    fun timesAndNoSleepShowBeforeTheDatabaseHasThem() {
        val date = LocalDate.parse("2026-12-17")
        val onset = ist("2026-12-18T01:05")
        val wake = ist("2026-12-18T08:00")
        val set = state("2026-12-18T10:30", answers = mapOf(date to Answer.Times(onset, wake)))
        for (night in listOf(set.night!!.drawn, set.week.last().night!!)) assertEquals(Triple(onset, wake, true), Triple(night.onsetTs, night.wakeTs, night.theirs))
        assertTrue(set.night!!.canUndo && !set.night!!.canConfirm && !set.night!!.noSleep)
        val none = state("2026-12-18T10:30", answers = mapOf(date to Answer.NoSleep())).night!!
        assertTrue(none.noSleep && none.canUndo && none.drawn.theirs && none.drawn.span == null)
        // An unsure night stops offering its two readings the moment one is chosen.
        val unsure = entity("2026-12-17").copy(confidence = 0.2f, rivalSleepOnset = ist("2026-12-17T21:05"), rivalWakeTime = ist("2026-12-18T02:00"))
        assertNotNull(state("2026-12-18T10:30", listOf(unsure)).night!!.rival)
        assertNull(state("2026-12-18T10:30", listOf(unsure), answers = mapOf(date to Answer.Times(onset, wake))).night!!.rival)
        assertNotNull(state("2026-12-18T10:30", listOf(unsure), answers = mapOf(date to Answer.TakenBack())).night!!.rival)
        // An earlier answer that is done must not take a later one of the same kind away with it.
        assertFalse(Answer.Times(onset, wake) == Answer.Times(onset, wake))
        assertFalse(Answer.NoSleep() == Answer.NoSleep())
    }

    @Test
    fun aRestoredAnswerCannotBeUndoneOnlyFixed() {
        val restored = entity("2026-12-17").copy(source = SleepSource.USER_REPORTED, confidence = 1f)
        val night = state("2026-12-18T10:30", listOf(restored)).night!!
        assertTrue(!night.canConfirm && !night.canUndo && night.drawn.theirs)
    }

    @Test
    fun theSecondAnswerIsOfferedOnlyOnAnUnsureUnansweredNight() {
        val rival = entity("2026-12-17").copy(confidence = 0.2f, rivalSleepOnset = ist("2026-12-17T21:05"), rivalWakeTime = ist("2026-12-18T02:00"))
        assertNotNull(state("2026-12-18T10:30", listOf(rival)).night!!.rival)
        assertNull(state("2026-12-18T10:30", listOf(rival.copy(confidence = 0.5f))).night!!.rival)
        val report = SleepReportEntity("2026-12-17", 1, 2, 330, 0)
        assertNull(state("2026-12-18T10:30", listOf(rival), listOf(report)).night!!.rival)
    }

    @Test
    fun withoutNightsThereIsNothingToShow() {
        val empty = state("2026-12-18T10:30", emptyList())
        assertTrue(empty.loaded && empty.week.isEmpty())
        assertNull(empty.night)
        // Tonight's row exists from its first session, long before it has times.
        val pending = entity("2026-12-18").copy(estimatedSleepOnset = null, estimatedWakeTime = null)
        assertNull(state("2026-12-18T21:30", listOf(pending)).night)
    }

    /** What the old Month kept to scale and closed up, the calendar shows by its own squares: a hole in the record is empty days. */
    @Test
    fun theCalendarKeepsEveryDayOfAHoleAndLeavesOutMonthsWithoutAny() {
        val held = listOf("2026-09-30", "2026-11-20", "2026-12-14").map { drawn(it) }.associateBy { it.date }
        val pages = MonthState(TODAY, held).pages
        assertEquals(listOf("DECEMBER", "NOVEMBER", "SEPTEMBER"), pages.map { it.month.month.name })
        assertEquals((1..31).toList(), pages.first().weeks.flatten().filterNotNull().map { it.dayOfMonth })
        assertTrue(pages.all { page -> page.weeks.all { week -> week.size == 7 && week.withIndex().all { (i, day) -> day == null || day.dayOfWeek.value == i + 1 } } })
        assertEquals("nothing recorded at all still is this month", 1, MonthState(TODAY).pages.size)
    }

    /** The app has one usual length, whichever screen gives it. */
    @Test
    fun monthAndPatternsAgreeOnTheUsualLength() {
        for (nights in listOf(sampleMonth(), fullRecord(), sampleMonth().takeLast(9))) {
            val month = MonthState(TODAY, nights.associateBy { it.date }).figures!!.usualSleepMinutes
            assertEquals(month, middle(PatternsState(TODAY, nights).last.map { it.span!!.endInclusive - it.span!!.start }), 1e-6)
        }
    }

    @Test
    fun oneFaultAtATimeWorstFirst() {
        val now = ist("2026-12-18T10:30")
        fun fault(access: Boolean = true, saved: Long? = now, battery: Boolean = true, light: Boolean = true, running: Boolean = true, quiet: Long? = null) =
            Fault.of(access, saved, battery, light, running, quiet, now)
        assertNull(fault())
        assertNull(fault(saved = null))
        assertNull(fault(light = false, running = false))
        assertEquals(Fault.NoAccess, fault(access = false, saved = 0))
        assertEquals(Fault.Stale(2), fault(saved = now - 2 * 86_400_000L - 1, battery = false))
        assertEquals(Fault.Battery, fault(battery = false, running = false))
        assertEquals(Fault.LightStopped, fault(running = false, quiet = 1))
        assertEquals(Fault.LaptopQuiet(1), fault(quiet = 1))
    }

    @Test
    fun clockTimesRunFromNoon() {
        assertEquals(0.0, sinceNoon(LocalTime.NOON), 0.0)
        assertEquals(780.0, sinceNoon(LocalTime.of(1, 0)), 0.0)
        assertEquals(1439.0, sinceNoon(LocalTime.of(11, 59)), 0.0)
    }

    @Test
    fun aNightIsCalledByItsDayWhileThatIsClear() {
        assertEquals("Last night", nightTitle(TODAY.minusDays(1), TODAY))
        assertEquals("Friday night", nightTitle(TODAY, TODAY))
        assertEquals("Saturday night", nightTitle(TODAY.minusDays(6), TODAY))
        assertEquals("Night of 11 Dec", nightTitle(TODAY.minusDays(7), TODAY))
    }
}
