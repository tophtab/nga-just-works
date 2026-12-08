package gov.anzong.androidnga.activity.compose.drawer

import org.junit.Assert.*
import org.junit.Test

class MiuixMyProfileSessionTest {
    private val a = MiuixMyProfileOwner.create("101", "A", null, "session-a")!!
    private val b = MiuixMyProfileOwner.create("202", "B", null, "session-b")!!

    private class Queue {
        private val jobs = mutableListOf<() -> Unit>()
        fun enqueue(job: () -> Unit): MiuixMyProfileCancel {
            jobs += job
            // Deliberately ignore cancellation; generation must independently reject stale jobs.
            return MiuixMyProfileCancel {}
        }
        fun drain() { val copy = jobs.toList(); jobs.clear(); copy.forEach { it() } }
    }

    @Test fun leavingLoadedPageKeepsSameOwnerSnapshotAndReturnDoesNotReload() {
        val queue = Queue()
        var requests = 0
        lateinit var reply: (MiuixMyProfileDetails?) -> Unit
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, callback ->
            requests++
            reply = callback
            MiuixMyProfileCancel {}
        }) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.start()
        queue.drain()
        reply(details(a.uid))
        val loaded = controller.state.details
        val scrollOwner = controller.state.ownerKey
        session.setActive(false)
        assertSame(loaded, controller.state.details)
        session.accountsChanged()
        assertSame(scrollOwner, controller.state.ownerKey)
        session.setActive(true)
        queue.drain()
        assertEquals(1, requests)
        assertSame(loaded, controller.state.details)
        assertSame(scrollOwner, controller.state.ownerKey)
    }

    @Test fun leavingPendingPageCancelsAndRejectsLateResponseBeforeReturn() {
        val queue = Queue()
        val replies = mutableListOf<(MiuixMyProfileDetails?) -> Unit>()
        var cancels = 0
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, callback ->
            replies += callback
            MiuixMyProfileCancel { cancels++ }
        }) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.start()
        queue.drain()
        session.setActive(false)
        assertEquals(1, cancels)
        replies[0](details(a.uid))
        assertNull(controller.state.details)
        assertFalse(controller.state.loading)
        session.refresh()
        session.accountsChanged()
        queue.drain()
        assertEquals(1, replies.size)
        session.setActive(true)
        queue.drain()
        assertEquals(2, replies.size)
        replies[1](details(a.uid))
        assertEquals(a.uid, controller.state.details?.uid)
    }

    @Test fun inactiveCredentialsChangeAndLogoutClearWithoutPreloadingOrAcceptingOldResponse() {
        var owner: MiuixMyProfileOwner? = a
        val queue = Queue()
        val replies = mutableListOf<(MiuixMyProfileDetails?) -> Unit>()
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, callback ->
            replies += callback
            MiuixMyProfileCancel {}
        }) {}
        val session = MiuixMyProfileSession(controller, { owner }, queue::enqueue)
        session.start()
        queue.drain()
        replies[0](details(a.uid))
        session.setActive(false)
        val previousScrollOwner = controller.state.ownerKey
        owner = MiuixMyProfileOwner.create(a.uid, "A", null, "new-session")
        session.accountsChanged()
        assertNull(controller.state.details)
        assertNotSame(previousScrollOwner, controller.state.ownerKey)
        replies[0](details(a.uid))
        assertNull(controller.state.details)
        queue.drain()
        assertEquals(1, replies.size)
        session.setActive(true)
        queue.drain()
        assertEquals(2, replies.size)
        session.setActive(false)
        owner = null
        session.accountsChanged()
        replies[1](details(a.uid))
        assertNull(controller.state.owner)
        assertNull(controller.state.details)
        session.setActive(true)
        queue.drain()
        assertEquals(2, replies.size)
    }

    @Test fun backgroundStopRetainsEvenInactiveLoadedSnapshotAndDisposeClearsAndNeverRestarts() {
        val queue = Queue()
        var requests = 0
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { uid, callback ->
            requests++
            callback(details(uid))
            MiuixMyProfileCancel {}
        }) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.start()
        queue.drain()
        session.setActive(false)
        assertNotNull(controller.state.details)
        val loaded = controller.state.details
        val scrollOwner = controller.state.ownerKey
        session.stop()
        assertSame(loaded, controller.state.details)
        assertSame(scrollOwner, controller.state.ownerKey)
        session.start()
        queue.drain()
        assertEquals(1, requests)
        session.setActive(true)
        queue.drain()
        assertEquals(1, requests)
        assertSame(loaded, controller.state.details)
        session.dispose()
        assertNull(controller.state.owner)
        assertNull(controller.state.details)
        session.setActive(true)
        session.start()
        queue.drain()
        assertEquals(1, requests)
    }

    @Test fun leavingBeforeSettledQueueNeverStartsNetwork() {
        val queue = Queue()
        var requests = 0
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, _ ->
            requests++
            MiuixMyProfileCancel {}
        }) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.start()
        session.setActive(false)
        queue.drain()
        assertEquals(0, requests)
        session.setActive(true)
        queue.drain()
        assertEquals(1, requests)
    }

    @Test fun initiallyInactivePageAndGuestNeverPreloadEvenWhenHostStarted() {
        var owner: MiuixMyProfileOwner? = a
        val queue = Queue()
        var requests = 0
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, _ ->
            requests++
            MiuixMyProfileCancel {}
        }) {}
        val session = MiuixMyProfileSession(controller, { owner }, queue::enqueue)
        session.setActive(false)
        session.start()
        session.accountsChanged()
        session.refresh()
        queue.drain()
        assertEquals(0, requests)
        owner = null
        session.accountsChanged()
        session.setActive(true)
        queue.drain()
        assertEquals(0, requests)
        assertNull(controller.state.owner)
    }

    @Test fun leavingDuringExplicitRefreshKeepsSnapshotAndDoesNotRequestOnReturn() {
        val queue = Queue()
        val replies = mutableListOf<(MiuixMyProfileDetails?) -> Unit>()
        var cancels = 0
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, callback ->
            replies += callback
            MiuixMyProfileCancel { cancels++ }
        }) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.start()
        queue.drain()
        replies[0](details(a.uid))
        val loaded = controller.state.details
        session.refresh()
        queue.drain()
        session.setActive(false)
        assertEquals(1, cancels)
        replies[1](details(a.uid).copy(name = "late refresh"))
        assertSame(loaded, controller.state.details)
        session.setActive(true)
        queue.drain()
        assertEquals(2, replies.size)
        assertFalse("Ordinary return restores the retained snapshot without network", controller.state.loading)
        replies[1](details(a.uid).copy(name = "still-late cancelled refresh"))
        assertSame(loaded, controller.state.details)
        session.refresh()
        queue.drain()
        assertEquals("Only another explicit refresh restarts loading", 3, replies.size)
        replies[2](details(a.uid))
        assertSame(loaded, controller.state.details)
    }

    private fun details(uid: String) = MiuixMyProfileDetails(
        uid, "server-$uid", null, "会员", "123", "2020-01-02", "1.2", "正常", "签名", null,
    )

    @Test fun readsLatestListAndIndexAfterEarlyNotificationAndLoadsOnlySettledOwner() {
        var accounts = listOf(a, b)
        var index = 0
        var legacyActiveUser = a
        val queue = Queue()
        val requests = mutableListOf<Pair<String, String>>()
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { uid, _ ->
            requests += uid to legacyActiveUser.uid
            MiuixMyProfileCancel {}
        }) {}
        val session = MiuixMyProfileSession(controller,
            { MiuixMyProfileOwner.selected(accounts, index) }, queue::enqueue)
        session.start()
        queue.drain()
        assertEquals(listOf("101" to "101"), requests)
        index = 1
        session.accountsChanged() // UserManager active-index signal precedes activeUser assignment.
        assertEquals("202", controller.state.owner?.uid)
        assertNull(controller.state.details)
        assertEquals(1, requests.size)
        legacyActiveUser = b
        session.accountsChanged() // Same list and index may be re-emitted.
        queue.drain()
        assertEquals(listOf("101" to "101", "202" to "202"), requests)
        accounts = listOf(a)
        session.accountsChanged()
        assertNull(controller.state.owner) // No modulo/fallback to unrelated account.
    }

    @Test fun logoutAndDisposePreventAlreadyQueuedLoads() {
        var owner: MiuixMyProfileOwner? = a
        val queue = Queue()
        var requests = 0
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, _ ->
            requests++
            MiuixMyProfileCancel {}
        }) {}
        val session = MiuixMyProfileSession(controller, { owner }, queue::enqueue)
        session.start()
        owner = null
        session.accountsChanged()
        assertNull(controller.state.owner)
        queue.drain()
        assertEquals(0, requests)
        owner = b
        session.accountsChanged()
        session.dispose()
        queue.drain()
        assertEquals(0, requests)
        session.accountsChanged()
        session.start()
        assertNull(controller.state.owner)
        assertEquals(0, requests)
    }

    @Test fun editorResultBeforeStartQueuesExactlyOneSameOwnerRefresh() {
        val queue = Queue()
        var requests = 0
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { uid, callback ->
            requests++; callback(details(uid)); MiuixMyProfileCancel {}
        }) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.refreshAfterEdit()
        queue.drain()
        assertEquals(0, requests)
        session.start()
        queue.drain()
        assertEquals(1, requests)
        assertEquals(a.uid, controller.state.details?.uid)
    }

    @Test fun editorRefreshNeverCarriesForceAcrossAnAccountSwitch() {
        val queue = Queue()
        var owner = a
        val requested = mutableListOf<String>()
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { uid, callback ->
            requested += uid; callback(details(uid)); MiuixMyProfileCancel {}
        }) {}
        val session = MiuixMyProfileSession(controller, { owner }, queue::enqueue)
        session.refreshAfterEdit()
        owner = b
        session.accountsChanged()
        session.start()
        queue.drain()
        assertEquals(listOf(b.uid), requested)
        assertEquals(b.uid, controller.state.details?.uid)
    }

    @Test fun expiredReturnRetainsCacheWithoutAnyPageSwitchNetworkRequest() {
        val queue = Queue()
        var now = 0L
        val replies = mutableListOf<(MiuixMyProfileDetails?) -> Unit>()
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, callback ->
            replies += callback
            MiuixMyProfileCancel {}
        }, monotonicClock = { now }) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.start()
        queue.drain()
        replies[0](details(a.uid))
        val cachedState = controller.state
        session.setActive(false)
        session.stop()
        now = 60_000L
        session.start()
        queue.drain()
        assertEquals("A stopped but inactive page must not revalidate", 1, replies.size)
        session.setActive(true)
        session.accountsChanged()
        queue.drain()
        assertEquals(1, replies.size)
        assertSame(cachedState, controller.state)
        assertFalse(controller.state.loading)
        session.accountsChanged()
        queue.drain()
        assertEquals("Account re-emissions do not implicitly refresh cached data", 1, replies.size)
        session.refresh()
        queue.drain()
        assertEquals(2, replies.size)
        replies[1](details(a.uid))
        assertSame(cachedState.details, controller.state.details)
    }

    @Test fun editWhileStoppedForcesOneFreshCacheRefreshOnStartAndShowsFailure() {
        val queue = Queue()
        val replies = mutableListOf<(MiuixMyProfileDetails?) -> Unit>()
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, callback ->
            replies += callback
            MiuixMyProfileCancel {}
        }, monotonicClock = { 0L }) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.start()
        queue.drain()
        replies[0](details(a.uid))
        val cached = controller.state.details
        val scrollOwner = controller.state.ownerKey
        session.stop()
        session.refreshAfterEdit()
        queue.drain()
        assertEquals(1, replies.size)
        assertSame(cached, controller.state.details)
        session.start()
        session.accountsChanged()
        queue.drain()
        assertEquals(2, replies.size)
        assertTrue(controller.state.loading)
        assertSame(cached, controller.state.details)
        replies[1](null)
        assertTrue(controller.state.failed)
        assertSame(cached, controller.state.details)
        assertSame(scrollOwner, controller.state.ownerKey)
        session.refresh()
        queue.drain()
        assertEquals(3, replies.size)
        assertTrue(controller.state.loading)
        replies[2](details(a.uid))
        assertSame(cached, controller.state.details)
        assertFalse(controller.state.failed)
    }

    @Test fun stoppedAccountChangeClearsCacheAndLateResponseBeforeRestart() {
        val queue = Queue()
        var owner = a
        var now = 0L
        val replies = mutableListOf<(MiuixMyProfileDetails?) -> Unit>()
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, callback ->
            replies += callback
            MiuixMyProfileCancel {}
        }, monotonicClock = { now }) {}
        val session = MiuixMyProfileSession(controller, { owner }, queue::enqueue)
        session.start()
        queue.drain()
        replies[0](details(a.uid))
        now = 60_000L
        session.refresh()
        queue.drain()
        session.stop()
        owner = b
        session.accountsChanged()
        assertNull(controller.state.details)
        replies[1](details(a.uid).copy(name = "late old cache refresh"))
        assertNull(controller.state.details)
        session.start()
        queue.drain()
        assertEquals(3, replies.size)
        replies[2](details(b.uid))
        assertEquals(b.uid, controller.state.details?.uid)
    }

    @Test fun stoppingCancelsInFlightAndRestartDoesNotReuseOldData() {
        val queue = Queue()
        var cancels = 0
        var requests = 0
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, _ ->
            requests++
            MiuixMyProfileCancel { cancels++ }
        }) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.start()
        queue.drain()
        session.stop()
        assertEquals(1, cancels)
        session.accountsChanged()
        queue.drain()
        assertEquals(1, requests)
        session.start()
        queue.drain()
        assertEquals(2, requests)
    }
}
