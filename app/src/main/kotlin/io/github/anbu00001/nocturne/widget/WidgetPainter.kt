package io.github.anbu00001.nocturne.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.NightAxis
import io.github.anbu00001.nocturne.core.night.SkyArc
import io.github.anbu00001.nocturne.draw.ArcPainter
import io.github.anbu00001.nocturne.draw.ColumnPainter
import io.github.anbu00001.nocturne.draw.DiscPainter
import io.github.anbu00001.nocturne.draw.FacePainter
import io.github.anbu00001.nocturne.draw.MoonSun
import io.github.anbu00001.nocturne.draw.Palette
import io.github.anbu00001.nocturne.draw.SkyPainter
import io.github.anbu00001.nocturne.draw.faded
import io.github.anbu00001.nocturne.draw.mixed
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import io.github.anbu00001.nocturne.ui.ArcNight
import io.github.anbu00001.nocturne.ui.Fonts
import io.github.anbu00001.nocturne.ui.clockText
import io.github.anbu00001.nocturne.ui.dayLetter
import io.github.anbu00001.nocturne.ui.lengthText
import io.github.anbu00001.nocturne.ui.minuteText
import io.github.anbu00001.nocturne.ui.rangeText
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Where a picture can be pressed. The layouts hold the same places by weight, so that both agree at every size. */
internal enum class Places(val layout: Int) {
    NONE(R.layout.widget_plain),

    /** Under each other at the right, below a line of text. */
    SIDE(R.layout.widget_side),

    /** Beside each other at the right end of a row. */
    END(R.layout.widget_end),

    /** Beside each other along the bottom. */
    FOOT(R.layout.widget_foot),

    /** Two halves under a line of text, and the same two above each other. */
    HALVES(R.layout.widget_halves),
    STACK(R.layout.widget_stack),

    /** Five columns the whole height. */
    FACES(R.layout.widget_faces),
    ;

    /** [count] places on a picture of [w] by [h] dp, in the order of the layout's views. */
    fun of(count: Int, w: Float, h: Float): List<RectF> = List(count) { i ->
        when (this) {
            NONE -> RectF(0f, 0f, w, h)
            SIDE -> (h - SIDE_TOP - SIDE_FOOT).let { RectF(w - SIDE_WIDTH, SIDE_TOP + i * it / count, w, SIDE_TOP + (i + 1) * it / count) }
            END -> (w - END_PAD - (count - 1 - i) * END_WIDTH).let { RectF(it - END_WIDTH, 0f, it, h) }
            FOOT -> RectF(i * w / count, h - FOOT_HEIGHT, (i + 1) * w / count, h)
            HALVES -> RectF(i * w / count, TITLE, (i + 1) * w / count, h)
            STACK -> (h - TITLE).let { RectF(0f, TITLE + i * it / count, w, TITLE + (i + 1) * it / count) }
            FACES -> RectF(i * w / count, 0f, (i + 1) * w / count, h)
        }
    }

    companion object {
        // The same figures stand in the layouts; WidgetsTest inflates each and holds the two to each other.
        const val SIDE_WIDTH = 132f
        const val SIDE_TOP = 48f
        const val SIDE_FOOT = 8f
        const val END_WIDTH = 54f
        const val END_PAD = 9f
        const val FOOT_HEIGHT = 64f
        const val TITLE = 36f
    }
}

/** How a widget of a given size is laid out. Sizes come from the launcher, so nothing may depend on one grid. */
internal enum class Shape(
    /** Where its one or two buttons are. */
    val places: Places,
) {
    /** No room for a button beside the picture: all of it is one. */
    SMALL(Places.NONE),
    ROW(Places.END),
    SQUARE(Places.FOOT),
    WIDE(Places.SIDE),

    /** As in the app: the sky, and under it the page with the words and the buttons. */
    TALL(Places.FOOT);

    companion object {
        /** What a finger needs. */
        const val FINGER = 48f

        /** From here on a line of text, an arc and two buttons stand beside each other. */
        const val WIDE_WIDTH = 230f

        /** Two buttons under each other at the right are 48 dp high from here on. */
        private const val WIDE_HEIGHT = 152f
        private const val SQUARE_HEIGHT = 128f
        private const val TALL_HEIGHT = 220f

        fun of(w: Float, h: Float): Shape = when {
            h < FINGER || w < WIDE_WIDTH && h < SQUARE_HEIGHT -> SMALL
            h >= TALL_HEIGHT -> TALL
            w < WIDE_WIDTH -> SQUARE
            h >= WIDE_HEIGHT -> WIDE
            else -> ROW
        }
    }
}

/**
 * Every widget as one picture: the app's own sky, arc, faces and columns, with the words in the app's own letters, which a
 * home screen cannot load. One unit here is one dp.
 */
internal class WidgetPainter(private val context: Context, private val p: Palette, private val fonts: Fonts, private val corner: Float) {
    /** Letters follow the phone's text size as far as a picture of fixed size can. */
    private val grown = context.resources.configuration.fontScale.coerceIn(1f, 1.2f)

    /** What stands on the sky so far; the stars come last and keep off all of it. */
    private val taken = ArrayList<(Float, Float) -> Boolean>()

