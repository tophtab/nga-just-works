package gov.anzong.androidnga.activity.compose.board

import gov.anzong.androidnga.activity.compose.board.data.ForumsListBean
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.base.utils.ThreadProvider
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.common.util.NLog
import gov.anzong.androidnga.core.board.data.BoardEntity
import java.io.File

internal fun bookmarkStableKey(board: BoardEntity): String = "${board.fid}_${board.stid}"

internal object BookmarkOrder {

    fun move(items: MutableList<BoardEntity>, from: Int, to: Int): Boolean {
        if (from !in items.indices || to !in items.indices || from == to) {
            return false
        }
        val moved = items.removeAt(from)
        items.add(to, moved)
        return true
    }

    fun hasSameOrder(first: List<BoardEntity>, second: List<BoardEntity>): Boolean {
        return first.size == second.size && first.indices.all { index ->
            bookmarkStableKey(first[index]) == bookmarkStableKey(second[index])
        }
    }

    fun restoreIfCurrent(
        items: MutableList<BoardEntity>,
        expectedCurrent: List<BoardEntity>,
        snapshot: List<BoardEntity>,
    ): Boolean {
        if (!hasSameOrder(items, expectedCurrent)) {
            return false
        }
        items.clear()
        items.addAll(snapshot)
        return true
    }

}

internal enum class BookmarkPersistResult {
    SAVED,
    SUPERSEDED,
    FAILED,
}

internal enum class HomeBoardOrderPersistResult {
    SAVED,
    SUPERSEDED,
    FAILED,
}

class ForumBoardModel {

    private companion object {
        const val TAG = "ForumBoardModel"

        fun logError(message: String) {
            try {
                NLog.e(TAG, message)
            } catch (_: Throwable) {
                // Persistence semantics must not depend on the logger being
                // available (notably in local JVM tests).
            }
        }
    }

    private val boardList: MutableList<BoardEntity> = mutableListOf()

    private val boardMap: HashMap<String, BoardEntity> = HashMap()

    private val localBoardList: MutableList<BoardEntity>

    private val icons = BoardIconState {
        PreferenceUtils.getData(PreferenceKey.BOARD_ICON_URL, "")
    }

    val bookmarkBoard = BoardEntity().apply {
        id = "bookmark"
        name = "收藏板块"
        type = BoardEntity.BoardType.BOOKMARK
        children = mutableListOf()
    }
    private var groups = BookmarkGroups()
    private var bookmarksWritable = false

    init {
        val context = ContextUtils.getContext()
        loadBookmarks()
        localBoardList = ForumBoardRepository.loadLocalBoardList(context)
        boardList.add(bookmarkBoard)
        val localBoardsById = localBoardList.associateBy { it.id }
        HomeBoardOrderStore.load(defaultHomeBoardIds()).forEach { id ->
            localBoardsById[id]?.let(boardList::add)
        }
        boardList.forEach {
            initBoardMap(it, null)
        }
        icons.hydrate(localBoardList)
    }

    private fun initBoardMap(boardEntity: BoardEntity, parent: BoardEntity? = null) {
        with(boardEntity) {
            parentId = parent?.id
            id = generateBoardId(fid, stid, parentId) ?: id
        }
        boardMap[boardEntity.id] = boardEntity
        boardEntity.children?.let {
            it.forEach { data ->
                initBoardMap(data, boardEntity)
            }
        }
    }

    // Called during construction or under the model lock. Never publish a failed read
    // as an empty collection, or allow a later edit to turn it into an authoritative file.
    private fun loadBookmarks() {
        bookmarksWritable = false
        val directory = ContextUtils.getContext().filesDir
        val loaded = ForumBoardRepository.readBookmarkData(directory)
        val legacy = PreferenceUtils.getDefaultPreferences().contains(PreferenceKey.BOOKMARK_BOARD)
        val boards = when (loaded.source) {
            BookmarkSource.UNREADABLE -> return
            BookmarkSource.READABLE -> loaded.boards
            BookmarkSource.MISSING -> if (legacy) migrateBookmarks(directory) ?: return else emptyList()
        }
        groups = loaded.groups
        restoreBookmarkOrder(boards)
        bookmarksWritable = true
        if (legacy) PreferenceUtils.edit().remove(PreferenceKey.BOOKMARK_BOARD).apply()
    }

