package io.github.anbu00001.nocturne.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.core.detect.SentinelResult
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.MonthFigures
import io.github.anbu00001.nocturne.core.night.MonthPage
import io.github.anbu00001.nocturne.core.night.NightAxis
import io.github.anbu00001.nocturne.core.night.UsualHours
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.CheckIns
import io.github.anbu00001.nocturne.data.DrawnNights
import io.github.anbu00001.nocturne.data.Sentinels
import io.github.anbu00001.nocturne.draw.ColumnPainter
import io.github.anbu00001.nocturne.draw.faded
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** The nights have begun [later] or earlier for good since [around]. */
data class Moved(val around: LocalDate, val later: Boolean)

/** Every night and every answered day, as a calendar holds them. */
data class MonthState(
    val today: LocalDate,
    val nights: Map<LocalDate, DrawnNight> = emptyMap(),
    val faces: Map<LocalDate, CheckIn> = emptyMap(),
    val shift: Moved? = null,
) {
    val inOrder: List<DrawnNight> = nights.toSortedMap().values.toList()
    val figures: MonthFigures? = MonthFigures.of(inOrder.filter { it.span != null }.takeLast(UsualHours.NIGHTS))
    val pages: List<MonthPage> = MonthPage.of(nights.keys + faces.keys, today)

    /** One scale for every month, so that a drift over months can be seen by scrolling. */
    val axis: NightAxis = NightAxis.snug(inOrder)

    /** The usual hours as they were at the end of [week]: over months they move, and the light behind the nights with them. */
    fun usual(week: List<LocalDate?>): UsualHours? = week.filterNotNull().last().let { end -> UsualHours.of(inOrder.filter { it.date <= end }) }
}

@Composable
fun MonthScreen(app: NocturneApp, today: LocalDate, top: Top, onPick: (LocalDate) -> Unit, onPatterns: () -> Unit) {
    val nights by remember { app.database.sleep().observeNights() }.collectAsStateWithLifecycle(null)
    val faces by remember { CheckIns(app.database).observe { currentOffsetMinutes() } }.collectAsStateWithLifecycle(null)
    val loaded = nights
    val answered = faces
    if (loaded == null || answered == null) {
        Page(top) {}
        return
    }
    var shift by remember { mutableStateOf<Moved?>(null) }
    LaunchedEffect(loaded) {
        val report = withContext(Dispatchers.IO) { Sentinels(app.database, app.deviceProfile.sleepConfig()).assess() }
        shift = (report.onset as? SentinelResult.Shift)?.let { Moved(it.around, later = it.after > it.before) }
    }
    val state = remember(loaded, answered, shift, today) {
        MonthState(today, loaded.filter(DrawnNights::hasVerdict).map(DrawnNights::bare).associateBy { it.date }, answered, shift)
    }
    MonthContent(state, top, onPick, onPatterns)
}

/** Lines of the list: a month's name, or one of its weeks. */
private sealed interface CalendarRow {
    data class Name(val page: MonthPage) : CalendarRow
    data class Week(val page: MonthPage, val days: List<LocalDate?>) : CalendarRow
}

