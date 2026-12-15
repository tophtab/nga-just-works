package gov.anzong.androidnga.activity.compose.drawer

import gov.anzong.androidnga.http.OnHttpCallBack
import org.junit.Assert.*
import org.junit.Test
import sp.phone.http.bean.ProfileData

class MiuixMyProfileTaskLoaderCacheTest {
    private val a = MiuixMyProfileOwner.create("101", "A", null, "session-a")!!
    private val b = MiuixMyProfileOwner.create("202", "B", null, "session-b")!!

    @Test fun adapterExposesOnlyInjectedSuccessCacheAndValidatesOwnedUid() {
        val cache = MiuixMyProfileCache()
        lateinit var http: OnHttpCallBack<ProfileData>
        val loader = MiuixMyProfileTaskLoader(cache = cache, readOwner = { a }) { query, callback ->
            assertEquals("uid=101", query); http = callback; MiuixMyProfileCancel {}
        }
        assertSame(cache, loader.selfProfileCache())
        var result: MiuixMyProfileDetails? = null
        loader.loadOwned(a) { result = it }
        http.onSuccess(ProfileData().apply { uid = b.uid; userName = "Wrong owner" })
        assertNull(result)
        assertNull(cache.read(cache.select(a)!!))
    }

    @Test fun adapterNeverStartsOwnedRequestForGuestOrStaleCurrentLogin() {
        var requests = 0
        val loader = MiuixMyProfileTaskLoader(cache = MiuixMyProfileCache(), readOwner = { b }) { _, _ ->
            requests++; MiuixMyProfileCancel {}
        }
        var completions = 0
        loader.loadOwned(a) { assertNull(it); completions++ }
        loader.loadOwned(MiuixMyProfileOwner.anonymous()) { assertNull(it); completions++ }
        assertEquals(0, requests)
        assertEquals(2, completions)
    }

    @Test fun callbackAfterCredentialRotationOrLogoutCannotReachTheOwnedControllerAsSuccess() {
        for (after in listOf<MiuixMyProfileOwner?>(b, null,
                MiuixMyProfileOwner.create(a.uid, "A", null, "rotated"))) {
            var owner: MiuixMyProfileOwner? = a
            lateinit var http: OnHttpCallBack<ProfileData>
            val cache = MiuixMyProfileCache()
            val loader = MiuixMyProfileTaskLoader(cache = cache, readOwner = { owner }) { _, callback ->
                http = callback; MiuixMyProfileCancel {}
            }
            val controller = MiuixMyProfileController(loader) {}
            controller.select(a); controller.load()
            owner = after
            http.onSuccess(ProfileData().apply { uid = a.uid; userName = "Late" })
            assertNull(controller.state.details)
            assertNull(cache.read(cache.select(a)!!))
        }
    }

    @Test fun adapterErrorsRemainCallbacksAndNeverCacheAProfileDto() {
        val cache = MiuixMyProfileCache()
        lateinit var http: OnHttpCallBack<ProfileData>
        val loader = MiuixMyProfileTaskLoader(cache = cache, readOwner = { a }) { _, callback ->
            http = callback; MiuixMyProfileCancel {}
        }
        val first = MiuixMyProfileController(loader) {}
        first.select(a); first.load()
        http.onError("offline", IllegalStateException("offline"))
        assertTrue(first.state.failed)
        val second = MiuixMyProfileController(loader) {}
        second.select(a)
        assertNull(second.state.details)
        assertFalse(second.state.failed)
    }
}
