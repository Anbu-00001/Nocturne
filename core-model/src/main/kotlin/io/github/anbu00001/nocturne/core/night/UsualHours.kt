package io.github.anbu00001.nocturne.core.night

/**
 * How often this person was asleep at each quarter of an hour, over their latest [NIGHTS] nights with times. Drawn as a glow
 * behind the nights: where sleep has usually been lately. A description, not a target, and nothing is judged against it.
 *
 * Twenty-eight nights, because on this person's own history the shape then moved by 0.08 from week to week, against 0.16 with
 * fourteen nights and 0.27 with seven. No bedtime is predicted from it: over 54 of their nights the usual onset missed the
 * next one by 108 minutes in the middle case.
 */
class UsualHours private constructor(private val shares: DoubleArray, val nights: Int) {

    /** 0..1: the share of nights asleep at [minute] after noon. */
    fun at(minute: Double): Double = shares.getOrElse((minute / STEP_MINUTES).toInt()) { 0.0 }

    companion object {
        const val NIGHTS = 28
        const val MIN_NIGHTS = 14
        const val STEP_MINUTES = 15
        private const val STEPS = 36 * 60 / STEP_MINUTES

        /** From [nights], oldest first; null while fewer than [MIN_NIGHTS] of them have times. */
        fun of(nights: List<DrawnNight>): UsualHours? {
            val spans = nights.mapNotNull { it.span }.takeLast(NIGHTS)
            if (spans.size < MIN_NIGHTS) return null
            val shares = DoubleArray(STEPS) { step ->
                val middle = (step + 0.5) * STEP_MINUTES
                spans.count { middle in it }.toDouble() / spans.size
            }
            return UsualHours(shares, spans.size)
        }
    }
}
