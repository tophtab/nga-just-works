package gov.anzong.androidnga.ui.notification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.justwen.androidnga.base.network.ApiResult
import com.justwen.androidnga.base.network.toUserMessage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.common.ApiConstants
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.entity.RecentReplyInfo
import sp.phone.util.StringUtils

data class RecentNotificationItem(
    val pidStr: String,
    val tidStr: String,
    val userId: String = "",
    val avatarUrl: String = "",
    val userName: String,
    val title: String,
    val typeText: String,
    val timeText: String,
    val isUnread: Boolean,
    val eventType: Int? = null,
    val eventTimestamp: String? = null,
)

/** NGA has no notification id. Number exact repeats from the oldest end so prepends keep old keys. */
internal fun notificationRowKeys(items: List<RecentNotificationItem>): List<String> {
    val occurrences = HashMap<String, Int>()
    return items.asReversed().map { item ->
        val id = buildString {
            fun part(value: String) { append(value.length).append(':').append(value) }
            part(item.tidStr)
            part(item.pidStr)
            part(item.userId.ifEmpty { item.userName })
            part(item.eventType?.toString() ?: item.typeText)
            part(item.eventTimestamp.orEmpty())
        }
        val ordinal = occurrences[id] ?: 0
        occurrences[id] = ordinal + 1
        "notification:$ordinal:$id"
    }.asReversed()
}

data class NotificationUiState(
    val isInitialLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val items: List<RecentNotificationItem> = emptyList(),
    val errorMessage: String? = null,
    val showClearConfirmDialog: Boolean = false,
)

sealed interface NotificationEvent {
    data class Toast(val message: String, val isError: Boolean = false) : NotificationEvent
}

fun notificationTypeLabel(type: Int): String = when (type) {
    ApiConstants.NGA_NOTIFICATION_TYPE_TOPIC_REPLY -> "回复了你的主题"
    ApiConstants.NGA_NOTIFICATION_TYPE_REPLY_REPLY -> "回复了你的回复"
    ApiConstants.NGA_NOTIFICATION_TYPE_REPLY_COMMENT -> "评论了你的主题"
    ApiConstants.NGA_NOTIFICATION_TYPE_TOPIC_COMMENT -> "评论了你的回复"
    ApiConstants.NGA_NOTIFICATION_TYPE_REPLY_AT -> "在回复中@了你"
    ApiConstants.NGA_NOTIFICATION_TYPE_TOPIC_AT -> "在主题中@了你"
    else -> "回复了你的主题"
}

