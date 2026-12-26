package gov.anzong.androidnga.ui.miuix

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixControlIconButton
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.glassControlsEnabled
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import com.justwen.androidnga.ui.compose.miuix.miuixMenuBackdrop
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSearchBarState
import gov.anzong.androidnga.ui.settings.SettingsSection
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MiuixSettingsSearchBar(
    searchBar: SettingsSearchBarState,
) {
    var searchExpanded by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(searchBar.clearFocusTrigger) {
        if (searchBar.clearFocusTrigger > 0) {
            searchExpanded = false
            focusManager.clearFocus()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.displayCutout.union(WindowInsets.navigationBars)
                    .only(WindowInsetsSides.Horizontal),
            )
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
    ) {
        InputField(
            query = searchBar.query,
            onQueryChange = searchBar.onQueryChange,
            onSearch = { focusManager.clearFocus() },
            expanded = searchExpanded,
            onExpandedChange = { searchExpanded = it },
            label = searchBar.placeholder,
            leadingIcon = {
                Icon(
                    imageVector = NgaSymbolIcons.Search,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceContainerHigh,
                    modifier = Modifier
                        .padding(start = 14.dp, end = 8.dp)
                        .size(18.dp),
                )
            },
            trailingIcon = if (searchBar.query.isNotEmpty()) {
                {
                    MiuixControlIconButton(
                        onClick = { searchBar.onQueryChange("") },
                        minWidth = 40.dp,
                        minHeight = 40.dp,
                    ) {
                        Icon(
                            imageVector = NgaSymbolIcons.Clear,
                            contentDescription = "清除",
                            tint = MiuixTheme.colorScheme.onSurfaceContainerHigh,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            } else {
                null
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Renders [SettingsSection] models with Miuix components.
 */
@Composable
internal fun MiuixPreferenceScreen(
    sections: List<SettingsSection>,
    page: MiuixPageContent,
    searchBar: SettingsSearchBarState? = null,
    pageKey: String = "default",
    onEditText: (SettingsItem.TextInput) -> Unit,
) {
    val visibleSections = sections.filter { it.items.isNotEmpty() }
    key(pageKey) {
        val listState = rememberLazyListState()
        val normalizedQuery = searchBar?.query?.trim().orEmpty()
        LaunchedEffect(normalizedQuery) {
            listState.scrollToItem(0)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(page.scrollModifier),
            contentPadding = miuixListPadding(page.padding),
        ) {
            if (searchBar != null && searchBar.query.isNotBlank() && visibleSections.isEmpty()) {
                item(key = "settings_search_empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = searchBar.emptyMessage,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = visibleSections,
                    key = { index, section -> "$index:${sectionKey(section)}" },
                ) { sectionIndex, section ->
                    Column {
                        if (section.title != null) {
                            SmallTitle(text = section.title)
                        } else {
                            Spacer(Modifier.padding(top = if (sectionIndex == 0 && searchBar != null) 4.dp else 12.dp))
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
    }
}

private fun sectionKey(section: SettingsSection): String =
    section.title ?: ("rows:" + section.items.joinToString(",") { it.key.ifEmpty { it.title } })

@Composable
private fun MiuixSettingStartIcon(icon: ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MiuixTheme.colorScheme.onSurface,
        modifier = Modifier
            .padding(end = 14.dp)
            .size(22.dp),
    )
}

@Composable
private fun PreferenceRow(
    item: SettingsItem,
    onEditText: (SettingsItem.TextInput) -> Unit,
) {
    val startAction: (@Composable () -> Unit)? = item.icon?.let { icon ->
        { MiuixSettingStartIcon(icon) }
    }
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
                    startAction = startAction,
                    enabled = item.enabled,
                    onClick = { item.onClick?.invoke() },
                )
            } else {
                val select: (Int) -> Unit = { index ->
                    val value = item.values[index]
                    if (value != item.selectedValue) item.onValueSelected(value)
                }
                if (glassControlsEnabled) {
                    GlassDropdownPreference(
                        title = item.title, items = item.entries, selectedIndex = item.selectedIndex,
                        enabled = item.enabled, startAction = startAction, onSelectedIndexChange = select,
                        backdrop = miuixMenuBackdrop, renderInRootScaffold = false,
                    )
                } else {
                    WindowDropdownPreference(
                        title = item.title, items = item.entries, selectedIndex = item.selectedIndex,
                        enabled = item.enabled, onSelectedIndexChange = select,
                    )
                }
            }
        }

        is SettingsItem.TextInput -> ArrowPreference(
            title = item.title,
            summary = item.summary?.takeIf(String::isNotEmpty),
            startAction = startAction,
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
            startAction = startAction,
            enabled = item.enabled,
            onClick = item.onClick,
        )
    }
}
