package sp.phone.ui.fragment

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.justwen.androidnga.base.activity.ARouterConstants as BaseRouterConstants
import com.justwen.androidnga.base.router.AppRouter
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.activity.BaseActivity
import gov.anzong.androidnga.activity.fragment.ForumWebFragment
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.base.util.DeviceUtils
import gov.anzong.androidnga.base.util.ShareUtils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.core.ast.AttachmentItem
import gov.anzong.androidnga.core.ast.LinkKind
import gov.anzong.androidnga.gallery.ImageZoomActivity
import gov.anzong.androidnga.ui.reader.ArticleFloorItem
import gov.anzong.androidnga.ui.reader.BookmarkCommand
import gov.anzong.androidnga.ui.reader.ArticlePageState
import gov.anzong.androidnga.ui.reader.ArticleReaderCallbacks
import gov.anzong.androidnga.ui.reader.ArticleReaderEvent
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModel
import gov.anzong.androidnga.ui.reader.ReaderBookmark
import gov.anzong.androidnga.ui.reader.articleReaderComposeView
import gov.anzong.androidnga.ui.reader.bodyFontSizeFromZoom
import kotlinx.coroutines.launch
import sp.phone.ai.summary.FloorSummaryInput
import sp.phone.common.PhoneConfiguration
import sp.phone.common.UserManagerImpl
import sp.phone.http.bean.ThreadData
import sp.phone.mvp.model.thread.ArticleNavigation
import sp.phone.mvp.model.thread.ArticleQuery
import sp.phone.mvp.model.thread.ArticleQuote
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.mvp.presenter.ArticlePageCache
import sp.phone.mvp.viewmodel.ArticleShareViewModel
import sp.phone.param.ArticleLinkParser
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey
import sp.phone.param.PostParam
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.dialog.AiSummaryDialog
import sp.phone.ui.fragment.dialog.AvatarDialogFragment
import sp.phone.ui.fragment.dialog.BaseDialogFragment
import sp.phone.ui.fragment.dialog.GotoDialogFragment
import sp.phone.ui.fragment.dialog.PostCommentDialogFragment
import sp.phone.ui.fragment.dialog.VoteDialogHost
import sp.phone.util.ARouterUtils
import sp.phone.util.ActivityUtils
import sp.phone.util.FunctionUtils
import sp.phone.util.StringUtils
import java.net.URLDecoder

internal fun Menu.bindReaderBookmark(bookmark: ReaderBookmark, label: (Int) -> String) {
    val saved = bookmark.command(0) == BookmarkCommand.Remove
    findItem(R.id.menu_add_bookmark)?.apply {
        isVisible = !saved
        isEnabled = !saved && bookmark.enabled
        title = label(when {
            bookmark.needsLogin -> R.string.reader_bookmark_login
            bookmark.failed -> R.string.reader_bookmark_retry
            bookmark.page == null -> R.string.reader_bookmark_loading
            else -> R.string.bookmark
        })
    }
    findItem(R.id.menu_remove_bookmark)?.apply {
        isVisible = saved
        isEnabled = saved && bookmark.enabled
    }
}

open class ArticleTabFragment : BaseFragment(), MiuixFragment {
    protected lateinit var readerViewModel: ArticleReaderViewModel
        private set
    protected lateinit var requestParam: ArticleListParam
        private set
    private var postCommentResultKey = ""
    private var aiSummaryDialog: AiSummaryDialog? = null
    protected val shareViewModel: ArticleShareViewModel
        get() = ViewModelProvider(requireActivity())[ArticleShareViewModel::class.java]

    protected open val isSingleReplyMode: Boolean
        get() = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        requestParam = arguments?.getParcelable(ParamKey.KEY_PARAM) ?: ArticleListParam()
        requestParam.page = maxOf(1, requestParam.page)
        shareViewModel.initializeReader(requestParam)
        readerViewModel = ViewModelProvider(this)[ArticleReaderViewModel::class.java]

