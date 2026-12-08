package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollableState
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileActionFence.Action
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Exercises the production visibility policy and real session/fence during a Compose scroll session. */
class MiuixProfileScrollVisibilityTest {
    private val owner = MiuixMyProfileOwner.create("101", "A", null, "session-a")!!
    private val details = MiuixMyProfileDetails("101", "A", null, "会员", "1", "2020", "1", "正常", "[b]full[/b]", null)
    private fun visible(selected: String = "profile", pending: Boolean = false, drag: Boolean = false,
                        current: Int = 2, settled: Int = 2, offset: Float = 0f) =
        MiuixHomeNavigationPolicy.profileActive(selected, pending, drag, current, settled, offset)

    private inner class Fixture {
        val jobs = mutableListOf<() -> Unit>()
        var requests = 0
        var cancels = 0
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, reply ->
            requests++
            reply(details)
            MiuixMyProfileCancel { cancels++ }
        }) {}
        val session = MiuixMyProfileSession(controller, { owner }, { block ->
            jobs += block
            MiuixMyProfileCancel {}
        })
        val fence = MiuixMyProfileActionFence({ controller.state }, { owner })
        init { session.start(); drain(); fence.setHost(true, true) }
        fun drain() { val pending = jobs.toList(); jobs.clear(); pending.forEach { it() } }
        fun update(active: Boolean, started: Boolean = true) {
            session.setActive(active)
            fence.setHost(active, started)
            drain()
        }
    }

    @Test fun realZeroOffsetScrollableSessionCannotRevokeTheSignatureOrRefreshTheOwner() = runBlocking {
        val f = Fixture()
        val originalState = f.controller.state
        val originalOwnerKey = originalState.ownerKey
        val originalDetails = originalState.details
        val originalCancels = f.cancels // An inline loader completion cancels its returned handle.
        val lease = requireNotNull(f.fence.capture())
        var signatureClicks = 0
        val retainedSignature = f.fence.guard(lease, Action.SIGNATURE) { signatureClicks++ }
        // This is an actual Compose generic scroll session, not a Boolean stand-in.
        val parent = ScrollableState { it }
        repeat(8) {
            parent.scroll(MutatePriority.Default) {
                assertTrue(parent.isScrollInProgress)
                // No horizontal drag, destination change or horizontal displacement happened.
                assertTrue(visible())
                f.update(visible())
                assertSame(originalState, f.controller.state)
                assertSame(originalOwnerKey, f.controller.state.ownerKey)
                assertSame(originalDetails, f.controller.state.details)
            }
            assertFalse(parent.isScrollInProgress)
        }
        retainedSignature()
        assertEquals(1, signatureClicks)
        assertEquals(1, f.requests)
        assertEquals(originalCancels, f.cancels)
        assertFalse(f.controller.state.loading)
    }

    @Test fun horizontalDragPendingNavigationAndUnsettledPagesStillDeactivate() {
        assertFalse(visible(drag = true))
        assertFalse(visible(pending = true))
        assertFalse(visible(selected = "all"))
        assertFalse(visible(current = 1))
        assertFalse(visible(settled = 1))
        assertFalse(visible(offset = 0.01f))
        assertFalse(visible(offset = -0.01f))
        assertFalse(visible(offset = Float.NaN))
        assertTrue(visible())
    }

    @Test fun actualPageDepartureStillRevokesOldClicksWithoutReloadingTheSameLoadedOwner() {
        val f = Fixture()
        val oldOwner = f.controller.state.ownerKey
        val oldDetails = f.controller.state.details
        var clicks = 0
        val oldClick = f.fence.guard(requireNotNull(f.fence.capture()), Action.SIGNATURE) { clicks++ }
        f.update(visible(drag = true))
        oldClick()
        assertEquals(0, clicks)
        assertNull(f.fence.capture())
        f.update(visible())
        oldClick()
        assertEquals(0, clicks)
        assertSame(oldOwner, f.controller.state.ownerKey)
        assertSame(oldDetails, f.controller.state.details)
        assertEquals(1, f.requests)
        assertNotNull(f.fence.capture())
    }

    @Test fun backgroundStopRetainsLoadedDataButRevokesTheVisibleDestinationsOldLease() {
        val f = Fixture()
        val cachedState = f.controller.state
        val oldLease = requireNotNull(f.fence.capture())
        f.session.stop()
        f.fence.setHost(visible(), false)
        assertSame(cachedState, f.controller.state)
        assertNull(f.fence.capture())
        assertNull(f.fence.current(oldLease))
        f.session.setActive(visible())
        f.drain()
        assertEquals(1, f.requests)
        f.session.start()
        f.fence.setHost(visible(), true)
        f.drain()
        assertSame(cachedState, f.controller.state)
        assertEquals(1, f.requests)
        assertNull("Retained content must not revive the old action generation", f.fence.current(oldLease))
        assertNotNull(f.fence.capture())
    }
}
