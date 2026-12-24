package io.github.anbu00001.nocturne.tone

import io.github.anbu00001.nocturne.core.glance.SessionKind
import io.github.anbu00001.nocturne.core.metrics.MetricKey
import io.github.anbu00001.nocturne.core.reflect.GapLabel

/**
 * Nocturne's longer wording: what stands behind an info tap, every figure in words, Advanced, onboarding, notifications and
 * what a screen reader says. The screens themselves speak only through [Brief]. Both are in this module so the wording can be audited as a unit (spec §1.2,
 * correction 1).
 *
 * The data is merciless; the copy is not. Numbers describe the behaviour and never the person:
 * no adjectives about the user, no exclamation marks, no emoji. ToneAuditTest enforces the
 * mechanical part of that rule.
 */
object Tone {
    const val APP_NAME = "Nocturne"

    fun duration(ms: Long): String {
        val minutes = ms / 60_000
        return when {
            ms < 1_000 -> "under 1s"
            ms < 60_000 -> "${ms / 1000}s"
            minutes < 60 -> "${minutes}m"
            else -> "${minutes / 60}h ${minutes % 60}m"
        }
    }

    /** The same said aloud: "7 hours 20 minutes". */
    fun spokenDuration(ms: Long): String {
        val minutes = ms / 60_000
        fun count(value: Long, unit: String) = if (value == 1L) "1 $unit" else "$value ${unit}s"
        return listOfNotNull(
            count(minutes / 60, "hour").takeIf { minutes >= 60 },
            count(minutes % 60, "minute").takeIf { minutes % 60 > 0 || minutes < 60 },
        ).joinToString(" ")
    }

    fun kindLabel(kind: SessionKind): String = when (kind) {
        SessionKind.GLANCE_NO_UNLOCK -> "Lock screen check"
        SessionKind.GLANCE_UNLOCKED -> "Quick check"
        SessionKind.LOCKED_EXTENDED -> "Screen on, locked"
        SessionKind.SHORT -> "Short use"
        SessionKind.EXTENDED -> "Long use"
    }

    /** "22:05 to 09:00" */
    fun clockRange(from: String, to: String) = "$from to $to"

    object Details {
        fun about(section: String) = "About $section"
        const val CLOSE = "Close"
    }

    /** What a press does, for a screen reader that says "Double tap to" before it. */
    object Press {
        const val NIGHT = "open the whole night"
        const val PATTERNS = "open Patterns"
        const val CHOOSE = "choose this one"
        fun about(section: String) = "read about $section"
    }

    /** Whether what a row holds is on the page. */
    fun opened(open: Boolean) = if (open) "open" else "closed"

    /** Spec §7: one question, four taps, no text field unless asked for. */
    object Reflect {
        fun label(label: GapLabel): String = when (label) {
            GapLabel.DEEP_WORK -> "Deep work"
            GapLabel.LIGHT_WORK -> "Light work"
            GapLabel.REST -> "Rest"
            GapLabel.NOT_SURE -> "Not sure"
        }
        const val WEEK = "Phone down, last 7 days"
        const val WEEK_NOTE =
            "A gap is an hour or more without unlocking the phone, outside sleep and the evening window. Looking at the lock screen does not end one."
        fun labelledTime(label: String, duration: String) = "$label: $duration"
        fun unlabelled(count: Int) = if (count == 1) "1 gap has no label" else "$count gaps have no label"
        const val ALL_LABELLED = "Every gap this week has a label or was dismissed."
        const val SHOW_UNLABELLED = "Label them"
        const val HIDE_UNLABELLED = "Hide"
        fun gapLine(day: String, from: String, to: String, duration: String, atLaptop: String? = null) =
            if (atLaptop == null) "$day, $from to $to ($duration)" else "$day, $from to $to ($duration, $atLaptop at a laptop)"
    }

    /** Spec §7, "Pomodoro / focus timer". Interruptions are reported flatly, without commentary. */
    object Focus {
        const val FOCUS_LENGTH = "Focus length"
        const val BREAK_LENGTH = "Break length"
        fun minutes(count: Int) = "$count min"
        const val START_FOCUS = "Start focus"
        const val START_BREAK = "Start break"
        const val STOP = "Stop"
        const val FOCUS_RUNNING = "Focus"
        const val BREAK_RUNNING = "Break"
        fun endsAt(clock: String) = "Ends at $clock"
        const val NOT_EXEMPT = "Battery limits may make the timer late."
        const val INEXACT = "Exact alarms are off, so the timer may be a few minutes late."

