package gov.anzong.androidnga.ui.post

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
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
import androidx.compose.ui.viewinterop.AndroidView
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicSystemBarsEffect
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBar
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixIcons
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Send
import top.yukonga.miuix.kmp.theme.MiuixTheme

@OptIn(ExperimentalMaterial3Api::class)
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
    onTogglePreview: () -> Unit,
    onTogglePanel: (PostEditorPanel) -> Unit,
    onClosePanel: () -> Unit,
    onSelectAccount: (Int) -> Unit,
    onPickImage: () -> Unit,
    onInsertAttachment: (PostAttachmentItem) -> Unit,
) {
    val screenTitle = remember(state.action) { resolvePostScreenTitle(state.action) }
    var showAccountPicker by remember { mutableStateOf(false) }
    val currentAccount = state.accounts.getOrNull(state.selectedAccountIndex) ?: state.accounts.firstOrNull()

    val themedContent: @Composable (Boolean, PostEditorPalette) -> Unit = { isDark, palette ->
        val body: @Composable (Dp) -> Unit = { topPadding ->
            TopicPostEditorBody(
                topPadding, state, isDark, palette, onTitleChange, onBodyChange, onTransformBody,
                onInsertSnippet, onSelectCategory, onRetryCategories, onToggleAnonymous,
                onTogglePreview, onTogglePanel, onClosePanel, onPickImage, onInsertAttachment,
            )
        }
        val accountPill: @Composable () -> Unit = {
            if (state.accounts.size > 1 && currentAccount != null) {
                TopBarAccountPill(currentAccount.nickName.ifBlank { currentAccount.userId }, state.isMiuixStyle, palette) {
                    showAccountPicker = true
                }
                Spacer(Modifier.width(4.dp))
            }
        }
        if (state.isMiuixStyle) {
            MiuixPage(
                title = screenTitle,
                largeTitle = false,
                navIcon = MiuixNavIcon.Back,
                onNavigationClick = onBack,
                captureContentForBlur = false,
                actions = {
                    accountPill()
                    if (state.isSending) {
                        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                            InfiniteProgressIndicator(color = MiuixTheme.colorScheme.primary, size = 20.dp)
                        }
                    } else {
                        MiuixIconButton(onClick = onSubmit, minWidth = 44.dp, minHeight = 44.dp) {
                            MiuixIcon(MiuixIcons.Send, "发送", tint = MiuixTheme.colorScheme.onBackground)
                        }
                    }
                },
            ) { page -> body(page.padding.calculateTopPadding()) }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = { Text(screenTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
                        actions = {
                            accountPill()
                            if (state.isSending) {
                                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                                }
                            } else {
                                IconButton(onClick = onSubmit) { Icon(Icons.AutoMirrored.Rounded.Send, "发送") }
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
            ) { innerPadding -> body(innerPadding.calculateTopPadding()) }
        }
        if (showAccountPicker && state.accounts.size > 1) {
            PostAccountPickerDialog(
                accounts = state.accounts,
                selectedIndex = state.selectedAccountIndex,
                isMiuixStyle = state.isMiuixStyle,
                onSelect = { showAccountPicker = false; onSelectAccount(it) },
                onDismiss = { showAccountPicker = false },
            )
        }
    }

    if (state.isMiuixStyle) {
        NgaMiuixTheme {
            val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
            themedContent(isDark, rememberEditorPalette(miuix = true, isDark = isDark))
        }
    } else {
        ClassicTheme {
            ClassicTopicPostScreen(
                screenTitle = screenTitle,
                state = state,
                currentAccount = currentAccount,
                onBack = onBack,
                onSubmit = onSubmit,
                onTitleChange = onTitleChange,
                onBodyChange = onBodyChange,
                onTransformBody = onTransformBody,
                onInsertSnippet = onInsertSnippet,
                onSelectCategory = onSelectCategory,
                onRetryCategories = onRetryCategories,
                onToggleAnonymous = onToggleAnonymous,
                onTogglePanel = onTogglePanel,
                onClosePanel = onClosePanel,
                onSelectAccount = onSelectAccount,
                onPickImage = onPickImage,
                onInsertAttachment = onInsertAttachment,
            )
        }
    }
}

@Composable
private fun ClassicTopicPostScreen(
    screenTitle: String,
    state: TopicPostUiState,
    currentAccount: PostAccountItem?,
    onBack: () -> Unit,
    onSubmit: () -> Unit,
    onTitleChange: (String) -> Unit,
    onBodyChange: (TextFieldValue) -> Unit,
    onTransformBody: ((TextFieldValue) -> TextFieldValue) -> Unit,
    onInsertSnippet: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onRetryCategories: () -> Unit,
    onToggleAnonymous: (Boolean) -> Unit,
    onTogglePanel: (PostEditorPanel) -> Unit,
    onClosePanel: () -> Unit,
    onSelectAccount: (Int) -> Unit,
    onPickImage: () -> Unit,
    onInsertAttachment: (PostAttachmentItem) -> Unit,
) {
    val colors = LocalClassicColors.current
    ClassicSystemBarsEffect(navigationBarColor = colors.windowBackground)
    val keyboardController = LocalSoftwareKeyboardController.current
    var isVisualMode by remember { mutableStateOf(true) }
    var accountMenuExpanded by remember { mutableStateOf(false) }
    var editTextRef by remember { mutableStateOf<ClassicInlineMediaEditText?>(null) }
    var hasAutoFocused by remember { mutableStateOf(false) }

    val hideClassicKeyboard: () -> Unit = {
        keyboardController?.hide()
        editTextRef?.let { target ->
            val imm = target.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(target.windowToken, 0)
        }
    }

    LaunchedEffect(editTextRef) {
        val target = editTextRef ?: return@LaunchedEffect
        if (!hasAutoFocused) {
            hasAutoFocused = true
            withFrameNanos { }
            target.post {
                if (target.isAttachedToWindow) {
                    target.requestFocus()
                    val imm = target.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT)
                }
            }
        }
    }

    Scaffold(
        containerColor = colors.windowBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ClassicTopAppBar(
                title = {
                    if (state.accounts.size > 1 && currentAccount != null) {
                        Box {
                            Row(
                                modifier = Modifier
                                    .clickable { accountMenuExpanded = true }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "$screenTitle (${currentAccount.nickName.ifBlank { currentAccount.userId }})",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            DropdownMenu(
                                expanded = accountMenuExpanded,
                                onDismissRequest = { accountMenuExpanded = false },
                                containerColor = colors.dialogSurface,
                                shape = RoundedCornerShape(3.dp),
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
                    } else {
                        Text(
                            text = screenTitle,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", tint = Color.White)
                    }
                },
                actions = {
                    if (state.isSending) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                        }
                    } else {
                        IconButton(onClick = onSubmit) {
                            Icon(painterResource(R.drawable.btn_ic_send), "发送", tint = Color.White)
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.windowBackground)
                .padding(innerPadding)
                .imePadding()
                .navigationBarsPadding(),
        ) {
            if (state.isPreparing || state.isUploading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.rowAlternate)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = colors.accent)
                    Text(
                        text = if (state.isUploading) "正在上传图片..." else "正在准备发帖环境...",
                        color = colors.textSecondary,
                        fontSize = 12.sp,
                    )
                }
            }

            if (state.showTitleField) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        BasicTextField(
                            value = state.title,
                            onValueChange = onTitleChange,
                            singleLine = true,
                            textStyle = TextStyle(color = colors.editorText, fontSize = 16.sp),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                                .onFocusChanged { if (it.isFocused) onClosePanel() },
                            decorationBox = { inner ->
                                Box(Modifier.fillMaxWidth()) {
                                    if (state.title.isEmpty()) {
                                        Text("标题", color = colors.editorHint, fontSize = 16.sp)
                                    }
                                    inner()
                                }
                            },
                        )
                        ClassicDivider()
                    }
                    Row(
                        modifier = Modifier.clickable { onToggleAnonymous(!state.isAnonymous) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = state.isAnonymous,
                            onCheckedChange = onToggleAnonymous,
                            colors = CheckboxDefaults.colors(
                                checkedColor = colors.accent,
                                uncheckedColor = colors.textSecondary,
                                checkmarkColor = Color.White,
                            ),
                        )
                        Text("匿名", color = colors.editorText, fontSize = 14.sp)
                    }
                }
            }

            val latestOnBodyChange by rememberUpdatedState(onBodyChange)
            val latestOnClosePanel by rememberUpdatedState(onClosePanel)
            val editorTextArgb = colors.editorText.toArgb()
            val editorHintArgb = colors.editorHint.toArgb()
            val accentArgb = colors.accent.toArgb()
            AndroidView(
                factory = { ctx ->
                    ClassicInlineMediaEditText(ctx).apply {
                        setCallbacks(
                            onStateChange = { latestOnBodyChange(it) },
                            onFocused = { latestOnClosePanel() },
                        )
                        editTextRef = this
                    }
                },
                update = { editText ->
                    editTextRef = editText
                    editText.setCallbacks(
                        onStateChange = { latestOnBodyChange(it) },
                        onFocused = { latestOnClosePanel() },
                    )
                    editText.applyColors(editorTextArgb, editorHintArgb, accentArgb)
                    editText.syncState(state.body, isVisualMode, "回复内容")
                },
                onRelease = { editText ->
                    if (editTextRef === editText) editTextRef = null
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(8.dp),
            )

            // Classic 5-equal-column bottom toolbar in ?colorPrimary
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(colors.primary),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ClassicBottomBarIconButton(
                    iconRes = R.drawable.ic_subtitles_24dp,
                    contentDescription = "主题分类",
                    enabled = state.showTitleField,
                    modifier = Modifier.weight(1f),
                ) {
                    if (state.activePanel != PostEditorPanel.Category) {
                        hideClassicKeyboard()
                    }
                    onTogglePanel(PostEditorPanel.Category)
                }
                ClassicBottomBarIconButton(
                    iconRes = R.drawable.btn_ic_text_fields,
                    contentDescription = "文字格式",
                    modifier = Modifier.weight(1f),
                ) {
                    if (state.activePanel != PostEditorPanel.Format) {
                        hideClassicKeyboard()
                    }
                    onTogglePanel(PostEditorPanel.Format)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clickable { isVisualMode = !isVisualMode },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isVisualMode) "源码" else "排版",
                        color = Color.White,
                        fontSize = 14.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clickable {
                            if (state.activePanel != PostEditorPanel.Attachment) {
                                hideClassicKeyboard()
                            }
                            onTogglePanel(PostEditorPanel.Attachment)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_image_24dp),
                        contentDescription = "附件",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                    if (state.attachments.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 6.dp, end = 14.dp)
                                .clip(CircleShape)
                                .background(colors.accent)
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        ) {
                            Text(state.attachments.size.toString(), color = Color.White, fontSize = 10.sp)
                        }
                    }
                }
                ClassicBottomBarIconButton(
                    iconRes = R.drawable.btn_ic_insert_emoticon,
                    contentDescription = "表情",
                    modifier = Modifier.weight(1f),
                ) {
                    if (state.activePanel != PostEditorPanel.Emoticon) {
                        hideClassicKeyboard()
                    }
                    onTogglePanel(PostEditorPanel.Emoticon)
                }
            }

            if (state.activePanel != PostEditorPanel.None) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .background(colors.windowBackground),
                ) {
                    when (state.activePanel) {
                        PostEditorPanel.Emoticon -> PostEmoticonPanel(false, onInsertSnippet, Modifier.fillMaxSize())
                        PostEditorPanel.Format -> PostFormatPanel(
                            isMiuixStyle = false,
                            onTransform = onTransformBody,
                            onInsertSnippet = onInsertSnippet,
                            modifier = Modifier.fillMaxSize(),
                            onFormatTags = if (isVisualMode) { open, close ->
                                editTextRef?.applyVisualFormat(open, close) == true
                            } else null,
                        )
                        PostEditorPanel.Category -> PostCategoryPanel(state.categories, state.isLoadingCategories, false, onSelectCategory, onRetryCategories, Modifier.fillMaxSize())
                        PostEditorPanel.Attachment -> PostAttachmentPanel(state.attachments, state.isUploading, false, onPickImage, onInsertAttachment, Modifier.fillMaxSize())
                        PostEditorPanel.None -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicBottomBarIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = if (enabled) Color.White else Color.White.copy(alpha = 0.4f),
            modifier = Modifier.size(24.dp),
        )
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
private fun rememberEditorPalette(miuix: Boolean, isDark: Boolean): PostEditorPalette = if (miuix) {
    val s = MiuixTheme.colorScheme
    remember(s, isDark) {
        PostEditorPalette(
            background = s.surface, fieldBackground = s.surfaceContainer, panelBackground = s.surfaceContainer,
            toolbarBackground = s.surfaceContainer, chipBackground = s.secondaryContainer.copy(alpha = 0.72f),
            chipSelectedBackground = s.primary.copy(alpha = if (isDark) 0.24f else 0.14f),
            chipTextColor = s.onSurfaceVariantSummary, chipSelectedTextColor = s.primary,
            textColor = s.onSurface, secondaryTextColor = s.onSurfaceVariantSummary,
            placeholderColor = s.onSurfaceVariantSummary.copy(alpha = 0.7f),
            accentColor = s.primary, onAccentColor = s.onPrimary,
            dividerColor = s.onSurfaceVariantSummary.copy(alpha = if (isDark) 0.22f else 0.15f),
            tagColor = s.primary.copy(alpha = if (isDark) 0.85f else 0.78f), quoteColor = s.onSurfaceVariantSummary,
        )
    }
} else {
    val s = MaterialTheme.colorScheme
    remember(s, isDark) {
        PostEditorPalette(
            background = s.background, fieldBackground = s.surfaceContainerLow, panelBackground = s.surfaceContainerLow,
            toolbarBackground = s.surface, chipBackground = s.surfaceContainerHigh, chipSelectedBackground = s.primaryContainer,
            chipTextColor = s.onSurfaceVariant, chipSelectedTextColor = s.onPrimaryContainer,
            textColor = s.onSurface, secondaryTextColor = s.onSurfaceVariant,
            placeholderColor = s.onSurfaceVariant.copy(alpha = 0.68f),
            accentColor = s.primary, onAccentColor = s.onPrimary, dividerColor = s.outlineVariant.copy(alpha = 0.75f),
            tagColor = s.primary.copy(alpha = if (isDark) 0.88f else 0.8f), quoteColor = s.onSurfaceVariant,
        )
    }
}

@Composable
private fun TopBarAccountPill(label: String, isMiuixStyle: Boolean, palette: PostEditorPalette, onClick: () -> Unit) {
    Row(
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(palette.chipBackground).clickable(onClick = onClick)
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
        Text(label, color = palette.textColor, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 96.dp))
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
    onTogglePreview: () -> Unit,
    onTogglePanel: (PostEditorPanel) -> Unit,
    onClosePanel: () -> Unit,
    onPickImage: () -> Unit,
    onInsertAttachment: (PostAttachmentItem) -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val bodyScrollState = rememberScrollState()
    val bodyFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        bodyFocusRequester.requestFocus()
        keyboardController?.show()
    }
    val visualTransformation = remember(palette.tagColor, palette.quoteColor, isDark) {
        BbCodeVisualTransformation(palette.tagColor, palette.quoteColor, isDark)
    }

    Column(Modifier.fillMaxSize().background(palette.background).padding(top = topPadding).imePadding().navigationBarsPadding()) {
        if (state.isPreparing || state.isUploading) {
            EditorStatusBanner(if (state.isUploading) "正在上传图片..." else "正在准备发帖环境...", state.isMiuixStyle, palette)
        }
        if (state.showTitleField && !state.showPreview) {
            TitleInputRow(state.title, state.isMiuixStyle, palette, onTitleChange, onClosePanel)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (state.showPreview) {
                PostLivePreviewPane(state.body.text, state.title, state.isMiuixStyle, isDark, Modifier.fillMaxSize())
            } else {
                Column(Modifier.fillMaxSize()) {
                    PostQuoteContextBanner(state.body.text, state.isMiuixStyle, Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    BasicTextField(
                        value = state.body,
                        onValueChange = onBodyChange,
                        textStyle = TextStyle(color = palette.textColor, fontSize = 15.sp, lineHeight = 23.sp),
                        cursorBrush = SolidColor(palette.accentColor),
                        visualTransformation = visualTransformation,
                        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(bodyScrollState)
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .focusRequester(bodyFocusRequester)
                            .onFocusChanged { if (it.isFocused) onClosePanel() },
                        decorationBox = { inner ->
                            Box(Modifier.fillMaxWidth()) {
                                if (state.body.text.isEmpty()) Text("请输入正文内容...", color = palette.placeholderColor, fontSize = 15.sp, lineHeight = 23.sp)
                                inner()
                            }
                        },
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = palette.dividerColor)
        Row(
            modifier = Modifier.fillMaxWidth().background(palette.toolbarBackground).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OptionToggleChip("匿名", state.isAnonymous, palette) { onToggleAnonymous(!state.isAnonymous) }
            Spacer(Modifier.weight(1f))
            OptionToggleChip(if (state.showPreview) "返回编辑" else "预览", state.showPreview, palette) {
                if (!state.showPreview) {
                    keyboardController?.hide()
                    focusManager.clearFocus()
                    if (state.activePanel != PostEditorPanel.None) onClosePanel()
                }
                onTogglePreview()
            }
        }
        EditorBottomToolbar(state.activePanel, state.showTitleField, state.attachments.size, state.isMiuixStyle, palette, { panel ->
            if (state.activePanel != panel) { keyboardController?.hide() }
            onTogglePanel(panel)
        }, onClosePanel)
        if (state.activePanel != PostEditorPanel.None) {
            HorizontalDivider(thickness = 0.5.dp, color = palette.dividerColor)
            Box(Modifier.fillMaxWidth().height(260.dp).background(palette.panelBackground)) {
                when (state.activePanel) {
                    PostEditorPanel.Emoticon -> PostEmoticonPanel(state.isMiuixStyle, onInsertSnippet, Modifier.fillMaxSize())
                    PostEditorPanel.Format -> PostFormatPanel(state.isMiuixStyle, onTransformBody, onInsertSnippet, Modifier.fillMaxSize())
                    PostEditorPanel.Category -> PostCategoryPanel(state.categories, state.isLoadingCategories, state.isMiuixStyle, onSelectCategory, onRetryCategories, Modifier.fillMaxSize())
                    PostEditorPanel.Attachment -> PostAttachmentPanel(state.attachments, state.isUploading, state.isMiuixStyle, onPickImage, onInsertAttachment, Modifier.fillMaxSize())
                    PostEditorPanel.None -> Unit
                }
            }
        }
    }
}

@Composable
private fun EditorStatusBanner(text: String, isMiuixStyle: Boolean, palette: PostEditorPalette) {
    Row(
        modifier = Modifier.fillMaxWidth().background(palette.chipBackground).padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isMiuixStyle) InfiniteProgressIndicator(color = palette.accentColor, size = 14.dp)
        else CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.8.dp, color = palette.accentColor)
        Text(text, color = palette.secondaryTextColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TitleInputRow(title: String, isMiuixStyle: Boolean, palette: PostEditorPalette, onTitleChange: (String) -> Unit, onFocused: () -> Unit) {
    val shape = RoundedCornerShape(if (isMiuixStyle) 12.dp else 8.dp)
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(shape)
                .background(palette.fieldBackground).border(0.5.dp, palette.dividerColor, shape)
                .padding(horizontal = 12.dp, vertical = 11.dp),
        ) {
            BasicTextField(
                value = title,
                onValueChange = onTitleChange,
                singleLine = true,
                textStyle = TextStyle(color = palette.textColor, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(palette.accentColor),
                modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocused() },
                decorationBox = { inner ->
                    Box(Modifier.fillMaxWidth()) {
                        if (title.isEmpty()) Text("请输入标题", color = palette.placeholderColor, fontSize = 16.sp)
                        inner()
                    }
                },
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = palette.dividerColor)
    }
}

@Composable
private fun OptionToggleChip(label: String, selected: Boolean, palette: PostEditorPalette, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val fg = if (selected) palette.chipSelectedTextColor else palette.chipTextColor
    Row(
        modifier = Modifier.clip(shape)
            .background(if (selected) palette.chipSelectedBackground else palette.chipBackground)
            .border(0.75.dp, if (selected) palette.accentColor.copy(alpha = 0.5f) else Color.Transparent, shape)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
        Text(label, color = fg, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

private data class ToolbarActionSpec(val panel: PostEditorPanel, val label: String, @DrawableRes val iconRes: Int, val badgeCount: Int = 0)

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
    val actions = buildList {
        add(ToolbarActionSpec(PostEditorPanel.Emoticon, "表情", R.drawable.ic_miuix_emoticon))
        add(ToolbarActionSpec(PostEditorPanel.Format, "格式", R.drawable.ic_miuix_text_format))
        add(ToolbarActionSpec(PostEditorPanel.Attachment, "附件", R.drawable.ic_miuix_image, attachmentCount))
        if (showCategoryAction) add(ToolbarActionSpec(PostEditorPanel.Category, "分类", R.drawable.ic_miuix_list))
    }
    Row(
        modifier = Modifier.fillMaxWidth().background(palette.toolbarBackground).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        actions.forEach { spec ->
            val selected = activePanel == spec.panel
            val tint = if (selected) palette.chipSelectedTextColor else palette.textColor
            Row(
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    .background(if (selected) palette.chipSelectedBackground else Color.Transparent)
                    .clickable { onTogglePanel(spec.panel) }.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(painterResource(spec.iconRes), spec.label, tint = tint, modifier = Modifier.size(18.dp))
                Text(spec.label, color = tint, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                if (spec.badgeCount > 0) {
                    Box(Modifier.clip(CircleShape).background(palette.accentColor).padding(horizontal = 5.dp, vertical = 1.dp), contentAlignment = Alignment.Center) {
                        Text(spec.badgeCount.toString(), color = palette.onAccentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (activePanel != PostEditorPanel.None) {
            Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClosePanel), contentAlignment = Alignment.Center) {
                Icon(if (isMiuixStyle) MiuixIcons.Close else Icons.Rounded.Close, "收起面板", tint = palette.secondaryTextColor, modifier = Modifier.size(18.dp))
            }
        }
    }
}
