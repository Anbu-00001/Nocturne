package io.github.anbu00001.nocturne.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.core.glance.WakeTrigger
import io.github.anbu00001.nocturne.core.sleep.BedtimeAlarm
import io.github.anbu00001.nocturne.core.sleep.SleepSource
import io.github.anbu00001.nocturne.core.time.EveningWindow
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.BedtimeAlarms
import io.github.anbu00001.nocturne.data.LaptopSpanEntity
import io.github.anbu00001.nocturne.data.NightEntity
import io.github.anbu00001.nocturne.data.NightTotals
import io.github.anbu00001.nocturne.data.RibbonNights
import io.github.anbu00001.nocturne.data.SessionEntity
import io.github.anbu00001.nocturne.tone.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class NightDetailsState(
    val sessions: List<SessionEntity> = emptyList(),
    val totals: NightTotals? = null,
    val night: NightEntity? = null,
    /** Phase 4: laptop use sent from the laptop, noon to noon. */
    val laptop: List<LaptopSpanEntity> = emptyList(),
    val glanceMedian: Double? = null,
    val priorNights: Int = 0,
)

private const val MEDIAN_NIGHTS = 28
private const val MIN_NIGHTS_FOR_MEDIAN = 7

private fun nightDetails(app: NocturneApp, nightDate: String): Flow<NightDetailsState> {
    // Noon to noon at the offset in force now; laptop spans only mark the timeline, so a zone change is harmless.
    val noon = LocalDate.parse(nightDate).toEpochDay() * LocalClock.DAY_MS + LocalClock.NIGHT_BOUNDARY_HOUR * LocalClock.HOUR_MS -
        currentOffsetMinutes() * LocalClock.MINUTE_MS
    return combine(
        app.database.sessions().observeNight(nightDate),
        app.database.sessions().observeNightTotals(),
        app.database.sleep().observeNight(nightDate),
        app.database.laptop().observeOverlapping(noon, noon + LocalClock.DAY_MS),
    ) { sessions, totals, night, laptop ->
        val prior = totals.filter { it.nightDate < nightDate }.takeLast(MEDIAN_NIGHTS)
        NightDetailsState(
            sessions = sessions,
            totals = totals.firstOrNull { it.nightDate == nightDate },
            night = night,
            laptop = laptop,
            glanceMedian = prior.takeIf { it.size >= MIN_NIGHTS_FOR_MEDIAN }?.map { it.glances }?.median(),
            priorNights = prior.size,
        )
    }
}

private fun List<Int>.median(): Double {
    val s = sorted()
    return if (s.size % 2 == 1) s[s.size / 2].toDouble() else (s[s.size / 2 - 1] + s[s.size / 2]) / 2.0
}