        fun unlocks(count: Int) = if (count == 1) "1 unlock" else "$count unlocks"
        fun week(blocks: Int, unlocks: Int) =
            (if (blocks == 1) "Last 7 days: 1 focus block, " else "Last 7 days: $blocks focus blocks, ") + "${unlocks(unlocks)} during them"
        const val HISTORY = "Recent blocks"
        const val NO_BLOCKS = "No focus blocks yet."
        fun block(day: String, time: String, duration: String, unlocks: Int, completed: Boolean) =
            "$day $time, $duration" + (if (completed) "" else ", stopped early") + ", ${unlocks(unlocks)}"
        const val COUNT_NOTE =
            "Unlocks come from Android's usage events and are recounted at every save, so a count can change shortly after a block ends."

        const val CHANNEL_NAME = "Focus timer"
        const val CHANNEL_DESCRIPTION = "The end of a focus block or break you started."
        fun focusEnded(duration: String, unlocks: Int) = "Focus block of $duration ended, ${unlocks(unlocks)} during it"
        fun breakEnded(duration: String) = "Break of $duration ended"
    }

    object Light {
        const val CHANNEL_NAME = "Light measurement"
        const val CHANNEL_DESCRIPTION = "Shown while Nocturne can read the light sensor with the screen on."
        const val NOTIFICATION_TITLE = "Measuring light"
        const val NOTIFICATION_TEXT = "Reads the light sensor only while the screen is on."
        const val MODELLED_NOTE =
            "Light and melatonin figures are modelled from viewing distance, screen content and the room, not measured. " +
                "Sensitivity to evening light differs several-fold between people."

        /** Behind the evening's lamp. The 10 lux are melanopic, at the eyes (Brown et al., PLOS Biology 2022). */
        const val NOW_NOTE =
            "It is worked out from this screen's brightness and, while the light sensor is on, from the room. " +
                "The gap in the scale stands at 10 lux: the advice for the hours before bed is to stay under it, counted by its effect on the body clock (Brown et al., PLOS Biology 2022). " +
                "It is a model with a wide range, and sensitivity to evening light differs several-fold between people."

        /** The lamp's picture in a sentence. */
        fun now(name: String, lux: String, room: Boolean) = "$name. " + if (room) "$lux lux at your eyes now, modelled." else "$lux lux from this screen now, modelled. Room light is not measured."
        fun upTo(lux: String) = "Up to $lux"
        fun between(low: String, high: String) = "$low to $high"

        const val SECTION = "Light"
        fun sampler(running: Boolean) = if (running) "Light sensor: running" else "Light sensor: not running"
        fun lastSample(time: String, count: Int) = "Last sample $time, $count samples in the last 24 h"
        const val NO_SAMPLES = "No light samples yet."
        fun refused(time: String, reason: String) = "Android refused a background start at $time ($reason). Opening Nocturne starts it."
        fun sensor(name: String, step: String, max: String) = "Sensor: $name, steps of $step lux, up to $max lux"
        const val NO_SENSOR = "No light sensor reported, so room light is assumed."
        fun display(profile: String, minNits: String, peakNits: String) = "Screen model: $profile, $minNits to $peakNits nits"
        const val PROFILE_A18 = "Oppo A18, read from its display config"
        const val PROFILE_GENERIC = "generic, uncalibrated"
        fun warmFilter(state: String) = "Warm display filter now: $state"
        const val STATE_ON = "on"
        const val STATE_OFF = "off"
        const val STATE_UNREADABLE = "not readable"
        const val NOTIFICATION_PERMISSION = "Notification permission"
        const val ALLOW_NOTIFICATION = "Allow notifications"
        const val NOTIFICATION_NOTE =
            "Notifications are optional. Without them the light sensor still runs, and Android lists it under active apps. The evening question needs them."

        fun nightSuppression(mid: String, low: String, high: String) =
            "Melatonin held back before sleep, modelled: $mid% ($low to $high%)"
        fun coverage(measured: Int, screen: Int) = "Light measured for $measured of $screen screen minutes"
        const val DURATION_CLAMPED =
            "The exposure fell outside the 30 min to 4 h the suppression model was fitted on, so the nearest limit was used."
    }

