package io.github.anbu00001.nocturne.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.columnModel
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.core.detect.SentinelResult
import io.github.anbu00001.nocturne.core.metrics.MetricKey
import io.github.anbu00001.nocturne.core.metrics.ProxyCheck
import io.github.anbu00001.nocturne.core.metrics.WithheldReason
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.NightEntity
import io.github.anbu00001.nocturne.data.NightTotals
import io.github.anbu00001.nocturne.data.Sentinels
import io.github.anbu00001.nocturne.data.WindowMetricEntity
import io.github.anbu00001.nocturne.tone.Tone
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/** The regularity windows ending on the latest night that has a verdict. */
data class Regularity(val endDate: String, val rows: List<WindowMetricEntity>)

/** Behind Month: every figure the app works out (spec §8), each with its limits one tap away. */
class DetailsViewModel(app: NocturneApp) : ViewModel() {
    /** Null until the first read, so "no nights yet" is not flashed while loading. */
    val nights: StateFlow<List<NightTotals>?> = app.database.sessions().observeNightTotals()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val sleep: StateFlow<List<NightEntity>> = app.database.sleep().observeNights()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val regularity: StateFlow<Regularity?> = app.database.sleep().observeNights()
        .map { nights -> nights.lastOrNull { it.noSleep || it.estimatedSleepOnset != null }?.dateOfNight }
        .distinctUntilChanged()
        .flatMapLatest { date -> if (date == null) flowOf(null) else app.database.metrics().observeWindows(date).map { Regularity(date, it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // Vico: the producer a chart uses must not be replaced, so it lives as long as the screen's view model.
    val glancesProducer = CartesianChartModelProducer()
    val eveningProducer = CartesianChartModelProducer()
}

@Composable
fun DetailsScreen(app: NocturneApp) {
    val vm = viewModel { DetailsViewModel(app) }
    val loaded by vm.nights.collectAsStateWithLifecycle()
    val sleep by vm.sleep.collectAsStateWithLifecycle()
    val regularity by vm.regularity.collectAsStateWithLifecycle()
    val nights = loaded ?: return
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (nights.isEmpty()) {
            Text(Tone.Patterns.EMPTY, color = muted)
        } else {
            Text(
                Tone.Patterns.range(nights.size, shortDate(nights.first().nightDate), shortDate(nights.last().nightDate)),
                color = muted,
            )
            WeekSection(app, sleep)
            MusicSection(app, sleep)
            RhythmSection(app, sleep)
            RegularitySection(regularity)
            ShiftsSection(app, sleep)
            GapsSection(app)
            NightColumnChart(Tone.Patterns.GLANCES_PER_NIGHT, vm.glancesProducer, nights) { it.glances }
            NightColumnChart(Tone.Patterns.EVENING_MINUTES, vm.eveningProducer, nights) { it.eveningScreenMs / 60_000 }
        }
    }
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

private val NightLabelsKey = ExtraStore.Key<List<String>>()

private val NightLabelFormatter = CartesianValueFormatter { context, x, _ ->
    context.model.extraStore[NightLabelsKey].getOrElse(x.toInt()) { "" }
}

@Composable
private fun NightColumnChart(
    title: String,
    producer: CartesianChartModelProducer,
    nights: List<NightTotals>,
    value: (NightTotals) -> Number,
) {
    LaunchedEffect(nights) {
        producer.runTransaction {
            columnModel { series(nights.map(value)) }
            extras { it[NightLabelsKey] = nights.map { night -> shortDate(night.nightDate) } }
        }
    }
    val colors = MaterialTheme.colorScheme
    val label = rememberTextComponent(style = TextStyle(color = colors.onSurfaceVariant, fontSize = 11.sp))
    val axisLine = rememberLineComponent(Fill(colors.outlineVariant), 1.dp)

    SectionTitle(title)
    CartesianChartHost(
        chart = rememberCartesianChart(
            rememberColumnCartesianLayer(
                ColumnCartesianLayer.ColumnProvider.series(rememberLineComponent(Fill(colors.primary), 8.dp)),
            ),
            startAxis = VerticalAxis.rememberStart(line = axisLine, label = label, guideline = axisLine),
            bottomAxis = HorizontalAxis.rememberBottom(
                line = axisLine,
                label = label,
                valueFormatter = NightLabelFormatter,
                guideline = null,
            ),
        ),
        modelProducer = producer,
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp),
    )
}

private fun shortDate(isoDate: String): String = shortDate(LocalDate.parse(isoDate))
