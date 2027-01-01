package gov.anzong.androidnga.ui.reader

import android.view.animation.OvershootInterpolator
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.rememberTransition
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Icon
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import com.justwen.androidnga.ui.compose.miuix.MiuixControlPopup
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuColumn
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuItem
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.util.FunctionUtils
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.theme.LocalDismissState
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val FloorCardShape = RoundedCornerShape(16.dp)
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
    val bookmarkState: () -> ReaderBookmark = { ReaderBookmark() },
    val onBookmarkFloor: (ArticleFloorItem, BookmarkCommand) -> Unit = { _, _ -> },
    val onReportFloor: (ArticleFloorItem) -> Unit = {},
    val onLinkClick: (url: String, kind: LinkKind) -> Unit = { _, _ -> },
    val onImageClick: (fullUrl: String, allImages: List<String>) -> Unit = { _, _ -> },
    val onQuoteJump: (pid: String?, tid: String?) -> Unit = { _, _ -> },
    val onVoteSubmit: (voteId: String, selectedOptionIds: List<String>) -> Unit = { _, _ -> },
    val onAttachmentClick: (AttachmentItem) -> Unit = {},
    val onAudioClick: (url: String, title: String?) -> Unit = { _, _ -> },
    val onVideoClick: (url: String, title: String?) -> Unit = { _, _ -> },
    val onAnchorConsumed: (Long) -> Unit = {},
    val onFloorQuoteJump: ((source: ArticleFloorItem, pid: String?, tid: String?) -> Unit)? = null,
    val onReturnFromQuote: () -> Unit = {},
    val onAnchorResolved: ((token: Long, reached: Boolean) -> Unit)? = null,
    val onOverflowOpen: () -> Unit = {},
)

