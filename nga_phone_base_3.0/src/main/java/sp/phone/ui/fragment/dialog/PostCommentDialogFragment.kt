package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.justwen.androidnga.ui.compose.classic.ClassicCheckboxRow
import com.justwen.androidnga.ui.compose.classic.ClassicDialogSurface
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.ClassicUnderlineTextField
import gov.anzong.androidnga.R
import gov.anzong.androidnga.common.util.NLog
import gov.anzong.androidnga.util.ToastUtils
import sp.phone.param.PostParam
import sp.phone.task.PostCommentTask

class PostCommentDialogFragment :
    BaseDialogFragment(),
    PostCommentTask.OnPostCommentFinishedListener {

    private var miuix = false
    private var sending by mutableStateOf(false)
    private var commentText by mutableStateOf("")
    private var anonymous by mutableStateOf(false)
    private var invalidLength by mutableStateOf(false)
    private val miuixDialogState = MiuixInputDialogState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        miuix = MiuixInputDialogHost.isMiuixHost(this)
        if (miuix) showsDialog = false
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        if (!miuix) return super.onCreateView(inflater, container, savedInstanceState)
        return MiuixInputDialogHost.createReplyView(this, miuixDialogState, ::sendComment)
    }

    override fun onStart() {
        super.onStart()
        if (miuix) MiuixInputDialogHost.attach(this, miuixDialogState)
    }

    override fun onDestroyView() {
        if (miuix) MiuixInputDialogHost.detach(view)
        super.onDestroyView()
    }

    override fun dismiss() {
        if (miuix) miuixDialogState.requestDismiss() else super.dismiss()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        if (savedInstanceState != null) {
            commentText = savedInstanceState.getString(STATE_COMMENT_TEXT, "")
            anonymous = savedInstanceState.getBoolean(STATE_ANONYMOUS, false)
        }
        invalidLength = false

        return ClassicComposeDialogHost.createDialog(this, softInputResize = true) { dismiss ->
            val focusRequester = remember { FocusRequester() }
            val keyboardController = LocalSoftwareKeyboardController.current

            LaunchedEffect(Unit) {
                withFrameNanos { }
                focusRequester.requestFocus()
                keyboardController?.show()
            }

            ClassicDialogSurface(
                title = stringResource(R.string.post_comment),
                confirmText = stringResource(
                    if (sending) R.string.input_dialog_sending else R.string.input_dialog_send,
                ),
                dismissText = stringResource(android.R.string.cancel),
                confirmEnabled = !sending,
                onConfirm = { onPositiveClick() },
                onDismiss = dismiss,
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ClassicUnderlineTextField(
                            value = commentText,
                            onValueChange = {
                                commentText = it
                                if (invalidLength) invalidLength = false
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = ClassicDimens.spaceSM),
                            fieldModifier = Modifier.focusRequester(focusRequester),
                            placeholder = stringResource(R.string.input_dialog_comment_hint),
                            errorText = if (invalidLength) {
                                stringResource(R.string.input_dialog_comment_length)
                            } else {
                                null
                            },
                            enabled = !sending,
                            singleLine = false,
                            maxLines = 4,
                        )
                        ClassicCheckboxRow(
                            text = stringResource(R.string.anony),
                            checked = anonymous,
                            onCheckedChange = { anonymous = it },
                            enabled = !sending,
                            compact = true,
                            spacing = ClassicDimens.spaceXXS,
                            textStyle = ClassicTextStyles.subtitle.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_COMMENT_TEXT, commentText)
        outState.putBoolean(STATE_ANONYMOUS, anonymous)
        super.onSaveInstanceState(outState)
    }

    override fun onPositiveClick(): Boolean {
        sendComment(commentText, anonymous)
        return false
    }

    private fun sendComment(value: String, anonymous: Boolean): Boolean {
        val currentActivity = activity
        val args = arguments
        if (sending || currentActivity == null || args == null) return false
        if (!InputDialogPolicy.isCommentLengthValid(value)) {
            invalidLength = true
            @Suppress("DEPRECATION")
            ToastUtils.showShortToast("贴条内容长度必须在6~650字节范围内")
            return false
        }
        val tid = args.getInt("tid", 0)
        val pid = args.getInt("pid", 0)
        val fid = args.getInt("fid", 0)
        val anonymode = if (anonymous) 1 else 0
        val prefix = args.getString("prefix")
        sending = true
        PostCommentTask(fid, pid, tid, anonymode, prefix, currentActivity, this).execute(value)
        return true
    }

    override fun OnPostCommentFinished(result: String?, success: Boolean) {
        sending = false
        miuixDialogState.finishRequest()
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
