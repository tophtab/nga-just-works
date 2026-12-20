package com.justwen.androidnga.module.message.post

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors

/** Default (classic Compose) private-message composer. Rendering only. */
@Preview
@Composable
internal fun MessagePostScreen(
    newPostMode: Boolean = true,
    recipient: String = "",
    subject: String = "",
    content: String = "",
    onRecipientChange: (String) -> Unit = {},
    onSubjectChange: (String) -> Unit = {},
    onContentChange: (String) -> Unit = {},
    onSend: () -> Unit = {},
) {
    val colors = LocalClassicColors.current
    val textFieldColors = TextFieldDefaults.colors(
        focusedContainerColor = colors.editorBackground,
        unfocusedContainerColor = colors.editorBackground,
        focusedTextColor = colors.editorText,
        unfocusedTextColor = colors.editorText,
        focusedPlaceholderColor = colors.editorHint,
        unfocusedPlaceholderColor = colors.editorHint,
        focusedIndicatorColor = colors.accent,
        unfocusedIndicatorColor = colors.divider,
        cursorColor = colors.accent,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .background(colors.windowBackground)
            .padding(16.dp),
    ) {
        if (newPostMode) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
            ) {
                TextField(
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 1,
                    value = recipient,
                    colors = textFieldColors,
                    onValueChange = onRecipientChange,
                    placeholder = { Text(text = "输入ID/用户名") },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                modifier = Modifier.fillMaxWidth(),
                maxLines = 1,
                value = subject,
                colors = textFieldColors,
                onValueChange = onSubjectChange,
                placeholder = { Text(text = "标题") },
            )
        }

        Column(
            modifier = Modifier
                .padding(top = 16.dp)
                .fillMaxWidth()
                .fillMaxHeight(),
        ) {
            TextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp),
                value = content,
                colors = textFieldColors,
                onValueChange = onContentChange,
                placeholder = { Text(text = "内容") },
            )

            TextButton(
                modifier = Modifier
                    .padding(top = 16.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(2.dp),
                colors = ButtonDefaults.textButtonColors(
                    containerColor = colors.primary,
                    contentColor = colors.toolbarText,
                ),
                onClick = onSend,
            ) {
                Text(text = "发送消息", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }
    }
}
