package io.github.anbu00001.nocturne.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.core.detect.SentinelResult
import io.github.anbu00001.nocturne.core.ribbon.MonthFigures
import io.github.anbu00001.nocturne.core.ribbon.RibbonAxis
import io.github.anbu00001.nocturne.core.ribbon.RibbonNight
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.RibbonNights
import io.github.anbu00001.nocturne.data.Sentinels
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** A line of the stack: a night, a day nothing was recorded on, a longer hole in the record, or a month's name. */
sealed interface MonthRow {
    data class Night(val ribbon: RibbonNight, val showDate: Boolean) : MonthRow
    data class Missing(val date: LocalDate) : MonthRow
    data class Hole(val after: LocalDate) : MonthRow
    data class Title(val month: LocalDate) : MonthRow

    companion object {
        private const val LONGEST_DRAWN_GAP = 3

        /** Newest first. A few missing days keep their place, so a drift stays true to scale; a longer hole is closed up. */
        fun of(nights: List<RibbonNight>): List<MonthRow> = buildList {
            var last: LocalDate? = null
            for (night in nights.sortedByDescending { it.date }) {
                val before = last
                if (before != null) {
                    val missing = generateSequence(before.minusDays(1)) { it.minusDays(1) }.takeWhile { it > night.date }.toList()
                    if (missing.size > LONGEST_DRAWN_GAP) add(Hole(before)) else missing.forEach { add(Missing(it)) }
                }
                if (before?.withDayOfMonth(1) != night.date.withDayOfMonth(1)) add(Title(night.date.withDayOfMonth(1)))
                add(Night(night, showDate = before == null || night.date.dayOfMonth % 7 == 1))
                last = night.date
            }
        }
    }
}

@Composable
fun MonthScreen(app: NocturneApp, onPick: (LocalDate) -> Unit, onDetails: () -> Unit) {
    val nights by remember { app.database.sleep().observeNights() }.collectAsStateWithLifecycle(null)
    val loaded = nights ?: return
    var shift by remember { mutableStateOf<LocalDate?>(null) }
    LaunchedEffect(loaded) {
        val report = withContext(Dispatchers.IO) { Sentinels(app.database, app.deviceProfile.sleepConfig()).assess() }
        shift = (report.onset as? SentinelResult.Shift)?.around
    }
    val ribbons = remember(loaded) { loaded.filter(RibbonNights::hasVerdict).map(RibbonNights::bare) }
    MonthContent(ribbons, shift, onPick, onDetails)
}

private const val FIGURE_NIGHTS = 28

@Composable
fun MonthContent(nights: List<RibbonNight>, shift: LocalDate? = null, onPick: (LocalDate) -> Unit = {}, onDetails: () -> Unit = {}) {
    val rows = remember(nights) { MonthRow.of(nights) }
    val recent = remember(nights) { nights.filter { it.onsetTs != null }.takeLast(FIGURE_NIGHTS) }
    val figures = remember(recent) { MonthFigures.of(recent) }
    val axis = remember(nights) { RibbonAxis.of(nights) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Spacer(Modifier.height(8.dp))
        if (figures == null) {
            Text(Brief.Month.PENDING, color = muted)
        } else {
            Text(Tone.duration((figures.usualSleepMinutes * LocalClock.MINUTE_MS).toLong()), style = MaterialTheme.typography.displaySmall)
            Text(Brief.Month.half(minuteText(figures.onsetFrom), minuteText(figures.onsetTo)), color = muted)
        }
        if (shift != null) Text(Brief.Month.shift(shortDate(shift)), color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 8.dp)) {
            items(rows) { row ->
                when (row) {
                    is MonthRow.Night -> StackedNight(row, axis) { onPick(row.ribbon.date) }
                    is MonthRow.Missing -> Row(Modifier.height(ROW_HEIGHT), verticalAlignment = Alignment.CenterVertically) { Spacer(Modifier.width(DATE_WIDTH)) }
                    is MonthRow.Hole -> Spacer(Modifier.height(20.dp))
                    is MonthRow.Title -> Text(
                        row.month.format(monthFormat),
                        Modifier.padding(start = DATE_WIDTH, top = 10.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = muted,
                    )
                }
            }
        }
        HourAxis(axis, Modifier.padding(start = DATE_WIDTH))
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onDetails).heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(Brief.Nav.DETAILS, Modifier.weight(1f), color = muted)
            Icon(painterResource(R.drawable.ic_forward), contentDescription = null, Modifier.size(20.dp), tint = muted)
        }
    }
}

private val DATE_WIDTH = 28.dp
private val ROW_HEIGHT = 18.dp
private val monthFormat = DateTimeFormatter.ofPattern("MMMM")

@Composable
private fun StackedNight(row: MonthRow.Night, axis: RibbonAxis, onClick: () -> Unit) {
    val night = row.ribbon
    val spoken = "${formatNight(night.date.toString())}. ${spokenNight(night)}"
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).clearAndSetSemantics { contentDescription = spoken }.heightIn(min = ROW_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (row.showDate) night.date.dayOfMonth.toString() else "", Modifier.width(DATE_WIDTH), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Ribbon(night, axis, 13.dp, color = MaterialTheme.colorScheme.primaryContainer)
    }
}
