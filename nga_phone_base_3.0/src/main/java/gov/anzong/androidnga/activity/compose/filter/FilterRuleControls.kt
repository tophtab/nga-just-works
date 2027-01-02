package gov.anzong.androidnga.activity.compose.filter

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicOutlinedTextField
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import com.justwen.androidnga.ui.compose.miuix.MiuixAddButton
import com.justwen.androidnga.ui.compose.miuix.MiuixControlIconButton
import com.justwen.androidnga.ui.compose.miuix.MiuixControlTextButton
import com.justwen.androidnga.ui.compose.miuix.MiuixListCardItem
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import com.justwen.androidnga.ui.compose.miuix.isMiuixComposition
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixProgress
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SearchClearButton
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

@Composable
internal fun RuleToolbar(
    users: Boolean, book: RuleBook, onKind: (Boolean) -> Unit,
    onSearch: () -> Unit, onManage: () -> Unit, refresh: (() -> Unit)?,
) {
    val labels = listOf(stringResource(R.string.filter_users, book.users.size), stringResource(R.string.filter_words, book.words.size))
    val hasEntries = (if (users) book.users else book.words).isNotEmpty()
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isMiuixComposition) {
            TabRowWithContour(
                tabs = labels, selectedTabIndex = if (users) 0 else 1, onTabSelected = { onKind(it == 0) },
                modifier = Modifier.weight(1f), maxWidth = 420.dp,
            )
        } else {
            val colors = LocalClassicColors.current
            val scheme = MaterialTheme.colorScheme
            val expressive = isExpressiveComposition
            Row(Modifier.weight(1f).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                labels.forEachIndexed { index, label ->
                    val selected = users == (index == 0)
                    val shape = if (expressive) ExpressiveShapes.pill else ClassicShapes.chip
                    val fill = if (expressive) {
                        if (selected) scheme.secondaryContainer else scheme.surfaceContainer
                    } else if (selected) colors.accent.copy(alpha = 0.13f) else colors.surface
                    val ink = if (expressive && selected) scheme.onSecondaryContainer
                        else if (selected) colors.accent else colors.textSecondary
                    Box(Modifier.weight(1f).clip(shape).background(fill)
                        .selectable(selected, role = Role.Tab) { onKind(index == 0) }
                        .heightIn(min = 44.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        Text(label, color = ink, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            style = if (expressive) MaterialTheme.typography.labelLarge else ClassicTextStyles.subtitle,
                            textAlign = TextAlign.Center)
                    }
                }
            }
        }
        if (hasEntries) RuleIcon(stringResource(R.string.filter_search), Icons.Default.Search, { NgaSymbolIcons.Search }, onSearch)
        if (refresh != null) RuleIcon(stringResource(R.string.filter_refresh), Icons.Default.Refresh, { NgaSymbolIcons.Refresh }, refresh)
        else if (hasEntries) RuleIcon(stringResource(R.string.filter_manage), Icons.Default.Edit, { NgaSymbolIcons.Edit }, onManage)
    }
}

@Composable
private fun RuleIcon(label: String, image: ImageVector, symbol: () -> ImageVector, action: () -> Unit) {
    if (isMiuixComposition) {
        MiuixControlIconButton(onClick = action) { MiuixIcon(symbol(), label, Modifier.size(24.dp), tint = MiuixTheme.colorScheme.onSurface) }
    } else IconButton(onClick = action) { Icon(image, label, tint = LocalClassicColors.current.textSecondary) }
}

@Composable
internal fun RuleAddButton(users: Boolean, onAdd: () -> Unit) {
    val add = stringResource(R.string.filter_add)
    if (isMiuixComposition) MiuixAddButton(onAdd, add)
    else {
        val classic = LocalClassicColors.current
        val expressive = isExpressiveComposition
        val scheme = MaterialTheme.colorScheme
        ExtendedFloatingActionButton(
            onClick = onAdd,
            shape = if (expressive) ExpressiveShapes.fab else ClassicShapes.chip,
            containerColor = if (expressive) scheme.primaryContainer else classic.toolbarBackground,
            contentColor = if (expressive) scheme.onPrimaryContainer else classic.toolbarText,
        ) {
            Icon(Icons.Default.Add, add)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(if (users) R.string.filter_add_user else R.string.filter_add_word))
        }
    }
}

