package gov.anzong.androidnga.ui.profile

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.justwen.androidnga.base.router.AppRouter
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.activity.ArticleListActivity
import gov.anzong.androidnga.activity.TopicListActivity
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.core.ast.ForumAstParser
import gov.anzong.androidnga.core.ast.LinkKind
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.gallery.ImageZoomActivity
import gov.anzong.androidnga.ui.reader.body.PostBodyCallbacks
import gov.anzong.androidnga.ui.reader.body.PostBodyTokens
import gov.anzong.androidnga.ui.reader.body.PostDocumentRenderer
import gov.anzong.androidnga.ui.reader.body.rememberClassicPostBodyTokens
import sp.phone.common.PhoneConfiguration
import sp.phone.http.bean.AdminForumsData
import sp.phone.http.bean.ProfileData
import java.math.BigInteger

data class ClassicProfileUiState(
    val profile: ProfileData? = null,
    val avatarUrl: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val isLoaded: Boolean = false,
    val isSelf: Boolean = false,
    val canSendMessage: Boolean = false,
    val canModifyAvatar: Boolean = false,
    val canToggleBlacklist: Boolean = false,
    val isBlacklisted: Boolean = false,
    val contentVersion: Long = 0L,
)

data class ClassicProfileCallbacks(
    val onAvatarClick: () -> Unit,
    val onModifySignature: () -> Unit,
    val onOpenAdminForum: (String) -> Unit,
    val onRetry: () -> Unit,
    val canNavigateSignature: () -> Boolean,
)

@Composable
fun ClassicProfileScreen(uiState: ClassicProfileUiState, callbacks: ClassicProfileCallbacks, modifier: Modifier = Modifier) {
    val profile = uiState.profile
    when {
        profile == null && uiState.isLoading -> ProfileStatusBox(modifier) {
            CircularProgressIndicator()
            Text("正在读取个人资料…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        profile == null && uiState.errorMessage != null -> ProfileStatusBox(modifier.padding(32.dp)) {
            Text(uiState.errorMessage, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Button(onClick = callbacks.onRetry) { Text(stringResource(R.string.btn_reload)) }
        }
        profile == null -> Box(modifier = modifier.fillMaxSize())
        else -> {
            val adminForums = profile.adminForums.orEmpty()
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (uiState.isLoading) item(key = "loading-bar") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                item(key = "header") { ProfileHeaderCard(profile, uiState.avatarUrl, callbacks.onAvatarClick) }
                item(key = "basic-info") { ProfileBasicInfoCard(profile) }
                if (adminForums.isNotEmpty()) item(key = "admin-forums") { ProfileAdminForumsCard(adminForums, callbacks.onOpenAdminForum) }
                item(key = "reputation") { ProfileReputationCard(profile) }
                item(key = "signature") {
                    ProfileSignatureCard(profile.sign.orEmpty(), uiState.isSelf, callbacks.onModifySignature, callbacks.canNavigateSignature)
                }
                item(key = "bottom-spacer") { Spacer(Modifier.navigationBarsPadding().height(12.dp)) }
            }
        }
    }
}

@Composable
private fun ProfileStatusBox(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun ProfileCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        content = content,
    )
}

@Composable
private fun ProfileTwoColumnFields(fields: List<Pair<String, String>>) {
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    fields.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
            pair.forEach { (label, value) ->
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = labelColor, fontWeight = FontWeight.Medium)) { append("$label：") }
                        append(value)
                    },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileHeaderCard(profile: ProfileData, avatarUrl: String?, onAvatarClick: () -> Unit) {
    val context = LocalContext.current
    val fallback = painterResource(com.justwen.androidnga.module.message.R.drawable.default_avatar)
    val (stateLabel, stateColorRes) = when {
        profile.isMuted -> "已禁言" to R.color.color_state_muted
        profile.isNuked -> "NUKED(?)" to R.color.color_state_nuked
        else -> "已激活" to R.color.color_state_active
    }
    val stateColor = colorResource(stateColorRes)
    val mutedTime = profile.mutedTime.readableOrNull()?.takeUnless { it.trimStart().firstOrNull() in listOf('{', '[') }

    ProfileCard {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(avatarUrl?.takeIf(String::isNotBlank)).diskCachePolicy(CachePolicy.ENABLED).build(),
                contentDescription = profile.userName.readable("用户头像"),
                placeholder = fallback,
                error = fallback,
                fallback = fallback,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(64.dp).clip(CircleShape).clickable(onClick = onAvatarClick),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(profile.userName.readable("UID ${profile.uid.orEmpty()}"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("用户ID : ${profile.uid.orEmpty()}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    profile.memberGroup.readableOrNull()?.let { ProfileBadge(it, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)) }
                    ProfileBadge(stateLabel, stateColor, stateColor.copy(alpha = 0.14f))
                }
                if (profile.isMuted && mutedTime != null) {
                    Text(mutedTime, style = MaterialTheme.typography.labelMedium, color = colorResource(R.color.color_state_muted))
                }
            }
        }
    }
}

