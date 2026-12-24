package io.github.anbu00001.nocturne.draw

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** WCAG 2.2 relative luminance and contrast of opaque colours. */
fun luminance(color: Int): Double {
    fun channel(shift: Int) = ((color ushr shift and 0xFF) / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}

fun contrast(a: Int, b: Int): Double {
    val one = luminance(a)
    val other = luminance(b)
    return (maxOf(one, other) + 0.05) / (minOf(one, other) + 0.05)
}

/** [color] with its alpha, as it is seen on [under]. */
fun over(color: Int, under: Int): Int = mixed(under, color or (0xFF shl 24), (color ushr 24) / 255f) or (0xFF shl 24)

/** The promise in Palette's comment: 4.5 to 1 for every pair used as text, 3 to 1 for every mark that carries data. */
class PaletteTest {
    private val looks = mapOf("day" to Palette.DAY, "dark" to Palette.DARK, "evening" to Palette.EVENING)

    private fun assertAll(least: Double, pairs: (Palette) -> List<Triple<String, Int, Int>>) {
        val low = looks.flatMap { (look, p) -> pairs(p).map { (name, a, b) -> "$look, $name" to contrast(a, b) } }.filter { it.second < least }
        assertTrue(low.joinToString("\n", "\n") { "${it.first}: %.2f".format(it.second) }, low.isEmpty())
    }

    @Test
    fun everyTextReads() = assertAll(4.5) { p ->
        val grounds = listOf("page" to p.page, "lane" to p.lane, "bar" to p.nav, "chosen lane" to p.laneOn)
        grounds.flatMap { (name, ground) -> listOf(Triple("ink on $name", p.ink, ground), Triple("soft on $name", p.soft, ground)) } +
            listOf("page" to p.page, "lane" to p.lane).flatMap { (name, ground) ->
                listOf(Triple("accent on $name", p.accent, ground), Triple("attention on $name", p.attention, ground), Triple("error on $name", p.error, ground))
            } +
            listOf(
                Triple("a main button", p.onAccent, p.accent), Triple("a quiet button", p.onTonal, p.tonal), Triple("a widget's main button", p.faceInk, p.sun),
                Triple("night's own dark", p.onSky, p.sky[0]), Triple("night's own dark, soft", p.onSkySoft, p.sky[0]),
                Triple("high sky", p.onSky, p.sky[1]), Triple("high sky, soft", p.onSkySoft, p.sky[1]),
            )
    }

    @Test
    fun everyMarkThatCarriesDataIsSeen() = assertAll(3.0) { p ->
        listOf(
            Triple("sleep's evening end", p.pillFrom, p.lane), Triple("sleep's morning end", p.pillTo, p.lane),
            Triple("sleep's evening end on the page", p.pillFrom, p.page), Triple("sleep's morning end on the page", p.pillTo, p.page),
            Triple("the arc, moon end", p.bandFrom, p.sky[1]), Triple("the arc, sun end", p.bandTo, p.sky[1]),
            Triple("the moon", p.moon, p.sky[0]), Triple("the sun", p.sun, p.sky[0]),
            Triple("a symbol on a lane", p.accent, p.lane),
        ) + p.faces.mapIndexed { i, skin -> Triple("a face's lines, day ${i + 1}", p.faceInk, skin) }
    }

    /** The usual hours lie behind the nights: seen, and never so strong that a night drawn on them is lost. */
    @Test
    fun nightsStandOutFromTheUsualHours() = assertAll(3.0) { p ->
        val glow = over(faded(p.glow, 0.72f), p.page)
        listOf(Triple("evening end", p.pillFrom, glow), Triple("morning end", p.pillTo, glow))
    }

    /** Hollow means estimated, so an outline has to stand out from the tint inside it too, and not only from what lies outside. */
    @Test
    fun anEstimateIsSeenToBeHollow() = assertAll(3.0) { p ->
        val grounds = listOf("page" to p.page, "lane" to p.lane, "chosen lane" to p.laneOn, "usual hours" to over(faded(p.glow, 0.72f), p.page))
        grounds.flatMap { (name, ground) ->
            listOf("evening end" to p.pillFrom, "morning end" to p.pillTo).map { (end, color) -> Triple("$end on $name", color, over(faded(color, ColumnPainter.HOLLOW), ground)) }
        }
    }

    /** Evening light is what this app is about: none of the evening's colours may be bluer than a warm white lamp. */
    @Test
    fun theEveningHoldsNextToNoBlue() {
        fun linear(color: Int, shift: Int) = ((color ushr shift and 0xFF) / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        val p = Palette.EVENING
        val all = listOf(p.page, p.ink, p.soft, p.lane, p.laneOn, p.nav, p.accent, p.tonal, p.onTonal, p.pillFrom, p.pillTo, p.glow, p.dawn, p.onSky, p.onSkySoft, p.star, p.moon, p.sun, p.bandFrom, p.bandTo, p.hillFrom, p.hillTo, p.house, p.window) + p.sky.toList()
        for (color in all) assertTrue("#%06X".format(color and 0xFFFFFF), linear(color, 0) <= 0.75 * linear(color, 16))
        assertTrue("the evening page is darker than either day page is light", luminance(p.page) < 0.02)
    }
}
