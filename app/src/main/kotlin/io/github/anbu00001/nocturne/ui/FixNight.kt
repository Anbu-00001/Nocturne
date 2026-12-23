package io.github.anbu00001.nocturne.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.core.ribbon.RibbonAxis
import io.github.anbu00001.nocturne.core.ribbon.RibbonNight
import io.github.anbu00001.nocturne.core.ribbon.RibbonShape
import io.github.anbu00001.nocturne.core.ribbon.RibbonSnap
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.RibbonNights
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalTime
import kotlin.math.abs

/** Room on both sides to drag into: 15:00 to 15:00, or wider if the night already is. */
private val FIX_AXIS = RibbonAxis(3 * 60, 27 * 60)

/** 23:00 to 07:00, where there is no estimate to start from. */
private const val DEFAULT_ONSET = 11 * 60.0
private const val DEFAULT_WAKE = 19 * 60.0

@Composable
fun FixNight(app: NocturneApp, night: RibbonNight, onSave: (Long, Long, Int?) -> Unit, onNoSleep: () -> Unit, onCancel: () -> Unit) {
    val own = remember(night.date) { RibbonAxis.of(listOf(night)) }
    val axis = remember(own) { RibbonAxis(minOf(own.from, FIX_AXIS.from), maxOf(own.to, FIX_AXIS.to)) }
    var moments by remember { mutableStateOf<List<Double>>(emptyList()) }
    LaunchedEffect(night.date) {
        moments = withContext(Dispatchers.IO) { RibbonNights(app.database, app.deviceProfile.sleepConfig()).moments(night, axis.from, axis.to) }
    }
    FixContent(night, axis, moments, onSave, onNoSleep, onCancel)
}

/**
 * Drag an edge of the night. It catches on moments the phone was really picked up or put down, drawn as ticks, because that
 * is where the inference was wrong: it chose the wrong one of them. The clock dials stay for times no tick marks.
 */
@Composable
fun FixContent(night: RibbonNight, axis: RibbonAxis, moments: List<Double>, onSave: (Long, Long, Int?) -> Unit, onNoSleep: () -> Unit, onCancel: () -> Unit) {
    var onset by rememberSaveable(night.date.toString()) { mutableDoubleStateOf(night.onsetTs?.let(night::minute) ?: DEFAULT_ONSET) }
    var wake by rememberSaveable(night.date.toString()) { mutableDoubleStateOf(night.wakeTs?.let(night::minute) ?: DEFAULT_WAKE) }
    var exact by rememberSaveable { mutableStateOf(false) }
    val edited = night.copy(onsetTs = night.ts(onset), wakeTs = night.ts(wake), theirs = true)
    BackHandler(onBack = onCancel)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        Spacer(Modifier.height(20.dp))
        Text(lengthText(edited), style = MaterialTheme.typography.displayLarge)
        Text(rangeText(edited), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(32.dp))
        DragRibbon(edited, axis, moments, onset, wake, onOnset = { onset = it }, onWake = { wake = it })
        Spacer(Modifier.height(8.dp))
        HourAxis(axis)
        Spacer(Modifier.height(12.dp))
        Text(Brief.Fix.HINT, Modifier.align(Alignment.CenterHorizontally), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(28.dp))
        Button(onClick = { onSave(edited.onsetTs!!, edited.wakeTs!!, null) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(Brief.Fix.SAVE, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuietButton(Brief.Fix.EXACT, Modifier.weight(1f)) { exact = true }
            QuietButton(Brief.Night.NO_SLEEP, Modifier.weight(1f), onNoSleep)
        }
        TextButton(onClick = onCancel, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)) { Text(Brief.Fix.CANCEL) }
    }

    if (exact) {
        ExactTimes(
            initialOnset = clockTime(onset),
            initialWake = clockTime(wake),
            onSave = { from, to, latency ->
                exact = false
                val start = sinceNoon(from)
                // The wake is the first time that clock reading comes round after the onset.
                val end = sinceNoon(to).let { if (it <= start) it + LocalClock.MINUTES_PER_DAY else it }
                onSave(night.ts(start), night.ts(end), latency)
            },
            onDismiss = { exact = false },
        )
    }
}

