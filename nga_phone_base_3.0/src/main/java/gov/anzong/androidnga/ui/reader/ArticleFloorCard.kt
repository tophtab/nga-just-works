package gov.anzong.androidnga.ui.reader

import android.view.animation.OvershootInterpolator
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.justwen.androidnga.ui.compose.miuix.MiuixPopupMenu
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.core.ast.AttachmentItem
import gov.anzong.androidnga.core.ast.LinkKind
import gov.anzong.androidnga.ui.reader.body.PostBodyCallbacks
import gov.anzong.androidnga.ui.reader.body.PostBodyTokens
import gov.anzong.androidnga.ui.reader.body.PostDocumentRenderer
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.util.FunctionUtils
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.theme.LocalDismissState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowListPopup

private val MiuixWarningOrange = Color(0xFFFF9800)
private val MiuixWarningRed = Color(0xFFE53935)

@Immutable
data class ArticleReaderCallbacks(
    val onBack: () -> Unit = {},
    val onTitleClick: () -> Unit = {},
    val onPageSelected: (Int) -> Unit = {},
    val onRefreshPage: (Int) -> Unit = {},
    val onReplyTopic: () -> Unit = {},
    val onReplyFloor: (ArticleFloorItem) -> Unit = {},
    val onQuoteFloor: (ArticleFloorItem) -> Unit = {},
    val onCommentFloor: (ArticleFloorItem) -> Unit = {},
    val onEditFloor: (ArticleFloorItem) -> Unit = {},
    val onVoteFloor: (pid: Int, isUpvote: Boolean) -> Unit = { _, _ -> },
    val onToggleOnlyAuthor: (ArticleFloorItem) -> Unit = {},
    val onToggleBanAuthor: (ArticleFloorItem) -> Unit = {},
    val onAiSummaryFloor: (ArticleFloorItem) -> Unit = {},
    val onOpenVoteDialog: (ArticleFloorItem) -> Unit = {},
    val onOpenWholeThread: () -> Unit = {},
    val onAuthorClick: (uid: String?, username: String?) -> Unit = { _, _ -> },
    val onAvatarClick: (ArticleFloorItem) -> Unit = {},
    val onCopyFloorText: (ArticleFloorItem) -> Unit = {},
    val onShareFloor: (ArticleFloorItem) -> Unit = {},
    val onBookmarkFloor: (ArticleFloorItem) -> Unit = {},
    val onReportFloor: (ArticleFloorItem) -> Unit = {},
    val onLinkClick: (url: String, kind: LinkKind) -> Unit = { _, _ -> },
    val onImageClick: (fullUrl: String, allImages: List<String>) -> Unit = { _, _ -> },
    val onQuoteJump: (pid: String?, tid: String?) -> Unit = { _, _ -> },
    val onVoteSubmit: (voteId: String, selectedOptionIds: List<String>) -> Unit = { _, _ -> },
    val onAttachmentClick: (AttachmentItem) -> Unit = {},
    val onAudioClick: (url: String, title: String?) -> Unit = { _, _ -> },
    val onVideoClick: (url: String, title: String?) -> Unit = { _, _ -> },
    val onAnchorConsumed: (Long) -> Unit = {},
)

