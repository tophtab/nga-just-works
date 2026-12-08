package gov.anzong.androidnga.activity.compose.drawer

import org.junit.Assert.*
import org.junit.Test

class MiuixMyProfileControllerTest {
    private val a = owner("101", "Alice", "session-a")!!
    private val b = owner("202", "Bob", "session-b")!!

    private class FakeClock(var now: Long = 0L)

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

    @Test fun backgroundStopRetainsSameOwnerDetailsAndDoesNotReloadOnImmediateReturn() {
        val loader = FakeLoader()
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a)
        controller.load()
        loader.reply(0)
        val cached = controller.state.details
        val scrollOwner = controller.state.ownerKey
        controller.stop()
        assertSame(cached, controller.state.details)
        assertSame(scrollOwner, controller.state.ownerKey)
        controller.select(owner("101", "Alice", "session-a"))
        controller.load()
        assertEquals(1, loader.requests.size)
        assertSame(cached, controller.state.details)
    }

    @Test fun equalServerResponseKeepsTheCachedDetailsInstance() {
        val loader = FakeLoader()
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a)
        controller.load()
        loader.reply(0)
        val cached = controller.state.details
        controller.load(force = true)
        loader.reply(1)
        assertSame("An equal server payload must not replace cached content", cached, controller.state.details)
    }

    @Test fun changedServerResponseStillUpdatesTheSameOwnersSnapshot() {
        val loader = FakeLoader()
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a)
        controller.load()
        loader.reply(0)
        val cached = controller.state.details
        controller.load(force = true)
        val changed = details(a.uid).copy(postCount = "124", signature = "更新后的签名")
        loader.requests[1].callback(changed)
        assertNotSame(cached, controller.state.details)
        assertSame(changed, controller.state.details)
    }

    @Test fun retainedSnapshotCannotCrossCredentialsOrAccountChangesWhileStopped() {
        val loader = FakeLoader()
        val controller = MiuixMyProfileController(loader) {}
        controller.select(a)
        controller.load()
        loader.reply(0)
        controller.stop()
        controller.select(owner(a.uid, "Alice", "new-session"))
        assertNull(controller.state.details)
        controller.load()
        loader.reply(0)
        assertNull(controller.state.details)
        loader.reply(1)
        controller.select(b)
        assertNull(controller.state.details)
    }

    @Test fun freshTtlSkipsRequestsAndPublicationsUntilTheExactBoundary() {
        val loader = FakeLoader()
        val clock = FakeClock(10_000L)
        val publications = mutableListOf<MiuixMyProfileState>()
        val controller = MiuixMyProfileController(
            loader = loader, monotonicClock = { clock.now }, onChange = { publications += it },
        )
        controller.select(a)
        controller.load()
        loader.reply(0)
        val cachedState = controller.state
        publications.clear()

        clock.now += 59_999L
        controller.select(owner(a.uid, a.name, "session-a"))
        controller.load()
        assertEquals(1, loader.requests.size)
        assertSame(cachedState, controller.state)
        assertTrue(publications.isEmpty())

        clock.now++
        controller.load()
        assertEquals(2, loader.requests.size)
        assertSame("Expiry starts a silent request, not a loading-row publication", cachedState, controller.state)
        assertFalse(controller.state.loading)
        assertTrue(publications.isEmpty())
    }

    @Test fun expiredEqualResponseRetainsStateAndDetailsAndRenewsFreshnessAtCompletion() {
        val loader = FakeLoader()
        val clock = FakeClock()
        val publications = mutableListOf<MiuixMyProfileState>()
        val controller = MiuixMyProfileController(loader, monotonicClock = { clock.now }) { publications += it }
        controller.select(a)
        controller.load()
        loader.reply(0)
        val cachedState = controller.state
        val cachedDetails = cachedState.details
        publications.clear()

        clock.now = 60_000L
        controller.load()
        clock.now = 90_000L
        loader.reply(1)
        assertSame(cachedState, controller.state)
        assertSame(cachedDetails, controller.state.details)
        assertTrue(publications.isEmpty())

        clock.now = 149_999L
        controller.load()
        assertEquals(2, loader.requests.size)
        clock.now = 150_000L
        controller.load()
        assertEquals("An equal success renews TTL at response completion", 3, loader.requests.size)
        assertSame(cachedState, controller.state)
    }

    @Test fun expiredChangedResponsePublishesOnceWithoutLoadingOrChangingTheScrollOwner() {
        val loader = FakeLoader()
        val clock = FakeClock()
        val publications = mutableListOf<MiuixMyProfileState>()
        val controller = MiuixMyProfileController(loader, monotonicClock = { clock.now }) { publications += it }
        controller.select(a)
        controller.load()
        loader.reply(0)
        val cachedState = controller.state
        publications.clear()

        clock.now = 60_000L
        controller.load()
        assertSame(cachedState, controller.state)
        val changed = details(a.uid).copy(postCount = "124", signature = "[b]实际新签名[/b]")
        loader.requests[1].callback(changed)
        assertSame(changed, controller.state.details)
        assertSame(cachedState.ownerKey, controller.state.ownerKey)
        assertFalse(controller.state.loading)
        assertFalse(controller.state.failed)
        assertEquals(listOf(controller.state), publications)
        controller.load()
        assertEquals(2, loader.requests.size)
    }

    @Test fun silentFailureAndWrongUidKeepTheSnapshotWithoutRenewingTtlOrPublishingErrors() {
        val loader = FakeLoader()
        val clock = FakeClock()
        val publications = mutableListOf<MiuixMyProfileState>()
        val controller = MiuixMyProfileController(loader, monotonicClock = { clock.now }) { publications += it }
        controller.select(a)
        controller.load()
        loader.reply(0)
        val cachedState = controller.state
        publications.clear()

        clock.now = 60_000L
        controller.load()
        loader.requests[1].callback(null)
        assertSame(cachedState, controller.state)
        controller.load()
        assertEquals(3, loader.requests.size)
        loader.reply(2, b.uid)
        assertSame(cachedState, controller.state)
        assertFalse(controller.state.loading)
        assertFalse(controller.state.failed)
        assertTrue(publications.isEmpty())
        controller.load()
        assertEquals(4, loader.requests.size)
    }

    @Test fun silentSynchronousLoaderFailureReleasesInFlightWithoutChangingVisibleState() {
        val clock = FakeClock()
        var attempts = 0
        val publications = mutableListOf<MiuixMyProfileState>()
        val loader = MiuixMyProfileLoader { uid, callback ->
            attempts++
            if (attempts > 1) throw IllegalStateException("Local loader failure")
            callback(details(uid))
            MiuixMyProfileCancel {}
        }
        val controller = MiuixMyProfileController(loader, monotonicClock = { clock.now }) { publications += it }
        controller.select(a)
        controller.load()
        val cachedState = controller.state
        publications.clear()
        clock.now = 60_000L
        controller.load()
        controller.load()
        assertEquals(3, attempts)
        assertSame(cachedState, controller.state)
        assertTrue(publications.isEmpty())
    }

    @Test fun silentInFlightCoalescesNormalLoadsAndRejectsDuplicateTerminalEvents() {
        val loader = FakeLoader()
        val clock = FakeClock()
        val publications = mutableListOf<MiuixMyProfileState>()
        val controller = MiuixMyProfileController(loader, monotonicClock = { clock.now }) { publications += it }
        controller.select(a)
        controller.load()
        loader.reply(0)
        val cachedState = controller.state
        publications.clear()
        clock.now = 60_000L
        controller.load()
        repeat(4) { controller.load() }
        assertEquals(2, loader.requests.size)
        assertSame(cachedState, controller.state)
        assertTrue(publications.isEmpty())

        loader.reply(1)
        loader.requests[1].callback(details(a.uid).copy(name = "duplicate terminal"))
        loader.requests[1].callback(null)
        assertSame(cachedState, controller.state)
        assertTrue(publications.isEmpty())
        controller.load(force = true)
        assertEquals(3, loader.requests.size)
        assertTrue(controller.state.loading)
    }

    @Test fun stopCancelsSilentRefreshButRetainsCacheAndRejectsLateCompletion() {
        val loader = FakeLoader()
        val clock = FakeClock()
        val controller = MiuixMyProfileController(loader, monotonicClock = { clock.now }) {}
        controller.select(a)
        controller.load()
        loader.reply(0)
        val cachedState = controller.state
        clock.now = 60_000L
        controller.load()
        controller.stop()
        assertTrue(loader.requests[1].cancelled)
        assertSame(cachedState, controller.state)
        loader.requests[1].callback(details(a.uid).copy(name = "cancelled refresh"))
        assertSame(cachedState, controller.state)
        controller.load()
        assertEquals(3, loader.requests.size)
        loader.requests[1].callback(null)
        loader.reply(2)
        assertSame(cachedState, controller.state)
    }

    @Test fun forcedLoadSupersedesSilentRequestWithOneVisibleRequestAndRejectsItsLateResult() {
        val loader = FakeLoader()
        val clock = FakeClock()
        val controller = MiuixMyProfileController(loader, monotonicClock = { clock.now }) {}
        controller.select(a)
        controller.load()
        loader.reply(0)
        val cachedDetails = controller.state.details
        clock.now = 60_000L
        controller.load()
        assertFalse(controller.state.loading)
        controller.load(force = true)
        assertTrue(loader.requests[1].cancelled)
        assertEquals(3, loader.requests.size)
        assertTrue(controller.state.loading)
        assertSame(cachedDetails, controller.state.details)
        repeat(4) { controller.load(force = true); controller.load() }
        assertEquals(3, loader.requests.size)
        loader.requests[1].callback(details(a.uid).copy(name = "before forced refresh"))
        loader.requests[1].callback(null)
        assertTrue(controller.state.loading)
        assertSame(cachedDetails, controller.state.details)
        loader.requests[2].callback(null)
        assertFalse(controller.state.loading)
        assertTrue(controller.state.failed)
        assertSame(cachedDetails, controller.state.details)
    }

    @Test fun forcedFreshRefreshKeepsExplicitLoadingFailureAndRetryVisibleWithoutReplacingEqualDetails() {
        val loader = FakeLoader()
        val clock = FakeClock()
        val publications = mutableListOf<MiuixMyProfileState>()
        val controller = MiuixMyProfileController(loader, monotonicClock = { clock.now }) { publications += it }
        controller.select(a)
        controller.load()
        loader.reply(0)
        val cachedDetails = controller.state.details
        val scrollOwner = controller.state.ownerKey
        publications.clear()

        controller.load(force = true)
        assertTrue(controller.state.loading)
        assertFalse(controller.state.failed)
        assertSame(cachedDetails, controller.state.details)
        loader.requests[1].callback(null)
        assertFalse(controller.state.loading)
        assertTrue(controller.state.failed)
        assertSame(cachedDetails, controller.state.details)
        assertEquals(2, publications.size)
        controller.load(force = true)
        assertTrue(controller.state.loading)
        assertFalse(controller.state.failed)
        loader.reply(2)
        assertSame(cachedDetails, controller.state.details)
        assertSame(scrollOwner, controller.state.ownerKey)
        assertFalse(controller.state.loading)
        assertFalse(controller.state.failed)
        assertEquals(4, publications.size)
    }

    @Test fun ttlStartsAtFirstSuccessfulCompletionRatherThanRequestStart() {
        val loader = FakeLoader()
        val clock = FakeClock()
        val controller = MiuixMyProfileController(loader, monotonicClock = { clock.now }) {}
        controller.select(a)
        controller.load()
        clock.now = 120_000L
        loader.reply(0)
        val cachedState = controller.state
        clock.now = 179_999L
        controller.load()
        assertEquals(1, loader.requests.size)
        assertSame(cachedState, controller.state)
        clock.now = 180_000L
        controller.load()
        assertEquals(2, loader.requests.size)
        assertSame(cachedState, controller.state)
    }

    @Test fun backwardClockCannotExtendCacheFreshnessOrClearTheSnapshot() {
        val loader = FakeLoader()
        val clock = FakeClock(10_000L)
        val controller = MiuixMyProfileController(loader, monotonicClock = { clock.now }) {}
        controller.select(a)
        controller.load()
        loader.reply(0)
        val cachedState = controller.state
        clock.now = 9_999L
        controller.load()
        assertEquals(2, loader.requests.size)
        assertSame(cachedState, controller.state)
        loader.reply(1)
        controller.load()
        assertEquals(2, loader.requests.size)
        assertSame(cachedState, controller.state)
    }

    @Test fun lateSilentResponseCannotCrossCredentialChangeOrOverwriteTheNewAccountSnapshot() {
        val loader = FakeLoader()
        val clock = FakeClock()
        val controller = MiuixMyProfileController(loader, monotonicClock = { clock.now }) {}
        controller.select(a)
        controller.load()
        loader.reply(0)
        val oldScrollOwner = controller.state.ownerKey
        clock.now = 60_000L
        controller.load()
        controller.select(owner(a.uid, a.name, "new-session"))
        assertTrue(loader.requests[1].cancelled)
        assertNull(controller.state.details)
        assertNotSame(oldScrollOwner, controller.state.ownerKey)
        controller.load()
        val newDetails = details(a.uid).copy(name = "new session response")
        loader.requests[2].callback(newDetails)
        val newState = controller.state
        loader.requests[1].callback(details(a.uid).copy(name = "old session response"))
        loader.requests[1].callback(null)
        assertSame(newState, controller.state)
        assertSame(newDetails, controller.state.details)
        controller.select(b)
        assertNull(controller.state.details)
        controller.load()
        loader.reply(2)
        assertNull(controller.state.details)
        assertTrue(controller.state.loading)
        loader.reply(3)
        assertEquals(b.uid, controller.state.details?.uid)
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
