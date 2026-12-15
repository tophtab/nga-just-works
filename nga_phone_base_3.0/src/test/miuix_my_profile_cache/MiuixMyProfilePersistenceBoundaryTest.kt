package gov.anzong.androidnga.activity.compose.drawer

import android.content.Context
import android.os.Handler
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.http.OnHttpCallBack
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import sp.phone.http.bean.ProfileData
import sp.phone.profile.ProfileCacheStore
import sp.phone.profile.ProfileDataCache
import sp.phone.profile.ProfileDataCacheAccounts
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

/** Real Java/Kotlin owners, filesystem and worker; only Android queues and HTTP start are private edges. */
class MiuixMyProfilePersistenceBoundaryTest {
    private data class Pending(val query: String, val callback: OnHttpCallBack<ProfileData>, var cancelled: Boolean = false)
    private val requests = mutableListOf<Pending>()
    private fun loader() = MiuixMyProfileTaskLoader(startTask = { query, callback ->
        val pending = Pending(query, callback); requests += pending
        MiuixMyProfileCancel { pending.cancelled = true }
    })
    private fun profile(signature: String = "disk-signature") = ProfileData().apply {
        uid = "101"; userName = "Disk profile"; sign = signature; money = "0"; frame = "0"
        emailAddress = "private@example.invalid"; phoneNumber = "private-contact"; ipLoc = "private-location"
    }
    private fun drain() { repeat(5) { ProfileDataCache.awaitDiskIdle(); Handler.drain() } }
    private fun owner() = requireNotNull(MiuixMyProfileAccountCache.currentOwner())
    private fun controller() = MiuixMyProfileController(loader()) {}.also { it.select(owner()); it.load() }
    private fun clearMemoryOnly() {
        MiuixMyProfileAccountCache.shared().clearSnapshots()
        val cache = ProfileDataCache.getInstance()
        val field = ProfileDataCache::class.java.getDeclaredField("entries").apply { isAccessible = true }
        (field.get(cache) as MutableMap<*, *>).clear()
    }

    @Before fun reset() {
        drain()
        val directory = Files.createTempDirectory(File(System.getProperty("java.io.tmpdir")).toPath(), "miuix-profile-persistence").toFile()
        System.setProperty("profile.test.cache.dir", directory.path)
        val cache = ProfileDataCache.getInstance()
        ProfileDataCache::class.java.getDeclaredField("store").apply { isAccessible = true }.set(cache, null)
        cache.onAccountChanged(null, null)
        UserManager.getUserListLiveData().value = emptyList()
        UserManager.getActiveIndexLiveData().value = 0
        UserManager.addUserAndSelect("101", "persistent-session-a", "Account A")
        UserManager.addUserAndSelect("202", "persistent-session-b", "Account B")
        UserManager.setActiveIndex(0)
        MiuixMyProfileAccountCache.shared().select(null)
        drain()
        assertTrue(ProfileDataCacheAccounts.getInstance().isReady)
    }

    @Test fun diskOnlyHitHasNoLoadingFrameAndMissStillSignalsRealHttp() {
        val first = controller(); drain()
        assertTrue(first.state.loading)
        requests.single().callback.onSuccess(profile()); drain()
        first.dispose(); clearMemoryOnly()
        val frames = mutableListOf<MiuixMyProfileState>()
        val next = MiuixMyProfileController(loader()) { frames += it }
        next.select(owner()); next.load(); drain()
        assertEquals("disk-signature", next.state.details?.signature)
        assertEquals(1, requests.size)
        assertFalse("Restoring from disk cannot publish a network loading frame", frames.any { it.loading })
        assertFalse(next.state.failed)
    }

    @Test fun sharedJavaMemoryHitIsAvailableToANewHomeBeforeTheFirstPostedLoad() {
        val cache = ProfileDataCache.getInstance()
        assertTrue(cache.put(cache.beginRequest("uid=101", true), profile()))
        val next = MiuixMyProfileController(loader()) {}
        next.select(owner())
        assertEquals("disk-signature", next.state.details?.signature)
        next.load(); drain()
        assertTrue(requests.isEmpty())
    }

