package gov.anzong.androidnga.update

import org.junit.Assert.*
import org.junit.Test

/** Executes the retained production state machine; Android host wiring is tested separately. */
class GithubUpdateControllerTest {
    @Test fun rotationDuringARequestKeepsOneLoadAndItsPendingResult() {
        val f = Fixture()
        f.controller.requestOnce()
        f.controller.requestOnce() // recreated activity uses the same retained owner
        assertEquals(1, f.loader.calls)
        f.loader.complete(release())
        val old = Host(ready = false)
        assertFalse(f.controller.present(old))
        assertNotNull(f.controller.pending)
        val restored = Host()
        assertTrue(f.controller.present(restored))
        assertEquals(listOf("6.3.8"), restored.tags)
        assertNull(f.controller.pending)
        assertEquals(1, f.loader.calls)
    }
    @Test fun backgroundResultWaitsUntilResumeWithoutASecondRequest() {
        val f = Fixture()
        f.controller.requestOnce()
        f.loader.complete(release())
        val host = Host(ready = false)
        repeat(3) { f.controller.requestOnce(); assertFalse(f.controller.present(host)) }
        host.ready = true
        assertTrue(f.controller.present(host))
        assertEquals(1, f.loader.calls)
    }
    @Test fun oldDialogAndStateSavedBlockUntilActuallyRemovedAndResumed() {
        val f = loaded()
        val host = Host(blocked = true)
        assertFalse(f.controller.present(host))
        assertNotNull(f.controller.pending)
        host.ready = false
        host.blocked = false // onFragmentDetached; a state-saved host still cannot transact
        assertFalse(f.controller.present(host))
        host.ready = true
        assertTrue(f.controller.present(host))
    }
    @Test fun failedPresentationRetainsPendingAndRollsBackTheProcessClaim() {
        val f = loaded()
        val host = Host(showSucceeds = false)
        assertFalse(f.controller.present(host))
        assertNotNull(f.controller.pending)
        assertFalse(f.shown.contains("6.3.8"))
        host.showSucceeds = true
        assertTrue(f.controller.present(host))
        assertTrue(f.shown.contains("6.3.8"))
    }
    @Test fun sameProcessSameTagIsShownOnceAcrossDifferentOwnersAndCancelIsNotSkip() {
        val store = Store()
        val shown = GithubShownTags()
        val first = loaded(store, shown)
        assertTrue(first.controller.present(Host()))
        assertNull(store.tag) // Cancel/back/outside are never a persistent skip
        val second = loaded(store, shown)
        assertFalse(second.controller.present(Host()))
        assertNull(second.controller.pending)
        val nextProcess = loaded(store, GithubShownTags())
        assertTrue(nextProcess.controller.present(Host()))
    }
    @Test fun skippingTheCurrentlyVisibleTagPersistsEvenThoughPresentationConsumedPending() {
        val store = Store()
        val f = loaded(store)
        assertTrue(f.controller.present(Host()))
        assertNull(f.controller.pending)
        assertTrue(f.controller.skip("6.3.8"))
        assertEquals("6.3.8", store.tag)
    }

