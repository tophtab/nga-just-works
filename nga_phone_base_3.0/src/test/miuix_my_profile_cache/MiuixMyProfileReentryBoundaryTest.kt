package gov.anzong.androidnga.activity.compose.drawer

import com.justwent.androidnga.bu.UserManager
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import sp.phone.http.bean.ProfileData

/** Offline boundary: real controller/session/adapter; only account LiveData and HTTP start are fakes. */
class MiuixMyProfileReentryBoundaryTest {
    @Before fun resetAccounts() {
        UserManager.getUserListLiveData().value = emptyList()
        UserManager.getActiveIndexLiveData().value = 0
    }

    @Test fun logoutWhileDrawerIsDisposedInvalidatesEvenAReusedLoginCredential() {
        val uid = "71902"
        val cid = "reused-boundary-session"
        UserManager.addUserAndSelect(uid, cid, "Self")
        var requests = 0
        fun loader() = MiuixMyProfileTaskLoader(cache = MiuixMyProfileAccountCache.shared()) { _, callback ->
            requests++; callback.onSuccess(ProfileData().apply { this.uid = uid; userName = "Self" })
            MiuixMyProfileCancel {}
        }
        val owner = MiuixMyProfileOwner.create(uid, "Self", null, cid)!!
        val first = MiuixMyProfileController(loader()) {}
        val session = MiuixMyProfileSession(first, { owner }) { job -> job(); MiuixMyProfileCancel {} }
        session.start(); session.dispose()
        UserManager.removeUser(0)
        UserManager.addUserAndSelect(uid, cid, "Self")
        val second = MiuixMyProfileController(loader()) {}
        second.select(owner)
        assertNull("Disposed drawer must still observe logout invalidation", second.state.details)
        second.load()
        assertEquals(2, requests)
    }

    @Test fun credentialChangeWhileDrawerIsDisposedCannotRestoreTheOldSnapshot() {
        val uid = "71903"
        UserManager.addUserAndSelect(uid, "old-boundary-session", "Self")
        var requests = 0
        fun loader() = MiuixMyProfileTaskLoader(cache = MiuixMyProfileAccountCache.shared()) { _, callback ->
            requests++; callback.onSuccess(ProfileData().apply { this.uid = uid; userName = "Self" })
            MiuixMyProfileCancel {}
        }
        val old = MiuixMyProfileOwner.create(uid, "Self", null, "old-boundary-session")!!
        val first = MiuixMyProfileController(loader()) {}
        first.select(old); first.load(); first.stop()
        UserManager.addUserAndSelect(uid, "new-boundary-session", "Self")
        val fresh = MiuixMyProfileOwner.create(uid, "Self", null, "new-boundary-session")!!
        val second = MiuixMyProfileController(loader()) {}
        second.select(fresh)
        assertNull(second.state.details)
        second.load()
        assertEquals(2, requests)
    }

    @Test fun accountSwitchAwayAndBackReusesOnlyThatAccountsFreshSuccess() {
        val uid = "71904"
        UserManager.addUserAndSelect(uid, "boundary-a", "A")
        var requests = 0
        fun loader() = MiuixMyProfileTaskLoader(cache = MiuixMyProfileAccountCache.shared()) { _, callback ->
            requests++; callback.onSuccess(ProfileData().apply { this.uid = uid; userName = "A" })
            MiuixMyProfileCancel {}
        }
        val owner = MiuixMyProfileOwner.create(uid, "A", null, "boundary-a")!!
        val first = MiuixMyProfileController(loader()) {}
        first.select(owner); first.load(); first.stop()
        val loaded = first.state.details
        UserManager.addUserAndSelect("71905", "boundary-b", "B")
        UserManager.setActiveIndex(0)
        val second = MiuixMyProfileController(loader()) {}
        second.select(owner)
        assertSame(loaded, second.state.details)
        second.load()
        assertEquals(1, requests)
    }

