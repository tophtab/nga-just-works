package gov.anzong.androidnga.activity.compose.drawer

import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileActionFence.Action
import org.junit.Assert.*
import org.junit.Test

/** UID, not the route label or username, decides whether a target is the viewer. */
class MiuixProfileBlacklistTest {
    private val viewer = MiuixMyProfileOwner.create("101", "Viewer", null, "session-a")!!
    private fun details(uid: String) = MiuixMyProfileDetails(uid, "Viewer", null, "会员", "1", "2020", "0", "正常", "sign", null)
    private fun targetState(query: String, uid: String) = MiuixMyProfileState(
        owner = viewer, details = details(uid), target = MiuixMyProfileTarget(query, null, null))

    @Test fun externallyResolvedSelfCannotBeBlacklistedOrMessaged() {
        for (query in listOf("uid=101", "username=Viewer")) {
            val actions = MiuixMyProfileActionFence.selection(targetState(query, "101"))
            assertFalse("External self must not expose a new blacklist: $query", Action.BLACKLIST in actions)
            assertFalse("Self must not inherit another-user message permission", Action.MESSAGE in actions)
            assertTrue(actions.containsAll(listOf(Action.AI, Action.TOPICS, Action.REPLIES,
                Action.BROWSER, Action.COPY, Action.REFRESH)))
        }
    }

    @Test fun savedSelfBlacklistClosureNeverDispatchesANewBlacklist() {
        val state = MiuixMyProfileState(owner = viewer, details = details(viewer.uid))
        val fence = MiuixMyProfileActionFence({ state }, { viewer }).also { it.setHost(true, true) }
        var calls = 0
        fence.guard(requireNotNull(fence.capture()), Action.BLACKLIST) { calls++ }.invoke()
        assertEquals(0, calls)
    }

    @Test fun aDifferentUidWithTheSameNameRetainsOtherUserActions() {
        val state = targetState("username=Viewer", "2101")
        val actions = MiuixMyProfileActionFence.selection(state)
        assertTrue(actions.containsAll(listOf(Action.BLACKLIST, Action.MESSAGE, Action.TOPICS, Action.REPLIES)))
        assertFalse(Action.AVATAR in actions)
        assertFalse(Action.SIGNATURE in actions)
    }
}
