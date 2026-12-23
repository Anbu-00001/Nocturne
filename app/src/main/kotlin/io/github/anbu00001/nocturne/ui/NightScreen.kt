package io.github.anbu00001.nocturne.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.core.ribbon.RibbonAxis
import io.github.anbu00001.nocturne.core.ribbon.RibbonNight
import io.github.anbu00001.nocturne.core.time.EveningWindow
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.NightEntity
import io.github.anbu00001.nocturne.data.RibbonNights
import io.github.anbu00001.nocturne.data.SleepReportEntity
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.LocalDate

/** One night on the Night screen. */
data class ShownNight(
    val ribbon: RibbonNight,
    val noSleep: Boolean,
    /** An estimate nobody has answered yet. */
    val canConfirm: Boolean,
    /** Answered by the user on this phone, so the answer can be taken back. */
    val canUndo: Boolean,
    /** On an unsure night, the model's second answer: the user picks instead of agreeing with the first. */
    val rival: RibbonNight? = null,
)

data class NightState(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    /** The evening window is open: the colours dim. */
    val windowOpen: Boolean = false,
    /** Tonight has no sleep yet and its window is open: the screen is about the evening, until a night is picked below. */
    val evening: Boolean = false,
    val night: ShownNight? = null,
    val others: List<RibbonNight> = emptyList(),
    val picked: Boolean = false,
) {
    companion object {
        const val WEEK = 7

        /**
         * What to show of [nights], oldest first. [answers] holds taps the database has not caught up with, so a button
         * answers at once although re-deriving every night takes a moment.
         */
        fun of(
            nights: List<NightEntity>,
            reports: Map<String, SleepReportEntity>,
            now: Long,
            offsetMinutes: Int,
            picked: LocalDate? = null,
            answers: Map<LocalDate, Boolean> = emptyMap(),
        ): NightState {
            val tonight = LocalClock.nightOf(now, offsetMinutes)
            val today = LocalDate.ofEpochDay(Math.floorDiv(LocalClock.localMillis(now, offsetMinutes), LocalClock.DAY_MS))
            val row = nights.lastOrNull { it.dateOfNight == tonight.toString() } ?: nights.lastOrNull()
            val window = row?.let { EveningWindow(it.eveningWindowStartMinute, it.eveningWindowEndMinute) } ?: EveningWindow.PROVISIONAL
            val open = window.contains(LocalClock.minuteOfDay(now, offsetMinutes))
            val judged = nights.filter { RibbonNights.hasVerdict(it) && LocalDate.parse(it.dateOfNight) <= tonight }
            val chosen = picked?.let { date -> judged.lastOrNull { it.dateOfNight == date.toString() } }
            val shown = chosen ?: judged.lastOrNull()
            val evening = open && chosen == null && shown?.dateOfNight != tonight.toString()
            fun ribbon(n: NightEntity) = RibbonNights.bare(n).let { bare -> answers[bare.date]?.let { bare.copy(theirs = it) } ?: bare }
            // The week the shown night is in, or the latest one while it still holds that night.
            val end = shown?.let { s -> judged.indexOf(s).let { i -> if (judged.lastIndex - i < WEEK) judged.lastIndex else i } } ?: -1
            val week = if (end < 0) emptyList() else judged.subList(maxOf(0, end - WEEK + 1), end + 1)
            return NightState(
                loaded = true,
                today = today,
                windowOpen = open,
                evening = evening,
                night = shown?.let { n -> shownNight(n, reports[n.dateOfNight], ribbon(n), answers) },
                others = week.filter { evening || it != shown }.map(::ribbon).reversed(),
                picked = chosen != null,
            )
        }

        private fun shownNight(n: NightEntity, report: SleepReportEntity?, ribbon: RibbonNight, answers: Map<LocalDate, Boolean>): ShownNight {
            val answered = answers[ribbon.date]
            val canConfirm = answered == false || (answered == null && GlanceText.canConfirm(n, report))
            return ShownNight(
                ribbon = ribbon,
                noSleep = n.noSleep,
                canConfirm = canConfirm,
                canUndo = answered == true || (answered == null && report != null),
                rival = if (canConfirm) rivalOf(n, ribbon) else null,
            )
        }

        /** The second answer, offered only where the first is a low-confidence guess at a sleep. */
        fun rivalOf(n: NightEntity, ribbon: RibbonNight = RibbonNights.bare(n)): RibbonNight? {
            val onset = n.rivalSleepOnset ?: return null
            val wake = n.rivalWakeTime ?: return null
            if (n.noSleep || n.confidence >= LOW_CONFIDENCE) return null
            return ribbon.copy(onsetTs = onset, wakeTs = wake, theirs = false)
        }
    }
}