    object Onboarding {
        const val TITLE = "Before anything is recorded"
        const val STEP_USAGE = "Usage access"
        const val USAGE_ACCESS_BODY =
            "Nocturne reads Android's list of screen and app times, never what is on the screen. " +
                "It stays on your phone, and on your laptop if you pair one."
        const val USAGE_ACCESS_BUTTON = "Open usage access settings"
        const val USAGE_ACCESS_GRANTED = "Usage access granted."
        const val STEP_BATTERY = "Background running"
        const val BATTERY_BODY =
            "Nocturne wakes for a moment every 15 minutes. If it is stopped for more than about 10 days, " +
                "the oldest of those days are lost."
        const val BATTERY_BUTTON = "Allow background running"
        const val BATTERY_GRANTED = "Nocturne can run in the background."
        const val VENDOR_TITLE = "ColorOS settings"
        val VENDOR_STEPS = listOf(
            "App info for Nocturne, Battery usage: allow background activity and auto launch.",
            "Recent apps: open the menu on Nocturne's card and lock it.",
        )
        const val VENDOR_LINK_LABEL = "Oppo steps at dontkillmyapp.com"
        const val VENDOR_LINK = "https://dontkillmyapp.com/oppo"
        const val OPEN_APP_INFO = "Open app info"
        const val STEP_WIDGET = "Widget"
        const val WIDGET_BODY = "Shows last night on your home screen. One tap says whether it is right."
        const val CONTINUE = "Continue"
        const val CONTINUE_NEEDS = "Allow usage access first."
    }

    object LastNight {
        fun nightTitle(date: String) = "Night of $date"
        const val EMPTY = "Nothing recorded for this night."
        const val RESTORED = "Restored from your laptop: times only."
        fun glances(counted: Int, withoutUnlock: Int) = "$counted quick checks, $withoutUnlock without unlocking"
        fun screenTime(duration: String, window: String) = "$duration with the screen on, $window"
        const val WINDOW_PROVISIONAL =
            "The 21:00 to 07:00 window is a placeholder until 7 nights have a confident sleep estimate."
        fun windowPersonal(nights: Int) =
            "The evening window runs from 3 h before you usually fall asleep until you usually wake, from $nights nights."
        fun wokenBy(trigger: String) = "woken by $trigger"
    }

    object Sleep {
        fun reported(onset: String, wake: String) = "Asleep $onset to $wake, as you entered it"
        fun spoken(length: String, onset: String, wake: String, theirs: Boolean) =
            if (theirs) "$length, asleep $onset to $wake, as you said" else "$length, asleep about $onset to $wake, estimated"
        const val BASIS = "Estimated from when the phone went quiet."
        const val CONFIDENCE_LOW = "low"
        const val CONFIDENCE_MEDIUM = "medium"
        const val CONFIDENCE_HIGH = "high"
        const val NONE = "No sleep estimate for this night yet. One appears after 06:00 the next morning."
        const val ONSET_TITLE = "Fell asleep around"
        const val WAKE_TITLE = "Woke around"
        const val NO_SLEEP_REPORTED = "No sleep this night, as you entered it"
        const val NO_SLEEP_FOUND = "No sleep found this night"
        const val NO_SLEEP_BASIS = "The quiet stretches look more like time away from the phone than sleep."
        const val LATENCY_TITLE = "Time to fall asleep (optional)"
        val LATENCY_BANDS = listOf("15 min or less", "16 to 30 min", "31 to 60 min", "Over 60 min")
        fun confirmed(onset: String, wake: String) = "Asleep about $onset to $wake, as you confirmed"
        const val NO_SLEEP_CONFIRMED = "No sleep this night, as you confirmed"
    }

    /**
     * The last seven nights beside the four weeks before them: the home-screen widget and the top of Patterns. Figures only,
     * each beside the person's own earlier figure and never beside a norm.
     */
    object Week {
        fun onset(nights: Int, onset: String) = "Fell asleep around $onset ($nights nights)."
        fun onsetBeside(nights: Int, onset: String, before: String) =
            "Fell asleep around $onset ($nights nights); $before in the four weeks before."
        fun spread(spread: String) = "Spread from night to night: $spread."
        fun spreadBeside(spread: String, before: String) =
            "Spread from night to night: $spread; $before in the four weeks before."
        fun length(median: String) = "Usual length $median."
        fun lengthBeside(median: String, before: String) = "Usual length $median; $before in the four weeks before."
        fun runs(short: Int, long: Int, sleepless: Int): String? {
            val parts = listOfNotNull(
                nights(short, "under 5 h").takeIf { short > 0 },
                nights(long, "of 9 h or more").takeIf { long > 0 },
                nights(sleepless, "without sleep").takeIf { sleepless > 0 },
            )
            return if (parts.isEmpty()) null else parts.joinToString(", ", postfix = ".").replaceFirstChar(Char::uppercase)
        }
        private fun nights(count: Int, what: String) = if (count == 1) "one night $what" else "$count nights $what"

