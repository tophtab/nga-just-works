package gov.anzong.androidnga.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.justwen.androidnga.ui.compose.classic.ClassicAlertDialog
import com.justwen.androidnga.ui.compose.classic.ClassicDialogBodyText
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicOutlinedTextField
import com.justwen.androidnga.ui.compose.classic.ClassicRadioOptionRow
import com.justwen.androidnga.ui.compose.classic.ClassicSectionHeader
import com.justwen.androidnga.ui.compose.classic.ClassicSwitch
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.expressivePresetColorScheme
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import gov.anzong.androidnga.common.PreferenceKey

private sealed interface ClassicPreferenceDialog {
    data class ListChoice(val item: SettingsItem.Choice) : ClassicPreferenceDialog

    data class TextEdit(val item: SettingsItem.TextInput) : ClassicPreferenceDialog
}

@Composable
internal fun ClassicSettingsSection(
    title: String?,
    modifier: Modifier = Modifier,
    showTopDivider: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (showTopDivider) {
            ClassicDivider(horizontalInset = 0.dp)
        }
        if (!title.isNullOrEmpty()) {
            ClassicSectionHeader(
                text = title,
                modifier = Modifier.padding(
                    start = ClassicDimens.spaceLG,
                    end = ClassicDimens.spaceLG,
                    top = ClassicDimens.spaceLG,
                    bottom = ClassicDimens.spaceSM,
                ),
            )
        }
        content()
    }
}

/**
 * Classic flat AndroidX-Preference style Compose renderer backed by [SettingsSection],
 * sharing the same pure settings schema as [gov.anzong.androidnga.ui.miuix.MiuixPreferenceScreen].
 */
