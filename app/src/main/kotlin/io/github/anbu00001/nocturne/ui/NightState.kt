package io.github.anbu00001.nocturne.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.NightCue
import io.github.anbu00001.nocturne.core.night.WeekStrip
import io.github.anbu00001.nocturne.core.time.EveningWindow
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.DrawnNights
import io.github.anbu00001.nocturne.data.NightEntity
import io.github.anbu00001.nocturne.data.SleepReportEntity
import io.github.anbu00001.nocturne.data.answered
import io.github.anbu00001.nocturne.data.takenBack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** One night on the screen and the widgets. */
data class ShownNight(
    val drawn: DrawnNight,
    val noSleep: Boolean,
    /** An estimate nobody has answered yet. */
    val canConfirm: Boolean,
    /** Answered by the user on this phone, so the answer can be taken back. */
    val canUndo: Boolean,
    /** On an unsure night, the model's second answer: the user picks instead of agreeing with the first. */
    val rival: DrawnNight? = null,
    /** What was noticed around it, in time order; empty for a night of which only the times were kept. */
    val cues: List<NightCue> = emptyList(),
)

/** A place in the week strip: a night, or a day without one. */
data class WeekDay(val date: LocalDate, val night: DrawnNight?)

/**
 * What was said about a night moments ago, shown at once although a harvest may hold the database a while longer. No two are
 * equal, so that the end of an earlier answer never takes a later one away.
 */
sealed interface Answer {
    fun on(night: NightEntity): NightEntity

    class Times(private val onsetTs: Long, private val wakeTs: Long) : Answer {
        override fun on(night: NightEntity) = night.answered(onsetTs, wakeTs)
    }

    class NoSleep : Answer {
        override fun on(night: NightEntity) = night.answered(null, null)
    }

    class TakenBack : Answer {
        override fun on(night: NightEntity) = night.takenBack()
    }
}

data class NightState(
    val loaded: Boolean = false,
    val now: Long = 0,
    val today: LocalDate = LocalDate.now(),
    val window: EveningWindow = EveningWindow.PROVISIONAL,
    /** The evening window is open: the colours are the evening's. */
    val windowOpen: Boolean = false,
    /** The window is open and tonight has no sleep yet: what matters now is the evening. */
    val evening: Boolean = false,
    /** That, and a new day has begun already: whoever looks now may be still up, or up again. */
    val late: Boolean = false,
    val night: ShownNight? = null,
    val week: List<WeekDay> = emptyList(),
    val picked: Boolean = false,
) {
    companion object {
        /** What to show of [nights], oldest first. [answers] holds what the database has not caught up with. */
        fun of(
            nights: List<NightEntity>,
            reports: Map<String, SleepReportEntity>,
            now: Long,
            offsetMinutes: Int,
            picked: LocalDate? = null,
            answers: Map<LocalDate, Answer> = emptyMap(),
        ): NightState {
            val tonight = LocalClock.nightOf(now, offsetMinutes)
            val minute = LocalClock.minuteOfDay(now, offsetMinutes)
            val row = nights.lastOrNull { it.dateOfNight == tonight.toString() } ?: nights.lastOrNull()
            val window = row?.let { EveningWindow(it.eveningWindowStartMinute, it.eveningWindowEndMinute) } ?: EveningWindow.PROVISIONAL
            val open = window.contains(minute)
            val judged = nights.associateBy { LocalDate.parse(it.dateOfNight) }.filterKeys { it <= tonight }
                .mapValues { (date, n) -> answers[date]?.on(n) ?: n }.filterValues(DrawnNights::hasVerdict)
            val latest = judged.keys.maxOrNull()
            val shown = picked?.takeIf { it in judged } ?: latest
            val evening = open && latest != tonight && !window.openSinceMorning(minute)
            return NightState(
                loaded = true,
                now = now,
                today = LocalDate.ofEpochDay(Math.floorDiv(LocalClock.localMillis(now, offsetMinutes), LocalClock.DAY_MS)),
                window = window,
                windowOpen = open,
                evening = evening,
                late = evening && CheckIn.dayOf(now, offsetMinutes) != tonight,
                night = shown?.let { date -> judged.getValue(date).let { shownNight(it, reports[it.dateOfNight], answers[date]) } },
                week = if (latest == null || shown == null) emptyList() else WeekStrip.dates(latest, shown).map { WeekDay(it, judged[it]?.let(DrawnNights::bare)) },
                picked = shown != latest,
            )
        }

        private fun shownNight(n: NightEntity, report: SleepReportEntity?, answer: Answer?): ShownNight {
            val canConfirm = GlanceText.canConfirm(n, report.takeIf { answer == null })
            return ShownNight(
                drawn = DrawnNights.bare(n),
                noSleep = n.noSleep,
                canConfirm = canConfirm,
                canUndo = if (answer == null) report != null else answer !is Answer.TakenBack,
                rival = if (canConfirm) rivalOf(n) else null,
            )
        }

        /** The second answer, offered only where the first is a low-confidence guess at a sleep. */
        fun rivalOf(n: NightEntity, drawn: DrawnNight = DrawnNights.bare(n)): DrawnNight? {
            val onset = n.rivalSleepOnset ?: return null
            val wake = n.rivalWakeTime ?: return null
            if (n.noSleep || n.confidence >= LOW_CONFIDENCE) return null
            return drawn.copy(onsetTs = onset, wakeTs = wake, theirs = false)
        }
    }
}

