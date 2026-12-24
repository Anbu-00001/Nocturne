package io.github.anbu00001.nocturne.tone

import io.github.anbu00001.nocturne.core.night.CueKind

/**
 * Every string on the main screens, the widgets and the evening notification. Eight words at most in each (ToneAuditTest),
 * and about 25 on a screen: the app was opened less each week as its text grew. What needs more words belongs in [Tone],
 * behind a tap.
 */
object Brief {
    object Nav {
        const val LAST_NIGHT = "Last night"
        const val TONIGHT = "Tonight"
        const val MONTH = "Month"
        const val STORY = "The whole night"
        const val PATTERNS = "Patterns"
        const val SETTINGS = "Settings"
        const val NEEDS_YOU = "Something needs you"
        const val BACK = "Back"
    }

    /** "23:10 – 06:30" */
    fun range(from: String, to: String) = "$from – $to"

    object Night {
        fun title(weekday: String) = "$weekday night"
        fun titleOf(date: String) = "Night of $date"
        const val ASK = "Is this right?"
        const val YES = "Yes"
        const val FIX = "Fix"
        const val UNDO = "Undo"
        const val SAVED = "Saved"
        /** After the times, where a tick and a pencil are all that asks. */
        fun asked(text: String) = "$text?"
        const val NO_SLEEP = "No sleep"
        const val NONE_FOUND = "No sleep found"
        const val DID_NOT_SLEEP = "I did not sleep"
        const val WHICH = "Which looks right?"
        const val THIS_ONE = "This one"
        const val NEITHER = "Neither"
        const val NOTHING = "Nothing recorded"
        const val EMPTY = "No nights yet"
        const val EMPTY_HINT = "The first appears after you sleep."
    }

    object Fix {
        const val TITLE = "Fix the night"
        const val HINT = "Drag the moon or sun"
        const val MOMENTS = "Or tap a moment"
        const val ASLEEP = "Asleep"
        const val AWAKE = "Awake"
        const val EARLIER = "5 minutes earlier"
        const val LATER = "5 minutes later"
        const val CLOCK = "Set on a clock"
        const val SET = "Set"
        const val SAVE = "Save"
        const val CANCEL = "Cancel"
    }

    /** A night told by what was noticed around it. */
    object Story {
        const val ASLEEP = "Asleep"
        const val AWAKE = "Awake"

        fun cue(kind: CueKind, count: Int, app: String?): String = when (kind) {
            CueKind.LAPTOP -> "Laptop last used"
            CueKind.MUSIC -> "Music stopped"
            CueKind.CHARGER -> "Charging"
            CueKind.CLOCK -> "Alarm set"
            CueKind.LAST_APP -> app ?: "Last app"
            CueKind.GOOD_NIGHT -> "Good night"
            CueKind.PHONE -> if (count == 1) "Phone used" else "Phone used, $count times"
            CueKind.ALARM -> if (count == 1) "Alarm" else "Alarm, $count times"
            CueKind.FIRST_APP -> app ?: "First app"
        }

        const val ESTIMATED = "estimated"
        const val YOURS = "as you said"

        const val EVENING = "The evening and night"
        const val CHECKS = "Quick checks"
        const val SCREEN = "Screen at night"
        const val MUSIC = "Evening music"
        fun usual(value: String) = "usually $value"
        fun sessions(count: Int) = if (count == 1) "Screen on once" else "Screen on $count times"
    }

    object Evening {
        const val ASK = "How was today?"
        const val ASK_BY_DAY = "How is today so far?"
        const val ENERGY = "How much energy?"
        const val HINT = "Tap a star"
        const val LIVELY = "lively"
        const val TIRED = "tired"
        const val HARD = "hard"
        const val GOOD = "good"
        const val CALM = "calm"
        const val TENSE = "tense"

        /** The room and the screen together, or this screen alone while no room light is measured. */
        const val DIM = "Dim light"
        const val EDGE = "Fairly bright"
        const val BRIGHT = "Bright light"
        const val SCREEN_DIM = "Dim screen"
        const val SCREEN_EDGE = "Fairly bright screen"
        const val SCREEN_BRIGHT = "Bright screen"
        fun from(time: String) = "Good night button from $time"

