package io.github.anbu00001.nocturne.core.ribbon

import io.github.anbu00001.nocturne.core.time.LocalClock
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** One night as the app and the widgets draw it. Null times: a night without sleep, or without a verdict. */
data class RibbonNight(
    val date: LocalDate,
    val offsetMinutes: Int,
    val onsetTs: Long?,
    val wakeTs: Long?,
    /** 0..1; ignored once [theirs]. */
    val confidence: Double,
    /** The user typed or confirmed the times, so the edges are drawn crisp. */
    val theirs: Boolean,
    /** Phone use between onset and wake. */
    val use: List<LongRange> = emptyList(),
) {
    /** Minutes after noon on the night's own date, by that night's clock. */
    fun minute(ts: Long): Double =
        (LocalClock.localMillis(ts, offsetMinutes) - date.toEpochDay() * LocalClock.DAY_MS).toDouble() / LocalClock.MINUTE_MS - NOON

    fun ts(minute: Double): Long =
        date.toEpochDay() * LocalClock.DAY_MS + ((minute + NOON) * LocalClock.MINUTE_MS).toLong() - offsetMinutes * LocalClock.MINUTE_MS

    private companion object {
        const val NOON = 12 * 60
    }
}

/** The hours a ribbon spans, in minutes after noon. 18:00 to 12:00 unless a sleep falls outside, then wider by whole steps. */
data class RibbonAxis(val from: Int, val to: Int) {
    fun fraction(minute: Double): Float = ((minute - from) / (to - from)).toFloat().coerceIn(0f, 1f)

    fun minute(fraction: Float): Double = from + fraction.coerceIn(0f, 1f).toDouble() * (to - from)

    /** Clock hours to label, each with its place along the axis. */
    val hours: List<Pair<Int, Float>>
        get() = (from..to step STEP).map { Math.floorMod(it / 60 + 12, 24) to fraction(it.toDouble()) }

    companion object {
        const val STEP = 3 * 60
        val USUAL = RibbonAxis(6 * 60, 24 * 60)
        private const val LAST = 36 * 60

        /** One axis for every night drawn together, so an edge drifting down a stack is the schedule drifting. */
        fun of(nights: List<RibbonNight>): RibbonAxis {
            val onsets = nights.mapNotNull { n -> n.onsetTs?.let(n::minute) }
            val wakes = nights.mapNotNull { n -> n.wakeTs?.let(n::minute) }
            var from = USUAL.from
            var to = USUAL.to
            while (from > 0 && onsets.any { it < from }) from -= STEP
            while (to < LAST && wakes.any { it > to }) to += STEP
            return RibbonAxis(from, to)
        }
    }
}

/** A ribbon in fractions of its width: the renderer only multiplies. */
data class RibbonShape(
    val start: Float,
    val end: Float,
    /** How far each edge fades, centred on the edge; 0 is crisp. */
    val blur: Float,
    val marks: List<ClosedFloatingPointRange<Float>>,
) {
    companion object {
        /** An estimate is never drawn crisp, however sure; at no confidence the edge spreads over an hour and a half. */
        const val LEAST_BLUR_MINUTES = 14.0
        const val MOST_BLUR_MINUTES = 90.0

        /** Null for a night with nothing to draw: the track stays empty. */
        fun of(night: RibbonNight, axis: RibbonAxis): RibbonShape? {
            val onset = night.onsetTs?.let(night::minute) ?: return null
            val wake = night.wakeTs?.let(night::minute) ?: return null
            if (wake <= onset) return null
            val spread = LEAST_BLUR_MINUTES + (1 - night.confidence.coerceIn(0.0, 1.0)) * (MOST_BLUR_MINUTES - LEAST_BLUR_MINUTES)
            // Two fades wider than the sleep between them would leave no solid block at all.
            val blur = if (night.theirs) 0.0 else minOf(spread, (wake - onset) / 2)
            val marks = night.use.mapNotNull { use ->
                val from = night.minute(use.first).coerceIn(onset, wake)
                val to = night.minute(use.last).coerceIn(onset, wake)
                if (to < from || (to == from && (from == onset || from == wake))) null else axis.fraction(from)..axis.fraction(to)
            }
            return RibbonShape(axis.fraction(onset), axis.fraction(wake), (blur / (axis.to - axis.from)).toFloat(), marks)
        }
    }
}

/** Dragging an edge catches on moments the phone was really picked up or put down, else on whole five minutes. */
object RibbonSnap {
    const val CATCH_MINUTES = 12
    private const val GRID_MINUTES = 5
    const val SHORTEST_MINUTES = 20

    fun snap(minute: Double, moments: List<Double>, catchMinutes: Int = CATCH_MINUTES): Double {
        val nearest = moments.minByOrNull { abs(it - minute) }
        if (nearest != null && abs(nearest - minute) <= catchMinutes) return nearest
        return (minute / GRID_MINUTES).roundToInt() * GRID_MINUTES.toDouble()
    }
}

/** What Month says in figures: the usual length, and the hours most nights began in. */
data class MonthFigures(val usualSleepMinutes: Double, val onsetFrom: Int, val onsetTo: Int, val nights: Int) {
    companion object {
        const val MIN_NIGHTS = 7
        private const val ROUND_TO = 10

        /** Middle half of the onsets, to ten minutes, as minutes of the day; null while there are too few nights. */
        fun of(nights: List<RibbonNight>): MonthFigures? {
            val slept = nights.filter { it.onsetTs != null && it.wakeTs != null }
            if (slept.size < MIN_NIGHTS) return null
            val onsets = slept.map { it.minute(it.onsetTs!!) }.sorted()
            val lengths = slept.map { (it.wakeTs!! - it.onsetTs!!).toDouble() / LocalClock.MINUTE_MS }.sorted()
            fun clock(minute: Double) = Math.floorMod((minute / ROUND_TO).roundToInt() * ROUND_TO + 12 * 60, LocalClock.MINUTES_PER_DAY)
            return MonthFigures(quantile(lengths, 0.5), clock(quantile(onsets, 0.25)), clock(quantile(onsets, 0.75)), slept.size)
        }

        private fun quantile(sorted: List<Double>, q: Double): Double {
            val at = q * (sorted.size - 1)
            val low = at.toInt()
            val high = minOf(low + 1, sorted.lastIndex)
            return sorted[low] + (at - low) * (sorted[high] - sorted[low])
        }
    }
}
