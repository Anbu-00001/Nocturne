package io.github.anbu00001.nocturne.core.night

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal val DATE: LocalDate = LocalDate.parse("2026-12-18")

/** Wall-clock time in India in December 2026. */
internal fun at(day: Int, time: String) = LocalDateTime.parse("2026-12-${day}T$time").toInstant(ZoneOffset.ofHoursMinutes(5, 30)).toEpochMilli()

internal fun drawn(onset: Long?, wake: Long?, confidence: Double = 0.5, theirs: Boolean = false, date: LocalDate = DATE) =
    DrawnNight(date, 330, onset, wake, confidence, theirs)

class DrawnNightTest {

    @Test
    fun `a night over midnight sits where the clock says`() {
        val night = drawn(at(18, "23:00"), at(19, "07:00"))
        val axis = NightAxis.of(listOf(night))
        assertEquals(NightAxis.USUAL, axis)
        assertEquals(listOf(18, 21, 0, 3, 6, 9, 12), axis.hours.map { it.first })
        val span = assertNotNull(night.span)
        assertEquals(5f / 18, axis.fraction(span.start), 1e-4f)
        assertEquals(13f / 18, axis.fraction(span.endInclusive), 1e-4f)
        assertEquals(at(18, "23:00"), night.ts(night.minute(at(18, "23:00"))))
        assertEquals(span.start, axis.minute(axis.fraction(span.start)), 0.01)
    }

    @Test
    fun `an onset after midnight is on the same axis`() {
        val night = drawn(at(19, "01:30"), at(19, "09:00"))
        assertEquals(7.5f / 18, NightAxis.USUAL.fraction(night.span!!.start), 1e-4f)
    }

    @Test
    fun `the axis widens by whole steps to hold every sleep`() {
        val late = drawn(at(19, "05:00"), at(19, "13:10"))
        val early = drawn(at(18, "16:40"), at(19, "01:00"))
        assertEquals(NightAxis(6 * 60, 27 * 60), NightAxis.of(listOf(late)))
        val both = NightAxis.of(listOf(late, early))
        assertEquals(NightAxis(3 * 60, 27 * 60), both)
        assertEquals(listOf(15, 18, 21, 0, 3, 6, 9, 12, 15), both.hours.map { it.first })
    }

    @Test
    fun `small columns get the tightest whole hours that hold every sleep`() {
        val usual = drawn(at(18, "23:20"), at(19, "07:10"))
        assertEquals(NightAxis(9 * 60, 21 * 60), NightAxis.snug(listOf(usual)))
        assertEquals(NightAxis(8 * 60, 23 * 60), NightAxis.snug(listOf(usual, drawn(at(18, "20:30"), at(19, "10:40")))))
        assertEquals(NightAxis(9 * 60, 21 * 60), NightAxis.snug(emptyList()))
        assertEquals(NightAxis(8 * 60, 21 * 60), NightAxis.around(listOf(530.0..1000.0, 700.0..1200.0)))
    }

    @Test
    fun `less sure means looser ends and their word means settled ones`() {
        fun loose(confidence: Double, theirs: Boolean = false) = drawn(at(18, "23:00"), at(19, "07:00"), confidence, theirs).looseMinutes
        assertTrue(loose(0.1) > loose(0.6) && loose(0.6) > loose(1.0) && loose(1.0) > 0)
        assertEquals(DrawnNight.MOST_SPREAD_MINUTES / 2, loose(0.0))
        assertEquals(0.0, loose(0.1, theirs = true))
        val short = drawn(at(19, "03:00"), at(19, "03:40"), 0.0)
        assertEquals(10.0, short.looseMinutes, "the loose ends of a short night still leave half of it between them")
    }

    @Test
    fun `nights without sleep or without a verdict have nothing to draw`() {
        assertNull(drawn(null, null).span)
        assertNull(drawn(at(18, "23:00"), null).span)
        assertNull(drawn(at(19, "07:00"), at(18, "23:00")).span)
        assertEquals(0.0, drawn(null, null, 0.0).looseMinutes)
        assertEquals(NightAxis.USUAL, NightAxis.of(listOf(drawn(null, null))))
        assertEquals(NightAxis.USUAL, NightAxis.of(emptyList()))
    }

    @Test
    fun `a dragged end catches on a moment nearby and else on five minutes`() {
        val moments = listOf(400.0, 500.0)
        assertEquals(400.0, NightSnap.snap(409.0, moments))
        assertEquals(450.0, NightSnap.snap(451.2, moments))
        assertEquals(455.0, NightSnap.snap(454.0, emptyList()))
        assertEquals(410.0, NightSnap.snap(409.0, moments, catchMinutes = 5))
    }

