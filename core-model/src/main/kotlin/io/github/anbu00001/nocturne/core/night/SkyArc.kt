package io.github.anbu00001.nocturne.core.night

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A night as a path across the sky: evening on the left horizon, noon on the right, the hours of [axis] spread evenly over a
 * half circle. It is used for one night at a time, with its times written beside it: a daily pattern on a circle is read about
 * 40% slower than on a line (Waldner et al., IEEE TVCG 2020), so many nights together are drawn as straight columns.
 *
 * An hour is 25 dp long on the app's arc against 13 on the strip it replaces, which is what makes an end easy to drag.
 */
data class SkyArc(val axis: NightAxis, val cx: Float, val cy: Float, val radius: Float) {

    /** Degrees as android.graphics.Canvas counts them: 180 on the left horizon, 270 overhead, 360 on the right. */
    fun degrees(minute: Double): Float = 180f + axis.fraction(minute) * 180f

    fun x(minute: Double, at: Float = radius): Float = cx + at * cos(radians(minute)).toFloat()

    fun y(minute: Double, at: Float = radius): Float = cy + at * sin(radians(minute)).toFloat()

    /** The time a point stands for: any point on the ray from the centre; below the horizon, the end on that side. */
    fun minuteAt(x: Float, y: Float): Double {
        val degrees = atan2((y - cy).toDouble(), (x - cx).toDouble()) * 180 / PI
        return when {
            degrees <= 0 -> axis.minute(((degrees + 180) / 180).toFloat())
            degrees <= 90 -> axis.to.toDouble()
            else -> axis.from.toDouble()
        }
    }

    private fun radians(minute: Double): Double = degrees(minute) * PI / 180

    /**
     * How large words may be in the middle of the arc, at most [most], to keep off the sleep and off the moon and the sun at its
     * ends: after a long night these stand low, just where the words are widest. For each unit of size the words are [wide]
     * across and [tall] high, and their foot stands [foot] above the arc's middle. The sleep reaches [band] inwards from the
     * arc's own line, and [loose] minutes past both ends where it fades out; the moon and the sun reach [disc] all round.
     */
    fun largest(most: Float, wide: Float, tall: Float, foot: Float, onset: Double, wake: Double, band: Float, disc: Float, loose: Double = 0.0): Float {
        fun touches(size: Float): Boolean {
            val half = wide * size / 2
            val top = foot + tall * size
            fun near(minute: Double): Boolean {
                val height = cy - y(minute)
                return hypot(maxOf(abs(x(minute) - cx) - half, 0f), maxOf(foot - height, height - top, 0f)) < disc
            }
            val under = hypot(half, top) > radius - band && listOf(cx - half, cx + half).any { minuteAt(it, cy - top) in onset - loose..wake + loose }
            return under || near(onset) || near(wake)
        }
        val least = most / 3
        return generateSequence(most) { it - most / 60 }.takeWhile { it > least }.firstOrNull { !touches(it) } ?: least
    }
}
