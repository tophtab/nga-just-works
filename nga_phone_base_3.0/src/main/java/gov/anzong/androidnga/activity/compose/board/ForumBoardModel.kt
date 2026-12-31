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

internal data class BookmarkStateSnapshot(
    val version: Long,
    val boards: List<BoardEntity>,
    val groups: BookmarkGroups,
)

internal data class BookmarkMutation(
    val previous: BookmarkStateSnapshot,
    val next: BookmarkStateSnapshot,
)

internal data class BookmarkMutationResult(
    val size: Int,
    val mutation: BookmarkMutation?,
)

internal data class BookmarkClearResult(
    val remaining: Int?,
    val mutation: BookmarkMutation?,
)

internal data class HomeBoardOrderSnapshot(
    val version: Long,
    val defaultIds: List<String>,
    val order: List<String>,
)

class ForumBoardModel internal constructor(
    private val bookmarkWriter: (File, List<BoardEntity>, BookmarkGroups) -> Unit =
        ForumBoardRepository::writeBookmarkBoard,
    private val homeBoardOrderWriter: (List<String>, List<String>) -> Boolean =
        HomeBoardOrderStore::save,
) {

    constructor() : this(
        bookmarkWriter = ForumBoardRepository::writeBookmarkBoard,
        homeBoardOrderWriter = HomeBoardOrderStore::save,
    )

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

    private enum class BookmarkSnapshotCheck {
        CURRENT,
        SUPERSEDED,
        UNWRITABLE,
    }

    private data class LoadedBookmarks(
        val boards: List<BoardEntity>,
        val groups: BookmarkGroups,
        val removeLegacy: Boolean,
    )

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
    private var bookmarkVersion = 0L
    private var homeBoardOrderVersion = 0L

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

    // Reads disk and preference state strictly outside the model monitor lock.
    // Never publish a failed read as an empty collection, or allow a later edit
    // to turn it into an authoritative file.
    private fun loadBookmarks(): Boolean {
        val directory = ContextUtils.getContext().filesDir
        val loaded = ForumBoardRepository.readBookmarkData(directory)
        val legacy = PreferenceUtils.getDefaultPreferences().contains(PreferenceKey.BOOKMARK_BOARD)
        val parsed = when (loaded.source) {
            BookmarkSource.UNREADABLE -> null
            BookmarkSource.READABLE -> LoadedBookmarks(loaded.boards, loaded.groups, removeLegacy = legacy)
            BookmarkSource.MISSING -> if (legacy) {
                migrateBookmarks(directory)?.let { LoadedBookmarks(it, loaded.groups, removeLegacy = true) }
            } else {
                LoadedBookmarks(emptyList(), loaded.groups, removeLegacy = false)
            }
        }
        val changed = applyLoadedBookmarks(parsed)
        if (parsed != null && parsed.removeLegacy) {
            PreferenceUtils.edit().remove(PreferenceKey.BOOKMARK_BOARD).apply()
        }
        return changed
    }

    @Synchronized
    private fun applyLoadedBookmarks(loaded: LoadedBookmarks?): Boolean {
        if (loaded == null) {
            bookmarksWritable = false
            return false
        }
        val previous = bookmarkSnapshot()
        groups = loaded.groups
        icons.restoreBookmarks(bookmarkBoard, loaded.boards)
        bookmarksWritable = true
        bookmarkVersion++
        return !BookmarkOrder.hasSameOrder(previous, bookmarkSnapshot())
    }

    private fun migrateBookmarks(directory: File): List<BoardEntity>? {
        return try {
            val raw = PreferenceUtils.getData(PreferenceKey.BOOKMARK_BOARD, "")
            val boards = ForumBoardRepository.decodeBookmarkBoards(raw, allowGroups = false)
            // Even [] must be durable before the old preference can be retired. Compare
            // all persisted fields, not BoardEntity.equals (which only compares id).
            bookmarkWriter(directory, boards, BookmarkGroups())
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
    internal fun bookmarkStateSnapshot(): BookmarkStateSnapshot {
        val boards = bookmarkSnapshot()
        return BookmarkStateSnapshot(bookmarkVersion, boards, groups.retain(boards))
    }

    @Synchronized
    private fun checkBookmarkSnapshot(version: Long): BookmarkSnapshotCheck {
        if (!bookmarksWritable) return BookmarkSnapshotCheck.UNWRITABLE
        return if (bookmarkVersion == version) {
            BookmarkSnapshotCheck.CURRENT
        } else {
            BookmarkSnapshotCheck.SUPERSEDED
        }
    }

    /**
     * Persist an already-captured immutable snapshot strictly outside the model
     * monitor lock. Skips stale writes if a newer mutation has already bumped
     * [bookmarkVersion].
     */
    internal fun persistBookmarkSnapshot(snapshot: BookmarkStateSnapshot): BookmarkPersistResult {
        when (checkBookmarkSnapshot(snapshot.version)) {
            BookmarkSnapshotCheck.UNWRITABLE -> return BookmarkPersistResult.FAILED
            BookmarkSnapshotCheck.SUPERSEDED -> return BookmarkPersistResult.SUPERSEDED
            BookmarkSnapshotCheck.CURRENT -> Unit
        }
        return try {
            bookmarkWriter(ContextUtils.getContext().filesDir, snapshot.boards, snapshot.groups)
            BookmarkPersistResult.SAVED
        } catch (error: Exception) {
            logError("Unable to persist bookmark boards: ${error.message}")
            BookmarkPersistResult.FAILED
        }
    }

    @Synchronized
    internal fun restoreBookmarkSnapshotIfCurrent(
        expectedVersion: Long,
        previous: BookmarkStateSnapshot,
    ): Boolean {
        if (bookmarkVersion != expectedVersion) {
            return false
        }
        groups = previous.groups
        icons.restoreBookmarks(bookmarkBoard, previous.boards)
        bookmarkVersion++
        return true
    }

    @Synchronized
    private fun captureBookmarkSnapshotForOrder(order: List<BoardEntity>): Pair<BookmarkSnapshotCheck, BookmarkStateSnapshot?> {
        if (!bookmarksWritable) return BookmarkSnapshotCheck.UNWRITABLE to null
        val current = bookmarkSnapshot()
        if (!BookmarkOrder.hasSameOrder(current, order)) {
            return BookmarkSnapshotCheck.SUPERSEDED to null
        }
        return BookmarkSnapshotCheck.CURRENT to BookmarkStateSnapshot(
            version = bookmarkVersion,
            boards = current,
            groups = groups.retain(current),
        )
    }

    /**
     * Persist only if the candidate is still the in-memory order. A previous
     * drag can finish on an IO thread after a newer add/remove operation; in
     * that case skipping the stale write is safer than overwriting the newer
     * global file. Never holds the model lock across disk I/O.
     */
    internal fun persistBookmarkOrderIfCurrent(order: List<BoardEntity>): BookmarkPersistResult {
        val (status, snapshot) = captureBookmarkSnapshotForOrder(order)
        return when (status) {
            BookmarkSnapshotCheck.UNWRITABLE -> BookmarkPersistResult.FAILED
            BookmarkSnapshotCheck.SUPERSEDED -> BookmarkPersistResult.SUPERSEDED
            BookmarkSnapshotCheck.CURRENT -> persistBookmarkSnapshot(requireNotNull(snapshot))
        }
    }

    fun reloadBookmarkBoard(): Boolean {
        return loadBookmarks()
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
    internal fun homeBoardOrderStateSnapshot(): HomeBoardOrderSnapshot {
        return HomeBoardOrderSnapshot(
            version = homeBoardOrderVersion,
            defaultIds = defaultHomeBoardIds(),
            order = homeBoardOrderSnapshot(),
        )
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
    internal fun restoreHomeBoardOrderSnapshotIfCurrent(
        expectedVersion: Long,
        snapshot: List<String>,
    ): Boolean {
        if (homeBoardOrderVersion != expectedVersion) {
            return false
        }
        applyHomeBoardOrder(snapshot)
        return true
    }

    @Synchronized
    private fun isCurrentHomeBoardOrderVersion(version: Long): Boolean {
        return homeBoardOrderVersion == version
    }

    @Synchronized
    private fun captureHomeBoardOrderForPersist(order: List<String>): HomeBoardOrderSnapshot? {
        if (!HomeBoardOrderResolver.hasSameOrder(homeBoardOrderSnapshot(), order)) {
            return null
        }
        return HomeBoardOrderSnapshot(
            version = homeBoardOrderVersion,
            defaultIds = defaultHomeBoardIds(),
            order = order.toList(),
        )
    }

    internal fun persistHomeBoardOrderSnapshot(
        snapshot: HomeBoardOrderSnapshot,
    ): HomeBoardOrderPersistResult {
        if (!isCurrentHomeBoardOrderVersion(snapshot.version)) {
            return HomeBoardOrderPersistResult.SUPERSEDED
        }
        return try {
            if (homeBoardOrderWriter(snapshot.defaultIds, snapshot.order)) {
                HomeBoardOrderPersistResult.SAVED
            } else {
                HomeBoardOrderPersistResult.FAILED
            }
        } catch (error: Exception) {
            logError("Unable to persist home board order: ${error.message}")
            HomeBoardOrderPersistResult.FAILED
        }
    }

    internal fun persistHomeBoardOrderIfCurrent(
        order: List<String>,
    ): HomeBoardOrderPersistResult {
        val snapshot = captureHomeBoardOrderForPersist(order)
            ?: return HomeBoardOrderPersistResult.SUPERSEDED
        return persistHomeBoardOrderSnapshot(snapshot)
    }

    @Synchronized
    internal fun groupSnapshot(): BookmarkGroups = groups

    @Synchronized
    internal fun beginUpdateGroups(expected: BookmarkGroups, next: BookmarkGroups): BookmarkMutation? {
        if (!bookmarksWritable || expected != groups) return null
        val boards = bookmarkSnapshot()
        val previous = BookmarkStateSnapshot(bookmarkVersion, boards, groups)
        val retained = next.retain(boards)
        groups = retained
        bookmarkVersion++
        return BookmarkMutation(previous, BookmarkStateSnapshot(bookmarkVersion, boards, retained))
    }

    internal fun updateGroups(expected: BookmarkGroups, next: BookmarkGroups): Boolean {
        val mutation = beginUpdateGroups(expected, next) ?: return false
        val result = persistBookmarkSnapshot(mutation.next)
        if (result == BookmarkPersistResult.FAILED) {
            restoreBookmarkSnapshotIfCurrent(mutation.next.version, mutation.previous)
            return false
        }
        return true
    }

    @Synchronized
    internal fun beginAddBookmarkBoard(
        name: String,
        fid: Int,
        stid: Int,
        head: String? = null,
        groupId: String? = null,
    ): BookmarkMutationResult {
        val currentSize = bookmarkBoard.children?.size ?: 0
        if (!bookmarksWritable || name.isBlank() ||
            (groupId != null && groups.items.none { it.id == groupId })
        ) {
            return BookmarkMutationResult(currentSize, null)
        }
        val id = generateBoardId(fid, stid) ?: return BookmarkMutationResult(currentSize, null)
        val children = bookmarkBoard.children ?: return BookmarkMutationResult(0, null)
        if (children.any { existing -> existing.fid == fid && existing.stid == stid }) {
            return BookmarkMutationResult(children.size, null)
        }
        val boardEntity = BoardEntity().also {
            it.fid = fid
            it.stid = stid
            it.id = id
            it.name = name
            it.head = head
            icons.hydrate(listOf(it))
        }
        val previousBoards = children.toList()
        val previous = BookmarkStateSnapshot(bookmarkVersion, previousBoards, groups)
        children.add(boardEntity)
        val nextBoards = children.toList()
        val nextGroups = groups.assign(bookmarkStableKey(boardEntity), groupId ?: groups.firstId).retain(nextBoards)
        groups = nextGroups
        bookmarkVersion++
        val mutation = BookmarkMutation(
            previous = previous,
            next = BookmarkStateSnapshot(bookmarkVersion, nextBoards, nextGroups),
        )
        return BookmarkMutationResult(nextBoards.size, mutation)
    }

    fun addBookmarkBoard(name: String, fid: Int, stid: Int, head: String? = null, groupId: String? = null): Int {
        val result = beginAddBookmarkBoard(name, fid, stid, head, groupId)
        val mutation = result.mutation ?: return result.size
        if (persistBookmarkSnapshot(mutation.next) == BookmarkPersistResult.FAILED) {
            restoreBookmarkSnapshotIfCurrent(mutation.next.version, mutation.previous)
        }
        return bookmarkSnapshot().size
    }

    @Synchronized
    internal fun beginRemoveBookmarkBoard(fid: Int, stid: Int): BookmarkMutationResult {
        val children = bookmarkBoard.children ?: return BookmarkMutationResult(0, null)
        if (!bookmarksWritable) return BookmarkMutationResult(children.size, null)
        val index = children.indexOfFirst { board -> board.fid == fid && board.stid == stid }
        if (index < 0) {
            return BookmarkMutationResult(children.size, null)
        }
        val previous = BookmarkStateSnapshot(bookmarkVersion, children.toList(), groups)
        children.removeAt(index)
        val nextBoards = children.toList()
        val nextGroups = groups.retain(nextBoards)
        groups = nextGroups
        bookmarkVersion++
        val mutation = BookmarkMutation(
            previous = previous,
            next = BookmarkStateSnapshot(bookmarkVersion, nextBoards, nextGroups),
        )
        return BookmarkMutationResult(nextBoards.size, mutation)
    }

    fun removeBookmarkBoard(fid: Int, stid: Int): Int {
        val result = beginRemoveBookmarkBoard(fid, stid)
        val mutation = result.mutation ?: return result.size
        if (persistBookmarkSnapshot(mutation.next) == BookmarkPersistResult.FAILED) {
            restoreBookmarkSnapshotIfCurrent(mutation.next.version, mutation.previous)
        }
        return bookmarkSnapshot().size
    }

    @Synchronized
    internal fun beginRemoveAllBookmarkBoard(): BookmarkClearResult {
        if (!bookmarksWritable) return BookmarkClearResult(null, null)
        val children = bookmarkBoard.children ?: return BookmarkClearResult(null, null)
        if (children.isEmpty()) {
            return BookmarkClearResult(0, null)
        }
        val previous = BookmarkStateSnapshot(bookmarkVersion, children.toList(), groups)
        children.clear()
        val nextGroups = groups.retain(emptyList())
        groups = nextGroups
        bookmarkVersion++
        val mutation = BookmarkMutation(
            previous = previous,
            next = BookmarkStateSnapshot(bookmarkVersion, emptyList(), nextGroups),
        )
        return BookmarkClearResult(0, mutation)
    }

    fun removeAllBookmarkBoard(): Int? {
        val result = beginRemoveAllBookmarkBoard()
        val mutation = result.mutation ?: return result.remaining
        if (persistBookmarkSnapshot(mutation.next) == BookmarkPersistResult.FAILED) {
            restoreBookmarkSnapshotIfCurrent(mutation.next.version, mutation.previous)
        }
        return bookmarkSnapshot().size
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

    /** Phase 1: apply membership and position in-memory; caller persists off-lock. */
    @Synchronized
    internal fun beginTransferBookmark(
        expected: BookmarkGroups,
        snapshot: List<BoardEntity>,
        candidate: List<BoardEntity>,
        key: String,
        drop: BookmarkDrop,
    ): BookmarkMutation? {
        if (!bookmarksWritable || groups != expected || !BookmarkOrder.hasSameOrder(bookmarkSnapshot(), candidate) ||
            groups.items.none { it.id == drop.groupId } || groups.groupOf(key) == drop.groupId
        ) return null
        val next = groups.assign(key, drop.groupId)
        val order = snapshot.toMutableList()
        val members = next.visible(order, drop.groupId)
        val from = members.indexOfFirst { bookmarkStableKey(it) == key }
        val to = drop.slot ?: members.lastIndex
        if (from < 0 || to !in members.indices) return null
        if (from != to) next.move(order, drop.groupId, from, to)
        val previous = BookmarkStateSnapshot(bookmarkVersion, snapshot.toList(), expected)
        val retained = next.retain(order)
        groups = retained
        icons.restoreBookmarks(bookmarkBoard, order)
        bookmarkVersion++
        return BookmarkMutation(
            previous = previous,
            next = BookmarkStateSnapshot(bookmarkVersion, bookmarkSnapshot(), retained),
        )
    }

    /** Persist membership and position together; intermediate moves in the source group are previews. */
    internal fun transferBookmark(
        expected: BookmarkGroups,
        snapshot: List<BoardEntity>,
        candidate: List<BoardEntity>,
        key: String,
        drop: BookmarkDrop,
    ): Boolean {
        val mutation = beginTransferBookmark(expected, snapshot, candidate, key, drop) ?: return false
        if (persistBookmarkSnapshot(mutation.next) == BookmarkPersistResult.FAILED) {
            restoreBookmarkSnapshotIfCurrent(mutation.next.version, mutation.previous)
            return false
        }
        return true
    }

    @Synchronized
    fun moveBookmark(from: Int, to: Int, groupId: String? = null): Boolean {
        val moved = bookmarksWritable && groups.move(bookmarkBoard.children!!, groupId, from, to)
        if (moved) {
            bookmarkVersion++
        }
        return moved
    }

    @Synchronized
    fun restoreBookmarkOrder(snapshot: List<BoardEntity>) {
        icons.restoreBookmarks(bookmarkBoard, snapshot)
        bookmarkVersion++
    }

    @Synchronized
    fun restoreBookmarkOrderIfCurrent(
        expectedCurrent: List<BoardEntity>,
        snapshot: List<BoardEntity>,
    ): Boolean {
        val restored = icons.restoreBookmarks(bookmarkBoard, snapshot, expectedCurrent)
        if (restored) {
            bookmarkVersion++
        }
        return restored
    }

    @Synchronized
    internal fun beginSwapBookmark(from: Int, to: Int): BookmarkMutation? {
        val previous = BookmarkStateSnapshot(bookmarkVersion, bookmarkSnapshot(), groups)
        if (!moveBookmark(from, to)) {
            return null
        }
        val nextBoards = bookmarkSnapshot()
        return BookmarkMutation(
            previous = previous,
            next = BookmarkStateSnapshot(bookmarkVersion, nextBoards, groups.retain(nextBoards)),
        )
    }

    fun swapBookmark(from: Int, to: Int) {
        val mutation = beginSwapBookmark(from, to) ?: return
        if (persistBookmarkSnapshot(mutation.next) == BookmarkPersistResult.FAILED) {
            restoreBookmarkSnapshotIfCurrent(mutation.next.version, mutation.previous)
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
        homeBoardOrderVersion++
    }

}
