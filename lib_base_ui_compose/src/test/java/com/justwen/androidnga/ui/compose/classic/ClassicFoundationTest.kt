package com.justwen.androidnga.ui.compose.classic

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.theme.PrimaryBlack
import com.justwen.androidnga.ui.compose.theme.PrimaryBrown
import com.justwen.androidnga.ui.compose.theme.PrimaryGreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassicFoundationTest {

    @Test
    fun classicColorsMatchLegacyBaselineTokens() {
        val brown = classicColorsFor(darkTheme = false, themeIndex = 0)
        assertEquals(PrimaryBrown, brown.primary)
        assertEquals(Color(0xFFFFF8E7), brown.rowPrimary)
        assertEquals(Color(0xFFFFF1CD), brown.rowAlternate)
        assertEquals(Color(0x1F000000), brown.divider)
        assertEquals(Color(0xFFFFF5D7), brown.profileCardBackground)
        assertEquals(Color(0xFFD32F2F), brown.error)
        assertEquals(brown.error, brown.toM3ColorScheme().error)

        val green = classicColorsFor(darkTheme = false, themeIndex = 1)
        assertEquals(PrimaryGreen, green.primary)
        assertEquals(PrimaryGreen, green.accent)

        val black = classicColorsFor(darkTheme = false, themeIndex = 2)
        assertEquals(PrimaryBlack, black.primary)
        assertEquals(Color(0xFF000000), black.primaryDark)

        // Night mode overrides all three theme indices with unified dark primary + green accent.
        listOf(0, 1, 2).forEach { idx ->
            val night = classicColorsFor(darkTheme = true, themeIndex = idx)
            assertTrue(night.isDark)
            assertEquals(Color(0xFF1F2021), night.primary)
            assertEquals(PrimaryGreen, night.accent)
            assertEquals(Color(0xFF080C10), night.rowPrimary)
            assertEquals(Color(0xFF080C10), night.rowAlternate)
            assertEquals(Color(0xFF2B3035), night.profileCardBackground)
            assertEquals(Color(0xFFEF5350), night.error)
            assertEquals(night.error, night.toM3ColorScheme().error)
        }
    }

    @Test
    fun edgeSwipeBackPolicyRequiresThreeButtonNonRootForBothAppearances() {
        listOf(false, true).forEach { isMiuix ->
            assertTrue(
                EdgeSwipeBackPolicy.shouldEnable(
                    isMiuixStyle = isMiuix,
                    nativeSplitTransition = false,
                    swipeBackEnabled = true,
                    isRootActivity = false,
                    hasNavigationButtons = true,
                ),
            )
        }
        listOf(
            EdgeSwipeBackPolicy.shouldEnable(false, true, true, false, true),
            EdgeSwipeBackPolicy.shouldEnable(true, true, true, false, true),
            EdgeSwipeBackPolicy.shouldEnable(false, false, false, false, true),
            EdgeSwipeBackPolicy.shouldEnable(false, false, true, true, true),
            EdgeSwipeBackPolicy.shouldEnable(false, false, true, false, false),
        ).forEach { assertFalse(it) }
    }

    @Test
    fun classicTypographyAndTextStylesUseNaturalMetrics() {
        listOf(
            ClassicTypography.titleLarge to 20.sp,
            ClassicTypography.titleMedium to 16.sp,
            ClassicTypography.bodyLarge to 16.sp,
            ClassicTypography.bodyMedium to 14.sp,
            ClassicTypography.bodySmall to 12.sp,
            ClassicTypography.labelLarge to 14.sp,
            ClassicTextStyles.toolbarTitle to 20.sp,
            ClassicTextStyles.dialogTitle to 20.sp,
            ClassicTextStyles.sheetTitle to 20.sp,
            ClassicTextStyles.cardTitle to 18.sp,
            ClassicTextStyles.itemTitle to 16.sp,
            ClassicTextStyles.itemTitleMedium to 16.sp,
            ClassicTextStyles.dialogBody to 16.sp,
            ClassicTextStyles.body to 15.sp,
            ClassicTextStyles.bodyMedium to 15.sp,
            ClassicTextStyles.bodyBold to 15.sp,
            ClassicTextStyles.subtitle to 14.sp,
            ClassicTextStyles.sectionHeader to 14.sp,
            ClassicTextStyles.button to 14.sp,
            ClassicTextStyles.meta to 13.sp,
            ClassicTextStyles.caption to 12.sp,
            ClassicTextStyles.captionMedium to 12.sp,
        ).forEach { (style, expectedSize) ->
            assertEquals(expectedSize, style.fontSize)
            assertEquals(TextUnit.Unspecified, style.lineHeight)
            assertEquals(TextUnit.Unspecified, style.letterSpacing)
        }
    }

    @Test
    fun classicShapesAndDimensMatchLegacyBaselineMetrics() {
        assertEquals(RoundedCornerShape(2.dp), ClassicShapes.dialog)
        assertEquals(RoundedCornerShape(2.dp), ClassicShapes.card)
        assertEquals(RoundedCornerShape(2.dp), ClassicShapes.menu)
        assertEquals(RoundedCornerShape(2.dp), ClassicShapes.surface)
        assertEquals(RoundedCornerShape(3.dp), ClassicShapes.small)
        assertEquals(RoundedCornerShape(4.dp), ClassicShapes.outlinedField)
        assertEquals(RoundedCornerShape(4.dp), ClassicShapes.chip)
        assertEquals(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp), ClassicShapes.bottomSheet)
        assertEquals(CircleShape, ClassicShapes.pill)
        assertEquals(ClassicShapes.card, ClassicM3Shapes.medium)
        assertEquals(ClassicShapes.bottomSheet, ClassicM3Shapes.large)
        assertEquals(ClassicShapes.dialog, ClassicM3Shapes.extraLarge)

        assertEquals(52.dp, ClassicDimens.toolbarHeight)
        assertEquals(4.dp, ClassicDimens.toolbarElevation)
        assertEquals(34.dp, ClassicDimens.tabBarHeight)
        assertEquals(2.dp, ClassicDimens.tabIndicatorHeight)
        assertEquals(56.dp, ClassicDimens.fabSize)
        assertEquals(1.dp, ClassicDimens.dividerThickness)
        assertEquals(24.dp, ClassicDimens.dialogContentPaddingH)
        assertEquals(560.dp, ClassicDimens.dialogMaxWidth)
        assertEquals(0.86f, ClassicDimens.bottomSheetMaxHeightFraction, 0.0001f)
    }

    @Test
    fun classicContrastingContentColorChoosesReadableInk() {
        assertEquals(Color.White, classicContrastingContentColor(PrimaryBrown))
        assertEquals(Color.White, classicContrastingContentColor(PrimaryBlack))
        assertEquals(Color.Black, classicContrastingContentColor(PrimaryGreen))
        assertEquals(Color.Black, classicContrastingContentColor(Color(0xFFFFF8E7)))
        assertEquals(Color.Black, classicContrastingContentColor(Color.White))
    }

    @Test
    fun classicCollapsibleTopBarStateTracksScrollAndClamps() {
        var enabled = true
        val deltas = mutableListOf<Float>()
        val state = ClassicCollapsibleTopBarState(
            maxCollapsePx = 100f,
            scope = CoroutineScope(Dispatchers.Unconfined),
            enabledProvider = { enabled },
            canSnapCollapsed = { true },
            onScrollDelta = { consumedY, _ -> deltas += consumedY },
        )

        state.nestedScrollConnection.onPostScroll(Offset(0f, -40f), Offset.Zero, NestedScrollSource.UserInput)
        assertEquals(-40f, state.offsetPx, 0.001f)
        state.nestedScrollConnection.onPostScroll(Offset(0f, -90f), Offset.Zero, NestedScrollSource.UserInput)
        assertEquals(-100f, state.offsetPx, 0.001f)
        // Overscroll down at top still expands a partially/fully collapsed bar.
        state.nestedScrollConnection.onPostScroll(Offset.Zero, Offset(0f, 60f), NestedScrollSource.UserInput)
        assertEquals(-40f, state.offsetPx, 0.001f)
        state.nestedScrollConnection.onPostScroll(Offset(0f, 80f), Offset.Zero, NestedScrollSource.UserInput)
        assertEquals(0f, state.offsetPx, 0.001f)

        enabled = false
        state.nestedScrollConnection.onPostScroll(Offset(0f, -50f), Offset.Zero, NestedScrollSource.UserInput)
        assertEquals(0f, state.offsetPx, 0.001f)
        assertEquals(listOf(-40f, -90f, 0f, 80f, -50f), deltas)

        enabled = true
        state.nestedScrollConnection.onPostScroll(Offset(0f, -30f), Offset.Zero, NestedScrollSource.UserInput)
        state.reset()
        assertEquals(0f, state.offsetPx, 0.001f)
    }

    @Test
    fun classicCollapsibleTopBarStateScrollSnapModeDoesNotExpandMidList() {
        var atTop = false
        val state = ClassicCollapsibleTopBarState(
            maxCollapsePx = 100f,
            scope = CoroutineScope(Dispatchers.Unconfined),
            enabledProvider = { true },
            canSnapCollapsed = { !atTop },
            enterAlways = false,
        )

        state.nestedScrollConnection.onPostScroll(Offset(0f, -100f), Offset.Zero, NestedScrollSource.UserInput)
        assertEquals(-100f, state.offsetPx, 0.001f)
        // Scrolling up while mid-list does not expand when enterAlways = false
        state.nestedScrollConnection.onPostScroll(Offset(0f, 60f), Offset.Zero, NestedScrollSource.UserInput)
        assertEquals(-100f, state.offsetPx, 0.001f)
        // Returning to top expands the bar
        atTop = true
        state.nestedScrollConnection.onPostScroll(Offset(0f, 60f), Offset.Zero, NestedScrollSource.UserInput)
        assertEquals(-40f, state.offsetPx, 0.001f)
        state.nestedScrollConnection.onPostScroll(Offset.Zero, Offset(0f, 50f), NestedScrollSource.UserInput)
        assertEquals(0f, state.offsetPx, 0.001f)
    }

    @Test
    fun classicCollapsibleTopBarStatePreScrollModeConsumesCollapseAndTopExpansion() {
        var canCollapse = false
        var distanceToTop = Float.POSITIVE_INFINITY
        val deltas = mutableListOf<Float>()
        val state = ClassicCollapsibleTopBarState(
            maxCollapsePx = 100f,
            scope = CoroutineScope(Dispatchers.Unconfined),
            enabledProvider = { true },
            canSnapCollapsed = { true },
            enterAlways = false,
            consumePreScroll = true,
            canCollapse = { canCollapse },
            distanceToTopPx = { distanceToTop },
            onScrollDelta = { consumedY, _ -> deltas += consumedY },
        )

        // Short unscrollable page does not start collapsing.
        assertEquals(Offset.Zero, state.nestedScrollConnection.onPreScroll(Offset(0f, -40f), NestedScrollSource.UserInput))
        assertEquals(0f, state.offsetPx, 0.001f)

        // Scrollable page consumes collapse in pre-scroll up to maxCollapsePx.
        canCollapse = true
        assertEquals(Offset(0f, -60f), state.nestedScrollConnection.onPreScroll(Offset(0f, -60f), NestedScrollSource.UserInput))
        assertEquals(-60f, state.offsetPx, 0.001f)
        assertEquals(Offset(0f, -40f), state.nestedScrollConnection.onPreScroll(Offset(0f, -90f), NestedScrollSource.UserInput))
        assertEquals(-100f, state.offsetPx, 0.001f)

        // Horizontal swipe does not move the top bar.
        assertEquals(Offset.Zero, state.nestedScrollConnection.onPreScroll(Offset(120f, 0f), NestedScrollSource.UserInput))
        assertEquals(-100f, state.offsetPx, 0.001f)

        // Mid-list upward scroll does not expand in non-enterAlways mode.
        assertEquals(Offset.Zero, state.nestedScrollConnection.onPreScroll(Offset(0f, 50f), NestedScrollSource.UserInput))
        assertEquals(-100f, state.offsetPx, 0.001f)

        // Crossing top boundary expands only by the excess over distanceToTop, leaving 10f for the list.
        distanceToTop = 10f
        assertEquals(Offset(0f, 30f), state.nestedScrollConnection.onPreScroll(Offset(0f, 40f), NestedScrollSource.UserInput))
        assertEquals(-70f, state.offsetPx, 0.001f)

        // At top, consumes remaining expansion and lets excess pass through (e.g. pull-to-refresh).
        distanceToTop = 0f
        assertEquals(Offset(0f, 70f), state.nestedScrollConnection.onPreScroll(Offset(0f, 90f), NestedScrollSource.UserInput))
        assertEquals(0f, state.offsetPx, 0.001f)
        assertEquals(listOf(-60f, -40f, 30f, 70f), deltas)
    }

    @Test
    fun classicCollapsibleTopBarStatePreScrollEnterAlwaysExpandsMidList() {
        val state = ClassicCollapsibleTopBarState(
            maxCollapsePx = 100f,
            scope = CoroutineScope(Dispatchers.Unconfined),
            enabledProvider = { true },
            canSnapCollapsed = { true },
            enterAlways = true,
            consumePreScroll = true,
            distanceToTopPx = { Float.POSITIVE_INFINITY },
        )

        assertEquals(Offset(0f, -100f), state.nestedScrollConnection.onPreScroll(Offset(0f, -120f), NestedScrollSource.UserInput))
        assertEquals(-100f, state.offsetPx, 0.001f)
        assertEquals(Offset(0f, 45f), state.nestedScrollConnection.onPreScroll(Offset(0f, 45f), NestedScrollSource.UserInput))
        assertEquals(-55f, state.offsetPx, 0.001f)
    }
}
