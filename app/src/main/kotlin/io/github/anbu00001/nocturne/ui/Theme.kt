package io.github.anbu00001.nocturne.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.anbu00001.nocturne.core.glance.SessionKind

// Dark only, on purpose: this app is mostly opened at night, and the screen is itself the light
// source it measures.
private val NightColors = darkColorScheme(
    primary = Color(0xFFB9B2E8),
    onPrimary = Color(0xFF1B1840),
    primaryContainer = Color(0xFF8E88BE),
    secondary = Color(0xFF8FB3C9),
    background = Color(0xFF0B0E17),
    onBackground = Color(0xFFE3E5EC),
    surface = Color(0xFF0B0E17),
    onSurface = Color(0xFFE3E5EC),
    surfaceVariant = Color(0xFF1A1F2C),
    onSurfaceVariant = Color(0xFFA3A9B8),
    outline = Color(0xFF5E6573),
    outlineVariant = Color(0xFF2A3040),
    surfaceContainer = Color(0xFF0B0E17),
    surfaceContainerHigh = Color(0xFF121624),
    error = Color(0xFFE8A3A3),
)

/** From the evening window on: less light, and none of it blue. */
private val EveningColors = darkColorScheme(
    primary = Color(0xFFE2A56B),
    onPrimary = Color(0xFF2A1A0B),
    primaryContainer = Color(0xFF8A6844),
    secondary = Color(0xFFC9A96E),
    background = Color(0xFF0D0A07),
    onBackground = Color(0xFFEFE3D6),
    surface = Color(0xFF0D0A07),
    onSurface = Color(0xFFEFE3D6),
    surfaceVariant = Color(0xFF231B14),
    onSurfaceVariant = Color(0xFFBCA68F),
    outline = Color(0xFF6B5846),
    outlineVariant = Color(0xFF33281E),
    surfaceContainer = Color(0xFF0D0A07),
    surfaceContainerHigh = Color(0xFF17110C),
    error = Color(0xFFE8A3A3),
)

private val base = Typography()
private val NocturneType = base.copy(
    // One number a screen is read from across the room.
    displayLarge = base.displayLarge.copy(fontSize = 80.sp, lineHeight = 88.sp, fontWeight = FontWeight.Light, letterSpacing = (-0.035).em),
    displaySmall = base.displaySmall.copy(fontSize = 38.sp, lineHeight = 46.sp, fontWeight = FontWeight.Light, letterSpacing = (-0.02).em),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Normal),
)

@Composable
fun NocturneTheme(evening: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (evening) EveningColors else NightColors, typography = NocturneType, content = content)
}

fun kindColor(kind: SessionKind): Color = when (kind) {
    SessionKind.GLANCE_NO_UNLOCK -> Color(0xFF7C8FB0)
    SessionKind.GLANCE_UNLOCKED -> Color(0xFFA99FE0)
    SessionKind.LOCKED_EXTENDED -> Color(0xFF5E6573)
    SessionKind.SHORT -> Color(0xFFC9A96E)
    SessionKind.EXTENDED -> Color(0xFFD9826B)
}

/** Something that wants reading once and is nobody's fault (the laptop has gone quiet): amber, the widget's colour for it too. */
val Attention = Color(0xFFC9A96E)
