package com.admoss.movora.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.admoss.movora.data.ThemeMode

/** The MOVORA look: near-black cinema surfaces with a warm amber accent. Dark is the default; light is optional. */
object MovoraColors {
    val Ink = Color(0xFF0D0D12)
    val Surface = Color(0xFF15151C)
    val SurfaceHigh = Color(0xFF1E1E28)
    val Amber = Color(0xFFFFB547)
    val OnAmber = Color(0xFF1A1200)
    val Muted = Color(0xFF9A9AB0)
    val Danger = Color(0xFFFF6B6B)
    val Success = Color(0xFF5BD68A)
}

private val DarkScheme = darkColorScheme(
    primary = MovoraColors.Amber, onPrimary = MovoraColors.OnAmber,
    secondary = Color(0xFFB9B9CC), onSecondary = MovoraColors.Ink,
    background = MovoraColors.Ink, onBackground = Color(0xFFF2F2F7),
    surface = MovoraColors.Surface, onSurface = Color(0xFFF2F2F7),
    surfaceVariant = MovoraColors.SurfaceHigh, onSurfaceVariant = MovoraColors.Muted,
    error = MovoraColors.Danger, outline = Color(0xFF3A3A48),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF9A5B00), onPrimary = Color.White,
    secondary = Color(0xFF5A5A70), onSecondary = Color.White,
    background = Color(0xFFFAF8F4), onBackground = Color(0xFF14141A),
    surface = Color.White, onSurface = Color(0xFF14141A),
    surfaceVariant = Color(0xFFEFEAE0), onSurfaceVariant = Color(0xFF5E5E70),
    error = Color(0xFFB3261E), outline = Color(0xFFCFC8BC),
)

private val MovoraTypography = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = 1.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.4.sp),
)

@Composable
fun MovoraTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, typography = MovoraTypography, content = content)
}
