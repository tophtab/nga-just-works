package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.os.Bundle
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.justwen.androidnga.ui.compose.classic.ClassicDialogSurface
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicOutlinedTextField
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils

/** Classic add-board form. Miuix presentation is selected by BoardSettingsActions. */
class AddBoardDialogFragment : BaseDialogFragment() {

    private enum class ErrorField {
        NONE,
        NAME,
        FID,
    }

    private var onAddBookmarkListener: OnAddBookmarkListener? = null
    private var boardName by mutableStateOf(TextFieldValue(""))
    private var boardFid by mutableStateOf(TextFieldValue(""))
    private var boardStid by mutableStateOf(TextFieldValue(""))
    private var errorField by mutableStateOf(ErrorField.NONE)
    private var errorMessage by mutableStateOf<String?>(null)
    private var focusErrorTick by mutableIntStateOf(0)
    private var submitted = false

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        if (savedInstanceState != null) {
            boardName = TextFieldValue(savedInstanceState.getString(STATE_BOARD_NAME, ""))
            boardFid = TextFieldValue(savedInstanceState.getString(STATE_BOARD_FID, ""))
            boardStid = TextFieldValue(savedInstanceState.getString(STATE_BOARD_STID, ""))
            submitted = savedInstanceState.getBoolean(STATE_BOARD_SUBMITTED)
        }
        return ClassicComposeDialogHost.createDialog(this, softInputResize = true) { dismiss ->
            val nameFocusRequester = remember { FocusRequester() }
            val fidFocusRequester = remember { FocusRequester() }
            val stidFocusRequester = remember { FocusRequester() }

            LaunchedEffect(Unit) {
                withFrameNanos { }
                nameFocusRequester.requestFocus()
            }

            LaunchedEffect(focusErrorTick) {
                if (focusErrorTick > 0) {
                    when (errorField) {
                        ErrorField.NAME -> nameFocusRequester.requestFocus()
                        ErrorField.FID -> fidFocusRequester.requestFocus()
                        ErrorField.NONE -> Unit
                    }
                }
            }

            ClassicDialogSurface(
                title = stringResource(R.string.addfid_title_hint),
                confirmText = stringResource(R.string.board_tools_add),
                dismissText = stringResource(R.string.cancel),
                onConfirm = {
                    if (onPositiveClick()) {
                        dismiss()
                    }
                },
                onDismiss = dismiss,
            ) {
                ClassicOutlinedTextField(
                    value = boardName,
                    onValueChange = {
                        boardName = it
                        if (errorField != ErrorField.NONE) {
                            errorField = ErrorField.NONE
                            errorMessage = null
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(nameFocusRequester)
                        .onFocusChanged { state ->
                            if (state.isFocused && boardName.text.isNotEmpty()) {
                                boardName = boardName.copy(selection = TextRange(0, boardName.text.length))
                            }
                        },
                    label = stringResource(R.string.addfid_dialog_hintA),
                    isError = errorField == ErrorField.NAME,
                    supportingText = if (errorField == ErrorField.NAME && errorMessage != null) {
                        { Text(text = errorMessage.orEmpty()) }
                    } else {
                        null
                    },
                    maxLines = 6,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { fidFocusRequester.requestFocus() },
                    ),
                )
                Spacer(modifier = Modifier.height(ClassicDimens.spaceMD))
                ClassicOutlinedTextField(
                    value = boardFid,
                    onValueChange = {
                        boardFid = it
                        if (errorField != ErrorField.NONE) {
                            errorField = ErrorField.NONE
                            errorMessage = null
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(fidFocusRequester)
                        .onFocusChanged { state ->
                            if (state.isFocused && boardFid.text.isNotEmpty()) {
                                boardFid = boardFid.copy(selection = TextRange(0, boardFid.text.length))
                            }
                        },
                    label = stringResource(R.string.addfid_dialog_hintB),
                    isError = errorField == ErrorField.FID,
                    supportingText = if (errorField == ErrorField.FID && errorMessage != null) {
                        { Text(text = errorMessage.orEmpty()) }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { stidFocusRequester.requestFocus() },
                    ),
                )
                Spacer(modifier = Modifier.height(ClassicDimens.spaceMD))
                ClassicOutlinedTextField(
                    value = boardStid,
                    onValueChange = {
                        boardStid = it
                        if (errorField != ErrorField.NONE) {
                            errorField = ErrorField.NONE
                            errorMessage = null
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(stidFocusRequester)
                        .onFocusChanged { state ->
                            if (state.isFocused && boardStid.text.isNotEmpty()) {
                                boardStid = boardStid.copy(selection = TextRange(0, boardStid.text.length))
                            }
                        },
                    label = stringResource(R.string.add_stid_dialog_hintB),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (onPositiveClick()) {
                                dismiss()
                            }
                        },
                    ),
                )
            }
        }
    }

    override fun onPositiveClick(): Boolean {
        if (submitted) return true
        val name = boardName.text
        val fid = boardFid.text
        val stid = boardStid.text
        val value = BoardSettingsInput.parse(name, fid, stid)
        if (value == null) {
            errorField = if (name.trim().isEmpty()) ErrorField.NAME else ErrorField.FID
            errorMessage = getString(R.string.board_tools_invalid_add)
            focusErrorTick++
            return false
        }
        val listener = onAddBookmarkListener
        if (listener != null) {
            listener.onClick(value.name, value.fid.toString(), value.stid.toString())
        } else if (!BoardSettingsActions.addBoard(name, fid, stid)) {
            if (context != null) {
                ToastUtils.info(getString(R.string.board_tools_write_failed))
            }
            return false
        }
        submitted = true
        return true
    }

    override fun onSaveInstanceState(state: Bundle) {
        state.putString(STATE_BOARD_NAME, boardName.text)
        state.putString(STATE_BOARD_FID, boardFid.text)
        state.putString(STATE_BOARD_STID, boardStid.text)
        state.putBoolean(STATE_BOARD_SUBMITTED, submitted)
        super.onSaveInstanceState(state)
    }

    fun setOnAddBookmarkListener(listener: OnAddBookmarkListener?): AddBoardDialogFragment {
        onAddBookmarkListener = listener
        return this
    }

    fun interface OnAddBookmarkListener {
        fun onClick(name: String, fid: String, stid: String)
    }

    private companion object {
        private const val STATE_BOARD_NAME = "board_name"
        private const val STATE_BOARD_FID = "board_fid"
        private const val STATE_BOARD_STID = "board_stid"
        private const val STATE_BOARD_SUBMITTED = "board_submitted"
    }
}
