package com.justwen.androidnga.ui.compose.miuix

import android.view.WindowManager
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.window.WindowDialog

/** Existing sessions own validation, cancellation and dismissal; only the presentation changes. */
@Composable
fun MiuixBottomDialog(
    show: Boolean,
    modifier: Modifier = Modifier,
    title: String? = null,
    cornerRadius: Dp? = null,
    backgroundColor: Color = DialogDefaults.backgroundColor(),
    onDismissRequest: (() -> Unit)?,
    onDismissFinished: () -> Unit = {},
    enableNestedScroll: Boolean = true,
    hasTextInput: Boolean = false,
    content: @Composable () -> Unit,
) {
    // Keep the window, input focus and any open menu together until the session actually exits.
    var activeGlass by remember { mutableStateOf<Boolean?>(null) }
    if (!show && activeGlass == null) return
    val glass = activeGlass ?: glassControlsEnabled
    if (activeGlass == null) SideEffect { activeGlass = glass }
    val visible by rememberUpdatedState(show)
    val currentFinish by rememberUpdatedState(onDismissFinished)
    val finish = {
        if (!visible && activeGlass != null) {
            activeGlass = null
            currentFinish()
        }
    }
    CompositionLocalProvider(LocalGlassControls provides glass) {
        if (glass) {
            GlassSheetHost(show, modifier, title, onDismissRequest, finish, enableNestedScroll, hasTextInput, content)
        } else {
            WindowDialog(show = show, modifier = modifier, title = title,
                cornerRadius = cornerRadius, backgroundColor = backgroundColor,
                outsideMargin = DialogDefaults.outsideMargin, maxWidth = 640.dp, largeScreen = false,
                onDismissRequest = onDismissRequest, onDismissFinished = finish, content = content)
        }
    }
}

@Composable
fun MiuixJumpSheet(
    show: Boolean,
    title: String,
    modifier: Modifier = Modifier,
    onDismissRequest: () -> Unit,
    onDismissFinished: () -> Unit,
    content: @Composable () -> Unit,
) {
    MiuixBottomDialog(show = show, modifier = modifier, hasTextInput = true,
        onDismissRequest = onDismissRequest, onDismissFinished = onDismissFinished) {
        Column {
            MiuixDialogTitle(title, Modifier.dismissOnMiuixHeaderDrag(show, onDismissRequest).padding(bottom = 12.dp))
            content()
        }
    }
}

/** WindowDialog has no native sheet drag. Keep the gesture on the title, not the scrollable body. */
@Composable
fun Modifier.dismissOnMiuixHeaderDrag(enabled: Boolean, onDismiss: () -> Unit): Modifier {
    val currentDismiss by rememberUpdatedState(onDismiss)
    return pointerInput(enabled) {
        if (!enabled) return@pointerInput
        val threshold = 80.dp.toPx()
        var distance = 0f
        detectVerticalDragGestures(
            onDragStart = { distance = 0f },
            onDragCancel = { distance = 0f },
            onDragEnd = {
                val shouldDismiss = distance >= threshold
                distance = 0f
                if (shouldDismiss) currentDismiss()
            },
        ) { change, delta ->
            change.consume()
            distance = (distance + delta).coerceAtLeast(0f)
        }
    }
}

@Composable
private fun GlassSheetHost(
    show: Boolean,
    modifier: Modifier,
    title: String?,
    onDismissRequest: (() -> Unit)?,
    onDismissFinished: () -> Unit,
    enableNestedScroll: Boolean,
    hasTextInput: Boolean,
    content: @Composable () -> Unit,
) {
    val visible by rememberUpdatedState(show)
    // A decor-attached Fragment can precede the page. Its live backdrop is not a Scaffold:
    // keep the modal window mounted even when the underlying page appears or disappears.
    val page = LocalMenuChrome.current
    val chrome = page ?: rememberWindowChrome().pages.lastOrNull()
    val sheet: @Composable () -> Unit = {
        GlassBottomSheet(
            show = show,
            title = title,
            modifier = modifier.testTag("miuix_glass_sheet"),
            backdrop = chrome.recording(),
            renderInRootScaffold = false,
            sheetMaxWidth = 640.dp,
            outsideMargin = DpSize.Zero,
            insideMargin = DpSize(24.dp, 16.dp),
            allowDismiss = onDismissRequest != null,
            enableNestedScroll = enableNestedScroll,
            onDismissRequest = { if (visible) onDismissRequest?.invoke() },
            onDismissFinished = onDismissFinished,
        ) {
            Box(Modifier.navigationBarsPadding()) {
                ChromeActions(chrome) { MiuixButtonSurface(onGray = true, content = content) }
            }
        }
    }
    // Editors need their own IME insets even if a page consumed them without resizing.
    // GlassBottomSheet applies IME padding; its body adds only the remaining navigation inset.
    if (page != null && !hasTextInput) {
        // The existing Scaffold renders overlays outside its recorded page body.
        sheet()
    } else {
        GlassDialogWindow(onDismissRequest = { if (visible) onDismissRequest?.invoke() }, content = sheet)
    }
}

@Composable
private fun GlassDialogWindow(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    // One scrim (Miuix), with the native window retaining focus, secure flags, IME and Back.
    Dialog(onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND) }
        MiuixOverlayHost(content)
    }
}

@Composable
internal fun MiuixOverlayHost(content: @Composable () -> Unit) {
    Scaffold(modifier = Modifier.fillMaxSize(), containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)) { _ -> content() }
}
