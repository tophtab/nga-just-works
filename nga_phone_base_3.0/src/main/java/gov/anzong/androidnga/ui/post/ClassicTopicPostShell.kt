package gov.anzong.androidnga.ui.post

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicFab
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.ClassicSystemBarsEffect
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBar
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBarTitle
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveMotion
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import gov.anzong.androidnga.R

@Composable
internal fun ClassicTopicPostScreen(
    screenTitle: String,
    state: TopicPostUiState,
    currentAccount: PostAccountItem?,
    localPreviews: Map<String, String>,
    actions: TopicPostActions,
    onOpenAccountPicker: () -> Unit,
    onSelectAccount: (Int) -> Unit,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val bottomBarBg = if (expressive) MaterialTheme.colorScheme.surfaceContainerHigh else colors.primary
    var accountMenuExpanded by remember { mutableStateOf(false) }

    val titleHint = if (state.action == TopicPostViewModel.ACTION_NEW) {
        "标题"
    } else {
        stringResource(R.string.titlecannull)
    }
    val bodyHint = stringResource(R.string.replycontent)

    Scaffold(
        containerColor = colors.windowBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ClassicTopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(ClassicDimens.spaceLG),
                    ) {
                        ClassicTopAppBarTitle(screenTitle)
                        if (state.accounts.isNotEmpty() && currentAccount != null) {
                            Box {
                                Row(
                                    modifier = Modifier
                                        .clickable {
                                            onOpenAccountPicker()
                                            accountMenuExpanded = true
                                        }
                                        .padding(vertical = ClassicDimens.spaceXS),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(ClassicDimens.spaceXXS),
                                ) {
                                    Text(
                                        text = currentAccount.nickName.ifBlank { currentAccount.userId },
                                        color = colors.toolbarText,
                                        style = ClassicTextStyles.itemTitle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = "切换账号",
                                        tint = colors.toolbarText,
                                        modifier = Modifier.size(ClassicDimens.spaceXL),
                                    )
                                }
                                DropdownMenu(
                                    expanded = accountMenuExpanded,
                                    onDismissRequest = { accountMenuExpanded = false },
                                    containerColor = colors.dialogSurface,
                                    shape = if (expressive) ExpressiveShapes.menu else ClassicShapes.small,
                                ) {
                                    state.accounts.forEach { account ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = account.nickName.ifBlank { account.userId },
                                                    color = if (account.index == state.selectedAccountIndex) colors.accent else colors.textPrimary,
                                                    fontWeight = if (account.index == state.selectedAccountIndex) FontWeight.Bold else FontWeight.Normal,
                                                )
                                            },
                                            onClick = {
                                                accountMenuExpanded = false
                                                onSelectAccount(account.index)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", tint = colors.toolbarText)
                    }
                },
                actions = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        ClassicPostEditorModeButton(state.isWysiwyg) { actions.onSetWysiwyg(!state.isWysiwyg) }
                        if (!state.isFloatingSendButton) {
                            if (state.isSending) {
                                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .semantics { contentDescription = "正在发送" },
                                        strokeWidth = 2.dp,
                                        color = colors.toolbarText,
                                    )
                                }
                            } else {
                                IconButton(onClick = actions.onSubmit) {
                                    Icon(painterResource(R.drawable.btn_ic_send), "发送", tint = colors.toolbarText)
                                }
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.windowBackground)
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)),
        ) {
            val density = LocalDensity.current
            val bottomNavInsets = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
            val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
            val bottomMetrics = rememberEditorBottomMetrics(
                activePanel = state.activePanel,
                availableHeight = (maxHeight - navBarBottomDp).coerceAtLeast(0.dp),
                isMiuix = false,
            )
            val controller = rememberTopicPostEditorController(
                state = state,
                showTitleField = true,
                actions = actions,
                bottomMetrics = bottomMetrics,
            )
            val extendBottomBarToNavBar =
                state.activePanel == PostEditorPanel.None && bottomMetrics.spacerHeight == 0.dp
            ClassicSystemBarsEffect(
                navigationBarColor = if (extendBottomBarToNavBar) bottomBarBg else colors.windowBackground,
            )
            Column(Modifier.fillMaxSize()) {
                if (state.isPreparing || state.isUploading) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.rowAlternate)
                            .padding(horizontal = ClassicDimens.spaceMD, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(ClassicDimens.spaceSM),
                    ) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = colors.accent)
                        Text(
                            text = if (state.isUploading) "正在上传图片..." else "正在准备发帖环境...",
                            color = colors.textSecondary,
                            style = ClassicTextStyles.caption,
                        )
                    }
                }

                // Full-width title row (匿名 moved to the bottom option row alongside 可视化, matching Miuix).
                if (expressive) {
                    val scheme = MaterialTheme.colorScheme
                    val titleBorderColor by animateColorAsState(
                        targetValue = if (controller.titleFocused) scheme.primary else scheme.outlineVariant.copy(alpha = 0.55f),
                        animationSpec = ExpressiveMotion.effectsSpring(),
                        label = "expressiveTitleBorder",
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, top = 10.dp)
                            .heightIn(min = 52.dp)
                            .clip(ExpressiveShapes.field)
                            .background(colors.editorBackground)
                            .border(if (controller.titleFocused) 1.5.dp else 1.dp, titleBorderColor, ExpressiveShapes.field)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        PostTitleField(
                            value = state.title,
                            hint = titleHint,
                            textStyle = MaterialTheme.typography.titleMedium.copy(color = colors.editorText),
                            placeholderStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal),
                            placeholderColor = colors.editorHint,
                            cursorColor = scheme.primary,
                            controller = controller,
                            onValueChange = actions.onTitleChange,
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ClassicDimens.spaceSM, vertical = ClassicDimens.spaceXS),
                    ) {
                        PostTitleField(
                            value = state.title,
                            hint = titleHint,
                            textStyle = TextStyle(color = colors.editorText, fontSize = 18.sp),
                            placeholderStyle = TextStyle(fontSize = 18.sp),
                            placeholderColor = colors.editorHint,
                            cursorColor = colors.accent,
                            controller = controller,
                            onValueChange = actions.onTitleChange,
                            modifier = Modifier.padding(
                                start = ClassicDimens.spaceXS,
                                end = ClassicDimens.spaceXS,
                                top = 10.dp,
                                bottom = ClassicDimens.spaceXS,
                            ),
                        )
                        ClassicDivider(
                            horizontalInset = ClassicDimens.spaceXS,
                            thickness = if (controller.titleFocused) 2.dp else ClassicDimens.dividerThickness,
                            color = if (controller.titleFocused) colors.accent else colors.textSecondary,
                        )
                    }
                }

                val bodyContainerModifier = if (expressive) {
                    Modifier
                        .fillMaxSize()
                        .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
                        .clip(ExpressiveShapes.itemCard)
                        .background(colors.editorBackground)
                        .padding(14.dp)
                } else {
                    Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    Box(modifier = bodyContainerModifier) {
                        InlineMediaEditorField(
                            state = state,
                            miuixQuoteCards = false,
                            textColor = colors.editorText,
                            hintColor = colors.editorHint,
                            accentColor = colors.accent,
                            isDark = colors.isDark,
                            bodyHint = bodyHint,
                            localPreviews = localPreviews,
                            controller = controller,
                            onBodyChange = actions.onBodyChange,
                        )
                    }
                    if (state.isFloatingSendButton) {
                        ClassicPostSendFab(
                            isSending = state.isSending,
                            expressive = expressive,
                            onClick = actions.onSubmit,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(
                                    end = if (expressive) 24.dp else 16.dp,
                                    bottom = if (expressive) 22.dp else 16.dp,
                                ),
                        )
                    }
                }

                // 5-equal-column icon-only bottom toolbar: 分类, 格式, 匿名, 附件, 表情
                if (!expressive && colors.isDark) {
                    ClassicDivider(color = colors.divider)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (extendBottomBarToNavBar) Modifier.windowInsetsPadding(bottomNavInsets) else Modifier,
                        )
                        .height((if (expressive) 52.dp else ClassicDimens.touchTargetSize) + bottomMetrics.toolbarBottomPadding)
                        .padding(bottom = bottomMetrics.toolbarBottomPadding)
                        .background(bottomBarBg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ClassicBottomBarIconButton(
                        iconRes = R.drawable.ic_subtitles_24dp,
                        contentDescription = "主题分类",
                        selected = state.activePanel == PostEditorPanel.Category,
                        expressive = expressive,
                        modifier = Modifier.weight(1f),
                        onClick = { controller.toggleOrRestoreIme(PostEditorPanel.Category) },
                    )
                    ClassicBottomBarIconButton(
                        iconRes = R.drawable.btn_ic_text_fields,
                        contentDescription = "文字格式",
                        selected = state.activePanel == PostEditorPanel.Format,
                        expressive = expressive,
                        modifier = Modifier.weight(1f),
                        onClick = { controller.toggleOrRestoreIme(PostEditorPanel.Format) },
                    )
                    ClassicBottomBarIconButton(
                        iconRes = if (state.isAnonymous) R.drawable.ic_anonymous_filled else R.drawable.ic_anonymous_outline,
                        contentDescription = stringResource(R.string.anony),
                        selected = state.isAnonymous,
                        expressive = expressive,
                        isToggle = true,
                        modifier = Modifier.weight(1f),
                        onClick = { actions.onToggleAnonymous(!state.isAnonymous) },
                    )
                    ClassicBottomBarIconButton(
                        iconRes = R.drawable.ic_image_24dp,
                        contentDescription = "附件",
                        selected = false,
                        expressive = expressive,
                        enabled = !state.isUploading,
                        badgeCount = state.attachments.size,
                        modifier = Modifier.weight(1f),
                        onClick = actions.onPickImage,
                    )
                    ClassicBottomBarIconButton(
                        iconRes = R.drawable.btn_ic_insert_emoticon,
                        contentDescription = "表情",
                        selected = state.activePanel == PostEditorPanel.Emoticon,
                        expressive = expressive,
                        modifier = Modifier.weight(1f),
                        onClick = { controller.toggleOrRestoreIme(PostEditorPanel.Emoticon) },
                    )
                }

                PostAccessoryPanelHost(
                    state = state,
                    isMiuixStyle = false,
                    backgroundColor = colors.windowBackground,
                    bottomMetrics = bottomMetrics,
                    controller = controller,
                    actions = actions,
                    bottomInsets = bottomNavInsets,
                )
            }
        }
    }
}

