package io.github.anbu00001.nocturne.core.ribbon

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NightRibbonTest {
    private val date = LocalDate.parse("2026-12-18")
    private fun ist(day: Int, time: String) =
        LocalDateTime.parse("2026-12-${day}T$time").toInstant(ZoneOffset.ofHoursMinutes(5, 30)).toEpochMilli()

    private fun night(onset: Long?, wake: Long?, confidence: Double = 0.5, theirs: Boolean = false, use: List<LongRange> = emptyList()) =
        RibbonNight(date, 330, onset, wake, confidence, theirs, use)

    @Test
    fun `a night over midnight sits where the clock says`() {
        val n = night(ist(18, "23:00"), ist(19, "07:00"), theirs = true)
        val axis = RibbonAxis.of(listOf(n))
        assertEquals(RibbonAxis.USUAL, axis)
        assertEquals(listOf(18, 21, 0, 3, 6, 9, 12), axis.hours.map { it.first })
        val shape = assertNotNull(RibbonShape.of(n, axis))
        assertEquals(5f / 18, shape.start, 1e-4f)
        assertEquals(13f / 18, shape.end, 1e-4f)
        assertEquals(0f, shape.blur)
        assertEquals(ist(18, "23:00"), n.ts(n.minute(ist(18, "23:00"))))
    }

    @Test
    fun `an onset after midnight is on the same axis`() {
        val n = night(ist(19, "01:30"), ist(19, "09:00"))
        assertEquals(7.5f / 18, RibbonShape.of(n, RibbonAxis.USUAL)!!.start, 1e-4f)
    }

    @Test
    fun `the axis widens by whole steps to hold every sleep`() {
        val late = night(ist(19, "05:00"), ist(19, "13:10"))
        val early = night(ist(18, "16:40"), ist(19, "01:00"))
        assertEquals(RibbonAxis(6 * 60, 27 * 60), RibbonAxis.of(listOf(late)))
        val both = RibbonAxis.of(listOf(late, early))
        assertEquals(RibbonAxis(3 * 60, 27 * 60), both)
        assertEquals(listOf(15, 18, 21, 0, 3, 6, 9, 12, 15), both.hours.map { it.first })
    }

    @Test
    fun `less sure means wider edges and their word means crisp`() {
        fun blur(confidence: Double, theirs: Boolean = false) =
            RibbonShape.of(night(ist(18, "23:00"), ist(19, "07:00"), confidence, theirs), RibbonAxis.USUAL)!!.blur
        assertTrue(blur(0.1) > blur(0.6) && blur(0.6) > blur(1.0) && blur(1.0) > 0f)
        assertEquals(0f, blur(0.1, theirs = true))
        val short = RibbonShape.of(night(ist(19, "03:00"), ist(19, "03:40"), 0.0), RibbonAxis.USUAL)!!
        assertTrue(short.blur <= (short.end - short.start) / 2 + 1e-6f)
    }

    @Test
    fun `nights without sleep or without a verdict draw nothing`() {
        assertNull(RibbonShape.of(night(null, null), RibbonAxis.USUAL))
        assertNull(RibbonShape.of(night(ist(18, "23:00"), null), RibbonAxis.USUAL))
        assertEquals(RibbonAxis.USUAL, RibbonAxis.of(listOf(night(null, null))))
        assertEquals(RibbonAxis.USUAL, RibbonAxis.of(emptyList()))
    }

    @Test
    fun `phone use is marked only inside the sleep`() {
        val use = listOf(
            ist(18, "22:00")..ist(18, "22:30"),
            ist(18, "22:50")..ist(18, "23:10"),
            ist(19, "03:00")..ist(19, "03:05"),
            ist(19, "08:00")..ist(19, "08:10"),
        )
        val shape = RibbonShape.of(night(ist(18, "23:00"), ist(19, "07:00"), use = use), RibbonAxis.USUAL)!!
        assertEquals(2, shape.marks.size)
        assertEquals(shape.start, shape.marks[0].start)
        assertEquals(9f / 18, shape.marks[1].start, 1e-4f)
    }

    @Test
    fun `a dragged edge catches on phone use nearby and else on five minutes`() {
        val moments = listOf(400.0, 500.0)
        assertEquals(400.0, RibbonSnap.snap(409.0, moments))
        assertEquals(450.0, RibbonSnap.snap(451.2, moments))
        assertEquals(455.0, RibbonSnap.snap(454.0, emptyList()))
    }

    @Test
    fun `month figures use the middle half of the onsets`() {
        val nights = (0 until 8).map { i ->
            val onset = ist(18, "22:00") + i * 20 * 60_000L
            night(onset, onset + 7 * 3_600_000L)
        }
        val figures = assertNotNull(MonthFigures.of(nights))
        assertEquals(420.0, figures.usualSleepMinutes)
        assertEquals(22 * 60 + 40, figures.onsetFrom)
        assertEquals(23 * 60 + 50, figures.onsetTo)
        assertNull(MonthFigures.of(nights.take(6)))
    }
}
