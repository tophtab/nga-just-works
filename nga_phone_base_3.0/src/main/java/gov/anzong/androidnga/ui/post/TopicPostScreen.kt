package gov.anzong.androidnga.ui.post

import android.content.Context
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.annotation.DrawableRes
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicFab
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.ClassicSystemBarsEffect
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBar
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBarTitle
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveMotion
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import com.justwen.androidnga.ui.compose.miuix.MiuixControlIconButton
import com.justwen.androidnga.ui.compose.miuix.MiuixControlFab
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import com.justwen.androidnga.ui.compose.miuix.miuixActionPill
import com.justwen.androidnga.ui.compose.miuix.miuixFabIconColor
import gov.anzong.androidnga.R
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiuixText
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
    onTogglePanel: (PostEditorPanel) -> Unit,
    onClosePanel: () -> Unit,
    onSetWysiwyg: (Boolean) -> Unit,
    onOpenAccountPicker: () -> Unit = {},
    onSelectAccount: (Int) -> Unit,
    onPickImage: () -> Unit,
    onInsertAttachment: (PostAttachmentItem) -> Unit,
    accountAction: @Composable () -> Unit = {},
) {
    val screenTitle = remember(state.action) { resolvePostScreenTitle(state.action) }
    val currentAccount = state.accounts.getOrNull(state.selectedAccountIndex) ?: state.accounts.firstOrNull()
    val localPreviews = remember(state.attachments) {
        buildMap {
            state.attachments.forEach { item ->
                val uri = item.localUri?.takeIf { it.isNotBlank() } ?: return@forEach
                put(item.url, uri)
                put(item.url.removePrefix("./"), uri)
            }
        }
    }

    if (state.isMiuixStyle) {
        NgaMiuixTheme {
            MiuixTopicPostScreen(
                screenTitle = screenTitle,
                state = state,
                localPreviews = localPreviews,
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
                onSetWysiwyg = onSetWysiwyg,
                accountAction = accountAction,
                onPickImage = onPickImage,
                onInsertAttachment = onInsertAttachment,
            )
        }
    } else {
        ClassicTheme {
            ClassicTopicPostScreen(
                screenTitle = screenTitle,
                state = state,
                currentAccount = currentAccount,
                localPreviews = localPreviews,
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
                onSetWysiwyg = onSetWysiwyg,
                onOpenAccountPicker = onOpenAccountPicker,
                onSelectAccount = onSelectAccount,
                onPickImage = onPickImage,
                onInsertAttachment = onInsertAttachment,
            )
        }
    }
}

private val MIN_MEASURED_KEYBOARD_HEIGHT = 150.dp
private var cachedKeyboardHeightDp: Dp = 260.dp

