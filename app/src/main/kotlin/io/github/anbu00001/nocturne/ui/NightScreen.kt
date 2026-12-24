package io.github.anbu00001.nocturne.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.core.night.CueKind
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.NightAxis
import io.github.anbu00001.nocturne.core.night.NightCue
import io.github.anbu00001.nocturne.core.night.NightCues
import io.github.anbu00001.nocturne.draw.ColumnPainter
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import java.time.LocalDate

/** The night just gone, or one picked from the strip or the calendar. */
@Composable
fun NightScreen(app: NocturneApp, vm: NightViewModel, state: NightState, top: Top, onFix: (LocalDate) -> Unit, onStory: (LocalDate) -> Unit) {
    BackHandler(enabled = state.picked) { vm.pick(null) }
    NightContent(
        state = state,
        top = top,
        labels = app.labels::of,
        onRight = vm::right,
        onFix = { state.night?.let { onFix(it.drawn.date) } },
        onUndo = vm::undo,
        onNoSleep = vm::noSleep,
        onPick = vm::pick,
        onStory = onStory,
    )
}

/** Everything the screen draws, from [state] alone, so a test can draw it too. */
@Composable
fun NightContent(
    state: NightState,
    top: Top = Top(nightTitle(state)),
    labels: (String) -> String = { it },
    onRight: (DrawnNight) -> Unit = {},
    onFix: () -> Unit = {},
    onUndo: (DrawnNight) -> Unit = {},
    onNoSleep: (DrawnNight) -> Unit = {},
    onPick: (LocalDate) -> Unit = {},
    onStory: (LocalDate) -> Unit = {},
) {
    val scroll = rememberScrollState()
    // A night picked at the bottom of the page is drawn at the top of it; the same one is come back to where it was left.
    val date = state.night?.drawn?.date?.toString()
    var read by rememberSaveable { mutableStateOf(date) }
    LaunchedEffect(date) {
        if (read != null && date != read) scroll.animateScrollTo(0)
        read = date ?: read
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The sky takes what the rest leaves, so that on a common phone nothing has to be scrolled for.
        val sky = (maxHeight - BELOW_THE_SKY).coerceIn(330.dp, 430.dp)
        val wholeSky = (maxHeight - BELOW_AN_EMPTY_SKY).coerceAtLeast(330.dp)
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            val night = state.night
            when {
                // Read in a moment; until then the sky is there already and only the night is missing from it.
                !state.loaded -> UnderHead({ TopRow(top, onSky = true) }) { NightSky(null, sky, it) {} }
                night == null -> Empty(wholeSky, top)
                night.rival != null -> WhichNight(night.drawn, night.rival, top, onRight, onFix, onNoSleep)
                else -> OneNight(night, sky, top, onRight, onFix, onUndo, onStory)
            }
            if (night != null) {
                Cues(night, labels, Modifier.padding(horizontal = 20.dp)) { onStory(night.drawn.date) }
                Spacer(Modifier.height(16.dp))
                Week(state.week, night.drawn.date, onPick)
            }
            Spacer(Modifier.height(16.dp))
        }
        StatusStrip(if (state.night?.rival != null) palette.page else palette.sky[0]) { scroll.value }
    }
}

private val BELOW_THE_SKY = 366.dp
private val BELOW_AN_EMPTY_SKY = 108.dp

@Composable
private fun Empty(sky: Dp, top: Top) {
    val p = palette
    UnderHead({ TopRow(top, onSky = true) }) { head ->
        NightSky(null, sky, head, lit = true) {
            Text(Brief.Night.EMPTY, color = Color(p.onSky), style = MaterialTheme.typography.titleLarge.copy(fontSize = skyScaled(22f)), textAlign = TextAlign.Center)
        }
    }
    Text(
        Brief.Night.EMPTY_HINT,
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp),
        color = Color(p.soft), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
    )
}

