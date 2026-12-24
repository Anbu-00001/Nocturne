package io.github.anbu00001.nocturne.core.night

/** What one glance at Nocturne is about at this hour. The app opens on it and the main widget shows it. */
enum class Moment {
    /** The night just gone: is this right? */
    NIGHT,

    /** The evening, not yet answered: how was today? */
    DAY,

    /** The evening, answered: good night. */
    BED,

    /** Good night was said, and nothing is known of the night yet. */
    ASLEEP,
    ;

    companion object {
        /** A night still without an answer keeps its place this far into the evening; after that it can be answered in the app. */
        const val NIGHT_LINGERS_MINUTES = 60

        /**
         * [windowOpen]: the evening window, from three hours before the usual sleep to the usual waking. [tonightKnown]: tonight's
         * sleep is already worked out, which only happens in the morning, inside the same window. [nightOpen]: the last night still
         * waits for its answer, and [openForMinutes] is how long the window has been open.
         */
        fun at(
            windowOpen: Boolean,
            tonightKnown: Boolean,
            dayAnswered: Boolean,
            saidGoodNight: Boolean,
            nightOpen: Boolean = false,
            openForMinutes: Int = NIGHT_LINGERS_MINUTES,
        ): Moment = when {
            !windowOpen || tonightKnown -> NIGHT
            saidGoodNight -> ASLEEP
            nightOpen && openForMinutes < NIGHT_LINGERS_MINUTES -> NIGHT
            dayAnswered -> BED
            else -> DAY
        }
    }
}