    /** [draw] in dp on a bitmap of [w] by [h] dp at [density], with the corners of a widget. */
    fun picture(w: Float, h: Float, density: Float, draw: Canvas.() -> Unit): Bitmap {
        val bitmap = Bitmap.createBitmap((w * density).roundToInt().coerceAtLeast(1), (h * density).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(density, density)
        canvas.draw()
        // Rounded by rubbing out what lies outside and not by clipping, which would leave jagged edges.
        val outside = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(-1f, -1f, w + 1, h + 1, Path.Direction.CW)
            addRoundRect(RectF(0f, 0f, w, h), corner, corner, Path.Direction.CW)
        }
        canvas.drawPath(outside, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
        return bitmap
    }

    // The night.

    fun night(canvas: Canvas, w: Float, h: Float, state: WidgetState, shape: Shape, places: Places, presses: List<Press>) = with(canvas) {
        val drawn = state.night?.drawn ?: return@with empty(w, h)
        val spots = places.of(presses.size, w, h)
        val name = state.olderNight
        // A tick and a pencil alone would not say that anything is asked.
        fun asked(text: String) = if (Press.YES in presses && text.isNotEmpty()) Brief.Night.asked(text) else text
        // Asked about are the times, or that there was no sleep.
        val said = if (drawn.span != null) asked(rangeText(drawn)) else if (Press.YES in presses) Brief.Night.asked(Brief.Night.NO_SLEEP) else lengthText(drawn)
        when (shape) {
            Shape.TALL -> tallNight(w, h, state, drawn, spots, presses, said)
            Shape.WIDE -> scene(w, h, h - 30) {
                val cx = (w - Places.SIDE_WIDTH) / 2 + 8
                val head = if (name == null) 24 else 47
                val line = if (name == null) 33f else 28f
                fun radius(cy: Float) = minOf(cx - 26, cy - head, 128f)
                // Where the arc is too small to hold them they stand below it.
                val inside = fitsIn(radius(h - 54), 17f, drawn, 14f)
                val cy = if (inside) h - 54 else h - 72
                arc(drawn, cx, cy, radius(cy), band = 17f, disc = 13f, big = if (inside || drawn.span != null) 32f else 0f, small = if (inside) 14f else 0f)
                if (!inside) words(rangeText(drawn).ifEmpty { lengthText(drawn) }, cx, cy + 25, 14f, p.onSky, room = 2 * cx - 16)
                if (name != null) words(name, cx, line, 14f, p.onSky, room = 2 * cx - 16)
                val middle = w - Places.SIDE_WIDTH / 2 - 2
                when {
                    Press.YES in presses -> words(Brief.Night.ASK, middle, line, 15f, p.onSky, room = Places.SIDE_WIDTH - 14)
                    Press.UNDO in presses -> told(R.drawable.ic_check, Brief.Night.SAVED, middle, h * 0.3f, 16f)
                    // Short of the horizon, where the morning's light would swallow the bright ends.
                    else -> week(state, w - Places.SIDE_WIDTH + 6, w - 14, 36f, h - 54)
                }
                for ((press, spot) in presses.zip(spots)) pill(spot, press, w)
            }
            Shape.SQUARE -> scene(w, h, h - 26) {
                if (presses.isEmpty()) {
                    val cy = h * 0.62f + if (name == null) 0 else 8
                    arc(drawn, w / 2, cy, minOf(w / 2 - 21, cy - if (name == null) 20 else 38, 110f), band = 13f, disc = 10f, big = 25f, small = 12.5f)
                    if (name != null) words(name, w / 2, 25f, 14f, p.onSky, room = w - 28)
                } else {
                    // Below the arc they stay large.
                    val foot = h - Places.FOOT_HEIGHT
                    val cy = foot - 24
                    arc(drawn, w / 2, cy, minOf(w / 2 - 21, cy - 18, 110f), band = 13f, disc = 10f, big = if (drawn.span != null) 24f else 0f, small = 0f)
                    words(said, w / 2, foot - 1, 14f, p.onSky, room = w - 20)
                }
                for ((press, spot) in presses.zip(spots)) round(spot, press)
            }
            Shape.ROW -> scene(w, h, h + 10) {
                // Once it is answered the days before stand where the buttons were.
                val days = presses.isEmpty() && w >= 300 && h >= 84
                val free = spots.firstOrNull()?.left ?: if (days) w - 14 - WEEK else w - 8
                val radius = minOf(h - 38, 46f, (free - 45 - 90) / 2)
                // Too narrow for arc and words beside each other, but high enough for the one round the other.
                val round = radius < 20 && h >= 100 && free >= 100
                // Without an arc the moon alone says whether this is an estimate, unless the words ask.
                val moon = if (radius >= 20 || round || Press.YES in presses) 0f else minOf(h * 0.3f, 15f)
                val left = if (radius >= 20) 2 * radius + 39 else if (moon > 0) 2 * moon + 24 else 18f
                if (radius >= 20) arc(drawn, radius + 22, h / 2 + radius / 2 + 2, radius, band = 11f, disc = 9f, big = 0f, small = 0f)
                if (moon > 0) ringed(moon + 15, h / 2, moon, drawn)
                val room = free - left - 6
                val under = name ?: if (drawn.span != null) said else ""
                if (round) small(free, h, drawn, under)
                else if (under.isEmpty()) words(if (Press.YES in presses) said else lengthIn(drawn, room), left, h / 2 + 7, 19f, p.onSky, fonts.bold, Paint.Align.LEFT, room)
                else {
                    words(lengthIn(drawn, room), left, h / 2 - 1, 22f, p.onSky, fonts.bold, Paint.Align.LEFT, room)
                    words(under, left, h / 2 + 18, 13f, p.onSkySoft, fonts.regular, Paint.Align.LEFT, room)
                }
                if (days) week(state, free, w - 14, 30f, h - 14)
                for ((press, spot) in presses.zip(spots)) round(spot, press)
            }
            Shape.SMALL -> scene(w, h, h + 10) { small(w, h, drawn, name ?: rangeText(drawn), named = name != null) }
        }
    }

    private fun Canvas.empty(w: Float, h: Float) {
        val low = h < SMALL_LAND
        scene(w, h, if (low) h + 10 else horizonOver(w, h, 10f), house = 0.8f) {
            words(Brief.Night.EMPTY, w / 2, if (low) h / 2 + 6 else h * 0.42f, 19f, p.onSky, room = w - 24)
        }
    }

    private fun Canvas.tallNight(w: Float, h: Float, state: WidgetState, night: DrawnNight, spots: List<RectF>, presses: List<Press>, said: String) {
        val under = if (presses.isEmpty()) h * 0.42f else Places.FOOT_HEIGHT + LINE
        val horizon = horizonOver(w, h, under)
        scene(w, h, horizon) {
            val thin = w < Shape.WIDE_WIDTH
            val disc = if (thin) 10f else 13f
            val lowest = horizon - 24
            val name = state.olderNight
            val head = disc + if (name == null) 10 else 32
            val radius = minOf(w / 2 - disc - 11, lowest - head, 150f)
            // Where the sky is higher than the arc needs, the arc stands in the middle of it.
            val cy = lowest - (lowest - radius - head) / 2
            if (name != null) words(name, w / 2, cy - radius - disc - 9, 15f, p.onSky, room = w - 28)
            val band = if (thin) 13f else 17f
            val small = (radius * 0.155f).coerceIn(12.5f, 17f)
            arc(night, w / 2, cy, radius, band, disc, big = radius * 0.36f, small)
            val line = h - Places.FOOT_HEIGHT - 8
            when {
                // Times that found no room in the arc are asked about by themselves.
                Press.YES in presses -> words(if (night.span == null || fitsIn(radius, band, night, small)) Brief.Night.ASK else said, w / 2, line, 17f, p.ink, room = w - 24)
                Press.UNDO in presses -> told(R.drawable.ic_check, Brief.Night.SAVED, w / 2, line, 17f, p.ink, p.accent)
                else -> week(state, 14f, w - 14, h - under + 8, h - 28, onPage = true)
            }
            for ((press, spot) in presses.zip(spots)) pill(spot, press, w, onPage = true)
        }
    }

    /** Hardly room for more than how long, and none for a button; [range] is the night's times, or its name where that is [named]. */
    private fun Canvas.small(w: Float, h: Float, night: DrawnNight, range: String, named: Boolean = false) {
        val radius = minOf(w / 2 - 14, h - 26, 64f)
        val below = h - radius - 26 >= 24 && range.isNotEmpty()
        when {
            radius >= 32 && (below || !named) -> {
                val cy = if (below) radius + 13 + (h - radius - 50) / 3 else minOf(h - 13, h / 2 + radius * 0.6f)
                arc(night, w / 2, cy, radius, band = 10f, disc = 8.5f, big = minOf(24f, radius * 0.42f), small = if (below) 0f else 13f)
                if (below) words(range, w / 2, cy + 28, 13f, p.onSkySoft, fonts.regular, room = w - 16)
            }
            range.isNotEmpty() && w >= Shape.WIDE_WIDTH -> {
                val moon = minOf(h * 0.32f, 15f)
                val left = 2 * moon + 22
                ringed(moon + 14, h / 2, moon, night)
                words(lengthIn(night, w / 2 - left), left, h / 2 + 6.5f, 19f, p.onSky, fonts.bold, Paint.Align.LEFT, w / 2 - left)
                words(range, w - 16, h / 2 + 5, 14f, p.onSkySoft, fonts.regular, Paint.Align.RIGHT, w / 2 - 20)
            }
            range.isNotEmpty() && h >= TWO_LINES && w >= 90 -> {
                counted(night, w / 2, h / 2 - 1, 19f, room = w - 16)
                words(range, w / 2, h / 2 + 16, 13f, p.onSkySoft, fonts.regular, room = w - 16)
            }
            // The name of an older night alone: no figure, and nothing to be sure of.
            named -> told(R.drawable.ic_moon, range, w / 2, h / 2 + 6, 17f, icon = p.moon, room = w - 16)
            else -> counted(night, w / 2, h / 2 + 6, 17f, room = w - 16)
        }
    }

    /** How long, with the night's moon before it, both round [x]: where no arc fits, its ring tells an estimate from the user's word. */
    private fun Canvas.counted(night: DrawnNight, x: Float, y: Float, size: Float, room: Float) {
        val text = lengthIn(night, room - size * 1.5f)
        val whole = wide(text, size, fonts.bold) + size * 1.5f
        val shown = size * minOf(1f, room / whole)
        val from = x - minOf(whole, room) / 2
        ringed(from + shown * 0.6f, y - shown * 0.36f, shown * 0.6f, night)
        words(text, from + shown * 1.5f, y, shown, p.onSky, fonts.bold, Paint.Align.LEFT)
    }

    /** Whether an arc of [radius] has room for the night's times in letters of [small], or for the words that there was no sleep. */
    private fun fitsIn(radius: Float, band: Float, night: DrawnNight, small: Float) =
        2 * (radius - band / 2 - 5) >= if (night.span == null) wide(lengthText(night), small, fonts.bold) else wide(rangeText(night), small) * 0.86f

    /** How long, or that no sleep was found: in short, and as the question it is, where the whole of that would come out small. */
    private fun lengthIn(night: DrawnNight, room: Float): String {
        val whole = lengthText(night)
        return if (night.span != null || night.theirs || wide(whole, 14f, fonts.bold) <= room) whole else Brief.Night.asked(Brief.Night.NO_SLEEP)
    }

    /** The arc with the length and the times inside it, when [big] and [small] say how large. */
    private fun Canvas.arc(
        night: DrawnNight, cx: Float, cy: Float, radius: Float, band: Float, disc: Float, big: Float, small: Float,
        axis: NightAxis = NightAxis.of(listOf(night)), shown: ArcNight? = ArcNight.of(night),
    ) {
        val sky = SkyArc(axis, cx, cy, radius)
        val painter = ArcPainter(p, sky, band, disc, 1f, fonts.regular)
        painter.track(this)
        shown?.let {
            painter.night(this, it.onset, it.wake, it.loose, it.settled, it.use)
            painter.moon(this, it.onset, it.settled)
            painter.sun(this, it.wake, it.settled)
        }
        taken += { x, y -> hypot(x - cx, y - cy) < radius + disc + 3 }
        if (big <= 0) return
        val inside = 2 * (radius - band / 2 - 5)
        val range = rangeText(night)
        fun length(above: Float, room: Float) = words(lengthText(night), cx, cy - above, sky.lengthSize(night, big, room, above, shown, band, disc), p.onSky, fonts.bold)
        when {
            night.span == null -> words(lengthIn(night, inside * 0.9f), cx, cy - big * 0.4f, big * 0.8f, p.onSky, fonts.bold, room = inside * 0.9f)
            // Small print nobody can read is worse than none.
            small <= 0 || !fitsIn(radius, band, night, small) -> length(big * 0.1f, inside * 0.9f)
            else -> {
                length(big * 0.5f, inside * 0.86f)
                words(range, cx, cy + small * 0.45f, small, p.onSkySoft, fonts.medium, room = inside)
            }
        }
    }

    /** How large the length of [night] can be written in the middle of its arc, [above] the arc's middle and in [room]: at most [most], and clear of all that [shown] draws. */
    private fun SkyArc.lengthSize(night: DrawnNight, most: Float, room: Float, above: Float, shown: ArcNight?, band: Float, disc: Float): Float {
        val wide = wide(lengthText(night), 100f, fonts.bold) / 100
        val full = minOf(most, room / wide)
        return if (shown == null) full else largest(full, wide, Fonts.FIGURES, above, shown.onset, shown.wake, band / 2 + 1.5f, disc + 2, shown.loose * (1 - shown.settled) * ArcPainter.FADED)
    }

    /** The last seven days as columns, the shown night the bright one: on the sky with the days' letters above, clear of the dawn. */
    private fun Canvas.week(state: WidgetState, left: Float, right: Float, top: Float, bottom: Float, onPage: Boolean = false) {
        val latest = state.nights.lastOrNull()?.date ?: return
        val dates = List(7) { latest.minusDays(6L - it) }
        val byDate = state.nights.associateBy { it.date }
        val axis = NightAxis.snug(dates.mapNotNull { byDate[it] })
        val columns = if (onPage) ColumnPainter(p, axis, top, bottom, 1f) else ColumnPainter(p, axis, top, bottom, 1f, p.bandFrom, p.bandTo)
        val slot = (right - left) / 7
        val thick = minOf(slot * 0.56f, 12f)
        val soft = if (onPage) p.soft else p.onSkySoft
        taken += { x, y -> x > left - 4 && x < right + 4 && y < bottom + 4 }
        dates.forEachIndexed { i, date ->
            val x = left + (i + 0.5f) * slot
            val night = byDate[date]
            if (night?.span != null) columns.night(this, x, thick, night, strength = if (date == latest) 1f else PAST)
            else drawCircle(x, (top + bottom) / 2, 2f, plain(faded(soft, NOTHING)))
            words(dayLetter(date), x, if (onPage) bottom + 17 else top - 9, minOf(slot * 0.85f, 12f), if (date != latest) soft else if (onPage) p.ink else p.onSky, if (date == latest) fonts.medium else fonts.regular)
        }
    }

    /** An unsure night: its two readings, each its own small arc, estimates both but with the very ends one would agree to. */
    fun which(canvas: Canvas, w: Float, h: Float, first: DrawnNight, second: DrawnNight, places: Places, question: String) = canvas.scene(w, h, h + 10) {
        words(question, w / 2, 25f, 15f, p.onSky, room = w - 24)
        val axis = NightAxis.of(listOf(first, second))
        val boxes = places.of(2, w, h).map { spot ->
            RectF(spot).apply {
                inset(if (places == Places.HALVES) 5f else 9f, 3f)
                // The outer sides keep the widget's own margin.
                if (spot.left <= 0f) left = 9f
                if (spot.right >= w) right = w - 9
                if (spot.bottom >= h) bottom = h - 9
            }
        }
        // Both are written alike, so that neither seems to weigh more.
        val high = boxes.minOf { it.height() }
        val broad = boxes.minOf { it.width() }
        val lying = broad > high * 1.7f
        val radius = if (lying) minOf(high - 34, (broad - 170) / 2) else minOf(high - 46, broad / 2 - 20)
        val inside = if (radius < 26 || lying) 0f else listOf(first, second).minOf { SkyArc(axis, 0f, 0f, radius).lengthSize(it, minOf(18f, radius * 0.4f), radius * 1.4f, 4f, ArcNight.reading(it), 12f, 9f) }
        for ((night, box) in listOf(first, second).zip(boxes)) {
            lifted(box, 18f)
            taken += { x, y -> box.contains(x, y) }
            val reading = ArcNight.reading(night)
            val x = box.centerX()
            when {
                radius < 26 && high < 42 -> words(rangeText(night), x, box.centerY() + 5.5f, 15f, p.onSky, room = box.width() - 12)
                radius < 26 -> {
                    words(rangeText(night), x, box.centerY() - 1, 16f, p.onSky, room = box.width() - 12)
                    words(lengthText(night), x, box.centerY() + 15, 12.5f, p.onSky, fonts.regular, room = box.width() - 12)
                }
                lying -> {
                    val cx = box.left + radius + 24
                    arc(night, cx, box.bottom - 17, radius, band = 12f, disc = 9f, big = 0f, small = 0f, axis, reading)
                    val left = cx + radius + 24
                    words(lengthText(night), left, box.centerY(), 23f, p.onSky, fonts.bold, Paint.Align.LEFT, box.right - left - 10)
                    words(rangeText(night), left, box.centerY() + 21, 15f, p.onSky, align = Paint.Align.LEFT, room = box.right - left - 10)
                }
                else -> {
                    arc(night, x, box.bottom - 34, radius, band = 12f, disc = 9f, big = 0f, small = 0f, axis, reading)
                    words(lengthText(night), x, box.bottom - 38, inside, p.onSky, fonts.bold)
                    words(rangeText(night), x, box.bottom - 9, 14f, p.onSky, room = box.width() - 12)
                }
            }
        }
    }

    /** An unsure night in a row too low for its two readings: the question alone, and the app behind it. */
    fun whichOnly(canvas: Canvas, w: Float, h: Float, question: String) = canvas.scene(w, h, h + 10) {
        words(question, 20f, h / 2 + 6, 17f, p.onSky, align = Paint.Align.LEFT, room = w - 64)
        icon(R.drawable.ic_forward, w - 26, h / 2, 20f, p.onSky)
    }

    // The day.

    /** The question with its five faces: how good first, then, wearing that mouth, how awake. */
    fun question(canvas: Canvas, w: Float, h: Float, state: WidgetState) {
        val low = h < SMALL_LAND
        val horizon = if (low) h + 10 else minOf(h - 26, h * 0.8f)
        canvas.scene(w, h, horizon, house = 0.845f) {
            val pleasant = state.halfAnswer
            val top = if (low) 22f else 34f
            words(if (pleasant == null) Brief.Evening.ASK else Brief.Evening.ENERGY, w / 2, top, if (low) 14f else 18f, p.onSky, room = w - 24)
            val foot = if (low) h else horizon
            val radius = minOf(w / 10 - 7, (foot - top) / 2 - 5, 30f)
            // What the first and the last face stand for, where a line is left for it: over them, as the glow at the horizon would swallow it.
            val worded = foot - top >= 2 * radius + 34
            val y = (top + foot) / 2 + if (worded) 9 else 2
            Places.FACES.of(5, w, h).forEachIndexed { i, spot ->
                val value = i + 1f
                face(spot.centerX(), y, radius, pleasant?.toFloat() ?: value, if (pleasant == null) FacePainter.PLAIN_ENERGY else value)
                val end = if (pleasant == null) Brief.Evening.HARD to Brief.Evening.GOOD else Brief.Evening.TIRED to Brief.Evening.LIVELY
                if (worded && (i == 0 || i == 4)) words(if (i == 0) end.first else end.second, spot.centerX(), y - radius - 7, 12f, p.onSkySoft, room = spot.width() - 4)
            }
        }
    }

    /** Too small for five faces that a finger can tell apart: the question, and the app behind it. */
    fun questionOnly(canvas: Canvas, w: Float, h: Float) {
        val low = h < SMALL_LAND
        canvas.scene(w, h, if (low) h + 10 else horizonOver(w, h, 8f), house = 0.8f) { moonAnd(w, h, Brief.Evening.ASK, 4f, 3f, low) }
    }

    /** All of the picture says good night when it is pressed, so it wears the button's own colour; a moon with a face over it where the room allows. */
    private fun Canvas.goodNight(w: Float, h: Float, feeling: CheckIn) {
        val tall = h >= 100 && w <= h * 1.35f
        val high = if (tall) minOf(h * 0.36f, 48f) else minOf(h - 16, 52f)
        val box = if (tall) RectF(12f, h - 12 - high, w - 12, h - 12) else RectF(maxOf(w * 0.075f, 8f), h / 2 - high / 2, w - maxOf(w * 0.075f, 8f), h / 2 + high / 2)
        if (tall) {
            val radius = minOf(w * 0.21f, box.top * 0.31f, 44f)
            moon(w / 2, box.top / 2 + 2, radius, feeling.pleasant.toFloat(), feeling.energy.toFloat())
        }
        drawRoundRect(box, high / 2, high / 2, plain(p.sun))
        told(R.drawable.ic_moon, Brief.Evening.GOOD_NIGHT, box.centerX(), box.centerY() + 6, 17f, p.faceInk, p.faceInk, room = box.width() - 24)
        taken += { x, y -> box.contains(x, y) }
    }

    /** A moon with a face and [text], beside each other or below: whatever the room allows. */
    private fun Canvas.moonAnd(w: Float, h: Float, text: String, pleasant: Float, energy: Float, allSky: Boolean, undo: Boolean = false) {
        fun undo(left: Float, middle: Float, right: Float) {
            val box = RectF(left, middle - 14, right, middle + 14)
            lifted(box, 14f)
            told(R.drawable.ic_undo, Brief.Night.UNDO, box.centerX(), middle + 4.7f, 13f, p.onSky, p.onSky)
            taken += { x, y -> box.contains(x, y) }
        }
        when {
            w < 130 && h < 60 -> words(text, w / 2, h / 2 + 5.5f, 16f, p.onSky, room = w - 16)
            allSky && w > h * 1.35f -> {
                val radius = minOf(h * 0.3f, 26f)
                moon(radius + 15, h / 2, radius, pleasant, energy)
                val x = 2 * radius + 29
                val room = w - x - 12
                val two = undo && undoFits(w, h)
                if (!two && h >= TWO_LINES && wide(text, 17f) * 0.75f > room) {
                    words(text.substringBeforeLast(' '), x, h / 2 - 3, 17f, p.onSky, align = Paint.Align.LEFT, room = room)
                    words(text.substringAfterLast(' '), x, h / 2 + 17, 17f, p.onSky, align = Paint.Align.LEFT, room = room)
                } else words(text, x, if (two) h / 2 - 8 else h / 2 + 6, 17f, p.onSky, align = Paint.Align.LEFT, room = room)
                if (two) undo(x, h / 2 + 14, x + minOf(room, 84f))
            }
            undo -> {
                // The moon with its halo, a line of text and the button, one block in the middle; without the moon where little of it would be left.
                val free = (h - 57) / (2 * HALO)
                val radius = if (free < 12) 0f else minOf(w * 0.21f, free, 44f)
                val top = (h - 2 * HALO * radius - 49) / 2
                if (radius > 0) moon(w / 2, top + HALO * radius, radius, pleasant, energy)
                words(text, w / 2, top + 2 * HALO * radius + 15, 16f, p.onSky, room = w - 18)
                undo(maxOf(w / 2 - 42, 6f), top + 2 * HALO * radius + 35, minOf(w / 2 + 42, w - 6))
            }
            else -> {
                val radius = minOf(w * 0.21f, h * 0.2f, 44f)
                val y = h * if (allSky) 0.4f else 0.33f
                moon(w / 2, y, radius, pleasant, energy)
                words(text, w / 2, y + radius * HALO + 18, 16f, p.onSky, room = w - 18)
            }
        }
    }

    /** The latest days as they were answered: as many as can be told apart, and weeks of them where there is room. */
    fun faces(canvas: Canvas, w: Float, h: Float, state: WidgetState) {
        val weeks = state.faces.keys.filter { it <= state.today }.minOrNull()?.let { ChronoUnit.DAYS.between(it, state.today) / 7 + 1 } ?: 1
        val rows = minOf(weeks.toInt(), ((h * 0.6f - WEEKDAYS) / FACE_ROW).toInt(), 4)
        // Seven faces in a row can be told apart from this width on.
        if (rows > 1 && w >= 150 && Shape.of(w, h) == Shape.TALL) return canvas.weeksOfFaces(w, h, state, rows)
        val low = h < SMALL_LAND
        val horizon = if (low) h + 10 else minOf(h - 26, h * 0.8f)
        canvas.scene(w, h, horizon, house = 0.845f, lit = state.saidAt == null) {
            val days = ((w - 12) / 32).toInt().coerceIn(3, 7)
            val slot = (w - 12) / days
            // Lower than this there is no line left for the letters, nor for a word that says what the faces are.
            val lettered = h >= 56
            val head = if (h >= 84) if (low) 24f else 32f else 0f
            if (head > 0) words(Brief.Patterns.DAYS, w / 2, head - 4, if (low) 14f else 17f, p.onSky, room = w - 24)
            val room = minOf(h, horizon) - head - if (lettered) 24 else 0
            val radius = minOf(slot * 0.4f, room * 0.45f, 26f)
            val y = if (!lettered) h / 2 else head + room / 2
            // A star between two letters would pass for a full stop.
            taken += { _, b -> b > y - radius - 3 && b < y + radius + 22 }
            for (i in 0 until days) {
                val date = state.today.minusDays(days - 1L - i)
                val x = 6 + (i + 0.5f) * slot
                val now = i == days - 1
                day(state, date, x, y, radius, p.onSkySoft)
                if (lettered) words(dayLetter(date), x, y + radius + 16, 12f, if (now) p.onSky else p.onSkySoft, if (now) fonts.medium else fonts.regular)
            }
        }
    }

    /** Today large in the sky once it is answered, and [rows] weeks on the page below, each weekday under its letter. */
    private fun Canvas.weeksOfFaces(w: Float, h: Float, state: WidgetState, rows: Int) {
        val under = WEEKDAYS + rows * FACE_ROW
        val horizon = horizonOver(w, h, under)
        scene(w, h, horizon, house = 0.845f, lit = state.saidAt == null) {
            words(Brief.Patterns.DAYS, w / 2, 30f, 17f, p.onSky, room = w - 24)
            if (state.checkIn != null) day(state, state.today, w / 2, (30 + horizon) / 2 + 2, minOf((horizon - 30) * 0.34f, w * 0.2f, 42f), p.onSkySoft)
            val slot = (w - 16) / 7
            val top = h - under + 20
            val high = (h - 8 - top) / rows
            for (column in 0..6) words(dayLetter(state.today.minusDays(6L - column)), 8 + (column + 0.5f) * slot, top, minOf(slot * 0.5f, 12f), if (column == 6) p.ink else p.soft, if (column == 6) fonts.medium else fonts.regular)
            for (row in 0 until rows) for (column in 0..6) {
                day(state, state.today.minusDays(6L - column + 7L * (rows - 1 - row)), 8 + (column + 0.5f) * slot, top + 4 + (row + 0.5f) * high, minOf(slot * 0.4f, high * 0.42f), p.soft)
            }
        }
    }

    /** One day of them: its face, a ring for today while that is still open, a dot for a day without an answer. */
    private fun Canvas.day(state: WidgetState, date: LocalDate, x: Float, y: Float, radius: Float, soft: Int) {
        val checkIn = state.faces[date]
        val now = date == state.today
        when {
            checkIn != null -> face(checkIn, x, y, if (now) radius else radius * 0.86f)
            now -> drawCircle(x, y, radius * 0.8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = faded(soft, 0.8f); style = Paint.Style.STROKE; strokeWidth = 1.5f })
            else -> drawCircle(x, y, 2f, plain(faded(soft, NOTHING)))
        }
        taken += { a, b -> hypot(a - x, b - y) < radius + 3 }
    }