private class EditorBottomMetrics(
    val panelHeight: Dp,
    val spacerHeight: Dp,
    val toolbarBottomPadding: Dp,
    val holdForIme: () -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun rememberEditorBottomMetrics(
    activePanel: PostEditorPanel,
    availableHeight: Dp,
    isMiuix: Boolean,
): EditorBottomMetrics {
    val density = LocalDensity.current
    val navBottomPx = WindowInsets.navigationBars.getBottom(density)
    val liveImeBottomPx = WindowInsets.ime.getBottom(density)
    val targetImeBottomPx = WindowInsets.imeAnimationTarget.getBottom(density)
    val liveImeExtraDp = with(density) { (liveImeBottomPx - navBottomPx).coerceAtLeast(0).toDp() }
    val targetImeExtraDp = with(density) { (targetImeBottomPx - navBottomPx).coerceAtLeast(0).toDp() }
    var lastKeyboardHeight by remember { mutableStateOf(cachedKeyboardHeightDp) }
    val recordedKeyboardHeight = resolveRecordedKeyboardHeight(
        currentKeyboardHeight = lastKeyboardHeight,
        targetImeExtra = targetImeExtraDp,
        activePanel = activePanel,
    )
    if (recordedKeyboardHeight != lastKeyboardHeight) {
        lastKeyboardHeight = recordedKeyboardHeight
        cachedKeyboardHeightDp = recordedKeyboardHeight
    }
    var holdingHeight by remember { mutableStateOf(0.dp) }
    if (shouldReleaseImeHold(holdingHeight, liveImeExtraDp, targetImeExtraDp)) {
        holdingHeight = 0.dp
    }
    if (holdingHeight > 0.dp) {
        // Time out a missing or stalled keyboard, not a Miuix handoff still making progress.
        LaunchedEffect(holdingHeight, if (isMiuix) liveImeExtraDp else 0.dp) {
            delay(320L)
            holdingHeight = 0.dp
        }
    }
    val targetPanelHeight = resolvePanelHeight(availableHeight, lastKeyboardHeight)
    val spacerHeight = if (isMiuix && targetImeExtraDp > 0.dp && targetImeExtraDp < holdingHeight) {
        // A shorter keyboard will never reach the old panel height. Give back the difference
        // with the live IME frames instead of dropping it all when the hold is released.
        lerp(holdingHeight, targetImeExtraDp, liveImeExtraDp / targetImeExtraDp)
    } else {
        maxOf(liveImeExtraDp, holdingHeight)
    }
    val toolbarBottomPadding = when {
        // Navigation, the live IME and panels already reserve their own space below the row.
        isMiuix -> 8.dp
        activePanel != PostEditorPanel.None -> 0.dp
        else -> (8.dp - spacerHeight).coerceAtLeast(0.dp)
    }
    return EditorBottomMetrics(
        panelHeight = maxOf(targetPanelHeight, liveImeExtraDp),
        spacerHeight = spacerHeight,
        toolbarBottomPadding = toolbarBottomPadding,
        holdForIme = {
            if (activePanel != PostEditorPanel.None) {
                holdingHeight = targetPanelHeight
            }
        },
    )
}

internal fun resolveRecordedKeyboardHeight(
    currentKeyboardHeight: Dp,
    targetImeExtra: Dp,
    activePanel: PostEditorPanel,
): Dp = if (activePanel == PostEditorPanel.None && targetImeExtra >= MIN_MEASURED_KEYBOARD_HEIGHT) {
    targetImeExtra
} else {
    currentKeyboardHeight
}

internal fun shouldReleaseImeHold(
    holdingHeight: Dp,
    liveImeExtra: Dp,
    targetImeExtra: Dp,
): Boolean = holdingHeight > 0.dp && (
    liveImeExtra >= holdingHeight ||
        (targetImeExtra > 0.dp && liveImeExtra >= targetImeExtra)
    )

internal fun resolvePanelHeight(availableHeight: Dp, keyboardHeight: Dp): Dp {
    val maxPanelHeight = (availableHeight - 160.dp).coerceAtLeast(180.dp)
    return keyboardHeight.coerceIn(180.dp, maxPanelHeight)
}

internal enum class InitialFocusTarget {
    Title,
    Body,
}

internal fun resolveInitialFocusTarget(
    action: String,
    showTitleField: Boolean,
): InitialFocusTarget =
    if (action == TopicPostViewModel.ACTION_NEW && showTitleField) {
        InitialFocusTarget.Title
    } else {
        InitialFocusTarget.Body
    }

private const val IME_RETRY_MAX_ATTEMPTS = 6
private const val IME_RETRY_INTERVAL_MS = 60L

private fun isImeVisible(view: View): Boolean =
    ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true

@Suppress("DEPRECATION")
private fun requestImeShow(view: View) {
    val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    ViewCompat.getWindowInsetsController(view)?.show(WindowInsetsCompat.Type.ime())
}

@Composable
private fun PostEditorAutoFocusEffect(
    action: String,
    showTitleField: Boolean,
    activePanel: PostEditorPanel,
    titleFocusRequester: FocusRequester,
    isTitleFocused: () -> Boolean,
    editTextRef: InlineMediaEditText?,
) {
    val windowInfo = LocalWindowInfo.current
    val hostView = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val latestActivePanel by rememberUpdatedState(activePanel)
    val latestIsTitleFocused by rememberUpdatedState(isTitleFocused)
    val latestEditTextRef by rememberUpdatedState(editTextRef)
    var hasAutoFocused by rememberSaveable { mutableStateOf(false) }

    val focusTarget = resolveInitialFocusTarget(action, showTitleField)
    val readyTarget: Any? = if (focusTarget == InitialFocusTarget.Body) editTextRef else Unit
    val windowFocused = windowInfo.isWindowFocused

    LaunchedEffect(focusTarget, readyTarget, windowFocused) {
        if (hasAutoFocused || !windowFocused || latestActivePanel != PostEditorPanel.None) {
            return@LaunchedEffect
        }
        val bodyTarget = if (focusTarget == InitialFocusTarget.Body) {
            readyTarget as? InlineMediaEditText ?: return@LaunchedEffect
        } else {
            null
        }
        withFrameNanos { }
        if (hasAutoFocused || !windowInfo.isWindowFocused || latestActivePanel != PostEditorPanel.None) {
            return@LaunchedEffect
        }
        if (bodyTarget != null && !bodyTarget.isAttachedToWindow) {
            withFrameNanos { }
            if (!bodyTarget.isAttachedToWindow || !windowInfo.isWindowFocused || latestActivePanel != PostEditorPanel.None) {
                return@LaunchedEffect
            }
        }
        hasAutoFocused = true
        when (focusTarget) {
            InitialFocusTarget.Title -> {
                titleFocusRequester.requestFocus()
                keyboardController?.show()
                withFrameNanos { }
                repeat(IME_RETRY_MAX_ATTEMPTS) { attempt ->
                    if (!windowInfo.isWindowFocused ||
                        latestActivePanel != PostEditorPanel.None ||
                        latestEditTextRef?.hasFocus() == true ||
                        isImeVisible(hostView)
                    ) {
                        return@LaunchedEffect
                    }
                    if (!latestIsTitleFocused()) {
                        titleFocusRequester.requestFocus()
                    }
                    keyboardController?.show()
                    requestImeShow(hostView)
                    if (attempt < IME_RETRY_MAX_ATTEMPTS - 1) {
                        delay(IME_RETRY_INTERVAL_MS)
                    }
                }
            }

            InitialFocusTarget.Body -> {
                val target = bodyTarget ?: return@LaunchedEffect
                target.setSuppressImeOnFocus(false)
                target.requestFocus()
                withFrameNanos { }
                repeat(IME_RETRY_MAX_ATTEMPTS) { attempt ->
                    if (!target.isAttachedToWindow ||
                        !windowInfo.isWindowFocused ||
                        latestActivePanel != PostEditorPanel.None ||
                        latestIsTitleFocused() ||
                        isImeVisible(target)
                    ) {
                        return@LaunchedEffect
                    }
                    if (!target.hasFocus()) {
                        target.requestFocus()
                    }
                    requestImeShow(target)
                    if (attempt < IME_RETRY_MAX_ATTEMPTS - 1) {
                        delay(IME_RETRY_INTERVAL_MS)
                    }
                }
            }
        }
    }
}

private fun showEditorIme(target: InlineMediaEditText?) {
    target ?: return
    target.setSuppressImeOnFocus(false)
    target.post {
        if (!target.isAttachedToWindow) return@post
        target.setSuppressImeOnFocus(false)
        target.requestFocus()
        requestImeShow(target)
        target.post {
            if (target.isAttachedToWindow && target.hasWindowFocus() && !isImeVisible(target)) {
                if (!target.hasFocus()) target.requestFocus()
                requestImeShow(target)
            }
        }
    }
}

private fun hideEditorIme(target: InlineMediaEditText?) {
    target ?: return
    val imm = target.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    imm?.hideSoftInputFromWindow(target.windowToken, 0)
}

@Composable
private fun MiuixTopicPostScreen(
    screenTitle: String,
    state: TopicPostUiState,
    localPreviews: Map<String, String>,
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
    onSetWysiwyg: (Boolean) -> Unit,
    accountAction: @Composable () -> Unit,
    onPickImage: () -> Unit,
    onInsertAttachment: (PostAttachmentItem) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val keyboardController = LocalSoftwareKeyboardController.current
    val titleFocusRequester = remember { FocusRequester() }
    var editTextRef by remember { mutableStateOf<InlineMediaEditText?>(null) }
    var titleFocused by remember { mutableStateOf(false) }
    val bodyHint = stringResource(R.string.miuix_post_editor_body_hint)
    val titleHint = stringResource(R.string.miuix_post_editor_title_hint)

    PostEditorAutoFocusEffect(
        action = state.action,
        showTitleField = state.showTitleField,
        activePanel = state.activePanel,
        titleFocusRequester = titleFocusRequester,
        isTitleFocused = { titleFocused },
        editTextRef = editTextRef,
    )

    MiuixPage(
        title = screenTitle,
        largeTitle = false,
        navIcon = MiuixNavIcon.Back,
        onNavigationClick = onBack,
        captureContentForBlur = false,
        actions = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                accountAction()
                MiuixPostEditorModeButton(state.isWysiwyg) { onSetWysiwyg(!state.isWysiwyg) }
                if (!state.isFloatingSendButton) {
                    if (state.isSending) {
                        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                            InfiniteProgressIndicator(
                                color = scheme.primary,
                                size = 20.dp,
                                modifier = Modifier.semantics { contentDescription = "正在发送" },
                            )
                        }
                    } else {
                        MiuixControlIconButton(onClick = onSubmit, minWidth = 44.dp, minHeight = 44.dp) {
                            MiuixIcon(NgaSymbolIcons.Send, "发送", tint = scheme.onBackground)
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
            val closePanelForIme: () -> Unit = {
                bottomMetrics.holdForIme()
                onClosePanel()
            }
            val insertSnippetInPlace: (String) -> Unit = { snippet ->
                val editor = editTextRef
                if (editor != null) editor.insertTextAtSelection(snippet) else onInsertSnippet(snippet)
            }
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
                        BasicTextField(
                            value = state.title,
                            onValueChange = onTitleChange,
                            singleLine = true,
                            textStyle = TextStyle(color = scheme.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                            cursorBrush = SolidColor(scheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(titleFocusRequester)
                                .onFocusChanged {
                                    titleFocused = it.isFocused
                                    if (it.isFocused) closePanelForIme()
                                },
                            decorationBox = { inner ->
                                Box(Modifier.fillMaxWidth()) {
                                    if (state.title.isEmpty()) {
                                        Text(titleHint, color = scheme.onSurfaceVariantSummary, fontSize = 16.sp)
                                    }
                                    inner()
                                }
                            },
                        )
                    }
                }

                val latestOnBodyChange by rememberUpdatedState(onBodyChange)
                val latestOnClosePanel by rememberUpdatedState(closePanelForIme)
                val textArgb = scheme.onSurface.toArgb()
                val hintArgb = scheme.onSurfaceVariantSummary.toArgb()
                val accentArgb = scheme.primary.toArgb()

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
                        AndroidView(
                            factory = { ctx ->
                                InlineMediaEditText(ctx, miuixQuoteCards = true).apply {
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
                                editText.applyColors(textArgb, hintArgb, accentArgb, isDark = isDark)
                                editText.setSuppressImeOnFocus(state.activePanel != PostEditorPanel.None)
                                editText.updateLocalPreviews(localPreviews)
                                editText.syncState(state.body, state.isWysiwyg, bodyHint)
                            },
                            onRelease = { editText ->
                                if (editTextRef === editText) editTextRef = null
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (state.isFloatingSendButton) {
                        MiuixPostSendFab(
                            isSending = state.isSending,
                            onClick = onSubmit,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 24.dp, bottom = 20.dp),
                        )
                    }
                }

                if (state.attachments.isNotEmpty()) {
                    MiuixAttachmentStrip(
                        attachments = state.attachments,
                        onInsertAttachment = onInsertAttachment,
                    )
                }

                // 5-equal-column icon-only bottom toolbar: 分类, 格式, 匿名, 附件 (direct picker), 表情
                val toggleOrRestoreIme: (PostEditorPanel) -> Unit = { panel ->
                    if (state.activePanel == panel) {
                        closePanelForIme()
                        showEditorIme(editTextRef)
                    } else {
                        editTextRef?.captureSelection()
                        keyboardController?.hide()
                        hideEditorIme(editTextRef)
                        onTogglePanel(panel)
                    }
                }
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
                        onClick = { toggleOrRestoreIme(PostEditorPanel.Category) },
                    )
                    MiuixToolbarIconButton(
                        iconRes = R.drawable.ic_miuix_text_format,
                        contentDescription = stringResource(R.string.editor_format_text),
                        selected = state.activePanel == PostEditorPanel.Format,
                        modifier = Modifier.weight(1f),
                        onClick = { toggleOrRestoreIme(PostEditorPanel.Format) },
                    )
                    MiuixToolbarIconButton(
                        iconRes = if (state.isAnonymous) R.drawable.ic_anonymous_filled else R.drawable.ic_anonymous_outline,
                        contentDescription = stringResource(R.string.anony),
                        selected = state.isAnonymous,
                        isToggle = true,
                        modifier = Modifier.weight(1f),
                        onClick = { onToggleAnonymous(!state.isAnonymous) },
                    )
                    MiuixToolbarIconButton(
                        iconRes = R.drawable.ic_miuix_image,
                        contentDescription = stringResource(R.string.miuix_post_editor_image),
                        selected = false,
                        badgeCount = state.attachments.size,
                        modifier = Modifier.weight(1f),
                        onClick = { if (!state.isUploading) onPickImage() },
                    )
                    MiuixToolbarIconButton(
                        iconRes = R.drawable.ic_miuix_emoticon,
                        contentDescription = stringResource(R.string.miuix_post_editor_emoticon),
                        selected = state.activePanel == PostEditorPanel.Emoticon,
                        modifier = Modifier.weight(1f),
                        onClick = { toggleOrRestoreIme(PostEditorPanel.Emoticon) },
                    )
                }

                if (state.activePanel != PostEditorPanel.None) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(bottomMetrics.panelHeight)
                            .background(scheme.surface),
                    ) {
                        when (state.activePanel) {
                            PostEditorPanel.Emoticon -> PostEmoticonPanel(true, insertSnippetInPlace, Modifier.fillMaxSize())
                            PostEditorPanel.Format -> PostFormatPanel(
                                isMiuixStyle = true,
                                onTransform = onTransformBody,
                                modifier = Modifier.fillMaxSize(),
                                onFormatTags = { open, close ->
                                    editTextRef?.applyFormatInPlace(open, close) == true
                                },
                            )
                            PostEditorPanel.Category -> PostCategoryPanel(
                                state.categories, state.isLoadingCategories, true, onSelectCategory, onRetryCategories, Modifier.fillMaxSize(),
                            )
                            PostEditorPanel.Attachment -> PostAttachmentPanel(
                                state.attachments, state.isUploading, true, onPickImage, onInsertAttachment, Modifier.fillMaxSize(),
                            )
                            PostEditorPanel.None -> Unit
                        }
                    }
                } else if (bottomMetrics.spacerHeight > 0.dp) {
                    Spacer(Modifier.height(bottomMetrics.spacerHeight))
                }
            }
        }
    }

}

