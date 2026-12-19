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

private sealed interface ClassicPreferenceDialog {
    data class ListChoice(val item: SettingsItem.Choice) : ClassicPreferenceDialog

    data class TextEdit(val item: SettingsItem.TextInput) : ClassicPreferenceDialog
}

/**
 * Material 3 Compose renderer for Classic settings screens backed by [SettingsSection], sharing
 * the same pure settings schema as [gov.anzong.androidnga.ui.miuix.MiuixPreferenceScreen].
 */
@Composable
internal fun ClassicPreferenceScreen(sections: List<SettingsSection>) {
    val visibleSections = sections.filter { it.items.isNotEmpty() }
    var activeDialog by remember { mutableStateOf<ClassicPreferenceDialog?>(null) }

    activeDialog?.let { dialog ->
        when (dialog) {
            is ClassicPreferenceDialog.ListChoice -> ClassicListChoiceDialog(
                item = dialog.item,
                onDismiss = { activeDialog = null },
                onSelect = { index ->
                    val newValue = dialog.item.values[index]
                    if (newValue != dialog.item.selectedValue) {
                        dialog.item.onValueSelected(newValue)
                    }
                    activeDialog = null
                },
            )

            is ClassicPreferenceDialog.TextEdit -> ClassicTextEditDialog(
                item = dialog.item,
                onDismiss = { activeDialog = null },
                onConfirm = { newText ->
                    dialog.item.onValueCommitted(newText)
                    activeDialog = null
                },
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        items(visibleSections, key = { section -> classicSectionKey(section) }) { section ->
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
                    section.items.forEachIndexed { index, item ->
                        if (index > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                        }
                        ClassicPreferenceRow(
                            item = item,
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

private fun classicSectionKey(section: SettingsSection): String =
    section.title ?: ("rows:" + section.items.joinToString(",") { it.key.ifEmpty { it.title } })

@Composable
private fun ClassicPreferenceRow(
    item: SettingsItem,
    onOpenDialog: (ClassicPreferenceDialog) -> Unit,
) {
    val alpha = if (item.enabled) 1f else 0.45f

    when (item) {
        is SettingsItem.Switch -> {
            val summary = item.summary?.takeIf(String::isNotEmpty)
            val toggle = { newChecked: Boolean ->
                if (item.enabled) {
                    item.onCheckedChange(newChecked)
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = item.enabled) { toggle(!item.checked) }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .alpha(alpha),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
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
                    checked = item.checked,
                    enabled = item.enabled,
                    onCheckedChange = toggle,
                )
            }
        }

        is SettingsItem.Choice -> {
            val summary = item.summary?.takeIf(String::isNotEmpty)
                ?: item.selectedEntry?.takeIf(String::isNotEmpty)
            val handleClick: () -> Unit = {
                if (item.entries.isEmpty() || item.entries.size != item.values.size || item.useCustomDialog) {
                    item.onClick?.invoke()
                } else {
                    onOpenDialog(ClassicPreferenceDialog.ListChoice(item))
                }
            }
            ClassicClickableRow(
                title = item.title,
                summary = summary,
                enabled = item.enabled,
                showChevron = false,
                onClick = handleClick,
            )
        }

        is SettingsItem.TextInput -> {
            val summary = item.summary?.takeIf(String::isNotEmpty)
            val handleClick: () -> Unit = {
                if (item.useCustomDialog) {
                    item.onClick?.invoke()
                } else {
                    onOpenDialog(ClassicPreferenceDialog.TextEdit(item))
                }
            }
            ClassicClickableRow(
                title = item.title,
                summary = summary,
                enabled = item.enabled,
                showChevron = false,
                onClick = handleClick,
            )
        }

        is SettingsItem.Action -> {
            val summary = item.summary?.takeIf(String::isNotEmpty)
            ClassicClickableRow(
                title = item.title,
                summary = summary,
                enabled = item.enabled,
                showChevron = item.showChevron,
                onClick = item.onClick,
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
    item: SettingsItem.Choice,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = item.dialogTitle.ifEmpty { item.title }) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                item.entries.forEachIndexed { index, entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(index) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = index == item.selectedIndex,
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
    item: SettingsItem.TextInput,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var draft by remember(item) { mutableStateOf(item.currentValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = item.dialogTitle.ifEmpty { item.title }) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (!item.dialogMessage.isNullOrEmpty()) {
                    Text(
                        text = item.dialogMessage,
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
