package io.github.anbu00001.nocturne.ui

import android.graphics.RectF
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.NightAxis
import io.github.anbu00001.nocturne.core.night.SkyArc
import io.github.anbu00001.nocturne.draw.ArcPainter
import io.github.anbu00001.nocturne.draw.Palette
import io.github.anbu00001.nocturne.draw.SkyPainter
import kotlin.math.hypot

/**
 * Where a night sits in a sky of a given size, in pixels: for drawing it, for writing inside it and for dragging its ends.
 * [lift] is how high the arc's middle stands over the horizon, in dp.
 */
class SkyPlace(width: Float, height: Float, topClear: Float, axis: NightAxis, private val density: Float, widest: Float = 142f, discDp: Float = 17f, lift: Float = 54f) {
    private val small = minOf(1f, width / (300 * density))
    val horizon: Float = height - SkyPainter.LAND * density
    val disc: Float = discDp * density * small
    val band: Float = 24 * density * small
    val arc: SkyArc = (horizon - lift * density).let { centre ->
        SkyArc(axis, width / 2, centre, minOf(widest * density, width / 2 - disc - 14 * density * small, centre - topClear - disc))
    }

    /** Where the words in the middle of the arc end, a little below its two ends, and how wide they may be. */
    val foot: Float = arc.cy + 12 * density
    val room: Float = 2 * (arc.radius - band / 2) * 0.94f

    /** How large words may be in the middle of the arc of [night], as [SkyArc.largest] has it: clear also of a moon or a sun that grows under a finger. */
    fun largest(most: Float, wide: Float, tall: Float, above: Float, night: ArcNight): Float =
        arc.largest(minOf(most, room / wide), wide, tall, above, night.onset, night.wake, band / 2 + 3 * density, disc * GROWN + density, night.loose * (1 - night.settled) * ArcPainter.FADED)

    companion object {
        /** The moon or the sun under the finger that drags it. */
        const val GROWN = 1.18f
    }
}

/** A night as its arc shows it at one instant, possibly half way from one night to the next. */
data class ArcNight(
    val onset: Double,
    val wake: Double,
    val loose: Double,
    val settled: Float,
    val use: List<Double> = emptyList(),
    val strength: Float = 1f,
    val moonGrown: Float = 1f,
    val sunGrown: Float = 1f,
) {
    companion object {
        fun of(night: DrawnNight): ArcNight? = night.span?.let { span ->
            ArcNight(span.start, span.endInclusive, night.copy(theirs = false).looseMinutes, if (night.theirs) 1f else 0f, night.use.map { night.minute((it.first + it.last) / 2) })
        }

        /** One of two readings of a night: an estimate still, but with the very ends it would be agreed to. */
        fun reading(night: DrawnNight): ArcNight? = night.span?.let { ArcNight(it.start, it.endInclusive, 0.0, 0f) }
    }
}

/** Sky, land and arc. [taken], where words stand, and [night] are read while drawing, so that a drag or an animation redraws and does not recompose. */
fun Modifier.nightSky(
    p: Palette, fonts: Fonts, place: SkyPlace, lit: Boolean, labels: Set<Int>, labelSize: TextUnit = 0.sp, ground: Int = p.page,
    taken: () -> RectF? = { null }, night: () -> ArcNight?,
): Modifier = drawWithCache {
    val sky = SkyPainter(p, size.width, size.height, place.horizon, density)
    val painter = ArcPainter(p, place.arc, place.band, place.disc, density, fonts.regular)
    val written = labelSize.toPx()
    onDrawBehind {
        drawIntoCanvas { canvas ->
            val c = canvas.nativeCanvas
            sky.sky(c)
            sky.stars(c) { x, y -> hypot(x - place.arc.cx, y - place.arc.cy) > place.arc.radius - place.band }
            sky.land(c, lit = lit, ground = ground)
            val shown = night()
            painter.track(c, labels, written, listOfNotNull(shown?.onset, shown?.wake), taken())
            shown?.let {
                painter.night(c, it.onset, it.wake, it.loose, it.settled, it.use, it.strength)
                painter.moon(c, it.onset, it.settled, it.moonGrown)
                painter.sun(c, it.wake, it.settled, it.sunGrown)
            }
        }
    }
}

