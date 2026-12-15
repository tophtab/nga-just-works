package sp.phone.ui.fragment.dialog;


import androidx.appcompat.app.AlertDialog;
import android.app.Dialog;
import android.os.Bundle;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.util.ToastUtils;
import sp.phone.task.PostCommentTask;
import gov.anzong.androidnga.common.util.NLog;

public class PostCommentDialogFragment extends BaseDialogFragment implements
        PostCommentTask.OnPostCommentFinishedListener {

    public static final String RESULT_KEY_ARGUMENT = "post_comment_result_key";

    private boolean mMiuix;
    private boolean mSending;
    private EditText mInput;
    private CheckBox mAnony;
    private final MiuixInputDialogState mMiuixDialogState = new MiuixInputDialogState();

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mMiuix = MiuixInputDialogHost.isMiuixHost(this);
        if (mMiuix) setShowsDialog(false);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        if (!mMiuix) return super.onCreateView(inflater, container, savedInstanceState);
        return MiuixInputDialogHost.createReplyView(this, mMiuixDialogState, this::sendComment);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (mMiuix) MiuixInputDialogHost.attach(this, mMiuixDialogState);
    }

    @Override
    public void onDestroyView() {
        if (mMiuix) MiuixInputDialogHost.detach(getView());
        mInput = null;
        mAnony = null;
        super.onDestroyView();
    }

    @Override
    public void dismiss() {
        if (mMiuix) mMiuixDialogState.requestDismiss();
        else super.dismiss();
    }

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {

        final View view = getActivity().getLayoutInflater().inflate(R.layout.dialog_post_comment, null);
        AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        mAnony = view.findViewById(R.id.anony);
        mInput = view.findViewById(R.id.post_data);
        builder.setTitle(R.string.post_comment)
                .setView(view)
                // BaseDialogFragment installs onPositiveClick, so keep the shared sender there.
                .setPositiveButton("发送", null)
                .setNegativeButton(android.R.string.cancel, null);
        return builder.create();
    }

    @Override
    protected boolean onPositiveClick() {
        if (mInput != null && mAnony != null) sendComment(mInput.getText().toString(), mAnony.isChecked());
        // Invalid input, pending request and failed sends all keep the original editor open.
        return false;
    }

    private boolean sendComment(String value, boolean anonymous) {
        if (mSending || getActivity() == null || getArguments() == null) return false;
        if (!InputDialogPolicy.isCommentLengthValid(value)) {
            ToastUtils.showShortToast("贴条内容长度必须在6~650字节范围内");
            return false;
        }
        int tid = getArguments().getInt("tid", 0);
        int pid = getArguments().getInt("pid", 0);
        int fid = getArguments().getInt("fid", 0);
        int anonymode = anonymous ? 1 : 0;
        String prefix = getArguments().getString("prefix");
        mSending = true;
        setClassicSendEnabled(false);
        new PostCommentTask(fid, pid, tid, anonymode, prefix, getActivity(), this).execute(value);
        return true;
    }

    private void setClassicSendEnabled(boolean enabled) {
        if (getDialog() instanceof AlertDialog) {
            Button button = ((AlertDialog) getDialog()).getButton(android.content.DialogInterface.BUTTON_POSITIVE);
            if (button != null) button.setEnabled(enabled);
        }
    }

    @Override
    public void OnPostCommentFinished(String result, boolean success) {
        mSending = false;
        mMiuixDialogState.finishRequest();
        setClassicSendEnabled(true);
        ToastUtils.showShortToast(result);
        if (getActivity() != null) {
            if (success) {
                NLog.i("TAG", "SUCCESS");

                int tid = getArguments() == null ? 0 : getArguments().getInt("tid", 0);
                String key = getArguments() == null ? null : getArguments().getString(RESULT_KEY_ARGUMENT);
                if (tid > 0 && key != null) {
                    Bundle replyResult = new Bundle();
                    replyResult.putInt(sp.phone.param.PostParam.EXTRA_REPLY_REFRESH_TID, tid);
                    getParentFragmentManager().setFragmentResult(key, replyResult);
                }
                dismiss();
            }
        }
    }

}
