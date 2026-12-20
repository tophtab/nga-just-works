package gov.anzong.androidnga.ui.reader

import android.os.Bundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.core.HtmlConvertFactory
import gov.anzong.androidnga.core.data.HtmlData
import sp.phone.common.PhoneConfiguration
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.convert.ArticleConvertFactory
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.mvp.model.thread.ArticleSourceText
import sp.phone.ui.fragment.dialog.AvatarDialogFragment
import sp.phone.ui.fragment.dialog.BaseDialogFragment
import sp.phone.util.FunctionUtils
import com.justwen.androidnga.module.message.R as MessageR

private val ClassicOrangeWarning = Color(0xFFFFA500)

@Composable
fun ClassicArticleFloorItem(
    index: Int,
    floor: ArticleFloorItem,
    isDark: Boolean,
    showImages: Boolean,
    showAvatars: Boolean,
    showSignatures: Boolean,
    webViewTextZoom: Int,
    avatarSizePx: Int,
    emoticonSizePx: Int,
    isHighlighted: Boolean,
    isCacheMode: Boolean,
    isCurrentUser: Boolean,
    callbacks: ArticleReaderCallbacks,
    modifier: Modifier = Modifier,
) {
    val colors = LocalClassicColors.current
    val context = LocalContext.current
    val useSolid = PhoneConfiguration.getInstance().useSolidColorBackground()
    val baseBg = if (!useSolid && index % 2 == 1) colors.rowAlternate else colors.rowPrimary
    val rowBg = if (isHighlighted) {
        if (colors.isDark) colors.accent.copy(alpha = 0.14f).compositeOver(baseBg) else colors.rowAlternate
    } else {
        baseBg
    }

    val html = remember(floor.classicHtml, floor.row, isDark, showImages, showSignatures) {
        floor.classicHtml ?: buildFallbackClassicHtml(floor.row, isDark, showImages, showSignatures)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(rowBg),
    ) {
        ClassicFloorHeader(
            floor = floor,
            showAvatars = showAvatars,
            avatarSizePx = avatarSizePx,
            onAuthorClick = {
                if (floor.isAnonymous) {
                    ToastUtils.showToast("这白痴匿名了,神马都看不到")
                } else if (ArticleRowPresentation.hasUser(floor.row)) {
                    callbacks.onAuthorClick(floor.authorId, floor.authorName)
                }
            },
            onAvatarClick = {
                if (floor.isAnonymous) {
                    ToastUtils.showToast("这白痴匿名了,神马都看不到")
                } else if (ArticleRowPresentation.hasUser(floor.row)) {
                    val activity = context as? FragmentActivity
                    val url = floor.avatarUrl
                    if (activity != null && !url.isNullOrBlank()) {
                        val bundle = Bundle().apply {
                            putString("name", floor.authorName)
                            putString("url", url)
                        }
                        BaseDialogFragment.show(activity.supportFragmentManager, bundle, AvatarDialogFragment::class.java)
                    } else {
                        callbacks.onAuthorClick(floor.authorId, floor.authorName)
                    }
                }
            },
        )

        ClassicArticleWebView(
            html = html,
            imageUrls = floor.allImageUrls,
            textZoom = webViewTextZoom,
            emotionSizePx = emoticonSizePx,
            callbacks = callbacks,
        )

        ClassicFloorFooter(
            floor = floor,
            isCacheMode = isCacheMode,
            isCurrentUser = isCurrentUser,
            callbacks = callbacks,
        )

        ClassicDivider()
    }
}

