package gov.anzong.androidnga.activity

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.ViewModelProvider
import com.justwen.androidnga.base.router.AppRouter
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.base.util.DeviceUtils
import gov.anzong.androidnga.base.util.ShareUtils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.core.ast.LinkKind
import gov.anzong.androidnga.gallery.ImageZoomActivity
import gov.anzong.androidnga.ui.reader.ArticlePageState
import gov.anzong.androidnga.ui.reader.ArticleReaderCallbacks
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModel
import gov.anzong.androidnga.ui.reader.articleReaderComposeView
import gov.anzong.androidnga.ui.reader.bodyFontSizeFromZoom
import kotlinx.coroutines.Job
import sp.phone.common.PhoneConfiguration
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.thread.ArticleAccounts
import sp.phone.mvp.model.thread.ArticleCacheEntry
import sp.phone.mvp.model.thread.ArticleCacheStore
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey
import sp.phone.task.TaskCoroutineBridge
import sp.phone.theme.ThemeManager
import sp.phone.util.FunctionUtils
import sp.phone.util.StringUtils

/** Reads one validated cache entry; its tabs always carry actual stored page numbers. */
class ArticleCacheActivity : BaseActivity() {

    private var mRequestParam: ArticleListParam? = null
    private var mEntry: ArticleCacheEntry? = null
    private var mCacheLoad: Job? = null

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        setComposeEnabled(true)
        mRequestParam = intent.getParcelableExtra(ParamKey.KEY_PARAM)
        super.onCreate(savedInstanceState)
        val requestParam = mRequestParam
        if (requestParam == null || !requestParam.loadCache || requestParam.pid != 0 ||
            requestParam.authorId != 0 || requestParam.searchPost != 0
        ) {
            finish()
            return
        }
        val entry = try {
            ArticleCacheEntry.from(requestParam).also { mEntry = it }
        } catch (_: IllegalArgumentException) {
            finish()
            return
        }
        if (!ownerMatches()) {
            finish()
            return
        }
        title = requestParam.title
        mCacheLoad = TaskCoroutineBridge.runAsync(
            work = { ArticleCacheStore(filesDir).pages(entry, ArticleAccounts.currentOwner()) },
            onResult = { pages ->
                if (!isFinishing && !isDestroyed && ownerMatches()) {
                    if (pages.isEmpty()) {
                        failLoad()
                    } else {
                        initViews(pages)
                    }
                }
            },
            onError = {
                if (!isFinishing && !isDestroyed) failLoad()
            },
        )
    }

    private fun ownerMatches(): Boolean {
        val entry = mEntry
        return entry != null && (entry.owner == null || entry.owner == ArticleAccounts.currentOwner())
    }

    private fun failLoad() {
        ToastUtils.error("读取缓存失败！")
        finish()
    }

    private fun initViews(pages: List<Int>) {
        val requestParam = mRequestParam ?: return
        val viewModel = ViewModelProvider(this)[ArticleReaderViewModel::class.java]
        val config = PhoneConfiguration.getInstance()
        val fontSizeSp = bodyFontSizeFromZoom(config.webViewTextZoom)
        val showImages = config.isImageLoadEnabled()
        val showAvatars = config.isAvatarLoadEnabled(DeviceUtils.isWifiConnected(this))
        val showSignatures = config.isShowSignature()
        val isDark = ThemeManager.getInstance().isNightMode()

        viewModel.initializeCached(
            param = requestParam,
            pages = pages,
            initialTitle = requestParam.title.orEmpty(),
            fontSizeSp = fontSizeSp,
            showImages = showImages,
            showAvatars = showAvatars,
            showSignatures = showSignatures,
            isMiuixStyle = isMiuixPage(),
            isDark = isDark,
            webViewTextZoom = config.webViewTextZoom,
            avatarSizePx = config.avatarSize,
            emoticonSizePx = config.emoticonSize,
        )

        val callbacks = ArticleReaderCallbacks(
            onBack = { finish() },
            onTitleClick = {
                val title = viewModel.uiState.value.title.ifBlank { requestParam.title.orEmpty() }
                if (title.isNotBlank()) FunctionUtils.copyToClipboard(this, title)
            },
            onPageSelected = { page -> viewModel.selectPage(page) },
            onRefreshPage = { page -> viewModel.selectPage(page, forceRefresh = true) },
            onAuthorClick = { uid, username -> openUserProfile(uid, username) },
            onImageClick = { fullUrl, allImages -> openImageGallery(fullUrl, allImages) },
            onCopyFloorText = { floor ->
                val raw = floor.row.content.orEmpty()
                val text = (StringUtils.unEscapeHtml(raw) ?: raw)
                    .replace("<br/>", "\n")
                    .replace("<br>", "\n")
                FunctionUtils.copyToClipboard(this, text)
            },
            onShareFloor = { floor ->
                val host = Utils.getNGAHost().trimEnd('/')
                val tid = floor.tid.takeIf { it > 0 } ?: requestParam.tid
                val url = if (floor.pid > 0) "$host/read.php?pid=${floor.pid}" else "$host/read.php?tid=$tid"
                val subject = viewModel.uiState.value.title.ifBlank { requestParam.title.orEmpty() }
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
                val loadedPage = if (pidInt > 0 && (tidInt == 0 || tidInt == requestParam.tid)) {
                    viewModel.uiState.value.pages.entries.firstOrNull { (_, pageState) ->
                        pageState is ArticlePageState.Content && pageState.floors.any { it.pid == pidInt }
                    }?.key
                } else null
                if (loadedPage != null) {
                    viewModel.selectPage(loadedPage)
                } else if (pidInt > 0 || tidInt > 0) {
                    startActivity(Intent(this, ArticleListActivity::class.java).apply {
                        putExtra(ParamKey.KEY_PARAM, ArticleListParam().apply {
                            this.tid = if (tidInt > 0) tidInt else if (pidInt > 0) 0 else requestParam.tid
                            this.pid = pidInt
                            this.page = 1
                        })
                        putExtra("fromreplyactivity", 1)
                    })
                }
            },
            onLinkClick = { url, kind -> openLink(url, kind) },
        )

        setContentView(
            articleReaderComposeView(
                context = this,
                activity = this,
                stateFlow = viewModel.uiState,
                isDark = isDark,
                currentUserIdProvider = { UserManagerImpl.getInstance().activeUser?.userId },
                callbacks = callbacks,
            ),
        )
    }

    private fun openImageGallery(fullUrl: String, allImages: List<String>) {
        val urls = if (allImages.isNotEmpty()) allImages else listOf(fullUrl)
        val intent = Intent(this, ImageZoomActivity::class.java).apply {
            putExtra(ImageZoomActivity.KEY_GALLERY_URLS, urls.toTypedArray())
            putExtra(ImageZoomActivity.KEY_GALLERY_CUR_URL, fullUrl)
        }
        startActivity(intent)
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
        val targetUrl = if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true) &&
            !trimmed.startsWith("market://", ignoreCase = true)
        ) {
            "https://$trimmed"
        } else {
            trimmed
        }
        val uri = Uri.parse(targetUrl)
        val intent = when {
            kind == LinkKind.Post || kind == LinkKind.Topic || targetUrl.contains("/read.php?", ignoreCase = true) -> {
                Intent(this, ArticleListActivity::class.java).apply {
                    data = uri
                    putExtra("fromreplyactivity", 1)
                }
            }

            targetUrl.contains("/thread.php?", ignoreCase = true) -> {
                Intent(this, TopicListActivity::class.java).apply {
                    data = uri
                }
            }

            else -> Intent(Intent.ACTION_VIEW, uri)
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
        if (mEntry != null && !ownerMatches()) finish()
    }

    override fun onDestroy() {
        mCacheLoad?.cancel()
        super.onDestroy()
    }
}
