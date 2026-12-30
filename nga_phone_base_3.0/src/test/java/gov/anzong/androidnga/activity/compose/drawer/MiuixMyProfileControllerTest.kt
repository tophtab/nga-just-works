package gov.anzong.androidnga.activity.compose.drawer

import org.junit.Assert.*
import org.junit.Test

class MiuixMyProfileControllerTest {
    private val a = owner("101", "Alice", "session-a")!!
    private val b = owner("202", "Bob", "session-b")!!

    private class FakeLoader : MiuixMyProfileLoader {
        data class Request(val uid: String, val callback: (MiuixMyProfileDetails?) -> Unit, var cancelled: Boolean = false)
        val requests = mutableListOf<Request>()
        override fun load(uid: String, callback: (MiuixMyProfileDetails?) -> Unit): MiuixMyProfileCancel {
            val request = Request(uid, callback).also(requests::add)
            return MiuixMyProfileCancel { request.cancelled = true }
        }
        fun reply(index: Int, uid: String = requests[index].uid, name: String = "server-$uid") {
            requests[index].callback(details(uid, name))
        }
    }

    private class Queue {
        private val jobs = mutableListOf<() -> Unit>()
        fun enqueue(job: () -> Unit): MiuixMyProfileCancel { jobs += job; return MiuixMyProfileCancel {} }
        fun drain() { val copy = jobs.toList(); jobs.clear(); copy.forEach { it() } }
    }

    @Test
    fun controller_accountSwitchLogoutAndGenerationFencing() {
        val loader = FakeLoader()
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a); controller.load()

        // Switch A -> B -> A cancels request 0 and rejects its late reply even though final uid matches.
        controller.select(b)
        assertTrue(loader.requests[0].cancelled)
        assertNull(controller.state.details)
        controller.select(a); controller.load()
        loader.reply(0)
        assertNull(controller.state.details)
        loader.reply(1)
        assertEquals("101", controller.state.details?.uid)

        // Credential rotation clears snapshot and reloads; logout clears and never loads guest.
        controller.select(owner("101", "Alice", "new-session"))
        assertNull(controller.state.details)
        controller.load()
        controller.select(null)
        assertTrue(loader.requests[2].cancelled)
        loader.reply(2)
        assertNull(controller.state.details)
        controller.load()
        assertEquals(3, loader.requests.size)

