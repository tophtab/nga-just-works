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
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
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
    val dialog = RoundedCornerShape(28.dp)
    val bottomSheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val drawer = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)
    val card = RoundedCornerShape(20.dp)
    val itemCard = RoundedCornerShape(18.dp)
    val fab = RoundedCornerShape(18.dp)
    val menu = RoundedCornerShape(16.dp)
    val field = RoundedCornerShape(16.dp)
    val chip = CircleShape
    val pill = CircleShape

    /** Android 16 / Material 3 Expressive segmented grouped list corner radii. */
    fun segmentedItem(
        index: Int,
        count: Int,
        outer: Dp = 20.dp,
        inner: Dp = 6.dp,
    ): Shape = when {
        count <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }
}

@Immutable
object ExpressiveMotion {
    fun <T> spatialSpring() = spring<T>(
        dampingRatio = 0.72f,
        stiffness = 420f,
    )

    fun <T> effectsSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 700f,
    )
}

val ExpressiveM3Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val ExpressiveTypography = Typography(
    displaySmall = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp),
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
)

private val ExpressiveBrownLight = lightColorScheme(
    primary = Color(0xFF8E4A22),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBC8),
    onPrimaryContainer = Color(0xFF331200),
    secondary = Color(0xFF755848),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDBC8),
    onSecondaryContainer = Color(0xFF2B160A),
    tertiary = Color(0xFF616032),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE7E5AC),
    onTertiaryContainer = Color(0xFF1D1D00),
    background = Color(0xFFFFF8F5),
    onBackground = Color(0xFF221A15),
    surface = Color(0xFFFFF8F5),
    onSurface = Color(0xFF221A15),
    surfaceVariant = Color(0xFFF4DED3),
    onSurfaceVariant = Color(0xFF52443C),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF1EA),
    surfaceContainer = Color(0xFFFAEBE3),
    surfaceContainerHigh = Color(0xFFF4E5DD),
    surfaceContainerHighest = Color(0xFFEEDFD7),
    outline = Color(0xFF84746B),
    outlineVariant = Color(0xFFD7C2B7),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

private val ExpressiveBrownDark = darkColorScheme(
    primary = Color(0xFFFFB68E),
    onPrimary = Color(0xFF542100),
    primaryContainer = Color(0xFF723510),
    onPrimaryContainer = Color(0xFFFFDBC8),
    secondary = Color(0xFFE5BFA9),
    onSecondary = Color(0xFF432B1D),
    secondaryContainer = Color(0xFF5B4132),
    onSecondaryContainer = Color(0xFFFFDBC8),
    tertiary = Color(0xFFCBC992),
    onTertiary = Color(0xFF323209),
    tertiaryContainer = Color(0xFF49481D),
    onTertiaryContainer = Color(0xFFE7E5AC),
    background = Color(0xFF1A120E),
    onBackground = Color(0xFFF0DFD7),
    surface = Color(0xFF1A120E),
    onSurface = Color(0xFFF0DFD7),
    surfaceVariant = Color(0xFF52443C),
    onSurfaceVariant = Color(0xFFD7C2B7),
    surfaceContainerLowest = Color(0xFF140D09),
    surfaceContainerLow = Color(0xFF221A15),
    surfaceContainer = Color(0xFF271E19),
    surfaceContainerHigh = Color(0xFF322823),
    surfaceContainerHighest = Color(0xFF3D332D),
    outline = Color(0xFF9F8D83),
    outlineVariant = Color(0xFF52443C),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

private val ExpressiveGreenLight = lightColorScheme(
    primary = Color(0xFF006A60),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF8FF5E5),
    onPrimaryContainer = Color(0xFF00201C),
    secondary = Color(0xFF4A635E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCE8E2),
    onSecondaryContainer = Color(0xFF06201C),
    tertiary = Color(0xFF446179),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCAE6FF),
    onTertiaryContainer = Color(0xFF001E30),
    background = Color(0xFFF4FBF8),
    onBackground = Color(0xFF161D1B),
    surface = Color(0xFFF4FBF8),
    onSurface = Color(0xFF161D1B),
    surfaceVariant = Color(0xFFDAE5E1),
    onSurfaceVariant = Color(0xFF3F4946),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEEF5F2),
    surfaceContainer = Color(0xFFE8EFEC),
    surfaceContainerHigh = Color(0xFFE3EAE7),
    surfaceContainerHighest = Color(0xFFDDE4E1),
    outline = Color(0xFF6F7976),
    outlineVariant = Color(0xFFBEC9C5),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

private val ExpressiveGreenDark = darkColorScheme(
    primary = Color(0xFF72D8C9),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF005048),
    onPrimaryContainer = Color(0xFF8FF5E5),
    secondary = Color(0xFFB1CCC6),
    onSecondary = Color(0xFF1C3530),
    secondaryContainer = Color(0xFF334B47),
    onSecondaryContainer = Color(0xFFCCE8E2),
    tertiary = Color(0xFFACC9E5),
    onTertiary = Color(0xFF133349),
    tertiaryContainer = Color(0xFF2C4A60),
    onTertiaryContainer = Color(0xFFCAE6FF),
    background = Color(0xFF0E1513),
    onBackground = Color(0xFFDDE4E1),
    surface = Color(0xFF0E1513),
    onSurface = Color(0xFFDDE4E1),
    surfaceVariant = Color(0xFF3F4946),
    onSurfaceVariant = Color(0xFFBEC9C5),
    surfaceContainerLowest = Color(0xFF090F0E),
    surfaceContainerLow = Color(0xFF161D1B),
    surfaceContainer = Color(0xFF1A211F),
    surfaceContainerHigh = Color(0xFF252B29),
    surfaceContainerHighest = Color(0xFF303634),
    outline = Color(0xFF899390),
    outlineVariant = Color(0xFF3F4946),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

