package sp.phone.ui.fragment.dialog

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.DialogFragment
import gov.anzong.androidnga.R
import sp.phone.util.ActivityUtils

class GotoDialogFragment : DialogFragment() {

    private var mMaxFloor = 0
    private var mMaxPage = 1
    private var mCanPage = true
    private var mCanFloor = false
    private var mMiuix = false
    private val mMiuixDialogState = MiuixInputDialogState()

    private var mPageMode by mutableStateOf(true)
    private var mInputText by mutableStateOf("")
    private var mInvalid by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        val bundle = arguments ?: Bundle.EMPTY
        mMaxPage = bundle.getInt("page", 1)
        mMaxFloor = bundle.getInt("floor_max", maxOf(0, bundle.getInt("floor", 0) - 1))
        mCanPage = bundle.getBoolean("can_page", mMaxPage > 0)
        mCanFloor = bundle.getBoolean("can_floor", mMaxFloor > 0)
        super.onCreate(savedInstanceState)
        isCancelable = true
        mMiuix = MiuixInputDialogHost.isMiuixHost(this)
        if (mMiuix) {
            // WindowDialog owns the only window; do not create an underlying native dialog.
            showsDialog = false
        } else {
            setStyle(STYLE_NO_FRAME, 0)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        if (!mMiuix) return super.onCreateView(inflater, container, savedInstanceState)
        return MiuixInputDialogHost.createGotoView(
            this,
            mMiuixDialogState,
            mMaxPage,
            mMaxFloor,
            mCanPage,
            mCanFloor,
        ) { page, value ->
            dispatchJumpResult(page, value)
        }
    }

    override fun onStart() {
        super.onStart()
        if (mMiuix) {
            MiuixInputDialogHost.attach(this, mMiuixDialogState)
        } else {
            dialog?.setCanceledOnTouchOutside(true)
        }
    }

    override fun onDestroyView() {
        if (mMiuix) MiuixInputDialogHost.detach(view)
        super.onDestroyView()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        if (savedInstanceState != null) {
            mPageMode = savedInstanceState.getBoolean(STATE_PAGE_MODE, mCanPage)
            mInputText = savedInstanceState.getString(STATE_INPUT_TEXT, defaultInputFor(mPageMode))
        } else {
            mPageMode = mCanPage
            mInputText = defaultInputFor(mPageMode)
        }
        mInvalid = false

        return ClassicComposeDialogHost.createDialog(
            fragment = this,
            cancelable = true,
            softInputResize = true,
        ) { dismiss ->
            val focusRequester = remember { FocusRequester() }
            val minimum = if (mPageMode) 1 else 0
            val maximum = if (mPageMode) maxOf(1, mMaxPage) else maxOf(0, mMaxFloor)

            LaunchedEffect(Unit) {
                withFrameNanos { }
                focusRequester.requestFocus()
            }

            val submit: () -> Unit = {
                val parsed = InputDialogPolicy.parseJump(mInputText, minimum, maximum)
                if (parsed == null) {
                    mInvalid = true
                } else {
                    mInvalid = false
                    dismiss()
                    dispatchJumpResult(mPageMode, parsed)
                }
            }

            ClassicM3DialogCard(
                title = stringResource(R.string.goto_floor_description),
                confirmText = stringResource(android.R.string.ok),
                dismissText = stringResource(android.R.string.cancel),
                onConfirm = submit,
                onDismiss = dismiss,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                ) {
                    ModeOptionRow(
                        label = stringResource(R.string.input_dialog_page),
                        selected = mPageMode,
                        enabled = mCanPage,
                        onSelect = { selectMode(true) },
                    )
                    ModeOptionRow(
                        label = stringResource(R.string.input_dialog_floor),
                        selected = !mPageMode,
                        enabled = mCanFloor,
                        onSelect = { selectMode(false) },
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = mInputText,
                    onValueChange = {
                        mInputText = it
                        if (mInvalid) mInvalid = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    label = { Text(text = stringResource(R.string.input_dialog_jump_hint)) },
                    singleLine = true,
                    isError = mInvalid,
                    supportingText = {
                        Text(
                            text = if (mInvalid) {
                                stringResource(R.string.input_dialog_jump_invalid)
                            } else {
                                stringResource(R.string.input_dialog_jump_range, minimum, maximum)
                            },
                        )
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { submit() },
                    ),
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_PAGE_MODE, mPageMode)
        outState.putString(STATE_INPUT_TEXT, mInputText)
        super.onSaveInstanceState(outState)
    }

    private fun selectMode(page: Boolean) {
        mPageMode = page
        mInvalid = false
        mInputText = defaultInputFor(page)
    }

    private fun defaultInputFor(page: Boolean): String {
        return (if (page) maxOf(1, mMaxPage) else maxOf(0, mMaxFloor)).toString()
    }

    @Suppress("DEPRECATION")
    private fun dispatchJumpResult(page: Boolean, value: Int): Boolean {
        val target = targetFragment ?: return false
        val intent = Intent()
        if (page) {
            intent.putExtra("page", value)
        } else {
            intent.putExtra("floor", value)
        }
        target.onActivityResult(ActivityUtils.REQUEST_CODE_JUMP_PAGE, Activity.RESULT_OK, intent)
        return true
    }

    private companion object {
        private const val STATE_PAGE_MODE = "goto_page_mode"
        private const val STATE_INPUT_TEXT = "goto_input_text"
    }
}

@androidx.compose.runtime.Composable
private fun ModeOptionRow(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
        )
    }
}
