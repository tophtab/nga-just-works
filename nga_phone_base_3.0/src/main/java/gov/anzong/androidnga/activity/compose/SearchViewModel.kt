package gov.anzong.androidnga.activity.compose

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.justwen.androidnga.base.router.AppRouter
import gov.anzong.androidnga.arouter.ARouterConstants
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import sp.phone.param.ParamKey
import sp.phone.task.SearchBoardTask

class SearchViewModel(private val saved: SavedStateHandle) : ViewModel() {

    companion object {
        const val SEARCH_MODE_USER: Int = 0
        const val SEARCH_MODE_TOPIC: Int = 1
        const val SEARCH_MODE_BOARD: Int = 2

        const val SEARCH_MODE_USER_NAME: String = "username"
        const val SEARCH_MODE_USER_ID: String = "uid"

        const val SEARCH_MODE_TOPIC_CURRENT: String = "current"
        const val SEARCH_MODE_TOPIC_ALL: String = "all"

    }

    val searchData: List<Pair<String, Int>> = listOf(
        Pair("搜主题", SEARCH_MODE_TOPIC),
        Pair("搜板块", SEARCH_MODE_BOARD),
        Pair("搜用户", SEARCH_MODE_USER),
    )

    val searchUserData: List<Pair<String, String>> = listOf(
        Pair("用户名", SEARCH_MODE_USER_NAME),
        Pair("用户ID", SEARCH_MODE_USER_ID),
    )

    private val fid = saved.get<Int>(ParamKey.KEY_FID) ?: 0
    val searchTopicData = buildList {
        if (fid != 0) add("当前板块" to SEARCH_MODE_TOPIC_CURRENT)
        add("全站" to SEARCH_MODE_TOPIC_ALL)
    }

    data class SearchState(
        val text: String,
        val mode: Int,
        val topicMode: String,
        val userMode: String,
        val withContent: Boolean,
    )

    private val draft = MutableStateFlow(SearchState(
        text = saved.get<String>("search.text").orEmpty(),
        mode = saved.get<Int>("search.mode")?.takeIf { mode -> searchData.any { it.second == mode } }
            ?: SEARCH_MODE_TOPIC,
        topicMode = searchTopicData.firstOrNull { it.second == saved.get<String>("search.scope") }?.second
            ?: searchTopicData.first().second,
        userMode = searchUserData.firstOrNull { it.second == saved.get<String>("search.user") }?.second
            ?: SEARCH_MODE_USER_NAME,
        withContent = saved.get<Boolean>("search.content") ?: false,
    ))
    private val current get() = draft.value
    val state: StateFlow<SearchState> = draft.asStateFlow()
    private val searchModel = SearchModel()
    // Neighbouring pages can be visible together during a swipe.
    private val histories = searchData.associate { (_, mode) ->
        mode to MutableStateFlow(searchModel.getSearchHistory(mode))
    }
    internal fun historyFor(mode: Int): StateFlow<List<String>> = histories.getValue(mode)

    enum class BoardStatus(val label: String) {
        IDLE(""), LOADING("正在搜索板块…"), EMPTY("未找到相关板块"), FAILURE("板块搜索失败")
    }
    private val status = MutableStateFlow(BoardStatus.IDLE)
    val boardStatus: StateFlow<BoardStatus> = status.asStateFlow()
    private var boardRequest: Job? = null
    private var generation = 0L

    fun edit(text: String) {
        if (text == current.text) return
        cancelBoardSearch()
        saved["search.text"] = text
        draft.value = current.copy(text = text)
    }

    fun selectMode(mode: Int) {
        if (mode == current.mode || searchData.none { it.second == mode }) return
        cancelBoardSearch()
        saved["search.mode"] = mode
        draft.value = current.copy(mode = mode)
    }

    fun selectTopicMode(scope: String) {
        if (searchTopicData.none { it.second == scope }) return
        saved["search.scope"] = scope
        draft.value = current.copy(topicMode = scope)
    }

    fun selectUserMode(mode: String) {
        if (searchUserData.none { it.second == mode }) return
        saved["search.user"] = mode
        draft.value = current.copy(userMode = mode)
    }

    fun includeContent(include: Boolean) {
        saved["search.content"] = include
        draft.value = current.copy(withContent = include)
    }

    fun query(text: String) {
        edit(text)
        if (text.isBlank() || status.value == BoardStatus.LOADING) return
        val options = current
        searchModel.putHistory(options.mode, text)?.let { histories.getValue(options.mode).value = it }
        when (options.mode) {
            SEARCH_MODE_USER -> AppRouter
                .build(ARouterConstants.ACTIVITY_PROFILE)
                .withString("mode", options.userMode)
                .withString(options.userMode, text)
                .navigation()
            SEARCH_MODE_TOPIC -> {
                val route = AppRouter.build(ARouterConstants.ACTIVITY_TOPIC_LIST)
                    .withInt("content", if (options.withContent) 1 else 0)
                    .withString("key", text)
                if (options.topicMode == SEARCH_MODE_TOPIC_CURRENT && fid != 0) {
                    route.withInt(ParamKey.KEY_FID, fid)
                }
                route.navigation()
            }
            SEARCH_MODE_BOARD -> queryBoard(text)
        }
    }

    private fun queryBoard(text: String) {
        val ticket = ++generation
        status.value = BoardStatus.LOADING
        boardRequest = viewModelScope.launch {
            val result = SearchBoardTask.search(text)
            if (ticket != generation) return@launch
            generation++
            boardRequest = null
            when (result.status) {
                SearchBoardTask.Status.EMPTY -> status.value = BoardStatus.EMPTY
                SearchBoardTask.Status.FAILURE -> status.value = BoardStatus.FAILURE
                SearchBoardTask.Status.FOUND -> {
                    status.value = BoardStatus.IDLE
                    val board = result.board ?: return@launch
                    AppRouter.build(ARouterConstants.ACTIVITY_TOPIC_LIST)
                        .withInt(ParamKey.KEY_FID, board.fid)
                        .withString(ParamKey.BOARD_HEAD, board.head)
                        .withString(ParamKey.KEY_TITLE, board.name)
                        .navigation()
                }
            }
        }
    }

    fun retryBoard() {
        if (current.mode == SEARCH_MODE_BOARD && status.value == BoardStatus.FAILURE) {
            queryBoard(current.text)
        }
    }

    fun cancelBoardSearch() {
        generation++
        boardRequest?.cancel()
        boardRequest = null
        if (status.value != BoardStatus.IDLE) status.value = BoardStatus.IDLE
    }

    override fun onCleared() {
        cancelBoardSearch()
        super.onCleared()
    }

    fun deleteHistory(mode: Int, key: String) {
        searchModel.deleteHistory(mode, key)?.let { histories.getValue(mode).value = it }
    }

    fun clearHistory(mode: Int) {
        histories.getValue(mode).value = searchModel.clearHistory(mode)
    }
}
