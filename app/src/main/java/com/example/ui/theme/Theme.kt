package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.model.ThemePreference

@Immutable
data class StudioColors(
    val signalLive: Color,
    val signalLiveContainer: Color,
    val signalWarn: Color,
    val signalWarnContainer: Color,
    val signalClip: Color,
    val signalClipContainer: Color,
    val accentCyan: Color,
    val accentCyanContainer: Color,
    val cardBorder: Color,
    val cardBorderActive: Color,
    val meterTrack: Color,
    val hairline: Color,
    val inkInverted: Color,
    val isDark: Boolean
)

val LocalStudioColors = staticCompositionLocalOf {
    StudioColors(
        signalLive = StarkWhite,
        signalLiveContainer = NoirHighest,
        signalWarn = Platinum,
        signalWarnContainer = NoirElevated,
        signalClip = HardwareRed,
        signalClipContainer = HardwareRedDarkWell,
        accentCyan = Platinum,
        accentCyanContainer = NoirElevated,
        cardBorder = NoirHairline,
        cardBorderActive = StarkWhite,
        meterTrack = NoirHighest,
        hairline = NoirHairline,
        inkInverted = PureBlack,
        isDark = true
    )
}

private val PureBlackColorScheme = darkColorScheme(
    primary = StarkWhite,
    onPrimary = PureBlack,
    primaryContainer = NoirHighest,
    onPrimaryContainer = StarkWhite,
    secondary = Platinum,
    onSecondary = PureBlack,
    secondaryContainer = NoirElevated,
    onSecondaryContainer = GalleryWhite,
    tertiary = Titanium,
    onTertiary = PureBlack,
    tertiaryContainer = NoirHighest,
    onTertiaryContainer = Platinum,
    error = HardwareRed,
    onError = StarkWhite,
    errorContainer = HardwareRedDarkWell,
    onErrorContainer = HardwareRed,
    background = PureBlack,
    onBackground = GalleryWhite,
    surface = NoirSurface,
    onSurface = GalleryWhite,
    surfaceVariant = NoirElevated,
    onSurfaceVariant = Titanium,
    surfaceContainerLowest = PureBlack,
    surfaceContainerLow = NoirSurface,
    surfaceContainer = NoirSurface,
    surfaceContainerHigh = NoirElevated,
    surfaceContainerHighest = NoirHighest,
    outline = NoirOutlineStrong,
    outlineVariant = NoirHairline
)

private val MonoWhiteColorScheme = lightColorScheme(
    primary = PureBlack,
    onPrimary = StarkWhite,
    primaryContainer = MonoWhiteHighest,
    onPrimaryContainer = PureBlack,
    secondary = InkBlack,
    onSecondary = StarkWhite,
    secondaryContainer = MonoWhiteElevated,
    onSecondaryContainer = InkBlack,
    tertiary = GraphiteMuted,
    onTertiary = StarkWhite,
    tertiaryContainer = MonoWhiteElevated,
    onTertiaryContainer = InkBlack,
    error = HardwareRed,
    onError = StarkWhite,
    errorContainer = HardwareRedLightWell,
    onErrorContainer = HardwareRed,
    background = MonoWhiteBg,
    onBackground = InkBlack,
    surface = MonoWhiteSurface,
    onSurface = InkBlack,
    surfaceVariant = MonoWhiteElevated,
    onSurfaceVariant = GraphiteMuted,
    surfaceContainerLowest = MonoWhiteBg,
    surfaceContainerLow = MonoWhiteSurface,
    surfaceContainer = MonoWhiteSurface,
    surfaceContainerHigh = MonoWhiteElevated,
    surfaceContainerHighest = MonoWhiteHighest,
    outline = MonoWhiteOutlineStrong,
    outlineVariant = MonoWhiteHairline
)

private val MinimalShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MicSwitchTheme(
    themePreference: ThemePreference = ThemePreference.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themePreference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (useDark) PureBlackColorScheme else MonoWhiteColorScheme
    val studioColors = if (useDark) {
        StudioColors(
            signalLive = StarkWhite,
            signalLiveContainer = NoirHighest,
            signalWarn = Platinum,
            signalWarnContainer = NoirElevated,
            signalClip = HardwareRed,
            signalClipContainer = HardwareRedDarkWell,
            accentCyan = Platinum,
            accentCyanContainer = NoirHighest,
            cardBorder = NoirHairline,
            cardBorderActive = StarkWhite,
            meterTrack = Color(0xFF1D1D20),
            hairline = NoirHairline,
            inkInverted = PureBlack,
            isDark = true
        )
    } else {
        StudioColors(
            signalLive = PureBlack,
            signalLiveContainer = MonoWhiteHighest,
            signalWarn = InkBlack,
            signalWarnContainer = MonoWhiteElevated,
            signalClip = HardwareRed,
            signalClipContainer = HardwareRedLightWell,
            accentCyan = InkBlack,
            accentCyanContainer = MonoWhiteHighest,
            cardBorder = MonoWhiteHairline,
            cardBorderActive = PureBlack,
            meterTrack = MonoWhiteHighest,
            hairline = MonoWhiteHairline,
            inkInverted = StarkWhite,
            isDark = false
        )
    }

    CompositionLocalProvider(LocalStudioColors provides studioColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MicSwitchTypography,
            shapes = MinimalShapes,
            content = content
        )
    }
}

object StudioTheme {
    val colors: StudioColors
        @Composable get() = LocalStudioColors.current
}