class NightViewModel(private val app: NocturneApp) : ViewModel() {
    private val picked = MutableStateFlow<LocalDate?>(null)
    private val answers = MutableStateFlow<Map<LocalDate, Boolean>>(emptyMap())
    private val clock = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(LocalClock.MINUTE_MS)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<NightState> = combine(clock, app.database.sleep().observeNights(), picked, answers, ::Inputs)
        .mapLatest { (now, nights, date, taps) ->
            val reports = app.database.sleep().reports().associateBy { it.dateOfNight }
            val state = NightState.of(nights, reports, now, currentOffsetMinutes(now), date, taps)
            val shown = state.night ?: return@mapLatest state
            val withUse = nights.last { it.dateOfNight == shown.ribbon.date.toString() }.let { RibbonNights(app.database, app.deviceProfile.sleepConfig()).of(it) }
            state.copy(night = shown.copy(ribbon = shown.ribbon.copy(use = withUse.use)))
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NightState())

    private data class Inputs(val now: Long, val nights: List<NightEntity>, val date: LocalDate?, val taps: Map<LocalDate, Boolean>)

    fun pick(date: LocalDate?) {
        picked.value = date
    }

    fun right(night: RibbonNight) = answer(night.date, true) { app.confirmSleepEstimate(night.date.toString()) }

    fun choose(night: RibbonNight) {
        val onset = night.onsetTs ?: return
        val wake = night.wakeTs ?: return
        app.chooseSleep(night.date.toString(), onset, wake, night.offsetMinutes)
    }

    fun undo(night: RibbonNight) = answer(night.date, false) { app.removeSleepReport(night.date.toString()) }

    fun noSleep(night: RibbonNight) {
        app.saveNoSleepReport(night.date.toString(), night.offsetMinutes)
    }

    fun save(date: LocalDate, onsetTs: Long, wakeTs: Long, offsetMinutes: Int, latency: Int?) {
        app.saveSleepReport(date.toString(), onsetTs, wakeTs, offsetMinutes, latency)
    }

    /** Shows the tap at once and lets go of it when the database has it. */
    private fun answer(date: LocalDate, theirs: Boolean, work: () -> kotlinx.coroutines.Job) {
        answers.update { it + (date to theirs) }
        work().invokeOnCompletion { answers.update { it - date } }
    }
}

@Composable
fun NightScreen(app: NocturneApp, fixAtOnce: Boolean, onDetails: (LocalDate) -> Unit) {
    val vm = viewModel { NightViewModel(app) }
    val state by vm.state.collectAsStateWithLifecycle()
    // The widget's pencil lands here with the night already open for fixing; saveable, so a rotation does not reopen it.
    var fixing by rememberSaveable { mutableStateOf(fixAtOnce) }
    val night = state.night
    BackHandler(enabled = state.picked && !fixing) { vm.pick(null) }

    if (fixing && night != null) {
        FixNight(
            app = app,
            night = night.ribbon,
            onSave = { onset, wake, latency ->
                fixing = false
                vm.save(night.ribbon.date, onset, wake, night.ribbon.offsetMinutes, latency)
            },
            onNoSleep = {
                fixing = false
                vm.noSleep(night.ribbon)
            },
            onCancel = { fixing = false },
        )
        return
    }
    NightContent(
        state = state,
        onRight = vm::right,
        onChoose = vm::choose,
        onFix = { fixing = true },
        onUndo = vm::undo,
        onNoSleep = vm::noSleep,
        onPick = vm::pick,
        onDetails = onDetails,
        evening = { EveningPanel(app) },
    )
}

