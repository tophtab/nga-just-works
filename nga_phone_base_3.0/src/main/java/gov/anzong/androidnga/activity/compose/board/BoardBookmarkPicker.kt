package gov.anzong.androidnga.activity.compose.board

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuEntry
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils
import sp.phone.param.TopicListParam

internal class BoardBookmarkPicker(
    val board: TopicListParam,
    val groups: List<BookmarkGroup>,
    val selected: String?,
    val onPick: (BookmarkGroup?) -> Unit,
)

/** Use the host's original action for one group, searches and unrelated menu items. */
@Composable
internal fun boardBookmarkPicker(
    activity: Activity,
    star: MiuixMenuEntry?,
    target: () -> TopicListParam?,
): BoardBookmarkPicker? {
    if (star == null || (star.item.itemId != R.id.menu_add_bookmark && star.item.itemId != R.id.menu_remove_bookmark)) return null
    val board = target() ?: return null
    val model = ForumBoardViewModel
    val groups = model.bookmarkGroups.collectAsState().value
    if (groups.items.size < 2) return null
    val fid = board.fid
    val stid = board.stid
    val boards by model.bookmarkBoardsLiveData.collectAsState()
    val saved = boards.any { it.fid == fid && it.stid == stid }
    val selected = if (saved) groups.groupOf("${fid}_$stid") else null
    val owner = LocalLifecycleOwner.current
    val currentTarget by rememberUpdatedState(target)
    return BoardBookmarkPicker(board, groups.items, selected) pick@{ choice ->
        val current = currentTarget() ?: return@pick
        if (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || activity.isFinishing ||
            activity.isDestroyed || current !== board || current.fid != fid || current.stid != stid ||
            !star.enabled || !star.item.isEnabled || !star.item.isVisible ||
            model.bookmarkGroups.value != groups || model.isBookmarkBoard(fid, stid) != saved
        ) return@pick
        if (choice == null) {
            if (!saved) return@pick
            model.removeBookmarkBoard(fid, stid)
            val message = if (model.isBookmarkBoard(fid, stid)) R.string.bookmark_group_save_failed
                else R.string.toast_remove_bookmark_board
            ToastUtils.info(message)
        } else {
            if (choice.id == selected) return@pick
            val name = current.title?.takeIf { it.isNotBlank() }
                ?: model.getBoardName(fid, stid).takeIf { it.isNotBlank() }
                ?: boardId(fid, stid).orEmpty()
            if (!model.putInGroup(name, fid, stid, current.boardHead, choice.id)) {
                ToastUtils.info(R.string.bookmark_group_save_failed)
                return@pick
            }
            ToastUtils.show(activity.getString(R.string.bookmark_group_saved, choice.name))
        }
        (activity as? MiuixChromeOwner)?.miuixChrome?.invalidateMenu()
    }
}