private val ExpressiveIndigoLight = lightColorScheme(
    primary = Color(0xFF47539E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDEE0FF),
    onPrimaryContainer = Color(0xFF000B61),
    secondary = Color(0xFF5B5D72),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E1F9),
    onSecondaryContainer = Color(0xFF181A2C),
    tertiary = Color(0xFF77536C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD7F0),
    onTertiaryContainer = Color(0xFF2D1127),
    background = Color(0xFFFAF8FF),
    onBackground = Color(0xFF1A1B21),
    surface = Color(0xFFFAF8FF),
    onSurface = Color(0xFF1A1B21),
    surfaceVariant = Color(0xFFE3E1EC),
    onSurfaceVariant = Color(0xFF46464F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F2FA),
    surfaceContainer = Color(0xFFEEECF5),
    surfaceContainerHigh = Color(0xFFE8E7EF),
    surfaceContainerHighest = Color(0xFFE2E1E9),
    outline = Color(0xFF767680),
    outlineVariant = Color(0xFFC7C5D0),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

private val ExpressiveIndigoDark = darkColorScheme(
    primary = Color(0xFFBBC3FF),
    onPrimary = Color(0xFF14226D),
    primaryContainer = Color(0xFF2E3A84),
    onPrimaryContainer = Color(0xFFDEE0FF),
    secondary = Color(0xFFC4C5DD),
    onSecondary = Color(0xFF2D2F42),
    secondaryContainer = Color(0xFF434559),
    onSecondaryContainer = Color(0xFFE0E1F9),
    tertiary = Color(0xFFE6B9D7),
    onTertiary = Color(0xFF45263D),
    tertiaryContainer = Color(0xFF5E3C54),
    onTertiaryContainer = Color(0xFFFFD7F0),
    background = Color(0xFF121318),
    onBackground = Color(0xFFE3E1E9),
    surface = Color(0xFF121318),
    onSurface = Color(0xFFE3E1E9),
    surfaceVariant = Color(0xFF46464F),
    onSurfaceVariant = Color(0xFFC7C5D0),
    surfaceContainerLowest = Color(0xFF0D0E13),
    surfaceContainerLow = Color(0xFF1A1B21),
    surfaceContainer = Color(0xFF1E1F25),
    surfaceContainerHigh = Color(0xFF29292F),
    surfaceContainerHighest = Color(0xFF34343B),
    outline = Color(0xFF90909A),
    outlineVariant = Color(0xFF46464F),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

fun expressiveStaticColorScheme(darkTheme: Boolean, themeIndex: Int): ColorScheme = when (themeIndex) {
    0 -> if (darkTheme) ExpressiveBrownDark else ExpressiveBrownLight
    1 -> if (darkTheme) ExpressiveGreenDark else ExpressiveGreenLight
    else -> if (darkTheme) ExpressiveIndigoDark else ExpressiveIndigoLight
}

fun expressiveColorSchemeFor(
    context: Context?,
    darkTheme: Boolean,
    themeIndex: Int,
    dynamicColor: Boolean = true,
): ColorScheme {
    if (dynamicColor && context != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    return expressiveStaticColorScheme(darkTheme, themeIndex)
}

fun expressiveClassicColorsFor(
    scheme: ColorScheme,
    darkTheme: Boolean,
): ClassicColors {
    val pageCanvas = if (darkTheme) scheme.surface else scheme.surfaceContainer
    val cardSurface = if (darkTheme) scheme.surfaceContainerLow else scheme.surfaceContainerLowest
    val altSurface = if (darkTheme) scheme.surfaceContainer else scheme.surfaceContainerLow
    val barSurface = if (darkTheme) scheme.surface else scheme.surfaceContainer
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
        textDisabled = scheme.onSurface.copy(alpha = 0.38f),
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
    themeIndex: Int,
    dynamicColor: Boolean = true,
): ClassicColors = expressiveClassicColorsFor(
    scheme = expressiveColorSchemeFor(context, darkTheme, themeIndex, dynamicColor),
    darkTheme = darkTheme,
)

@Composable
fun ExpressiveTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeIndex: Int? = null,
    dynamicColor: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val themeManager = ServiceRegistry.getOrNull<IThemeManagerService>()
    val useDark = resolveM3DarkTheme(darkTheme, themeManager?.isNightMode())
    val resolvedThemeIndex = themeIndex ?: themeManager?.getThemeIndex() ?: 2
    val resolvedDynamic = dynamicColor ?: themeManager?.isExpressiveDynamicColor() ?: true
    val colorScheme = expressiveColorSchemeFor(
        context = context,
        darkTheme = useDark,
        themeIndex = resolvedThemeIndex,
        dynamicColor = resolvedDynamic,
    )
    val mappedClassic = expressiveClassicColorsFor(colorScheme, useDark)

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
