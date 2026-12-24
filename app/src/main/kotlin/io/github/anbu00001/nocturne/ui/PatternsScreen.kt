package io.github.anbu00001.nocturne.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.core.digest.LateAppSplit
import io.github.anbu00001.nocturne.core.digest.WeekDigest
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.mind.MoodLinks
import io.github.anbu00001.nocturne.core.music.DayMusic
import io.github.anbu00001.nocturne.core.night.DayAfter
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.LengthStep
import io.github.anbu00001.nocturne.core.night.NightAxis
import io.github.anbu00001.nocturne.core.night.NightPatterns
import io.github.anbu00001.nocturne.core.night.Swarm
import io.github.anbu00001.nocturne.core.night.UsualHours
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.CheckIns
import io.github.anbu00001.nocturne.data.DrawnNights
import io.github.anbu00001.nocturne.data.MusicHistory
import io.github.anbu00001.nocturne.data.NightTotals
import io.github.anbu00001.nocturne.draw.ColumnPainter
import io.github.anbu00001.nocturne.draw.FacePainter
import io.github.anbu00001.nocturne.draw.Palette
import io.github.anbu00001.nocturne.draw.SkyPainter
import io.github.anbu00001.nocturne.draw.mixed
import io.github.anbu00001.nocturne.draw.faded
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Many nights at once. Every part that has no data yet is left out, and one line at the end says that the rest fills in. */
data class PatternsState(
    val today: LocalDate,
    /** Every night with a verdict, oldest first. */
    val nights: List<DrawnNight> = emptyList(),
    val faces: Map<LocalDate, CheckIn> = emptyMap(),
    /** Nights the phone itself recorded, oldest first. */
    val totals: List<NightTotals> = emptyList(),
    val digest: WeekDigest? = null,
    val music: MusicHistory.Report? = null,
    /** The night that is still going on: it runs to noon, and what it holds so far would pass for a quiet one. */
    val tonight: LocalDate = today,
) {
    val usual: UsualHours? = UsualHours.of(nights)
    val recent: List<DrawnNight> = NightPatterns.recent(nights)

    /** The nights every "usual" in the app is taken from. */
    val last: List<DrawnNight> = nights.filter { it.span != null }.takeLast(UsualHours.NIGHTS)
    val daysAfter: List<DayAfter> = NightPatterns.daysAfter(faces, nights.associateBy { it.date })
}

private fun patterns(app: NocturneApp, today: LocalDate): Flow<PatternsState> = combine(
    app.database.sleep().observeNights(),
    app.database.sessions().observeNightTotals(),
    CheckIns(app.database).observe { currentOffsetMinutes() },
) { nights, totals, faces ->
    PatternsState(
        today = today,
        nights = nights.filter(DrawnNights::hasVerdict).map(DrawnNights::bare),
        faces = faces,
        totals = totals,
        digest = app.digests.glance(System.currentTimeMillis()).week,
        music = MusicHistory(app.database).report(),
        tonight = System.currentTimeMillis().let { LocalClock.nightOf(it, currentOffsetMinutes(it)) },
    )
}.flowOn(Dispatchers.IO)

@Composable
fun PatternsScreen(app: NocturneApp, today: LocalDate, top: Top) {
    val state by remember(today) { patterns(app, today) }.collectAsStateWithLifecycle(null)
    val loaded = state
    if (loaded == null) {
        SkyTop { TopRow(top, onSky = true) }
        return
    }
    PatternsContent(loaded, top, app.labels::of, figures = { Figures(app) }, gaps = { GapsSection(app) })
}

/** Nights of sessions below this and the evenings on the phone are not a picture yet. */
private const val MIN_EVENINGS = 4

/** The nights a usual evening is taken from. */
internal const val EVENINGS = 28

