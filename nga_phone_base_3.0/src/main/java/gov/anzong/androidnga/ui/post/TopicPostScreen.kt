package gov.anzong.androidnga.ui.post

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixIcons
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Send
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun TopicPostScreen(
    state: TopicPostUiState,
    onBack: () -> Unit,
    onSubmit: () -> Unit,
    onTitleChange: (String) -> Unit,
    onBodyChange: (TextFieldValue) -> Unit,
    onTransformBody: ((TextFieldValue) -> TextFieldValue) -> Unit,
    onInsertSnippet: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onRetryCategories: () -> Unit,
    onToggleAnonymous: (Boolean) -> Unit,
    onToggleHidden: (Boolean) -> Unit,
    onTogglePreview: () -> Unit,
    onTogglePanel: (PostEditorPanel) -> Unit,
    onClosePanel: () -> Unit,
    onSelectAccount: (Int) -> Unit,
    onPickImage: () -> Unit,
    onInsertAttachment: (PostAttachmentItem) -> Unit,
) {
    val screenTitle = remember(state.action) { resolvePostScreenTitle(state.action) }
    var showAccountPicker by remember { mutableStateOf(false) }

    if (state.isMiuixStyle) {
        NgaMiuixTheme {
            val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
            val palette = rememberMiuixEditorPalette(isDark)
            MiuixTopicPostScaffold(
                screenTitle = screenTitle,
                state = state,
                isDark = isDark,
                palette = palette,
                onBack = onBack,
                onSubmit = onSubmit,
                onOpenAccountPicker = { showAccountPicker = true },
                onTitleChange = onTitleChange,
                onBodyChange = onBodyChange,
                onTransformBody = onTransformBody,
                onInsertSnippet = onInsertSnippet,
                onSelectCategory = onSelectCategory,
                onRetryCategories = onRetryCategories,
                onToggleAnonymous = onToggleAnonymous,
                onToggleHidden = onToggleHidden,
                onTogglePreview = onTogglePreview,
                onTogglePanel = onTogglePanel,
                onClosePanel = onClosePanel,
                onPickImage = onPickImage,
                onInsertAttachment = onInsertAttachment,
            )
            if (showAccountPicker && state.accounts.size > 1) {
                PostAccountPickerDialog(
                    accounts = state.accounts,
                    selectedIndex = state.selectedAccountIndex,
                    isMiuixStyle = true,
                    onSelect = { index ->
                        showAccountPicker = false
                        onSelectAccount(index)
                    },
                    onDismiss = { showAccountPicker = false },
                )
            }
        }
    } else {
        AppM3Theme {
            val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            val palette = rememberClassicEditorPalette(isDark)
            ClassicTopicPostScaffold(
                screenTitle = screenTitle,
                state = state,
                isDark = isDark,
                palette = palette,
                onBack = onBack,
                onSubmit = onSubmit,
                onOpenAccountPicker = { showAccountPicker = true },
                onTitleChange = onTitleChange,
                onBodyChange = onBodyChange,
                onTransformBody = onTransformBody,
                onInsertSnippet = onInsertSnippet,
                onSelectCategory = onSelectCategory,
                onRetryCategories = onRetryCategories,
                onToggleAnonymous = onToggleAnonymous,
                onToggleHidden = onToggleHidden,
                onTogglePreview = onTogglePreview,
                onTogglePanel = onTogglePanel,
                onClosePanel = onClosePanel,
                onPickImage = onPickImage,
                onInsertAttachment = onInsertAttachment,
            )
            if (showAccountPicker && state.accounts.size > 1) {
                PostAccountPickerDialog(
                    accounts = state.accounts,
                    selectedIndex = state.selectedAccountIndex,
                    isMiuixStyle = false,
                    onSelect = { index ->
                        showAccountPicker = false
                        onSelectAccount(index)
                    },
                    onDismiss = { showAccountPicker = false },
                )
            }
        }
    }
}

internal fun resolvePostScreenTitle(action: String): String = when (action.lowercase()) {
    "new" -> "发新帖"
    "reply" -> "回复"
    "quote" -> "引用回复"
    "modify" -> "编辑帖子"
    else -> "发帖"
}

@Immutable
private data class PostEditorPalette(
    val background: Color,
    val fieldBackground: Color,
    val panelBackground: Color,
    val toolbarBackground: Color,
    val chipBackground: Color,
    val chipSelectedBackground: Color,
    val chipTextColor: Color,
    val chipSelectedTextColor: Color,
    val textColor: Color,
    val secondaryTextColor: Color,
    val placeholderColor: Color,
    val accentColor: Color,
    val onAccentColor: Color,
    val dividerColor: Color,
    val tagColor: Color,
    val quoteColor: Color,
)

