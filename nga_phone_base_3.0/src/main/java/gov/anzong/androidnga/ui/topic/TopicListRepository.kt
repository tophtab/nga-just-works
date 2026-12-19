package gov.anzong.androidnga.ui.topic

import android.content.Context
import android.net.Uri
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.util.ForumUtils
import gov.anzong.androidnga.common.util.NLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.mvp.model.convert.ErrorConvertFactory
import sp.phone.mvp.model.convert.TopicConvertFactory
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.mvp.model.thread.ArticleCacheStore
import sp.phone.mvp.model.thread.LegacyArticleCacheArchive
import sp.phone.param.TopicListParam
import sp.phone.util.StringUtils
import java.io.File
import java.io.IOException
import java.io.UnsupportedEncodingException
import java.net.URLEncoder

sealed interface TopicRepoResult<out T> {
    data class Success<T>(val data: T) : TopicRepoResult<T>
    data class Failure(val message: String) : TopicRepoResult<Nothing>
}

fun buildTopicListUrl(
    domain: String,
    page: Int,
    requestInfo: TopicListParam,
): String {
    val jsonUri = StringBuilder("$domain/thread.php?")
    if (requestInfo.authorId != 0) {
        jsonUri.append("authorid=").append(requestInfo.authorId).append("&")
    }
    if (requestInfo.searchPost != 0) {
        jsonUri.append("searchpost=").append(requestInfo.searchPost).append("&")
    }
    if (requestInfo.favor != 0) {
        jsonUri.append("favor=").append(requestInfo.favor).append("&")
    }
    if (requestInfo.content != 0) {
        jsonUri.append("content=").append(requestInfo.content).append("&")
    }

    if (!StringUtils.isEmpty(requestInfo.author)) {
        try {
            if (requestInfo.author.endsWith("&searchpost=1")) {
                jsonUri.append("author=")
                    .append(URLEncoder.encode(requestInfo.author.substring(0, requestInfo.author.length - 13), "GBK"))
                    .append("&searchpost=1&")
            } else {
                jsonUri.append("author=")
                    .append(URLEncoder.encode(requestInfo.author, "GBK"))
                    .append("&")
            }
        } catch (e: UnsupportedEncodingException) {
            NLog.e("buildTopicListUrl encode error: ${e.message}")
        }
    } else {
        if (requestInfo.stid != 0) {
            jsonUri.append("stid=").append(requestInfo.stid).append("&")
        } else if (requestInfo.fid != 0) {
            jsonUri.append("fid=").append(requestInfo.fid).append("&")
        }
        if (!StringUtils.isEmpty(requestInfo.key)) {
            jsonUri.append("key=").append(StringUtils.encodeUrl(requestInfo.key, "UTF-8")).append("&")
        }
        if (!StringUtils.isEmpty(requestInfo.fidGroup)) {
            jsonUri.append("fidgroup=").append(requestInfo.fidGroup).append("&")
        }
    }
    jsonUri.append("page=").append(page).append("&lite=js&noprefix")
    if (requestInfo.recommend == 1) {
        jsonUri.append("&recommend=1&order_by=postdatedesc&user=1")
    }
    return jsonUri.toString()
}

class TopicListRepository(
    private val domainProvider: () -> String = { ForumUtils.getAvailableDomain() },
    private val getString: suspend (String) -> String = { url ->
        RetrofitHelper.getInstance().serviceKt.getString(url)
    },
    private val postForm: suspend (Map<String, String>) -> String = { fields ->
        RetrofitHelper.getInstance().serviceKt.post(fieldMap = fields)
    },
    private val filesDirProvider: () -> File = { ContextUtils.getContext().filesDir },
    private val convertFactory: TopicConvertFactory = TopicConvertFactory(),
    private val errorMapper: (Throwable) -> String = { ErrorConvertFactory.getErrorMessage(it) },
    private val bodyErrorMapper: (String) -> String = { ErrorConvertFactory.getErrorMessage(it) },
) {

    suspend fun loadTopicList(page: Int, param: TopicListParam): TopicRepoResult<TopicListInfo> = try {
        val url = buildTopicListUrl(domainProvider(), page, param)
        val js = getString(url)
        val result = convertFactory.getTopicListInfo(js, page)
        if (result != null) {
            TopicRepoResult.Success(result)
        } else {
            TopicRepoResult.Failure(bodyErrorMapper(js))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        TopicRepoResult.Failure(errorMapper(e))
    }

    /**
     * Loads pages 1..[totalPage] sequentially and merges them atomically.
     * A failed page never publishes a partially merged replacement ranking.
     */
    suspend fun loadTwentyFourList(
        param: TopicListParam,
        totalPage: Int,
    ): TopicRepoResult<TopicListInfo> = try {
        val pages = ArrayList<TopicListInfo>(totalPage.coerceAtLeast(0))
        val domain = domainProvider()
        for (page in 1..totalPage) {
            val js = getString(buildTopicListUrl(domain, page, param))
            val parsed = convertFactory.getTopicListInfo(js, 0)
                ?: return TopicRepoResult.Failure(bodyErrorMapper(js))
            pages.add(parsed)
        }
        val merged = TopicListInfo()
        for (pageInfo in pages) {
            if (merged.name == null) {
                merged.name = pageInfo.name
                merged.subBoardList.addAll(pageInfo.subBoardList)
            }
            merged.curTime = maxOf(merged.curTime, pageInfo.curTime)
            merged.threadPageList.addAll(pageInfo.threadPageList)
        }
        TopicRepoResult.Success(merged)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        TopicRepoResult.Failure(errorMapper(e))
    }

    suspend fun removeFavoriteTopic(info: ThreadPageInfo): TopicRepoResult<String> = try {
        val tidArray = if (info.pid != 0) "${info.tid}_${info.pid}" else info.tid.toString()
        val fields = linkedMapOf(
            "__lib" to "topic_favor",
            "__act" to "topic_favor",
            "__output" to "8",
            "action" to "del",
            "page" to info.page.toString(),
            "tidarray" to tidArray,
        )
        val response = postForm(fields)
        if (response.contains("操作成功")) {
            TopicRepoResult.Success("操作成功！")
        } else {
            TopicRepoResult.Failure("操作失败!")
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        TopicRepoResult.Failure("移出收藏失败，请检查网络后重试")
    }

    fun loadCache(owner: String?): TopicRepoResult<TopicListInfo> = try {
        val list = TopicListInfo()
        for (record in ArticleCacheStore(filesDirProvider()).list(owner)) {
            list.addThreadPage(record.asThreadInfo())
        }
        TopicRepoResult.Success(list)
    } catch (_: Throwable) {
        TopicRepoResult.Failure("读取缓存失败！")
    }

    fun removeCacheTopic(info: ThreadPageInfo, owner: String?): TopicRepoResult<String> = try {
        val entry = info.cacheEntry ?: throw IOException("Missing cache handle")
        ArticleCacheStore(filesDirProvider()).delete(entry, owner)
        TopicRepoResult.Success("删除成功！")
    } catch (_: Throwable) {
        TopicRepoResult.Failure("删除失败！")
    }
}

object TopicCacheImporter {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @JvmStatic
    @JvmOverloads
    fun importArchive(
        context: Context,
        uri: Uri,
        onSuccess: Runnable,
        onError: Runnable,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) {
        scope.launch {
            val succeeded = try {
                withContext(ioDispatcher) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        LegacyArticleCacheArchive.importArchive(input, context.filesDir)
                    } ?: throw IOException("Missing archive")
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                false
            }
            if (succeeded) onSuccess.run() else onError.run()
        }
    }
}
