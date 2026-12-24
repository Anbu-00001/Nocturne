package io.github.anbu00001.nocturne.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import io.github.anbu00001.nocturne.core.light.Band
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.night.NightAxis
import io.github.anbu00001.nocturne.core.night.WeekStrip
import io.github.anbu00001.nocturne.data.NightTotals
import io.github.anbu00001.nocturne.draw.Palette
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import io.github.anbu00001.nocturne.widget.WidgetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The screens at the A18's size (360 by 800 dp), drawn from made-up nights: their buttons do what they say, the three main
 * ones hold at most 25 words, and every look of each passes [Pictures] and lands in build/screens to be looked at.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private val pictures by lazy { Pictures(compose) }

    private val lastNight = drawn("2026-12-17", use = USE)
    private val asked = ShownNight(lastNight, noSleep = false, canConfirm = true, canUndo = false, cues = CUES)
    private val nights = sampleMonth()
    private val rival = drawn("2026-12-17", "02:20", "10:15")

    private fun week(shown: ShownNight): List<WeekDay> {
        val byDate = nights.associateBy { it.date } + (shown.drawn.date to shown.drawn)
        return WeekStrip.dates(LocalDate.parse("2026-12-17"), shown.drawn.date).map { WeekDay(it, byDate[it]) }
    }

    private fun morning(night: ShownNight = asked) = NightState(loaded = true, today = TODAY, night = night, week = week(night))

    private fun assertBudget() = pictures.words().let { assertTrue("${it.size} words: $it", it.size <= 25) }

    private fun node(description: String): SemanticsNodeInteraction = compose.onNodeWithContentDescription(description, substring = true)

    private fun exactly(description: String): SemanticsNodeInteraction = compose.onNodeWithContentDescription(description)

    // The night.

    @Test
    fun lastNight() {
        val taps = ArrayList<String>()
        pictures.draw("night") {
            Frame(Tab.NIGHT) {
                NightContent(
                    morning(), Top(Brief.Nav.LAST_NIGHT, onSettings = { taps += "settings" }), ::sampleLabel,
                    onRight = { taps += "right ${it.date}" }, onFix = { taps += "fix" }, onPick = { taps += "pick $it" }, onStory = { taps += "story $it" },
                )
            }
        }
        assertBudget()
        for (text in listOf("7h 20m", "23:10", Brief.Night.ASK)) compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
        // The waking in the sky, and the alarm that rang then.
        compose.onAllNodesWithText("06:30", useUnmergedTree = true).assertCountEquals(2)
        compose.onNodeWithText(Brief.Night.YES).performClick()
        compose.onNodeWithText(Brief.Night.FIX).performClick()
        exactly("7 hours 20 minutes, asleep about 23:10 to 06:30, estimated").performClick()
        node("Chat, 23:02. Phone used, 2 times, 03:30. Alarm, 3 times, 06:30. Videos, 06:42").performClick()
        node("Wed 16 Dec").performScrollTo().performClick()
        node(Brief.Nav.SETTINGS).performClick()
        assertEquals(listOf("right 2026-12-17", "fix", "story 2026-12-17", "story 2026-12-17", "pick 2026-12-16", "settings"), taps)
    }

    @Test
    fun everythingAboutLastNightFitsWithoutScrolling() {
        pictures.draw("night-fits", Look.DAY) { Frame(Tab.NIGHT) { NightContent(morning(), labels = ::sampleLabel) } }
        node("Thu 17 Dec. 7 hours").assertIsDisplayed()
        val last = compose.onNodeWithContentDescription("Thu 17 Dec. 7 hours", substring = true).fetchSemanticsNode()
        assertEquals("the week strip is whole", last.size.height.toFloat(), last.boundsInRoot.height, 1f)
    }

    @Test
    fun answered() {
        val taps = ArrayList<String>()
        val night = asked.copy(drawn = lastNight.copy(theirs = true), canConfirm = false, canUndo = true)
        pictures.draw("night-answered") {
            Frame(Tab.NIGHT) { NightContent(morning(night), labels = ::sampleLabel, onFix = { taps += "fix" }, onUndo = { taps += "undo ${it.date}" }) }
        }
        assertBudget()
        compose.onNodeWithText(Brief.Night.YES).assertDoesNotExist()
        compose.onNodeWithText(Brief.Night.SAVED).assertIsDisplayed()
        exactly("7 hours 20 minutes, asleep 23:10 to 06:30, as you said").assertIsDisplayed()
        compose.onNodeWithText(Brief.Night.UNDO).performClick()
        compose.onNodeWithText(Brief.Night.FIX).performClick()
        assertEquals(listOf("undo 2026-12-17", "fix"), taps)
    }

    /** A night kept on the laptop alone: its times, no traces, nothing to undo. */
    @Test
    fun aRestoredNight() {
        val taps = ArrayList<String>()
        val night = ShownNight(drawn("2026-11-04", "01:30", "09:50", theirs = true), noSleep = false, canConfirm = false, canUndo = false)
        pictures.draw("night-restored") {
            Frame(Tab.NIGHT) { NightContent(morning(night), labels = ::sampleLabel, onStory = { taps += "story" }) }
        }
        compose.onNodeWithText(Brief.Night.UNDO).assertDoesNotExist()
        compose.onNodeWithText(Brief.Night.FIX).assertIsDisplayed()
        node(Brief.Nav.STORY).performClick()
        assertEquals(listOf("story"), taps)
    }

    @Test
    fun aNightWithoutSleep() {
        val night = ShownNight(lastNight.copy(onsetTs = null, wakeTs = null, use = emptyList()), noSleep = true, canConfirm = true, canUndo = false)
        val taps = ArrayList<String>()
        pictures.draw("night-none") { Frame(Tab.NIGHT) { NightContent(morning(night), onRight = { taps += "right ${it.span}" }, onFix = { taps += "fix" }) } }
        // Nobody has said so yet: none was found, which is not the same as none.
        exactly(Brief.Night.NONE_FOUND).assertIsDisplayed()
        compose.onNodeWithText(Brief.Night.ASK).assertIsDisplayed()
        // A bare Yes could mean either, so the button says what it keeps.
        compose.onNodeWithText(Brief.Night.YES).assertDoesNotExist()
        compose.onNodeWithText(Brief.Night.DID_NOT_SLEEP).performClick()
        compose.onNodeWithText(Brief.Night.FIX).performClick()
        assertEquals(listOf("right null", "fix"), taps)
    }

    @Test
    fun unsure() {
        val taps = ArrayList<String>()
        val night = asked.copy(drawn = lastNight.copy(confidence = 0.2), rival = rival)
        pictures.draw("night-unsure") {
            Frame(Tab.NIGHT) {
                NightContent(
                    morning(night), labels = ::sampleLabel, onRight = { taps += "this one ${rangeText(it)}" },
                    onFix = { taps += "fix" }, onNoSleep = { taps += "none" },
                )
            }
        }
        assertBudget()
        compose.onNodeWithText(Brief.Night.YES).assertDoesNotExist()
        exactly("7 hours 20 minutes, asleep about 23:10 to 06:30, estimated").performClick()
        exactly("7 hours 55 minutes, asleep about 02:20 to 10:15, estimated").performClick()
        compose.onNodeWithText(Brief.Night.NEITHER).performClick()
        compose.onNodeWithText(Brief.Night.DID_NOT_SLEEP).performClick()
        assertEquals(listOf("this one 23:10 – 06:30", "this one 02:20 – 10:15", "fix", "none"), taps)
    }

    @Test
    fun nothingYet() {
        pictures.draw("night-empty") { Frame(Tab.NIGHT) { NightContent(NightState(loaded = true)) } }
        compose.onNodeWithText(Brief.Night.EMPTY).assertIsDisplayed()
        compose.onNodeWithText(Brief.Night.EMPTY_HINT).assertIsDisplayed()
    }

    @Test
    fun largeTextStillSaysAndAsksEverything() {
        pictures.draw("night-large", Look.LARGE) { Frame(Tab.NIGHT) { NightContent(morning(), labels = ::sampleLabel) } }
        // The figures in the sky cannot grow that far, so the times are written out below it as well.
        compose.onNodeWithText("23:10 – 06:30").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(Brief.Night.FIX).performScrollTo().assertIsDisplayed()
        node("Fri 11 Dec").performScrollTo().assertIsDisplayed()
    }

    // The evening.

    private val evening = TonightState(
        today = TODAY, offsetMinutes = 330, evening = true, light = LightNow(Band(3.6, 5.0, 12.4), room = true), alarmAt = ist("2026-12-19T06:30"), days = sampleFaces(9, today = false),
    )

    /** Where the star of a day stands. */
    private fun star(pleasant: Int, energy: Int): Offset = exactly("pleasant $pleasant of 5, energy $energy of 5").fetchSemanticsNode().boundsInRoot.center

    @Test
    fun theEveningAsksHowTheDayWas() {
        val given = ArrayList<CheckIn>()
        val taps = ArrayList<String>()
        pictures.draw("tonight") { Frame(Tab.TONIGHT) { TonightContent(evening, onCheckIn = { given += it }, onGoodNight = { taps += "good night" }, onAlarms = { taps += "alarms" }) } }
        assertBudget()
        // Seen as a word and a place on a scale; its figures are for a screen reader and for whoever taps.
        compose.onNodeWithText(Brief.Evening.EDGE, useUnmergedTree = true).assertIsDisplayed()
        exactly("Fairly bright. 4 to 12 lux at your eyes now, modelled.").performClick()
        compose.onNodeWithText("4 to 12 lux", substring = true).assertIsDisplayed()
        compose.onNodeWithText(Tone.Details.CLOSE).performClick()
        node("Alarm 06:30").performClick()
        // No row of brows before there is a day to give them to.
        compose.onAllNodesWithContentDescription("Tension", substring = true).assertCountEquals(0)
        exactly("pleasant 2 of 5, energy 5 of 5").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(CheckIn(2, 5)), given)
        compose.onAllNodesWithContentDescription("Tension", substring = true).assertCountEquals(5)
        compose.onNodeWithText(Brief.Evening.GOOD_NIGHT).performClick()
        assertEquals(listOf("alarms", "good night"), taps)
        // The day is told and the sky is the night's: no star left to tap.
        exactly("pleasant 2 of 5, energy 5 of 5").assertDoesNotExist()
    }

    @Test
    fun aStarIsTappedAndTheMoonIsDragged() {
        val given = ArrayList<CheckIn>()
        pictures.draw("tonight-tap", Look.EVENING) { Frame(Tab.TONIGHT) { TonightContent(evening, onCheckIn = { given += it }) } }
        val sky = compose.onNode(SemanticsMatcher("the screen") { it.isRoot })
        val lively = star(4, 5)
        sky.performTouchInput { down(lively); up() }
        assertEquals(CheckIn(4, 5), given.last())
        val from = star(4, 5)
        val to = star(2, 2)
        sky.performTouchInput {
            down(from)
            for (step in 1..12) moveTo(from + (to - from) * (step / 12f))
            up()
        }
        assertEquals(CheckIn(2, 2), given.last())
        assertEquals(2, given.size)
        exactly("pleasant 2 of 5, energy 2 of 5").assertIsSelected()
        pictures.save("tonight-dragged-evening")
        // A star beside the moon is chosen by a tap on the near side of it, though that is within the moon's reach.
        val beside = star(3, 2)
        sky.performTouchInput { down(beside + (to - beside) * 0.4f); up() }
        assertEquals(CheckIn(3, 2), given.last())
    }

    @Test
    fun theEveningAnsweredLeavesTheBrowsAndGoodNight() {
        val given = ArrayList<CheckIn>()
        pictures.draw("tonight-answered") {
            Frame(Tab.TONIGHT) { TonightContent(evening.copy(checkIn = CheckIn(4, 2, 1), light = LightNow(Band(0.4, 1.2, 4.0), room = false), alarmAt = null), onCheckIn = { given += it }) }
        }
        assertBudget()
        // A dim screen in a room nobody measured is a dim screen and no more.
        compose.onNodeWithText(Brief.Evening.SCREEN_DIM, useUnmergedTree = true).assertIsDisplayed()
        exactly("Dim screen. Up to 4 lux from this screen now, modelled. Room light is not measured.").assertIsDisplayed()
        compose.onNodeWithText(Brief.Evening.DIM, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText(Brief.Evening.ALARMS).assertIsDisplayed()
        exactly(Tone.Mind.tension(1)).assertIsSelected().performScrollTo().performClick()
        exactly(Tone.Mind.tension(5)).performClick()
        assertEquals("the same brows twice take them back", listOf(CheckIn(4, 2, null), CheckIn(4, 2, 5)), given)
    }

    /** Both answers show at once; the database agrees a moment later, and where it never does it is right. */
    @Test
    fun whatWasPressedShowsBeforeItIsStored() {
        var stored by mutableStateOf(evening.copy(checkIn = CheckIn(4, 2)))
        val given = ArrayList<CheckIn>()
        pictures.draw("tonight-tap", Look.EVENING) { Frame(Tab.TONIGHT) { TonightContent(stored, onCheckIn = { given += it }) } }
        compose.onNodeWithText(Brief.Evening.GOOD_NIGHT).performClick()
        compose.onNodeWithText(Brief.Night.UNDO).assertIsDisplayed()
        stored = stored.copy(goodNightAt = ist("2026-12-18T23:04"))
        compose.onNodeWithContentDescription(Brief.Evening.saidAt("23:04")).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(700)
        compose.onNodeWithText(Brief.Night.UNDO).performClick()
        compose.onNodeWithText(Brief.Night.UNDO).assertDoesNotExist()
        stored = stored.copy(goodNightAt = null)
        compose.waitForIdle()
        // Two answers in a row: the first one arriving does not push the second one off the sky.
        exactly("pleasant 2 of 5, energy 5 of 5").performSemanticsAction(SemanticsActions.OnClick)
        exactly("pleasant 5 of 5, energy 1 of 5").performSemanticsAction(SemanticsActions.OnClick)
        stored = stored.copy(checkIn = CheckIn(2, 5))
        exactly("pleasant 5 of 5, energy 1 of 5").assertIsSelected()
        stored = stored.copy(checkIn = CheckIn(5, 1))
        exactly("pleasant 5 of 5, energy 1 of 5").assertIsSelected()
        assertEquals(listOf(CheckIn(2, 5), CheckIn(5, 1)), given)
        // Nothing is said to be kept that was not.
        compose.onNodeWithText(Brief.Evening.GOOD_NIGHT).performClick()
        compose.onNodeWithText(Brief.Night.UNDO).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithText(Brief.Night.UNDO).assertDoesNotExist()
    }

    @Test
    fun theScaleOfLightHasItsGapWhereTheAdviceIs() {
        assertEquals(listOf(0f, 0.5f, 1f), listOf(1.0, 10.0, 100.0).map(::onLightScale))
        assertEquals("what is beyond it stands at its end", listOf(0f, 1f), listOf(0.02, 4_000.0).map(::onLightScale))
    }

    /** What the light card says, for a room that was measured and for one that was not. */
    @Test
    fun theLightIsCalledDimOnlyWhereTheRoomWasMeasured() {
        val dim = Band(0.4, 1.2, 4.0)
        val near = Band(3.0, 6.0, 14.0)
        val bright = Band(12.0, 18.0, 40.0)
        var light by mutableStateOf(LightNow(dim, room = true))
        pictures.draw("tonight-lamp", Look.EVENING) { Frame(Tab.TONIGHT) { TonightContent(evening.copy(light = light)) } }
        for ((now, says) in listOf(
            LightNow(dim, true) to (Brief.Evening.DIM to "Up to 4 lux at your eyes"), LightNow(near, true) to (Brief.Evening.EDGE to "3 to 14 lux at your eyes"),
            LightNow(bright, true) to (Brief.Evening.BRIGHT to "12 to 40 lux at your eyes"), LightNow(dim, false) to (Brief.Evening.SCREEN_DIM to "Up to 4 lux from this screen"),
            LightNow(near, false) to (Brief.Evening.SCREEN_EDGE to "3 to 14 lux from this screen"), LightNow(bright, false) to (Brief.Evening.SCREEN_BRIGHT to "12 to 40 lux from this screen"),
        )) {
            light = now
            compose.onNodeWithText(says.first, useUnmergedTree = true).assertIsDisplayed()
            node("${says.first}. ${says.second}").assertIsDisplayed()
            compose.onAllNodesWithContentDescription("not measured", substring = true).assertCountEquals(if (now.room) 0 else 1)
            pictures.save("tonight-lamp-${says.first.lowercase().replace(' ', '-')}")
        }
        light = LightNow(near, false)
        pictures.check("tonight-lamp-screen-evening")
    }

    /** Only a tap or a drag of the moon says how the day was; a finger that slides over the sky wants to scroll. */
    @Test
    fun aSwipeOverTheStarsRecordsNothing() {
        val given = ArrayList<CheckIn>()
        pictures.draw("tonight-tap", Look.EVENING) { Frame(Tab.TONIGHT) { TonightContent(evening, onCheckIn = { given += it }) } }
        val sky = compose.onNode(SemanticsMatcher("the screen") { it.isRoot })
        for ((from, to) in listOf(star(1, 5) to star(5, 5), star(5, 1) to star(4, 1), star(1, 4) to star(1, 1))) {
            sky.performTouchInput {
                down(from)
                for (step in 1..8) moveTo(from + (to - from) * (step / 8f))
                up()
            }
            assertEquals("$from to $to", emptyList<CheckIn>(), given)
        }
        // Nor does a moon that the phone's own gesture took out of the finger's hold.
        val moon = star(3, 3)
        val away = star(5, 4)
        sky.performTouchInput {
            down(moon)
            for (step in 1..8) moveTo(moon + (away - moon) * (step / 8f))
            cancel()
        }
        assertEquals(emptyList<CheckIn>(), given)
        exactly("pleasant 5 of 5, energy 4 of 5").assertIsNotSelected()
    }

    /** Undo comes up where Good night was: the second half of a double tap must not take back what the first half said. */
    @Test
    fun aDoubleTapOnGoodNightKeepsIt() {
        var said by mutableStateOf<Long?>(null)
        var takenBack = 0
        pictures.draw("tonight-tap", Look.EVENING) {
            Frame(Tab.TONIGHT) { TonightContent(evening.copy(checkIn = CheckIn(4, 2, 1), goodNightAt = said), onGoodNight = { said = ist("2026-12-18T23:04") }, onTakeBack = { takenBack++ }) }
        }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(Brief.Evening.GOOD_NIGHT).performClick()
        repeat(4) { compose.mainClock.advanceTimeByFrame() }
        compose.onNodeWithText(Brief.Night.UNDO).performClick()
        assertEquals(0, takenBack)
        compose.mainClock.advanceTimeBy(700)
        compose.onNodeWithText(Brief.Night.UNDO).performClick()
        compose.mainClock.advanceTimeBy(100)
        assertEquals(1, takenBack)
    }

    @Test
    fun afterGoodNight() {
        var takenBack = 0
        pictures.draw("tonight-said") {
            Frame(Tab.TONIGHT) { TonightContent(evening.copy(checkIn = CheckIn(4, 2, 1), goodNightAt = ist("2026-12-18T23:04"), light = LightNow(Band(12.0, 18.0, 40.0), room = true)), onTakeBack = { takenBack++ }) }
        }
        compose.onNodeWithText(Brief.Evening.BRIGHT, useUnmergedTree = true).assertIsDisplayed()
        exactly("Good night at 23:04").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("pleasant", substring = true).assertCountEquals(0)
        compose.mainClock.advanceTimeBy(700)
        compose.onNodeWithText(Brief.Night.UNDO).performClick()
        assertEquals(1, takenBack)
        exactly("pleasant 4 of 5, energy 2 of 5").assertIsSelected()
    }

    @Test
    fun tonightByDayGivesTheWeeksFacesBack() {
        pictures.draw("tonight-by-day") { Frame(Tab.TONIGHT) { TonightContent(evening.copy(evening = false, checkIn = CheckIn(5, 4), light = null, alarmAt = null, days = sampleFaces(5))) } }
        assertBudget()
        compose.onNodeWithText("Good night button from 21:00").assertExists()
        compose.onNodeWithText(Brief.Evening.GOOD_NIGHT).assertDoesNotExist()
        node("Sat 12 Dec. Nothing recorded").assertExists()
        node("Mon 14 Dec. pleasant").assertExists()
    }

    @Test
    fun tonightBeforeTheFirstAnswer() {
        pictures.draw("tonight-empty") { Frame(Tab.TONIGHT) { TonightContent(evening.copy(evening = false, light = null, alarmAt = null, days = emptyMap())) } }
        compose.onNodeWithText(Brief.Evening.HINT).assertIsDisplayed()
    }

    // The calendar.

    @Test
    fun month() {
        val taps = ArrayList<String>()
        val state = MonthState(TODAY, nights.associateBy { it.date }, sampleFaces(9), shift = Moved(LocalDate.parse("2026-11-03"), later = true))
        pictures.draw("month") { Frame(Tab.MONTH) { MonthContent(state, onPick = { taps += "$it" }, onPatterns = { taps += "patterns" }) } }
        assertBudget()
        compose.onNodeWithText("December").assertIsDisplayed()
        compose.onNodeWithText("Asleep later since 3 Nov").assertIsDisplayed()
        // Seen and not spoken: a screen reader is told for each night whose word it is.
        for (name in listOf(Brief.Month.CONFIRMED, Brief.Month.ESTIMATED)) compose.onNodeWithText(name, useUnmergedTree = true).assertIsDisplayed()
        node("Tue 15 Dec").performClick()
        compose.onNodeWithText(Brief.Month.USUAL, useUnmergedTree = true).assertIsDisplayed()
        compose.onNode(SemanticsMatcher("the figures") { node -> node.config.getOrNull(SemanticsActions.OnClick)?.label == Tone.Press.PATTERNS }).performClick()
        assertEquals(listOf("2026-12-15", "patterns"), taps)
        // A day without a night is told and leads nowhere.
        val empty = compose.onNodeWithContentDescription("Tue 1 Dec. Nothing recorded").fetchSemanticsNode()
        assertTrue(SemanticsActions.OnClick !in empty.config)
        // Today is called that, and nothing is missing from a day that is still to come.
        node("Fri 18 Dec. today").assertExists()
        exactly("Sat 19 Dec").assertExists()
        node("Usually ").assertIsDisplayed()
    }

    @Test
    fun monthWithAFewNights() {
        val few = listOf(drawn("2026-12-15", "00:20", "08:10"), drawn("2026-12-16", "23:50", "07:05", theirs = true), lastNight)
        pictures.draw("month-thin") { Frame(Tab.MONTH) { MonthContent(MonthState(TODAY, few.associateBy { it.date })) } }
        compose.onNodeWithText(Brief.Month.pending(3)).assertIsDisplayed()
    }

    @Test
    fun monthBeforeTheFirstNight() {
        pictures.draw("month-empty") { Frame(Tab.MONTH) { MonthContent(MonthState(TODAY)) } }
        compose.onNodeWithText("December").assertIsDisplayed()
        node("Thu 17 Dec. Nothing recorded").assertIsDisplayed()
        compose.onNodeWithText(Brief.Month.CONFIRMED, useUnmergedTree = true).assertDoesNotExist()
    }

    // Settings.

    @Test
    fun settingsWell() {
        val taps = ArrayList<String>()
        pictures.draw("settings") {
            Frame(null) {
                SettingsContent(
                    SettingsState(lightSensor = true, laptop = Brief.Settings.minutesAgo(12)), onEveningQuestion = { taps += "question $it" }, onLightSensor = { taps += "sensor $it" },
                    onColours = { taps += "colours $it" }, onWidget = { taps += "widget $it" }, onFocus = { taps += "focus" }, onExport = { taps += "export" }, onAdvanced = { taps += "advanced" },
                )
            }
        }
        compose.onNodeWithText(Brief.Settings.WORKING).assertIsDisplayed()
        compose.onNodeWithText(Brief.Settings.EVENING_QUESTION).performClick()
        compose.onNodeWithText(Brief.Settings.LIGHT_SENSOR).performClick()
        compose.onNodeWithText(Brief.Settings.LIKE_PHONE).assertIsSelected()
        compose.onNodeWithText(Brief.Settings.DARK).performClick()
        for (kind in WidgetKind.entries) compose.onNodeWithText(kind.about, substring = true).performScrollTo().performClick()
        for (row in listOf(Brief.Settings.FOCUS, Brief.Settings.EXPORT, Brief.Settings.ADVANCED)) compose.onNodeWithText(row).performScrollTo().performClick()
        assertEquals(
            listOf("question false", "sensor false", "colours DARK", "widget NIGHT", "widget DAY", "widget MONTH", "widget MOON", "focus", "export", "advanced"), taps,
        )
        pictures.save("settings-end-day")
    }

    @Test
    fun settingsWithAFault() {
        var fixed = 0
        pictures.draw("settings-fault") { Frame(null) { SettingsContent(SettingsState(fault = Fault.Stale(2), canPlace = false), onFix = { fixed++ }) } }
        compose.onNodeWithText("No new data for 2 days").assertIsDisplayed()
        compose.onNodeWithText(Brief.Settings.UPDATE_NOW).performClick()
        assertEquals(1, fixed)
        compose.onNodeWithText(Brief.Settings.HOLD_HOME).assertExists()
        // Nothing to press where the launcher would not answer.
        val picture = compose.onNodeWithText(Brief.Widget.NIGHT_ABOUT, substring = true).fetchSemanticsNode()
        assertTrue(SemanticsActions.OnClick !in picture.config)
    }

    // Fixing a night.

    private val moments = listOf("2026-12-18T00:20", "2026-12-18T06:30").map { lastNight.minute(ist(it)) }

    private fun fix(name: String, saved: MutableList<String>, onNoSleep: () -> Unit = {}) = pictures.draw(name) {
        Frame(null) {
            FixContent(asked, moments, onSave = { onset, wake, latency -> saved += rangeText(lastNight.copy(onsetTs = onset, wakeTs = wake)) + (latency?.let { " $it" } ?: "") }, onNoSleep = onNoSleep, labels = ::sampleLabel)
        }
    }

    /** From one time to another along the arc, as [SkyPlace] lays it out on this screen. */
    private fun drag(from: Double, to: Double) {
        val sky = compose.onNode(hasContentDescription("Asleep 23:10 – 06:30, 7h 20m"))
        val size = sky.fetchSemanticsNode().size
        val axis = NightAxis(6 * 60, 27 * 60)
        val place = SkyPlace(size.width.toFloat(), size.height.toFloat(), 58 * compose.density.density, axis, compose.density.density, 146f, 21f)
        fun at(minute: Double) = (place.arc.degrees(minute) * Math.PI / 180).let { Offset(place.arc.cx + place.arc.radius * cos(it).toFloat(), place.arc.cy + place.arc.radius * sin(it).toFloat()) }
        sky.performTouchInput {
            down(at(from))
            for (step in 1..16) moveTo(at(from + (to - from) * step / 16))
            up()
        }
    }

    @Test
    fun fixByDraggingTheMoon() {
        val saved = ArrayList<String>()
        fix("fix", saved)
        // Seen and not spoken: the steps and the clock are for hands that do not drag.
        compose.onNodeWithText(Brief.Fix.HINT, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(Brief.Fix.MOMENTS).assertIsDisplayed()
        // The phone was put down at 00:20, which the drag lands four minutes short of.
        drag(lastNight.minute(lastNight.onsetTs!!), lastNight.minute(ist("2026-12-18T00:16")))
        pictures.save("fix-dragged-day")
        compose.onNodeWithText(Brief.Fix.SAVE).performClick()
        assertEquals(listOf("00:20 – 06:30"), saved)
    }

    @Test
    fun fixByDraggingTheSunWhereNothingMarksTheTime() {
        val saved = ArrayList<String>()
        fix("fix-sun", saved)
        drag(lastNight.minute(lastNight.wakeTs!!), lastNight.minute(ist("2026-12-18T08:13")))
        compose.onNodeWithText(Brief.Fix.SAVE).performClick()
        assertEquals("caught by whole five minutes", listOf("23:10 – 08:15"), saved)
    }

    @Test
    fun fixByStepsTracesAndTheClock() {
        val saved = ArrayList<String>()
        var none = 0
        fix("fix-steps", saved) { none++ }
        node("Asleep, 5 minutes later").performClick().performClick()
        node("Awake, 5 minutes earlier").performClick()
        exactly("Asleep 23:20").assertIsDisplayed()
        exactly("Awake 06:25").assertIsDisplayed()
        // The first app belongs to the morning and the last one to the evening.
        node("Videos, 06:42").performScrollTo().performClick()
        node("Chat, 23:02").performScrollTo().performClick()
        compose.onNodeWithText(Brief.Fix.SAVE).performClick()
        assertEquals("23:02 – 06:42", saved.last())
        exactly("Asleep 23:02").performClick()
        compose.onNodeWithText(Tone.Sleep.ONSET_TITLE).assertIsDisplayed()
        // Material writes the chosen hour first and turns its colours round after that.
        pictures.check("fix-clock-day", unread = setOf("23"))
        compose.onNodeWithText(Tone.Sleep.LATENCY_BANDS[1]).performClick()
        compose.onNodeWithText(Brief.Fix.SET).performClick()
        compose.onNodeWithText(Brief.Fix.SAVE).performClick()
        assertEquals("23:02 – 06:42 1", saved.last())
        compose.onNodeWithText(Brief.Night.DID_NOT_SLEEP).performClick()
        assertEquals(1, none)
    }

    /** Put right soon after waking, the sun goes as far as now, by hand, by steps and on the clock. */
    @Test
    fun nobodyHasWokenLaterThanNow() {
        val saved = ArrayList<String>()
        pictures.draw("fix-now", Look.DAY) {
            Frame(null) { FixContent(asked, moments, onSave = { onset, wake, _ -> saved += rangeText(lastNight.copy(onsetTs = onset, wakeTs = wake)) }, labels = ::sampleLabel, now = ist("2026-12-18T07:04")) }
        }
        drag(lastNight.minute(lastNight.wakeTs!!), lastNight.minute(ist("2026-12-18T09:30")))
        exactly("Awake 07:04").assertIsDisplayed()
        node("Awake, 5 minutes later").performClick()
        compose.onNodeWithText(Brief.Fix.SAVE).performClick()
        assertEquals(listOf("23:10 – 07:04"), saved)
    }

    // The whole night.

    @Test
    fun theWholeNight() {
        pictures.draw("story") { Frame(null) { StoryContent(storyState(), Top(Brief.Nav.LAST_NIGHT, back = true), ::sampleLabel) } }
        for (text in listOf("22:12", "Laptop last used", "Chat", "Phone used, 2 times", Brief.Story.ESTIMATED)) compose.onNodeWithText(text, useUnmergedTree = true).assertExists()
        assertEquals(1, compose.onAllNodesWithText(Brief.Story.ASLEEP, useUnmergedTree = true).fetchSemanticsNodes().size)
        // The evening's light is a figure for whoever asks, with its range and what it rests on.
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(Brief.Story.CHECKS))
        pictures.save("story-end")
        compose.onNodeWithText(Brief.Story.CHECKS).performClick()
        for (part in listOf("9 quick checks, 3 without unlocking.", "14% (6 to 27%)", "Light measured for 41 of 96 screen minutes.", "38 of those minutes at a laptop")) compose.onNodeWithText(part, substring = true).assertExists()
        compose.onNodeWithText(Tone.Details.CLOSE).performClick()
        val row = compose.onNodeWithText(Brief.Story.sessions(4))
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(Brief.Story.sessions(4)))
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "closed")).performClick().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "open"))
    }

    /** Three figures beside each other at their widest: none may lose its minutes. */
    @Test
    fun longEveningsKeepTheirMinutes() {
        val state = storyState().let { it.copy(cues = emptyList(), sessions = emptyList(), totals = it.totals!!.copy(eveningScreenMs = 218 * 60_000L), music = it.music!!.copy(eveningMinutes = 165)) }
        pictures.draw("story-long") { Frame(null) { StoryContent(state, Top(Brief.Nav.LAST_NIGHT, back = true), ::sampleLabel) } }
        for (text in listOf("3h 38m", "2h 45m")) compose.onNodeWithText(text, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aRestoredNightHasNoStory() {
        val night = drawn("2026-11-04", "01:30", "09:50", theirs = true)
        pictures.draw("story-restored") { Frame(null) { StoryContent(StoryState(night.date, night), Top(Brief.Night.titleOf("4 Nov"), back = true)) } }
        compose.onNodeWithText(Tone.LastNight.RESTORED).assertExists()
        compose.onNodeWithText(Brief.Story.YOURS, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun aNightWithoutSleepHasALitWindow() {
        val night = lastNight.copy(onsetTs = null, wakeTs = null, theirs = true)
        pictures.draw("story-none") { Frame(null) { StoryContent(storyState().copy(drawn = night, cues = CUES.take(3)), Top(Brief.Nav.LAST_NIGHT, back = true), ::sampleLabel) } }
        compose.onNodeWithText(Brief.Night.NO_SLEEP).assertIsDisplayed()
    }

    // Patterns.

    @Test
    fun patternsBeforeThereAreAny() {
        pictures.draw("patterns-empty") { Frame(null) { PatternsContent(PatternsState(TODAY)) } }
        compose.onNodeWithText("Starts after 14 nights, 0 so far.").assertIsDisplayed()
        // Said once is enough.
        compose.onNodeWithText(Brief.Patterns.WAITING).assertDoesNotExist()
    }

    @Test
    fun theHillIsReadWithAFinger() {
        pictures.draw("patterns") { Frame(null) { PatternsContent(PatternsState(TODAY, fullRecord()), labels = ::sampleLabel) } }
        val hill = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        fun read() = hill.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        val first = read()
        assertTrue(first, first.contains("asleep on"))
        hill.performTouchInput {
            down(Offset(width * 0.55f, height * 0.5f))
            for (step in 1..10) moveTo(Offset(width * (0.55f + 0.04f * step), height * 0.5f))
            up()
        }
        val moved = read()
        assertTrue("$first, then $moved", moved != first)
        hill.performSemanticsAction(SemanticsActions.SetProgress) { it(13 * 60f) }
        assertTrue(read(), read().startsWith("01:00, asleep on"))
    }

    /** As tall as the whole page, so that one picture shows all of it. */
    @Test
    @Config(qualifiers = "w360dp-h2300dp-xhdpi")
    fun patternsWhole() {
        val nights = fullRecord()
        // Tonight has begun and is not over: it is no quiet evening.
        val tonight = NightTotals(TODAY.toString(), glances = 0, lockScreenGlances = 0, sessions = 1, eveningScreenMs = 60_000)
        val state = PatternsState(TODAY, nights, sampleFaces(12), sampleTotals(28) + tonight, sampleDigest(nights), sampleMusic())
        pictures.draw("patterns-whole") { Frame(null) { PatternsContent(state, labels = ::sampleLabel, figures = { androidx.compose.material3.Text("") }) } }
        for (title in listOf(Brief.Patterns.WEEKDAYS, Brief.Patterns.LENGTHS, Brief.Patterns.WEEK, Brief.Patterns.LATE_APPS, Brief.Patterns.DAYS, Brief.Patterns.MUSIC, Brief.Patterns.PHONE)) {
            compose.onNodeWithText(title).assertIsDisplayed()
        }
        compose.onNodeWithText(Brief.Patterns.WAITING).assertDoesNotExist()
        compose.onNodeWithText("Chat").assertIsDisplayed()
        val checks = sampleTotals(28).map { it.glances }
        node(Tone.Patterns.columnsSpoken(Brief.Story.CHECKS, 28, middle(checks.map(Int::toDouble)).roundToInt().toString(), checks.max().toString())).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h1700dp-xhdpi")
    fun patternsWithEnoughDays() {
        val nights = fullRecord()
        pictures.draw("patterns-days") { Frame(null) { PatternsContent(PatternsState(TODAY, nights, sampleFaces(40)), labels = ::sampleLabel) } }
        compose.onNodeWithText(Brief.Patterns.DAYS_AFTER).assertIsDisplayed()
        node(" days after nights of ").assertIsDisplayed()
        compose.onNodeWithText(Brief.Patterns.WAITING).assertIsDisplayed()
    }

    /** What the user has after a reinstall: many restored nights, eleven with the phone's own record, no days yet. */
    @Test
    @Config(qualifiers = "w360dp-h1700dp-xhdpi")
    fun patternsAfterAReinstall() {
        var state by mutableStateOf(PatternsState(TODAY, sampleMonth(), totals = sampleTotals(6)))
        pictures.draw("patterns-thin") { Frame(null) { PatternsContent(state, labels = ::sampleLabel) } }
        node("${Brief.Story.CHECKS} over 6 nights").assertExists()
        // Until noon the night before today is still going on.
        state = state.copy(tonight = TODAY.minusDays(1))
        node("${Brief.Story.CHECKS} over 5 nights").assertExists()
        compose.onNodeWithText(Brief.Patterns.WAITING).assertIsDisplayed()
        compose.onNodeWithText(Brief.Patterns.PHONE).assertIsDisplayed()
        compose.onNodeWithText(Brief.Patterns.WEEK).assertDoesNotExist()
        compose.onNodeWithText(Brief.Patterns.DAYS).assertDoesNotExist()
        compose.onNodeWithText(Brief.Patterns.MUSIC).assertDoesNotExist()
    }

    // Under the phone's own bars.

    /** A page scrolled up under the clock and the battery must not be read through them, and its last row must be reached above the keys. */
    @Test
    fun theClockStaysReadable() {
        var page by mutableStateOf(0)
        pictures.draw("bars", Look.DAY) {
            Frame(Tab.NIGHT.takeIf { page < 2 }, tabs = page < 2) {
                when (page) {
                    0 -> NightContent(morning(), labels = ::sampleLabel)
                    1 -> NightContent(morning(asked.copy(rival = rival)), labels = ::sampleLabel)
                    2 -> StoryContent(storyState(), Top(Brief.Nav.LAST_NIGHT, back = true), ::sampleLabel, openAtOnce = true)
                    3 -> PatternsContent(PatternsState(TODAY, fullRecord(), sampleFaces(12), sampleTotals(28)), labels = ::sampleLabel)
                    else -> FixContent(asked, moments, labels = ::sampleLabel)
                }
            }
        }
        for (look in listOf(Look.DAY, Look.LARGE)) for ((shown, name) in listOf("night", "unsure", "story", "patterns", "fix").withIndex()) {
            page = shown
            pictures.wear(look)
            pictures.bars(status = 36, navigation = 48)
            pictures.save("bars-$name-top-${look.name.lowercase()}")
            val scroll = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            repeat(16) { scroll.performTouchInput { swipeUp(durationMillis = 80) } }
            val moved = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            pictures.save("bars-$name-end-${look.name.lowercase()}")
            // These two just about fit the screen, so that their own sky stays there; with large text every page has to move.
            if (look == Look.DAY && (name == "night" || name == "fix") && moved < 48) continue
            assertTrue("$name moved by $moved only", moved >= 48)
            val behind = if (name == "unsure") Palette.DAY.page else Palette.DAY.sky[0]
            for (x in listOf(20f, 180f, 340f)) for (y in listOf(4f, 30f)) assertSameColour("$name at $x, $y", behind, pictures.colour(x, y))
            if (shown >= 2) assertSameColour("$name under the keys", Palette.DAY.page, pictures.colour(180f, 798f))
        }
    }

    /** Under its own bars the phone leaves the sky the least room, and a long night has the widest length between a low moon and a low sun. */
    @Test
    fun theFiguresKeepOffTheArc() {
        var night by mutableStateOf(asked)
        var fixing by mutableStateOf(false)
        pictures.draw("low", Look.DAY) {
            // The page keeps what was being set as long as the date stays the same, so every night here gets a page of its own.
            Frame(Tab.NIGHT.takeIf { !fixing }, tabs = !fixing) { key(night) { if (fixing) FixContent(night, moments, labels = ::sampleLabel) else NightContent(morning(night), labels = ::sampleLabel) } }
        }
        val low = listOf("20:50" to "08:40", "22:05" to "10:05", "19:25" to "05:30", "01:10" to "11:50").map { (from, to) -> asked.copy(drawn = drawn("2026-12-17", from, to, use = USE)) }
        val nights = low + asked + low[0].copy(rival = low[1].drawn) + asked.copy(drawn = lastNight.copy(onsetTs = null, wakeTs = null))
        for (look in listOf(Look.DAY, Look.BIG, Look.LARGE)) for (page in listOf("night", "fix")) for ((i, each) in nights.withIndex()) {
            fixing = page == "fix"
            night = each
            pictures.wear(look)
            pictures.bars(status = 36, navigation = 48)
            pictures.check("low-$page-$i-${look.name.lowercase()}")
        }
    }

    /** The same but for what blending rounds off. */
    private fun assertSameColour(what: String, expected: Int, seen: Int) =
        assertTrue("$what: %08X instead of %08X".format(seen, expected), listOf(24, 16, 8, 0).all { abs((expected ushr it and 255) - (seen ushr it and 255)) <= 2 })

    @Test
    fun anAppsPictureGoesWithTheApp() {
        var app by mutableStateOf(CHAT)
        pictures.draw("symbol", Look.DAY) { Column { AppSymbol(app, 48.dp, null); AppSymbol(VIDEO, 48.dp, null) } }
        val chat = pictures.colour(8f, 24f)
        app = VIDEO
        assertEquals(pictures.colour(8f, 72f), pictures.colour(8f, 24f))
        assertTrue(chat != pictures.colour(8f, 24f))
    }

    // The start.

    @Test
    @Config(qualifiers = "w360dp-h1700dp-xhdpi")
    fun theStart() {
        pictures.draw("onboarding", Look.DAY, Look.DARK, unread = setOf(Tone.Onboarding.CONTINUE)) { OnboardingScreen(usageAccess = false, batteryExempt = true, onContinue = {}) }
        compose.onNodeWithText(Tone.Onboarding.USAGE_ACCESS_BUTTON).assertIsDisplayed()
        compose.onNodeWithText(Tone.Onboarding.BATTERY_GRANTED).assertIsDisplayed()
        compose.onNodeWithText(Tone.Onboarding.CONTINUE_NEEDS).assertIsDisplayed()
    }
}
