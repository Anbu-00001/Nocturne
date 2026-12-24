package io.github.anbu00001.nocturne.core.night

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SwarmTest {
    private fun offsets(vararg marks: Pair<Float, Int>) = Swarm.offsets(marks.map { Swarm.Mark(it.first, it.second) }, size = 10f, most = 12f)

    @Test
    fun `marks with room stay on their line`() = assertEquals(listOf(0f, 0f, 0f), offsets(0f to 1, 10f to 1, 25f to 1).map(::abs))

    @Test
    fun `marks of different lines do not push each other`() = assertEquals(listOf(0f, 0f), offsets(0f to 1, 0f to 2).map(::abs))

    @Test
    fun `three on one spot lie clear of each other`() {
        val three = offsets(5f to 1, 5f to 1, 5f to 1).sorted()
        assertTrue(three.zipWithNext().all { (a, b) -> b - a >= 10f }, three.toString())
        assertTrue(three.all { abs(it) <= 12f }, three.toString())
    }

    @Test
    fun `a crowd keeps to its line's half of the room`() {
        val marks = List(12) { Swarm.Mark(it % 3 * 2f, 1) }
        assertTrue(Swarm.offsets(marks, 10f, 12f).all { abs(it) <= 12f })
    }

    @Test
    fun `neighbours part by less than those on one spot`() {
        val (first, second) = offsets(0f to 1, 8f to 1)
        assertTrue(hypot(8f, second - first) >= 10f)
        assertTrue(abs(second - first) < 10f)
    }
}
