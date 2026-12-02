package com.nanoterm.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nanoterm.app.settings.ThemeMode

object NtColors {
    val Accent = Color(0xFFE5484D)
    val AccentDark = Color(0xFFC1353A)
    // Near-black base (9droid-inspired #0A0A0C) with layered, slightly cool surfaces.
    val Background = Color(0xFF0A0A0C)
    val Surface = Color(0xFF111114)
    val SurfaceHigh = Color(0xFF18181D)
    val Border = Color(0xFF232329)
    val Text = Color(0xFFF2F2F3)
    val TextMuted = Color(0xFF9BA1A6)
    val Success = Color(0xFF46A758)
    val Warning = Color(0xFFF5A524)
}

private val Dark = darkColorScheme(
    primary = NtColors.Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3B1517),
    onPrimaryContainer = Color(0xFFFFDAD9),
    secondary = Color(0xFFB8BEC4),
    onSecondary = Color(0xFF111315),
    background = NtColors.Background,
    onBackground = NtColors.Text,
    surface = NtColors.Background,
    onSurface = NtColors.Text,
    surfaceVariant = NtColors.SurfaceHigh,
    onSurfaceVariant = NtColors.TextMuted,
    surfaceContainerLowest = NtColors.Background,
    surfaceContainerLow = NtColors.Surface,
    surfaceContainer = NtColors.Surface,
    surfaceContainerHigh = NtColors.SurfaceHigh,
    surfaceContainerHighest = Color(0xFF202026),
    outline = NtColors.Border,
    outlineVariant = Color(0xFF1A1A1F),
    error = Color(0xFFFF6369),
)

private val Light = lightColorScheme(
    primary = NtColors.AccentDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDAD9),
    onPrimaryContainer = Color(0xFF410006),
    background = Color(0xFFF7F7F8),
    onBackground = Color(0xFF16181B),
    surface = Color(0xFFF7F7F8),
    onSurface = Color(0xFF16181B),
    surfaceVariant = Color(0xFFECEDEF),
    onSurfaceVariant = Color(0xFF5B6168),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF0F1F3),
    surfaceContainerHigh = Color(0xFFE8E9EC),
    outline = Color(0xFFD5D7DB),
)

val Mono = FontFamily.Monospace

private val Type = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp, lineHeight = 40.sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = TextStyle(fontFamily = Mono, fontSize = 11.sp),
    )
}

@Composable
fun NanoTermTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
}
