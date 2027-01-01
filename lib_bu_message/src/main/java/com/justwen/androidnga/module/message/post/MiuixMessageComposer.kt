package com.justwen.androidnga.module.message.post

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.module.message.R
import com.justwen.androidnga.ui.compose.miuix.MiuixControlTextButton
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextField

/**
 * Miuix composer for a private message. The draft text lives in the shared ViewModel, so
 * both appearances edit the same state; this composable only renders and forwards edits.
 */
@Composable
internal fun MiuixMessageComposer(
    page: MiuixPageContent,
    newPostMode: Boolean,
    sending: Boolean,
    recipient: String,
    subject: String,
    content: String,
    onRecipientChange: (String) -> Unit,
    onSubjectChange: (String) -> Unit,
    onContentChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    val navigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentInsets = PaddingValues(
        top = page.padding.calculateTopPadding(),
        bottom = maxOf(page.padding.calculateBottomPadding(), navigation),
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentInsets)
            .consumeWindowInsets(contentInsets)
            .imePadding(),
    ) {
        // Fields have a single scroll viewport; the send action stays outside it and is
        // reachable even with long drafts, large fonts or an open keyboard.
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(page.scrollModifier)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .testTag("miuix_message_fields"),
        ) {
            if (newPostMode) {
                TextField(
                    value = recipient,
                    onValueChange = onRecipientChange,
                    readOnly = sending,
                    label = "输入ID/用户名",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                )
            }
            TextField(
                value = subject,
                onValueChange = onSubjectChange,
                readOnly = sending,
                label = "标题",
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
            )
            TextField(
                value = content,
                onValueChange = onContentChange,
                readOnly = sending,
                label = "内容",
                minLines = 8,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp),
            )
        }
        MiuixControlTextButton(
            text = stringResource(if (sending) R.string.message_sending else R.string.message_send),
            enabled = !sending,
            onClick = onSend,
            colors = ButtonDefaults.textButtonColorsPrimary(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(top = 12.dp, bottom = 24.dp)
                .testTag("miuix_message_send"),
        )
    }
}