        val prefs = readDisplayPrefs()
        val isDark = ThemeManager.getInstance().isNightMode()
        if (readerViewModel.uiState.value.requestParam.readerGeneration == 0L) {
            readerViewModel.initialize(
                param = requestParam,
                initialTitle = requestParam.title.orEmpty(),
                fontSizeSp = prefs.fontSizeSp,
                showImages = prefs.showImages,
                showAvatars = prefs.showAvatars,
                showSignatures = prefs.showSignatures,
                isMiuixStyle = isMiuixHost(activity),
                isDark = isDark,
                webViewTextZoom = prefs.webViewTextZoom,
                avatarSizePx = prefs.avatarSizePx,
                emoticonSizePx = prefs.emoticonSizePx,
                isSingleReplyMode = isSingleReplyMode,
            )
        } else {
            readerViewModel.updateDisplayPrefs(
                fontSizeSp = prefs.fontSizeSp,
                showImages = prefs.showImages,
                showAvatars = prefs.showAvatars,
                showSignatures = prefs.showSignatures,
                isDark = isDark,
                webViewTextZoom = prefs.webViewTextZoom,
                avatarSizePx = prefs.avatarSizePx,
                emoticonSizePx = prefs.emoticonSizePx,
            )
        }
        if (!requestParam.loadCache) {
            val generation = readerViewModel.uiState.value.requestParam.readerGeneration
            postCommentResultKey = "post_comment:${requestParam.tid}:${requestParam.page}:$generation"
            requireActivity().supportFragmentManager.setFragmentResultListener(postCommentResultKey, this) { _, result ->
                val tid = result.getInt(PostParam.EXTRA_REPLY_REFRESH_TID, 0)
                if (tid > 0 && tid == currentTid()) {
                    val refreshEnabled = PhoneConfiguration.getInstance().needUpdateAfterPost()
                    shareViewModel.handleReplySuccess(tid, readerViewModel.uiState.value.currentPage, refreshEnabled)
                    readerViewModel.handleReplySuccess(tid, refreshEnabled)
                }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        articleReaderComposeView(
            requireContext(), requireActivity(), readerViewModel.uiState, readerViewModel.authorLocations,
            { UserManagerImpl.getInstance().activeUser?.userId }, buildCallbacks(),
        )

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().addMenuProvider(createMenuProvider(), viewLifecycleOwner, Lifecycle.State.RESUMED)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { readerViewModel.events.collect(::handleReaderEvent) }
                launch {
                    var lastTitle = ""
                    var lastMenuKey = Triple(-1, -1, false)
                    var lastBookmark: ReaderBookmark? = null
                    readerViewModel.uiState.collect { state ->
                        if (state.title.isNotBlank() && state.title != lastTitle) {
                            lastTitle = state.title
                            activity?.title = state.title
                        }
                        val menuKey = Triple(state.totalPages, state.currentPage, state.pages[state.currentPage] is ArticlePageState.Content)
                        if (menuKey != lastMenuKey || lastBookmark != state.bookmark) {
                            lastMenuKey = menuKey
                            lastBookmark = state.bookmark
                            activity?.invalidateOptionsMenu()
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        shareViewModel.replyNavigation.onReaderResumed()
        readerViewModel.onReaderResumed()
        val prefs = readDisplayPrefs()
        readerViewModel.updateDisplayPrefs(
            fontSizeSp = prefs.fontSizeSp,
            showImages = prefs.showImages,
            showAvatars = prefs.showAvatars,
            showSignatures = prefs.showSignatures,
            isDark = ThemeManager.getInstance().isNightMode(),
            webViewTextZoom = prefs.webViewTextZoom,
            avatarSizePx = prefs.avatarSizePx,
            emoticonSizePx = prefs.emoticonSizePx,
        )
    }

    override fun onPause() {
        readerViewModel.onReaderPaused()
        aiSummaryDialog?.dismiss()
        aiSummaryDialog = null
        super.onPause()
    }

    override fun onDestroyView() {
        aiSummaryDialog?.dismiss()
        aiSummaryDialog = null
        super.onDestroyView()
    }

    private data class DisplayPrefs(
        val fontSizeSp: Float,
        val webViewTextZoom: Int,
        val avatarSizePx: Int,
        val emoticonSizePx: Int,
        val showImages: Boolean,
        val showAvatars: Boolean,
        val showSignatures: Boolean,
    )

    private fun readDisplayPrefs(): DisplayPrefs {
        val config = PhoneConfiguration.getInstance()
        return DisplayPrefs(
            fontSizeSp = bodyFontSizeFromZoom(config.webViewTextZoom),
            webViewTextZoom = config.webViewTextZoom,
            avatarSizePx = config.avatarSize,
            emoticonSizePx = config.emoticonSize,
            showImages = config.isImageLoadEnabled(),
            showAvatars = config.isAvatarLoadEnabled(DeviceUtils.isWifiConnected(requireContext())),
            showSignatures = config.isShowSignature(),
        )
    }

    private fun handleReaderEvent(event: ArticleReaderEvent) {
        when (event) {
            is ArticleReaderEvent.ShowMessage -> ToastUtils.info(event.message)
            is ArticleReaderEvent.VoteUpdated -> ToastUtils.success(event.message)
            is ArticleReaderEvent.JumpToPage -> readerViewModel.selectPage(event.page)
            is ArticleReaderEvent.OpenPostReply -> launchReply(event.tid, event.fid, event.pid, event.action, event.prefix.orEmpty())
            is ArticleReaderEvent.FallbackToWebView -> {
                openInAppBrowser(event.url)
                activity?.finish()
            }
        }
    }

    private fun buildCallbacks() = ArticleReaderCallbacks(
        onBack = {
            val host = activity
            if (host is BaseActivity) host.navigateBackFromReaderToolbar() else host?.onBackPressedDispatcher?.onBackPressed()
        },
        onTitleClick = {
            val title = readerViewModel.uiState.value.title.ifBlank { requestParam.title.orEmpty() }
            if (title.isNotBlank()) FunctionUtils.copyToClipboard(context, title)
        },
        onOverflowOpen = readerViewModel::prepareBookmark,
        onPageSelected = { readerViewModel.selectPage(it) },
        onRefreshPage = { readerViewModel.selectPage(it, forceRefresh = true) },
        onReplyTopic = ::replyTopic,
        onReplyFloor = ::replyFloor,
        onQuoteFloor = ::replyFloor,
        onCommentFloor = ::commentFloor,
        onEditFloor = ::editFloor,
        onVoteFloor = { pid, up -> readerViewModel.voteFloor(pid, up) },
        onToggleOnlyAuthor = ::toggleOnlyAuthor,
        onToggleBanAuthor = { readerViewModel.toggleBanUser(it) },
        onAiSummaryFloor = ::openFloorAiSummary,
        onOpenVoteDialog = { floor -> context?.let { VoteDialogHost.show(it, floor.row) } },
        onOpenWholeThread = ::openWholeThread,
        onAuthorClick = ::openUserProfile,
        onAvatarClick = ::openAvatarDialog,
        onCopyFloorText = ::copyFloorText,
        onShareFloor = ::shareFloor,
        onBookmarkFloor = ::bookmarkFloor,
        onReportFloor = ::reportFloor,
        onLinkClick = ::handleLinkClick,
        onImageClick = ::openImageViewer,
        onQuoteJump = ::handleQuoteJump,
        onFloorQuoteJump = { source, pid, tid ->
            if (!readerViewModel.jumpFromQuote(source, pid, tid)) handleQuoteJump(pid, tid)
        },
        onReturnFromQuote = { readerViewModel.returnFromQuote() },
        onVoteSubmit = { _, _ -> openInAppBrowser() },
        onAttachmentClick = ::handleAttachmentClick,
        onAudioClick = { url, _ -> openExternalUrl(url) },
        onVideoClick = { url, _ -> openExternalUrl(url) },
        onAnchorConsumed = { readerViewModel.consumePendingAnchor(it) },
        onAnchorResolved = readerViewModel::completePendingAnchor,
    )

    private fun openFloorAiSummary(floor: ArticleFloorItem) {
        val ctx = context ?: return
        val threadTitle = readerViewModel.uiState.value.title.ifBlank { requestParam.title.orEmpty() }
        val input = try {
            FloorSummaryInput.fromRow(threadTitle, floor.row)
        } catch (e: IllegalArgumentException) {
            ToastUtils.info(e.message ?: "无法总结当前楼层")
            return
        }
        aiSummaryDialog?.dismiss()
        aiSummaryDialog = AiSummaryDialog.showFloor(ctx, input) {
            if (!isAdded || !isResumed) null else input.target
        }
    }

    private fun openAvatarDialog(floor: ArticleFloorItem) {
        if (floor.isAnonymous) {
            ToastUtils.showToast("这白痴匿名了,神马都看不到")
            return
        }
        if (!ArticleRowPresentation.hasUser(floor.row)) return
        val url = floor.avatarUrl
        val fm = activity?.supportFragmentManager
        if (fm != null && !url.isNullOrBlank()) {
            val bundle = Bundle().apply {
                putString("name", floor.authorName)
                putString("url", url)
            }
            BaseDialogFragment.show(fm, bundle, AvatarDialogFragment::class.java)
        } else {
            openUserProfile(floor.authorId, floor.authorName)
        }
    }

    fun replyTopic() = launchReply(currentTid(), readerViewModel.uiState.value.fid, 0, "reply", "")

    private fun replyFloor(floor: ArticleFloorItem) {
        val row = floor.row
        if (!ArticleRowPresentation.canReply(row)) return
        launchReply(
            row.tid.takeIf { it > 0 } ?: currentTid(),
            row.fid.takeIf { it != 0 } ?: readerViewModel.uiState.value.fid,
            0, "reply", ArticleQuote.replyPrefix(row), ArticleQuote.mention(row),
        )
    }

    private fun launchReply(tid: Int, fid: Int, pid: Int, action: String, prefix: String, mention: String? = null) {
        val navigation = shareViewModel.replyNavigation
        val request = navigation.begin(this) ?: return
        val resolvedTid = tid.takeIf { it > 0 } ?: currentTid()
        val intent = Intent().apply {
            if (!mention.isNullOrEmpty()) putExtra("mention", mention)
            putExtra("prefix", prefix)
            putExtra(ParamKey.KEY_TID, resolvedTid.toString())
            if (pid > 0) putExtra(ParamKey.KEY_PID, pid.toString())
            if (fid != 0) putExtra(ParamKey.KEY_FID, fid)
            putExtra(ParamKey.KEY_ACTION, action)
        }
        navigation.launch(this, request, intent, resolvedTid > 0, true)
    }

    private fun commentFloor(floor: ArticleFloorItem) {
        val row = floor.row
        if (!ArticleRowPresentation.hasSource(row) || !ArticleRowPresentation.isPost(row)) return
        if (!UserManagerImpl.getInstance().hasValidUser()) { ActivityUtils.startLoginActivity(activity); return }
        PostCommentDialogFragment().apply {
            arguments = Bundle().apply {
                putInt("pid", row.pid)
                putInt("fid", row.fid.takeIf { it != 0 } ?: readerViewModel.uiState.value.fid)
                putInt("tid", row.tid.takeIf { it > 0 } ?: currentTid())
                if (postCommentResultKey.isNotEmpty()) putString(PostCommentDialogFragment.RESULT_KEY_ARGUMENT, postCommentResultKey)
            }
        }.show(requireActivity().supportFragmentManager)
    }

    private fun editFloor(floor: ArticleFloorItem) {
        val row = floor.row
        if (FunctionUtils.isComment(row) || !ArticleRowPresentation.isPost(row) || !ArticleRowPresentation.hasSource(row)) {
            ToastUtils.info(getString(R.string.cannot_eidt_comment))
            return
        }
        val fid = row.fid.takeIf { it != 0 } ?: readerViewModel.uiState.value.fid
        AppRouter.build(ARouterConstants.ACTIVITY_POST)
            .withString(ParamKey.KEY_PID, row.pid.toString())
            .withString(ParamKey.KEY_TID, (row.tid.takeIf { it > 0 } ?: currentTid()).toString())
            .withString("title", StringUtils.unEscapeHtml(row.subject))
            .withString(ParamKey.KEY_ACTION, "modify")
            .withString("prefix", StringUtils.unEscapeHtml(StringUtils.removeBrTag(row.content)))
            .apply { if (fid != 0) withInt(ParamKey.KEY_FID, fid) }
            .navigation(activity, ActivityUtils.REQUEST_CODE_TOPIC_POST)
    }

    private fun toggleOnlyAuthor(floor: ArticleFloorItem) {
        val row = floor.row
        val state = readerViewModel.uiState.value
        if (state.isAuthorOnly && state.requestParam.authorId == row.authorid && row.authorid > 0) {
            openWholeThread()
            return
        }
        if (floor.isAnonymous || !ArticleRowPresentation.hasUser(row)) {
            ToastUtils.info("匿名用户无法只看此人")
            return
        }
        val tid = row.tid.takeIf { it > 0 } ?: currentTid()
        if (tid <= 0) return
        AppRouter.build(ARouterConstants.ACTIVITY_TOPIC_CONTENT)
            .withString("tab", "1").withInt(ParamKey.KEY_TID, tid)
            .withInt(ParamKey.KEY_AUTHOR_ID, row.authorid).withInt("fromreplyactivity", 1)
            .navigation(requireContext())
    }

    private fun openUserProfile(uid: String?, username: String?) {
        val ctx = context ?: return
        val cleanUid = uid?.trim()?.takeIf { it.isNotEmpty() && it != "0" && it != "-1" }
        val cleanName = username?.trim()?.takeIf(String::isNotEmpty)
        when {
            cleanUid != null -> AppRouter.build(ARouterConstants.ACTIVITY_PROFILE).withString("mode", "uid").withString("uid", cleanUid).navigation(ctx)
            cleanName != null -> AppRouter.build(ARouterConstants.ACTIVITY_PROFILE).withString("mode", "username").withString("username", cleanName).navigation(ctx)
            else -> ToastUtils.info("这白痴匿名了,神马都看不到")
        }
    }

    private fun copyFloorText(floor: ArticleFloorItem) {
        val plain = StringUtils.unEscapeHtml(StringUtils.removeBrTag(floor.row.content.orEmpty())).orEmpty().trim()
        if (plain.isNotEmpty()) FunctionUtils.copyToClipboard(context, plain) else ToastUtils.info("暂无可复制内容")
    }

    private fun shareLink(url: String, floorLabel: String = "") {
        val ctx = context ?: return
        val subject = readerViewModel.uiState.value.title.ifBlank {
            requestParam.title.orEmpty().ifBlank { activity?.title?.toString().orEmpty() }
        }
        val body = buildString {
            if (subject.isNotBlank()) {
                append("《").append(subject).append("》")
                if (floorLabel.isNotBlank()) append(" [").append(floorLabel).append("]")
                append(" - 艾泽拉斯国家地理论坛，地址：")
            }
            append(url).append(" (分享自 NGA Just Works)")
        }
        ShareUtils.shareText(ctx, getString(R.string.share), body)
    }

    private fun shareFloor(floor: ArticleFloorItem) {
        val host = Utils.getNGAHost().trimEnd('/')
        val url = if (floor.pid > 0) "$host/read.php?pid=${floor.pid}" else "$host/read.php?tid=${floor.tid.takeIf { it > 0 } ?: currentTid()}"
        shareLink(url, floor.floorLabel)
    }

    private fun bookmarkFloor(floor: ArticleFloorItem, command: BookmarkCommand) {
        if (floor.tid > 0 && floor.tid != currentTid()) return
        val state = readerViewModel.uiState.value.bookmark
        if (!state.enabled || state.command(floor.pid) != command) return
        when (command) {
            BookmarkCommand.Add -> readerViewModel.addBookmark(floor.pid)
            BookmarkCommand.Remove -> readerViewModel.removeBookmark(floor.pid)
            BookmarkCommand.Retry -> readerViewModel.prepareBookmark()
            BookmarkCommand.Loading, BookmarkCommand.Login -> Unit
        }
    }

    private fun reportFloor(floor: ArticleFloorItem) {
        val tid = floor.tid.takeIf { it > 0 } ?: currentTid()
        if (tid > 0) FunctionUtils.handleReport(floor.row, tid, parentFragmentManager) else ToastUtils.info("无法获取帖子信息")
    }

    private fun handleLinkClick(url: String, kind: LinkKind) {
        val ctx = context ?: return
        val normalized = normalizeUrl(url) ?: return
        ArticleLinkParser.parse(normalized)?.let {
            openArticle(ctx, it)
            return
        }
        if (ArticleLinkParser.isThreadListUrl(normalized)) {
            ctx.startActivity(Intent(ctx, PhoneConfiguration.getInstance().topicActivityClass).setData(Uri.parse(normalized)))
            return
        }
        ArticleLinkParser.parseUserProfileQuery(normalized)?.let { (uid, username) ->
            openUserProfile(uid, username)
            return
        }
        if (kind == LinkKind.User) {
            val uri = runCatching { Uri.parse(normalized) }.getOrNull()
            val uid = uri?.getQueryParameter("uid")
            val username = uri?.getQueryParameter("username")?.let { runCatching { URLDecoder.decode(it, "utf-8") }.getOrDefault(it) }
            if (!uid.isNullOrBlank() || !username.isNullOrBlank()) { openUserProfile(uid, username); return }
        }
        if (ArticleLinkParser.isImageUrl(normalized)) {
            val pageImages = (readerViewModel.uiState.value.let { it.pages[it.currentPage] } as? ArticlePageState.Content)
                ?.floors?.flatMap { it.allImageUrls }?.distinct().orEmpty()
            val gallery = if (normalized in pageImages) pageImages else listOf(normalized)
            openImageViewer(normalized, gallery)
            return
        }
        openExternalUrl(normalized)
    }

    private fun openArticle(ctx: Context, param: ArticleListParam) {
        ctx.startActivity(Intent(ctx, PhoneConfiguration.getInstance().articleActivityClass).apply {
            putExtra(ParamKey.KEY_PARAM, param)
            putExtra("fromreplyactivity", 1)
        })
    }

    private fun openImageViewer(fullUrl: String, allImages: List<String>) {
        val ctx = context ?: return
        if (fullUrl.isBlank()) return
        ctx.startActivity(Intent(ctx, ImageZoomActivity::class.java).apply {
            putExtra(ImageZoomActivity.KEY_GALLERY_URLS, allImages.ifEmpty { listOf(fullUrl) }.toTypedArray())
            putExtra(ImageZoomActivity.KEY_GALLERY_CUR_URL, fullUrl)
        })
    }

    private fun handleQuoteJump(pid: String?, tid: String?) {
        val pidInt = pid?.trim()?.toIntOrNull() ?: 0
        val tidInt = tid?.trim()?.toIntOrNull() ?: 0
        if (pidInt <= 0 && tidInt <= 0) return
        val currentTid = currentTid()
        if (pidInt > 0 && (tidInt == 0 || tidInt == currentTid)) {
            val loadedPage = readerViewModel.uiState.value.pages.entries.firstOrNull { (_, pageState) ->
                pageState is ArticlePageState.Content && pageState.floors.any { it.pid == pidInt }
            }?.key
            if (loadedPage != null) {
                readerViewModel.jumpToAnchor(loadedPage, pid = pidInt)
                return
            }
        }
        val ctx = context ?: return
        openArticle(ctx, ArticleNavigation.fromQuote(tidInt, pidInt))
    }

    private fun handleAttachmentClick(attachment: AttachmentItem) {
        val url = attachment.fullUrl.ifBlank { attachment.url }
        if (url.isBlank()) return
        if (attachment.isImage) openImageViewer(url, listOf(url)) else openExternalUrl(url)
    }

    private fun openExternalUrl(url: String) {
        val ctx = context ?: return
        val normalized = normalizeUrl(url) ?: return
        try { FunctionUtils.openUrlByDefaultBrowser(ctx, normalized) } catch (_: ActivityNotFoundException) { ToastUtils.info("无法打开链接") }
    }

    private fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim().ifEmpty { return null }
        return when {
            listOf("http://", "https://", "nga://", "market://").any { trimmed.startsWith(it, ignoreCase = true) } -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> Utils.getNGAHost().trimEnd('/') + trimmed
            else -> "https://$trimmed"
        }
    }

    protected fun currentTid(): Int = readerViewModel.uiState.value.tid.takeIf { it > 0 } ?: requestParam.tid

    protected fun currentPageData(): ThreadData? =
        readerViewModel.uiState.value.let { (it.pages[it.currentPage] as? ArticlePageState.Content)?.pageData }

    protected fun openWholeThread() {
        val full = ArticleNavigation.showAll(requestParam, currentPageData())
        if (full == null) { ToastUtils.info("尚未确定帖子，请先加载内容"); return }
        startActivity(Intent(requireContext(), PhoneConfiguration.getInstance().articleActivityClass).putExtra(ParamKey.KEY_PARAM, full))
    }

    private fun getCurrentUrl(): String = readerViewModel.uiState.value.let {
        ArticleQuery.from(it.requestParam).browserUrl(Utils.getNGAHost(), it.currentPage)
    }

    private fun copyUrl() {
        val clipboard = context?.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("text", getCurrentUrl()))
        ToastUtils.info("已经复制至粘贴板")
    }

    private fun openInAppBrowser(overrideUrl: String? = null) {
        val title = readerViewModel.uiState.value.title.ifBlank { requestParam.title.orEmpty() }
        ARouterUtils.build(BaseRouterConstants.ACTIVITY_FRAGMENT_TEMPLATE)
            .withString("url", overrideUrl?.takeIf { it.isNotBlank() } ?: getCurrentUrl())
            .withString("title", title)
            .withString("fragment", ForumWebFragment::class.java.name).navigation(context)
    }

    protected open fun createMenuProvider(): MenuProvider = object : MenuProvider {
        override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
            menuInflater.inflate(R.menu.article_list_option_menu, menu)
            if (requestParam.authorId != 0) menu.add(Menu.NONE, R.id.menu_show_whole_thread, Menu.NONE, R.string.show_whole_thread)
        }

        override fun onPrepareMenu(menu: Menu) {
            val state = readerViewModel.uiState.value
            menu.bindReaderBookmark(state.bookmark, ::getString)
            menu.findItem(R.id.menu_goto_floor)?.isVisible = state.totalPages > 0 || canGoToFloor()
            val theme = ThemeManager.getInstance()
            val followSystem = theme.isNightModeFollowSystem()
            val isNight = theme.isNightMode()
            menu.findItem(R.id.menu_nightmode)?.isVisible = !followSystem && !isNight
            menu.findItem(R.id.menu_daymode)?.isVisible = !followSystem && isNight
            menu.findItem(R.id.menu_download)?.let {
                it.isVisible = ArticlePageCache.isCacheableContext(requestParam)
                it.isEnabled = currentPageData()?.isContentComplete == true
            }
        }

        override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
            when (menuItem.itemId) {
                R.id.menu_add_bookmark -> {
                    val bookmark = readerViewModel.uiState.value.bookmark
                    if (bookmark.failed) readerViewModel.prepareBookmark()
                    else if (bookmark.page == 0) readerViewModel.addBookmark()
                }
                R.id.menu_remove_bookmark -> readerViewModel.removeBookmark()
                R.id.menu_goto_floor -> showGotoDialog()
                R.id.menu_share -> shareLink(getCurrentUrl())
                R.id.menu_copy_url -> copyUrl()
                R.id.menu_nightmode -> ThemeManager.getInstance().setNightMode(true)
                R.id.menu_daymode -> ThemeManager.getInstance().setNightMode(false)
                R.id.menu_download -> readerViewModel.cacheThread()
                R.id.menu_show_whole_thread -> openWholeThread()
                R.id.menu_open_by_browser -> openInAppBrowser()
                else -> return false
            }
            return true
        }
    }

