package io.github.anbu00001.nocturne.core.night

import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.mind.MoodLinks
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NightPatternsTest {
    private val monday = LocalDate.of(2026, 3, 2)

    /** Asleep from [onset] minutes after noon for [length] minutes; no times for a null length. */
    private fun night(date: LocalDate, onset: Int = 12 * 60, length: Int? = 7 * 60) = DrawnNight(date, 0, null, null, 0.8, false).let { bare ->
        if (length == null) bare else bare.copy(onsetTs = bare.ts(onset.toDouble()), wakeTs = bare.ts((onset + length).toDouble()))
    }

    @Test
    fun `recent nights are the last six weeks up to the latest one, slept only`() {
        val nights = (0L until 80).map { night(monday.plusDays(it), length = if (it % 10 == 0L) null else 420) }
        val recent = NightPatterns.recent(nights)
        assertEquals(monday.plusDays(79), recent.last().date)
        assertTrue(recent.first().date >= monday.plusDays(38) && recent.none { it.span == null })
        // 38 to 79 are 42 days, and 40, 50, 60 and 70 had no sleep.
        assertEquals(38, recent.size)
        assertEquals(emptyList(), NightPatterns.recent(listOf(night(monday, length = null))))
    }

    @Test
    fun `weekdays start on Monday and keep their nights in order`() {
        val days = NightPatterns.byWeekday((0L until 15).map { night(monday.plusDays(it)) })
        assertEquals(listOf(3, 2, 2, 2, 2, 2, 2), days.map { it.size })
        assertTrue(days.withIndex().all { (i, nights) -> nights.all { it.date.dayOfWeek == DayOfWeek.of(i + 1) } })
        assertEquals(listOf(monday, monday.plusDays(7), monday.plusDays(14)), days.first().map { it.date })
    }

    @Test
    fun `lengths fall into half hours without a hole between the shortest and the longest`() {
        val steps = NightPatterns.lengths(listOf(301, 329, 330, 480).mapIndexed { i, length -> night(monday.plusDays(i.toLong()), length = length) })
        assertEquals(listOf(300, 330, 360, 390, 420, 450, 480), steps.map { it.fromMinutes })
        assertEquals(listOf(2, 1, 0, 0, 0, 0, 1), steps.map { it.nights.size })
        assertEquals(emptyList(), NightPatterns.lengths(listOf(night(monday, length = null))))
    }

    @Test
    fun `a day is set beside the night before it, and only once there are enough of them`() {
        val nights = (0L until 40).associate { monday.plusDays(it) to night(monday.plusDays(it), length = 400 + it.toInt()) }
        fun faces(count: Int) = (1L..count).associate { monday.plusDays(it) to CheckIn(3, 4) }
        assertEquals(emptyList(), NightPatterns.daysAfter(faces(MoodLinks.MIN_DAYS - 1), nights))
        val pairs = NightPatterns.daysAfter(faces(MoodLinks.MIN_DAYS), nights)
        assertEquals(MoodLinks.MIN_DAYS, pairs.size)
        assertEquals(monday.plusDays(1), pairs.first().day)
        assertEquals(400 / 60.0, pairs.first().sleptHours, 1e-9)
        assertEquals(0, NightPatterns.paired(mapOf(monday to CheckIn(1, 1)), nights).size, "the first day has no night before it")
    }
}
