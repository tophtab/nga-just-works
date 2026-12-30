package gov.anzong.androidnga.activity.compose.board

import android.content.Context
import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONException
import com.alibaba.fastjson2.JSONObject
import com.alibaba.fastjson2.JSONReader
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel.BOARD_REMOTE_REQUEST_TIME_KEY
import gov.anzong.androidnga.activity.compose.board.data.ForumsListBean
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.base.utils.Files
import gov.anzong.androidnga.common.util.LogUtils
import gov.anzong.androidnga.common.util.suspendRunCatching
import gov.anzong.androidnga.core.board.data.BoardEntity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files as NioFiles
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

object ForumBoardRepository {

    private const val BOARD_FILE_NAME = "board_list.json"

    private const val BOARD_BOOKMARK_FILE_NAME = "board_bookmark.json"

    /**
     * Writes are staged next to the real file and then renamed.  A process death
     * during JSON serialization therefore leaves either the previous complete
     * list or the new complete list, rather than a truncated document.
     */
    private const val BOARD_BOOKMARK_TEMP_FILE_NAME = "$BOARD_BOOKMARK_FILE_NAME.tmp"

    private const val BOARD_BOOKMARK_BACKUP_FILE_NAME = "$BOARD_BOOKMARK_FILE_NAME.bak"

    private const val BOARD_REMOTE_FILE_NAME = "board_list_remote.json"

    private const val FORUM_URL: String = "app_api.php?__lib=home&__act=category"

    private const val BOARD_LOCAL_VERSION_CURRENT = 6

    private const val BOARD_LOCAL_VERSION_KEY = "board_local_version"

    fun loadLocalBoardList(context: Context): MutableList<BoardEntity> {
        val boardJson: String
        val fileName = BOARD_FILE_NAME
        val dataFile = File(context.filesDir, fileName)

        checkLocalDataVersion(dataFile)

        boardJson = if (!dataFile.exists()) {
            Files.readAssetString(context, fileName)
        } else {
            Files.readFile(dataFile)
        }
        return JSON.parseArray(
            boardJson, BoardEntity::class.java
        )
    }

    private fun checkLocalDataVersion(file: File) {
        val currentVersion =
            PreferenceUtils.getData(BOARD_LOCAL_VERSION_KEY, BOARD_LOCAL_VERSION_CURRENT)
        if (currentVersion != BOARD_LOCAL_VERSION_CURRENT) {
            PreferenceUtils.putData(BOARD_LOCAL_VERSION_KEY, BOARD_LOCAL_VERSION_CURRENT)
            PreferenceUtils.putData(BOARD_REMOTE_REQUEST_TIME_KEY, 0L)
            if (file.exists()) {
                Files.delete(file)
            }
        }
    }

    @Synchronized
    internal fun writeBookmarkBoard(
        directory: File,
        boardList: List<BoardEntity>,
        groups: BookmarkGroups = BookmarkGroups(),
    ) {
        require(boardList.all { it.name.isNotBlank() && boardId(it.fid, it.stid) != null })
        val boardJson = encodeBookmarkData(boardList, groups.retain(boardList))
        val dataFile = bookmarkFile(directory)
        val tempFile = bookmarkTempFile(directory)

        // A normal write is permitted only after the model loaded a complete snapshot.
        Files.writeFile(tempFile, boardJson)
        replaceBookmarkFile(tempFile, dataFile)
        bookmarkBackupFile(directory).takeIf { it.isFile }?.delete()
    }

    internal fun encodeBookmarkBoards(boardList: List<BoardEntity>): String {
        return JSON.toJSONString(boardList)
    }

    private fun parseBookmarkJson(raw: String): Any = JSONReader.of(raw.removePrefix("\uFEFF")).use { reader ->
        require(reader.isArray || reader.isObject)
        val root = requireNotNull(reader.readBookmarkValue(0))
        require(reader.isEnd)
        root
    }

    // The generic parser silently overwrites duplicate fields in nested objects. Keep
    // the original scalar types and reject ambiguity before binding any board fields.
    private fun JSONReader.readBookmarkValue(depth: Int): Any? {
        require(depth < 64)
        return when {
            nextIfObjectStart() -> JSONObject().apply {
                while (!nextIfObjectEnd()) {
                    val key = requireNotNull(readFieldName())
                    require(!containsKey(key))
                    put(key, readBookmarkValue(depth + 1))
                    require(hasComma() || current() == '}')
                }
            }
            nextIfArrayStart() -> JSONArray().apply {
                while (!nextIfArrayEnd()) {
                    add(readBookmarkValue(depth + 1))
                    require(hasComma() || current() == ']')
                }
            }
            else -> readAny()
        }
    }

