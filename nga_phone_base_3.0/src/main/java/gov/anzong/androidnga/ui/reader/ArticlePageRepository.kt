package gov.anzong.androidnga.ui.reader

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.util.ForumUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.common.util.suspendRunCatching
import gov.anzong.androidnga.ui.topic.buildTopicListUrl
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sp.phone.common.UserManagerImpl
import sp.phone.http.bean.ThreadData
import sp.phone.mvp.model.ArticleListModel
import sp.phone.mvp.model.thread.ArticleAccount
import sp.phone.mvp.model.thread.ArticleAccounts
import sp.phone.mvp.model.thread.ArticleCacheEntry
import sp.phone.mvp.model.thread.ArticleCacheReplay
import sp.phone.mvp.model.thread.ArticleCacheStore
import sp.phone.mvp.model.thread.ArticleOperation
import sp.phone.mvp.model.thread.ArticleQueryKind
import sp.phone.mvp.presenter.ArticlePageCache
import sp.phone.param.ArticleListParam
import sp.phone.param.TopicListParam
import sp.phone.replycontext.ReplyContextResolver
import sp.phone.task.LikeTask
import java.util.concurrent.ConcurrentHashMap

interface ArticleReaderEnvironment {
    fun isWebViewFallbackEnabled(): Boolean = true
    fun accountFingerprint(): String
    fun captureAccount(): ArticleAccount
    fun currentOwner(): String?
    fun userAgent(): String
    fun cookie(): String = ""
    fun retryAccounts(): List<ArticleAccount> = emptyList()
    fun isBlacklisted(authorId: String): Boolean = false
    fun toggleBlacklist(authorName: String?, authorId: String): Boolean = false
}

object DefaultArticleReaderEnvironment : ArticleReaderEnvironment {
    override fun isWebViewFallbackEnabled(): Boolean = PreferenceUtils.getData(
        ContextUtils.getString(gov.anzong.androidnga.common.R.string.pref_show_with_webview),
        true,
    )

    override fun accountFingerprint(): String = ArticleAccounts.fingerprint()
    override fun captureAccount(): ArticleAccount = ArticleAccounts.capture()
    override fun currentOwner(): String? = ArticleAccounts.currentOwner()
    override fun userAgent(): String = RetrofitHelper.getInstance().userAgent.orEmpty()
    override fun cookie(): String = UserManagerImpl.getInstance().cookie

    override fun retryAccounts(): List<ArticleAccount> = ArticleAccounts.alternatives()

    override fun isBlacklisted(authorId: String): Boolean =
        authorId.isNotBlank() && UserManagerImpl.getInstance().checkBlackList(authorId)

    override fun toggleBlacklist(authorName: String?, authorId: String): Boolean {
        val manager = UserManagerImpl.getInstance()
        if (manager.checkBlackList(authorId)) {
            manager.removeFromBlackList(authorId)
        } else {
            manager.addToBlackList(authorName.orEmpty(), authorId)
        }
        return manager.checkBlackList(authorId)
    }
}

data class VoteOutcome(val message: String, val delta: Int)

interface ArticlePageRepository {
    fun origin(): String = "https://bbs.nga.cn"
    suspend fun loadCachedPage(param: ArticleListParam, page: Int): Result<ThreadData>
    suspend fun loadScopedPage(operation: ArticleOperation): Result<ThreadData> =
        Result.failure(UnsupportedOperationException("Scoped page loading is not configured"))

    suspend fun loadCachedReplyParents(
        requestParam: ArticleListParam,
        currentPage: ThreadData,
        owner: String?,
        targets: Set<ReplyContextResolver.Target>,
    ): Map<ReplyContextResolver.Target, ReplyContextResolver.ResolvedParent> = emptyMap()

    suspend fun findBookmark(tid: Int, account: ArticleAccount): Result<Map<Int, Int>>
    suspend fun findBookmark(tid: Int, account: ArticleAccount, forceRefresh: Boolean): Result<Map<Int, Int>> =
        findBookmark(tid, account)
    suspend fun changeBookmark(tid: Int, pid: Int, removeFromPage: Int?, account: ArticleAccount): Result<String>
    suspend fun vote(tid: Int, pid: Int, isUpvote: Boolean): Result<VoteOutcome>
    suspend fun vote(tid: Int, pid: Int, isUpvote: Boolean, cookie: String?): Result<VoteOutcome> =
        vote(tid, pid, isUpvote)
    suspend fun cacheThread(param: ArticleListParam, pageData: ThreadData? = null): Result<Unit>
}

