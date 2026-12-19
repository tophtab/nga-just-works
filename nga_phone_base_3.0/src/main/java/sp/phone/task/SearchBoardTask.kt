package sp.phone.task

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONObject
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.core.board.data.BoardEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.http.OnSimpleHttpCallBack
import sp.phone.util.StringUtils

/**
 * Coroutines-backed board search replacing the RxJava2 implementation.
 */
object SearchBoardTask {

    enum class Status { FOUND, EMPTY, FAILURE }

    class Result internal constructor(
        @JvmField val status: Status,
        @JvmField val board: BoardEntity?,
    )

    class SearchResult(
        @JvmField val fid: Int,
        @JvmField val title: String?,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @JvmStatic
    fun executeSearch(
        boardName: String,
        callback: OnSimpleHttpCallBack<Result>,
    ): Job = executeSearch(
        boardName = boardName,
        callback = callback,
        ioDispatcher = Dispatchers.IO,
        fetch = { url -> RetrofitHelper.getInstance().serviceKt.getString(url) },
    )

    internal fun executeSearch(
        boardName: String,
        callback: OnSimpleHttpCallBack<Result>,
        ioDispatcher: CoroutineDispatcher,
        fetch: suspend (String) -> String,
        targetScope: CoroutineScope = scope,
    ): Job = targetScope.launch {
        val result = try {
            withContext(ioDispatcher) {
                val url = "https://bbs.nga.cn/forum.php?&__output=8&key=" + StringUtils.encodeUrl(boardName, "gbk")
                resolveBoard(fetch(url))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            Result(Status.FAILURE, null)
        }
        callback.onResult(result)
    }

    private fun resolveBoard(payload: String): Result {
        val decoded = decodeBoard(payload) ?: return Result(Status.EMPTY, null)
        val board = ForumBoardViewModel.findBoard(decoded.fid, 0) ?: run {
            val title = decoded.title
            if (title == null || title.trim().isEmpty()) {
                throw IllegalArgumentException("Missing board title")
            }
            BoardEntity().apply {
                fid = decoded.fid
                name = title
            }
        }
        return Result(Status.FOUND, board)
    }

    // Only an explicit empty collection is a successful search with no matches.
    @JvmStatic
    fun decodeBoard(payload: String): SearchResult? {
        val root = JSON.parseObject(payload)
        if (root == null || root["error"] != null) {
            throw IllegalArgumentException("Search failed")
        }
        val first: Any? = when (val data = root["data"]) {
            is JSONObject -> {
                if (data.isEmpty()) return null
                data["0"]
            }

            is JSONArray -> {
                if (data.isEmpty()) return null
                data[0]
            }

            else -> throw IllegalArgumentException("Missing board search data")
        }
        val row = first as? JSONObject ?: throw IllegalArgumentException("Invalid board result")
        val fid = row.getString("fid").toInt()
        if (fid == 0) throw IllegalArgumentException("Missing board id")
        return SearchResult(fid, row.getString("name"))
    }
}