    @Test fun currentAccountNotificationRevokesLateAdapterResultsEvenWithoutDrawerObserver() {
        val uid = "71906"
        UserManager.addUserAndSelect(uid, "boundary-pending", "A")
        lateinit var callback: gov.anzong.androidnga.http.OnHttpCallBack<ProfileData>
        val loader = MiuixMyProfileTaskLoader(cache = MiuixMyProfileAccountCache.shared()) { _, completion -> callback = completion; MiuixMyProfileCancel {} }
        val first = MiuixMyProfileController(loader) {}
        first.select(MiuixMyProfileOwner.create(uid, "A", null, "boundary-pending"))
        first.load()
        UserManager.addUserAndSelect("71907", "boundary-other", "B")
        callback.onSuccess(ProfileData().apply { this.uid = uid; userName = "Late A" })
        assertNull(first.state.details)
        assertFalse(first.state.loading)
        UserManager.setActiveIndex(0)
        val second = MiuixMyProfileController(loader) {}
        second.select(MiuixMyProfileOwner.create(uid, "A", null, "boundary-pending"))
        assertNull(second.state.details)
    }
    @Test fun logoutAndSameCredentialReloginRejectsAResponseFromTheOldLoginGeneration() {
        val uid = "71908"
        val cid = "same-cid-boundary"
        UserManager.addUserAndSelect(uid, cid, "Self")
        val callbacks = mutableListOf<gov.anzong.androidnga.http.OnHttpCallBack<ProfileData>>()
        val loader = MiuixMyProfileTaskLoader(cache = MiuixMyProfileAccountCache.shared()) { _, completion ->
            callbacks += completion; MiuixMyProfileCancel {}
        }
        val owner = MiuixMyProfileOwner.create(uid, "Self", null, cid)!!
        val first = MiuixMyProfileController(loader) {}
        first.select(owner); first.load()
        UserManager.removeUser(0)
        UserManager.addUserAndSelect(uid, cid, "Self")
        callbacks[0].onSuccess(ProfileData().apply { this.uid = uid; userName = "Old login" })
        assertNull(first.state.details)
        val second = MiuixMyProfileController(loader) {}
        second.select(owner)
        assertNull(second.state.details)
        second.load()
        assertEquals(2, callbacks.size)
        callbacks[1].onSuccess(ProfileData().apply { this.uid = uid; userName = "New login" })
        callbacks[0].onSuccess(ProfileData().apply { this.uid = uid; userName = "Late again" })
        assertEquals("New login", second.state.details?.name)
    }

    @Test fun removedInactiveAccountDoesNotKeepItsSnapshotForALaterReLogin() {
        val uid = "71909"
        val cid = "removed-account-boundary"
        UserManager.addUserAndSelect(uid, cid, "A")
        var requests = 0
        fun loader() = MiuixMyProfileTaskLoader(cache = MiuixMyProfileAccountCache.shared()) { _, callback ->
            requests++; callback.onSuccess(ProfileData().apply { this.uid = uid; userName = "A" })
            MiuixMyProfileCancel {}
        }
        val owner = MiuixMyProfileOwner.create(uid, "A", null, cid)!!
        val first = MiuixMyProfileController(loader()) {}
        first.select(owner); first.load(); first.stop()
        UserManager.addUserAndSelect("71910", "other-removed-boundary", "B")
        UserManager.removeUser(0)
        UserManager.addUserAndSelect(uid, cid, "A")
        val second = MiuixMyProfileController(loader()) {}
        second.select(owner)
        assertNull(second.state.details)
        second.load()
        assertEquals(2, requests)
    }

    @Test fun disposedDrawerRestoresSuccessfulDetailsBeforeAnyQueuedWorkAndDoesNotRequestAgain() {
        UserManager.addUserAndSelect("71901", "boundary-session", "Self")
        val owner = MiuixMyProfileOwner.create("71901", "Self", null, "boundary-session")!!
        var requests = 0
        fun loader() = MiuixMyProfileTaskLoader(cache = MiuixMyProfileAccountCache.shared()) { _, callback ->
            requests++
            callback.onSuccess(ProfileData().apply { uid = owner.uid; userName = "Server self" })
            MiuixMyProfileCancel {}
        }
        val first = MiuixMyProfileController(loader()) {}
        val firstSession = MiuixMyProfileSession(first, { owner }) { work ->
            work(); MiuixMyProfileCancel {}
        }
        firstSession.start()
        val successful = first.state.details
        assertNotNull(successful)
        firstSession.dispose()

        val work = mutableListOf<() -> Unit>()
        val second = MiuixMyProfileController(loader()) {}
        val secondSession = MiuixMyProfileSession(second, { owner }) { job ->
            work += job; MiuixMyProfileCancel {}
        }
        secondSession.start()
        assertSame("Re-created drawer must restore synchronously, not wait for network", successful, second.state.details)
        work.toList().forEach { it() }
        assertEquals("Successful fresh self profile must not repeat the request", 1, requests)
        assertFalse(second.state.loading)
    }

    @Test fun anonymousSelfNeverStartsARequest() {
        var requests = 0
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, _ ->
            requests++; MiuixMyProfileCancel {}
        }) {}
        controller.select(MiuixMyProfileOwner.anonymous())
        controller.load()
        assertEquals(0, requests)
        assertNull(controller.state.details)
    }
}
