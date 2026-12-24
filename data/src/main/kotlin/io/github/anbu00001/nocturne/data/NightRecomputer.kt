package io.github.anbu00001.nocturne.data

import androidx.room.withTransaction
import io.github.anbu00001.nocturne.core.glance.CLASSIFIER_VERSION
import io.github.anbu00001.nocturne.core.glance.ClassifierConfig
import io.github.anbu00001.nocturne.core.laptop.LaptopActivity
import io.github.anbu00001.nocturne.core.light.DisplayProfile
import io.github.anbu00001.nocturne.core.light.EveningLight
import io.github.anbu00001.nocturne.core.light.EveningLightEstimate
import io.github.anbu00001.nocturne.core.light.LaptopScreen
import io.github.anbu00001.nocturne.core.light.LightAssumptions
import io.github.anbu00001.nocturne.core.light.LightReading
import io.github.anbu00001.nocturne.core.light.ScreenSpan
import io.github.anbu00001.nocturne.core.light.UnmeasuredLight
import io.github.anbu00001.nocturne.core.metrics.FreeNights
import io.github.anbu00001.nocturne.core.metrics.METRICS_VERSION
import io.github.anbu00001.nocturne.core.sleep.HabitualWindow
import io.github.anbu00001.nocturne.core.sleep.NightSession
import io.github.anbu00001.nocturne.core.sleep.NightSleep
import io.github.anbu00001.nocturne.core.sleep.OffsetSession
import io.github.anbu00001.nocturne.core.sleep.SLEEP_MODEL_VERSION
import io.github.anbu00001.nocturne.core.sleep.SleepConfig
import io.github.anbu00001.nocturne.core.sleep.SleepEstimate
import io.github.anbu00001.nocturne.core.sleep.SleepNights
import io.github.anbu00001.nocturne.core.sleep.SleepReport
import io.github.anbu00001.nocturne.core.sleep.SleepSource
import io.github.anbu00001.nocturne.core.time.EveningWindow
import io.github.anbu00001.nocturne.core.time.LocalClock
import java.time.LocalDate

/**
 * Sessions, nights, regularity windows and focus blocks' interruption counts are rebuilt together in one transaction, so
 * no reader sees one without the others, and every row written carries the model run in force (analytics §6.2).
 */
class DerivedTables(
    private val db: NocturneDatabase,
    private val display: DisplayProfile = DisplayProfile.GENERIC,
    private val freeNights: FreeNights = FreeNights(),
    now: () -> Long = System::currentTimeMillis,
) {
    private val sessions = SessionRecomputer(db)
    private val nights = NightRecomputer(db, display)
    private val windows = WindowMetricsRecomputer(db, freeNights)
    private val runs = ModelRuns(db, now)

    /** Returns the number of sessions written. */
    suspend fun recomputeFrom(changedFromTs: Long, classifier: ClassifierConfig, sleep: SleepConfig, fallbackZoneId: String): Int =
        db.withTransaction {
            val run = run(sleep)
            val written = sessions.recomputeFrom(changedFromTs, classifier, fallbackZoneId)
            windows.recompute(nights.recompute(changedFromTs, sleep, run).from, run)
            db.focus().recount()
            written
        }

    suspend fun recomputeAll(classifier: ClassifierConfig, sleep: SleepConfig, fallbackZoneId: String): Int =
        db.withTransaction {
            val run = run(sleep)
            val written = sessions.recomputeAll(classifier, fallbackZoneId)
            nights.recompute(null, sleep, run)
            windows.recompute(null, run)
            db.focus().recount()
            written
        }

    /** Brings back nights from before this install; they join the priors and windows, so every night is re-derived. */
    suspend fun restoreNights(sleep: SleepConfig, nights: List<RestoredNightEntity>): Int = db.withTransaction {
        db.sleep().upsertRestored(nights)
        recomputeNights(sleep)
    }

    /** After the user enters or removes sleep times, which can move every night through corrective offsets. */
    suspend fun recomputeNights(sleep: SleepConfig): Int = db.withTransaction {
        val run = run(sleep)
        val pass = nights.recompute(null, sleep, run)
        windows.recompute(null, run)
        pass.written
    }

    /**
     * Writes primary data nights depend on with [change] (laptop use, Phase 4), then re-derives the nights from the instant
     * it returns, in one transaction: a crash cannot leave the data stored and the nights not following it. Null from
     * [change] means nothing a night depends on changed. Returns nights written.
     */
    suspend fun updateNights(sleep: SleepConfig, change: suspend () -> Long?): Int = db.withTransaction {
        val changedFromTs = change() ?: return@withTransaction 0
        val run = run(sleep)
        val pass = nights.recompute(changedFromTs, sleep, run)
        windows.recompute(pass.from, run)
        pass.written
    }

    /**
     * The run for the configuration in force. The classifier's package lists are left out: they follow apps the phone
     * resolves, and a new launcher is not a new model.
     */
    private suspend fun run(sleep: SleepConfig): Long = runs.current(
        modelVersion = "$CLASSIFIER_VERSION.$SLEEP_MODEL_VERSION.$METRICS_VERSION",
        configText = "sleep=$sleep\ndisplay=$display\nlight=${LightAssumptions()}\nfreeNights=$freeNights",
    )
}

