package gov.anzong.androidnga.ui.notification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.justwen.androidnga.base.network.ApiError
import com.justwen.androidnga.base.network.ApiResult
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
import sp.phone.mvp.model.entity.RecentReplyInfo
import sp.phone.util.StringUtils

data class RecentNotificationItem(
    val pidStr: String,
    val tidStr: String,
    val userId: String,
    val userName: String,
    val title: String,
    val typeText: String,
    val timeText: String,
    val isUnread: Boolean,
)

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
    private var loadGeneration: Long = 0L

    init {
        load(isRefresh = false)
    }

    fun load(isRefresh: Boolean = false) {
        loadJob?.cancel()
        val generation = ++loadGeneration
        _uiState.update { current ->
            val hasItems = current.items.isNotEmpty()
            current.copy(
                isInitialLoading = !isRefresh && !hasItems,
                isRefreshing = isRefresh || hasItems,
                errorMessage = if (hasItems) current.errorMessage else null,
            )
        }
        loadJob = scope.launch {
            val result = withContext(workDispatcher) {
                fetchWithUnreadFollowUp()
            }
            if (generation != loadGeneration) return@launch
            when (result) {
                is ApiResult.Success -> {
                    val (replies, discoveredUnread) = result.data
                    unreadPids.addAll(discoveredUnread)
                    val mapped = replies.asReversed().map { info ->
                        RecentNotificationItem(
                            pidStr = info.pidStr.orEmpty(),
                            tidStr = info.tidStr.orEmpty(),
                            userId = info.userId.orEmpty(),
                            userName = info.userName.orEmpty(),
                            title = info.title.orEmpty(),
                            typeText = notificationTypeLabel(info.type),
                            timeText = timeFormatter(info.timeStamp),
                            isUnread = info.pidStr in unreadPids,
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
                    if (mapped.isEmpty()) {
                        _events.tryEmit(NotificationEvent.Toast(EMPTY_MESSAGE))
                    }
                }

                is ApiResult.Failure -> {
                    val message = formatError(result.error)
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
        val first = dataSource.fetchRecentReplies()
        if (first !is ApiResult.Success) return ApiResult.Failure((first as ApiResult.Failure).error)
        val firstList = first.data
        if (firstList.isNotEmpty() && firstList[0].isUnread) {
            val discoveredUnread = firstList.mapNotNullTo(LinkedHashSet()) { it.pidStr }
            val second = dataSource.fetchRecentReplies()
            return when (second) {
                is ApiResult.Success -> ApiResult.success(second.data to discoveredUnread)
                is ApiResult.Failure -> ApiResult.success(firstList to discoveredUnread)
            }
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
        loadGeneration++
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
        scope.launch {
            withContext(workDispatcher) {
                dataSource.clearAllNotifications()
            }
        }
    }

    fun onAccountChanged() {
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

    private fun formatError(error: ApiError): String = when (error) {
        is ApiError.Business -> error.message.ifBlank { DEFAULT_ERROR_MESSAGE }
        is ApiError.Timeout -> "请求超时，请稍后重试"
        is ApiError.NetworkUnavailable -> "网络连接失败，请检查网络"
        is ApiError.HttpStatus -> "请求失败 (${error.code})"
        is ApiError.JsonParse -> "数据解析失败"
        is ApiError.Unexpected -> error.cause.message?.takeIf { it.isNotBlank() } ?: DEFAULT_ERROR_MESSAGE
    }

    class Factory(
        private val initialUnreadPids: Set<String>,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(NotificationViewModel::class.java)) {
                "Unsupported ViewModel class: ${modelClass.name}"
            }
            return NotificationViewModel(initialUnreadPids = initialUnreadPids) as T
        }
    }

    companion object {
        const val EMPTY_MESSAGE = "没有最近被喷内容"
        private const val DEFAULT_ERROR_MESSAGE = "加载失败"
    }
}
