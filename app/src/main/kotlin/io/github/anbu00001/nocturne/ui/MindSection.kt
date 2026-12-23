package io.github.anbu00001.nocturne.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.core.mind.AlarmGroup
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.mind.MoodLinks
import io.github.anbu00001.nocturne.core.sleep.BedtimeAlarmSummary
import io.github.anbu00001.nocturne.data.BedtimeAlarms
import io.github.anbu00001.nocturne.data.CheckIns
import io.github.anbu00001.nocturne.data.MindHistory
import io.github.anbu00001.nocturne.tone.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Details: the shape of nights and days in figures. Research and limits, once shown under each, are behind the info tap. */
@Composable
fun RhythmSection(app: NocturneApp, key: Any?) {
    var report by remember { mutableStateOf<MindHistory.Report?>(null) }
    var alarms by remember { mutableStateOf<BedtimeAlarmSummary?>(null) }
    LaunchedEffect(key) {
        val now = System.currentTimeMillis()
        report = withContext(Dispatchers.IO) { MindHistory(app.database).report(now, currentOffsetMinutes()) }
        alarms = withContext(Dispatchers.IO) {
            val from = CheckIn.dayOf(now, currentOffsetMinutes()).minusDays(ALARM_SPAN_NIGHTS)
            BedtimeAlarms(app.database).summary(app.deviceProfile.classifierConfig(false).alarmPackages.toList(), from)
        }
    }
    val current = report ?: return
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val rhythm = MindText.lines(current) + MindText.alarms(alarms)
    val links = MindText.links(current)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle(Tone.Mind.SECTION, notes(rhythm))
        for (line in rhythm.filter { !it.note }) Text(line.text)
        SectionTitle(Tone.Mind.LINKS_TITLE, notes(links))
        // Nothing but a note means there is nothing to show yet, and then the note says why.
        if (links.all { it.note }) links.forEach { Text(it.text, color = muted) } else links.filter { !it.note }.forEach { Text(it.text) }
    }
}

private fun notes(lines: List<MindText.Line>): String? = lines.filter { it.note }.joinToString("\n\n") { it.text }.ifEmpty { null }

/** The Rhythm section in sentences; the debug receiver prints the same lines, so they can be read without the screen. */
object MindText {
    /** [note] marks a research or limits line, kept behind the section's info tap. */
    data class Line(val text: String, val note: Boolean = false)

    /** Social jetlag from which the research line is shown: the comparison the cited study made. */
    private const val JETLAG_RESEARCH_FROM_MINUTES = 120.0

    fun lines(report: MindHistory.Report): List<Line> = buildList {
        report.jumps?.let { add(Line(Tone.Mind.jumps(it.pairs, span(it.medianJumpMinutes), it.overTwoHours))) }
        report.socialJetlagMinutes?.let { jetlag ->
            add(Line(Tone.Mind.jetlag(span(jetlag))))
            if (jetlag >= JETLAG_RESEARCH_FROM_MINUTES) add(Line(Tone.Mind.JETLAG_RESEARCH, note = true))
        }
        report.alarmsEarlyWeek?.let { add(Line(Tone.Mind.alarmsEarly(it.mornings, it.nights, count(it.medianAlarms), span(it.medianSpanMinutes)))) }
        val other: AlarmGroup? = report.alarmsOther
        if (other != null) add(Line(Tone.Mind.alarmsOther(other.mornings, other.nights, count(other.medianAlarms), span(other.medianSpanMinutes))))
        if (report.musicMorning + report.musicAfternoon + report.musicEvening > 0) {
            add(Line(Tone.Mind.musicWhen(span(report.musicMorning.toDouble()), span(report.musicAfternoon.toDouble()), span(report.musicEvening.toDouble()))))
            add(Line(Tone.Mind.MUSIC_RESEARCH, note = true))
        }
        val week = report.pickupsWeek
        val before = report.pickupsBefore
        if (week != null && before != null) {
            add(Line(Tone.Mind.pickups(count(week), count(before))))
            add(Line(Tone.Mind.PICKUPS_NOTE, note = true))
        }
    }

    /** Alarms set for the night beside the screen-inactivity onsets; nothing until one has been seen. */
    fun alarms(summary: BedtimeAlarmSummary?): List<Line> = buildList {
        if (summary == null || summary.withAlarm == 0) return@buildList
        add(Line(Tone.Mind.alarmsSet(summary.withAlarm, summary.nights, summary.together)))
        summary.medianLaterMinutes?.let { add(Line(Tone.Mind.alarmsSetLater(span(it)))) }
        add(Line(Tone.Mind.ALARMS_SET_NOTE, note = true))
    }

    fun links(report: MindHistory.Report): List<Line> = buildList {
        val entries = report.checkIns
        if (entries.isNotEmpty()) {
            add(Line(Tone.Mind.checkIns(entries.size, count(median(entries.map { it.checkIn.pleasant.toDouble() })), count(median(entries.map { it.checkIn.energy.toDouble() })))))
        }
        val links = report.links
        if (links.withheld) {
            add(Line(Tone.Mind.linksWithheld(links.days, MoodLinks.MIN_DAYS), note = true))
            return@buildList
        }
        links.sleepEnergy?.let { add(Line(Tone.Mind.linkSleepEnergy(signed(it.slope), signed(it.low), signed(it.high), it.pairs))) }
        links.sleepPleasant?.let { add(Line(Tone.Mind.linkSleepPleasant(signed(it.slope), signed(it.low), signed(it.high), it.pairs))) }
        links.musicPleasant?.let { add(Line(Tone.Mind.linkMusicPleasant(signed(it.slope), signed(it.low), signed(it.high), it.pairs))) }
        add(Line(Tone.Mind.LINKS_NOTE, note = true))
    }

    private fun span(minutes: Double): String = Tone.duration((minutes * 60_000).toLong())

    /** Whole numbers stay whole; a median between two counts keeps its half. */
    private fun count(value: Double): String = if (value == value.roundToInt().toDouble()) value.roundToInt().toString() else "%.1f".format(value)

    private fun signed(value: Double): String = "%+.1f".format(value)

    private fun median(values: List<Double>): Double {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }
}

/** Nights the Rhythm section's alarm line covers, the same span as its other lines. */
private const val ALARM_SPAN_NIGHTS = 35L
