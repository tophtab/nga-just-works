package com.justwen.androidnga.ui.compose.classic

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ClassicDefaultTextStyle = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = FontWeight.Normal,
    lineHeight = TextUnit.Unspecified,
    letterSpacing = TextUnit.Unspecified,
)

/**
 * Matches legacy Android AppCompat / Material 2 natural font metrics (no M3 forced 24sp lineHeight
 * or 0.5sp letterSpacing that otherwise inflate small metadata text and widen rows).
 */
val ClassicTypography = Typography(
    displayLarge = ClassicDefaultTextStyle.copy(fontSize = 57.sp),
    displayMedium = ClassicDefaultTextStyle.copy(fontSize = 45.sp),
    displaySmall = ClassicDefaultTextStyle.copy(fontSize = 36.sp),
    headlineLarge = ClassicDefaultTextStyle.copy(fontSize = 32.sp),
    headlineMedium = ClassicDefaultTextStyle.copy(fontSize = 28.sp),
    headlineSmall = ClassicDefaultTextStyle.copy(fontSize = 24.sp),
    titleLarge = ClassicDefaultTextStyle.copy(fontSize = 20.sp, fontWeight = FontWeight.Medium),
    titleMedium = ClassicDefaultTextStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium),
    titleSmall = ClassicDefaultTextStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    bodyLarge = ClassicDefaultTextStyle.copy(fontSize = 16.sp),
    bodyMedium = ClassicDefaultTextStyle.copy(fontSize = 14.sp),
    bodySmall = ClassicDefaultTextStyle.copy(fontSize = 12.sp),
    labelLarge = ClassicDefaultTextStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    labelMedium = ClassicDefaultTextStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = ClassicDefaultTextStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
)

/**
 * Semantic Classic text styles calibrated to the 6.5.1 AppCompat / Material 2 visual baseline.
 * Every style preserves natural font metrics (`TextUnit.Unspecified` lineHeight & letterSpacing).
 */
@Immutable
object ClassicTextStyles {
    val toolbarTitle: TextStyle = ClassicTypography.titleLarge
    val dialogTitle: TextStyle = ClassicTypography.titleLarge
    val sheetTitle: TextStyle = ClassicDefaultTextStyle.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold)
    val cardTitle: TextStyle = ClassicDefaultTextStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.Medium)
    val itemTitle: TextStyle = ClassicTypography.bodyLarge
    val itemTitleMedium: TextStyle = ClassicTypography.titleMedium
    val dialogBody: TextStyle = ClassicTypography.bodyLarge
    val body: TextStyle = ClassicDefaultTextStyle.copy(fontSize = 15.sp)
    val bodyMedium: TextStyle = ClassicDefaultTextStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium)
    val bodyBold: TextStyle = ClassicDefaultTextStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)
    val subtitle: TextStyle = ClassicTypography.bodyMedium
    val sectionHeader: TextStyle = ClassicTypography.titleSmall
    val button: TextStyle = ClassicTypography.labelLarge
    val meta: TextStyle = ClassicDefaultTextStyle.copy(fontSize = 13.sp)
    val caption: TextStyle = ClassicTypography.bodySmall
    val captionMedium: TextStyle = ClassicTypography.labelMedium
}

/**
 * Classic corner radii matching 6.5.1 AppCompat dialogs/cards/menus (2dp), compact badges/buttons
 * (3dp), M2 outlined inputs/chips/sheet actions (4dp), and bottom sheets (top 16dp).
 */
@Immutable
object ClassicShapes {
    val dialog = RoundedCornerShape(2.dp)
    val card = RoundedCornerShape(2.dp)
    val menu = RoundedCornerShape(2.dp)
    val surface = RoundedCornerShape(2.dp)
    val small = RoundedCornerShape(3.dp)
    val outlinedField = RoundedCornerShape(4.dp)
    val chip = RoundedCornerShape(4.dp)
    val bottomSheet = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    val pill = CircleShape
}

val ClassicM3Shapes = Shapes(
    extraSmall = ClassicShapes.outlinedField,
    small = ClassicShapes.chip,
    medium = ClassicShapes.card,
    large = ClassicShapes.bottomSheet,
    extraLarge = ClassicShapes.dialog,
)

/**
 * Classic spacing, chrome, elevation, and dialog/sheet dimensions matching 6.5.1. The toolbar
 * (52dp) and tab bar (40dp) heights are shared across appearances.
 */
@Immutable
object ClassicDimens {
    val spaceXXS = 2.dp
    val spaceXS = 4.dp
    val spaceSM = 8.dp
    val spaceMD = 12.dp
    val spaceLG = 16.dp
    val spaceXL = 20.dp
    val spaceXXL = 24.dp

    val toolbarHeight = 52.dp
    val toolbarElevation = 4.dp
    val tabBarHeight = 34.dp
    val tabIndicatorHeight = 2.dp
    val fabSize = 56.dp
    val fabElevation = 6.dp
    val dividerThickness = 1.dp

    val cardElevation = 2.dp
    val menuElevation = 8.dp
    val dialogElevation = 24.dp

    val dialogMinWidth = 280.dp
    val dialogMaxWidth = 560.dp
    val dialogMaxBodyHeight = 460.dp
    val dialogOuterPaddingH = 24.dp
    val dialogOuterPaddingV = 16.dp
    val dialogContentPaddingH = 24.dp
    val dialogTitleTopPadding = 20.dp
    val dialogTitleBottomSpacing = 14.dp
    val dialogActionsPaddingH = 12.dp
    val dialogActionsTopSpacing = 12.dp
    val dialogBottomPadding = 8.dp

    val bottomSheetMaxHeightFraction = 0.86f
    val bottomSheetPaddingH = 24.dp
    val bottomSheetTopPadding = 20.dp
    val bottomSheetBottomPadding = 24.dp
    val bottomSheetActionHeight = 48.dp

    val listRowMinHeight = 48.dp
    val choiceRowMinHeight = 48.dp
    val choiceRowCompactMinHeight = 40.dp
    val touchTargetSize = 48.dp
    val menuMinWidth = 196.dp
    val screenPaddingH = 16.dp
    val cardPadding = 16.dp
}
