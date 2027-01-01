package gov.anzong.androidnga.ui.post

import androidx.annotation.DrawableRes
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.justwen.androidnga.ui.compose.miuix.MiuixControlFab
import com.justwen.androidnga.ui.compose.miuix.MiuixControlIconButton
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixIcons
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import com.justwen.androidnga.ui.compose.miuix.glassButtonsEnabled
import com.justwen.androidnga.ui.compose.miuix.miuixActionPill
import com.justwen.androidnga.ui.compose.miuix.miuixFabIconColor
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MiuixTopicPostScreen(
    screenTitle: String,
    state: TopicPostUiState,
    localPreviews: Map<String, String>,
    actions: TopicPostActions,
    accountAction: @Composable () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val bodyHint = stringResource(R.string.miuix_post_editor_body_hint)
    val titleHint = stringResource(R.string.miuix_post_editor_title_hint)

    MiuixPage(
        title = screenTitle,
        largeTitle = false,
        navIcon = MiuixNavIcon.Back,
        onNavigationClick = actions.onBack,
        captureContentForBlur = false,
        actions = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                accountAction()
                MiuixPostEditorModeButton(state.isWysiwyg) { actions.onSetWysiwyg(!state.isWysiwyg) }
                if (!state.isFloatingSendButton) {
                    if (state.isSending) {
                        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                            InfiniteProgressIndicator(
                                color = if (isDark) scheme.onPrimaryVariant else scheme.primary,
                                size = 20.dp,
                                modifier = Modifier.semantics { contentDescription = "正在发送" },
                            )
                        }
                    } else {
                        MiuixControlIconButton(
                            onClick = { if (!state.isUploading) actions.onSubmit() },
                            enabled = !state.isUploading, minWidth = 44.dp, minHeight = 44.dp,
                        ) {
                            val tint = when {
                                !isDark -> scheme.onBackground
                                !state.isUploading -> scheme.onPrimaryVariant
                                glassButtonsEnabled -> scheme.onSurface // The glass host already dims its content.
                                else -> scheme.disabledOnSurface
                            }
                            MiuixIcon(NgaSymbolIcons.Send, "发送", tint = tint)
                        }
                    }
                }
            }
        },
    ) { page ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.surface)
                .padding(top = page.padding.calculateTopPadding())
                .navigationBarsPadding(),
        ) {
            val bottomMetrics = rememberEditorBottomMetrics(
                activePanel = state.activePanel,
                availableHeight = maxHeight,
                isMiuix = true,
            )
            val controller = rememberTopicPostEditorController(
                state = state,
                showTitleField = state.showTitleField,
                actions = actions,
                bottomMetrics = bottomMetrics,
            )
            Column(Modifier.fillMaxSize()) {
                if (state.isPreparing || state.isUploading) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(scheme.surfaceContainer)
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        InfiniteProgressIndicator(color = scheme.primary, size = 14.dp)
                        Text(
                            text = if (state.isUploading) "正在上传图片..." else "正在准备发帖环境...",
                            color = scheme.onSurfaceVariantSummary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (state.showTitleField) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, top = 12.dp)
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(scheme.surfaceContainer)
                            .padding(14.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        PostTitleField(
                            value = state.title,
                            hint = titleHint,
                            textStyle = TextStyle(color = scheme.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                            placeholderStyle = TextStyle(fontSize = 16.sp),
                            placeholderColor = scheme.onSurfaceVariantSummary,
                            cursorColor = scheme.primary,
                            controller = controller,
                            onValueChange = actions.onTitleChange,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(scheme.surfaceContainer)
                            .padding(14.dp),
                    ) {
                        InlineMediaEditorField(
                            state = state,
                            miuixQuoteCards = true,
                            textColor = scheme.onSurface,
                            hintColor = scheme.onSurfaceVariantSummary,
                            accentColor = scheme.primary,
                            isDark = isDark,
                            bodyHint = bodyHint,
                            localPreviews = localPreviews,
                            controller = controller,
                            onBodyChange = actions.onBodyChange,
                        )
                    }
                    if (state.isFloatingSendButton) {
                        MiuixPostSendFab(
                            isDark = isDark,
                            isSending = state.isSending,
                            uploading = state.isUploading,
                            onClick = actions.onSubmit,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 24.dp, bottom = 20.dp),
                        )
                    }
                }

                if (state.attachments.isNotEmpty()) {
                    MiuixAttachmentStrip(
                        attachments = state.attachments,
                        onInsertAttachment = actions.onInsertAttachment,
                    )
                }

                // 5-equal-column icon-only bottom toolbar: 分类, 格式, 匿名, 附件 (direct picker), 表情
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = bottomMetrics.toolbarBottomPadding)
                        .height(48.dp)
                        .background(scheme.surface),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MiuixToolbarIconButton(
                        iconRes = R.drawable.ic_miuix_list,
                        contentDescription = stringResource(R.string.miuix_post_editor_category),
                        selected = state.activePanel == PostEditorPanel.Category,
                        modifier = Modifier.weight(1f),
                        onClick = { controller.toggleOrRestoreIme(PostEditorPanel.Category) },
                    )
                    MiuixToolbarIconButton(
                        iconRes = R.drawable.ic_miuix_text_format,
                        contentDescription = stringResource(R.string.editor_format_text),
                        selected = state.activePanel == PostEditorPanel.Format,
                        modifier = Modifier.weight(1f),
                        onClick = { controller.toggleOrRestoreIme(PostEditorPanel.Format) },
                    )
                    MiuixToolbarIconButton(
                        iconRes = if (state.isAnonymous) R.drawable.ic_anonymous_filled else R.drawable.ic_anonymous_outline,
                        contentDescription = stringResource(R.string.anony),
                        selected = state.isAnonymous,
                        isToggle = true,
                        modifier = Modifier.weight(1f),
                        onClick = { actions.onToggleAnonymous(!state.isAnonymous) },
                    )
                    MiuixToolbarIconButton(
                        iconRes = R.drawable.ic_miuix_image,
                        contentDescription = stringResource(R.string.miuix_post_editor_image),
                        selected = false,
                        badgeCount = state.attachments.size,
                        uploading = state.isUploading,
                        modifier = Modifier.weight(1f),
                        onClick = { if (!state.isUploading) actions.onPickImage() },
                    )
                    MiuixToolbarIconButton(
                        iconRes = R.drawable.ic_miuix_emoticon,
                        contentDescription = stringResource(R.string.miuix_post_editor_emoticon),
                        selected = state.activePanel == PostEditorPanel.Emoticon,
                        modifier = Modifier.weight(1f),
                        onClick = { controller.toggleOrRestoreIme(PostEditorPanel.Emoticon) },
                    )
                }

                PostAccessoryPanelHost(
                    state = state,
                    isMiuixStyle = true,
                    backgroundColor = scheme.surface,
                    bottomMetrics = bottomMetrics,
                    controller = controller,
                    actions = actions,
                )
            }
        }
    }
}

