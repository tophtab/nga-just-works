package com.justwen.androidnga.module.message.list

import android.text.TextUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import com.justwen.androidnga.core.data.MessageThreadPageInfo
import com.justwen.androidnga.module.message.R
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.widget.PullRefreshColumn

/** Default (classic Compose) private-message list. Rendering only. */
@Composable
internal fun MessageListScreen(
    items: LazyPagingItems<MessageThreadPageInfo>,
    onOpen: (MessageThreadPageInfo) -> Unit,
) {
    PullRefreshColumn(
        columnItem = { MessageListItem(messageInfo = it, onOpen = onOpen) },
        lazyPagingItems = items,
        emptyText = stringResource(R.string.message_list_empty),
        errorText = stringResource(R.string.message_initial_load_failed),
        appendErrorText = stringResource(R.string.message_append_load_failed),
        retryText = stringResource(R.string.message_retry),
        onRefresh = { items.refresh() },
    )
}

@Preview
@Composable
internal fun MessageListItem(
    messageInfo: MessageThreadPageInfo = MessageThreadPageInfo(),
    onOpen: (MessageThreadPageInfo) -> Unit = {},
) {
    val colors = LocalClassicColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.rowPrimary)
            .height(IntrinsicSize.Min)
            .clickable { onOpen(messageInfo) }
            .padding(16.dp),
    ) {
        Image(
            painter = painterResource(R.drawable.default_avatar),
            modifier = Modifier
                .padding(end = 16.dp)
                .size(36.dp),
            contentDescription = null,
        )

        var userName = messageInfo.from_username
        if (TextUtils.isEmpty(userName)) {
            userName = "#SYSTEM#"
        }

        Column(modifier = Modifier.weight(2f)) {
            Text(text = userName, maxLines = 1, color = colors.textPrimary, style = ClassicTextStyles.itemTitle)
            Text(
                text = messageInfo.subject,
                modifier = Modifier.padding(top = ClassicDimens.spaceSM),
                maxLines = 2,
                color = colors.link,
                style = ClassicTextStyles.caption,
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = messageInfo.time.split(" ")[0],
                maxLines = 1,
                color = colors.textSecondary,
                style = ClassicTextStyles.caption,
            )
            Row(Modifier.padding(top = ClassicDimens.spaceSM), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    modifier = Modifier
                        .size(ClassicDimens.spaceXL)
                        .padding(end = ClassicDimens.spaceSM),
                    painter = painterResource(R.drawable.replies_icon),
                    contentDescription = null,
                )
                Text(
                    text = messageInfo.posts.toString(),
                    color = colors.textSecondary,
                    style = ClassicTextStyles.caption,
                )
            }
        }
    }
}
