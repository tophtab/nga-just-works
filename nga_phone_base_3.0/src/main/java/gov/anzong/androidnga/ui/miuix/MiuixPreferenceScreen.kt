package gov.anzong.androidnga.ui.miuix

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSection
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference

/**
 * Renders [SettingsSection] models with Miuix components.
 */
@Composable
internal fun MiuixPreferenceScreen(
    sections: List<SettingsSection>,
    page: MiuixPageContent,
    onEditText: (SettingsItem.TextInput) -> Unit,
) {
    val visibleSections = sections.filter { it.items.isNotEmpty() }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(page.scrollModifier),
        contentPadding = miuixListPadding(page.padding),
    ) {
        items(visibleSections, key = { section -> sectionKey(section) }) { section ->
            Column {
                if (section.title != null) {
                    SmallTitle(text = section.title)
                } else {
                    Spacer(Modifier.padding(top = 12.dp))
                }
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    section.items.forEach { item ->
                        PreferenceRow(item = item, onEditText = onEditText)
                    }
                }
            }
        }
    }
}

private fun sectionKey(section: SettingsSection): String =
    section.title ?: ("rows:" + section.items.joinToString(",") { it.key.ifEmpty { it.title } })

@Composable
private fun PreferenceRow(
    item: SettingsItem,
    onEditText: (SettingsItem.TextInput) -> Unit,
) {
    when (item) {
        is SettingsItem.Switch -> SwitchPreference(
            title = item.title,
            summary = item.summary?.takeIf(String::isNotEmpty),
            checked = item.checked,
            enabled = item.enabled,
            onCheckedChange = item.onCheckedChange,
        )

        is SettingsItem.Choice -> {
            if (item.entries.isEmpty() || item.entries.size != item.values.size || item.useCustomDialog) {
                ArrowPreference(
                    title = item.title,
                    summary = (item.summary ?: item.selectedEntry)?.takeIf(String::isNotEmpty),
                    enabled = item.enabled,
                    onClick = { item.onClick?.invoke() },
                )
            } else {
                WindowDropdownPreference(
                    title = item.title,
                    items = item.entries,
                    selectedIndex = item.selectedIndex,
                    enabled = item.enabled,
                    onSelectedIndexChange = { idx ->
                        val newVal = item.values[idx]
                        if (newVal != item.selectedValue) {
                            item.onValueSelected(newVal)
                        }
                    },
                )
            }
        }

        is SettingsItem.TextInput -> ArrowPreference(
            title = item.title,
            summary = item.summary?.takeIf(String::isNotEmpty),
            enabled = item.enabled,
            onClick = {
                if (item.useCustomDialog) {
                    item.onClick?.invoke()
                } else {
                    onEditText(item)
                }
            },
        )

        is SettingsItem.Action -> ArrowPreference(
            title = item.title,
            summary = item.summary?.takeIf(String::isNotEmpty),
            enabled = item.enabled,
            onClick = item.onClick,
        )
    }
}