@Composable
private fun ClassicPostSendFab(
    isSending: Boolean,
    expressive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentColor = if (expressive) MaterialTheme.colorScheme.onPrimary else Color.White
    ClassicFab(
        onClick = { if (!isSending) onClick() },
        modifier = modifier,
    ) {
        if (isSending) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(22.dp)
                    .semantics { contentDescription = "正在发送" },
                strokeWidth = 2.dp,
                color = contentColor,
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.btn_ic_send),
                contentDescription = "发送",
                tint = contentColor,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun ClassicPostEditorModeButton(isWysiwyg: Boolean, onClick: () -> Unit) {
    val targetLabel = stringResource(if (isWysiwyg) R.string.editor_source else R.string.editor_visual)
    val description = stringResource(if (isWysiwyg) R.string.editor_switch_source else R.string.editor_switch_visual)
    TextButton(
        onClick = onClick,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description },
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        Text(targetLabel, color = LocalClassicColors.current.toolbarText, style = ClassicTextStyles.button, maxLines = 1)
    }
}

@Composable
private fun ClassicBottomBarIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    selected: Boolean,
    expressive: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isToggle: Boolean = false,
    badgeCount: Int = 0,
    onClick: () -> Unit,
) {
    val colors = LocalClassicColors.current
    val scheme = MaterialTheme.colorScheme
    val indicatorColor by animateColorAsState(
        targetValue = when {
            !selected -> Color.Transparent
            isToggle && expressive -> scheme.primary
            isToggle && colors.isDark -> colors.accent
            isToggle -> Color.White
            expressive -> scheme.secondaryContainer
            else -> Color.White.copy(alpha = 0.18f)
        },
        animationSpec = ExpressiveMotion.effectsSpring(),
        label = "editorBarIndicator",
    )
    val iconTint = when {
        isToggle && selected && expressive -> scheme.onPrimary
        isToggle && selected && colors.isDark -> Color.White
        isToggle && selected -> colors.primary
        expressive && selected -> scheme.onSecondaryContainer
        expressive -> scheme.onSurfaceVariant
        else -> Color.White
    }
    val badgeBg = when {
        expressive -> scheme.primary
        colors.isDark -> colors.accent
        else -> Color.White
    }
    val badgeContent = when {
        expressive -> scheme.onPrimary
        colors.isDark -> Color.White
        else -> colors.primary
    }
    val indicatorShape = if (expressive) ExpressiveShapes.pill else ClassicShapes.chip
    val indicatorWidth = if (expressive) 52.dp else 44.dp
    val clickModifier = if (isToggle) {
        Modifier.toggleable(value = selected, enabled = enabled, role = Role.Switch, onValueChange = { onClick() })
    } else {
        Modifier.clickable(enabled = enabled, onClick = onClick)
    }
    Box(
        modifier = modifier
            .height(if (expressive) 52.dp else ClassicDimens.touchTargetSize)
            .then(clickModifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = indicatorWidth, height = 34.dp)
                .clip(indicatorShape)
                .background(indicatorColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(ClassicDimens.spaceXXL),
            )
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 1.dp, end = 4.dp)
                        .clip(ClassicShapes.pill)
                        .background(badgeBg)
                        .padding(horizontal = ClassicDimens.spaceXS, vertical = 1.dp),
                ) {
                    Text(
                        text = badgeCount.toString(),
                        color = badgeContent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
