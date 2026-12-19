package gov.anzong.androidnga.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.TwoStatePreference
import gov.anzong.androidnga.ui.miuix.PreferenceSection
import gov.anzong.androidnga.ui.miuix.hasCustomSettingsDialog
import gov.anzong.androidnga.ui.miuix.preferenceSections

private sealed interface ClassicPreferenceDialog {
    data class ListChoice(
        val preference: ListPreference,
        val title: String,
        val entries: List<String>,
        val values: List<String>,
        val selectedIndex: Int,
    ) : ClassicPreferenceDialog

    data class TextEdit(
        val preference: EditTextPreference,
        val title: String,
        val message: String?,
        val initialValue: String,
    ) : ClassicPreferenceDialog
}

/**
 * Material 3 Compose renderer for Classic settings screens backed by [PreferenceGroup], sharing
 * the exact same section grouping and preference objects as [gov.anzong.androidnga.ui.miuix.MiuixPreferenceScreen].
 */
@Composable
internal fun ClassicPreferenceScreen(
    screen: PreferenceGroup?,
    revision: Int,
    onClick: (Preference) -> Unit,
) {
    @Suppress("UNUSED_VARIABLE") val observed = revision
    val sections = if (screen == null) emptyList() else preferenceSections(screen)
    var activeDialog by remember { mutableStateOf<ClassicPreferenceDialog?>(null) }

    activeDialog?.let { dialog ->
        when (dialog) {
            is ClassicPreferenceDialog.ListChoice -> ClassicListChoiceDialog(
                dialog = dialog,
                onDismiss = { activeDialog = null },
                onSelect = { index ->
                    val newValue = dialog.values[index]
                    if (newValue != dialog.preference.value && dialog.preference.callChangeListener(newValue)) {
                        dialog.preference.value = newValue
                    }
                    activeDialog = null
                },
            )

            is ClassicPreferenceDialog.TextEdit -> ClassicTextEditDialog(
                dialog = dialog,
                onDismiss = { activeDialog = null },
                onConfirm = { newText ->
                    if (dialog.preference.callChangeListener(newText)) {
                        dialog.preference.text = newText
                    }
                    activeDialog = null
                },
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        items(sections, key = { section -> classicSectionKey(section) }) { section ->
            Column(modifier = Modifier.padding(bottom = 14.dp)) {
                if (!section.title.isNullOrEmpty()) {
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                    )
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                ) {
                    section.rows.forEachIndexed { index, preference ->
                        if (index > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                        }
                        ClassicPreferenceRow(
                            preference = preference,
                            revision = revision,
                            onClick = onClick,
                            onOpenDialog = { activeDialog = it },
                        )
                    }
                }
            }
        }
        item(key = "classic_pref_bottom_spacer") {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

private fun classicSectionKey(section: PreferenceSection): String =
    section.title ?: ("rows:" + section.rows.joinToString(",") { it.key ?: it.title?.toString().orEmpty() })

@Composable
private fun ClassicPreferenceRow(
    preference: Preference,
    revision: Int,
    onClick: (Preference) -> Unit,
    onOpenDialog: (ClassicPreferenceDialog) -> Unit,
) {
    @Suppress("UNUSED_VARIABLE") val observed = revision
    val title = preference.title?.toString().orEmpty()
    val enabled = preference.isEnabled
    val alpha = if (enabled) 1f else 0.45f

    when (preference) {
        is TwoStatePreference -> {
            val summary = preference.summary?.toString()?.takeIf(String::isNotEmpty)
            val checked = preference.isChecked
            val toggle = { newChecked: Boolean ->
                if (enabled && preference.callChangeListener(newChecked)) {
                    preference.isChecked = newChecked
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled) { toggle(!checked) }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .alpha(alpha),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (summary != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = checked,
                    enabled = enabled,
                    onCheckedChange = toggle,
                )
            }
        }

        is ListPreference -> {
            val entries = preference.entries?.map(CharSequence::toString).orEmpty()
            val values = preference.entryValues?.map(CharSequence::toString).orEmpty()
            val selected = preference.findIndexOfValue(preference.value).coerceAtLeast(0)
            val summary = preference.entry?.toString()?.takeIf(String::isNotEmpty)
                ?: preference.summary?.toString()?.takeIf(String::isNotEmpty)
            val handleClick: () -> Unit = {
                if (entries.isEmpty() || entries.size != values.size || preference.hasCustomSettingsDialog()) {
                    onClick(preference)
                } else {
                    onOpenDialog(
                        ClassicPreferenceDialog.ListChoice(
                            preference = preference,
                            title = preference.dialogTitle?.toString()?.takeIf(String::isNotEmpty) ?: title,
                            entries = entries,
                            values = values,
                            selectedIndex = selected,
                        ),
                    )
                }
            }
            ClassicClickableRow(
                title = title,
                summary = summary,
                enabled = enabled,
                showChevron = false,
                onClick = handleClick,
            )
        }

        is EditTextPreference -> {
            val summary = preference.summary?.toString()?.takeIf(String::isNotEmpty)
            val handleClick: () -> Unit = {
                if (preference.hasCustomSettingsDialog()) {
                    onClick(preference)
                } else {
                    onOpenDialog(
                        ClassicPreferenceDialog.TextEdit(
                            preference = preference,
                            title = preference.dialogTitle?.toString()?.takeIf(String::isNotEmpty) ?: title,
                            message = preference.dialogMessage?.toString()?.takeIf(String::isNotEmpty),
                            initialValue = preference.text.orEmpty(),
                        ),
                    )
                }
            }
            ClassicClickableRow(
                title = title,
                summary = summary,
                enabled = enabled,
                showChevron = false,
                onClick = handleClick,
            )
        }

        else -> {
            val summary = preference.summary?.toString()?.takeIf(String::isNotEmpty)
            ClassicClickableRow(
                title = title,
                summary = summary,
                enabled = enabled,
                showChevron = preference.fragment != null,
                onClick = { onClick(preference) },
            )
        }
    }
}

@Composable
private fun ClassicClickableRow(
    title: String,
    summary: String?,
    enabled: Boolean,
    showChevron: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (summary != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (showChevron) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ClassicListChoiceDialog(
    dialog: ClassicPreferenceDialog.ListChoice,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = dialog.title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                dialog.entries.forEachIndexed { index, entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(index) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = index == dialog.selectedIndex,
                            onClick = { onSelect(index) },
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = entry,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun ClassicTextEditDialog(
    dialog: ClassicPreferenceDialog.TextEdit,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var draft by remember(dialog) { mutableStateOf(dialog.initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = dialog.title) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (!dialog.message.isNullOrEmpty()) {
                    Text(
                        text = dialog.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(draft) }) {
                Text(text = stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.cancel))
            }
        },
    )
}
