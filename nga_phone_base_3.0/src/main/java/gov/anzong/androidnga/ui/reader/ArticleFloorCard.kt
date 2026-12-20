package gov.anzong.androidnga.ui.reader

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.justwen.androidnga.ui.compose.miuix.MiuixPopupMenu
import gov.anzong.androidnga.R
import gov.anzong.androidnga.core.ast.AttachmentItem
import gov.anzong.androidnga.core.ast.LinkKind
import gov.anzong.androidnga.ui.reader.body.PostBodyCallbacks
import gov.anzong.androidnga.ui.reader.body.PostBodyTokens
import gov.anzong.androidnga.ui.reader.body.PostDocumentRenderer
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.theme.LocalDismissState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowListPopup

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
    val onAuthorClick: (uid: String?, username: String?) -> Unit = { _, _ -> },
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
)

private data class FloorOverflowAction(val label: String, val onClick: () -> Unit)

@Composable
fun ArticleFloorCard(
    floor: ArticleFloorItem,
    tokens: PostBodyTokens,
    showImages: Boolean,
    showAvatars: Boolean,
    showSignature: Boolean,
    isHighlighted: Boolean,
    isCacheMode: Boolean,
    isCurrentUser: Boolean,
    callbacks: ArticleReaderCallbacks,
    modifier: Modifier = Modifier,
) {
    val bodyCallbacks = remember(callbacks) {
        PostBodyCallbacks(
            onLinkClick = callbacks.onLinkClick,
            onImageClick = callbacks.onImageClick,
            onQuoteJump = callbacks.onQuoteJump,
            onUserClick = callbacks.onAuthorClick,
            onVoteSubmit = callbacks.onVoteSubmit,
            onAttachmentClick = callbacks.onAttachmentClick,
            onAudioClick = callbacks.onAudioClick,
            onVideoClick = callbacks.onVideoClick,
        )
    }

    val content: @Composable () -> Unit = {
        FloorHeaderRow(floor, tokens, showAvatars, callbacks.onAuthorClick)
        Spacer(Modifier.height(10.dp))
        PostDocumentRenderer(
            document = floor.document,
            tokens = tokens,
            showImages = showImages,
            showSignature = showSignature && floor.isSignatureVisible,
            callbacks = bodyCallbacks,
        )
        if (floor.hasAlterInfo) {
            val alterText = floor.row.alterinfo?.trim().orEmpty()
            if (alterText.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(alterText, color = tokens.secondaryTextColor, fontSize = 11.sp, lineHeight = 15.sp)
            }
        }
        FloorActionRow(floor, tokens, isCacheMode, isCurrentUser, callbacks)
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

@Composable
private fun FloorHeaderRow(
    floor: ArticleFloorItem,
    tokens: PostBodyTokens,
    showAvatars: Boolean,
    onAuthorClick: (uid: String?, username: String?) -> Unit,
) {
    val canClickAuthor = !floor.isAnonymous
    val authorUid = floor.authorId.takeIf { it.isNotBlank() && !floor.isAnonymous }
    val authorName = floor.authorName.takeIf(String::isNotBlank)

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (showAvatars) {
            FloorAvatar(floor.avatarUrl, tokens, canClickAuthor) { onAuthorClick(authorUid, authorName) }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = authorName ?: "匿名用户",
                    color = tokens.accentColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clickable(enabled = canClickAuthor) { onAuthorClick(authorUid, authorName) },
                )
                if (floor.isOp) FloorBadgeChip("楼主", tokens.accentColor.copy(alpha = 0.14f), tokens.accentColor)
                if (floor.isPinned) FloorBadgeChip("置顶", tokens.chipBackground, tokens.chipTextColor)
            }
            val subtitle = remember(floor.postDate, floor.deviceSummary) {
                listOf(floor.postDate, floor.deviceSummary).filter(String::isNotBlank).joinToString(" · ")
            }
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = tokens.secondaryTextColor, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (floor.floorLabel.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(floor.floorLabel, color = tokens.secondaryTextColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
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
    isCurrentUser: Boolean,
    callbacks: ArticleReaderCallbacks,
) {
    val isUpvoted = floor.row.voteState > 0
    val isDownvoted = floor.row.voteState < 0
    val overflowActions = remember(floor, isCacheMode, isCurrentUser, callbacks) {
        buildList {
            if (!isCacheMode) {
                add(FloorOverflowAction("引用回复") { callbacks.onQuoteFloor(floor) })
                add(FloorOverflowAction("贴条评论") { callbacks.onCommentFloor(floor) })
                add(FloorOverflowAction("只看此人") { callbacks.onToggleOnlyAuthor(floor) })
            }
            add(FloorOverflowAction("复制文本") { callbacks.onCopyFloorText(floor) })
            add(FloorOverflowAction("分享楼层") { callbacks.onShareFloor(floor) })
            if (!isCacheMode) {
                add(FloorOverflowAction("收藏楼层") { callbacks.onBookmarkFloor(floor) })
                if (isCurrentUser) add(FloorOverflowAction("编辑") { callbacks.onEditFloor(floor) })
                add(FloorOverflowAction("举报") { callbacks.onReportFloor(floor) })
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isCacheMode) {
            FloorIconAction(
                iconRes = when {
                    !tokens.isMiuix -> R.drawable.ic_baseline_thumb_up_24
                    isUpvoted -> R.drawable.ic_miuix_like_fill
                    else -> R.drawable.ic_miuix_like
                },
                contentDescription = "赞同",
                tint = if (isUpvoted) tokens.accentColor else tokens.secondaryTextColor,
                label = floor.score.takeIf { it != 0 }?.toString(),
                onClick = { callbacks.onVoteFloor(floor.pid, true) },
            )
            FloorIconAction(
                iconRes = when {
                    !tokens.isMiuix -> R.drawable.ic_baseline_thumb_down_24
                    isDownvoted -> R.drawable.ic_miuix_dislike_fill
                    else -> R.drawable.ic_miuix_dislike
                },
                contentDescription = "反对",
                tint = if (isDownvoted) tokens.accentColor else tokens.secondaryTextColor,
                onClick = { callbacks.onVoteFloor(floor.pid, false) },
            )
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

@Composable
private fun FloorIconAction(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    tint: Color,
    label: String? = null,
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
        Icon(painterResource(iconRes), contentDescription = contentDescription, tint = tint, modifier = Modifier.size(18.dp))
        if (label != null) Text(label, color = tint, fontSize = 12.sp)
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
                            DropdownImpl(
                                text = action.label,
                                optionSize = actions.size,
                                isSelected = false,
                                index = index,
                                onSelectedIndexChange = { dismiss?.invoke(); action.onClick() },
                            )
                        }
                    }
                }
            }
        } else {
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                actions.forEach { action ->
                    DropdownMenuItem(text = { Text(action.label) }, onClick = { expanded = false; action.onClick() })
                }
            }
        }
    }
}
