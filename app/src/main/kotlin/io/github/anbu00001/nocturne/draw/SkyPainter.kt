package io.github.anbu00001.nocturne.draw

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * The sky a night crosses, the hills under it and one house. Pixels in, pixels out, on a plain android.graphics canvas, so
 * a widget's bitmap and the app's screens are the same picture.
 *
 * The house is not only decoration: its window is lit until good night is said, and dark while a night is over.
 */
class SkyPainter(
    private val colors: Palette,
    private val width: Float,
    private val height: Float,
    /** Where the sky meets the land. */
    private val horizon: Float,
    private val density: Float,
    private val seed: Int = 23,
) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    /** The glow along the horizon: as high in a tall sky as in a low one, because what is written above it needs the night's own dark. */
    private val afterglow = minOf(horizon * 0.3f, 92 * density)

    // Dithered, because a long fade between two dark colours shows as stripes without it.
    private val air = Paint(Paint.DITHER_FLAG).apply {
        val above = 1 - afterglow / horizon
        shader = LinearGradient(0f, 0f, 0f, horizon, colors.sky, floatArrayOf(0f, above, above + (1 - above) * 0.74f, 1f), Shader.TileMode.CLAMP)
    }
    private val dawn = Paint(Paint.DITHER_FLAG).apply {
        // Flat on the land, in the corner where the sun of a night comes to stand, so that it lies behind nothing written.
        val reach = maxOf(width * 0.56f, 1f)
        shader = RadialGradient(0f, 0f, reach, faded(colors.dawn, 0.85f), faded(colors.dawn, 0f), Shader.TileMode.CLAMP)
            .apply { setLocalMatrix(Matrix().apply { setScale(1f, afterglow * 0.72f / reach); postTranslate(width, horizon + 6 * density) }) }
    }

    fun sky(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width, height, air)
        if (horizon <= height) canvas.drawRect(0f, 0f, width, horizon, dawn)
    }

    /** [count] stars over the whole width, less those that would stand on something: a place is [free] or stays dark. */
    fun stars(canvas: Canvas, count: Int = STARS, strength: Float = 1f, free: (x: Float, y: Float) -> Boolean = { _, _ -> true }) {
        val random = Random(seed)
        repeat(count) {
            val x = random.nextFloat() * width
            val y = 6 * density + random.nextFloat() * horizon * 0.6f
            val size = (0.6f + random.nextFloat() * 0.9f) * density
            fill.color = faded(colors.star, (0.25f + random.nextFloat() * 0.5f) * strength)
            if (free(x, y)) canvas.drawCircle(x, y, size, fill)
        }
    }

    /** [houseAt] as a share of the width, or null for none; [ground] is what lies under the picture, which the near hill runs into. */
    fun land(canvas: Canvas, houseAt: Float? = HOUSE_AT, lit: Boolean = true, ground: Int = colors.page) {
        val rise = minOf(width / 360f, density * 1.2f)
        val far = Path().apply {
            moveTo(0f, horizon + 6 * rise)
            cubicTo(width * 0.16f, horizon - 14 * rise, width * 0.34f, horizon - 10 * rise, width * 0.52f, horizon + 8 * rise)
            cubicTo(width * 0.70f, horizon + 26 * rise, width * 0.86f, horizon + 8 * rise, width, horizon - 8 * rise)
            lineTo(width, height)
            lineTo(0f, height)
            close()
        }
        fill.shader = LinearGradient(0f, horizon - 14 * rise, 0f, horizon + 40 * rise, colors.hillFrom, colors.hillTo, Shader.TileMode.CLAMP)
        fill.alpha = 255
        canvas.drawPath(far, fill)
        fill.shader = null
        if (houseAt != null) house(canvas, width * houseAt, horizon + 11 * rise, rise, lit)
        val near = Path().apply {
            moveTo(0f, horizon + 30 * rise)
            cubicTo(width * 0.22f, horizon + 8 * rise, width * 0.46f, horizon + 34 * rise, width * 0.68f, horizon + 24 * rise)
            cubicTo(width * 0.90f, horizon + 14 * rise, width * 0.90f, horizon + 12 * rise, width, horizon + 20 * rise)
            lineTo(width, height + 1)
            lineTo(0f, height + 1)
            close()
        }
        fill.color = ground
        canvas.drawPath(near, fill)
    }

    private fun house(canvas: Canvas, x: Float, y: Float, unit: Float, lit: Boolean) {
        fill.color = colors.house
        val walls = Path().apply {
            moveTo(-15f, 10f)
            lineTo(-15f, -9f)
            lineTo(0f, -21f)
            lineTo(15f, -9f)
            lineTo(15f, 10f)
            close()
        }
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(unit, unit)
        canvas.drawPath(walls, fill)
        canvas.drawRect(7f, -22f, 12f, -12f, fill)
        fill.color = if (lit) colors.window else colors.sky[1]
        canvas.drawRoundRect(RectF(-5f, -9f, 5f, 1f), 1.5f, 1.5f, fill)
        fill.color = colors.house
        canvas.drawRect(-0.7f, -9f, 0.7f, 1f, fill)
        canvas.drawRect(-5f, -4.7f, 5f, -3.3f, fill)
        canvas.restore()
    }

    companion object {
        const val STARS = 30
        const val HOUSE_AT = 0.845f

        /** The front hill reaches this far under the horizon, in units of a 360 wide picture. */
        const val LAND = 46f
    }
}

/** A moon and a sun, on discs and in rows of text. [size] is the radius of the disc they fill. */
object MoonSun {
    fun moon(canvas: Canvas, x: Float, y: Float, size: Float, color: Int) {
        val scale = size / 17f
        val crescent = Path().apply { addCircle(1.07f, -0.2f, 9.5f, Path.Direction.CW) }
        crescent.op(Path().apply { addCircle(5.8f, -1.95f, 8.05f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(scale, scale)
        canvas.rotate(-20f)
        canvas.drawPath(crescent, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        canvas.restore()
    }

    fun sun(canvas: Canvas, x: Float, y: Float, size: Float, color: Int) {
        val scale = size / 17f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = 2.2f * scale
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawCircle(x, y, 5f * scale, paint)
        repeat(8) { i ->
            val angle = i * PI / 4
            val dx = cos(angle).toFloat() * scale
            val dy = sin(angle).toFloat() * scale
            canvas.drawLine(x + 7.6f * dx, y + 7.6f * dy, x + 10.4f * dx, y + 10.4f * dy, paint)
        }
    }
}
