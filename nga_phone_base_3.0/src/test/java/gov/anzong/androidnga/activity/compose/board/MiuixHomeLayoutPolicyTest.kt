package gov.anzong.androidnga.activity.compose.board

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure admission policy; Android/Compose still owns actual measurement and pane detection. */
class MiuixHomeLayoutPolicyTest {
    @Test
    fun fullScreenTabletCanUseCompactAfterTheRailReservesSpace() {
        // A 1000dp tablet minus its 280dp rail is not a 720dp phone.
        assertTrue(compactMiuixHomeLayout(true, true, true, 720f))
        assertTrue(compactMiuixHomeLayout(true, true, true, 1000f))
        assertTrue(compactMiuixHomeLayout(true, true, true, 1280f))
    }

    @Test
    fun fillPreferenceNeverNarrowsThePage() {
        assertFalse(compactMiuixHomeLayout(false, true, true, 1000f))
    }

    @Test
    fun phoneNeverUsesCompactEvenInLandscapeWithAnOldTabletPreference() {
        listOf(393f, 720f, 852f, 1280f).forEach { width ->
            assertFalse(compactMiuixHomeLayout(true, false, true, width))
        }
    }

    @Test
    fun splitOrWindowedTabletDoesNotNarrowAgainEvenWhenItsPaneIsWide() {
        listOf(500f, 640f, 720f, 1000f).forEach { width ->
            assertFalse(compactMiuixHomeLayout(true, true, false, width))
        }
    }

    @Test
    fun parentConstraintsVetoWsaTaskMaximumThatIsWiderThanTheUsablePane() {
        // WSA can report a 1280dp task maximum while this content only receives 500dp.
        // Even a stale/full-window metrics result must not compact that narrow pane.
        assertFalse(compactMiuixHomeLayout(true, true, true, 500f))
        assertFalse(compactMiuixHomeLayout(true, true, true, 599.99f))
        assertTrue(compactMiuixHomeLayout(true, true, true, 600f))
    }

    @Test
    fun invalidOrUnboundedParentConstraintsNeverEnableCompact() {
        listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach { width ->
            assertFalse(compactMiuixHomeLayout(true, true, true, width))
        }
    }

    @Test
    fun resizeAndPreferenceChangesDoNotLatchCompact() {
        assertTrue(compactMiuixHomeLayout(true, true, true, 720f))
        assertFalse(compactMiuixHomeLayout(true, true, true, 500f))
        assertTrue(compactMiuixHomeLayout(true, true, true, 720f))
        assertFalse(compactMiuixHomeLayout(false, true, true, 720f))
        assertFalse(compactMiuixHomeLayout(true, true, false, 720f))
        assertFalse(compactMiuixHomeLayout(true, false, true, 720f))
    }
}
