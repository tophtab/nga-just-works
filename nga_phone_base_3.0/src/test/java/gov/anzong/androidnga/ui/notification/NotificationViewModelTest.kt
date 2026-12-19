package gov.anzong.androidnga.ui.notification

import com.justwen.androidnga.base.network.ApiResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.common.ApiConstants
import sp.phone.mvp.model.entity.RecentReplyInfo
import java.io.IOException

class NotificationViewModelTest {

    private class FakeNotificationDataSource(
        private val responses: ArrayDeque<ApiResult<List<RecentReplyInfo>>> = ArrayDeque(),
    ) : RecentNotificationDataSource {
        var fetchCalls = 0
        var clearCalls = 0

        override suspend fun fetchRecentReplies(): ApiResult<List<RecentReplyInfo>> {
            fetchCalls++
            return if (responses.isEmpty()) ApiResult.success(emptyList()) else responses.removeFirst()
        }

        override suspend fun clearAllNotifications(): ApiResult<Unit> {
            clearCalls++
            return ApiResult.success(Unit)
        }
    }

    private fun reply(
        pid: String,
        tid: String = "100",
        user: String = "User$pid",
        title: String = "Topic $pid",
        type: Int = ApiConstants.NGA_NOTIFICATION_TYPE_TOPIC_REPLY,
        unread: Boolean = false,
        timestamp: String = "1700000000",
    ): RecentReplyInfo = RecentReplyInfo(type, user, title, pid, tid).apply {
        setUserId("u$pid")
        setTimeStamp(timestamp)
        setUnread(unread)
    }

    @Test
    fun initialLoad_reversesOrderAndHighlightsInitialUnreadPids() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val source = FakeNotificationDataSource(
                ArrayDeque(
                    listOf(
                        ApiResult.success(listOf(reply("1", unread = false), reply("2", unread = false))),
                    ),
                ),
            )
            val vm = NotificationViewModel(
                dataSource = source,
                initialUnreadPids = setOf("2"),
                workDispatcher = Dispatchers.Unconfined,
                timeFormatter = { "T:$it" },
                scopeOverride = scope,
            )

            val state = vm.uiState.value
            assertFalse(state.isInitialLoading)
            assertFalse(state.isRefreshing)
            assertNull(state.errorMessage)
            assertEquals(listOf("2", "1"), state.items.map { it.pidStr })
            assertTrue(state.items[0].isUnread)
            assertFalse(state.items[1].isUnread)
            assertEquals("T:1700000000", state.items[0].timeText)
            assertEquals(1, source.fetchCalls)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun unreadFirstResponse_performsSingleFollowUpAndMarksUnreadRows() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val source = FakeNotificationDataSource(
                ArrayDeque(
                    listOf(
                        ApiResult.success(listOf(reply("2", unread = true))),
                        ApiResult.success(listOf(reply("1", unread = false), reply("2", unread = false))),
                    ),
                ),
            )
            val vm = NotificationViewModel(
                dataSource = source,
                workDispatcher = Dispatchers.Unconfined,
                timeFormatter = { it.orEmpty() },
                scopeOverride = scope,
            )

            val state = vm.uiState.value
            assertEquals(2, source.fetchCalls)
            assertEquals(listOf("2", "1"), state.items.map { it.pidStr })
            assertTrue(state.items[0].isUnread)
            assertFalse(state.items[1].isUnread)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun repeatedUnreadResponse_stopsAfterOneFollowUpWithoutLooping() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val source = FakeNotificationDataSource(
                ArrayDeque(
                    listOf(
                        ApiResult.success(listOf(reply("9", unread = true))),
                        ApiResult.success(listOf(reply("9", unread = true))),
                    ),
                ),
            )
            val vm = NotificationViewModel(
                dataSource = source,
                workDispatcher = Dispatchers.Unconfined,
                timeFormatter = { it.orEmpty() },
                scopeOverride = scope,
            )

            assertEquals(2, source.fetchCalls)
            assertEquals(listOf("9"), vm.uiState.value.items.map { it.pidStr })
            assertTrue(vm.uiState.value.items[0].isUnread)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun emptyResponse_clearsLoadingAndEmitsEmptyToast() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val source = FakeNotificationDataSource(ArrayDeque(listOf(ApiResult.success(emptyList()))))
            val vm = NotificationViewModel(
                dataSource = source,
                workDispatcher = Dispatchers.Unconfined,
                timeFormatter = { it.orEmpty() },
                scopeOverride = scope,
            )
            val events = mutableListOf<NotificationEvent>()
            val collector = scope.launch { vm.events.collect { events.add(it) } }
            vm.load(isRefresh = true)
            collector.cancel()

