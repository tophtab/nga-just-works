package gov.anzong.androidnga.ui.post

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gov.anzong.androidnga.R
import gov.anzong.androidnga.core.ast.ForumAstParser
import gov.anzong.androidnga.ui.reader.body.PostBodyCallbacks
import gov.anzong.androidnga.ui.reader.body.PostDocumentRenderer
import gov.anzong.androidnga.ui.reader.body.rememberClassicPostBodyTokens
import gov.anzong.androidnga.ui.reader.body.rememberMiuixPostBodyTokens
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val PREVIEW_FONT_SIZE_SP = 15f

@Composable
fun PostLivePreviewPane(
    bodyText: String,
    title: String,
    isMiuixStyle: Boolean,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val document = remember(bodyText) {
        ForumAstParser.parse(bodyText)
    }
    val tokens = if (isMiuixStyle) {
        rememberMiuixPostBodyTokens(fontSizeSp = PREVIEW_FONT_SIZE_SP, isDark = isDark)
    } else {
        rememberClassicPostBodyTokens(fontSizeSp = PREVIEW_FONT_SIZE_SP, isDark = isDark)
    }

    val cardBg = if (isMiuixStyle) {
        MiuixTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = if (isMiuixStyle) {
        MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = if (isDark) 0.2f else 0.14f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    }
    val titleColor = if (isMiuixStyle) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryColor = if (isMiuixStyle) {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val cornerRadius = if (isMiuixStyle) 16.dp else 12.dp
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(cornerRadius))
                .background(cardBg)
                .border(0.75.dp, borderColor, RoundedCornerShape(cornerRadius))
                .padding(16.dp),
        ) {
            Text(
                text = "渲染预览",
                color = secondaryColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )

            if (title.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = title,
                    color = titleColor,
                    fontSize = 17.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
            Spacer(modifier = Modifier.height(12.dp))

            if (bodyText.isBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "暂无内容可预览",
                        color = secondaryColor,
                        fontSize = 14.sp,
                    )
                }
            } else {
                PostDocumentRenderer(
                    document = document,
                    tokens = tokens,
                    showImages = true,
                    showSignature = false,
                    callbacks = PostBodyCallbacks(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
fun PostQuoteContextBanner(
    bodyText: String,
    isMiuixStyle: Boolean,
    modifier: Modifier = Modifier,
) {
    val hasQuote = remember(bodyText) { hasLeadingQuoteBlock(bodyText) }
    if (!hasQuote) return

    val containerColor = if (isMiuixStyle) {
        MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
    }
    val accentColor = if (isMiuixStyle) {
        MiuixTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.primary
    }
    val textColor = if (isMiuixStyle) {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val shape = RoundedCornerShape(if (isMiuixStyle) 12.dp else 8.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accentColor.copy(alpha = 0.8f)),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            painter = painterResource(R.drawable.ic_miuix_reply),
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "已包含引用内容 · 点击预览查看渲染效果",
            color = textColor,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun hasLeadingQuoteBlock(bodyText: String): Boolean {
    val trimmed = bodyText.trimStart()
    return trimmed.startsWith("[quote]", ignoreCase = true) ||
        trimmed.startsWith("[quote=", ignoreCase = true)
}