/** Bind the containing post, not an embedded parent or the first visible viewport row. */
internal fun ArticleReaderCallbacks.floorBodyCallbacks(currentFloor: () -> ArticleFloorItem) = PostBodyCallbacks(
    onLinkClick = onLinkClick,
    onImageClick = onImageClick,
    onQuoteJump = { pid, tid ->
        onFloorQuoteJump?.invoke(currentFloor(), pid, tid) ?: onQuoteJump(pid, tid)
    },
    onUserClick = onAuthorClick,
    onVoteSubmit = { _, _ -> onOpenVoteDialog(currentFloor()) },
    onAttachmentClick = onAttachmentClick,
    onAudioClick = onAudioClick,
    onVideoClick = onVideoClick,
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

    val currentFloor by rememberUpdatedState(floor)
    val bookmark = callbacks.bookmarkState()
    val command = bookmark.command(floor.pid)
    val bookmarkLabel = stringResource(when (command) {
        BookmarkCommand.Add -> R.string.reader_bookmark_add
        BookmarkCommand.Remove -> R.string.reader_bookmark_remove
        BookmarkCommand.Retry -> R.string.reader_bookmark_retry
        BookmarkCommand.Loading -> R.string.reader_bookmark_loading
        BookmarkCommand.Login -> R.string.reader_bookmark_login
    })
    val hasVote = !row.vote.isNullOrEmpty()

    return remember(
        floor.pid, floor.lou, floor.tid, floor.isInBlackList, hasVote,
        post, hasUser, hasSource, isCacheMode, isSingleReplyMode, isCurrentUser, callbacks,
        aiLabel, postCommentLabel, editLabel, reportLabel, voteLabel,
        onlyPersonLabel, banLabel, wholeThreadLabel, shareLabel, command, bookmark.enabled, bookmarkLabel,
    ) {
        val favorite = FloorOverflowAction(bookmarkLabel, enabled = bookmark.enabled) {
            callbacks.onBookmarkFloor(currentFloor, command)
        }
        buildList {
            if (isSingleReplyMode) {
                add(FloorOverflowAction(aiLabel, enabled = hasSource) { callbacks.onAiSummaryFloor(currentFloor) })
                add(FloorOverflowAction(wholeThreadLabel) { callbacks.onOpenWholeThread() })
                if (hasUser && (!isCurrentUser || floor.isInBlackList)) {
                    add(FloorOverflowAction(banLabel) { callbacks.onToggleBanAuthor(currentFloor) })
                }
                if (!isCacheMode) {
                    add(favorite)
                }
                if (hasVote) {
                    add(FloorOverflowAction(voteLabel) { callbacks.onOpenVoteDialog(currentFloor) })
                }
                add(FloorOverflowAction(shareLabel) { callbacks.onShareFloor(currentFloor) })
            } else {
                add(FloorOverflowAction(aiLabel, enabled = hasSource) { callbacks.onAiSummaryFloor(currentFloor) })
                if (!isCacheMode && post && hasSource) {
                    add(FloorOverflowAction(postCommentLabel) { callbacks.onCommentFloor(currentFloor) })
                }
                if (!isCacheMode && isCurrentUser && post && hasUser && hasSource) {
                    add(FloorOverflowAction(editLabel) { callbacks.onEditFloor(currentFloor) })
                }
                if (!isCacheMode) {
                    add(FloorOverflowAction(reportLabel) { callbacks.onReportFloor(currentFloor) })
                }
                if (hasVote) {
                    add(FloorOverflowAction(voteLabel) { callbacks.onOpenVoteDialog(currentFloor) })
                }
                if (!isCacheMode) {
                    add(favorite)
                }
                if (!isCacheMode && post && hasUser) {
                    add(FloorOverflowAction(onlyPersonLabel) { callbacks.onToggleOnlyAuthor(currentFloor) })
                }
                if (hasUser && (!isCurrentUser || floor.isInBlackList)) {
                    add(FloorOverflowAction(banLabel) { callbacks.onToggleBanAuthor(currentFloor) })
                }
                if (isCacheMode) {
                    add(FloorOverflowAction(shareLabel) { callbacks.onShareFloor(currentFloor) })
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

internal class FloorLabels(base: TextStyle, tokens: PostBodyTokens) {
    val author = base.merge(color = tokens.accentColor, fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
    val metadata = base.merge(color = tokens.secondaryTextColor, fontSize = 11.sp, lineHeight = 16.sp)
    val floor = base.merge(color = tokens.secondaryTextColor, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
    val score = base.merge(color = tokens.secondaryTextColor, fontSize = 12.sp, fontWeight = FontWeight.Normal)
    val votedScore = score.copy(color = tokens.accentColor, fontWeight = FontWeight.SemiBold)
}

internal val LocalFloorLabels = staticCompositionLocalOf<FloorLabels?> { null }

@Composable
internal fun rememberFloorLabels(tokens: PostBodyTokens): FloorLabels {
    val base = LocalTextStyle.current
    return remember(base, tokens) { FloorLabels(base, tokens) }
}

// These vector resources are reused at the same icon sizes throughout a reader. Keep their
// painters in the reader composition, not a process cache; density/theme invalidation still works.
internal val LocalFloorIcons = staticCompositionLocalOf<Map<Int, Painter>> { emptyMap() }

@Composable
internal fun rememberFloorIcons(): Map<Int, Painter> {
    val avatar = painterResource(R.drawable.ic_person)
    val like = painterResource(R.drawable.ic_miuix_like)
    val dislike = painterResource(R.drawable.ic_miuix_dislike)
    val reply = painterResource(R.drawable.ic_miuix_reply)
    val more = painterResource(R.drawable.ic_miuix_more)
    return remember(avatar, like, dislike, reply, more) {
        mapOf(
            R.drawable.ic_person to avatar,
            R.drawable.ic_miuix_like to like,
            R.drawable.ic_miuix_dislike to dislike,
            R.drawable.ic_miuix_reply to reply,
            R.drawable.ic_miuix_more to more,
        )
    }
}

@Composable
private fun floorIcon(@DrawableRes res: Int) = LocalFloorIcons.current[res] ?: painterResource(res)

@Composable
fun ArticleFloorCard(
    floor: ArticleFloorItem,
    tokens: PostBodyTokens,
    showImages: Boolean,
    showAvatars: Boolean,
    showAttachments: Boolean,
    showSignature: Boolean,
    isHighlighted: Boolean,
    isCacheMode: Boolean,
    isSingleReplyMode: Boolean,
    isCurrentUser: Boolean,
    callbacks: ArticleReaderCallbacks,
    modifier: Modifier = Modifier,
    authorLocation: String? = null,
) {
    val currentFloor by rememberUpdatedState(floor)
    val bodyCallbacks = remember(callbacks) {
        callbacks.floorBodyCallbacks { currentFloor }
    }

    val base = MiuixTheme.colorScheme.surfaceContainer
    val primary = MiuixTheme.colorScheme.primary
    val bg = if (isHighlighted) lerp(base, primary, if (tokens.isDark) 0.14f else 0.08f) else base
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(FloorCardShape)
            .background(bg)
            .then(if (isHighlighted) Modifier.border(1.5.dp, primary.copy(alpha = 0.75f), FloorCardShape) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        FloorHeaderRow(floor, authorLocation, tokens, showAvatars, callbacks.onAuthorClick, callbacks.onAvatarClick)
        PostDocumentRenderer(
            modifier = Modifier.padding(top = 10.dp),
            document = floor.document,
            tokens = tokens,
            showImages = showImages,
            showAttachments = showAttachments,
            showSignature = showSignature && floor.isSignatureVisible,
            callbacks = bodyCallbacks,
        )
        FloorActionRow(floor, tokens, isCacheMode, isSingleReplyMode, isCurrentUser, callbacks)
    }
}

@Composable
private fun FloorHeaderRow(
    floor: ArticleFloorItem,
    authorLocation: String?,
    tokens: PostBodyTokens,
    showAvatars: Boolean,
    onAuthorClick: (uid: String?, username: String?) -> Unit,
    onAvatarClick: (ArticleFloorItem) -> Unit,
) {
    val row = floor.row
    val hasUser = ArticleRowPresentation.hasUser(row)
    val canClickAuthor = hasUser && !floor.isAnonymous
    val authorUid = floor.authorId.takeIf { it.isNotBlank() && !floor.isAnonymous }
    val authorName = floor.authorName.takeIf(String::isNotBlank) ?: "匿名用户"
    val vip = row.yz == "-1"
    val muted = (!row.muteTime.isNullOrEmpty() && row.muteTime != "0") || row.isMuted
    val statusColor = when {
        row.isanonymous -> MiuixWarningRed
        floor.isInBlackList -> MiuixWarningOrange
        vip -> MiuixWarningRed
        muted -> MiuixWarningOrange
        else -> tokens.accentColor
    }
    val labels = LocalFloorLabels.current ?: rememberFloorLabels(tokens)
    val metadata = remember(row.postdate, row.postCount, authorLocation, row.fromClientModel, hasUser) {
        miuixPostMetadata(row, authorLocation)
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FloorAvatar(
            avatarUrl = if (showAvatars && !floor.isAnonymous) floor.avatarUrl else null,
            tokens = tokens,
            clickable = hasUser,
            onClick = { onAvatarClick(floor) },
        )
        Column(Modifier.weight(1f).padding(start = 10.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val hasBadges = vip || muted || floor.isInBlackList || row.isanonymous || floor.isOp || floor.isPinned
            FloorHeaderLine(hasBadges, spacing = 5.dp) { modifier ->
                BasicText(
                    text = authorName,
                    style = if (statusColor == tokens.accentColor) labels.author else labels.author.copy(color = statusColor),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = modifier.clickable(enabled = hasUser) {
                        if (canClickAuthor) onAuthorClick(authorUid, authorName)
                        else ToastUtils.info("这白痴匿名了,神马都看不到")
                    },
                )
                if (vip) FloorBadgeChip("VIP", MiuixWarningRed)
                else if (muted) FloorBadgeChip("传说", MiuixWarningOrange)
                if (floor.isInBlackList) FloorBadgeChip("屏蔽", MiuixWarningOrange)
                if (row.isanonymous) FloorBadgeChip("匿名", MiuixWarningRed)
                if (floor.isOp) FloorBadgeChip("楼主", tokens.accentColor)
                if (floor.isPinned) FloorBadgeChip("置顶", tokens.chipTextColor, tokens.chipBackground)
            }
            val hasText = metadata.text.isNotEmpty()
            if (hasText || metadata.clientIconRes != null) {
                FloorHeaderLine(metadata.clientIconRes != null) { modifier ->
                    if (hasText) {
                        BasicText(
                            text = metadata.text,
                            style = labels.metadata,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = modifier,
                        )
                    }
                    metadata.clientIconRes?.let { iconRes ->
                        if (hasText) Text(" · ", color = tokens.secondaryTextColor, fontSize = 11.sp, lineHeight = 16.sp)
                        Image(
                            painter = painterResource(iconRes),
                            contentDescription = floor.deviceSummary.ifBlank { "客户端" },
                            colorFilter = ColorFilter.tint(tokens.secondaryTextColor),
                            modifier = Modifier.size(13.dp).clickable {
                                ToastUtils.info(formatClientToast(row.fromClient, row.fromClientModel))
                            },
                        )
                    }
                }
            }
        }
        if (floor.floorLabel.isNotBlank()) {
            BasicText(
                floor.floorLabel,
                modifier = Modifier.padding(start = 8.dp),
                style = labels.floor,
            )
        }
    }
}

// Plain text goes straight into the header column. Only badges or a client icon need
// a weighted row so the trailing content stays visible when the label is ellipsized.
@Composable
private inline fun FloorHeaderLine(
    hasExtras: Boolean,
    spacing: Dp = 0.dp,
    content: @Composable (labelModifier: Modifier) -> Unit,
) {
    if (hasExtras) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing)) {
            content(Modifier.weight(1f, fill = false))
        }
    } else {
        content(Modifier)
    }
}

@Composable
private fun FloorAvatar(avatarUrl: String?, tokens: PostBodyTokens, clickable: Boolean, onClick: () -> Unit) {
    val avatarSizeDp = with(LocalDensity.current) { tokens.avatarSizePx.coerceAtLeast(1).toDp() }
    val person = if (avatarUrl.isNullOrBlank()) floorIcon(R.drawable.ic_person) else painterResource(R.drawable.ic_person)
    val modifier = Modifier
        .size(avatarSizeDp)
        .clip(CircleShape)
        .background(tokens.chipBackground)
        .clickable(enabled = clickable, role = Role.Image, onClick = onClick)

    if (!avatarUrl.isNullOrBlank()) {
        val context = LocalContext.current
        val request = remember(context, avatarUrl) {
            ImageRequest.Builder(context).data(avatarUrl).crossfade(false).build()
        }
        AsyncImage(
            model = request,
            contentDescription = "用户头像",
            placeholder = person,
            error = person,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        Icon(
            person,
            contentDescription = "用户头像",
            tint = tokens.secondaryTextColor,
            modifier = modifier.wrapContentSize().size(20.dp),
        )
    }
}

@Composable
private fun FloorBadgeChip(text: String, textColor: Color, backgroundColor: Color = textColor.copy(alpha = 0.14f)) {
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

    val isUpvoted = floor.voteState > 0
    val isDownvoted = floor.voteState < 0

    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isCacheMode && post && addressable) {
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
        }
        if (scoreKnown) {
            FloorScore(floor.pid, floor.score, isUpvoted || isDownvoted, tokens)
        }
        if (!isCacheMode && post && addressable) {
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
        }
        if (canReply) {
            FloorIconAction(
                iconRes = R.drawable.ic_miuix_reply,
                contentDescription = "回复",
                tint = tokens.secondaryTextColor,
                onClick = { callbacks.onReplyFloor(floor) },
            )
        }
        FloorOverflowButton(tokens, callbacks.onOverflowOpen) {
            rememberFloorOverflowActions(floor, isCacheMode, isSingleReplyMode, isCurrentUser, callbacks)
        }
    }
}

// New and recycled floors need only the final label. Create a transition for a live update,
// keeping it mounted across reversals, then release its layout and layers once settled.
@Composable
private fun FloorScore(floorKey: Int, score: Int, voted: Boolean, tokens: PostBodyTokens) {
    var settled by remember(floorKey) { mutableStateOf<Int?>(score) }
    val label: @Composable (Int) -> Unit = { value ->
        val labels = LocalFloorLabels.current ?: rememberFloorLabels(tokens)
        BasicText(
            text = value.toString(),
            style = if (voted) labels.votedScore else labels.score,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
    if (settled == score) {
        label(score)
        return
    }
    val state = remember(floorKey) { MutableTransitionState(checkNotNull(settled)) }
    state.targetState = score
    val transition = rememberTransition(state, label = "floorScore")
    transition.AnimatedContent(
        transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (slideInVertically(tween(260)) { dir * it / 2 } + fadeIn(tween(230)))
                .togetherWith(slideOutVertically(tween(260)) { -dir * it / 2 } + fadeOut(tween(200)))
                .using(SizeTransform(clip = false))
        },
    ) { label(it) }
    LaunchedEffect(state, score) {
        settled = null
        snapshotFlow { state.isIdle && state.currentState == score }.first { it }
        settled = score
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
    // Null only while the effect is running. A reversal cancels it and keeps the live values.
    var settled by remember(floorKey) { mutableStateOf<Boolean?>(active) }
    val target = Modifier.clickable(
        interactionSource = null, indication = null, role = Role.Button, onClick = onClick,
    ).padding(horizontal = 8.dp, vertical = 6.dp)
    Box(target, contentAlignment = Alignment.Center) {
        if (settled == active) {
            Icon(
                painter = floorIcon(if (active) filledIconRes else outlineIconRes),
                contentDescription = contentDescription,
                tint = if (active) activeTint else inactiveTint,
                modifier = Modifier.size(18.dp),
            )
            return@Box
        }
        val scale = remember { Animatable(1f) }
        val rotation = remember { Animatable(0f) }
        val fillAlpha = remember { Animatable(if (active) 0f else 1f) }
        val ringProgress = remember { Animatable(0f) }
        LaunchedEffect(active) {
            settled = null
            coroutineScope {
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
            settled = active
        }
        val filled = fillAlpha.value
        Box(
            modifier = Modifier
                .size(18.dp)
                .drawBehind {
                    val ringFraction = ringProgress.value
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
                    painter = floorIcon(outlineIconRes),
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
private fun FloorIconAction(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Icon(
        painter = floorIcon(iconRes),
        contentDescription = contentDescription,
        tint = tint,
        modifier = Modifier.size(34.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .padding(8.dp),
    )
}

@Composable
private fun FloorOverflowButton(
    tokens: PostBodyTokens,
    onOpen: () -> Unit,
    menuActions: @Composable () -> List<FloorOverflowAction>,
) {
    // No popup host for untouched rows. Keep it through its exit animation, then release it.
    var expanded by remember { mutableStateOf<Boolean?>(null) }
    Box {
        FloorIconAction(R.drawable.ic_miuix_more, "更多操作", tokens.secondaryTextColor) {
            onOpen()
            expanded = true
        }
        val showing = expanded ?: return@Box
        MiuixControlPopup(
            show = showing,
            popupPositionProvider = MiuixPopupMenu.AnchoredMenuPositionProvider,
            alignment = PopupPositionProvider.Align.TopEnd,
            onDismissRequest = { expanded = false },
            onDismissFinished = { if (expanded == false) expanded = null },
        ) {
            // Both hosts mount this content only while showing or dismissing the menu.
            val actions = menuActions()
            val dismiss = LocalDismissState.current
            MiuixMenuColumn {
                actions.forEachIndexed { index, action ->
                    key(action.label, index) {
                        if (action.enabled) {
                            MiuixMenuItem(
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
    }
}