        fun lateApp(app: String, withNights: Int, withOnset: String, withSleep: String, withoutNights: Int, withoutOnset: String, withoutSleep: String) =
            "$app late ($withNights nights): asleep around $withOnset for $withSleep. " +
                "Without ($withoutNights): $withoutOnset, $withoutSleep."
        const val LATE_APP_NOTE =
            "Late means open for 10 minutes or more in the 3 h before sleep. These are the two apps open longest then, over the last five weeks. " +
                "A difference does not say which leads to which: a late night leaves more room for an app as surely as an app can keep someone up."
    }

    /**
     * Listening, from the phone's player and the laptop's: first as part of the day (how much, and how much of it away from
     * a screen), then beside sleep. Figures and their limits only: nothing here says music did anything. Trials found
     * people rate their sleep a little better with it and did not find they fall asleep sooner (Jespersen et al., Cochrane
     * 2022), and one person's unrandomised nights can show less than a trial. No line names a hormone or a mood: neither is
     * measured here.
     */
    object Music {
        fun days(days: Int, of: Int, total: String, screenOff: String) =
            "Music on $days of the last $of days: up to $total, $screenOff of it with no screen in use."
        fun daysNone(of: Int) = "No music recorded in the last $of days."
        fun daysBefore(days: Int, of: Int, total: String) = "The $of days before: $days days, up to $total."
        fun evening(minutes: Int, lastHour: Int, screenOff: Int) =
            "Evening music: up to $minutes min, $lastHour in the last hour, $screenOff with no screen in use."
        const val EVENING_NONE = "No music recorded this evening."
        fun afterOnset(minutes: Int) = "A player was still running $minutes min into sleep."
        fun side(nights: Int, onset: String, sleep: String, spread: String) =
            "With evening music ($nights nights): asleep around $onset for $sleep, spread $spread."
        fun otherSide(nights: Int, onset: String, sleep: String, spread: String) =
            "Without ($nights nights): $onset, $sleep, spread $spread."
        fun screenOff(music: Int, screenOff: Int) =
            "Music nights: usually $music min, $screenOff with no screen in use."
        fun pending(with: Int, without: Int, need: Int) =
            "Compared from $need nights with music and $need without ($with and $without so far)."
        const val NONE_RECORDED =
            "No music has been recorded yet. On the phone it is read from Spotify's player; on the laptop, from the player while the laptop's watcher runs."
        const val NOTE =
            "Phone minutes are the time Spotify's player ran; a stop can be late. " +
                "These are your own nights and not a trial, so a difference is not an effect. " +
                "In trials, people with insomnia who listened to music rated their sleep a little better and did not clearly fall asleep sooner (Jespersen et al., Cochrane 2022)."
    }

    /**
     * The daily check-in and Patterns' "Rhythm" section. Rules beyond the audit's, from the evidence review of 10 Nov 2026:
     * nothing here reads a mood or a hormone from the data, because the phone measures neither. A research line states a
     * finding about people in a study, with its source, and is never turned into a statement about this person. Links
     * between the check-in and behaviour say "went with", give an interval, and stay hidden until there are 28 days.
     */
    object Mind {
        fun tension(value: Int) = "Tension $value of 5"
        fun pleasant(value: Int) = "Pleasant $value of 5"
        fun energy(value: Int) = "Energy $value of 5"
        fun today(pleasant: Int, energy: Int, tension: Int?) = "Today: ${day(pleasant, energy, tension)}"
        fun day(pleasant: Int, energy: Int, tension: Int?) =
            if (tension == null) "pleasant $pleasant of 5, energy $energy of 5" else "pleasant $pleasant of 5, energy $energy of 5, tension $tension of 5"

        // The evening notification (asked for by the owner, 10 Nov 2026): silent, once a day from 20:00, gone once answered.
        const val NOTIFY_CHANNEL = "Evening check-in"
        const val NOTIFY_CHANNEL_DESCRIPTION = "Once a day around 20:00, without sound, until today has an answer."

