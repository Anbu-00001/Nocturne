package io.github.anbu00001.nocturne.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.draw.Palette
import io.github.anbu00001.nocturne.draw.mixed

/** The colours in force, for everything Material's own scheme has no word for: the sky, sleep, a face. */
val LocalPalette = staticCompositionLocalOf { Palette.DAY }

val palette: Palette
    @Composable @ReadOnlyComposable
    get() = LocalPalette.current

/** Rubik: round and sturdy, and its figures are easy to tell apart. SIL Open Font License, assets/rubik_OFL.txt. */
private val Rubik = FontFamily(
    Font(R.font.rubik_regular, FontWeight.Normal),
    Font(R.font.rubik_medium, FontWeight.Medium),
    Font(R.font.rubik_bold, FontWeight.Bold),
)

private val base = Typography()

private fun TextStyle.rubik(weight: FontWeight = FontWeight.Normal) = copy(fontFamily = Rubik, fontWeight = weight)

private val NocturneType = Typography(
    // The night's length, once a screen.
    displayLarge = base.displayLarge.rubik(FontWeight.Bold).copy(fontSize = 46.sp, lineHeight = 52.sp, letterSpacing = (-0.02).em),
    displayMedium = base.displayMedium.rubik(FontWeight.Bold),
    displaySmall = base.displaySmall.rubik(FontWeight.Bold).copy(fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.01).em),
    headlineLarge = base.headlineLarge.rubik(FontWeight.Medium),
    headlineMedium = base.headlineMedium.rubik(FontWeight.Medium),
    headlineSmall = base.headlineSmall.rubik(FontWeight.Medium).copy(fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = base.titleLarge.rubik(FontWeight.Medium).copy(fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = base.titleMedium.rubik(FontWeight.Medium).copy(fontSize = 17.sp, letterSpacing = 0.em),
    titleSmall = base.titleSmall.rubik(FontWeight.Medium).copy(fontSize = 15.sp, letterSpacing = 0.em),
    bodyLarge = base.bodyLarge.rubik().copy(letterSpacing = 0.em),
    bodyMedium = base.bodyMedium.rubik().copy(fontSize = 15.sp, lineHeight = 22.sp, letterSpacing = 0.em),
    bodySmall = base.bodySmall.rubik().copy(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.em),
    labelLarge = base.labelLarge.rubik(FontWeight.Medium).copy(fontSize = 15.sp, letterSpacing = 0.em),
    labelMedium = base.labelMedium.rubik().copy(fontSize = 13.sp, letterSpacing = 0.em),
    labelSmall = base.labelSmall.rubik().copy(fontSize = 12.sp, letterSpacing = 0.em),
)

/** Material's roles filled from [p], so that its switches, dialogs and clock dials belong to the same look. */
private fun scheme(p: Palette) = with(p) {
    fun Int.c() = Color(this)
    val outline = mixed(page, soft, 0.8f).c()
    val hairline = mixed(page, soft, 0.22f).c()
    (if (light) lightColorScheme() else darkColorScheme()).copy(
        primary = accent.c(), onPrimary = onAccent.c(), primaryContainer = tonal.c(), onPrimaryContainer = onTonal.c(),
        secondary = accent.c(), onSecondary = onAccent.c(), secondaryContainer = tonal.c(), onSecondaryContainer = onTonal.c(),
        tertiary = pillTo.c(), onTertiary = page.c(), tertiaryContainer = tonal.c(), onTertiaryContainer = onTonal.c(),
        background = page.c(), onBackground = ink.c(), surface = page.c(), onSurface = ink.c(),
        surfaceVariant = lane.c(), onSurfaceVariant = soft.c(), surfaceTint = accent.c(),
        surfaceContainerLowest = page.c(), surfaceContainerLow = page.c(), surfaceContainer = nav.c(),
        surfaceContainerHigh = mixed(page, laneOn, 0.7f).c(), surfaceContainerHighest = lane.c(),
        outline = outline, outlineVariant = hairline, error = error.c(), onError = page.c(),
    )
}

/** Whether the day's colours are the dark ones: the phone's own setting, unless another was chosen in Settings. */
enum class DayColours {
    PHONE, LIGHT, DARK;

    fun dark(phoneIsDark: Boolean): Boolean = when (this) {
        PHONE -> phoneIsDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        private const val KEY = "dayColours"

        fun of(context: Context): DayColours {
            val stored = context.getSharedPreferences(NocturneApp.PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            return entries.firstOrNull { it.name == stored } ?: PHONE
        }

        fun set(context: Context, colours: DayColours) =
            context.getSharedPreferences(NocturneApp.PREFS, Context.MODE_PRIVATE).edit().putString(KEY, colours.name).apply()
    }
}

/** The look for a widget or a notification, which have no theme to ask. */
fun paletteFor(context: Context, evening: Boolean): Palette {
    val phoneIsDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    return Palette.of(evening, DayColours.of(context).dark(phoneIsDark))
}

@Composable
fun NocturneTheme(evening: Boolean = false, dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = Palette.of(evening, dark)
    val scheme = remember(colors) { scheme(colors) }
    CompositionLocalProvider(LocalPalette provides colors) {
        MaterialTheme(colorScheme = scheme, typography = NocturneType, content = content)
    }
}

/** Rubik for the pictures, which are drawn without Compose. */
class Fonts(context: Context) {
    val regular: Typeface = context.resources.getFont(R.font.rubik_regular)
    val medium: Typeface = context.resources.getFont(R.font.rubik_medium)
    val bold: Typeface = context.resources.getFont(R.font.rubik_bold)

    companion object {
        /** How high Rubik's figures stand, for each unit of their size. */
        const val FIGURES = 0.72f
    }
}
