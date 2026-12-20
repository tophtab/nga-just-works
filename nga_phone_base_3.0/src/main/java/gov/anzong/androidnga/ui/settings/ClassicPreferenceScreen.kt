package gov.anzong.androidnga.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

private sealed interface ClassicPreferenceDialog {
    data class ListChoice(val item: SettingsItem.Choice) : ClassicPreferenceDialog

    data class TextEdit(val item: SettingsItem.TextInput) : ClassicPreferenceDialog
}

@Composable
internal fun ClassicSettingsSection(
    title: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier) {
        if (!title.isNullOrEmpty()) {
            Text(
                text = title,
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
            content = content,
        )
    }
}

/**
 * Material 3 Compose renderer for Classic settings screens backed by [SettingsSection], sharing
 * the same pure settings schema as [gov.anzong.androidnga.ui.miuix.MiuixPreferenceScreen].
 */
@Composable
internal fun ClassicPreferenceScreen(sections: List<SettingsSection>) {
    val visibleSections = sections.filter { it.items.isNotEmpty() }
    var activeDialog by remember { mutableStateOf<ClassicPreferenceDialog?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) activeDialog = null
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    activeDialog?.let { dialog ->
        when (dialog) {
            is ClassicPreferenceDialog.ListChoice -> ClassicListChoiceDialog(
                item = dialog.item,
                onDismiss = { activeDialog = null },
                onSelect = { index ->
                    val newValue = dialog.item.values[index]
                    if (dialog.item.enabled && newValue != dialog.item.selectedValue) {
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
        itemsIndexed(
            items = visibleSections,
            key = { index, section -> "section:$index:${section.title.orEmpty()}" },
        ) { _, section ->
            ClassicSettingsSection(
                title = section.title,
                modifier = Modifier.padding(bottom = 14.dp),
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
        item(key = "classic_pref_bottom_spacer") {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ClassicPreferenceRow(
    item: SettingsItem,
    onOpenDialog: (ClassicPreferenceDialog) -> Unit,
) {
    when (item) {
        is SettingsItem.Switch -> {
            val summary = item.summary?.takeIf(String::isNotEmpty)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = item.checked,
                        enabled = item.enabled,
                        role = Role.Switch,
                        onValueChange = item.onCheckedChange,
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .alpha(if (item.enabled) 1f else 0.45f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ClassicRowText(
                    title = item.title,
                    summary = summary,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = item.checked,
                    enabled = item.enabled,
                    onCheckedChange = null,
                )
            }
        }

        is SettingsItem.Choice -> {
            val summary = item.summary?.takeIf(String::isNotEmpty)
                ?: item.selectedEntry?.takeIf(String::isNotEmpty)
            ClassicClickableRow(
                title = item.title,
                summary = summary,
                enabled = item.enabled,
                showChevron = false,
                onClick = {
                    if (item.entries.isEmpty() || item.entries.size != item.values.size || item.useCustomDialog) {
                        item.onClick?.invoke()
                    } else {
                        onOpenDialog(ClassicPreferenceDialog.ListChoice(item))
                    }
                },
            )
        }

        is SettingsItem.TextInput -> {
            val summary = item.summary?.takeIf(String::isNotEmpty)
            ClassicClickableRow(
                title = item.title,
                summary = summary,
                enabled = item.enabled,
                showChevron = false,
                onClick = {
                    if (item.useCustomDialog) {
                        item.onClick?.invoke()
                    } else {
                        onOpenDialog(ClassicPreferenceDialog.TextEdit(item))
                    }
                },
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
private fun ClassicRowText(
    title: String,
    summary: String?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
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
        ClassicRowText(title = title, summary = summary, modifier = Modifier.weight(1f))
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
                            .selectable(
                                selected = index == item.selectedIndex,
                                role = Role.RadioButton,
                                onClick = { onSelect(index) },
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = index == item.selectedIndex,
                            onClick = null,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = entry, style = MaterialTheme.typography.bodyLarge)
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
