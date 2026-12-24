package io.github.anbu00001.nocturne.data

import androidx.room.withTransaction
import io.github.anbu00001.nocturne.core.detect.ChangeSentinel
import io.github.anbu00001.nocturne.core.digest.DigestNight
import io.github.anbu00001.nocturne.core.digest.LaptopSilence
import io.github.anbu00001.nocturne.core.digest.WeekDigest
import io.github.anbu00001.nocturne.core.glance.DefaultPackages
import io.github.anbu00001.nocturne.core.sleep.SleepSource
import io.github.anbu00001.nocturne.core.time.LocalClock
import java.time.LocalDate

/** One app's foreground time over a query's span. */
data class AppTime(val packageName: String, val foregroundMs: Long)

/**
 * From when this phone's use is on record. The nights before it came back as times alone ([RestoredNights]), and whatever
 * counts nights with something beside nights without it leaves them out: nobody knows what was open, playing or ringing then.
 */
internal suspend fun NocturneDatabase.recordedFrom(): Long = sessions().firstStart() ?: Long.MAX_VALUE

/**
 * What Patterns and the debug receiver say in sentences: the latest finished night, the week beside the four before it, and
 * whether the laptop has gone quiet. Like [Sentinels], nothing is stored; it is read from what the last recompute
 * wrote, so it can never disagree with the night screens.
 */
class Digests(
    private val db: NocturneDatabase,
    /** Apps on screen without being a choice; calls stay in, a late call is a choice of a kind. */
    private val ignoredPackages: Set<String> = DefaultPackages.TRIVIAL,
    private val config: WeekDigest.Config = WeekDigest.Config(),
) {
    data class Glance(
        /** The latest night with a verdict (times or no sleep), or null before the first one. */
        val night: NightEntity?,
        /** The user's entry for [night], typed or confirmed. */
        val report: SleepReportEntity?,
        val week: WeekDigest?,
        /** The instant the laptop's recorded use reaches, when it has been quiet for days; see [LaptopSilence]. */
        val laptopQuietSince: Long?,
    )

    suspend fun glance(now: Long): Glance {
        val nights = db.sleep().nights()
        val latest = nights.lastOrNull { it.noSleep || it.estimatedSleepOnset != null }
        return Glance(
            night = latest,
            report = latest?.let { db.sleep().report(it.dateOfNight) },
            week = latest?.let { week(nights, LocalDate.parse(it.dateOfNight)) },
            laptopQuietSince = LaptopSilence.since(db.laptop().hosts().maxOfOrNull { it.coveredToTs }, now),
        )
    }

    private suspend fun week(nights: List<NightEntity>, endDate: LocalDate): WeekDigest {
        val from = endDate.minusDays(config.weekNights + config.baselineNights - 1L)
        val recordedFrom = db.recordedFrom()
        val span = nights.filter { LocalDate.parse(it.dateOfNight) in from..endDate }.map { night ->
            val onset = night.estimatedSleepOnset
            val wake = night.estimatedWakeTime
            if (onset == null || wake == null) {
                DigestNight(LocalDate.parse(night.dateOfNight), null, null, noSleep = night.noSleep)
            } else {
                val lateFrom = onset - config.lateHours * LocalClock.HOUR_MS
                DigestNight(
                    date = LocalDate.parse(night.dateOfNight),
                    onsetMinute = ChangeSentinel.onsetMinutesAfterNoon(onset, night.utcOffsetMinutes),
                    sleepMinutes = (wake - onset).toDouble() / LocalClock.MINUTE_MS,
                    lateAppMinutes = if (lateFrom < recordedFrom) null else db.sessions().appTimeBetween(lateFrom, onset)
                        .associate { it.packageName to it.foregroundMs.toDouble() / LocalClock.MINUTE_MS },
                )
            }
        }
        return WeekDigest.of(span, endDate, ignoredPackages, config)
    }
}

/**
 * The user's word on a night, by one tap on the widget or the Night page, or as times of their own. One tap makes what is on the
 * screen their entry, marked as a confirmation. Typing two times was asked 60 nights running and answered twice; SleepTight
 * (Choe et al., UbiComp 2015) found diary entry from a home-screen widget kept up where opening the app did not.
 *
 * With the entry, and in the same transaction, the night's own row takes it on. Every night is derived again after that, which
 * takes a moment, and until then no page, widget or next tap may find the night saying something else. Each function is one
 * transaction, so what is said later finds what was said before, also when both had to wait for a harvest.
 */
