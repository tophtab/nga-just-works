package gov.anzong.androidnga.activity

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class ReaderToolbarBackActionTest {
    @Test fun legacyNonEmbeddedCloseFollowsTheDispatcherFinish() {
        val events = mutableListOf<String>()
        var finishing = false
        ReaderToolbarBackAction.dispatch(false, 33,
            { events += "back"; finishing = true },
            { finishing },
            { events += "close" })
        assertEquals(listOf("back", "close"), events)
    }

    @Test fun consumedReaderBackDoesNotOverrideAnyTransition() {
        var dispatched = 0
        ReaderToolbarBackAction.dispatch(false, 33,
            { dispatched++ }, { false }, { fail("reader consumed back") })
        assertEquals(1, dispatched)
    }

    @Test fun nativeEmbeddingKeepsItsOwnCloseMotion() {
        var dispatched = 0
        ReaderToolbarBackAction.dispatch(true, 33,
            { dispatched++ }, { true }, { fail("embedding must own the transition") })
        assertEquals(1, dispatched)
    }

    @Test fun modernAndroidKeepsTheRegisteredCloseOverride() {
        for (sdk in listOf(34, 35, 36)) {
            var dispatched = 0
            ReaderToolbarBackAction.dispatch(false, sdk,
                { dispatched++ }, { true }, { fail("API $sdk already registered CLOSE") })
            assertEquals(1, dispatched)
        }
    }

    @Test fun api29Through33ApplyCloseOnlyAfterAnActualFinish() {
        for (sdk in listOf(29, 30, 31, 32, 33)) {
            var closed = 0
            var finishing = false
            ReaderToolbarBackAction.dispatch(false, sdk,
                { finishing = true }, { finishing }, { closed++ })
            assertEquals("SDK $sdk", 1, closed)
        }
    }

    @Test fun dispatcherFailurePropagatesWithoutApplyingClose() {
        val failure = IllegalStateException("dispatcher failure")
        try {
            ReaderToolbarBackAction.dispatch(false, 33,
                { throw failure }, { true }, { fail("failed dispatcher must not override motion") })
            fail("expected failure")
        } catch (actual: IllegalStateException) {
            assertEquals(failure, actual)
        }
    }
}