@Composable
fun MonthContent(state: MonthState, top: Top = Top(Brief.Nav.MONTH), onPick: (LocalDate) -> Unit = {}, onPatterns: () -> Unit = {}) {
    val list = rememberLazyListState()
    val rows = remember(state.pages, state.today) {
        state.pages.flatMapIndexed { i, page ->
            // A week that has not begun has nothing to show yet.
            val weeks = page.weeks.filter { week -> week.any { it != null && it <= state.today } }.map { CalendarRow.Week(page, it) }
            if (i == 0) weeks else listOf(CalendarRow.Name(page)) + weeks
        }
    }
    // The page's title is the month being read. The figures and the day letters come before its rows in the list.
    val reading by remember(rows) {
        derivedStateOf {
            when (val row = rows.getOrNull(maxOf(list.firstVisibleItemIndex - 2, 0))) {
                is CalendarRow.Name -> row.page.month
                is CalendarRow.Week -> row.page.month
                null -> null
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        TopRow(top.copy(title = reading?.let(::monthName) ?: top.title), onSky = false)
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Column {
                    Usual(state, onPatterns)
                    if (state.inOrder.any { it.span != null }) Key()
                }
            }
            stickyHeader { DayLetters() }
            items(rows) { row ->
                when (row) {
                    is CalendarRow.Name -> Text(
                        monthName(row.page.month),
                        Modifier.padding(start = 24.dp, top = 14.dp, bottom = 8.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge, color = Color(palette.ink),
                    )
                    is CalendarRow.Week -> CalendarWeek(row.days, state, onPick)
                }
            }
        }
    }
}

/** The usual length, and the hours half of the nights began and ended in; behind it, the patterns. */
@Composable
private fun Usual(state: MonthState, onPatterns: () -> Unit) {
    val p = palette
    val figures = state.figures
    Lane(Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 12.dp), onClick = onPatterns, label = Tone.Press.PATTERNS, padding = PaddingValues(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (figures == null) {
                Text(Brief.Month.pending(state.inOrder.count { it.span != null }), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Color(p.ink))
            } else {
                val asleep = Brief.range(minuteText(figures.onsetFrom), minuteText(figures.onsetTo))
                val awake = Brief.range(minuteText(figures.wakeFrom), minuteText(figures.wakeTo))
                val length = @Composable { modifier: Modifier ->
                    Column(modifier.clearAndSetSemantics { contentDescription = spokenFigures(figures) }) {
                        // First, because it goes for the hours beside the length as well.
                        Text(Brief.Month.USUAL, style = MaterialTheme.typography.bodyMedium, color = Color(p.soft))
                        Text(Tone.duration((figures.usualSleepMinutes * LocalClock.MINUTE_MS).toLong()), style = MaterialTheme.typography.headlineMedium, color = Color(p.ink))
                    }
                }
                val hours = @Composable {
                    Column(Modifier.clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Hours(R.drawable.ic_moon, p.pillFrom, asleep)
                        Hours(R.drawable.ic_sun, p.pillTo, awake)
                    }
                }
                if (largeText(above = 1.15f)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        length(Modifier)
                        hours()
                    }
                } else {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        length(Modifier.weight(1f))
                        hours()
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Onward()
        }
        state.shift?.let {
            val since = shortDate(it.around)
            Text(if (it.later) Brief.Month.later(since) else Brief.Month.earlier(since), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Color(p.ink))
        }
    }
}

/** What a filled and what a hollow night is. */
@Composable
private fun Key() {
    val p = palette
    Row(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        for ((name, theirs) in listOf(Brief.Month.CONFIRMED to true, Brief.Month.ESTIMATED to false)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Canvas(Modifier.size(width = 9.dp, height = 18.dp)) {
                    drawIntoCanvas { ColumnPainter(p, SAMPLE_AXIS, 0f, size.height, density).night(it.nativeCanvas, size.width / 2, size.width, SAMPLE.copy(theirs = theirs)) }
                }
                Text(name, style = MaterialTheme.typography.bodySmall, color = Color(p.soft))
            }
        }
    }
}

/** 23:00 to 07:00 on a clock of just those hours. */
private val SAMPLE = DrawnNight(LocalDate.ofEpochDay(0), 0, 23 * LocalClock.HOUR_MS, 31 * LocalClock.HOUR_MS, 1.0, theirs = true)
private val SAMPLE_AXIS = NightAxis(11 * 60, 19 * 60)

@Composable
private fun Hours(icon: Int, tint: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Symbol(icon, size = 18.dp, tint = tint)
        Text(text, style = MaterialTheme.typography.titleSmall, color = Color(palette.ink), maxLines = 1)
    }
}

/** Seven squares of 48 dp and the hours beside them fill a common phone. */
private val HOURS_WIDTH = 22.dp
private val EDGE = 2.dp
private val PILLS = 78.dp
private val FACE = 24.dp

/** Monday to Sunday; they stay when the weeks scroll under them. */
@Composable
private fun DayLetters() {
    val monday = LocalDate.of(2024, 1, 1)
    Row(Modifier.fillMaxWidth().background(Color(palette.page)).padding(start = HOURS_WIDTH, end = EDGE, top = 4.dp, bottom = 6.dp).clearAndSetSemantics { }) {
        for (day in 0L..6L) Text(dayLetter(monday.plusDays(day)), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Color(palette.soft), textAlign = TextAlign.Center)
    }
}

