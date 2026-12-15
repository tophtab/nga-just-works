package sp.phone.ui.fragment.dialog;

import android.app.Dialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import gov.anzong.androidnga.R;

/** Classic add-board form. Miuix presentation is selected by BoardSettingsActions. */
public class AddBoardDialogFragment extends BaseDialogFragment {
    private OnAddBookmarkListener onAddBookmarkListener;
    private EditText nameEditText;
    private EditText fidEditText;
    private EditText stidEditText;
    private boolean submitted;

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_board, null);
        nameEditText = view.findViewById(R.id.addfid_name);
        fidEditText = view.findViewById(R.id.addfid_id);
        stidEditText = view.findViewById(R.id.add_stid);
        fidEditText.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        stidEditText.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        if (savedInstanceState != null) {
            nameEditText.setText(savedInstanceState.getString("board_name", ""));
            fidEditText.setText(savedInstanceState.getString("board_fid", ""));
            stidEditText.setText(savedInstanceState.getString("board_stid", ""));
            submitted = savedInstanceState.getBoolean("board_submitted");
        }
        return new AlertDialog.Builder(requireContext())
                .setView(view)
                .setTitle(R.string.addfid_title_hint)
                .setPositiveButton(R.string.board_tools_add, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
    }

    @Override
    protected boolean onPositiveClick() {
        if (submitted) return true;
        String name = nameEditText.getText().toString();
        String fid = fidEditText.getText().toString();
        String stid = stidEditText.getText().toString();
        BoardSettingsInput.Value value = BoardSettingsInput.parse(name, fid, stid);
        if (value == null) {
            EditText invalid = name.trim().isEmpty() ? nameEditText : fidEditText;
            invalid.setError(getString(R.string.board_tools_invalid_add));
            invalid.requestFocus();
            return false;
        }
        if (onAddBookmarkListener != null) {
            onAddBookmarkListener.onClick(value.getName(), Integer.toString(value.getFid()),
                    Integer.toString(value.getStid()));
        } else if (!BoardSettingsActions.addBoard(name, fid, stid)) {
            showToast(getString(R.string.board_tools_write_failed));
            return false;
        }
        submitted = true;
        return true;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle state) {
        if (nameEditText != null) {
            state.putString("board_name", nameEditText.getText().toString());
            state.putString("board_fid", fidEditText.getText().toString());
            state.putString("board_stid", stidEditText.getText().toString());
        }
        state.putBoolean("board_submitted", submitted);
        super.onSaveInstanceState(state);
    }

    public AddBoardDialogFragment setOnAddBookmarkListener(OnAddBookmarkListener listener) {
        onAddBookmarkListener = listener;
        return this;
    }

    public interface OnAddBookmarkListener {
        void onClick(String name, String fid, String stid);
    }
}