    @Test fun skippedTagIsWrittenAndReadByANewOwnerWhileANewerFixtureStillQualifies() {
        val store = Store()
        val f = loaded(store)
        assertTrue(f.controller.skip("6.3.8"))
        assertEquals("6.3.8", store.tag)
        assertNull(f.controller.pending)
        val later = loaded(store, GithubShownTags())
        assertNull(later.controller.pending)
        assertFalse(later.controller.present(Host()))
        val newerFixture = Fixture(store = store)
        newerFixture.controller.requestOnce()
        newerFixture.loader.complete(release("6.3.9")) // fixture, not a current release claim
        assertTrue(newerFixture.controller.present(Host()))
    }
    @Test fun equalOlderAndMalformedInstalledVersionsFailClosed() {
        listOf("6.3.8", "7.0.0").forEach { installed ->
            val f = Fixture(installed)
            f.controller.requestOnce()
            f.loader.complete(release())
            assertNull(f.controller.pending)
        }
        listOf("6.3.7-dev", "v6.3.7", "06.3.7", "").forEach { installed ->
            val f = Fixture(installed)
            f.controller.requestOnce()
            assertEquals(0, f.loader.calls)
            assertNull(f.controller.pending)
        }
    }
    @Test fun noUpdateAndFailureDoNotBecomeAResumeRetryLoop() {
        val f = Fixture()
        f.controller.requestOnce()
        f.loader.complete(null)
        repeat(5) { f.controller.requestOnce(); assertFalse(f.controller.present(Host())) }
        assertEquals(1, f.loader.calls)
        assertFalse(f.controller.loading)
    }
    @Test fun duplicateCallbacksCannotOverwriteTheFirstTerminalResult() {
        val f = Fixture()
        f.controller.requestOnce()
        f.loader.complete(release())
        f.loader.complete(release("6.3.9"))
        f.loader.complete(null)
        assertEquals("6.3.8", requireNotNull(f.controller.pending).version.tag)
    }
    @Test fun onlyOwnerClearingCancelsAndLateCallbacksAreIgnored() {
        val f = Fixture()
        f.controller.requestOnce()
        f.controller.close()
        f.loader.complete(release())
        assertEquals(1, f.loader.cancels)
        assertNull(f.controller.pending)
        f.controller.requestOnce()
        assertEquals(1, f.loader.calls)
    }
    @Test fun synchronousCompletionDoesNotLeaveAnInFlightHandle() {
        val f = Fixture()
        f.loader.synchronous = release()
        f.controller.requestOnce()
        assertFalse(f.controller.loading)
        assertNotNull(f.controller.pending)
        val cancelledBeforeClose = f.loader.cancels
        f.controller.close()
        assertEquals(cancelledBeforeClose, f.loader.cancels)
    }
    @Test fun dispatchQueueKeepsPendingOffTheDestroyedHostUntilRebinding() {
        val queue = mutableListOf<() -> Unit>()
        val f = Fixture(dispatch = { queue.add(it) })
        f.controller.requestOnce()
        f.loader.complete(release())
        assertNull(f.controller.pending)
        f.controller.requestOnce()
        queue.removeAt(0).invoke()
        assertTrue(f.controller.present(Host()))
        assertEquals(1, f.loader.calls)
    }
    @Test fun restoredVisibleTagSuppressesANewRequestAndIsNeverNormalized() {
        val f = Fixture()
        f.controller.rememberVisible("6.3.8")
        f.controller.requestOnce()
        assertEquals(0, f.loader.calls)
        assertTrue(f.shown.contains("6.3.8"))
        val invalid = Fixture()
        invalid.controller.rememberVisible("v6.3.8")
        invalid.controller.requestOnce()
        assertEquals(1, invalid.loader.calls)
    }
    @Test fun manualPreviewBuildChecksUpstreamAndComparesItsStableBase() {
        val f = Fixture(installed = "6.3.8-debug.11")
        f.controller.requestManually()
        assertEquals("A local preview label must not fail before sending the request", 1, f.loader.calls)
        f.loader.complete(release("6.3.8"))
        assertEquals(GithubUpdateFeedback.LATEST, f.controller.takeFeedback())
        f.controller.requestManually()
        assertEquals(2, f.loader.calls)
        f.loader.complete(release("6.3.9"))
        assertEquals("6.3.9", f.controller.pending?.version?.tag)
        assertNull(f.controller.takeFeedback())
    }

    @Test fun automaticPreviewCheckRunsButRealNetworkFailureRemainsFailure() {
        val f = Fixture(installed = "6.3.8-debug.12")
        f.controller.requestAutomaticOnce()
        assertEquals(1, f.loader.calls)
        f.controller.requestManually()
        assertEquals("Manual clicks still join the in-flight request", 1, f.loader.calls)
        f.loader.complete(null)
        assertEquals(GithubUpdateFeedback.CHECK_FAILED, f.controller.takeFeedback())
        assertNull(f.controller.pending)
    }

    @Test fun unsupportedInstalledLabelsAreNotSilentlyNormalized() {
        listOf("v6.3.8-debug.11", "6.3.8-debug.01", "6.3.8-debug.0", "6.3.8-beta.1", "6.3.8+build", " 6.3.8-debug.11").forEach { label ->
            val f = Fixture(installed = label)
            f.controller.requestManually()
            assertEquals("Unexpected request for $label", 0, f.loader.calls)
            assertEquals("Unexpected feedback for $label", GithubUpdateFeedback.CHECK_FAILED, f.controller.takeFeedback())
        }
    }

