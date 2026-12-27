package com.justwen.androidnga.ui.compose.miuix

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.theme.LocalDismissState
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout
import top.yukonga.miuix.kmp.window.LocalWindowComponentFrame
import top.yukonga.miuix.kmp.window.WindowListPopup

/** The same anchor and action owner serve both presentations. The window branch needs no Scaffold. */
@Composable
fun MiuixControlPopup(
    show: Boolean,
    popupPositionProvider: PopupPositionProvider,
    alignment: PopupPositionProvider.Align,
    onDismissRequest: () -> Unit,
    onDismissFinished: () -> Unit = {},
    fitAllItems: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (!glassControlsEnabled) {
        WindowListPopup(show, popupPositionProvider = popupPositionProvider, alignment = alignment,
            onDismissRequest = onDismissRequest, onDismissFinished = onDismissFinished) {
            PopupChoices(show, content)
        }
        return
    }
    val mounted = remember { mutableStateOf(false) }
    if (!show && !mounted.value) return
    val open by rememberUpdatedState(show)
    val dismiss by rememberUpdatedState(onDismissRequest)
    val finished by rememberUpdatedState(onDismissFinished)
    var anchor by remember { mutableStateOf(Rect.Zero) }
    // Read the enclosing button box only while open, never track every row during a list scroll.
    Spacer(Modifier.size(0.dp).onGloballyPositioned { coords ->
        coords.parentLayoutCoordinates?.boundsInWindow()?.takeUnless { it.isEmpty }?.let { anchor = it }
    })
    LaunchedEffect(show, anchor.isEmpty) {
        if (show && !anchor.isEmpty) mounted.value = true
    }
    if (!mounted.value) return
    val backdrop = LocalMenuChrome.current.recording()
    val frame = LocalWindowComponentFrame.current
    PopupLayout(
        visible = mounted,
        enableWindowDim = false,
        enableBackHandler = false,
        enterTransition = EnterTransition.None,
        exitTransition = ExitTransition.None,
        renderInRootScaffold = false,
    ) {
        // Compose once collapsed so the library can animate from the actual trigger bounds.
        var started by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            if (open) started = true else { mounted.value = false; finished() }
        }
        val close: () -> Unit = { if (open) dismiss() }
        CompositionLocalProvider(LocalDismissState provides close, LocalWindowComponentFrame provides frame) {
            Box(Modifier.fillMaxSize()) {
                val sizing = if (fitAllItems) GlassPopupSizing(maxHeight = LocalWindowInfo.current.containerDpSize.height)
                    else GlassPopupSizing()
                GlassPopup(
                    show = started && open,
                    onDismissRequest = close,
                    anchorBounds = anchor,
                    backdrop = backdrop,
                    sizing = sizing,
                    modifier = Modifier.testTag("miuix_glass_popup"),
                ) {
                    // rc06 has no finished callback. Keep the host until the spring removes its panel.
                    DisposableEffect(Unit) {
                        onDispose {
                            if (!open && mounted.value) { mounted.value = false; finished() }
                        }
                    }
                    PopupChoices(open, content)
                }
            }
        }
    }
}

// Both hosts keep their rows composed during exit. Consume a choice synchronously, before
// the next frame can deliver a second tap to the same row or one of its neighbours.
private class PopupChoice(var available: Boolean)
private val LocalPopupChoice = compositionLocalOf<PopupChoice?> { null }

@Composable
private fun PopupChoices(open: Boolean, content: @Composable () -> Unit) {
    val choice = remember(open) { PopupChoice(open) }
    DisposableEffect(choice) { onDispose { choice.available = false } }
    CompositionLocalProvider(LocalPopupChoice provides choice, content = content)
}

/** GlassPopup already owns a scrollable column. Nesting ListPopupColumn would measure it unbounded. */
@Composable
fun MiuixMenuColumn(content: @Composable () -> Unit) {
    if (glassControlsEnabled) content() else ListPopupColumn(content)
}

@Composable
fun MiuixMenuItem(
    text: String,
    optionSize: Int,
    isSelected: Boolean,
    index: Int,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    swatch: @Composable ((Modifier) -> Unit)? = null,
    onSelectedIndexChange: (Int) -> Unit,
) {
    val choice = LocalPopupChoice.current
    val select: (Int) -> Unit = { selected ->
        if (enabled && choice?.available != false) {
            choice?.available = false
            onSelectedIndexChange(selected)
        }
    }
    if (glassControlsEnabled && swatch == null) {
        // GlassPopupItem already clips its own indication.
        GlassPopupItem(text, onClick = { select(index) }, icon = icon, selected = isSelected, enabled = enabled)
    } else {
        // DropdownImpl has no modifier slot. Keep the popup's width and its single click owner.
        Box(Modifier.miuixRowClip(), propagateMinConstraints = true) {
            val item = remember(text, enabled, swatch) { DropdownItem(text, enabled = enabled, icon = swatch) }
            DropdownImpl(item, optionSize, isSelected, index, onSelectedIndexChange = select)
        }
    }
}
