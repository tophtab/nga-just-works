package gov.anzong.androidnga.activity

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.justwen.androidnga.base.router.AppRouter
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.base.util.DeviceUtils
import gov.anzong.androidnga.base.util.ShareUtils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.core.ast.AttachmentItem
import gov.anzong.androidnga.core.ast.LinkKind
import gov.anzong.androidnga.gallery.ImageZoomActivity
import gov.anzong.androidnga.ui.reader.ArticleFloorItem
import gov.anzong.androidnga.ui.reader.ArticlePageState
import gov.anzong.androidnga.ui.reader.ArticleReaderCallbacks
import gov.anzong.androidnga.ui.reader.ArticleReaderEvent
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModel
import gov.anzong.androidnga.ui.reader.articleReaderComposeView
import gov.anzong.androidnga.ui.reader.bodyFontSizeFromZoom
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import sp.phone.ai.summary.FloorSummaryInput
import sp.phone.common.PhoneConfiguration
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.thread.ArticleAccounts
import sp.phone.mvp.model.thread.ArticleCacheEntry
import sp.phone.mvp.model.thread.ArticleCacheStore
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.param.ArticleLinkParser
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey
import sp.phone.task.TaskCoroutineBridge
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.dialog.AiSummaryDialog
import sp.phone.ui.fragment.dialog.AvatarDialogFragment
import sp.phone.ui.fragment.dialog.BaseDialogFragment
import sp.phone.ui.fragment.dialog.VoteDialogHost
import sp.phone.util.FunctionUtils
import sp.phone.util.StringUtils
import java.net.URLDecoder

/** Reads one validated cache entry; its tabs always carry actual stored page numbers. */
class ArticleCacheActivity : BaseActivity() {