@Composable
fun PatternsContent(
    state: PatternsState,
    top: Top = Top(Brief.Nav.PATTERNS, back = true),
    labels: (String) -> String = { it },
    openAtOnce: Boolean = false,
    figures: (@Composable () -> Unit)? = null,
    gaps: (@Composable () -> Unit)? = null,
) {
    val p = palette
    var open by rememberSaveable { mutableStateOf(openAtOnce) }
    val evenings = remember(state.totals, state.tonight) { state.totals.filter { it.nightDate < state.tonight.toString() }.takeLast(EVENINGS) }
    val list = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item { UsualHill(state, top) }
            if (state.recent.size >= MIN_NIGHTS) {
                item { Weekdays(state.recent) }
                item { Lengths(state.last) }
            }
            state.digest?.takeIf { it.week != null }?.let { item { ThisWeek(it) } }
            state.digest?.lateApps?.takeIf { it.isNotEmpty() }?.let { item { LateApps(state.digest, it, labels) } }
            if (state.faces.isNotEmpty()) item { Days(state) }
            state.music?.takeIf { it.anyMusic && it.days.isNotEmpty() }?.let { item { Listening(it) } }
            if (evenings.size >= MIN_EVENINGS) item { Evenings(evenings) }
            // Where even the usual hours are still to come the sky has said so already.
            if (state.usual != null && (evenings.size < MIN_EVENINGS || state.digest?.week == null)) {
                item { Text(Brief.Patterns.WAITING, Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, color = Color(p.soft)) }
            }
            if (gaps != null) item { Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { gaps() } }
            if (figures != null) {
                item { Opens(R.drawable.ic_advanced, Brief.Patterns.FIGURES, open) { open = !open } }
                if (open) item { Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { figures() } }
            }
        }
        StatusStrip(down = list::down)
    }
}

private const val MIN_NIGHTS = 7

/** The dark of the sky with [content] on it, for the top of a page; it runs into the page over the hills when there is [land] under it. */
@Composable
fun SkyTop(land: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val p = palette
    Column(
        Modifier.fillMaxWidth().drawWithCache {
            // Without land the horizon lies below the picture, so that only the night's own dark is seen behind the figures.
            val sky = SkyPainter(p, size.width, size.height, if (land) size.height - SkyPainter.LAND * density else size.height * 1.3f, density)
            onDrawBehind {
                drawIntoCanvas {
                    sky.sky(it.nativeCanvas)
                    sky.stars(it.nativeCanvas) { x, _ -> x > size.width * 0.56f }
                    if (land) sky.land(it.nativeCanvas)
                }
            }
        },
        content = content,
    )
}

/**
 * The usual hours as a hill against the night: the more of the last nights were asleep at an hour, the higher it stands. A
 * finger along it reads any hour. It answers "when do I usually sleep" for someone whose nights begin hours apart, which no
 * single time could.
 */
