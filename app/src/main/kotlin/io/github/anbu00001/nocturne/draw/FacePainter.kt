package io.github.anbu00001.nocturne.draw

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor

/**
 * A day as a face: the mouth is how pleasant it was, the eyes how much energy it had, the brows and an unsteady mouth how
 * tense. Whole numbers are the answers; anything between is a face being dragged from one to the next. It draws the numbers
 * and names no emotion.
 */
object FacePainter {
    /** Eyes from closed to wide, by energy 1 to 5. */
    private val OPEN = floatArrayOf(0.12f, 0.4f, 0.7f, 1f, 1.25f)
    private const val SHUT = 0.3f
    private const val MOUTH_STEPS = 36

    /** Eyes of a face that is asked about its mouth alone. */
    const val PLAIN_ENERGY = 3.4f

    fun draw(
        canvas: Canvas,
        colors: Palette,
        x: Float,
        y: Float,
        radius: Float,
        pleasant: Float,
        energy: Float,
        tension: Float? = null,
        /** The moon's own colour on the sky; else the skin that goes with [pleasant]. */
        skin: Int = skinOf(colors, pleasant),
    ) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = skin }
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colors.faceInk
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(radius / 20, radius / 20)
        canvas.drawCircle(0f, 0f, 20f, fill)

        val open = between(OPEN, energy)
        fill.color = colors.faceInk
        ink.strokeWidth = 2.1f
        for (eye in floatArrayOf(-7f, 7f)) {
            if (open < SHUT) {
                canvas.drawPath(curve(eye - 3.4f, -3f, eye, -0.4f, eye + 3.4f, -3f), ink)
            } else {
                val wide = 2.1f + open * 0.4f
                val tall = 1 + 2.6f * open
                canvas.drawOval(eye - wide, -3.5f - tall, eye + wide, -3.5f + tall, fill)
            }
        }
        // Calm brows are high and round, tense ones straight and drawn up to the middle, as worry has them: drawn down they were
        // anger, and over a smile a grin. Without an answer there are none.
        if (tension != null) {
            val pull = (tension - 1) / 4
            ink.strokeWidth = 1.7f
            for (side in floatArrayOf(-1f, 1f)) {
                val outer = -10.6f + pull * 1.6f
                val inner = -11.2f - pull * 2.2f
                canvas.drawPath(curve(side * 10.4f, outer, side * 7.2f, (outer + inner) / 2 - (1 - pull) * 3.4f, side * 4f, inner), ink)
            }
        }
        ink.strokeWidth = 2.4f
        canvas.drawPath(mouth((pleasant - 3) / 2, if (tension == null) 0f else ((tension - 3) / 2).coerceIn(0f, 1f)), ink)
        canvas.restore()
    }

    /** Up or down with [smile], -1 to 1; from the middle of the scale on tension makes it flatter and unsteady. */
    private fun mouth(smile: Float, tremble: Float): Path {
        val bend = smile * (1 - 0.45f * tremble)
        val ends = 7 - bend * 2.2f
        val middle = 7 + bend * 9
        if (tremble == 0f) return curve(-7.5f, ends, 0f, middle, 7.5f, ends)
        return Path().apply {
            for (step in 0..MOUTH_STEPS) {
                val t = step / MOUTH_STEPS.toFloat()
                val y = ((1 - t) * (1 - t) + t * t) * ends + 2 * t * (1 - t) * middle - tremble * 1.2f * cos(6 * PI * t).toFloat()
                if (step == 0) moveTo(-7.5f, y) else lineTo(-7.5f + 15 * t, y)
            }
        }
    }

    fun skinOf(colors: Palette, pleasant: Float): Int {
        val at = (pleasant - 1).coerceIn(0f, 4f)
        val low = floor(at).toInt().coerceAtMost(3)
        return mixed(colors.faces[low], colors.faces[low + 1], at - low)
    }

    private fun curve(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float) = Path().apply {
        moveTo(x0, y0)
        quadTo(x1, y1, x2, y2)
    }

    private fun between(steps: FloatArray, value: Float): Float {
        val at = (value - 1).coerceIn(0f, (steps.size - 1).toFloat())
        val low = floor(at).toInt().coerceAtMost(steps.size - 2)
        return steps[low] + (at - low) * (steps[low + 1] - steps[low])
    }
}

internal fun mixed(from: Int, to: Int, by: Float): Int {
    fun channel(shift: Int) = ((from ushr shift and 0xFF) + ((to ushr shift and 0xFF) - (from ushr shift and 0xFF)) * by).toInt() shl shift
    return channel(24) or channel(16) or channel(8) or channel(0)
}