        // Invalid owner selection never falls back.
        assertNull(MiuixMyProfileOwner.selected(listOf(a, b), -1))
        assertNull(MiuixMyProfileOwner.selected(listOf(a, b), 2))
        assertNull(owner("0", "Guest", "s"))
        assertNull(owner("101&uid=202", "Bad", "s"))
        assertNull(owner("101", "NoSession", ""))
    }

    @Test
    fun controller_ttlSilentRefreshForcedRefreshAndMismatchedUid() {
        val loader = FakeLoader()
        var now = 10_000L
        val publications = mutableListOf<MiuixMyProfileState>()
        val controller = MiuixMyProfileController(loader, monotonicClock = { now }) { publications += it }
        controller.select(a); controller.load()
        loader.reply(0)
        val cached = controller.state
        publications.clear()

        // Within TTL skips network; at TTL starts silent refresh without loading state.
        now += 59_999L
        controller.load()
        assertEquals(1, loader.requests.size)
        now++
        controller.load()
        assertEquals(2, loader.requests.size)
        assertFalse(controller.state.loading)
        assertTrue(publications.isEmpty())

        // Equal silent response preserves state & renews TTL; mismatched uid or null keeps snapshot without failing.
        now += 10_000L
        loader.reply(1)
        assertSame(cached, controller.state)
        assertTrue(publications.isEmpty())

        now += 60_000L
        controller.load()
        loader.reply(2, uid = b.uid)
        assertSame(cached, controller.state)
        assertFalse(controller.state.failed)

        // Forced refresh shows loading, handles failure & retry, and publishes changed payload.
        controller.load(force = true)
        assertTrue(controller.state.loading)
        loader.requests[3].callback(null)
        assertTrue(controller.state.failed)
        assertSame(cached.details, controller.state.details)
        controller.load(force = true)
        val updated = details(a.uid, "Updated")
        loader.requests[4].callback(updated)
        assertSame(updated, controller.state.details)
        assertFalse(controller.state.failed)
    }

    @Test
    fun session_lifecycleEditRefreshAndCacheIntegration() {
        val cache = MiuixMyProfileCache()
        val loader = FakeLoader()
        val queue = Queue()
        var current: MiuixMyProfileOwner? = a
        val controller = MiuixMyProfileController(loader, cache = cache) {}
        val session = MiuixMyProfileSession(controller, { current }, queue::enqueue)

        // Home prepares the authenticated owner before the tab is selected, without a loading row.
        session.setActive(false); session.start(); queue.drain()
        assertEquals(listOf(a.uid), loader.requests.map { it.uid })
        assertFalse(controller.state.loading)
        session.setActive(true); queue.drain()
        session.setActive(false); queue.drain()
        assertFalse(loader.requests.single().cancelled)
        loader.reply(0)
        assertNotNull(controller.state.details)
        val loaded = controller.state.details
        session.setActive(false); session.stop(); session.start(); session.setActive(true); queue.drain()
        assertEquals(1, loader.requests.size)
        assertSame(loaded, controller.state.details)

        val rebuilt = MiuixMyProfileController(loader, cache = cache) {}
        rebuilt.select(a)
        assertSame(loaded, rebuilt.state.details)

        // Explicit refreshAfterEdit while stopped invalidates cache and runs once on start.
        session.stop()
        session.refreshAfterEdit()
        val afterEdit = MiuixMyProfileController(loader, cache = cache) {}
        afterEdit.select(a)
        assertNull(afterEdit.state.details)
        session.start(); session.accountsChanged(); queue.drain()
        assertEquals(2, loader.requests.size)
        loader.reply(1, name = "AfterEdit")
        assertEquals("AfterEdit", controller.state.details?.name)

        // Explicit target never touches drawer cache.
        val other = MiuixMyProfileController(loader, target = MiuixMyProfileTarget("uid=${a.uid}", a.uid, null), cache = cache) {}
        other.select(a)
        assertNull(other.state.details)

        // Dispose clears permanently.
        session.dispose()
        session.start(); queue.drain()
        assertNull(controller.state.owner)
        assertEquals(2, loader.requests.size)
    }

    @Test
    fun failedWarmupRetriesOnlyWhenEnteringWithoutASnapshot() {
        val loader = FakeLoader()
        val queue = Queue()
        val controller = MiuixMyProfileController(loader, cache = MiuixMyProfileCache()) {}
        val session = MiuixMyProfileSession(controller, { a }, queue::enqueue)
        session.setActive(false); session.start(); queue.drain()
        loader.requests.single().callback(null)
        assertTrue(controller.state.failed)
        session.accountsChanged(); queue.drain()
        assertEquals(1, loader.requests.size)

        session.setActive(true); queue.drain()
        assertEquals(2, loader.requests.size)
        assertFalse(controller.state.failed || controller.state.loading)
        session.setActive(false); session.setActive(true); queue.drain()
        assertEquals(2, loader.requests.size)
        assertFalse(loader.requests.last().cancelled)
        loader.reply(1)
        session.setActive(false); session.setActive(true); queue.drain()
        assertEquals(a.uid, controller.state.details?.uid)
        assertEquals(2, loader.requests.size)
    }

    @Test
    fun warmupSkipsGuestAndRejectsPreviousOwnerWhileOffscreen() {
        var current: MiuixMyProfileOwner? = null
        val loader = FakeLoader()
        val queue = Queue()
        val controller = MiuixMyProfileController(loader, cache = MiuixMyProfileCache()) {}
        val session = MiuixMyProfileSession(controller, { current }, queue::enqueue)
        session.setActive(false); session.start(); queue.drain()
        assertTrue(loader.requests.isEmpty())
        current = a; session.accountsChanged(); queue.drain()
        current = b; session.accountsChanged(); queue.drain()
        assertEquals(listOf(a.uid, b.uid), loader.requests.map { it.uid })
        assertTrue(loader.requests.first().cancelled)
        loader.reply(0)
        assertNull(controller.state.details)
        loader.reply(1)
        val cached = controller.state.details
        assertEquals(b.uid, cached?.uid)
        repeat(3) {
            session.setActive(true); queue.drain(); session.setActive(false)
            assertSame(cached, controller.state.details)
        }
        assertEquals(2, loader.requests.size)
        current = null; session.accountsChanged(); queue.drain()
        assertNull(controller.state.details)
    }

    @Test
    fun cache_isolationEvictionRedactionImmutabilityAndNoCredentialLeak() {
        val secret = "raw-login-test-value"
        val secretOwner = owner("101", "Alice", secret)!!
        var origin: String? = "https://bbs.nga.cn"
        val cache = MiuixMyProfileCache(maxEntries = 2, readOrigin = { origin })
        val leaseA = cache.select(secretOwner)!!

        // Never retains raw credential in toString or String fields.
        assertFalse(secretOwner.toString().contains(secret))
        assertFalse(leaseA.toString().contains(secret))
        val secretFields = (secretOwner.javaClass.declaredFields + leaseA.javaClass.declaredFields)
            .filter { it.type == String::class.java }
            .map { it.isAccessible = true; it.get(if (it.declaringClass == secretOwner.javaClass) secretOwner else leaseA) }
        assertFalse(secretFields.contains(secret))

        // Private contact fields redacted and collections copied immutably.
        val forums = mutableListOf(MiuixMyProfileAdminForum("7", "论坛"))
        val stored = cache.store(
            leaseA,
            details("101").copy(email = "e@x", phone = "123", ipLocation = "上海", adminForums = forums),
        )!!
        forums.clear()
        assertEquals("暂无资料", stored.email)
        assertEquals("暂无资料", stored.phone)
        assertNull(stored.ipLocation)
        assertEquals(1, stored.adminForums.size)

        // Origin switch invalidates lease; maxEntries evicts LRU; logout clears all.
        origin = "https://nga.178.com"
        assertNull(cache.read(leaseA))
        val c = owner("303", "C", "session-c")!!
        listOf(a, b, c).forEach { cache.store(cache.select(it)!!, details(it.uid)) }
        assertNull(cache.read(cache.select(a)!!))
        assertNull(cache.select(null))
        assertNull(cache.read(cache.select(b)!!))
    }

    companion object {
        private fun owner(uid: String, name: String, session: String) =
            MiuixMyProfileOwner.create(uid, name, null, session)
        private fun details(uid: String, name: String = "server-$uid") = MiuixMyProfileDetails(
            uid = uid, name = name, avatarUrl = null, group = "会员",
            postCount = "123", registeredAt = "2020-01-02", fame = "1.2",
            status = "已激活", signature = "签名", ipLocation = null,
        )
    }
}
