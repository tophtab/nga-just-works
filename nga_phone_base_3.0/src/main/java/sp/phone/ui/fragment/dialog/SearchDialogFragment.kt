package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.fragment.app.DialogFragment
import com.justwen.androidnga.ui.compose.classic.ClassicCheckboxRow
import com.justwen.androidnga.ui.compose.classic.ClassicDialogSurface
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicInlineRadioOption
import com.justwen.androidnga.ui.compose.classic.ClassicOutlinedTextField
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import gov.anzong.androidnga.R
import sp.phone.common.PhoneConfiguration
import sp.phone.common.UserManagerImpl
import sp.phone.param.ParamKey

class SearchDialogFragment : DialogFragment() {

    private enum class SearchMode {
        TOPIC,
        ALL_TOPIC,
        USER_TOPIC,
        USER_REPLY,
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        return ClassicComposeDialogHost.createDialog(this, softInputResize = true) { dismiss ->
            var query by rememberSaveable { mutableStateOf("") }
            var selectedModeIndex by rememberSaveable { mutableIntStateOf(SearchMode.TOPIC.ordinal) }
            var withContent by rememberSaveable { mutableStateOf(false) }
            val focusRequester = remember { FocusRequester() }
            val mode = SearchMode.entries[selectedModeIndex]
            val showWithContent = mode == SearchMode.TOPIC || mode == SearchMode.ALL_TOPIC

            LaunchedEffect(Unit) {
                withFrameNanos { }
                focusRequester.requestFocus()
            }

            val submitSearch = {
                dismiss()
                handleSearch(query, mode, withContent)
            }

            ClassicDialogSurface(
                title = stringResource(R.string.search_hint),
                confirmText = "搜索",
                dismissText = "取消",
                onConfirm = submitSearch,
                onDismiss = dismiss,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ClassicOutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Search,
                        ),
                        keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester),
                    )
                    if (showWithContent) {
                        Spacer(modifier = Modifier.width(ClassicDimens.spaceSM))
                        ClassicCheckboxRow(
                            text = stringResource(R.string.withcontent),
                            checked = withContent,
                            onCheckedChange = { withContent = it },
                            compact = true,
                            textStyle = ClassicTextStyles.subtitle.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ClassicInlineRadioOption(
                        text = stringResource(R.string.search_topic),
                        selected = mode == SearchMode.TOPIC,
                        onClick = { selectedModeIndex = SearchMode.TOPIC.ordinal },
                    )
                    ClassicInlineRadioOption(
                        text = stringResource(R.string.search_alltopic),
                        selected = mode == SearchMode.ALL_TOPIC,
                        onClick = { selectedModeIndex = SearchMode.ALL_TOPIC.ordinal },
                    )
                    ClassicInlineRadioOption(
                        text = stringResource(R.string.search_user_topic),
                        selected = mode == SearchMode.USER_TOPIC,
                        onClick = { selectedModeIndex = SearchMode.USER_TOPIC.ordinal },
                    )
                    ClassicInlineRadioOption(
                        text = stringResource(R.string.search_user_apply),
                        selected = mode == SearchMode.USER_REPLY,
                        onClick = { selectedModeIndex = SearchMode.USER_REPLY.ordinal },
                    )
                }
            }
        }.apply {
            window?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            )
        }
    }

    private fun handleSearch(inputString: String, mode: SearchMode, withContent: Boolean) {
        when (mode) {
            SearchMode.USER_TOPIC -> searchUserTopic(inputString)
            SearchMode.USER_REPLY -> searchUserReply(inputString)
            SearchMode.TOPIC -> searchTopic(inputString, withContent)
            SearchMode.ALL_TOPIC -> searchAllTopic(inputString, withContent)
        }
    }

    private fun searchUserTopic(inputString: String) {
        val ctx = context ?: return
        val args = arguments
        val targetAuthor = if (inputString.isNotEmpty()) {
            inputString
        } else {
            UserManagerImpl.getInstance().userName
        }
        if (targetAuthor.isEmpty()) return
        val intent = Intent(ctx, PhoneConfiguration.getInstance().topicActivityClass).apply {
            putExtra("fid", args?.getInt("fid", -7) ?: -7)
            putExtra("author", targetAuthor)
            putExtra("authorid", args?.getInt("authorid", 0) ?: 0)
        }
        startActivity(intent)
    }

    private fun searchUserReply(inputString: String) {
        val ctx = context ?: return
        val args = arguments
        val targetAuthor = if (inputString.isNotEmpty()) {
            inputString
        } else {
            UserManagerImpl.getInstance().userName
        }
        if (targetAuthor.isEmpty()) return
        val intent = Intent(ctx, PhoneConfiguration.getInstance().topicActivityClass).apply {
            putExtra(ParamKey.KEY_FID, args?.getInt("fid", -7) ?: -7)
            putExtra(ParamKey.KEY_AUTHOR, targetAuthor)
            putExtra(ParamKey.KEY_SEARCH_POST, 1)
            putExtra(ParamKey.KEY_AUTHOR_ID, args?.getInt("authorid", 0) ?: 0)
        }
        startActivity(intent)
    }

    private fun searchTopic(inputString: String, withContent: Boolean) {
        if (inputString.isEmpty()) return
        val ctx = context ?: return
        val args = arguments
        val intent = Intent(ctx, PhoneConfiguration.getInstance().topicActivityClass).apply {
            if (withContent) {
                putExtra("content", 1)
            }
            putExtra("fid", args?.getInt("fid", -7) ?: -7)
            putExtra("key", inputString)
            putExtra("table", getString(R.string.largesttablenum))
            putExtra("authorid", args?.getInt("authorid", 0) ?: 0)
        }
        startActivity(intent)
    }

    private fun searchAllTopic(inputString: String, withContent: Boolean) {
        if (inputString.isEmpty()) return
        val ctx = context ?: return
        val intent = Intent(ctx, PhoneConfiguration.getInstance().topicActivityClass).apply {
            if (withContent) {
                putExtra("content", 1)
            }
            putExtra("key", inputString)
            putExtra("fidgroup", "user")
            putExtra("table", getString(R.string.largesttablenum))
        }
        startActivity(intent)
    }
}
