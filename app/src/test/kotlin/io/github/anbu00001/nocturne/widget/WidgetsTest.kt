package io.github.anbu00001.nocturne.widget

import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.util.SizeF
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import io.github.anbu00001.nocturne.MainActivity
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.night.Moment
import io.github.anbu00001.nocturne.core.night.MonthFigures
import io.github.anbu00001.nocturne.core.night.UsualHours
import io.github.anbu00001.nocturne.draw.Palette
import io.github.anbu00001.nocturne.draw.ReadingCanvas
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.ui.CUES
import io.github.anbu00001.nocturne.ui.Fonts
import io.github.anbu00001.nocturne.ui.ShownNight
import io.github.anbu00001.nocturne.ui.TODAY
import io.github.anbu00001.nocturne.ui.USE
import io.github.anbu00001.nocturne.ui.clockText
import io.github.anbu00001.nocturne.ui.drawn
import io.github.anbu00001.nocturne.ui.fullRecord
import io.github.anbu00001.nocturne.ui.ist
import io.github.anbu00001.nocturne.ui.rangeText
import io.github.anbu00001.nocturne.ui.sampleFaces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * A layout RemoteViews refuses shows only "Problem loading widget" on the phone, so every kind is inflated here at every
 * size, read back and drawn into build/screens. A plain Application stands in for NocturneApp: drawing needs no database.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val density get() = context.resources.displayMetrics.density

    private val record = fullRecord().takeLast(28)
    private val lastNight = drawn("2026-12-17", use = USE)
    private val asked = WidgetState(
        today = TODAY, offsetMinutes = 330, night = ShownNight(lastNight, noSleep = false, canConfirm = true, canUndo = false, cues = CUES),
        nights = record.dropLast(1) + lastNight, usual = UsualHours.of(fullRecord()), figures = MonthFigures.of(record), faces = sampleFaces(6, today = false),
    )
    private val answered = asked.answered()
    private val unsure = asked.copy(night = asked.night!!.copy(rival = drawn("2026-12-17", "02:20", "10:15")))
    private val none = lastNight.copy(onsetTs = null, wakeTs = null).let { asked.copy(night = ShownNight(it, noSleep = true, canConfirm = true, canUndo = false), nights = record.dropLast(1) + it) }
    private val day = asked.copy(moment = Moment.DAY, evening = true, beforeSleep = true, until = ist("2026-12-19T07:00"))
    private val bed = day.copy(moment = Moment.BED, faces = asked.faces + (TODAY to CheckIn(4, 2, 1)), alarmAt = ist("2026-12-19T06:30"))
    private val asleep = bed.copy(moment = Moment.ASLEEP, saidAt = ist("2026-12-18T23:04"))
    private val empty = WidgetState(today = TODAY, offsetMinutes = 330)

    /** Nothing is known of last night: the newest is the one of two days before. */
    private val before = drawn("2026-12-15", "00:20", "08:10")
    private val older = asked.copy(night = ShownNight(before, noSleep = false, canConfirm = true, canUndo = false), nights = record.filter { it.date < before.date } + before)
    private val olderUnsure = older.copy(night = older.night!!.copy(rival = drawn("2026-12-15", "03:40", "10:15")))

    /** A long night: its moon and its sun stand low, beside the widest of lengths. */
    private val early = drawn("2026-12-17", "20:50", "08:40", use = USE)
    private val low = asked.copy(night = ShownNight(early, noSleep = false, canConfirm = true, canUndo = false, cues = CUES), nights = record.dropLast(1) + early)

    private val states = mapOf(
        "asked" to asked, "undo" to answered.copy(justAnswered = true), "answered" to answered, "unsure" to unsure, "none" to none,
        "day" to day, "half" to day.copy(halfAnswer = 4), "late" to day.copy(late = true), "bed" to bed, "bed-no-alarm" to bed.copy(alarmAt = null), "said" to asleep.copy(justSaid = true), "asleep" to asleep, "empty" to empty,
        "month-of-faces" to asked.copy(faces = sampleFaces(24, today = false)), "month-of-faces-bed" to bed.copy(faces = sampleFaces(24, today = false) + (TODAY to CheckIn(4, 2, 1))),
        "low" to low, "low-answered" to low.answered(),
        "low-unsure" to low.copy(night = low.night!!.copy(rival = drawn("2026-12-17", "21:55", "09:50"))),
        "older" to older, "older-unsure" to olderUnsure, "older-answered" to older.answered(),
        "thin" to asked.copy(nights = listOf(drawn("2026-12-15", "00:20", "08:10"), lastNight), usual = null, figures = null, faces = emptyMap()),
    )

    /** The same after a Yes: the night and its column in the week both carry the user's word, as they do in the app. */
    private fun WidgetState.answered(): WidgetState {
        val theirs = night!!.drawn.copy(theirs = true)
        return copy(night = ShownNight(theirs, noSleep = theirs.span == null, canConfirm = false, canUndo = true), nights = nights.dropLast(1) + theirs)
    }

    private val row = SizeF(330f, 60f)
    private val tallRow = SizeF(330f, 90f)
    private val square = SizeF(150f, 150f)
    private val wide = SizeF(330f, 170f)
    private val narrowWide = SizeF(250f, 170f)
    private val large = SizeF(330f, 270f)
    private val tall = SizeF(160f, 330f)
    private val cell = SizeF(76f, 76f)
    private val short = SizeF(160f, 76f)
    private val least = SizeF(110f, 40f)
    private val shown = listOf(
        least, SizeF(330f, 40f), short, SizeF(110f, 110f), SizeF(250f, 52f), row, tallRow, SizeF(250f, 110f), square, SizeF(160f, 190f), narrowWide, wide, SizeF(330f, 230f), large, SizeF(120f, 300f), tall,
    )

    /** Every size a finger can drag a widget to, from the smallest its provider allows; the moon alone goes down to one cell. */
    private fun sizes(kind: WidgetKind) = shown + if (kind == WidgetKind.MOON) listOf(SizeF(40f, 40f), SizeF(58f, 58f), cell) else emptyList()

    private fun look(state: WidgetState, dark: Boolean = false) = Palette.of(state.evening, dark)

    private fun painter(colors: Palette) = WidgetPainter(context, colors, Fonts(context), 22f)

    private fun save(name: String, bitmap: Bitmap) = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

    /** Every kind, state and size: each word reads, stands inside the picture and off its rounded corners, and on no other. */
    @Test
    fun everythingWrittenOnAWidgetReads() {
        val faults = ArrayList<String>()
        for (kind in WidgetKind.entries) for ((name, state) in states) for (size in sizes(kind)) for (dark in if (state.evening) listOf(false) else listOf(false, true)) {
            val scene = Widgets.scene(context, kind, state, size.width, size.height)
            val bitmap = Bitmap.createBitmap((size.width * density).toInt(), (size.height * density).toInt(), Bitmap.Config.ARGB_8888)
            val canvas = ReadingCanvas(bitmap, density)
            val painter = painter(look(state, dark))
            scene.draw(painter, canvas)
            val at = "${kind.name.lowercase()} $name ${size.width.toInt()}x${size.height.toInt()}${if (dark) " dark" else ""}"
            for (word in canvas.words) {
                if (word.contrast < 4.5) faults += "$at: \"${word.text}\" reads at %.1f".format(word.contrast)
                if (canvas.onTheArc(word)) faults += "$at: \"${word.text}\" lies on the arc"
                val margin = 3 * density
                if (word.box.left < margin || word.box.right > bitmap.width - margin || word.box.top < margin || word.box.bottom > bitmap.height - margin) faults += "$at: \"${word.text}\" runs out of the picture at ${word.box}"
                if (word.box.height() < 7 * density) faults += "$at: \"${word.text}\" is only ${word.box.height() / density} dp high"
            }
            canvas.words.forEachIndexed { i, one -> canvas.words.drop(i + 1).filter { RectF.intersects(it.box, one.box) }.forEach { faults += "$at: \"${one.text}\" lies on \"${it.text}\"" } }
            val picture = painter.picture(size.width, size.height, density) { scene.draw(painter, this) }
            if (picture.getPixel(0, 0) ushr 24 != 0 || picture.getPixel(picture.width - 1, picture.height - 1) ushr 24 != 0) faults += "$at: its corners are not round"
            if (picture.getPixel(picture.width / 2, 2) ushr 24 != 255) faults += "$at: something shines through it"
            save("widget-${at.replace(' ', '-')}", picture)
        }
        assertTrue(faults.joinToString("\n", "\n"), faults.isEmpty())
    }

    /** However small the widget: where a night's figures are written, or its column stands, an estimate never looks the same as the user's word. */
    @Test
    fun anEstimateNeverPassesForTheUsersWord() {
        val faults = ArrayList<String>()
        var seen = 0
        for (kind in listOf(WidgetKind.NIGHT, WidgetKind.MONTH, WidgetKind.MOON)) for (name in listOf("asked", "unsure", "older", "low", "thin", "none")) {
            val estimate = states.getValue(name)
            for (w in listOf(40f, 58f, 76f, 96f, 110f, 130f, 160f, 200f, 229f, 230f, 250f, 330f)) for (h in listOf(40f, 47f, 48f, 52f, 58f, 64f, 76f, 90f, 100f, 110f, 127f, 150f, 219f, 330f)) {
                val (one, two) = listOf(estimate, estimate.answered()).map { state ->
                    val bitmap = Bitmap.createBitmap((w * density).toInt(), (h * density).toInt(), Bitmap.Config.ARGB_8888)
                    val canvas = ReadingCanvas(bitmap, density)
                    Widgets.scene(context, kind, state, w, h).draw(painter(look(state)), canvas)
                    bitmap to canvas.words.map { it.text }
                }
                // The dot of a day without a night claims nothing, so it needs no telling apart.
                val figures = if (kind == WidgetKind.MONTH) estimate.night!!.drawn.span != null else one.second.any { text -> text.any(Char::isDigit) || "sleep" in text }
                if (figures) seen++
                if (figures && one.first.sameAs(two.first)) faults += "${kind.name} $name ${w.toInt()}x${h.toInt()}: ${one.second}"
            }
        }
        assertTrue("$seen looked at", seen > 1000)
        assertTrue(faults.joinToString("\n", "\n${faults.size}\n"), faults.isEmpty())
    }

    /** A launcher may hand out any size, also one below what the provider asks for: that must draw something and never fail. */
    @Test
    fun noSizeBreaksAWidget() {
        for (kind in WidgetKind.entries) for ((name, state) in states) for (w in listOf(1f, 24f, 40f, 96f, 229f, 230f, 700f)) for (h in listOf(1f, 24f, 47f, 48f, 127f, 151f, 219f, 220f, 700f)) {
            val scene = Widgets.scene(context, kind, state, w, h)
            val painter = painter(look(state))
            assertNotNull("$kind $name $w $h", painter.picture(w, h, 0.5f) { scene.draw(painter, this) })
        }
    }

    private fun inflate(kind: WidgetKind, state: WidgetState, size: SizeF): View {
        val width = (size.width * density).toInt()
        val height = (size.height * density).toInt()
        val view = Widgets.views(context, kind, state, listOf(size)).apply(context, FrameLayout(context))
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        view.draw(Canvas(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)))
        return view
    }

    private val ids = listOf(R.id.widget_place_1, R.id.widget_place_2, R.id.widget_place_3, R.id.widget_place_4, R.id.widget_place_5)

    private fun View.places(): List<View> = ids.mapNotNull { findViewById<View>(it) }.filter { it.visibility == View.VISIBLE }

    private fun View.box(): RectF {
        var x = 0f
        var y = 0f
        var at: View? = this
        while (at != null) {
            x += at.left
            y += at.top
            at = at.parent as? View
        }
        return RectF(x / density, y / density, (x + width) / density, (y + height) / density)
    }

    /** What is drawn to be pressed and what the phone lets be pressed are the same places, large enough for a finger, and named. */
    @Test
    fun placesToPressLieWhereTheyAreDrawn() {
        var seen = 0
        for (kind in WidgetKind.entries) for ((name, state) in states) for (size in sizes(kind)) {
            val scene = Widgets.scene(context, kind, state, size.width, size.height)
            val view = inflate(kind, state, size)
            val at = "${kind.name} $name $size"
            val places = view.places()
            assertEquals(at, scene.taps.size, places.size)
            assertEquals(at, scene.spoken, view.findViewById<ImageView>(R.id.widget_picture).contentDescription)
            assertTrue("$at says nothing", scene.spoken.isNotBlank())
            assertEquals("$at opens", scene.open != null, view.findViewById<View>(android.R.id.background).hasOnClickListeners())
            for ((i, expected) in scene.places.of(scene.taps.size, size.width, size.height).withIndex()) {
                val box = places[i].box()
                assertTrue("$at: $box is not $expected", listOf(box.left - expected.left, box.top - expected.top, box.right - expected.right, box.bottom - expected.bottom).all { abs(it) <= 1f })
                assertTrue("$at: ${box.width()} by ${box.height()} dp", box.width() >= 47.5f && box.height() >= 47.5f)
                assertEquals(at, scene.taps[i].spoken, places[i].contentDescription)
                assertTrue(at, places[i].hasOnClickListeners())
                seen++
            }
        }
        assertTrue("$seen places looked at", seen > 100)
    }

    // What a tap does.

    private fun taps(kind: WidgetKind, state: WidgetState, size: SizeF = wide) = Widgets.scene(context, kind, state, size.width, size.height).taps.map { it.spoken to told(it.intent()) }

    /** Everything an intent carries, in the order of the receiver's own list. */
    private fun told(intent: PendingIntent): String = shadowOf(intent).savedIntent.let { i ->
        when (i.component!!.className.substringAfterLast('.')) {
            "MainActivity" -> "open" + listOf(MainActivity.EXTRA_SHOW_LAST_NIGHT to " night", MainActivity.EXTRA_SHOW_MONTH to " month", MainActivity.EXTRA_SHOW_TONIGHT to " tonight")
                .filter { (extra, _) -> i.getBooleanExtra(extra, false) }.joinToString("") { it.second } + (i.getStringExtra(MainActivity.EXTRA_FIX_NIGHT)?.let { " fix $it" } ?: "")
            else -> WidgetTap.of(i.data!!)!!.run {
                listOfNotNull(
                    does.name.lowercase().replace('_', ' '), about, onsetTs?.let { clockText(it, offsetMinutes) }, wakeTs?.let { clockText(it, offsetMinutes) },
                    "said".takeIf { saidAt > 0 }, "until $until".takeIf { until > 0 && until != day.until }, "wordless".takeIf { wordless }, pleasant.takeIf { it > 0 }, energy.takeIf { it > 0 },
                ).joinToString(" ")
            }
        }
    }

    private fun opens(kind: WidgetKind, state: WidgetState, size: SizeF = wide) = Widgets.scene(context, kind, state, size.width, size.height).open?.let { told(it()) }

    @Test
    fun lastNightIsAnsweredInOneTap() {
        for (size in listOf(row, square, wide, large, tall)) {
            assertEquals(listOf("Yes" to "right 2026-12-17 23:10 06:30", "Fix" to "open night fix 2026-12-17"), taps(WidgetKind.NIGHT, asked, size))
            assertEquals("a night without sleep is agreed to without times", listOf("Yes" to "right 2026-12-17", "Fix" to "open night fix 2026-12-17"), taps(WidgetKind.NIGHT, none, size))
            assertEquals(listOf("Undo" to "undo 2026-12-17 23:10 06:30"), taps(WidgetKind.NIGHT, answered.copy(justAnswered = true), size))
            assertEquals("later a tap only opens the app", emptyList<Any>(), taps(WidgetKind.NIGHT, answered, size))
            assertEquals("open night", opens(WidgetKind.NIGHT, answered, size))
        }
        fun spoken(state: WidgetState, size: SizeF = wide) = Widgets.scene(context, WidgetKind.NIGHT, state, size.width, size.height).spoken
        assertEquals("7 hours 20 minutes, asleep about 23:10 to 06:30, estimated. Is this right?", spoken(asked))
        assertEquals("nothing is asked where nothing can be answered", "7 hours 20 minutes, asleep about 23:10 to 06:30, estimated", spoken(asked, short))
        assertEquals("7 hours 20 minutes, asleep 23:10 to 06:30, as you said", spoken(answered))
        assertEquals("No sleep found. Is this right?", spoken(none))
    }

    /** The night widget goes on showing the newest night it knows. When that is not last night's it says so, or a Yes would be meant for another one. */
    @Test
    fun aNightThatIsNotTheLastIsNamedBeforeItIsAsked() {
        fun spoken(kind: WidgetKind, state: WidgetState, size: SizeF) = Widgets.scene(context, kind, state, size.width, size.height).spoken
        assertNull(asked.olderNight)
        assertEquals("Tuesday night", older.olderNight)
        for (size in listOf(narrowWide, wide, large, tall)) {
            assertEquals(listOf("Yes" to "right 2026-12-15 00:20 08:10", "Fix" to "open night fix 2026-12-15"), taps(WidgetKind.NIGHT, older, size))
            assertEquals("Tuesday night. 7 hours 50 minutes, asleep about 00:20 to 08:10, estimated. Is this right?", spoken(WidgetKind.NIGHT, older, size))
        }
        // One line holds the times or the name: with the name on it there is no Yes to give.
        for (size in listOf(least, short, row, tallRow, square)) {
            assertEquals(emptyList<Any>(), taps(WidgetKind.NIGHT, older, size))
            assertEquals("Tuesday night. 7 hours 50 minutes, asleep about 00:20 to 08:10, estimated", spoken(WidgetKind.NIGHT, older, size))
            assertEquals("open night", opens(WidgetKind.NIGHT, older, size))
        }
        for (size in listOf(tallRow, wide, large)) assertEquals("Tuesday night. ${Brief.Night.WHICH}", spoken(WidgetKind.NIGHT, olderUnsure, size))
        // Too narrow for its name and two readings: nothing may agree to the one that is shown.
        for (size in shown.filter { it.width < 230 }) {
            assertEquals("$size", emptyList<Any>(), taps(WidgetKind.NIGHT, olderUnsure, size))
            assertEquals("open night", opens(WidgetKind.NIGHT, olderUnsure, size))
        }
        // What is drawn says it too, at every size that has a line for it.
        for (size in listOf(row, tallRow, square, narrowWide, wide, large, tall)) assertTrue("$size", written(WidgetKind.NIGHT, older, size).any { it == "Tuesday night" })
        for (size in listOf(tallRow, wide, large)) assertTrue("$size", written(WidgetKind.NIGHT, olderUnsure, size).any { it.startsWith("Tuesday night") })
        assertTrue(spoken(WidgetKind.MOON, older, cell).startsWith("Tuesday night. "))
    }

    private fun written(kind: WidgetKind, state: WidgetState, size: SizeF): List<String> {
        val canvas = ReadingCanvas(Bitmap.createBitmap((size.width * density).toInt(), (size.height * density).toInt(), Bitmap.Config.ARGB_8888), density)
        Widgets.scene(context, kind, state, size.width, size.height).draw(painter(look(state)), canvas)
        return canvas.words.map { it.text }
    }

    /** "Is this right?" is a question about times: wherever it can be answered they are there to be read. */
    @Test
    fun aYesIsNeverOfferedWithoutTheTimes() {
        for (state in listOf(asked, older)) for (size in shown) {
            if (taps(WidgetKind.NIGHT, state, size).none { it.first == Brief.Night.YES }) continue
            val words = written(WidgetKind.NIGHT, state, size)
            val times = rangeText(state.night!!.drawn)
            assertTrue("$size says $words", words.any { it.startsWith(times) })
            assertTrue("$size asks nothing: $words", words.any { it.endsWith("?") })
        }
        for (size in shown) if (taps(WidgetKind.NIGHT, unsure, size).isNotEmpty()) assertEquals("$size", 2, written(WidgetKind.NIGHT, unsure, size).count { it.contains(" – ") })
    }

    /** A length alone would pass for last night's: wherever the usual one is written, so is the word for it. */
    @Test
    fun theUsualLengthIsAlwaysCalledThat() {
        val lengths = shown.associateWith { written(WidgetKind.MONTH, asked, it) }.filterValues { words -> words.any { Regex("\\d+h( \\d+m)?").matches(it) } }
        assertTrue("too few say it: ${lengths.keys}", lengths.size >= 8)
        for ((size, words) in lengths) assertTrue("$size says $words", Brief.Month.USUAL in words)
    }

    @Test
    fun anUnsureNightOffersBothReadingsAndNeverAYes() {
        val both = listOf(
            "7 hours 20 minutes, asleep about 23:10 to 06:30, estimated" to "right 2026-12-17 23:10 06:30",
            "7 hours 55 minutes, asleep about 02:20 to 10:15, estimated" to "right 2026-12-17 02:20 10:15",
        )
        for (size in listOf(tallRow, square, wide, large, tall)) assertEquals(both, taps(WidgetKind.NIGHT, unsure, size))
        // Earliest first, whichever of them the model likes better.
        val turned = unsure.copy(night = unsure.night!!.copy(drawn = unsure.night.rival!!, rival = unsure.night.drawn))
        assertEquals(both, taps(WidgetKind.NIGHT, turned))
        // Too small for two answers: the app asks.
        for (size in listOf(least, short, row)) {
            assertEquals(emptyList<Any>(), taps(WidgetKind.NIGHT, unsure, size))
            assertEquals("open night", opens(WidgetKind.NIGHT, unsure, size))
        }
        assertEquals(Brief.Night.WHICH, Widgets.scene(context, WidgetKind.NIGHT, unsure, row.width, row.height).spoken)
    }

    @Test
    fun theDayIsAnsweredInTwoTaps() {
        for (kind in listOf(WidgetKind.NIGHT, WidgetKind.DAY)) {
            assertEquals((1..5).map { "Pleasant $it of 5" to "feel 2026-12-18 $it" }, taps(kind, day, tallRow))
            assertEquals((1..5).map { "Energy $it of 5" to "feel 2026-12-18 4 $it" }, taps(kind, day.copy(halfAnswer = 4), tallRow))
            assertEquals("open tonight", opens(kind, day, square))
        }
        assertEquals("answered, it shows the week", emptyList<Any>(), taps(WidgetKind.DAY, bed, tallRow))
        assertEquals("open tonight", opens(WidgetKind.DAY, bed, tallRow))
        assertEquals("by day it shows the week too", emptyList<Any>(), taps(WidgetKind.DAY, asked, tallRow))
        assertEquals("before any answer it asks at any hour", 5, taps(WidgetKind.DAY, asked.copy(faces = emptyMap()), tallRow).size)
        val spoken = Widgets.scene(context, WidgetKind.DAY, bed, tallRow.width, tallRow.height).spoken
        assertTrue(spoken, spoken.startsWith("Your days. ") && spoken.endsWith("Fri 18 Dec: pleasant 4 of 5, energy 2 of 5, tension 1 of 5"))
    }

    @Test
    fun goodNightIsOneTapAndCanBeTakenBack() {
        for (size in listOf(row, square, wide, large, tall)) {
            assertEquals(listOf("Good night" to "good night 2026-12-18"), taps(WidgetKind.NIGHT, bed, size))
            assertEquals(listOf("Undo" to "take back 2026-12-18 said"), taps(WidgetKind.NIGHT, asleep.copy(justSaid = true), size))
            assertEquals(emptyList<Any>(), taps(WidgetKind.NIGHT, asleep, size))
        }
        fun spoken(kind: WidgetKind, state: WidgetState, size: SizeF) = Widgets.scene(context, kind, state, size.width, size.height).spoken
        // With no room for a button all of it is one, on the moon from the first moment of the evening.
        for ((kind, size) in listOf(WidgetKind.MOON to cell, WidgetKind.MOON to short, WidgetKind.NIGHT to short, WidgetKind.NIGHT to least)) {
            val at = "$kind $size"
            val wordless = kind == WidgetKind.MOON && size == cell
            assertEquals(at, "open night", opens(kind, asked, size))
            assertEquals(at, "good night 2026-12-18" + if (wordless) " wordless" else "", opens(kind, if (kind == WidgetKind.MOON) day else bed, size))
            assertEquals(at, "Good night", spoken(kind, bed, size))
            // It is taken back only where the picture has room to say that a tap does so.
            val undo = size == short
            assertEquals(at, if (undo) "take back 2026-12-18 said" else "open tonight", opens(kind, asleep.copy(justSaid = true), size))
            assertEquals(at, if (undo) "Sleep well. Undo" else "Sleep well", spoken(kind, asleep.copy(justSaid = true), size))
            assertEquals(at, "open tonight", opens(kind, asleep, size))
        }
        // In the small hours a moon that says nothing may be asked how the night was, so it stores nothing.
        val late = day.copy(late = true)
        assertEquals("open tonight" to "Tonight", opens(WidgetKind.MOON, late, cell) to spoken(WidgetKind.MOON, late, cell))
        assertEquals("good night 2026-12-18" to "Good night", opens(WidgetKind.MOON, late, short) to spoken(WidgetKind.MOON, late, short))
        assertTrue(Widgets.scene(context, WidgetKind.NIGHT, bed, 330f, 170f).spoken.contains("Alarm 06:30"))
    }

    @Test
    fun beforeTheFirstNightThereIsOneLineAndNoButton() {
        for (size in listOf(row, square, wide)) {
            assertEquals(emptyList<Any>(), taps(WidgetKind.NIGHT, empty, size))
            assertEquals(Brief.Night.EMPTY, Widgets.scene(context, WidgetKind.NIGHT, empty, size.width, size.height).spoken)
            assertEquals("open night", opens(WidgetKind.NIGHT, empty, size))
            assertEquals("open month", opens(WidgetKind.MONTH, empty, size))
        }
        assertEquals(Brief.Night.EMPTY, Widgets.scene(context, WidgetKind.MOON, empty, 76f, 76f).spoken)
    }

    /**
     * To Android two pending intents that differ in their extras alone are one: whichever was made last would answer for both.
     * That holds for those of an earlier picture too, which can still be pressed while the next one is on its way.
     */
    @Test
    fun noTwoTapsAreMistakenForEachOther() {
        val known = HashMap<Triple<Boolean, Int, String?>, String>()
        for ((name, state) in states) for (kind in WidgetKind.entries) for (size in sizes(kind)) {
            val scene = Widgets.scene(context, kind, state, size.width, size.height)
            for (intent in scene.taps.map { it.intent() } + listOfNotNull(scene.open?.invoke())) {
                val shadow = shadowOf(intent)
                assertTrue(shadow.isImmutable)
                val sent = shadow.savedIntent
                if (shadow.isBroadcastIntent) assertNull("$name: all of it is in the address", sent.extras)
                val before = known.put(Triple(shadow.isActivityIntent, shadow.requestCode, sent.dataString), told(intent)) ?: continue
                assertEquals("$name, code ${shadow.requestCode}", before, told(intent))
            }
        }
        assertTrue("${known.size} different taps", known.size > 25)
    }

    /** Whatever a tap says is read back as it was written. */
    @Test
    fun aTapComesThroughItsAddressWhole() {
        val until = ist("2026-12-19T07:00")
        for (tap in listOf(
            WidgetTap(WidgetTap.Does.RIGHT, TODAY, lastNight.onsetTs, lastNight.wakeTs, -330), WidgetTap(WidgetTap.Does.RIGHT, TODAY, offsetMinutes = 330), WidgetTap(WidgetTap.Does.UNDO, TODAY),
            WidgetTap(WidgetTap.Does.FEEL, TODAY, pleasant = 4, energy = 2, until = until), WidgetTap(WidgetTap.Does.GOOD_NIGHT, TODAY, until = until, wordless = true), WidgetTap(WidgetTap.Does.TAKE_BACK, TODAY, saidAt = until),
        )) assertEquals(tap, WidgetTap.of(tap.address()))
        assertNull(WidgetTap.of(android.net.Uri.parse("nocturne://widget/JUMP/2026-12-18")))
        assertNull(WidgetTap.of(android.net.Uri.parse("nocturne://widget")))
        assertEquals("an evening's tap knows when that is over", until, WidgetTap.of(shadowOf(Widgets.scene(context, WidgetKind.NIGHT, bed, 330f, 170f).taps.single().intent()).savedIntent.data!!)!!.until)
    }

    // What the phone is given.

    @Test
    fun severalSizesGoInOneUpdateThatAndroidTakes() {
        assertNotNull(Widgets.views(context, WidgetKind.NIGHT, unsure, listOf(row, square, wide, large)).apply(context, FrameLayout(context)))
        fun bytes(sizes: List<SizeF>, at: Float) = sizes.sumOf { (it.width * at).toDouble() * (it.height * at) * 4 }
        assertEquals("the usual two sizes are drawn as sharp as the screen", 2f, Widgets.densityFor(listOf(wide, large), 2f), 0f)
        val many = List(6) { SizeF(360f, 500f) }
        assertTrue(bytes(many, 3f) > Widgets.MOST_BYTES)
        assertTrue(bytes(many, Widgets.densityFor(many, 3f)) <= Widgets.MOST_BYTES * 1.001)
        // Android's own limit for this phone's screen: one and a half screens of four bytes a point.
        assertTrue(Widgets.MOST_BYTES < 720 * 1612 * 4 * 1.5)
    }

    @Test
    fun theHalfAnswerBelongsToItsDay() {
        assertNull(HalfAnswer.read(context, TODAY))
        HalfAnswer.write(context, TODAY, 4)
        assertEquals(4, HalfAnswer.read(context, TODAY))
        assertNull(HalfAnswer.read(context, TODAY.plusDays(1)))
        HalfAnswer.write(context, TODAY, null)
        assertNull(HalfAnswer.read(context, TODAY))
    }

    /** The launcher reads these words from resources, before any code runs; they are kept where every other word is. */
    @Test
    fun theLaunchersWordsAreOurs() {
        val words = mapOf(
            R.string.widget_night to Brief.Widget.NIGHT, R.string.widget_night_description to Brief.Widget.NIGHT_ABOUT,
            R.string.widget_day to Brief.Widget.DAY, R.string.widget_day_description to Brief.Widget.DAY_ABOUT,
            R.string.widget_month to Brief.Widget.MONTH, R.string.widget_month_description to Brief.Widget.MONTH_ABOUT,
            R.string.widget_moon to Brief.Widget.MOON, R.string.widget_moon_description to Brief.Widget.MOON_ABOUT,
        )
        for ((id, text) in words) assertEquals(text, context.getString(id))
    }

    private fun provider(kind: WidgetKind): AppWidgetProviderInfo {
        val receiver = ComponentName(context, kind.receiver)
        return AppWidgetManager.getInstance(context).installedProviders.single { it.provider == receiver }
    }

    /** The picker's picture is the widget itself, drawn from made-up nights; it goes stale when the drawing changes. */
    @Test
    fun thePickersPicturesShowTheWidgetsAsTheyAre() {
        val pictures = WidgetKind.entries.associateWith { kind ->
            val moment = if (kind == WidgetKind.DAY) Moment.DAY else Moment.NIGHT
            Widgets.picture(context, kind, WidgetSamples.state(moment), 2f, if (kind == WidgetKind.DAY) Palette.EVENING else Palette.DAY)
        }
        for ((kind, picture) in pictures) save("preview-${kind.name.lowercase()}", picture)
        for ((kind, picture) in pictures) {
            val id = context.resources.getIdentifier("widget_preview_${kind.name.lowercase()}", "drawable", context.packageName)
            val kept = android.graphics.BitmapFactory.decodeResource(context.resources, id, android.graphics.BitmapFactory.Options().apply { inScaled = false })
            assertNotNull("widget_preview_${kind.name.lowercase()} is no picture", kept)
            assertEquals(picture.width to picture.height, kept.width to kept.height)
            assertFalse("$kind: copy build/screens/preview-${kind.name.lowercase()}.png over res/drawable-nodpi/widget_preview_${kind.name.lowercase()}.png", differs(picture, kept))
        }
    }

    private fun differs(a: Bitmap, b: Bitmap): Boolean {
        var off = 0
        for (x in 0 until a.width step 3) for (y in 0 until a.height step 3) {
            val one = a.getPixel(x, y)
            val other = b.getPixel(x, y)
            if (listOf(0, 8, 16, 24).any { abs((one ushr it and 0xFF) - (other ushr it and 0xFF)) > 24 }) off++
        }
        return off > a.width * a.height / 9 / 100
    }
}
