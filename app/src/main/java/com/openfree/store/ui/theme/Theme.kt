package com.openfree.store.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.openfree.store.model.ThemeMode

@Immutable
data class OpenFreeColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val navBar: Color,
    val cardBorder: Color,
    val accent: Color,
    val accentTeal: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val trustBg: Color,
    val trustBorder: Color,
    val trustTitle: Color,
    val trustSubtitle: Color,
    val warning: Color,
    val error: Color,
    val errorBg: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val heroText: Color,
    val heroSubtext: Color,
    val star: Color
)

private val DarkOpenFreeColors = OpenFreeColors(
    isDark = true,
    background = Color(0xFF070812),
    surface = Color(0xFF111322),
    surfaceElevated = Color(0xFF1A1D33),
    navBar = Color(0xFF0C0E1B),
    cardBorder = Color(0xFF252946),
    accent = Color(0xFF7B5CFF),
    accentTeal = Color(0xFF00D4B4),
    onAccent = Color.White,
    textPrimary = Color(0xFFF5F6FC),
    textSecondary = Color(0xFFCBCEE3),
    textMuted = Color(0xFF9498B8),
    trustBg = Color(0xFF0B2523),
    trustBorder = Color(0xFF165047),
    trustTitle = Color(0xFFEFFFFB),
    trustSubtitle = Color(0xFFB3E8DC),
    warning = Color(0xFFFFB74D),
    error = Color(0xFFFF6E7F),
    errorBg = Color(0xFF2B131B),
    heroStart = Color(0xFF421EC4),
    heroEnd = Color(0xFF078791),
    heroText = Color.White,
    heroSubtext = Color(0xFFE7EAFF),
    star = Color(0xFFFFC107)
)

private val LightOpenFreeColors = OpenFreeColors(
    isDark = false,
    background = Color(0xFFF4F6FC),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFECEFF9),
    navBar = Color(0xFFFFFFFF),
    cardBorder = Color(0xFFDDE2F1),
    accent = Color(0xFF5B35E5),
    accentTeal = Color(0xFF008F7A),
    onAccent = Color.White,
    textPrimary = Color(0xFF111322),
    textSecondary = Color(0xFF393D57),
    textMuted = Color(0xFF606582),
    trustBg = Color(0xFFE4F6F2),
    trustBorder = Color(0xFFB0E2D6),
    trustTitle = Color(0xFF0A443A),
    trustSubtitle = Color(0xFF205B50),
    warning = Color(0xFFC77700),
    error = Color(0xFFC62839),
    errorBg = Color(0xFFFDECEF),
    heroStart = Color(0xFF4E27CA),
    heroEnd = Color(0xFF088C91),
    heroText = Color.White,
    heroSubtext = Color(0xFFECEEFF),
    star = Color(0xFFE09F00)
)

val LocalOpenFreeColors = staticCompositionLocalOf { DarkOpenFreeColors }

private val OpenFreeTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 34.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, lineHeight = 14.sp)
)

@Composable
fun OpenFreeTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
        ThemeMode.System -> isSystemInDarkTheme()
    }
    val palette = if (isDark) DarkOpenFreeColors else LightOpenFreeColors
    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            secondary = palette.accentTeal,
            onSecondary = Color(0xFF04221D),
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.cardBorder,
            error = palette.error
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            secondary = palette.accentTeal,
            onSecondary = Color.White,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.cardBorder,
            error = palette.error
        )
    }

    CompositionLocalProvider(LocalOpenFreeColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = OpenFreeTypography,
            content = content
        )
    }
}
