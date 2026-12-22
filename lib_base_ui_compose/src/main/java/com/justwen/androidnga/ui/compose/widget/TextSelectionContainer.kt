package com.justwen.androidnga.ui.compose.widget

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuComponent
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import com.justwen.androidnga.ui.compose.R

internal object TextSelectionWebSearchKey

internal fun isAllowedSelectionMenuComponent(component: TextContextMenuComponent): Boolean =
    component.key == TextContextMenuKeys.CopyKey ||
        component.key == TextContextMenuKeys.SelectAllKey ||
        component.key == TextSelectionWebSearchKey

internal fun joinSelectedTextsForSearch(selectedTexts: List<AnnotatedString>): String =
    selectedTexts.joinToString("\n") { it.text }.trim()

internal fun buildWebSearchIntent(query: String): Intent =
    Intent(Intent.ACTION_WEB_SEARCH).apply {
        putExtra(SearchManager.QUERY, query)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

internal fun launchWebSearch(context: Context, query: String): Boolean =
    try {
        context.startActivity(buildWebSearchIntent(query))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

/**
 * [SelectionContainer] whose native floating selection toolbar keeps only Copy, Select All,
 * and Web Search in fixed order while preserving the system toolbar appearance.
 */
@Composable
fun TextSelectionContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val webSearchLabel = stringResource(R.string.selection_web_search)
    val selectionState = rememberSelectionState()

    SelectionContainer(
        state = selectionState,
        modifier = modifier
            .filterTextContextMenuComponents(::isAllowedSelectionMenuComponent)
            .appendTextContextMenuComponents {
                val query = joinSelectedTextsForSearch(selectionState.selectedTexts)
                if (query.isNotEmpty()) {
                    item(
                        key = TextSelectionWebSearchKey,
                        label = webSearchLabel,
                    ) {
                        if (launchWebSearch(context, query)) {
                            selectionState.clear()
                            close()
                        }
                    }
                }
            },
        content = content,
    )
}
