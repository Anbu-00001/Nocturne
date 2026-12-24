package io.github.anbu00001.nocturne.widget

import android.content.Context
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.Moment
import io.github.anbu00001.nocturne.core.night.MonthFigures
import io.github.anbu00001.nocturne.core.night.UsualHours
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.CheckIns
import io.github.anbu00001.nocturne.data.DrawnNights
import io.github.anbu00001.nocturne.data.GoodNights
import io.github.anbu00001.nocturne.ui.NightState
import io.github.anbu00001.nocturne.ui.ShownNight
import io.github.anbu00001.nocturne.ui.alarmAhead
import io.github.anbu00001.nocturne.ui.currentOffsetMinutes
import io.github.anbu00001.nocturne.ui.nightTitle
import java.time.LocalDate

/** What every widget draws from, whatever its kind and size. */
data class WidgetState(
    /** The day a check-in given now is about; while the evening lasts also the night ahead ([CheckIn.dayAsked]). */
    val today: LocalDate,
    val offsetMinutes: Int = 0,
    val moment: Moment = Moment.NIGHT,
    /** The evening window is open, which lasts until the usual waking: the evening's colours. */
    val evening: Boolean = false,
    /** It is open and tonight has no sleep yet, so it is the evening and not the early morning. */
    val beforeSleep: Boolean = false,
    /** That, and a new day has begun already: whoever looks now may be still up, or up again. */
    val late: Boolean = false,
    val night: ShownNight? = null,
    /** Answered from here or the app moments ago: Undo is offered until the next redraw after that. */
    val justAnswered: Boolean = false,
    /** The nights with a verdict among the last [COLUMNS] days, oldest first. */
    val nights: List<DrawnNight> = emptyList(),
    val usual: UsualHours? = null,
    val figures: MonthFigures? = null,
    /** Every answered day. */
    val faces: Map<LocalDate, CheckIn> = emptyMap(),
    /** The first of a check-in's two taps, until the second: nothing is stored on half an answer. */
    val halfAnswer: Int? = null,
    val saidAt: Long? = null,
    /** Good night was said moments ago, so a slip can be taken back here. */
    val justSaid: Boolean = false,
    val alarmAt: Long? = null,
    /** When the evening is over that was on when this was read. */
    val until: Long = 0,
) {
    val checkIn: CheckIn? get() = faces[today]

    /** What the night is called when it is not last night's, because nothing is known of that one: which it is must then be said. */
    val olderNight: String? get() = night?.drawn?.date?.takeIf { it < today.minusDays(1) }?.let { nightTitle(it, today) }

    /** The evening is on and today has no answer; or no day ever had one, and the question is what this widget is for. */
    val asksAboutDay: Boolean get() = checkIn == null && (beforeSleep || faces.isEmpty())

    companion object {
        const val COLUMNS = 28
        const val UNDO_MS = 15 * LocalClock.MINUTE_MS

        suspend fun load(app: NocturneApp, now: Long): WidgetState {
            val offset = currentOffsetMinutes(now)
            val tonight = LocalClock.nightOf(now, offset)
            val nights = app.database.sleep().nights()
            val reports = app.database.sleep().reports().associateBy { it.dateOfNight }
            val state = NightState.of(nights, reports, now, offset)
            val today = CheckIn.dayAsked(now, offset, state.evening)
            val faces = CheckIns(app.database).all(offset).associate { it.day to it.checkIn }
            val saidAt = GoodNights(app.database).byNight()[tonight].takeIf { state.evening }
            val drawn = nights.filter(DrawnNights::hasVerdict).map(DrawnNights::bare)
            val slept = drawn.filter { it.span != null }
            val report = state.night?.let { reports[it.drawn.date.toString()] }
            val shown = state.night?.let { night ->
                val row = nights.last { it.dateOfNight == night.drawn.date.toString() }
                night.copy(drawn = night.drawn.copy(use = DrawnNights(app.database, app.deviceProfile.sleepConfig()).of(row).use))
            }
            val answeredAt = report?.takeIf { it.confirmed }?.reportedAt
            return WidgetState(
                today = today,
                offsetMinutes = offset,
                moment = Moment.at(
                    windowOpen = state.windowOpen, tonightKnown = !state.evening, dayAnswered = today in faces, saidGoodNight = saidAt != null,
                    nightOpen = shown?.canConfirm == true,
                    openForMinutes = Math.floorMod(LocalClock.minuteOfDay(now, offset) - state.window.startMinute, LocalClock.MINUTES_PER_DAY),
                ),
                evening = state.windowOpen,
                beforeSleep = state.evening,
                late = state.late,
                night = shown,
                justAnswered = answeredAt != null && now - answeredAt in 0 until UNDO_MS,
                nights = drawn.filter { it.date > tonight.minusDays(COLUMNS + 1L) },
                usual = UsualHours.of(drawn),
                figures = MonthFigures.of(slept.takeLast(UsualHours.NIGHTS)),
                faces = faces,
                halfAnswer = HalfAnswer.read(app, today).takeIf { today !in faces },
                saidAt = saidAt,
                justSaid = saidAt != null && now - saidAt in 0 until UNDO_MS,
                alarmAt = if (state.evening) alarmAhead(app, app.clockPackages, now) else null,
                until = if (state.evening) state.window.closesAt(now, offset) else 0,
            )
        }
    }
}

/** The first tap of a widget's check-in, kept beside the day it is about, outside the database: only a whole answer goes there. */
internal object HalfAnswer {
    private const val KEY = "widgetHalfAnswer"

    fun read(context: Context, day: LocalDate): Int? {
        val stored = prefs(context).getString(KEY, null)?.split(' ') ?: return null
        return stored.takeIf { it.size == 2 && it[0] == day.toString() }?.get(1)?.toIntOrNull()?.takeIf { it in 1..5 }
    }

    fun write(context: Context, day: LocalDate, pleasant: Int?) = prefs(context).edit().apply {
        if (pleasant == null) remove(KEY) else putString(KEY, "$day $pleasant")
    }.apply()

    private fun prefs(context: Context) = context.getSharedPreferences(NocturneApp.PREFS, Context.MODE_PRIVATE)
}
