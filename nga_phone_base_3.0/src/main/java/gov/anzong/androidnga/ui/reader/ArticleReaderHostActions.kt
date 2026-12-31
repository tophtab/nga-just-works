package gov.anzong.androidnga.ui.reader

import android.content.Context
import android.os.Bundle
import androidx.fragment.app.FragmentManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.base.util.DeviceUtils
import gov.anzong.androidnga.base.util.ShareUtils
import gov.anzong.androidnga.base.util.ToastUtils
import sp.phone.ai.summary.FloorSummaryInput
import sp.phone.common.PhoneConfiguration
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.mvp.model.thread.ArticleSourceText
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.dialog.AiSummaryDialog
import sp.phone.ui.fragment.dialog.AvatarDialogFragment
import sp.phone.ui.fragment.dialog.BaseDialogFragment
import sp.phone.ui.fragment.dialog.VoteDialogHost
import sp.phone.util.FunctionUtils

data class ReaderDisplayPrefs(
    val fontSizeSp: Float,
    val webViewTextZoom: Int,
    val avatarSizePx: Int,
    val emoticonSizePx: Int,
    val showImages: Boolean,
    val showAvatars: Boolean,
    val showSignatures: Boolean,
    val isDark: Boolean,
)

fun readReaderDisplayPrefs(context: Context): ReaderDisplayPrefs {
    val config = PhoneConfiguration.getInstance()
    return ReaderDisplayPrefs(
        fontSizeSp = bodyFontSizeFromZoom(config.webViewTextZoom),
        webViewTextZoom = config.webViewTextZoom,
        avatarSizePx = config.avatarSize,
        emoticonSizePx = config.emoticonSize,
        showImages = config.isImageLoadEnabled(),
        showAvatars = config.isAvatarLoadEnabled(DeviceUtils.isWifiConnected(context)),
        showSignatures = config.isShowSignature(),
        isDark = ThemeManager.getInstance().isNightMode(),
    )
}

fun ArticleReaderViewModel.applyDisplayPrefs(prefs: ReaderDisplayPrefs) {
    updateDisplayPrefs(
        fontSizeSp = prefs.fontSizeSp,
        showImages = prefs.showImages,
        showAvatars = prefs.showAvatars,
        showSignatures = prefs.showSignatures,
        isDark = prefs.isDark,
        webViewTextZoom = prefs.webViewTextZoom,
        avatarSizePx = prefs.avatarSizePx,
        emoticonSizePx = prefs.emoticonSizePx,
    )
}

/** Shared stateless floor actions and base callback wiring for online and cached thread readers. */
object ArticleReaderHostActions {

    fun openFloorAiSummary(
        context: Context,
        floor: ArticleFloorItem,
        threadTitle: String,
        currentDialog: AiSummaryDialog?,
        canDeliverResult: () -> Boolean,
    ): AiSummaryDialog? {
        val input = try {
            FloorSummaryInput.fromRow(threadTitle, floor.row)
        } catch (e: IllegalArgumentException) {
            ToastUtils.info(e.message ?: "无法总结当前楼层")
            return currentDialog
        }
        currentDialog?.dismiss()
        return AiSummaryDialog.showFloor(context, input) {
            if (canDeliverResult()) input.target else null
        }
    }

    fun openAvatarDialog(
        context: Context,
        fragmentManager: FragmentManager?,
        floor: ArticleFloorItem,
    ) {
        if (floor.isAnonymous) {
            ToastUtils.info("这白痴匿名了,神马都看不到")
            return
        }
        if (!ArticleRowPresentation.hasUser(floor.row)) return
        val url = floor.avatarUrl
        if (fragmentManager != null && !url.isNullOrBlank()) {
            val bundle = Bundle().apply {
                putString("name", floor.authorName)
                putString("url", url)
            }
            BaseDialogFragment.show(fragmentManager, bundle, AvatarDialogFragment::class.java)
        } else {
            PostLinkNavigator.openUserProfile(context, floor.authorId, floor.authorName)
        }
    }

    fun copyFloorText(context: Context, floor: ArticleFloorItem) {
        val plain = ArticleSourceText.editableContent(floor.row.content).trim()
        if (plain.isNotEmpty()) {
            FunctionUtils.copyToClipboard(context, plain)
        } else {
            ToastUtils.info("暂无可复制内容")
        }
    }

    fun formatShareBody(url: String, subject: String, floorLabel: String = ""): String = buildString {
        if (subject.isNotBlank()) {
            append("《").append(subject).append("》")
            if (floorLabel.isNotBlank()) append(" [").append(floorLabel).append("]")
            append(" - 艾泽拉斯国家地理论坛，地址：")
        }
        append(url).append(" (分享自 NGA Just Works)")
    }