@Composable
private fun OneNight(night: ShownNight, sky: Dp, top: Top, onRight: (DrawnNight) -> Unit, onFix: () -> Unit, onUndo: (DrawnNight) -> Unit, onStory: (LocalDate) -> Unit) {
    val drawn = night.drawn
    val spoken = spokenNight(drawn)
    UnderHead({ TopRow(top, onSky = true) }) { head ->
        NightSky(
            drawn, sky, head,
            Modifier.clearAndSetSemantics {
                contentDescription = spoken
                onClick(Tone.Press.NIGHT) {
                    onStory(drawn.date)
                    true
                }
            }.clickable { onStory(drawn.date) },
            // Someone who did not sleep left the light on.
            lit = drawn.span == null,
        ) { NightFigures(it, drawn) }
    }
    if (largeText()) {
        // The figures in the sky can grow no further, so they are written out below it as well.
        Text(rangeText(drawn).ifEmpty { lengthText(drawn) }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    }
    Answer(night, onRight, onFix, onUndo)
}

/** The question while it is open; the answer, and the way back out of it, once it was given. */
@Composable
private fun Answer(night: ShownNight, onRight: (DrawnNight) -> Unit, onFix: () -> Unit, onUndo: (DrawnNight) -> Unit) {
    val p = palette
    val drawn = night.drawn
    AnimatedContent(
        night.canConfirm,
        Modifier.fillMaxWidth().animateContentSize(spring(stiffness = Spring.StiffnessMediumLow)),
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "answer",
    ) { open ->
        if (open) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(Brief.Night.ASK, style = MaterialTheme.typography.titleLarge, color = Color(p.ink))
                Spacer(Modifier.height(12.dp))
                // "Yes" to a night without sleep could mean either; the button says what it will keep.
                val yes = if (drawn.span == null) Brief.Night.DID_NOT_SLEEP else Brief.Night.YES
                if (drawn.span == null && largeText(above = 1.15f)) {
                    MainButton(yes, Modifier.fillMaxWidth()) { onRight(drawn) }
                    Spacer(Modifier.height(10.dp))
                    QuietButton(Brief.Night.FIX, Modifier.fillMaxWidth(), onFix)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MainButton(yes, Modifier.weight(1.8f)) { onRight(drawn) }
                        QuietButton(Brief.Night.FIX, Modifier.weight(1f), onFix)
                    }
                }
            }
        } else {
            // Undo stands where Fix stood and not under Yes, so a second tap on Yes takes nothing back.
            Row(Modifier.padding(start = 24.dp, end = 12.dp, bottom = 8.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(Color(p.accent)), contentAlignment = Alignment.Center) {
                    Symbol(R.drawable.ic_check, size = 18.dp, tint = p.onAccent)
                }
                Text(Brief.Night.SAVED, Modifier.weight(1f).padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium, color = Color(p.ink))
                if (night.canUndo) TextButton({ onUndo(drawn) }, Modifier.heightIn(min = 48.dp)) { Text(Brief.Night.UNDO, style = MaterialTheme.typography.titleMedium) }
                TextButton(onFix, Modifier.heightIn(min = 48.dp)) { Text(Brief.Night.FIX, style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

/**
 * An unsure night: two readings of it side by side, each its own small sky. Earliest first and not likeliest first, because
 * the order must not hint at an answer; estimates both, but with definite ends, because each is an answer to agree with.
 */
@Composable
private fun WhichNight(
    first: DrawnNight,
    second: DrawnNight,
    top: Top,
    onRight: (DrawnNight) -> Unit,
    onFix: () -> Unit,
    onNoSleep: (DrawnNight) -> Unit,
) {
    val p = palette
    TopRow(top, onSky = false)
    Text(Brief.Night.WHICH, Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp), style = MaterialTheme.typography.headlineSmall, color = Color(p.ink))
    Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val axis = remember(first, second) { NightAxis.of(listOf(first, second)) }
        for (option in listOf(first, second).sortedBy { it.onsetTs }) {
            val pick = { onRight(option) }
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(CardShape).background(Color(p.lane)).clickable(role = Role.Button, onClick = pick)
                    .clearAndSetSemantics {
                        contentDescription = spokenNight(option)
                        role = Role.Button
                        onClick(Tone.Press.CHOOSE) {
                            pick()
                            true
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SmallSky(option, listOf(first, second), axis, 142.dp)
                Text(rangeText(option), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleSmall, color = Color(p.ink), textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp).weight(1f))
                Box(
                    Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp).fillMaxWidth().heightIn(min = 48.dp).clip(CircleShape).background(Color(p.accent)).padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(Brief.Night.THIS_ONE, style = MaterialTheme.typography.titleMedium, color = Color(p.onAccent), textAlign = TextAlign.Center) }
            }
        }
    }
    val under = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 18.dp)
    if (largeText()) {
        Column(under, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            QuietButton(Brief.Night.NEITHER, Modifier.fillMaxWidth(), onFix)
            QuietButton(Brief.Night.DID_NOT_SLEEP, Modifier.fillMaxWidth()) { onNoSleep(first) }
        }
    } else {
        Row(under, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuietButton(Brief.Night.NEITHER, Modifier.weight(1f), onFix)
            QuietButton(Brief.Night.DID_NOT_SLEEP, Modifier.weight(1.4f)) { onNoSleep(first) }
        }
    }
}

