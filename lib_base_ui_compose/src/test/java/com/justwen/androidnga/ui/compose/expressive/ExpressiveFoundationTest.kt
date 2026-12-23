package com.justwen.androidnga.ui.compose.expressive

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpressiveFoundationTest {

    @Test
    fun expressivePalettesProvideInvertedTonalHierarchyAndDistinctSchemes() {
        val lightPrimaries = mutableSetOf<Int>()
        ExpressiveColorPreset.entries.forEach { preset ->
            val lightScheme = expressiveColorSchemeFor(
                context = null,
                darkTheme = false,
                presetKey = preset.key,
                dynamicColor = false,
            )
            val lightColors = expressiveClassicColorsFor(lightScheme, darkTheme = false)
            assertFalse(lightColors.isDark)
            assertTrue("Light Expressive canvas should be bright", lightColors.windowBackground.luminance() > 0.85f)
            assertTrue("Light Expressive toolbar text should be dark ink", lightColors.toolbarText.luminance() < 0.3f)
            assertTrue(
                "Light Expressive cards should sit slightly deeper in tone than surface canvas",
                lightColors.rowPrimary.luminance() < lightColors.windowBackground.luminance(),
            )
            assertNotEquals(lightScheme.primary, lightScheme.tertiary)
            assertEquals(lightScheme.surface, lightColors.windowBackground)
            assertEquals(lightScheme.surfaceContainerLow, lightColors.rowPrimary)
            lightPrimaries += lightScheme.primary.hashCode()

            val darkScheme = expressiveColorSchemeFor(
                context = null,
                darkTheme = true,
                presetKey = preset.key,
                dynamicColor = false,
            )
            val darkColors = expressiveClassicColorsFor(darkScheme, darkTheme = true)
            assertTrue(darkColors.isDark)
            assertTrue("Dark Expressive toolbar should be dark surface", darkColors.toolbarBackground.luminance() < 0.2f)
            assertTrue("Dark Expressive toolbar text should be light ink", darkColors.toolbarText.luminance() > 0.5f)
            assertNotEquals(darkColors.windowBackground, darkColors.rowPrimary)
            assertEquals(darkScheme.primary, darkColors.primary)
        }
        assertEquals(ExpressiveColorPreset.entries.size, lightPrimaries.size)
        assertEquals(ExpressiveColorPreset.VIOLET, ExpressiveColorPreset.fromKey("unknown"))
    }

    @Test
    fun expressiveSegmentedShapesMatchPositions() {
        assertEquals(RoundedCornerShape(24.dp), ExpressiveShapes.segmentedItem(0, 1))
        assertEquals(
            RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
            ExpressiveShapes.segmentedItem(0, 3),
        )
        assertEquals(RoundedCornerShape(6.dp), ExpressiveShapes.segmentedItem(1, 3))
        assertEquals(
            RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp),
            ExpressiveShapes.segmentedItem(2, 3),
        )
    }

    @Test
    fun expressivePaginationLayoutMatchesClassicFivePageWidth() {
        listOf(330f, 354f, 363f, 382f).forEach { innerWidth ->
            (1..5).forEach { count ->
                val layout = resolveExpressivePaginationLayout(count, innerWidthDp = innerWidth)
                assertEquals("width=$innerWidth count=$count", ExpressivePaginationMode.FIXED_EQUAL, layout.mode)
                assertEquals(innerWidth / count, layout.slotWidthDp, 1e-3f)
            }
            listOf(6, 7, 20, 120).forEach { count ->
                val layout = resolveExpressivePaginationLayout(count, innerWidthDp = innerWidth)
                assertEquals("width=$innerWidth count=$count", ExpressivePaginationMode.SCROLLABLE, layout.mode)
                assertEquals(innerWidth / 5f, layout.slotWidthDp, 1e-3f)
                assertEquals(innerWidth, layout.slotWidthDp * 5f, 1e-3f)
            }
        }
    }

    @Test
    fun expressiveShapeSystemUsesExpressiveGeometry() {
        assertEquals(RoundedCornerShape(32.dp), ExpressiveShapes.dialog)
        assertEquals(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), ExpressiveShapes.bottomSheet)
        assertEquals(RoundedCornerShape(28.dp), ExpressiveShapes.heroCard)
        assertEquals(RoundedCornerShape(24.dp), ExpressiveShapes.card)
        assertEquals(RoundedCornerShape(20.dp), ExpressiveShapes.itemCard)
        assertEquals(RoundedCornerShape(20.dp), ExpressiveShapes.fab)
        assertEquals(CircleShape, ExpressiveShapes.pill)
        assertEquals(ExpressiveShapes.itemCard, ExpressiveM3Shapes.medium)
        assertEquals(ExpressiveShapes.dialog, ExpressiveM3Shapes.extraLarge)
    }

    @Test
    fun expressivePillTrackTracksFingerContinuouslyAndClampsBounds() {
        assertEquals(1f, expressiveTabFocus(1f, 1), 1e-4f)
        assertEquals(0.5f, expressiveTabFocus(1.5f, 1), 1e-4f)
        assertEquals(0.5f, expressiveTabFocus(1.5f, 2), 1e-4f)
        assertEquals(0f, expressiveTabFocus(1.5f, 4), 1e-4f)

        val atZero = expressiveFixedPillRange(position = 0f, count = 4, innerWidth = 400f, inset = 3f)
        assertEquals(3f, atZero.left, 1e-3f)
        assertEquals(100f, atZero.width, 1e-3f)

        val mid = expressiveFixedPillRange(position = 0.5f, count = 4, innerWidth = 400f, inset = 3f)
        assertEquals(114f, mid.width, 1e-3f)
        assertEquals(103f, mid.left + mid.width / 2f, 1e-3f)

        val clamped = expressiveFixedPillRange(position = 9f, count = 4, innerWidth = 400f, inset = 3f)
        assertEquals(303f, clamped.left, 1e-3f)
        assertEquals(100f, clamped.width, 1e-3f)

        val bounds = mapOf(0 to (0f to 80f), 1 to (80f to 100f), 2 to (180f to 120f))
        val interp = expressiveInterpolatedPillRange(position = 1.5f, bounds = bounds, count = 3)
        assertNotNull(interp)
        assertTrue(interp!!.width > 110f)
        assertTrue(interp.left >= 0f && interp.left + interp.width <= 300f)
    }
}
