package io.github.anbu00001.nocturne.ui

import io.github.anbu00001.nocturne.core.ribbon.RibbonNight
import io.github.anbu00001.nocturne.core.sleep.SleepSource
import io.github.anbu00001.nocturne.data.NightEntity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Made-up nights for tests that draw. */
fun ist(time: String): Long = LocalDateTime.parse(time).toInstant(ZoneOffset.ofHoursMinutes(5, 30)).toEpochMilli()

/** 23:10 to 06:30, estimated, with an evening window of 20:10 to 08:00. */
fun entity(date: String, onset: String = "23:10", wake: String = "06:30") = NightEntity(
    dateOfNight = date,
    estimatedSleepOnset = ist("${LocalDate.parse(date).plusDays(if (onset < "12:00") 1 else 0)}T$onset"),
    estimatedWakeTime = ist("${LocalDate.parse(date).plusDays(1)}T$wake"),
    confidence = 0.55f, source = SleepSource.INFERRED, eveningScreenMinutes = 0, postOnsetInterruptions = 0, modelledSuppressionPct = null,
    suppressionLowPct = null, suppressionHighPct = null, modelledPhaseShiftMin = null, melanopicDoseLuxHours = null, utcOffsetMinutes = 330,
    eveningWindowStartMinute = 20 * 60 + 10, eveningWindowEndMinute = 8 * 60,
)

fun ribbon(date: String, onset: String = "23:10", wake: String = "06:30", confidence: Double = 0.55, theirs: Boolean = false, use: List<LongRange> = emptyList()): RibbonNight =
    entity(date, onset, wake).let { RibbonNight(LocalDate.parse(date), 330, it.estimatedSleepOnset, it.estimatedWakeTime, confidence, theirs, use) }

private val STARTS = listOf("23:40", "00:35", "22:25", "21:55", "23:10", "22:35", "00:50", "01:30", "02:10", "23:20")
private val ENDS = listOf("07:55", "09:30", "05:20", "05:10", "06:30", "05:25", "08:40", "09:50", "10:20", "06:10")

/** A month and a half of nights that drift, some answered, one without sleep, with a three-week hole like the reinstall's. */
fun sampleMonth(): List<RibbonNight> {
    val dates = generateSequence(LocalDate.parse("2026-10-20")) { it.plusDays(1) }.takeWhile { it <= LocalDate.parse("2026-12-17") }
        .filter { it <= LocalDate.parse("2026-11-21") || it >= LocalDate.parse("2026-12-10") }
    return dates.mapIndexed { i, date ->
        ribbon(date.toString(), STARTS[i % 10], ENDS[i % 10], confidence = 0.15 + (i * 7 % 10) / 12.0, theirs = i % 3 == 0)
            .let { if (i == 47) it.copy(onsetTs = null, wakeTs = null, theirs = true) else it }
    }.toList()
}
