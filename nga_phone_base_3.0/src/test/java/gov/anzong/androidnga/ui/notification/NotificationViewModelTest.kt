package gov.anzong.androidnga.ui.notification

import com.justwen.androidnga.base.network.ApiResult
import kotlinx.coroutines.CompletableDeferred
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

    private class FakeSource(
        vararg initial: ApiResult<List<RecentReplyInfo>>,
        var clearResult: ApiResult<Unit> = ApiResult.success(Unit),
        var fetchGate: CompletableDeferred<Unit>? = null,
    ) : RecentNotificationDataSource {
        private val responses = ArrayDeque(initial.toList())
        var fetchCalls = 0
        var clearCalls = 0

        override suspend fun fetchRecentReplies(): ApiResult<List<RecentReplyInfo>> {
            fetchCalls++
            fetchGate?.await()
            return if (responses.isEmpty()) ApiResult.success(emptyList()) else responses.removeFirst()
        }

        override suspend fun clearAllNotifications(): ApiResult<Unit> {
            clearCalls++
            return clearResult
        }
    }

    private fun reply(pid: String, unread: Boolean = false, uid: String = "uid-$pid") =
        RecentReplyInfo(ApiConstants.NGA_NOTIFICATION_TYPE_TOPIC_REPLY, "User$pid", "Topic $pid", pid, "100").apply {
            timeStamp = "1700000000"
            isUnread = unread
            userId = uid
        }

    private fun withVm(
        source: RecentNotificationDataSource,
        initialUnreadPids: Set<String> = emptySet(),
        avatarUrlResolver: (String?) -> String = { uid -> if (uid.isNullOrBlank()) "" else "https://img.test/$uid.png" },
        block: (NotificationViewModel, CoroutineScope) -> Unit,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = NotificationViewModel(
                dataSource = source,
                initialUnreadPids = initialUnreadPids,
                workDispatcher = Dispatchers.Unconfined,
                timeFormatter = { "T:$it" },
                avatarUrlResolver = avatarUrlResolver,
                scopeOverride = scope,
            )
            block(vm, scope)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun initialLoad_reversesOrderAndHighlightsInitialUnreadPids() {
        val source = FakeSource(ApiResult.success(listOf(reply("1"), reply("2"))))
        withVm(source, initialUnreadPids = setOf("2")) { vm, _ ->
            val state = vm.uiState.value
            assertFalse(state.isInitialLoading)
            assertEquals(listOf("2", "1"), state.items.map { it.pidStr })
            assertEquals(listOf(true, false), state.items.map { it.isUnread })
            assertEquals(listOf("uid-2", "uid-1"), state.items.map { it.userId })
            assertEquals(listOf("https://img.test/uid-2.png", "https://img.test/uid-1.png"), state.items.map { it.avatarUrl })
            assertEquals("T:1700000000", state.items[0].timeText)
        }
    }

    @Test
    fun samePostEventsStayDistinctEvenWhenTheirDisplayTimesCoincide() {
        val newer = reply("1").apply { timeStamp = "1700000001" }
        withVm(FakeSource(ApiResult.success(listOf(reply("1"), newer)))) { vm, _ ->
            val items = vm.uiState.value.items.map { it.copy(timeText = "刚刚") }
            val keys = notificationRowKeys(items)
            assertEquals(2, keys.distinct().size)
            assertEquals(keys.reversed(), notificationRowKeys(items.reversed()))
            val updated = items.map { it.copy(timeText = "1分钟前", isUnread = true, userName = "新昵称") }
            val prepended = notificationRowKeys(listOf(items.first()) + updated)
            assertEquals(3, prepended.distinct().size)
            assertEquals(keys, prepended.drop(1))
        }
    }

    @Test
    fun unreadFirstResponse_performsAtMostOneFollowUpAndMarksUnreadRows() {
        val source = FakeSource(
            ApiResult.success(listOf(reply("2", unread = true))),
            ApiResult.success(listOf(reply("1"), reply("2"))),
        )
        withVm(source) { vm, _ ->
            assertEquals(2, source.fetchCalls)
            assertEquals(listOf("2", "1"), vm.uiState.value.items.map { it.pidStr })
            assertEquals(listOf(true, false), vm.uiState.value.items.map { it.isUnread })
        }

        // Still-unread follow-up does not loop, and failed follow-up falls back to first batch.
        val fallbackSource = FakeSource(
            ApiResult.success(listOf(reply("9", unread = true))),
            ApiResult.failure(IOException("timeout")),
        )
        withVm(fallbackSource) { vm, _ ->
            assertEquals(2, fallbackSource.fetchCalls)
            assertEquals(listOf("9"), vm.uiState.value.items.map { it.pidStr })
            assertTrue(vm.uiState.value.items[0].isUnread)
        }
    }

    @Test
    fun emptyLoadAndRefresh_showOnlyInlineMessage() {
        val first = CompletableDeferred<Unit>()
        withVm(FakeSource(fetchGate = first)) { vm, scope ->
            val events = mutableListOf<NotificationEvent>()
            val collector = scope.launch { vm.events.collect(events::add) }
            first.complete(Unit)
            vm.load(isRefresh = true)
            collector.cancel()

            assertFalse(vm.uiState.value.isInitialLoading || vm.uiState.value.isRefreshing)
            assertTrue(vm.uiState.value.items.isEmpty())
            assertNull(vm.uiState.value.errorMessage)
            assertEquals(emptyList<NotificationEvent>(), events)
        }
    }

    @Test
    fun errorResponse_showsLoadingWhileRetryingFromEmptyAndRecovers() {
        val gate = CompletableDeferred(Unit)
        val source = FakeSource(
            ApiResult.failure(IOException("no route")),
            ApiResult.success(listOf(reply("7"))),
            fetchGate = gate,
        )
        withVm(source) { vm, _ ->
            assertEquals("网络连接失败，请检查网络", vm.uiState.value.errorMessage)
            val retryGate = CompletableDeferred<Unit>()
            source.fetchGate = retryGate

            vm.load(isRefresh = true)
            assertTrue(vm.uiState.value.isInitialLoading)
            assertFalse(vm.uiState.value.isRefreshing)

            retryGate.complete(Unit)
            assertNull(vm.uiState.value.errorMessage)
            assertEquals(listOf("7"), vm.uiState.value.items.map { it.pidStr })
        }
    }

    @Test
    fun clearAll_clearsOnSuccessAndRestoresWithErrorToastOnFailure() {
        val okSource = FakeSource(ApiResult.success(listOf(reply("5"))))
        withVm(okSource) { vm, _ ->
            vm.requestClearAll()
            vm.dismissClearAll()
            assertEquals(1, vm.uiState.value.items.size)
            assertEquals(0, okSource.clearCalls)

            vm.requestClearAll()
            vm.confirmClearAll()
            assertTrue(vm.uiState.value.items.isEmpty())
            assertEquals(1, okSource.clearCalls)
        }

        val failSource = FakeSource(
            ApiResult.success(listOf(reply("5"))),
            clearResult = ApiResult.failure(IOException("offline")),
        )
        withVm(failSource) { vm, scope ->
            val events = mutableListOf<NotificationEvent>()
            val collector = scope.launch { vm.events.collect(events::add) }
            vm.confirmClearAll()
            collector.cancel()

            assertEquals(listOf("5"), vm.uiState.value.items.map { it.pidStr })
            assertTrue(events.any { it is NotificationEvent.Toast && it.isError })
        }
    }

    @Test
    fun accountChanged_dropsPreviousUnreadStateAndReloads() {
        val source = FakeSource(ApiResult.success(listOf(reply("1"))), ApiResult.success(listOf(reply("1"))))
        withVm(source, initialUnreadPids = setOf("1")) { vm, _ ->
            assertTrue(vm.uiState.value.items[0].isUnread)
            vm.onAccountChanged()
            assertEquals(2, source.fetchCalls)
            assertFalse(vm.uiState.value.items[0].isUnread)
        }
    }
}
