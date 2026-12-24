package io.github.anbu00001.nocturne.core.night

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class UsualHoursTest {
    private val hour = 3_600_000L

    private fun nights(count: Int, onset: (Int) -> Long) = List(count) { i -> drawn(onset(i), onset(i) + 7 * hour) }

    @Test
    fun `each hour carries the share of nights asleep then`() {
        // Fourteen nights from 23:00 to 06:00 and fourteen from 01:00 to 08:00.
        val usual = assertNotNull(UsualHours.of(nights(28) { if (it % 2 == 0) at(18, "23:00") else at(19, "01:00") }))
        assertEquals(28, usual.nights)
        assertEquals(0.0, usual.at(10 * 60.0))
        assertEquals(0.5, usual.at(12 * 60.0))
        assertEquals(1.0, usual.at(15 * 60.0))
        assertEquals(0.5, usual.at(19 * 60.0))
        assertEquals(0.0, usual.at(21 * 60.0))
        assertEquals(0.0, usual.at(40 * 60.0), "outside the day it covers")
    }

    @Test
    fun `only the latest four weeks count and too few nights say nothing`() {
        val moved = nights(40) { if (it < 12) at(18, "19:00") else at(19, "00:00") }
        assertEquals(0.0, assertNotNull(UsualHours.of(moved)).at(8 * 60.0), "the first twelve nights are too old to count")
        assertNull(UsualHours.of(nights(13) { at(18, "23:00") }))
        assertNull(UsualHours.of(nights(13) { at(18, "23:00") } + List(10) { drawn(null, null) }), "nights without times are no evidence")
    }
}
