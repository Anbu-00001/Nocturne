package io.github.anbu00001.nocturne

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import io.github.anbu00001.nocturne.core.event.EventType
import io.github.anbu00001.nocturne.data.RawEvent
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.RestoredNightEntity
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.ui.Tab
import io.github.anbu00001.nocturne.ui.currentOffsetMinutes
import io.github.anbu00001.nocturne.ui.formatNight
import io.github.anbu00001.nocturne.ui.nightTitle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.time.LocalDate

/** On a phone androidx.startup prepares WorkManager before onCreate; Robolectric does not run that provider. */
class StartedApp : NocturneApp() {
    override fun onCreate() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(this, Configuration.Builder().build())
        super.onCreate()
    }
}

/** 29 nights of seven hours, the latest the night before last, all begun at [sleepAt] minutes after midnight. */
fun NocturneApp.restoreNights(sleepAt: Int) {
    val offset = currentOffsetMinutes()
    val tonight = LocalClock.nightOf(System.currentTimeMillis(), offset)
    runBlocking {
        harvester.restoreNights(
            (30 downTo 2).map { ago ->
                val date = tonight.minusDays(ago.toLong())
                val day = if (sleepAt < 12 * 60) date.plusDays(1) else date
                val onset = day.toEpochDay() * LocalClock.DAY_MS + (sleepAt - offset) * LocalClock.MINUTE_MS
                RestoredNightEntity(date.toString(), onset, onset + 7 * LocalClock.HOUR_MS, 0.6, userReported = ago % 2 == 0, utcOffsetMinutes = offset)
            },
        )
    }
}

fun minuteNow() = LocalClock.minuteOfDay(System.currentTimeMillis(), currentOffsetMinutes())

