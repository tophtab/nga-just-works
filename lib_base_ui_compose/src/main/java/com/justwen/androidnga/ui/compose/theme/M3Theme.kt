package com.justwen.androidnga.ui.compose.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography as M3Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.classic.classicColorsFor

private val ClassicLightBackground = Color(0xFFFFF8E7)
private val ClassicLightSurfaceVariant = Color(0xFFF3EAD3)
private val ClassicLightSurfaceContainer = Color(0xFFF6EED9)
private val ClassicLightSurfaceContainerHigh = Color(0xFFEEE4C9)
private val ClassicLightSurfaceContainerHighest = Color(0xFFE5DAC0)
private val ClassicLightOutline = Color(0xFF8B8170)
private val ClassicLightOutlineVariant = Color(0xFFD5CAB2)

private val ClassicDarkBackground = Color(0xFF080C10)
private val ClassicDarkSurface = Color(0xFF10151C)
private val ClassicDarkSurfaceVariant = Color(0xFF1B222C)
private val ClassicDarkSurfaceContainer = Color(0xFF161C24)
private val ClassicDarkSurfaceContainerHigh = Color(0xFF1E2631)
private val ClassicDarkSurfaceContainerHighest = Color(0xFF27313F)
private val ClassicDarkOutline = Color(0xFF6B7787)
private val ClassicDarkOutlineVariant = Color(0xFF2C3644)

private val DarkM3ColorScheme = darkColorScheme(
    primary = PrimaryGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0D5C53),
    onPrimaryContainer = Color(0xFFD2F5F0),
    secondary = PrimaryGreen,
    onSecondary = Color.White,
    secondaryContainer = ClassicDarkSurfaceContainerHigh,
    onSecondaryContainer = Color(0xFFE6E1E5),
    background = ClassicDarkBackground,
    onBackground = Color(0xFFE6E1E5),
    surface = ClassicDarkSurface,
    onSurface = Color(0xFFE6E1E5),
    surfaceVariant = ClassicDarkSurfaceVariant,
    onSurfaceVariant = Color(0xFFC4C7C5),
    surfaceContainerLowest = ClassicDarkBackground,
    surfaceContainerLow = ClassicDarkSurface,
    surfaceContainer = ClassicDarkSurfaceContainer,
    surfaceContainerHigh = ClassicDarkSurfaceContainerHigh,
    surfaceContainerHighest = ClassicDarkSurfaceContainerHighest,
    outline = ClassicDarkOutline,
    outlineVariant = ClassicDarkOutlineVariant,
)

private fun classicLightM3ColorScheme(accent: Color) = lightColorScheme(
    primary = accent,
    onPrimary = Color.White,
    primaryContainer = ClassicLightSurfaceVariant,
    onPrimaryContainer = Color(0xFF1C1B1F),
    secondary = accent,
    onSecondary = Color.White,
    secondaryContainer = ClassicLightSurfaceContainerHigh,
    onSecondaryContainer = Color(0xFF1C1B1F),
    background = ClassicLightBackground,
    onBackground = Color(0xFF1C1B1F),
    surface = ClassicLightBackground,
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = ClassicLightSurfaceVariant,
    onSurfaceVariant = Color(0xFF49454F),
    surfaceContainerLowest = ClassicLightBackground,
    surfaceContainerLow = ClassicLightBackground,
    surfaceContainer = ClassicLightSurfaceContainer,
    surfaceContainerHigh = ClassicLightSurfaceContainerHigh,
    surfaceContainerHighest = ClassicLightSurfaceContainerHighest,
    outline = ClassicLightOutline,
    outlineVariant = ClassicLightOutlineVariant,
)

private val BrownLightM3ColorScheme = classicLightM3ColorScheme(PrimaryBrown)
private val GreenLightM3ColorScheme = classicLightM3ColorScheme(PrimaryGreen)
private val BlackLightM3ColorScheme = classicLightM3ColorScheme(PrimaryBlack)

internal fun ngaM3ColorScheme(darkTheme: Boolean, themeIndex: Int): ColorScheme = when {
    darkTheme -> DarkM3ColorScheme
    themeIndex == 0 -> BrownLightM3ColorScheme
    themeIndex == 1 -> GreenLightM3ColorScheme
    else -> BlackLightM3ColorScheme
}

internal fun resolveM3DarkTheme(systemDark: Boolean, serviceNightMode: Boolean?): Boolean =
    serviceNightMode ?: systemDark

@Composable
fun AppM3Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val themeManager = remember { ServiceRegistry.getOrNull<IThemeManagerService>() }
    val useDark = resolveM3DarkTheme(darkTheme, themeManager?.isNightMode())
    val themeIndex = themeManager?.getThemeIndex() ?: 2
    val colorScheme = ngaM3ColorScheme(useDark, themeIndex)
    val classicColors = classicColorsFor(useDark, themeIndex)

    CompositionLocalProvider(LocalClassicColors provides classicColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = M3Typography(),
            content = content,
        )
    }
}
