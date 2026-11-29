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
            val request = Request(uid, callback)
            requests += request
            return MiuixMyProfileCancel { request.cancelled = true }
        }
        fun reply(index: Int, uid: String = requests[index].uid) {
            requests[index].callback(details(uid)) // Deliberately still delivers after cancel.
        }
    }

    @Test fun accountSwitchClearsImmediatelyCancelsAndRejectsLateAResponse() {
        val loader = FakeLoader()
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a)
        controller.load()
        controller.select(b)
        assertTrue(loader.requests[0].cancelled)
        assertEquals("202", controller.state.owner?.uid)
        assertNull(controller.state.details)
        controller.load()
        loader.reply(0)
        assertNull(controller.state.details)
        assertTrue(controller.state.loading)
        loader.reply(1)
        assertEquals("202", controller.state.details?.uid)
        assertFalse(controller.state.loading)
    }

    @Test fun logoutClearsLoadedDataImmediatelyAndNeverRequestsGuest() {
        val loader = FakeLoader()
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a)
        controller.load()
        loader.reply(0)
        assertNotNull(controller.state.details)
        controller.select(null)
        assertNull(controller.state.owner)
        assertNull(controller.state.details)
        controller.load()
        loader.reply(0)
        assertEquals(1, loader.requests.size)
        assertNull(controller.state.details)
        assertFalse(controller.state.loading)
    }

    @Test fun logoutDuringRequestCancelsAndDiscardsLateFailureOrSuccess() {
        val loader = FakeLoader()
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a)
        controller.load()
        controller.select(null)
        assertTrue(loader.requests[0].cancelled)
        loader.requests[0].callback(null)
        loader.reply(0)
        assertNull(controller.state.details)
        assertFalse(controller.state.failed)
        assertNull(controller.state.owner)
    }

    @Test fun indexAndListReemissionsKeepOneLoadButNewCredentialsReload() {
        val loader = FakeLoader()
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a)
        controller.load()
        controller.select(owner("101", "Updated local name", "session-a"))
        controller.load()
        assertEquals(1, loader.requests.size)
        loader.reply(0)
        controller.select(owner("101", "Updated local name", "session-a"))
        controller.load()
        assertEquals(1, loader.requests.size)
        assertEquals("Updated local name", controller.state.owner?.name)
        controller.select(owner("101", "Alice", "new-session"))
        assertNull(controller.state.details)
        controller.load()
        assertEquals(2, loader.requests.size)
    }

    @Test fun aToBToARejectsFirstGenerationEvenWithSameFinalUid() {
        val loader = FakeLoader()
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a)
        controller.load()
        controller.select(b)
        controller.select(a)
        controller.load()
        loader.reply(0)
        assertNull(controller.state.details)
        assertTrue(controller.state.loading)
        loader.reply(1)
        assertEquals("101", controller.state.details?.uid)
    }

    @Test fun leavingPageCancelsAndReentryStartsFreshRequest() {
        val loader = FakeLoader()
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a)
        controller.load()
        controller.stop()
        assertTrue(loader.requests[0].cancelled)
        loader.reply(0)
        assertNull(controller.state.details)
        controller.load()
        assertEquals(2, loader.requests.size)
        loader.reply(1)
        assertEquals("101", controller.state.details?.uid)
    }

    @Test fun duplicateTerminalEventsAndMismatchedUidCannotOverwriteContent() {
        val loader = FakeLoader()
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a)
        controller.load()
        loader.reply(0, "202")
        assertNull(controller.state.details)
        assertTrue(controller.state.failed)
        loader.reply(0)
        assertNull(controller.state.details)
        controller.load(force = true)
        loader.reply(1)
        loader.requests[1].callback(null)
        assertEquals("101", controller.state.details?.uid)
        assertFalse(controller.state.failed)
    }

    @Test fun refreshKeepsOnlySameOwnersContentAndFailureHasExplicitRetry() {
        val loader = FakeLoader()
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a)
        controller.load()
        loader.reply(0)
        controller.load(force = true)
        assertEquals("101", controller.state.details?.uid)
        controller.load(force = true)
        assertEquals(2, loader.requests.size)
        loader.requests[1].callback(null)
        assertFalse(controller.state.loading)
        assertTrue(controller.state.failed)
        assertEquals("101", controller.state.details?.uid)
        controller.load(force = true)
        loader.reply(2)
        assertFalse(controller.state.failed)
    }

    @Test fun synchronousLoaderCompletionDoesNotLeaveAnUncancelledRequest() {
        var cancels = 0
        val loader = MiuixMyProfileLoader { uid, callback ->
            callback(details(uid))
            MiuixMyProfileCancel { cancels++ }
        }
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a)
        controller.load()
        assertEquals("101", controller.state.details?.uid)
        assertFalse(controller.state.loading)
        assertEquals(1, cancels)
    }

    @Test fun invalidSelectionNeverFallsBackToAnotherUsersProfile() {
        assertNull(MiuixMyProfileOwner.selected(listOf(a, b), -1))
        assertNull(MiuixMyProfileOwner.selected(listOf(a, b), 2))
        assertNull(MiuixMyProfileOwner.selected(emptyList(), 0))
        assertEquals("202", MiuixMyProfileOwner.selected(listOf(a, b), 1)?.uid)
        assertNull(owner("0", "Guest", "session"))
        assertNull(owner("101&uid=202", "Injected", "session"))
        assertNull(owner("101", "Expired", ""))
        assertFalse(a.toString().contains("session-a"))
    }

    companion object {
        private fun owner(uid: String, name: String, session: String) =
            MiuixMyProfileOwner.create(uid, name, null, session)
        private fun details(uid: String) = MiuixMyProfileDetails(
            uid = uid, name = "server-$uid", avatarUrl = null, group = "会员",
            postCount = "123", registeredAt = "2020-01-02", fame = "1.2",
            status = "已激活", signature = "签名", ipLocation = null,
        )
    }
}
