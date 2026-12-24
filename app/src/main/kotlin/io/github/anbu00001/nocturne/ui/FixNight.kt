package io.github.anbu00001.nocturne.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.core.night.CueKind
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.NightAxis
import io.github.anbu00001.nocturne.core.night.NightCue
import io.github.anbu00001.nocturne.core.night.NightCues
import io.github.anbu00001.nocturne.core.night.NightEnds
import io.github.anbu00001.nocturne.core.night.NightSnap
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.DrawnNights
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.hypot

/** 18:00 to 15:00, or wider if the night already is: room to drag into on the morning side, where nights run over. */
private val FIX_AXIS = NightAxis(6 * 60, 27 * 60)

/** 23:00 to 07:00, where there is no estimate to start from. */
private const val DEFAULT_ONSET = 11 * 60.0
private const val DEFAULT_WAKE = 19 * 60.0

private enum class End { ASLEEP, AWAKE }

@Composable
fun FixNight(app: NocturneApp, night: ShownNight, onSave: (Long, Long, Int?) -> Unit, onNoSleep: () -> Unit, onCancel: () -> Unit) {
    val axis = remember(night.drawn.date) { fixAxis(listOf(night.drawn)) }
    var moments by remember { mutableStateOf<List<Double>>(emptyList()) }
    LaunchedEffect(night.drawn.date) {
        moments = withContext(Dispatchers.IO) { DrawnNights(app.database, app.deviceProfile.sleepConfig()).moments(night.drawn, axis.from, axis.to) }
    }
    FixContent(night, moments, onSave, onNoSleep, onCancel, app.labels::of, System.currentTimeMillis())
}

private fun fixAxis(nights: List<DrawnNight>): NightAxis {
    val own = NightAxis.of(nights)
    return NightAxis(minOf(own.from, FIX_AXIS.from), maxOf(own.to, FIX_AXIS.to))
}

/**
 * Drag the moon to when you fell asleep and the sun to when you woke. Both catch on [moments], when the phone was really
 * picked up or put down, and on what else was noticed that night, because that is where the estimate went wrong: it chose the
 * wrong one of them. The same moments are chips to tap below. Buttons move an end by five minutes and the clock dial sets it,
 * for times nothing marks and for hands and screen readers that do not drag.
 */
@Composable
fun FixContent(
    night: ShownNight,
    moments: List<Double> = emptyList(),
    onSave: (Long, Long, Int?) -> Unit = { _, _, _ -> },
    onNoSleep: () -> Unit = {},
    onCancel: () -> Unit = {},
    labels: (String) -> String = { it },
    now: Long = Long.MAX_VALUE,
) {
    val drawn = night.drawn
    val latest = drawn.minute(now)
    val first = drawn.span?.let { NightEnds(it.start, it.endInclusive) } ?: NightEnds(DEFAULT_ONSET, DEFAULT_WAKE).possible(latest)
    var onset by rememberSaveable(drawn.date.toString()) { mutableDoubleStateOf(first.onset) }
    var wake by rememberSaveable(drawn.date.toString()) { mutableDoubleStateOf(first.wake) }
    var latency by rememberSaveable(drawn.date.toString()) { mutableStateOf<Int?>(null) }
    var dial by rememberSaveable { mutableStateOf<End?>(null) }
    val catches = remember(moments, night.cues) { (moments + night.cues.map { drawn.minute(it.ts) }).distinct().sorted() }
    val onsetTs = drawn.ts(onset)
    val wakeTs = drawn.ts(wake)
    val edited = drawn.copy(onsetTs = onsetTs, wakeTs = wakeTs, theirs = true)
    // A drag stays inside it; only a time set on the clock can lie further out.
    val axis = fixAxis(listOf(drawn, edited))

    fun set(ends: NightEnds) = ends.possible(latest).let {
        onset = it.onset
        wake = it.wake
    }

    fun move(end: End, to: Double) {
        val at = to.coerceIn(axis.from.toDouble(), axis.to.toDouble())
        set(if (end == End.ASLEEP) NightEnds(minOf(at, wake - NightSnap.SHORTEST_MINUTES), wake) else NightEnds(onset, maxOf(at, onset + NightSnap.SHORTEST_MINUTES)))
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sky = (maxHeight - 312.dp).coerceIn(340.dp, 520.dp)
        val scroll = rememberScrollState()
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            UnderHead({ TopRow(Top(Brief.Fix.TITLE, back = true, onBack = onCancel), onSky = true) }) { head -> DragSky(edited, axis, catches, sky, head, onset, wake, ::move) }
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TimeCard(R.drawable.ic_moon, Brief.Fix.ASLEEP, clockText(onsetTs, drawn.offsetMinutes), { move(End.ASLEEP, stepped(onset, it)) }) { dial = End.ASLEEP }
                TimeCard(R.drawable.ic_sun, Brief.Fix.AWAKE, clockText(wakeTs, drawn.offsetMinutes), { move(End.AWAKE, stepped(wake, it)) }) { dial = End.AWAKE }
            }
            CueChips(night.cues, drawn.offsetMinutes, labels) { cue ->
                val at = drawn.minute(cue.ts)
                move(endOf(cue.kind) ?: if (abs(at - onset) <= abs(at - wake)) End.ASLEEP else End.AWAKE, at)
            }
            val ends = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)
            val save = @Composable { modifier: Modifier -> MainButton(Brief.Fix.SAVE, modifier) { onSave(onsetTs, wakeTs, latency) } }
            val none = @Composable { modifier: Modifier -> QuietButton(Brief.Night.DID_NOT_SLEEP, modifier, onNoSleep) }
            if (largeText()) {
                Column(ends, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    save(Modifier.fillMaxWidth())
                    none(Modifier.fillMaxWidth())
                }
            } else {
                Row(ends, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    save(Modifier.weight(1f))
                    none(Modifier.weight(1.1f))
                }
            }
        }
        StatusStrip { scroll.value }
    }

    dial?.let { end ->
        Dial(
            asleep = end == End.ASLEEP,
            initial = clockTime(if (end == End.ASLEEP) onset else wake),
            latency = latency,
            onSet = { time, answer ->
                dial = null
                if (end == End.ASLEEP) latency = answer
                set(NightEnds(onset, wake).run { if (end == End.ASLEEP) asleepAt(sinceNoon(time)) else awakeAt(sinceNoon(time)) })
            },
            onDismiss = { dial = null },
        )
    }
}

