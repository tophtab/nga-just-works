package gov.anzong.androidnga.ui.reader.body

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import gov.anzong.androidnga.common.util.EmoticonUtils
import gov.anzong.androidnga.core.ast.InlineStyle
import gov.anzong.androidnga.core.ast.PostInline

private val DARK_EMOTICON_INVERT_FILTER = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

private val emoticonAssetBoundsCache = ConcurrentHashMap<String, Pair<Int, Int>>()

private fun readEmoticonAssetBounds(context: Context, assetPath: String): Pair<Int, Int>? {
    if (assetPath.isBlank()) return null
    emoticonAssetBoundsCache[assetPath]?.let { return it }
    val bounds = runCatching {
        context.assets.open(assetPath).use { stream ->
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeStream(stream, null, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
        }
    }.getOrNull() ?: return null
    emoticonAssetBoundsCache[assetPath] = bounds
    return bounds
}

internal fun resolveEmoticonDisplayDp(
    assetPath: String,
    configuredWidthDp: Int,
    intrinsicBounds: Pair<Int, Int>?,
): Pair<Float, Float> {
    val configured = configuredWidthDp.coerceAtLeast(1).toFloat()
    val usesConfigured = EmoticonUtils.usesConfiguredWidth(assetPath)
    if (intrinsicBounds == null || intrinsicBounds.first <= 0 || intrinsicBounds.second <= 0) {
        val fallback = if (usesConfigured) configured else 48f
        return fallback to fallback
    }
    val (iw, ih) = intrinsicBounds
    val widthDp = if (usesConfigured) configured else iw.toFloat()
    val heightDp = (ih.toFloat() * widthDp / iw.toFloat()).coerceAtLeast(1f)
    return widthDp to heightDp
}

@Immutable
data class InlineMediaSlot(
    val id: String,
    val emoticon: PostInline.Emoticon? = null,
    val inlineImage: PostInline.InlineImage? = null,
)

@Immutable
data class BuiltInlineContent(
    val annotatedString: AnnotatedString,
    val slots: List<InlineMediaSlot>,
)

/** Converts a CSS px (1px = 1dp in 6.5.1 reader WebView) into Compose sp without double-applying system fontScale. */
internal fun cssPxToSp(px: Float, fontScale: Float = 1f): TextUnit =
    (px / fontScale.coerceAtLeast(0.1f)).sp

internal fun List<PostInline>.hasOversizedText(): Boolean = any { node ->
    when (node) {
        is PostInline.Styled -> (node.style.sizePercent ?: 100) > 100 || node.children.hasOversizedText()
        is PostInline.Link -> node.label.hasOversizedText()
        else -> false
    }
}

/**
 * Classic uses natural font metrics (`TextUnit.Unspecified`) matching 6.5.1 CSS `line-height: normal`.
 * Paragraphs with inline media (emoticons/avatars) or oversized spans also omit fixed `lineHeight`,
 * otherwise Compose's `LineHeightStyleSpan` clamps the line box below `PlaceholderSpan` height and
 * causes emoticons or large spans to collide with adjacent text lines.
 */
internal fun resolvePostTextLineHeight(
    tokens: PostBodyTokens,
    effectiveSizePx: Float,
    fontScale: Float,
    hasInlineMedia: Boolean,
    hasOversizedText: Boolean,
): TextUnit = if (tokens.isClassic || hasInlineMedia || hasOversizedText) {
    TextUnit.Unspecified
} else {
    cssPxToSp(effectiveSizePx * tokens.lineHeightMultiplier, fontScale)
}

fun buildPostInlineContent(
    inlines: List<PostInline>,
    tokens: PostBodyTokens,
    callbacks: PostBodyCallbacks,
    fontScale: Float = 1f,
    prefix: (AnnotatedString.Builder.() -> Unit)? = null,
): BuiltInlineContent {
    val slots = mutableListOf<InlineMediaSlot>()
    val annotated = buildAnnotatedString {
        prefix?.invoke(this)
        appendInlines(
            inlines = inlines,
            tokens = tokens,
            callbacks = callbacks,
            slots = slots,
            fontScale = fontScale,
        )
    }
    return BuiltInlineContent(annotatedString = annotated, slots = slots)
}

private fun AnnotatedString.Builder.appendInlines(
    inlines: List<PostInline>,
    tokens: PostBodyTokens,
    callbacks: PostBodyCallbacks,
    slots: MutableList<InlineMediaSlot>,
    fontScale: Float,
) {
    for (node in inlines) {
        when (node) {
            is PostInline.Text -> append(node.text)
            PostInline.LineBreak -> append("\n")
            is PostInline.Styled -> {
                val spanStyle = node.style.toSpanStyle(tokens, fontScale)
                withStyle(spanStyle) {
                    appendInlines(node.children, tokens, callbacks, slots, fontScale)
                }
            }
            is PostInline.Link -> {
                val linkStyle = TextLinkStyles(
                    style = SpanStyle(
                        color = tokens.linkColor,
                        textDecoration = TextDecoration.Underline,
                    ),
                )
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "link",
                        styles = linkStyle,
                        linkInteractionListener = {
                            callbacks.onLinkClick(node.url, node.kind)
                        },
                    ),
                ) {
                    if (node.label.isEmpty()) {
                        append(node.url)
                    } else {
                        appendInlines(node.label, tokens, callbacks, slots, fontScale)
                    }
                }
            }
            is PostInline.AtUser -> {
                val userStyle = TextLinkStyles(
                    style = SpanStyle(
                        color = tokens.linkColor,
                        fontWeight = if (tokens.isClassic) FontWeight.Bold else FontWeight.Medium,
                        textDecoration = if (tokens.isClassic) TextDecoration.Underline else null,
                    ),
                )
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "user",
                        styles = userStyle,
                        linkInteractionListener = {
                            callbacks.onUserClick(node.uid, node.username)
                        },
                    ),
                ) {
                    if (tokens.isClassic) {
                        append("[@")
                        append(node.username)
                        append("]")
                    } else {
                        append("@")
                        append(node.username)
                    }
                }
            }
            is PostInline.Emoticon -> {
                val id = "emo_${slots.size}"
                slots += InlineMediaSlot(id = id, emoticon = node)
                appendInlineContent(id = id, alternateText = "[${node.code}]")
            }
            is PostInline.InlineImage -> {
                val id = "img_${slots.size}"
                slots += InlineMediaSlot(id = id, inlineImage = node)
                appendInlineContent(id = id, alternateText = "[图片]")
            }
        }
    }
}