    // The historical tree codec also handles named group roots without a board ID.
    // Actual favorites (including legacy preferences) must always have a board key.
    internal fun decodeBookmarkBoards(boardJson: String, allowGroups: Boolean = true): MutableList<BoardEntity> =
        decodeBoardRows(requireNotNull(parseBookmarkJson(boardJson) as? JSONArray), allowGroups)

    // Only a missing half of the key defaults to zero. Older writers also stored decimal
    // strings; never narrow a floating point, Boolean or out-of-range JSON number to Int.
    private fun JSONObject.boardNumber(key: String): Int {
        if (!containsKey(key)) return 0
        return when (val value = get(key)) {
            is Int -> value
            is Long, is String -> requireNotNull(value.toString().toIntOrNull())
            else -> throw IllegalArgumentException("Invalid board $key")
        }
    }

    private fun JSONObject.optionalBoardString(key: String): String? {
        if (!containsKey(key)) return null
        return when (val value = get(key)) {
            null -> null
            is String -> value
            is Int, is Long -> value.toString()
            else -> throw IllegalArgumentException("Invalid board $key")
        }
    }

    private fun decodeBoardRows(rows: JSONArray, allowGroups: Boolean = false): MutableList<BoardEntity> =
        rows.map { decodeBoard(it, allowGroups) }.distinctBy(::bookmarkStableKey).toMutableList()

    private fun decodeBoard(row: Any?, allowGroups: Boolean): BoardEntity {
        require(row is JSONObject)
        val title = row["name"]
        require(title is String && (title.isNotBlank() || title.isEmpty()))
        return BoardEntity().apply {
            fid = row.boardNumber("fid")
            stid = row.boardNumber("stid")
            if (fid == 0 && stid == 0) {
                (row["boardKey"] as? JSONObject)?.let { legacyKey ->
                    fid = legacyKey.boardNumber("fid")
                    stid = legacyKey.boardNumber("stid")
                }
            }
            type = row.boardNumber("type")
            val key = boardId(fid, stid)
            name = title.ifEmpty { requireNotNull(key) }
            id = row.optionalBoardString("id") ?: key.orEmpty()
            head = row.optionalBoardString("head") ?: row.optionalBoardString("boardHead")
            row["children"]?.let { children ->
                require(children is JSONArray)
                this.children = children.mapTo(mutableListOf()) { decodeBoard(it, allowGroups = true) }
            }
            require(key != null || (allowGroups && type == BoardEntity.BoardType.GROUP &&
                id.isNotBlank() && !children.isNullOrEmpty()))
        }
    }

    // One atomic replace covers membership, empty groups, names and board order together.
    private fun encodeBookmarkData(boards: List<BoardEntity>, groups: BookmarkGroups): String {
        if (groups == BookmarkGroups()) return encodeBookmarkBoards(boards)
        return JSON.toJSONString(mapOf(
            "boards" to boards,
            "groups" to groups.items.map { mapOf("id" to it.id, "name" to it.name) },
            "assignments" to groups.assignments,
        ))
    }

    private fun decodeBookmarkData(raw: String): BookmarkData {
        val obj = parseBookmarkJson(raw)
        if (obj is JSONArray) return BookmarkData(BookmarkSource.READABLE, decodeBoardRows(obj))
        require(obj is JSONObject)
        val boards = decodeBoardRows(requireNotNull(obj["boards"] as? JSONArray))
        val items = requireNotNull(obj["groups"] as? JSONArray).map { row ->
            require(row is JSONObject)
            val id = row["id"]
            val name = row["name"]
            require(id is String && id.isNotBlank() && name is String && name.isNotBlank())
            BookmarkGroup(id, name)
        }
        val ids = items.mapTo(hashSetOf()) { it.id }
        require(items.isNotEmpty() && ids.size == items.size)
        val assignments = requireNotNull(obj["assignments"] as? JSONObject).entries.associate { (key, value) ->
            require(value is String && value in ids)
            key to value
        }
        return BookmarkData(BookmarkSource.READABLE, boards, BookmarkGroups(items, assignments).retain(boards))
    }

    internal fun readBookmarkBoards(directory: File): List<BoardEntity> = readBookmarkData(directory).boards

