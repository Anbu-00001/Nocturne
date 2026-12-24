package io.github.anbu00001.nocturne.core.night

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * One month as a calendar shows it: weeks of seven days from Monday, null where the month has no day. A night sits on the day
 * its evening belongs to, under that day's check-in: reading down a square is reading through the day into the night.
 */
data class MonthPage(val month: YearMonth, val weeks: List<List<LocalDate?>>) {
    companion object {
        /** Newest first: this month, then every earlier month that holds a night or a check-in. */
        fun of(days: Collection<LocalDate>, today: LocalDate): List<MonthPage> =
            (days.map(YearMonth::from) + YearMonth.from(today)).distinct().sortedDescending().map(::page)

        private fun page(month: YearMonth): MonthPage {
            val first = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val weeks = ChronoUnit.WEEKS.between(first, month.atEndOfMonth()).toInt() + 1
            return MonthPage(month, List(weeks) { week -> List(7) { day -> first.plusDays(week * 7L + day).takeIf { YearMonth.from(it) == month } } })
        }
    }
}

/** The seven nights in a row that a week strip shows. */
object WeekStrip {
    const val DAYS = 7

    /**
     * Up to the latest night while [shown] is among its last seven, so the strip stays still as those are tapped; an older
     * night, picked in Month, is drawn with three nights after it.
     */
    fun dates(latest: LocalDate, shown: LocalDate): List<LocalDate> {
        val end = if (ChronoUnit.DAYS.between(shown, latest) < DAYS) latest else shown.plusDays(3)
        return List(DAYS) { end.minusDays((DAYS - 1 - it).toLong()) }
    }
}
