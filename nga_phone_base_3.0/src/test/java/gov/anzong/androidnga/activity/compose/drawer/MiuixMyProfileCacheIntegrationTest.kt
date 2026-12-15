package gov.anzong.androidnga.activity.compose.drawer

import org.junit.Assert.*
import org.junit.Test

class MiuixMyProfileCacheIntegrationTest {
    private val a = MiuixMyProfileOwner.create("101", "A", null, "session-a")!!
    private val b = MiuixMyProfileOwner.create("202", "B", null, "session-b")!!
    private fun details(uid: String, name: String = "Server") = MiuixMyProfileDetails(uid, name, null, "会员", "1", "2020", "0", "正常", "签名", null)
    private class Loader : MiuixMyProfileLoader {
        data class Request(val uid: String, val callback: (MiuixMyProfileDetails?) -> Unit, var cancelled: Boolean = false)
        val requests = mutableListOf<Request>()
        override fun load(uid: String, callback: (MiuixMyProfileDetails?) -> Unit): MiuixMyProfileCancel {
            val request = Request(uid, callback); requests += request
            return MiuixMyProfileCancel { request.cancelled = true }
        }
    }
    private class Queue {
        val work = mutableListOf<() -> Unit>()
        fun enqueue(job: () -> Unit): MiuixMyProfileCancel { work += job; return MiuixMyProfileCancel {} }
        fun drain() { val copy = work.toList(); work.clear(); copy.forEach { it() } }
    }

    @Test fun controllerReconstructionRestoresImmediatelyAndDisposeDoesNotMeanLogout() {
        val cache = MiuixMyProfileCache(monotonicClock = { 0L })
        val loader = Loader()
        val first = MiuixMyProfileController(loader, cache = cache) {}
        val session = MiuixMyProfileSession(first, { a }) { job -> job(); MiuixMyProfileCancel {} }
        session.start()
        loader.requests.single().callback(details(a.uid))
        val loaded = first.state.details
        session.dispose()
        assertNull(first.state.owner)
        val second = MiuixMyProfileController(loader, cache = cache) {}
        second.select(a)
        assertSame(loaded, second.state.details)
        second.load()
        assertEquals(1, loader.requests.size)
        assertFalse(second.state.loading)
    }

    @Test fun ttlBoundaryOnSessionReentryKeepsSuccessAndOnlyExplicitRefreshRevalidates() {
        var now = 0L
        val cache = MiuixMyProfileCache(monotonicClock = { now })
        val loader = Loader()
        val queue = Queue()
        val controller = MiuixMyProfileController(loader, monotonicClock = { now }, cache = cache) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.start(); queue.drain()
        loader.requests[0].callback(details(a.uid))
        val loaded = controller.state.details
        val scroll = controller.state.ownerKey
        session.setActive(false)
        now = 59_999L
        session.setActive(true); queue.drain()
        assertEquals(1, loader.requests.size)
        session.setActive(false)
        now = 60_000L
        session.setActive(true); queue.drain()
        assertEquals(1, loader.requests.size)
        assertSame(loaded, controller.state.details)
        assertSame(scroll, controller.state.ownerKey)
        assertFalse(controller.state.loading)
        repeat(4) { session.accountsChanged(); queue.drain() }
        assertEquals(1, loader.requests.size)
        session.refresh(); queue.drain()
        assertEquals(2, loader.requests.size)
        loader.requests[1].callback(details(a.uid, "Refreshed"))
        assertEquals("Refreshed", controller.state.details?.name)
    }

    @Test fun oldTtlCannotPreventRestorationInANewController() {
        var now = 0L
        val cache = MiuixMyProfileCache(monotonicClock = { now })
        val loader = Loader()
        val first = MiuixMyProfileController(loader, cache = cache) {}
        first.select(a); first.load(); loader.requests[0].callback(details(a.uid))
        now = 60_000L
        val second = MiuixMyProfileController(loader, cache = cache) {}
        second.select(a)
        assertNotNull(second.state.details)
        second.load(); second.load()
        assertEquals(1, loader.requests.size)
    }

