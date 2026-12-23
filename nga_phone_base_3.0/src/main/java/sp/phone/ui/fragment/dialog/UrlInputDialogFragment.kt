package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.fragment.app.Fragment
import com.justwen.androidnga.ui.compose.classic.ClassicDialogSurface
import com.justwen.androidnga.ui.compose.classic.ClassicOutlinedTextField
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.activity.ArticleListActivity
import gov.anzong.androidnga.activity.TopicListActivity

/** One URL navigation owner shared by the classic form and the Miuix settings sheet. */
class UrlInputDialogFragment : BaseDialogFragment() {

    private var urlValue by mutableStateOf(TextFieldValue(""))
    private var errorMessage by mutableStateOf<String?>(null)
    private var focusErrorTick by mutableIntStateOf(0)
    private var submitted = false

    override fun onPositiveClick(): Boolean {
        if (submitted) return true
        val url = urlValue.text
        if (BoardUrlInput.parse(url) == null) {
            errorMessage = getString(
                if (url.trim().isEmpty()) {
                    R.string.board_tools_empty_url
                } else {
                    R.string.board_tools_invalid_url
                },
            )
            focusErrorTick++
            return false
        }
        if (!openUrl(this, url)) {
            errorMessage = getString(R.string.board_tools_navigation_failed)
            return false
        }
        submitted = true
        return true
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val initial = if (savedInstanceState == null) {
            readClipboard(requireContext())
        } else {
            savedInstanceState.getString(STATE_BOARD_URL, "")
        }
        urlValue = TextFieldValue(
            text = initial,
            selection = TextRange(0, initial.length),
        )
        submitted = savedInstanceState?.getBoolean(STATE_BOARD_URL_SUBMITTED) == true

        return ClassicComposeDialogHost.createDialog(this, softInputResize = true) { dismiss ->
            val focusRequester = remember { FocusRequester() }

            LaunchedEffect(Unit) {
                withFrameNanos { }
                focusRequester.requestFocus()
            }

            LaunchedEffect(focusErrorTick) {
                if (focusErrorTick > 0) {
                    focusRequester.requestFocus()
                }
            }

            val submit = {
                if (onPositiveClick()) {
                    dismiss()
                }
            }

            ClassicDialogSurface(
                title = stringResource(R.string.board_tools_url_title),
                confirmText = stringResource(android.R.string.ok),
                dismissText = stringResource(android.R.string.cancel),
                onConfirm = submit,
                onDismiss = dismiss,
            ) {
                ClassicOutlinedTextField(
                    value = urlValue,
                    onValueChange = {
                        urlValue = it
                        if (errorMessage != null) {
                            errorMessage = null
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged { state ->
                            if (state.isFocused && urlValue.text.isNotEmpty()) {
                                urlValue = urlValue.copy(selection = TextRange(0, urlValue.text.length))
                            }
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
                                if (event.type == KeyEventType.KeyUp) {
                                    submit()
                                }
                                true
                            } else {
                                false
                            }
                        },
                    label = stringResource(R.string.addfid_dialog_url),
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { msg ->
                        { Text(text = msg) }
                    },
                    maxLines = 6,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = { submit() },
                        onDone = { submit() },
                    ),
                )
            }
        }
    }

    override fun onSaveInstanceState(state: Bundle) {
        state.putString(STATE_BOARD_URL, urlValue.text)
        state.putBoolean(STATE_BOARD_URL_SUBMITTED, submitted)
        super.onSaveInstanceState(state)
    }

    companion object {
        private const val STATE_BOARD_URL = "board_url"
        private const val STATE_BOARD_URL_SUBMITTED = "board_url_submitted"

        /** Keeps the existing Activity and URI contracts; parsing itself is independent of Android. */
        fun openUrl(fragment: Fragment, url: String): Boolean {
            val target = BoardUrlInput.parse(url)
            if (target == null || !fragment.isAdded || fragment.context == null) return false
            val intent = Intent(
                fragment.requireContext(),
                if (target.destination == BoardUrlInput.Destination.BOARD) {
                    TopicListActivity::class.java
                } else {
                    ArticleListActivity::class.java
                },
            )
            intent.data = Uri.parse(Utils.getNGAHost() + target.path)
            return try {
                fragment.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }

        /** Preserve clipboard prefill without assuming a clip exists or accessing it during recreation. */
        fun readClipboard(context: Context): String {
            return try {
                val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                if (manager == null || !manager.hasPrimaryClip()) return ""
                val clip = manager.primaryClip
                if (clip == null || clip.itemCount == 0) return ""
                clip.getItemAt(0).text?.toString().orEmpty()
            } catch (_: SecurityException) {
                ""
            }
        }
    }
}
