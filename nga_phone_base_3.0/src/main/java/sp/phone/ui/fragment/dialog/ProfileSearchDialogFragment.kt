package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import gov.anzong.androidnga.R
import sp.phone.common.PhoneConfiguration

class ProfileSearchDialogFragment : BaseDialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        return ClassicComposeDialogHost.createDialog(this, softInputResize = true) { dismiss ->
            var query by rememberSaveable { mutableStateOf("") }
            var searchByName by rememberSaveable { mutableStateOf(true) }
            val focusRequester = remember { FocusRequester() }

            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
            }

            val submitSearch = {
                dismiss()
                handleSearch(query, searchByName)
            }

            ClassicM3DialogCard(
                title = stringResource(R.string.profile_search_hint),
                confirmText = "查看",
                dismissText = "取消",
                onConfirm = submitSearch,
                onDismiss = dismiss,
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Search,
                    ),
                    keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                ) {
                    ProfileSearchModeOption(
                        label = stringResource(R.string.profilesearch_name),
                        selected = searchByName,
                        onSelect = { searchByName = true },
                        modifier = Modifier.weight(1f),
                    )
                    ProfileSearchModeOption(
                        label = stringResource(R.string.profilesearch_id),
                        selected = !searchByName,
                        onSelect = { searchByName = false },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    private fun handleSearch(rawInput: String, searchByName: Boolean) {
        val inputString = rawInput.trim().replace("\n", "")
        if (inputString.isEmpty()) {
            return
        }
        if (searchByName) {
            searchName(inputString)
        } else {
            searchId(inputString)
        }
    }

    private fun searchName(inputString: String) {
        val ctx = context ?: return
        val intent = Intent(ctx, PhoneConfiguration.getInstance().profileActivityClass).apply {
            putExtra("mode", "username")
            putExtra("username", inputString)
        }
        startActivity(intent)
    }

    private fun searchId(inputString: String) {
        val ctx = context ?: return
        val intent = Intent(ctx, PhoneConfiguration.getInstance().profileActivityClass).apply {
            putExtra("mode", "uid")
            putExtra("uid", inputString)
        }
        startActivity(intent)
    }
}

@Composable
private fun ProfileSearchModeOption(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
