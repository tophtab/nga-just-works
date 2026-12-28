package com.justwen.androidnga.ui.compose.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Horizontal margin HyperOS settings/list cards keep from the screen edge. */
val MiuixCardHorizontalMargin = 12.dp

/** A rounded HyperOS card holding a group of rows, with the standard outer margins. */
@Composable
fun MiuixGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier
            .padding(horizontal = MiuixCardHorizontalMargin)
            .padding(bottom = 12.dp),
    ) {
        MiuixButtonSurface(onGray = false, content = content)
    }
}

/** Centered loading indicator for initial page loads, with an optional loading tip below. */
@Composable
fun MiuixLoading(
    modifier: Modifier = Modifier,
    tipText: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        InfiniteProgressIndicator(color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        if (!tipText.isNullOrBlank()) {
            Text(
                text = tipText,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.body2,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

/** Centered message with an optional retry action, for empty and error states. */
@Composable
fun MiuixMessage(
    text: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body1,
            textAlign = TextAlign.Center,
        )
        if (actionText != null && onAction != null) {
            MiuixControlTextButton(
                text = actionText,
                onClick = onAction,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

@Composable
private fun MiuixPagingFeedback(text: String, retryText: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = text,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body2,
            textAlign = TextAlign.Center,
        )
        MiuixControlTextButton(text = retryText, onClick = onRetry)
    }
}

/**
 * HyperOS pull-to-refresh for a Miuix page body, bound to the page's collapsing top app bar.
 * [isRefreshing] stays hoisted by the caller; the indicator sits below the top app bar.
 */
@Composable
fun MiuixPullToRefresh(
    page: MiuixPageContent,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    PullToRefresh(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        pullToRefreshState = rememberPullToRefreshState(),
        // Indicator only: no "Pull down to refresh" / "Release to refresh" captions.
        refreshTexts = emptyList(),
        topAppBarScrollBehavior = page.scrollBehavior,
        contentPadding = PaddingValues(top = page.padding.calculateTopPadding() + 12.dp),
        modifier = modifier.fillMaxSize(),
        content = content,
    )
}

/**
 * Paged list on a Miuix page: HyperOS pull-to-refresh, card-grouped rows, and loading/error
 * states driven by the paging load state.
 */
@Composable
fun <T : Any> MiuixPagingList(
    page: MiuixPageContent,
    items: LazyPagingItems<T>,
    errorText: String,
    emptyText: String,
    retryText: String,
    appendErrorText: String,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    /** Extra bottom space so the last item clears a floating action button. */
    bottomClearance: Dp = 12.dp,
    itemContent: @Composable (T) -> Unit,
) {
    val refreshState = items.loadState.refresh
    val count = items.itemCount
    val isRefreshing = refreshState is LoadState.Loading && count > 0
    PullToRefresh(
        isRefreshing = isRefreshing,
        onRefresh = { items.refresh() },
        pullToRefreshState = rememberPullToRefreshState(),
        // Indicator only: no "Pull down to refresh" / "Release to refresh" captions.
        refreshTexts = emptyList(),
        topAppBarScrollBehavior = page.scrollBehavior,
        contentPadding = PaddingValues(top = page.padding.calculateTopPadding() + 12.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .then(page.scrollModifier),
            contentPadding = miuixListPadding(page.padding, extraBottom = bottomClearance),
        ) {
            when {
                count == 0 && refreshState is LoadState.Loading -> {
                    item(key = "miuix-initial-loading") {
                        MiuixLoading(
                            modifier = Modifier.fillParentMaxSize()
                                .padding(top = page.padding.calculateTopPadding()),
                        )
                    }
                }
                count == 0 && refreshState is LoadState.Error -> {
                    item(key = "miuix-initial-error") {
                        MiuixMessage(
                            text = errorText,
                            actionText = retryText,
                            onAction = { items.retry() },
                            modifier = Modifier.fillParentMaxSize()
                                .padding(top = page.padding.calculateTopPadding()),
                        )
                    }
                }
                count == 0 -> {
                    item(key = "miuix-empty") {
                        MiuixMessage(
                            text = emptyText,
                            modifier = Modifier.fillParentMaxSize()
                                .padding(top = page.padding.calculateTopPadding()),
                        )
                    }
                }
                else -> {
                    item(key = "miuix-top-gap") { Box(Modifier.padding(top = 12.dp)) }
                    if (refreshState is LoadState.Error) {
                        item(key = "miuix-refresh-error") {
                            MiuixPagingFeedback(errorText, retryText) { items.retry() }
                        }
                    }
                    items(count) { index ->
                        val item = items[index] ?: return@items
                        // One Miuix card per item, separated by spacing, like HyperOS list cards.
                        Card(
                            modifier = Modifier
                                .padding(horizontal = MiuixCardHorizontalMargin)
                                .padding(bottom = 10.dp),
                        ) {
                            itemContent(item)
                        }
                    }
                    when (items.loadState.append) {
                        is LoadState.Loading -> item(key = "miuix-append-loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                InfiniteProgressIndicator(color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                        }
                        is LoadState.Error -> item(key = "miuix-append-error") {
                            MiuixPagingFeedback(appendErrorText, retryText) { items.retry() }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

/**
 * One row of a card-grouped list. Rows of the same list are drawn as a single continuous card:
 * only the first and last rows round their outer corners, as in HyperOS lists.
 */
@Composable
fun MiuixListCardItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val top = if (index == 0) CardDefaults.CornerRadius else 0.dp
    val bottom = if (index == count - 1) CardDefaults.CornerRadius else 0.dp
    Box(
        modifier = modifier
            .padding(horizontal = MiuixCardHorizontalMargin)
            .miuixCardSegment(top, bottom),
    ) {
        MiuixButtonSurface(onGray = false) { CardContentColor(content) }
    }
}

/** Adds standard bottom spacing after a group of card rows inside a LazyColumn. */
fun LazyListScope.miuixGroupGap(key: String) {
    item(key = key) { Box(Modifier.padding(bottom = 12.dp)) }
}
