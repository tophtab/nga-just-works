package gov.anzong.androidnga.ui.miuix

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixControlIconButton
import com.justwen.androidnga.ui.compose.miuix.MiuixControlPopup
import com.justwen.androidnga.ui.compose.miuix.MiuixHostMenuActions
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuColumn
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuEntry
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuItem
import com.justwen.androidnga.ui.compose.miuix.MiuixPopupMenu
import com.justwen.androidnga.ui.compose.miuix.glassButtonsEnabled
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.board.BookmarkGroup
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.activity.compose.board.boardId
import gov.anzong.androidnga.base.util.ToastUtils
import sp.phone.param.TopicListParam
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Group only the active board’s star. Leave other menu actions with the host. */
@Composable
internal fun RowScope.BoardBookmarkMenu(
    activity: Activity,
    entries: List<MiuixMenuEntry>,
    target: () -> TopicListParam?,
) {
    val star = entries.firstOrNull { it.item.itemId == R.id.menu_add_bookmark || it.item.itemId == R.id.menu_remove_bookmark }
    val board = if (star != null) target() else null
    if (star == null || board == null) {
        MiuixHostMenuActions(activity, entries)
        return
    }
    val model = ForumBoardViewModel
    val groups by model.bookmarkGroups.collectAsState()
    if (groups.items.size == 1) {
        MiuixHostMenuActions(activity, entries)
        return
    }
    val fid = board.fid
    val stid = board.stid
    val boards by model.bookmarkBoardsLiveData.collectAsState()
    val saved = boards.any { it.fid == fid && it.stid == stid }
    val selected = if (saved) groups.groupOf("${fid}_$stid") else null
    val owner = LocalLifecycleOwner.current
    val currentTarget by rememberUpdatedState(target)
    Row(horizontalArrangement = Arrangement.spacedBy(if (glassButtonsEnabled) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically) {
        key(fid, stid) {
            BookmarkGroupPicker(groups.items, selected, star.enabled) { choice ->
                val current = currentTarget() ?: return@BookmarkGroupPicker
                if (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || activity.isFinishing ||
                    activity.isDestroyed || current.fid != fid || current.stid != stid || !star.enabled ||
                    model.bookmarkGroups.value != groups || model.isBookmarkBoard(fid, stid) != saved
                ) return@BookmarkGroupPicker
                if (choice == null) {
                    if (!saved) return@BookmarkGroupPicker
                    model.removeBookmarkBoard(fid, stid)
                    val message = if (model.isBookmarkBoard(fid, stid)) R.string.bookmark_group_save_failed
                        else R.string.toast_remove_bookmark_board
                    ToastUtils.showToast(message)
                    (activity as? MiuixChromeOwner)?.miuixChrome?.invalidateMenu()
                } else if (choice.id != selected) {
                    val name = current.title?.takeIf { it.isNotBlank() }
                        ?: model.getBoardName(fid, stid).takeIf { it.isNotBlank() }
                        ?: boardId(fid, stid).orEmpty()
                    if (model.putInGroup(name, fid, stid, current.boardHead, choice.id)) {
                        ToastUtils.show(activity.getString(R.string.bookmark_group_saved, choice.name))
                        (activity as? MiuixChromeOwner)?.miuixChrome?.invalidateMenu()
                    } else ToastUtils.showToast(R.string.bookmark_group_save_failed)
                }
            }
        }
        MiuixHostMenuActions(activity, entries.filterNot { it === star }, maxActions = 1)
    }
}

@Composable
private fun BookmarkGroupPicker(
    groups: List<BookmarkGroup>,
    selected: String?,
    enabled: Boolean,
    onPick: (BookmarkGroup?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val saved = selected != null
    Box(contentAlignment = Alignment.Center) {
        MiuixControlIconButton(
            onClick = { expanded = true; pressed = true }, enabled = enabled, holdDownState = pressed,
            minWidth = 44.dp, minHeight = 44.dp,
        ) {
            Icon(painterResource(if (saved) R.drawable.ic_miuix_favorites_fill else R.drawable.ic_miuix_favorites),
                contentDescription = stringResource(if (saved) R.string.menu_remove_bookmark_board else R.string.menu_add_bookmark_board),
                modifier = Modifier.size(24.dp), tint = MiuixTheme.colorScheme.onBackground)
        }
        MiuixControlPopup(
            show = expanded,
            popupPositionProvider = MiuixPopupMenu.AnchoredMenuPositionProvider,
            alignment = PopupPositionProvider.Align.TopEnd,
            onDismissRequest = { expanded = false }, onDismissFinished = { pressed = false },
        ) {
            val count = groups.size + if (saved) 1 else 0
            MiuixMenuColumn {
                groups.forEachIndexed { i, group ->
                    key(group.id) {
                        MiuixMenuItem(group.name, count, group.id == selected, i) {
                            expanded = false
                            onPick(group)
                        }
                    }
                }
                if (saved) {
                    MiuixMenuItem(stringResource(R.string.menu_remove_bookmark_board), count, false, groups.size) {
                        expanded = false
                        onPick(null)
                    }
                }
            }
        }
    }
}