@Composable
private fun MiuixPostSendFab(
    isSending: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MiuixControlFab(
        onClick = { if (!isSending) onClick() },
        modifier = modifier,
    ) {
        if (isSending) {
            InfiniteProgressIndicator(
                color = miuixFabIconColor,
                size = 22.dp,
                modifier = Modifier.semantics { contentDescription = "正在发送" },
            )
        } else {
            MiuixIcon(
                imageVector = NgaSymbolIcons.Send,
                contentDescription = "发送",
                tint = miuixFabIconColor,
            )
        }
    }
}

@Composable
private fun MiuixPostEditorModeButton(isWysiwyg: Boolean, onClick: () -> Unit) {
    val targetLabel = stringResource(if (isWysiwyg) R.string.editor_source else R.string.editor_visual)
    val description = stringResource(if (isWysiwyg) R.string.editor_switch_source else R.string.editor_switch_visual)
    MiuixControlIconButton(
        onClick = onClick,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description },
        minWidth = 48.dp,
        minHeight = 44.dp,
    ) {
        MiuixText(targetLabel, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onBackground)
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
private fun MiuixToolbarIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    isToggle: Boolean = false,
    badgeCount: Int = 0,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    // Keep the whole slot clickable. Only the compact inner pill paints the Miuix press.
    val source = remember { MutableInteractionSource() }
    val clickModifier = if (isToggle) {
        Modifier.toggleable(value = selected, interactionSource = source, indication = null,
            role = Role.Switch, onValueChange = { onClick() })
    } else {
        Modifier.clickable(interactionSource = source, indication = null, onClick = onClick)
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
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = if (selected) scheme.primary else scheme.onSurfaceVariantSummary,
                modifier = Modifier.size(22.dp),
            )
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

@Composable
private fun ClassicTopicPostScreen(
    screenTitle: String,
    state: TopicPostUiState,
    currentAccount: PostAccountItem?,
    localPreviews: Map<String, String>,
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
    onSetWysiwyg: (Boolean) -> Unit,
    onOpenAccountPicker: () -> Unit,
    onSelectAccount: (Int) -> Unit,
    onPickImage: () -> Unit,
    onInsertAttachment: (PostAttachmentItem) -> Unit,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val bottomBarBg = if (expressive) MaterialTheme.colorScheme.surfaceContainerHigh else colors.primary
    val keyboardController = LocalSoftwareKeyboardController.current
    val titleFocusRequester = remember { FocusRequester() }
    var accountMenuExpanded by remember { mutableStateOf(false) }
    var editTextRef by remember { mutableStateOf<InlineMediaEditText?>(null) }
    var titleFocused by remember { mutableStateOf(false) }

    val hideClassicKeyboard: () -> Unit = {
        keyboardController?.hide()
        hideEditorIme(editTextRef)
    }

    PostEditorAutoFocusEffect(
        action = state.action,
        showTitleField = true,
        activePanel = state.activePanel,
        titleFocusRequester = titleFocusRequester,
        isTitleFocused = { titleFocused },
        editTextRef = editTextRef,
    )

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
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", tint = colors.toolbarText)
                    }
                },
                actions = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        ClassicPostEditorModeButton(state.isWysiwyg) { onSetWysiwyg(!state.isWysiwyg) }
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
                                IconButton(onClick = onSubmit) {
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
            val extendBottomBarToNavBar =
                state.activePanel == PostEditorPanel.None && bottomMetrics.spacerHeight == 0.dp
            ClassicSystemBarsEffect(
                navigationBarColor = if (extendBottomBarToNavBar) bottomBarBg else colors.windowBackground,
            )
            val closePanelForIme: () -> Unit = {
                bottomMetrics.holdForIme()
                onClosePanel()
            }
            val insertSnippetInPlace: (String) -> Unit = { snippet ->
                val editor = editTextRef
                if (editor != null) editor.insertTextAtSelection(snippet) else onInsertSnippet(snippet)
            }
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
                        targetValue = if (titleFocused) scheme.primary else scheme.outlineVariant.copy(alpha = 0.55f),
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
                            .border(if (titleFocused) 1.5.dp else 1.dp, titleBorderColor, ExpressiveShapes.field)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            value = state.title,
                            onValueChange = onTitleChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.titleMedium.copy(color = colors.editorText),
                            cursorBrush = SolidColor(scheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(titleFocusRequester)
                                .onFocusChanged {
                                    titleFocused = it.isFocused
                                    if (it.isFocused) closePanelForIme()
                                },
                            decorationBox = { inner ->
                                Box(Modifier.fillMaxWidth()) {
                                    if (state.title.isEmpty()) {
                                        Text(
                                            text = titleHint,
                                            color = colors.editorHint,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ClassicDimens.spaceSM, vertical = ClassicDimens.spaceXS),
                    ) {
                        BasicTextField(
                            value = state.title,
                            onValueChange = onTitleChange,
                            singleLine = true,
                            textStyle = TextStyle(color = colors.editorText, fontSize = 18.sp),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = ClassicDimens.spaceXS,
                                    end = ClassicDimens.spaceXS,
                                    top = 10.dp,
                                    bottom = ClassicDimens.spaceXS,
                                )
                                .focusRequester(titleFocusRequester)
                                .onFocusChanged {
                                    titleFocused = it.isFocused
                                    if (it.isFocused) closePanelForIme()
                                },
                            decorationBox = { inner ->
                                Box(Modifier.fillMaxWidth()) {
                                    if (state.title.isEmpty()) {
                                        Text(
                                            text = titleHint,
                                            color = colors.editorHint,
                                            fontSize = 18.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                        ClassicDivider(
                            horizontalInset = ClassicDimens.spaceXS,
                            thickness = if (titleFocused) 2.dp else ClassicDimens.dividerThickness,
                            color = if (titleFocused) colors.accent else colors.textSecondary,
                        )
                    }
                }

                val latestOnBodyChange by rememberUpdatedState(onBodyChange)
                val latestOnClosePanel by rememberUpdatedState(closePanelForIme)
                val editorTextArgb = colors.editorText.toArgb()
                val editorHintArgb = colors.editorHint.toArgb()
                val accentArgb = colors.accent.toArgb()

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
                        AndroidView(
                            factory = { ctx ->
                                InlineMediaEditText(ctx, miuixQuoteCards = false).apply {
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
                                editText.applyColors(editorTextArgb, editorHintArgb, accentArgb, isDark = colors.isDark)
                                editText.setSuppressImeOnFocus(state.activePanel != PostEditorPanel.None)
                                editText.updateLocalPreviews(localPreviews)
                                editText.syncState(state.body, state.isWysiwyg, bodyHint)
                            },
                            onRelease = { editText ->
                                if (editTextRef === editText) editTextRef = null
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (state.isFloatingSendButton) {
                        ClassicPostSendFab(
                            isSending = state.isSending,
                            expressive = expressive,
                            onClick = onSubmit,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(
                                    end = if (expressive) 24.dp else 16.dp,
                                    bottom = if (expressive) 22.dp else 16.dp,
                                ),
                        )
                    }
                }

                val toggleOrRestoreIme: (PostEditorPanel) -> Unit = { panel ->
                    if (state.activePanel == panel) {
                        closePanelForIme()
                        showEditorIme(editTextRef)
                    } else {
                        editTextRef?.captureSelection()
                        hideClassicKeyboard()
                        onTogglePanel(panel)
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
                        onClick = { toggleOrRestoreIme(PostEditorPanel.Category) },
                    )
                    ClassicBottomBarIconButton(
                        iconRes = R.drawable.btn_ic_text_fields,
                        contentDescription = "文字格式",
                        selected = state.activePanel == PostEditorPanel.Format,
                        expressive = expressive,
                        modifier = Modifier.weight(1f),
                        onClick = { toggleOrRestoreIme(PostEditorPanel.Format) },
                    )
                    ClassicBottomBarIconButton(
                        iconRes = if (state.isAnonymous) R.drawable.ic_anonymous_filled else R.drawable.ic_anonymous_outline,
                        contentDescription = stringResource(R.string.anony),
                        selected = state.isAnonymous,
                        expressive = expressive,
                        isToggle = true,
                        modifier = Modifier.weight(1f),
                        onClick = { onToggleAnonymous(!state.isAnonymous) },
                    )
                    ClassicBottomBarIconButton(
                        iconRes = R.drawable.ic_image_24dp,
                        contentDescription = "附件",
                        selected = false,
                        expressive = expressive,
                        enabled = !state.isUploading,
                        badgeCount = state.attachments.size,
                        modifier = Modifier.weight(1f),
                        onClick = onPickImage,
                    )
                    ClassicBottomBarIconButton(
                        iconRes = R.drawable.btn_ic_insert_emoticon,
                        contentDescription = "表情",
                        selected = state.activePanel == PostEditorPanel.Emoticon,
                        expressive = expressive,
                        modifier = Modifier.weight(1f),
                        onClick = { toggleOrRestoreIme(PostEditorPanel.Emoticon) },
                    )
                }

                if (state.activePanel != PostEditorPanel.None) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.windowBackground)
                            .windowInsetsPadding(bottomNavInsets)
                            .height(bottomMetrics.panelHeight),
                    ) {
                        when (state.activePanel) {
                            PostEditorPanel.Emoticon -> PostEmoticonPanel(false, insertSnippetInPlace, Modifier.fillMaxSize())
                            PostEditorPanel.Format -> PostFormatPanel(
                                isMiuixStyle = false,
                                onTransform = onTransformBody,
                                modifier = Modifier.fillMaxSize(),
                                onFormatTags = { open, close ->
                                    editTextRef?.applyFormatInPlace(open, close) == true
                                },
                            )
                            PostEditorPanel.Category -> PostCategoryPanel(
                                state.categories, state.isLoadingCategories, false, onSelectCategory, onRetryCategories, Modifier.fillMaxSize(),
                            )
                            PostEditorPanel.Attachment -> PostAttachmentPanel(
                                state.attachments, state.isUploading, false, onPickImage, onInsertAttachment, Modifier.fillMaxSize(),
                            )
                            PostEditorPanel.None -> Unit
                        }
                    }
                } else if (bottomMetrics.spacerHeight > 0.dp) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(bottomNavInsets)
                            .height(bottomMetrics.spacerHeight),
                    )
                }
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

internal fun resolvePostScreenTitle(action: String): String = when (action.lowercase()) {
    "new" -> "发帖"
    "reply", "quote" -> "回帖"
    "modify" -> "编辑帖子"
    else -> "发帖"
}
