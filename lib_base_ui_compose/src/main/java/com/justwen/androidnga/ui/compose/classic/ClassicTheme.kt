package com.justwen.androidnga.ui.compose.classic

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwen.androidnga.ui.compose.expressive.ExpressiveTheme
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.theme.PrimaryBlack
import com.justwen.androidnga.ui.compose.theme.PrimaryBrown
import com.justwen.androidnga.ui.compose.theme.PrimaryGreen
import com.justwen.androidnga.ui.compose.theme.resolveM3DarkTheme

/**
 * Exact Classic color palette matching the 6.5.1 (9750d21f) visual baseline across all 3 light
 * themes (Brown/Green/Black) and night mode.
 */
@Immutable
data class ClassicColors(
    val isDark: Boolean,
    val primary: Color,
    val primaryDark: Color,
    val accent: Color,
    val windowBackground: Color,
    val rowPrimary: Color,
    val rowAlternate: Color,
    val surface: Color,
    val dialogSurface: Color,
    val popupSurface: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textDisabled: Color,
    val link: Color,
    val divider: Color,
    val titleBlue: Color,
    val titleRed: Color,
    val profileCardBackground: Color,
    val profileTitle: Color,
    val profileLabel: Color,
    val profileValue: Color,
    val profileAction: Color,
    val aboutWindowBackground: Color,
    val aboutCardBackground: Color,
    val aboutIcon: Color,
    val aboutTitle: Color,
    val aboutSubtitle: Color,
    val editorBackground: Color,
    val editorText: Color,
    val editorHint: Color,
    val quoteBackground: Color,
    val webText: Color,
    val toolbarText: Color = Color.White,
    val error: Color = Color(0xFFD32F2F),
    val toolbarBackground: Color = primary,
)

private val ClassicNightPrimary = Color(0xFF1F2021)

private fun classicLightColors(primary: Color, primaryDark: Color, accent: Color) = ClassicColors(
    isDark = false,
    primary = primary,
    primaryDark = primaryDark,
    accent = accent,
    windowBackground = Color(0xFFFFF8E7),
    rowPrimary = Color(0xFFFFF8E7),
    rowAlternate = Color(0xFFFFF1CD),
    surface = Color(0xFFFFF8E7),
    dialogSurface = Color(0xFFFFFFFF),
    popupSurface = Color(0xFFFAFAFA),
    textPrimary = Color(0xFF21201B),
    textSecondary = Color(0xFF66635A),
    textDisabled = Color(0xFFC4BEAE),
    link = Color(0xFF294563),
    divider = Color(0x1F000000),
    titleBlue = Color(0xFF00039E),
    titleRed = Color(0xFFFF0000),
    profileCardBackground = Color(0xFFFFF5D7),
    profileTitle = Color(0xFF712D08),
    profileLabel = Color(0xFF121C46),
    profileValue = Color(0xFF808080),
    profileAction = Color(0xFF551200),
    aboutWindowBackground = Color(0xFFEFEFEF),
    aboutCardBackground = Color(0xFFFFFFFF),
    aboutIcon = Color(0xFF727473),
    aboutTitle = Color(0xDE000000),
    aboutSubtitle = Color(0x8A000000),
    editorBackground = Color(0xFFFFFFFF),
    editorText = Color(0xFF000000),
    editorHint = Color(0x8A000000),
    quoteBackground = Color(0xFFE8E8E8),
    webText = Color(0xFF000000),
)

private val ClassicBrownLight = classicLightColors(
    primary = PrimaryBrown,
    primaryDark = PrimaryBrown,
    accent = PrimaryBrown,
)

private val ClassicGreenLight = classicLightColors(
    primary = PrimaryGreen,
    primaryDark = PrimaryGreen,
    accent = PrimaryGreen,
)

private val ClassicBlackLight = classicLightColors(
    primary = PrimaryBlack,
    primaryDark = Color(0xFF000000),
    accent = PrimaryBlack,
)

