package io.github.anbu00001.nocturne.tone

/**
 * Every string on Night, Month, Settings and the widgets. Eight words at most in each (ToneAuditTest), and about 25 on a
 * screen: the app was opened less each week as its text grew. What needs more words belongs in [Tone], behind a tap.
 */
object Brief {
    object Nav {
        const val NIGHT = "Night"
        const val MONTH = "Month"
        const val SETTINGS = "Settings"
        const val BACK = "Back"
        const val DETAILS = "Details"
    }

    /** "23:10 – 06:30" */
    fun range(from: String, to: String) = "$from – $to"

    object Night {
        fun title(day: String) = "$day night"
        const val TONIGHT = "Tonight"
        const val RIGHT = "Right"
        const val FIX = "Fix"
        const val UNDO = "Undo"
        const val NO_SLEEP = "No sleep"
        const val WHICH = "Which looks right?"
        const val NEITHER = "Neither"
        const val EMPTY = "No nights yet"
        const val EMPTY_HINT = "The first appears after you sleep."
    }

    object Fix {
        const val HINT = "Drag either edge"
        const val EXACT = "Exact times"
        const val SAVE = "Save"
        const val CANCEL = "Cancel"
    }

    object Evening {
        const val ASK = "How was today?"
        const val LIVELY = "Lively"
        const val DRAINED = "Drained"
        const val ROUGH = "Rough"
        const val GOOD = "Good"
        const val CALM = "Calm"
        const val TENSE = "Tense"
        const val LIGHT = "Light"
        const val LOW = "Low"
        const val MEDIUM = "Medium"
        const val HIGH = "High"
        const val LIMIT = "10 lux"
    }

    object Month {
        /** The middle half of the nights, so half is the word and not most. */
        fun half(from: String, to: String) = "Usual night. Half start $from – $to"
        const val PENDING = "Figures come after 7 nights."
        fun shift(day: String) = "Sleep start moved around $day"
    }

    object Settings {
        const val WORKING = "All working"
        const val EVENING_QUESTION = "Evening question"
        const val LIGHT_SENSOR = "Light sensor"
        const val LAPTOP = "Laptop"
        const val FOCUS = "Focus timer"
        const val EXPORT = "Export"
        const val WIDGET = "Add widget"
        const val ADVANCED = "Advanced"

        const val NOT_PAIRED = "Not paired"
        const val NEVER = "Not yet"
        const val JUST_NOW = "Just now"
        fun ago(duration: String) = "$duration ago"

        const val NO_ACCESS = "Usage access is off"
        const val BATTERY = "Battery saver may stop Nocturne"
        fun stale(days: Long) = if (days == 1L) "Nothing saved for 1 day" else "Nothing saved for $days days"
        const val LIGHT_REFUSED = "Android stopped the light sensor"
        fun laptopQuiet(since: String) = "Laptop silent since $since"

        const val ALLOW = "Allow"
        const val SAVE_NOW = "Save now"
        const val RESTART = "Restart"
        const val WHY = "Why"
    }

    object Widget {
        const val ASLEEP_FROM = "Asleep from?"
    }
}