/** The real application and activity on a fresh database with a restored history: it starts, and every screen opens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = StartedApp::class, qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WholeAppTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: NocturneApp get() = ApplicationProvider.getApplicationContext()

    @Before
    fun allowed() {
        val ops = app.getSystemService(AppOpsManager::class.java)
        shadowOf(ops).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, AppOpsManager.MODE_ALLOWED)
        app.getSharedPreferences(NocturneApp.PREFS, Context.MODE_PRIVATE).edit().putBoolean("onboarded", true).commit()
        app.restoreNights(sleepAt = 23 * 60)
    }

    private fun waitFor(text: String) = compose.waitUntil(20_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForSpoken(text: String) = compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** The question about the day, as it is put at whatever hour this test runs. */
    private fun waitForTheDay() = compose.waitUntil(20_000) { listOf(Brief.Evening.ASK, Brief.Evening.ASK_BY_DAY).any { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() } }

    private fun place(tab: Tab) = hasText(tab.label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun open(vararg extras: String, fix: LocalDate? = null): ActivityScenario<MainActivity> =
        ActivityScenario.launch(Intent(app, MainActivity::class.java).apply { extras.forEach { putExtra(it, true) } }.putExtra(MainActivity.EXTRA_FIX_NIGHT, fix?.toString()))

    @Test
    fun everyScreenOpensAndGoesBack() {
        open(MainActivity.EXTRA_SHOW_LAST_NIGHT).use { scenario ->
            fun back() = scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForSpoken("23:00 to 06:00")

            // The whole night, by the sky and by the row under it.
            compose.onNodeWithContentDescription(Brief.Nav.STORY).performClick()
            waitFor("Restored from your laptop")
            back()

            waitFor(Brief.Night.FIX)
            compose.onNodeWithText(Brief.Night.FIX).performClick()
            waitForSpoken("${Brief.Fix.ASLEEP} 23:00")
            compose.onNodeWithContentDescription("${Brief.Fix.ASLEEP} 23:00").performClick()
            waitFor("Fell asleep around")
            compose.onNodeWithText(Brief.Fix.CANCEL).performClick()
            compose.onNodeWithContentDescription(Brief.Nav.BACK).performClick()

            compose.onNode(place(Tab.MONTH)).performClick()
            waitForSpoken("Usually 7 hours")
            compose.onNodeWithText("7h 0m", useUnmergedTree = true).performClick()
            waitFor("asleep on")
            // Statistics need this phone's own sessions; with only restored nights there are none yet.
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(Brief.Patterns.WAITING))
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(Brief.Patterns.FIGURES))
            compose.onNodeWithText(Brief.Patterns.FIGURES).performClick()
            back()

            compose.onNode(place(Tab.TONIGHT)).performClick()
            waitForTheDay()

            compose.onNodeWithContentDescription(Brief.Nav.SETTINGS).performClick()
            waitFor(Brief.Settings.EVENING_QUESTION)
            for ((row, seen) in listOf(Brief.Settings.FOCUS to "Start focus", Brief.Settings.ADVANCED to "Permissions")) {
                compose.onNodeWithText(row).performScrollTo().performClick()
                waitFor(seen)
                back()
                waitFor(Brief.Settings.EVENING_QUESTION)
            }
            back()
            compose.onNode(place(Tab.TONIGHT)).assertIsSelected()
        }
    }

    @Test
    fun aNightPickedInMonthOpensAsTheNight() {
        val picked = LocalClock.nightOf(System.currentTimeMillis(), currentOffsetMinutes()).minusDays(3)
        open(MainActivity.EXTRA_SHOW_MONTH).use { scenario ->
            waitForSpoken("Usually 7 hours")
            compose.onNode(place(Tab.MONTH)).assertIsSelected()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription(formatNight(picked.toString()), substring = true))
            compose.onNodeWithContentDescription(formatNight(picked.toString()), substring = true).performClick()
            waitFor(nightTitle(picked, picked.plusDays(3)))
            compose.onNode(place(Tab.NIGHT)).assertIsSelected()
            // Back leads from it to the latest night, not out of the app.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitFor(nightTitle(picked.plusDays(1), picked.plusDays(3)))
        }
    }

    /** What each widget is about is what the app opens on. */
    @Test
    fun theWidgetsLeadToTheirPlace() {
        open(MainActivity.EXTRA_SHOW_TONIGHT).use {
            waitForTheDay()
            compose.onNode(place(Tab.TONIGHT)).assertIsSelected()
        }
        // Fix is about the night the widget showed, which need not be the latest any more.
        val shown = LocalClock.nightOf(System.currentTimeMillis(), currentOffsetMinutes()).minusDays(4)
        open(MainActivity.EXTRA_SHOW_LAST_NIGHT, fix = shown).use {
            waitForSpoken("${Brief.Fix.ASLEEP} 23:00")
            compose.onNodeWithContentDescription("${Brief.Fix.ASLEEP}, ${Brief.Fix.LATER}").performClick()
            compose.onNodeWithText(Brief.Fix.SAVE).performClick()
            compose.waitUntil(20_000) { runBlocking { app.database.sleep().report(shown.toString()) } != null }
            val report = runBlocking { app.database.sleep().report(shown.toString())!! }
            assertEquals(23 * 60 + 5, LocalClock.minuteOfDay(report.onsetTs, report.utcOffsetMinutes))
            assertEquals("and no other night has one", 1, runBlocking { app.database.sleep().reports() }.size)
        }
        // A night that is gone since the widget was drawn leaves the app on the latest one.
        open(MainActivity.EXTRA_SHOW_LAST_NIGHT, fix = shown.minusDays(400)).use { waitFor(Brief.Night.FIX) }
    }

    /** What was moved and not saved is not there the next time, nor on another night. */
    @Test
    fun fixStartsFromTheNightsOwnTimesEveryTime() {
        open(MainActivity.EXTRA_SHOW_LAST_NIGHT).use { scenario ->
            fun fixAndMove() {
                waitFor(Brief.Night.FIX)
                compose.onNodeWithText(Brief.Night.FIX).performClick()
                waitForSpoken("${Brief.Fix.ASLEEP} 23:00")
                repeat(3) { compose.onNodeWithContentDescription("${Brief.Fix.ASLEEP}, ${Brief.Fix.LATER}").performClick() }
                compose.onNodeWithContentDescription("${Brief.Fix.ASLEEP} 23:15").assertExists()
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            }
            fixAndMove()
            fixAndMove()
            val latest = LocalClock.nightOf(System.currentTimeMillis(), currentOffsetMinutes()).minusDays(2)
            compose.onNodeWithContentDescription(formatNight(latest.minusDays(1).toString()), substring = true).performScrollTo().performClick()
            waitFor(nightTitle(latest.minusDays(1), latest.plusDays(2)))
            fixAndMove()
            assertEquals(0, runBlocking { app.database.sleep().reports() }.size)
        }
    }

    @Test
    fun beforeTheUsualSleepItOpensOnTheEvening() {
        app.restoreNights(sleepAt = minuteNow() + 60)
        open().use {
            waitFor(Brief.Evening.ASK)
            compose.onNode(place(Tab.TONIGHT)).assertIsSelected()
            compose.onNodeWithText(Brief.Evening.GOOD_NIGHT).assertExists()
        }
    }

    @Test
    fun atAnyOtherHourItOpensOnTheNight() {
        app.restoreNights(sleepAt = minuteNow() + 9 * 60)
        open().use {
            waitFor(Brief.Night.FIX)
            compose.onNode(place(Tab.NIGHT)).assertIsSelected()
        }
    }

    /** Left on some page the evening before, it opens in the morning where the hour says, also when Android has ended it meanwhile. */
    @Test
    fun afterALongTimeAwayTheHourDecidesAgain() {
        app.restoreNights(sleepAt = minuteNow() + 9 * 60)
        open(MainActivity.EXTRA_SHOW_TONIGHT).use { scenario ->
            waitForTheDay()
            fun away(minutes: Long) {
                compose.onNodeWithContentDescription(Brief.Nav.SETTINGS).performClick()
                waitFor(Brief.Settings.EVENING_QUESTION)
                scenario.moveToState(Lifecycle.State.CREATED)
                ShadowSystemClock.advanceBy(Duration.ofMinutes(minutes))
                scenario.recreate()
                scenario.moveToState(Lifecycle.State.RESUMED)
            }
            away(minutes = 5)
            waitFor(Brief.Settings.EVENING_QUESTION)
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForTheDay()
            away(minutes = 21)
            waitFor(Brief.Night.FIX)
            compose.onNode(place(Tab.NIGHT)).assertIsSelected()
        }
    }

    @Test
    fun advancedShowsWhatTheDatabaseHolds() {
        val anHourAgo = System.currentTimeMillis() - LocalClock.HOUR_MS
        runBlocking { app.database.rawEvents().insertAll((0L..2L).map { RawEvent(0, anHourAgo + it * 60_000, 0, EventType.SCREEN_INTERACTIVE, "android") }) }
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use {
            compose.onNodeWithContentDescription(Brief.Nav.SETTINGS).performClick()
            waitFor(Brief.Settings.ADVANCED)
            compose.onNodeWithText(Brief.Settings.ADVANCED).performScrollTo().performClick()
            waitFor("3 raw events")
        }
    }

    @Test
    fun aRestoredNightCanBeFixed() {
        val date = LocalDate.now().minusDays(3).toString()
        val before = runBlocking { app.database.sleep().night(date)!! }
        app.saveSleepReport(date, before.estimatedSleepOnset!! + LocalClock.HOUR_MS, before.estimatedWakeTime!!, 0)
        compose.waitUntil(20_000) { runBlocking { app.database.sleep().night(date)!!.estimatedSleepOnset != before.estimatedSleepOnset } }
        assertEquals(before.estimatedSleepOnset!! + LocalClock.HOUR_MS, runBlocking { app.database.sleep().night(date)!!.estimatedSleepOnset })
        assertEquals(29, runBlocking { app.database.sleep().nights().size })
    }
}