        const val SECTION = "Rhythm"
        fun jumps(pairs: Int, median: String, big: Int) =
            "Falling asleep moved by $median from one night to the next, usually; by over 2 h on $big of $pairs nights (five weeks)."
        fun jetlag(duration: String) = "Weekend shift: $duration between free and work nights (28 nights)."
        const val JETLAG_RESEARCH =
            "Weekend shift is called social jetlag in research. In one study of 145 adults, 2 h or more of it " +
                "has been linked with higher cortisol than 1 h or less (Rutters et al., J Biol Rhythms 2014). " +
                "That compares groups of people; it is not a reading of yours."
        fun alarmsEarly(mornings: Int, nights: Int, alarms: String, span: String) =
            "Alarms after Sunday to Wednesday nights: $mornings of $nights mornings, usually $alarms, over $span."
        fun alarmsOther(mornings: Int, nights: Int, alarms: String, span: String) =
            "After other nights: $mornings of $nights mornings, usually $alarms, over $span."
        fun musicWhen(morning: String, afternoon: String, evening: String) =
            "Music in five weeks: $morning before noon, $afternoon in the afternoon, $evening from 18:00."
        const val MUSIC_RESEARCH =
            "In lab studies, music people enjoy " +
                "has been shown to release dopamine at its peak moments (Salimpoor et al., Nat Neurosci 2011; Ferreri et al., PNAS 2019). " +
                "Across 104 trials, listening to music lowered stress measures a little to moderately (de Witte et al., Health Psychol Rev 2020). " +
                "Those are findings about groups of people; they say nothing about any amount of listening here."
        fun pickups(week: String, before: String) = "Unlocks a day: usually $week; $before in the four weeks before."
        const val PICKUPS_NOTE = "Unlocks are only counted; nothing more is read into them."

        fun alarmsSet(withAlarm: Int, nights: Int, together: Int) =
            "Alarm set in the evening on $withAlarm of $nights nights; the screen went quiet within half an hour on $together."
        fun alarmsSetLater(wait: String) = "On the others, usually $wait later."
        const val ALARMS_SET_NOTE = "An alarm counts as set when the Clock was opened in the evening 5 hours or more before it rang. It never moves a sleep estimate."

        const val LINKS_TITLE = "Your days beside your nights"
        fun linksWithheld(have: Int, need: Int) =
            "Shown from $need days with both an answer and a night ($have so far)."
        fun checkIns(count: Int, pleasant: String, energy: String) = "$count answers: usually pleasant $pleasant of 5, energy $energy of 5."
        fun linkSleepEnergy(slope: String, low: String, high: String, pairs: Int) =
            "An hour more sleep than the night before went with energy $slope points different ($low to $high, $pairs pairs of days)."
        fun linkSleepPleasant(slope: String, low: String, high: String, pairs: Int) =
            "An hour more sleep than the night before went with pleasantness $slope points different ($low to $high, $pairs pairs of days)."
        fun linkMusicPleasant(slope: String, low: String, high: String, pairs: Int) =
            "An hour more music than the day before went with pleasantness $slope points different ($low to $high, $pairs pairs of days)."
        const val LINKS_NOTE =
            "Day-to-day differences in your own days, three comparisons chosen before any answer existed. An interval that spans zero shows no link. " +
                "None of it shows what leads to what, and days without an answer are left out."
    }

    /** The home-screen widget. It is looked at, never pushed: nothing here lights the screen or makes a sound. */
    object Widget {
        const val EMPTY = "No nights yet"
        fun estimated(onset: String, wake: String, confidence: String) = "Asleep about $onset to $wake ($confidence confidence)"
    }

    object Month {
        /** The middle half of the nights, so half is the word and not most. */
        fun half(nights: Int, length: String, asleepFrom: String, asleepTo: String, awakeFrom: String, awakeTo: String) =
            "Usually $length. Half of your last $nights nights began between $asleepFrom and $asleepTo, and half ended between $awakeFrom and $awakeTo"
        const val TODAY = "today"
    }

