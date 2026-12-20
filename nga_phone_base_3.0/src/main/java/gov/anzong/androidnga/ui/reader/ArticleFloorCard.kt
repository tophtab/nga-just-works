package gov.anzong.androidnga.ui.reader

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

private data class FloorOverflowAction(
    val label: String,
    val onClick: () -> Unit,
)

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

    if (tokens.isMiuix) {
        val cardShape = RoundedCornerShape(16.dp)
        val baseContainer = MiuixTheme.colorScheme.surfaceContainer
        val primary = MiuixTheme.colorScheme.primary
        val containerColor = if (isHighlighted) {
            lerp(baseContainer, primary, if (tokens.isDark) 0.14f else 0.08f)
        } else {
            baseContainer
        }
        val borderModifier = if (isHighlighted) {
            Modifier.border(width = 1.5.dp, color = primary.copy(alpha = 0.75f), shape = cardShape)
        } else {
            Modifier
        }

        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .clip(cardShape)
                .background(containerColor)
                .then(borderModifier)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            ArticleFloorContent(
                floor = floor,
                tokens = tokens,
                showImages = showImages,
                showAvatars = showAvatars,
                showSignature = showSignature,
                isCacheMode = isCacheMode,
                isCurrentUser = isCurrentUser,
                callbacks = callbacks,
                bodyCallbacks = bodyCallbacks,
            )
        }
    } else {
        val colorScheme = MaterialTheme.colorScheme
        val containerColor = if (isHighlighted) {
            colorScheme.primaryContainer.copy(alpha = if (tokens.isDark) 0.28f else 0.35f)
        } else {
            colorScheme.surface
        }
        val highlightModifier = if (isHighlighted) {
            Modifier
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(containerColor)
                .border(
                    width = 1.5.dp,
                    color = colorScheme.primary.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(10.dp),
                )
        } else {
            Modifier.background(containerColor)
        }

        Column(modifier = modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(highlightModifier)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                ArticleFloorContent(
                    floor = floor,
                    tokens = tokens,
                    showImages = showImages,
                    showAvatars = showAvatars,
                    showSignature = showSignature,
                    isCacheMode = isCacheMode,
                    isCurrentUser = isCurrentUser,
                    callbacks = callbacks,
                    bodyCallbacks = bodyCallbacks,
                )
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = colorScheme.outlineVariant.copy(alpha = 0.6f),
            )
        }
    }
}