/**
 * A week: the date, the face its day was given, and under it the night that followed, evening at the top. Reading down a
 * square is reading through the day into the night. The light behind is where sleep usually was at that time.
 */
@Composable
private fun CalendarWeek(days: List<LocalDate?>, state: MonthState, onPick: (LocalDate) -> Unit) {
    val p = palette
    // Behind the nights of a week, so a week without any has none.
    val usual = remember(days, state.nights) { state.usual(days).takeIf { days.any { day -> state.nights[day]?.span != null } } }
    val faces = days.any { it in state.faces }
    // A week without a night is a row of dates and takes no more room than that.
    val nights = days.any { it in state.nights }
    val fonts = rememberFonts()
    val hours = skyScaled(11f, most = 1.4f)
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp)
            .drawWithCache {
                val top = size.height - PILLS.toPx()
                val columns = ColumnPainter(p, state.axis, top, size.height, density)
                val line = Color(faded(p.soft, 0.28f))
                onDrawBehind {
                    if (!nights) return@onDrawBehind
                    // One light and two hours behind the whole week, from edge to edge of the page.
                    drawIntoCanvas { canvas -> if (usual != null) columns.glow(canvas.nativeCanvas, 0f, size.width, usual, 0f) }
                    for ((minute, _) in MARKED) columns.y(minute).let { drawLine(line, Offset(HOURS_WIDTH.toPx(), it), Offset(size.width, it), strokeWidth = 1f) }
                }
            }
            .padding(end = EDGE),
    ) {
        Column(Modifier.width(HOURS_WIDTH).clearAndSetSemantics { }) {
            Text("", style = MaterialTheme.typography.labelMedium)
            if (faces) Spacer(Modifier.height(FACE))
            if (nights) Canvas(Modifier.fillMaxWidth().height(PILLS)) {
                val columns = ColumnPainter(p, state.axis, 0f, size.height, density)
                val small = hours.toPx()
                val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = fonts.regular
                    textSize = small
                    color = p.soft
                    textAlign = Paint.Align.RIGHT
                }
                drawIntoCanvas { canvas ->
                    for ((minute, label) in MARKED) canvas.nativeCanvas.drawText(label, size.width - 4.dp.toPx(), columns.y(minute) + small * 0.36f, text)
                }
            }
        }
        for (day in days) {
            if (day == null) {
                Spacer(Modifier.weight(1f))
                continue
            }
            val night = state.nights[day]
            val face = state.faces[day]
            val spoken = listOfNotNull(
                formatNight(day.toString()),
                Tone.Month.TODAY.takeIf { day == state.today },
                face?.let { Tone.Mind.day(it.pleasant, it.energy, it.tension) },
                // A night that is still to come is not one that was missed.
                night?.let(::spokenNight) ?: Brief.Night.NOTHING.takeIf { day < state.today },
            ).joinToString(". ")
            Column(
                Modifier.weight(1f)
                    .then(if (night != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable { onPick(day) } else Modifier)
                    .clearAndSetSemantics {
                        contentDescription = spoken
                        if (night != null) onClick {
                            onPick(day)
                            true
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    day.dayOfMonth.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (day == state.today) FontWeight.Bold else FontWeight.Normal,
                    color = Color(if (day == state.today) p.accent else if (day > state.today) p.soft else p.ink),
                )
                if (faces) Box(Modifier.height(FACE), contentAlignment = Alignment.Center) { if (face != null) Face(face, FACE) }
                if (nights) Canvas(Modifier.fillMaxWidth().height(PILLS)) {
                    if (night == null) return@Canvas
                    drawIntoCanvas { canvas ->
                        val columns = ColumnPainter(p, state.axis, 0f, size.height, density)
                        if (night.span != null) columns.night(canvas.nativeCanvas, size.width / 2, 14.dp.toPx(), night) else columns.nothing(canvas.nativeCanvas, size.width / 2)
                    }
                }
            }
        }
    }
}

/** Two hours are enough to read the rest by: midnight and six. */
private val MARKED = listOf(12 * 60.0 to "00", 18 * 60.0 to "06")