    @Test fun manualChecksCanRepeatAndLatestAndFailureFeedbackAreConsumableOnce() {
        val f = Fixture(installed = "6.3.8")
        f.controller.requestManually()
        f.controller.requestManually() // taps join the same in-flight request
        assertEquals(1, f.loader.calls)
        f.loader.complete(release("6.3.8"))
        assertEquals(GithubUpdateFeedback.LATEST, f.controller.takeFeedback())
        assertNull(f.controller.takeFeedback())
        f.controller.requestManually()
        assertEquals(2, f.loader.calls)
        f.loader.complete(null)
        assertEquals(GithubUpdateFeedback.CHECK_FAILED, f.controller.takeFeedback())
        assertNull(f.controller.pending)
        assertFalse(f.controller.loading)
    }

    @Test fun manualSkipStillWorksAfterTheSheetConsumesItsPendingResult() {
        val f = Fixture()
        f.controller.requestManually()
        f.loader.complete(release())
        assertTrue(f.controller.present(Host()))
        assertTrue(f.shown.isActive("6.3.8"))
        assertTrue(f.controller.skip("6.3.8"))
        assertEquals("6.3.8", f.store.tag)
    }

    @Test fun manualNewerReleaseIsNotDuplicatedWhenItsSheetIsAlreadyActive() {
        val shown = GithubShownTags().also { it.activate("6.3.8") }
        val f = Fixture(shown = shown)
        f.controller.requestManually()
        f.loader.complete(release())
        assertNull(f.controller.pending)
        assertNull(f.controller.takeFeedback())
    }

    @Test fun manualNewerReleaseBypassesAutoSkipAndShownHistory() {
        val store = Store().also { it.tag = "6.3.8" }
        val shown = GithubShownTags().also { it.remember("6.3.8") }
        val f = Fixture(store = store, shown = shown)
        f.controller.requestManually()
        f.loader.complete(release("6.3.8"))
        assertEquals("6.3.8", f.controller.pending?.version?.tag)
        val host = Host()
        assertTrue(f.controller.present(host))
        assertEquals(listOf("6.3.8"), host.tags)
        assertTrue(f.controller.skip("6.3.8"))
    }

    @Test fun disablingAutoCancelsItsRequestAndStaleCallbackCannotContaminateManualCheck() {
        val f = Fixture()
        f.controller.requestAutomaticOnce()
        val oldCallback = f.loader.callbacks[0]
        f.controller.setAutoEnabled(false)
        assertEquals(1, f.loader.cancels)
        assertFalse(f.controller.loading)
        f.controller.requestAutomaticOnce()
        assertEquals(1, f.loader.calls)
        f.controller.requestManually()
        assertEquals(2, f.loader.calls)
        oldCallback(release("6.3.9"))
        assertTrue(f.controller.loading)
        f.loader.complete(null)
        assertEquals(GithubUpdateFeedback.CHECK_FAILED, f.controller.takeFeedback())
        assertNull(f.controller.pending)
    }

    @Test fun disablingAutoDropsAutomaticPendingButDoesNotDisableManualUpdates() {
        val f = Fixture()
        f.controller.requestOnce()
        f.loader.complete(release())
        assertNotNull(f.controller.pending)
        f.controller.setAutoEnabled(false)
        assertNull(f.controller.pending)
        f.controller.requestManually()
        f.loader.complete(release())
        assertNotNull(f.controller.pending)
    }

    @Test fun manualPresentationCannotRaceAnActiveSheetCreatedAfterItsResponse() {
        val f = Fixture()
        f.controller.requestManually()
        f.loader.complete(release())
        f.shown.activate("6.3.9") // another owner won presentation after this response arrived
        val host = Host()
        assertFalse(f.controller.present(host))
        assertNotNull(f.controller.pending)
        f.shown.dismiss("6.3.9")
        assertTrue(f.controller.present(host))
        assertEquals(listOf("6.3.8"), host.tags)
    }

    @Test fun turningOffAutoKeepsAnInFlightManualCheckAndItsPendingResult() {
        val f = Fixture()
        f.controller.requestManually()
        f.controller.setAutoEnabled(false)
        assertEquals(0, f.loader.cancels)
        assertTrue(f.controller.loading)
        f.loader.complete(release())
        assertTrue(f.controller.present(Host()))
    }

    @Test fun manualClickJoinsAnAutomaticRequestAndStillIgnoresSkipWhenAutoTurnsOff() {
        val f = Fixture(store = Store().also { it.tag = "6.3.8" })
        f.controller.requestOnce()
        f.controller.requestManually()
        f.controller.setAutoEnabled(false)
        assertEquals(1, f.loader.calls)
        assertEquals(0, f.loader.cancels)
        f.loader.complete(release())
        assertTrue(f.controller.present(Host()))
    }