    // The night ahead.

    /** The day is answered: its moon, the morning's alarm when the phone can be believed about it, and good night. */
    fun bed(canvas: Canvas, w: Float, h: Float, state: WidgetState, shape: Shape, places: Places) {
        val spot = places.of(1, w, h).first()
        val alarm = state.alarmAt?.let { clockText(it, state.offsetMinutes) }
        val feeling = state.checkIn ?: CheckIn(4, 2)
        fun Canvas.moon(x: Float, y: Float, radius: Float) {
            halo(x, y, radius)
            face(feeling, x, y, radius, p.moon)
        }
        when (shape) {
            Shape.TALL -> {
                val horizon = horizonOver(w, h, Places.FOOT_HEIGHT + if (alarm == null) 4f else LINE)
                canvas.scene(w, h, horizon, house = 0.82f) {
                    moon(w / 2, horizon * 0.47f, minOf(w * 0.2f, horizon * 0.26f, 56f))
                    if (alarm != null) told(R.drawable.ic_bell, alarm, w / 2, h - Places.FOOT_HEIGHT - 8, 17f, p.ink, p.accent)
                    pill(spot, Press.GOOD_NIGHT, w, onPage = true)
                }
            }
            Shape.WIDE -> canvas.scene(w, h, h - 30, house = 0.4f) {
                moon((w - Places.SIDE_WIDTH) / 2, h * 0.38f, minOf(h * 0.2f, 40f))
                if (alarm != null) told(R.drawable.ic_bell, alarm, spot.centerX(), 38f, 17f)
                pill(spot, Press.GOOD_NIGHT, w)
            }
            Shape.SQUARE -> canvas.scene(w, h, h - 26) {
                val free = h - Places.FOOT_HEIGHT
                moon(w / 2, free * if (alarm == null) 0.5f else 0.4f, minOf(w * 0.18f, free * 0.27f))
                if (alarm != null) told(R.drawable.ic_bell, alarm, w / 2, free - 3, 14f)
                pill(spot, Press.GOOD_NIGHT, w)
            }
            Shape.ROW -> canvas.scene(w, h, h + 10) {
                val radius = minOf(h * 0.31f, 30f)
                moon(radius + 20, h / 2, radius)
                sentence(Brief.Evening.GOOD_NIGHT, alarm, 2 * radius + 38, h, spot.left)
                round(spot, Press.GOOD_NIGHT)
            }
            Shape.SMALL -> canvas.scene(w, h, h + 10) { goodNight(w, h, feeling) }
        }
    }

