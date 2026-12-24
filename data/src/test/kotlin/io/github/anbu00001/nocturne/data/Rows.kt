package io.github.anbu00001.nocturne.data

import io.github.anbu00001.nocturne.core.glance.SessionKind
import io.github.anbu00001.nocturne.core.glance.WakeTrigger
import io.github.anbu00001.nocturne.core.sleep.SleepSource

/** A minute on an unlocked phone. */
internal fun session(startTs: Long, nightDate: String) = SessionEntity(
    startTs = startTs, endTs = startTs + 60_000, kind = SessionKind.SHORT, unlocked = true, trigger = WakeTrigger.UNKNOWN,
    countsAsGlance = false, dominantPackage = null, appCount = 0, endInferred = false, utcOffsetMinutes = 330, nightDate = nightDate,
    inEveningWindow = false, sleepOnsetOffsetMin = null, lastActivityTs = startTs + 60_000,
)

internal fun night(date: String, onset: Long?, wake: Long?, confidence: Float = 0.8f, source: SleepSource = SleepSource.INFERRED) = NightEntity(
    dateOfNight = date, estimatedSleepOnset = onset, estimatedWakeTime = wake, confidence = confidence, source = source,
    eveningScreenMinutes = 0, postOnsetInterruptions = 0, modelledSuppressionPct = null, suppressionLowPct = null, suppressionHighPct = null,
    modelledPhaseShiftMin = null, melanopicDoseLuxHours = null, utcOffsetMinutes = 330,
)