internal data class FloorOverflowAction(
    val label: String,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
internal fun rememberFloorOverflowActions(
    floor: ArticleFloorItem,
    isCacheMode: Boolean,
    isSingleReplyMode: Boolean,
    isCurrentUser: Boolean,
    callbacks: ArticleReaderCallbacks,
): List<FloorOverflowAction> {
    val row = floor.row
    val post = ArticleRowPresentation.isPost(row) && !FunctionUtils.isComment(row)
    val hasUser = ArticleRowPresentation.hasUser(row)
    val hasSource = ArticleRowPresentation.hasSource(row)

    val aiLabel = stringResource(R.string.ai_summary_action)
    val postCommentLabel = stringResource(R.string.post_comment)
    val editLabel = stringResource(R.string.edit)
    val reportLabel = stringResource(R.string.report)
    val voteLabel = stringResource(R.string.vote_dialog)
    val onlyPersonLabel = stringResource(R.string.show_this_person_only)
    val banLabel = stringResource(if (floor.isInBlackList) R.string.cancel_ban_thisone else R.string.ban_thisone)
    val wholeThreadLabel = stringResource(R.string.show_whole_thread)
    val shareLabel = stringResource(R.string.share)

    return remember(
        floor, isCacheMode, isSingleReplyMode, isCurrentUser, callbacks,
        aiLabel, postCommentLabel, editLabel, reportLabel, voteLabel,
        onlyPersonLabel, banLabel, wholeThreadLabel, shareLabel,
    ) {
        buildList {
            if (isSingleReplyMode) {
                add(FloorOverflowAction(aiLabel, enabled = hasSource) { callbacks.onAiSummaryFloor(floor) })
                add(FloorOverflowAction(wholeThreadLabel) { callbacks.onOpenWholeThread() })
                if (!isCacheMode && hasUser && (!isCurrentUser || floor.isInBlackList)) {
                    add(FloorOverflowAction(banLabel) { callbacks.onToggleBanAuthor(floor) })
                }
                if (!isCacheMode) {
                    add(FloorOverflowAction("收藏") { callbacks.onBookmarkFloor(floor) })
                }
                if (!row.vote.isNullOrEmpty()) {
                    add(FloorOverflowAction(voteLabel) { callbacks.onOpenVoteDialog(floor) })
                }
                add(FloorOverflowAction(shareLabel) { callbacks.onShareFloor(floor) })
            } else {
                add(FloorOverflowAction(aiLabel, enabled = hasSource) { callbacks.onAiSummaryFloor(floor) })
                if (!isCacheMode && post && hasSource) {
                    add(FloorOverflowAction(postCommentLabel) { callbacks.onCommentFloor(floor) })
                }
                if (!isCacheMode && isCurrentUser && post && hasUser && hasSource) {
                    add(FloorOverflowAction(editLabel) { callbacks.onEditFloor(floor) })
                }
                if (!isCacheMode) {
                    add(FloorOverflowAction(reportLabel) { callbacks.onReportFloor(floor) })
                }
                if (!row.vote.isNullOrEmpty()) {
                    add(FloorOverflowAction(voteLabel) { callbacks.onOpenVoteDialog(floor) })
                }
                if (!isCacheMode) {
                    add(FloorOverflowAction("收藏") { callbacks.onBookmarkFloor(floor) })
                }
                if (!isCacheMode && post && hasUser) {
                    add(FloorOverflowAction(onlyPersonLabel) { callbacks.onToggleOnlyAuthor(floor) })
                }
                if (!isCacheMode && hasUser && (!isCurrentUser || floor.isInBlackList)) {
                    add(FloorOverflowAction(banLabel) { callbacks.onToggleBanAuthor(floor) })
                }
                if (isCacheMode) {
                    add(FloorOverflowAction(shareLabel) { callbacks.onShareFloor(floor) })
                }
            }
        }
    }
}

internal fun resolveClientIconRes(clientModel: String?): Int? {
    val model = clientModel?.trim()?.lowercase().orEmpty()
    if (model.isEmpty()) return null
    return when (model) {
        "ios" -> R.drawable.ic_apple_12dp
        "android" -> R.drawable.ic_android_12dp
        "wp" -> R.drawable.ic_windows_12dp
        else -> R.drawable.ic_smartphone_12dp
    }
}

internal fun formatClientToast(fromClient: String?, clientModel: String?): String {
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

@Composable
fun ArticleFloorCard(
    floor: ArticleFloorItem,
    tokens: PostBodyTokens,
    showImages: Boolean,
    showAvatars: Boolean,
    showSignature: Boolean,
    isHighlighted: Boolean,
    isCacheMode: Boolean,
    isSingleReplyMode: Boolean,
    isCurrentUser: Boolean,
    callbacks: ArticleReaderCallbacks,
    modifier: Modifier = Modifier,
) {
    val bodyCallbacks = remember(callbacks, floor) {
        PostBodyCallbacks(
            onLinkClick = callbacks.onLinkClick,
            onImageClick = callbacks.onImageClick,
            onQuoteJump = callbacks.onQuoteJump,
            onUserClick = callbacks.onAuthorClick,
            onVoteSubmit = { _, _ -> callbacks.onOpenVoteDialog(floor) },
            onAttachmentClick = callbacks.onAttachmentClick,
            onAudioClick = callbacks.onAudioClick,
            onVideoClick = callbacks.onVideoClick,
        )
    }

    val content: @Composable () -> Unit = {
        FloorHeaderRow(floor, tokens, showAvatars, callbacks.onAuthorClick, callbacks.onAvatarClick)
        Spacer(Modifier.height(10.dp))
        PostDocumentRenderer(
            document = floor.document,
            tokens = tokens,
            showImages = showImages,
            showSignature = showSignature && floor.isSignatureVisible,
            callbacks = bodyCallbacks,
        )
        FloorActionRow(floor, tokens, isCacheMode, isSingleReplyMode, isCurrentUser, callbacks)
    }

    if (tokens.isMiuix) {
        val cardShape = RoundedCornerShape(16.dp)
        val base = MiuixTheme.colorScheme.surfaceContainer
        val primary = MiuixTheme.colorScheme.primary
        val bg = if (isHighlighted) lerp(base, primary, if (tokens.isDark) 0.14f else 0.08f) else base
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .clip(cardShape)
                .background(bg)
                .then(if (isHighlighted) Modifier.border(1.5.dp, primary.copy(alpha = 0.75f), cardShape) else Modifier)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) { content() }
    } else {
        val scheme = MaterialTheme.colorScheme
        val bg = if (isHighlighted) scheme.primaryContainer.copy(alpha = if (tokens.isDark) 0.28f else 0.35f) else scheme.surface
        val highlightModifier = if (isHighlighted) {
            val shape = RoundedCornerShape(10.dp)
            Modifier.padding(horizontal = 6.dp, vertical = 2.dp).clip(shape).background(bg).border(1.5.dp, scheme.primary.copy(alpha = 0.7f), shape)
        } else {
            Modifier.background(bg)
        }
        Column(modifier = modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().then(highlightModifier).padding(horizontal = 16.dp, vertical = 12.dp)) { content() }
            HorizontalDivider(thickness = 0.5.dp, color = scheme.outlineVariant.copy(alpha = 0.6f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FloorHeaderRow(
    floor: ArticleFloorItem,
    tokens: PostBodyTokens,
    showAvatars: Boolean,
    onAuthorClick: (uid: String?, username: String?) -> Unit,
    onAvatarClick: (ArticleFloorItem) -> Unit,
) {
    val context = LocalContext.current
    val row = floor.row
    val hasUser = ArticleRowPresentation.hasUser(row)
    val canClickAuthor = hasUser && !floor.isAnonymous
    val authorUid = floor.authorId.takeIf { it.isNotBlank() && !floor.isAnonymous }
    val authorName = floor.authorName.takeIf(String::isNotBlank) ?: "匿名用户"
    val statusColor = remember(row, floor.isInBlackList, tokens.accentColor) {
        resolveAuthorStatusColor(row, floor.isInBlackList, tokens.accentColor)
    }
    val statusBadges = remember(row, floor.isInBlackList) {
        buildList {
            if (row.yz == "-1") add("VIP" to MiuixWarningRed)
            else if ((!row.muteTime.isNullOrEmpty() && row.muteTime != "0") || row.isMuted) add("传说" to MiuixWarningOrange)
            if (floor.isInBlackList) add("屏蔽" to MiuixWarningOrange)
            if (row.isanonymous) add("匿名" to MiuixWarningRed)
        }
    }
    val clientIconRes = remember(row.fromClientModel) { resolveClientIconRes(row.fromClientModel) }
    val authorDetail = remember(row.postCount, floor.authorLocation, hasUser) {
        if (!hasUser) return@remember ""
        val count = row.postCount?.takeIf { it.isNotBlank() }
        val loc = floor.authorLocation?.takeIf { it.isNotBlank() }
        when {
            loc != null && count != null -> context.getString(R.string.article_author_location_posts, loc, count)
            loc != null -> "IP 属地：$loc"
            count != null -> context.getString(R.string.article_author_posts, count)
            else -> ""
        }
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FloorAvatar(
            avatarUrl = if (showAvatars && !floor.isAnonymous) floor.avatarUrl else null,
            tokens = tokens,
            clickable = hasUser,
            onClick = { onAvatarClick(floor) },
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = authorName,
                    color = statusColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clickable(enabled = hasUser) {
                            if (canClickAuthor) onAuthorClick(authorUid, authorName)
                            else ToastUtils.showToast("这白痴匿名了,神马都看不到")
                        },
                )
                statusBadges.forEach { (label, color) ->
                    FloorBadgeChip(label, color.copy(alpha = 0.14f), color)
                }
                if (floor.isOp) FloorBadgeChip("楼主", tokens.accentColor.copy(alpha = 0.14f), tokens.accentColor)
                if (floor.isPinned) FloorBadgeChip("置顶", tokens.chipBackground, tokens.chipTextColor)
            }
            if (floor.postDate.isNotBlank() || authorDetail.isNotBlank() || clientIconRes != null) {
                Spacer(Modifier.height(2.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (floor.postDate.isNotBlank()) {
                        Text(
                            text = floor.postDate,
                            color = tokens.secondaryTextColor,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                        )
                    }
                    if (clientIconRes != null) {
                        Image(
                            painter = painterResource(clientIconRes),
                            contentDescription = floor.deviceSummary.ifBlank { "客户端" },
                            colorFilter = ColorFilter.tint(tokens.secondaryTextColor),
                            modifier = Modifier
                                .size(13.dp)
                                .clickable {
                                    ToastUtils.showToast(formatClientToast(row.fromClient, row.fromClientModel))
                                },
                        )
                    }
                    if (authorDetail.isNotBlank()) {
                        Text(
                            text = authorDetail,
                            color = tokens.secondaryTextColor,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                        )
                    }
                }
            }
        }
        if (floor.floorLabel.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(floor.floorLabel, color = tokens.secondaryTextColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

private fun resolveAuthorStatusColor(row: ThreadRowInfo, isBlacklisted: Boolean, defaultAccent: Color): Color = when {
    row.isanonymous -> MiuixWarningRed
    isBlacklisted -> MiuixWarningOrange
    row.yz == "-1" -> MiuixWarningRed
    (!row.muteTime.isNullOrEmpty() && row.muteTime != "0") || row.isMuted -> MiuixWarningOrange
    else -> defaultAccent
}

@Composable
private fun FloorAvatar(avatarUrl: String?, tokens: PostBodyTokens, clickable: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val avatarSizeDp = remember(density, tokens.avatarSizePx) {
        with(density) { tokens.avatarSizePx.coerceAtLeast(1).toDp() }
    }
    val modifier = Modifier
        .size(avatarSizeDp)
        .clip(CircleShape)
        .background(tokens.chipBackground)
        .clickable(enabled = clickable, role = Role.Image, onClick = onClick)

    if (!avatarUrl.isNullOrBlank()) {
        val request = remember(context, avatarUrl) {
            ImageRequest.Builder(context).data(avatarUrl).crossfade(true).build()
        }
        AsyncImage(
            model = request,
            contentDescription = "用户头像",
            placeholder = painterResource(R.drawable.ic_person),
            error = painterResource(R.drawable.ic_person),
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_person), contentDescription = "用户头像", tint = tokens.secondaryTextColor, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun FloorBadgeChip(text: String, backgroundColor: Color, textColor: Color) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(backgroundColor).padding(horizontal = 5.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = textColor, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun FloorActionRow(
    floor: ArticleFloorItem,
    tokens: PostBodyTokens,
    isCacheMode: Boolean,
    isSingleReplyMode: Boolean,
    isCurrentUser: Boolean,
    callbacks: ArticleReaderCallbacks,
) {
    val row = floor.row
    val hasFloor = ArticleRowPresentation.hasFloor(row)
    val post = ArticleRowPresentation.isPost(row) && !FunctionUtils.isComment(row)
    val addressable = floor.tid > 0 && (floor.pid > 0 || (hasFloor && floor.lou == 0))
    val scoreKnown = row.presentation?.scoreKnown ?: true
    val canReply = !isCacheMode && ArticleRowPresentation.canReply(row)
    val hasUser = ArticleRowPresentation.hasUser(row)
    val hasSource = ArticleRowPresentation.hasSource(row)

    val isUpvoted = floor.voteState > 0
    val isDownvoted = floor.voteState < 0
    val overflowActions = rememberFloorOverflowActions(
        floor = floor,
        isCacheMode = isCacheMode,
        isSingleReplyMode = isSingleReplyMode,
        isCurrentUser = isCurrentUser,
        callbacks = callbacks,
    )

    val upScale = if (tokens.isMiuix) 1f else rememberVotePulseScale(isUpvoted)
    val downScale = if (tokens.isMiuix) 1f else rememberVotePulseScale(isDownvoted)
    val rollMs = if (tokens.isMiuix) 260 else 180

    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isCacheMode && post && addressable) {
            if (tokens.isMiuix) {
                MiuixVoteThumbAction(
                    floorKey = floor.pid,
                    active = isUpvoted,
                    outlineIconRes = R.drawable.ic_miuix_like,
                    filledIconRes = R.drawable.ic_miuix_like_fill,
                    contentDescription = "赞同",
                    activeTint = tokens.accentColor,
                    inactiveTint = tokens.secondaryTextColor,
                    onClick = { callbacks.onVoteFloor(floor.pid, true) },
                )
            } else {
                FloorIconAction(
                    iconRes = R.drawable.ic_baseline_thumb_up_24,
                    contentDescription = "赞同",
                    tint = if (isUpvoted) tokens.accentColor else tokens.secondaryTextColor,
                    iconScale = upScale,
                    onClick = { callbacks.onVoteFloor(floor.pid, true) },
                )
            }
        }
        if (scoreKnown) {
            AnimatedContent(
                targetState = floor.score,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInVertically(tween(rollMs)) { dir * it / 2 } + fadeIn(tween(rollMs - 30)))
                        .togetherWith(slideOutVertically(tween(rollMs)) { -dir * it / 2 } + fadeOut(tween(rollMs - 60)))
                        .using(SizeTransform(clip = false))
                },
                label = "floorScore",
            ) { scoreValue ->
                Text(
                    text = scoreValue.toString(),
                    color = if (isUpvoted || isDownvoted) tokens.accentColor else tokens.secondaryTextColor,
                    fontSize = 12.sp,
                    fontWeight = if (isUpvoted || isDownvoted) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        if (!isCacheMode && post && addressable) {
            if (tokens.isMiuix) {
                MiuixVoteThumbAction(
                    floorKey = floor.pid,
                    active = isDownvoted,
                    outlineIconRes = R.drawable.ic_miuix_dislike,
                    filledIconRes = R.drawable.ic_miuix_dislike_fill,
                    contentDescription = "反对",
                    activeTint = tokens.accentColor,
                    inactiveTint = tokens.secondaryTextColor,
                    onClick = { callbacks.onVoteFloor(floor.pid, false) },
                )
            } else {
                FloorIconAction(
                    iconRes = R.drawable.ic_baseline_thumb_down_24,
                    contentDescription = "反对",
                    tint = if (isDownvoted) tokens.accentColor else tokens.secondaryTextColor,
                    iconScale = downScale,
                    onClick = { callbacks.onVoteFloor(floor.pid, false) },
                )
            }
        }
        if (canReply) {
            FloorIconAction(
                iconRes = if (tokens.isMiuix) R.drawable.ic_miuix_reply else R.drawable.ic_reply_24dp,
                contentDescription = "回复",
                tint = tokens.secondaryTextColor,
                onClick = { callbacks.onReplyFloor(floor) },
            )
        }
        FloorOverflowButton(tokens, overflowActions)
    }
}

private val MiuixVoteOvershootEasing: Easing = run {
    val interpolator = OvershootInterpolator(3.5f)
    Easing { interpolator.getInterpolation(it) }
}

/**
 * Miuix thumb action matching MiuixReaderStyle: no grey press ripple; vote-on dips with a small
 * tilt while cross-fading outline -> filled, overshoots back to size, and expands a fading ring;
 * vote-off dips gently while cross-fading back to outline.
 */
@Composable
private fun MiuixVoteThumbAction(
    floorKey: Int,
    active: Boolean,
    @DrawableRes outlineIconRes: Int,
    @DrawableRes filledIconRes: Int,
    contentDescription: String,
    activeTint: Color,
    inactiveTint: Color,
    onClick: () -> Unit,
) {
    val scale = remember(floorKey) { Animatable(1f) }
    val rotation = remember(floorKey) { Animatable(0f) }
    val fillAlpha = remember(floorKey) { Animatable(if (active) 1f else 0f) }
    val ringProgress = remember(floorKey) { Animatable(0f) }
    var previousActive by remember(floorKey) { mutableStateOf(active) }

    LaunchedEffect(floorKey, active) {
        if (active == previousActive) return@LaunchedEffect
        previousActive = active
        if (active) {
            launch { fillAlpha.animateTo(1f, tween(220, easing = LinearOutSlowInEasing)) }
            launch {
                ringProgress.snapTo(0f)
                scale.snapTo(1f)
                rotation.snapTo(0f)
                val dipScale = launch { scale.animateTo(0.7f, tween(160, easing = LinearOutSlowInEasing)) }
                val dipRot = launch { rotation.animateTo(-14f, tween(160, easing = LinearOutSlowInEasing)) }
                dipScale.join()
                dipRot.join()
                launch { scale.animateTo(1f, tween(460, easing = MiuixVoteOvershootEasing)) }
                launch { rotation.animateTo(0f, tween(460, easing = MiuixVoteOvershootEasing)) }
                ringProgress.animateTo(1f, tween(480, easing = LinearOutSlowInEasing))
                ringProgress.snapTo(0f)
            }
        } else {
            launch { fillAlpha.animateTo(0f, tween(220, easing = LinearOutSlowInEasing)) }
            launch {
                ringProgress.snapTo(0f)
                rotation.snapTo(0f)
                scale.animateTo(0.8f, tween(160, easing = LinearOutSlowInEasing))
                scale.animateTo(1f, tween(300, easing = LinearOutSlowInEasing))
            }
        }
    }

    val ringFraction = ringProgress.value
    val filled = fillAlpha.value
    Box(
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .drawBehind {
                    if (ringFraction > 0f && ringFraction < 1f) {
                        val radius = size.minDimension * 0.4f * (1f + 0.8f * ringFraction)
                        drawCircle(
                            color = activeTint.copy(alpha = (1f - ringFraction) * (220f / 255f)),
                            radius = radius,
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    rotationZ = rotation.value
                },
            contentAlignment = Alignment.Center,
        ) {
            if (filled < 1f) {
                Icon(
                    painter = painterResource(outlineIconRes),
                    contentDescription = if (filled < 0.5f) contentDescription else null,
                    tint = inactiveTint,
                    modifier = Modifier.size(18.dp).graphicsLayer { alpha = 1f - filled },
                )
            }
            if (filled > 0f) {
                Icon(
                    painter = painterResource(filledIconRes),
                    contentDescription = if (filled >= 0.5f) contentDescription else null,
                    tint = activeTint,
                    modifier = Modifier.size(18.dp).graphicsLayer { alpha = filled },
                )
            }
        }
    }
}

@Composable
private fun rememberVotePulseScale(active: Boolean): Float {
    val scale = remember { Animatable(1f) }
    var wasActive by remember { mutableStateOf(active) }
    LaunchedEffect(active) {
        if (active && !wasActive) {
            scale.snapTo(1f)
            scale.animateTo(1.22f, tween(90))
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        } else {
            scale.snapTo(1f)
        }
        wasActive = active
    }
    return scale.value
}

@Composable
private fun FloorIconAction(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    tint: Color,
    iconScale: Float = 1f,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
    }
}

@Composable
private fun FloorOverflowButton(tokens: PostBodyTokens, actions: List<FloorOverflowAction>) {
    if (actions.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }

    Box {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button) { expanded = true }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (tokens.isMiuix) {
                Icon(painterResource(R.drawable.ic_miuix_more), contentDescription = "更多操作", tint = tokens.secondaryTextColor, modifier = Modifier.size(18.dp))
            } else {
                Icon(Icons.Rounded.MoreVert, contentDescription = "更多操作", tint = tokens.secondaryTextColor, modifier = Modifier.size(18.dp))
            }
        }
        if (tokens.isMiuix) {
            WindowListPopup(
                show = expanded,
                popupPositionProvider = MiuixPopupMenu.AnchoredMenuPositionProvider,
                alignment = PopupPositionProvider.Align.TopEnd,
                onDismissRequest = { expanded = false },
            ) {
                val dismiss = LocalDismissState.current
                ListPopupColumn {
                    actions.forEachIndexed { index, action ->
                        key(action.label, index) {
                            if (action.enabled) {
                                DropdownImpl(
                                    text = action.label,
                                    optionSize = actions.size,
                                    isSelected = false,
                                    index = index,
                                    onSelectedIndexChange = { dismiss?.invoke(); action.onClick() },
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 12.dp),
                                ) {
                                    Text(
                                        text = action.label,
                                        color = MiuixTheme.colorScheme.disabledOnSecondaryVariant,
                                        style = MiuixTheme.textStyles.body1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                actions.forEach { action ->
                    DropdownMenuItem(
                        text = { Text(action.label) },
                        enabled = action.enabled,
                        onClick = { expanded = false; action.onClick() },
                    )
                }
            }
        }
    }
}