class DefaultArticlePageRepository(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val favoriteStore: FavoriteBookmarkStore = FavoriteBookmarkStore.shared,
    private val originProvider: (() -> String)? = null,
    private val activeDomainProvider: () -> String = { ForumUtils.getAvailableDomain() },
    private val isCurrentAccount: (ArticleAccount) -> Boolean = { ArticleAccounts.isCurrent(it) },
    private val favoritePageLoader: (suspend (domain: String, page: Int, headers: Map<String, String>) -> String)? = null,
    private val bookmarkPoster: (suspend (headers: Map<String, String>, fields: Map<String, String>) -> String)? = null,
) : ArticlePageRepository {
    private val articleListModel by lazy { ArticleListModel(ioDispatcher = ioDispatcher) }
    private val loadedPages = ConcurrentHashMap<Pair<Int, Int>, ThreadData>()

    override fun origin(): String = originProvider?.invoke() ?: articleListModel.getOrigin()

    override suspend fun loadCachedPage(param: ArticleListParam, page: Int): Result<ThreadData> {
        val pageParam = (param.clone() as ArticleListParam).apply {
            this.page = page.coerceAtLeast(1)
            loadCache = true
        }
        return articleListModel.loadCachePage(pageParam)
    }

    override suspend fun loadCachedReplyParents(
        requestParam: ArticleListParam,
        currentPage: ThreadData,
        owner: String?,
        targets: Set<ReplyContextResolver.Target>,
    ): Map<ReplyContextResolver.Target, ReplyContextResolver.ResolvedParent> = withContext(ioDispatcher) {
        if (targets.isEmpty() || !ArticleCacheEntry.validOwner(owner)) return@withContext emptyMap()
        if (requestParam.loadCache && (requestParam.cacheOwner == null || owner != requestParam.cacheOwner)) {
            return@withContext emptyMap()
        }
        val layout = if (requestParam.loadCache) {
            requestParam.cacheLayoutId
        } else {
            currentPage.pagingInfo?.let { info ->
                info.pageSize?.let { "${info.source.format}-$it" }
            }
        } ?: return@withContext emptyMap()
        val store = ArticleCacheStore(ContextUtils.getContext().filesDir)
        val entries = LinkedHashMap<Int, ArticleCacheEntry>()
        val available = LinkedHashMap<Int, List<Int>>()
        for (target in targets) {
            if (entries.containsKey(target.tid)) continue
            if (entries.size >= 4) break
            runCatching {
                val entry = ArticleCacheEntry(target.tid, owner, layout)
                entries[target.tid] = entry
                available[target.tid] = store.pages(entry, owner)
            }
        }
        val candidateOrder = LinkedHashSet<Pair<Int, Int>>()
        for (target in targets) {
            if (available[target.tid]?.contains(target.pageHint) == true) {
                candidateOrder.add(target.tid to target.pageHint)
            }
        }
        for ((tid, pages) in available) {
            if (requestParam.page in pages) candidateOrder.add(tid to requestParam.page)
            pages.sorted().forEach { candidateOrder.add(tid to it) }
        }
        val resolved = LinkedHashMap<ReplyContextResolver.Target, ReplyContextResolver.ResolvedParent>()
        val replay = ArticleCacheReplay()
        var readCount = 0
        for ((tid, pageNum) in candidateOrder) {
            if (readCount >= 4) break
            if (targets.none { it.tid == tid && !resolved.containsKey(it) }) continue
            val entry = entries[tid] ?: continue
            readCount++
            val cachedPage = runCatching { replay.parse(store.read(entry, pageNum, owner)) }.getOrNull() ?: continue
            val prefix = cachedPage.attachmentsPrefix ?: NgaImageHost.attachmentsPrefix()
            for (target in targets) {
                if (target.tid == tid && !resolved.containsKey(target)) {
                    ReplyContextResolver.findExactParent(cachedPage, target)?.let { row ->
                        resolved[target] = ReplyContextResolver.ResolvedParent(target, row, prefix)
                    }
                }
            }
        }
        resolved
    }

    override suspend fun loadScopedPage(operation: ArticleOperation): Result<ThreadData> =
        articleListModel.loadScopedPage(operation).onSuccess { data ->
            val tid = data.pagingInfo?.resolvedTid?.takeIf { it > 0 } ?: operation.key.query.tid
            val effectivePage = data.pagingInfo?.effectivePage ?: operation.page
            if (operation.key.query.kind == ArticleQueryKind.FULL && operation.account.owner == operation.key.owner &&
                tid > 0 && effectivePage > 0
            ) {
                loadedPages[tid to effectivePage] = data
            }
        }

    override suspend fun findBookmark(tid: Int, account: ArticleAccount): Result<Map<Int, Int>> =
        findBookmark(tid, account, forceRefresh = false)

    override suspend fun findBookmark(tid: Int, account: ArticleAccount, forceRefresh: Boolean): Result<Map<Int, Int>> =
        withContext(ioDispatcher) {
            suspendRunCatching {
                val rawDomain = origin().trimEnd('/')
                val normalizedOrigin = FavoriteBookmarkStore.normalizeOrigin(rawDomain)
                fun isContextValid(): Boolean =
                    account.owner != "guest" &&
                        isCurrentAccount(account) &&
                        FavoriteBookmarkStore.normalizeOrigin(activeDomainProvider()) == normalizedOrigin

                check(isContextValid())
                val key = FavoriteBookmarkStore.Key(account.owner, normalizedOrigin)
                val headers = mapOf("Cookie" to account.cookieHeader())
                val request = TopicListParam().apply { favor = 1 }
                val index = favoriteStore.getOrLoad(
                    key = key,
                    forceRefresh = forceRefresh,
                    shouldCommit = ::isContextValid,
                ) {
                    loadFavoriteIndex { page ->
                        check(isContextValid())
                        val loader = favoritePageLoader
                        if (loader != null) {
                            loader(rawDomain, page, headers)
                        } else {
                            RetrofitHelper.getInstance().serviceKt.getString(
                                buildTopicListUrl(rawDomain, page, request),
                                headers,
                            )
                        }
                    }
                }
                check(isContextValid())
                index[tid].orEmpty()
            }
        }

    override suspend fun changeBookmark(tid: Int, pid: Int, removeFromPage: Int?, account: ArticleAccount): Result<String> =
        withContext(ioDispatcher) {
            suspendRunCatching {
                val normalizedOrigin = FavoriteBookmarkStore.normalizeOrigin(origin())
                fun isContextValid(): Boolean =
                    account.owner != "guest" &&
                        isCurrentAccount(account) &&
                        FavoriteBookmarkStore.normalizeOrigin(activeDomainProvider()) == normalizedOrigin

                check(isContextValid())
                val key = FavoriteBookmarkStore.Key(account.owner, normalizedOrigin)
                val effectiveRemoveFromPage = if (removeFromPage != null && favoriteStore.arePagesDirty(key)) {
                    findBookmark(tid, account, forceRefresh = true).getOrThrow()[pid] ?: error("无法确认收藏状态")
                } else {
                    removeFromPage
                }
                check(isContextValid())
                val headers = mapOf("Cookie" to account.cookieHeader())
                val fields = bookmarkFields(tid, pid, effectiveRemoveFromPage)
                val body = bookmarkPoster?.invoke(headers, fields)
                    ?: RetrofitHelper.getInstance().serviceKt.postString(headerMap = headers, fieldMap = fields)
                val receipt = bookmarkReceipt(body)
                if (isContextValid()) {
                    favoriteStore.applyMutation(key, tid, pid, added = removeFromPage == null)
                } else {
                    favoriteStore.invalidate(account.owner)
                }
                receipt
            }
        }

    override suspend fun vote(tid: Int, pid: Int, isUpvote: Boolean): Result<VoteOutcome> =
        vote(tid, pid, isUpvote, null)

    override suspend fun vote(tid: Int, pid: Int, isUpvote: Boolean, cookie: String?): Result<VoteOutcome> =
        withContext(ioDispatcher) {
            suspendRunCatching {
                val fields = mapOf(
                    "__lib" to "topic_recommend", "__act" to "add", "raw" to "3", "__output" to "8",
                    "value" to (if (isUpvote) LikeTask.SUPPORT else LikeTask.OPPOSE).toString(),
                    "tid" to tid.toString(), "pid" to pid.toString(),
                )
                val effectiveCookie = cookie?.takeIf { it.isNotBlank() } ?: UserManagerImpl.getInstance().cookie
                val headers = if (effectiveCookie.isNotBlank()) mapOf("Cookie" to effectiveCookie) else emptyMap()
                val payload = RetrofitHelper.getInstance().serviceKt.postString(headerMap = headers, fieldMap = fields)
                val delta = LikeTask.decodeDelta(payload)
                val message = runCatching { LikeTask.decodeResult(payload) }.getOrNull()?.trim()
                if (delta != null && !message.isNullOrEmpty()) VoteOutcome(message, delta)
                else throw IllegalStateException(message?.ifEmpty { null } ?: "投票失败")
            }
        }

    override suspend fun cacheThread(param: ArticleListParam, pageData: ThreadData?): Result<Unit> {
        val pageParam = (param.clone() as ArticleListParam).apply { page = page.coerceAtLeast(1) }
        if (!ArticlePageCache.isCacheableContext(pageParam)) return Result.failure(IllegalArgumentException("当前页面不支持缓存"))
        val data = pageData
            ?: loadedPages[pageParam.tid to pageParam.page]
            ?: return Result.failure(IllegalStateException("页面数据不完整，无法缓存"))
        val cacheParam = ArticlePageCache.prepare(pageParam, data)
            ?: return Result.failure(IllegalStateException("页面数据不完整，无法缓存"))
        return articleListModel.cachePage(cacheParam, data)
    }
}