    @Test fun selectedUidAndLoginScopeNeverShareContentAndLogoutRevokesAllSuccess() {
        val cache = MiuixMyProfileCache()
        val loader = Loader()
        val controller = MiuixMyProfileController(loader, cache = cache) {}
        controller.select(a); controller.load(); loader.requests[0].callback(details(a.uid))
        val saved = controller.state.details
        controller.select(b)
        assertNull(controller.state.details)
        controller.load(); loader.requests[1].callback(details(b.uid))
        controller.select(a)
        assertSame(saved, controller.state.details)
        controller.load()
        assertEquals(2, loader.requests.size)
        controller.select(MiuixMyProfileOwner.create(a.uid, "A", null, "new-session"))
        assertNull(controller.state.details)
        controller.load(); loader.requests[2].callback(details(a.uid))
        controller.select(null)
        val reentered = MiuixMyProfileController(loader, cache = cache) {}
        reentered.select(MiuixMyProfileOwner.create(a.uid, "A", null, "new-session"))
        assertNull(reentered.state.details)
        reentered.load()
        assertEquals(4, loader.requests.size)
    }

    @Test fun nullErrorAndMismatchedResponseNeverBecomeSharedState() {
        for (response in listOf(null, details(b.uid))) {
            val cache = MiuixMyProfileCache()
            val loader = Loader()
            val first = MiuixMyProfileController(loader, cache = cache) {}
            first.select(a); first.load(); loader.requests[0].callback(response)
            assertTrue(first.state.failed)
            val second = MiuixMyProfileController(loader, cache = cache) {}
            second.select(a)
            assertNull(second.state.details)
            assertFalse(second.state.failed)
            second.load()
            assertEquals(2, loader.requests.size)
        }
    }

    @Test fun explicitRefreshInvalidatesSharedSuccessAndStoresOnlyNewAcceptedResponse() {
        val cache = MiuixMyProfileCache()
        val loader = Loader()
        val first = MiuixMyProfileController(loader, cache = cache) {}
        first.select(a); first.load(); loader.requests[0].callback(details(a.uid, "Before"))
        first.load(force = true)
        assertTrue(first.state.loading)
        val second = MiuixMyProfileController(loader, cache = cache) {}
        second.select(a)
        assertNull(second.state.details)
        loader.requests[1].callback(details(a.uid, "After"))
        second.select(a)
        assertEquals("After", second.state.details?.name)
        second.load()
        assertEquals(2, loader.requests.size)
    }

    @Test fun editWhileStoppedInvalidatesBeforeSchedulingAndRejectsPreEditCallback() {
        val cache = MiuixMyProfileCache()
        val loader = Loader()
        val queue = Queue()
        val controller = MiuixMyProfileController(loader, cache = cache) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.start(); queue.drain()
        loader.requests[0].callback(details(a.uid, "Before"))
        session.stop()
        session.refreshAfterEdit()
        val reentered = MiuixMyProfileController(loader, cache = cache) {}
        reentered.select(a)
        assertNull(reentered.state.details)
        session.start(); session.accountsChanged(); queue.drain()
        assertEquals(2, loader.requests.size)
        loader.requests[0].callback(details(a.uid, "Late before edit"))
        assertEquals("Before", controller.state.details?.name)
        loader.requests[1].callback(details(a.uid, "After"))
        val third = MiuixMyProfileController(loader, cache = cache) {}
        third.select(a)
        assertEquals("After", third.state.details?.name)
    }

