package io.github.anbu00001.nocturne.core.sleep

import java.time.LocalDate
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Saying good night is evidence about the onset, weighed with the phone's own (SleepConfig.goodNightSdMin). */
class GoodNightTest {
    private val inference = SleepInference()

    /** Quiet from 22:30, twenty minutes on the phone at 01:00, then quiet until eight: two readings of one night. */
    private val unclear = busy(ist("2026-12-05", "20:00"), ist("2026-12-05", "22:30")) +
        busy(ist("2026-12-06", "01:00"), ist("2026-12-06", "01:10"), everyMinutes = 5) +
        busy(ist("2026-12-06", "08:00"), ist("2026-12-06", "12:00"))

    private fun onset(sessions: List<NightSession>, goodNight: Long?): SleepEstimate =
        assertNotNull(inference.infer(night("2026-12-05", sessions).copy(goodNightTs = goodNight), prior = null))

    private fun assertNear(expected: Long, actual: Long) = assertTrue(abs(expected - actual) <= 15 * 60_000L, "${(actual - expected) / 60_000} minutes off")

    @Test
    fun `it settles which of two quiet stretches was the sleep`() {
        assertNear(ist("2026-12-05", "22:32"), onset(unclear, ist("2026-12-05", "22:31")).onsetTs)
        assertNear(ist("2026-12-06", "01:11"), onset(unclear, ist("2026-12-06", "01:12")).onsetTs)
    }

    @Test
    fun `it makes the reading it agrees with surer`() {
        val without = onset(unclear, null)
        val with = onset(unclear, without.onsetTs)
        assertEquals(without.onsetTs, with.onsetTs)
        assertTrue(with.confidence > without.confidence, "${with.confidence} against ${without.confidence}")
    }

    private val evening = busy(ist("2026-12-05", "20:00"), ist("2026-12-05", "23:00"))
    private val morning = busy(ist("2026-12-06", "09:00"), ist("2026-12-06", "13:00"))

    /** One session, however long: scrolling in bed is not picked up and put down every few minutes. */
    private fun scrolling(from: String, minutes: Long, day: String = "2026-12-05") = listOf(session(ist(day, from), minutes * 60))

    @Test
    fun `phone use after it still counts against it, in many sessions or in one`() {
        val said = ist("2026-12-05", "23:00")
        val inMany = busy(ist("2026-12-05", "20:00"), ist("2026-12-06", "00:30")) + morning
        assertNear(ist("2026-12-06", "00:31"), onset(inMany, said).onsetTs)
        for (minutes in listOf(30L, 60L, 90L, 120L, 180L)) {
            assertNear(ist("2026-12-05", "23:10") + minutes * 60_000, onset(evening + scrolling("23:10", minutes) + morning, said).onsetTs)
        }
        val inTwo = evening + scrolling("23:10", 60) + scrolling("00:20", 110, "2026-12-06") + morning
        assertNear(ist("2026-12-06", "02:10"), onset(inTwo, said).onsetTs)
        val afterLyingAwake = evening + scrolling("23:45", 75) + morning
        assertNear(ist("2026-12-06", "01:00"), onset(afterLyingAwake, said).onsetTs)
    }

    @Test
    fun `a laptop used after it counts against it too`() {
        val laptop = listOf(ist("2026-12-05", "23:20")..ist("2026-12-06", "01:30"))
        val night = night("2026-12-05", evening + morning).copy(laptop = laptop, goodNightTs = ist("2026-12-05", "23:00"))
        assertNear(ist("2026-12-06", "01:30"), assertNotNull(inference.infer(night, prior = null)).onsetTs)
    }

    @Test
    fun `a glance after it, or an hour awake much later, leaves it standing`() {
        val said = ist("2026-12-05", "23:01")
        val glance = evening + session(ist("2026-12-05", "23:50"), 12, unlocked = false) + morning
        assertNear(said, onset(glance, said).onsetTs)
        val wokeInTheNight = evening + scrolling("03:00", 20, "2026-12-06") + morning
        assertNear(said, onset(wokeInTheNight, said).onsetTs)
    }

    /** Each look begins within an hour of the one before, so without an end to it the moment would walk on until the morning. */
    @Test
    fun `looks all through the night do not carry it into the morning`() {
        val said = ist("2026-12-05", "23:01")
        val looks = (1..6).map { session(ist("2026-12-05", "23:00") + it * 58 * 60_000L, 90) }
        assertEquals(ist("2026-12-06", "04:48"), looks.last().startTs)
        val after = (onset(evening + looks + morning, said).onsetTs - said) / 60_000
        assertTrue(after in 0..180, "asleep only $after minutes after it")
    }

    @Test
    fun `one said by mistake after the sleep does not move it`() {
        val slept = evening + busy(ist("2026-12-06", "06:30"), ist("2026-12-06", "09:00")) + busy(ist("2026-12-06", "11:40"), ist("2026-12-06", "13:00"))
        val without = onset(slept, null)
        assertNear(ist("2026-12-05", "23:01"), without.onsetTs)
        val with = onset(slept, ist("2026-12-06", "06:31"))
        assertEquals(without.onsetTs to without.wakeTs, with.onsetTs to with.wakeTs)
    }

    @Test
    fun `one from outside the night changes nothing`() {
        assertEquals(onset(unclear, null), onset(unclear, ist("2026-12-05", "15:00")))
        assertEquals(onset(unclear, null), onset(unclear, ist("2026-12-06", "18:00")))
    }

    @Test
    fun `each good night reaches its own night`() {
        val said = mapOf(LocalDate.parse("2026-12-05") to ist("2026-12-05", "22:31"))
        val sessions = (unclear + session(ist("2026-12-07", "00:10"), 60)).map { OffsetSession(it, IST) }
        val inputs = SleepNights.inputs(sessions, goodNights = said)
        assertEquals(listOf(ist("2026-12-05", "22:31"), null), inputs.map { it.goodNightTs })
    }
}