/** Rubik outside Compose, read once. */
@Composable
fun rememberFonts(): Fonts {
    val context = LocalContext.current.applicationContext
    return remember(context) { Fonts(context) }
}

/**
 * A sky with [head] written at its top. [sky] is told how much room that takes, because it grows with the phone's text size
 * and everything in the sky has to stay clear of it.
 */
@Composable
fun UnderHead(head: @Composable () -> Unit, sky: @Composable (Dp) -> Unit) = SubcomposeLayout { constraints ->
    // Read out before the sky, although the sky begins above it.
    val above = subcompose(0) { Box(Modifier.semantics { isTraversalGroup = true; traversalIndex = -1f }) { head() } }.map { it.measure(constraints.copy(minHeight = 0)) }
    val room = (above.maxOfOrNull { it.height } ?: 0).toDp()
    val below = subcompose(1) { sky(room) }.map { it.measure(constraints) }
    layout(constraints.maxWidth, below.maxOfOrNull { it.height } ?: 0) {
        below.forEach { it.place(0, 0) }
        above.forEach { it.place(0, 0) }
    }
}

/** Text in a picture grows with the phone's setting only as far as the picture allows, [most] times; inside the arc that is little, and the screen repeats it below. */
@Composable
fun skyScaled(size: Float, most: Float = 1.2f): TextUnit {
    val density = LocalDensity.current
    return with(density) { (size * density.fontScale.coerceAtMost(most)).dp.toSp() }
}

private fun <T> gentle() = spring<T>(dampingRatio = 0.75f, stiffness = Spring.StiffnessLow)

/**
 * The night on its arc over the hills, below [head] and with [middle] written inside it. Choosing another night slides the
 * moon and the sun to its times; a tap on Yes closes their rings and fills the band.
 */
@Composable
fun NightSky(night: DrawnNight?, height: Dp, head: Dp, modifier: Modifier = Modifier, lit: Boolean = false, middle: @Composable (SkyPlace) -> Unit) {
    val p = palette
    val fonts = rememberFonts()
    val axis = remember(night) { NightAxis.of(listOfNotNull(night)) }
    val shown = remember(night) { night?.let(ArcNight::of) }
    // With nothing to show the moon and the sun wait at the usual ends, unseen.
    val onset by animateFloatAsState((shown?.onset ?: (12 * 60.0)).toFloat(), gentle(), label = "onset")
    val wake by animateFloatAsState((shown?.wake ?: (19 * 60.0)).toFloat(), gentle(), label = "wake")
    val loose by animateFloatAsState((shown?.loose ?: 0.0).toFloat(), gentle(), label = "loose")
    val settled by animateFloatAsState(shown?.settled ?: 0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow), label = "settled")
    val hours = skyScaled(HOUR_SIZE)
    Sky(height, head, modifier, axis, middle = middle) { place, words ->
        nightSky(p, fonts, place, lit, HOURS, hours, taken = words) {
            shown?.copy(onset = onset.toDouble(), wake = wake.toDouble(), loose = loose.toDouble(), settled = settled.coerceIn(0f, 1f))
        }
    }
}

/** The four hours written inside the arc; the rest are dots. */
private val HOURS = setOf(18, 0, 6, 12)
const val HOUR_SIZE = 12f