@Composable
internal fun ClassicPreferenceScreen(
    sections: List<SettingsSection>,
    searchBar: SettingsSearchBarState? = null,
    pageKey: String = "default",
) {
    val colors = LocalClassicColors.current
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
    LaunchedEffect(pageKey) {
        activeDialog = null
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

    val expressive = isExpressiveComposition
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.windowBackground),
    ) {
        if (searchBar != null) {
            ClassicSettingsSearchBar(searchBar = searchBar, expressive = expressive)
        }
        key(pageKey) {
            val listState = rememberLazyListState()
            val normalizedQuery = searchBar?.query?.trim().orEmpty()
            LaunchedEffect(normalizedQuery) {
                listState.scrollToItem(0)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    top = if (expressive) 4.dp else 0.dp,
                    bottom = if (expressive) 24.dp else 16.dp,
                ),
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
                                style = ClassicTextStyles.subtitle,
                                color = colors.textSecondary,
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = visibleSections,
                        key = { index, section -> "section:$index:${section.title.orEmpty()}" },
                    ) { sectionIndex, section ->
                        if (expressive) {
                            ExpressiveSettingsSection(
                                title = section.title,
                                items = section.items,
                                onOpenDialog = { activeDialog = it },
                            )
                        } else {
                            ClassicSettingsSection(
                                title = section.title,
                                showTopDivider = sectionIndex > 0,
                            ) {
                                section.items.forEach { item ->
                                    ClassicPreferenceRow(
                                        item = item,
                                        onOpenDialog = { activeDialog = it },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicSettingsSearchBar(
    searchBar: SettingsSearchBarState,
    expressive: Boolean,
) {
    val colors = LocalClassicColors.current
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(searchBar.clearFocusTrigger) {
        if (searchBar.clearFocusTrigger > 0) {
            focusManager.clearFocus()
        }
    }
    val shape = if (expressive) ExpressiveShapes.pill else RoundedCornerShape(8.dp)
    val containerColor = if (expressive) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        colors.editorBackground
    }
    val barModifier = Modifier
        .fillMaxWidth()
        .padding(
            horizontal = if (expressive) 12.dp else ClassicDimens.spaceLG,
            vertical = ClassicDimens.spaceSM,
        )
        .clip(shape)
        .background(containerColor)
        .then(
            if (expressive) Modifier else Modifier.border(1.dp, colors.divider, shape),
        )
        .clickable { focusRequester.requestFocus() }
        .heightIn(min = if (expressive) 48.dp else 44.dp)
        .padding(start = 14.dp, end = if (searchBar.query.isNotEmpty()) 4.dp else 14.dp)

    Row(
        modifier = barModifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        BasicTextField(
            value = searchBar.query,
            onValueChange = searchBar.onQueryChange,
            singleLine = true,
            textStyle = ClassicTextStyles.itemTitle.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester)
                .padding(vertical = 10.dp),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (searchBar.query.isEmpty()) {
                        Text(
                            text = searchBar.placeholder,
                            style = ClassicTextStyles.itemTitle,
                            color = colors.textSecondary,
                        )
                    }
                    inner()
                }
            },
        )
        if (searchBar.query.isNotEmpty()) {
            IconButton(
                onClick = { searchBar.onQueryChange("") },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "清除",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ExpressiveSettingsSection(
    title: String?,
    items: List<SettingsItem>,
    onOpenDialog: (ClassicPreferenceDialog) -> Unit,
) {
    val colors = LocalClassicColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        if (!title.isNullOrEmpty()) {
            ClassicSectionHeader(
                text = title,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items.forEachIndexed { index, item ->
                Surface(
                    shape = ExpressiveShapes.segmentedItem(index, items.size),
                    color = colors.rowPrimary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ClassicPreferenceRow(
                        item = item,
                        onOpenDialog = onOpenDialog,
                    )
                }
            }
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
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .alpha(if (item.enabled) 1f else 0.45f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ClassicRowText(
                    title = item.title,
                    summary = summary,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(12.dp))
                ClassicSwitch(
                    checked = item.checked,
                    onCheckedChange = null,
                    enabled = item.enabled,
                )
            }
        }

        is SettingsItem.Choice -> {
            val summary = item.summary?.takeIf(String::isNotEmpty)
                ?: item.selectedEntry?.takeIf(String::isNotEmpty)
            val isColorScheme = isExpressiveComposition && item.key == PreferenceKey.KEY_EXPRESSIVE_COLOR_SCHEME
            ClassicClickableRow(
                title = item.title,
                summary = summary,
                enabled = item.enabled,
                icon = item.icon,
                trailing = if (isColorScheme) {
                    { ExpressivePaletteSwatch(presetKey = item.selectedValue) }
                } else {
                    null
                },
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
                icon = item.icon,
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
                icon = item.icon,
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
    val colors = LocalClassicColors.current
    Column(modifier = modifier) {
        Text(
            text = title,
            style = ClassicTextStyles.itemTitle,
            color = colors.textPrimary,
        )
        if (summary != null) {
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = summary,
                style = ClassicTextStyles.subtitle,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun ClassicClickableRow(
    title: String,
    summary: String?,
    enabled: Boolean,
    icon: ImageVector? = null,
    showChevron: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = ClassicDimens.spaceLG, vertical = ClassicDimens.spaceLG)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            if (expressive) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(ClassicDimens.spaceLG))
            }
        }
        ClassicRowText(title = title, summary = summary, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Spacer(modifier = Modifier.width(12.dp))
            trailing()
        } else if (showChevron) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ExpressivePaletteSwatch(presetKey: String?) {
    val isDark = LocalClassicColors.current.isDark
    val preview = remember(presetKey, isDark) { expressivePresetColorScheme(presetKey, isDark) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(preview.primary, preview.primaryContainer, preview.tertiaryContainer).forEach { color ->
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(0.75.dp, preview.outlineVariant, CircleShape),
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
    val isColorScheme = isExpressiveComposition && item.key == PreferenceKey.KEY_EXPRESSIVE_COLOR_SCHEME
    ClassicAlertDialog(
        onDismissRequest = onDismiss,
        title = item.dialogTitle.ifEmpty { item.title },
        dismissText = stringResource(android.R.string.cancel),
        onDismiss = onDismiss,
    ) {
        item.entries.forEachIndexed { index, entry ->
            if (isColorScheme) {
                val selected = index == item.selectedIndex
                val scheme = MaterialTheme.colorScheme
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(ExpressiveShapes.itemCard)
                        .background(if (selected) scheme.secondaryContainer else scheme.surfaceContainerLow)
                        .clickable { onSelect(index) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry,
                        color = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    ExpressivePaletteSwatch(presetKey = item.values.getOrNull(index))
                }
            } else {
                ClassicRadioOptionRow(
                    text = entry,
                    selected = index == item.selectedIndex,
                    onClick = { onSelect(index) },
                    labelSpacing = ClassicDimens.spaceMD,
                    modifier = Modifier.padding(vertical = ClassicDimens.spaceSM),
                )
            }
        }
    }
}

@Composable
private fun ClassicTextEditDialog(
    item: SettingsItem.TextInput,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val colors = LocalClassicColors.current
    var draft by remember(item) { mutableStateOf(item.currentValue) }
    ClassicAlertDialog(
        onDismissRequest = onDismiss,
        title = item.dialogTitle.ifEmpty { item.title },
        confirmText = stringResource(android.R.string.ok),
        onConfirm = { onConfirm(draft) },
        dismissText = stringResource(android.R.string.cancel),
        onDismiss = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (!item.dialogMessage.isNullOrEmpty()) {
                ClassicDialogBodyText(
                    text = item.dialogMessage,
                    style = ClassicTextStyles.subtitle,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(bottom = ClassicDimens.spaceMD),
                )
            }
            ClassicOutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
            )
        }
    }
}
