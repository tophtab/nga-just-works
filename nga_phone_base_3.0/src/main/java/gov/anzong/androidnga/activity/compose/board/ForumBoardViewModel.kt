package gov.anzong.androidnga.activity.compose.board

import android.app.Activity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import gov.anzong.androidnga.R
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.base.util.ThreadUtils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.core.board.data.BoardEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import sp.phone.param.ParamKey
import sp.phone.util.ARouterUtils
import java.util.concurrent.atomic.AtomicBoolean

object ForumBoardViewModel : ViewModel() {

    val boardLiveData: MutableStateFlow<List<BoardEntity>> = MutableStateFlow(emptyList())

    val bookmarkSizeLiveData: MutableStateFlow<Int> = MutableStateFlow(0)

    val bookmarkBoardsLiveData: MutableStateFlow<List<BoardEntity>> = MutableStateFlow(emptyList())

    internal val bookmarkGroups = MutableStateFlow(BookmarkGroups())

    private val modelLock = Any()

    @Volatile
    private var loadedModel: ForumBoardModel? = null

    private val preloadStarted = AtomicBoolean(false)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val persistenceDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

    private val forumBoardModel: ForumBoardModel
        get() = ensureModelLoaded()

    const val BOARD_REMOTE_REQUEST_TIME_KEY = "board_remote_request_time"

    var boardContentRevision by mutableIntStateOf(0)
        private set

    private val refreshGate = BoardRefreshGate(
        readLastAttempt = { PreferenceUtils.getData(BOARD_REMOTE_REQUEST_TIME_KEY, 0L) },
        writeLastAttempt = { PreferenceUtils.putData(BOARD_REMOTE_REQUEST_TIME_KEY, it) },
    )

    init {
        preloadAsync()
    }

    fun preloadAsync() {
        if (!preloadStarted.compareAndSet(false, true)) return
        ThreadUtils.postOnSubThread {
            ensureModelLoaded()
        }
    }

    private fun ensureModelLoaded(): ForumBoardModel {
        loadedModel?.let { return it }
        // Build the model (including disk and preference reads) outside modelLock
        // so cold-start I/O never stalls concurrent callers on the publication lock.
        val candidate = ForumBoardModel()
        val (model, created) = synchronized(modelLock) {
            loadedModel?.let { return@synchronized it to false }
            bookmarkGroups.value = candidate.groupSnapshot()
            bookmarkSizeLiveData.value = candidate.bookmarkSnapshot().size
            bookmarkBoardsLiveData.value = candidate.bookmarkSnapshot()
            loadedModel = candidate
            boardLiveData.value = candidate.loadBoardData()
            candidate to true
        }
        if (created && model.needsCachedIconPrefix()) {
            viewModelScope.launch {
                val prefix = withContext(Dispatchers.IO) {
                    ForumBoardRepository.loadRemoteBoardList(ContextUtils.getContext())?.forum_icon_pre
                }
                model.applyCachedIconPrefix(prefix)
            }
        }
        return model
    }

    internal fun installModelForTesting(model: ForumBoardModel?): ForumBoardModel? {
        awaitPendingPersistence()
        return synchronized(modelLock) {
            val previous = loadedModel
            loadedModel = model
            if (model != null) {
                bookmarkGroups.value = model.groupSnapshot()
                bookmarkSizeLiveData.value = model.bookmarkSnapshot().size
                bookmarkBoardsLiveData.value = model.bookmarkSnapshot()
                boardLiveData.value = model.loadBoardData()
            }
            previous
        }
    }

    internal fun awaitPendingPersistence() {
        val done = CompletableDeferred<Unit>()
        viewModelScope.launch(persistenceDispatcher) {
            done.complete(Unit)
        }
        runBlocking { done.await() }
    }

    fun getBoardData(index: Int = 0): BoardEntity {
        return boardLiveData.value[index]
    }

    fun addBookmarkBoard(name: String, fid: Int, stid: Int, head: String? = null) {
        val model = forumBoardModel
        val result = model.beginAddBookmarkBoard(name, fid, stid, head)
        bookmarkSizeLiveData.value = result.size
        publishBookmarkBoards(model)
        result.mutation?.let { enqueueBookmarkPersist(model, it) }
    }

    internal fun editGroups(expected: BookmarkGroups, updated: BookmarkGroups): Boolean {
        val model = forumBoardModel
        val mutation = model.beginUpdateGroups(expected, updated) ?: return false
        publishBookmarkBoards(model)
        enqueueBookmarkPersist(model, mutation)
        return true
    }

