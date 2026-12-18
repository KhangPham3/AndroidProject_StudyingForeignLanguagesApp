package com.dnc.ailang.presentation.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dnc.ailang.R

/**
 * Airy Pearl & Cobalt — soft, youthful modern-tech design palette.
 */
object AilangPalette {
    val PearlCanvas = Color(0xFFF5F7FB)
    val PureWhite = Color(0xFFFFFFFF)
    val SoftMist = Color(0xFFEEF3FA)
    val SoftBorder = Color(0xFFE8EEF5)

    val Cobalt = Color(0xFF2563EB)
    val SkyBlue = Color(0xFF0EA5E9)
    val SoftCobaltBg = Color(0xFFEFF6FF)
    val SoftSkyBg = Color(0xFFF0F9FF)
    val SkyInk = Color(0xFF0369A1)

    val Mint = Color(0xFF10B981)
    val MintBg = Color(0xFFECFDF5)
    val MintInk = Color(0xFF047857)

    val Amber = Color(0xFFF59E0B)
    val AmberBg = Color(0xFFFFFBEB)
    val AmberInk = Color(0xFFB45309)

    val Coral = Color(0xFFF43F5E)
    val CoralBg = Color(0xFFFFF1F2)
    val CoralInk = Color(0xFFBE123C)

    val SlateInk = Color(0xFF0F172A)
    val MutedSlate = Color(0xFF64748B)
}

val IpaFontFamily = FontFamily(
    Font(R.font.dejavu_sans, FontWeight.Normal),
)

private val LightColorScheme = lightColorScheme(
    primary = AilangPalette.Cobalt,
    onPrimary = Color.White,
    primaryContainer = AilangPalette.SoftCobaltBg,
    onPrimaryContainer = AilangPalette.Cobalt,
    secondary = AilangPalette.Mint,
    onSecondary = Color.White,
    secondaryContainer = AilangPalette.MintBg,
    onSecondaryContainer = AilangPalette.MintInk,
    tertiary = AilangPalette.SkyBlue,
    onTertiary = Color.White,
    tertiaryContainer = AilangPalette.SoftSkyBg,
    onTertiaryContainer = AilangPalette.SkyInk,
    background = AilangPalette.PearlCanvas,
    onBackground = AilangPalette.SlateInk,
    surface = AilangPalette.PureWhite,
    onSurface = AilangPalette.SlateInk,
    surfaceVariant = AilangPalette.SoftMist,
    onSurfaceVariant = AilangPalette.MutedSlate,
    outline = AilangPalette.SoftBorder,
    outlineVariant = AilangPalette.SoftBorder,
    error = AilangPalette.Coral,
    onError = Color.White,
    errorContainer = AilangPalette.CoralBg,
    onErrorContainer = AilangPalette.CoralInk,
)

private val AilangTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

private val AilangShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun AilangTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        typography = AilangTypography,
        shapes = AilangShapes,
        content = content,
    )
}