@Composable
internal fun RuleNote(text: String) {
    val space = Modifier.fillMaxWidth().padding(horizontal = if (isMiuixComposition) 28.dp else 16.dp, vertical = 8.dp)
    if (isMiuixComposition) MiuixText(text, space, style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    else Text(text, space, color = LocalClassicColors.current.textSecondary,
        style = if (isExpressiveComposition) MaterialTheme.typography.bodySmall else ClassicTextStyles.meta)
}

@Composable
internal fun RuleMessage(text: String, help: String? = null, loading: Boolean = false, retry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        if (loading) {
            if (isMiuixComposition) MiuixProgress(size = 28.dp)
            else CircularProgressIndicator(Modifier.size(28.dp), color = LocalClassicColors.current.accent)
        }
        if (isMiuixComposition) {
            MiuixText(text, style = MiuixTheme.textStyles.headline1, color = MiuixTheme.colorScheme.onBackground)
            if (help != null) MiuixText(help, style = MiuixTheme.textStyles.body2, textAlign = TextAlign.Center,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        } else {
            Text(text, style = if (isExpressiveComposition) MaterialTheme.typography.titleMedium else ClassicTextStyles.itemTitleMedium,
                color = LocalClassicColors.current.textPrimary)
            if (help != null) Text(help, style = ClassicTextStyles.subtitle, textAlign = TextAlign.Center,
                color = LocalClassicColors.current.textSecondary)
        }
        if (retry != null) RuleAction(stringResource(R.string.filter_retry), retry)
    }
}

@Composable
private fun RuleAction(text: String, action: () -> Unit, enabled: Boolean = true, destructive: Boolean = false) {
    if (isMiuixComposition) MiuixControlTextButton(text, action, enabled = enabled, minHeight = 44.dp,
        insideMargin = PaddingValues(horizontal = 12.dp), destructive = destructive)
    else TextButton(onClick = action, enabled = enabled) {
        val colors = LocalClassicColors.current
        Text(text, color = if (!enabled) colors.textDisabled else if (destructive) colors.error else colors.accent)
    }
}

@Composable
internal fun SelectionBar(count: Int, total: Int, onCancel: () -> Unit, onSelectAll: () -> Unit, onRemove: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        RuleAction(stringResource(R.string.filter_cancel), onCancel)
        RuleAction(stringResource(if (count == total) R.string.filter_none else R.string.filter_all), onSelectAll, total > 0)
        RuleAction(stringResource(R.string.filter_selected, count), onRemove, count > 0, destructive = true)
    }
}

@Composable
internal fun RuleSearch(users: Boolean, query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val hint = stringResource(if (users) R.string.filter_search_user else R.string.filter_search_word)
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isMiuixComposition) {
            InputField(query = query, onQueryChange = onQuery, onSearch = { focus.clearFocus() }, expanded = true,
                onExpandedChange = { if (!it) onClose() }, label = hint,
                modifier = Modifier.weight(1f).semantics { contentDescription = hint },
                trailingIcon = {
                    if (query.isNotEmpty()) SearchClearButton({ onQuery("") }, Modifier.size(40.dp), stringResource(R.string.filter_clear))
                })
        } else {
            val field = remember { FocusRequester() }
            ClassicOutlinedTextField(query, onQuery,
                Modifier.weight(1f).focusRequester(field).semantics { contentDescription = hint }, singleLine = true,
                placeholder = hint, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Default.Close, stringResource(R.string.filter_clear))
                } })
            LaunchedEffect(field) { field.requestFocus() }
        }
        RuleAction(stringResource(R.string.filter_cancel), onClose)
    }
}