@Composable
private fun UsualHill(state: PatternsState, top: Top) {
    val p = palette
    val fonts = rememberFonts()
    val usual = state.usual
    var about by remember { mutableStateOf(false) }
    if (usual == null) {
        SkyTop(land = true) {
            TopRow(top, onSky = true)
            Text(
                Brief.Patterns.usualPending(state.last.size), Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 170.dp),
                style = MaterialTheme.typography.titleMedium, color = Color(p.onSky),
            )
        }
        Spacer(Modifier.height(10.dp))
        return
    }
    val haptics = LocalHapticFeedback.current
    val axis = remember(state.last) { NightAxis.snug(state.last) }
    val quarters = remember(axis) { axis.from until axis.to step UsualHours.STEP_MINUTES }
    val asleep = remember(usual, axis) { quarters.filter { usual.at(it.toDouble()) >= 0.5 } }
    // Read first where sleep becomes the usual thing.
    val first = asleep.firstOrNull() ?: (12 * 60)
    var minute by rememberSaveable(first) { mutableIntStateOf(first) }
    val clock = noonText(minute)
    val reading = Brief.Patterns.asleepOn((usual.at(minute.toDouble()) * usual.nights).roundToInt(), usual.nights)
    val spoken = if (asleep.isEmpty()) Tone.Patterns.USUAL else Tone.Patterns.usualSpoken(usual.nights, noonText(asleep.first()), noonText(asleep.last() + UsualHours.STEP_MINUTES))
    val slide by rememberUpdatedState { to: Double ->
        val step = ((to / UsualHours.STEP_MINUTES).roundToInt() * UsualHours.STEP_MINUTES).coerceIn(quarters.first, quarters.last)
        if (step != minute) {
            minute = step
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
    SkyTop {
        TopRow(top, onSky = true)
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Brief.Patterns.at(clock), style = MaterialTheme.typography.displaySmall, color = Color(p.onSky))
                Text(reading, style = MaterialTheme.typography.bodyLarge, color = Color(p.onSkySoft))
            }
            SymbolButton(R.drawable.ic_info, Tone.Details.about(Tone.Patterns.USUAL), p.onSkySoft, size = 20.dp) { about = true }
        }
        Box(
            Modifier.fillMaxWidth().height(HILL)
                .semantics {
                    contentDescription = spoken
                    stateDescription = "$clock, $reading"
                    progressBarRangeInfo = ProgressBarRangeInfo(minute.toFloat(), quarters.first.toFloat()..quarters.last.toFloat())
                    setProgress {
                        slide(it.toDouble())
                        true
                    }
                }
                .pointerInput(axis) { detectTapGestures { slide(axis.minute(it.x / size.width)) } }
                .pointerInput(axis) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        slide(axis.minute(change.position.x / size.width))
                    }
                }
                .drawWithCache {
                    val full = size.height - 18.dp.toPx()
                    fun x(at: Double) = axis.fraction(at) * size.width
                    fun y(at: Double) = size.height - (usual.at(at) * full).toFloat()
                    val hill = Path().apply {
                        moveTo(0f, size.height)
                        var last = Offset(0f, y(axis.from.toDouble()))
                        lineTo(last.x, last.y)
                        for (step in quarters) {
                            val at = Offset(x(step + UsualHours.STEP_MINUTES / 2.0), y(step.toDouble()))
                            quadraticTo(last.x, last.y, (last.x + at.x) / 2, (last.y + at.y) / 2)
                            last = at
                        }
                        lineTo(size.width, last.y)
                        lineTo(size.width, size.height)
                        close()
                    }
                    // The largest bright shape in the app: in the evening it is held back towards the dark behind it.
                    val dim = if (p.evening) 0.3f else 0f
                    val shade = Brush.horizontalGradient(0.15f to Color(mixed(p.bandFrom, p.sky[1], dim)), 0.9f to Color(mixed(p.bandTo, p.sky[1], dim)))
                    onDrawBehind {
                        drawPath(hill, shade)
                        val at = Offset(x(minute + UsualHours.STEP_MINUTES / 2.0), y(minute.toDouble()))
                        drawLine(Color(p.onSky), Offset(at.x, 0f), at, 1.5.dp.toPx())
                        drawLine(Color(p.sky[0]).copy(alpha = 0.75f), at, Offset(at.x, size.height), 1.5.dp.toPx())
                        drawCircle(Color(p.sky[0]), 8.dp.toPx(), at)
                        drawCircle(Color(p.moon), 5.dp.toPx(), at)
                    }
                },
        )
    }
    ClockHours(axis, fonts, Modifier.padding(top = 4.dp, bottom = 12.dp))
    if (about) InfoDialog(Tone.Patterns.USUAL, Tone.Patterns.USUAL_NOTE) { about = false }
}

private val HILL = 150.dp

/** Minutes after noon as a clock time. */
private fun noonText(minute: Int): String = minuteText(Math.floorMod(minute + 12 * 60, LocalClock.MINUTES_PER_DAY))

private fun noonText(minute: Double): String = noonText(minute.roundToInt())

private fun lasting(minutes: Double): String = Tone.duration((minutes * LocalClock.MINUTE_MS).toLong())

/** The hours and letters along a picture; the room beside and under it that is left for them grows with them. */
@Composable
private fun printSize(): Dp = with(LocalDensity.current) { skyScaled(12f, most = 1.5f).toDp() }

private fun smallPrint(fonts: Fonts, color: Int, size: Float, align: Paint.Align) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    typeface = fonts.regular
    textSize = size
    this.color = color
    textAlign = align
}

/** Every third hour under a picture whose evening is at the left. */
@Composable
private fun ClockHours(axis: NightAxis, fonts: Fonts, modifier: Modifier = Modifier) {
    val p = palette
    val size = printSize()
    Canvas(modifier.fillMaxWidth().height(size * 1.5f)) {
        val text = smallPrint(fonts, p.soft, size.toPx(), Paint.Align.CENTER)
        for (minute in axis.from..axis.to step 60) {
            val x = axis.fraction(minute.toDouble()) * this.size.width
            if (minute % (3 * 60) != 0 || x < 12.dp.toPx() || x > this.size.width - 12.dp.toPx()) continue
            drawIntoCanvas { it.nativeCanvas.drawText("%02d".format(NightAxis.hourOf(minute)), x, this.size.height * 0.75f, text) }
        }
    }
}