/**
 * Rebuilds the nights table, and each session's evening-window and sleep-onset tags, from sessions, the
 * user's sleep reports, charging samples, light samples and laptop use (spec §6.2, §6.3, §9 Phase 4). Like SessionRecomputer,
 * incremental and full runs share one path and write the same rows; NightRecomputerTest checks that.
 */
class NightRecomputer(private val db: NocturneDatabase, private val display: DisplayProfile = DisplayProfile.GENERIC) {

    /** Nights written, and the first night re-derived (null when every night was). */
    internal data class Pass(val written: Int, val from: LocalDate?)

    suspend fun recomputeAll(config: SleepConfig): Int = recompute(null, config, runId = 0).written

    /** Re-derives every night that sessions at or after [changedFromTs] could have altered. Returns nights written. */
    suspend fun recomputeFrom(changedFromTs: Long, config: SleepConfig): Int = recompute(changedFromTs, config, runId = 0).written

    internal suspend fun recompute(changedFromTs: Long?, config: SleepConfig, runId: Long): Pass = db.withTransaction {
        val sessions = db.sessions()
        val sleep = db.sleep()
        val raw = db.rawEvents()
        val reports = sleep.reports().associate { row ->
            val date = LocalDate.parse(row.dateOfNight)
            date to if (row.noSleep) SleepReport(date, null, null, row.confirmed) else SleepReport(date, row.onsetTs, row.wakeTs, row.confirmed)
        }
        val stored = sleep.nights().associateBy { LocalDate.parse(it.dateOfNight) }

        // The night before a change searches into the day the change lands on, so start from that night.
        // A reported night among those re-derived can move the corrective offsets and so every night: redo all.
        val restartOffset = changedFromTs?.let { sessions.offsetAtOrBefore(sessions.lastStartBefore(it) ?: it) } ?: 0
        val from: LocalDate? = changedFromTs
            ?.let { ts -> SleepNights.nightOf(sessions.lastStartBefore(ts) ?: ts, restartOffset).minusDays(1) }
            ?.takeIf { first -> reports.keys.none { it >= first } }

        val ownFirst = raw.firstTimestamp()?.let { first -> SleepNights.nightOf(first, raw.firstOffset() ?: 0) }
        val restored = RestoredNights.standing(sleep.restored(), ownFirst, reports, config)
        val restoredDates = restored.mapTo(HashSet()) { it.date }
        val kept = if (from == null) emptyList() else stored.filterKeys { it < from && it !in restoredDates }.values.map { it.toNightSleep(reports) }
        val context = (kept + restored).sortedBy { it.date }
        val loadFromTs = if (from == null) Long.MIN_VALUE else SleepNights.groupStartUtc(from, restartOffset) - LocalClock.HOUR_MS
        val samples = sleep.powerSamplesFrom(if (from == null) Long.MIN_VALUE else loadFromTs - LocalClock.DAY_MS)
        val laptopSpans = if (from == null) db.laptop().allSpans() else db.laptop().overlapping(loadFromTs, Long.MAX_VALUE)
        val dataToTs = maxOf(raw.lastTimestamp() ?: Long.MIN_VALUE, db.harvest().cursor() ?: Long.MIN_VALUE)
        val inputs = SleepNights.inputs(
            sessions = sessions.startingFrom(loadFromTs).map { OffsetSession(it.toNightSession(), it.utcOffsetMinutes) },
            charging = SleepNights.chargingIntervals(samples.map { it.timestamp to it.charging }),
            dataFromTs = raw.firstTimestamp() ?: Long.MAX_VALUE,
            dataToTs = dataToTs,
            laptop = LaptopActivity.merged(laptopSpans.map { it.toLaptopSpan() }),
            goodNights = GoodNights(db).byNight(),
        ).filter { from == null || it.date >= from }
        val fresh = SleepNights.infer(context, inputs, reports, config).associateBy { it.date }
        val all = context + fresh.values.sortedBy { it.date }
        val contextByDate = context.associateBy { it.date }
        val lightDataToTs = maxOf(dataToTs, db.light().lastEnd() ?: Long.MIN_VALUE)
        val panels = db.laptop().hosts().associate { it.host to it.display().profile() }

        // Earlier nights kept from the store are revisited too: a night only inference sees (sessions before 17:00 group
        // with the night before, the sessions table files them under their own day) must still follow window changes.
        val dates = (sessions.nightDates().map(LocalDate::parse) + fresh.keys + contextByDate.keys).toSortedSet()
        val windows = SleepNights.windowsFor(dates, all, config)
        val rows = ArrayList<NightEntity>()
        for (date in dates) {
            val window = windows.getValue(date)
            val previous = stored[date]
            val isFresh = from == null || date >= from
            // An earlier night only changes when the window for its week does.
            if (!isFresh && previous != null && previous.hasWindow(window)) continue
            val night = (if (isFresh) fresh[date] else null) ?: contextByDate[date]
            val key = date.toString()
            sessions.tagNight(key, window.window.startMinute, window.window.endMinute, night?.onsetTs)
            val eveningMinutes = (sessions.eveningScreenMs(key) / LocalClock.MINUTE_MS).toInt()
            val nightSessions = sessions.forNight(key)
            val offset = night?.offsetMinutes ?: nightSessions.firstOrNull()?.utcOffsetMinutes ?: restartOffset
            val light = lightFor(date, offset, window.window, night?.onsetTs, nightSessions, lightDataToTs, panels)
            rows += when {
                night != null -> night.toEntity(eveningMinutes)
                else -> NightEntity(key, null, null, 0f, SleepSource.INFERRED, eveningMinutes, 0, null, null, null, null, null, utcOffsetMinutes = offset)
            }.withWindow(window).withLight(light).copy(modelRunId = runId)
        }
        sleep.deleteNightsFrom(from?.toString() ?: "")
        sleep.upsertNights(rows)
        Pass(rows.size, from)
    }

