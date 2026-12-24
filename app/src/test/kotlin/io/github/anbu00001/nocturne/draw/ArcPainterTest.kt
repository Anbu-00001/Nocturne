package io.github.anbu00001.nocturne.draw

import android.app.Application
import android.graphics.Bitmap
import android.graphics.RectF
import io.github.anbu00001.nocturne.core.night.NightAxis
import io.github.anbu00001.nocturne.core.night.SkyArc
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArcPainterTest {

    /** The hours that are written inside an arc of 140 dp at two pixels a dp, with ends as large as they are to be dragged. */
    private fun hours(ends: List<Double> = emptyList(), taken: RectF? = null): List<String> {
        val canvas = ReadingCanvas(Bitmap.createBitmap(720, 640, Bitmap.Config.ARGB_8888))
        ArcPainter(Palette.DAY, SkyArc(NightAxis.of(emptyList()), 360f, 500f, 280f), band = 48f, disc = 42f, density = 2f)
            .track(canvas, setOf(18, 0, 6, 12), textSize = 24f, ends = ends, taken = taken)
        return canvas.words.map { it.text }
    }

    @Test
    fun anHourIsLeftOutWhereItWouldMislead() {
        val all = listOf("18", "00", "06", "12")
        assertEquals(all, hours())
        assertEquals("the moon stands on midnight", all - "00", hours(ends = listOf(12 * 60.0)))
        assertEquals("clear of the times", all, hours(taken = RectF(200f, 420f, 520f, 524f)))
        // "06:30 12" would be read as one: both hours beside the words go together.
        assertEquals(listOf("00", "06"), hours(taken = RectF(158f, 420f, 562f, 524f)))
    }
}