    @Test fun manualOlderReleaseIsLatestAndSynchronousThrowIsFailureNotLatest() {
        val f = Fixture(installed = "6.3.8")
        f.controller.requestManually()
        f.loader.complete(release("6.3.7"))
        assertEquals(GithubUpdateFeedback.LATEST, f.controller.takeFeedback())
        f.loader.failure = java.io.IOException("offline")
        f.controller.requestManually()
        assertFalse(f.controller.loading)
        assertEquals(GithubUpdateFeedback.CHECK_FAILED, f.controller.takeFeedback())
        assertNull(f.controller.takeFeedback())
        f.loader.failure = null
        f.controller.requestManually()
        assertEquals(3, f.loader.calls)
        f.loader.complete(release("6.3.8"))
        assertEquals(GithubUpdateFeedback.LATEST, f.controller.takeFeedback())
    }

    @Test fun restoredSheetDoesNotAbandonManualCheckAndDismissalAllowsRecheckingIt() {
        val f = Fixture()
        f.controller.requestManually()
        f.controller.rememberVisible("6.3.8")
        f.loader.complete(release("6.3.9"))
        assertFalse(f.controller.loading)
        assertEquals("6.3.9", f.controller.pending?.version?.tag)
        assertFalse(f.controller.present(Host()))
        f.shown.dismiss("6.3.8")
        assertTrue(f.controller.present(Host()))
        f.shown.dismiss("6.3.9")
        f.controller.requestManually()
        f.loader.complete(release("6.3.9"))
        assertEquals(2, f.loader.calls)
        assertTrue(f.controller.present(Host()))
    }

    @Test fun restoringAVisibleSheetDoesNotStrandTheRetainedInFlightRequest() {
        val f = Fixture()
        f.controller.requestOnce()
        f.controller.rememberVisible("6.3.8")
        f.loader.complete(release())
        assertFalse("A restored sheet must not leave its request permanently loading", f.controller.loading)
        assertNull(f.controller.pending)
        assertFalse(f.controller.present(Host()))
        assertEquals(1, f.loader.calls)
    }

    @Test fun failedSkipDoesNotPretendPersistenceSucceeded() {
        val store = Store().also { it.failWrites = true }
        val f = loaded(store)
        assertFalse(f.controller.skip("6.3.8"))
        assertNull(store.tag)
        assertNotNull(f.controller.pending)
        assertFalse(f.controller.skip("v6.3.8"))
    }

    private class Store : GithubSkippedTagStore {
        var tag: String? = null
        var failWrites = false
        override fun read(): String? = tag
        override fun write(tag: String): Boolean { if (failWrites) return false; this.tag = tag; return true }
    }
    private class Loader : GithubReleaseLoader {
        var calls = 0
        var cancels = 0
        var synchronous: GithubRelease? = null
        var failure: Exception? = null
        val callbacks = mutableListOf<(GithubRelease?) -> Unit>()
        override fun load(callback: (GithubRelease?) -> Unit): GithubUpdateRequest {
            calls++
            failure?.let { throw it }
            callbacks.add(callback)
            synchronous?.let(callback)
            return GithubUpdateRequest { cancels++ }
        }
        fun complete(release: GithubRelease?) = callbacks.last()(release)
    }
    private class Host(var ready: Boolean = true, var blocked: Boolean = false, var showSucceeds: Boolean = true) : GithubUpdateHost {
        val tags = mutableListOf<String>()
        override val canPresent get() = ready
        override val hasBlockingDialog get() = blocked
        override fun show(release: GithubRelease): Boolean {
            if (showSucceeds) tags.add(release.version.tag)
            return showSucceeds
        }
    }
    private class Fixture(installed: String = "6.3.7", val store: Store = Store(), val shown: GithubShownTags = GithubShownTags(), dispatch: ((() -> Unit) -> Unit) = { it() }) {
        val loader = Loader()
        val controller = GithubUpdateController(installed, loader, store, shown, dispatch)
    }
    private fun loaded(store: Store = Store(), shown: GithubShownTags = GithubShownTags()) = Fixture(store = store, shown = shown).also { it.controller.requestOnce(); it.loader.complete(release()) }
    private fun release(tag: String = "6.3.8") = requireNotNull(GithubReleaseParser.parse(GithubReleaseParserTest.fixture(tag)))
}