@Composable
private fun MiuixPostSendFab(
    isDark: Boolean,
    isSending: Boolean,
    uploading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    if (uploading) {
        Box(
            modifier.size(60.dp).background(colors.surfaceContainer, CircleShape)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    disabled()
                },
            contentAlignment = Alignment.Center,
        ) {
            MiuixIcon(NgaSymbolIcons.Send, "发送", tint = colors.onSurface.copy(alpha = 0.38f))
        }
        return
    }
    val tint = if (isDark && glassButtonsEnabled) colors.onPrimaryVariant else miuixFabIconColor
    MiuixControlFab(
        onClick = { if (!isSending) onClick() },
        modifier = modifier,
        solidContainerColor = if (isDark) colors.primaryVariant else colors.primary,
    ) {
        if (isSending) {
            InfiniteProgressIndicator(
                color = tint,
                size = 22.dp,
                modifier = Modifier.semantics { contentDescription = "正在发送" },
            )
        } else {
            MiuixIcon(
                imageVector = NgaSymbolIcons.Send,
                contentDescription = "发送",
                tint = tint,
            )
        }
    }
}

@Composable
private fun MiuixPostEditorModeButton(isWysiwyg: Boolean, onClick: () -> Unit) {
    val description = stringResource(if (isWysiwyg) R.string.editor_switch_source else R.string.editor_switch_visual)
    MiuixControlIconButton(
        onClick = onClick,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description },
        minWidth = 48.dp,
        minHeight = 44.dp,
    ) {
        MiuixIcon(
            imageVector = if (isWysiwyg) NgaMiuixIcons.SourceCode else NgaSymbolIcons.Show,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = MiuixTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun MiuixToolbarIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    isToggle: Boolean = false,
    badgeCount: Int = 0,
    uploading: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    // Keep the whole slot clickable. Only the compact inner pill paints the Miuix press.
    val source = remember { MutableInteractionSource() }
    val clickModifier = if (isToggle) {
        Modifier.toggleable(
            value = selected,
            interactionSource = source,
            indication = null,
            role = Role.Switch,
            onValueChange = { onClick() },
        )
    } else {
        Modifier.clickable(
            enabled = !uploading, role = Role.Button,
            interactionSource = source, indication = null, onClick = onClick,
        )
    }
    Box(
        modifier = modifier
            .height(48.dp)
            .then(clickModifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(width = 48.dp, height = 34.dp).miuixActionPill(source, 17.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.matchParentSize().clip(CircleShape).indication(source, LocalIndication.current))
            if (uploading) {
                InfiniteProgressIndicator(
                    color = scheme.primary, size = 20.dp,
                    modifier = Modifier.semantics { this.contentDescription = contentDescription },
                )
            } else {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = contentDescription,
                    tint = if (selected) scheme.primary else scheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(22.dp),
                )
            }
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 1.dp, end = 4.dp)
                        .clip(CircleShape)
                        .background(scheme.primary)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(badgeCount.toString(), color = scheme.onPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun MiuixAttachmentStrip(
    attachments: List<PostAttachmentItem>,
    onInsertAttachment: (PostAttachmentItem) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val context = LocalContext.current
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(attachments, key = { i, item -> "${i}_${item.url}" }) { _, item ->
            val model = remember(item.localUri, item.url, context) {
                ImageRequest.Builder(context)
                    .data(item.localUri?.takeIf { it.isNotBlank() } ?: item.url)
                    .crossfade(true)
                    .build()
            }
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(scheme.surfaceContainer)
                    .border(0.5.dp, scheme.onSurfaceVariantSummary.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                    .clickable { onInsertAttachment(item) },
            ) {
                AsyncImage(
                    model = model,
                    contentDescription = "已上传图片，点击插入",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
