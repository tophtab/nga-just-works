package sp.phone.ui.fragment.dialog

import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel

/** Shared settings entry point. w03 owns the settings rows; this class owns their actual actions. */
object BoardSettingsActions {
    const val ADD_BY_ID: String = "board_add_by_id"
    const val READ_URL: String = "board_read_url"
    const val CLEAR_FAVORITES: String = "board_clear_favorites"
    const val TAG: String = "board_settings_action"

    @JvmStatic
    fun show(fragment: Fragment, key: String?) {
        val activity = fragment.activity
        if (key == null || !isActionKey(key) || !fragment.isAdded || activity == null
            || activity.isFinishing || activity.isDestroyed
        ) {
            return
        }
        val manager = fragment.childFragmentManager
        if (manager.isStateSaved || manager.isDestroyed || manager.findFragmentByTag(TAG) != null) return
        val dialog: DialogFragment = if (isMiuixHost(activity)) {
            MiuixBoardSettingsDialogFragment.newInstance(key)
        } else {
            when (key) {
                ADD_BY_ID -> AddBoardDialogFragment()
                READ_URL -> UrlInputDialogFragment()
                CLEAR_FAVORITES -> ClearFavoriteBoardsDialogFragment()
                else -> return
            }
        }
        // A synchronous add reserves the shared tag before another rapid settings tap can run.
        dialog.showNow(manager, TAG)
    }

    @JvmStatic
    fun isActionKey(key: String?): Boolean {
        return ADD_BY_ID == key || READ_URL == key || CLEAR_FAVORITES == key
    }

    @JvmStatic
    fun addBoard(name: String?, fid: String?, stid: String?): Boolean {
        if (name == null || fid == null || stid == null) return false
        val value = BoardSettingsInput.parse(name, fid, stid) ?: return false
        val model = ForumBoardViewModel
        // Use the typed overload; the legacy String overload rejects non-empty names.
        model.addBookmarkBoard(value.name, value.fid, value.stid, null)
        return model.isBookmarkBoard(value.fid, value.stid)
    }

    @JvmStatic
    fun clearFavorites(): Boolean {
        val model = ForumBoardViewModel
        model.removeAllBookmarkBoard()
        val remaining = model.bookmarkSizeLiveData.value
        return remaining != null && remaining == 0
    }
}