    /** Behind the info tap of each picture in Patterns, and what a screen reader says for it; then every figure in words. */
    object Patterns {
        const val USUAL = "Your usual hours"
        const val USUAL_NOTE =
            "How often you were asleep at each quarter of an hour, over your last 28 nights with times. Slide along it to read any hour. " +
                "It describes those nights and is not a target."
        fun usualSpoken(nights: Int, from: String, to: String) = "Over your last $nights nights, at least half were asleep from $from to $to"
        private const val FILLED = "A filled night has your word for it, a hollow one is an estimate."
        const val LENGTHS_NOTE = "Your last 28 nights with times, by how long they were. $FILLED"
        const val WEEKDAYS_NOTE = "The last six weeks. $FILLED The light behind a weekday runs from its usual falling asleep to its usual waking."
        fun weekdaySpoken(day: String, nights: Int, from: String, to: String) =
            if (nights == 1) "$day, 1 night, $from to $to" else "$day, $nights nights, usually $from to $to"
        fun lengthsSpoken(nights: Int, shortest: String, longest: String, usual: String) = "$nights nights from $shortest to $longest, usually $usual"
        fun stretchSpoken(name: String, from: String, duration: String) = "$name: asleep around $from for $duration"
        const val DAYS_NOTE =
            "Each face is one day, set by how long you slept the night before it and by how much energy you said it had. " +
                "These are your own days as you answered them. They do not show what leads to what."
        fun daysSpoken(answered: Int, of: Int) = "$answered of the last $of days have an answer"
        fun daysAfterSpoken(days: Int, shortest: String, longest: String, energy: String, pleasant: String) =
            "$days days after nights of $shortest to $longest: usually energy $energy and pleasant $pleasant of 5"
        const val PHONE_NOTE =
            "A quick check is the screen lit for a moment, locked or unlocked, counted from noon to noon. Screen at night is the time it was on " +
                "from 3 h before you usually fall asleep until you usually wake."
        fun columnsSpoken(name: String, nights: Int, usual: String, most: String) = "$name over $nights nights: usually $usual, $most at most"

        const val REGULARITY = "Regularity"
        const val REGULARITY_NOTE =
            "The Sleep Regularity Index can fall below 0, when sleep tends to flip from one day to the next. Each figure waits for its window to hold enough recorded nights. Sleep figures come from the sleep estimates " +
                "and your entered times; rhythm figures come from screen use, not movement, so they are not comparable " +
                "with actigraphy studies."
        fun regularityWindow(nights: Int) = "Last $nights nights"
        const val SLEEP_TIMING = "Sleep timing"
        const val SCREEN_RHYTHM = "Screen-use rhythm"

        /** Minute-valued figures to the whole minute: a regularity window cannot resolve seconds. */
        fun roundedMinutes(minutes: Double): String =
            if (minutes < 1) "under 1m" else duration(kotlin.math.round(minutes).toLong() * 60_000)

        fun sri(value: String) = "Sleep Regularity Index: $value (100 is the same every day, 0 is random)"
        fun onsetSpread(duration: String) = "Spread of falling asleep: $duration"
        fun socialJetlag(duration: String) = "Weekend shift: $duration"
        fun phaseDeviation(hours: String) = "Composite phase deviation: $hours h a night on average"
        fun stability(value: String) = "Day-to-day stability (IS): $value of 1"
        fun fragmentation(value: String) = "Hour-to-hour fragmentation (IV): $value, where 0 is smooth and 2 is noise"
        fun quietest(start: String) = "Quietest 5 hours start around $start"
        fun busiest(start: String) = "Busiest 10 hours start around $start"
        fun amplitude(value: String) = "Relative amplitude (RA): $value of 1"
        fun functionIndex(value: String) = "Circadian function index: $value of 1"

        const val SLEEP_CHECK = "Screen rhythm beside the sleep estimates"
        fun quietestAsleep(percent: String) = "Asleep for $percent of the quietest 5 hours"
        fun stabilityFromSleep(value: String) = "Stability (IS) from sleep times alone: $value of 1"
        fun fragmentationFromSleep(value: String) = "Fragmentation (IV) from sleep times alone: $value"
        const val SCREEN_RHYTHM_NOT_REST =
            "The quietest screen hours were mostly awake time in this window, so the screen-use figures describe phone habits more than rest."

