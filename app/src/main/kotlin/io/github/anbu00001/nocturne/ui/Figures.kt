package io.github.anbu00001.nocturne.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.core.detect.SentinelResult
import io.github.anbu00001.nocturne.core.metrics.MetricKey
import io.github.anbu00001.nocturne.core.metrics.ProxyCheck
import io.github.anbu00001.nocturne.core.metrics.WithheldReason
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.NightEntity
import io.github.anbu00001.nocturne.data.Sentinels
import io.github.anbu00001.nocturne.data.WindowMetricEntity
import io.github.anbu00001.nocturne.tone.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** The regularity windows ending on the latest night that has a verdict. */
data class Regularity(val endDate: String, val rows: List<WindowMetricEntity>)

@OptIn(ExperimentalCoroutinesApi::class)
private fun regularity(app: NocturneApp): Flow<Regularity?> = app.database.sleep().observeNights()
    .map { nights -> nights.lastOrNull { it.noSleep || it.estimatedSleepOnset != null }?.dateOfNight }
    .distinctUntilChanged()
    .flatMapLatest { date -> if (date == null) flowOf(null) else app.database.metrics().observeWindows(date).map { Regularity(date, it) } }

/** Everything the app works out that no picture shows, in words and each with its limits one tap away: the end of Patterns. */
@Composable
fun Figures(app: NocturneApp) {
    val nights by remember { app.database.sleep().observeNights() }.collectAsStateWithLifecycle(null)
    val windows by remember { regularity(app) }.collectAsStateWithLifecycle(null)
    val loaded = nights ?: return
    RhythmSection(app, loaded)
    RegularitySection(windows)
    ShiftsSection(app, loaded)
}

/** Analytics Tier 2 in words: re-read whenever the nights change, which is when a recompute has written new values. */
@Composable
private fun ShiftsSection(app: NocturneApp, nights: List<NightEntity>) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var report by remember { mutableStateOf<Sentinels.Report?>(null) }
    LaunchedEffect(nights) {
        report = withContext(Dispatchers.IO) { Sentinels(app.database, app.deviceProfile.sleepConfig()).assess() }
    }
    val current = report ?: return
    SectionTitle(Tone.Shifts.SECTION, Tone.Shifts.NOTE)
    Text(
        when (val onset = current.onset) {
            is SentinelResult.Withheld -> Tone.Shifts.onsetWithheld(onset.have, onset.need)
            is SentinelResult.Steady -> Tone.Shifts.onsetSteady(probabilityText(onset.probability))
            is SentinelResult.Shift -> Tone.Shifts.onsetShift(
                shortDate(onset.around.toString()), onsetClock(onset.before), onsetClock(onset.after), probabilityText(onset.probability), onset.valuesSince,
            )
        },
        color = if (current.onset is SentinelResult.Shift) MaterialTheme.colorScheme.onSurface else muted,
    )
    Text(
        when (val sri = current.sri) {
            is SentinelResult.Withheld -> Tone.Shifts.sriWithheld(sri.have, sri.need)
            is SentinelResult.Steady -> Tone.Shifts.sriSteady(probabilityText(sri.probability))
            is SentinelResult.Shift -> Tone.Shifts.sriShift(
                shortDate(sri.around.toString()), "%.0f".format(sri.before), "%.0f".format(sri.after), probabilityText(sri.probability), sri.valuesSince,
            )
        },
        color = if (current.sri is SentinelResult.Shift) MaterialTheme.colorScheme.onSurface else muted,
    )
}

private fun probabilityText(p: Double): String = "%.2f".format(p)

/** Minutes after noon as a clock time. */
private fun onsetClock(minutesAfterNoon: Double): String =
    minuteText(Math.floorMod(Math.round(minutesAfterNoon).toInt() + 12 * 60, LocalClock.MINUTES_PER_DAY))

/**
 * Analytics Tier 1 in words, for the 7- and 28-night windows ending on the latest judged night. A withheld metric says
 * what it is missing instead of showing a provisional number (NOCTURNE_ANALYTICS.md §2).
 */