    private fun migrateBookmarks(directory: File): List<BoardEntity>? {
        return try {
            val raw = PreferenceUtils.getData(PreferenceKey.BOOKMARK_BOARD, "")
            val boards = ForumBoardRepository.decodeBookmarkBoards(raw, allowGroups = false)
            // Even [] must be durable before the old preference can be retired. Compare
            // all persisted fields, not BoardEntity.equals (which only compares id).
            ForumBoardRepository.writeBookmarkBoard(directory, boards)
            val saved = ForumBoardRepository.readBookmarkData(directory)
            check(saved.source == BookmarkSource.READABLE)
            check(ForumBoardRepository.encodeBookmarkBoards(saved.boards) ==
                ForumBoardRepository.encodeBookmarkBoards(boards))
            saved.boards
        } catch (error: Exception) {
            logError("Unable to migrate legacy bookmark boards: ${error.message}")
            null
        }
    }

    @Synchronized
    fun bookmarkSnapshot(): List<BoardEntity> {
        return bookmarkBoard.children?.toList().orEmpty()
    }

    @Synchronized
    private fun persistBookmarkOrder(order: List<BoardEntity>, updated: BookmarkGroups = groups): Boolean {
        if (!bookmarksWritable) return false
        val next = updated.retain(order)
        return try {
            ForumBoardRepository.writeBookmarkBoard(ContextUtils.getContext().filesDir, order, next)
            groups = next
            true
        } catch (error: Exception) {
            logError("Unable to persist bookmark boards: ${error.message}")
            false
        }
    }

    /**
     * Persist only if the candidate is still the in-memory order.  A previous
     * drag can finish on an IO thread after a newer add/remove operation; in
     * that case skipping the stale write is safer than overwriting the newer
     * global file.
     */
    @Synchronized
    internal fun persistBookmarkOrderIfCurrent(order: List<BoardEntity>): BookmarkPersistResult {
        if (!BookmarkOrder.hasSameOrder(bookmarkSnapshot(), order)) {
            return BookmarkPersistResult.SUPERSEDED
        }
        return if (persistBookmarkOrder(order)) {
            BookmarkPersistResult.SAVED
        } else {
            BookmarkPersistResult.FAILED
        }
    }

    @Synchronized
    fun reloadBookmarkBoard(): Boolean {
        val previous = bookmarkSnapshot()
        loadBookmarks()
        return !BookmarkOrder.hasSameOrder(previous, bookmarkSnapshot())
    }

    @Synchronized
    fun loadBoardData(): List<BoardEntity> {
        return boardList.toList()
    }

    @Synchronized
    fun homeBoardOrderSnapshot(): List<String> {
        return boardList.drop(1).map { it.id }
    }

    @Synchronized
    fun moveHomeBoard(from: Int, to: Int): Boolean {
        val order = homeBoardOrderSnapshot().toMutableList()
        if (!HomeBoardOrderResolver.move(order, from, to)) {
            return false
        }
        applyHomeBoardOrder(order)
        return true
    }

    @Synchronized
    fun restoreHomeBoardOrder(snapshot: List<String>) {
        applyHomeBoardOrder(snapshot)
    }

    @Synchronized
    fun restoreHomeBoardOrderIfCurrent(
        expectedCurrent: List<String>,
        snapshot: List<String>,
    ): Boolean {
        val currentOrder = homeBoardOrderSnapshot().toMutableList()
        val restored = HomeBoardOrderResolver.restoreIfCurrent(
            currentOrder,
            expectedCurrent,
            snapshot,
        )
        if (!restored) {
            return false
        }
        applyHomeBoardOrder(currentOrder)
        return true
    }

