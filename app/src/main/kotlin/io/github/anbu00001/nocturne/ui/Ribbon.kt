package io.github.anbu00001.nocturne.ui

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.anbu00001.nocturne.core.ribbon.RibbonAxis
import io.github.anbu00001.nocturne.core.ribbon.RibbonNight
import io.github.anbu00001.nocturne.core.ribbon.RibbonShape

@Composable
fun Ribbon(night: RibbonNight?, axis: RibbonAxis, height: Dp, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val colors = ribbonColors(color)
    val shape = night?.let { RibbonShape.of(it, axis) }
    Canvas(modifier.fillMaxWidth().height(height)) { drawRibbon(shape, colors) }
}

@Composable
fun ribbonColors(sleep: Color = MaterialTheme.colorScheme.primary) = RibbonColors(
    track = MaterialTheme.colorScheme.surfaceVariant.toArgb(),
    sleep = sleep.toArgb(),
    mark = MaterialTheme.colorScheme.background.toArgb(),
)

fun DrawScope.drawRibbon(shape: RibbonShape?, colors: RibbonColors) = drawIntoCanvas { canvas ->
    RibbonPainter.draw(canvas.nativeCanvas, RectF(0f, 0f, size.width, size.height), shape, colors, minOf(size.height / 2, 14.dp.toPx()), density)
}

/** The hours under a ribbon. At large text sizes every second one is left out before any two would touch. */
@Composable
fun HourAxis(axis: RibbonAxis, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val lineHeight = with(LocalDensity.current) { measurer.measure("00", style).size.height.toDp() }
    Canvas(modifier.fillMaxWidth().height(lineHeight)) {
        val labels = axis.hours.map { (hour, at) -> measurer.measure("%02d".format(hour), style) to at }
        val widest = labels.maxOf { it.first.size.width }
        val every = if (widest * 1.8f * labels.size > size.width) 2 else 1
        labels.forEachIndexed { i, (layout, at) ->
            if (i % every != 0) return@forEachIndexed
            val left = (at * size.width - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
            drawText(layout, topLeft = Offset(left, 0f))
        }
    }
}