/** Behind a night's ribbon: what the estimate rests on, the screen's part of the evening, and every session. */
@Composable
fun NightDetailsScreen(app: NocturneApp, nightDate: String) {
    val state by remember(nightDate) { nightDetails(app, nightDate) }.collectAsStateWithLifecycle(null)
    val loaded = state ?: return
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val night = loaded.night
    val window = night?.let { EveningWindow(it.eveningWindowStartMinute, it.eveningWindowEndMinute) } ?: EveningWindow.PROVISIONAL
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SleepBasis(night) }
        val totals = loaded.totals
        if (totals == null) {
            item { Text(if (night?.estimatedSleepOnset == null) Tone.LastNight.EMPTY else Tone.LastNight.RESTORED, color = muted) }
            return@LazyColumn
        }
        item { NightTimeline(nightDate, loaded.sessions, loaded.laptop, night, window, Modifier.fillMaxWidth().height(140.dp)) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionTitle(
                    Tone.LastNight.SCREEN,
                    Tone.LastNight.LEGEND + "\n\n" +
                        if (night != null && night.windowPersonalised) Tone.LastNight.windowPersonal(night.windowNights) else Tone.LastNight.WINDOW_PROVISIONAL,
                )
                Text(Tone.LastNight.glances(totals.glances, totals.lockScreenGlances))
                Text(loaded.glanceMedian?.let { Tone.LastNight.glanceMedian(formatNumber(it), loaded.priorNights) } ?: Tone.LastNight.MEDIAN_PENDING, color = muted)
                Text(Tone.LastNight.screenTime(Tone.duration(totals.eveningScreenMs), windowText(window)))
                BedtimeAlarmLines(app, nightDate, night?.utcOffsetMinutes ?: currentOffsetMinutes(), night?.estimatedSleepOnset?.takeIf { !night.noSleep })
                NightMusicLines(app, night)
            }
        }
        val suppression = night?.modelledSuppressionPct
        if (night != null && suppression != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionTitle(Tone.Light.SECTION, listOfNotNull(Tone.Light.MODELLED_NOTE, Tone.Light.DURATION_CLAMPED.takeIf { night.suppressionDurationClamped }).joinToString("\n\n"))
                    Text(
                        Tone.Light.nightSuppression(
                            percentText(suppression),
                            percentText(night.suppressionLowPct ?: suppression),
                            percentText(night.suppressionHighPct ?: suppression),
                        ),
                    )
                    Text(Tone.Light.coverage(night.lightMeasuredMinutes, night.lightScreenMinutes), color = muted)
                    if (night.lightLaptopMinutes > 0) Text(Tone.Laptop.eveningMinutes(night.lightLaptopMinutes), color = muted)
                    if (night.lightLaptopGapMinutes > 0) Text(Tone.Laptop.eveningGap(night.lightLaptopGapMinutes), color = muted)
                }
            }
        }
        item { SectionTitle(Tone.LastNight.sessions(totals.sessions)) }
        items(loaded.sessions, key = { it.startTs }) { session -> SessionRow(session, app.labels) }
    }
}

/** What the night's times rest on: the user's word, or how sure the estimate is and what it was read from. */
@Composable
private fun SleepBasis(night: NightEntity?) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (night == null || !RibbonNights.hasVerdict(night)) {
            Text(Tone.Sleep.NONE, color = muted)
            return@Column
        }
        Text(spokenNight(RibbonNights.bare(night)), style = MaterialTheme.typography.titleMedium)
        if (night.source != SleepSource.USER_REPORTED) {
            Text(if (night.noSleep) Tone.Sleep.NO_SLEEP_BASIS else Tone.Sleep.BASIS, color = muted)
        }
        if (!night.noSleep) Text(Tone.Sleep.interruptions(night.postOnsetInterruptions), color = muted)
    }
}

