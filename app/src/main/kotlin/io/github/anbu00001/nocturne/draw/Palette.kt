package io.github.anbu00001.nocturne.draw

/**
 * Every colour of one look, as android.graphics ints: the widgets have no Compose and must not differ from the app.
 *
 * Two times of day and one sky. By day the page is morning light with mulberry ink, or its dark sister while the phone is in
 * dark mode. From the evening window on it is lamplight whatever the phone says: ambers on brown, dim and lower in blue than
 * the day, because evening light is what this app is about. PaletteTest holds every pair used for text to 4.5:1 and every
 * mark that carries data to 3:1.
 */
class Palette private constructor(
    /** The page, and the near hill, which runs into it. */
    val page: Int,
    val ink: Int,
    val soft: Int,
    /** A quiet surface on the page, and the one of them that is chosen. */
    val lane: Int,
    val laneOn: Int,
    val nav: Int,
    val accent: Int,
    val onAccent: Int,
    val tonal: Int,
    val onTonal: Int,
    /** Wants reading once and is nobody's fault. */
    val attention: Int,
    val error: Int,

    /** Sleep as a column, from the evening end to the morning end, and the usual hours behind it. */
    val pillFrom: Int,
    val pillTo: Int,
    val glow: Int,

    /** From overhead to the horizon. */
    val sky: IntArray,
    val dawn: Int,
    val onSky: Int,
    val onSkySoft: Int,
    val star: Int,
    val moon: Int,
    val sun: Int,
    /** Sleep as an arc, from moon to sun, and the hours without it. */
    val bandFrom: Int,
    val bandTo: Int,
    val track: Int,
    val hillFrom: Int,
    val hillTo: Int,
    val house: Int,
    val window: Int,

    /** Skin of a face by how good the day was, 1 to 5. The mouth says it too, so the colour is never alone. */
    val faces: IntArray,
    val evening: Boolean = false,
    val light: Boolean = false,
) {
    /** Lines of a face, dark on every skin. */
    val faceInk: Int get() = FACE_INK

    companion object {
        private const val FACE_INK = 0xFF3A2036.toInt()

        private fun rgb(hex: Int) = hex or (0xFF shl 24)

        val DAY = Palette(
            page = rgb(0xFDF1EC), ink = rgb(0x3A2036), soft = rgb(0x735868), lane = rgb(0xF6E2DE), laneOn = rgb(0xFFFFFF), nav = rgb(0xF9E7E3),
            accent = rgb(0x713A63), onAccent = rgb(0xFFF6EE), tonal = rgb(0xF0D9DF), onTonal = rgb(0x5C2C52), attention = rgb(0x8F4A12), error = rgb(0xA3283A),
            pillFrom = rgb(0x85538F), pillTo = rgb(0xAD5531), glow = rgb(0xF6C9A6),
            sky = intArrayOf(rgb(0x33203F), rgb(0x5A3158), rgb(0xA24E67), rgb(0xF2AC80)), dawn = rgb(0xFFB876),
            onSky = rgb(0xFFF3E4), onSkySoft = rgb(0xF0DCE0), star = rgb(0xFFF3E4), moon = rgb(0xF7E9CC), sun = rgb(0xFFBC55),
            bandFrom = rgb(0xEADDF0), bandTo = rgb(0xFFC870), track = 0x33FFF0E4,
            hillFrom = rgb(0x8C4A63), hillTo = rgb(0xD98C7C), house = rgb(0x5E3050), window = rgb(0xFFCF7A),
            faces = intArrayOf(rgb(0xC9A3B8), rgb(0xD9AFAE), rgb(0xE8BE9E), rgb(0xF2C987), rgb(0xF8D06A)),
            light = true,
        )

        /** Daytime on a phone in dark mode: the same sky over a deep plum page. */
        val DARK = Palette(
            page = rgb(0x2A1A2E), ink = rgb(0xF8E8E2), soft = rgb(0xC7A8BC), lane = rgb(0x3A2740), laneOn = rgb(0x503858), nav = rgb(0x33203A),
            accent = rgb(0xEDB0C4), onAccent = rgb(0x3B1730), tonal = rgb(0x4D3253), onTonal = rgb(0xF6D6E2), attention = rgb(0xF2B968), error = rgb(0xF2A3A3),
            pillFrom = rgb(0xCBA2DC), pillTo = rgb(0xF2A269), glow = rgb(0x6B4560),
            sky = DAY.sky, dawn = DAY.dawn, onSky = DAY.onSky, onSkySoft = DAY.onSkySoft, star = DAY.star, moon = DAY.moon, sun = DAY.sun,
            bandFrom = DAY.bandFrom, bandTo = DAY.bandTo, track = DAY.track,
            hillFrom = rgb(0x7E4260), hillTo = rgb(0x9C5A66), house = rgb(0x3E2142), window = DAY.window,
            faces = DAY.faces,
        )

        /** From the evening window until the usual waking: lamplight. */
        val EVENING = Palette(
            page = rgb(0x261913), ink = rgb(0xF0DBB8), soft = rgb(0xC4A98B), lane = rgb(0x38251C), laneOn = rgb(0x4D3324), nav = rgb(0x2F1E17),
            accent = rgb(0xDFA25C), onAccent = rgb(0x2B180A), tonal = rgb(0x4A3022), onTonal = rgb(0xF0CE9E), attention = rgb(0xE9B25E), error = rgb(0xEFA28C),
            pillFrom = rgb(0xE3C48F), pillTo = rgb(0xDD8C46), glow = rgb(0x6A4128),
            sky = intArrayOf(rgb(0x1E1314), rgb(0x38201C), rgb(0x6B3526), rgb(0xA65C31)), dawn = rgb(0xB9682F),
            onSky = rgb(0xF3E0C0), onSkySoft = rgb(0xCDB192), star = rgb(0xDCC298), moon = rgb(0xEED8A8), sun = rgb(0xE99B4A),
            bandFrom = rgb(0xEBD3A4), bandTo = rgb(0xE19448), track = 0x29F0DBB8,
            hillFrom = rgb(0x52291F), hillTo = rgb(0x3B2119), house = rgb(0x1F120E), window = rgb(0xF0AC55),
            faces = intArrayOf(rgb(0xB58E97), rgb(0xC69A8F), rgb(0xD6A881), rgb(0xE0B36E), rgb(0xE8BD58)),
            evening = true,
        )

        fun of(evening: Boolean, dark: Boolean): Palette = if (evening) EVENING else if (dark) DARK else DAY
    }
}

/** [color] with its alpha scaled by [by], 0..1. */
internal fun faded(color: Int, by: Float): Int = (color and 0xFFFFFF) or (((color ushr 24) * by.coerceIn(0f, 1f)).toInt() shl 24)