@Composable
private fun ProfileBadge(text: String, textColor: Color, containerColor: Color) {
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(containerColor).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, color = textColor)
    }
}

@Composable
private fun ProfileBasicInfoCard(profile: ProfileData) {
    val money = remember(profile.money) { profile.money?.toBigIntegerOrNull() ?: BigInteger.ZERO }
    val hundred = BigInteger.valueOf(100)
    val tenThousand = BigInteger.valueOf(10000)
    val coins = listOf(
        money.divide(tenThousand).toString() to R.drawable.gold,
        money.remainder(tenThousand).divide(hundred).toString() to R.drawable.silver,
        money.remainder(hundred).toString() to R.drawable.copper,
    )
    val fields = buildList {
        add("发帖数" to profile.postCount.readable())
        add("注册日期" to profile.registerDate.readable())
        add("用户组" to profile.memberGroup.readable())
        add("属地" to profile.ipLoc.readable())
        profile.emailAddress.readableOrNull()?.let { add("邮箱" to it) }
        profile.phoneNumber.readableOrNull()?.let { add("电话" to it) }
    }
    ProfileCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("基础信息", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("金钱：", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                coins.forEachIndexed { idx, (amount, iconRes) ->
                    if (idx > 0) Spacer(Modifier.width(8.dp))
                    Text(amount, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(2.dp))
                    Image(painterResource(iconRes), contentDescription = null, modifier = Modifier.size(14.dp))
                }
            }
            ProfileTwoColumnFields(fields)
        }
    }
}

