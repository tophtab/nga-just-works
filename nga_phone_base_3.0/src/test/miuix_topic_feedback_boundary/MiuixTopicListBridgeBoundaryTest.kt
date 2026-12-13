package gov.anzong.androidnga.ui.miuix

import android.view.View
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.*
import org.junit.Test
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.ui.adapter.BaseAppendableAdapter

/** Private JVM boundary: real bridge/host; fixture Android and drawing, no rendering. */
class MiuixTopicListBridgeBoundaryTest {
    private class Host : MiuixTopicListHost {
        var bound = false
        var refreshEnabled = true
        var refreshCalls = 0
        var nextCalls = 0
        var failedPage = 3
        val retries = mutableListOf<Int>()
        lateinit var bridge: MiuixTopicListBridge
        override fun isMiuixRefreshEnabled(): Boolean {
            check(bound) { "The host view is not bound during wrap" }
            return refreshEnabled
        }
        override fun onMiuixRefresh() { refreshCalls++ }
        override fun onMiuixRetry() {
            retries += failedPage
            bridge.setAppending(failedPage > 1)
            bridge.setRefreshing(true)
        }
        override fun onMiuixLoadNextPage() { nextCalls++ }
        override fun onMiuixItemClick(info: ThreadPageInfo) = Unit
        override fun miuixDeleteConfirmText(info: ThreadPageInfo): String? = null
        override fun onMiuixDelete(info: ThreadPageInfo) = Unit
        override fun onMiuixTitleClick() = Unit
        override fun miuixFabAction(): Runnable? = null
    }

    private class Fixture(localText: String? = null, enabled: Boolean = true) {
        val host = Host()
        val bridge = MiuixTopicListBridge(Fragment(), host, false)
        val view: FeedbackTestView
        val adapter = object : BaseAppendableAdapter<ThreadPageInfo, RecyclerView.ViewHolder>(null) {}
        init {
            host.bridge = bridge
            localText?.let(bridge::setLocalEmptyText)
            view = bridge.wrap(View()) as FeedbackTestView
            host.bound = true
            host.refreshEnabled = enabled
            bridge.attach(adapter)
            bridge.markLoaded()
        }
    }

    @Test fun aDuplicateOnlyPageAdvancesWithoutRepeatingTheSamePage() {
        val f = Fixture()
        val state = f.view.state
        val gate = TopicPageGate()
        val row = ThreadPageInfo().apply { setTid(7); setSubject("same topic") }
        fun dispatch() = gate.tryRequest(state.rows.lastOrNull(), state.canLoadNextPage, state.nextPage)
        f.adapter.appendData(listOf(row))
        f.bridge.setRefreshing(false)
        val tail = state.rows.single()
        assertEquals(2, f.adapter.nextPage)
        assertTrue(dispatch())
        assertFalse(dispatch())
        f.bridge.setAppending(true)
        f.adapter.appendData(listOf(row))
        f.bridge.setRefreshing(false)
        assertFalse(dispatch())
        f.bridge.setAppending(false)
        assertSame(tail, state.rows.single())
        assertEquals(3, f.adapter.nextPage)
        assertTrue("A duplicate-only page must not block page 3", dispatch())
        assertFalse(dispatch())
        f.bridge.setLoadError(3)
        assertFalse(dispatch())
        f.bridge.setLoadError(0)
        f.adapter.appendData(emptyList())
        f.adapter.setNextPageEnabled(false)
        f.bridge.setRefreshing(false)
        assertFalse(dispatch())
    }

    @Test fun consecutiveDuplicatePagesPauseUntilTheTailIsVisibleAgain() {
        val f = Fixture()
        val state = f.view.state
        val gate = TopicPageGate()
        val row = ThreadPageInfo().apply { setTid(9); setSubject("repeated page") }
        fun receiveAndDispatch(): Boolean {
            f.adapter.appendData(listOf(row))
            f.bridge.setRefreshing(false)
            return gate.tryRequest(state.rows.single(), state.canLoadNextPage, state.nextPage)
        }
        assertTrue(receiveAndDispatch())
        assertTrue(receiveAndDispatch())
        assertFalse("Do not fetch identical pages indefinitely", receiveAndDispatch())
        assertEquals(4, f.adapter.nextPage)
        assertFalse(gate.tryRequest(null, true, state.nextPage))
        assertTrue(gate.tryRequest(state.rows.single(), state.canLoadNextPage, state.nextPage))
    }

