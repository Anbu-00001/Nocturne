package io.github.anbu00001.nocturne.ui

import io.github.anbu00001.nocturne.core.ribbon.RibbonNight
import io.github.anbu00001.nocturne.core.sleep.SleepSource
import io.github.anbu00001.nocturne.data.NightEntity
import io.github.anbu00001.nocturne.data.SleepReportEntity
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

    private fun state(at: String, rows: List<NightEntity> = nights, reports: List<SleepReportEntity> = emptyList(), picked: LocalDate? = null, answers: Map<LocalDate, Boolean> = emptyMap()) =
        NightState.of(rows, reports.associateBy { it.dateOfNight }, ist(at), 330, picked, answers)

    @Test
    fun theMorningShowsLastNightAndTheSixBefore() {
        val morning = state("2026-12-18T10:30")
        assertFalse(morning.evening)
        assertEquals(LocalDate.parse("2026-12-17"), morning.night!!.ribbon.date)
        assertEquals((16 downTo 11).toList(), morning.others.map { it.date.dayOfMonth })
        assertTrue(morning.night!!.canConfirm)
        assertFalse(morning.night!!.canUndo)
    }

    @Test
    fun theEveningAsksUntilANightIsPicked() {
        val evening = state("2026-12-18T22:00")
        assertTrue(evening.windowOpen && evening.evening)
        assertEquals((17 downTo 11).toList(), evening.others.map { it.date.dayOfMonth })
        val picked = state("2026-12-18T22:00", picked = LocalDate.parse("2026-12-15"))
        assertTrue(picked.windowOpen && !picked.evening && picked.picked)
        assertEquals(15, picked.night!!.ribbon.date.dayOfMonth)
        assertEquals(listOf(17, 16, 14, 13, 12, 11), picked.others.map { it.date.dayOfMonth })
    }

    @Test
    fun wakingBeforeTheUsualTimeShowsTheNightOnceItHasTimes() {
        assertTrue(state("2026-12-19T06:30").evening)
        assertFalse(state("2026-12-19T06:30", nights + entity("2026-12-18")).evening)
    }

    @Test
    fun anOldNightBringsItsOwnWeek() {
        val old = state("2026-12-18T10:30", rows = (1..17).map { entity("2026-12-%02d".format(it)) }, picked = LocalDate.parse("2026-12-05"))
        assertEquals(listOf(4, 3, 2, 1), old.others.map { it.date.dayOfMonth })
    }

    @Test
    fun aTapShowsBeforeTheDatabaseHasIt() {
        val date = LocalDate.parse("2026-12-17")
        val tapped = state("2026-12-18T10:30", answers = mapOf(date to true)).night!!
        assertTrue(tapped.ribbon.theirs && tapped.canUndo && !tapped.canConfirm)
        val confirmed = nights.dropLast(1) + entity("2026-12-17").copy(source = SleepSource.USER_REPORTED, confidence = 1f)
        val report = SleepReportEntity("2026-12-17", 1, 2, 330, 0, confirmed = true)
        assertTrue(state("2026-12-18T10:30", confirmed, listOf(report)).night!!.canUndo)
        val undone = state("2026-12-18T10:30", confirmed, listOf(report), answers = mapOf(date to false)).night!!
        assertTrue(!undone.ribbon.theirs && undone.canConfirm && !undone.canUndo)
    }

    @Test
    fun aRestoredAnswerCannotBeUndoneOnlyFixed() {
        val restored = entity("2026-12-17").copy(source = SleepSource.USER_REPORTED, confidence = 1f)
        val night = state("2026-12-18T10:30", listOf(restored)).night!!
        assertTrue(!night.canConfirm && !night.canUndo && night.ribbon.theirs)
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
        assertTrue(empty.loaded && empty.others.isEmpty())
        assertNull(empty.night)
        // Tonight's row exists from its first session, long before it has times.
        val pending = entity("2026-12-18").copy(estimatedSleepOnset = null, estimatedWakeTime = null)
        assertNull(state("2026-12-18T21:30", listOf(pending)).night)
    }

    @Test
    fun monthKeepsShortGapsToScaleAndClosesLongOnes() {
        fun night(date: String) = RibbonNight(LocalDate.parse(date), 330, null, null, 0.5, false)
        val rows = MonthRow.of(listOf("2026-11-20", "2026-11-21", "2026-12-12", "2026-12-14").map(::night))
        val kinds = rows.map { it::class.simpleName }
        assertEquals(listOf("Title", "Night", "Missing", "Night", "Hole", "Title", "Night", "Night"), kinds)
        assertEquals(LocalDate.parse("2026-12-14"), (rows[1] as MonthRow.Night).ribbon.date)
        assertTrue((rows[1] as MonthRow.Night).showDate)
        assertEquals(emptyList<MonthRow>(), MonthRow.of(emptyList()))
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
}