@Composable
private fun DragRibbon(
    night: RibbonNight,
    axis: RibbonAxis,
    moments: List<Double>,
    onset: Double,
    wake: Double,
    onOnset: (Double) -> Unit,
    onWake: (Double) -> Unit,
) {
    val colors = ribbonColors()
    val scheme = MaterialTheme.colorScheme
    val from by rememberUpdatedState(onset)
    val to by rememberUpdatedState(wake)
    val catches by rememberUpdatedState(moments)
    val spoken = spokenNight(night)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(108.dp)
            .semantics { contentDescription = spoken }
            .pointerInput(axis) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // Whichever edge is nearer to the finger follows it, so nobody has to hit a thin line.
                    val touched = axis.minute(down.position.x / size.width)
                    val movesOnset = abs(touched - from) <= abs(touched - to)
                    val grabbed = touched - if (movesOnset) from else to
                    down.consume()
                    horizontalDrag(down.id) { change ->
                        change.consume()
                        val at = RibbonSnap.snap(axis.minute(change.position.x / size.width) - grabbed, catches)
                            .coerceIn(axis.from.toDouble(), axis.to.toDouble())
                        if (movesOnset) onOnset(minOf(at, to - RibbonSnap.SHORTEST_MINUTES)) else onWake(maxOf(at, from + RibbonSnap.SHORTEST_MINUTES))
                    }
                }
            },
    ) {
        val top = 22.dp.toPx()
        val bandHeight = size.height - 2 * top
        inset(0f, top) { drawRibbon(RibbonShape.of(night, axis), colors) }

        for (moment in moments) {
            val x = axis.fraction(moment) * size.width
            drawLine(scheme.outline, Offset(x, top + bandHeight + 6.dp.toPx()), Offset(x, top + bandHeight + 14.dp.toPx()), strokeWidth = 1.dp.toPx())
        }
        val handle = Size(6.dp.toPx(), bandHeight + 2 * 8.dp.toPx())
        for (edge in listOf(onset, wake)) {
            val x = axis.fraction(edge) * size.width
            drawRoundRect(scheme.onSurface, Offset(x - handle.width / 2, top - 8.dp.toPx()), handle, CornerRadius(handle.width / 2))
        }
    }
}

/** Two clock dials, one a step. How long falling asleep took is optional and sits on the second. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ExactTimes(initialOnset: LocalTime, initialWake: LocalTime, onSave: (LocalTime, LocalTime, Int?) -> Unit, onDismiss: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    var latency by remember { mutableStateOf<Int?>(null) }
    val onsetState = rememberTimePickerState(initialOnset.hour, initialOnset.minute, is24Hour = true)
    val wakeState = rememberTimePickerState(initialWake.hour, initialWake.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (step == 0) Tone.Sleep.ONSET_TITLE else Tone.Sleep.WAKE_TITLE) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                TimePicker(state = if (step == 0) onsetState else wakeState, layoutType = TimePickerLayoutType.Vertical)
                if (step == 1) {
                    Text(Tone.Sleep.LATENCY_TITLE, style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Tone.Sleep.LATENCY_BANDS.forEachIndexed { score, label ->
                            FilterChip(selected = latency == score, onClick = { latency = if (latency == score) null else score }, label = { Text(label) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (step == 0) step = 1 else onSave(LocalTime.of(onsetState.hour, onsetState.minute), LocalTime.of(wakeState.hour, wakeState.minute), latency)
            }) { Text(if (step == 0) Tone.Sleep.NEXT else Brief.Fix.SAVE) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(Brief.Fix.CANCEL) } },
    )
}

/** Minutes after the night's noon as a clock time, and back. */
private fun clockTime(minute: Double): LocalTime =
    LocalTime.ofSecondOfDay(Math.floorMod(Math.round(minute) + 12 * 60, LocalClock.MINUTES_PER_DAY.toLong()) * 60)

internal fun sinceNoon(time: LocalTime): Double =
    Math.floorMod(time.hour * 60 + time.minute - 12 * 60, LocalClock.MINUTES_PER_DAY).toDouble()