        fun metricName(key: MetricKey): String = when (key) {
            MetricKey.SRI -> "The Sleep Regularity Index"
            MetricKey.ONSET_SD -> "Spread of falling asleep"
            MetricKey.SOCIAL_JETLAG -> "Weekend shift"
            MetricKey.CPD -> "Composite phase deviation"
            MetricKey.IS -> "Stability (IS)"
            MetricKey.IV -> "Fragmentation (IV)"
            MetricKey.L5 -> "The quietest 5 hours"
            MetricKey.M10 -> "The busiest 10 hours"
            MetricKey.RA -> "Relative amplitude"
            MetricKey.CFI -> "The circadian function index"
            MetricKey.IS_SLEEP -> "Stability from sleep times"
            MetricKey.IV_SLEEP -> "Fragmentation from sleep times"
            MetricKey.L5_ASLEEP -> "The sleep check"
        }
        fun needsNights(name: String, have: Int, need: Int) = "$name needs $need recorded nights in this window; $have so far"
        fun needsPairs(name: String, have: Int, need: Int) = "$name needs $need back-to-back pairs of nights; $have so far"
        fun needsCoverage(name: String, have: Int, need: Int) = "$name needs $need% of the window recorded; $have% so far"
        fun needsDayTypes(name: String) = "$name needs both free nights and work nights in the window"
        fun noVariation(name: String) = "$name is undefined while nothing in the window varies"
    }

    /** Phase 3.5: the drift sentinel. A posterior, never a verdict (analytics spec, pitfall 6). */
    object Shifts {
        const val SECTION = "Shifts"
        fun onsetWithheld(have: Int, need: Int) = "When you fall asleep: checked from $need nights ($have so far)."
        fun sriWithheld(have: Int, need: Int) = "Weekly regularity: checked from $need weeks ($have so far)."
        fun onsetSteady(probability: String) = "When you fall asleep: no shift in 6 weeks (P = $probability)."
        fun sriSteady(probability: String) = "Weekly regularity: no shift in 6 weeks (P = $probability)."
        fun onsetShift(around: String, before: String, after: String, probability: String, nights: Int) =
            "Falling asleep appears to have moved around $around, from about $before to about $after " +
                "(P = $probability, $nights nights since)."
        fun sriShift(around: String, before: String, after: String, probability: String, weeks: Int) =
            "Weekly regularity appears to have moved around the week ending $around, from $before to $after " +
                "(P = $probability, $weeks weeks since)."
        const val NOTE =
            "P is the probability of a lasting change, from a changepoint model (Bayesian online changepoint detection), not a finding. " +
                "It looks for a lasting shift, so one late night does not count."
    }

    /** Phase 4: laptop use sent from ActivityWatch on the laptop. */
    object Laptop {
        const val SECTION = "Laptop"
        const val NONE =
            "No laptop has sent its use. On the laptop, with the phone on USB: python3 tools/activitywatch/nocturne_aw.py sync"
        fun host(host: String, sent: String, upTo: String, periods: Int) = "$host: sent $sent, use recorded up to $upTo ($periods periods in that send)"
        fun panel(widthMm: Int, heightMm: Int, peakNits: String) = "Panel $widthMm x $heightMm mm, $peakNits nits at full backlight"
        const val NOTE =
            "Time at a laptop counts as awake for sleep estimates, and its screen adds to the modelled evening light. " +
                "What the screen shows is not recorded, so the light range covers dark and light pages."
        fun eveningMinutes(minutes: Int) = "$minutes of those minutes at a laptop, its screen included"

        /** Phase 6: the laptop was on and nothing recorded its use, so its share of the evening is a floor. */
        fun eveningGap(minutes: Int) =
            "The laptop was on for $minutes minutes of this evening with nothing recording it, so this figure may be low."

        /** The laptop's programs are not running: said in Settings behind a dot on its icon, because twice it went unseen for two weeks. */
        const val QUIET_DETAIL =
            "Screen time, light and sleep estimates since then leave the laptop out. Its recording programs start when you log in to it. " +
                "If they did not, run this on the laptop: tools/activitywatch/install-services.sh"

        /** Phase 5: the phone and the laptop exchange over the home Wi-Fi, started by the phone. */
        const val SYNC_TITLE = "Wi-Fi sync"
        const val SYNC_NOT_PAIRED =
            "No laptop is paired. On the laptop, with the phone on USB: python3 tools/activitywatch/nocturne_aw.py pair"
        fun syncPaired(name: String) =
            "Paired with $name. About every 15 minutes on Wi-Fi the phone sends its sessions and nights to it and takes the laptop's use in reply."
        const val SYNC_NOTE =
            "Only the paired laptop is contacted: its certificate is pinned, each request is signed with a secret from pairing, " +
                "and addresses outside a home or office network are refused. The laptop answers only while it is on."
        const val SYNC_NEVER = "No exchange yet."
        fun syncOk(at: String, spans: Int, nights: Int) = "Last exchange $at: $spans laptop periods received, $nights nights updated"
        fun syncTried(at: String, result: String) = "Last try $at: $result"
        const val SYNC_UNREACHABLE = "the laptop did not answer (it is off, or on another network)"
        const val SYNC_OFF_WIFI = "the phone is not on Wi-Fi"
        const val SYNC_WRONG_CERT = "something else answered at the laptop's address; pair the laptop once more over USB"
        const val SYNC_REJECTED = "the laptop did not accept the secret; pair the laptop once more over USB"
        const val SYNC_CLOCK = "the phone's and the laptop's clocks differ by more than five minutes"
        const val SYNC_NO_AW = "the laptop is on but ActivityWatch is not running there"
        fun syncFailed(detail: String) = "the exchange broke off: $detail"
        const val SYNC_NOW = "Sync now"
        const val SYNC_RUNNING = "Syncing"
        const val SYNC_FORGET = "Forget this laptop"
    }