@Composable
private fun RegularitySection(regularity: Regularity?) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SectionTitle(Tone.Patterns.REGULARITY, Tone.Patterns.REGULARITY_NOTE)
    val rows = regularity?.rows.orEmpty()
    for (days in listOf(7, 28)) {
        val byKey = rows.filter { it.windowDays == days }.mapNotNull { row -> runCatching { MetricKey.valueOf(row.metric) }.getOrNull()?.let { it to row } }.toMap()
        if (byKey.isEmpty()) continue
        Text(Tone.Patterns.regularityWindow(days), style = MaterialTheme.typography.titleSmall)
        Text(Tone.Patterns.SLEEP_TIMING, style = MaterialTheme.typography.labelLarge, color = muted)
        for (key in listOf(MetricKey.SRI, MetricKey.ONSET_SD, MetricKey.SOCIAL_JETLAG, MetricKey.CPD)) {
            byKey[key]?.let { Text(metricLine(key, it), color = if (it.value == null) muted else MaterialTheme.colorScheme.onSurface) }
        }
        Text(Tone.Patterns.SCREEN_RHYTHM, style = MaterialTheme.typography.labelLarge, color = muted)
        for (key in listOf(MetricKey.IS, MetricKey.IV, MetricKey.L5, MetricKey.M10, MetricKey.RA, MetricKey.CFI)) {
            byKey[key]?.let { Text(metricLine(key, it), color = if (it.value == null) muted else MaterialTheme.colorScheme.onSurface) }
        }
        val check = byKey[MetricKey.L5_ASLEEP] ?: continue
        Text(Tone.Patterns.SLEEP_CHECK, style = MaterialTheme.typography.labelLarge, color = muted)
        for (key in listOf(MetricKey.L5_ASLEEP, MetricKey.IS_SLEEP, MetricKey.IV_SLEEP)) {
            byKey[key]?.let { Text(metricLine(key, it), color = if (it.value == null) muted else MaterialTheme.colorScheme.onSurface) }
        }
        if (check.value?.let(ProxyCheck::followsSleep) == false) {
            Text(Tone.Patterns.SCREEN_RHYTHM_NOT_REST, style = MaterialTheme.typography.bodySmall, color = muted)
        }
    }
}

private fun metricLine(key: MetricKey, row: WindowMetricEntity): String {
    val name = Tone.Patterns.metricName(key)
    val value = row.value ?: return when (row.withheldReason?.let { runCatching { WithheldReason.valueOf(it) }.getOrNull() }) {
        WithheldReason.TOO_FEW_NIGHTS -> Tone.Patterns.needsNights(name, row.have, row.need)
        WithheldReason.TOO_FEW_DAY_PAIRS -> Tone.Patterns.needsPairs(name, row.have, row.need)
        WithheldReason.LOW_COVERAGE -> Tone.Patterns.needsCoverage(name, row.have, row.need)
        WithheldReason.MISSING_DAY_TYPES -> Tone.Patterns.needsDayTypes(name)
        WithheldReason.NO_VARIATION, null -> Tone.Patterns.noVariation(name)
    }
    return when (key) {
        MetricKey.SRI -> Tone.Patterns.sri("%.0f".format(value))
        MetricKey.ONSET_SD -> Tone.Patterns.onsetSpread(Tone.Patterns.roundedMinutes(value))
        MetricKey.SOCIAL_JETLAG -> Tone.Patterns.socialJetlag(Tone.Patterns.roundedMinutes(value))
        MetricKey.CPD -> Tone.Patterns.phaseDeviation("%.1f".format(value))
        MetricKey.IS -> Tone.Patterns.stability("%.2f".format(value))
        MetricKey.IV -> Tone.Patterns.fragmentation("%.2f".format(value))
        MetricKey.L5 -> Tone.Patterns.quietest(row.atMinute?.let(::minuteText) ?: "")
        MetricKey.M10 -> Tone.Patterns.busiest(row.atMinute?.let(::minuteText) ?: "")
        MetricKey.RA -> Tone.Patterns.amplitude("%.2f".format(value))
        MetricKey.CFI -> Tone.Patterns.functionIndex("%.2f".format(value))
        MetricKey.IS_SLEEP -> Tone.Patterns.stabilityFromSleep("%.2f".format(value))
        MetricKey.IV_SLEEP -> Tone.Patterns.fragmentationFromSleep("%.2f".format(value))
        MetricKey.L5_ASLEEP -> Tone.Patterns.quietestAsleep("%.0f%%".format(100 * value))
    }
}

private fun shortDate(isoDate: String): String = shortDate(LocalDate.parse(isoDate))