class NightViewModel(private val app: NocturneApp) : ViewModel() {
    private val picked = MutableStateFlow<LocalDate?>(null)
    private val answers = MutableStateFlow<Map<LocalDate, Answer>>(emptyMap())
    private val clock = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(LocalClock.MINUTE_MS)
        }
    }

    private class Story(val night: NightEntity, val use: List<LongRange>, val cues: List<NightCue>)

    /** The stories read so far, so that going back to a night shows its own at once. Only the flow below touches it. */
    private val stories = HashMap<LocalDate, Story>()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<NightState> = combine(clock, app.database.sleep().observeNights(), picked, answers, ::Inputs)
        .transformLatest { (now, nights, date, taps) ->
            val reports = app.database.sleep().reports().associateBy { it.dateOfNight }
            val state = NightState.of(nights, reports, now, currentOffsetMinutes(now), date, taps)
            val shown = state.night
            if (shown == null) {
                emit(state)
                return@transformLatest
            }
            fun with(story: Story?) = if (story == null) state else state.copy(night = shown.copy(drawn = shown.drawn.copy(use = story.use), cues = story.cues))
            val row = nights.last { it.dateOfNight == shown.drawn.date.toString() }
            val known = stories[shown.drawn.date]
            // The night itself first: its story takes several reads more.
            emit(with(known))
            if (known?.night == row) return@transformLatest
            val story = Story(row, DrawnNights(app.database, app.deviceProfile.sleepConfig()).of(row).use, app.nightStories.of(row))
            stories[shown.drawn.date] = story
            emit(with(story))
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NightState())

    private data class Inputs(val now: Long, val nights: List<NightEntity>, val date: LocalDate?, val taps: Map<LocalDate, Answer>)

    fun pick(date: LocalDate?) {
        picked.value = date
    }

    /** Yes to the times on the screen, or one of the two readings of an unsure night. */
    fun right(night: DrawnNight) {
        val given = night.onsetTs?.let { onset -> night.wakeTs?.let { Answer.Times(onset, it) } } ?: Answer.NoSleep()
        answer(night.date, given, app.agree(night.date.toString(), night.onsetTs, night.wakeTs, night.offsetMinutes))
    }

    fun undo(night: DrawnNight) = answer(night.date, Answer.TakenBack(), app.removeSleepReport(night.date.toString()))

    fun noSleep(night: DrawnNight) = answer(night.date, Answer.NoSleep(), app.saveNoSleepReport(night.date.toString(), night.offsetMinutes))

    fun save(date: LocalDate, onsetTs: Long, wakeTs: Long, offsetMinutes: Int, latency: Int?) =
        answer(date, Answer.Times(onsetTs, wakeTs), app.saveSleepReport(date.toString(), onsetTs, wakeTs, offsetMinutes, latency))

    /** Shows [given] at once and lets go of it when [work] is done and the nights it derived have been read. */
    private fun answer(date: LocalDate, given: Answer, work: Job) {
        answers.update { it + (date to given) }
        viewModelScope.launch {
            work.join()
            delay(READ_AGAIN_MS)
            answers.update { if (it[date] === given) it - date else it }
        }
    }

    private companion object {
        const val READ_AGAIN_MS = 400L
    }
}