    /**
     * Spec §6.2 for one night, from the evening window's start to sleep onset. Null when no light sample reaches
     * that interval, which is every night before the light service ran: those are not modelled as dark.
     */
    private suspend fun lightFor(
        date: LocalDate,
        offsetMinutes: Int,
        window: EveningWindow,
        onsetTs: Long?,
        nightSessions: List<SessionEntity>,
        dataToTs: Long,
        panels: Map<String, DisplayProfile>,
    ): NightLight? {
        val interval = EveningLight.interval(date, offsetMinutes, window, onsetTs, dataToTs) ?: return null
        val samples = db.light().overlapping(interval.startTs - SAMPLE_REACH_MS, interval.endTs + SAMPLE_REACH_MS)
        if (samples.none { it.timestamp < interval.endTs && it.timestamp + it.durationMs > interval.startTs }) return null
        val laptop = db.laptop().overlapping(interval.startTs, interval.endTs).mapNotNull { span ->
            panels[span.host]?.let { LaptopScreen(span.startTs, span.endTs, span.backlight, span.warmFilter, it) }
        }
        val estimate = EveningLight.estimate(
            interval,
            nightSessions.map { ScreenSpan(it.startTs, it.endTs) },
            samples.map { LightReading(it.timestamp, it.durationMs, it.ambientLux?.toDouble(), it.brightnessSetting, it.darkUi, it.warmFilter) },
            display,
            laptop = laptop,
        )
        // Time the laptop was on and nothing recorded it: its minutes above are then a floor, which the night says.
        val gaps = db.laptop().gapsOverlapping(interval.startTs, interval.endTs).map { it.fromTs..it.toTs }
        val gapMinutes = (LaptopActivity.unrecordedMs(gaps, interval.startTs, interval.endTs) / LocalClock.MINUTE_MS).toInt()
        return NightLight(estimate, gapMinutes)
    }

