package gov.anzong.androidnga.ui.notification

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.justwen.androidnga.ui.compose.classic.ClassicAlertDialog
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicEmptyView
import com.justwen.androidnga.ui.compose.classic.ClassicErrorView
import com.justwen.androidnga.ui.compose.classic.ClassicLoadingView
import com.justwen.androidnga.ui.compose.classic.ClassicPullRefreshBox
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.R

@Composable
fun RecentNotificationScreen(
    uiState: NotificationUiState,
    onRefresh: () -> Unit,
    onOpenItem: (RecentNotificationItem) -> Unit,
    onConfirmClear: () -> Unit,
    onDismissClear: () -> Unit,
) {
    val colors = LocalClassicColors.current

    if (uiState.showClearConfirmDialog) {
        ClassicAlertDialog(
            onDismissRequest = onDismissClear,
            confirmText = stringResource(android.R.string.ok),
            onConfirm = onConfirmClear,
            dismissText = stringResource(android.R.string.cancel),
            onDismiss = onDismissClear,
        ) {
            Text(
                text = stringResource(R.string.delete_recentreply_confirm_text),
                color = colors.textPrimary,
                fontSize = 15.sp,
            )
        }
    }

    if (uiState.isInitialLoading) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.windowBackground),
        ) {
            ClassicLoadingView()
        }
        return
    }

    ClassicPullRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier
            .fillMaxSize()
            .background(colors.windowBackground),
    ) {
        if (uiState.items.isEmpty()) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item(key = "empty_or_error") {
                    Box(modifier = Modifier.fillParentMaxSize()) {
                        val errorMessage = uiState.errorMessage
                        if (errorMessage != null) {
                            ClassicErrorView(
                                text = errorMessage,
                                retryText = stringResource(R.string.btn_reload),
                                onRetry = onRefresh,
                            )
                        } else {
                            ClassicEmptyView(text = NotificationViewModel.EMPTY_MESSAGE)
                        }
                    }
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                itemsIndexed(
                    items = uiState.items,
                    key = { index, item -> "${item.tidStr}_${item.pidStr}_$index" },
                ) { index, item ->
                    if (index > 0) {
                        ClassicDivider(horizontalInset = 0.dp)
                    }
                    ClassicNotificationRow(
                        item = item,
                        backgroundColor = colors.rowPrimary,
                        onClick = { onOpenItem(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ClassicNotificationRow(
    item: RecentNotificationItem,
    backgroundColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    val colors = LocalClassicColors.current
    val context = LocalContext.current
    val fallback = painterResource(com.justwen.androidnga.module.message.R.drawable.default_avatar)
    val weight = if (item.isUnread) FontWeight.Bold else FontWeight.Normal
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(backgroundColor)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(item.avatarUrl.takeIf { it.isNotBlank() })
                .diskCachePolicy(CachePolicy.ENABLED)
                .build(),
            contentDescription = null,
            placeholder = fallback,
            error = fallback,
            fallback = fallback,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(4.dp)),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.userName,
                    modifier = Modifier.weight(1f, fill = false),
                    fontSize = 13.sp,
                    fontWeight = weight,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = item.typeText,
                    fontSize = 12.sp,
                    fontWeight = weight,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = item.title,
                fontSize = 15.sp,
                fontWeight = weight,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.timeText.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.timeText,
                    fontSize = 12.sp,
                    fontWeight = weight,
                    color = colors.textDisabled,
                )
            }
        }
    }
}
