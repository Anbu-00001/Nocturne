package io.github.anbu00001.nocturne.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.core.glance.WakeTrigger
import io.github.anbu00001.nocturne.core.music.NightMusic
import io.github.anbu00001.nocturne.core.night.CueKind
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.NightCue
import io.github.anbu00001.nocturne.core.time.EveningWindow
import io.github.anbu00001.nocturne.data.DrawnNights
import io.github.anbu00001.nocturne.data.MusicHistory
import io.github.anbu00001.nocturne.data.NightEntity
import io.github.anbu00001.nocturne.data.NightTotals
import io.github.anbu00001.nocturne.data.SessionEntity
import io.github.anbu00001.nocturne.draw.DiscPainter
import io.github.anbu00001.nocturne.draw.SkyPainter
import io.github.anbu00001.nocturne.draw.faded
import io.github.anbu00001.nocturne.draw.mixed
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import java.time.LocalDate

/** One night with everything that is known of it. */
data class StoryState(
    val date: LocalDate,
    /** Null until there is a verdict. */
    val drawn: DrawnNight? = null,
    val cues: List<NightCue> = emptyList(),
    /** Null for a night of which only the times were kept. */
    val totals: NightTotals? = null,
    /** The usual number of quick checks at that time, once seven nights have been counted: the same figure Patterns gives for the latest. */
    val usualChecks: Double? = null,
    val music: NightMusic? = null,
    val night: NightEntity? = null,
    val sessions: List<SessionEntity> = emptyList(),
)

private const val MIN_NIGHTS_FOR_USUAL = 7

private fun story(app: NocturneApp, date: LocalDate): Flow<StoryState> = combine(
    app.database.sessions().observeNight(date.toString()),
    app.database.sessions().observeNightTotals(),
    app.database.sleep().observeNight(date.toString()),
) { sessions, totals, night ->
    val judged = night?.takeIf(DrawnNights::hasVerdict)
    val checks = totals.filter { it.nightDate > date.minusDays(EVENINGS.toLong()).toString() && it.nightDate <= date.toString() }.map { it.glances.toDouble() }
    StoryState(
        date = date,
        drawn = judged?.let { DrawnNights(app.database, app.deviceProfile.sleepConfig()).of(it) },
        cues = judged?.let { app.nightStories.of(it) }.orEmpty(),
        totals = totals.firstOrNull { it.nightDate == date.toString() },
        usualChecks = checks.takeIf { it.size >= MIN_NIGHTS_FOR_USUAL }?.let(::middle),
        music = judged?.let { MusicHistory(app.database).of(it) },
        night = night,
        sessions = sessions,
    )
}.flowOn(Dispatchers.IO)

@Composable
fun StoryScreen(app: NocturneApp, date: LocalDate, top: Top) {
    val state by remember(date) { story(app, date) }.collectAsStateWithLifecycle(null)
    val loaded = state
    if (loaded == null) SkyTop { TopRow(top, onSky = true) } else StoryContent(loaded, top, app.labels::of)
}

/** The night from the last thing in the evening to the first in the morning, and under it what the evening held. */
@Composable
fun StoryContent(state: StoryState, top: Top, labels: (String) -> String = { it }, openAtOnce: Boolean = false) {
    val p = palette
    var open by rememberSaveable(state.date.toString()) { mutableStateOf(openAtOnce) }
    val list = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item { NightPicture(state, top, labels) }
            val totals = state.totals
            if (totals == null) {
                item {
                    Text(
                        if (state.drawn?.onsetTs == null) Tone.LastNight.EMPTY else Tone.LastNight.RESTORED,
                        Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, color = Color(p.soft),
                    )
                }
                return@LazyColumn
            }
            item { Tiles(state, totals) }
            item { Opens(R.drawable.ic_phone, Brief.Story.sessions(totals.sessions), open) { open = !open } }
            if (open) items(state.sessions, key = { it.startTs }) { SessionRow(it, labels) }
        }
        StatusStrip(down = list::down)
    }
}

/** How a stretch of the path down the page is drawn: a dotted line while awake, the band of sleep between moon and sun. */
private sealed interface Track {
    data object Awake : Track

    /** Its share of the whole sleep, from [from] to [to], for the band's colours. */
    data class Asleep(val from: Float, val to: Float) : Track
}