private val ClassicDarkColors = ClassicColors(
    isDark = true,
    primary = ClassicNightPrimary,
    primaryDark = ClassicNightPrimary,
    accent = PrimaryGreen,
    windowBackground = Color(0xFF202020),
    rowPrimary = Color(0xFF080C10),
    rowAlternate = Color(0xFF080C10),
    surface = Color(0xFF080C10),
    dialogSurface = Color(0xFF424242),
    popupSurface = Color(0xFF424242),
    textPrimary = Color(0xFFCFCFCF),
    textSecondary = Color(0xFF9EA4AA),
    textDisabled = Color(0xFF6F6F6F),
    link = Color(0xFF294563),
    divider = Color(0xFF2B3035),
    titleBlue = Color(0xFF3181F4),
    titleRed = Color(0xFFC63E37),
    profileCardBackground = Color(0xFF2B3035),
    profileTitle = Color(0xFFFFD7A3),
    profileLabel = Color(0xFFE6EAF0),
    profileValue = Color(0xFFB8C0C8),
    profileAction = Color(0xFFFFC27A),
    aboutWindowBackground = Color(0xFF080C10),
    aboutCardBackground = Color(0xFF424242),
    aboutIcon = Color(0xFFEDEDED),
    aboutTitle = Color(0xFFFFFFFF),
    aboutSubtitle = Color(0xB4FFFFFF),
    editorBackground = Color(0xFF2B3035),
    editorText = Color(0xFFF5F5F5),
    editorHint = Color(0xFF9EA4AA),
    quoteBackground = Color(0xFF000000),
    webText = Color(0xFF999999),
    error = Color(0xFFEF5350),
)

fun classicColorsFor(darkTheme: Boolean, themeIndex: Int): ClassicColors = when {
    darkTheme -> ClassicDarkColors
    themeIndex == 0 -> ClassicBrownLight
    themeIndex == 1 -> ClassicGreenLight
    else -> ClassicBlackLight
}

val LocalClassicColors = staticCompositionLocalOf { ClassicBlackLight }

internal fun ClassicColors.toM3ColorScheme() = if (isDark) {
    darkColorScheme(
        primary = accent,
        onPrimary = Color.White,
        primaryContainer = dialogSurface,
        onPrimaryContainer = accent,
        secondary = accent,
        onSecondary = Color.White,
        secondaryContainer = dialogSurface,
        onSecondaryContainer = textPrimary,
        background = rowPrimary,
        onBackground = textPrimary,
        surface = rowPrimary,
        onSurface = textPrimary,
        surfaceVariant = dialogSurface,
        onSurfaceVariant = textSecondary,
        surfaceContainerLowest = rowPrimary,
        surfaceContainerLow = rowPrimary,
        surfaceContainer = windowBackground,
        surfaceContainerHigh = dialogSurface,
        surfaceContainerHighest = dialogSurface,
        outline = textDisabled,
        outlineVariant = divider,
        error = error,
    )
} else {
    lightColorScheme(
        primary = accent,
        onPrimary = Color.White,
        primaryContainer = rowAlternate,
        onPrimaryContainer = accent,
        secondary = accent,
        onSecondary = Color.White,
        secondaryContainer = rowAlternate,
        onSecondaryContainer = textPrimary,
        background = windowBackground,
        onBackground = textPrimary,
        surface = surface,
        onSurface = textPrimary,
        surfaceVariant = rowAlternate,
        onSurfaceVariant = textSecondary,
        surfaceContainerLowest = windowBackground,
        surfaceContainerLow = windowBackground,
        surfaceContainer = rowPrimary,
        surfaceContainerHigh = rowAlternate,
        surfaceContainerHighest = rowAlternate,
        outline = textDisabled,
        outlineVariant = divider,
        error = error,
    )
}

object ClassicTheme {
    val colors: ClassicColors
        @Composable
        @ReadOnlyComposable
        get() = LocalClassicColors.current

    val typography = ClassicTypography
    val textStyles = ClassicTextStyles
    val shapes = ClassicShapes
    val dimens = ClassicDimens
}

@Composable
fun ClassicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    previewIndex: Int? = null,
    content: @Composable () -> Unit,
) {
    val themeManager = remember { ServiceRegistry.getOrNull<IThemeManagerService>() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        var paused = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> paused = true
                Lifecycle.Event.ON_RESUME -> if (paused) {
                    paused = false
                    resumeTick++
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    @Suppress("UNUSED_EXPRESSION")
    resumeTick
    if (previewIndex == null && NgaUiStyle.isExpressive()) {
        ExpressiveTheme(darkTheme = darkTheme, content = content)
        return
    }
    val useDark = if (previewIndex != null) darkTheme else resolveM3DarkTheme(darkTheme, themeManager?.isNightMode())
    val classic = classicColorsFor(useDark, previewIndex ?: themeManager?.getThemeIndex() ?: 2)
    val colorScheme = remember(classic) { classic.toM3ColorScheme() }

    CompositionLocalProvider(LocalClassicColors provides classic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ClassicTypography,
            shapes = ClassicM3Shapes,
            content = content,
        )
    }
}
