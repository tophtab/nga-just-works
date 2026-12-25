package gov.anzong.androidnga.activity.compose.drawer

import org.junit.Assert.*
import org.junit.Test

class MiuixThreeDestinationTest {
    private val destinations = listOf("bookmark", "all", "profile")

    @Test fun defaultsAreExactlyTheThreeRequestedDestinations() {
        assertEquals(destinations, MiuixHomeNavigationPolicy.visible(MiuixHomeNavigationPolicy.load(null, null)))
    }

    @Test fun oldSortAndHiddenFlagsCannotChangeNewDestinations() {
        val old = """{"v":1,"style":"floating","order":["club","games","bookmark"],"hidden":["bookmark","other","wow"]}"""
        val config = MiuixHomeNavigationPolicy.load(old, "[\"games\",\"wow\"]")
        assertEquals(destinations, MiuixHomeNavigationPolicy.visible(config))
        assertEquals("floating", config.style)
    }

    @Test fun legacyClassicBoardOrderIsNotImportedIntoMainNavigation() {
        assertEquals(destinations, MiuixHomeNavigationPolicy.visible(MiuixHomeNavigationPolicy.load(null, "[\"club\",\"games\"]")))
    }

    @Test fun os4StyleIsRecognizedAndRoundTrips() {
        val config = MiuixHomeNavigationPolicy.load("""{"v":2,"style":"os4"}""", null)
        assertEquals("os4", config.style)
        assertEquals(config, MiuixHomeNavigationPolicy.load(MiuixHomeNavigationPolicy.encode(config), null))
    }

    @Test fun corruptStyleFallsBackWithoutLosingDestinations() {
        val config = MiuixHomeNavigationPolicy.load("bad-json", null)
        assertEquals("classic", config.style)
        assertEquals(destinations, MiuixHomeNavigationPolicy.visible(config))
    }

    @Test fun selectingProfileIsARealStableDestination() {
        val config = MiuixHomeNavigationPolicy.load(null, null)
        assertEquals("profile", MiuixHomeNavigationPolicy.selected(config, "profile"))
        assertEquals("all", MiuixHomeNavigationPolicy.selected(config, "all"))
        assertEquals("bookmark", MiuixHomeNavigationPolicy.selected(config, "retired-category"))
    }

    @Test fun allCategoryIndicesMapToTheOriginalSourceRatherThanFilteredPositions() {
        val source = listOf("wow", "bookmark", "games", "club")
        val indices = MiuixHomeNavigationPolicy.allBoardIndices(source)
        assertEquals(listOf(0, 2, 3), indices)
        assertEquals(listOf("wow", "games", "club"), indices.map(source::get))
        assertEquals(emptyList<Int>(), MiuixHomeNavigationPolicy.allBoardIndices(listOf("bookmark")))
        assertEquals(emptyList<Int>(), MiuixHomeNavigationPolicy.allBoardIndices(emptyList()))
    }

    @Test fun selectionUsesTheSameStableIdsForEveryStyleAndAfterSourceReload() {
        for (style in listOf("classic", "floating", "os4", "liquid")) {
            val config = MiuixHomeNavigationConfig(style)
            for (id in destinations) assertEquals(id, MiuixHomeNavigationPolicy.selected(config, id))
            for (removedId in listOf(null, "wow", "games", "")) {
                assertEquals("bookmark", MiuixHomeNavigationPolicy.selected(config, removedId))
            }
        }
        // This exercises production policy only, not animation/cancellation or pointer input.
        assertEquals(listOf(1, 2), MiuixHomeNavigationPolicy.allBoardIndices(listOf("bookmark", "club", "games")))
    }

    @Test fun os4DoesNotRaiseTheAppMinimumSdkOrEnterOldPlatformBlur() {
        for (sdk in listOf(29, 30, 31, 32)) assertEquals("floating", MiuixHomeNavigationPolicy.platformStyle("os4", sdk))
        for (sdk in listOf(33, 34, 37)) assertEquals("os4", MiuixHomeNavigationPolicy.platformStyle("os4", sdk))
        assertEquals("classic", MiuixHomeNavigationPolicy.platformStyle("classic", 29))
        assertEquals("floating", MiuixHomeNavigationPolicy.platformStyle("floating", 29))
    }
}
