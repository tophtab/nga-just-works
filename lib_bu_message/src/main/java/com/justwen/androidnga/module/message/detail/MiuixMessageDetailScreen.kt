package com.justwen.androidnga.module.message.detail

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.text.TextUtils
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import com.justwen.androidnga.core.data.MessageArticlePageInfo
import com.justwen.androidnga.module.message.R
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.MiuixPagingList
import gov.anzong.androidnga.base.util.ToastUtils
import java.net.URI
import java.net.URISyntaxException
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val SystemSender = "#SYSTEM#"

/** Messages of one thread; links inside a message open in the browser as in the classic UI. */
@Composable
internal fun MiuixMessageDetailScreen(
    page: MiuixPageContent,
    items: LazyPagingItems<MessageArticlePageInfo>,
    onOpenLink: (String) -> Unit,
) {
    MiuixPagingList(
        page = page,
        items = items,
        errorText = stringResource(R.string.message_detail_load_failed),
        emptyText = stringResource(R.string.message_detail_empty),
        retryText = stringResource(R.string.message_retry),
        appendErrorText = stringResource(R.string.message_append_load_failed),
        // Clear the compose button of the Miuix page.
        bottomClearance = 88.dp,
    ) { message ->
        MiuixMessageArticle(message, onOpenLink)
    }
}

@Composable
private fun MiuixMessageArticle(message: MessageArticlePageInfo, onOpenLink: (String) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val bodyStyle = MiuixTheme.textStyles.body1.copy(color = colors.onSurfaceContainer)
    val linkStyle = TextLinkStyles(
        style = SpanStyle(color = colors.primary, fontWeight = FontWeight.Medium),
        focusedStyle = SpanStyle(textDecoration = TextDecoration.Underline),
        pressedStyle = SpanStyle(background = colors.primary.copy(alpha = 0.14f)),
    )
    val text = buildAnnotatedString {
        message.contentSections.forEach { section ->
            val value = section.first.orEmpty()
            val target = if (section.second == true) messageLinkTarget(value) else null
            if (target != null) {
                withLink(LinkAnnotation.Url(target, linkStyle) { onOpenLink(target) }) {
                    append(readableLinkLabel(value))
                }
            } else {
                append(if (section.second == true) readableLinkLabel(value) else readableMessageText(value))
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
    ) {
        if (!message.subject.isNullOrEmpty()) {
            Text(
                text = message.subject,
                style = MiuixTheme.textStyles.title4,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        MessageBody(text, bodyStyle)
        HorizontalDivider(modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
        // Keep both metadata lines readable in narrow windows and at large font sizes.
        // The paging list remains the sole scroll owner for the unabridged message body.
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = message.author.takeUnless(TextUtils::isEmpty) ?: SystemSender,
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
            Text(
                text = message.time,
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
        }
    }
}

/** Native link taps and keyboard activation stay with BasicText. Only a completed hold on a
 * glyph copies a URL; normal text selection and scrolling never go through the clipboard path. */
@Composable
private fun MessageBody(text: AnnotatedString, style: TextStyle) {
    val context = LocalContext.current
    val copyLabel = stringResource(R.string.message_copy_link)
    val links = text.getLinkAnnotations(0, text.length)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    fun copy(url: String): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText(copyLabel, url))
        if (Build.VERSION.SDK_INT < 33) ToastUtils.info(R.string.message_link_copied)
        return true
    }
    val actions = if (links.isEmpty()) Modifier else Modifier
        .semantics {
            customActions = links.mapNotNull { range ->
                val url = (range.item as? LinkAnnotation.Url)?.url ?: return@mapNotNull null
                CustomAccessibilityAction("$copyLabel $url") { copy(url) }
            }
        }
        .pointerInput(text) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val target = layout?.messageLinkAt(down.position) ?: return@awaitEachGesture
                awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                copy(target)
                // Consume release before Compose's inline link receives its click.
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    SelectionContainer {
        BasicText(text, modifier = actions, style = style, onTextLayout = { layout = it })
    }
}

/** The nearest cursor may fall after the touched glyph or on the next link. */
private fun TextLayoutResult.messageLinkAt(point: Offset): String? {
    val text = layoutInput.text
    val caret = getOffsetForPosition(point)
    for (i in caret downTo caret - 1) {
        if (i !in text.indices || !getBoundingBox(i).contains(point)) continue
        return (text.getLinkAnnotations(i, i + 1).singleOrNull()?.item as? LinkAnnotation.Url)?.url
    }
    return null
}

private val BbCodeTag = Regex("""\[/?(?:b|i|u|del|color|size|font|align|url)(?:=[^\]]*)?]""")
private val BlankLineRun = Regex("""\n[ \t]*(?:\n[ \t]*){2,}""")

/**
 * Display-only cleanup for the Miuix message card: system messages keep NGA BBCode (for
 * example `[url=/read.php?...][b]...[/b]`) that the parser leaves in plain sections,
 * and their bodies carry runs of empty lines. Links stay in their own sections.
 */
internal fun readableMessageText(text: String): String =
    text.replace(BbCodeTag, "").replace(BlankLineRun, "\n\n")

/** Text of a parsed link section: an `=target]label` remainder shows only its label. */
internal fun readableLinkLabel(section: String): String {
    val label = if (section.startsWith("=") && section.contains("]")) section.substringAfter("]") else section
    return readableMessageText(label).ifBlank { section }
}

/** Decode the parser's =address]label form without ever treating a label as a URL. */
internal fun messageLinkTarget(section: String): String? {
    val raw = if (section.startsWith('=') && ']' in section) {
        section.substring(1, section.indexOf(']')).trim()
    } else section.trim()
    val address = when {
        raw.startsWith("//") -> "https:$raw"
        raw.startsWith('/') -> "https://bbs.nga.cn$raw"
        else -> raw
    }
    val uri = try {
        URI(address)
    } catch (_: URISyntaxException) {
        return null
    }
    if (!uri.scheme.equals("http", true) && !uri.scheme.equals("https", true)) return null
    return address.takeIf { !uri.host.isNullOrEmpty() && uri.rawUserInfo == null }
}