            assertTrue(vm.uiState.value.items.isEmpty())
            assertNull(vm.uiState.value.errorMessage)
            assertEquals(
                listOf(NotificationEvent.Toast(NotificationViewModel.EMPTY_MESSAGE, isError = false)),
                events,
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun errorResponse_surfacesReadableMessageAndRecoversOnRetry() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val source = FakeNotificationDataSource(
                ArrayDeque(
                    listOf(
                        ApiResult.failure(IOException("no route")),
                        ApiResult.success(listOf(reply("7"))),
                    ),
                ),
            )
            val vm = NotificationViewModel(
                dataSource = source,
                workDispatcher = Dispatchers.Unconfined,
                timeFormatter = { it.orEmpty() },
                scopeOverride = scope,
            )

            assertEquals("网络连接失败，请检查网络", vm.uiState.value.errorMessage)
            assertTrue(vm.uiState.value.items.isEmpty())

            vm.load(isRefresh = true)
            assertNull(vm.uiState.value.errorMessage)
            assertEquals(listOf("7"), vm.uiState.value.items.map { it.pidStr })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun clearAllDialog_confirmClearsItemsAndCallsServer_dismissLeavesItemsIntact() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val source = FakeNotificationDataSource(
                ArrayDeque(listOf(ApiResult.success(listOf(reply("5"))))),
            )
            val vm = NotificationViewModel(
                dataSource = source,
                workDispatcher = Dispatchers.Unconfined,
                timeFormatter = { it.orEmpty() },
                scopeOverride = scope,
            )

            vm.requestClearAll()
            assertTrue(vm.uiState.value.showClearConfirmDialog)
            vm.dismissClearAll()
            assertFalse(vm.uiState.value.showClearConfirmDialog)
            assertEquals(1, vm.uiState.value.items.size)
            assertEquals(0, source.clearCalls)

            vm.requestClearAll()
            vm.confirmClearAll()
            assertFalse(vm.uiState.value.showClearConfirmDialog)
            assertTrue(vm.uiState.value.items.isEmpty())
            assertEquals(1, source.clearCalls)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun accountChanged_dropsPreviousUnreadStateAndReloads() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val source = FakeNotificationDataSource(
                ArrayDeque(
                    listOf(
                        ApiResult.success(listOf(reply("1"))),
                        ApiResult.success(listOf(reply("1"))),
                    ),
                ),
            )
            val vm = NotificationViewModel(
                dataSource = source,
                initialUnreadPids = setOf("1"),
                workDispatcher = Dispatchers.Unconfined,
                timeFormatter = { it.orEmpty() },
                scopeOverride = scope,
            )
            assertTrue(vm.uiState.value.items[0].isUnread)

            vm.onAccountChanged()
            assertEquals(2, source.fetchCalls)
            assertFalse(vm.uiState.value.items[0].isUnread)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun notificationTypeLabel_mapsAllKnownTypesAndFallback() {
        assertEquals("回复了你的主题", notificationTypeLabel(ApiConstants.NGA_NOTIFICATION_TYPE_TOPIC_REPLY))
        assertEquals("回复了你的回复", notificationTypeLabel(ApiConstants.NGA_NOTIFICATION_TYPE_REPLY_REPLY))
        assertEquals("评论了你的主题", notificationTypeLabel(ApiConstants.NGA_NOTIFICATION_TYPE_REPLY_COMMENT))
        assertEquals("评论了你的回复", notificationTypeLabel(ApiConstants.NGA_NOTIFICATION_TYPE_TOPIC_COMMENT))
        assertEquals("在回复中@了你", notificationTypeLabel(ApiConstants.NGA_NOTIFICATION_TYPE_REPLY_AT))
        assertEquals("在主题中@了你", notificationTypeLabel(ApiConstants.NGA_NOTIFICATION_TYPE_TOPIC_AT))
        assertEquals("回复了你的主题", notificationTypeLabel(999))
    }
}