    @Suppress("DEPRECATION")
    private fun showGotoDialog() {
        val state = readerViewModel.uiState.value
        val pageData = currentPageData()
        val localMax = maxKnownFloor(pageData)
        val totalRows = pageData?.pagingInfo?.totalRows ?: pageData?.__ROWS ?: 0
        val estimatedMax = if (canEstimateFloorPage(pageData) && totalRows > 0) maxOf(0, totalRows - 1) else 0
        val df = GotoDialogFragment().apply {
            arguments = Bundle().apply {
                putInt("page", state.totalPages)
                putInt("current_page", state.currentPage)
                putInt("floor_max", maxOf(localMax ?: 0, estimatedMax))
                putBoolean("can_page", state.totalPages > 0)
                putBoolean("can_floor", canGoToFloor())
            }
            setTargetFragment(this@ArticleTabFragment, ActivityUtils.REQUEST_CODE_JUMP_PAGE)
        }
        val fm = requireActivity().supportFragmentManager
        fm.findFragmentByTag(GOTO_TAG)?.let { fm.beginTransaction().remove(it).commit() }
        df.show(fm, GOTO_TAG)
    }

    private fun maxKnownFloor(pageData: ThreadData?): Int? =
        pageData?.rowList?.asSequence()?.filter(ArticleRowPresentation::hasFloor)?.maxOfOrNull { it.lou }

