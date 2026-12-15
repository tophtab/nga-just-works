package sp.phone.ui.fragment.dialog;

import android.app.Dialog;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import gov.anzong.androidnga.R;

/** Classic appearance keeps an AppCompat confirmation; no mutation happens while opening it. */
public final class ClearFavoriteBoardsDialogFragment extends BaseDialogFragment {
    private static final String STATE_SUBMITTED = "board_clear_submitted";
    private boolean submitted;

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        submitted = savedInstanceState != null && savedInstanceState.getBoolean(STATE_SUBMITTED);
        return new AlertDialog.Builder(requireContext())
                .setTitle(R.string.board_tools_clear_title)
                .setMessage(R.string.board_tools_clear_confirmation)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ok, null)
                .create();
    }

    @Override
    protected boolean onPositiveClick() {
        if (submitted) return true;
        if (BoardSettingsActions.clearFavorites()) {
            submitted = true;
            return true;
        }
        showToast(getString(R.string.board_tools_write_failed));
        return false;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle state) {
        state.putBoolean(STATE_SUBMITTED, submitted);
        super.onSaveInstanceState(state);
    }
}
