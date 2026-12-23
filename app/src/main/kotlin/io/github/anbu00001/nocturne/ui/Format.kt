package io.github.anbu00001.nocturne.ui

import io.github.anbu00001.nocturne.core.time.EveningWindow
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val nightFormat = DateTimeFormatter.ofPattern("EEE d MMM")
private val shortFormat = DateTimeFormatter.ofPattern("d MMM")
private val weekdayFormat = DateTimeFormatter.ofPattern("EEEE")
private val letterFormat = DateTimeFormatter.ofPattern("EEEEE")
private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM")

fun formatNight(isoDate: String): String = LocalDate.parse(isoDate).format(nightFormat)

fun shortDate(date: LocalDate): String = date.format(shortFormat)

fun dayLetter(date: LocalDate): String = date.format(letterFormat)

/** "Friday night" within the last week, "14 Nov" before that. */
fun nightTitle(date: LocalDate, today: LocalDate): String =
    if (ChronoUnit.DAYS.between(date, today) in 0..6) Brief.Night.title(date.format(weekdayFormat)) else Brief.Night.title(shortDate(date))

fun dayText(ts: Long, offsetMinutes: Int): String =
    LocalDate.ofEpochDay(Math.floorDiv(LocalClock.localMillis(ts, offsetMinutes), LocalClock.DAY_MS)).format(dayFormat)

fun clockText(ts: Long, offsetMinutes: Int): String = minuteText(LocalClock.minuteOfDay(ts, offsetMinutes))

fun minuteText(minuteOfDay: Int): String = "%02d:%02d".format(minuteOfDay / 60, minuteOfDay % 60)

fun windowText(window: EveningWindow): String = Tone.clockRange(minuteText(window.startMinute), minuteText(window.endMinute))

fun currentOffsetMinutes(now: Long = System.currentTimeMillis()): Int =
    ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(now)).totalSeconds / 60

fun confidenceLabel(confidence: Float): String = when {
    confidence < LOW_CONFIDENCE -> Tone.Sleep.CONFIDENCE_LOW
    confidence < 0.7f -> Tone.Sleep.CONFIDENCE_MEDIUM
    else -> Tone.Sleep.CONFIDENCE_HIGH
}

/** Below this an estimate is called low, and the second-best answer is offered beside it. */
const val LOW_CONFIDENCE = 0.4f

internal fun percentText(percent: Float): String = "%.0f".format(percent)
