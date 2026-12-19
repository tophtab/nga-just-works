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
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.TwoStatePreference
import gov.anzong.androidnga.ui.miuix.hasCustomSettingsDialog
import gov.anzong.androidnga.ui.miuix.preferenceSections

private data class ClassicListChoiceDialogState(
    val preference: ListPreference,
    val title: String,
    val entries: List<String>,
    val values: List<String>,
    val selectedIndex: Int,
)

private fun CharSequence?.nonEmpty(): String? = this?.toString()?.takeIf(String::isNotEmpty)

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
 * Material 3 Compose renderer for Classic settings screens backed by [PreferenceGroup], sharing
 * the exact same section grouping and preference objects as [gov.anzong.androidnga.ui.miuix.MiuixPreferenceScreen].
 */
@Composable
internal fun ClassicPreferenceScreen(
    screen: PreferenceGroup?,
    revision: Int,
    onClick: (Preference) -> Unit,
) {
    val sections = remember(screen, revision) {
        if (screen == null) emptyList() else preferenceSections(screen)
    }
    var listDialog by remember { mutableStateOf<ClassicListChoiceDialogState?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) listDialog = null
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    listDialog?.let { dialog ->
        ClassicListChoiceDialog(
            dialog = dialog,
            onDismiss = { listDialog = null },
            onSelect = { index ->
                val pref = dialog.preference
                val newValue = dialog.values[index]
                if (pref.isEnabled && pref.isSelectable && newValue != pref.value && pref.callChangeListener(newValue)) {
                    pref.value = newValue
                }
                listDialog = null
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        itemsIndexed(
            items = sections,
            key = { index, section -> "section:$index:${section.title.orEmpty()}" },
        ) { _, section ->
            ClassicSettingsSection(
                title = section.title,
                modifier = Modifier.padding(bottom = 14.dp),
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
                        onClick = onClick,
                        onOpenListDialog = { listDialog = it },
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
    preference: Preference,
    onClick: (Preference) -> Unit,
    onOpenListDialog: (ClassicListChoiceDialogState) -> Unit,
) {
    val title = preference.title?.toString().orEmpty()
    val enabled = preference.isEnabled
    val interactive = enabled && preference.isSelectable

    when (preference) {
        is TwoStatePreference -> {
            val checked = preference.isChecked
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = checked,
                        enabled = interactive,
                        role = Role.Switch,
                        onValueChange = { newChecked ->
                            if (preference.callChangeListener(newChecked)) {
                                preference.isChecked = newChecked
                            }
                        },
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .alpha(if (enabled) 1f else 0.45f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ClassicRowText(title = title, summary = preference.summary.nonEmpty(), modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = checked,
                    enabled = interactive,
                    onCheckedChange = null,
                )
            }
        }

        is ListPreference -> {
            val entries = preference.entries?.map(CharSequence::toString).orEmpty()
            val values = preference.entryValues?.map(CharSequence::toString).orEmpty()
            ClassicClickableRow(
                title = title,
                summary = preference.entry.nonEmpty() ?: preference.summary.nonEmpty(),
                enabled = enabled,
                selectable = preference.isSelectable,
                showChevron = false,
                onClick = {
                    if (entries.isEmpty() || entries.size != values.size || preference.hasCustomSettingsDialog()) {
                        onClick(preference)
                    } else {
                        onOpenListDialog(
                            ClassicListChoiceDialogState(
                                preference = preference,
                                title = preference.dialogTitle.nonEmpty() ?: title,
                                entries = entries,
                                values = values,
                                selectedIndex = preference.findIndexOfValue(preference.value),
                            ),
                        )
                    }
                },
            )
        }

        else -> ClassicClickableRow(
            title = title,
            summary = preference.summary.nonEmpty(),
            enabled = enabled,
            selectable = preference.isSelectable,
            showChevron = preference.fragment != null,
            onClick = { onClick(preference) },
        )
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
    selectable: Boolean,
    showChevron: Boolean,
    onClick: () -> Unit,
) {
    val rowModifier = if (selectable) {
        Modifier.clickable(enabled = enabled, onClick = onClick)
    } else {
        Modifier
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(rowModifier)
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
    dialog: ClassicListChoiceDialogState,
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
                            .selectable(
                                selected = index == dialog.selectedIndex,
                                role = Role.RadioButton,
                                onClick = { onSelect(index) },
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = index == dialog.selectedIndex,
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
