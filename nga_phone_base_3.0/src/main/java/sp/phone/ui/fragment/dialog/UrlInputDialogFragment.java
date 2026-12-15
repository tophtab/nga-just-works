package sp.phone.ui.fragment.dialog;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.Utils;
import gov.anzong.androidnga.activity.ArticleListActivity;
import gov.anzong.androidnga.activity.TopicListActivity;

/** One URL navigation owner shared by the classic form and the Miuix settings sheet. */
public class UrlInputDialogFragment extends BaseDialogFragment {
    private EditText mUrlAddEditText;
    private boolean submitted;

    @Override
    protected boolean onPositiveClick() {
        if (submitted) return true;
        String url = mUrlAddEditText.getText().toString();
        if (BoardUrlInput.parse(url) == null) {
            mUrlAddEditText.setError(getString(url.trim().isEmpty()
                    ? R.string.board_tools_empty_url : R.string.board_tools_invalid_url));
            mUrlAddEditText.requestFocus();
            return false;
        }
        if (!openUrl(this, url)) {
            mUrlAddEditText.setError(getString(R.string.board_tools_navigation_failed));
            return false;
        }
        submitted = true;
        return true;
    }

    /** Keeps the existing Activity and URI contracts; parsing itself is independent of Android. */
    public static boolean openUrl(Fragment fragment, String url) {
        BoardUrlInput.Target target = BoardUrlInput.parse(url);
        if (target == null || !fragment.isAdded() || fragment.getContext() == null) return false;
        Intent intent = new Intent(fragment.requireContext(),
                target.getDestination() == BoardUrlInput.Destination.BOARD
                        ? TopicListActivity.class : ArticleListActivity.class);
        intent.setData(Uri.parse(Utils.getNGAHost() + target.getPath()));
        try {
            fragment.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException error) {
            return false;
        }
    }

    /** Preserve clipboard prefill without assuming a clip exists or accessing it during recreation. */
    static String readClipboard(Context context) {
        try {
            ClipboardManager manager = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (manager == null || !manager.hasPrimaryClip()) return "";
            ClipData clip = manager.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return "";
            CharSequence text = clip.getItemAt(0).getText();
            return text == null ? "" : text.toString();
        } catch (SecurityException error) {
            return "";
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        View contentView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_url_to, null);
        mUrlAddEditText = contentView.findViewById(R.id.et_add_url);
        String initial = savedInstanceState == null ? readClipboard(requireContext())
                : savedInstanceState.getString("board_url", "");
        mUrlAddEditText.setText(initial);
        mUrlAddEditText.selectAll();
        submitted = savedInstanceState != null && savedInstanceState.getBoolean("board_url_submitted");
        mUrlAddEditText.setOnEditorActionListener((view, actionId, event) -> {
            if (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER) {
                if (event.getAction() == KeyEvent.ACTION_UP && onPositiveClick()) dismiss();
                return true;
            }
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                if (onPositiveClick()) dismiss();
                return true;
            }
            return false;
        });
        return new AlertDialog.Builder(requireContext())
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null)
                .setTitle(R.string.board_tools_url_title)
                .setView(contentView)
                .create();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle state) {
        if (mUrlAddEditText != null) state.putString("board_url", mUrlAddEditText.getText().toString());
        state.putBoolean("board_url_submitted", submitted);
        super.onSaveInstanceState(state);
    }
}
