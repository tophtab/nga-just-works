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
import gov.anzong.androidnga.ui.reader.ArticlePageState
import gov.anzong.androidnga.ui.reader.ArticleReaderCallbacks
import gov.anzong.androidnga.ui.reader.ArticleReaderEvent
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModel
import gov.anzong.androidnga.ui.reader.articleReaderComposeView
import kotlinx.coroutines.launch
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
import sp.phone.task.BookmarkTask
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.dialog.GotoDialogFragment
import sp.phone.ui.fragment.dialog.PostCommentDialogFragment
import sp.phone.util.ARouterUtils
import sp.phone.util.ActivityUtils
import sp.phone.util.FunctionUtils
import sp.phone.util.StringUtils
import java.net.URLDecoder

/**
 * 帖子详情 Fragment，由纯 Compose [ArticleReaderViewModel] 与 [articleReaderComposeView] 驱动。
 */
open class ArticleTabFragment : BaseFragment(), MiuixFragment {

    protected lateinit var readerViewModel: ArticleReaderViewModel
        private set

    protected lateinit var requestParam: ArticleListParam
        private set

    private var postCommentResultKey: String = ""

    protected val shareViewModel: ArticleShareViewModel
        get() = ViewModelProvider(requireActivity())[ArticleShareViewModel::class.java]

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)
        requestParam = arguments?.getParcelable(ParamKey.KEY_PARAM) ?: ArticleListParam()
        requestParam.page = maxOf(1, requestParam.page)

        shareViewModel.initializeReader(requestParam)
        readerViewModel = ViewModelProvider(this)[ArticleReaderViewModel::class.java]

        if (readerViewModel.uiState.value.requestParam.readerGeneration == 0L) {
            val config = PhoneConfiguration.getInstance()
            val fontSizeSp = (16f * (config.webViewTextZoom / 100f)).coerceIn(12f, 28f)
            val showImages = config.isImageLoadEnabled()
            val showAvatars = config.isAvatarLoadEnabled(DeviceUtils.isWifiConnected(requireContext()))
            val showSignatures = config.isShowSignature()
            readerViewModel.initialize(
                param = requestParam,
                initialTitle = requestParam.title.orEmpty(),
                fontSizeSp = fontSizeSp,
                showImages = showImages,
                showAvatars = showAvatars,
                showSignatures = showSignatures,
                isMiuixStyle = isMiuixHost(activity),
            )
        }

        if (!requestParam.loadCache) {
            val generation = readerViewModel.uiState.value.requestParam.readerGeneration
            postCommentResultKey = "post_comment:${requestParam.tid}:${requestParam.page}:$generation"
            requireActivity().supportFragmentManager.setFragmentResultListener(
                postCommentResultKey,
                this,
            ) { _, result ->
                val tid = result.getInt(PostParam.EXTRA_REPLY_REFRESH_TID, 0)
                if (tid > 0 && tid == currentTid() && PhoneConfiguration.getInstance().needUpdateAfterPost()) {
                    readerViewModel.refreshCurrentPage()
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = articleReaderComposeView(
        context = requireContext(),
        activity = requireActivity(),
        stateFlow = readerViewModel.uiState,
        isDark = ThemeManager.getInstance().isNightMode(),
        currentUserIdProvider = { UserManagerImpl.getInstance().activeUser?.userId },
        callbacks = buildCallbacks(),
    )

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    readerViewModel.events.collect(::handleReaderEvent)
                }
                launch {
                    var lastTitle = ""
                    var lastTotalPages = -1
                    var lastCurrentPage = -1
                    var lastHasContent = false
                    readerViewModel.uiState.collect { state ->
                        if (state.title.isNotBlank() && state.title != lastTitle) {
                            lastTitle = state.title
                            activity?.title = state.title
                        }
                        val hasContent = state.pages[state.currentPage] is ArticlePageState.Content
                        if (state.totalPages != lastTotalPages ||
                            state.currentPage != lastCurrentPage ||
                            hasContent != lastHasContent
                        ) {
                            lastTotalPages = state.totalPages
                            lastCurrentPage = state.currentPage
                            lastHasContent = hasContent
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
        val config = PhoneConfiguration.getInstance()
        readerViewModel.updateDisplayPrefs(
            fontSizeSp = (16f * (config.webViewTextZoom / 100f)).coerceIn(12f, 28f),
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
            is ArticleReaderEvent.OpenPostReply -> launchPostReply(
                tid = event.tid,
                fid = event.fid,
                pid = event.pid,
                action = event.action,
                prefix = event.prefix,
            )
        }
    }

    private fun buildCallbacks(): ArticleReaderCallbacks = ArticleReaderCallbacks(
        onBack = {
            val host = activity
            if (host is BaseActivity) {
                host.navigateBackFromReaderToolbar()
            } else {
                host?.onBackPressedDispatcher?.onBackPressed()
            }
        },
        onTitleClick = {
            val title = readerViewModel.uiState.value.title.ifBlank { requestParam.title.orEmpty() }
            if (title.isNotBlank()) {
                FunctionUtils.copyToClipboard(context, title)
            }
        },
        onPageSelected = { page -> readerViewModel.selectPage(page) },
        onRefreshPage = { page -> readerViewModel.selectPage(page, forceRefresh = true) },
        onReplyTopic = { replyTopic() },
        onReplyFloor = { floor -> replyFloor(floor, action = "reply") },
        onQuoteFloor = { floor -> replyFloor(floor, action = "quote") },
        onCommentFloor = { floor -> commentFloor(floor) },
        onEditFloor = { floor -> editFloor(floor) },
        onVoteFloor = { pid, isUpvote -> readerViewModel.voteFloor(pid, isUpvote) },
        onToggleOnlyAuthor = { floor -> toggleOnlyAuthor(floor) },
        onAuthorClick = { uid, username -> openUserProfile(uid, username) },
        onCopyFloorText = { floor -> copyFloorText(floor) },
        onShareFloor = { floor -> shareFloor(floor) },
        onBookmarkFloor = { floor -> bookmarkFloor(floor) },
        onReportFloor = { floor -> reportFloor(floor) },
        onLinkClick = { url, kind -> handleLinkClick(url, kind) },
        onImageClick = { fullUrl, allImages -> openImageViewer(fullUrl, allImages) },
        onQuoteJump = { pid, tid -> handleQuoteJump(pid, tid) },
        onVoteSubmit = { _, _ ->
            ToastUtils.info("请在内置浏览器中完成投票")
            openInAppBrowser()
        },
        onAttachmentClick = { attachment -> handleAttachmentClick(attachment) },
        onAudioClick = { url, _ -> openExternalUrl(url) },
        onVideoClick = { url, _ -> openExternalUrl(url) },
    )

    fun replyTopic() {
        val state = readerViewModel.uiState.value
        val tid = currentTid()
        val navigation = shareViewModel.replyNavigation
        val request = navigation.begin(this) ?: return
        val intent = Intent().apply {
            putExtra("prefix", "")
            putExtra(ParamKey.KEY_TID, tid.toString())
            if (state.fid != 0) {
                putExtra(ParamKey.KEY_FID, state.fid)
            }
            putExtra(ParamKey.KEY_ACTION, "reply")
        }
        navigation.launch(this, request, intent, tid > 0, true)
    }

    private fun replyFloor(floor: ArticleFloorItem, action: String) {
        val row = floor.row
        if (!ArticleRowPresentation.canReply(row)) return
        val navigation = shareViewModel.replyNavigation
        val request = navigation.begin(this) ?: return
        val tid = row.tid.takeIf { it > 0 } ?: currentTid()
        val fid = row.fid.takeIf { it != 0 } ?: readerViewModel.uiState.value.fid
        val mention = ArticleQuote.mention(row)
        val intent = Intent().apply {
            if (!mention.isNullOrEmpty()) {
                putExtra("mention", mention)
            }
            putExtra("prefix", ArticleQuote.replyPrefix(row))
            putExtra(ParamKey.KEY_TID, tid.toString())
            if (row.pid > 0) {
                putExtra(ParamKey.KEY_PID, row.pid.toString())
            }
            if (fid != 0) {
                putExtra(ParamKey.KEY_FID, fid)
            }
            putExtra(ParamKey.KEY_ACTION, action)
        }
        navigation.launch(this, request, intent, tid > 0, true)
    }

    private fun launchPostReply(
        tid: Int,
        fid: Int,
        pid: Int,
        action: String,
        prefix: String?,
    ) {
        val navigation = shareViewModel.replyNavigation
        val request = navigation.begin(this) ?: return
        val resolvedTid = tid.takeIf { it > 0 } ?: currentTid()
        val intent = Intent().apply {
            putExtra(ParamKey.KEY_TID, resolvedTid.toString())
            if (fid != 0) putExtra(ParamKey.KEY_FID, fid)
            if (pid > 0) putExtra(ParamKey.KEY_PID, pid.toString())
            putExtra(ParamKey.KEY_ACTION, action)
            putExtra("prefix", prefix.orEmpty())
        }
        navigation.launch(this, request, intent, resolvedTid > 0, true)
    }

    private fun commentFloor(floor: ArticleFloorItem) {
        val row = floor.row
        if (!ArticleRowPresentation.hasSource(row) || !ArticleRowPresentation.isPost(row)) return
        if (!UserManagerImpl.getInstance().hasValidUser()) {
            ActivityUtils.startLoginActivity(activity)
            return
        }
        val tid = row.tid.takeIf { it > 0 } ?: currentTid()
        val fid = row.fid.takeIf { it != 0 } ?: readerViewModel.uiState.value.fid
        val prefix = ArticleQuote.replyPrefix(row).let { if (it.isNotEmpty()) "$it\n" else "" }
        val bundle = Bundle().apply {
            putInt("pid", row.pid)
            putInt("fid", fid)
            putInt("tid", tid)
            putString("prefix", prefix)
            if (postCommentResultKey.isNotEmpty()) {
                putString(PostCommentDialogFragment.RESULT_KEY_ARGUMENT, postCommentResultKey)
            }
        }
        val dialog = PostCommentDialogFragment().apply {
            arguments = bundle
        }
        dialog.show(requireActivity().supportFragmentManager)
    }

    private fun editFloor(floor: ArticleFloorItem) {
        val row = floor.row
        if (FunctionUtils.isComment(row) || !ArticleRowPresentation.isPost(row) || !ArticleRowPresentation.hasSource(row)) {
            ToastUtils.info(getString(R.string.cannot_eidt_comment))
            return
        }
        val tid = row.tid.takeIf { it > 0 } ?: currentTid()
        val fid = row.fid.takeIf { it != 0 } ?: readerViewModel.uiState.value.fid
        val request = AppRouter.build(ARouterConstants.ACTIVITY_POST)
            .withString(ParamKey.KEY_PID, row.pid.toString())
            .withString(ParamKey.KEY_TID, tid.toString())
            .withString("title", StringUtils.unEscapeHtml(row.subject))
            .withString(ParamKey.KEY_ACTION, "modify")
            .withString("prefix", StringUtils.unEscapeHtml(StringUtils.removeBrTag(row.content)))
        if (fid != 0) {
            request.withInt(ParamKey.KEY_FID, fid)
        }
        request.navigation(activity, ActivityUtils.REQUEST_CODE_TOPIC_POST)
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
            .withString("tab", "1")
            .withInt(ParamKey.KEY_TID, tid)
            .withInt(ParamKey.KEY_AUTHOR_ID, row.authorid)
            .withInt("fromreplyactivity", 1)
            .navigation(requireContext())
    }

    private fun openUserProfile(uid: String?, username: String?) {
        val ctx = context ?: return
        val cleanUid = uid?.trim()?.takeIf { it.isNotEmpty() && it != "0" && it != "-1" }
        val cleanName = username?.trim()?.takeIf { it.isNotEmpty() }
        when {
            cleanUid != null -> {
                AppRouter.build(ARouterConstants.ACTIVITY_PROFILE)
                    .withString("mode", "uid")
                    .withString("uid", cleanUid)
                    .navigation(ctx)
            }
            cleanName != null -> {
                AppRouter.build(ARouterConstants.ACTIVITY_PROFILE)
                    .withString("mode", "username")
                    .withString("username", cleanName)
                    .navigation(ctx)
            }
            else -> ToastUtils.info("这白痴匿名了,神马都看不到")
        }
    }

    private fun copyFloorText(floor: ArticleFloorItem) {
        val raw = floor.row.content.orEmpty()
        val plain = StringUtils.unEscapeHtml(StringUtils.removeBrTag(raw)).orEmpty().trim()
        if (plain.isNotEmpty()) {
            FunctionUtils.copyToClipboard(context, plain)
        } else {
            ToastUtils.info("暂无可复制内容")
        }
    }

    private fun shareFloor(floor: ArticleFloorItem) {
        val ctx = context ?: return
        val tid = floor.tid.takeIf { it > 0 } ?: currentTid()
        val host = Utils.getNGAHost().trimEnd('/')
        val url = if (floor.pid > 0) {
            "$host/read.php?pid=${floor.pid}"
        } else {
            "$host/read.php?tid=$tid"
        }
        val subject = readerViewModel.uiState.value.title.ifBlank { requestParam.title.orEmpty() }
        val shareBody = buildString {
            if (subject.isNotBlank()) {
                append("《").append(subject).append("》")
                if (floor.floorLabel.isNotBlank()) {
                    append(" [").append(floor.floorLabel).append("]")
                }
                append(" - 艾泽拉斯国家地理论坛，地址：")
            }
            append(url).append(" (分享自 NGA Just Works)")
        }
        ShareUtils.shareText(ctx, getString(R.string.share), shareBody)
    }

    private fun bookmarkFloor(floor: ArticleFloorItem) {
        val tid = floor.tid.takeIf { it > 0 } ?: currentTid()
        if (tid <= 0) return
        if (floor.pid > 0) {
            BookmarkTask.execute(tid.toString(), floor.pid.toString())
        } else {
            readerViewModel.toggleBookmark()
        }
    }

    private fun reportFloor(floor: ArticleFloorItem) {
        val tid = floor.tid.takeIf { it > 0 } ?: currentTid()
        if (tid > 0) {
            FunctionUtils.handleReport(floor.row, tid, parentFragmentManager)
        } else {
            ToastUtils.info("无法获取帖子信息")
        }
    }

    private fun handleLinkClick(url: String, kind: LinkKind) {
        val ctx = context ?: return
        val normalized = normalizeUrl(url) ?: return

        val parsedArticle = ArticleLinkParser.parse(normalized)
        if (parsedArticle != null) {
            val intent = Intent(ctx, PhoneConfiguration.getInstance().articleActivityClass).apply {
                putExtra(ParamKey.KEY_PARAM, parsedArticle)
                putExtra("fromreplyactivity", 1)
            }
            ctx.startActivity(intent)
            return
        }

        if (isNgaThreadListUrl(normalized)) {
            val intent = Intent(ctx, PhoneConfiguration.getInstance().topicActivityClass).apply {
                data = Uri.parse(normalized)
            }
            ctx.startActivity(intent)
            return
        }

        if (kind == LinkKind.User || normalized.contains("/nuke.php?func=ucp")) {
            val uri = runCatching { Uri.parse(normalized) }.getOrNull()
            val uid = uri?.getQueryParameter("uid")
            val username = uri?.getQueryParameter("username")?.let {
                runCatching { URLDecoder.decode(it, "utf-8") }.getOrDefault(it)
            }
            if (!uid.isNullOrBlank() || !username.isNullOrBlank()) {
                openUserProfile(uid, username)
                return
            }
        }

        val lower = normalized.substringBefore('?').lowercase()
        if (IMAGE_SUFFIXES.any { lower.endsWith(it) }) {
            openImageViewer(normalized, listOf(normalized))
            return
        }

        openExternalUrl(normalized)
    }

    private fun openImageViewer(fullUrl: String, allImages: List<String>) {
        val ctx = context ?: return
        if (fullUrl.isBlank()) return
        val urls = (allImages.ifEmpty { listOf(fullUrl) }).toTypedArray()
        val intent = Intent(ctx, ImageZoomActivity::class.java).apply {
            putExtra(ImageZoomActivity.KEY_GALLERY_URLS, urls)
            putExtra(ImageZoomActivity.KEY_GALLERY_CUR_URL, fullUrl)
        }
        ctx.startActivity(intent)
    }

    private fun handleQuoteJump(pid: String?, tid: String?) {
        val pidInt = pid?.trim()?.toIntOrNull() ?: 0
        val tidInt = tid?.trim()?.toIntOrNull() ?: 0
        if (pidInt <= 0 && tidInt <= 0) return

        val currentTid = currentTid()
        val state = readerViewModel.uiState.value
        if (pidInt > 0 && (tidInt == 0 || tidInt == currentTid)) {
            val loadedPage = state.pages.entries.firstOrNull { (_, pageState) ->
                pageState is ArticlePageState.Content && pageState.floors.any { it.pid == pidInt }
            }?.key
            if (loadedPage != null) {
                readerViewModel.selectPage(loadedPage)
                return
            }
        }

        val ctx = context ?: return
        val param = ArticleListParam().apply {
            this.tid = if (tidInt > 0) tidInt else if (pidInt > 0) 0 else currentTid
            this.pid = pidInt
            this.page = 1
        }
        val intent = Intent(ctx, PhoneConfiguration.getInstance().articleActivityClass).apply {
            putExtra(ParamKey.KEY_PARAM, param)
            putExtra("fromreplyactivity", 1)
        }
        ctx.startActivity(intent)
    }

    private fun handleAttachmentClick(attachment: AttachmentItem) {
        val url = attachment.fullUrl.ifBlank { attachment.url }
        if (url.isBlank()) return
        if (attachment.isImage) {
            openImageViewer(url, listOf(url))
        } else {
            openExternalUrl(url)
        }
    }

    private fun openExternalUrl(url: String) {
        val ctx = context ?: return
        val normalized = normalizeUrl(url) ?: return
        try {
            FunctionUtils.openUrlByDefaultBrowser(ctx, normalized)
        } catch (_: ActivityNotFoundException) {
            ToastUtils.info("无法打开链接")
        }
    }

    private fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("nga://", ignoreCase = true) ||
                trimmed.startsWith("market://", ignoreCase = true) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> Utils.getNGAHost().trimEnd('/') + trimmed
            else -> "https://$trimmed"
        }
    }

    private fun isNgaThreadListUrl(url: String): Boolean {
        val lower = url.lowercase()
        val host = runCatching { Uri.parse(lower).host }.getOrNull().orEmpty()
        return (host == "bbs.nga.cn" || host == "nga.178.com" || host == "bbs.ngacn.cc" || host == "ngabbs.com") &&
            lower.contains("/thread.php?")
    }

    protected fun currentTid(): Int {
        val state = readerViewModel.uiState.value
        return state.tid.takeIf { it > 0 } ?: requestParam.tid
    }

    protected fun currentPageData(): ThreadData? {
        val state = readerViewModel.uiState.value
        return (state.pages[state.currentPage] as? ArticlePageState.Content)?.pageData
    }

    protected fun openWholeThread() {
        val full = ArticleNavigation.showAll(requestParam, currentPageData())
        if (full == null) {
            ToastUtils.info("尚未确定帖子，请先加载内容")
            return
        }
        val intent = Intent(requireContext(), PhoneConfiguration.getInstance().articleActivityClass).apply {
            putExtra(ParamKey.KEY_PARAM, full)
        }
        startActivity(intent)
    }

    private fun getCurrentUrl(): String {
        val state = readerViewModel.uiState.value
        return ArticleQuery.from(state.requestParam).browserUrl(Utils.getNGAHost(), state.currentPage)
    }

    private fun copyUrl() {
        val ctx = context ?: return
        val clipboardManager = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboardManager != null) {
            val clipData = ClipData.newPlainText("text", getCurrentUrl())
            clipboardManager.setPrimaryClip(clipData)
            ToastUtils.info("已经复制至粘贴板")
        }
    }

    private fun shareThread() {
        val ctx = context ?: return
        val title = getString(R.string.share)
        val subject = readerViewModel.uiState.value.title.ifBlank {
            activity?.title?.toString().orEmpty()
        }
        val body = buildString {
            if (subject.isNotBlank()) {
                append("《").append(subject).append("》 - 艾泽拉斯国家地理论坛，地址：")
            }
            append(getCurrentUrl()).append(" (分享自 NGA Just Works)")
        }
        ShareUtils.shareText(ctx, title, body)
    }

    private fun openInAppBrowser() {
        val title = readerViewModel.uiState.value.title.ifBlank { requestParam.title.orEmpty() }
        ARouterUtils.build(BaseRouterConstants.ACTIVITY_FRAGMENT_TEMPLATE)
            .withString("url", getCurrentUrl())
            .withString("title", title)
            .withString("fragment", ForumWebFragment::class.java.name)
            .navigation(context)
    }

    @Suppress("DEPRECATION")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.article_list_option_menu, menu)
        if (requestParam.authorId != 0) {
            menu.add(Menu.NONE, R.id.menu_show_whole_thread, Menu.NONE, R.string.show_whole_thread)
        }
        super.onCreateOptionsMenu(menu, inflater)
    }

    @Suppress("DEPRECATION")
    override fun onPrepareOptionsMenu(menu: Menu) {
        val state = readerViewModel.uiState.value
        menu.findItem(R.id.menu_goto_floor)?.isVisible = state.totalPages > 0 || canGoToFloor()

        val themeManager = ThemeManager.getInstance()
        val nightItem = menu.findItem(R.id.menu_nightmode)
        val dayItem = menu.findItem(R.id.menu_daymode)
        when {
            themeManager.isNightModeFollowSystem() -> {
                nightItem?.isVisible = false
                dayItem?.isVisible = false
            }
            themeManager.isNightMode() -> {
                nightItem?.isVisible = false
                dayItem?.isVisible = true
            }
            else -> {
                nightItem?.isVisible = true
                dayItem?.isVisible = false
            }
        }

        menu.findItem(R.id.menu_download)?.let { downloadItem ->
            downloadItem.isVisible = ArticlePageCache.isCacheableContext(requestParam)
            downloadItem.isEnabled = currentPageData()?.isContentComplete == true
        }
        super.onPrepareOptionsMenu(menu)
    }

    @Suppress("DEPRECATION")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_add_bookmark -> readerViewModel.toggleBookmark()
            R.id.menu_goto_floor -> showGotoDialog()
            R.id.menu_share -> shareThread()
            R.id.menu_copy_url -> copyUrl()
            R.id.menu_nightmode -> ThemeManager.getInstance().setNightMode(true)
            R.id.menu_daymode -> ThemeManager.getInstance().setNightMode(false)
            R.id.menu_download -> readerViewModel.cacheThread()
            R.id.menu_show_whole_thread -> openWholeThread()
            R.id.menu_open_by_browser -> openInAppBrowser()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    @Suppress("DEPRECATION")
    private fun showGotoDialog() {
        val state = readerViewModel.uiState.value
        val pageData = currentPageData()
        val localMax = maxKnownFloor(pageData)
        val totalRows = pageData?.pagingInfo?.totalRows ?: pageData?.__ROWS ?: 0
        val estimatedMax = if (canEstimateFloorPage(pageData) && totalRows > 0) maxOf(0, totalRows - 1) else 0
        val floorMax = if (localMax != null) maxOf(localMax, estimatedMax) else estimatedMax

        val args = Bundle().apply {
            putInt("page", state.totalPages)
            putInt("floor_max", floorMax)
            putBoolean("can_page", state.totalPages > 0)
            putBoolean("can_floor", canGoToFloor())
        }
        val df = GotoDialogFragment().apply {
            arguments = args
            setTargetFragment(this@ArticleTabFragment, ActivityUtils.REQUEST_CODE_JUMP_PAGE)
        }
        val fm = requireActivity().supportFragmentManager
        val prev = fm.findFragmentByTag(GOTO_TAG)
        if (prev != null) {
            fm.beginTransaction().remove(prev).commit()
        }
        df.show(fm, GOTO_TAG)
    }

    private fun maxKnownFloor(pageData: ThreadData?): Int? {
        var maxFloor: Int? = null
        pageData?.rowList?.forEach { row ->
            if (ArticleRowPresentation.hasFloor(row) && (maxFloor == null || row.lou > maxFloor!!)) {
                maxFloor = row.lou
            }
        }
        return maxFloor
    }

    private fun canEstimateFloorPage(pageData: ThreadData?): Boolean {
        val paging = pageData?.pagingInfo
        if (paging != null) {
            return paging.canEstimateFloorPage && (paging.totalRows ?: 0) > 0
        }
        return (pageData?.__ROWS ?: 0) > 0
    }

    private fun canGoToFloor(): Boolean {
        val pageData = currentPageData()
        return canEstimateFloorPage(pageData) || maxKnownFloor(pageData) != null
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == ActivityUtils.REQUEST_CODE_TOPIC_POST && resultCode == Activity.RESULT_OK) {
            val replyTidKey = PostParam.EXTRA_REPLY_REFRESH_TID
            val hasReplyResult = data != null && data.hasExtra(replyTidKey)
            val tid = if (hasReplyResult) data!!.getIntExtra(replyTidKey, 0) else 0
            if (hasReplyResult) {
                if (tid > 0 && tid == currentTid() && PhoneConfiguration.getInstance().needUpdateAfterPost()) {
                    readerViewModel.refreshCurrentPage()
                }
            } else {
                readerViewModel.refreshCurrentPage()
            }
        } else if (requestCode == ActivityUtils.REQUEST_CODE_JUMP_PAGE && resultCode == Activity.RESULT_OK && data != null) {
            if (data.hasExtra("page")) {
                val targetPage = data.getIntExtra("page", 1).coerceIn(1, readerViewModel.uiState.value.totalPages.coerceAtLeast(1))
                readerViewModel.selectPage(targetPage)
            } else if (canGoToFloor()) {
                val floor = data.getIntExtra("floor", 0)
                val state = readerViewModel.uiState.value
                val pageData = currentPageData()
                val currentContains = pageData?.rowList?.any {
                    ArticleRowPresentation.hasFloor(it) && it.lou == floor
                } == true
                val pagingInfo = pageData?.pagingInfo
                val targetPage = when {
                    currentContains -> state.currentPage
                    pagingInfo != null -> pagingInfo.candidatePage(floor)
                    floor >= 0 -> ((floor / 20) + 1).coerceIn(1, state.totalPages.coerceAtLeast(1))
                    else -> null
                }
                if (targetPage != null && targetPage >= 1) {
                    readerViewModel.selectPage(targetPage)
                } else {
                    ToastUtils.info("当前内容中未找到目标楼层，无法确定其他页的位置")
                }
            }
        } else {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    companion object {
        private const val GOTO_TAG = "goto"
        private val IMAGE_SUFFIXES = arrayOf(".gif", ".jpg", ".png", ".jpeg", ".bmp", ".webp")
    }
}