internal fun InlineStyle.toSpanStyle(tokens: PostBodyTokens, fontScale: Float = 1f): SpanStyle {
    val decorations = mutableListOf<TextDecoration>()
    if (underline) decorations += TextDecoration.Underline
    if (strike || deleted) decorations += TextDecoration.LineThrough
    val textDecoration = when (decorations.size) {
        0 -> null
        1 -> decorations[0]
        else -> TextDecoration.combine(decorations)
    }

    val resolvedColor = PostColorResolver.resolveNgaColor(color, tokens.isDark, adjustContrast = !tokens.isClassic)
        ?: if (deleted) tokens.secondaryTextColor else Color.Unspecified

    val baseSize = sizePercent?.let { tokens.fontSizeSp * (it.coerceIn(50, 220) / 100f) }
    val scriptSize = when {
        superscript || subscript -> (baseSize ?: tokens.fontSizeSp) * 0.78f
        else -> baseSize
    }
    val baselineShift = when {
        superscript -> BaselineShift.Superscript
        subscript -> BaselineShift.Subscript
        else -> null
    }
    val fontFamily = when (font?.trim()?.lowercase()) {
        "monospace", "courier", "courier new", "consolas", "code" -> FontFamily.Monospace
        "serif", "simsun", "georgia", "times" -> FontFamily.Serif
        "sans-serif", "arial", "helvetica", "simhei" -> tokens.bodyFontFamily ?: FontFamily.SansSerif
        else -> null
    }

    return SpanStyle(
        color = resolvedColor,
        fontSize = scriptSize?.let { cssPxToSp(it, fontScale) } ?: TextUnit.Unspecified,
        fontWeight = if (bold) FontWeight.Bold else null,
        fontStyle = if (italic) FontStyle.Italic else null,
        fontFamily = fontFamily,
        baselineShift = baselineShift,
        textDecoration = textDecoration,
    )
}

