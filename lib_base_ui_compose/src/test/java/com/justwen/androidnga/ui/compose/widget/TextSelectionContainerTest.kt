package com.justwen.androidnga.ui.compose.widget

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import androidx.collection.LongObjectMap
import androidx.collection.emptyLongObjectMap
import androidx.collection.longObjectMapOf
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.selection.Selectable
import androidx.compose.foundation.text.selection.Selection
import androidx.compose.foundation.text.selection.SelectionAdjustment
import androidx.compose.foundation.text.selection.SelectionRegistrar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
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

    @Test
    fun anchorPreservingRegistrarRewritesOnlyEndHandleWordUpdatesUntilEnd() {
        val delegate = FakeSelectionRegistrar()
        val registrar = AnchorPreservingSelectionRegistrar(delegate)
        val coords = FakeLayoutCoordinates
        val initialWord = Selection(
            start = Selection.AnchorInfo(ResolvedTextDirection.Ltr, 4, 1L),
            end = Selection.AnchorInfo(ResolvedTextDirection.Ltr, 7, 1L),
            handlesCrossed = false,
        )

        // Start Word selection with a single-selectable anchor: end-handle Word updates are rewritten.
        delegate.nextSubselections = longObjectMapOf(1L, initialWord)
        registrar.notifySelectionUpdateStart(coords, Offset.Zero, SelectionAdjustment.Word, isInTouchMode = true)
        registrar.notifySelectionUpdate(coords, Offset(1f, 0f), Offset.Zero, isStartHandle = false, SelectionAdjustment.Word, isInTouchMode = true)
        assertNotSame(SelectionAdjustment.Word, delegate.lastAdjustment)

        // Start-handle drags and non-Word adjustments pass through untouched.
        registrar.notifySelectionUpdate(coords, Offset(1f, 0f), Offset.Zero, isStartHandle = true, SelectionAdjustment.Word, isInTouchMode = true)
        assertSame(SelectionAdjustment.Word, delegate.lastAdjustment)
        registrar.notifySelectionUpdate(coords, Offset(1f, 0f), Offset.Zero, isStartHandle = false, SelectionAdjustment.Paragraph, isInTouchMode = true)
        assertSame(SelectionAdjustment.Paragraph, delegate.lastAdjustment)

        // Ending selection clears the captured anchor so subsequent updates pass through untouched.
        registrar.notifySelectionUpdateEnd()
        registrar.notifySelectionUpdate(coords, Offset(1f, 0f), Offset.Zero, isStartHandle = false, SelectionAdjustment.Word, isInTouchMode = true)
        assertSame(SelectionAdjustment.Word, delegate.lastAdjustment)

        // Non-Word start or empty subselections never capture an anchor.
        delegate.nextSubselections = longObjectMapOf(1L, initialWord)
        registrar.notifySelectionUpdateStart(coords, Offset.Zero, SelectionAdjustment.Paragraph, isInTouchMode = true)
        registrar.notifySelectionUpdate(coords, Offset(1f, 0f), Offset.Zero, isStartHandle = false, SelectionAdjustment.Word, isInTouchMode = true)
        assertSame(SelectionAdjustment.Word, delegate.lastAdjustment)

        delegate.nextSubselections = emptyLongObjectMap()
        registrar.notifySelectionUpdateStart(coords, Offset.Zero, SelectionAdjustment.Word, isInTouchMode = true)
        registrar.notifySelectionUpdate(coords, Offset(1f, 0f), Offset.Zero, isStartHandle = false, SelectionAdjustment.Word, isInTouchMode = true)
        assertSame(SelectionAdjustment.Word, delegate.lastAdjustment)
    }
}

private class FakeSelectionRegistrar : SelectionRegistrar {
    var nextSubselections: LongObjectMap<Selection> = emptyLongObjectMap()
    var lastAdjustment: SelectionAdjustment? = null
    override var subselections: LongObjectMap<Selection> = emptyLongObjectMap()
        private set

    override fun subscribe(selectable: Selectable): Selectable = selectable
    override fun unsubscribe(selectable: Selectable) = Unit
    override fun nextSelectableId(): Long = 1L
    override fun notifyPositionChange(selectableId: Long) = Unit
    override fun notifySelectionUpdateStart(
        layoutCoordinates: LayoutCoordinates,
        startPosition: Offset,
        adjustment: SelectionAdjustment,
        isInTouchMode: Boolean,
    ) {
        subselections = nextSubselections
    }
    override fun notifySelectionUpdateSelectAll(selectableId: Long, isInTouchMode: Boolean) = Unit
    override fun notifySelectionUpdate(
        layoutCoordinates: LayoutCoordinates,
        newPosition: Offset,
        previousPosition: Offset,
        isStartHandle: Boolean,
        adjustment: SelectionAdjustment,
        isInTouchMode: Boolean,
    ): Boolean {
        lastAdjustment = adjustment
        return true
    }
    override fun notifySelectionUpdateEnd() = Unit
    override fun notifySelectableChange(selectableId: Long) = Unit
}

private object FakeLayoutCoordinates : LayoutCoordinates {
    override val size: IntSize = IntSize.Zero
    override val providedAlignmentLines: Set<AlignmentLine> = emptySet()
    override val parentLayoutCoordinates: LayoutCoordinates? = null
    override val parentCoordinates: LayoutCoordinates? = null
    override val isAttached: Boolean = true
    override fun windowToLocal(relativeToWindow: Offset): Offset = relativeToWindow
    override fun localToWindow(relativeToLocal: Offset): Offset = relativeToLocal
    override fun localToRoot(relativeToLocal: Offset): Offset = relativeToLocal
    override fun localPositionOf(sourceCoordinates: LayoutCoordinates, relativeToSource: Offset): Offset = relativeToSource
    override fun localBoundingBoxOf(sourceCoordinates: LayoutCoordinates, clipBounds: Boolean): Rect = Rect.Zero
    override fun get(alignmentLine: AlignmentLine): Int = AlignmentLine.Unspecified
}
