package sp.phone.mvp.model

import gov.anzong.androidnga.http.OnHttpCallBack
import gov.anzong.androidnga.ui.topic.TopicListRepository
import gov.anzong.androidnga.ui.topic.TopicRepoResult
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
import sp.phone.param.TopicListParam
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

    override fun loadCache(callBack: OnHttpCallBack<TopicListInfo>) {
        val sequence = ++cacheSequence
        val owner = ArticleAccounts.currentOwner()
        scope.launch {
            val result = withContext(ioDispatcher) { repository.loadCache(owner) }
            if (sequence != cacheSequence || !Objects.equals(owner, ArticleAccounts.currentOwner())) {
                return@launch
            }
            when (result) {
                is TopicRepoResult.Success -> callBack.onSuccess(result.data)
                is TopicRepoResult.Failure -> callBack.onError(result.message)
            }
        }
    }

    override fun removeTopic(info: ThreadPageInfo, callBack: OnHttpCallBack<String>) {
        scope.launch {
            val result = withContext(ioDispatcher) { repository.removeFavoriteTopic(info) }
            when (result) {
                is TopicRepoResult.Success -> callBack.onSuccess(result.data)
                is TopicRepoResult.Failure -> callBack.onError(result.message)
            }
        }
    }

    override fun loadTopicList(
        page: Int,
        param: TopicListParam,
        callBack: OnHttpCallBack<TopicListInfo>,
    ) {
        scope.launch {
            val result = withContext(ioDispatcher) { repository.loadTopicList(page, param) }
            when (result) {
                is TopicRepoResult.Success -> callBack.onSuccess(result.data)
                is TopicRepoResult.Failure -> callBack.onError(result.message)
            }
        }
    }

    override fun loadTwentyFourList(
        param: TopicListParam,
        callBack: OnHttpCallBack<TopicListInfo>,
        totalPage: Int,
    ) {
        scope.launch {
            val result = withContext(ioDispatcher) { repository.loadTwentyFourList(param, totalPage) }
            when (result) {
                is TopicRepoResult.Success -> callBack.onSuccess(result.data)
                is TopicRepoResult.Failure -> callBack.onError(result.message)
            }
        }
    }

    override fun removeCacheTopic(info: ThreadPageInfo, callBack: OnHttpCallBack<String>) {
        val owner = ArticleAccounts.currentOwner()
        scope.launch {
            val result = withContext(ioDispatcher) { repository.removeCacheTopic(info, owner) }
            if (!Objects.equals(owner, ArticleAccounts.currentOwner())) {
                return@launch
            }
            when (result) {
                is TopicRepoResult.Success -> callBack.onSuccess(result.data)
                is TopicRepoResult.Failure -> callBack.onError(result.message)
            }
        }
    }
}