/** One picture on its lane, with its name, perhaps one figure, and what it rests on behind the info tap. */
@Composable
private fun Picture(title: String, about: String?, value: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Lane(Modifier.padding(horizontal = 20.dp, vertical = 5.dp), padding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp)) {
        SectionTitle(title, about, value)
        content()
    }
}

/** The last weeks folded onto one week, on one clock: whether some days' nights lie elsewhere is there to be seen, not said. */
@Composable
private fun Weekdays(nights: List<DrawnNight>) {
    val p = palette
    val fonts = rememberFonts()
    val days = remember(nights) { NightPatterns.byWeekday(nights) }
    val axis = remember(nights) { NightAxis.snug(nights) }
    val spoken = remember(days) {
        days.withIndex().filter { it.value.isNotEmpty() }.joinToString(". ") { (i, those) ->
            val name = DayOfWeek.of(i + 1).getDisplayName(TextStyle.FULL, Locale.getDefault())
            Tone.Patterns.weekdaySpoken(name, those.size, noonText(middle(those.map { it.span!!.start })), noonText(middle(those.map { it.span!!.endInclusive })))
        }
    }
    Picture(Brief.Patterns.WEEKDAYS, Tone.Patterns.WEEKDAYS_NOTE) {
        val size = printSize()
        Canvas(Modifier.fillMaxWidth().height(128.dp + size * 1.8f).semantics { contentDescription = spoken }) {
            val left = (size * 2.2f).toPx()
            val foot = (size * 1.8f).toPx()
            val columns = ColumnPainter(p, axis, 6.dp.toPx(), this.size.height - foot, density)
            val hours = smallPrint(fonts, p.soft, size.toPx(), Paint.Align.RIGHT)
            for (minute in listOf(12 * 60, 18 * 60)) {
                val y = columns.y(minute.toDouble())
                drawLine(Color(faded(p.soft, 0.28f)), Offset(left, y), Offset(this.size.width, y), 1f)
                drawIntoCanvas { it.nativeCanvas.drawText("%02d".format(NightAxis.hourOf(minute)), left - 7.dp.toPx(), y + size.toPx() * 0.36f, hours) }
            }
            val slot = (this.size.width - left) / 7
            val step = minOf(5.6.dp.toPx(), (slot - 6.dp.toPx()) / NightPatterns.WEEKS)
            val letters = smallPrint(fonts, p.soft, size.toPx(), Paint.Align.CENTER)
            drawIntoCanvas { canvas ->
                days.forEachIndexed { i, those ->
                    val centre = left + (i + 0.5f) * slot
                    if (those.size >= MIN_FOR_USUAL) {
                        // The usual stretch of this weekday behind its nights, in the light that means usual everywhere.
                        val from = columns.y(middle(those.map { it.span!!.start }))
                        val to = columns.y(middle(those.map { it.span!!.endInclusive }))
                        drawRoundRect(Color(faded(p.glow, 0.72f)), Offset(centre - slot / 2 + 1.dp.toPx(), from), Size(slot - 2.dp.toPx(), to - from), CornerRadius(7.dp.toPx()))
                    }
                    those.forEachIndexed { k, night -> columns.night(canvas.nativeCanvas, centre + (k - (those.size - 1) / 2f) * step, step * 0.74f, night) }
                    canvas.nativeCanvas.drawText(DayOfWeek.of(i + 1).getDisplayName(TextStyle.NARROW, Locale.getDefault()), centre, this.size.height - 3.dp.toPx(), letters)
                }
            }
        }
    }
}

/** Two nights have no middle worth drawing. */
private const val MIN_FOR_USUAL = 3

internal fun middle(values: List<Double>): Double = values.sorted().let { if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }

/** Each night a dot over its length, so that a usual night is a crowd and a rare one stands alone. */
@Composable
private fun Lengths(nights: List<DrawnNight>) {
    val p = palette
    val fonts = rememberFonts()
    val steps: List<LengthStep> = remember(nights) { NightPatterns.lengths(nights) }
    val lengths = remember(nights) { nights.map { it.span!!.endInclusive - it.span!!.start } }
    val usual = middle(lengths)
    val spoken = Tone.Patterns.lengthsSpoken(nights.size, lasting(lengths.min()), lasting(lengths.max()), lasting(usual))
    Picture(Brief.Patterns.LENGTHS, Tone.Patterns.LENGTHS_NOTE, Brief.Patterns.usually(lasting(usual))) {
        val size = printSize()
        val crowd = steps.maxOf { it.nights.size }
        Canvas(Modifier.fillMaxWidth().height((crowd * 11).coerceIn(44, 132).dp + 12.dp + size * 1.8f).semantics { contentDescription = spoken }) {
            val foot = this.size.height - (size * 1.8f).toPx()
            // From a whole hour to a whole hour, and never so few that two short nights fill the page.
            val from = minOf(steps.first().fromMinutes / 60, 4)
            val to = maxOf(ceil((steps.last().fromMinutes + NightPatterns.LENGTH_STEP_MINUTES) / 60.0).toInt(), 10)
            fun x(minutes: Double) = ((minutes / 60 - from) / (to - from)).toFloat() * this.size.width
            val slot = x(from * 60.0 + NightPatterns.LENGTH_STEP_MINUTES)
            val dot = minOf(slot, (foot - 6.dp.toPx()) / crowd, 12.dp.toPx())
            val radius = dot * 0.42f
            drawLine(Color(p.accent), Offset(x(usual), 0f), Offset(x(usual), foot), 1.5.dp.toPx())
            for (step in steps) step.nights.forEachIndexed { i, night ->
                val at = Offset(x(step.fromMinutes + NightPatterns.LENGTH_STEP_MINUTES / 2.0), foot - (i + 0.5f) * dot)
                if (night.theirs) {
                    drawCircle(Color(p.pillFrom), radius, at)
                } else {
                    // On the lane's own colour first, so that the line of the usual length does not show through.
                    drawCircle(Color(p.lane), radius, at)
                    drawCircle(Color(p.pillFrom).copy(alpha = ColumnPainter.HOLLOW), radius, at)
                    drawCircle(Color(p.pillFrom), radius - 0.75.dp.toPx(), at, style = Stroke(1.5.dp.toPx()))
                }
            }
            drawLine(Color(faded(p.soft, 0.5f)), Offset(0f, foot + 1.dp.toPx()), Offset(this.size.width, foot + 1.dp.toPx()), 1.dp.toPx())
            val text = smallPrint(fonts, p.soft, size.toPx(), Paint.Align.CENTER)
            drawIntoCanvas { canvas -> for (hour in from + 1 until to) if (hour % 2 == 0) canvas.nativeCanvas.drawText("${hour}h", x(hour * 60.0), this.size.height - 4.dp.toPx(), text) }
        }
    }
}

/** A stretch of usual sleep on a clock lying flat: [strong] in the night's colours, else plain, as what those are held against. Never hollow: that is an estimate. */
@Composable
private fun ClockBar(from: Double, minutes: Double, axis: NightAxis, strong: Boolean, modifier: Modifier = Modifier, height: Dp = 14.dp) {
    val p = palette
    Canvas(modifier.fillMaxWidth().height(height)) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(Color(faded(p.soft, 0.14f)), cornerRadius = round)
        val left = axis.fraction(from) * size.width
        val width = maxOf(axis.fraction(from + minutes) * size.width - left, size.height)
        val shade = Brush.horizontalGradient(listOf(Color(p.pillFrom), Color(p.pillTo)), left, left + width)
        if (strong) drawRoundRect(shade, Offset(left, 0f), Size(width, size.height), round)
        else drawRoundRect(Color(faded(p.soft, 0.85f)), Offset(left, 0f), Size(width, size.height), round)
    }
}