private val TRACK_X = 44.dp
private val TEXT_X = 84.dp
private val BAND = 22.dp
private val ROW = 50.dp
private val END_ROW = 60.dp
private val LENGTH_ROW = 104.dp

/** The same for a night without anything noticed in it, which would otherwise be a sliver of sky. */
private val LONE_LENGTH_ROW = 190.dp
private val LAND = 96.dp

@Composable
private fun NightPicture(state: StoryState, top: Top, labels: (String) -> String) {
    val p = palette
    val night = state.drawn
    val offset = night?.offsetMinutes ?: 0
    val onset = night?.onsetTs
    val wake = night?.wakeTs
    // The last app closes the evening and the first opens the morning, also when an estimate lies a few minutes to the wrong side of them.
    fun before(cue: NightCue) = cue.kind == CueKind.LAST_APP || (cue.kind != CueKind.FIRST_APP && cue.ts <= onset!!)
    fun after(cue: NightCue) = cue.kind == CueKind.FIRST_APP || (cue.kind != CueKind.LAST_APP && cue.ts >= wake!!)
    val slept = onset != null && wake != null
    val evening = if (slept) state.cues.filter(::before) else state.cues
    val morning = if (slept) state.cues.filter(::after) else emptyList()
    val between = state.cues - evening.toSet() - morning.toSet()

    Column {
        Column(
            Modifier.fillMaxWidth().drawWithCache {
                val sky = SkyPainter(p, size.width, size.height, size.height - SkyPainter.LAND * density, density)
                onDrawBehind {
                    drawIntoCanvas {
                        sky.sky(it.nativeCanvas)
                        // The rows run down the left, so the stars keep to the right.
                        sky.stars(it.nativeCanvas, count = 60) { x, _ -> x > size.width * 0.74f }
                        // Someone who did not sleep left the light on.
                        sky.land(it.nativeCanvas, lit = !slept)
                    }
                }
            },
        ) {
            TopRow(top, onSky = true)
            Spacer(Modifier.height(8.dp))
            for (cue in evening) CueRow(cue, offset, labels, Track.Awake, onSky = true)
            if (night == null || !slept) {
                Text(
                    if (night == null) Tone.Sleep.NONE else lengthText(night),
                    Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                    style = if (night == null) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.displaySmall, color = Color(p.onSky),
                )
                Spacer(Modifier.height(LAND))
            } else {
                val lengthRow = if (state.cues.isEmpty()) LONE_LENGTH_ROW else LENGTH_ROW
                val whole = (END_ROW + lengthRow + ROW * between.size + LAND).value
                var done = END_ROW.value / 2
                fun stretch(height: Dp) = Track.Asleep(done / whole, (done + height.value) / whole).also { done += height.value }
                EndRow(clockText(onset, offset), Brief.Story.ASLEEP, moon = true, settled = night.theirs, dotted = evening.isNotEmpty())
                Column(Modifier.fillMaxWidth().heightIn(min = lengthRow).track(stretch(lengthRow)).padding(start = TEXT_X, end = 20.dp), verticalArrangement = Arrangement.Center) {
                    Text(lengthText(night), style = MaterialTheme.typography.displaySmall, color = Color(p.onSky))
                    Text(if (night.theirs) Brief.Story.YOURS else Brief.Story.ESTIMATED, style = MaterialTheme.typography.bodyMedium, color = Color(p.onSkySoft))
                }
                for (cue in between) CueRow(cue, offset, labels, stretch(ROW), onSky = true)
                Spacer(Modifier.fillMaxWidth().height(LAND).track(stretch(LAND)))
            }
        }
        if (slept) {
            EndRow(clockText(wake, offset), Brief.Story.AWAKE, moon = false, settled = night.theirs, dotted = morning.isNotEmpty())
            for (cue in morning) CueRow(cue, offset, labels, Track.Awake, onSky = false, last = cue == morning.last())
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** The path behind a row of full height. */
@Composable
private fun Modifier.track(track: Track, onSky: Boolean = true, last: Boolean = false): Modifier {
    val p = palette
    return drawBehind {
        when (track) {
            Track.Awake -> dots(if (onSky) p.onSkySoft else p.soft, 0f, if (last) size.height / 2 else size.height)
            is Track.Asleep -> band(mixed(p.bandFrom, p.bandTo, track.from), mixed(p.bandFrom, p.bandTo, track.to), 0f, size.height, 1f)
        }
    }
}

private fun DrawScope.dots(color: Int, from: Float, to: Float) = drawLine(
    Color(faded(color, 0.75f)), Offset(TRACK_X.toPx(), from), Offset(TRACK_X.toPx(), to), 2.5f.dp.toPx(), StrokeCap.Round,
    PathEffect.dashPathEffect(floatArrayOf(0.1f, 6.5f.dp.toPx())),
)

private fun DrawScope.band(from: Int, to: Int, top: Float, bottom: Float, alpha: Float) = drawRect(
    Brush.verticalGradient(listOf(Color(from), Color(to)), top, bottom), Offset(TRACK_X.toPx() - BAND.toPx() / 2, top),
    Size(BAND.toPx(), bottom - top), alpha = alpha,
)

/** Where the sleep began or ended: the same discs as on the arc, ringed the same way. */
@Composable
private fun EndRow(time: String, name: String, moon: Boolean, settled: Boolean, dotted: Boolean) {
    val p = palette
    Row(
        Modifier.fillMaxWidth().heightIn(min = END_ROW)
            .drawBehind {
                val middle = size.height / 2
                val color = if (moon) p.bandFrom else p.bandTo
                if (dotted) dots(if (moon) p.onSkySoft else p.soft, if (moon) 0f else middle, if (moon) middle else size.height)
                band(color, color, if (moon) middle else 0f, if (moon) size.height else middle, 1f)
                if (!settled) {
                    // An estimate fades out past its end, as on the arc.
                    val gone = 36.dp.toPx()
                    if (moon) band(faded(color, 0f), faded(color, 0.62f), middle - gone, middle, 1f) else band(faded(color, 0.62f), faded(color, 0f), middle, middle + gone, 1f)
                }
                drawIntoCanvas {
                    val disc = DiscPainter(p, 19.dp.toPx(), density)
                    if (moon) disc.moon(it.nativeCanvas, TRACK_X.toPx(), middle, if (settled) 1f else 0f) else disc.sun(it.nativeCanvas, TRACK_X.toPx(), middle, if (settled) 1f else 0f)
                }
            }
            .semantics(mergeDescendants = true) { }
            .padding(start = TEXT_X, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(time, style = MaterialTheme.typography.titleLarge, color = Color(if (moon) p.onSky else p.ink))
        Text(name, style = MaterialTheme.typography.titleMedium, color = Color(if (moon) p.onSky else p.ink))
    }
}

@Composable
private fun CueRow(cue: NightCue, offsetMinutes: Int, labels: (String) -> String, track: Track, onSky: Boolean, last: Boolean = false) {
    val p = palette
    Row(
        Modifier.fillMaxWidth().heightIn(min = ROW).track(track, onSky, last).semantics(mergeDescendants = true) { }.padding(start = TRACK_X - 17.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Color(if (onSky) p.sky[0] else p.lane)), contentAlignment = Alignment.Center) {
            val app = cue.packageName
            if (app != null) AppSymbol(app, 24.dp, null, tint = if (onSky) p.onSky else p.ink) else Symbol(cueIcon(cue.kind), size = 20.dp, tint = if (onSky) p.sun else p.accent)
        }
        Spacer(Modifier.width(23.dp))
        Text(clockText(cue.ts, offsetMinutes), style = MaterialTheme.typography.titleMedium, color = Color(if (onSky) p.onSky else p.ink))
        Spacer(Modifier.width(14.dp))
        Text(cueText(cue, labels), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Color(if (onSky) p.onSkySoft else p.soft))
    }
}

/** What the evening held, each a figure with its name; the usual beside it where there is one. */
@Composable
private fun Tiles(state: StoryState, totals: NightTotals) {
    val night = state.night
    val window = night?.let { EveningWindow(it.eveningWindowStartMinute, it.eveningWindowEndMinute) } ?: EveningWindow.PROVISIONAL
    var about by remember { mutableStateOf(false) }
    val music = state.music?.eveningMinutes ?: 0
    val tiles = @Composable { each: Modifier ->
        Tile(R.drawable.ic_phone, totals.glances.toString(), Brief.Story.CHECKS, state.usualChecks?.let { Brief.Story.usual(plain(it)) }, each) { about = true }
        Tile(R.drawable.ic_lamp, Tone.duration(totals.eveningScreenMs), Brief.Story.SCREEN, null, each) { about = true }
        if (music > 0) Tile(R.drawable.ic_music, Tone.duration(music * 60_000L), Brief.Story.MUSIC, null, each) { about = true }
    }
    val inset = Modifier.padding(horizontal = 20.dp, vertical = 5.dp)
    if (largeText()) Column(inset, verticalArrangement = Arrangement.spacedBy(10.dp)) { tiles(Modifier) }
    else Row(inset.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) { tiles(Modifier.weight(1f).fillMaxHeight()) }
    if (about) {
        InfoDialog(
            Brief.Story.EVENING,
            listOfNotNull(
                Tone.LastNight.glances(totals.glances, totals.lockScreenGlances) + ".",
                Tone.LastNight.screenTime(Tone.duration(totals.eveningScreenMs), windowText(window)) + ".",
                if (night != null && night.windowPersonalised) Tone.LastNight.windowPersonal(night.windowNights) else Tone.LastNight.WINDOW_PROVISIONAL,
                *GlanceText.music(state.music).toTypedArray(),
                night?.let { if (it.noSleep) Tone.Sleep.NO_SLEEP_BASIS else Tone.Sleep.BASIS }?.takeIf { state.drawn?.theirs == false },
                night?.let(::lightBeforeSleep),
            ).joinToString("\n\n"),
        ) { about = false }
    }
}

@Composable
private fun Tile(icon: Int, value: String, name: String, usual: String?, modifier: Modifier, onClick: () -> Unit) {
    val p = palette
    Lane(modifier, onClick = onClick, label = Tone.Press.about(name), padding = PaddingValues(14.dp)) {
        Symbol(icon, size = 20.dp, tint = p.accent)
        Spacer(Modifier.height(8.dp))
        val size = MaterialTheme.typography.titleLarge.fontSize
        // "3h 38m" is wider than a third of the screen at some text sizes; broken, it would lose its minutes.
        Text(
            value, style = MaterialTheme.typography.titleLarge, color = Color(p.ink), maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = size * 0.6f, maxFontSize = size, stepSize = 1.sp),
        )
        Text(name, style = MaterialTheme.typography.bodySmall, color = Color(p.soft))
        if (usual != null) Text(usual, style = MaterialTheme.typography.bodySmall, color = Color(p.soft))
    }
}

/** What the evening's light is modelled to have done, with its range and how much of it was measured; null where nothing was modelled. */
private fun lightBeforeSleep(night: NightEntity): String? {
    val middle = night.modelledSuppressionPct ?: return null
    return listOfNotNull(
        Tone.Light.nightSuppression(percentText(middle), percentText(night.suppressionLowPct ?: middle), percentText(night.suppressionHighPct ?: middle)) + ".",
        Tone.Light.coverage(night.lightMeasuredMinutes, night.lightScreenMinutes) + ".",
        night.lightLaptopMinutes.takeIf { it > 0 }?.let { Tone.Laptop.eveningMinutes(it) + "." },
        night.lightLaptopGapMinutes.takeIf { it > 0 }?.let(Tone.Laptop::eveningGap),
        Tone.Light.DURATION_CLAMPED.takeIf { night.suppressionDurationClamped },
        Tone.Light.MODELLED_NOTE,
    ).joinToString(" ")
}

@Composable
private fun SessionRow(s: SessionEntity, labels: (String) -> String) {
    val p = palette
    val app = s.dominantPackage?.takeIf { s.appCount > 0 }
    val detail = listOfNotNull(
        clockText(s.startTs, s.utcOffsetMinutes), Tone.duration(s.endTs - s.startTs),
        Tone.kindLabel(s.kind).lowercase().takeIf { app != null }, triggerLabel(s.trigger)?.let(Tone.LastNight::wokenBy),
    ).joinToString(", ")
    Row(Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 7.dp).heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (app != null) AppSymbol(app, 26.dp, null) else Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) { Symbol(R.drawable.ic_phone, size = 20.dp, tint = p.soft) }
        Column {
            Text(app?.let(labels) ?: Tone.kindLabel(s.kind), style = MaterialTheme.typography.bodyMedium, color = Color(p.ink))
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Color(p.soft))
        }
    }
}

private fun triggerLabel(trigger: WakeTrigger): String? = when (trigger) {
    WakeTrigger.UNKNOWN -> null
    WakeTrigger.NOTIFICATION -> Tone.Trigger.NOTIFICATION
    WakeTrigger.ALARM -> Tone.Trigger.ALARM
    WakeTrigger.CALL -> Tone.Trigger.CALL
}
