package io.github.anbu00001.nocturne.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.hold
import io.github.anbu00001.nocturne.ui.currentOffsetMinutes
import kotlinx.coroutines.Job
import java.time.LocalDate

/**
 * Everything one tap on a widget says, written into the address of its intent. To Android two pending intents that differ in
 * their extras alone are one, and a redraw would put its own into those still on the screen: a Yes pressed in that moment
 * would answer for times nobody had read.
 */
internal data class WidgetTap(
    val does: Does,
    /** The night or the day it is about. */
    val about: LocalDate,
    /** The times that were shown; null for a night shown as one without sleep. */
    val onsetTs: Long? = null,
    val wakeTs: Long? = null,
    val offsetMinutes: Int = 0,
    val pleasant: Int = 0,
    /** 0 on the first of a check-in's two taps. */
    val energy: Int = 0,
    /** When the good night was said that this takes back. */
    val saidAt: Long = 0,
    /** When the evening this was drawn in is over, if it was one. */
    val until: Long = 0,
    /** Drawn without a word that says what a press does. */
    val wordless: Boolean = false,
) {
    enum class Does { RIGHT, UNDO, FEEL, GOOD_NIGHT, TAKE_BACK }

    fun address(): Uri = Uri.Builder().scheme("nocturne").authority("widget").appendPath(does.name).appendPath(about.toString()).apply {
        for ((name, value) in listOf("onset" to onsetTs, "wake" to wakeTs, "offset" to offsetMinutes, "pleasant" to pleasant, "energy" to energy, "said" to saidAt, "until" to until, "wordless" to wordless)) {
            if (value != null) appendQueryParameter(name, value.toString())
        }
    }.build()

    companion object {
        fun of(address: Uri): WidgetTap? {
            val (does, about) = address.pathSegments.takeIf { it.size == 2 } ?: return null
            fun number(name: String): Long? = address.getQueryParameter(name)?.toLongOrNull()
            return WidgetTap(
                Does.entries.firstOrNull { it.name == does } ?: return null, LocalDate.parse(about),
                onsetTs = number("onset"), wakeTs = number("wake"), offsetMinutes = (number("offset") ?: 0).toInt(),
                pleasant = (number("pleasant") ?: 0).toInt(), energy = (number("energy") ?: 0).toInt(),
                saidAt = number("said") ?: 0, until = number("until") ?: 0, wordless = address.getQueryParameter("wordless") == "true",
            )
        }
    }
}

/**
 * A tap on a widget that answers something. Not exported: only a PendingIntent Nocturne made itself reaches it, so no other
 * app on the phone can answer. What it is about rides along, times and all, so one on a widget drawn before the next night's
 * verdict arrived still answers for the night it was showing.
 *
 * A home screen can be hours old. A tap that belonged to an evening now over stores nothing and brings the picture up to date.
 */
class WidgetTapReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as NocturneApp
        val tap = intent.data?.let(WidgetTap::of) ?: return
        val now = System.currentTimeMillis()
        val offset = currentOffsetMinutes(now)
        val work = when (tap.does) {
            WidgetTap.Does.RIGHT -> app.agree(tap.about.toString(), tap.onsetTs, tap.wakeTs, tap.offsetMinutes)
            WidgetTap.Does.UNDO -> app.removeSleepReport(tap.about.toString())
            WidgetTap.Does.GOOD_NIGHT -> if (saysGoodNight(tap, now, offset)) app.sayGoodNight() else app.harvestNow()
            WidgetTap.Does.TAKE_BACK -> if (now - tap.saidAt in 0 until WidgetState.UNDO_MS) app.takeBackGoodNight(tap.about) else app.harvestNow()
            WidgetTap.Does.FEEL -> feel(app, tap, now, offset)
        }
        hold(app, work)
    }

    /**
     * Not for an evening gone by; and once a new day has begun a moon without a word on it was more likely pressed to see how
     * the night went than to begin one.
     */
    private fun saysGoodNight(tap: WidgetTap, now: Long, offset: Int): Boolean =
        now < tap.until && tap.about == LocalClock.nightOf(now, offset) && (!tap.wordless || tap.about == CheckIn.dayOf(now, offset))

    /** The first tap is only remembered, the second makes it an answer. One on faces left standing from another day is about no day now. */
    private fun feel(app: NocturneApp, tap: WidgetTap, now: Long, offset: Int): Job {
        val day = tap.about
        val asked = day == CheckIn.dayOf(now, offset) || now < tap.until && day == LocalClock.nightOf(now, offset)
        if (tap.pleasant !in 1..5 || !asked) return Widgets.refresh(app)
        if (tap.energy in 1..5) {
            HalfAnswer.write(app, day, null)
            return app.saveCheckIn(CheckIn(tap.pleasant, tap.energy), day)
        }
        HalfAnswer.write(app, day, tap.pleasant)
        return Widgets.refresh(app)
    }
}
