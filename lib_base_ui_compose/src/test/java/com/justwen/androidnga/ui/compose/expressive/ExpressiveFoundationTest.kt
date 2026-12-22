package com.justwen.androidnga.ui.compose.expressive

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpressiveFoundationTest {

    @Test
    fun expressivePalettesProvideTonalSurfaceHierarchyAndReadableBars() {
        listOf(0, 1, 2).forEach { themeIndex ->
            val lightScheme = expressiveColorSchemeFor(context = null, darkTheme = false, themeIndex = themeIndex, dynamicColor = false)
            val lightColors = expressiveClassicColorsFor(lightScheme, darkTheme = false)
            assertFalse(lightColors.isDark)
            assertTrue("Light Expressive toolbar should be bright tonal surface", lightColors.toolbarBackground.luminance() > 0.5f)
            assertTrue("Light Expressive toolbar text should be dark ink", lightColors.toolbarText.luminance() < 0.3f)
            assertNotEquals(lightColors.windowBackground, lightColors.rowPrimary)
            assertEquals(lightScheme.primary, lightColors.primary)
            assertEquals(lightScheme.surfaceContainer, lightColors.toolbarBackground)

            val darkScheme = expressiveColorSchemeFor(context = null, darkTheme = true, themeIndex = themeIndex, dynamicColor = false)
            val darkColors = expressiveClassicColorsFor(darkScheme, darkTheme = true)
            assertTrue(darkColors.isDark)
            assertTrue("Dark Expressive toolbar should be dark surface", darkColors.toolbarBackground.luminance() < 0.2f)
            assertTrue("Dark Expressive toolbar text should be light ink", darkColors.toolbarText.luminance() > 0.5f)
            assertNotEquals(darkColors.windowBackground, darkColors.rowPrimary)
            assertEquals(darkScheme.primary, darkColors.primary)
        }
        val brown = expressiveColorSchemeFor(null, darkTheme = false, themeIndex = 0, dynamicColor = false)
        val green = expressiveColorSchemeFor(null, darkTheme = false, themeIndex = 1, dynamicColor = false)
        val indigo = expressiveColorSchemeFor(null, darkTheme = false, themeIndex = 2, dynamicColor = false)
        assertNotEquals(brown.primary, green.primary)
        assertNotEquals(green.primary, indigo.primary)
        assertNotEquals(brown.primary, indigo.primary)
    }

    @Test
    fun expressiveSegmentedItemShapesMatchGroupPositions() {
        assertEquals(RoundedCornerShape(20.dp), ExpressiveShapes.segmentedItem(0, 1))
        assertEquals(
            RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
            ExpressiveShapes.segmentedItem(0, 3),
        )
        assertEquals(
            RoundedCornerShape(6.dp),
            ExpressiveShapes.segmentedItem(1, 3),
        )
        assertEquals(
            RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
            ExpressiveShapes.segmentedItem(2, 3),
        )
    }

    @Test
    fun expressiveShapeSystemUsesExpressiveGeometry() {
        assertEquals(RoundedCornerShape(28.dp), ExpressiveShapes.dialog)
        assertEquals(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), ExpressiveShapes.bottomSheet)
        assertEquals(RoundedCornerShape(20.dp), ExpressiveShapes.card)
        assertEquals(RoundedCornerShape(18.dp), ExpressiveShapes.itemCard)
        assertEquals(RoundedCornerShape(18.dp), ExpressiveShapes.fab)
        assertEquals(CircleShape, ExpressiveShapes.pill)
        assertEquals(ExpressiveShapes.itemCard, ExpressiveM3Shapes.medium)
        assertEquals(RoundedCornerShape(24.dp), ExpressiveM3Shapes.large)
        assertEquals(ExpressiveShapes.dialog, ExpressiveM3Shapes.extraLarge)
    }
}