        const val ALARM = "Alarm"
        const val ALARMS = "Alarms"
        const val GOOD_NIGHT = "Good night"
        fun saidAt(time: String) = "Good night at $time"
    }

    object Month {
        const val USUAL = "Usually"
        fun pending(have: Int) = "Usual times after 7 nights, $have so far"
        const val CONFIRMED = "Confirmed"
        const val ESTIMATED = "Estimated"
        fun later(since: String) = "Asleep later since $since"
        fun earlier(since: String) = "Asleep earlier since $since"
    }

    /** Pictures of many nights. What each rests on, and its limits, are behind its info tap. */
    object Patterns {
        fun at(time: String) = "At $time"
        fun asleepOn(count: Int, of: Int) = "asleep on $count of $of nights"
        fun usualPending(have: Int) = "Starts after 14 nights, $have so far."
        const val WEEKDAYS = "By weekday"
        const val LENGTHS = "How long"
        fun usually(value: String) = "usually $value"
        const val WEEK = "This week"
        const val BEFORE = "Four weeks before"
        const val LATE_APPS = "Apps used late"
        fun with(nights: Int) = "used, $nights nights"
        fun without(nights: Int) = "not used, $nights nights"
        const val DAYS = "Your days"
        fun daysFrom(need: Int) = "After $need answers, shown with your sleep."
        const val DAYS_AFTER = "Sleep, and the day after"
        const val MUSIC = "Music"
        fun inWeek(duration: String) = "$duration in 7 days"
        const val SCREEN_OFF = "screen off"
        const val SCREEN_ON = "screen on"
        const val PHONE = "On the phone"
        const val FIGURES = "Every figure"
        const val WAITING = "More appears as nights are recorded."
    }

    object Settings {
        const val WORKING = "All working"
        const val EVENING_QUESTION = "Evening question"
        const val LIGHT_SENSOR = "Light sensor"
        const val LAPTOP = "Laptop"
        const val FOCUS = "Focus timer"
        const val EXPORT = "Export"
        const val ADVANCED = "Advanced"

        const val COLOURS = "Day colours"
        const val LIKE_PHONE = "Like phone"
        const val LIGHT = "Light"
        const val DARK = "Dark"

        const val WIDGETS = "Widgets"
        const val PLACE = "Place"
        const val HOLD_HOME = "Hold your home screen, then Widgets."

        const val NOT_PAIRED = "Not paired"
        const val NEVER = "Not synced yet"
        const val JUST_NOW = "Just now"
        fun minutesAgo(count: Long) = "$count min ago"
        fun hoursAgo(count: Long) = if (count == 1L) "1 hour ago" else "$count hours ago"
        fun daysAgo(count: Long) = if (count == 1L) "1 day ago" else "$count days ago"

        const val NO_ACCESS = "Usage access is off"
        const val BATTERY = "Battery limits may stop Nocturne"
        fun stale(days: Long) = if (days == 1L) "No new data for 1 day" else "No new data for $days days"
        const val LIGHT_REFUSED = "The light sensor stopped"
        fun laptopQuiet(since: String) = "No laptop data since $since"

        const val ALLOW = "Allow"
        const val UPDATE_NOW = "Update now"
        const val RESTART = "Restart"
        const val WHY = "Why"
    }

    /** What the launcher's picker calls each widget, and says about it, is in res/values/strings.xml in these words. */
    object Widget {
        const val NIGHT = "Last night"
        const val NIGHT_ABOUT = "Check last night with one tap."
        const val DAY = "How was today?"
        const val DAY_ABOUT = "Two taps, then your week in faces."
        const val MONTH = "Four weeks"
        const val MONTH_ABOUT = "Your last four weeks of nights."
        const val MOON = "Good night"
        const val MOON_ABOUT = "One tap as you put the phone down."
        const val ASLEEP = "Sleep well"
    }
}
