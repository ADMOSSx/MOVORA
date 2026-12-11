package com.admoss.movora.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.admoss.movora.data.ThemeMode

/** MOVORA's shared Figma look: charcoal cinema surfaces and a vivid vermilion accent. Dark is the default; light is optional. */
object MovoraColors {
    val Ink = Color(0xFF131313)
    val Surface = Color(0xFF191919)
    val SurfaceHigh = Color(0xFF222222)
    val Amber = Color(0xFFFF3D00)
    val OnAmber = Color.White
    val Muted = Color(0xFFCBC8C8)
    val Danger = Color(0xFFFF6B6B)
    val Success = Color(0xFF5BD68A)
}

private val DarkScheme = darkColorScheme(
    primary = MovoraColors.Amber, onPrimary = MovoraColors.OnAmber,
    primaryContainer = Color(0xFF4A1D12), onPrimaryContainer = Color(0xFFFFDAD0),
    secondary = Color(0xFFCBC8C8), onSecondary = MovoraColors.Ink,
    secondaryContainer = Color(0xFF3A2924), onSecondaryContainer = Color(0xFFFFDAD0),
    background = Color(0xFF131313), onBackground = Color(0xFFF8F8F8),
    surface = Color(0xFF131313), onSurface = Color(0xFFF8F8F8),
    surfaceVariant = Color(0xFF202020), onSurfaceVariant = Color(0xFFCBC8C8),
    surfaceContainerLow = Color(0xFF171717), surfaceContainer = Color(0xFF1D1D1D),
    surfaceContainerHigh = Color(0xFF242424), surfaceContainerHighest = Color(0xFF2A2A2A),
    error = MovoraColors.Danger, outline = Color(0xFF5A5A5A), outlineVariant = Color(0xFF383838),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF8A5100), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE2B8), onPrimaryContainer = Color(0xFF2C1800),
    secondary = Color(0xFF5A5A70), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE2B8), onSecondaryContainer = Color(0xFF2C1800),
    background = Color(0xFFF8F8FB), onBackground = Color(0xFF14141A),
    surface = Color(0xFFF8F8FB), onSurface = Color(0xFF14141A),
    surfaceVariant = Color(0xFFEBEBF1), onSurfaceVariant = Color(0xFF565669),
    surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF1F1F6), surfaceContainerHighest = Color(0xFFEBEBF1),
    error = Color(0xFFB3261E), outline = Color(0xFFB9B9C8), outlineVariant = Color(0xFFDEDEE6),
)

private val MovoraShapes = Shapes(
    small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp),
)

private val MovoraTypography = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = 3.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, letterSpacing = (-0.5).sp),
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
    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, typography = MovoraTypography, shapes = MovoraShapes, content = content)
}