    private fun canEstimateFloorPage(pageData: ThreadData?): Boolean =
        pageData?.pagingInfo?.let { it.canEstimateFloorPage && (it.totalRows ?: 0) > 0 }
            ?: (requestParam.authorId == 0 && requestParam.pid == 0 && requestParam.searchPost == 0 && (pageData?.__ROWS ?: 0) > 0)

    private fun canGoToFloor(): Boolean = currentPageData().let { canEstimateFloorPage(it) || maxKnownFloor(it) != null }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        when {
            requestCode == ActivityUtils.REQUEST_CODE_TOPIC_POST && resultCode == Activity.RESULT_OK -> {
                val key = PostParam.EXTRA_REPLY_REFRESH_TID
                val refreshEnabled = PhoneConfiguration.getInstance().needUpdateAfterPost()
                if (data != null && data.hasExtra(key)) {
                    val tid = data.getIntExtra(key, 0)
                    shareViewModel.handleReplySuccess(tid, readerViewModel.uiState.value.currentPage, refreshEnabled)
                    readerViewModel.handleReplySuccess(tid, refreshEnabled)
                } else {
                    // Unmarked edit/legacy results refresh the current page unconditionally (matching 6.5.1).
                    shareViewModel.setRefreshPage(readerViewModel.uiState.value.currentPage)
                    readerViewModel.refreshCurrentPage()
                }
            }
            requestCode == ActivityUtils.REQUEST_CODE_JUMP_PAGE && resultCode == Activity.RESULT_OK && data != null -> {
                if (data.hasExtra("page")) {
                    readerViewModel.selectPage(data.getIntExtra("page", 1).coerceIn(1, readerViewModel.uiState.value.totalPages.coerceAtLeast(1)))
                } else if (canGoToFloor()) {
                    val floor = data.getIntExtra("floor", 0)
                    val state = readerViewModel.uiState.value
                    val pageData = currentPageData()
                    val pagingInfo = pageData?.pagingInfo
                    val targetPage = when {
                        pageData?.rowList?.any { ArticleRowPresentation.hasFloor(it) && it.lou == floor } == true -> state.currentPage
                        pagingInfo != null -> pagingInfo.candidatePage(floor)
                        floor >= 0 -> ((floor / 20) + 1).coerceIn(1, state.totalPages.coerceAtLeast(1))
                        else -> null
                    }
                    if (targetPage != null && targetPage >= 1) readerViewModel.jumpToAnchor(targetPage, floor = floor)
                    else ToastUtils.info("当前内容中未找到目标楼层，无法确定其他页的位置")
                }
            }
            else -> super.onActivityResult(requestCode, resultCode, data)
        }
    }

    companion object {
        private const val GOTO_TAG = "goto"
    }
}