/** The arc of one of [both] with its length, for half the width of the screen. */
@Composable
private fun SmallSky(night: DrawnNight, both: List<DrawnNight>, axis: NightAxis, height: Dp) {
    val p = palette
    val fonts = rememberFonts()
    val shown = remember(night) { ArcNight.reading(night) }
    BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
        val density = LocalDensity.current
        val place = remember(maxWidth, height, axis, density) {
            with(density) { SkyPlace(maxWidth.toPx(), height.toPx() + 22.dp.toPx(), 10.dp.toPx(), axis, this.density, widest = 64f, discDp = 19f, lift = 20f) }
        }
        Box(Modifier.fillMaxSize().nightSky(p, fonts, place, lit = false, labels = emptySet(), ground = p.lane) { shown })
        Box(Modifier.fillMaxWidth().height(with(density) { (place.arc.cy + 2.dp.toPx()).toDp() }), contentAlignment = Alignment.BottomCenter) {
            // Alike in both, so that neither seems to weigh more.
            LengthInside(place, night, both, 20f, above = -2 * density.density)
        }
    }
}

/**
 * What the night can be recognised by: the last app and the first, the alarm, a look at the phone in between. It answers
 * "is this right?" better than a figure can, and leads to the whole story.
 */
@Composable
private fun Cues(night: ShownNight, labels: (String) -> String, modifier: Modifier, onStory: () -> Unit) {
    val p = palette
    val most = if (largeText()) 2 else CUES
    val cues = remember(night.cues, most) { NightCues.foremost(night.cues, most) }
    val offset = night.drawn.offsetMinutes
    val spoken = if (cues.isEmpty()) Brief.Nav.STORY else cues.joinToString(". ") { cueSpoken(it, offset, labels) }
    Row(
        modifier.fillMaxWidth().clip(CardShape).background(Color(p.lane)).clickable(onClick = onStory)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick(Tone.Press.NIGHT) {
                    onStory()
                    true
                }
            }
            .heightIn(min = 56.dp).padding(start = 10.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (cues.isEmpty()) {
            Text(Brief.Nav.STORY, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleSmall, color = Color(p.ink))
        } else {
            for (cue in cues) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    CueSymbol(cue, 24.dp)
                    Text(clockText(cue.ts, offset), style = MaterialTheme.typography.labelMedium, color = Color(p.ink), maxLines = 1)
                }
            }
        }
        Onward()
    }
}

private const val CUES = 4

@Composable
fun CueSymbol(cue: NightCue, size: Dp) {
    val app = cue.packageName
    if (app != null) AppSymbol(app, size, null) else Symbol(cueIcon(cue.kind), size = size, tint = palette.accent)
}

fun cueIcon(kind: CueKind): Int = when (kind) {
    CueKind.LAPTOP -> R.drawable.ic_laptop
    CueKind.MUSIC -> R.drawable.ic_music
    CueKind.CHARGER -> R.drawable.ic_charge
    CueKind.CLOCK -> R.drawable.ic_clock
    CueKind.GOOD_NIGHT -> R.drawable.ic_moon
    CueKind.PHONE -> R.drawable.ic_phone
    CueKind.ALARM -> R.drawable.ic_bell
    CueKind.LAST_APP, CueKind.FIRST_APP -> R.drawable.ic_app
}

/** Seven days in a row, each a column from evening to morning; the shown one is lifted out. Later nights lie lower. */
@Composable
fun Week(week: List<WeekDay>, shown: LocalDate, onPick: (LocalDate) -> Unit) {
    val p = palette
    val axis = remember(week) { NightAxis.of(week.mapNotNull { it.night }) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        for (day in week) {
            val on = day.date == shown
            val night = day.night
            val spoken = "${formatNight(day.date.toString())}. ${night?.let(::spokenNight) ?: Brief.Night.NOTHING}"
            Column(
                Modifier.weight(1f).clip(CardShape)
                    .then(if (night != null) Modifier.clickable { onPick(day.date) } else Modifier)
                    .clearAndSetSemantics {
                        contentDescription = spoken
                        selected = on
                        if (night != null) onClick {
                            onPick(day.date)
                            true
                        }
                    }
                    .padding(horizontal = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Canvas(
                    Modifier.fillMaxWidth().height(COLUMN).clip(CircleShape).background(Color(if (on) p.laneOn else p.lane))
                        .then(if (on) Modifier.border(2.dp, Color(p.accent), CircleShape) else Modifier),
                ) {
                    drawIntoCanvas { canvas ->
                        val columns = ColumnPainter(p, axis, 8.dp.toPx(), size.height - 8.dp.toPx(), density)
                        if (night?.span != null) columns.night(canvas.nativeCanvas, size.width / 2, 16.dp.toPx(), night) else columns.nothing(canvas.nativeCanvas, size.width / 2)
                    }
                }
                Text(
                    dayLetter(day.date),
                    Modifier.padding(top = 4.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    color = Color(if (on) p.ink else p.soft),
                )
            }
        }
    }
}

private val COLUMN = 124.dp
