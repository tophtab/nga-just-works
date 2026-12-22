package com.justwen.androidnga.ui.compose.expressive

import android.content.Context
import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwen.androidnga.ui.compose.classic.ClassicColors
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.theme.resolveM3DarkTheme

val LocalExpressiveMode = staticCompositionLocalOf { false }

val isExpressiveComposition: Boolean
    @Composable
    @ReadOnlyComposable
    get() = LocalExpressiveMode.current

@Immutable
object ExpressiveShapes {
    val dialog = RoundedCornerShape(32.dp)
    val bottomSheet = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    val drawer = RoundedCornerShape(topEnd = 32.dp, bottomEnd = 32.dp)
    val heroCard = RoundedCornerShape(28.dp)
    val card = RoundedCornerShape(24.dp)
    val itemCard = RoundedCornerShape(20.dp)
    val fab = RoundedCornerShape(20.dp)
    val menu = RoundedCornerShape(20.dp)
    val field = RoundedCornerShape(18.dp)
    val chip = CircleShape
    val pill = CircleShape

    /** Android 16 / Material 3 Expressive segmented grouped list corner radii. */
    fun segmentedItem(
        index: Int,
        count: Int,
        outer: Dp = 24.dp,
        inner: Dp = 6.dp,
    ): Shape = when {
        count <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }

    /** Corner radii for a horizontal Connected Button Group item before shape morphing. */
    fun connectedHorizontalRadii(
        index: Int,
        count: Int,
        selected: Boolean,
        outer: Dp = 20.dp,
        inner: Dp = 8.dp,
    ): Pair<Dp, Dp> = when {
        selected || count <= 1 -> outer to outer
        index == 0 -> outer to inner
        index == count - 1 -> inner to outer
        else -> inner to inner
    }
}

@Immutable
object ExpressiveMotion {
    fun <T> spatialSpring() = spring<T>(
        dampingRatio = 0.68f,
        stiffness = 460f,
    )

    fun <T> effectsSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 700f,
    )
}

val ExpressiveM3Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

val ExpressiveTypography = Typography(
    displaySmall = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
)

fun expressiveStaticColorScheme(
    darkTheme: Boolean,
    presetKey: String? = ExpressiveColorPreset.VIOLET.key,
): ColorScheme = expressivePresetColorScheme(presetKey, darkTheme)

fun expressiveColorSchemeFor(
    context: Context?,
    darkTheme: Boolean,
    presetKey: String? = ExpressiveColorPreset.VIOLET.key,
    dynamicColor: Boolean = false,
): ColorScheme {
    if (dynamicColor && context != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    return expressivePresetColorScheme(presetKey, darkTheme)
}

/**
 * Maps a Material 3 Expressive [ColorScheme] to [ClassicColors] using an inverted tonal
 * hierarchy: bright tinted [ColorScheme.surface] canvas + richly tinted [ColorScheme.surfaceContainerLow]
 * / [ColorScheme.surfaceContainer] content containers, distinctly separated from HyperOS/MIUIX's
 * neutral grey canvas + pure white floating card aesthetic.
 */
fun expressiveClassicColorsFor(
    scheme: ColorScheme,
    darkTheme: Boolean,
): ClassicColors {
    val pageCanvas = scheme.surface
    val cardSurface = if (darkTheme) scheme.surfaceContainer else scheme.surfaceContainerLow
    val altSurface = if (darkTheme) scheme.surfaceContainerHigh else scheme.surfaceContainer
    val barSurface = scheme.surface
    return ClassicColors(
        isDark = darkTheme,
        primary = scheme.primary,
        primaryDark = barSurface,
        accent = scheme.primary,
        windowBackground = pageCanvas,
        rowPrimary = cardSurface,
        rowAlternate = altSurface,
        surface = scheme.surface,
        dialogSurface = scheme.surfaceContainerHigh,
        popupSurface = scheme.surfaceContainerHigh,
        textPrimary = scheme.onSurface,
        textSecondary = scheme.onSurfaceVariant,
        textDisabled = scheme.onSurfaceVariant.copy(alpha = 0.62f),
        link = scheme.primary,
        divider = scheme.outlineVariant,
        titleBlue = if (darkTheme) Color(0xFF8AB4F8) else Color(0xFF1A56DB),
        titleRed = if (darkTheme) Color(0xFFFF8A80) else Color(0xFFC62828),
        profileCardBackground = cardSurface,
        profileTitle = scheme.primary,
        profileLabel = scheme.onSurface,
        profileValue = scheme.onSurfaceVariant,
        profileAction = scheme.primary,
        aboutWindowBackground = pageCanvas,
        aboutCardBackground = cardSurface,
        aboutIcon = scheme.primary,
        aboutTitle = scheme.onSurface,
        aboutSubtitle = scheme.onSurfaceVariant,
        editorBackground = if (darkTheme) scheme.surfaceContainer else scheme.surfaceContainerLow,
        editorText = scheme.onSurface,
        editorHint = scheme.onSurfaceVariant,
        quoteBackground = scheme.surfaceContainerHigh,
        webText = scheme.onSurface,
        toolbarText = scheme.onSurface,
        error = scheme.error,
        toolbarBackground = barSurface,
    )
}

fun expressiveColorsFor(
    context: Context?,
    darkTheme: Boolean,
    presetKey: String? = ExpressiveColorPreset.VIOLET.key,
    dynamicColor: Boolean = false,
): ClassicColors = expressiveClassicColorsFor(
    scheme = expressiveColorSchemeFor(context, darkTheme, presetKey, dynamicColor),
    darkTheme = darkTheme,
)

@Composable
fun ExpressiveTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    presetKey: String? = null,
    dynamicColor: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val themeManager = remember { ServiceRegistry.getOrNull<IThemeManagerService>() }
    val useDark = resolveM3DarkTheme(darkTheme, themeManager?.isNightMode())
    val resolvedPreset = presetKey ?: themeManager?.getExpressiveColorScheme() ?: ExpressiveColorPreset.VIOLET.key
    val resolvedDynamic = dynamicColor ?: themeManager?.isExpressiveDynamicColor() ?: false
    val colorScheme = remember(context, useDark, resolvedPreset, resolvedDynamic) {
        expressiveColorSchemeFor(
            context = context,
            darkTheme = useDark,
            presetKey = resolvedPreset,
            dynamicColor = resolvedDynamic,
        )
    }
    val mappedClassic = remember(colorScheme, useDark) {
        expressiveClassicColorsFor(colorScheme, useDark)
    }

    CompositionLocalProvider(
        LocalExpressiveMode provides true,
        LocalClassicColors provides mappedClassic,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = ExpressiveM3Shapes,
            typography = ExpressiveTypography,
            content = content,
        )
    }
}
