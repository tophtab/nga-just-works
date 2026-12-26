package com.justwen.androidnga.ui.compose.miuix

import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.window.WindowBottomSheet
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
    content: @Composable () -> Unit,
) {
    if (glassControlsEnabled) {
        GlassSheetHost(show, modifier, title, onDismissRequest, onDismissFinished, content)
    } else {
        WindowDialog(show = show, modifier = modifier, title = title,
            cornerRadius = cornerRadius, backgroundColor = backgroundColor,
            insideMargin = DpSize(24.dp, 24.dp), maxWidth = 640.dp, largeScreen = false,
            onDismissRequest = onDismissRequest, onDismissFinished = onDismissFinished, content = content)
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
    if (glassControlsEnabled) {
        GlassSheetHost(show, modifier, title, onDismissRequest, onDismissFinished, content)
    } else {
        WindowBottomSheet(show = show, title = title, modifier = modifier,
            insideMargin = DpSize(24.dp, 16.dp), sheetMaxWidth = 640.dp,
            onDismissRequest = onDismissRequest, onDismissFinished = onDismissFinished) {
            Box(Modifier.navigationBarsPadding()) { content() }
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
    content: @Composable () -> Unit,
) {
    var exiting by remember { mutableStateOf(false) }
    if (!show && !exiting) return
    val visible by rememberUpdatedState(show)
    val chrome = LocalMenuChrome.current
    SideEffect { if (show) exiting = true }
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
            onDismissRequest = { if (visible) onDismissRequest?.invoke() },
            onDismissFinished = {
                if (!visible && exiting) {
                    exiting = false
                    onDismissFinished()
                }
            },
        ) {
            Box(Modifier.navigationBarsPadding()) { content() }
        }
    }
    if (chrome != null) {
        // The existing Scaffold renders overlays outside its recorded page body.
        sheet()
    } else {
        GlassDialogWindow(onDismissRequest = { if (visible) onDismissRequest?.invoke() }, content = sheet)
    }
}

/** A decor-attached fragment owns a full-window modal, not a sheet inside the page layout. */
@Composable
fun MiuixFloatingDialog(
    show: Boolean,
    modifier: Modifier = Modifier,
    onDismissRequest: () -> Unit,
    onDismissFinished: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!glassControlsEnabled) {
        WindowDialog(show = show, modifier = modifier, maxWidth = 640.dp, largeScreen = false,
            insideMargin = DpSize(24.dp, 24.dp), onDismissRequest = onDismissRequest,
            onDismissFinished = onDismissFinished, content = content)
        return
    }
    // Read from the Activity decor before entering the dialog window. A restored fragment may
    // attach before the page; changes to this list rebind it without restarting its animation.
    val chrome = rememberWindowChrome().pages.lastOrNull()
    GlassDialogWindow(onDismissRequest) {
        GlassDialog(
            show = show, modifier = modifier, backdrop = chrome.recording(),
            renderInRootScaffold = false, largeScreen = false, maxWidth = 640.dp,
            outsideMargin = DialogDefaults.outsideMargin, insideMargin = DpSize(24.dp, 24.dp),
            onDismissRequest = onDismissRequest, onDismissFinished = onDismissFinished,
        ) {
            ChromeActions(chrome, content)
        }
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
