package io.github.anbu00001.nocturne.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RestoredNightsTest {
    // 2026-09-05T23:10+05:30, seven hours of sleep.
    private val onset = 1_788_630_000_000L
    private val good = "2026-09-05,$onset,${onset + 7 * 3_600_000},0.412,INFERRED,330"

    private fun parse(vararg lines: String) = RestoredNights.parse(sequenceOf(RestoredNights.HEADER, *lines))

    @Test
    fun readsWhatTheLaptopWrites() {
        assertEquals(listOf(RestoredNightEntity("2026-09-05", onset, onset + 7 * 3_600_000, 0.412, false, 330)), parse(good, ""))
        assertTrue(parse(good.replace("INFERRED", "USER_REPORTED")).single().userReported)
    }

    @Test
    fun oneBadLineRefusesTheWholeFile() {
        val bad = listOf(
            good.replace("0.412", "1.2"),
            good.replace("INFERRED", "GUESSED"),
            good.replace("2026-09-05", "2026-09-15"),
            "2026-09-05,$onset,$onset,0.4,INFERRED,330",
            "2026-09-05,$onset",
        )
        for (line in bad) assertThrows(line, IllegalArgumentException::class.java) { parse(good.replace("2026-09-05", "2026-09-05"), line) }
        assertThrows(IllegalArgumentException::class.java) { parse(good, good) }
        assertThrows(IllegalArgumentException::class.java) { parse() }
        assertThrows(IllegalArgumentException::class.java) { RestoredNights.parse(sequenceOf(good)) }
    }
}
