package io.github.anbu00001.nocturne.core.night

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SkyArcTest {
    private val arc = SkyArc(NightAxis.USUAL, cx = 180f, cy = 276f, radius = 142f)

    @Test
    fun `the evening stands on the left, three in the morning overhead and noon on the right`() {
        assertEquals(180f, arc.degrees(6 * 60.0))
        assertEquals(270f, arc.degrees(15 * 60.0))
        assertEquals(360f, arc.degrees(24 * 60.0))
        assertEquals(38f, arc.x(6 * 60.0), 0.01f)
        assertEquals(276f, arc.y(6 * 60.0), 0.01f)
        assertEquals(180f, arc.x(15 * 60.0), 0.01f)
        assertEquals(134f, arc.y(15 * 60.0), 0.01f)
        assertEquals(322f, arc.x(24 * 60.0), 0.01f)
    }

    @Test
    fun `a point anywhere on a ray from the centre reads as its time`() {
        for (minute in 6 * 60..24 * 60 step 45) {
            for (radius in listOf(40f, 142f, 170f)) {
                assertEquals(minute.toDouble(), arc.minuteAt(arc.x(minute.toDouble(), radius), arc.y(minute.toDouble(), radius)), 0.6)
            }
        }
    }

    @Test
    fun `below the horizon a point reads as the end on its side`() {
        assertEquals(24 * 60.0, arc.minuteAt(300f, 300f))
        assertEquals(6 * 60.0, arc.minuteAt(60f, 300f))
    }

    /** "7h 20m" is about three and a half times as wide as its letters are large, "11h 50m" four times. */
    @Test
    fun `words inside the arc give way to a low moon and a low sun and to nothing else`() {
        fun size(arc: SkyArc, wide: Float, onset: Double, wake: Double) = arc.largest(46f, wide, 0.92f, 12f, onset, wake, band = 15f, disc = 21f)
        assertEquals(46f, size(arc, 3.5f, 11 * 60 + 10.0, 18 * 60 + 30.0))
        val low = arc.copy(radius = 119f)
        assertEquals(46f, size(low, 3.5f, 11 * 60 + 10.0, 18 * 60 + 30.0))
        val long = size(low, 4f, 8 * 60 + 50.0, 20 * 60 + 40.0)
        assertTrue(long in 34f..45f, "$long")

        // At that size a corner is just clear of the moon and of the band, whichever it meets first.
        val (half, top) = 2f * long to 12f + 0.92f * long
        val moon = hypot(maxOf(180f - low.x(8 * 60 + 50.0) - half, 0f), maxOf(276f - low.y(8 * 60 + 50.0) - top, 0f))
        assertTrue(moon >= 21f, "the moon is $moon away")
        assertTrue(hypot(half, top) <= 119f - 15f, "a corner stands ${hypot(half, top)} from the middle")

        // The words may cross the empty path, but not where an unsure sleep still fades out.
        val high = 13 * 60.0 to 17 * 60.0
        val wide = 4.4f
        assertEquals(46f, low.largest(46f, wide, 0.92f, 12f, high.first, high.second, 15f, 21f))
        assertTrue(low.largest(46f, wide, 0.92f, 12f, high.first, high.second, 15f, 21f, loose = 300.0) < 46f)

        // Where nothing fits they are small and still there.
        assertEquals(46f / 3, size(arc.copy(radius = 30f), 4f, 8 * 60.0, 22 * 60.0))
    }

    @Test
    fun `an hour is long enough to drag to five minutes`() {
        val perHour = Math.PI * arc.radius / arc.axis.hours.let { (it.size - 1) * 3 }
        assertTrue(perHour / 12 > 2, "five minutes are $perHour / 12 dp")
    }
}