    private var requestParam: ArticleListParam? = null
    private var entry: ArticleCacheEntry? = null
    private var cacheLoad: Job? = null
    private var readerViewModel: ArticleReaderViewModel? = null
    private var aiSummaryDialog: AiSummaryDialog? = null

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        setComposeEnabled(true)
        requestParam = intent.getParcelableExtra(ParamKey.KEY_PARAM)
        super.onCreate(savedInstanceState)
        val param = requestParam
        if (param == null || !param.loadCache || param.pid != 0 ||
            param.authorId != 0 || param.searchPost != 0
        ) {
            finish()
            return
        }
        val parsedEntry = try {
            ArticleCacheEntry.from(param).also { entry = it }
        } catch (_: IllegalArgumentException) {
            finish()
            return
        }
        if (!ownerMatches()) {
            finish()
            return
        }
        title = param.title
        cacheLoad = TaskCoroutineBridge.runAsync(
            work = { ArticleCacheStore(filesDir).pages(parsedEntry, ArticleAccounts.currentOwner()) },
            onResult = { pages ->
                if (!isFinishing && !isDestroyed && ownerMatches()) {
                    if (pages.isEmpty()) failLoad() else initViews(pages)
                }
            },
            onError = {
                if (!isFinishing && !isDestroyed) failLoad()
            },
        )
    }

    private fun ownerMatches(): Boolean {
        val current = entry
        return current != null && (current.owner == null || current.owner == ArticleAccounts.currentOwner())
    }

    private fun failLoad() {
        ToastUtils.error("读取缓存失败！")
        finish()
    }

    private fun initViews(pages: List<Int>) {
        val param = requestParam ?: return
        val viewModel = ViewModelProvider(this)[ArticleReaderViewModel::class.java].also { readerViewModel = it }
        val config = PhoneConfiguration.getInstance()
        val isDark = ThemeManager.getInstance().isNightMode()

        viewModel.initializeCached(
            param = param,
            pages = pages,
            initialTitle = param.title.orEmpty(),
            fontSizeSp = bodyFontSizeFromZoom(config.webViewTextZoom),
            showImages = config.isImageLoadEnabled(),
            showAvatars = config.isAvatarLoadEnabled(DeviceUtils.isWifiConnected(this)),
            showSignatures = config.isShowSignature(),
            isMiuixStyle = isMiuixPage(),
            isDark = isDark,
            webViewTextZoom = config.webViewTextZoom,
            avatarSizePx = config.avatarSize,
            emoticonSizePx = config.emoticonSize,
        )
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) viewModel.onReaderResumed()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.events.collect { event ->
                    when (event) {
                        is ArticleReaderEvent.ShowMessage -> ToastUtils.showToast(event.message)
                        else -> Unit
                    }
                }
            }
        }

        val callbacks = ArticleReaderCallbacks(
            onBack = { navigateBackFromReaderToolbar() },
            onTitleClick = {
                val t = viewModel.uiState.value.title.ifBlank { param.title.orEmpty() }
                if (t.isNotBlank()) FunctionUtils.copyToClipboard(this, t)
            },
            onPageSelected = { page -> viewModel.selectPage(page) },
            onRefreshPage = { page -> viewModel.selectPage(page, forceRefresh = true) },
            onToggleBanAuthor = { viewModel.toggleBanUser(it) },
            onAiSummaryFloor = { floor -> openFloorAiSummary(floor, viewModel) },
            onOpenVoteDialog = { floor -> VoteDialogHost.show(this, floor.row) },
            onAuthorClick = ::openUserProfile,
            onAvatarClick = ::openAvatarDialog,
            onImageClick = ::openImageGallery,
            onCopyFloorText = { floor ->
                val raw = floor.row.content.orEmpty()
                val text = (StringUtils.unEscapeHtml(raw) ?: raw)
                    .replace("<br/>", "\n")
                    .replace("<br>", "\n")
                FunctionUtils.copyToClipboard(this, text)
            },
            onShareFloor = { floor ->
                val host = Utils.getNGAHost().trimEnd('/')
                val tid = floor.tid.takeIf { it > 0 } ?: param.tid
                val url = if (floor.pid > 0) "$host/read.php?pid=${floor.pid}" else "$host/read.php?tid=$tid"
                val subject = viewModel.uiState.value.title.ifBlank { param.title.orEmpty() }
                val body = buildString {
                    if (subject.isNotBlank()) {
                        append("《").append(subject).append("》")
                        if (floor.floorLabel.isNotBlank()) append(" [").append(floor.floorLabel).append("]")
                        append(" - 艾泽拉斯国家地理论坛，地址：")
                    }
                    append(url).append(" (分享自 NGA Just Works)")
                }
                ShareUtils.shareText(this, getString(R.string.share), body)
            },
            onQuoteJump = { pid, tid ->
                val pidInt = pid?.trim()?.toIntOrNull() ?: 0
                val tidInt = tid?.trim()?.toIntOrNull() ?: 0
                val loadedPage = if (pidInt > 0 && (tidInt == 0 || tidInt == param.tid)) {
                    viewModel.uiState.value.pages.entries.firstOrNull { (_, pageState) ->
                        pageState is ArticlePageState.Content && pageState.floors.any { it.pid == pidInt }
                    }?.key
                } else null
                if (loadedPage != null) {
                    viewModel.jumpToAnchor(loadedPage, pid = pidInt)
                } else if (pidInt > 0 || tidInt > 0) {
                    startActivity(Intent(this, ArticleListActivity::class.java).apply {
                        putExtra(ParamKey.KEY_PARAM, ArticleListParam().apply {
                            this.tid = if (tidInt > 0) tidInt else if (pidInt > 0) 0 else param.tid
                            this.pid = pidInt
                            this.page = 1
                        })
                        putExtra("fromreplyactivity", 1)
                    })
                }
            },
            onLinkClick = { url, kind -> openLink(url, kind) },
            onAttachmentClick = ::handleAttachmentClick,
            onAudioClick = { url, _ -> openLink(url, LinkKind.Web) },
            onVideoClick = { url, _ -> openLink(url, LinkKind.Web) },
            onAnchorConsumed = { viewModel.consumePendingAnchor(it) },
        )

        setContentView(
            articleReaderComposeView(
                context = this,
                activity = this,
                stateFlow = viewModel.uiState,
                authorLocationsFlow = viewModel.authorLocations,
                currentUserIdProvider = { UserManagerImpl.getInstance().activeUser?.userId },
                callbacks = callbacks,
            ),
        )
    }

    private fun openFloorAiSummary(floor: ArticleFloorItem, viewModel: ArticleReaderViewModel) {
        val threadTitle = viewModel.uiState.value.title.ifBlank { requestParam?.title.orEmpty() }
        val input = try {
            FloorSummaryInput.fromRow(threadTitle, floor.row)
        } catch (e: IllegalArgumentException) {
            ToastUtils.info(e.message ?: "无法总结当前楼层")
            return
        }
        aiSummaryDialog?.dismiss()
        aiSummaryDialog = AiSummaryDialog.showFloor(this, input) {
            if (isFinishing || isDestroyed) null else input.target
        }
    }

    private fun openAvatarDialog(floor: ArticleFloorItem) {
        if (floor.isAnonymous) {
            ToastUtils.showToast("这白痴匿名了,神马都看不到")
            return
        }
        if (!ArticleRowPresentation.hasUser(floor.row)) return
        val url = floor.avatarUrl
        if (!url.isNullOrBlank()) {
            val bundle = Bundle().apply {
                putString("name", floor.authorName)
                putString("url", url)
            }
            BaseDialogFragment.show(supportFragmentManager, bundle, AvatarDialogFragment::class.java)
        } else {
            openUserProfile(floor.authorId, floor.authorName)
        }
    }

    private fun handleAttachmentClick(attachment: AttachmentItem) {
        val url = attachment.fullUrl.ifBlank { attachment.url }
        if (url.isBlank()) return
        if (attachment.isImage) openImageGallery(url, listOf(url)) else openLink(url, LinkKind.Web)
    }

    private fun openImageGallery(fullUrl: String, allImages: List<String>) {
        val urls = if (allImages.isNotEmpty()) allImages else listOf(fullUrl)
        startActivity(Intent(this, ImageZoomActivity::class.java).apply {
            putExtra(ImageZoomActivity.KEY_GALLERY_URLS, urls.toTypedArray())
            putExtra(ImageZoomActivity.KEY_GALLERY_CUR_URL, fullUrl)
        })
    }

    private fun openUserProfile(uid: String?, username: String?) {
        val cleanUid = uid?.trim()?.takeIf { it.isNotEmpty() && it != "0" && it != "-1" }
        val cleanName = username?.trim()?.takeIf(String::isNotEmpty)
        when {
            cleanUid != null -> AppRouter.build(ARouterConstants.ACTIVITY_PROFILE).withString("mode", "uid").withString("uid", cleanUid).navigation(this)
            cleanName != null -> AppRouter.build(ARouterConstants.ACTIVITY_PROFILE).withString("mode", "username").withString("username", cleanName).navigation(this)
            else -> ToastUtils.info("这白痴匿名了,神马都看不到")
        }
    }

    private fun openLink(url: String, kind: LinkKind) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return
        val targetUrl = when {
            listOf("http://", "https://", "market://", "nga://").any { trimmed.startsWith(it, ignoreCase = true) } -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> Utils.getNGAHost().trimEnd('/') + trimmed
            else -> "https://$trimmed"
        }
        ArticleLinkParser.parse(targetUrl)?.let { parsed ->
            startActivity(Intent(this, ArticleListActivity::class.java).apply {
                putExtra(ParamKey.KEY_PARAM, parsed)
                putExtra("fromreplyactivity", 1)
            })
            return
        }
        if (ArticleLinkParser.isThreadListUrl(targetUrl)) {
            startActivity(Intent(this, TopicListActivity::class.java).setData(Uri.parse(targetUrl)))
            return
        }
        ArticleLinkParser.parseUserProfileQuery(targetUrl)?.let { (uid, username) ->
            openUserProfile(uid, username)
            return
        }
        if (kind == LinkKind.User) {
            val uri = runCatching { Uri.parse(targetUrl) }.getOrNull()
            val uid = uri?.getQueryParameter("uid")
            val username = uri?.getQueryParameter("username")?.let { runCatching { URLDecoder.decode(it, "utf-8") }.getOrDefault(it) }
            if (!uid.isNullOrBlank() || !username.isNullOrBlank()) {
                openUserProfile(uid, username)
                return
            }
        }
        if (ArticleLinkParser.isImageUrl(targetUrl)) {
            val pageImages = readerViewModel?.uiState?.value?.let { state ->
                (state.pages[state.currentPage] as? ArticlePageState.Content)
                    ?.floors?.flatMap { it.allImageUrls }?.distinct().orEmpty()
            }.orEmpty()
            openImageGallery(targetUrl, if (targetUrl in pageImages) pageImages else listOf(targetUrl))
            return
        }
        val uri = Uri.parse(targetUrl)
        val intent = if (kind == LinkKind.Post || kind == LinkKind.Topic) {
            Intent(this, ArticleListActivity::class.java).apply {
                data = uri
                putExtra("fromreplyactivity", 1)
            }
        } else {
            Intent(Intent.ACTION_VIEW, uri)
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            ToastUtils.error("无法打开链接")
        }
    }

    override fun isMiuixPage(): Boolean = isMiuixStyle

    override fun onResume() {
        super.onResume()
        if (entry != null && !ownerMatches()) {
            finish()
            return
        }
        readerViewModel?.let { vm ->
            vm.onReaderResumed()
            val config = PhoneConfiguration.getInstance()
            vm.updateDisplayPrefs(
                fontSizeSp = bodyFontSizeFromZoom(config.webViewTextZoom),
                showImages = config.isImageLoadEnabled(),
                showAvatars = config.isAvatarLoadEnabled(DeviceUtils.isWifiConnected(this)),
                showSignatures = config.isShowSignature(),
                isDark = ThemeManager.getInstance().isNightMode(),
                webViewTextZoom = config.webViewTextZoom,
                avatarSizePx = config.avatarSize,
                emoticonSizePx = config.emoticonSize,
            )
        }
    }

    override fun onPause() {
        readerViewModel?.onReaderPaused()
        aiSummaryDialog?.dismiss()
        aiSummaryDialog = null
        super.onPause()
    }

    override fun onDestroy() {
        aiSummaryDialog?.dismiss()
        aiSummaryDialog = null
        cacheLoad?.cancel()
        super.onDestroy()
    }
}