    fun shareLink(context: Context, url: String, subject: String, floorLabel: String = "") {
        ShareUtils.shareText(context, context.getString(R.string.share), formatShareBody(url, subject, floorLabel))
    }

    fun shareFloor(context: Context, floor: ArticleFloorItem, fallbackTid: Int, subject: String) {
        val host = Utils.getNGAHost().trimEnd('/')
        val tid = floor.tid.takeIf { it > 0 } ?: fallbackTid
        val url = if (floor.pid > 0) "$host/read.php?pid=${floor.pid}" else "$host/read.php?tid=$tid"
        shareLink(context, url, subject, floor.floorLabel)
    }

    fun handleQuoteJump(
        context: Context,
        viewModel: ArticleReaderViewModel,
        currentTid: Int,
        pid: String?,
        tid: String?,
    ) {
        PostLinkNavigator.openQuote(context, pid, tid) { pidInt, tidInt ->
            if (pidInt > 0 && (tidInt == 0 || tidInt == currentTid)) {
                val loadedPage = viewModel.uiState.value.pages.entries.firstOrNull { (_, pageState) ->
                    pageState is ArticlePageState.Content && pageState.floors.any { it.pid == pidInt }
                }?.key
                if (loadedPage != null) {
                    viewModel.jumpToAnchor(loadedPage, pid = pidInt)
                    return@openQuote true
                }
            }
            false
        }
    }

    fun currentPageImages(viewModel: ArticleReaderViewModel): List<String> =
        (viewModel.uiState.value.let { it.pages[it.currentPage] } as? ArticlePageState.Content)
            ?.floors?.flatMap { it.allImageUrls }?.distinct().orEmpty()

    fun baseCallbacks(
        contextProvider: () -> Context?,
        fragmentManagerProvider: () -> FragmentManager?,
        viewModel: ArticleReaderViewModel,
        fallbackTitleProvider: () -> String,
        shareSubjectProvider: () -> String = { viewModel.uiState.value.title.ifBlank(fallbackTitleProvider) },
        currentTidProvider: () -> Int,
        onBack: () -> Unit,
        onAiSummaryFloor: (ArticleFloorItem) -> Unit,
    ): ArticleReaderCallbacks = ArticleReaderCallbacks(
        onBack = onBack,
        onTitleClick = {
            val title = viewModel.uiState.value.title.ifBlank(fallbackTitleProvider)
            if (title.isNotBlank()) FunctionUtils.copyToClipboard(contextProvider(), title)
        },
        onPageSelected = { viewModel.selectPage(it) },
        onRefreshPage = { viewModel.selectPage(it, forceRefresh = true) },
        onToggleBanAuthor = { viewModel.toggleBanUser(it) },
        onAiSummaryFloor = onAiSummaryFloor,
        onOpenVoteDialog = { floor -> contextProvider()?.let { VoteDialogHost.show(it, floor.row) } },
        onAuthorClick = { uid, username -> contextProvider()?.let { PostLinkNavigator.openUserProfile(it, uid, username) } },
        onAvatarClick = { floor -> contextProvider()?.let { openAvatarDialog(it, fragmentManagerProvider(), floor) } },
        onCopyFloorText = { floor -> contextProvider()?.let { copyFloorText(it, floor) } },
        onShareFloor = { floor ->
            contextProvider()?.let { shareFloor(it, floor, currentTidProvider(), shareSubjectProvider()) }
        },
        onLinkClick = { url, kind ->
            contextProvider()?.let {
                PostLinkNavigator.openLink(it, url, kind, galleryImagesProvider = { currentPageImages(viewModel) })
            }
        },
        onImageClick = { fullUrl, allImages ->
            contextProvider()?.let { PostLinkNavigator.openImageViewer(it, fullUrl, allImages) }
        },
        onQuoteJump = { pid, tid ->
            contextProvider()?.let { handleQuoteJump(it, viewModel, currentTidProvider(), pid, tid) }
        },
        onAttachmentClick = { attachment ->
            contextProvider()?.let { PostLinkNavigator.openAttachment(it, attachment) }
        },
        onAudioClick = { url, _ -> contextProvider()?.let { PostLinkNavigator.openExternalUrl(it, url) } },
        onVideoClick = { url, _ -> contextProvider()?.let { PostLinkNavigator.openExternalUrl(it, url) } },
        onAnchorConsumed = { viewModel.consumePendingAnchor(it) },
    )
}
