package com.justwen.androidnga.ui.compose.widget

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSelectionContainerTest {

    @Test
    fun selectionMenuFilterKeepsOnlyCopySelectAllAndWebSearch() {
        val cases = listOf(
            TextContextMenuKeys.CopyKey to true,
            TextContextMenuKeys.SelectAllKey to true,
            TextSelectionWebSearchKey to true,
            TextContextMenuKeys.CutKey to false,
            TextContextMenuKeys.PasteKey to false,
            TextContextMenuKeys.AutofillKey to false,
            Any() to false,
            "third-party-action" to false,
        )
        cases.forEach { (key, expected) ->
            val item = TextContextMenuItem(key = key, label = "label", onClick = {})
            assertEquals("Unexpected filter result for $key", expected, isAllowedSelectionMenuComponent(item))
        }
    }

    @Test
    fun joinSelectedTextsForSearchCombinesAndTrimsSegments() {
        val cases = listOf(
            emptyList<String>() to "",
            listOf("   ", "\n\t") to "",
            listOf("  NGA 帖子  ") to "NGA 帖子",
            listOf("第一段", "第二段") to "第一段\n第二段",
        )
        cases.forEach { (segments, expected) ->
            assertEquals(expected, joinSelectedTextsForSearch(segments.map(::AnnotatedString)))
        }
    }

    @Test
    fun launchWebSearchReturnsStatusForResolvedAndMissingHandler() {
        var launched = false
        val okContext = object : ContextWrapper(null) {
            override fun startActivity(intent: Intent?) {
                launched = intent != null
            }
        }
        assertTrue(launchWebSearch(okContext, "艾泽拉斯"))
        assertTrue(launched)

        val missingHandlerContext = object : ContextWrapper(null) {
            override fun startActivity(intent: Intent?) {
                throw ActivityNotFoundException("no web search handler")
            }
        }
        assertFalse(launchWebSearch(missingHandlerContext, "艾泽拉斯"))
    }

    @Test
    fun toolbarPaletteIsAlwaysFullyOpaqueAcrossNeutralAndExpressiveThemes() {
        listOf(false, true).forEach { isDark ->
            val neutral = selectionToolbarPalette(isDark)
            assertEquals("Neutral container must be 100% opaque (isDark=$isDark)", 1f, neutral.container.alpha, 0f)
            assertEquals("Neutral content must be 100% opaque (isDark=$isDark)", 1f, neutral.content.alpha, 0f)

            val scheme = if (isDark) {
                darkColorScheme(
                    surfaceContainerHighest = Color(0xFF383441),
                    onSurface = Color(0xFFE6E1E5),
                )
            } else {
                lightColorScheme(
                    surfaceContainerHighest = Color(0xFFDFD3EE),
                    onSurface = Color(0xFF1D1B20),
                )
            }
            val expressive = selectionToolbarPalette(isDark, expressiveScheme = scheme)
            assertEquals(scheme.surfaceContainerHighest, expressive.container)
            assertEquals(scheme.onSurface, expressive.content)
            assertEquals(1f, expressive.container.alpha, 0f)
        }
    }

    @Test
    fun toolbarPositionPlacesAboveBelowOrClampedWithinWindow() {
        val window = IntSize(1080, 2400)
        val popup = IntSize(400, 140)
        val cases = listOf(
            // Normal room above: centered horizontally, placed above selection
            IntRect(300, 800, 700, 860) to IntOffset(300, 650),
            // Near left edge: clamped to horizontal margin
            IntRect(0, 800, 100, 860) to IntOffset(12, 650),
            // Near top edge: flips below selection
            IntRect(300, 120, 700, 180) to IntOffset(300, 220),
            // Tall selection covering entire screen: clamps at top safe margin
            IntRect(300, 100, 700, 2350) to IntOffset(300, 100),
        )
        cases.forEach { (selection, expected) ->
            assertEquals(
                expected,
                calculateSelectionToolbarOffset(
                    selectionBoundsInWindow = selection,
                    windowSize = window,
                    popupSize = popup,
                    horizontalMarginPx = 12,
                    topSafeMarginPx = 100,
                    bottomSafeMarginPx = 100,
                    gapAbovePx = 10,
                    gapBelowPx = 40,
                ),
            )
        }
    }
}