@Composable
private fun ArticleFloorContent(
    floor: ArticleFloorItem,
    tokens: PostBodyTokens,
    showImages: Boolean,
    showAvatars: Boolean,
    showSignature: Boolean,
    isCacheMode: Boolean,
    isCurrentUser: Boolean,
    callbacks: ArticleReaderCallbacks,
    bodyCallbacks: PostBodyCallbacks,
) {
    FloorHeaderRow(
        floor = floor,
        tokens = tokens,
        showAvatars = showAvatars,
        onAuthorClick = callbacks.onAuthorClick,
    )

    Spacer(modifier = Modifier.height(10.dp))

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
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = alterText,
                color = tokens.secondaryTextColor,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }
    }

    FloorActionRow(
        floor = floor,
        tokens = tokens,
        isCacheMode = isCacheMode,
        isCurrentUser = isCurrentUser,
        callbacks = callbacks,
    )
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
    val authorName = floor.authorName.takeIf { it.isNotBlank() }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showAvatars) {
            FloorAvatar(
                avatarUrl = floor.avatarUrl,
                tokens = tokens,
                clickable = canClickAuthor,
                onClick = { onAuthorClick(authorUid, authorName) },
            )
            Spacer(modifier = Modifier.width(10.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = authorName ?: "匿名用户",
                    color = tokens.accentColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clickable(
                            enabled = canClickAuthor,
                            onClick = { onAuthorClick(authorUid, authorName) },
                        ),
                )

                if (floor.isOp) {
                    FloorBadgeChip(
                        text = "楼主",
                        backgroundColor = tokens.accentColor.copy(alpha = 0.14f),
                        textColor = tokens.accentColor,
                    )
                }

                if (floor.isPinned) {
                    FloorBadgeChip(
                        text = "置顶",
                        backgroundColor = tokens.chipBackground,
                        textColor = tokens.chipTextColor,
                    )
                }
            }

            val subtitle = remember(floor.postDate, floor.deviceSummary) {
                listOf(floor.postDate, floor.deviceSummary)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
            }
            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = tokens.secondaryTextColor,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (floor.floorLabel.isNotBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = floor.floorLabel,
                color = tokens.secondaryTextColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun FloorAvatar(
    avatarUrl: String?,
    tokens: PostBodyTokens,
    clickable: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val avatarModifier = Modifier
        .size(36.dp)
        .clip(CircleShape)
        .background(tokens.chipBackground)
        .clickable(enabled = clickable, role = Role.Image, onClick = onClick)

    if (!avatarUrl.isNullOrBlank()) {
        val request = remember(context, avatarUrl) {
            ImageRequest.Builder(context)
                .data(avatarUrl)
                .crossfade(true)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = "用户头像",
            placeholder = painterResource(R.drawable.ic_person),
            error = painterResource(R.drawable.ic_person),
            contentScale = ContentScale.Crop,
            modifier = avatarModifier,
        )
    } else {
        Box(
            modifier = avatarModifier,
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_person),
                contentDescription = "用户头像",
                tint = tokens.secondaryTextColor,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun FloorBadgeChip(
    text: String,
    backgroundColor: Color,
    textColor: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(backgroundColor)
            .padding(horizontal = 5.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Medium,
        )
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
                if (isCurrentUser) {
                    add(FloorOverflowAction("编辑") { callbacks.onEditFloor(floor) })
                }
                add(FloorOverflowAction("举报") { callbacks.onReportFloor(floor) })
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isCacheMode) {
            val upvoteColor = if (isUpvoted) tokens.accentColor else tokens.secondaryTextColor
            val downvoteColor = if (isDownvoted) tokens.accentColor else tokens.secondaryTextColor

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(
                        role = Role.Button,
                        onClick = { callbacks.onVoteFloor(floor.pid, true) },
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val upvoteIconRes = if (tokens.isMiuix) {
                    if (isUpvoted) R.drawable.ic_miuix_like_fill else R.drawable.ic_miuix_like
                } else {
                    R.drawable.ic_baseline_thumb_up_24
                }
                Icon(
                    painter = painterResource(upvoteIconRes),
                    contentDescription = "赞同",
                    tint = upvoteColor,
                    modifier = Modifier.size(18.dp),
                )
                if (floor.score != 0) {
                    Text(
                        text = floor.score.toString(),
                        color = upvoteColor,
                        fontSize = 12.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            val downvoteIconRes = if (tokens.isMiuix) {
                if (isDownvoted) R.drawable.ic_miuix_dislike_fill else R.drawable.ic_miuix_dislike
            } else {
                R.drawable.ic_baseline_thumb_down_24
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(
                        role = Role.Button,
                        onClick = { callbacks.onVoteFloor(floor.pid, false) },
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(downvoteIconRes),
                    contentDescription = "反对",
                    tint = downvoteColor,
                    modifier = Modifier.size(18.dp),
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            val replyIconRes = if (tokens.isMiuix) {
                R.drawable.ic_miuix_reply
            } else {
                R.drawable.ic_reply_24dp
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(
                        role = Role.Button,
                        onClick = { callbacks.onReplyFloor(floor) },
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(replyIconRes),
                    contentDescription = "回复",
                    tint = tokens.secondaryTextColor,
                    modifier = Modifier.size(18.dp),
                )
            }

            Spacer(modifier = Modifier.width(4.dp))
        }

        FloorOverflowButton(
            tokens = tokens,
            actions = overflowActions,
        )
    }
}

@Composable
private fun FloorOverflowButton(
    tokens: PostBodyTokens,
    actions: List<FloorOverflowAction>,
) {
    if (actions.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }

    Box {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(
                    role = Role.Button,
                    onClick = { expanded = true },
                )
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (tokens.isMiuix) {
                Icon(
                    painter = painterResource(R.drawable.ic_miuix_more),
                    contentDescription = "更多操作",
                    tint = tokens.secondaryTextColor,
                    modifier = Modifier.size(18.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "更多操作",
                    tint = tokens.secondaryTextColor,
                    modifier = Modifier.size(18.dp),
                )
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
                                onSelectedIndexChange = {
                                    dismiss?.invoke()
                                    action.onClick()
                                },
                            )
                        }
                    }
                }
            }
        } else {
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                actions.forEach { action ->
                    DropdownMenuItem(
                        text = { Text(text = action.label) },
                        onClick = {
                            expanded = false
                            action.onClick()
                        },
                    )
                }
            }
        }
    }
}