@Composable
private fun ClassicFloorHeader(
    floor: ArticleFloorItem,
    showAvatars: Boolean,
    avatarSizePx: Int,
    onAuthorClick: () -> Unit,
    onAvatarClick: () -> Unit,
) {
    val colors = LocalClassicColors.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val row = floor.row
    val clampedAvatarPx = avatarSizePx.coerceAtLeast(1)
    val avatarSizeDp = remember(density, clampedAvatarPx) {
        with(density) { clampedAvatarPx.toDp() }
    }
    val userKnown = ArticleRowPresentation.hasUser(row)
    val hasFloor = ArticleRowPresentation.hasFloor(row)
    val (displayName, nameColor) = remember(row, floor.isOp, colors) {
        resolveClassicNickname(row, floor.isOp, colors.accent, colors.titleRed)
    }
    val postsText = remember(row.postCount) {
        val count = row.postCount?.takeIf { it.isNotBlank() } ?: "N/A"
        context.getString(R.string.article_author_posts, count)
    }
    val clientIconRes = remember(row.fromClientModel) {
        when (row.fromClientModel?.lowercase()) {
            "ios" -> R.drawable.ic_apple_12dp
            "android" -> R.drawable.ic_android_12dp
            else -> null
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showAvatars) {
            val fallback = painterResource(MessageR.drawable.default_avatar)
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(avatarSizeDp)
                    .clip(CircleShape)
                    .clickable(enabled = userKnown, onClick = onAvatarClick),
            ) {
                if (!floor.avatarUrl.isNullOrBlank() && !floor.isAnonymous) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(floor.avatarUrl)
                            .crossfade(false)
                            .build(),
                        contentDescription = stringResource(R.string.avatar),
                        placeholder = fallback,
                        error = fallback,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                } else {
                    Image(
                        painter = fallback,
                        contentDescription = stringResource(R.string.avatar),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = displayName,
                    color = nameColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 4.dp, end = 6.dp)
                        .clickable(enabled = userKnown, onClick = onAuthorClick),
                )
                Text(
                    text = floor.postDate,
                    color = colors.textDisabled,
                    fontSize = 13.sp,
                    maxLines = 1,
                )
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (userKnown) {
                    Text(
                        text = postsText,
                        color = colors.textDisabled,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }

                if (clientIconRes != null) {
                    Image(
                        painter = painterResource(clientIconRes),
                        contentDescription = floor.deviceSummary,
                        colorFilter = ColorFilter.tint(colors.textDisabled),
                        modifier = Modifier
                            .padding(end = 2.dp)
                            .size(14.dp)
                            .clickable {
                                ToastUtils.showToast(formatClassicClientToast(row.fromClient, row.fromClientModel))
                            },
                    )
                }

                if (hasFloor) {
                    Text(
                        text = "[${floor.lou} 楼]",
                        color = colors.textDisabled,
                        fontSize = 13.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ClassicFloorFooter(
    floor: ArticleFloorItem,
    isCacheMode: Boolean,
    isCurrentUser: Boolean,
    callbacks: ArticleReaderCallbacks,
) {
    val colors = LocalClassicColors.current
    val row = floor.row
    val hasFloor = ArticleRowPresentation.hasFloor(row)
    val post = ArticleRowPresentation.isPost(row) && !FunctionUtils.isComment(row)
    val addressable = row.tid > 0 && (row.pid > 0 || (hasFloor && row.lou == 0))
    val scoreKnown = row.presentation?.scoreKnown ?: true
    val canReply = !isCacheMode && ArticleRowPresentation.canReply(row)
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(10.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isCacheMode && post && addressable) {
            Icon(
                painter = painterResource(R.drawable.ic_baseline_thumb_up_24),
                contentDescription = "赞",
                tint = colors.textSecondary,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(24.dp)
                    .clickable { callbacks.onVoteFloor(floor.pid, true) }
                    .padding(3.dp),
            )
        }
        if (scoreKnown) {
            Text(
                text = floor.score.toString(),
                color = colors.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.padding(4.dp),
            )
        }
        if (!isCacheMode && post && addressable) {
            Icon(
                painter = painterResource(R.drawable.ic_baseline_thumb_down_24),
                contentDescription = "踩",
                tint = colors.textSecondary,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(24.dp)
                    .clickable { callbacks.onVoteFloor(floor.pid, false) }
                    .padding(3.dp),
            )
        }
        if (canReply) {
            Icon(
                painter = painterResource(R.drawable.ic_reply_24dp),
                contentDescription = stringResource(R.string.quote_subject),
                tint = colors.textSecondary,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(24.dp)
                    .clickable { callbacks.onReplyFloor(floor) },
            )
        }
        Box(modifier = Modifier.padding(start = 4.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_more_ver_24dp),
                contentDescription = "更多",
                tint = colors.textSecondary,
                modifier = Modifier
                    .size(24.dp)
                    .clickable { menuExpanded = true },
            )
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = colors.dialogSurface,
                shape = RoundedCornerShape(3.dp),
            ) {
                if (!isCacheMode && canReply) {
                    FloorMenuEntry("引用回复", colors.textPrimary) { menuExpanded = false; callbacks.onQuoteFloor(floor) }
                    FloorMenuEntry("贴条", colors.textPrimary) { menuExpanded = false; callbacks.onCommentFloor(floor) }
                }
                if (!isCacheMode && isCurrentUser) {
                    FloorMenuEntry("编辑", colors.textPrimary) { menuExpanded = false; callbacks.onEditFloor(floor) }
                }
                if (!isCacheMode && ArticleRowPresentation.hasUser(row) && !floor.isAnonymous) {
                    FloorMenuEntry("只看TA", colors.textPrimary) { menuExpanded = false; callbacks.onToggleOnlyAuthor(floor) }
                }
                if (!isCacheMode && !row.vote.isNullOrEmpty()) {
                    FloorMenuEntry("投票/投注", colors.textPrimary) {
                        menuExpanded = false
                        callbacks.onVoteSubmit(floor.tid.toString(), emptyList())
                    }
                }
                FloorMenuEntry("复制内容", colors.textPrimary) { menuExpanded = false; callbacks.onCopyFloorText(floor) }
                FloorMenuEntry("分享", colors.textPrimary) { menuExpanded = false; callbacks.onShareFloor(floor) }
                if (!isCacheMode) {
                    FloorMenuEntry("收藏", colors.textPrimary) { menuExpanded = false; callbacks.onBookmarkFloor(floor) }
                    FloorMenuEntry("举报", colors.textPrimary) { menuExpanded = false; callbacks.onReportFloor(floor) }
                }
            }
        }
    }
}

@Composable
private fun FloorMenuEntry(label: String, textColor: Color, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, color = textColor, fontSize = 15.sp) },
        onClick = onClick,
    )
}