@Composable
internal fun RuleRow(
    entry: RuleEntry, index: Int, count: Int, local: Boolean, checked: Boolean?,
    onSelect: () -> Unit, onRemove: () -> Unit, onOpen: (() -> Unit)?,
) {
    val user = entry.uid != null
    val title = entry.text.ifBlank { if (user) "UID ${entry.uid}" else stringResource(R.string.filter_empty_legacy) }
    val summary = when {
        user -> entry.uid.takeIf { it.isNotEmpty() && entry.text.isNotBlank() }?.let { "UID $it" }
        !local -> null
        entry.text.isEmpty() -> stringResource(R.string.filter_empty_warning)
        FilterSnapshot.containsRegexMetaChar(entry.text) -> {
            val valid = remember(entry.text) { try { Pattern.compile(entry.text); true } catch (_: PatternSyntaxException) { false } }
            stringResource(if (valid) R.string.filter_regex else R.string.filter_invalid_word)
        }
        else -> null
    }
    val openLabel = stringResource(if (user) R.string.filter_open_profile else R.string.filter_edit_word)
    val manage = stringResource(R.string.filter_manage)
    val actions = when {
        checked != null -> Modifier.toggleable(checked, role = Role.Checkbox) { onSelect() }
        onOpen != null -> Modifier.combinedClickable(onClickLabel = openLabel, onClick = onOpen,
            onLongClickLabel = if (local) manage else null, onLongClick = if (local) onSelect else null)
        else -> Modifier
    }
    val remove: @Composable () -> Unit = {
        val description = stringResource(R.string.filter_remove_one, title)
        if (isMiuixComposition) {
            MiuixControlIconButton(onClick = onRemove, minWidth = 48.dp, minHeight = 48.dp) {
                MiuixIcon(NgaSymbolIcons.Delete, description, Modifier.size(22.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        } else IconButton(onClick = onRemove) {
            Icon(Icons.Default.Delete, description, Modifier.size(20.dp), tint = LocalClassicColors.current.textSecondary)
        }
    }
    if (isMiuixComposition) {
        MiuixListCardItem(index, count) {
            if (checked != null) CheckboxPreference(title = title, summary = summary, checked = checked, onCheckedChange = { onSelect() })
            else BasicComponent(modifier = actions.heightIn(min = 56.dp), title = title, summary = summary,
                startAction = if (user) ({ UserInitial(title) }) else null,
                insideMargin = PaddingValues(start = 16.dp, end = if (local) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
                endActions = if (local) ({ remove() }) else null)
        }
    } else {
        val colors = LocalClassicColors.current
        val expressive = isExpressiveComposition
        val surface = if (expressive) Modifier.padding(horizontal = 12.dp, vertical = 1.dp)
            .clip(ExpressiveShapes.segmentedItem(index, count))
            .background(if (checked == true) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
        else Modifier.background(if (checked == true) colors.rowAlternate else colors.rowPrimary)
        Column(Modifier.fillMaxWidth().then(surface)) {
            Row(Modifier.fillMaxWidth().then(actions).heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (checked != null) Checkbox(checked, null, Modifier.padding(end = 12.dp))
                else if (expressive && user) {
                    UserInitial(title)
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                    Text(title, color = colors.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        style = if (expressive) MaterialTheme.typography.titleMedium else ClassicTextStyles.itemTitle)
                    if (summary != null) Text(summary, style = ClassicTextStyles.meta, color = colors.textSecondary)
                }
                if (local && checked == null) remove()
            }
            if (!expressive && index != count - 1) ClassicDivider(horizontalInset = 16.dp)
        }
    }
}
/** Use the stored label only. A list of blocked users must not require profile lookups. */
@Composable
private fun UserInitial(title: String) {
    val initial = remember(title) {
        val text = title.trimStart()
        text.substring(0, text.offsetByCodePoints(0, 1))
    }
    val miuix = isMiuixComposition
    val color = if (miuix) MiuixTheme.colorScheme.primary else MaterialTheme.colorScheme.onTertiaryContainer
    val fill = if (miuix) color.copy(alpha = 0.10f) else MaterialTheme.colorScheme.tertiaryContainer
    Box(Modifier.size(38.dp).background(fill, CircleShape).clearAndSetSemantics {}, Alignment.Center) {
        if (miuix) MiuixText(initial, style = MiuixTheme.textStyles.body1, color = color, maxLines = 1)
        else Text(initial, style = MaterialTheme.typography.titleSmall, color = color, maxLines = 1)
    }
}
