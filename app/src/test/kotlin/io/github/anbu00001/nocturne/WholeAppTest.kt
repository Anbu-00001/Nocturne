package io.github.anbu00001.nocturne

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.RestoredNightEntity
import io.github.anbu00001.nocturne.tone.Brief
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
import java.time.LocalDate

/** On a phone androidx.startup prepares WorkManager before onCreate; Robolectric does not run that provider. */
class StartedApp : NocturneApp() {
    override fun onCreate() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(this, Configuration.Builder().build())
        super.onCreate()
    }
}

/** The real application and activity on a fresh database with a restored history: it starts, and every screen opens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = StartedApp::class, qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WholeAppTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: NocturneApp get() = ApplicationProvider.getApplicationContext()

    @Before
    fun restored() {
        val ops = app.getSystemService(AppOpsManager::class.java)
        shadowOf(ops).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, AppOpsManager.MODE_ALLOWED)
        app.getSharedPreferences(NocturneApp.PREFS, Context.MODE_PRIVATE).edit().putBoolean("onboarded", true).commit()
        val today = LocalDate.now()
        runBlocking {
            app.harvester.restoreNights(
                (30 downTo 2).map { ago ->
                    val date = today.minusDays(ago.toLong())
                    val onset = date.toEpochDay() * LocalClock.DAY_MS + 23 * LocalClock.HOUR_MS
                    RestoredNightEntity(date.toString(), onset, onset + 7 * LocalClock.HOUR_MS, 0.6, userReported = ago % 2 == 0, utcOffsetMinutes = 0)
                },
            )
        }
    }

    private fun waitFor(text: String) = compose.waitUntil(20_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun everyScreenOpensAndGoesBack() {
        val intent = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_SHOW_LAST_NIGHT, true)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            fun back() = scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitFor("7h 0m")

            compose.onNodeWithText(Brief.Nav.DETAILS).performClick()
            waitFor("Restored from your laptop")
            back()

            waitFor(Brief.Night.FIX)
            compose.onNodeWithText(Brief.Night.FIX).performClick()
            waitFor(Brief.Fix.HINT)
            compose.onNodeWithText(Brief.Fix.EXACT).performScrollTo().performClick()
            waitFor("Fell asleep around")
            compose.onAllNodesWithText(Brief.Fix.CANCEL)[1].performClick()
            compose.onNodeWithText(Brief.Fix.CANCEL).performScrollTo().performClick()

            compose.onNode(hasText(Brief.Nav.MONTH) and hasClickAction()).performClick()
            waitFor("Usual night")
            compose.onNodeWithText(Brief.Nav.DETAILS).performClick()
            // Statistics need this phone's own sessions; with only restored nights there are none yet.
            waitFor("Fills in")
            back()

            compose.onNodeWithContentDescription(Brief.Nav.SETTINGS).performClick()
            waitFor(Brief.Settings.EVENING_QUESTION)
            for ((row, seen) in listOf(Brief.Settings.FOCUS to "Start focus", Brief.Settings.ADVANCED to "Permissions")) {
                compose.onNodeWithText(row).performScrollTo().performClick()
                waitFor(seen)
                back()
                waitFor(Brief.Settings.EVENING_QUESTION)
            }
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
