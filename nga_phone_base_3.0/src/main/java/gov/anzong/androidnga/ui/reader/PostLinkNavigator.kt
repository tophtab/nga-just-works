package gov.anzong.androidnga.ui.reader

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.justwen.androidnga.base.router.AppRouter
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.core.ast.AttachmentItem
import gov.anzong.androidnga.core.ast.LinkKind
import gov.anzong.androidnga.gallery.ImageZoomActivity
import sp.phone.common.PhoneConfiguration
import sp.phone.mvp.model.thread.ArticleNavigation
import sp.phone.param.ArticleLinkParser
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey
import sp.phone.util.FunctionUtils
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

sealed interface PostLinkTarget {
    data class Article(val param: ArticleListParam) : PostLinkTarget
    data class ThreadList(val url: String) : PostLinkTarget
    data class UserProfile(val uid: String?, val username: String?) : PostLinkTarget
    data class Image(val url: String) : PostLinkTarget
    data class External(val url: String) : PostLinkTarget
}

sealed interface UserProfileTarget {
    data class ByUid(val uid: String) : UserProfileTarget
    data class ByUsername(val username: String) : UserProfileTarget
}

/** Shared stateless router for NGA post/signature links, profiles, quotes, images, and attachments. */
object PostLinkNavigator {

    private val SUPPORTED_SCHEMES = listOf("http://", "https://", "nga://", "market://")

    private fun defaultNgaHost(): String =
        runCatching { Utils.getNGAHost() }.getOrDefault("https://bbs.nga.cn")

    fun normalizeUrl(raw: String, ngaHost: String = defaultNgaHost()): String? {
        val trimmed = raw.trim().ifEmpty { return null }
        return when {
            SUPPORTED_SCHEMES.any { trimmed.startsWith(it, ignoreCase = true) } -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> ngaHost.trimEnd('/') + trimmed
            else -> "https://$trimmed"
        }
    }

    fun resolveLink(
        rawUrl: String,
        kind: LinkKind = LinkKind.Web,
        ngaHost: String = defaultNgaHost(),
    ): PostLinkTarget? {
        val normalized = normalizeUrl(rawUrl, ngaHost) ?: return null
        ArticleLinkParser.parse(normalized)?.let { return PostLinkTarget.Article(it) }
        if (ArticleLinkParser.isThreadListUrl(normalized)) return PostLinkTarget.ThreadList(normalized)
        ArticleLinkParser.parseUserProfileQuery(normalized)?.let { (uid, username) ->
            return PostLinkTarget.UserProfile(uid, username)
        }
        if (kind == LinkKind.User) {
            parseQueryUserProfile(normalized)?.let { (uid, username) ->
                return PostLinkTarget.UserProfile(uid, username)
            }
        }
        if (ArticleLinkParser.isImageUrl(normalized)) return PostLinkTarget.Image(normalized)
        return PostLinkTarget.External(normalized)
    }

    fun resolveUserProfile(uid: String?, username: String?): UserProfileTarget? {
        val cleanUid = uid?.trim()?.takeIf { it.isNotEmpty() && it != "0" && it != "-1" }
        val cleanName = username?.trim()?.takeIf(String::isNotEmpty)
        return when {
            cleanUid != null -> UserProfileTarget.ByUid(cleanUid)
            cleanName != null -> UserProfileTarget.ByUsername(cleanName)
            else -> null
        }
    }

    fun parseQuoteTarget(pid: String?, tid: String?): Pair<Int, Int>? {
        val pidInt = pid?.trim()?.toIntOrNull() ?: 0
        val tidInt = tid?.trim()?.toIntOrNull() ?: 0
        return if (pidInt > 0 || tidInt > 0) pidInt to tidInt else null
    }

    fun openLink(
        context: Context,
        rawUrl: String,
        kind: LinkKind = LinkKind.Web,
        galleryImagesProvider: () -> List<String> = { emptyList() },
        showAnonymousToast: Boolean = true,
        showExternalErrorToast: Boolean = true,
    ) {
        when (val target = resolveLink(rawUrl, kind)) {
            null -> return
            is PostLinkTarget.Article -> openArticle(context, target.param)
            is PostLinkTarget.ThreadList -> openThreadList(context, target.url)
            is PostLinkTarget.UserProfile -> openUserProfile(context, target.uid, target.username, showAnonymousToast)
            is PostLinkTarget.Image -> {
                val pageImages = galleryImagesProvider()
                val gallery = if (target.url in pageImages) pageImages else listOf(target.url)
                openImageViewer(context, target.url, gallery)
            }
            is PostLinkTarget.External -> launchExternalUrl(context, target.url, showExternalErrorToast)
        }
    }