    @Test fun nextPageRejectsEmptyBusyFailedLocalAndDetachedHosts() {
        val f = Fixture()
        val next = f.view.callbacks.onLoadNextPage
        next()
        assertEquals(0, f.host.nextCalls)
        f.adapter.setData(listOf(ThreadPageInfo().apply { setTid(1); setSubject("one") }))
        next()
        assertEquals(1, f.host.nextCalls)
        f.bridge.setAppending(true)
        next()
        f.bridge.setLoadError(2)
        next()
        assertEquals(1, f.host.nextCalls)
        f.bridge.setLoadError(0)
        next()
        f.bridge.setLocalEmptyText("还没有缓存的帖子")
        next()
        f.bridge.setLocalEmptyText("")
        f.bridge.detach()
        next()
        assertEquals(2, f.host.nextCalls)
    }

    @Test fun wrapNeverQueriesAnUnboundHostView() {
        val f = Fixture()
        assertTrue(f.view.state.canRefresh)
    }

    @Test fun retryUsesOnlyTheRecordedContinuationAndSuppressesTheBusySecondTap() {
        val f = Fixture()
        f.bridge.setLoadError(3)
        val retry = requireNotNull(f.view.callbacks.onRetry)
        retry()
        retry()
        assertEquals(listOf(3), f.host.retries)
        assertEquals(0, f.host.refreshCalls)
        assertEquals(0, f.host.nextCalls)
        assertTrue(f.view.state.appending)
        assertTrue(f.view.state.refreshing)
    }

    @Test fun localEmptySourcesNeverDispatchRefreshOrRetry() {
        for (label in listOf("还没有浏览历史", "还没有缓存的帖子")) {
            val f = Fixture(localText = label)
            f.bridge.setLoadError(1)
            f.view.callbacks.onRefresh!!.invoke()
            f.view.callbacks.onRetry!!.invoke()
            assertEquals(label, f.view.state.localEmptyText)
            assertEquals(0, f.host.refreshCalls)
            assertTrue(f.host.retries.isEmpty())
        }
    }

    @Test fun continuationFailurePreservesRowsAndTheScrollRequest() {
        val f = Fixture()
        f.adapter.setData(listOf(7, 8).map { id -> ThreadPageInfo().apply { setTid(id); setSubject("row-$id") } })
        val oldRows = f.view.state.rows
        val oldScroll = f.view.state.scrollToTopRequest
        f.bridge.setAppending(true)
        f.bridge.setRefreshing(true)
        f.bridge.setLoadError(4)
        assertSame(oldRows, f.view.state.rows)
        assertEquals(oldScroll, f.view.state.scrollToTopRequest)
        assertEquals(4, f.view.state.failedPage)
        assertFalse(f.view.state.initialLoading)
        assertFalse(f.view.state.appending)
        assertFalse(f.view.state.refreshing)
        assertTrue(f.view.state.canRetry)
    }

    @Test fun clearingAnErrorAloneCannotEndASourceSwitchWait() {
        val f = Fixture()
        f.bridge.setLoadError(2)
        f.bridge.beginBoardSwitch()
        f.bridge.setLoadError(0)
        f.bridge.setRefreshing(false)
        assertTrue(f.view.state.initialLoading)
        assertEquals(0, f.view.state.failedPage)
        f.bridge.setLoadError(1)
        assertFalse(f.view.state.initialLoading)
        assertTrue(f.view.state.canRetry)
    }

    @Test fun aNewManualRefreshClearsThePriorLoadFailure() {
        val f = Fixture()
        f.bridge.setLoadError(3)
        f.bridge.setRefreshing(true)
        assertEquals("A new request must not keep the old failure notice", 0, f.view.state.failedPage)
    }

    @Test fun successfulReceiptUsesTheExplicitErrorResetWithoutScrolling() {
        val f = Fixture()
        f.bridge.setLoadError(3)
        f.bridge.setLoadError(0)
        f.bridge.markLoaded()
        assertEquals(0, f.view.state.failedPage)
        assertEquals(0, f.view.state.scrollToTopRequest)
    }

    @Test fun detachedRetryAndRefreshCallbacksCannotReachTheOldHost() {
        val f = Fixture()
        f.bridge.setLoadError(2)
        f.bridge.detach()
        f.view.callbacks.onRetry!!.invoke()
        f.view.callbacks.onRefresh!!.invoke()
        f.bridge.setLoadError(0)
        assertEquals(2, f.view.state.failedPage)
        assertTrue(f.host.retries.isEmpty())
        assertEquals(0, f.host.refreshCalls)
    }
}