    @Synchronized
    internal fun persistHomeBoardOrderIfCurrent(
        order: List<String>,
    ): HomeBoardOrderPersistResult {
        if (!HomeBoardOrderResolver.hasSameOrder(homeBoardOrderSnapshot(), order)) {
            return HomeBoardOrderPersistResult.SUPERSEDED
        }
        return try {
            if (HomeBoardOrderStore.save(defaultHomeBoardIds(), order)) {
                HomeBoardOrderPersistResult.SAVED
            } else {
                HomeBoardOrderPersistResult.FAILED
            }
        } catch (error: Exception) {
            logError("Unable to persist home board order: ${error.message}")
            HomeBoardOrderPersistResult.FAILED
        }
    }

    @Synchronized
    internal fun groupSnapshot(): BookmarkGroups = groups

    @Synchronized
    internal fun updateGroups(expected: BookmarkGroups, next: BookmarkGroups): Boolean =
        expected == groups && persistBookmarkOrder(bookmarkSnapshot(), next)

    @Synchronized
    fun addBookmarkBoard(name: String, fid: Int, stid: Int, head: String? = null, groupId: String? = null): Int {
        if (!bookmarksWritable || (groupId != null && groups.items.none { it.id == groupId })) {
            return bookmarkSnapshot().size
        }
        val id = generateBoardId(fid, stid) ?: return bookmarkBoard.children?.size ?: 0
        val boardEntity = BoardEntity().also {
            it.fid = fid
            it.stid = stid
            it.id = id
            it.name = name
            it.head = head
            icons.hydrate(listOf(it))
        }
        bookmarkBoard.children?.let {
            if (it.any { existing -> existing.fid == fid && existing.stid == stid }) {
                return it.size
            }
            val previous = it.toList()
            it.add(boardEntity)
            val next = groups.assign(bookmarkStableKey(boardEntity), groupId ?: groups.firstId)
            if (!persistBookmarkOrder(it.toList(), next)) {
                restoreBookmarkOrder(previous)
            }
            return bookmarkBoard.children?.size ?: previous.size
        }
        return 0
    }

    @Synchronized
    fun removeBookmarkBoard(fid: Int, stid: Int): Int {
        bookmarkBoard.children?.let {
            if (!bookmarksWritable) return it.size
            val index = it.indexOfFirst { board -> board.fid == fid && board.stid == stid }
            if (index < 0) {
                return it.size
            }
            val previous = it.toList()
            it.removeAt(index)
            if (!persistBookmarkOrder(it.toList())) {
                restoreBookmarkOrder(previous)
            }
            return bookmarkBoard.children?.size ?: previous.size
        }
        return 0
    }

    @Synchronized
    fun removeAllBookmarkBoard(): Int? {
        if (!bookmarksWritable) return null
        return bookmarkBoard.children?.let {
            if (it.isEmpty()) {
                return 0
            }
            val previous = it.toList()
            it.clear()
            if (!persistBookmarkOrder(emptyList())) {
                restoreBookmarkOrder(previous)
            }
            return bookmarkBoard.children?.size ?: previous.size
        }
    }

    @Synchronized
    fun isBookmarkBoard(fid: Int, stid: Int): Boolean {
        bookmarkBoard.children?.let {
            it.forEach {
                if (it.fid == fid && it.stid == stid) {
                    return true
                }
            }
        }
        return false
    }

    private fun generateBoardId(fid: Int, stid: Int, parentId: String? = null): String? =
        boardId(fid, stid)