    internal fun putInGroup(name: String, fid: Int, stid: Int, head: String?, groupId: String): Boolean {
        val model = forumBoardModel
        val groups = model.groupSnapshot()
        if (groups.items.none { it.id == groupId }) return false
        val key = "${fid}_$stid"
        if (model.isBookmarkBoard(fid, stid)) {
            return groups.groupOf(key) == groupId || editGroups(groups, groups.assign(key, groupId))
        }
        val result = model.beginAddBookmarkBoard(name, fid, stid, head, groupId)
        bookmarkSizeLiveData.value = result.size
        publishBookmarkBoards(model)
        result.mutation?.let { enqueueBookmarkPersist(model, it) }
        return model.isBookmarkBoard(fid, stid) && bookmarkGroups.value.groupOf(key) == groupId
    }

    fun isBookmarkBoard(fid: Int, stid: Int): Boolean {
        return forumBoardModel.isBookmarkBoard(fid, stid)
    }

    fun getBoardName(fid: Int, stid: Int): String {
        return forumBoardModel.getBoardName(fid, stid)
    }

    fun findBoard(fid: Int, stid: Int = 0): BoardEntity? {
        return forumBoardModel.findBoard(fid, stid)
    }

    fun addBookmarkBoard(name: String, fid: String, stid: String) {
        try {
            if (name.isEmpty()) {
                addBookmarkBoard(name, fid.toInt(), stid.toInt())
            }
        } catch (e: NumberFormatException) {
            ToastUtils.show("请输入正确的版面名称、ID或者合集ID")
        }
    }

    fun removeBookmarkBoard(fid: Int, stid: Int) {
        val model = forumBoardModel
        val result = model.beginRemoveBookmarkBoard(fid, stid)
        bookmarkSizeLiveData.value = result.size
        publishBookmarkBoards(model)
        result.mutation?.let { enqueueBookmarkPersist(model, it) }
    }

    fun removeAllBookmarkBoard(): Boolean {
        val model = forumBoardModel
        val result = model.beginRemoveAllBookmarkBoard()
        val remaining = result.remaining ?: return false
        bookmarkSizeLiveData.value = remaining
        publishBookmarkBoards(model)
        result.mutation?.let { enqueueBookmarkPersist(model, it) }
        return remaining == 0
    }

    fun beginBookmarkReorder(): List<BoardEntity> {
        return forumBoardModel.bookmarkSnapshot()
    }

    fun moveBookmark(from: Int, to: Int, groupId: String? = null): Boolean {
        val model = forumBoardModel
        val moved = model.moveBookmark(from, to, groupId)
        if (moved) {
            publishBookmarkBoards(model)
        }
        return moved
    }

    fun cancelBookmarkReorder(snapshot: List<BoardEntity>, candidate: List<BoardEntity>) {
        val model = forumBoardModel
        if (model.restoreBookmarkOrderIfCurrent(candidate, snapshot)) {
            publishBookmarkBoards(model)
        }
    }

    internal fun transferBookmark(
        groups: BookmarkGroups,
        snapshot: List<BoardEntity>,
        candidate: List<BoardEntity>,
        key: String,
        target: BookmarkDrop,
    ) {
        val model = forumBoardModel
        val mutation = model.beginTransferBookmark(groups, snapshot, candidate, key, target)
        if (mutation != null) {
            publishBookmarkBoards(model)
            enqueueBookmarkPersist(model, mutation)
        } else {
            cancelBookmarkReorder(snapshot, candidate)
            ToastUtils.error(R.string.bookmark_group_save_failed)
        }
    }

    fun commitBookmarkReorder(snapshot: List<BoardEntity>) {
        // Capture the versioned candidate before switching threads. The model will
        // skip this write if another mutation has already superseded it.
        val model = forumBoardModel
        val candidate = model.bookmarkStateSnapshot()
        val previous = BookmarkStateSnapshot(0L, snapshot.toList(), candidate.groups)
        viewModelScope.launch(persistenceDispatcher) {
            val result = model.persistBookmarkSnapshot(candidate)
            if (result == BookmarkPersistResult.FAILED) {
                // Do not roll back a newer user action that happened while
                // the disk write was in flight.
                val restored = model.restoreBookmarkSnapshotIfCurrent(candidate.version, previous)
                viewModelScope.launch(Dispatchers.Main) {
                    if (restored) {
                        publishBookmarkState(model)
                    }
                    ToastUtils.error(
                        if (restored) {
                            "收藏排序保存失败，已恢复原顺序"
                        } else {
                            "收藏排序保存失败，较新的操作未被覆盖"
                        }
                    )
                }
            }
        }
    }

