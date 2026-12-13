package gov.anzong.androidnga.activity.compose.drawer

import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileActionFence.Action
import org.junit.Assert.*
import org.junit.Test

/** Real pure production fence/selection; no Activity, HTTP, or copied business implementation. */
class MiuixMyProfileActionFenceTest {
    private val a = MiuixMyProfileOwner.create("101", "A", null, "session-a")!!
    private fun details() = MiuixMyProfileDetails("101", "Server A", null, "会员", "1", "2020", "1", "正常", "[b]full[/b]", null)
    private class Fixture(val first: MiuixMyProfileOwner, details: MiuixMyProfileDetails) {
        var owner: MiuixMyProfileOwner? = first
        var state = MiuixMyProfileState(owner = first, details = details)
        val fence = MiuixMyProfileActionFence({ state }, { owner }).also { it.setHost(true, true) }
        fun lease() = requireNotNull(fence.capture())
    }
    @Test fun onlyCurrentOwnerClosureDispatches() {
        val f = Fixture(a, details())
        var calls = 0
        val click = f.fence.guard(f.lease(), Action.TOPICS) { calls++; assertEquals("101", it.details?.uid) }
        click()
        assertEquals(1, calls)
    }
    @Test fun leavingAndReenteringNeverRevivesCapturedClosure() {
        val f = Fixture(a, details()); var calls = 0
        val click = f.fence.guard(f.lease(), Action.COPY) { calls++ }
        f.fence.setHost(false, true); click()
        f.fence.setHost(true, true); click()
        assertEquals(0, calls)
    }
    @Test fun stopStartNeverRevivesCapturedClosureEvenIfSnapshotRetained() {
        val f = Fixture(a, details()); var calls = 0
        val click = f.fence.guard(f.lease(), Action.COPY) { calls++ }
        f.fence.setHost(true, false); click()
        f.fence.setHost(true, true); click()
        assertEquals(0, calls)
        assertNotNull(f.fence.current(f.lease()))
    }
    @Test fun changedUidRejectsBeforeAccountNotificationArrives() {
        val f = Fixture(a, details()); var calls = 0
        val click = f.fence.guard(f.lease(), Action.AI) { calls++ }
        f.owner = MiuixMyProfileOwner.create("202", "B", null, "session-b")
        click(); assertEquals(0, calls)
        assertNull(f.fence.capture())
    }
    @Test fun sameUidChangedCredentialRejectsBeforeNotification() {
        val f = Fixture(a, details()); var calls = 0
        val click = f.fence.guard(f.lease(), Action.BLACKLIST) { calls++ }
        f.owner = MiuixMyProfileOwner.create("101", "A", null, "session-new")
        click(); assertEquals(0, calls)
    }
    @Test fun changedOwnerKeyRejectsEvenAfterSameAccountReturns() {
        val f = Fixture(a, details()); val lease = f.lease()
        f.state = f.state.copy(ownerKey = Any())
        assertNull(f.fence.current(lease))
    }
    @Test fun revocationPrecedesDismissCallbackAndDoesNotReuseRequestGeneration() {
        val f = Fixture(a, details()); var calls = 0
        val click = f.fence.guard(f.lease(), Action.COPY) { calls++ }
        f.fence.onRevoked = click
        f.fence.revoke()
        click(); assertEquals(0, calls)
        assertNotNull(f.fence.current(f.lease()))
    }
    @Test fun disposePermanentlyRejectsCapturedClosures() {
        val f = Fixture(a, details()); var calls = 0
        val click = f.fence.guard(f.lease(), Action.BROWSER) { calls++ }
        f.fence.dispose(); f.fence.setHost(true, true); click()
        assertEquals(0, calls); assertNull(f.fence.capture())
    }
    @Test fun selfSelectionKeepsUsefulActionsButNeverOffersANewBlacklist() {
        val f = Fixture(a, details())
        val actions = MiuixMyProfileActionFence.selection(f.state)
        assertTrue(actions.containsAll(listOf(Action.AI, Action.TOPICS, Action.REPLIES,
            Action.AVATAR, Action.BROWSER, Action.COPY, Action.REFRESH, Action.SIGNATURE)))
        assertFalse(Action.BLACKLIST in actions)
        assertFalse(Action.MESSAGE in actions)
        assertEquals(listOf(Action.BROWSER, Action.COPY, Action.REFRESH),
            MiuixMyProfileActionFence.selection(f.state.copy(details = null)))
        assertEquals(listOf(Action.BROWSER, Action.COPY), MiuixMyProfileActionFence.selection(f.state.copy(loading = true)))
        assertTrue(MiuixMyProfileActionFence.selection(f.state.copy(owner = null)).isEmpty())
        assertFalse(Action.AI in MiuixMyProfileActionFence.selection(f.state.copy(details = details().copy(uid = "202"))))
    }
    @Test fun signatureResultSurvivesLegitimateStopButUiLeaseDoesNotAndResultIsOneShot() {
        val f = Fixture(a, details()); val lease = f.lease()
        val ticket = requireNotNull(f.fence.beginEdit(lease, Action.SIGNATURE))
        f.fence.setHost(true, false)
        f.state = f.state.copy(details = null)
        assertNull(f.fence.current(lease))
        assertTrue(f.fence.acceptsResult(ticket, -1, true))
        assertFalse(f.fence.acceptsResult(ticket, -1, true))
    }
    @Test fun avatarUsesActualLegacy123AndRequiresPayload() {
        val f = Fixture(a, details())
        val ticket = requireNotNull(f.fence.beginEdit(f.lease(), Action.AVATAR))
        assertFalse(f.fence.acceptsResult(ticket, -1, true))
        assertFalse(f.fence.acceptsResult(ticket, 123, false))
        assertTrue(f.fence.acceptsResult(ticket, 123, true))
    }
    @Test fun editorResultRejectsChangedCredentialsTabExitAndDisposedOwner() {
        for (change in 0..3) {
            val f = Fixture(a, details()); val ticket = requireNotNull(f.fence.beginEdit(f.lease(), Action.SIGNATURE))
            when (change) {
                0 -> f.owner = MiuixMyProfileOwner.create("101", "A", null, "session-new")
                1 -> f.fence.setHost(false, false)
                2 -> f.fence.dispose()
                3 -> f.state = f.state.copy(ownerKey = Any())
            }
            assertFalse(f.fence.acceptsResult(ticket, -1, true))
        }
    }
}
