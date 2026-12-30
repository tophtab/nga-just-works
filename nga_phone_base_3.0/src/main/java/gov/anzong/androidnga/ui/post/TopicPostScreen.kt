package gov.anzong.androidnga.ui.post

import android.content.Context
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import kotlinx.coroutines.delay

internal class TopicPostActions(
    val onBack: () -> Unit,
    val onSubmit: () -> Unit,
    val onTitleChange: (String) -> Unit,
    val onBodyChange: (TextFieldValue) -> Unit,
    val onTransformBody: ((TextFieldValue) -> TextFieldValue) -> Unit,
    val onInsertSnippet: (String) -> Unit,
    val onSelectCategory: (String) -> Unit,
    val onRetryCategories: () -> Unit,
    val onToggleAnonymous: (Boolean) -> Unit,
    val onTogglePanel: (PostEditorPanel) -> Unit,
    val onClosePanel: () -> Unit,
    val onSetWysiwyg: (Boolean) -> Unit,
    val onPickImage: () -> Unit,
    val onInsertAttachment: (PostAttachmentItem) -> Unit,
)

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
    val actions = TopicPostActions(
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
        onPickImage = onPickImage,
        onInsertAttachment = onInsertAttachment,
    )

    if (state.isMiuixStyle) {
        NgaMiuixTheme {
            MiuixTopicPostScreen(
                screenTitle = screenTitle,
                state = state,
                localPreviews = localPreviews,
                actions = actions,
                accountAction = accountAction,
            )
        }
    } else {
        ClassicTheme {
            ClassicTopicPostScreen(
                screenTitle = screenTitle,
                state = state,
                currentAccount = currentAccount,
                localPreviews = localPreviews,
                actions = actions,
                onOpenAccountPicker = onOpenAccountPicker,
                onSelectAccount = onSelectAccount,
            )
        }
    }
}

private val MIN_MEASURED_KEYBOARD_HEIGHT = 150.dp
private var cachedKeyboardHeightDp: Dp = 260.dp