/** Which end a moment belongs to; null for a look at the phone in the night, which may have been either. */
private fun endOf(kind: CueKind): End? = when (kind) {
    CueKind.ALARM, CueKind.FIRST_APP -> End.AWAKE
    CueKind.PHONE -> null
    else -> End.ASLEEP
}

/** To the next whole five minutes in the direction of [by]. */
private fun stepped(from: Double, by: Int): Double {
    val grid = NightSnap.GRID_MINUTES.toDouble()
    val steps = from / grid
    return (if (by > 0) kotlin.math.floor(steps + 1e-6) + 1 else kotlin.math.ceil(steps - 1e-6) - 1) * grid
}

@Composable
private fun DragSky(night: DrawnNight, axis: NightAxis, catches: List<Double>, height: Dp, head: Dp, onset: Double, wake: Double, onMove: (End, Double) -> Unit) {
    val p = palette
    val fonts = rememberFonts()
    val haptics = LocalHapticFeedback.current
    var held by remember { mutableStateOf<End?>(null) }
    val from by rememberUpdatedState(onset)
    val to by rememberUpdatedState(wake)
    val caught by rememberUpdatedState(catches)
    val move by rememberUpdatedState(onMove)
    val spoken = "${Brief.Fix.ASLEEP} ${rangeText(night)}, ${lengthText(night)}"
    val hours = skyScaled(HOUR_SIZE)
    Sky(
        height,
        head,
        Modifier.clearAndSetSemantics { contentDescription = spoken },
        axis,
        widest = 146f,
        discDp = 21f,
        middle = { NightFigures(it, night, Brief.Fix.HINT) },
    ) { place, words ->
        nightSky(p, fonts, place, lit = false, labels = EVERY_THREE, labelSize = hours, taken = words) {
            ArcNight(from, to, 0.0, 1f, moonGrown = if (held == End.ASLEEP) SkyPlace.GROWN else 1f, sunGrown = if (held == End.AWAKE) SkyPlace.GROWN else 1f)
        }
            .drawWithContent {
                drawContent()
                // Where the phone was picked up or put down, outside the band and clear of a disc that stands there.
                for (at in caught) {
                    val inner = place.arc.radius + place.disc + 5.dp.toPx()
                    val outer = inner + 6.dp.toPx()
                    drawLine(
                        Color(p.onSkySoft), Offset(place.arc.x(at, inner), place.arc.y(at, inner)), Offset(place.arc.x(at, outer), place.arc.y(at, outer)),
                        strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
                    )
                }
            }
            .pointerInput(place) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val arc = place.arc
                    fun near(minute: Double) = hypot(down.position.x - arc.x(minute), down.position.y - arc.y(minute))
                    // Anywhere on the band takes hold of the nearer end, so nobody has to hit a disc; elsewhere the page scrolls.
                    val onBand = abs(hypot(down.position.x - arc.cx, down.position.y - arc.cy) - arc.radius) < REACH_DP.dp.toPx() && down.position.y < arc.cy + REACH_DP.dp.toPx()
                    if (!onBand) return@awaitEachGesture
                    val end = if (near(from) <= near(to)) End.ASLEEP else End.AWAKE
                    val grabbed = arc.minuteAt(down.position.x, down.position.y) - if (end == End.ASLEEP) from else to
                    down.consume()
                    held = end
                    drag(down.id) { change ->
                        change.consume()
                        val before = if (end == End.ASLEEP) from else to
                        val at = NightSnap.snap(arc.minuteAt(change.position.x, change.position.y) - grabbed, caught)
                        if (at != before && at in caught) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        move(end, at)
                    }
                    held = null
                }
            }
    }
}