    private companion object {
        val SAMPLE_REACH_MS = UnmeasuredLight().sampleReachMs
    }
}

internal fun SessionEntity.toNightSession() = NightSession(startTs, endTs, maxOf(lastActivityTs, startTs), kind, unlocked, trigger)

private fun NightSleep.toEntity(eveningMinutes: Int) = NightEntity(
    dateOfNight = date.toString(),
    estimatedSleepOnset = onsetTs,
    estimatedWakeTime = wakeTs,
    confidence = confidence.toFloat(),
    source = source,
    eveningScreenMinutes = eveningMinutes,
    postOnsetInterruptions = interruptions,
    modelledSuppressionPct = null,
    suppressionLowPct = null,
    suppressionHighPct = null,
    modelledPhaseShiftMin = null,
    melanopicDoseLuxHours = null,
    inferredSleepOnset = inferred?.onsetTs,
    inferredWakeTime = inferred?.wakeTs,
    inferredConfidence = inferred?.confidence ?: 0.0,
    utcOffsetMinutes = offsetMinutes,
    noSleep = noSleep,
    inferredNoSleep = inferred?.noSleep ?: false,
    rivalSleepOnset = inferred?.rivalOnsetTs,
    rivalWakeTime = inferred?.rivalWakeTs,
)

/** Rebuilds what later nights need from an earlier stored night: its raw inference and final times. */
private fun NightEntity.toNightSleep(reports: Map<LocalDate, SleepReport>): NightSleep {
    val date = LocalDate.parse(dateOfNight)
    val onset = inferredSleepOnset
    val wake = inferredWakeTime
    // Later nights only need the verdict, so infinite odds stand in for the log odds that were not stored.
    val odds = if (inferredNoSleep) Double.POSITIVE_INFINITY else Double.NEGATIVE_INFINITY
    return NightSleep(
        date = date,
        offsetMinutes = utcOffsetMinutes,
        inferred = if (onset != null && wake != null) SleepEstimate(
            onset, wake, inferredConfidence, postOnsetInterruptions,
            rivalOnsetTs = rivalSleepOnset, rivalWakeTs = rivalWakeTime, noSleepLogOdds = odds,
        ) else null,
        report = reports[date],
        onsetTs = estimatedSleepOnset,
        wakeTs = estimatedWakeTime,
        confidence = confidence.toDouble(),
        source = source,
        interruptions = postOnsetInterruptions,
        noSleep = noSleep,
    )
}

private fun NightEntity.withWindow(w: HabitualWindow) = copy(
    eveningWindowStartMinute = w.window.startMinute,
    eveningWindowEndMinute = w.window.endMinute,
    windowPersonalised = w.personalised,
    windowNights = w.nights,
)

/** A night's modelled evening light, and how much of that evening a laptop that was on went unrecorded. */
private data class NightLight(val estimate: EveningLightEstimate, val gapMinutes: Int)

private fun NightEntity.withLight(night: NightLight?): NightEntity {
    val light = night?.estimate
    return copy(
        modelledSuppressionPct = light?.suppression?.percent?.mid?.toFloat(),
        suppressionLowPct = light?.suppression?.percent?.low?.toFloat(),
        suppressionHighPct = light?.suppression?.percent?.high?.toFloat(),
        melanopicDoseLuxHours = light?.suppression?.melanopicDoseLuxHours?.mid?.toFloat(),
        lightScreenMinutes = light?.screenMinutes ?: 0,
        lightMeasuredMinutes = light?.measuredMinutes ?: 0,
        lightLaptopMinutes = light?.laptopMinutes ?: 0,
        lightLaptopGapMinutes = night?.gapMinutes ?: 0,
        suppressionDurationClamped = light?.suppression?.durationClamped ?: false,
    )
}

private fun NightEntity.hasWindow(w: HabitualWindow) =
    eveningWindowStartMinute == w.window.startMinute && eveningWindowEndMinute == w.window.endMinute &&
        windowPersonalised == w.personalised && windowNights == w.nights
