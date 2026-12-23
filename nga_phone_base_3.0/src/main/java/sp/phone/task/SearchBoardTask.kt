package sp.phone.task

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONObject
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.common.util.suspendRunCatching
import gov.anzong.androidnga.core.board.data.BoardEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.util.StringUtils

/**
 * Coroutines-backed board search.
 */
object SearchBoardTask {

    enum class Status { FOUND, EMPTY, FAILURE }

    class Result internal constructor(
        val status: Status,
        val board: BoardEntity?,
    )

    class SearchResult(
        val fid: Int,
        val title: String?,
    )

    fun executeSearch(
        boardName: String,
        onResult: (Result) -> Unit,
    ): Job = TaskCoroutineBridge.sharedScope.launch {
        val result = suspendRunCatching {
            withContext(Dispatchers.IO) {
                val url = "https://bbs.nga.cn/forum.php?&__output=8&key=" + StringUtils.encodeUrl(boardName, "gbk")
                resolveBoard(RetrofitHelper.getInstance().serviceKt.getString(url))
            }
        }.getOrElse { Result(Status.FAILURE, null) }
        onResult(result)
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