@Composable
private fun rememberMiuixEditorPalette(isDark: Boolean): PostEditorPalette {
    val scheme = MiuixTheme.colorScheme
    return remember(scheme, isDark) {
        PostEditorPalette(
            background = scheme.surface,
            fieldBackground = scheme.surfaceContainer,
            panelBackground = scheme.surfaceContainer,
            toolbarBackground = scheme.surfaceContainer,
            chipBackground = scheme.secondaryContainer.copy(alpha = 0.72f),
            chipSelectedBackground = scheme.primary.copy(alpha = if (isDark) 0.24f else 0.14f),
            chipTextColor = scheme.onSurfaceVariantSummary,
            chipSelectedTextColor = scheme.primary,
            textColor = scheme.onSurface,
            secondaryTextColor = scheme.onSurfaceVariantSummary,
            placeholderColor = scheme.onSurfaceVariantSummary.copy(alpha = 0.7f),
            accentColor = scheme.primary,
            onAccentColor = scheme.onPrimary,
            dividerColor = scheme.onSurfaceVariantSummary.copy(alpha = if (isDark) 0.22f else 0.15f),
            tagColor = scheme.primary.copy(alpha = if (isDark) 0.85f else 0.78f),
            quoteColor = scheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun rememberClassicEditorPalette(isDark: Boolean): PostEditorPalette {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme, isDark) {
        PostEditorPalette(
            background = scheme.background,
            fieldBackground = scheme.surfaceContainerLow,
            panelBackground = scheme.surfaceContainerLow,
            toolbarBackground = scheme.surface,
            chipBackground = scheme.surfaceContainerHigh,
            chipSelectedBackground = scheme.primaryContainer,
            chipTextColor = scheme.onSurfaceVariant,
            chipSelectedTextColor = scheme.onPrimaryContainer,
            textColor = scheme.onSurface,
            secondaryTextColor = scheme.onSurfaceVariant,
            placeholderColor = scheme.onSurfaceVariant.copy(alpha = 0.68f),
            accentColor = scheme.primary,
            onAccentColor = scheme.onPrimary,
            dividerColor = scheme.outlineVariant.copy(alpha = 0.75f),
            tagColor = scheme.primary.copy(alpha = if (isDark) 0.88f else 0.8f),
            quoteColor = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MiuixTopicPostScaffold(
    screenTitle: String,
    state: TopicPostUiState,
    isDark: Boolean,
    palette: PostEditorPalette,
    onBack: () -> Unit,
    onSubmit: () -> Unit,
    onOpenAccountPicker: () -> Unit,
    onTitleChange: (String) -> Unit,
    onBodyChange: (TextFieldValue) -> Unit,
    onTransformBody: ((TextFieldValue) -> TextFieldValue) -> Unit,
    onInsertSnippet: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onRetryCategories: () -> Unit,
    onToggleAnonymous: (Boolean) -> Unit,
    onToggleHidden: (Boolean) -> Unit,
    onTogglePreview: () -> Unit,
    onTogglePanel: (PostEditorPanel) -> Unit,
    onClosePanel: () -> Unit,
    onPickImage: () -> Unit,
    onInsertAttachment: (PostAttachmentItem) -> Unit,
) {
    val currentAccount = state.accounts.getOrNull(state.selectedAccountIndex)
        ?: state.accounts.firstOrNull()

    MiuixPage(
        title = screenTitle,
        largeTitle = false,
        navIcon = MiuixNavIcon.Back,
        onNavigationClick = onBack,
        captureContentForBlur = false,
        actions = {
            if (state.accounts.size > 1 && currentAccount != null) {
                TopBarAccountPill(
                    label = currentAccount.nickName.ifBlank { currentAccount.userId },
                    isMiuixStyle = true,
                    palette = palette,
                    onClick = onOpenAccountPicker,
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            if (state.isSending) {
                Box(
                    modifier = Modifier.size(44.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    InfiniteProgressIndicator(
                        color = MiuixTheme.colorScheme.primary,
                        size = 20.dp,
                    )
                }
            } else {
                MiuixIconButton(
                    onClick = onSubmit,
                    minWidth = 44.dp,
                    minHeight = 44.dp,
                ) {
                    MiuixIcon(
                        imageVector = MiuixIcons.Send,
                        contentDescription = "发送",
                        tint = MiuixTheme.colorScheme.onBackground,
                    )
                }
            }
        },
    ) { page ->
        TopicPostEditorBody(
            topPadding = page.padding.calculateTopPadding(),
            state = state,
            isDark = isDark,
            palette = palette,
            onTitleChange = onTitleChange,
            onBodyChange = onBodyChange,
            onTransformBody = onTransformBody,
            onInsertSnippet = onInsertSnippet,
            onSelectCategory = onSelectCategory,
            onRetryCategories = onRetryCategories,
            onToggleAnonymous = onToggleAnonymous,
            onToggleHidden = onToggleHidden,
            onTogglePreview = onTogglePreview,
            onTogglePanel = onTogglePanel,
            onClosePanel = onClosePanel,
            onPickImage = onPickImage,
            onInsertAttachment = onInsertAttachment,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClassicTopicPostScaffold(
    screenTitle: String,
    state: TopicPostUiState,
    isDark: Boolean,
    palette: PostEditorPalette,
    onBack: () -> Unit,
    onSubmit: () -> Unit,
    onOpenAccountPicker: () -> Unit,
    onTitleChange: (String) -> Unit,
    onBodyChange: (TextFieldValue) -> Unit,
    onTransformBody: ((TextFieldValue) -> TextFieldValue) -> Unit,
    onInsertSnippet: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onRetryCategories: () -> Unit,
    onToggleAnonymous: (Boolean) -> Unit,
    onToggleHidden: (Boolean) -> Unit,
    onTogglePreview: () -> Unit,
    onTogglePanel: (PostEditorPanel) -> Unit,
    onClosePanel: () -> Unit,
    onPickImage: () -> Unit,
    onInsertAttachment: (PostAttachmentItem) -> Unit,
) {
    val currentAccount = state.accounts.getOrNull(state.selectedAccountIndex)
        ?: state.accounts.firstOrNull()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = screenTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
                actions = {
                    if (state.accounts.size > 1 && currentAccount != null) {
                        TopBarAccountPill(
                            label = currentAccount.nickName.ifBlank { currentAccount.userId },
                            isMiuixStyle = false,
                            palette = palette,
                            onClick = onOpenAccountPicker,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    if (state.isSending) {
                        Box(
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        IconButton(onClick = onSubmit, enabled = !state.isSending) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "发送",
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { innerPadding ->
        TopicPostEditorBody(
            topPadding = innerPadding.calculateTopPadding(),
            state = state,
            isDark = isDark,
            palette = palette,
            onTitleChange = onTitleChange,
            onBodyChange = onBodyChange,
            onTransformBody = onTransformBody,
            onInsertSnippet = onInsertSnippet,
            onSelectCategory = onSelectCategory,
            onRetryCategories = onRetryCategories,
            onToggleAnonymous = onToggleAnonymous,
            onToggleHidden = onToggleHidden,
            onTogglePreview = onTogglePreview,
            onTogglePanel = onTogglePanel,
            onClosePanel = onClosePanel,
            onPickImage = onPickImage,
            onInsertAttachment = onInsertAttachment,
        )
    }
}

@Composable
private fun TopBarAccountPill(
    label: String,
    isMiuixStyle: Boolean,
    palette: PostEditorPalette,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(palette.chipBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = if (isMiuixStyle) NgaMiuixIcons.Person else Icons.Rounded.Person,
            contentDescription = "切换账号",
            tint = palette.accentColor,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            color = palette.textColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 96.dp),
        )
    }
}

@Composable
private fun TopicPostEditorBody(
    topPadding: Dp,
    state: TopicPostUiState,
    isDark: Boolean,
    palette: PostEditorPalette,
    onTitleChange: (String) -> Unit,
    onBodyChange: (TextFieldValue) -> Unit,
    onTransformBody: ((TextFieldValue) -> TextFieldValue) -> Unit,
    onInsertSnippet: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onRetryCategories: () -> Unit,
    onToggleAnonymous: (Boolean) -> Unit,
    onToggleHidden: (Boolean) -> Unit,
    onTogglePreview: () -> Unit,
    onTogglePanel: (PostEditorPanel) -> Unit,
    onClosePanel: () -> Unit,
    onPickImage: () -> Unit,
    onInsertAttachment: (PostAttachmentItem) -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val bodyScrollState = rememberScrollState()
    val visualTransformation = remember(palette.tagColor, palette.quoteColor, isDark) {
        BbCodeVisualTransformation(
            tagColor = palette.tagColor,
            quoteColor = palette.quoteColor,
            isDark = isDark,
        )
    }

    val handleTogglePanel: (PostEditorPanel) -> Unit = { panel ->
        if (state.activePanel != panel) {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
        onTogglePanel(panel)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .padding(top = topPadding)
            .imePadding()
            .navigationBarsPadding(),
    ) {
        if (state.isPreparing || state.isUploading) {
            EditorStatusBanner(
                text = if (state.isUploading) "正在上传图片..." else "正在准备发帖环境...",
                isMiuixStyle = state.isMiuixStyle,
                palette = palette,
            )
        }

        if (state.showTitleField && !state.showPreview) {
            TitleInputRow(
                title = state.title,
                isMiuixStyle = state.isMiuixStyle,
                palette = palette,
                onTitleChange = onTitleChange,
                onFocused = onClosePanel,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (state.showPreview) {
                PostLivePreviewPane(
                    bodyText = state.body.text,
                    title = state.title,
                    isMiuixStyle = state.isMiuixStyle,
                    isDark = isDark,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    PostQuoteContextBanner(
                        bodyText = state.body.text,
                        isMiuixStyle = state.isMiuixStyle,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                    BasicTextField(
                        value = state.body,
                        onValueChange = onBodyChange,
                        textStyle = TextStyle(
                            color = palette.textColor,
                            fontSize = 15.sp,
                            lineHeight = 23.sp,
                        ),
                        cursorBrush = SolidColor(palette.accentColor),
                        visualTransformation = visualTransformation,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(bodyScrollState)
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    onClosePanel()
                                }
                            },
                        decorationBox = { innerTextField ->
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (state.body.text.isEmpty()) {
                                    Text(
                                        text = "请输入正文内容...",
                                        color = palette.placeholderColor,
                                        fontSize = 15.sp,
                                        lineHeight = 23.sp,
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = palette.dividerColor)

        EditorOptionsChipBar(
            isAnonymous = state.isAnonymous,
            isHidden = state.isHidden,
            showPreview = state.showPreview,
            palette = palette,
            onToggleAnonymous = { onToggleAnonymous(!state.isAnonymous) },
            onToggleHidden = { onToggleHidden(!state.isHidden) },
            onTogglePreview = {
                if (!state.showPreview) {
                    keyboardController?.hide()
                    focusManager.clearFocus()
                    if (state.activePanel != PostEditorPanel.None) {
                        onClosePanel()
                    }
                }
                onTogglePreview()
            },
        )

        EditorBottomToolbar(
            activePanel = state.activePanel,
            showCategoryAction = state.showTitleField,
            attachmentCount = state.attachments.size,
            isMiuixStyle = state.isMiuixStyle,
            palette = palette,
            onTogglePanel = handleTogglePanel,
            onClosePanel = onClosePanel,
        )

        if (state.activePanel != PostEditorPanel.None) {
            HorizontalDivider(thickness = 0.5.dp, color = palette.dividerColor)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .background(palette.panelBackground),
            ) {
                when (state.activePanel) {
                    PostEditorPanel.Emoticon -> PostEmoticonPanel(
                        isMiuixStyle = state.isMiuixStyle,
                        onInsertEmoticon = onInsertSnippet,
                        modifier = Modifier.fillMaxSize(),
                    )
                    PostEditorPanel.Format -> PostFormatPanel(
                        isMiuixStyle = state.isMiuixStyle,
                        onTransform = onTransformBody,
                        onInsertSnippet = onInsertSnippet,
                        modifier = Modifier.fillMaxSize(),
                    )
                    PostEditorPanel.Category -> PostCategoryPanel(
                        categories = state.categories,
                        isLoading = state.isLoadingCategories,
                        isMiuixStyle = state.isMiuixStyle,
                        onSelectCategory = onSelectCategory,
                        onRetry = onRetryCategories,
                        modifier = Modifier.fillMaxSize(),
                    )
                    PostEditorPanel.Attachment -> PostAttachmentPanel(
                        attachments = state.attachments,
                        isUploading = state.isUploading,
                        isMiuixStyle = state.isMiuixStyle,
                        onPickImage = onPickImage,
                        onInsertAttachment = onInsertAttachment,
                        modifier = Modifier.fillMaxSize(),
                    )
                    PostEditorPanel.None -> Unit
                }
            }
        }
    }
}

@Composable
private fun EditorStatusBanner(
    text: String,
    isMiuixStyle: Boolean,
    palette: PostEditorPalette,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.chipBackground)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isMiuixStyle) {
            InfiniteProgressIndicator(
                color = palette.accentColor,
                size = 14.dp,
            )
        } else {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 1.8.dp,
                color = palette.accentColor,
            )
        }
        Text(
            text = text,
            color = palette.secondaryTextColor,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TitleInputRow(
    title: String,
    isMiuixStyle: Boolean,
    palette: PostEditorPalette,
    onTitleChange: (String) -> Unit,
    onFocused: () -> Unit,
) {
    val containerShape = RoundedCornerShape(if (isMiuixStyle) 12.dp else 8.dp)
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(containerShape)
                .background(palette.fieldBackground)
                .border(0.5.dp, palette.dividerColor, containerShape)
                .padding(horizontal = 12.dp, vertical = 11.dp),
        ) {
            BasicTextField(
                value = title,
                onValueChange = onTitleChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = palette.textColor,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(palette.accentColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused) {
                            onFocused()
                        }
                    },
                decorationBox = { innerTextField ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (title.isEmpty()) {
                            Text(
                                text = "请输入标题",
                                color = palette.placeholderColor,
                                fontSize = 16.sp,
                            )
                        }
                        innerTextField()
                    }
                },
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = palette.dividerColor)
    }
}

@Composable
private fun EditorOptionsChipBar(
    isAnonymous: Boolean,
    isHidden: Boolean,
    showPreview: Boolean,
    palette: PostEditorPalette,
    onToggleAnonymous: () -> Unit,
    onToggleHidden: () -> Unit,
    onTogglePreview: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.toolbarBackground)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OptionToggleChip(
            label = "匿名",
            selected = isAnonymous,
            palette = palette,
            onClick = onToggleAnonymous,
        )
        OptionToggleChip(
            label = "隐藏",
            selected = isHidden,
            palette = palette,
            onClick = onToggleHidden,
        )
        Spacer(modifier = Modifier.weight(1f))
        OptionToggleChip(
            label = if (showPreview) "返回编辑" else "预览",
            selected = showPreview,
            palette = palette,
            onClick = onTogglePreview,
        )
    }
}

@Composable
private fun OptionToggleChip(
    label: String,
    selected: Boolean,
    palette: PostEditorPalette,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val bg = if (selected) palette.chipSelectedBackground else palette.chipBackground
    val fg = if (selected) palette.chipSelectedTextColor else palette.chipTextColor
    val borderColor = if (selected) palette.accentColor.copy(alpha = 0.5f) else Color.Transparent

    Row(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(0.75.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(13.dp),
            )
        }
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun EditorBottomToolbar(
    activePanel: PostEditorPanel,
    showCategoryAction: Boolean,
    attachmentCount: Int,
    isMiuixStyle: Boolean,
    palette: PostEditorPalette,
    onTogglePanel: (PostEditorPanel) -> Unit,
    onClosePanel: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.toolbarBackground)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ToolbarActionButton(
            label = "表情",
            iconRes = R.drawable.ic_miuix_emoticon,
            selected = activePanel == PostEditorPanel.Emoticon,
            badgeCount = 0,
            palette = palette,
            onClick = { onTogglePanel(PostEditorPanel.Emoticon) },
        )
        ToolbarActionButton(
            label = "格式",
            iconRes = R.drawable.ic_miuix_text_format,
            selected = activePanel == PostEditorPanel.Format,
            badgeCount = 0,
            palette = palette,
            onClick = { onTogglePanel(PostEditorPanel.Format) },
        )
        ToolbarActionButton(
            label = "附件",
            iconRes = R.drawable.ic_miuix_image,
            selected = activePanel == PostEditorPanel.Attachment,
            badgeCount = attachmentCount,
            palette = palette,
            onClick = { onTogglePanel(PostEditorPanel.Attachment) },
        )
        if (showCategoryAction) {
            ToolbarActionButton(
                label = "分类",
                iconRes = R.drawable.ic_miuix_list,
                selected = activePanel == PostEditorPanel.Category,
                badgeCount = 0,
                palette = palette,
                onClick = { onTogglePanel(PostEditorPanel.Category) },
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        if (activePanel != PostEditorPanel.None) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClosePanel),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isMiuixStyle) MiuixIcons.Close else Icons.Rounded.Close,
                    contentDescription = "收起面板",
                    tint = palette.secondaryTextColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ToolbarActionButton(
    label: String,
    @DrawableRes iconRes: Int,
    selected: Boolean,
    badgeCount: Int,
    palette: PostEditorPalette,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val bg = if (selected) palette.chipSelectedBackground else Color.Transparent
    val tint = if (selected) palette.chipSelectedTextColor else palette.textColor

    Row(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            color = tint,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(palette.accentColor)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badgeCount.toString(),
                    color = palette.onAccentColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