    /** Good night was said: the moon sleeps, the window is dark. */
    fun asleep(canvas: Canvas, w: Float, h: Float, state: WidgetState, shape: Shape, places: Places) {
        val spot = places.of(1, w, h).firstOrNull()?.takeIf { state.justSaid && places != Places.NONE }
        val alarm = state.alarmAt?.let { clockText(it, state.offsetMinutes) }
        when (shape) {
            Shape.TALL -> {
                val horizon = horizonOver(w, h, if (spot != null) Places.FOOT_HEIGHT + LINE else if (alarm != null) 58f else 36f)
                canvas.scene(w, h, horizon, house = 0.82f, lit = false) {
                    moon(w / 2, horizon * 0.47f, minOf(w * 0.2f, horizon * 0.26f, 56f), 4f, 1f)
                    val told = spot == null && alarm != null
                    words(Brief.Widget.ASLEEP, w / 2, h - if (spot != null) Places.FOOT_HEIGHT + 8 else if (told) 36f else 16f, 18f, p.ink, room = w - 24)
                    if (told) told(R.drawable.ic_bell, alarm, w / 2, h - 13, 14f, p.soft, p.accent)
                    if (spot != null) pill(spot, Press.TAKE_BACK, w, onPage = true)
                }
            }
            Shape.WIDE -> canvas.scene(w, h, h - 28, house = 0.8f, lit = false) {
                val radius = minOf(h * 0.18f, 38f)
                val room = if (spot != null) w - Places.SIDE_WIDTH else w
                moon(room / 2, h * 0.36f, radius, 4f, 1f)
                words(Brief.Widget.ASLEEP, room / 2, h * 0.36f + radius + 27, 17f, p.onSky, room = room - 16)
                if (spot != null) pill(spot, Press.TAKE_BACK, w)
            }
            Shape.SQUARE -> canvas.scene(w, h, h - 28, house = if (spot == null) 0.8f else null, lit = false) {
                val radius = h * if (spot == null) 0.18f else 0.15f
                val y = h * if (spot == null) 0.33f else 0.24f
                moon(w / 2, y, radius, 4f, 1f)
                words(Brief.Widget.ASLEEP, w / 2, y + radius + if (spot == null) 27 else 22, 16f, p.onSky, room = w - 18)
                if (spot != null) round(spot, Press.TAKE_BACK)
            }
            Shape.ROW -> canvas.scene(w, h, h + 10) {
                val radius = minOf(h * 0.31f, 30f)
                moon(radius + 20, h / 2, radius, 4f, 1f)
                sentence(Brief.Widget.ASLEEP, alarm, 2 * radius + 38, h, spot?.left ?: w)
                if (spot != null) round(spot, Press.TAKE_BACK)
            }
            Shape.SMALL -> canvas.scene(w, h, h + 10) { moonAnd(w, h, Brief.Widget.ASLEEP, 4f, 1f, allSky = true, undo = state.justSaid) }
        }
    }

