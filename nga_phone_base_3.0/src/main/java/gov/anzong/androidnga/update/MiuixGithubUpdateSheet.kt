package gov.anzong.androidnga.update

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogButtons
import com.justwen.androidnga.ui.compose.miuix.MiuixPopupMenu
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Text
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import top.yukonga.miuix.kmp.window.WindowListPopup

/** Fragment-owned, persistable close policy; it does not depend on Compose or an animation clock. */
internal class GithubUpdateSheetState(pendingDismiss: Boolean = false) {
    var pendingDismiss = pendingDismiss
        private set
    private var finished = false
    val show: Boolean get() = !pendingDismiss

    fun requestDismiss() { pendingDismiss = true }

    fun performAction(action: () -> Boolean) {
        if (show && action()) requestDismiss()
    }

    fun finishDismiss(cleanup: () -> Unit) {
        if (!pendingDismiss || finished) return
        finished = true
        cleanup()
    }
}

@Composable
internal fun MiuixGithubUpdateSheet(
    release: GithubRelease,
    state: GithubUpdateSheetState,
    publishedDate: String,
    transfer: InstallUi,
    onUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpen: (String) -> Boolean,
    onSkip: () -> Boolean,
    onDismissFinished: () -> Unit,
) {
    var show by remember(state) { mutableStateOf(state.show) }
    var moreShown by remember { mutableStateOf(false) }
    var moreHeld by remember { mutableStateOf(false) }
    val menuItems = listOf(
        stringResource(R.string.github_updater_view_release),
        stringResource(R.string.github_updater_skip),
    )
    val dismiss = {
        // Notify the Fragment-owned state before any visible-state change or window teardown.
        onCancelDownload()
        state.requestDismiss()
        show = state.show
        moreShown = false
    }

    WindowDialog(
        show = show,
        modifier = Modifier.testTag("github_update_floating_surface")
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        outsideMargin = DialogDefaults.outsideMargin,
        insideMargin = DpSize(24.dp, 24.dp),
        defaultWindowInsetsPadding = true,
        maxWidth = 640.dp,
        largeScreen = false,
        onDismissRequest = dismiss,
        onDismissFinished = onDismissFinished,
    ) {
        // The dialog has measured its outside gap/insets. Header and actions consume fixed
        // space inside that viewport; only the notes receive the remaining scrollable height.
        BoxWithConstraints {
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        .testTag("github_update_header")
                        .dismissOnHeaderDrag(enabled = show, onDismiss = dismiss),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.width(48.dp))
                    Text(
                        text = stringResource(R.string.github_updater_title, release.version.tag),
                        modifier = Modifier.weight(1f).testTag("github_update_title").semantics { heading() },
                        textAlign = TextAlign.Center,
                        style = MiuixTheme.textStyles.title3,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    if (transfer.phase != InstallPhase.NOTES) Spacer(Modifier.width(48.dp)) else Box {
                        IconButton(
                            modifier = Modifier.testTag("github_update_more"),
                            onClick = { moreShown = true; moreHeld = true },
                            enabled = state.show,
                            holdDownState = moreHeld,
                            minWidth = 48.dp,
                            minHeight = 48.dp,
                        ) {
                            Icon(
                                imageVector = NgaSymbolIcons.More,
                                contentDescription = stringResource(R.string.github_updater_more_actions),
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                        WindowListPopup(
                            show = moreShown,
                            popupPositionProvider = MiuixPopupMenu.AnchoredMenuPositionProvider,
                            alignment = PopupPositionProvider.Align.TopEnd,
                            // Keep the library's normal menu backdrop above the floating dialog.
                            enableWindowDim = true,
                            onDismissRequest = { moreShown = false },
                            onDismissFinished = { moreHeld = false },
                        ) {
                            ListPopupColumn {
                                menuItems.forEachIndexed { index, text ->
                                    DropdownImpl(
                                        text = text,
                                        optionSize = menuItems.size,
                                        isSelected = false,
                                        index = index,
                                        onSelectedIndexChange = { selected ->
                                            moreShown = false
                                            state.performAction {
                                                if (selected == 0) onOpen(release.releasePageUrl) else onSkip()
                                            }
                                            show = state.show
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                if (transfer.phase != InstallPhase.NOTES) {
                    GithubDownloadContent(transfer, miuix = true, modifier = Modifier.weight(1f, fill = false))
                } else {
                    Text(
                        text = stringResource(R.string.github_updater_date, publishedDate),
                        modifier = Modifier.padding(top = 8.dp),
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    MiuixReleaseNotes(
                        notes = release.notes,
                        modifier = Modifier.weight(1f, fill = false).testTag("github_update_notes"),
                    )
                }
                Spacer(Modifier.height(24.dp))
                MiuixDialogButtons(
                    dismissText = stringResource(transfer.dismissLabel),
                    confirmText = stringResource(transfer.confirmLabel),
                    onDismiss = dismiss,
                    onConfirm = { if (state.show) onUpdate() },
                    confirmEnabled = show && !transfer.phase.busy,
                )
            }
        }
    }
}

/** WindowDialog has no sheet drag handler. Keep dismissal on the header, not the notes. */
@Composable
private fun Modifier.dismissOnHeaderDrag(enabled: Boolean, onDismiss: () -> Unit): Modifier {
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
private fun MiuixReleaseNotes(notes: String, modifier: Modifier) {
    val emptyNotes = stringResource(R.string.github_updater_empty_notes)
    val lines = remember(notes, emptyNotes) { GithubReleaseNotes.parse(notes.ifBlank { emptyNotes }) }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        lines.forEach { line ->
            when (line.kind) {
                GithubReleaseNoteKind.HEADING -> Text(
                    text = line.text,
                    modifier = Modifier.padding(vertical = 6.dp).semantics { heading() },
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                GithubReleaseNoteKind.BULLET -> Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text("•", color = MiuixTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = line.text,
                        style = MiuixTheme.textStyles.paragraph,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                }
                GithubReleaseNoteKind.TEXT -> Text(
                    text = line.text,
                    style = MiuixTheme.textStyles.paragraph,
                    color = MiuixTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
