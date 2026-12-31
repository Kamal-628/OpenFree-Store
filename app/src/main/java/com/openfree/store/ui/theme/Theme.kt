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
    background = Color(0xFF0A0A12),
    surface = Color(0xFF151522),
    surfaceElevated = Color(0xFF1D1D2F),
    navBar = Color(0xFF10101C),
    cardBorder = Color(0xFF26263D),
    accent = Color(0xFF8B5CFF),
    accentTeal = Color(0xFF00C2A8),
    onAccent = Color.White,
    textPrimary = Color(0xFFF3F3FA),
    textSecondary = Color(0xFFC8C8DC),
    textMuted = Color(0xFF9898B2),
    trustBg = Color(0xFF0D2823),
    trustBorder = Color(0xFF174B40),
    trustTitle = Color(0xFFEFFFFB),
    trustSubtitle = Color(0xFFB5E6DA),
    warning = Color(0xFFFFB74D),
    error = Color(0xFFFF7A85),
    errorBg = Color(0xFF2C151B),
    heroStart = Color(0xFF3E1EA1),
    heroEnd = Color(0xFF0A7D82),
    heroText = Color.White,
    heroSubtext = Color(0xFFE6E6FF),
    star = Color(0xFFFFC107)
)

private val LightOpenFreeColors = OpenFreeColors(
    isDark = false,
    background = Color(0xFFF4F5FB),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFEDEFF8),
    navBar = Color(0xFFFFFFFF),
    cardBorder = Color(0xFFE1E4F0),
    accent = Color(0xFF6639E6),
    accentTeal = Color(0xFF008B7A),
    onAccent = Color.White,
    textPrimary = Color(0xFF151524),
    textSecondary = Color(0xFF3E3E56),
    textMuted = Color(0xFF63637E),
    trustBg = Color(0xFFE6F6F2),
    trustBorder = Color(0xFFB4E2D6),
    trustTitle = Color(0xFF0B463B),
    trustSubtitle = Color(0xFF245E53),
    warning = Color(0xFFC77700),
    error = Color(0xFFC62839),
    errorBg = Color(0xFFFDECEF),
    heroStart = Color(0xFF532BC8),
    heroEnd = Color(0xFF0D8B8E),
    heroText = Color.White,
    heroSubtext = Color(0xFFEAEBFF),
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
