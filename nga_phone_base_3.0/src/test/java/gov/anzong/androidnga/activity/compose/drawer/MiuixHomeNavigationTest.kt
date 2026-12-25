package gov.anzong.androidnga.activity.compose.drawer

import org.junit.Assert.*
import org.junit.Test

/** Only live policy remains; persistence is owned and tested by the real ListPreference. */
class MiuixHomeNavigationTest {
    @Test fun oldHiddenAndSortFlagsCannotChangeFixedDestinations() {
        val old = """{"v":1,"style":"floating","order":["club","other"],"hidden":["bookmark","all","profile"]}"""
        assertEquals(listOf("bookmark", "all", "profile"),
            MiuixHomeNavigationPolicy.visible(MiuixHomeNavigationPolicy.load(old, null)))
    }
    @Test fun allPageFiltersOnlyFavoritesAndPreservesSourceOrder() {
        assertEquals(listOf(1, 2, 3, 4, 5), MiuixHomeNavigationPolicy.allBoardIndices(
            listOf("bookmark", "other", "games", "wow", "bliz", "club")))
        assertEquals(listOf(0, 2), MiuixHomeNavigationPolicy.allBoardIndices(listOf("club", "bookmark", "games")))
        assertEquals(emptyList<Int>(), MiuixHomeNavigationPolicy.allBoardIndices(emptyList()))
    }
    @Test fun explicitStyleWinsOverRetiredConfiguration() {
        assertEquals("os4", MiuixHomeNavigationPolicy.resolveStyle("os4", """{"style":"floating"}"""))
        assertEquals("classic", MiuixHomeNavigationPolicy.resolveStyle("damaged", """{"style":"floating"}"""))
        assertEquals("floating", MiuixHomeNavigationPolicy.resolveStyle(null, """{"style":"floating"}"""))
    }
    @Test fun liquidStyleIsSelectableAndFallsBackToFloatingBelowApi33() {
        assertEquals("liquid", MiuixHomeNavigationPolicy.style("liquid"))
        assertEquals("liquid", MiuixHomeNavigationPolicy.platformStyle("liquid", 33))
        assertEquals("floating", MiuixHomeNavigationPolicy.platformStyle("liquid", 32))
    }
    @Test fun railUsesUnreservedParentWidthAndStableTabletIdentity() {
        assertTrue(MiuixHomeNavigationPolicy.rail(true, 800f, 240f))
        assertTrue(MiuixHomeNavigationPolicy.rail(true, 600f, 240f))
        assertFalse(MiuixHomeNavigationPolicy.rail(true, 599f, 240f))
        assertFalse(MiuixHomeNavigationPolicy.rail(false, 1200f, 240f))
        assertFalse(MiuixHomeNavigationPolicy.rail(true, Float.NaN, 240f))
    }
}
