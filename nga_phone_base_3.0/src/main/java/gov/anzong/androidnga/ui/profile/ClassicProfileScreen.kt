package gov.anzong.androidnga.ui.profile

import android.content.Context
import android.graphics.Canvas
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.decode.ForumDecoder
import gov.anzong.androidnga.ui.miuix.MiuixSignatureHtml
import sp.phone.http.bean.AdminForumsData
import sp.phone.http.bean.ProfileData
import sp.phone.view.webview.WebViewClientEx
import sp.phone.view.webview.WebViewEx
import java.math.BigInteger
import kotlin.math.ceil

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
fun ClassicProfileScreen(
    uiState: ClassicProfileUiState,
    callbacks: ClassicProfileCallbacks,
    modifier: Modifier = Modifier,
) {
    val profile = uiState.profile
    when {
        profile == null && uiState.isLoading -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = "正在读取个人资料…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        profile == null && uiState.errorMessage != null -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = uiState.errorMessage,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Button(onClick = callbacks.onRetry) {
                        Text(text = stringResource(R.string.btn_reload))
                    }
                }
            }
        }

        profile == null -> {
            Box(modifier = modifier.fillMaxSize())
        }

        else -> {
            val adminForums = profile.adminForums.orEmpty()
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (uiState.isLoading) {
                    item(key = "loading-bar") {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }

                item(key = "header") {
                    ProfileHeaderCard(
                        profile = profile,
                        avatarUrl = uiState.avatarUrl,
                        onAvatarClick = callbacks.onAvatarClick,
                    )
                }

                item(key = "basic-info") {
                    ProfileBasicInfoCard(profile = profile)
                }

                if (adminForums.isNotEmpty()) {
                    item(key = "admin-forums") {
                        ProfileAdminForumsCard(
                            adminForums = adminForums,
                            onOpenAdminForum = callbacks.onOpenAdminForum,
                        )
                    }
                }

                item(key = "reputation") {
                    ProfileReputationCard(profile = profile)
                }

                item(key = "signature") {
                    ProfileSignatureCard(
                        signature = profile.sign.orEmpty(),
                        isSelf = uiState.isSelf,
                        onModifySignature = callbacks.onModifySignature,
                        canNavigate = callbacks.canNavigateSignature,
                    )
                }

                item(key = "bottom-spacer") {
                    Spacer(
                        modifier = Modifier
                            .navigationBarsPadding()
                            .height(12.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileHeaderCard(
    profile: ProfileData,
    avatarUrl: String?,
    onAvatarClick: () -> Unit,
) {
    val context = LocalContext.current
    val fallback = painterResource(com.justwen.androidnga.module.message.R.drawable.default_avatar)
    val stateLabel: String
    val stateColor: Color
    when {
        profile.isMuted -> {
            stateLabel = "已禁言"
            stateColor = colorResource(R.color.color_state_muted)
        }
        profile.isNuked -> {
            stateLabel = "NUKED(?)"
            stateColor = colorResource(R.color.color_state_nuked)
        }
        else -> {
            stateLabel = "已激活"
            stateColor = colorResource(R.color.color_state_active)
        }
    }
    val mutedTime = profile.mutedTime.readableOrNull()?.takeUnless {
        val trimmed = it.trimStart()
        trimmed.startsWith("{") || trimmed.startsWith("[")
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(avatarUrl?.takeIf { it.isNotBlank() })
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = profile.userName.readable("用户头像"),
                placeholder = fallback,
                error = fallback,
                fallback = fallback,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onAvatarClick),
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = profile.userName.readable("UID ${profile.uid.orEmpty()}"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "用户ID : ${profile.uid.orEmpty()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    val group = profile.memberGroup.readableOrNull()
                    if (group != null) {
                        ProfileBadge(
                            text = group,
                            textColor = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        )
                    }
                    ProfileBadge(
                        text = stateLabel,
                        textColor = stateColor,
                        containerColor = stateColor.copy(alpha = 0.14f),
                    )
                }
                if (profile.isMuted && mutedTime != null) {
                    Text(
                        text = mutedTime,
                        style = MaterialTheme.typography.labelMedium,
                        color = colorResource(R.color.color_state_muted),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileBadge(
    text: String,
    textColor: Color,
    containerColor: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = textColor,
        )
    }
}

@Composable
private fun ProfileBasicInfoCard(profile: ProfileData) {
    val money = remember(profile.money) {
        try {
            BigInteger(profile.money ?: "0")
        } catch (_: NumberFormatException) {
            BigInteger.ZERO
        }
    }
    val hundred = BigInteger.valueOf(100)
    val tenThousand = BigInteger.valueOf(10000)
    val gold = money.divide(tenThousand).toString()
    val silver = money.remainder(tenThousand).divide(hundred).toString()
    val copper = money.remainder(hundred).toString()

    val fields = buildList {
        add("发帖数" to profile.postCount.readable())
        add("注册日期" to profile.registerDate.readable())
        add("用户组" to profile.memberGroup.readable())
        add("属地" to profile.ipLoc.readable())
        profile.emailAddress.readableOrNull()?.let { add("邮箱" to it) }
        profile.phoneNumber.readableOrNull()?.let { add("电话" to it) }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "基础信息",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "金钱：",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CoinAmount(amount = gold, iconRes = R.drawable.gold)
                Spacer(modifier = Modifier.width(8.dp))
                CoinAmount(amount = silver, iconRes = R.drawable.silver)
                Spacer(modifier = Modifier.width(8.dp))
                CoinAmount(amount = copper, iconRes = R.drawable.copper)
            }

            fields.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    pair.forEach { (label, value) ->
                        ProfileKeyValueText(
                            label = label,
                            value = value,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CoinAmount(amount: String, iconRes: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = amount,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.width(2.dp))
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun ProfileAdminForumsCard(
    adminForums: List<AdminForumsData>,
    onOpenAdminForum: (String) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "管理权限",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "在以下版面担任版主",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            adminForums.forEachIndexed { index, forum ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
                val fid = forum.fid.orEmpty()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = fid.isNotBlank()) { onOpenAdminForum(fid) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = forum.forumName.readable("未命名板块"),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (fid.isNotBlank()) {
                            Text(
                                text = "FID $fid",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileReputationCard(profile: ProfileData) {
    val fame = remember(profile.frame) {
        profile.frame?.toBigDecimalOrNull()?.movePointLeft(1)?.stripTrailingZeros()?.toPlainString()
            ?: profile.frame.readable()
    }
    val entries = buildList {
        add("威望" to fame)
        profile.reputationEntryList.orEmpty().forEach { item ->
            add(item.name.readable("声望") to item.data.readable())
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "声望",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "表示与 论坛/某版面/某用户 的关系",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            entries.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    pair.forEach { (label, value) ->
                        ProfileKeyValueText(
                            label = label,
                            value = value,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileSignatureCard(
    signature: String,
    isSelf: Boolean,
    onModifySignature: () -> Unit,
    canNavigate: () -> Boolean,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "签名",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (isSelf) {
                    TextButton(
                        onClick = onModifySignature,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(text = "修改签名")
                    }
                }
            }
            ClassicProfileSignature(
                signature = signature,
                canNavigate = canNavigate,
            )
        }
    }
}

@Composable
private fun ProfileKeyValueText(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = labelColor, fontWeight = FontWeight.Medium)) {
                append("$label：")
            }
            append(value)
        },
        modifier = modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun ClassicProfileSignature(
    signature: String,
    canNavigate: () -> Boolean,
) {
    val fgArgb = MaterialTheme.colorScheme.onSurface.toArgb()
    val bgArgb = MaterialTheme.colorScheme.surfaceVariant.toArgb()
    val fgHex = fgArgb.toRgbHex()
    val bgHex = bgArgb.toRgbHex()
    val html = remember(signature, fgHex, bgHex) {
        val displaySignature = signature.takeIf { it.isNotBlank() && it != "N/A" } ?: "无签名"
        val decoded = ForumDecoder.decode(
            displaySignature,
            HtmlData.create(displaySignature, Utils.getNGAHost()),
        )
        MiuixSignatureHtml.wrap(decoded, fgHex, bgHex, false, null).replace(
            "<HEAD>",
            "<HEAD><meta name='viewport' content='width=device-width,initial-scale=1'>" +
                "<style>html,body{margin:0;overflow-wrap:anywhere}img{max-width:100%;height:auto}</style>",
        )
    }
    key(html) {
        val density = LocalDensity.current
        var contentHeight by remember { mutableIntStateOf(1) }
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(with(density) { contentHeight.toDp() }.coerceAtLeast(1.dp)),
            factory = { context ->
                ClassicProfileSignatureView(context).apply {
                    setBackgroundColor(bgArgb)
                }
            },
            update = { view ->
                view.setBackgroundColor(bgArgb)
                view.canNavigate = canNavigate
                view.onHeight = { contentHeight = it }
                view.show(html)
            },
            onRelease = { it.release() },
        )
    }
}

private class ClassicProfileSignatureView(context: Context) : WebViewEx(context) {
    var canNavigate: () -> Boolean = { false }
    var onHeight: ((Int) -> Unit)? = null
    private var html: String? = null
    private var released = false
    private var latestHeight = 0
    private var deliveredHeight = 0
    private var heightQueued = false
    private val heightUpdater = Runnable {
        heightQueued = false
        if (released || deliveredHeight == latestHeight) return@Runnable
        deliveredHeight = latestHeight
        onHeight?.invoke(latestHeight)
    }

    init {
        setLocalMode()
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        webViewClient = object : WebViewClientEx() {
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                if (released || !canNavigate()) true else super.shouldOverrideUrlLoading(view, url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                shouldOverrideUrlLoading(view, request.url.toString())

            override fun onPageFinished(view: WebView, url: String) {
                if (!released) {
                    super.onPageFinished(view, url)
                    invalidate()
                }
            }
        }
    }

    override fun onDownloadStart(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String,
        contentLength: Long,
    ) {
        if (!released && canNavigate()) {
            super.onDownloadStart(url, userAgent, contentDisposition, mimeType, contentLength)
        }
    }

    fun show(value: String) {
        if (released || html == value) return
        html = value
        loadDataWithBaseURL(null, value, "text/html", "utf-8", null)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (released) return
        @Suppress("DEPRECATION")
        val height = ceil(contentHeight.toDouble() * scale).toInt().coerceAtLeast(1)
        latestHeight = height
        if (!heightQueued && latestHeight != deliveredHeight) {
            heightQueued = post(heightUpdater)
        }
    }

    fun release() {
        if (released) return
        released = true
        removeCallbacks(heightUpdater)
        heightQueued = false
        canNavigate = { false }
        onHeight = null
        stopLoading()
        webViewClient = WebViewClient()
        webChromeClient = null
        setDownloadListener(null)
        removeAllViews()
        destroy()
    }
}

private fun Int.toRgbHex(): String = (this and 0xFFFFFF).toString(16).padStart(6, '0')

private fun String?.readable(fallback: String = "暂无资料"): String =
    this?.takeIf { it.isNotBlank() && it != "N/A" } ?: fallback

private fun String?.readableOrNull(): String? =
    this?.takeIf { it.isNotBlank() && it != "N/A" }