internal class EditorBottomMetrics(
    val panelHeight: Dp,
    val spacerHeight: Dp,
    val toolbarBottomPadding: Dp,
    val holdForIme: () -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberEditorBottomMetrics(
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

internal class TopicPostEditorController(
    internal var activePanel: PostEditorPanel,
    internal var actions: TopicPostActions,
    internal var bottomMetrics: EditorBottomMetrics,
    internal var keyboardController: SoftwareKeyboardController?,
) {
    val titleFocusRequester = FocusRequester()
    var editTextRef by mutableStateOf<InlineMediaEditText?>(null)
    var titleFocused by mutableStateOf(false)

    fun attachEditText(editText: InlineMediaEditText) {
        editTextRef = editText
    }

    fun releaseEditText(editText: InlineMediaEditText) {
        if (editTextRef === editText) editTextRef = null
    }

    fun closePanelForIme() {
        bottomMetrics.holdForIme()
        actions.onClosePanel()
    }

    fun insertSnippetInPlace(snippet: String) {
        val editor = editTextRef
        if (editor != null) editor.insertTextAtSelection(snippet) else actions.onInsertSnippet(snippet)
    }

    fun applyFormatInPlace(open: String, close: String): Boolean =
        editTextRef?.applyFormatInPlace(open, close) == true

    fun toggleOrRestoreIme(panel: PostEditorPanel) {
        if (activePanel == panel) {
            closePanelForIme()
            showEditorIme(editTextRef)
        } else {
            editTextRef?.captureSelection()
            keyboardController?.hide()
            hideEditorIme(editTextRef)
            actions.onTogglePanel(panel)
        }
    }
}

@Composable
internal fun rememberTopicPostEditorController(
    state: TopicPostUiState,
    showTitleField: Boolean,
    actions: TopicPostActions,
    bottomMetrics: EditorBottomMetrics,
): TopicPostEditorController {
    val keyboardController = LocalSoftwareKeyboardController.current
    val controller = remember {
        TopicPostEditorController(
            activePanel = state.activePanel,
            actions = actions,
            bottomMetrics = bottomMetrics,
            keyboardController = keyboardController,
        )
    }
    controller.activePanel = state.activePanel
    controller.actions = actions
    controller.bottomMetrics = bottomMetrics
    controller.keyboardController = keyboardController

    PostEditorAutoFocusEffect(
        action = state.action,
        showTitleField = showTitleField,
        activePanel = state.activePanel,
        titleFocusRequester = controller.titleFocusRequester,
        isTitleFocused = { controller.titleFocused },
        editTextRef = controller.editTextRef,
    )
    return controller
}

@Composable
internal fun PostTitleField(
    value: String,
    hint: String,
    textStyle: TextStyle,
    placeholderStyle: TextStyle,
    placeholderColor: Color,
    cursorColor: Color,
    controller: TopicPostEditorController,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = textStyle,
        cursorBrush = SolidColor(cursorColor),
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(controller.titleFocusRequester)
            .onFocusChanged {
                controller.titleFocused = it.isFocused
                if (it.isFocused) controller.closePanelForIme()
            },
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth()) {
                if (value.isEmpty()) {
                    Text(
                        text = hint,
                        color = placeholderColor,
                        style = placeholderStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                inner()
            }
        },
    )
}

@Composable
internal fun InlineMediaEditorField(
    state: TopicPostUiState,
    miuixQuoteCards: Boolean,
    textColor: Color,
    hintColor: Color,
    accentColor: Color,
    isDark: Boolean,
    bodyHint: String,
    localPreviews: Map<String, String>,
    controller: TopicPostEditorController,
    onBodyChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnBodyChange by rememberUpdatedState(onBodyChange)
    val latestOnClosePanel by rememberUpdatedState(controller::closePanelForIme)
    val textArgb = textColor.toArgb()
    val hintArgb = hintColor.toArgb()
    val accentArgb = accentColor.toArgb()

    AndroidView(
        factory = { ctx ->
            InlineMediaEditText(ctx, miuixQuoteCards = miuixQuoteCards).apply {
                setCallbacks(
                    onStateChange = { latestOnBodyChange(it) },
                    onFocused = { latestOnClosePanel() },
                )
                controller.attachEditText(this)
            }
        },
        update = { editText ->
            controller.attachEditText(editText)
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
            controller.releaseEditText(editText)
        },
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
internal fun PostAccessoryPanelHost(
    state: TopicPostUiState,
    isMiuixStyle: Boolean,
    backgroundColor: Color,
    bottomMetrics: EditorBottomMetrics,
    controller: TopicPostEditorController,
    actions: TopicPostActions,
    bottomInsets: WindowInsets? = null,
) {
    if (state.activePanel != PostEditorPanel.None) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(backgroundColor)
                .then(if (bottomInsets != null) Modifier.windowInsetsPadding(bottomInsets) else Modifier)
                .height(bottomMetrics.panelHeight),
        ) {
            when (state.activePanel) {
                PostEditorPanel.Emoticon -> PostEmoticonPanel(
                    isMiuixStyle,
                    controller::insertSnippetInPlace,
                    Modifier.fillMaxSize(),
                )
                PostEditorPanel.Format -> PostFormatPanel(
                    isMiuixStyle = isMiuixStyle,
                    onTransform = actions.onTransformBody,
                    modifier = Modifier.fillMaxSize(),
                    onFormatTags = controller::applyFormatInPlace,
                )
                PostEditorPanel.Category -> PostCategoryPanel(
                    state.categories,
                    state.isLoadingCategories,
                    isMiuixStyle,
                    actions.onSelectCategory,
                    actions.onRetryCategories,
                    Modifier.fillMaxSize(),
                )
                PostEditorPanel.Attachment -> PostAttachmentPanel(
                    state.attachments,
                    state.isUploading,
                    isMiuixStyle,
                    actions.onPickImage,
                    actions.onInsertAttachment,
                    Modifier.fillMaxSize(),
                )
                PostEditorPanel.None -> Unit
            }
        }
    } else if (bottomMetrics.spacerHeight > 0.dp) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (bottomInsets != null) Modifier.windowInsetsPadding(bottomInsets) else Modifier)
                .height(bottomMetrics.spacerHeight),
        )
    }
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

internal fun resolvePostScreenTitle(action: String): String = when (action.lowercase()) {
    "new" -> "发帖"
    "reply", "quote" -> "回帖"
    "modify" -> "编辑帖子"
    else -> "发帖"
}
