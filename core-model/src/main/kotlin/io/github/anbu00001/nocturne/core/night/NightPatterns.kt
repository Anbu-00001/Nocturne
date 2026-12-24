package io.github.anbu00001.nocturne.core.night

import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.mind.MoodLinks
import java.time.LocalDate

/** The nights and days as Patterns lays them out. Only sorted and counted: the pictures claim nothing that is not in them. */
object NightPatterns {
    const val WEEKS = 6
    const val LENGTH_STEP_MINUTES = 30

    /** Nights with times from the last [WEEKS] weeks up to the latest of them. [nights] oldest first. */
    fun recent(nights: List<DrawnNight>): List<DrawnNight> {
        val slept = nights.filter { it.span != null }
        val from = slept.lastOrNull()?.date?.minusDays(WEEKS * 7L - 1) ?: return emptyList()
        return slept.filter { it.date >= from }
    }

    /** Monday to Sunday, each with its nights, oldest first. */
    fun byWeekday(nights: List<DrawnNight>): List<List<DrawnNight>> = List(7) { day -> nights.filter { it.date.dayOfWeek.value == day + 1 } }

    /** Half-hour steps of length with the nights in each, shortest first, without a gap between the first and the last. */
    fun lengths(nights: List<DrawnNight>): List<LengthStep> {
        val steps = nights.mapNotNull { night -> night.span?.let { ((it.endInclusive - it.start) / LENGTH_STEP_MINUTES).toInt() to night } }
        if (steps.isEmpty()) return emptyList()
        return (steps.minOf { it.first }..steps.maxOf { it.first }).map { step -> LengthStep(step * LENGTH_STEP_MINUTES, steps.filter { it.first == step }.map { it.second }) }
    }

    /**
     * Each answered day beside the sleep it began with: the night before it. Empty until there are [MoodLinks.MIN_DAYS] such days,
     * the same rule that withholds the figures, because a handful of dots looks like a pattern whatever it holds.
     */
    fun daysAfter(faces: Map<LocalDate, CheckIn>, nights: Map<LocalDate, DrawnNight>): List<DayAfter> =
        paired(faces, nights).takeIf { it.size >= MoodLinks.MIN_DAYS }.orEmpty()

    fun paired(faces: Map<LocalDate, CheckIn>, nights: Map<LocalDate, DrawnNight>): List<DayAfter> = faces.entries.sortedBy { it.key }.mapNotNull { (day, checkIn) ->
        nights[day.minusDays(1)]?.span?.let { DayAfter(day, checkIn, (it.endInclusive - it.start) / 60) }
    }
}

data class LengthStep(val fromMinutes: Int, val nights: List<DrawnNight>)

data class DayAfter(val day: LocalDate, val checkIn: CheckIn, val sleptHours: Double)