    @Test
    fun `an end set on the clock stands and the other keeps its own time`() {
        fun clock(time: String) = time.split(':').let { (h, m) -> Math.floorMod(h.toInt() * 60 + m.toInt() - 12 * 60, 24 * 60).toDouble() }
        val night = NightEnds(clock("23:10"), clock("06:30"))
        assertEquals(NightEnds(clock("22:00"), clock("06:30")), night.asleepAt(clock("22:00")))
        assertEquals(NightEnds(clock("01:15"), clock("06:30")), night.asleepAt(clock("01:15")))
        assertEquals(NightEnds(clock("23:10"), clock("09:45")), night.awakeAt(clock("09:45")))
        // Past the next noon the wake runs on.
        assertEquals(NightEnds(clock("23:10"), 24 * 60 + 90.0), night.awakeAt(clock("13:30")))
    }

    @Test
    fun `no sleep begins after the next noon or ends later than now`() {
        val night = NightEnds(11 * 60.0, 19 * 60.0) // 23:00 to 07:00
        assertEquals(night, night.possible(now = 20 * 60.0))
        assertEquals(NightEnds(11 * 60.0, 18 * 60.0), night.possible(now = 18 * 60.0), "woken now and no later")
        assertEquals(NightEnds(10 * 60 + 40.0, 11 * 60.0), night.possible(now = 11 * 60.0), "a night no longer than this leaves its beginning behind")
        val afternoon = NightEnds(25 * 60.0, 27 * 60.0) // 13:00 to 15:00 on the day after
        assertEquals(NightEnds(24 * 60 - 5.0, 27 * 60.0), afternoon.possible(now = 40 * 60.0))
        // What the clock dial then reads is the same day it was read from.
        assertEquals(afternoon.possible(40 * 60.0).onset, afternoon.possible(40 * 60.0).asleepAt(24 * 60 - 5.0).onset, 0.0)
    }

    @Test
    fun `an end set beyond the other moves it instead of making a night of a day`() {
        val late = NightEnds(15 * 60.0, 23 * 60.0) // 03:00 to 11:00
        // Awake at 02:30, before the onset it had: the onset gives way.
        val woken = late.awakeAt(14 * 60 + 30.0)
        assertEquals(NightEnds(14 * 60 + 10.0, 14 * 60 + 30.0), woken)
        // Then asleep at 22:00, and the wake just set is kept.
        assertEquals(NightEnds(10 * 60.0, 14 * 60 + 30.0), woken.asleepAt(10 * 60.0))
        assertEquals(NightEnds(23 * 60 + 5.0, 23 * 60 + 25.0), late.asleepAt(23 * 60 + 5.0))
        // Whatever is set in whatever order, a night lasts from twenty minutes to eighteen hours and the end just set is on its time.
        for (onset in 0 until 1440 step 95) for (length in listOf(20, 21, 300, 480, 1079, 1080)) {
            val start = NightEnds(onset.toDouble(), (onset + length).toDouble())
            for (at in 0 until 1440 step 7) {
                val asleep = start.asleepAt(at.toDouble())
                val awake = start.awakeAt(at.toDouble())
                assertEquals(at.toDouble(), asleep.onset)
                assertEquals(at, Math.floorMod(awake.wake.toInt(), 1440))
                for (ends in listOf(asleep, awake)) {
                    assertTrue(ends.wake - ends.onset in 20.0..1080.0, "$start at $at gives $ends")
                    assertTrue(ends.onset in 0.0..1440.0 + 1440, "$start at $at gives $ends")
                }
            }
        }
    }

    @Test
    fun `month figures use the middle half of the starts and of the ends`() {
        val nights = (0 until 8).map { i ->
            val onset = at(18, "22:00") + i * 20 * 60_000L
            drawn(onset, onset + 7 * 3_600_000L)
        }
        val figures = assertNotNull(MonthFigures.of(nights))
        assertEquals(420.0, figures.usualSleepMinutes)
        assertEquals(22 * 60 + 40, figures.onsetFrom)
        assertEquals(23 * 60 + 50, figures.onsetTo)
        assertEquals(5 * 60 + 40, figures.wakeFrom)
        assertEquals(6 * 60 + 50, figures.wakeTo)
        assertEquals(8, figures.nights)
        assertNull(MonthFigures.of(nights.take(6)))
    }
}
