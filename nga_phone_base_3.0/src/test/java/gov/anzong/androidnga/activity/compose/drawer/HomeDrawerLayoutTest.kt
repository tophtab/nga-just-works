package gov.anzong.androidnga.activity.compose.drawer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure layout policy tests, not Android measurement or Compose rendering tests. */
class HomeDrawerLayoutTest {

    @Test
    fun phoneKeepsOverlayEvenInAWideWindow() {
        listOf(360f, 640f, 800f, 1280f).forEach { width ->
            assertOverlay(homeDrawerLayout(false, width, 280f))
            assertOverlay(homeDrawerLayout(false, width, 300f))
        }
    }

    @Test
    fun ordinaryTabletReservesEachSkinsActualDrawerWidth() {
        assertPersistent(homeDrawerLayout(true, 800f, 280f), 280f)
        assertPersistent(homeDrawerLayout(true, 800f, 300f), 300f)
    }

    @Test
    fun classicNeeds640DpIncluding360DpForContent() {
        assertOverlay(homeDrawerLayout(true, 600f, 280f))
        assertOverlay(homeDrawerLayout(true, 639.99f, 280f))
        assertPersistent(homeDrawerLayout(true, 640f, 280f), 280f)
    }

    @Test
    fun miuixFallsBackAt640DpAndNeeds660Dp() {
        assertOverlay(homeDrawerLayout(true, 640f, 300f))
        assertOverlay(homeDrawerLayout(true, 659.99f, 300f))
        assertPersistent(homeDrawerLayout(true, 660f, 300f), 300f)
    }

    @Test
    fun smallDrawerStillRequiresAtLeast600DpOfUnreservedWindowWidth() {
        assertOverlay(homeDrawerLayout(true, 599.99f, 200f))
        assertPersistent(homeDrawerLayout(true, 600f, 200f), 200f)
    }

    @Test
    fun widePolicyUsesUnreservedParentWidthWithoutFeedingBackTheContentWidth() {
        val availableWidth = 800f
        val drawerWidth = 300f
        val layout = homeDrawerLayout(true, availableWidth, drawerWidth)

        assertPersistent(layout, drawerWidth)
        // The caller reserves this space once. Re-evaluation still uses the original parent.
        assertEquals(500f, availableWidth - layout.contentStartPaddingDp, 0f)
        assertEquals(layout, homeDrawerLayout(true, availableWidth, drawerWidth))
    }

    @Test
    fun persistentPolicyLeavesAtLeast360DpAndReservesExactlyTheSheetWidth() {
        listOf(280f to 640f, 300f to 660f, 440f to 800f).forEach { (drawerWidth, width) ->
            val layout = homeDrawerLayout(true, width, drawerWidth)

            assertPersistent(layout, drawerWidth)
            assertEquals(360f, width - layout.contentStartPaddingDp, 0f)
        }
    }

    @Test
    fun resizingAndDeviceReclassificationDoNotLatchPersistentMode() {
        assertPersistent(homeDrawerLayout(true, 800f, 300f), 300f)
        assertOverlay(homeDrawerLayout(true, 500f, 300f))
        assertPersistent(homeDrawerLayout(true, 800f, 300f), 300f)
        assertOverlay(homeDrawerLayout(false, 800f, 300f))
    }

    @Test
    fun invalidOrUnboundedConstraintsCannotEnablePersistentMode() {
        listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY).forEach { width ->
            assertOverlay(homeDrawerLayout(true, width, 300f))
        }
        listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY).forEach { drawerWidth ->
            assertOverlay(homeDrawerLayout(true, 800f, drawerWidth))
        }
    }

    private fun assertOverlay(layout: HomeDrawerLayout) {
        assertEquals(HomeDrawerLayoutMode.Overlay, layout.mode)
        assertFalse(layout.isPersistent)
        assertEquals(0f, layout.contentStartPaddingDp, 0f)
    }

    private fun assertPersistent(layout: HomeDrawerLayout, drawerWidth: Float) {
        assertEquals(HomeDrawerLayoutMode.Persistent, layout.mode)
        assertTrue(layout.isPersistent)
        assertEquals(drawerWidth, layout.contentStartPaddingDp, 0f)
    }
}
