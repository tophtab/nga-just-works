package com.justwen.androidnga.ui.compose.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography as M3Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.alibaba.android.arouter.launcher.ARouter
import com.justwen.androidnga.base.service.api.IThemeManagerService

private val ClassicLightBackground = Color(0xFFFFF8E7)
private val ClassicLightSurfaceVariant = Color(0xFFF3EAD3)
private val ClassicDarkBackground = Color(0xFF080C10)
private val ClassicDarkSurface = Color(0xFF10151C)
private val ClassicDarkSurfaceVariant = Color(0xFF1B222C)

private val DarkM3ColorScheme = darkColorScheme(
    primary = PrimaryNight,
    onPrimary = Color.White,
    secondary = PrimaryGreen,
    onSecondary = Color.White,
    background = ClassicDarkBackground,
    onBackground = Color(0xFFE6E1E5),
    surface = ClassicDarkSurface,
    onSurface = Color(0xFFE6E1E5),
    surfaceVariant = ClassicDarkSurfaceVariant,
    onSurfaceVariant = Color(0xFFC4C7C5),
)

private val BrownLightM3ColorScheme = lightColorScheme(
    primary = PrimaryBrown,
    onPrimary = Color.White,
    secondary = PrimaryBrown,
    onSecondary = Color.White,
    background = ClassicLightBackground,
    onBackground = Color(0xFF1C1B1F),
    surface = ClassicLightBackground,
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = ClassicLightSurfaceVariant,
    onSurfaceVariant = Color(0xFF49454F),
)

private val GreenLightM3ColorScheme = lightColorScheme(
    primary = PrimaryGreen,
    onPrimary = Color.White,
    secondary = PrimaryGreen,
    onSecondary = Color.White,
    background = ClassicLightBackground,
    onBackground = Color(0xFF1C1B1F),
    surface = ClassicLightBackground,
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = ClassicLightSurfaceVariant,
    onSurfaceVariant = Color(0xFF49454F),
)

private val BlackLightM3ColorScheme = lightColorScheme(
    primary = PrimaryBlack,
    onPrimary = Color.White,
    secondary = PrimaryBlack,
    onSecondary = Color.White,
    background = ClassicLightBackground,
    onBackground = Color(0xFF1C1B1F),
    surface = ClassicLightBackground,
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = ClassicLightSurfaceVariant,
    onSurfaceVariant = Color(0xFF49454F),
)

internal fun ngaM3ColorScheme(darkTheme: Boolean, themeIndex: Int): ColorScheme {
    if (darkTheme) {
        return DarkM3ColorScheme
    }
    return when (themeIndex) {
        0 -> BrownLightM3ColorScheme
        1 -> GreenLightM3ColorScheme
        else -> BlackLightM3ColorScheme
    }
}

internal fun isDarkM3Theme(darkTheme: Boolean, nightMode: Boolean): Boolean = darkTheme || nightMode

@Composable
fun AppM3Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val themeManager = runCatching {
        ARouter.getInstance().build(IThemeManagerService.ROUTER_PATH).navigation() as? IThemeManagerService
    }.getOrNull()
    val useDark = isDarkM3Theme(darkTheme, themeManager?.isNightMode() == true)
    val colorScheme = ngaM3ColorScheme(useDark, themeManager?.getThemeIndex() ?: 0)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = M3Typography(),
        content = content,
    )
}