    fun beginHomeBoardReorder(): List<String> {
        return forumBoardModel.homeBoardOrderSnapshot()
    }

    fun moveHomeBoard(from: Int, to: Int): Boolean {
        val model = forumBoardModel
        val moved = model.moveHomeBoard(from, to)
        if (moved) {
            publishBoardData(model)
        }
        return moved
    }

    fun cancelHomeBoardReorder(snapshot: List<String>) {
        val model = forumBoardModel
        model.restoreHomeBoardOrder(snapshot)
        publishBoardData(model)
    }

    fun commitHomeBoardReorder(snapshot: List<String>) {
        val model = forumBoardModel
        val candidate = model.homeBoardOrderStateSnapshot()
        val previous = snapshot.toList()
        viewModelScope.launch(persistenceDispatcher) {
            val result = model.persistHomeBoardOrderSnapshot(candidate)
            if (result == HomeBoardOrderPersistResult.FAILED) {
                val restored = model.restoreHomeBoardOrderSnapshotIfCurrent(
                    candidate.version,
                    previous,
                )
                viewModelScope.launch(Dispatchers.Main) {
                    if (restored) {
                        publishBoardData(model)
                    }
                    ToastUtils.error(
                        if (restored) {
                            "首页栏次排序保存失败，已恢复原顺序"
                        } else {
                            "首页栏次排序保存失败，较新的操作未被覆盖"
                        }
                    )
                }
            }
        }
    }

    private fun enqueueBookmarkPersist(model: ForumBoardModel, mutation: BookmarkMutation) {
        viewModelScope.launch(persistenceDispatcher) {
            val result = model.persistBookmarkSnapshot(mutation.next)
            if (result == BookmarkPersistResult.FAILED) {
                val restored = model.restoreBookmarkSnapshotIfCurrent(
                    mutation.next.version,
                    mutation.previous,
                )
                viewModelScope.launch(Dispatchers.Main) {
                    if (restored) {
                        publishBookmarkState(model)
                    }
                    ToastUtils.error(R.string.bookmark_group_save_failed)
                }
            }
        }
    }

    /**
     * Reload the shared global bookmark list after an external data change.
     * Queued on the serialized persistence dispatcher so it executes after
     * any in-flight save and cannot clobber pending writes.
     */
    fun refreshBookmarkBoards() {
        val model = forumBoardModel
        val done = CompletableDeferred<Unit>()
        viewModelScope.launch(persistenceDispatcher) {
            try {
                model.reloadBookmarkBoard()
            } finally {
                done.complete(Unit)
            }
        }
        runBlocking { done.await() }
        publishBookmarkState(model)
    }

    /** Alias kept concise for callers that only need to refresh the bookmarks. */
    fun refreshBookmarks() {
        refreshBookmarkBoards()
    }

    private fun publishBookmarkState(model: ForumBoardModel = forumBoardModel) {
        val snapshot = model.bookmarkStateSnapshot()
        bookmarkSizeLiveData.value = snapshot.boards.size
        bookmarkGroups.value = snapshot.groups
        bookmarkBoardsLiveData.value = snapshot.boards
    }

    private fun publishBookmarkBoards(model: ForumBoardModel = forumBoardModel) {
        bookmarkGroups.value = model.groupSnapshot()
        bookmarkBoardsLiveData.value = model.bookmarkSnapshot()
    }

    private fun publishBoardData(model: ForumBoardModel = forumBoardModel) {
        boardLiveData.value = model.loadBoardData()
    }

    fun showTopicList(board: BoardEntity, sourceActivity: Activity) {
        val fid = board.fid
        val stid = board.stid
        ARouterUtils.build(ARouterConstants.ACTIVITY_TOPIC_LIST)
            .withInt(ParamKey.KEY_FID, fid)
            .withInt(ParamKey.KEY_STID, stid)
            .withString(ParamKey.BOARD_HEAD, board.head)
            .withString(ParamKey.KEY_TITLE, board.name)
            // The source Activity lets embedding prepare the first split before target creation.
            .navigation(sourceActivity)
        // todo 先临时放在这里，后面再统一定时处理
        requestRemoteBoardList()
    }

    private fun requestRemoteBoardList() {
        viewModelScope.launch(Dispatchers.Main.immediate) {
            refreshGate.refresh(
                request = {
                    withContext(Dispatchers.IO) {
                        ForumBoardRepository.requestRemoteBoardList(ContextUtils.getContext())
                    }
                },
                apply = { response ->
                    if (forumBoardModel.applyRemoteBoardList(response)) {
                        boardContentRevision++
                    }
                },
            )
        }
    }
}
