package io.github.anbu00001.nocturne.draw

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.NightAxis
import io.github.anbu00001.nocturne.core.night.UsualHours

/**
 * Nights side by side: each a column with the evening at the top, on one clock for all of them, so that columns stepping down
 * are nights getting later. The user's word is a filled column and an estimate a hollow one, the pair the arc's whole and
 * broken rings make for a single night.
 */
class ColumnPainter(
    private val colors: Palette,
    private val axis: NightAxis,
    private val top: Float,
    private val bottom: Float,
    private val density: Float,
    /** The page's colours of sleep; on the sky it is the arc's. */
    from: Int = colors.pillFrom,
    to: Int = colors.pillTo,
) {
    private val shade = LinearGradient(0f, y(EVENING_END), 0f, y(MORNING_END), from, to, Shader.TileMode.CLAMP)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = shade }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = shade
        style = Paint.Style.STROKE
    }

    fun y(minute: Double): Float = top + axis.fraction(minute) * (bottom - top)

    fun night(canvas: Canvas, centre: Float, width: Float, night: DrawnNight, strength: Float = 1f) {
        val span = night.span ?: return
        val from = y(span.start)
        val to = maxOf(y(span.endInclusive), from + width)
        val box = RectF(centre - width / 2, from, centre + width / 2, to)
        fill.alpha = (255 * strength * if (night.theirs) 1f else HOLLOW).toInt()
        canvas.drawRoundRect(box, width / 2, width / 2, fill)
        if (!night.theirs) {
            line.strokeWidth = minOf(1.75f * density, width / 4)
            line.alpha = (255 * strength).toInt()
            box.inset(line.strokeWidth / 2, line.strokeWidth / 2)
            canvas.drawRoundRect(box, box.width() / 2, box.width() / 2, line)
        }
    }

    /** A day in the record without a night. */
    fun nothing(canvas: Canvas, centre: Float) {
        canvas.drawCircle(centre, (top + bottom) / 2, 2.2f * density, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = faded(colors.soft, 0.85f) })
    }

    /** The usual hours as light behind the columns: the more nights asleep at an hour, the brighter. */
    fun glow(canvas: Canvas, left: Float, right: Float, usual: UsualHours, radius: Float) {
        val steps = (axis.to - axis.from) / UsualHours.STEP_MINUTES
        // Light has no steps: each quarter takes the two on either side of it along.
        fun around(step: Int) = (-2..2).sumOf { usual.at(maxOf(axis.from + (step + it + 0.5) * UsualHours.STEP_MINUTES, 0.0)) } / 5
        val shares = IntArray(steps + 1) { faded(colors.glow, (around(it) * GLOW).toFloat()) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { shader = LinearGradient(0f, top, 0f, bottom, shares, null, Shader.TileMode.CLAMP) }
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint)
    }

    companion object {
        /** What is left of the fill in a hollow mark: a tint, against which its own outline keeps 3 to 1. */
        const val HOLLOW = 0.15f
        private const val GLOW = 0.72
        private const val EVENING_END = 11 * 60.0
        private const val MORNING_END = 20 * 60.0
    }
}
