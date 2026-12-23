package com.dnc.ailang.presentation.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dnc.ailang.R
import com.dnc.ailang.data.audio.UiSoundManager
import com.dnc.ailang.data.local.AccentPreset
import com.dnc.ailang.data.local.UiPreferences
import com.dnc.ailang.data.local.UiPreferencesStore

@Immutable
data class AilangColors(
    val isDark: Boolean,
    val pearlCanvas: Color,
    val pureWhite: Color,
    val softMist: Color,
    val softBorder: Color,
    val dividerLine: Color,
    val cobaltDeep: Color,
    val cobalt: Color,
    val skyBlue: Color,
    val softCobaltBg: Color,
    val softSkyBg: Color,
    val skyInk: Color,
    val indigo: Color,
    val indigoBg: Color,
    val indigoInk: Color,
    val teal: Color,
    val tealBg: Color,
    val tealInk: Color,
    val mint: Color,
    val mintBg: Color,
    val mintInk: Color,
    val amber: Color,
    val amberBg: Color,
    val amberInk: Color,
    val coral: Color,
    val coralBg: Color,
    val coralInk: Color,
    val slateInk: Color,
    val mutedSlate: Color,
)

fun ailangColorsFor(darkTheme: Boolean, accentPreset: AccentPreset): AilangColors {
    return if (darkTheme) {
        val primary = Color(accentPreset.darkPrimary)
        val deep = Color(accentPreset.darkDeep)
        val secondary = Color(accentPreset.darkSecondary)
        AilangColors(
            isDark = true,
            pearlCanvas = Color(0xFF141311),
            pureWhite = Color(0xFF1E1C19),
            softMist = Color(0xFF282521),
            softBorder = Color(0xFF34302B),
            dividerLine = Color(0xFF2C2924),
            cobaltDeep = deep,
            cobalt = primary,
            skyBlue = secondary,
            softCobaltBg = primary.copy(alpha = 0.16f),
            softSkyBg = secondary.copy(alpha = 0.14f),
            skyInk = secondary,
            indigo = Color(0xFFA5A6E0),
            indigoBg = Color(0xFF212136),
            indigoInk = Color(0xFFC2C3EE),
            teal = Color(0xFF63C5BE),
            tealBg = Color(0xFF162828),
            tealInk = Color(0xFF8BDAD4),
            mint = Color(0xFF6FD1A3),
            mintBg = Color(0xFF182921),
            mintInk = Color(0xFF8CE0B8),
            amber = Color(0xFFEAB354),
            amberBg = Color(0xFF2B2316),
            amberInk = Color(0xFFF2C879),
            coral = Color(0xFFEF7D86),
            coralBg = Color(0xFF2E191C),
            coralInk = Color(0xFFF6A2A9),
            slateInk = Color(0xFFF5F1E8),
            mutedSlate = Color(0xFFA39D93),
        )
    } else {
        val primary = Color(accentPreset.lightPrimary)
        val deep = Color(accentPreset.lightDeep)
        val secondary = Color(accentPreset.lightSecondary)
        AilangColors(
            isDark = false,
            pearlCanvas = Color(0xFFF7F4EE),
            pureWhite = Color(0xFFFFFDF9),
            softMist = Color(0xFFEFECE4),
            softBorder = Color(0xFFE4DFD3),
            dividerLine = Color(0xFFE8E3D8),
            cobaltDeep = deep,
            cobalt = primary,
            skyBlue = secondary,
            softCobaltBg = primary.copy(alpha = 0.10f),
            softSkyBg = secondary.copy(alpha = 0.10f),
            skyInk = deep,
            indigo = Color(0xFF4A4B8C),
            indigoBg = Color(0xFFEFEEF7),
            indigoInk = Color(0xFF35366B),
            teal = Color(0xFF1F6E6A),
            tealBg = Color(0xFFEAF5F4),
            tealInk = Color(0xFF15524F),
            mint = Color(0xFF2B7A56),
            mintBg = Color(0xFFEAF4EE),
            mintInk = Color(0xFF1E5C40),
            amber = Color(0xFFB86B14),
            amberBg = Color(0xFFFBF3E4),
            amberInk = Color(0xFF8F520A),
            coral = Color(0xFFB83B44),
            coralBg = Color(0xFFFBECEE),
            coralInk = Color(0xFF912830),
            slateInk = Color(0xFF1C1917),
            mutedSlate = Color(0xFF6E685F),
        )
    }
}

val LocalAilangColors = staticCompositionLocalOf { ailangColorsFor(false, AccentPreset.COBALT) }
val LocalUiPreferences = staticCompositionLocalOf { UiPreferences() }
val LocalUiPreferencesStore = staticCompositionLocalOf<UiPreferencesStore?> { null }
val LocalUiSoundManager = staticCompositionLocalOf<UiSoundManager?> { null }

/**
 * Warm Paper Studio (Light) & Warm Obsidian Espresso (Dark) editorial palette.
 */
object AilangPalette {
    val isDark: Boolean
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.isDark

    val PearlCanvas: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.pearlCanvas
    val PureWhite: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.pureWhite
    val SoftMist: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.softMist
    val SoftBorder: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.softBorder
    val DividerLine: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.dividerLine

    val CobaltDeep: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.cobaltDeep
    val Cobalt: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.cobalt
    val SkyBlue: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.skyBlue
    val SoftCobaltBg: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.softCobaltBg
    val SoftSkyBg: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.softSkyBg
    val SkyInk: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.skyInk

    val Indigo: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.indigo
    val IndigoBg: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.indigoBg
    val IndigoInk: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.indigoInk

    val Teal: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.teal
    val TealBg: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.tealBg
    val TealInk: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.tealInk

