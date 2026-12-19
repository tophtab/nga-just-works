package sp.phone.mvp.model

import android.content.Context
import android.net.Uri
import gov.anzong.androidnga.http.OnHttpCallBack
import gov.anzong.androidnga.ui.topic.TopicListRepository
import gov.anzong.androidnga.ui.topic.TopicRepoResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.mvp.contract.TopicListContract
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.mvp.model.thread.ArticleAccounts
import sp.phone.mvp.model.thread.LegacyArticleCacheArchive
import sp.phone.param.TopicListParam
import java.io.IOException
import java.util.Objects

/**
 * Coroutines-backed implementation of [TopicListContract.Model] delegating network, parsing, and
 * cache operations to [TopicListRepository].
 */
open class TopicListModel @JvmOverloads constructor(
    private val repository: TopicListRepository = TopicListRepository(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : BaseModel(), TopicListContract.Model {

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)

    private var cacheSequence: Long = 0L

    override fun detach() {
        scope.coroutineContext.cancelChildren()
        super.detach()
    }

    private fun <T> launchRepo(
        callBack: OnHttpCallBack<T>,
        shouldDeliver: () -> Boolean = { true },
        block: suspend () -> TopicRepoResult<T>,
    ) {
        scope.launch {
            val result = withContext(ioDispatcher) { block() }
            if (!shouldDeliver()) return@launch
            when (result) {
                is TopicRepoResult.Success -> callBack.onSuccess(result.data)
                is TopicRepoResult.Failure -> callBack.onError(result.message)
            }
        }
    }

    override fun loadCache(callBack: OnHttpCallBack<TopicListInfo>) {
        val sequence = ++cacheSequence
        val owner = ArticleAccounts.currentOwner()
        launchRepo(
            callBack = callBack,
            shouldDeliver = { sequence == cacheSequence && Objects.equals(owner, ArticleAccounts.currentOwner()) },
        ) { repository.loadCache(owner) }
    }

    override fun removeTopic(info: ThreadPageInfo, callBack: OnHttpCallBack<String>) {
        launchRepo(callBack) { repository.removeFavoriteTopic(info) }
    }

    override fun loadTopicList(
        page: Int,
        param: TopicListParam,
        callBack: OnHttpCallBack<TopicListInfo>,
    ) {
        launchRepo(callBack) { repository.loadTopicList(page, param) }
    }

    override fun loadTwentyFourList(
        param: TopicListParam,
        callBack: OnHttpCallBack<TopicListInfo>,
        totalPage: Int,
    ) {
        launchRepo(callBack) { repository.loadTwentyFourList(param, totalPage) }
    }

    override fun removeCacheTopic(info: ThreadPageInfo, callBack: OnHttpCallBack<String>) {
        val owner = ArticleAccounts.currentOwner()
        launchRepo(
            callBack = callBack,
            shouldDeliver = { Objects.equals(owner, ArticleAccounts.currentOwner()) },
        ) {
            // Re-read currentOwner() on IO so an account switch aborts deletion on disk.
            repository.removeCacheTopic(info, ArticleAccounts.currentOwner())
        }
    }

    fun importCacheArchive(
        context: Context,
        uri: Uri,
        onSuccess: Runnable,
        onError: Runnable,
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
            } catch (_: Exception) {
                false
            }
            if (succeeded) onSuccess.run() else onError.run()
        }
    }
}