@Composable
private fun ProfileAdminForumsCard(adminForums: List<AdminForumsData>, onOpenAdminForum: (String) -> Unit) {
    ProfileCard {
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("管理权限", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                Text("在以下版面担任版主", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            adminForums.forEachIndexed { index, forum ->
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                val fid = forum.fid.orEmpty()
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(enabled = fid.isNotBlank()) { onOpenAdminForum(fid) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(forum.forumName.readable("未命名板块"), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        if (fid.isNotBlank()) Text("FID $fid", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ProfileReputationCard(profile: ProfileData) {
    val fame = remember(profile.frame) {
        profile.frame?.toBigDecimalOrNull()?.movePointLeft(1)?.stripTrailingZeros()?.toPlainString() ?: profile.frame.readable()
    }
    val entries = listOf("威望" to fame) + profile.reputationEntryList.orEmpty().map { it.name.readable("声望") to it.data.readable() }
    ProfileCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("声望", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                Text("表示与 论坛/某版面/某用户 的关系", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ProfileTwoColumnFields(entries)
        }
    }
}

@Composable
private fun ProfileSignatureCard(signature: String, isSelf: Boolean, onModifySignature: () -> Unit, canNavigate: () -> Boolean) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val tokens = rememberClassicPostBodyTokens(fontSizeSp = 14f, isDark = isDark)
    ProfileCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("签名", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                if (isSelf) {
                    TextButton(onClick = onModifySignature, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) { Text("修改签名") }
                }
            }
            ProfileSignatureBody(signature = signature, tokens = tokens, canNavigate = canNavigate)
        }
    }
}

/** Shared signature AST renderer for both Classic and Miuix profile screens. */
@Composable
internal fun ProfileSignatureBody(signature: String, tokens: PostBodyTokens, canNavigate: () -> Boolean, modifier: Modifier = Modifier) {
    val displaySignature = remember(signature) { signature.takeIf { it.isNotBlank() && it != "N/A" } ?: "无签名" }
    val document = remember(displaySignature) {
        ForumAstParser.parse(displaySignature, htmlData = runCatching { HtmlData.create(displaySignature, Utils.getNGAHost()) }.getOrNull())
    }
    val showImages = remember { runCatching { PhoneConfiguration.getInstance().isImageLoadEnabled() }.getOrDefault(true) }
    val callbacks = rememberProfileSignatureCallbacks(canNavigate)
    key(displaySignature) {
        PostDocumentRenderer(document = document, tokens = tokens, showImages = showImages, callbacks = callbacks, modifier = modifier.fillMaxWidth())
    }
}

private val SIGNATURE_IMAGE_SUFFIXES = listOf(".gif", ".jpg", ".png", ".jpeg", ".bmp", ".webp")

@Composable
internal fun rememberProfileSignatureCallbacks(canNavigate: () -> Boolean): PostBodyCallbacks {
    val context = LocalContext.current
    val currentCanNavigate by rememberUpdatedState(canNavigate)
    fun guarded(block: () -> Unit) { if (currentCanNavigate()) block() }
    return remember(context) {
        PostBodyCallbacks(
            onLinkClick = { url, kind -> guarded { openSignatureUrl(context, url, kind) } },
            onImageClick = { fullUrl, allImages -> guarded { openSignatureImage(context, fullUrl, allImages) } },
            onUserClick = { uid, username -> guarded { openSignatureUser(context, uid, username) } },
            onQuoteJump = { pid, tid -> guarded { openSignatureQuote(context, pid, tid) } },
            onAudioClick = { url, _ -> guarded { openExternalSignatureUrl(context, url) } },
            onVideoClick = { url, _ -> guarded { openExternalSignatureUrl(context, url) } },
        )
    }
}

private fun normalizeSignatureUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    return if (trimmed.isEmpty() || trimmed.startsWith("http", true) || trimmed.startsWith("market", true)) trimmed else "http://$trimmed"
}

private fun matchesDomainPath(domains: Array<String>, url: String, path: String): Boolean =
    domains.any { domain ->
        val prefix = "$domain/$path"
        url.startsWith(prefix, startIndex = "http://".length) || url.startsWith(prefix, startIndex = "https://".length)
    }

private fun openSignatureUrl(context: Context, rawUrl: String, kind: LinkKind) {
    val url = normalizeSignatureUrl(rawUrl).ifEmpty { return }
    val domains = runCatching { context.resources.getStringArray(gov.anzong.androidnga.common.R.array.nga_domain_no_http) }.getOrDefault(emptyArray())
    if (kind == LinkKind.Topic || kind == LinkKind.Post || matchesDomainPath(domains, url, "read.php?")) {
        runCatching { context.startActivity(Intent(context, ArticleListActivity::class.java).setData(Uri.parse(url)).putExtra("fromreplyactivity", 1)) }
        return
    }
    if (matchesDomainPath(domains, url, "thread.php?")) {
        runCatching { context.startActivity(Intent(context, TopicListActivity::class.java).setData(Uri.parse(url))) }
        return
    }
    if (kind == LinkKind.User || domains.any { url.contains("$it/nuke.php?func=ucp&") }) {
        val uri = Uri.parse(url)
        val uid = uri.getQueryParameter("uid")?.takeIf(String::isNotBlank)
        val username = uri.getQueryParameter("username")?.takeIf(String::isNotBlank)
        if (uid != null || username != null) { openSignatureUser(context, uid, username); return }
    }
    val lowerPath = runCatching { Uri.parse(url).path?.lowercase() }.getOrNull() ?: url.lowercase()
    if (SIGNATURE_IMAGE_SUFFIXES.any(lowerPath::endsWith)) { openSignatureImage(context, url, listOf(url)); return }
    openExternalSignatureUrl(context, url)
}

private fun openSignatureImage(context: Context, fullUrl: String, allImages: List<String>) {
    val intent = Intent(context, ImageZoomActivity::class.java).apply {
        putExtra(ImageZoomActivity.KEY_GALLERY_URLS, allImages.ifEmpty { listOf(fullUrl) }.toTypedArray())
        putExtra(ImageZoomActivity.KEY_GALLERY_CUR_URL, fullUrl)
    }
    runCatching { context.startActivity(intent) }
}

private fun openSignatureUser(context: Context, uid: String?, username: String?) {
    val cleanUid = uid?.trim()?.takeIf(String::isNotEmpty)
    val cleanUsername = username?.trim()?.takeIf(String::isNotEmpty)
    when {
        cleanUid != null -> AppRouter.build(ARouterConstants.ACTIVITY_PROFILE).withString("mode", "uid").withString("uid", cleanUid).navigation(context)
        cleanUsername != null -> AppRouter.build(ARouterConstants.ACTIVITY_PROFILE).withString("mode", "username").withString("username", cleanUsername).navigation(context)
    }
}

private fun openSignatureQuote(context: Context, pid: String?, tid: String?) {
    val query = listOfNotNull(pid?.takeIf(String::isNotBlank)?.let { "pid=$it" }, tid?.takeIf(String::isNotBlank)?.let { "tid=$it" }).joinToString("&")
    if (query.isEmpty()) return
    val host = runCatching { Utils.getNGAHost().trimEnd('/') }.getOrDefault("https://bbs.nga.cn")
    runCatching { context.startActivity(Intent(context, ArticleListActivity::class.java).setData(Uri.parse("$host/read.php?$query")).putExtra("fromreplyactivity", 1)) }
}

private fun openExternalSignatureUrl(context: Context, rawUrl: String) {
    val url = normalizeSignatureUrl(rawUrl).ifEmpty { return }
    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: ActivityNotFoundException) {}
}

private fun String?.readable(fallback: String = "暂无资料"): String = readableOrNull() ?: fallback
private fun String?.readableOrNull(): String? = this?.takeIf { it.isNotBlank() && it != "N/A" }