class NotificationViewModel(
    private val dataSource: RecentNotificationDataSource = RecentNotificationRepository(),
    initialUnreadPids: Set<String> = emptySet(),
    private val workDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val timeFormatter: (String?) -> String = { StringUtils.timeStamp2Date1(it) },
    private val avatarUrlResolver: (String?) -> String = { uid -> UserManagerImpl.getInstance().getAvatarUrl(uid) },
    private val scopeOverride: CoroutineScope? = null,
) : ViewModel() {

    private val scope: CoroutineScope
        get() = scopeOverride ?: viewModelScope

    private val unreadPids = LinkedHashSet<String>(initialUnreadPids)

    private val _uiState = MutableStateFlow(NotificationUiState())
    val uiState: StateFlow<NotificationUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<NotificationEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<NotificationEvent> = _events.asSharedFlow()

    private var loadJob: Job? = null
    private var clearJob: Job? = null

    init {
        load(isRefresh = false)
    }

    fun load(isRefresh: Boolean = false) {
        loadJob?.cancel()
        val pendingClear = clearJob
        _uiState.update { current ->
            val hasItems = current.items.isNotEmpty()
            val retryFromError = !hasItems && current.errorMessage != null
            current.copy(
                isInitialLoading = !hasItems && (!isRefresh || retryFromError),
                isRefreshing = isRefresh && !retryFromError,
                errorMessage = if (hasItems) current.errorMessage else null,
            )
        }
        loadJob = scope.launch {
            pendingClear?.join()
            when (val result = withContext(workDispatcher) { fetchWithUnreadFollowUp() }) {
                is ApiResult.Success -> {
                    val (replies, discoveredUnread) = result.data
                    unreadPids.addAll(discoveredUnread)
                    val mapped = replies.asReversed().map { info ->
                        val uid = info.userId.orEmpty()
                        RecentNotificationItem(
                            pidStr = info.pidStr.orEmpty(),
                            tidStr = info.tidStr.orEmpty(),
                            userId = uid,
                            avatarUrl = avatarUrlResolver(uid),
                            userName = info.userName.orEmpty(),
                            title = info.title.orEmpty(),
                            typeText = notificationTypeLabel(info.type),
                            timeText = timeFormatter(info.timeStamp),
                            isUnread = info.pidStr in unreadPids,
                            eventType = info.type,
                            eventTimestamp = info.timeStamp,
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isInitialLoading = false,
                            isRefreshing = false,
                            items = mapped,
                            errorMessage = null,
                        )
                    }
                }

                is ApiResult.Failure -> {
                    val message = result.error.toUserMessage()
                    _uiState.update { current ->
                        current.copy(
                            isInitialLoading = false,
                            isRefreshing = false,
                            errorMessage = if (current.items.isEmpty()) message else null,
                        )
                    }
                    _events.tryEmit(NotificationEvent.Toast(message, isError = true))
                }
            }
        }
    }

    /**
     * NGA's `noti&__act=get_all` returns only unread rows on the first call when `unread > 0`
     * (and marks them read on the server). Record their pids and perform at most one follow-up
     * fetch to retrieve the full recent list.
     */
    private suspend fun fetchWithUnreadFollowUp(): ApiResult<Pair<List<RecentReplyInfo>, Set<String>>> {
        val firstList = when (val first = dataSource.fetchRecentReplies()) {
            is ApiResult.Success -> first.data
            is ApiResult.Failure -> return first
        }
        if (firstList.isNotEmpty() && firstList[0].isUnread) {
            val discoveredUnread = firstList.mapNotNullTo(LinkedHashSet()) { it.pidStr }
            val second = dataSource.fetchRecentReplies()
            val finalList = (second as? ApiResult.Success)?.data ?: firstList
            return ApiResult.success(finalList to discoveredUnread)
        }
        return ApiResult.success(firstList to emptySet())
    }

    fun requestClearAll() {
        _uiState.update { it.copy(showClearConfirmDialog = true) }
    }

    fun dismissClearAll() {
        _uiState.update { it.copy(showClearConfirmDialog = false) }
    }

    fun confirmClearAll() {
        loadJob?.cancel()
        val previousItems = _uiState.value.items
        val previousUnread = LinkedHashSet(unreadPids)
        unreadPids.clear()
        _uiState.update {
            it.copy(
                showClearConfirmDialog = false,
                isInitialLoading = false,
                isRefreshing = false,
                items = emptyList(),
                errorMessage = null,
            )
        }
        clearJob?.cancel()
        clearJob = scope.launch {
            val result = withContext(workDispatcher) { dataSource.clearAllNotifications() }
            if (result is ApiResult.Failure) {
                unreadPids.addAll(previousUnread)
                _uiState.update { current ->
                    if (current.items.isEmpty()) current.copy(items = previousItems) else current
                }
                _events.tryEmit(NotificationEvent.Toast(result.error.toUserMessage("清空失败"), isError = true))
            }
        }
    }

    fun onAccountChanged() {
        clearJob?.cancel()
        unreadPids.clear()
        _uiState.update {
            it.copy(
                items = emptyList(),
                errorMessage = null,
                showClearConfirmDialog = false,
            )
        }
        load(isRefresh = false)
    }

    companion object {
        const val EMPTY_MESSAGE = "没有最近被喷内容"
    }
}