    @Test fun repeatedRealTabReentryWithAvatarNotificationKeepsTheSameDetailsAndSingleRequest() {
        val frames = mutableListOf<MiuixMyProfileState>()
        val current = MiuixMyProfileController(loader()) { frames += it }
        val session = MiuixMyProfileSession(current, ::owner) { task -> task(); MiuixMyProfileCancel {} }
        session.setActive(false); session.start(); drain(); assertTrue(requests.isEmpty())
        session.setActive(true); drain(); requests.single().callback.onSuccess(profile()); drain()
        val original = requireNotNull(current.state.details)
        val key = current.state.ownerKey
        frames.clear()
        UserManager.setAvatarUrl("101", "https://example.invalid/default.png")
        UserManager.getUserListLiveData().value = UserManager.getUserList().toList()
        session.accountsChanged(); drain()
        repeat(8) {
            session.setActive(false); session.stop(); session.start(); session.setActive(true); drain()
            assertSame(original, current.state.details)
            assertSame(key, current.state.ownerKey)
        }
        assertFalse(frames.any { it.loading || it.details == null })
        assertEquals(1, requests.size)
        session.dispose()
    }

    @Test fun newControllerRestoresDiskAfterBothMemoryOwnersAreEvictedAndNeverStartsHttp() {
        val first = controller(); drain(); assertEquals(1, requests.size)
        requests.single().callback.onSuccess(profile()); drain()
        assertEquals("disk-signature", first.state.details?.signature)
        assertEquals("暂无资料", first.state.details?.phone)
        clearMemoryOnly()
        val second = controller(); drain()
        assertEquals("disk-signature", second.state.details?.signature)
        assertEquals(1, requests.size); assertFalse(second.state.loading)
        assertNull(ProfileDataCache.getInstance().get(ProfileDataCache.getInstance().login, "101")?.phoneNumber)
    }

    @Test fun explicitRefreshAndEditPersistTheReplacementAndRejectTheOlderCompletion() {
        val first = controller(); drain(); requests[0].callback.onSuccess(profile("old")); drain()
        first.load(force = true); drain(); assertEquals(2, requests.size)
        requests[1].callback.onSuccess(profile("refresh")); drain()
        assertEquals("refresh", first.state.details?.signature)
        val session = MiuixMyProfileSession(first, ::owner) { work -> work(); MiuixMyProfileCancel {} }
        session.start(); session.refreshAfterEdit(); drain(); assertEquals(3, requests.size)
        requests[1].callback.onSuccess(profile("late-old"))
        requests[2].callback.onSuccess(profile("edited")); drain()
        clearMemoryOnly(); val second = controller(); drain()
        assertEquals("edited", second.state.details?.signature); assertEquals(3, requests.size)
    }

    @Test fun clearingInvalidatesAnInflightReplyInMemoryAndOnDiskSynchronously() {
        val first = controller(); drain(); assertEquals(1, requests.size)
        ProfileCacheStore.clearAll(Context())
        requests.single().callback.onSuccess(profile("too-late")); drain()
        assertNull(first.state.details)
        val cache = ProfileDataCache.getInstance(); assertNull(cache.get(cache.login, "101"))
        val second = controller(); drain(); assertNull(second.state.details); assertEquals(2, requests.size)
        requests[1].callback.onSuccess(profile("after-clear")); drain()
        assertEquals("after-clear", second.state.details?.signature)
    }

    @Test fun aDelayedPreClearReadCannotStartHttpOrPopulateANewEpoch() {
        controller(); drain(); requests.single().callback.onSuccess(profile()); drain(); clearMemoryOnly()
        val executor = ProfileDataCache::class.java.getDeclaredField("DISK").apply { isAccessible = true }.get(null) as ExecutorService
        val started = CountDownLatch(1); val release = CountDownLatch(1)
        executor.submit { started.countDown(); release.await(5, TimeUnit.SECONDS) }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        val second: MiuixMyProfileController
        try { second = controller(); ProfileCacheStore.clearAll(Context()) }
        finally { release.countDown() }
        drain(); assertNull(second.state.details); assertEquals(1, requests.size)
        controller(); drain(); assertEquals(2, requests.size)
    }

    @Test fun switchBackReusesSuccessButTheOldRequestCannotReplaceEitherAccount() {
        val first = controller(); drain(); requests[0].callback.onSuccess(profile()); drain()
        val a = owner(); UserManager.setActiveIndex(1); drain()
        val other = controller(); drain(); assertNull(other.state.details); assertEquals(2, requests.size)
        requests[0].callback.onSuccess(profile("stale")); drain()
        UserManager.setActiveIndex(0); drain(); first.select(a); first.load(); drain()
        assertEquals("disk-signature", first.state.details?.signature); assertEquals(2, requests.size)
    }
}
