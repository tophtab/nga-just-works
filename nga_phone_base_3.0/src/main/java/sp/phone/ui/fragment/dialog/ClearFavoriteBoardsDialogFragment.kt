package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.os.Bundle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.R

/** Classic appearance keeps an M3 confirmation; no mutation happens while opening it. */
class ClearFavoriteBoardsDialogFragment : BaseDialogFragment() {
    private var submitted = false

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        submitted = savedInstanceState != null && savedInstanceState.getBoolean(STATE_SUBMITTED)
        return ClassicComposeDialogHost.createDialog(this) { dismiss ->
            ClassicM3DialogCard(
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
                Text(
                    text = stringResource(R.string.board_tools_clear_confirmation),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalClassicColors.current.textPrimary,
                )
            }
        }
    }

    override fun onPositiveClick(): Boolean {
        if (submitted) return true
        if (BoardSettingsActions.clearFavorites()) {
            submitted = true
            return true
        }
        showToast(getString(R.string.board_tools_write_failed))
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
