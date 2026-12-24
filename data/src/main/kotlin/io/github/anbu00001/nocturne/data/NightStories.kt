package io.github.anbu00001.nocturne.data

import io.github.anbu00001.nocturne.core.event.EventType
import io.github.anbu00001.nocturne.core.glance.WakeTrigger
import io.github.anbu00001.nocturne.core.laptop.LaptopActivity
import io.github.anbu00001.nocturne.core.night.AlarmRing
import io.github.anbu00001.nocturne.core.night.AppUse
import io.github.anbu00001.nocturne.core.night.NightCue
import io.github.anbu00001.nocturne.core.night.NightCues
import io.github.anbu00001.nocturne.core.sleep.SleepConfig
import io.github.anbu00001.nocturne.core.sleep.SleepNights
import java.time.LocalDate

/**
 * What the phone and the laptop noticed around a night ([NightCues]), gathered from tables that already hold it. Read, never
 * stored, and empty for a restored night, which came back as times only.
 *
 * [quiet] are packages that never name a moment: the home screen and the system's own, this app, which the morning's question
 * itself opens, and the clock apps, which have a cue of their own.
 */
class NightStories(private val db: NocturneDatabase, private val config: SleepConfig, private val clockPackages: List<String>, private val quiet: Set<String>) {

    suspend fun of(night: NightEntity): List<NightCue> {
        val drawn = DrawnNights(db, config).of(night)
        val onset = drawn.onsetTs ?: return emptyList()
        val wake = drawn.wakeTs ?: return emptyList()
        val reach = NightCues.reach(onset, wake)
        val sessions = db.sessions().startingBetween(reach.first, reach.last)
        return NightCues.of(
            onset, wake,
            apps = appsIn(sessions),
            use = drawn.use,
            rings = sessions.filter { it.trigger == WakeTrigger.ALARM }
                .map { AlarmRing(it.startTs, it.endTs, touched = it.unlocked || it.lastActivityTs - it.startTs > config.userActionMs) },
            laptop = LaptopActivity.merged(db.laptop().overlapping(reach.first, reach.last).map { it.toLaptopSpan() }),
            music = MusicHistory(db).spans(reach.first, reach.last).map { it.startTs..it.endTs },
            charging = db.sleep().powerSamplesBetween(reach.first, reach.last).map { it.timestamp to it.charging },
            clockSetAt = BedtimeAlarms(db).forNight(clockPackages, night.dateOfNight, night.utcOffsetMinutes)?.clockAt,
            goodNightAt = GoodNights(db).byNight()[LocalDate.parse(night.dateOfNight)],
        )
    }

    /**
     * App by app, each until the next came to the front or the phone was last touched: a session keeps only its longest app, and
     * the one a person remembers putting down is the last. The longest stands in where the events are gone.
     */
    private suspend fun appsIn(sessions: List<SessionEntity>): List<AppUse> {
        if (sessions.isEmpty()) return emptyList()
        val lastUsed = SleepNights.activeEnds(sessions.map { it.toNightSession() }, config)
        val opened = db.rawEvents().packagesAt(EventType.ACTIVITY_RESUMED, sessions.first().startTs, sessions.last().endTs + 1)
        return sessions.zip(lastUsed).filter { (session, _) -> session.unlocked && session.appCount > 0 }.flatMap { (session, end) ->
            val inside = opened.filter { it.timestamp in session.startTs..session.endTs }
            inside.mapIndexed { i, app -> AppUse(app.packageName, app.timestamp, inside.getOrNull(i + 1)?.timestamp ?: end) }
                .filter { it.packageName !in quiet }
                .ifEmpty { listOfNotNull(session.dominantPackage?.takeUnless { it in quiet }?.let { AppUse(it, session.startTs, end) }) }
        }
    }
}
