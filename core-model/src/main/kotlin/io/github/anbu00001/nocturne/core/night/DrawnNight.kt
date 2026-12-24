package io.github.anbu00001.nocturne.core.night

import io.github.anbu00001.nocturne.core.time.LocalClock
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** One night as the app and the widgets draw it. Null times: a night without sleep, or without a verdict. */
data class DrawnNight(
    val date: LocalDate,
    val offsetMinutes: Int,
    val onsetTs: Long?,
    val wakeTs: Long?,
    /** 0..1; ignored once [theirs]. */
    val confidence: Double,
    /** The user typed or confirmed the times, so they are drawn as settled. */
    val theirs: Boolean,
    /** Phone use between onset and wake. */
    val use: List<LongRange> = emptyList(),
) {
    /** Minutes after noon on the night's own date, by that night's clock: one unbroken scale from evening to morning. */
    fun minute(ts: Long): Double =
        (LocalClock.localMillis(ts, offsetMinutes) - date.toEpochDay() * LocalClock.DAY_MS).toDouble() / LocalClock.MINUTE_MS - NOON

    fun ts(minute: Double): Long =
        date.toEpochDay() * LocalClock.DAY_MS + ((minute + NOON) * LocalClock.MINUTE_MS).toLong() - offsetMinutes * LocalClock.MINUTE_MS

    /** The sleep in minutes after noon, or null when there is none to draw. */
    val span: ClosedFloatingPointRange<Double>?
        get() {
            val from = minute(onsetTs ?: return null)
            val to = minute(wakeTs ?: return null)
            return if (to > from) from..to else null
        }

    /**
     * How far each end of the sleep may lie either side of where it is drawn; 0 once [theirs]. An estimate is never drawn
     * settled, however sure, and at no confidence an end spreads over an hour and a half.
     */
    val looseMinutes: Double
        get() {
            val sleep = span ?: return 0.0
            if (theirs) return 0.0
            val spread = LEAST_SPREAD_MINUTES + (1 - confidence.coerceIn(0.0, 1.0)) * (MOST_SPREAD_MINUTES - LEAST_SPREAD_MINUTES)
            // Wider than this and the two loose ends would leave no sleep between them.
            return minOf(spread / 2, (sleep.endInclusive - sleep.start) / 4)
        }

    companion object {
        const val LEAST_SPREAD_MINUTES = 14.0
        const val MOST_SPREAD_MINUTES = 90.0
        private const val NOON = 12 * 60
    }
}

/** The hours a night's picture spans, in minutes after noon. 18:00 to 12:00 unless a sleep falls outside, then wider by whole steps. */
data class NightAxis(val from: Int, val to: Int) {
    fun fraction(minute: Double): Float = ((minute - from) / (to - from)).toFloat().coerceIn(0f, 1f)

    fun minute(fraction: Float): Double = from + fraction.coerceIn(0f, 1f).toDouble() * (to - from)

    /** Clock hours to label, each with its place along the axis. */
    val hours: List<Pair<Int, Float>>
        get() = (from..to step STEP).map { hourOf(it) to fraction(it.toDouble()) }

    companion object {
        const val STEP = 3 * 60
        val USUAL = NightAxis(6 * 60, 24 * 60)
        private const val LAST = 36 * 60

        /** The tightest hours for small columns side by side: at least 21:00 to 09:00, widened by whole hours. */
        private val NARROW = NightAxis(9 * 60, 21 * 60)

        /** One axis for every night drawn together, so the ends moving across a week are the schedule moving. */
        fun of(nights: List<DrawnNight>): NightAxis = holding(nights.mapNotNull { it.span }, USUAL, STEP)

        fun snug(nights: List<DrawnNight>): NightAxis = around(nights.mapNotNull { it.span })

        /** As [snug], for stretches that are no single night: usual hours, a week's. */
        fun around(spans: List<ClosedFloatingPointRange<Double>>): NightAxis = holding(spans, NARROW, 60)

        fun hourOf(minuteAfterNoon: Int): Int = Math.floorMod(minuteAfterNoon / 60 + 12, 24)

        private fun holding(spans: List<ClosedFloatingPointRange<Double>>, least: NightAxis, step: Int): NightAxis {
            var from = least.from
            var to = least.to
            while (from > 0 && spans.any { it.start < from }) from -= step
            while (to < LAST && spans.any { it.endInclusive > to }) to += step
            return NightAxis(from, to)
        }
    }
}

