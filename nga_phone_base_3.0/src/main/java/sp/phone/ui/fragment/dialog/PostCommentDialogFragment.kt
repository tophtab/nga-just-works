package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import gov.anzong.androidnga.R
import gov.anzong.androidnga.common.util.NLog
import gov.anzong.androidnga.util.ToastUtils
import sp.phone.param.PostParam
import sp.phone.task.PostCommentTask

class PostCommentDialogFragment :
    BaseDialogFragment(),
    PostCommentTask.OnPostCommentFinishedListener {

    private var mMiuix = false
    private var mSending by mutableStateOf(false)
    private var mCommentText by mutableStateOf("")
    private var mAnonymous by mutableStateOf(false)
    private var mInvalidLength by mutableStateOf(false)
    private val mMiuixDialogState = MiuixInputDialogState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mMiuix = MiuixInputDialogHost.isMiuixHost(this)
        if (mMiuix) showsDialog = false
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        if (!mMiuix) return super.onCreateView(inflater, container, savedInstanceState)
        return MiuixInputDialogHost.createReplyView(this, mMiuixDialogState, ::sendComment)
    }

    override fun onStart() {
        super.onStart()
        if (mMiuix) MiuixInputDialogHost.attach(this, mMiuixDialogState)
    }

    override fun onDestroyView() {
        if (mMiuix) MiuixInputDialogHost.detach(view)
        super.onDestroyView()
    }

    override fun dismiss() {
        if (mMiuix) {
            mMiuixDialogState.requestDismiss()
        } else {
            super.dismiss()
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        if (savedInstanceState != null) {
            mCommentText = savedInstanceState.getString(STATE_COMMENT_TEXT, "")
            mAnonymous = savedInstanceState.getBoolean(STATE_ANONYMOUS, false)
        }
        mInvalidLength = false

        return ClassicComposeDialogHost.createDialog(this, softInputResize = true) { dismiss ->
            val focusRequester = remember { FocusRequester() }

            LaunchedEffect(Unit) {
                withFrameNanos { }
                focusRequester.requestFocus()
            }

            ClassicM3DialogCard(
                title = stringResource(R.string.post_comment),
                confirmText = stringResource(
                    if (mSending) R.string.input_dialog_sending else R.string.input_dialog_send,
                ),
                dismissText = stringResource(android.R.string.cancel),
                confirmEnabled = !mSending,
                onConfirm = { onPositiveClick() },
                onDismiss = dismiss,
            ) {
                OutlinedTextField(
                    value = mCommentText,
                    onValueChange = {
                        mCommentText = it
                        if (mInvalidLength) mInvalidLength = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    label = { Text(text = stringResource(R.string.input_dialog_comment_hint)) },
                    enabled = !mSending,
                    minLines = 3,
                    maxLines = 6,
                    isError = mInvalidLength,
                    supportingText = if (mInvalidLength) {
                        { Text(text = stringResource(R.string.input_dialog_comment_length)) }
                    } else {
                        null
                    },
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = mAnonymous,
                            enabled = !mSending,
                            role = Role.Checkbox,
                            onValueChange = { mAnonymous = it },
                        )
                        .semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = mAnonymous,
                        onCheckedChange = null,
                        enabled = !mSending,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.anony),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_COMMENT_TEXT, mCommentText)
        outState.putBoolean(STATE_ANONYMOUS, mAnonymous)
        super.onSaveInstanceState(outState)
    }

    override fun onPositiveClick(): Boolean {
        sendComment(mCommentText, mAnonymous)
        // Invalid input, pending request and failed sends all keep the original editor open.
        return false
    }

    private fun sendComment(value: String, anonymous: Boolean): Boolean {
        val currentActivity = activity
        val args = arguments
        if (mSending || currentActivity == null || args == null) return false
        if (!InputDialogPolicy.isCommentLengthValid(value)) {
            mInvalidLength = true
            @Suppress("DEPRECATION")
            ToastUtils.showShortToast("贴条内容长度必须在6~650字节范围内")
            return false
        }
        val tid = args.getInt("tid", 0)
        val pid = args.getInt("pid", 0)
        val fid = args.getInt("fid", 0)
        val anonymode = if (anonymous) 1 else 0
        val prefix = args.getString("prefix")
        mSending = true
        PostCommentTask(fid, pid, tid, anonymode, prefix, currentActivity, this).execute(value)
        return true
    }

    override fun OnPostCommentFinished(result: String?, success: Boolean) {
        mSending = false
        mMiuixDialogState.finishRequest()
        @Suppress("DEPRECATION")
        ToastUtils.showShortToast(result)
        if (activity != null && success) {
            NLog.i("TAG", "SUCCESS")

            val tid = arguments?.getInt("tid", 0) ?: 0
            val key = arguments?.getString(RESULT_KEY_ARGUMENT)
            if (tid > 0 && key != null) {
                val replyResult = Bundle()
                replyResult.putInt(PostParam.EXTRA_REPLY_REFRESH_TID, tid)
                parentFragmentManager.setFragmentResult(key, replyResult)
            }
            dismiss()
        }
    }

    companion object {
        const val RESULT_KEY_ARGUMENT = "post_comment_result_key"
        private const val STATE_COMMENT_TEXT = "post_comment_text"
        private const val STATE_ANONYMOUS = "post_comment_anonymous"
    }
}
