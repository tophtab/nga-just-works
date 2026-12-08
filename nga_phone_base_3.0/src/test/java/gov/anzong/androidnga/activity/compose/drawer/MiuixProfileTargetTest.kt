package gov.anzong.androidnga.activity.compose.drawer

import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileActionFence.Action
import org.junit.Assert.*
import org.junit.Test

/** Target identity is server data; only the independent viewer owns session credentials. */
class MiuixProfileTargetTest {
    private val viewer = MiuixMyProfileOwner.create("101", "Viewer", "viewer.png", "cid-a")!!
    private fun details(uid: String) = MiuixMyProfileDetails(uid, "Target", "target.png", "会员", "1", "2020", "0", "正常", "target sign", null)

    @Test fun usernameQueryResolvesToResponseUidAndRefreshUsesResolvedUidNotViewer() {
        val queries = mutableListOf<String>()
        val replies = mutableListOf<(MiuixMyProfileDetails?) -> Unit>()
        val target = MiuixMyProfileTarget("username=%D6%D0%CE%C4", null, "中文")
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { query, callback ->
            queries += query; replies += callback; MiuixMyProfileCancel {}
        }, target = target) {}
        controller.select(viewer)
        controller.load()
        assertEquals(listOf(target.query), queries)
        replies.single()(details("202"))
        assertSame(viewer, controller.state.owner)
        assertEquals("202", controller.state.details?.uid)
        assertSame(target, controller.state.target)
        controller.load(force = true)
        assertEquals(listOf(target.query, "uid=202"), queries)
    }

    @Test fun uidAndUidUsernameAliasMustRejectOtherServerIdentity() {
        for (target in listOf(MiuixMyProfileTarget("uid=202", "202", null), MiuixMyProfileTarget("uid=202", null, "UID202"))) {
            var reply: ((MiuixMyProfileDetails?) -> Unit)? = null
            val controller = MiuixMyProfileController(MiuixMyProfileLoader { query, callback ->
                assertEquals("uid=202", query); reply = callback; MiuixMyProfileCancel {}
            }, target = target) {}
            controller.select(viewer); controller.load()
            reply!!(details(viewer.uid))
            assertNull(controller.state.details)
            assertTrue(controller.state.failed)
        }
    }

    @Test fun targetDoesNotBorrowViewerNameAvatarOrEditPermissionAndOldActionsStayRevoked() {
        val target = MiuixMyProfileTarget("username=Target", null, "Target")
        var current = viewer
        var reply: ((MiuixMyProfileDetails?) -> Unit)? = null
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, callback ->
            reply = callback; MiuixMyProfileCancel {}
        }, target = target) {}
        val fence = MiuixMyProfileActionFence({ controller.state }, { current })
        fence.setHost(true, true)
        controller.select(current); controller.load(); reply!!(details("202"))
        val before = fence.capture()!!
        val actions = MiuixMyProfileActionFence.selection(controller.state)
        assertTrue(actions.containsAll(listOf(Action.MESSAGE, Action.TOPICS, Action.REPLIES, Action.BLACKLIST, Action.AI, Action.BROWSER, Action.COPY, Action.REFRESH)))
        assertFalse(actions.contains(Action.AVATAR)); assertFalse(actions.contains(Action.SIGNATURE))
        assertNull(fence.beginEdit(before, Action.AVATAR))
        current = MiuixMyProfileOwner.create("101", "Viewer", null, "cid-b")!!
        fence.revoke(); controller.select(current)
        assertNull(controller.state.details)
        assertNull(fence.current(before))
        current = viewer; fence.revoke(); controller.select(current)
        assertNull(fence.current(before))
    }

    @Test fun targetReentryRetainsSuccessfulSnapshotWithoutRequestAndRejectsStoppedCallback() {
        var requests = 0
        var reply: ((MiuixMyProfileDetails?) -> Unit)? = null
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, callback ->
            requests++; reply = callback; MiuixMyProfileCancel {}
        }, target = MiuixMyProfileTarget("uid=202", "202", null)) {}
        controller.select(viewer); controller.load(); reply!!(details("202"))
        val cached = controller.state.details
        val key = controller.state.ownerKey
        controller.deactivate(); controller.select(viewer); controller.load()
        assertSame(cached, controller.state.details)
        assertSame(key, controller.state.ownerKey)
        assertEquals(1, requests)
        controller.load(force = true); controller.stop()
        reply!!(details("202").copy(name = "late"))
        assertSame(cached, controller.state.details)
    }

    @Test fun failedTargetRefreshKeepsOriginalQueryAndCannotReviveTheOldLease() {
        for (target in listOf(MiuixMyProfileTarget("uid=202", "202", null), MiuixMyProfileTarget("username=Target", null, "Target"))) {
            val queries = mutableListOf<String>()
            val replies = mutableListOf<(MiuixMyProfileDetails?) -> Unit>()
            val queued = mutableListOf<() -> Unit>()
            val controller = MiuixMyProfileController(MiuixMyProfileLoader { query, callback ->
                queries += query; replies += callback; MiuixMyProfileCancel {}
            }, target = target) {}
            val session = MiuixMyProfileSession(controller, { viewer }) { work ->
                queued += work; MiuixMyProfileCancel {}
            }
            val fence = MiuixMyProfileActionFence({ controller.state }, { viewer })
            fence.setHost(true, true)
            session.start(); queued.removeAt(0).invoke()
            replies[0](null)
            assertTrue(controller.state.failed)
            assertNull(controller.state.details)
            assertEquals(listOf(Action.REFRESH), MiuixMyProfileActionFence.selection(controller.state))
            val lease = fence.capture()!!
            val refresh = fence.guard(lease, Action.REFRESH) { fence.revoke(); session.refresh() }
            refresh(); queued.removeAt(0).invoke()
            assertEquals(listOf(target.query, target.query), queries)
            assertTrue(controller.state.loading)
            assertNull(fence.current(lease))
            refresh()
            assertTrue("Old refresh closure must not schedule a third request", queued.isEmpty())
            replies[1](details("202"))
            assertEquals("202", controller.state.details?.uid)
            assertSame(viewer, controller.state.owner)
            assertFalse(MiuixMyProfileActionFence.selection(controller.state).contains(Action.AVATAR))
        }
    }

    @Test fun guestViewerCanReadTargetWithoutInventingTargetCredentials() {
        val guest = MiuixMyProfileOwner.anonymous()
        assertEquals("", guest.uid)
        var query: String? = null
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { input, callback ->
            query = input; callback(details("202")); MiuixMyProfileCancel {}
        }, target = MiuixMyProfileTarget("uid=202", "202", null)) {}
        controller.select(guest); controller.load()
        assertEquals("uid=202", query)
        assertEquals("202", controller.state.details?.uid)
        assertSame(guest, controller.state.owner)
        assertFalse(MiuixMyProfileActionFence.selection(controller.state).contains(Action.AVATAR))
    }
}