    /** What a row says of the night ahead, with the alarm under it. */
    private fun Canvas.sentence(text: String, alarm: String?, left: Float, h: Float, right: Float) {
        words(text, left, if (alarm == null) h / 2 + 6 else h / 2 - 2, 18f, p.onSky, align = Paint.Align.LEFT, room = right - left - 8)
        if (alarm == null) return
        icon(R.drawable.ic_bell, left + 7, h / 2 + 14, 14f, p.sun)
        words(alarm, left + 18, h / 2 + 19, 14f, p.onSkySoft, align = Paint.Align.LEFT)
    }

    // The small moon.

    /** One cell: last night's length by day; in the evening a moon that takes one tap for good night. */
    fun moon(canvas: Canvas, w: Float, h: Float, state: WidgetState) = canvas.scene(w, h, h + 10) {
        val side = minOf(w, h, 170f)
        // The length of an older night would pass for last night's.
        val drawn = state.night?.drawn?.takeIf { state.olderNight == null }
        val evening = state.saidAt != null || state.beforeSleep
        when {
            evening && moonHasWords(w, h) ->
                if (state.saidAt != null) moonAnd(w, h, Brief.Widget.ASLEEP, 4f, 1f, allSky = true, undo = state.justSaid) else goodNight(w, h, CheckIn(4, 2))
            evening -> moon(w / 2, h / 2, side * 0.31f, 4f, if (state.saidAt != null) 1f else 2f)
            drawn == null -> crescent(w / 2, h / 2, side * 0.42f)
            w > h * 1.5f && w >= 110 -> {
                val radius = minOf(h * 0.36f, 30f)
                ringed(radius + 12, h / 2, radius, drawn)
                val left = 2 * radius + 22
                val range = rangeText(drawn)
                val two = h >= TWO_LINES && range.isNotEmpty()
                words(lengthIn(drawn, w - left - 10), left, if (two) h / 2 - 1 else h / 2 + 7, 20f, p.onSky, fonts.bold, Paint.Align.LEFT, w - left - 10)
                if (two) words(range, left, h / 2 + 17, 13f, p.onSkySoft, fonts.regular, Paint.Align.LEFT, w - left - 10)
            }
            // A cell too small for the moon and a line under it: hours over minutes, in the moon's ring. "No sleep?" would run into that.
            side < 64 -> lengthIn(drawn, w - 8).split(' ', limit = 2).let { lines ->
                val fit = if (drawn.span != null) minOf(1f, side / RINGED) else 1f
                if (drawn.span != null) {
                    DiscPainter(p, side / 2 - 3 * fit, 1f).ring(this, w / 2, h / 2, if (drawn.theirs) 1f else 0f)
                    taken += { a, b -> hypot(a - w / 2, b - h / 2) < side / 2 }
                }
                lines.forEachIndexed { i, line -> words(line, w / 2, h / 2 + (5 + (i - (lines.size - 1) / 2f) * 16) * fit, 14.5f * fit, p.onSky, room = w - 8) }
            }
            else -> {
                ringed(w / 2, h * 0.38f, side * 0.29f, drawn)
                val size = minOf(side * 0.19f, 26f)
                val room = w * 0.88f
                words(lengthIn(drawn, room), w / 2, h * 0.38f + side * 0.47f, size, p.onSky, room = room)
            }
        }
    }

