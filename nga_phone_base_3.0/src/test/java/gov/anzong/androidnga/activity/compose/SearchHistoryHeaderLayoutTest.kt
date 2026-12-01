package gov.anzong.androidnga.activity.compose

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Production placement policy with measured child sizes; not a rendering/typography test. */
class SearchHistoryHeaderLayoutTest {
    @Test
    fun ordinaryPortraitKeepsTitleAndActionOnOneLine() {
        val title = IntSize(56, 24)
        val action = IntSize(68, 48)
        val placement = searchHistoryHeaderPlacement(276, title, action, 8)

        assertEquals(208, placement.clearX)
        assertEquals(0, placement.clearY)
        assertEquals(12, placement.titleY)
        assertEquals(48, placement.height)
    }

    @Test
    fun narrowLargeTextStacksWithoutSqueezingEitherMeasuredChild() {
        val title = IntSize(112, 40)
        val action = IntSize(120, 48)
        val placement = searchHistoryHeaderPlacement(196, title, action, 8)

        assertEquals(0, placement.titleY)
        assertEquals(76, placement.clearX)
        assertTrue("Action must be below the full title", placement.clearY >= title.height + 8)
        assertEquals(placement.clearY + action.height, placement.height)
    }

    @Test
    fun exactHorizontalFitStaysInlineButOnePixelLessWraps() {
        val title = IntSize(112, 40)
        val action = IntSize(120, 48)
        val inline = searchHistoryHeaderPlacement(240, title, action, 8)
        val wrapped = searchHistoryHeaderPlacement(239, title, action, 8)

        assertEquals(0, inline.clearY)
        assertEquals(48, inline.height)
        assertEquals(48, wrapped.clearY)
        assertEquals(96, wrapped.height)
    }

    @Test
    fun multilineActionIncreasesHeaderHeightInsteadOfPaintingIntoHistory() {
        val title = IntSize(168, 72)
        val action = IntSize(168, 92)
        val placement = searchHistoryHeaderPlacement(196, title, action, 8)

        assertEquals(80, placement.clearY)
        assertEquals(172, placement.height)
    }

    @Test
    fun tallInlineTitleCentersActionWithoutReducingItsTouchBounds() {
        val title = IntSize(56, 72)
        val action = IntSize(68, 48)
        val placement = searchHistoryHeaderPlacement(276, title, action, 8)

        assertEquals(0, placement.titleY)
        assertEquals(12, placement.clearY)
        assertEquals(72, placement.height)
    }

    @Test
    fun measuredSizesAcrossNarrowWidthsAndFontScalesNeverIntersectOrEscapeHeader() {
        for (width in listOf(176, 196, 276, 316)) {
            for (fontScale in listOf(1f, 1.3f, 2f, 3f)) {
                // Supply measured multiline heights when text exceeds the available width.
                val titleWidth = (56 * fontScale).toInt().coerceAtMost(width)
                val actionWidth = (52 * fontScale + 16).toInt().coerceAtMost(width)
                val title = IntSize(titleWidth, (24 * fontScale).toInt())
                val action = IntSize(actionWidth, (24 * fontScale + 8).toInt().coerceAtLeast(48))
                val p = searchHistoryHeaderPlacement(width, title, action, 8)
                val disjoint = title.width + 8 <= p.clearX ||
                    p.titleY + title.height + 8 <= p.clearY

                assertTrue("$width/$fontScale: title and action overlap: $p", disjoint)
                assertTrue("$width/$fontScale: action exceeds horizontal bounds", p.clearX >= 0 && p.clearX + action.width <= width)
                assertTrue("$width/$fontScale: title exceeds header", p.titleY >= 0 && p.titleY + title.height <= p.height)
                assertTrue("$width/$fontScale: action exceeds header", p.clearY >= 0 && p.clearY + action.height <= p.height)
            }
        }
    }
}
