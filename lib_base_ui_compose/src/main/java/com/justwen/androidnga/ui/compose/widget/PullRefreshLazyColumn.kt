package com.justwen.androidnga.ui.compose.widget

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.Text
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import com.justwen.androidnga.ui.compose.R

@Composable
fun <T : Any> LazyColumnEx(
    columnItem: @Composable (T) -> Unit,
    lazyPagingItems: LazyPagingItems<T>,
    emptyText: String,
    errorText: String,
    appendErrorText: String,
    retryText: String,
) {
    val count = lazyPagingItems.itemCount
    val refreshState = lazyPagingItems.loadState.refresh
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        when {
            count == 0 && refreshState is LoadState.Loading -> {
                item(key = "paging-initial-loading") { CircularProgressIndicatorView() }
            }
            count == 0 && refreshState is LoadState.Error -> {
                item(key = "paging-initial-error") {
                    ErrorIndicatorView(errorText, retryText) { lazyPagingItems.retry() }
                }
            }
            count == 0 -> {
                item(key = "paging-empty") { PagingMessageView(emptyText) }
            }
            else -> {
                if (refreshState is LoadState.Error) {
                    item(key = "paging-refresh-error") {
                        PagingFeedbackRow(errorText, retryText) { lazyPagingItems.retry() }
                    }
                }
                items(count) { index ->
                    val data = lazyPagingItems[index] ?: return@items
                    columnItem(data)
                    DividerView()
                }
                when (lazyPagingItems.loadState.append) {
                    is LoadState.Loading -> item(key = "paging-append-loading") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = com.justwen.androidnga.ui.compose.theme.PrimaryGreen,
                                strokeWidth = 3.dp,
                            )
                        }
                    }
                    is LoadState.Error -> item(key = "paging-append-error") {
                        PagingFeedbackRow(appendErrorText, retryText) { lazyPagingItems.retry() }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
fun DividerView() {
    Divider(
        modifier = Modifier.padding(
            start = dimensionResource(id = R.dimen.topic_list_item_padding),
            end = dimensionResource(id = R.dimen.topic_list_item_padding)
        ),
        color = Color(0xFFC4BEAE),
        thickness = 0.5.dp
    )
}

@Composable
private fun LazyItemScope.CircularProgressIndicatorView() {
    Box(
        modifier = Modifier.fillParentMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(70.dp),
            color = com.justwen.androidnga.ui.compose.theme.PrimaryGreen,
            strokeWidth = 6.dp
        )
    }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun <T : Any> PullRefreshColumn(
    columnItem: @Composable (T) -> Unit,
    lazyPagingItems: LazyPagingItems<T>,
    emptyText: String,
    errorText: String,
    appendErrorText: String,
    retryText: String,
    onRefresh: () -> Unit,
) {
    val refreshing = lazyPagingItems.loadState.refresh is LoadState.Loading && lazyPagingItems.itemCount > 0
    val state = rememberPullRefreshState(refreshing = refreshing, onRefresh = onRefresh)

    Box(
        modifier = Modifier
            .pullRefresh(state = state)
            .fillMaxSize(),
    ) {
        LazyColumnEx(
            columnItem = columnItem,
            lazyPagingItems = lazyPagingItems,
            emptyText = emptyText,
            errorText = errorText,
            appendErrorText = appendErrorText,
            retryText = retryText,
        )
        PullRefreshIndicator(refreshing, state, Modifier.align(Alignment.TopCenter))
    }
}

/** Classic pages use a dark primary even at night. Inherit the hosting Surface's text color. */
@Composable
fun ClassicRetryAction(text: String, onRetry: () -> Unit) {
    Box(
        modifier = Modifier
            .clickable(role = Role.Button, onClick = onRetry)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, textDecoration = TextDecoration.Underline)
    }
}

@Composable
private fun LazyItemScope.ErrorIndicatorView(errorText: String, retryText: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillParentMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = errorText)
        ClassicRetryAction(retryText, onRetry)
    }
}

@Composable
private fun LazyItemScope.PagingMessageView(text: String) {
    Box(
        modifier = Modifier.fillParentMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text)
    }
}

@Composable
private fun PagingFeedbackRow(text: String, retryText: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = text)
        ClassicRetryAction(retryText, onRetry)
    }
}