    /** The night's own moon, ringed as on its arc: whole for the user's word, broken for an estimate. */
    private fun Canvas.ringed(x: Float, y: Float, radius: Float, night: DrawnNight) {
        DiscPainter(p, radius, 1f).moon(this, x, y, if (night.theirs) 1f else 0f)
        taken += { a, b -> hypot(a - x, b - y) < radius + 3 }
    }

    private fun Canvas.crescent(x: Float, y: Float, size: Float) {
        MoonSun.moon(this, x, y, size, p.moon)
        taken += { a, b -> hypot(a - x, b - y) < size * 0.6f }
    }

    // Four weeks.

    /** Every night of four weeks as a column on one clock, in front of the light of the usual hours; on the page's own colour. */
    fun month(canvas: Canvas, w: Float, h: Float, state: WidgetState) = with(canvas) {
        drawColor(p.page)
        val pad = if (h < 104) 12f else 16f
        val figures = state.figures
        val broad = w >= Shape.WIDE_WIDTH
        val days = if (broad) WidgetState.COLUMNS else WidgetState.COLUMNS / 2
        val latest = state.nights.lastOrNull()?.date ?: state.today.minusDays(1)
        val dates = List(days) { latest.minusDays(days - 1L - it) }
        val nights = state.nights.associateBy { it.date }
        if (dates.none { nights[it]?.span != null }) {
            if (h >= 104) icon(R.drawable.ic_moon, w / 2, h / 2 - 20, 30f, p.pillFrom)
            words(Brief.Night.EMPTY, w / 2, if (h >= 104) h / 2 + 20 else h / 2 + 6, 17f, p.ink, room = w - 2 * pad)
            return@with
        }
        val head = if (h < 104 || figures == null && w < 170) 0f else 44f
        if (head > 0 && figures != null) {
            val usual = Tone.duration((figures.usualSleepMinutes * 60_000).toLong())
            var free = w - pad
            if (broad) {
                val asleep = Brief.range(minuteText(figures.onsetFrom), minuteText(figures.onsetTo))
                val awake = Brief.range(minuteText(figures.wakeFrom), minuteText(figures.wakeTo))
                free -= maxOf(words(asleep, w - pad, 24f, 12f, p.ink, fonts.medium, Paint.Align.RIGHT), words(awake, w - pad, 40f, 12f, p.ink, fonts.medium, Paint.Align.RIGHT)) + 12
                icon(R.drawable.ic_moon, free, 20f, 13f, p.pillFrom)
                icon(R.drawable.ic_sun, free, 36f, 14f, p.pillTo)
                free -= 14
            }
            // Without its word the figure would pass for last night's; the word goes for the hours at the right as well. A narrow one has the two under each other.
            val size = 22f * minOf(1f, (free - pad - 6 - wide(Brief.Month.USUAL, 13f, fonts.regular)) / wide(usual, 22f, fonts.bold))
            if (size >= 16f) {
                val from = pad + words(Brief.Month.USUAL, pad, 33f, 13f, p.soft, fonts.regular, Paint.Align.LEFT) + 6
                words(usual, from, 33f, size, p.ink, fonts.bold, Paint.Align.LEFT, w - pad - from)
            } else {
                words(Brief.Month.USUAL, pad, 22f, 11.5f, p.soft, fonts.regular, Paint.Align.LEFT)
                words(usual, pad, 43f, 20f, p.ink, fonts.bold, Paint.Align.LEFT, w - 2 * pad)
            }
        } else if (head > 0) {
            words(Brief.Month.pending(state.nights.count { it.span != null }), pad, 28f, 13f, p.soft, fonts.regular, Paint.Align.LEFT, w - 2 * pad)
        }
        // A low one gives up its dates first and its hours next, so that the nights stay legible.
        val dated = h >= 72
        val top = head + 10
        val bottom = h - if (dated) 26f else 10f
        val timed = bottom - top >= 40
        val left = if (timed) pad + 18 else pad
        val right = w - pad
        val axis = NightAxis.snug(dates.mapNotNull { nights[it] })
        val columns = ColumnPainter(p, axis, top, bottom, 1f)
        state.usual?.let { columns.glow(this, left, right, it, 10f) }
        if (timed) for (minute in listOf(12 * 60, 18 * 60)) {
            val y = columns.y(minute.toDouble())
            drawRect(left, y - 0.25f, right, y + 0.25f, plain(faded(p.soft, 0.4f)))
            words("%02d".format(NightAxis.hourOf(minute)), left - 5, y + 4, 11f, p.soft, fonts.regular, Paint.Align.RIGHT)
        }
        val slot = (right - left) / days
        dates.forEachIndexed { i, date ->
            val x = left + (i + 0.5f) * slot
            val night = nights[date]
            if (night?.span != null) columns.night(this, x, minOf(slot * 0.68f, 12f), night) else if (night != null) columns.nothing(this, x)
            if (dated && (days - 1 - i) % 7 == 0) words(date.dayOfMonth.toString(), x, h - 10, 11f, if (date == latest) p.ink else p.soft, if (date == latest) fonts.medium else fonts.regular)
        }
    }

