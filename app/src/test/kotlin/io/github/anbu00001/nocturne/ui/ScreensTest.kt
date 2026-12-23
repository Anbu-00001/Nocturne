package io.github.anbu00001.nocturne.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.unit.Density
import io.github.anbu00001.nocturne.core.light.Band
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.ribbon.RibbonAxis
import io.github.anbu00001.nocturne.core.ribbon.RibbonNight
import io.github.anbu00001.nocturne.tone.Brief
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/**
 * The screens at the A18's size (360 by 800 dp), drawn from made-up nights: their buttons do what they say, they hold at
 * most 25 words, and a picture of each lands in build/screens to be looked at. Text at 200% is drawn too.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private val lastNight = ribbon("2026-12-17", use = listOf(ist("2026-12-18T01:00")..ist("2026-12-18T01:04"), ist("2026-12-18T03:30")..ist("2026-12-18T03:33")))
    private val week = sampleMonth().takeLast(7).dropLast(1).reversed()
    private val morning = NightState(
        loaded = true, today = LocalDate.parse("2026-12-18"),
        night = ShownNight(lastNight, noSleep = false, canConfirm = true, canUndo = false), others = week,
    )
    private val rival = ribbon("2026-12-17", "02:20", "10:15")

    private fun draw(name: String, title: String, evening: Boolean = false, month: Boolean = false, root: Boolean = true, fontScale: Float = 1f, content: @Composable () -> Unit) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                NocturneTheme(evening) { Frame(title, root = root, month = month) { content() } }
            }
        }
        compose.waitForIdle()
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Words a reader meets on the screen; times, numbers, day letters and units do not count. */
    private fun words(): List<String> {
        fun texts(node: SemanticsNode): List<String> =
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.children.flatMap(::texts)
        val roots = compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        return roots.flatMap(::texts).flatMap { it.split(' ') }.filter { word -> word.count(Char::isLetter) > 1 && word.none(Char::isDigit) }
    }

    private fun assertBudget() = words().let { assertTrue("${it.size} words: $it", it.size <= 25) }

    @Test
    fun morning() {
        val taps = ArrayList<String>()
        draw("1-morning", "Thursday night") {
            NightContent(morning, onRight = { taps += "right ${it.date}" }, onFix = { taps += "fix" }, onPick = { taps += "pick $it" }, onDetails = { taps += "details" })
        }
        assertBudget()
        compose.onNodeWithText("7h 20m").assertIsDisplayed()
        compose.onNodeWithText("23:10 – 06:30").assertIsDisplayed()
        compose.onNodeWithText(Brief.Night.RIGHT).performClick()
        compose.onNodeWithText(Brief.Night.FIX).performClick()
        compose.onNodeWithText(Brief.Nav.DETAILS).performClick()
        compose.onNodeWithContentDescription("Wed 16 Dec", substring = true).performScrollTo().performClick()
        assertEquals(listOf("right 2026-12-17", "fix", "details", "pick 2026-12-16"), taps)
    }

    @Test
    fun answered() {
        var undone = false
        val night = ShownNight(lastNight.copy(theirs = true), noSleep = false, canConfirm = false, canUndo = true)
        draw("2-answered", "Thursday night") { NightContent(morning.copy(night = night), onUndo = { undone = true }) }
        compose.onNodeWithText(Brief.Night.RIGHT).assertDoesNotExist()
        compose.onNodeWithText(Brief.Night.UNDO).performClick()
        assertTrue(undone)
    }

    @Test
    fun unsure() {
        val taps = ArrayList<String>()
        val night = ShownNight(lastNight.copy(confidence = 0.2), noSleep = false, canConfirm = true, canUndo = false, rival = rival)
        draw("3-unsure", "Thursday night") {
            NightContent(morning.copy(night = night), onRight = { taps += "first" }, onChoose = { taps += "second ${rangeText(it)}" }, onNoSleep = { taps += "none" })
        }
        assertBudget()
        compose.onNodeWithText("23:10 – 06:30").performClick()
        compose.onNodeWithText("02:20 – 10:15").performClick()
        compose.onNodeWithText(Brief.Night.NO_SLEEP).performClick()
        assertEquals(listOf("first", "second 02:20 – 10:15", "none"), taps)
    }

    @Test
    fun evening() {
        val picks = ArrayList<CheckIn>()
        draw("4-evening", Brief.Night.TONIGHT, evening = true) {
            NightContent(morning.copy(evening = true, windowOpen = true)) { EveningContent(CheckIn(4, 2, null), Band(0.4, 1.2, 4.0)) { picks += it } }
        }
        assertBudget()
        compose.onNodeWithText(Brief.Evening.LOW).assertExists()
        compose.onNodeWithContentDescription("Today: pleasant 2 of 5, energy 5 of 5").performClick()
        assertEquals(listOf(CheckIn(2, 5, null)), picks)
        assertEquals(5, compose.onAllNodesWithContentDescription("Tension", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun month() {
        var picked: LocalDate? = null
        draw("5-month", Brief.Nav.MONTH, month = true) { MonthContent(sampleMonth(), LocalDate.parse("2026-11-03"), onPick = { picked = it }) }
        assertBudget()
        compose.onNodeWithContentDescription("Tue 15 Dec", substring = true).performClick()
        assertEquals(LocalDate.parse("2026-12-15"), picked)
    }

    @Test
    fun settingsWell() {
        var question = true
        draw("6-settings", Brief.Nav.SETTINGS, root = false) {
            SettingsContent(SettingsState(lightSensor = true, laptop = "12m ago", canAddWidget = true), onEveningQuestion = { question = it })
        }
        assertBudget()
        compose.onNodeWithText(Brief.Settings.WORKING).assertIsDisplayed()
        compose.onNodeWithText(Brief.Settings.EVENING_QUESTION).performClick()
        assertEquals(false, question)
    }

    @Test
    fun settingsWithAFault() {
        var fixed = false
        draw("7-settings-fault", Brief.Nav.SETTINGS, root = false) { SettingsContent(SettingsState(fault = Fault.Battery), onFix = { fixed = true }) }
        assertBudget()
        compose.onNodeWithText(Brief.Settings.ALLOW).performClick()
        assertTrue(fixed)
    }

    @Test
    fun fixByDragging() {
        val saved = ArrayList<RibbonNight>()
        val axis = RibbonAxis(3 * 60, 27 * 60)
        // Phone put down at 00:20, which the drag lands four minutes short of.
        val moments = listOf(lastNight.minute(ist("2026-12-18T00:20")), lastNight.minute(ist("2026-12-18T06:30")))
        draw("8-fix", "Thursday night") {
            FixContent(lastNight, axis, moments, onSave = { onset, wake, _ -> saved += lastNight.copy(onsetTs = onset, wakeTs = wake) }, onNoSleep = {}, onCancel = {})
        }
        compose.onNodeWithContentDescription("Asleep", substring = true).performTouchInput {
            val from = axis.fraction(lastNight.minute(lastNight.onsetTs!!)) * width
            val to = axis.fraction(lastNight.minute(ist("2026-12-18T00:16"))) * width
            down(androidx.compose.ui.geometry.Offset(from, height / 2f))
            for (step in 1..10) moveTo(androidx.compose.ui.geometry.Offset(from + (to - from) * step / 10, height / 2f))
            up()
        }
        compose.onNodeWithText(Brief.Fix.SAVE).performClick()
        assertEquals("00:20 – 06:30", rangeText(saved.single()))
    }

    @Test
    fun nothingYet() {
        draw("9-empty", Brief.Nav.NIGHT) { NightContent(NightState(loaded = true)) }
        compose.onNodeWithText(Brief.Night.EMPTY).assertIsDisplayed()
    }

    @Test
    fun largeTextStillFits() {
        draw("10-large-morning", "Thursday night", fontScale = 2f) { NightContent(morning) }
        compose.onNodeWithText(Brief.Night.FIX).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun largeTextSettings() {
        draw("11-large-settings", Brief.Nav.SETTINGS, root = false, fontScale = 2f) { SettingsContent(SettingsState(fault = Fault.Stale(2), lightSensor = true)) }
        compose.onNodeWithText(Brief.Settings.ADVANCED).performScrollTo().assertIsDisplayed()
    }
}