    @Synchronized
    internal fun readBookmarkData(directory: File): BookmarkData {
        val dataFile = bookmarkFile(directory)
        val tempFile = bookmarkTempFile(directory)
        val backupFile = bookmarkBackupFile(directory)
        try {
            if (!directory.isDirectory || !directory.canRead() || !directory.canExecute()) {
                throw IOException("Bookmark directory unavailable")
            }
            var invalid: Exception? = null
            for (candidate in listOf(dataFile, tempFile, backupFile)) {
                // notExists is false for an indeterminate path. A failed read must stop
                // recovery, not grant permission to replace a possibly newer snapshot.
                val path = candidate.toPath()
                if (NioFiles.notExists(path, LinkOption.NOFOLLOW_LINKS)) continue
                val bytes = NioFiles.readAllBytes(path)
                val loaded = try {
                    decodeBookmarkData(bytes.decodeToString(throwOnInvalidSequence = true))
                } catch (error: CharacterCodingException) {
                    invalid = error
                    continue
                } catch (error: JSONException) {
                    invalid = error
                    continue
                } catch (error: IllegalArgumentException) {
                    invalid = error
                    continue
                }
                if (candidate != dataFile) replaceBookmarkFile(candidate, dataFile)
                if (tempFile.isFile) tempFile.delete()
                if (backupFile.isFile) backupFile.delete()
                return loaded
            }
            if (invalid == null) return BookmarkData(BookmarkSource.MISSING)
            return unreadable(invalid)
        } catch (error: IOException) {
            return unreadable(error)
        } catch (error: SecurityException) {
            return unreadable(error)
        }
    }

    private fun unreadable(error: Exception): BookmarkData {
        try {
            LogUtils.e("ForumBoardRepository", "Unable to read bookmark data: ${error.message}")
        } catch (_: Throwable) {
            // Local JVM tests do not provide android.util.Log.
        }
        return BookmarkData(BookmarkSource.UNREADABLE)
    }

    private fun replaceBookmarkFile(source: File, dataFile: File) {
        // Both paths are siblings. Prefer atomic move, falling back only when unsupported.
        try {
            NioFiles.move(
                source.toPath(), dataFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            NioFiles.move(source.toPath(), dataFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun bookmarkFile(directory: File): File = File(directory, BOARD_BOOKMARK_FILE_NAME)

    private fun bookmarkTempFile(directory: File): File =
        File(directory, BOARD_BOOKMARK_TEMP_FILE_NAME)

    private fun bookmarkBackupFile(directory: File): File =
        File(directory, BOARD_BOOKMARK_BACKUP_FILE_NAME)


    fun writeLocalBoardList(context: Context, boardList: List<BoardEntity>) {
        PreferenceUtils.putData(BOARD_LOCAL_VERSION_KEY, BOARD_LOCAL_VERSION_CURRENT)
        val boardJson = JSON.toJSONString(boardList)
        val fileName = BOARD_FILE_NAME
        val dataFile = File(context.filesDir, fileName)
        Files.writeFile(dataFile, boardJson)
    }

    internal fun decodeRemoteBoardList(raw: String): ForumsListBean? {
        return try {
            val envelope = JSON.parse(raw) as? JSONObject ?: return null
            val categories = envelope["result"] as? JSONArray ?: return null
            if (!hasValidRemoteMembers(categories)) return null
            // Validate the raw field before Fastjson can coerce numbers/objects to String.
            val prefix = BoardIconUrlResolver.normalize(envelope.remove("forum_icon_pre"))
            envelope.toJavaObject(ForumsListBean::class.java)?.apply {
                forum_icon_pre = prefix
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Fastjson permits null list members despite Kotlin's non-null element types. */
    private fun hasValidRemoteMembers(categories: JSONArray): Boolean {
        categories.forEach { categoryValue ->
            val category = categoryValue as? JSONObject ?: return false
            val groupsValue = category["groups"] ?: return@forEach
            val groups = groupsValue as? JSONArray ?: return false
            groups.forEach groupLoop@ { groupValue ->
                val group = groupValue as? JSONObject ?: return false
                val forumsValue = group["forums"] ?: return@groupLoop
                val forums = forumsValue as? JSONArray ?: return false
                if (forums.any { it !is JSONObject }) return false
            }
        }
        return true
    }

    suspend fun requestRemoteBoardList(context: Context): ForumsListBean? = suspendRunCatching {
        val url = Utils.getNGAHost() + FORUM_URL
        val result = RetrofitHelper.getInstance().serviceKt.getString(url)
        val bean = decodeRemoteBoardList(result)
        currentCoroutineContext().ensureActive()
        if (bean != null) {
            writeRemoteBoardList(context, result)
        }
        bean
    }.getOrNull()

    fun loadRemoteBoardList(context: Context): ForumsListBean? =
        loadRemoteBoardList(context.filesDir)

    internal fun loadRemoteBoardList(directory: File): ForumsListBean? {
        return try {
            val dataFile = File(directory, BOARD_REMOTE_FILE_NAME)
            if (!dataFile.exists()) null else decodeRemoteBoardList(Files.readFile(dataFile))
        } catch (_: Exception) {
            null
        }
    }

    private fun writeRemoteBoardList(context: Context, boardJson: String) {
        val fileName = BOARD_REMOTE_FILE_NAME
        val dataFile = File(context.filesDir, fileName)
        PreferenceUtils.putData(BOARD_LOCAL_VERSION_KEY, BOARD_LOCAL_VERSION_CURRENT)
        Files.writeFile(dataFile, boardJson)
    }

}
