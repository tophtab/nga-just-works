package sp.phone.ui.fragment.dialog;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.justwen.androidnga.ui.compose.miuix.MiuixChromeKt;

import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel;

/** Shared settings entry point. w03 owns the settings rows; this class owns their actual actions. */
public final class BoardSettingsActions {
    public static final String ADD_BY_ID = "board_add_by_id";
    public static final String READ_URL = "board_read_url";
    public static final String CLEAR_FAVORITES = "board_clear_favorites";
    public static final String TAG = "board_settings_action";

    private BoardSettingsActions() { }

    public static void show(Fragment fragment, String key) {
        if (!isActionKey(key) || !fragment.isAdded() || fragment.getActivity() == null
                || fragment.requireActivity().isFinishing() || fragment.requireActivity().isDestroyed()) {
            return;
        }
        FragmentManager manager = fragment.getChildFragmentManager();
        if (manager.isStateSaved() || manager.isDestroyed() || manager.findFragmentByTag(TAG) != null) return;
        DialogFragment dialog;
        if (MiuixChromeKt.isMiuixHost(fragment.getActivity())) {
            dialog = MiuixBoardSettingsDialogFragment.newInstance(key);
        } else {
            switch (key) {
                case ADD_BY_ID:
                    dialog = new AddBoardDialogFragment();
                    break;
                case READ_URL:
                    dialog = new UrlInputDialogFragment();
                    break;
                case CLEAR_FAVORITES:
                    dialog = new ClearFavoriteBoardsDialogFragment();
                    break;
                default:
                    return;
            }
        }
        // A synchronous add reserves the shared tag before another rapid settings tap can run.
        dialog.showNow(manager, TAG);
    }

    static boolean isActionKey(String key) {
        return ADD_BY_ID.equals(key) || READ_URL.equals(key) || CLEAR_FAVORITES.equals(key);
    }

    static boolean addBoard(String name, String fid, String stid) {
        BoardSettingsInput.Value value = BoardSettingsInput.parse(name, fid, stid);
        if (value == null) return false;
        ForumBoardViewModel model = ForumBoardViewModel.INSTANCE;
        // Use the typed overload; the legacy String overload rejects non-empty names.
        model.addBookmarkBoard(value.getName(), value.getFid(), value.getStid(), null);
        return model.isBookmarkBoard(value.getFid(), value.getStid());
    }

    static boolean clearFavorites() {
        ForumBoardViewModel model = ForumBoardViewModel.INSTANCE;
        model.removeAllBookmarkBoard();
        Integer remaining = model.getBookmarkSizeLiveData().getValue();
        return remaining != null && remaining == 0;
    }
}
