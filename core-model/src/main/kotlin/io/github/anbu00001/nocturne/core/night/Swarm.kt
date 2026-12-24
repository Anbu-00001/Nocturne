package io.github.anbu00001.nocturne.core.night

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Marks of one size that belong on a line, moved off it only as far as it takes not to lie on each other. Ten days on one
 * spot must look like ten days, and which line each belongs to must still be seen, so none goes further than halfway.
 */
object Swarm {
    private const val STEPS = 8

    /** For each of [marks], how far it stands off its line: up is negative. [size] across, [most] to either side. */
    fun offsets(marks: List<Mark>, size: Float, most: Float): List<Float> {
        val placed = ArrayList<Pair<Mark, Float>>()
        val found = FloatArray(marks.size)
        for (i in marks.indices.sortedBy { marks[it].x }) {
            val mark = marks[i]
            val rivals = placed.filter { it.first.line == mark.line && abs(it.first.x - mark.x) < size }
            fun room(offset: Float) = rivals.minOfOrNull { (other, at) -> hypot(other.x - mark.x, at - offset) } ?: Float.MAX_VALUE
            // Nearest the line first; where nothing is free, wherever there is most room.
            val ways = (0..STEPS).flatMap { step -> (most * step / STEPS).let { listOf(-it, it) } }
            val offset = ways.firstOrNull { room(it) >= size } ?: ways.maxBy(::room)
            found[i] = offset
            placed += mark to offset
        }
        return found.toList()
    }

    data class Mark(val x: Float, val line: Int)
}