/** Dragging an end of the night catches on moments the phone was really picked up or put down, else on whole five minutes. */
object NightSnap {
    const val CATCH_MINUTES = 12
    const val GRID_MINUTES = 5
    const val SHORTEST_MINUTES = 20

    fun snap(minute: Double, moments: List<Double>, catchMinutes: Int = CATCH_MINUTES): Double {
        val nearest = moments.minByOrNull { abs(it - minute) }
        if (nearest != null && abs(nearest - minute) <= catchMinutes) return nearest
        return (minute / GRID_MINUTES).roundToInt() * GRID_MINUTES.toDouble()
    }
}

/** Both ends of a night in minutes after noon. */
data class NightEnds(val onset: Double, val wake: Double) {

    /**
     * Asleep at the clock time [at], in minutes after noon. The end just set always stands; the other keeps its own clock time
     * where that still makes a night, and gives way where it does not.
     */
    fun asleepAt(at: Double): NightEnds = NightEnds(at, at + ((wake - at).mod(DAY).takeIf(::isNight) ?: SHORTEST))

    /** Awake at the clock time [at]: the first time it comes round after falling asleep, or else as near as can be to where it was. */
    fun awakeAt(at: Double): NightEnds {
        (at - onset).mod(DAY).takeIf(::isNight)?.let { return NightEnds(onset, onset + it) }
        val end = if (at < SHORTEST || abs(at + DAY - wake) < abs(at - wake)) at + DAY else at
        return NightEnds(end - SHORTEST, end)
    }

    /** The nearest ends that can be true: a sleep begun after the next noon is the next night's, and nobody has woken later than [now]. */
    fun possible(now: Double): NightEnds {
        val woken = minOf(wake, now)
        return NightEnds(minOf(onset, LATEST_ONSET, woken - SHORTEST), woken)
    }

    companion object {
        /** Longer than this between two clock times is one of them set on the wrong side of the other. */
        const val LONGEST_MINUTES = 18 * 60
        const val LATEST_ONSET = 24 * 60.0 - NightSnap.GRID_MINUTES
        private const val SHORTEST = NightSnap.SHORTEST_MINUTES.toDouble()
        private const val DAY = LocalClock.MINUTES_PER_DAY.toDouble()

        private fun isNight(minutes: Double) = minutes in SHORTEST..LONGEST_MINUTES.toDouble()
    }
}

/**
 * What Month says in figures: the usual length, and the hours half of the nights began and ended in, as minutes of the day.
 * Ranges and not single times, because this person's nights start hours apart.
 */
data class MonthFigures(val usualSleepMinutes: Double, val onsetFrom: Int, val onsetTo: Int, val wakeFrom: Int, val wakeTo: Int, val nights: Int) {
    companion object {
        const val MIN_NIGHTS = 7
        private const val ROUND_TO = 10

        /** Middle half of the onsets and of the wakes, to ten minutes; null while there are too few nights. */
        fun of(nights: List<DrawnNight>): MonthFigures? {
            val slept = nights.mapNotNull { it.span }
            if (slept.size < MIN_NIGHTS) return null
            val onsets = slept.map { it.start }.sorted()
            val wakes = slept.map { it.endInclusive }.sorted()
            val lengths = slept.map { it.endInclusive - it.start }.sorted()
            fun clock(minute: Double) = Math.floorMod((minute / ROUND_TO).roundToInt() * ROUND_TO + 12 * 60, LocalClock.MINUTES_PER_DAY)
            return MonthFigures(
                quantile(lengths, 0.5), clock(quantile(onsets, 0.25)), clock(quantile(onsets, 0.75)),
                clock(quantile(wakes, 0.25)), clock(quantile(wakes, 0.75)), slept.size,
            )
        }
    }
}

/** Linear between the two nearest values of an ascending list. */
internal fun quantile(sorted: List<Double>, q: Double): Double {
    val at = q * (sorted.size - 1)
    val low = at.toInt()
    val high = minOf(low + 1, sorted.lastIndex)
    return sorted[low] + (at - low) * (sorted[high] - sorted[low])
}
