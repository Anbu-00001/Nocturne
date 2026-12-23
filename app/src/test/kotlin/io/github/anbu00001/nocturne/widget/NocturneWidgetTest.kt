package io.github.anbu00001.nocturne.widget

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.SizeF
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.ui.ShownNight
import io.github.anbu00001.nocturne.ui.ribbon
import io.github.anbu00001.nocturne.ui.sampleMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * A layout RemoteViews refuses shows only "Problem loading widget" on the phone, so every size is inflated here, read back
 * and drawn into build/screens. A plain Application stands in for NocturneApp: drawing needs no database.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NocturneWidgetTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val night = ribbon("2026-12-17")
    private val asked = WidgetState(ShownNight(night, noSleep = false, canConfirm = true, canUndo = false), sampleMonth().takeLast(7).dropLast(1) + night)
    private val answered = asked.copy(night = ShownNight(night.copy(theirs = true), noSleep = false, canConfirm = false, canUndo = true))
    private val unsure = asked.copy(night = asked.night!!.copy(rival = ribbon("2026-12-17", "02:20", "10:15")))

    private val row = SizeF(330f, 60f)
    private val square = SizeF(150f, 150f)
    private val wide = SizeF(330f, 160f)

    private fun draw(name: String, state: WidgetState, size: SizeF): View {
        val density = context.resources.displayMetrics.density
        val width = (size.width * density).toInt()
        val height = (size.height * density).toInt()
        val view = NocturneWidget.views(context, state, size).apply(context, FrameLayout(context))
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/screens/widget-$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return view
    }

    private fun View.text(id: Int) = findViewById<TextView>(id).text.toString()
    private fun View.shown(id: Int) = findViewById<View>(id)?.visibility == View.VISIBLE
    private fun View.buttons() = listOf(R.id.widget_right, R.id.widget_undo, R.id.widget_fix).map { shown(it) }

    @Test
    fun aRowHasTheLengthTheTickAndThePencil() {
        val view = draw("row", asked, row)
        assertEquals("7h 20m", view.text(R.id.widget_length))
        assertEquals(listOf(true, false, true), view.buttons())
        assertEquals("Asleep about 23:10 to 06:30 (medium confidence)", view.findViewById<View>(R.id.widget_length).contentDescription)
        assertTrue("the ribbon has room", view.findViewById<View>(R.id.widget_ribbon).width > 120)
    }

    @Test
    fun afterATapTheTickIsAnUndoAndLaterOnlyThePencilStays() {
        assertEquals(listOf(false, true, false), draw("row-undo", answered.copy(justAnswered = true), row).buttons())
        assertEquals(listOf(false, false, true), draw("row-answered", answered, row).buttons())
    }

    @Test
    fun aSquareHasTheTimes() {
        val view = draw("square", answered, square)
        assertEquals("7h 20m", view.text(R.id.widget_length))
        assertEquals("23:10 – 06:30", view.text(R.id.widget_times))
    }

    @Test
    fun aWideOneHasTheWeekAndTheButtons() {
        val view = draw("week", asked, wide)
        assertEquals(listOf(true, false, true), view.buttons())
        assertEquals("23:10 – 06:30", view.text(R.id.widget_times))
        assertTrue("the week has room", view.findViewById<View>(R.id.widget_ribbon).height > 100)
    }

    @Test
    fun anUnsureNightOffersBothAnswersAndNeverATick() {
        val view = draw("choice", unsure, wide)
        assertEquals("Asleep from?", view.text(R.id.widget_question))
        assertEquals("23:10", view.text(R.id.widget_option_a_from))
        assertEquals("02:20", view.text(R.id.widget_option_b_from))
        assertEquals("7h 55m", view.text(R.id.widget_option_b_length))
        assertTrue(view.findViewById<View>(R.id.widget_option_a).hasOnClickListeners() && view.findViewById<View>(R.id.widget_option_b).hasOnClickListeners())
        assertEquals(listOf(false, false, true), draw("row-unsure", unsure, row).buttons())
    }

    @Test
    fun beforeTheFirstNightThereIsOneLineAndNoButton() {
        for ((name, size) in mapOf("empty-row" to row, "empty-square" to square, "empty-week" to wide)) {
            val view = draw(name, WidgetState(null), size)
            assertEquals("No nights yet", view.text(R.id.widget_length))
            assertEquals(listOf(false, false, false), view.buttons())
        }
    }

    @Test
    fun severalSizesGoInOneUpdate() {
        val views = NocturneWidget.views(context, unsure, listOf(row, square, wide))
        assertNotNull(views.apply(context, FrameLayout(context)))
    }

    @Test
    fun thePickersPreviewInflates() {
        assertNotNull(android.view.LayoutInflater.from(context).inflate(R.layout.widget_preview, FrameLayout(context)))
    }
}
