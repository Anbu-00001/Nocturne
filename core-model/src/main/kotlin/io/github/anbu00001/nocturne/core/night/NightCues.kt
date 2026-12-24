package io.github.anbu00001.nocturne.core.night

import io.github.anbu00001.nocturne.core.time.LocalClock

/** Something the phone or the laptop noticed around a night's sleep. */
enum class CueKind {
    /** The laptop was last used. */
    LAPTOP,

    /** Music last stopped. */
    MUSIC,

    /** The phone was on its charger from here at the latest; it is looked at only every quarter of an hour. */
    CHARGER,

    /** The clock app was opened to set an alarm for the morning. */
    CLOCK,

    /** The last app before sleep was put away. */
    LAST_APP,

    /** The user said good night. */
    GOOD_NIGHT,

    /** The phone was used during the sleep. */
    PHONE,

    /** An alarm rang. */
    ALARM,

    /** The first app after waking. */
    FIRST_APP,
}

/** [count] times between [ts] and [endTs]; the app for the kinds that have one. */
data class NightCue(val kind: CueKind, val ts: Long, val endTs: Long = ts, val count: Int = 1, val packageName: String? = null)

/** An app in front of an unlocked phone. */
data class AppUse(val packageName: String, val fromTs: Long, val toTs: Long)

/** The clock app lit the screen from [fromTs] to [toTs]; [touched] when someone answered it. */
data class AlarmRing(val fromTs: Long, val toTs: Long, val touched: Boolean)

/**
 * The night told by what was noticed, in time order: moments the user can recognise it by when asked whether the times are
 * right. People rebuild a day from such traces (Kalnikaite et al., CHI 2010), partly by remembering and partly by inferring,
 * so these are clues and not proof, and nothing here changes an estimate.
 */
object NightCues {
    private const val EVENING_MS = 4 * LocalClock.HOUR_MS
    private const val MORNING_MS = 2 * LocalClock.HOUR_MS

    /** An app put away a few minutes past the estimated onset is still the last one before sleep. */
    private const val SLACK_MS = 5 * LocalClock.MINUTE_MS

    /** In front for less than this, an app was only passed through: the one left open the night before comes up at the first unlock. */
    private const val PASSING_MS = 10_000L

    /** An alarm may ring on after the phone was first picked up. */
    private const val ALARM_TAIL_MS = 90 * LocalClock.MINUTE_MS

    /**
     * ColorOS's clock lights the screen for ten seconds a quarter of an hour before an alarm to say that it is coming (on
     * the A18's own history, 10 of 36 alarm wakes). That is not a ring; the ring is the one that follows.
     */
    private const val NOTICE_MS = 15_000L
    private val NOTICE_AHEAD_MS = 14 * LocalClock.MINUTE_MS..16 * LocalClock.MINUTE_MS

    /** Two charging samples further apart than this do not say when the charger went in. */
    private const val CHARGE_SAMPLE_GAP_MS = 45 * LocalClock.MINUTE_MS

    /** The hours around a sleep that [of] looks at. */
    fun reach(onset: Long, wake: Long): LongRange = onset - EVENING_MS..wake + MORNING_MS

    /**
     * [apps], [laptop] and [music] may reach beyond the night and [apps] holds only what a person opens, not the launcher.
     * [use] is the phone use inside the sleep as the estimate counts it, [charging] each sample with whether it was plugged in.
     */
    fun of(
        onset: Long,
        wake: Long,
        apps: List<AppUse> = emptyList(),
        use: List<LongRange> = emptyList(),
        rings: List<AlarmRing> = emptyList(),
        laptop: List<LongRange> = emptyList(),
        music: List<LongRange> = emptyList(),
        charging: List<Pair<Long, Boolean>> = emptyList(),
        clockSetAt: Long? = null,
        goodNightAt: Long? = null,
    ): List<NightCue> = buildList {
        val evening = onset - EVENING_MS..onset + SLACK_MS
        val used = apps.filter { it.toTs - it.fromTs >= PASSING_MS }
        used.filter { it.toTs in evening }.maxByOrNull { it.toTs }?.let { add(NightCue(CueKind.LAST_APP, it.toTs, packageName = it.packageName)) }
        used.filter { it.fromTs in wake - SLACK_MS..wake + MORNING_MS }.minByOrNull { it.fromTs }?.let { add(NightCue(CueKind.FIRST_APP, it.fromTs, packageName = it.packageName)) }

        // Silencing an alarm is told by the alarm.
        val inside = use.filter { it.first > onset && it.last < wake && rings.none { ring -> ring.fromTs in it } }
        if (inside.isNotEmpty()) {
            // Named by the longest, which is the one a person may remember.
            val longest = inside.maxBy { it.last - it.first }
            add(NightCue(CueKind.PHONE, longest.first, longest.last, inside.size))
        }
        val rung = rings.filterNot { isNotice(it, rings) }.map { it.fromTs }.filter { it > onset && it <= wake + ALARM_TAIL_MS }.sorted()
        if (rung.isNotEmpty()) add(NightCue(CueKind.ALARM, rung.first(), rung.last(), rung.size))

        laptop.filter { it.last in evening }.maxByOrNull { it.last }?.let { add(NightCue(CueKind.LAPTOP, it.last)) }
        // Music may well play on into the sleep.
        music.filter { it.last in onset - EVENING_MS..wake && it.first <= onset }.maxByOrNull { it.last }?.let { add(NightCue(CueKind.MUSIC, it.last)) }
        chargerFrom(charging.sortedBy { it.first }, onset)?.let { add(NightCue(CueKind.CHARGER, it)) }
        clockSetAt?.takeIf { it in evening }?.let { add(NightCue(CueKind.CLOCK, it)) }
        goodNightAt?.let { add(NightCue(CueKind.GOOD_NIGHT, it)) }
    }.sortedBy { it.ts }

    private fun isNotice(ring: AlarmRing, all: List<AlarmRing>): Boolean =
        !ring.touched && ring.toTs - ring.fromTs <= NOTICE_MS && all.any { it.fromTs - ring.fromTs in NOTICE_AHEAD_MS }

    /** The first sample of the charging the sleep began under or soon after, if the sample before it was off the charger. */
    private fun chargerFrom(samples: List<Pair<Long, Boolean>>, onset: Long): Long? {
        val at = samples.indices.lastOrNull { i -> i > 0 && samples[i].second && !samples[i - 1].second && samples[i].first in onset - EVENING_MS..onset + LocalClock.HOUR_MS } ?: return null
        return samples[at].first.takeIf { it - samples[at - 1].first <= CHARGE_SAMPLE_GAP_MS }
    }

    /** What to keep when only [room] fit: what says most about the two ends first, still in time order. */
    fun foremost(cues: List<NightCue>, room: Int): List<NightCue> = cues.sortedBy { PRIORITY.indexOf(it.kind) }.take(room).sortedBy { it.ts }

    private val PRIORITY = listOf(
        CueKind.GOOD_NIGHT, CueKind.LAST_APP, CueKind.FIRST_APP, CueKind.ALARM, CueKind.PHONE, CueKind.MUSIC, CueKind.LAPTOP, CueKind.CLOCK, CueKind.CHARGER,
    )
}