class SleepConfirmations(private val db: NocturneDatabase) {

    /**
     * The estimate as the row holds it now, for a caller that has shown nothing. False when there is nothing to confirm: no
     * such night, no verdict yet, or the user already entered or confirmed it (their typed times are never overwritten by a
     * tap). The caller re-derives the nights after a true.
     */
    suspend fun confirm(nightDate: String, now: Long): Boolean {
        val night = db.sleep().night(nightDate) ?: return false
        val onset = night.estimatedSleepOnset
        val wake = night.estimatedWakeTime
        return when {
            night.noSleep -> chooseNoSleep(nightDate, night.utcOffsetMinutes, now)
            onset != null && wake != null -> choose(nightDate, onset, wake, night.utcOffsetMinutes, now)
            else -> false
        }
    }

    /**
     * The times that were on the screen when it was tapped, whether they were asked about alone or beside a second reading.
     * They are kept as they were shown, also when the row has moved on since: a Yes is about what was read.
     * False when the user has already said something else about the night.
     */
    suspend fun choose(nightDate: String, onsetTs: Long, wakeTs: Long, utcOffsetMinutes: Int, now: Long): Boolean =
        wakeTs > onsetTs && keep(SleepReportEntity(nightDate, onsetTs, wakeTs, utcOffsetMinutes, now, confirmed = true))

    /** A night that was shown as one without sleep. */
    suspend fun chooseNoSleep(nightDate: String, utcOffsetMinutes: Int, now: Long): Boolean =
        keep(SleepReportEntity(nightDate, 0, 0, utcOffsetMinutes, now, noSleep = true, confirmed = true))

    private suspend fun keep(answer: SleepReportEntity): Boolean = db.withTransaction {
        val night = db.sleep().night(answer.dateOfNight)
        if (night == null || night.source != SleepSource.INFERRED || db.sleep().report(answer.dateOfNight) != null) return@withTransaction false
        put(answer)
        true
    }

    /** The user's own times, over whatever was said before. Moving an edge does not ask how long falling asleep took, so an earlier answer to that stays. */
    suspend fun enter(nightDate: String, onsetTs: Long, wakeTs: Long, utcOffsetMinutes: Int, now: Long, sleepLatencyScore: Int? = null) = db.withTransaction {
        put(SleepReportEntity(nightDate, onsetTs, wakeTs, utcOffsetMinutes, now, sleepLatencyScore = sleepLatencyScore ?: db.sleep().report(nightDate)?.sleepLatencyScore))
    }

    /** "I did not sleep": the night stays sleepless through every recompute and teaches no corrective offset. */
    suspend fun enterNoSleep(nightDate: String, utcOffsetMinutes: Int, now: Long) = db.withTransaction {
        put(SleepReportEntity(nightDate, 0, 0, utcOffsetMinutes, now, noSleep = true))
    }

    suspend fun takeBack(nightDate: String) = db.withTransaction {
        db.sleep().deleteReport(nightDate)
        db.sleep().night(nightDate)?.let { db.sleep().upsertNights(listOf(it.takenBack())) }
    }

    private suspend fun put(report: SleepReportEntity) {
        db.sleep().upsertReport(report)
        db.sleep().night(report.dateOfNight)?.let { db.sleep().upsertNights(listOf(it.answered(report.onsetTs.takeUnless { report.noSleep }, report.wakeTs.takeUnless { report.noSleep }))) }
    }
}

/** The night with the user's word on it; no times: a night without sleep. */
fun NightEntity.answered(onsetTs: Long?, wakeTs: Long?) = copy(
    estimatedSleepOnset = onsetTs, estimatedWakeTime = wakeTs, noSleep = onsetTs == null || wakeTs == null, confidence = 1f, source = SleepSource.USER_REPORTED,
)

/** The night as the model alone has it. One that the model had nothing for stays as it is until the nights are derived again. */
fun NightEntity.takenBack() = if (inferredSleepOnset == null && !inferredNoSleep) this else copy(
    estimatedSleepOnset = inferredSleepOnset.takeUnless { inferredNoSleep }, estimatedWakeTime = inferredWakeTime.takeUnless { inferredNoSleep },
    noSleep = inferredNoSleep, confidence = inferredConfidence.toFloat(), source = SleepSource.INFERRED,
)