    /** Persist membership and position together; intermediate moves in the source group are previews. */
    @Synchronized
    internal fun transferBookmark(
        expected: BookmarkGroups,
        snapshot: List<BoardEntity>,
        candidate: List<BoardEntity>,
        key: String,
        drop: BookmarkDrop,
    ): Boolean {
        if (!bookmarksWritable || groups != expected || !BookmarkOrder.hasSameOrder(bookmarkSnapshot(), candidate) ||
            groups.items.none { it.id == drop.groupId } || groups.groupOf(key) == drop.groupId
        ) return false
        val next = groups.assign(key, drop.groupId)
        val order = snapshot.toMutableList()
        val members = next.visible(order, drop.groupId)
        val from = members.indexOfFirst { bookmarkStableKey(it) == key }
        val to = drop.slot ?: members.lastIndex
        if (from < 0 || to !in members.indices) return false
        if (from != to) next.move(order, drop.groupId, from, to)
        if (!persistBookmarkOrder(order, next)) return false
        restoreBookmarkOrder(order)
        return true
    }

    @Synchronized
    fun moveBookmark(from: Int, to: Int, groupId: String? = null): Boolean {
        return bookmarksWritable && groups.move(bookmarkBoard.children!!, groupId, from, to)
    }

    @Synchronized
    fun restoreBookmarkOrder(snapshot: List<BoardEntity>) {
        icons.restoreBookmarks(bookmarkBoard, snapshot)
    }

    @Synchronized
    fun restoreBookmarkOrderIfCurrent(
        expectedCurrent: List<BoardEntity>,
        snapshot: List<BoardEntity>,
    ): Boolean {
        return icons.restoreBookmarks(bookmarkBoard, snapshot, expectedCurrent)
    }

    @Synchronized
    fun swapBookmark(from: Int, to: Int) {
        val previous = bookmarkSnapshot()
        if (!moveBookmark(from, to)) {
            return
        }
        if (!persistBookmarkOrder(bookmarkSnapshot())) {
            restoreBookmarkOrder(previous)
        }
    }

    @Synchronized
    internal fun needsCachedIconPrefix(): Boolean = icons.needsCachedPrefix

    @Synchronized
    internal fun applyCachedIconPrefix(prefix: String?) {
        if (icons.acceptCached(prefix)) {
            hydrateIcons()
            saveIconPrefix()
        }
    }

    @Synchronized
    internal fun applyRemoteBoardList(response: ForumsListBean): Boolean {
        // Rebuild against current membership; favorites can change during the request.
        boardMap.clear()
        boardList.forEach { initBoardMap(it, null) }
        return icons.applyRemote(
            response, localBoardList, bookmarkBoard, boardMap,
            savePrefix = ::saveIconPrefix,
            saveTree = ::saveData,
        )
    }

    private fun hydrateIcons() {
        icons.hydrate(localBoardList)
        icons.hydrate(listOf(bookmarkBoard))
    }

    private fun saveIconPrefix() {
        try {
            PreferenceUtils.putData(PreferenceKey.BOARD_ICON_URL, icons.prefix)
        } catch (_: Exception) {
            logError("Unable to persist board icon prefix")
        }
    }

    private fun saveData(snapshot: List<BoardEntity>) {
        ThreadProvider.runOnSingleThread {
            ForumBoardRepository.writeLocalBoardList(
                ContextUtils.getContext(), snapshot
            )
        }
    }

    @Synchronized
    fun getBoardName(fid: Int, stid: Int): String {
        val boardEntity = findBoard(fid, stid)
        return boardEntity?.name ?: ""
    }

    @Synchronized
    fun findBoard(fid: Int, stid: Int = 0): BoardEntity? {
        val id = generateBoardId(fid, stid)
        return boardMap[id]
    }

    private fun defaultHomeBoardIds(): List<String> = localBoardList.map { it.id }

    private fun applyHomeBoardOrder(order: List<String>) {
        val localBoardsById = localBoardList.associateBy { it.id }
        val resolved = HomeBoardOrderResolver.resolve(defaultHomeBoardIds(), order)
        boardList.subList(1, boardList.size).clear()
        resolved.forEach { id -> localBoardsById[id]?.let(boardList::add) }
    }

}