    object Settings {
        const val PERMISSIONS = "Permissions"
        const val USAGE_ACCESS = "Usage access"
        const val BATTERY_EXEMPT = "Free of battery limits"
        const val GRANTED = "granted"
        const val MISSING = "missing"
        fun status(name: String, state: String) = "$name: $state"

        const val HARVESTER = "Saving"
        const val NEVER_RUN = "Nothing has been saved yet."
        fun lastRun(time: String, outcome: String) = "Last run $time: $outcome"
        fun daysSinceSuccess(days: Long) = "$days days since the last save"
        fun gapWarning(days: Long) =
            "No new data for $days days. Android keeps about 10 days of events, so older days are lost."
        fun workState(state: String) = "Background job: $state"
        fun nextRun(minutes: Long) = "Next scheduled run in about $minutes min"
        fun counts(rawEvents: Long, sessions: Long) = "$rawEvents raw events, $sessions sessions"
        const val HARVEST_NOW = "Save now"

        const val CLASSIFIER = "Sorting"
        fun unlockEvidence(fromKeyguard: Boolean) =
            if (fromKeyguard) "Unlocks read from keyguard events" else "No keyguard events seen; unlocks inferred from apps"
        fun thresholds(lockedSeconds: Long, unlockedSeconds: Long, shortMinutes: Long) =
            "Quick check: under ${lockedSeconds}s locked, under ${unlockedSeconds}s unlocked. " +
                "Short use runs up to $shortMinutes min."
        const val LOCKED_WAKE_PACKAGES = "Apps seen on locked wakes, last 7 days"
        const val NONE_YET = "None in the last 7 days."
        fun packageCount(packageName: String, count: Int) = "$packageName: $count"
        const val RECOMPUTE_ALL = "Work everything out from the start"
        fun recomputed(sessions: Int) = "Done: $sessions sessions and every night."

        const val SLEEP = "Sleep"
        fun habitual(onset: String, wake: String, nights: Int) = "Usually asleep $onset to $wake ($nights nights)"
        const val HABITUAL_PENDING =
            "Your usual times appear after 7 sure nights."
        fun eveningWindow(window: String) = "Evening window: $window"
        fun screenTimeout(duration: String) = "Screen-off timeout: $duration"
        fun reports(count: Int) = "Nights you answered: $count"

        const val DATA = "Data"
        const val EXPORT_CSV = "Export raw events as CSV"
        fun exported(rows: Long) = "Exported $rows rows."
        const val EXPORT_ALL_NOTE =
            "Export makes one zip file with every table as a CSV: events, sessions, nights, light, charging, sleep times you entered, " +
                "gap labels (whether a note exists, not its text), focus blocks, laptop use, and this phone's model, " +
                "Android version and permissions. It stays on this phone until you share it."
        fun exportedAll(rows: Long, tables: Int) = "Exported $rows rows in $tables tables."
        fun exportFailed(reason: String) = "The export did not finish: $reason"
        const val WIPE = "Delete all data"
        const val WIPE_TITLE = "Delete all data?"
        const val WIPE_BODY =
            "Every night, answer and light sample goes from this phone, nights restored from your laptop included. " +
                "About 10 days of phone events come back at the next save, because Android still holds them; the rest cannot be recovered here."
        const val CANCEL = "Cancel"
        const val DELETE = "Delete"
    }

    object HarvestOutcome {
        const val OK = "ok"
        const val USER_LOCKED = "skipped, phone not unlocked since boot"
        const val NO_ACCESS = "skipped, usage access missing"
        const val FAILED = "failed"
    }

    object Trigger {
        const val NOTIFICATION = "a notification"
        const val ALARM = "an alarm"
        const val CALL = "a call"
    }
}