    @Test fun editSupersedesAnInFlightVisibleLoadAndCannotCacheItsLateSuccess() {
        val cache = MiuixMyProfileCache()
        val loader = Loader()
        val queue = Queue()
        val controller = MiuixMyProfileController(loader, cache = cache) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.start(); queue.drain()
        session.refreshAfterEdit(); queue.drain()
        assertTrue(loader.requests[0].cancelled)
        assertEquals(2, loader.requests.size)
        loader.requests[0].callback(details(a.uid, "Pre edit"))
        assertNull(controller.state.details)
        val second = MiuixMyProfileController(loader, cache = cache) {}
        second.select(a)
        assertNull(second.state.details)
        loader.requests[1].callback(details(a.uid, "Post edit"))
        assertEquals("Post edit", controller.state.details?.name)
    }

    @Test fun anotherControllersRefreshRetiresOlderRequestsWithoutCachingTheirCallbacks() {
        val cache = MiuixMyProfileCache()
        val loader = Loader()
        val old = MiuixMyProfileController(loader, cache = cache) {}
        old.select(a); old.load()
        val fresh = MiuixMyProfileController(loader, cache = cache) {}
        fresh.select(a); fresh.load(force = true)
        loader.requests[0].callback(details(a.uid, "Old"))
        assertNull(old.state.details)
        assertFalse("Retired cache leases must not leave a loading latch behind", old.state.loading)
        val third = MiuixMyProfileController(loader, cache = cache) {}
        third.select(a)
        assertNull(third.state.details)
        loader.requests[1].callback(details(a.uid, "Fresh"))
        third.select(a)
        assertEquals("Fresh", third.state.details?.name)
    }

    @Test fun manualRefreshIsNotLostWhenAccountNotificationsReplaceTheQueuedWork() {
        val cache = MiuixMyProfileCache()
        val loader = Loader()
        val queue = Queue()
        val controller = MiuixMyProfileController(loader, cache = cache) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.start(); queue.drain()
        loader.requests[0].callback(details(a.uid, "Before"))
        session.refresh()
        session.accountsChanged()
        queue.drain()
        assertEquals("Same-owner re-emission must not erase explicit refresh", 2, loader.requests.size)
        repeat(3) { session.refresh(); queue.drain() }
        assertEquals("Visible explicit refresh remains single-flight", 2, loader.requests.size)
        loader.requests[1].callback(details(a.uid, "After"))
        session.accountsChanged(); queue.drain()
        assertEquals(2, loader.requests.size)
        assertEquals("After", controller.state.details?.name)
    }

    @Test fun manualRefreshWhileStoppedInvalidatesNowAndRunsOnceForTheSameOwnerOnStart() {
        val cache = MiuixMyProfileCache()
        val loader = Loader()
        val queue = Queue()
        val controller = MiuixMyProfileController(loader, cache = cache) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.start(); queue.drain()
        loader.requests[0].callback(details(a.uid, "Before"))
        session.stop()
        session.refresh()
        val other = MiuixMyProfileController(loader, cache = cache) {}
        other.select(a)
        assertNull("Requested refresh retires shared success before the host restarts", other.state.details)
        assertEquals(1, loader.requests.size)
        session.start(); session.accountsChanged(); queue.drain()
        assertEquals(2, loader.requests.size)
        assertTrue(controller.state.loading)
        loader.requests[1].callback(null)
        val afterError = MiuixMyProfileController(loader, cache = cache) {}
        afterError.select(a)
        assertNull(afterError.state.details)
        assertFalse(afterError.state.failed)
    }

    @Test fun explicitProfileTargetEvenForSelfNeverReadsOrWritesDrawerCache() {
        val cache = MiuixMyProfileCache()
        cache.store(cache.select(a)!!, details(a.uid, "Cached drawer"))
        val loader = Loader()
        val target = MiuixMyProfileTarget("uid=${a.uid}", a.uid, null)
        val other = MiuixMyProfileController(loader, target = target, cache = cache) {}
        other.select(a)
        assertNull(other.state.details)
        other.load()
        loader.requests.single().callback(details(a.uid, "Other profile route"))
        val self = MiuixMyProfileController(loader, cache = cache) {}
        self.select(a)
        assertEquals("Cached drawer", self.state.details?.name)
    }
}
