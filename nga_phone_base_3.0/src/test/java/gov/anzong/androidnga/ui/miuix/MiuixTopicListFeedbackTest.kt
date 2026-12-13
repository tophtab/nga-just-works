package gov.anzong.androidnga.ui.miuix

import org.junit.Assert.*
import org.junit.Test

class MiuixTopicListFeedbackTest {
    @Test fun emptySuccessIsNotRetryableEvenWithRefreshAvailable() {
        val state = MiuixTopicListState().apply { initialLoading = false }
        assertTrue(state.canRefresh)
        assertFalse(state.canRetry)
    }

    @Test fun firstFailureIsRetryableOnlyAfterLoadingEnds() {
        val state = MiuixTopicListState().apply { failedPage = 1 }
        assertFalse(state.canRetry)
        state.initialLoading = false
        assertTrue(state.canRetry)
        state.refreshing = true
        assertFalse(state.canRetry)
        state.refreshing = false
        state.appending = true
        assertFalse(state.canRetry)
    }

    @Test fun continuationFailureIsRetryableEvenIfAutomaticPagingWasDisabled() {
        val state = MiuixTopicListState().apply {
            initialLoading = false
            failedPage = 3
            hasNextPage = false
        }
        assertTrue(state.canRetry)
    }

    @Test fun localHistoryAndCacheStayActionlessEvenWithAStaleFailure() {
        for (label in listOf("还没有浏览历史", "还没有缓存的帖子")) {
            val state = MiuixTopicListState().apply {
                initialLoading = false
                failedPage = 2
                localEmptyText = label
            }
            assertFalse(state.canRefresh)
            assertFalse(state.canRetry)
        }
    }

    @Test fun disablingTheHostCapabilityDisablesRefreshAndRetry() {
        val state = MiuixTopicListState().apply {
            initialLoading = false
            failedPage = 1
            refreshEnabled = false
        }
        assertFalse(state.canRefresh)
        assertFalse(state.canRetry)
    }
}
