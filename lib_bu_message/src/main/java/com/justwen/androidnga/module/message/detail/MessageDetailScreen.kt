package com.justwen.androidnga.module.message.detail

import android.text.TextUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.paging.compose.LazyPagingItems
import com.justwen.androidnga.core.data.MessageArticlePageInfo
import com.justwen.androidnga.module.message.R
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.widget.PullRefreshColumn

/** Default (classic Compose) private-message thread. Rendering only. */
@Composable
internal fun MessageDetailScreen(
    items: LazyPagingItems<MessageArticlePageInfo>,
    onOpenLink: (String) -> Unit,
) {
    PullRefreshColumn(
        columnItem = { MessageDetailItem(messageInfo = it, onOpenLink = onOpenLink) },
        lazyPagingItems = items,
        emptyText = stringResource(R.string.message_detail_empty),
        errorText = stringResource(R.string.message_detail_load_failed),
        appendErrorText = stringResource(R.string.message_append_load_failed),
        retryText = stringResource(R.string.message_retry),
        onRefresh = { items.refresh() },
    )
}

@Preview
@Composable
internal fun MessageDetailItem(
    messageInfo: MessageArticlePageInfo = MessageArticlePageInfo(),
    onOpenLink: (String) -> Unit = {},
) {
    val colors = LocalClassicColors.current
    val annotatedText = buildAnnotatedString {
        messageInfo.contentSections.forEach { section ->
            val text = section.first.orEmpty()
            val isLink = section.second == true
            if (!isLink) {
                withStyle(SpanStyle(color = colors.textPrimary, fontSize = 16.sp)) {
                    append(text)
                }
            } else {
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "URL",
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = colors.link,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                textDecoration = TextDecoration.Underline,
                            ),
                        ),
                        linkInteractionListener = { onOpenLink(text) },
                    ),
                ) {
                    append(text)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.rowPrimary)
            .height(IntrinsicSize.Min)
            .padding(16.dp),
    ) {
        if (!messageInfo.subject.isNullOrEmpty()) {
            Text(
                text = messageInfo.subject,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                color = colors.textPrimary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        Text(text = annotatedText)

        var userName = messageInfo.author
        if (TextUtils.isEmpty(userName)) {
            userName = "#SYSTEM#"
        }

        Box(
            modifier = Modifier
                .padding(top = 12.dp)
                .fillMaxWidth(),
        ) {
            Text(
                modifier = Modifier.align(Alignment.CenterStart),
                text = userName,
                fontSize = 14.sp,
                color = colors.textSecondary,
            )
            Text(
                modifier = Modifier.align(Alignment.CenterEnd),
                text = messageInfo.time,
                fontSize = 14.sp,
                color = colors.textSecondary,
            )
        }
    }
}