/** Everything the Night screen draws, from [state] alone, so a test can draw it too. */
@Composable
fun NightContent(
    state: NightState,
    onRight: (RibbonNight) -> Unit = {},
    onChoose: (RibbonNight) -> Unit = {},
    onFix: () -> Unit = {},
    onUndo: (RibbonNight) -> Unit = {},
    onNoSleep: (RibbonNight) -> Unit = {},
    onPick: (LocalDate) -> Unit = {},
    onDetails: (LocalDate) -> Unit = {},
    evening: @Composable () -> Unit = {},
) {
    if (!state.loaded) return
    val scroll = rememberScrollState()
    // A night picked at the bottom of the page is drawn at the top of it.
    LaunchedEffect(state.night?.ribbon?.date, state.evening) { scroll.animateScrollTo(0) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 24.dp)) {
        val night = state.night
        when {
            state.evening -> evening()
            night == null -> Empty()
            night.rival != null -> WhichNight(night.ribbon, night.rival, onRight, onChoose, onFix, onNoSleep)
            else -> OneNight(night, onRight, onFix, onUndo, onDetails)
        }
        if (state.others.isNotEmpty()) {
            Spacer(Modifier.height(36.dp))
            val axis = remember(state.others) { RibbonAxis.of(state.others) }
            for (other in state.others) SmallNight(other, axis) { onPick(other.date) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Empty() {
    Spacer(Modifier.height(36.dp))
    Text(Brief.Night.EMPTY, style = MaterialTheme.typography.displaySmall)
    Spacer(Modifier.height(8.dp))
    Text(Brief.Night.EMPTY_HINT, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(36.dp))
    Ribbon(null, RibbonAxis.USUAL, 64.dp)
    Spacer(Modifier.height(8.dp))
    HourAxis(RibbonAxis.USUAL)
}

@Composable
private fun OneNight(night: ShownNight, onRight: (RibbonNight) -> Unit, onFix: () -> Unit, onUndo: (RibbonNight) -> Unit, onDetails: (LocalDate) -> Unit) {
    val ribbon = night.ribbon
    val axis = remember(ribbon) { RibbonAxis.of(listOf(ribbon)) }
    Spacer(Modifier.height(20.dp))
    Text(if (night.noSleep) Brief.Night.NO_SLEEP else lengthText(ribbon), style = MaterialTheme.typography.displayLarge)
    if (!night.noSleep) Text(rangeText(ribbon), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(32.dp))
    val spoken = spokenNight(ribbon)
    Column(
        Modifier
            .clickable(onClickLabel = Brief.Nav.DETAILS) { onDetails(ribbon.date) }
            .semantics(mergeDescendants = true) { contentDescription = spoken },
    ) {
        Ribbon(ribbon, axis, 64.dp)
        Spacer(Modifier.height(8.dp))
        HourAxis(axis)
    }
    Spacer(Modifier.height(28.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (night.canConfirm) {
            Button(onClick = { onRight(ribbon) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(Brief.Night.RIGHT, style = MaterialTheme.typography.titleMedium)
            }
        }
        QuietButton(Brief.Night.FIX, Modifier.weight(1f), onFix)
        if (night.canUndo) QuietButton(Brief.Night.UNDO, Modifier.weight(1f)) { onUndo(ribbon) }
    }
    TextButton(onClick = { onDetails(ribbon.date) }, Modifier.padding(top = 4.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
        Text(Brief.Nav.DETAILS, Modifier.widthIn(min = 58.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WhichNight(
    first: RibbonNight,
    second: RibbonNight,
    onRight: (RibbonNight) -> Unit,
    onChoose: (RibbonNight) -> Unit,
    onFix: () -> Unit,
    onNoSleep: (RibbonNight) -> Unit,
) {
    val axis = remember(first, second) { RibbonAxis.of(listOf(first, second)) }
    Spacer(Modifier.height(28.dp))
    Text(Brief.Night.WHICH, style = MaterialTheme.typography.displaySmall)
    Spacer(Modifier.height(28.dp))
    // Earliest first, not likeliest first: the order must not hint at an answer.
    for (option in listOf(first, second).sortedBy { it.onsetTs }) {
        OutlinedCard(
            onClick = { if (option === first) onRight(first) else onChoose(option) },
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(rangeText(option), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    Text(lengthText(option), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(14.dp))
                // Drawn crisp: each card is an answer to agree with, not an estimate of one.
                Ribbon(option.copy(theirs = true, use = emptyList()), axis, 32.dp, Modifier.clearAndSetSemantics { })
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        QuietButton(Brief.Night.NEITHER, Modifier.weight(1f), onFix)
        QuietButton(Brief.Night.NO_SLEEP, Modifier.weight(1f)) { onNoSleep(first) }
    }
}

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 56.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SmallNight(night: RibbonNight, axis: RibbonAxis, onClick: () -> Unit) {
    val spoken = "${formatNight(night.date.toString())}. ${spokenNight(night)}"
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .clearAndSetSemantics { contentDescription = spoken }
            .heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(dayLetter(night.date), Modifier.width(26.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Ribbon(night, axis, 14.dp, color = MaterialTheme.colorScheme.primaryContainer)
    }
}

fun lengthText(night: RibbonNight): String {
    val onset = night.onsetTs ?: return Brief.Night.NO_SLEEP
    val wake = night.wakeTs ?: return Brief.Night.NO_SLEEP
    return Tone.duration(wake - onset)
}

fun rangeText(night: RibbonNight): String {
    val onset = night.onsetTs ?: return ""
    val wake = night.wakeTs ?: return ""
    return Brief.range(clockText(onset, night.offsetMinutes), clockText(wake, night.offsetMinutes))
}

/** A ribbon for a screen reader: the soft and the crisp edge in words. */
fun spokenNight(night: RibbonNight): String {
    val onset = night.onsetTs ?: return Brief.Night.NO_SLEEP
    val wake = night.wakeTs ?: return Brief.Night.NO_SLEEP
    val from = clockText(onset, night.offsetMinutes)
    val to = clockText(wake, night.offsetMinutes)
    return if (night.theirs) Tone.Sleep.reported(from, to) else Tone.Widget.estimated(from, to, confidenceLabel(night.confidence.toFloat()))
}
