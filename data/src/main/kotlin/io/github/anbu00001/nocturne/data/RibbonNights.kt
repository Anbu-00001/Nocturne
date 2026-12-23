package io.github.anbu00001.nocturne.data

import io.github.anbu00001.nocturne.core.ribbon.RibbonNight
import io.github.anbu00001.nocturne.core.sleep.SleepConfig
import io.github.anbu00001.nocturne.core.sleep.SleepNights
import io.github.anbu00001.nocturne.core.sleep.SleepSource
import io.github.anbu00001.nocturne.core.time.LocalClock
import java.time.LocalDate

/** Nights in the shape the app and the widgets draw, with the phone use inside each. Read, never stored. */
class RibbonNights(private val db: NocturneDatabase, private val config: SleepConfig) {

    suspend fun of(nights: List<NightEntity>): List<RibbonNight> = nights.map { of(it) }

    suspend fun of(night: NightEntity): RibbonNight {
        val bare = bare(night)
        val onset = bare.onsetTs ?: return bare
        val wake = bare.wakeTs ?: return bare
        // An hour of lead: a session that began before the onset can still reach past it.
        val use = SleepNights.phoneUse(db.sessions().startingBetween(onset - LocalClock.HOUR_MS, wake).map { it.toNightSession() }, config)
        return bare.copy(use = use.filter { it.first < wake && it.last > onset })
    }

    /** Every moment the phone was picked up or put down around [night], in minutes after its noon: what a dragged edge catches on. */
    suspend fun moments(night: RibbonNight, fromMinute: Int, toMinute: Int): List<Double> {
        val sessions = db.sessions().startingBetween(night.ts(fromMinute.toDouble()), night.ts(toMinute.toDouble()))
        return SleepNights.phoneUse(sessions.map { it.toNightSession() }, config)
            .flatMap { listOf(night.minute(it.first), night.minute(it.last)) }
            .distinct().sorted()
    }

    companion object {
        /** The night's times without its phone use, which needs no reading. */
        fun bare(night: NightEntity) = RibbonNight(
            date = LocalDate.parse(night.dateOfNight),
            offsetMinutes = night.utcOffsetMinutes,
            onsetTs = night.estimatedSleepOnset.takeUnless { night.noSleep },
            wakeTs = night.estimatedWakeTime.takeUnless { night.noSleep },
            confidence = night.confidence.toDouble(),
            theirs = night.source == SleepSource.USER_REPORTED,
        )

        /** A night with something to show: times, or no sleep at all. */
        fun hasVerdict(night: NightEntity) = night.noSleep || (night.estimatedSleepOnset != null && night.estimatedWakeTime != null)
    }
}
