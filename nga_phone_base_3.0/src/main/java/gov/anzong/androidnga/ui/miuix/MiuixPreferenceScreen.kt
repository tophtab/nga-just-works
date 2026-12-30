package gov.anzong.androidnga.ui.miuix

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixControlIconButton
import com.justwen.androidnga.ui.compose.miuix.MiuixListCardItem
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.MiuixUiScale
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import com.justwen.androidnga.ui.compose.miuix.glassControlsEnabled
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import com.justwen.androidnga.ui.compose.miuix.miuixMenuBackdrop
import gov.anzong.androidnga.R
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSearchBarState
import gov.anzong.androidnga.ui.settings.SettingsSection
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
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

// Filtering can remove a whole group. Never use its visible index as the identity of a row.
// Labels distinguish blank or shared preference keys, and only exact duplicates need an ordinal.
internal fun preferenceRowKeys(sections: List<SettingsSection>): List<List<String>> {
    val occurrences = mutableMapOf<String, Int>()
    return sections.map { section ->
        val group = section.title.orEmpty()
        section.items.map { item ->
            val id = "${group.length}:$group${item.key.length}:${item.key}${item.title}"
            val ordinal = occurrences[id] ?: 0
            occurrences[id] = ordinal + 1
            "setting:$ordinal:$id"
        }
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
    val visibleSections = remember(sections) { sections.filter { it.items.isNotEmpty() } }
    val rowKeys = remember(visibleSections) { preferenceRowKeys(visibleSections) }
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
                // A section is one visual card, not one composition unit.
                visibleSections.forEachIndexed { sectionIndex, section ->
                    val items = section.items
                    // The appearance chooser owns a separate switch card, not the top corners of the group below.
                    val preview = (items.firstOrNull() as? SettingsItem.Choice)?.inlineDarkMode != null
                    val firstRow = if (preview) 1 else 0
                    itemsIndexed(
                        items = items,
                        key = { index, _ -> rowKeys[sectionIndex][index] },
                        contentType = { _, item -> item::class },
                    ) { index, item ->
                        if (index == 0 && preview) {
                            if (item.categoryLabel != null) section.title?.let { SmallTitle(text = it) }
                            else Spacer(Modifier.height(12.dp))
                        } else if (index == firstRow) {
                            if (section.title != null && (!preview || item.categoryLabel == null)) {
                                SmallTitle(text = section.title)
                            } else {
                                Spacer(Modifier.height(if (sectionIndex == 0 && searchBar != null) 4.dp else 12.dp))
                            }
                        }
                        if (item is SettingsItem.Choice && item.inlineDarkMode != null) {
                            MiuixDarkModePreference(item)
                        } else {
                            MiuixListCardItem(index - firstRow, items.size - firstRow) {
                                PreferenceRow(item = item, onEditText = onEditText)
                            }
                        }
                        if (index == items.lastIndex) Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MiuixSettingStartIcon(icon: ImageVector, key: String) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MiuixTheme.colorScheme.onSurface,
        modifier = Modifier
            .padding(end = 14.dp)
            .size(24.dp)
            .testTag("miuix-setting-icon-$key"),
    )
}

@Composable
private fun PreferenceRow(
    item: SettingsItem,
    onEditText: (SettingsItem.TextInput) -> Unit,
) {
    val startAction: (@Composable () -> Unit)? = item.icon?.let { icon ->
        { MiuixSettingStartIcon(icon, item.key) }
    }
    when (item) {
        is SettingsItem.Switch -> SwitchPreference(
            title = item.title,
            summary = item.summary?.takeIf(String::isNotEmpty),
            checked = item.checked,
            startAction = startAction,
            enabled = item.enabled,
            onCheckedChange = item.onCheckedChange,
        )

        is SettingsItem.Choice -> {
            if (item.key == PreferenceKey.KEY_MIUIX_UI_SCALE) {
                InterfaceScalePreference(item)
            } else if (item.entries.isEmpty() || item.entries.size != item.values.size || item.useCustomDialog) {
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
                        enabled = item.enabled, startAction = startAction, onSelectedIndexChange = select,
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

@Composable
private fun InterfaceScalePreference(item: SettingsItem.Choice) {
    val range = MiuixUiScale.range
    var draft by remember(item.selectedValue) { mutableFloatStateOf(item.selectedValue.toFloat()) }
    fun commit(percent: Int) {
        draft = percent.toFloat()
        item.onValueSelected(percent.toString())
    }
    // Resize on release, not beneath the finger while the slider is still moving.
    SliderPreference(
        title = item.title,
        value = draft,
        enabled = item.enabled,
        valueRange = range.first.toFloat()..range.last.toFloat(),
        showKeyPoints = true,
        keyPoints = remember { range.step(10).map(Int::toFloat) },
        magnetThreshold = .01f,
        onValueChange = { draft = it },
        onValueChangeFinished = { commit(draft.roundToInt()) },
        endActions = {
            // The icon already has a 48dp hit target. Keep 4dp at the edge without shortening the track.
            Row(Modifier.offset(x = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${draft.roundToInt()}%",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
                IconButton(
                    onClick = { commit(MiuixUiScale.DEFAULT) },
                    enabled = item.enabled,
                    minWidth = 48.dp,
                    minHeight = 48.dp,
                ) {
                    Icon(
                        imageVector = NgaSymbolIcons.Refresh,
                        contentDescription = stringResource(R.string.miuix_size_reset, item.title),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
    )
}
