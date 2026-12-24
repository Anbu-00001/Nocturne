package io.github.anbu00001.nocturne.core.night

import kotlin.test.Test
import kotlin.test.assertEquals

class MomentTest {
    @Test
    fun `the day is about last night until the evening opens`() {
        for (answered in listOf(false, true)) for (said in listOf(false, true)) {
            assertEquals(Moment.NIGHT, Moment.at(windowOpen = false, tonightKnown = false, dayAnswered = answered, saidGoodNight = said))
            assertEquals(Moment.NIGHT, Moment.at(windowOpen = true, tonightKnown = true, dayAnswered = answered, saidGoodNight = said))
        }
    }

    @Test
    fun `the evening asks about the day, then says good night, then leaves the person alone`() {
        assertEquals(Moment.DAY, Moment.at(windowOpen = true, tonightKnown = false, dayAnswered = false, saidGoodNight = false))
        assertEquals(Moment.BED, Moment.at(windowOpen = true, tonightKnown = false, dayAnswered = true, saidGoodNight = false))
        assertEquals(Moment.ASLEEP, Moment.at(windowOpen = true, tonightKnown = false, dayAnswered = true, saidGoodNight = true))
        assertEquals(Moment.ASLEEP, Moment.at(windowOpen = true, tonightKnown = false, dayAnswered = false, saidGoodNight = true), "good night ends the evening, answered or not")
    }

    @Test
    fun `an unanswered night keeps its place for the first hour of the evening and no longer`() {
        fun at(open: Boolean, minutes: Int, said: Boolean = false) =
            Moment.at(windowOpen = true, tonightKnown = false, dayAnswered = false, saidGoodNight = said, nightOpen = open, openForMinutes = minutes)
        assertEquals(Moment.NIGHT, at(open = true, minutes = 0))
        assertEquals(Moment.NIGHT, at(open = true, minutes = Moment.NIGHT_LINGERS_MINUTES - 1))
        assertEquals(Moment.DAY, at(open = true, minutes = Moment.NIGHT_LINGERS_MINUTES))
        assertEquals(Moment.DAY, at(open = false, minutes = 0), "answered already: the evening has its place at once")
        assertEquals(Moment.ASLEEP, at(open = true, minutes = 0, said = true), "good night is the last word")
    }
}
