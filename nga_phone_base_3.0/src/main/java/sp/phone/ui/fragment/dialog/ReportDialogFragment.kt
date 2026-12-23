package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.DialogFragment
import com.justwen.androidnga.ui.compose.classic.ClassicDialogSurface
import com.justwen.androidnga.ui.compose.classic.ClassicOutlinedTextField
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.http.OnHttpCallBack
import sp.phone.task.ReportTask

/**
 * @author Justwen
 */
class ReportDialogFragment : DialogFragment() {

    private var mMiuix = false
    private val mMiuixDialogState = MiuixInputDialogState()
    private var mReason by mutableStateOf("")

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
        return MiuixInputDialogHost.createTextView(this, mMiuixDialogState) { value ->
            report(value)
            true
        }
    }

    override fun onStart() {
        super.onStart()
        if (mMiuix) MiuixInputDialogHost.attach(this, mMiuixDialogState)
    }

    override fun onDestroyView() {
        if (mMiuix) MiuixInputDialogHost.detach(view)
        super.onDestroyView()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        if (savedInstanceState != null) {
            mReason = savedInstanceState.getString(STATE_REASON, "")
        }

        return ClassicComposeDialogHost.createDialog(this, softInputResize = true) { dismiss ->
            val focusRequester = remember { FocusRequester() }

            LaunchedEffect(Unit) {
                withFrameNanos { }
                focusRequester.requestFocus()
            }

            ClassicDialogSurface(
                title = stringResource(R.string.reportdialog_description),
                confirmText = stringResource(android.R.string.ok),
                dismissText = stringResource(android.R.string.cancel),
                onConfirm = {
                    report(mReason)
                    dismiss()
                },
                onDismiss = dismiss,
            ) {
                ClassicOutlinedTextField(
                    value = mReason,
                    onValueChange = { mReason = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    label = stringResource(R.string.input_dialog_report_reason),
                    minLines = 3,
                    maxLines = 6,
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_REASON, mReason)
        super.onSaveInstanceState(outState)
    }

    private fun report(value: CharSequence) {
        val args = arguments ?: return
        val tid = args.getInt("tid", 0)
        val pid = args.getInt("pid", 0)
        val query = HashMap<String, String>().apply {
            put("__lib", "log_post")
            put("__act", "report")
            put("__output", "8")
            put("charset", "gbk")
        }
        val field = HashMap<String, String>().apply {
            put("__output", "8")
            put("__lib", "log_post")
            put("__act", "report")
            put("charset", "gbk")
            put("pid", pid.toString())
            put("tid", tid.toString())
            put("info", value.toString())
        }
        val task = ReportTask()
        task.pos(query, field, object : OnHttpCallBack<String> {
            override fun onError(text: String?) {
                ToastUtils.error(text)
            }

            override fun onSuccess(data: String) {
                ToastUtils.success(data)
            }
        })
    }

    private companion object {
        private const val STATE_REASON = "report_reason"
    }
}