    // What they are made of.

    private fun plain(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    /** A button of the second kind and a card, lifted off the sky, with an edge that says they can be pressed. */
    private val raised = mixed(p.sky[1], p.onSky, 0.17f)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = faded(p.onSky, 0.46f)
        style = Paint.Style.STROKE
        strokeWidth = 1.25f
    }

    private fun Canvas.lifted(box: RectF, corner: Float) {
        drawRoundRect(box, corner, corner, plain(raised))
        val half = edge.strokeWidth / 2
        drawRoundRect(RectF(box).apply { inset(half, half) }, corner - half, corner - half, edge)
    }

    /** Where the sky has to end for the page to fill the lowest [under] dp, over the whole width of the near hill. */
    private fun horizonOver(w: Float, h: Float, under: Float) = h - under - 30 * minOf(w / 360, 1.2f)

    /** The sky with its land, [content] on it and stars wherever that leaves room. All sky when [horizon] lies below the picture. */
    private fun Canvas.scene(w: Float, h: Float, horizon: Float, house: Float? = null, lit: Boolean = true, content: Canvas.() -> Unit) {
        taken.clear()
        val sky = SkyPainter(p, w, h, horizon, 1f)
        sky.sky(this)
        if (horizon < h) sky.land(this, house, lit)
        content()
        sky.stars(this, (w * horizon / 1500).roundToInt().coerceIn(12, 44)) { x, y -> taken.none { it(x, y) } }
    }

