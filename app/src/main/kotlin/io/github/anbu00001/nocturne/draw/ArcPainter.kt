package io.github.anbu00001.nocturne.draw

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import io.github.anbu00001.nocturne.core.night.NightAxis
import io.github.anbu00001.nocturne.core.night.SkyArc
import kotlin.math.PI
import kotlin.math.hypot

/**
 * One night on its arc: asleep where the moon stands, awake where the sun does.
 *
 * An estimate and the user's word must not look alike. An estimate has broken rings, and its band fades out past both ends,
 * over a longer stretch the less sure they are. The user's word has whole rings and a band that is full to both. [settled]
 * slides from one to the other, which is what a tap on Yes looks like.
 */
class ArcPainter(
    private val colors: Palette,
    private val arc: SkyArc,
    private val band: Float,
    private val disc: Float,
    private val density: Float,
    typeface: Typeface? = null,
) {
    private val oval = RectF(arc.cx - arc.radius, arc.cy - arc.radius, arc.cx + arc.radius, arc.cy + arc.radius)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = band
    }
    private val sleep = Paint(stroke).apply { strokeCap = Paint.Cap.BUTT }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val discs = DiscPainter(colors, disc, density)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        this.typeface = typeface
        color = colors.onSkySoft
    }

    /**
     * The empty path with a dot at each hour, and [labels] (clock hours) written inside it, except where a disc at one of [ends]
     * would lie on them or where they would read as part of the words in [taken].
     */
    fun track(canvas: Canvas, labels: Set<Int> = emptySet(), textSize: Float = 0f, ends: List<Double> = emptyList(), taken: RectF? = null) {
        stroke.shader = null
        stroke.color = colors.track
        canvas.drawArc(oval, 180f, 180f, false, stroke)
        fill.color = faded(colors.onSky, 0.5f)
        for (minute in arc.axis.from..arc.axis.to step 60) {
            val hour = NightAxis.hourOf(minute)
            val at = minute.toDouble()
            if (hour in labels) {
                text.textSize = textSize
                val inside = arc.radius - band / 2 - textSize * 1.15f
                val x = arc.x(at, inside)
                val y = arc.y(at, inside)
                // One width for all of them, so that the two at either side of the words stay or go together.
                val wide = text.measureText("00") / 2 + APART_DP * density
                val apart = taken == null || x + wide < taken.left || x - wide > taken.right || y + textSize / 2 < taken.top || y - textSize / 2 > taken.bottom
                if (apart && ends.none { hypot(arc.x(it) - x, arc.y(it) - y) < disc + textSize * 0.65f }) canvas.drawText("%02d".format(hour), x, y + textSize * 0.36f, text)
            }
            if (minute != arc.axis.from && minute != arc.axis.to) canvas.drawCircle(arc.x(at), arc.y(at), minOf(1.4f * density, band / 6), fill)
        }
    }

    /** [use]: phone use inside the sleep, in minutes after noon. */
    fun night(canvas: Canvas, onset: Double, wake: Double, loose: Double, settled: Float, use: List<Double> = emptyList(), strength: Float = 1f) {
        val off = loose * (1 - settled)
        val from = arc.degrees(onset - off * FADED)
        sleep.shader = shade(onset, wake, off)
        sleep.alpha = (255 * strength).toInt()
        canvas.drawArc(oval, from, arc.degrees(wake + off * FADED) - from, false, sleep)
        fill.color = faded(colors.sky[0], 0.85f * strength)
        // Clear of the discs at both ends, which would cover them.
        val covered = (disc * 1.1f + band * USE_DOT) / (PI * arc.radius) * (arc.axis.to - arc.axis.from)
        for (at in use) if (at in onset + covered..wake - covered) canvas.drawCircle(arc.x(at), arc.y(at), band * USE_DOT, fill)
    }

    fun moon(canvas: Canvas, minute: Double, settled: Float, grown: Float = 1f) = discs.moon(canvas, arc.x(minute), arc.y(minute), settled, grown)

    fun sun(canvas: Canvas, minute: Double, settled: Float, grown: Float = 1f) = discs.sun(canvas, arc.x(minute), arc.y(minute), settled, grown)

    /** Along the arc from the evening's colour to the morning's; [off] minutes inside either end it begins to give way, and is half gone at the end itself. */
    private fun shade(onset: Double, wake: Double, off: Double): Shader {
        val inside = minOf(off, (wake - onset) / 2)
        val stops = ArrayList<Pair<Double, Float>>()
        if (off > 0) for ((away, left) in FADING) stops += onset - off * away to left
        for (step in 0..EVEN) stops += onset + inside + (wake - onset - 2 * inside) * step / EVEN to 1f
        if (off > 0) for ((away, left) in FADING.reversed()) stops += wake + off * away to left
        val shades = IntArray(stops.size) { i ->
            val (minute, left) = stops[i]
            // The colour goes by how far across the sky a point stands, as the light does.
            faded(mixed(colors.bandFrom, colors.bandTo, (((arc.x(minute) - arc.cx) / arc.radius + 0.75f) / 1.6f).coerceIn(0f, 1f)), left)
        }
        return SweepGradient(arc.cx, arc.cy, shades, FloatArray(stops.size) { arc.degrees(stops[it].first) / 360 })
    }

    companion object {
        /** How far past an end the band has gone altogether, in its loose minutes; and on the way there, how much of it is left. */
        const val FADED = 1.6
        private val FADING = listOf(FADED to 0f, 1.0 to 0.2f, 0.0 to 0.62f)
        private const val EVEN = 6

        private const val USE_DOT = 0.15f

        /** Between an hour written inside the arc and the words beside it. */
        private const val APART_DP = 8f
    }
}

/** The two ends of a night: a moon where it began and a sun where it ended, ringed whole for the user's word and broken for an estimate. */
class DiscPainter(private val colors: Palette, private val radius: Float, density: Float) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = maxOf(radius * 2 / 17, density * 1.4f)
    }

    fun moon(canvas: Canvas, x: Float, y: Float, settled: Float, grown: Float = 1f) = disc(canvas, x, y, settled, grown, colors.moon, MoonSun::moon)

    fun sun(canvas: Canvas, x: Float, y: Float, settled: Float, grown: Float = 1f) = disc(canvas, x, y, settled, grown, colors.sun, MoonSun::sun)

    private fun disc(canvas: Canvas, x: Float, y: Float, settled: Float, grown: Float, color: Int, body: (Canvas, Float, Float, Float, Int) -> Unit) {
        val r = radius * grown
        fill.color = colors.sky[0]
        canvas.drawCircle(x, y, r, fill)
        ring(canvas, x, y, settled, color, r)
        body(canvas, x, y, r, color)
    }

    /** The ring alone, round something else. */
    fun ring(canvas: Canvas, x: Float, y: Float, settled: Float, color: Int = colors.moon, r: Float = radius) {
        val inner = r - ring.strokeWidth * 0.6f
        ring.pathEffect = null
        ring.color = faded(color, settled)
        if (settled > 0f) canvas.drawCircle(x, y, inner, ring)
        if (settled < 1f) {
            // Sixteen dashes and as many gaps, whatever the size.
            val dash = (2 * PI * inner / 32).toFloat()
            ring.pathEffect = DashPathEffect(floatArrayOf(dash, dash), 0f)
            ring.color = faded(color, 1 - settled)
            canvas.drawCircle(x, y, inner, ring)
        }
    }
}
