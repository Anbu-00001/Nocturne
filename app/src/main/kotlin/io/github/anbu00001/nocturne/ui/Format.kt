package io.github.anbu00001.nocturne.ui

import io.github.anbu00001.nocturne.core.light.Band
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.MonthFigures
import io.github.anbu00001.nocturne.core.night.NightCue
import io.github.anbu00001.nocturne.core.time.EveningWindow
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

private val nightFormat = DateTimeFormatter.ofPattern("EEE d MMM")
private val shortFormat = DateTimeFormatter.ofPattern("d MMM")
private val weekdayFormat = DateTimeFormatter.ofPattern("EEEE")
private val letterFormat = DateTimeFormatter.ofPattern("EEEEE")
private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM")
private val monthFormat = DateTimeFormatter.ofPattern("MMMM")

fun formatNight(isoDate: String): String = LocalDate.parse(isoDate).format(nightFormat)

fun shortDate(date: LocalDate): String = date.format(shortFormat)

fun dayLetter(date: LocalDate): String = date.format(letterFormat)

fun monthName(month: YearMonth): String = month.format(monthFormat)

/** "Last night", "Friday night" within the last week, "Night of 14 Nov" before that. */
fun nightTitle(date: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(date, today)) {
    1L -> Brief.Nav.LAST_NIGHT
    in 0L..6L -> Brief.Night.title(date.format(weekdayFormat))
    else -> Brief.Night.titleOf(shortDate(date))
}

fun nightTitle(state: NightState): String = state.night?.let { nightTitle(it.drawn.date, state.today) } ?: Brief.Nav.LAST_NIGHT

/** "7h 20m", or that there was no sleep, or that none was found where nobody has said so yet. */
fun lengthText(night: DrawnNight): String {
    val onset = night.onsetTs
    val wake = night.wakeTs
    return if (onset == null || wake == null) sleeplessText(night) else Tone.duration(wake - onset)
}

private fun sleeplessText(night: DrawnNight): String = if (night.theirs) Brief.Night.NO_SLEEP else Brief.Night.NONE_FOUND

/** "23:10 – 06:30", or nothing for a night without sleep. */
fun rangeText(night: DrawnNight): String {
    val onset = night.onsetTs ?: return ""
    val wake = night.wakeTs ?: return ""
    return Brief.range(clockText(onset, night.offsetMinutes), clockText(wake, night.offsetMinutes))
}

/** What a screen reader says for a drawn night: how long, its times, and whose word they are. */
fun spokenNight(night: DrawnNight): String {
    val onset = night.onsetTs ?: return sleeplessText(night)
    val wake = night.wakeTs ?: return sleeplessText(night)
    return Tone.Sleep.spoken(Tone.spokenDuration(wake - onset), clockText(onset, night.offsetMinutes), clockText(wake, night.offsetMinutes), night.theirs)
}

/** The usual length, and the hours half of the nights began and ended in. */
fun spokenFigures(figures: MonthFigures): String = Tone.Month.half(
    figures.nights, Tone.spokenDuration((figures.usualSleepMinutes * LocalClock.MINUTE_MS).toLong()),
    minuteText(figures.onsetFrom), minuteText(figures.onsetTo), minuteText(figures.wakeFrom), minuteText(figures.wakeTo),
)

/** Each of [days] that was answered, as it was. */
fun spokenFaces(days: List<LocalDate>, faces: Map<LocalDate, CheckIn>): String =
    days.mapNotNull { day -> faces[day]?.let { "${day.format(nightFormat)}: ${Tone.Mind.day(it.pleasant, it.energy, it.tension)}" } }.joinToString(". ").ifEmpty { Brief.Night.NOTHING }

fun cueText(cue: NightCue, labels: (String) -> String): String = Brief.Story.cue(cue.kind, cue.count, cue.packageName?.let(labels))

fun cueSpoken(cue: NightCue, offsetMinutes: Int, labels: (String) -> String): String = "${cueText(cue, labels)}, ${clockText(cue.ts, offsetMinutes)}"

/** The modelled range in whole lux: "4 to 12", "Up to 6". */
fun luxText(band: Band): String {
    val low = band.low.roundToInt()
    val high = maxOf(band.high.roundToInt(), 1)
    return if (low < 1 || low == high) Tone.Light.upTo(high.toString()) else Tone.Light.between(low.toString(), high.toString())
}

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

/** "14", "2.5" */
internal fun plain(value: Double): String = if (value % 1.0 == 0.0) value.toInt().toString() else "%.1f".format(value)