/** A sky [height] high whose arc stays under [head], drawn by [draw], with [middle] standing on the middle of the arc; [draw] is told where that stands. */
@Composable
fun Sky(
    height: Dp, head: Dp, modifier: Modifier, axis: NightAxis, widest: Float = 142f, discDp: Float = 17f,
    middle: @Composable (SkyPlace) -> Unit, draw: @Composable Modifier.(SkyPlace, () -> RectF) -> Modifier,
) {
    val top = head + 2.dp
    BoxWithConstraints(modifier.fillMaxWidth().height(height)) {
        val density = LocalDensity.current
        val place = remember(maxWidth, height, top, axis, density, widest, discDp) { place(density, maxWidth, height, top, axis, widest, discDp) }
        var words by remember { mutableStateOf(IntSize.Zero) }
        Box(Modifier.fillMaxSize().draw(place) { RectF(place.arc.cx - words.width / 2f, place.foot - words.height, place.arc.cx + words.width / 2f, place.foot) })
        with(density) {
            Box(Modifier.height(place.foot.toDp()).align(Alignment.TopCenter).width(place.room.toDp()), contentAlignment = Alignment.BottomCenter) {
                Column(Modifier.onSizeChanged { words = it }, horizontalAlignment = Alignment.CenterHorizontally) { middle(place) }
            }
        }
    }
}

private fun place(density: Density, width: Dp, height: Dp, top: Dp, axis: NightAxis, widest: Float, discDp: Float) =
    with(density) { SkyPlace(width.toPx(), height.toPx(), top.toPx(), axis, this.density, widest, discDp) }

/** How long, large, and below it from when to when beside the same moon and sun that stand on the arc; or a [hint] in place of the times. */
@Composable
fun NightFigures(place: SkyPlace, night: DrawnNight, hint: String? = null) {
    val p = palette
    if (night.span == null) {
        LengthInside(place, night, listOf(night), LENGTH_SIZE, 0f)
        Spacer(Modifier.height(24.dp))
        return
    }
    // The line below the length grows only as its letters may, or large text would push the length up into the arc.
    val small = skyScaled(if (hint == null) 18f else 14f)
    val line = if (hint == null) 24f / 18 else 18f / 14
    val under = if (hint == null) 0.dp else 6.dp
    val above = with(LocalDensity.current) { small.toPx() * line + under.toPx() } - (place.foot - place.arc.cy)
    LengthInside(place, night, listOf(night), LENGTH_SIZE, above)
    if (hint != null) {
        Text(hint, color = Color(p.onSkySoft), style = MaterialTheme.typography.bodySmall.copy(fontSize = small, lineHeight = line.em))
        Spacer(Modifier.height(under))
        return
    }
    val times = MaterialTheme.typography.titleMedium.copy(fontSize = small, lineHeight = line.em)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Symbol(R.drawable.ic_moon, size = 17.dp, tint = p.moon)
        Text(clockText(night.onsetTs!!, night.offsetMinutes), color = Color(p.onSky), style = times, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Symbol(R.drawable.ic_sun, size = 18.dp, tint = p.sun)
        Text(clockText(night.wakeTs!!, night.offsetMinutes), color = Color(p.onSky), style = times, maxLines = 1)
    }
}

private const val LENGTH_SIZE = 46f

/**
 * The length of [night], or that there was no sleep, in the middle of its arc: [most] large where the arc leaves room for that.
 * Its line ends [above] the arc's middle, in pixels. [alike] are the nights whose lengths have to come out in one size.
 */
@Composable
fun LengthInside(place: SkyPlace, night: DrawnNight, alike: List<DrawnNight>, most: Float, above: Float) {
    val whole = skyScaled(most)
    val style = MaterialTheme.typography.displayLarge.copy(fontSize = whole, lineHeight = TextUnit.Unspecified)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val size = remember(place, alike, style, above, density) {
        val full = with(density) { whole.toPx() }
        val size = alike.minOf { each ->
            val laid = measurer.measure(lengthText(each), style, maxLines = 1)
            val wide = laid.size.width / full
            ArcNight.of(each)?.let { place.largest(full, wide, (laid.size.height - laid.firstBaseline) / full + Fonts.FIGURES, above, it) } ?: minOf(full, place.room / wide)
        }
        with(density) { size.toSp() }
    }
    Text(lengthText(night), color = Color(palette.onSky), style = style.copy(fontSize = size), maxLines = 1, softWrap = false)
}
