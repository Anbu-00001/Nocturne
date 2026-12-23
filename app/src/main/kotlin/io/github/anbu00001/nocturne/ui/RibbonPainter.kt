package io.github.anbu00001.nocturne.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import io.github.anbu00001.nocturne.core.ribbon.RibbonShape
import kotlin.math.roundToInt

/** [mark] is the ground behind the ribbon, so a moment of phone use reads as a cut in it. */
data class RibbonColors(val track: Int, val sleep: Int, val mark: Int)

/**
 * The one drawing of a night, on a plain Android canvas so the app's screens and the widgets' bitmaps cannot drift apart.
 * Estimated edges fade, the wider the less sure; edges the user gave are crisp; phone use during the night is a dark nick.
 */
object RibbonPainter {

    fun draw(canvas: Canvas, area: RectF, shape: RibbonShape?, colors: RibbonColors, corner: Float, density: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = colors.track
        canvas.drawRoundRect(area, corner, corner, paint)
        if (shape == null) return
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(area, corner, corner, Path.Direction.CW) })
        val width = area.width()
        val start = area.left + shape.start * width
        val end = area.left + shape.end * width
        val half = shape.blur * width / 2
        if (half < 0.5f) {
            paint.color = colors.sleep
            canvas.drawRoundRect(RectF(start, area.top, end, area.bottom), corner, corner, paint)
        } else {
            val from = start - half
            val to = end + half
            val clear = colors.sleep and 0x00FFFFFF
            val ramp = (2 * half / (to - from)).coerceAtMost(0.5f)
            paint.shader = LinearGradient(
                from, 0f, to, 0f,
                intArrayOf(clear, colors.sleep, colors.sleep, clear),
                floatArrayOf(0f, ramp, 1 - ramp, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(from, area.top, to, area.bottom, paint)
            paint.shader = null
        }
        paint.color = colors.mark
        for (mark in shape.marks) {
            val left = area.left + mark.start * width
            val right = maxOf(area.left + mark.endInclusive * width, left + MARK_DP * density)
            canvas.drawRect(left, area.top, right, area.bottom, paint)
        }
        canvas.restore()
    }

    fun bitmap(widthDp: Float, heightDp: Float, cornerDp: Float, density: Float, shape: RibbonShape?, colors: RibbonColors): Bitmap {
        val width = (widthDp * density).roundToInt().coerceAtLeast(1)
        val height = (heightDp * density).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap), RectF(0f, 0f, width.toFloat(), height.toFloat()), shape, colors, cornerDp * density, density)
        return bitmap
    }

    private const val MARK_DP = 1.5f
}