    val Mint: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.mint
    val MintBg: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.mintBg
    val MintInk: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.mintInk

    val Amber: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.amber
    val AmberBg: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.amberBg
    val AmberInk: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.amberInk

    val Coral: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.coral
    val CoralBg: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.coralBg
    val CoralInk: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.coralInk

    val SlateInk: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.slateInk
    val MutedSlate: Color
        @Composable @ReadOnlyComposable get() = LocalAilangColors.current.mutedSlate
}

val EditorialSerif: FontFamily = FontFamily.Serif

val IpaFontFamily = FontFamily(
    Font(R.font.dejavu_sans, FontWeight.Normal),
)

private val AilangTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = EditorialSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 27.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = EditorialSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = EditorialSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp,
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
        lineHeight = 18.sp,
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
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun AilangTheme(
    darkTheme: Boolean = false,
    accentPreset: AccentPreset = AccentPreset.COBALT,
    uiPreferences: UiPreferences = UiPreferences(),
    uiPreferencesStore: UiPreferencesStore? = null,
    uiSoundManager: UiSoundManager? = null,
    content: @Composable () -> Unit,
) {
    val target = ailangColorsFor(darkTheme = darkTheme, accentPreset = accentPreset)
    val animSpec = tween<Color>(durationMillis = 240)

    val pearlCanvas by animateColorAsState(target.pearlCanvas, animSpec, label = "theme_canvas")
    val pureWhite by animateColorAsState(target.pureWhite, animSpec, label = "theme_surface")
    val softMist by animateColorAsState(target.softMist, animSpec, label = "theme_mist")
    val softBorder by animateColorAsState(target.softBorder, animSpec, label = "theme_border")
    val dividerLine by animateColorAsState(target.dividerLine, animSpec, label = "theme_divider")
    val cobalt by animateColorAsState(target.cobalt, animSpec, label = "theme_cobalt")
    val cobaltDeep by animateColorAsState(target.cobaltDeep, animSpec, label = "theme_cobalt_deep")
    val skyBlue by animateColorAsState(target.skyBlue, animSpec, label = "theme_sky")
    val softCobaltBg by animateColorAsState(target.softCobaltBg, animSpec, label = "theme_soft_cobalt")
    val slateInk by animateColorAsState(target.slateInk, animSpec, label = "theme_ink")
    val mutedSlate by animateColorAsState(target.mutedSlate, animSpec, label = "theme_muted")

    val colors = target.copy(
        pearlCanvas = pearlCanvas,
        pureWhite = pureWhite,
        softMist = softMist,
        softBorder = softBorder,
        dividerLine = dividerLine,
        cobalt = cobalt,
        cobaltDeep = cobaltDeep,
        skyBlue = skyBlue,
        softCobaltBg = softCobaltBg,
        slateInk = slateInk,
        mutedSlate = mutedSlate,
    )

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.cobalt,
            onPrimary = Color(0xFF141311),
            primaryContainer = colors.softCobaltBg,
            onPrimaryContainer = colors.cobalt,
            secondary = colors.mint,
            onSecondary = Color(0xFF141311),
            secondaryContainer = colors.mintBg,
            onSecondaryContainer = colors.mintInk,
            tertiary = colors.skyBlue,
            onTertiary = Color(0xFF141311),
            tertiaryContainer = colors.softSkyBg,
            onTertiaryContainer = colors.skyInk,
            background = colors.pearlCanvas,
            onBackground = colors.slateInk,
            surface = colors.pureWhite,
            onSurface = colors.slateInk,
            surfaceVariant = colors.softMist,
            onSurfaceVariant = colors.mutedSlate,
            surfaceContainerLowest = Color(0xFF0F0E0C),
            surfaceContainerLow = Color(0xFF191714),
            surfaceContainer = colors.pureWhite,
            surfaceContainerHigh = colors.softMist,
            surfaceContainerHighest = Color(0xFF332F2A),
            outline = colors.softBorder,
            outlineVariant = colors.dividerLine,
            error = colors.coral,
            onError = Color(0xFF141311),
            errorContainer = colors.coralBg,
            onErrorContainer = colors.coralInk,
        )
    } else {
        lightColorScheme(
            primary = colors.cobalt,
            onPrimary = Color.White,
            primaryContainer = colors.softCobaltBg,
            onPrimaryContainer = colors.cobalt,
            secondary = colors.mint,
            onSecondary = Color.White,
            secondaryContainer = colors.mintBg,
            onSecondaryContainer = colors.mintInk,
            tertiary = colors.skyBlue,
            onTertiary = Color.White,
            tertiaryContainer = colors.softSkyBg,
            onTertiaryContainer = colors.skyInk,
            background = colors.pearlCanvas,
            onBackground = colors.slateInk,
            surface = colors.pureWhite,
            onSurface = colors.slateInk,
            surfaceVariant = colors.softMist,
            onSurfaceVariant = colors.mutedSlate,
            surfaceContainerLowest = Color(0xFFFFFDF9),
            surfaceContainerLow = Color(0xFFF9F6F0),
            surfaceContainer = colors.softMist,
            surfaceContainerHigh = Color(0xFFE8E4DA),
            surfaceContainerHighest = Color(0xFFE0DBD0),
            outline = colors.softBorder,
            outlineVariant = colors.dividerLine,
            error = colors.coral,
            onError = Color.White,
            errorContainer = colors.coralBg,
            onErrorContainer = colors.coralInk,
        )
    }

    CompositionLocalProvider(
        LocalAilangColors provides colors,
        LocalUiPreferences provides uiPreferences,
        LocalUiPreferencesStore provides uiPreferencesStore,
        LocalUiSoundManager provides uiSoundManager,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AilangTypography,
            shapes = AilangShapes,
            content = content,
        )
    }
}
