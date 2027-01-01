package com.justwen.androidnga.module.message.post

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicFilledTextField
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors

/** Default (classic Compose) private-message composer. Rendering only. */
@Preview
@Composable
internal fun MessagePostScreen(
    newPostMode: Boolean = true,
    sending: Boolean = false,
    recipient: String = "",
    subject: String = "",
    content: String = "",
    onRecipientChange: (String) -> Unit = {},
    onSubjectChange: (String) -> Unit = {},
    onContentChange: (String) -> Unit = {},
    onSend: () -> Unit = {},
) {
    val colors = LocalClassicColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .background(colors.windowBackground)
            .padding(ClassicDimens.spaceLG),
    ) {
        if (newPostMode) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = ClassicDimens.spaceLG),
            ) {
                ClassicFilledTextField(
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    value = recipient,
                    onValueChange = onRecipientChange,
                    readOnly = sending,
                    placeholder = "输入ID/用户名",
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ClassicFilledTextField(
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                value = subject,
                onValueChange = onSubjectChange,
                readOnly = sending,
                placeholder = "标题",
            )
        }

        Column(
            modifier = Modifier
                .padding(top = ClassicDimens.spaceLG)
                .fillMaxWidth()
                .fillMaxHeight(),
        ) {
            ClassicFilledTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp),
                value = content,
                onValueChange = onContentChange,
                readOnly = sending,
                placeholder = "内容",
            )

            TextButton(
                modifier = Modifier
                    .padding(top = ClassicDimens.spaceLG)
                    .fillMaxWidth(),
                shape = ClassicShapes.surface,
                colors = ButtonDefaults.textButtonColors(
                    containerColor = colors.primary,
                    contentColor = colors.toolbarText,
                ),
                enabled = !sending,
                onClick = onSend,
            ) {
                Text(
                    text = "发送消息",
                    style = ClassicTextStyles.itemTitle,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
