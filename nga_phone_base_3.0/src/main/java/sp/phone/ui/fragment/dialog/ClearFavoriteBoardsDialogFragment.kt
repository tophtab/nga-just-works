package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.os.Bundle
import androidx.compose.ui.res.stringResource
import com.justwen.androidnga.ui.compose.classic.ClassicDialogBodyText
import com.justwen.androidnga.ui.compose.classic.ClassicDialogSurface
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils

/** Classic appearance keeps an M3 confirmation; no mutation happens while opening it. */
class ClearFavoriteBoardsDialogFragment : BaseDialogFragment() {
    private var submitted = false

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        submitted = savedInstanceState != null && savedInstanceState.getBoolean(STATE_SUBMITTED)
        return ClassicComposeDialogHost.createDialog(this) { dismiss ->
            ClassicDialogSurface(
                title = stringResource(R.string.board_tools_clear_title),
                confirmText = stringResource(R.string.ok),
                dismissText = stringResource(R.string.cancel),
                onConfirm = {
                    if (onPositiveClick()) {
                        dismiss()
                    }
                },
                onDismiss = dismiss,
            ) {
                ClassicDialogBodyText(text = stringResource(R.string.board_tools_clear_confirmation))
            }
        }
    }

    override fun onPositiveClick(): Boolean {
        if (submitted) return true
        if (BoardSettingsActions.clearFavorites()) {
            submitted = true
            return true
        }
        if (context != null) {
            ToastUtils.info(getString(R.string.board_tools_write_failed))
        }
        return false
    }

    override fun onSaveInstanceState(state: Bundle) {
        state.putBoolean(STATE_SUBMITTED, submitted)
        super.onSaveInstanceState(state)
    }

    private companion object {
        private const val STATE_SUBMITTED = "board_clear_submitted"
    }
}