    private fun Canvas.halo(x: Float, y: Float, radius: Float) {
        drawCircle(x, y, radius * HALO, plain(faded(p.moon, 0.13f)))
        taken += { a, b -> hypot(a - x, b - y) < radius * HALO + 2 }
    }

    private fun Canvas.moon(x: Float, y: Float, radius: Float, pleasant: Float, energy: Float) {
        halo(x, y, radius)
        FacePainter.draw(this, p, x, y, radius, pleasant, energy, skin = p.moon)
    }

    private fun Canvas.face(x: Float, y: Float, radius: Float, pleasant: Float, energy: Float) {
        FacePainter.draw(this, p, x, y, radius, pleasant, energy)
        taken += { a, b -> hypot(a - x, b - y) < radius + 3 }
    }

    private fun Canvas.face(checkIn: CheckIn, x: Float, y: Float, radius: Float, skin: Int = FacePainter.skinOf(p, checkIn.pleasant.toFloat())) =
        FacePainter.draw(this, p, x, y, radius, checkIn.pleasant.toFloat(), checkIn.energy.toFloat(), checkIn.tension?.toFloat(), skin)

    private fun letters(size: Float, face: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = face
        textSize = size * grown
    }

    private fun wide(text: String, size: Float, face: Typeface = fonts.medium) = letters(size, face).measureText(text)

    /** Writes [text] on the line at [y], smaller when it would be wider than [room]; its width. */
    private fun Canvas.words(
        text: String, x: Float, y: Float, size: Float, color: Int, face: Typeface = fonts.medium, align: Paint.Align = Paint.Align.CENTER, room: Float = Float.MAX_VALUE,
    ): Float {
        val paint = letters(size, face).apply {
            this.color = color
            textAlign = align
        }
        val whole = paint.measureText(text)
        if (whole > room) paint.textSize *= room / whole
        drawText(text, x, y, paint)
        val width = minOf(whole, room)
        val left = x - when (align) {
            Paint.Align.LEFT -> 0f
            Paint.Align.RIGHT -> width
            else -> width / 2
        }
        taken += { a, b -> a > left - 5 && a < left + width + 5 && b > y - paint.textSize - 2 && b < y + 6 }
        return width
    }

    private fun Canvas.icon(drawable: Int, x: Float, y: Float, size: Float, tint: Int) {
        val icon = context.getDrawable(drawable)?.mutate() ?: return
        icon.setTint(tint)
        save()
        // A vector is drawn at the size of its bounds in pixels, and one unit here is several of them.
        translate(x - size / 2, y - size / 2)
        scale(size / ICON, size / ICON)
        icon.setBounds(0, 0, ICON, ICON)
        icon.draw(this)
        restore()
        taken += { a, b -> hypot(a - x, b - y) < size * 0.7f }
    }

    /** A symbol and what it tells, together in the middle of [x]. */
    private fun Canvas.told(drawable: Int, text: String, x: Float, y: Float, size: Float, color: Int = p.onSky, icon: Int = p.sun, room: Float = Float.MAX_VALUE) {
        val whole = wide(text, size) + size * 1.45f
        val shown = size * minOf(1f, room / whole)
        val from = x - minOf(whole, room) / 2
        icon(drawable, from + shown * 0.58f, y - shown * 0.36f, shown * 1.15f, icon)
        words(text, from + shown * 1.45f, y, shown, color, align = Paint.Align.LEFT)
    }

    /** A button with its word. The sky's own yellow is the main one there, the app's plum or amber on the page. */
    private fun Canvas.pill(spot: RectF, press: Press, w: Float, onPage: Boolean = false) {
        val tall = minOf(spot.height() - 6, 48f)
        // The widget's margin on its outer sides, half a gap where two buttons meet.
        val left = spot.left + if (spot.left <= 0) 14f else if (onPage) 4f else 8f
        val right = spot.right - if (spot.right >= w) 14f else 4f
        val box = RectF(left, spot.centerY() - tall / 2, right, spot.centerY() + tall / 2)
        val over = if (onPage) if (press.main) p.onAccent else p.onTonal else if (press.main) p.faceInk else p.onSky
        if (!onPage && !press.main) lifted(box, tall / 2)
        else drawRoundRect(box, tall / 2, tall / 2, plain(if (onPage) if (press.main) p.accent else p.tonal else p.sun))
        words(press.label, box.centerX(), box.centerY() + 6, 17f, over, room = box.width() - 20)
        taken += { x, y -> box.contains(x, y) }
    }

    private fun Canvas.round(spot: RectF, press: Press) {
        if (press.main) drawCircle(spot.centerX(), spot.centerY(), 23f, plain(p.sun))
        else lifted(RectF(spot.centerX() - 23, spot.centerY() - 23, spot.centerX() + 23, spot.centerY() + 23), 23f)
        icon(press.icon, spot.centerX(), spot.centerY(), 22f, if (press.main) p.faceInk else p.onSky)
        taken += { x, y -> hypot(x - spot.centerX(), y - spot.centerY()) < 25 }
    }

    companion object {
        /** How strongly the days before the latest are drawn, and a day without anything: both still seen for themselves. */
        const val PAST = 0.84f
        const val NOTHING = 0.85f

        /** The light round a moon, against the moon itself. */
        const val HALO = 1.34f

        /** Under this height a picture is all sky. */
        const val SMALL_LAND = 128f

        /** One line of text above a button on the page. */
        const val LINE = 26f

        /** The letters of the weekdays with their margins, and a week of faces under them. */
        const val WEEKDAYS = 30f
        const val FACE_ROW = 38f

        /** Seven days beside the figures of a row. */
        const val WEEK = 92f

        /** From here on a ring has room round two short lines of the usual size; in a smaller one they shrink with it. */
        const val RINGED = 56f

        /** Two lines of text fit from this height on. */
        const val TWO_LINES = 44f
        const val ICON = 72

        /** One cell holds the moon's face alone; from two on there is room to say what pressing it does. */
        fun moonHasWords(w: Float, h: Float) = w >= 110 && (h >= 100 || w > h * 1.5f)

        /** Whether [moonAnd] has room for Undo under its text. */
        fun undoFits(w: Float, h: Float) = (w >= 130 || h >= 60) && (w <= h * 1.35f || h >= TWO_LINES)
    }
}

/** What a place on a widget does when pressed. */
internal enum class Press(val label: String, val icon: Int, val main: Boolean = false) {
    YES(Brief.Night.YES, R.drawable.ic_check, main = true),
    FIX(Brief.Night.FIX, R.drawable.ic_edit),
    UNDO(Brief.Night.UNDO, R.drawable.ic_undo),
    GOOD_NIGHT(Brief.Evening.GOOD_NIGHT, R.drawable.ic_moon, main = true),
    TAKE_BACK(Brief.Night.UNDO, R.drawable.ic_undo),
}