@Composable
fun PostInlineText(
    inlines: List<PostInline>,
    tokens: PostBodyTokens,
    showImages: Boolean,
    allImages: List<String>,
    callbacks: PostBodyCallbacks,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
    colorOverride: Color? = null,
    fontSizeOverrideSp: Float? = null,
    fontWeightOverride: FontWeight? = null,
    prefix: (AnnotatedString.Builder.() -> Unit)? = null,
    extraInlineContent: Map<String, InlineTextContent> = emptyMap(),
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val fontScale = density.fontScale
    val built = remember(inlines, tokens, callbacks, fontScale, prefix) {
        buildPostInlineContent(inlines, tokens, callbacks, fontScale, prefix)
    }
    val effectiveSize = fontSizeOverrideSp ?: tokens.fontSizeSp

    val inlineContent = remember(built.slots, extraInlineContent, effectiveSize, tokens.emoticonSizeDp, showImages, allImages, tokens, callbacks, context, density) {
        if (built.slots.isEmpty() && extraInlineContent.isEmpty()) {
            emptyMap()
        } else {
            buildMap<String, InlineTextContent>(built.slots.size + extraInlineContent.size) {
                putAll(extraInlineContent)
                for (slot in built.slots) {
                    val emo = slot.emoticon
                    val img = slot.inlineImage
                    when {
                        emo != null -> {
                            val invert = tokens.isDark && EmoticonUtils.usesConfiguredWidth(emo.assetPath)
                            val (emoWidthDp, emoHeightDp) = resolveEmoticonDisplayDp(
                                assetPath = emo.assetPath,
                                configuredWidthDp = tokens.emoticonSizeDp,
                                intrinsicBounds = readEmoticonAssetBounds(context, emo.assetPath),
                            )
                            val emoWidthSp = with(density) { emoWidthDp.dp.toSp() }
                            val emoHeightSp = with(density) { emoHeightDp.dp.toSp() }
                            val emoRequest = if (emo.assetPath.isNotBlank()) {
                                ImageRequest.Builder(context)
                                    .data("file:///android_asset/${emo.assetPath}")
                                    .crossfade(false)
                                    .build()
                            } else {
                                null
                            }
                            put(
                                slot.id,
                                InlineTextContent(
                                    placeholder = Placeholder(
                                        width = emoWidthSp,
                                        height = emoHeightSp,
                                        placeholderVerticalAlign = PlaceholderVerticalAlign.AboveBaseline,
                                    ),
                                ) {
                                    if (emoRequest != null) {
                                        AsyncImage(
                                            model = emoRequest,
                                            contentDescription = emo.code,
                                            contentScale = ContentScale.Fit,
                                            colorFilter = if (invert) DARK_EMOTICON_INVERT_FILTER else null,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            BasicText(
                                                text = "[${emo.code}]",
                                                style = TextStyle(
                                                    color = tokens.secondaryTextColor,
                                                    fontSize = cssPxToSp(effectiveSize * 0.75f, fontScale),
                                                    fontFamily = tokens.bodyFontFamily,
                                                ),
                                            )
                                        }
                                    }
                                },
                            )
                        }
                        img != null -> {
                            val boxWidth = cssPxToSp(if (showImages) effectiveSize * 2.4f else effectiveSize * 2.2f, fontScale)
                            val boxHeight = cssPxToSp(if (showImages) effectiveSize * 1.8f else effectiveSize * 1.3f, fontScale)
                            val targetList = if (allImages.contains(img.fullUrl)) allImages else listOf(img.fullUrl)
                            val imgRequest = if (showImages) {
                                ImageRequest.Builder(context)
                                    .data(img.url)
                                    .crossfade(false)
                                    .build()
                            } else {
                                null
                            }
                            put(
                                slot.id,
                                InlineTextContent(
                                    placeholder = Placeholder(
                                        width = boxWidth,
                                        height = boxHeight,
                                        placeholderVerticalAlign = PlaceholderVerticalAlign.AboveBaseline,
                                    ),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(tokens.chipBackground)
                                            .clickable { callbacks.onImageClick(img.fullUrl, targetList) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (imgRequest != null) {
                                            AsyncImage(
                                                model = imgRequest,
                                                contentDescription = "行内图片",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            BasicText(
                                                text = "图",
                                                style = TextStyle(
                                                    color = tokens.chipTextColor,
                                                    fontSize = cssPxToSp(effectiveSize * 0.75f, fontScale),
                                                    fontWeight = FontWeight.Normal,
                                                    fontFamily = tokens.bodyFontFamily,
                                                ),
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    val hasOversizedText = remember(inlines) { inlines.hasOversizedText() }
    val resolvedLineHeight = resolvePostTextLineHeight(
        tokens = tokens,
        effectiveSizePx = effectiveSize,
        fontScale = fontScale,
        hasInlineMedia = inlineContent.isNotEmpty(),
        hasOversizedText = hasOversizedText,
    )

    BasicText(
        text = built.annotatedString,
        modifier = modifier,
        style = TextStyle(
            color = colorOverride ?: tokens.textColor,
            fontSize = cssPxToSp(effectiveSize, fontScale),
            lineHeight = resolvedLineHeight,
            fontWeight = fontWeightOverride ?: FontWeight.Normal,
            fontFamily = tokens.bodyFontFamily,
            textAlign = textAlign,
            lineBreak = if (tokens.isClassic) CLASSIC_LINE_BREAK else LineBreak.Unspecified,
        ),
        inlineContent = inlineContent,
        maxLines = maxLines,
    )
}

private val CLASSIC_LINE_BREAK = LineBreak(
    strategy = LineBreak.Strategy.Simple,
    strictness = LineBreak.Strictness.Loose,
    wordBreak = LineBreak.WordBreak.Default,
)