private const val REACH_DP = 44
private val EVERY_THREE = setOf(15, 18, 21, 0, 3, 6, 9, 12)

@Composable
private fun RowScope.TimeCard(icon: Int, name: String, time: String, onStep: (Int) -> Unit, onDial: () -> Unit) {
    val p = palette
    Column(Modifier.weight(1f).clip(CardShape).background(Color(p.lane)).padding(8.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(CircleShape).clickable(onClickLabel = Brief.Fix.CLOCK, role = Role.Button, onClick = onDial)
                .semantics(mergeDescendants = true) {
                    contentDescription = "$name $time"
                    // Heard again whenever a step, a chip or the dial has moved it.
                    liveRegion = LiveRegionMode.Polite
                }.heightIn(min = 48.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Symbol(icon, size = 22.dp, tint = p.accent)
            Text(
                time, Modifier.weight(1f).clearAndSetSemantics { }, style = MaterialTheme.typography.headlineSmall, color = Color(p.ink), maxLines = 1, softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = MaterialTheme.typography.headlineSmall.fontSize, stepSize = 1.sp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StepButton(R.drawable.ic_minus, "$name, ${Brief.Fix.EARLIER}") { onStep(-1) }
            StepButton(R.drawable.ic_plus, "$name, ${Brief.Fix.LATER}") { onStep(1) }
        }
    }
}

@Composable
private fun RowScope.StepButton(icon: Int, spoken: String, onClick: () -> Unit) {
    val p = palette
    Box(
        Modifier.weight(1f).height(48.dp).clip(CircleShape).background(Color(p.tonal)).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) { Symbol(icon, size = 20.dp, tint = p.onTonal) }
}

/** The night's moments as chips; one tap puts the end it belongs to there. */
@Composable
private fun CueChips(cues: List<NightCue>, offsetMinutes: Int, labels: (String) -> String, onPick: (NightCue) -> Unit) {
    val p = palette
    if (cues.isEmpty()) {
        Spacer(Modifier.height(4.dp))
        return
    }
    Text(Brief.Fix.MOMENTS, Modifier.padding(start = 24.dp, top = 12.dp), style = MaterialTheme.typography.bodySmall, color = Color(p.soft))
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (cue in NightCues.foremost(cues, CHIPS)) {
            val spoken = cueSpoken(cue, offsetMinutes, labels)
            Row(
                Modifier.clip(CircleShape).background(Color(p.lane)).clickable(role = Role.Button) { onPick(cue) }.clearAndSetSemantics { contentDescription = spoken }
                    .heightIn(min = 48.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CueSymbol(cue, 22.dp)
                Spacer(Modifier.width(8.dp))
                Text(clockText(cue.ts, offsetMinutes), style = MaterialTheme.typography.labelLarge, color = Color(p.ink))
            }
        }
    }
}

private const val CHIPS = 6

/** A clock dial for one end. How long falling asleep took is optional and asked beside the time it belongs to. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Dial(asleep: Boolean, initial: LocalTime, latency: Int?, onSet: (LocalTime, Int?) -> Unit, onDismiss: () -> Unit) {
    var answer by remember { mutableStateOf(latency) }
    val time = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (asleep) Tone.Sleep.ONSET_TITLE else Tone.Sleep.WAKE_TITLE, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                TimePicker(state = time, layoutType = TimePickerLayoutType.Vertical)
                if (asleep) {
                    Text(Tone.Sleep.LATENCY_TITLE, style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Tone.Sleep.LATENCY_BANDS.forEachIndexed { score, label ->
                            Choice(label, answer == score) { answer = if (answer == score) null else score }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSet(LocalTime.of(time.hour, time.minute), answer) }) { Text(Brief.Fix.SET) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(Brief.Fix.CANCEL) } },
    )
}

/** Minutes after the night's noon as a clock time, and back. */
private fun clockTime(minute: Double): LocalTime =
    LocalTime.ofSecondOfDay(Math.floorMod(Math.round(minute) + 12 * 60, LocalClock.MINUTES_PER_DAY.toLong()) * 60)

internal fun sinceNoon(time: LocalTime): Double =
    Math.floorMod(time.hour * 60 + time.minute - 12 * 60, LocalClock.MINUTES_PER_DAY).toDouble()