    fun openArticle(context: Context, param: ArticleListParam) {
        context.startActivity(
            Intent(context, PhoneConfiguration.getInstance().articleActivityClass).apply {
                putExtra(ParamKey.KEY_PARAM, param)
                putExtra("fromreplyactivity", 1)
            },
        )
    }

    fun openThreadList(context: Context, url: String) {
        context.startActivity(
            Intent(context, PhoneConfiguration.getInstance().topicActivityClass).setData(Uri.parse(url)),
        )
    }

    fun openUserProfile(
        context: Context,
        uid: String?,
        username: String?,
        showAnonymousToast: Boolean = true,
    ) {
        when (val target = resolveUserProfile(uid, username)) {
            is UserProfileTarget.ByUid -> AppRouter.build(ARouterConstants.ACTIVITY_PROFILE)
                .withString("mode", "uid")
                .withString("uid", target.uid)
                .navigation(context)
            is UserProfileTarget.ByUsername -> AppRouter.build(ARouterConstants.ACTIVITY_PROFILE)
                .withString("mode", "username")
                .withString("username", target.username)
                .navigation(context)
            null -> if (showAnonymousToast) ToastUtils.info("这白痴匿名了,神马都看不到")
        }
    }

    fun openImageViewer(context: Context, fullUrl: String, allImages: List<String> = emptyList()) {
        if (fullUrl.isBlank()) return
        context.startActivity(
            Intent(context, ImageZoomActivity::class.java).apply {
                putExtra(ImageZoomActivity.KEY_GALLERY_URLS, allImages.ifEmpty { listOf(fullUrl) }.toTypedArray())
                putExtra(ImageZoomActivity.KEY_GALLERY_CUR_URL, fullUrl)
            },
        )
    }

    fun openQuote(
        context: Context,
        pid: String?,
        tid: String?,
        onInPageJump: ((pid: Int, tid: Int) -> Boolean)? = null,
    ) {
        val (pidInt, tidInt) = parseQuoteTarget(pid, tid) ?: return
        if (onInPageJump != null && onInPageJump(pidInt, tidInt)) return
        openArticle(context, ArticleNavigation.fromQuote(tidInt, pidInt))
    }

    fun openAttachment(
        context: Context,
        attachment: AttachmentItem,
        showExternalErrorToast: Boolean = true,
    ) {
        val url = attachment.fullUrl.ifBlank { attachment.url }
        if (url.isBlank()) return
        if (attachment.isImage) {
            openImageViewer(context, url, listOf(url))
        } else {
            openExternalUrl(context, url, showExternalErrorToast)
        }
    }

    fun openExternalUrl(context: Context, rawUrl: String, showErrorToast: Boolean = true) {
        val normalized = normalizeUrl(rawUrl) ?: return
        launchExternalUrl(context, normalized, showErrorToast)
    }

    private fun launchExternalUrl(context: Context, normalizedUrl: String, showErrorToast: Boolean) {
        try {
            FunctionUtils.openUrlByDefaultBrowser(context, normalizedUrl)
        } catch (_: ActivityNotFoundException) {
            if (showErrorToast) ToastUtils.info("无法打开链接")
        }
    }

    private fun parseQueryUserProfile(url: String): Pair<String?, String?>? {
        val query = url.substringAfter('?', "").substringBefore('#')
        if (query.isEmpty()) return null
        var uid: String? = null
        var username: String? = null
        for (part in query.split('&')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val key = part.substring(0, eq)
            val rawValue = part.substring(eq + 1)
            when (key) {
                "uid" -> uid = rawValue
                "username" -> username = runCatching {
                    URLDecoder.decode(rawValue, StandardCharsets.UTF_8.name())
                }.getOrDefault(rawValue)
            }
        }
        return if (!uid.isNullOrBlank() || !username.isNullOrBlank()) uid to username else null
    }
}
