package com.justwen.androidnga.ui.compose.classic

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import com.justwen.androidnga.ui.compose.theme.PrimaryBlack
import com.justwen.androidnga.ui.compose.theme.PrimaryBrown
import com.justwen.androidnga.ui.compose.theme.PrimaryGreen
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
    fun classicTypographyUsesNaturalLineHeightAndLetterSpacing() {
        listOf(
            ClassicTypography.titleLarge,
            ClassicTypography.titleMedium,
            ClassicTypography.bodyLarge,
            ClassicTypography.bodyMedium,
            ClassicTypography.bodySmall,
            ClassicTypography.labelLarge,
        ).forEach { style ->
            assertEquals(TextUnit.Unspecified, style.lineHeight)
            assertEquals(TextUnit.Unspecified, style.letterSpacing)
        }
    }
}