private fun resolveClassicNickname(
    row: ThreadRowInfo,
    isOp: Boolean,
    accentColor: Color,
    redColor: Color,
): Pair<String, Color> {
    var name = row.author?.takeIf { it.isNotBlank() } ?: "未知用户"
    var color = accentColor
    if (row.yz == "-1") {
        color = redColor
        name += "(VIP)"
    } else if ((!row.muteTime.isNullOrEmpty() && row.muteTime != "0") || row.isMuted) {
        color = ClassicOrangeWarning
        name += "(禁言)"
    }
    if (row.isInBlackList) {
        color = ClassicOrangeWarning
        name += "(黑名单)"
    }
    if (row.isanonymous) {
        color = redColor
        name += "(匿名)"
    }
    if (isOp) {
        name += "(楼主)"
    }
    return name to color
}

private fun formatClassicClientToast(fromClient: String?, clientModel: String?): String {
    if (clientModel.isNullOrEmpty() || fromClient == null) return "未知设备"
    val spaceIdx = fromClient.indexOf(' ')
    val code = if (spaceIdx < 0) fromClient else fromClient.substring(0, spaceIdx)
    val suffix2 = if (fromClient.length <= 2) "未知" else fromClient.substring(2)
    val suffix4 = if (fromClient.length <= 4) "未知" else fromClient.substring(4)
    return when (code) {
        "1" -> "发送自Life Style苹果客户端 机型及系统:$suffix2"
        "7" -> "发送自NGA苹果官方客户端 机型及系统:$suffix2"
        "8" -> {
            if (fromClient.length <= 2) "发送自NGA安卓客户端 机型及系统:未知"
            else {
                val data = fromClient.substring(2)
                if (data.startsWith("[") && data.contains("](Android")) {
                    "发送自NGA安卓开源版客户端 机型及系统:${data.substring(1).replace("](Android", "(Android")}"
                } else {
                    "发送自NGA安卓官方客户端 机型及系统:$data"
                }
            }
        }
        "9" -> "发送自NGA Windows Phone官方客户端 机型及系统:$suffix2"
        "100" -> "发送自安卓浏览器 机型及系统:$suffix4"
        "101" -> "发送自苹果浏览器 机型及系统:$suffix4"
        "102" -> "发送自Blackberry浏览器 机型及系统:$suffix4"
        "103" -> "发送自Windows Phone客户端 机型及系统:$suffix4"
        else -> {
            val extra = if (spaceIdx < 0 || fromClient.length == spaceIdx + 1) "未知" else fromClient.substring(spaceIdx + 1)
            "发送自未知浏览器 机型及系统:$extra"
        }
    }
}

private fun buildFallbackClassicHtml(
    row: ThreadRowInfo,
    isDark: Boolean,
    showImages: Boolean,
    showSignatures: Boolean,
): String {
    val htmlData = HtmlData(ArticleSourceText.renderBody(row)).apply {
        isDarkMode = isDark
        isShowImage = showImages
        isInBackList = row.isInBlackList
        alertInfo = row.alterinfo
        signature = if (showSignatures) row.signature else null
        vote = row.vote
        subject = row.subject
        pid = row.pid.toString()
        tid = row.tid.toString()
        uid = row.authorid.toString()
        setNGAHost(Utils.getNGAHost())
        row.attachs?.let { attachmentList = ArticleConvertFactory.buildAttachmentData(it) }
        row.comments?.let { commentList = ArticleConvertFactory.buildCommentData(it) }
    }
    return HtmlConvertFactory.convert(htmlData)
}
