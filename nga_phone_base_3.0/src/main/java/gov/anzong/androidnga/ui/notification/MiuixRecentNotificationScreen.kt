package gov.anzong.androidnga.ui.notification

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.justwen.androidnga.ui.compose.miuix.MiuixCardHorizontalMargin
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixLoading
import com.justwen.androidnga.ui.compose.miuix.MiuixMessage
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.MiuixPullToRefresh
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import gov.anzong.androidnga.R
import sp.phone.view.rememberLoadingTip
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MiuixRecentNotificationScreen(
    page: MiuixPageContent,
    uiState: NotificationUiState,
    onRefresh: () -> Unit,
    onOpenItem: (RecentNotificationItem) -> Unit,
    onConfirmClear: () -> Unit,
    onDismissClear: () -> Unit,
) {
    MiuixConfirmationDialog(
        show = uiState.showClearConfirmDialog,
        title = null,
        message = stringResource(R.string.delete_recentreply_confirm_text),
        confirmText = stringResource(android.R.string.ok),
        cancelText = stringResource(android.R.string.cancel),
        onConfirm = onConfirmClear,
        onNegative = onDismissClear,
        onCancel = onDismissClear,
        emphasizeMessage = true,
    )

    MiuixPullToRefresh(
        page = page,
        isRefreshing = uiState.isRefreshing,
        onRefresh = onRefresh,
    ) {
        val rowKeys = remember(uiState.items) { notificationRowKeys(uiState.items) }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(page.scrollModifier),
            contentPadding = miuixListPadding(page.padding, extraBottom = 24.dp),
        ) {
            when {
                uiState.isInitialLoading -> {
                    item(key = "miuix-notification-loading") {
                        MiuixLoading(
                            modifier = Modifier.fillParentMaxSize(),
                            tipText = rememberLoadingTip(),
                        )
                    }
                }

                uiState.items.isEmpty() -> {
                    item(key = "miuix-notification-empty") {
                        if (uiState.errorMessage != null) {
                            MiuixMessage(
                                text = uiState.errorMessage,
                                actionText = stringResource(R.string.btn_reload),
                                onAction = onRefresh,
                                modifier = Modifier.fillParentMaxSize(),
                            )
                        } else {
                            Box(Modifier.fillParentMaxSize().padding(horizontal = 24.dp), Alignment.Center) {
                                Text(
                                    text = NotificationViewModel.EMPTY_MESSAGE,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                else -> {
                    item(key = "miuix-notification-top-gap") {
                        Box(Modifier.padding(top = 12.dp))
                    }
                    itemsIndexed(
                        items = uiState.items,
                        key = { index, _ -> rowKeys[index] },
                    ) { _, item ->
                        Card(
                            modifier = Modifier
                                .padding(horizontal = MiuixCardHorizontalMargin)
                                .padding(bottom = 10.dp),
                        ) {
                            MiuixNotificationRow(
                                item = item,
                                onClick = { onOpenItem(item) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiuixNotificationRow(
    item: RecentNotificationItem,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val fallback = painterResource(com.justwen.androidnga.module.message.R.drawable.default_avatar)
    val secondaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val headlineWeight = if (item.isUnread) FontWeight.Bold else FontWeight.Normal

    BasicComponent(
        onClick = onClick,
        startAction = {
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
                    .squircleClip(20.dp),
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.userName,
                modifier = Modifier.weight(1f, fill = false),
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = headlineWeight,
                color = MiuixTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = item.typeText,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Normal,
                color = secondaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = item.title,
            modifier = Modifier.padding(top = 4.dp),
            style = MiuixTheme.textStyles.headline1,
            fontWeight = headlineWeight,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.timeText.isNotEmpty()) {
            Text(
                text = item.timeText,
                modifier = Modifier.padding(top = 4.dp),
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Normal,
                color = secondaryColor,
            )
        }
    }
}