@Composable
private fun SessionRow(s: SessionEntity, labels: AppLabels) {
    val line = Tone.LastNight.sessionLine(
        time = clockText(s.startTs, s.utcOffsetMinutes),
        kind = Tone.kindLabel(s.kind),
        duration = Tone.duration(s.endTs - s.startTs),
        app = s.dominantPackage?.takeIf { s.appCount > 0 }?.let(labels::of),
        trigger = triggerLabel(s.trigger),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(kindColor(s.kind), CircleShape))
        Spacer(Modifier.size(10.dp))
        Text(line, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Noon on the night's date to noon the next day, the same boundary sessions are grouped into nights by,
 * so nothing is clamped. Positions use the local time captured with each session.
 */
@Composable
private fun NightTimeline(
    nightDate: String,
    sessions: List<SessionEntity>,
    laptop: List<LaptopSpanEntity>,
    night: NightEntity?,
    window: EveningWindow,
    modifier: Modifier,
) {
    val measurer = rememberTextMeasurer()
    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val boundaryHour = LocalClock.NIGHT_BOUNDARY_HOUR
    val startLocal = LocalDate.parse(nightDate).toEpochDay() * LocalClock.DAY_MS + boundaryHour * LocalClock.HOUR_MS
    val spanMs = LocalClock.DAY_MS
    fun sinceBoundary(minuteOfDay: Int) =
        Math.floorMod(minuteOfDay - boundaryHour * 60, LocalClock.MINUTES_PER_DAY) * LocalClock.MINUTE_MS

    Canvas(modifier) {
        fun x(localMs: Long) = ((localMs - startLocal).toFloat() / spanMs).coerceIn(0f, 1f) * size.width
        val tickBottom = 18.dp.toPx()
        val barTop = 26.dp.toPx()
        val barBottom = size.height - 38.dp.toPx()

        val windowStart = x(startLocal + sinceBoundary(window.startMinute))
        val windowEnd = x(startLocal + sinceBoundary(window.endMinute))
        drawRect(colors.surfaceVariant, Offset(windowStart, barTop), Size(windowEnd - windowStart, barBottom - barTop))

        for (h in 0..24 step 3) {
            val px = x(startLocal + h * LocalClock.HOUR_MS)
            drawLine(colors.outlineVariant, Offset(px, barTop), Offset(px, barBottom), strokeWidth = 1f)
            val layout = measurer.measure("%02d".format((boundaryHour + h) % 24), labelStyle)
            val left = (px - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
            drawText(layout, topLeft = Offset(left, size.height - layout.size.height))
        }

        val minWidth = 1.5.dp.toPx()
        for (s in sessions) {
            val a = x(s.startTs + s.utcOffsetMinutes * LocalClock.MINUTE_MS)
            val b = x(s.endTs + s.utcOffsetMinutes * LocalClock.MINUTE_MS)
            drawRect(kindColor(s.kind), Offset(a, barTop), Size(maxOf(b - a, minWidth), barBottom - barTop))
            if (s.countsAsGlance) {
                drawLine(colors.primary, Offset(a, 0f), Offset(a, tickBottom), strokeWidth = minWidth)
            }
        }

        val lineHeight = 4.dp.toPx()
        val onset = night?.estimatedSleepOnset
        val wake = night?.estimatedWakeTime
        if (night != null && onset != null && wake != null) {
            val shift = night.utcOffsetMinutes * LocalClock.MINUTE_MS
            val a = x(onset + shift)
            val b = x(wake + shift)
            drawRoundRect(
                colors.secondary,
                Offset(a, barBottom + 5.dp.toPx()),
                Size(maxOf(b - a, minWidth), lineHeight),
                CornerRadius(lineHeight / 2),
            )
        }

        val laptopShift = (night?.utcOffsetMinutes ?: sessions.firstOrNull()?.utcOffsetMinutes ?: currentOffsetMinutes()) * LocalClock.MINUTE_MS
        for (span in laptop) {
            val a = x(span.startTs + laptopShift)
            val b = x(span.endTs + laptopShift)
            drawRoundRect(
                colors.tertiary,
                Offset(a, barBottom + 13.dp.toPx()),
                Size(maxOf(b - a, minWidth), lineHeight),
                CornerRadius(lineHeight / 2),
            )
        }
    }
}

/** An alarm set for the night, and where the screen-inactivity onset fell against it. Nothing when there was none. */
@Composable
private fun BedtimeAlarmLines(app: NocturneApp, nightDate: String, offsetMinutes: Int, onset: Long?) {
    var alarm by remember(nightDate) { mutableStateOf<BedtimeAlarm?>(null) }
    LaunchedEffect(nightDate, offsetMinutes) {
        alarm = withContext(Dispatchers.IO) {
            BedtimeAlarms(app.database).forNight(app.deviceProfile.classifierConfig(false).alarmPackages.toList(), nightDate, offsetMinutes)
        }
    }
    val set = alarm ?: return
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Text(Tone.LastNight.alarmSet(clockText(set.clockAt, offsetMinutes), clockText(set.firstRingAt, offsetMinutes), Tone.duration(set.leadMs)), color = muted)
    when (set.placement(onset)) {
        BedtimeAlarm.Placement.WITH -> Text(Tone.LastNight.ALARM_WITH, color = muted)
        BedtimeAlarm.Placement.AFTER -> Text(Tone.LastNight.alarmAfter(Tone.duration(onset!! - set.clockAt)), color = muted)
        BedtimeAlarm.Placement.BEFORE -> Text(Tone.LastNight.alarmBefore(Tone.duration(set.clockAt - onset!!)), color = muted)
        null -> Unit
    }
}

private fun formatNumber(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else "%.1f".format(value)

private fun triggerLabel(trigger: WakeTrigger): String? = when (trigger) {
    WakeTrigger.UNKNOWN -> null
    WakeTrigger.NOTIFICATION -> Tone.Trigger.NOTIFICATION
    WakeTrigger.ALARM -> Tone.Trigger.ALARM
    WakeTrigger.CALL -> Tone.Trigger.CALL
}