@Composable
private fun ThisWeek(digest: WeekDigest) {
    val p = palette
    val week = digest.week ?: return
    val before = digest.baseline
    val axis = remember(digest) {
        NightAxis.around(listOfNotNull(week, before).map { it.medianOnsetMinute..it.medianOnsetMinute + it.medianSleepMinutes })
    }
    Picture(Brief.Patterns.WEEK, GlanceText.weekLines(digest).joinToString("\n\n")) {
        for ((name, summary) in listOf(null to week, Brief.Patterns.BEFORE to before)) {
            if (summary == null) continue
            val range = Brief.range(noonText(summary.medianOnsetMinute), noonText(summary.medianOnsetMinute + summary.medianSleepMinutes))
            Column(Modifier.clearAndSetSemantics {
                contentDescription = Tone.Patterns.stretchSpoken(name ?: Brief.Patterns.WEEK, noonText(summary.medianOnsetMinute), lasting(summary.medianSleepMinutes))
            }) {
                if (name != null) Text(name, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = Color(p.soft))
                Row(Modifier.padding(bottom = 6.dp)) {
                    val style = if (name == null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium
                    val ink = Color(if (name == null) p.ink else p.soft)
                    Text(range, Modifier.weight(1f), style = style, color = ink)
                    Text(lasting(summary.medianSleepMinutes), style = style, color = ink)
                }
                ClockBar(summary.medianOnsetMinute, summary.medianSleepMinutes, axis, strong = name == null)
            }
        }
        ClockHours(axis, rememberFonts(), Modifier.padding(top = 4.dp))
    }
}

/** Nights with an app open late beside nights without it, for the apps most used then, whatever the difference. */
@Composable
private fun LateApps(digest: WeekDigest, apps: List<LateAppSplit>, labels: (String) -> String) {
    val p = palette
    val axis = remember(apps) {
        NightAxis.around(apps.flatMap {
            listOf(
                it.withMedianOnsetMinute..it.withMedianOnsetMinute + it.withMedianSleepMinutes,
                it.withoutMedianOnsetMinute..it.withoutMedianOnsetMinute + it.withoutMedianSleepMinutes,
            )
        })
    }
    Picture(Brief.Patterns.LATE_APPS, (GlanceText.lateApps(digest, labels) + Tone.Week.LATE_APP_NOTE).joinToString("\n\n")) {
        for (app in apps) {
            Row(Modifier.padding(top = 2.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppSymbol(app.packageName, 28.dp, null)
                Text(labels(app.packageName), style = MaterialTheme.typography.titleSmall, color = Color(p.ink))
            }
            Stretch(Brief.Patterns.with(app.withNights), app.withMedianOnsetMinute, app.withMedianSleepMinutes, axis, strong = true)
            Stretch(Brief.Patterns.without(app.withoutNights), app.withoutMedianOnsetMinute, app.withoutMedianSleepMinutes, axis, strong = false)
        }
        ClockHours(axis, rememberFonts(), Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun Stretch(name: String, from: Double, minutes: Double, axis: NightAxis, strong: Boolean) {
    val p = palette
    Column(Modifier.padding(bottom = 8.dp).clearAndSetSemantics { contentDescription = Tone.Patterns.stretchSpoken(name, noonText(from), lasting(minutes)) }) {
        Row(Modifier.padding(bottom = 4.dp)) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Color(p.soft))
            Text(Brief.range(noonText(from), noonText(from + minutes)), style = MaterialTheme.typography.bodySmall, color = Color(p.ink))
        }
        ClockBar(from, minutes, axis, strong, height = 11.dp)
    }
}

private const val BOARD_DAYS = 28

/** The days as they were answered; once there are enough of them, each stands where the night before it puts it. */
@Composable
private fun Days(state: PatternsState) {
    if (state.daysAfter.isNotEmpty()) {
        Picture(Brief.Patterns.DAYS_AFTER, Tone.Patterns.DAYS_NOTE) { DaysAfter(state.daysAfter) }
        return
    }
    val p = palette
    val days = remember(state.today) { List(BOARD_DAYS) { state.today.minusDays((BOARD_DAYS - 1L) - it) } }
    val spoken = Tone.Patterns.daysSpoken(days.count { it in state.faces }, BOARD_DAYS)
    val paired = remember(state) { NightPatterns.paired(state.faces, state.nights.associateBy { it.date }).size }
    Picture(Brief.Patterns.DAYS, Tone.Mind.linksWithheld(paired, MoodLinks.MIN_DAYS)) {
        Column(Modifier.clearAndSetSemantics { contentDescription = spoken }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (week in days.chunked(7)) Row {
                for (day in week) Box(Modifier.weight(1f).height(34.dp), contentAlignment = Alignment.Center) { state.faces[day]?.let { Face(it, 34.dp) } ?: Dot() }
            }
        }
        Text(Brief.Patterns.daysFrom(MoodLinks.MIN_DAYS), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = Color(p.soft))
    }
}

private val FACE_RADIUS = 9.dp

/** Across is how long the night before was, up is how awake the day; the mouth says how good it was. */
@Composable
private fun DaysAfter(days: List<DayAfter>) {
    val p = palette
    val fonts = rememberFonts()
    val size = printSize()
    val from = minOf(floor(days.minOf { it.sleptHours }).toInt(), 5)
    val to = maxOf(ceil(days.maxOf { it.sleptHours }).toInt(), 9)
    val spoken = remember(days) {
        val slept = days.map { it.sleptHours * 60 }
        fun usual(of: (CheckIn) -> Int) = plain(middle(days.map { of(it.checkIn).toDouble() }))
        Tone.Patterns.daysAfterSpoken(days.size, lasting(slept.min()), lasting(slept.max()), usual(CheckIn::energy), usual(CheckIn::pleasant))
    }
    Column(Modifier.clearAndSetSemantics { contentDescription = spoken }) {
        Text(Brief.Evening.LIVELY, style = MaterialTheme.typography.bodySmall, color = Color(p.soft))
        Canvas(Modifier.fillMaxWidth().height(250.dp)) {
            val radius = FACE_RADIUS.toPx()
            val foot = this.size.height - 4.dp.toPx()
            val apart = (foot - 5 * radius) / 4
            fun x(hours: Double) = radius + ((hours - from) / (to - from)).toFloat() * (this.size.width - 2 * radius)
            fun y(energy: Int) = 2.5f * radius + (5 - energy) * apart
            for (hour in from..to) drawLine(Color(faded(p.soft, 0.18f)), Offset(x(hour.toDouble()), 0f), Offset(x(hour.toDouble()), foot), 1f)
            val aside = Swarm.offsets(days.map { Swarm.Mark(x(it.sleptHours), it.checkIn.energy) }, 2 * radius, apart / 2 - radius * 0.7f)
            drawIntoCanvas { canvas ->
                days.forEachIndexed { i, day ->
                    FacePainter.draw(canvas.nativeCanvas, p, x(day.sleptHours), y(day.checkIn.energy) + aside[i], radius, day.checkIn.pleasant.toFloat(), day.checkIn.energy.toFloat())
                }
            }
        }
        Text(Brief.Evening.TIRED, style = MaterialTheme.typography.bodySmall, color = Color(p.soft))
        Canvas(Modifier.fillMaxWidth().height(size * 1.5f)) {
            val radius = FACE_RADIUS.toPx()
            val text = smallPrint(fonts, p.soft, size.toPx(), Paint.Align.CENTER)
            drawIntoCanvas { canvas ->
                for (hour in from..to) canvas.nativeCanvas.drawText("${hour}h", radius + (hour - from) / (to - from).toFloat() * (this.size.width - 2 * radius), this.size.height * 0.75f, text)
            }
        }
    }
}

/** One column a day, the latest at the right. [part] of each is in the night's colour, the rest above it in the light's; [usual] is a line across. Null: not recorded. */
@Composable
private fun DayColumns(values: List<Float?>, modifier: Modifier, part: List<Float?>? = null, usual: Float? = null) {
    val p = palette
    Canvas(modifier.fillMaxWidth()) {
        val most = maxOf(values.maxOf { it ?: 0f }, 1f)
        val slot = size.width / values.size
        val width = minOf(slot * 0.62f, 7.dp.toPx())
        val base = size.height - 1.dp.toPx()
        fun tall(value: Float) = value / most * (base - 2.dp.toPx())
        drawLine(Color(faded(p.soft, 0.5f)), Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
        // Behind the columns: on them it would be lost, between them it is not.
        if (usual != null) drawLine(Color(p.accent), Offset(0f, base - tall(usual)), Offset(size.width, base - tall(usual)), 1.5.dp.toPx())
        clipRect(bottom = base) {
            values.forEachIndexed { i, value ->
                if (value == null) return@forEachIndexed
                val left = (i + 0.5f) * slot - width / 2
                if (value <= 0f) {
                    drawLine(Color(p.pillFrom), Offset(left, base - 1.dp.toPx()), Offset(left + width, base - 1.dp.toPx()), 2.dp.toPx())
                    return@forEachIndexed
                }
                val dark = part?.get(i) ?: value
                if (dark < value) column(p.pillTo, left, base - tall(value), width)
                if (dark <= 0f) return@forEachIndexed
                // An edge between the two, so that they are told apart by more than their colours.
                if (dark < value) (1.5.dp.toPx()).let { edge -> column(p.lane, left - 0.5f, base - tall(dark) - edge, width + 1) }
                column(p.pillFrom, left, base - tall(dark), width)
            }
        }
    }
}

/** Round at the top and running on under the base line, which cuts it off. */
private fun DrawScope.column(color: Int, left: Float, top: Float, width: Float) =
    drawRoundRect(Color(color), Offset(left, top), Size(width, size.height - top + width), CornerRadius(width / 2))

@Composable
private fun Listening(report: MusicHistory.Report) {
    val p = palette
    val days: List<DayMusic> = report.days
    val week = lasting(days.takeLast(7).sumOf { it.minutes }.toDouble())
    val about = (GlanceText.musicDays(report) + GlanceText.musicSplit(report) + Tone.Music.NOTE).joinToString("\n\n")
    Picture(Brief.Patterns.MUSIC, about, Brief.Patterns.inWeek(week)) {
        DayColumns(
            days.map { it.minutes.toFloat() }, Modifier.height(76.dp).semantics { contentDescription = GlanceText.musicDays(report).joinToString(" ") },
            part = days.map { it.screenOffMinutes.toFloat() },
        )
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            for ((name, color) in listOf(Brief.Patterns.SCREEN_OFF to p.pillFrom, Brief.Patterns.SCREEN_ON to p.pillTo)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Canvas(Modifier.size(width = 8.dp, height = 14.dp)) { clipRect { column(color, 0f, 0f, size.width) } }
                    Text(name, style = MaterialTheme.typography.bodySmall, color = Color(p.soft))
                }
            }
        }
    }
}

@Composable
private fun Evenings(totals: List<NightTotals>) {
    val byDate = remember(totals) { totals.associateBy { LocalDate.parse(it.nightDate) } }
    val last = LocalDate.parse(totals.last().nightDate)
    val first = maxOf(LocalDate.parse(totals.first().nightDate), last.minusDays(EVENINGS - 1L))
    // At least two weeks wide, so that a few nights do not become a few fat columns.
    val dates = generateSequence(minOf(first, last.minusDays(13))) { it.plusDays(1) }.takeWhile { it <= last }.toList()
    val checks = dates.map { byDate[it]?.glances?.toFloat() }
    val screen = dates.map { byDate[it]?.eveningScreenMs?.let { ms -> ms.toFloat() / LocalClock.MINUTE_MS } }
    Picture(Brief.Patterns.PHONE, Tone.Patterns.PHONE_NOTE) {
        EveningStrip(R.drawable.ic_phone, Brief.Story.CHECKS, checks) { it.roundToInt().toString() }
        Spacer(Modifier.height(14.dp))
        EveningStrip(R.drawable.ic_lamp, Brief.Story.SCREEN, screen) { lasting(it.toDouble()) }
    }
}

@Composable
private fun EveningStrip(icon: Int, name: String, values: List<Float?>, text: (Float) -> String) {
    val p = palette
    val known = values.filterNotNull()
    val usual = middle(known.map(Float::toDouble)).toFloat()
    Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Symbol(icon, size = 18.dp, tint = p.accent)
        val figure = @Composable { Text(Brief.Patterns.usually(text(usual)), style = MaterialTheme.typography.bodyMedium, color = Color(p.soft)) }
        val under = largeText()
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, color = Color(p.ink))
            if (under) figure()
        }
        if (!under) figure()
    }
    DayColumns(values, Modifier.height(52.dp).semantics { contentDescription = Tone.Patterns.columnsSpoken(name, known.size, text(usual), text(known.max())) }, usual = usual)
}
