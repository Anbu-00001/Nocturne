package io.github.anbu00001.nocturne.core.night

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CalendarTest {
    private fun day(text: String) = LocalDate.parse(text)

    @Test
    fun `months run newest first and only those that hold something`() {
        val pages = MonthPage.of(listOf(day("2026-10-02"), day("2026-12-18"), day("2026-12-19")), today = day("2026-12-23"))
        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 10)), pages.map { it.month })
        assertEquals(listOf(YearMonth.of(2026, 12)), MonthPage.of(emptyList(), day("2026-12-23")).map { it.month }, "this month is always there")
    }

    @Test
    fun `weeks run from Monday and hold every day of the month once`() {
        for (month in listOf("2026-02", "2026-11", "2026-12", "2027-02", "2028-02").map(YearMonth::parse)) {
            val page = MonthPage.of(emptyList(), month.atDay(5)).single()
            assertTrue(page.weeks.all { it.size == 7 })
            assertEquals((1..month.lengthOfMonth()).map(month::atDay), page.weeks.flatten().filterNotNull())
            assertTrue(page.weeks.all { week -> week.any { it != null } }, "no empty week in $month")
            page.weeks.forEach { week -> week.forEachIndexed { i, date -> if (date != null) assertEquals(DayOfWeek.of(i + 1), date.dayOfWeek) } }
        }
    }

    @Test
    fun `the week strip stays still while its own nights are tapped`() {
        val latest = day("2026-12-22")
        val strip = WeekStrip.dates(latest, latest)
        assertEquals((16..22).map { day("2026-12-$it") }, strip)
        strip.forEach { assertEquals(strip, WeekStrip.dates(latest, it)) }
        assertEquals((8..14).map { day("2026-12-%02d".format(it)) }, WeekStrip.dates(latest, day("2026-12-11")), "an older night has nights on both sides")
        assertEquals(day("2026-12-18"), WeekStrip.dates(latest, day("2026-12-15")).last())
    }
}
