package gov.anzong.androidnga.ui.reader

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowDropdownMenu
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowMenuItem
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.ui.reader.body.PostBodyCallbacks
import gov.anzong.androidnga.ui.reader.body.PostBodyTokens
import gov.anzong.androidnga.ui.reader.body.PostDocumentRenderer
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.util.FunctionUtils
import com.justwen.androidnga.module.message.R as MessageR

private val ClassicOrangeWarning = Color(0xFFFFA500)
private val ClassicActionIconColor = Color(0xFF858585)
private val ClassicThumbIconLight = Color(0x8A000000)
private val ClassicThumbIconDark = Color(0xB3FFFFFF)

@Composable
fun ClassicArticleFloorItem(
    index: Int,
    floor: ArticleFloorItem,
    tokens: PostBodyTokens,
    showImages: Boolean,
    showAvatars: Boolean,
    showAttachments: Boolean,
    showSignatures: Boolean,
    useSolidBackground: Boolean,
    isHighlighted: Boolean,
    isCacheMode: Boolean,
    isSingleReplyMode: Boolean,
    isCurrentUser: Boolean,
    callbacks: ArticleReaderCallbacks,
    modifier: Modifier = Modifier,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val baseBg = when {
        expressive && !useSolidBackground && index % 2 == 1 -> MaterialTheme.colorScheme.surfaceContainerLow
        expressive -> MaterialTheme.colorScheme.surface
        !useSolidBackground && index % 2 == 1 -> colors.rowAlternate
        else -> colors.rowPrimary
    }
    val rowBg = when {
        isHighlighted && expressive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f).compositeOver(baseBg)
        isHighlighted && colors.isDark -> colors.accent.copy(alpha = 0.14f).compositeOver(baseBg)
        isHighlighted -> colors.rowAlternate
        else -> baseBg
    }

    val currentFloor by rememberUpdatedState(floor)
    val bodyCallbacks = remember(callbacks) {
        PostBodyCallbacks(
            onLinkClick = callbacks.onLinkClick,
            onImageClick = callbacks.onImageClick,
            onQuoteJump = callbacks.onQuoteJump,
            onUserClick = callbacks.onAuthorClick,
            onVoteSubmit = { _, _ -> callbacks.onOpenVoteDialog(currentFloor) },
            onAttachmentClick = callbacks.onAttachmentClick,
            onAudioClick = callbacks.onAudioClick,
            onVideoClick = callbacks.onVideoClick,
        )
    }

    val floorContent: @Composable () -> Unit = {
        ClassicFloorHeader(
            floor = floor,
            showAvatars = showAvatars,
            avatarSizePx = tokens.avatarSizePx,
            onAuthorClick = {
                if (floor.isAnonymous) {
                    ToastUtils.showToast("这白痴匿名了,神马都看不到")
                } else if (ArticleRowPresentation.hasUser(floor.row)) {
                    callbacks.onAuthorClick(floor.authorId, floor.authorName)
                }
            },
            onAvatarClick = { callbacks.onAvatarClick(floor) },
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .padding(
                    horizontal = if (expressive) 16.dp else 12.dp,
                    vertical = if (expressive) 6.dp else 8.dp,
                ),
        ) {
            PostDocumentRenderer(
                document = floor.document,
                tokens = tokens,
                showImages = showImages,
                showAttachments = showAttachments,
                showSignature = showSignatures && floor.isSignatureVisible,
                callbacks = bodyCallbacks,
            )
        }

        ClassicFloorFooter(
            floor = floor,
            isCacheMode = isCacheMode,
            isSingleReplyMode = isSingleReplyMode,
            isCurrentUser = isCurrentUser,
            callbacks = callbacks,
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(rowBg),
    ) {
        floorContent()
        if (expressive) {
            if (useSolidBackground) {
                ClassicDivider(
                    horizontalInset = 16.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                )
            }
        } else if (useSolidBackground) {
            ClassicDivider()
        }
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
    val (displayName, nameColor) = remember(row, floor.isOp, floor.isInBlackList, colors) {
        resolveClassicNickname(row, floor.isOp, floor.isInBlackList, colors.accent, colors.titleRed)
    }
    val postsText = remember(row.postCount, floor.authorLocation) {
        val count = row.postCount?.takeIf { it.isNotBlank() } ?: "N/A"
        val loc = floor.authorLocation?.takeIf { it.isNotBlank() }
        if (loc != null) context.getString(R.string.article_author_location_posts, loc, count)
        else context.getString(R.string.article_author_posts, count)
    }
    val clientIconRes = remember(row.fromClientModel) { resolveClientIconRes(row.fromClientModel) }

    val expressive = isExpressiveComposition
    val isOpHeroHeader = expressive && floor.lou == 0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isOpHeroHeader) {
                    Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.26f))
                } else {
                    Modifier
                },
            )
            .padding(horizontal = if (expressive) 16.dp else 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fallback = painterResource(MessageR.drawable.default_avatar)
        Box(
            modifier = Modifier
                .padding(end = ClassicDimens.spaceSM)
                .size(avatarSizeDp)
                .clip(ClassicShapes.pill)
                .clickable(enabled = userKnown, onClick = onAvatarClick),
        ) {
            if (showAvatars && !floor.avatarUrl.isNullOrBlank() && !floor.isAnonymous) {
                val avatarRequest = remember(context, floor.avatarUrl) {
                    ImageRequest.Builder(context)
                        .data(floor.avatarUrl)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = avatarRequest,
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

        val metaFontSize = with(LocalDensity.current) { 14.dp.toSp() }
        // Expressive bodyLarge carries a 24sp line height; clamp metadata back to Classic's natural line height.
        val metaLineHeight = if (expressive) metaFontSize * 1.17f else TextUnit.Unspecified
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
                    style = ClassicTextStyles.subtitle,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = ClassicDimens.spaceXS, end = 6.dp)
                        .clickable(enabled = userKnown, onClick = onAuthorClick),
                )
                Text(
                    text = floor.postDate,
                    color = colors.textDisabled,
                    fontSize = metaFontSize,
                    lineHeight = metaLineHeight,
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
                        fontSize = metaFontSize,
                        lineHeight = metaLineHeight,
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
                        colorFilter = ColorFilter.tint(if (expressive) colors.textDisabled else ClassicActionIconColor),
                        modifier = Modifier
                            .padding(end = 2.dp)
                            .size(12.dp)
                            .clickable {
                                ToastUtils.showToast(formatClientToast(row.fromClient, row.fromClientModel))
                            },
                    )
                }

                if (hasFloor) {
                    if (expressive) {
                        val isOpFloor = floor.lou == 0
                        Box(
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .clip(ExpressiveShapes.pill)
                                .background(
                                    if (isOpFloor) MaterialTheme.colorScheme.tertiaryContainer
                                    else MaterialTheme.colorScheme.secondaryContainer,
                                )
                                .padding(horizontal = 10.dp),
                        ) {
                            Text(
                                text = if (isOpFloor) "#0 楼主" else "#${floor.lou}",
                                color = if (isOpFloor) MaterialTheme.colorScheme.onTertiaryContainer
                                else MaterialTheme.colorScheme.onSecondaryContainer,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                            )
                        }
                    } else {
                        Text(
                            text = "[${floor.lou} 楼]",
                            color = colors.textDisabled,
                            fontSize = metaFontSize,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicFloorFooter(
    floor: ArticleFloorItem,
    isCacheMode: Boolean,
    isSingleReplyMode: Boolean,
    isCurrentUser: Boolean,
    callbacks: ArticleReaderCallbacks,
) {
    val colors = LocalClassicColors.current
    val row = floor.row
    val hasFloor = ArticleRowPresentation.hasFloor(row)
    val post = ArticleRowPresentation.isPost(row) && !FunctionUtils.isComment(row)
    val addressable = floor.tid > 0 && (floor.pid > 0 || (hasFloor && floor.lou == 0))
    val scoreKnown = row.presentation?.scoreKnown ?: true
    val canReply = !isCacheMode && ArticleRowPresentation.canReply(row)
    val overflowActions = rememberFloorOverflowActions(
        floor = floor,
        isCacheMode = isCacheMode,
        isSingleReplyMode = isSingleReplyMode,
        isCurrentUser = isCurrentUser,
        callbacks = callbacks,
    )
    var menuExpanded by remember { mutableStateOf(false) }

    val expressive = isExpressiveComposition
    if (expressive) {
        val scheme = MaterialTheme.colorScheme
        val showVoteActions = !isCacheMode && post && addressable
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showVoteActions || scoreKnown) {
                val voteCapsuleBg = when {
                    floor.voteState > 0 -> scheme.primaryContainer
                    floor.voteState < 0 -> scheme.errorContainer
                    else -> scheme.surfaceContainerHigh
                }
                val voteCapsuleFg = when {
                    floor.voteState > 0 -> scheme.onPrimaryContainer
                    floor.voteState < 0 -> scheme.onErrorContainer
                    else -> scheme.onSurfaceVariant
                }
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(ExpressiveShapes.pill)
                        .background(voteCapsuleBg)
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showVoteActions) {
                        ClassicFloorActionIcon(
                            iconRes = R.drawable.ic_baseline_thumb_up_24,
                            contentDescription = "赞",
                            tint = if (floor.voteState > 0) scheme.primary else voteCapsuleFg,
                            iconPadding = 3.dp,
                            onClick = { callbacks.onVoteFloor(floor.pid, true) },
                        )
                    }
                    if (scoreKnown) {
                        Text(
                            text = floor.score.toString(),
                            color = voteCapsuleFg,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 2.dp),
                        )
                    }
                    if (showVoteActions) {
                        ClassicFloorActionIcon(
                            iconRes = R.drawable.ic_baseline_thumb_down_24,
                            contentDescription = "踩",
                            tint = if (floor.voteState < 0) scheme.error else voteCapsuleFg,
                            iconPadding = 3.dp,
                            onClick = { callbacks.onVoteFloor(floor.pid, false) },
                        )
                    }
                }
            }
            if (canReply) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(ExpressiveShapes.pill)
                        .background(scheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    ClassicFloorActionIcon(
                        iconRes = R.drawable.ic_reply_24dp,
                        contentDescription = stringResource(R.string.quote_subject),
                        tint = scheme.onSurfaceVariant,
                        iconPadding = 2.dp,
                        onClick = { callbacks.onReplyFloor(floor) },
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(ExpressiveShapes.pill)
                    .background(scheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                ClassicFloorActionIcon(
                    iconRes = R.drawable.ic_more_ver_24dp,
                    contentDescription = "更多",
                    tint = scheme.onSurfaceVariant,
                    iconPadding = 2.dp,
                    onClick = { menuExpanded = true },
                )
                ClassicOverflowDropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    overlapAnchor = false,
                ) {
                    overflowActions.forEach { action ->
                        ClassicOverflowMenuItem(
                            text = action.label,
                            enabled = action.enabled,
                            onClick = {
                                menuExpanded = false
                                action.onClick()
                            },
                        )
                    }
                }
            }
        }
        return
    }
    val classicThumbTint = if (colors.isDark) ClassicThumbIconDark else ClassicThumbIconLight
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isCacheMode && post && addressable) {
            ClassicFloorActionIcon(
                iconRes = R.drawable.ic_baseline_thumb_up_24,
                contentDescription = "赞",
                tint = if (floor.voteState > 0) colors.accent else classicThumbTint,
                iconPadding = 3.dp,
                modifier = Modifier.padding(end = 4.dp),
                onClick = { callbacks.onVoteFloor(floor.pid, true) },
            )
        }
        if (scoreKnown) {
            Text(
                text = floor.score.toString(),
                color = if (floor.voteState != 0) colors.accent else colors.textPrimary,
                style = ClassicTextStyles.subtitle,
                modifier = Modifier.padding(ClassicDimens.spaceXS),
            )
        }
        if (!isCacheMode && post && addressable) {
            ClassicFloorActionIcon(
                iconRes = R.drawable.ic_baseline_thumb_down_24,
                contentDescription = "踩",
                tint = if (floor.voteState < 0) colors.accent else classicThumbTint,
                iconPadding = 3.dp,
                modifier = Modifier.padding(start = 4.dp),
                onClick = { callbacks.onVoteFloor(floor.pid, false) },
            )
        }
        if (canReply) {
            ClassicFloorActionIcon(
                iconRes = R.drawable.ic_reply_24dp,
                contentDescription = stringResource(R.string.quote_subject),
                tint = ClassicActionIconColor,
                modifier = Modifier.padding(start = 4.dp),
                onClick = { callbacks.onReplyFloor(floor) },
            )
        }
        Box(modifier = Modifier.padding(start = 4.dp)) {
            ClassicFloorActionIcon(
                iconRes = R.drawable.ic_more_ver_24dp,
                contentDescription = "更多",
                tint = ClassicActionIconColor,
                onClick = { menuExpanded = true },
            )
            ClassicOverflowDropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                overlapAnchor = false,
            ) {
                overflowActions.forEach { action ->
                    ClassicOverflowMenuItem(
                        text = action.label,
                        enabled = action.enabled,
                        onClick = {
                            menuExpanded = false
                            action.onClick()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ClassicFloorActionIcon(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconPadding: Dp = 0.dp,
) {
    Icon(
        painter = painterResource(iconRes),
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(24.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(iconPadding),
    )
}

private fun resolveClassicNickname(
    row: ThreadRowInfo,
    isOp: Boolean,
    isBlacklisted: Boolean,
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
        name += "(传说)"
    }
    if (isBlacklisted) {
        color = ClassicOrangeWarning
        name += "(屏蔽)"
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
