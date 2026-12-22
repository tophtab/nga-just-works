package gov.anzong.androidnga.ui.reader.body

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import gov.anzong.androidnga.R
import gov.anzong.androidnga.core.ast.AttachmentItem
import gov.anzong.androidnga.core.ast.CommentItem
import gov.anzong.androidnga.core.ast.LinkKind
import gov.anzong.androidnga.core.ast.PostBlock
import gov.anzong.androidnga.core.ast.PostDocument
import gov.anzong.androidnga.core.ast.PostInline
import gov.anzong.androidnga.core.ast.QuoteHeader
import gov.anzong.androidnga.core.ast.TextAlignMode
import com.justwen.androidnga.module.message.R as MessageR
import kotlin.math.roundToInt

@Immutable
private data class PostBodyEnv(
    val tokens: PostBodyTokens,
    val showImages: Boolean,
    val allImages: List<String>,
    val callbacks: PostBodyCallbacks,
    val surfaceDepth: Int = 0,
)

private val LocalPostBodyEnv = compositionLocalOf<PostBodyEnv> { error("PostBodyEnv not provided") }

private fun Modifier.postCard(
    tokens: PostBodyTokens,
    background: Color = tokens.collapseBackground,
    borderColor: Color? = tokens.collapseBorderColor,
    radiusDp: Float = tokens.cornerRadiusDp,
): Modifier {
    val shape = RoundedCornerShape(radiusDp.dp)
    return fillMaxWidth().clip(shape).background(background)
        .let { if (borderColor != null) it.border(BorderStroke(1.dp, borderColor), shape) else it }
}

@Composable
private fun cssSp(px: Float): TextUnit = cssPxToSp(px, LocalDensity.current.fontScale)

@Composable
private fun PostHairline(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
private fun ClassicActionButton(
    text: String,
    tokens: PostBodyTokens,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(2.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(tokens.classicButtonBackground)
            .border(BorderStroke(1.dp, tokens.classicButtonBorderColor), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        BasicText(
            text = text,
            style = TextStyle(
                color = tokens.classicButtonTextColor,
                fontSize = cssSp(14f),
                fontWeight = FontWeight.Normal,
            ),
        )
    }
}

@Composable
private fun WithTokens(tokens: PostBodyTokens, surfaceDepthDelta: Int = 0, content: @Composable () -> Unit) {
    val current = LocalPostBodyEnv.current
    CompositionLocalProvider(
        LocalPostBodyEnv provides current.copy(tokens = tokens, surfaceDepth = current.surfaceDepth + surfaceDepthDelta),
        content = content,
    )
}

@Composable
fun PostDocumentRenderer(
    document: PostDocument,
    tokens: PostBodyTokens,
    showImages: Boolean,
    showSignature: Boolean = false,
    callbacks: PostBodyCallbacks = PostBodyCallbacks(),
    modifier: Modifier = Modifier,
) {
    val allImages = remember(document) { document.imageUrls.ifEmpty { collectImageUrls(document) } }
    val env = remember(tokens, showImages, allImages, callbacks) { PostBodyEnv(tokens, showImages, allImages, callbacks) }
    CompositionLocalProvider(LocalPostBodyEnv provides env) {
        SelectionContainer(modifier = modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(tokens.blockSpacingDp.dp)) {
                if (tokens.isClassic) {
                    val (voteBlocks, bodyBlocks) = remember(document.blocks) {
                        document.blocks.partition { it is PostBlock.Vote }
                    }
                    PostBlockList(bodyBlocks)
                    if (document.comments.isNotEmpty()) CommentSection(document.comments)
                    if (document.attachments.isNotEmpty()) AttachmentSection(document.attachments)
                    if (showSignature && document.signature.isNotEmpty()) SignatureSection(document.signature)
                    if (voteBlocks.isNotEmpty()) PostBlockList(voteBlocks)
                } else {
                    PostBlockList(document.blocks)
                    if (document.attachments.isNotEmpty()) AttachmentSection(document.attachments)
                    if (document.comments.isNotEmpty()) CommentSection(document.comments)
                    if (showSignature && document.signature.isNotEmpty()) SignatureSection(document.signature)
                }
            }
        }
    }
}

@Composable
private fun PostBlockList(blocks: List<PostBlock>, textAlign: TextAlign = TextAlign.Start) {
    val tokens = LocalPostBodyEnv.current.tokens
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(tokens.blockSpacingDp.dp)) {
        for (block in blocks) PostBlockNode(block, textAlign)
    }
}

@Composable
private fun PostBlockNode(block: PostBlock, textAlign: TextAlign) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    when (block) {
        is PostBlock.Paragraph -> if (block.inlines.isNotEmpty()) {
            ParagraphBlockView(block.inlines, textAlign)
        }
        is PostBlock.Heading -> PostInlineText(
            block.title, tokens, env.showImages, env.allImages, env.callbacks, textAlign,
            fontWeightOverride = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        )
        is PostBlock.Align -> PostBlockList(
            block.children,
            when (block.alignment) {
                TextAlignMode.Left -> TextAlign.Start
                TextAlignMode.Center -> TextAlign.Center
                TextAlignMode.Right -> TextAlign.End
            },
        )
        is PostBlock.Quote -> QuoteBlockView(block)
        is PostBlock.Collapse -> CollapseBlockView(block)
        is PostBlock.ListBlock -> ListBlockView(block)
        is PostBlock.Table -> TableBlockView(block)
        is PostBlock.CodeBlock -> CodeBlockView(block)
        is PostBlock.ImageBlock -> ImageBlockView(block)
        is PostBlock.Album -> AlbumBlockView(block)
        is PostBlock.Dice -> DiceBlockView(block)
        is PostBlock.Vote -> VoteBlockView(block)
        is PostBlock.Audio -> MediaCardView("音频", block.title?.takeIf { it.isNotBlank() } ?: "点击播放音频", block.url) {
            env.callbacks.onAudioClick(block.url, block.title)
        }
        is PostBlock.VideoLink -> MediaCardView(block.provider?.takeIf { it.isNotBlank() } ?: "视频", block.title?.takeIf { it.isNotBlank() } ?: "打开视频链接", block.url) {
            env.callbacks.onVideoClick(block.url, block.title)
        }
        is PostBlock.Notice -> NoticeBlockView(block)
        PostBlock.Divider -> PostHairline(tokens.dividerColor, Modifier.padding(vertical = 4.dp))
    }
}

@Composable
private fun NoticeBlockView(block: PostBlock.Notice) {
    val tokens = LocalPostBodyEnv.current.tokens
    val warningBorder = Color(0xFFB63F32)
    if (tokens.isClassic) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp)
                .border(BorderStroke(1.dp, warningBorder))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BasicText(
                text = block.title,
                style = TextStyle(
                    color = Color(0xFFEE8A9E),
                    fontSize = cssSp(tokens.fontSizeSp),
                    lineHeight = cssSp(tokens.fontSizeSp * tokens.lineHeightMultiplier),
                    fontWeight = FontWeight.Normal,
                ),
            )
            if (block.children.isNotEmpty()) PostBlockList(block.children)
        }
        return
    }
    val warningTitle = if (tokens.isDark) Color(0xFFEE8A9E) else Color(0xFFB63F32)
    Column(
        modifier = Modifier
            .postCard(tokens, background = warningBorder.copy(alpha = if (tokens.isDark) 0.14f else 0.06f), borderColor = warningBorder)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(
            text = block.title,
            style = TextStyle(color = warningTitle, fontSize = cssSp((tokens.fontSizeSp * 0.88f).coerceAtLeast(12f)), fontWeight = FontWeight.Normal),
        )
        if (block.children.isNotEmpty()) PostBlockList(block.children)
    }
}

internal fun isClickableUser(uid: String?, author: String?): Boolean {
    val cleanUid = uid?.trim().orEmpty()
    if (cleanUid.isEmpty() || cleanUid == "0" || cleanUid.startsWith("-")) return false
    return author.orEmpty().let { !it.startsWith("#anony_") }
}

internal fun isClickableQuoteAuthor(uid: String?, author: String?): Boolean {
    val cleanAuthor = author?.trim().orEmpty()
    if (cleanAuthor.isEmpty() || cleanAuthor.startsWith("#anony_")) return false
    val cleanUid = uid?.trim().orEmpty()
    if (cleanUid.isNotEmpty()) return cleanUid != "0" && !cleanUid.startsWith("-")
    return !(cleanAuthor.startsWith("[") && cleanAuthor.endsWith("]"))
}

private sealed interface ParagraphSegment {
    data class TextRun(val inlines: List<PostInline>) : ParagraphSegment
    data class ImageRun(val url: String, val fullUrl: String, val linkUrl: String? = null, val linkKind: LinkKind = LinkKind.Web) : ParagraphSegment
}

private fun List<PostInline>.containsInlineImage(): Boolean = any { node ->
    when (node) {
        is PostInline.InlineImage -> true
        is PostInline.Styled -> node.children.containsInlineImage()
        is PostInline.Link -> node.label.containsInlineImage()
        else -> false
    }
}

private fun splitParagraphSegments(inlines: List<PostInline>): List<ParagraphSegment> {
    val segments = mutableListOf<ParagraphSegment>()
    val textBuf = mutableListOf<PostInline>()

    fun flushText() {
        val trimmed = textBuf.dropWhile { it is PostInline.LineBreak }.dropLastWhile { it is PostInline.LineBreak }
        val nonBlank = trimmed.any { (it !is PostInline.Text || it.text.isNotBlank()) && it !is PostInline.LineBreak }
        if (nonBlank) segments += ParagraphSegment.TextRun(trimmed)
        textBuf.clear()
    }

    fun emit(nodes: List<PostInline>, linkUrl: String?, linkKind: LinkKind) {
        for (node in nodes) {
            when (node) {
                is PostInline.InlineImage -> {
                    flushText()
                    segments += ParagraphSegment.ImageRun(node.url, node.fullUrl, linkUrl, linkKind)
                }
                is PostInline.Styled -> if (node.children.containsInlineImage()) {
                    val sub = mutableListOf<PostInline>()
                    fun flushSub() {
                        if (sub.isNotEmpty()) {
                            textBuf += PostInline.Styled(node.style, sub.toList())
                            sub.clear()
                        }
                    }
                    for (child in node.children) {
                        if (child is PostInline.InlineImage || (child is PostInline.Styled && child.children.containsInlineImage()) || (child is PostInline.Link && child.label.containsInlineImage())) {
                            flushSub()
                            emit(listOf(child), linkUrl, linkKind)
                        } else {
                            sub += child
                        }
                    }
                    flushSub()
                } else {
                    textBuf += node
                }
                is PostInline.Link -> if (node.label.containsInlineImage()) {
                    emit(node.label, node.url, node.kind)
                } else {
                    textBuf += node
                }
                else -> textBuf += node
            }
        }
    }

    emit(inlines, null, LinkKind.Web)
    flushText()
    return segments
}

@Composable
private fun ParagraphBlockView(inlines: List<PostInline>, textAlign: TextAlign) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    val hasImage = remember(inlines) { inlines.containsInlineImage() }
    if (!hasImage) {
        PostInlineText(inlines, tokens, env.showImages, env.allImages, env.callbacks, textAlign, modifier = Modifier.fillMaxWidth())
        return
    }
    val segments = remember(inlines) { splitParagraphSegments(inlines) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(tokens.blockSpacingDp.dp)) {
        for (segment in segments) {
            when (segment) {
                is ParagraphSegment.TextRun -> PostInlineText(
                    segment.inlines, tokens, env.showImages, env.allImages, env.callbacks, textAlign,
                    modifier = Modifier.fillMaxWidth(),
                )
                is ParagraphSegment.ImageRun -> ImageBlockView(
                    block = PostBlock.ImageBlock(segment.url, segment.fullUrl),
                    linkUrl = segment.linkUrl,
                    linkKind = segment.linkKind,
                )
            }
        }
    }
}

@Composable
private fun QuoteBlockView(block: PostBlock.Quote) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    if (tokens.isMiuix) {
        val bg = tokens.miuixSurfaceAtDepth(env.surfaceDepth)
        WithTokens(tokens, surfaceDepthDelta = 1) {
            Column(
                modifier = Modifier
                    .postCard(tokens, background = bg, borderColor = null, radiusDp = 16f)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(if (block.children.isEmpty()) 0.dp else 8.dp),
            ) {
                block.header?.let { MiuixQuoteHeaderRow(it) }
                if (block.children.isNotEmpty()) PostBlockList(block.children)
            }
        }
        return
    }
    WithTokens(tokens, surfaceDepthDelta = 1) {
        Column(
            modifier = Modifier
                .postCard(tokens, background = tokens.quoteBackground, borderColor = tokens.quoteBorderColor)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(if (tokens.isClassic) 4.dp else 6.dp),
        ) {
            block.header?.let {
                if (tokens.isClassic) ClassicQuoteHeaderRow(it) else QuoteHeaderRow(it)
            }
            if (block.children.isNotEmpty()) PostBlockList(block.children)
        }
    }
}

internal fun buildClassicQuoteHeaderText(
    header: QuoteHeader,
    tokens: PostBodyTokens,
    callbacks: PostBodyCallbacks,
): AnnotatedString = buildAnnotatedString {
    val hasPid = !header.pid.isNullOrBlank()
    val hasTid = !header.tid.isNullOrBlank()
    val author = header.author?.takeIf { it.isNotBlank() }
    val canClickAuthor = author != null && isClickableQuoteAuthor(header.uid, author)
    val timestamp = header.timestamp?.takeIf { it.isNotBlank() }
    val linkStyles = TextLinkStyles(
        style = SpanStyle(
            color = tokens.linkColor,
            fontWeight = FontWeight.Bold,
            textDecoration = TextDecoration.Underline,
        ),
    )

    fun appendAuthor() {
        if (author == null) return
        if (canClickAuthor) {
            withLink(
                LinkAnnotation.Clickable("quote_author", linkStyles) {
                    callbacks.onUserClick(header.uid, author)
                },
            ) {
                append("[$author]")
            }
        } else {
            append(author)
        }
    }

    when {
        hasPid -> {
            withLink(
                LinkAnnotation.Clickable("quote_reply", linkStyles) {
                    callbacks.onQuoteJump(header.pid, header.tid)
                },
            ) {
                append("[Reply]")
            }
            if (author != null) {
                append(" Post by ")
                appendAuthor()
            }
            if (timestamp != null) append(" ($timestamp)")
        }
        hasTid -> {
            append("Reply to ")
            withLink(
                LinkAnnotation.Clickable("quote_topic", linkStyles) {
                    callbacks.onQuoteJump(header.pid, header.tid)
                },
            ) {
                append("[Topic]")
            }
            if (author != null) {
                append(" Post by ")
                appendAuthor()
            }
            if (timestamp != null) append(" ($timestamp)")
        }
        author != null || timestamp != null -> {
            if (author != null) {
                append("Post by ")
                appendAuthor()
            }
            if (timestamp != null) {
                if (author != null) append(" ")
                append("($timestamp)")
            }
        }
        else -> append(header.rawSummary?.takeIf { it.isNotBlank() } ?: "引用内容")
    }
}

@Composable
private fun ClassicQuoteHeaderRow(header: QuoteHeader) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    val text = remember(header, tokens, env.callbacks) {
        buildClassicQuoteHeaderText(header, tokens, env.callbacks)
    }
    BasicText(
        text = text,
        style = TextStyle(
            color = tokens.textColor,
            fontSize = cssSp(tokens.fontSizeSp),
            lineHeight = cssSp(tokens.fontSizeSp * tokens.lineHeightMultiplier),
            fontWeight = FontWeight.Bold,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun MiuixMetaChip(
    label: String,
    tokens: PostBodyTokens,
    nested: Boolean,
    metaSize: TextUnit,
    onClick: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(tokens.miuixMetaChipBackground(nested))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 6.dp, vertical = 1.dp),
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = tokens.miuixMetaChipText(clickable = onClick != null),
                fontSize = metaSize,
                fontWeight = FontWeight.Normal,
            ),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MiuixQuoteHeaderRow(header: QuoteHeader) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    val hasPid = !header.pid.isNullOrBlank()
    val hasTid = !header.tid.isNullOrBlank()
    val author = header.author?.takeIf { it.isNotBlank() }
    val canClickAuthor = author != null && isClickableQuoteAuthor(header.uid, author)
    val timestamp = header.timestamp?.takeIf { it.isNotBlank() }
    val metaPx = (tokens.fontSizeSp * 0.85f).coerceAtLeast(11f)
    val metaSize = cssSp(metaPx)
    val nested = env.surfaceDepth > 0

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            hasPid -> MiuixMetaChip("回复", tokens, nested, metaSize) {
                env.callbacks.onQuoteJump(header.pid, header.tid)
            }
            hasTid -> {
                MiuixMetaChip("回复", tokens, nested, metaSize)
                MiuixMetaChip("主题", tokens, nested, metaSize) {
                    env.callbacks.onQuoteJump(header.pid, header.tid)
                }
            }
            else -> MiuixMetaChip("引用", tokens, nested, metaSize)
        }
        if (author != null) {
            MiuixMetaChip("发表者", tokens, nested, metaSize)
            BasicText(
                text = author,
                style = TextStyle(
                    color = tokens.miuixMetaAuthorColor(canClickAuthor),
                    fontSize = metaSize,
                    fontWeight = FontWeight.SemiBold,
                ),
                modifier = if (canClickAuthor) {
                    Modifier.clickable { env.callbacks.onUserClick(header.uid, author) }
                } else {
                    Modifier
                },
            )
        } else if (timestamp == null && !header.rawSummary.isNullOrBlank()) {
            BasicText(
                text = header.rawSummary!!,
                style = TextStyle(
                    color = tokens.miuixMetaAuthorColor(false),
                    fontSize = metaSize,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
        }
        if (timestamp != null) {
            BasicText(
                text = "($timestamp)",
                style = TextStyle(
                    color = tokens.miuixMetaTimeColor,
                    fontSize = cssSp((metaPx * 0.9f).coerceAtLeast(10f)),
                    fontWeight = FontWeight.Normal,
                ),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuoteHeaderRow(header: QuoteHeader) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    val canJump = !header.pid.isNullOrBlank() || !header.tid.isNullOrBlank()
    val author = header.author?.takeIf { it.isNotBlank() }
    val canClickAuthor = author != null && isClickableQuoteAuthor(header.uid, author)
    val timestamp = header.timestamp?.takeIf { it.isNotBlank() }
    val metaSize = cssSp(tokens.fontSizeSp)

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (author != null || timestamp != null) {
            val targetLabel = if (!header.pid.isNullOrBlank()) "[回复]" else if (!header.tid.isNullOrBlank()) "[主题]" else "引用"
            BasicText(
                text = targetLabel,
                style = TextStyle(
                    color = if (canJump) tokens.linkColor else tokens.textColor,
                    fontSize = metaSize,
                    fontWeight = FontWeight.Bold,
                ),
                modifier = if (canJump) Modifier.clickable { env.callbacks.onQuoteJump(header.pid, header.tid) } else Modifier,
            )
            if (author != null) {
                BasicText(
                    text = if (canClickAuthor) "[$author]" else author,
                    style = TextStyle(
                        color = if (canClickAuthor) tokens.linkColor else tokens.textColor,
                        fontSize = metaSize,
                        fontWeight = FontWeight.Bold,
                    ),
                    modifier = if (canClickAuthor) {
                        Modifier.clickable { env.callbacks.onUserClick(header.uid, author) }
                    } else {
                        Modifier
                    },
                )
            }
            if (timestamp != null) {
                BasicText(
                    text = "($timestamp)",
                    style = TextStyle(color = tokens.textColor, fontSize = metaSize, fontWeight = FontWeight.Bold),
                )
            }
        } else {
            BasicText(
                text = header.rawSummary?.takeIf { it.isNotBlank() } ?: "引用内容",
                style = TextStyle(
                    color = if (canJump) tokens.linkColor else tokens.textColor,
                    fontSize = metaSize,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (canJump) Modifier.clickable { env.callbacks.onQuoteJump(header.pid, header.tid) } else Modifier,
            )
        }
    }
}

@Composable
private fun CollapseBlockView(block: PostBlock.Collapse) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    var expanded by rememberSaveable(block.title, block.children.size) { mutableStateOf(false) }
    val titleSuffix = block.title?.takeIf { it.isNotBlank() }?.let { " : $it" }.orEmpty()
    val buttonLabel = "${if (expanded) "点击隐藏内容" else "点击显示内容"}$titleSuffix"
    if (tokens.isMiuix) {
        val nested = env.surfaceDepth > 0
        Column(Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tokens.miuixCollapseButtonBackground(nested))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicText(
                    text = buttonLabel,
                    style = TextStyle(
                        color = tokens.miuixCollapseButtonText,
                        fontSize = cssSp(15f),
                        lineHeight = cssSp(20f),
                        fontWeight = FontWeight.Normal,
                    ),
                )
            }
            AnimatedVisibility(visible = expanded) {
                val contentBg = tokens.miuixSurfaceAtDepth(env.surfaceDepth)
                Column(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .postCard(tokens, background = contentBg, borderColor = null, radiusDp = 12f)
                        .padding(12.dp),
                ) {
                    WithTokens(tokens, surfaceDepthDelta = 1) {
                        PostBlockList(block.children)
                    }
                }
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth()) {
        ClassicActionButton(text = buttonLabel, tokens = tokens, onClick = { expanded = !expanded })
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 5.dp)
                    .border(BorderStroke(1.dp, tokens.collapseBorderColor))
                    .padding(5.dp),
            ) {
                PostBlockList(block.children)
            }
        }
    }
}

@Composable
private fun ListBlockView(block: PostBlock.ListBlock) {
    val tokens = LocalPostBodyEnv.current.tokens
    Column(Modifier.fillMaxWidth().padding(start = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        block.items.forEachIndexed { index, itemBlocks ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                BasicText(
                    text = if (block.ordered) "${index + 1}." else "•",
                    style = TextStyle(color = tokens.secondaryTextColor, fontSize = cssSp(tokens.fontSizeSp), fontWeight = FontWeight.Normal),
                    modifier = Modifier.widthIn(min = 20.dp).padding(end = 6.dp),
                )
                Box(Modifier.weight(1f)) { PostBlockList(itemBlocks) }
            }
        }
    }
}

private data class PlacedTableCell(
    val cell: gov.anzong.androidnga.core.ast.TableCell,
    val row: Int,
    val col: Int,
    val rowSpan: Int,
    val colSpan: Int,
    val isHeader: Boolean,
)

private data class TableGridLayout(
    val placedCells: List<PlacedTableCell>,
    val rowCount: Int,
    val colCount: Int,
)

private fun buildTableGrid(block: PostBlock.Table): TableGridLayout {
    val occupied = HashSet<Long>()
    fun key(r: Int, c: Int) = (r.toLong() shl 32) or (c.toLong() and 0xFFFFFFFFL)
    val placed = mutableListOf<PlacedTableCell>()
    var maxCols = 0
    var maxRows = block.rows.size
    block.rows.forEachIndexed { r, row ->
        var c = 0
        val isHeader = r == 0 && block.rows.size > 1
        for (cell in row.cells) {
            while (key(r, c) in occupied) c++
            val colSpan = cell.colSpan.coerceIn(1, 24)
            val rowSpan = cell.rowSpan.coerceIn(1, 24)
            for (dr in 0 until rowSpan) {
                for (dc in 0 until colSpan) {
                    occupied.add(key(r + dr, c + dc))
                }
            }
            placed.add(PlacedTableCell(cell, r, c, rowSpan, colSpan, isHeader))
            maxCols = maxOf(maxCols, c + colSpan)
            maxRows = maxOf(maxRows, r + rowSpan)
            c += colSpan
        }
    }
    return TableGridLayout(placed, maxRows, maxCols)
}

@Composable
private fun TableBlockView(block: PostBlock.Table) {
    if (block.rows.isEmpty()) return
    val grid = remember(block) { buildTableGrid(block) }
    if (grid.placedCells.isEmpty() || grid.colCount == 0) return
    val tokens = LocalPostBodyEnv.current.tokens
    val density = LocalDensity.current
    if (tokens.isClassic) {
        val cellTokens = remember(tokens) { tokens.copy(fontSizeSp = (tokens.fontSizeSp * 0.875f).coerceAtLeast(11f)) }
        val minColWidthPx = with(density) { 48.dp.roundToPx() }
        val minRowHeightPx = with(density) { 24.dp.roundToPx() }
        WithTokens(cellTokens) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val availableWidthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
                val colWidthsPx = remember(grid, availableWidthPx, minColWidthPx) {
                    computeClassicTableColWidths(grid, availableWidthPx, minColWidthPx)
                }
                val containerMod = if (colWidthsPx.sum() > availableWidthPx) {
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                } else {
                    Modifier.fillMaxWidth()
                }
                Box(containerMod) {
                    TableGridLayoutView(
                        grid = grid,
                        colWidthsPx = colWidthsPx,
                        borderPx = 0,
                        minRowHeightPx = minRowHeightPx,
                        modifier = Modifier.border(BorderStroke(0.5.dp, tokens.tableBorderColor)),
                    ) { item ->
                        Box(
                            modifier = Modifier
                                .border(BorderStroke(0.5.dp, tokens.tableBorderColor))
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            PostBlockList(item.cell.children)
                        }
                    }
                }
            }
        }
        return
    }
    val shape = RoundedCornerShape((tokens.cornerRadiusDp - 2f).coerceAtLeast(6f).dp)
    val cellTokens = remember(tokens) { tokens.copy(fontSizeSp = (tokens.fontSizeSp * 0.9f).coerceAtLeast(12f)) }
    val defaultColWidthPx = with(density) { 96.dp.roundToPx() }
    val minColWidthPx = with(density) { 72.dp.roundToPx() }
    val maxColWidthPx = with(density) { 260.dp.roundToPx() }
    val borderPx = with(density) { 1.dp.roundToPx().coerceAtLeast(1) }
    val minRowHeightPx = with(density) { 32.dp.roundToPx() }
    val colWidthsPx = remember(grid, defaultColWidthPx, minColWidthPx, maxColWidthPx) {
        IntArray(grid.colCount) { defaultColWidthPx }.also { widths ->
            for (item in grid.placedCells) {
                val pct = item.cell.widthPercent ?: continue
                if (item.colSpan == 1) {
                    widths[item.col] = (pct * 3.2f * density.density).roundToInt().coerceIn(minColWidthPx, maxColWidthPx)
                }
            }
        }
    }

    WithTokens(cellTokens) {
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            TableGridLayoutView(
                grid = grid,
                colWidthsPx = colWidthsPx,
                borderPx = borderPx,
                minRowHeightPx = minRowHeightPx,
                modifier = Modifier
                    .clip(shape)
                    .background(tokens.tableBorderColor)
                    .border(BorderStroke(1.dp, tokens.tableBorderColor), shape),
            ) { item ->
                Box(
                    modifier = Modifier
                        .background(if (item.isHeader) tokens.tableHeaderBackground else tokens.collapseBackground)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    PostBlockList(item.cell.children)
                }
            }
        }
    }
}

private fun computeClassicTableColWidths(grid: TableGridLayout, availableWidthPx: Int, minColWidthPx: Int): IntArray {
    val pctByCol = IntArray(grid.colCount) { -1 }
    for (item in grid.placedCells) {
        val pct = item.cell.widthPercent ?: continue
        if (item.colSpan == 1 && pct > 0) pctByCol[item.col] = pct
    }
    val widths = IntArray(grid.colCount)
    var specifiedSum = 0
    var unspecifiedCount = 0
    for (c in 0 until grid.colCount) {
        val pct = pctByCol[c]
        if (pct > 0) {
            widths[c] = (availableWidthPx * pct / 100f).roundToInt().coerceAtLeast(minColWidthPx)
            specifiedSum += widths[c]
        } else {
            unspecifiedCount++
        }
    }
    if (unspecifiedCount > 0) {
        val remaining = (availableWidthPx - specifiedSum).coerceAtLeast(unspecifiedCount * minColWidthPx)
        val each = (remaining / unspecifiedCount).coerceAtLeast(minColWidthPx)
        var lastUnspec = -1
        var used = specifiedSum
        for (c in 0 until grid.colCount) {
            if (pctByCol[c] <= 0) {
                widths[c] = each
                used += each
                lastUnspec = c
            }
        }
        if (lastUnspec >= 0 && used < availableWidthPx) {
            widths[lastUnspec] += availableWidthPx - used
        }
    }
    return widths
}

@Composable
private fun TableGridLayoutView(
    grid: TableGridLayout,
    colWidthsPx: IntArray,
    borderPx: Int,
    minRowHeightPx: Int,
    modifier: Modifier,
    cellContent: @Composable (PlacedTableCell) -> Unit,
) {
    Layout(
        modifier = modifier,
        content = { for (item in grid.placedCells) cellContent(item) },
    ) { measurables, _ ->
        val colOffsets = IntArray(grid.colCount + 1)
        for (c in 0 until grid.colCount) colOffsets[c + 1] = colOffsets[c] + colWidthsPx[c] + borderPx
        val totalWidth = (colOffsets[grid.colCount] - borderPx).coerceAtLeast(0)

        val rowHeights = IntArray(grid.rowCount) { minRowHeightPx }
        val firstPass = measurables.mapIndexed { idx, measurable ->
            val item = grid.placedCells[idx]
            val spanW = (colOffsets[item.col + item.colSpan] - colOffsets[item.col] - borderPx).coerceAtLeast(1)
            val placeable = measurable.measure(Constraints(minWidth = spanW, maxWidth = spanW))
            if (item.rowSpan == 1) rowHeights[item.row] = maxOf(rowHeights[item.row], placeable.height)
            placeable
        }
        for (idx in grid.placedCells.indices) {
            val item = grid.placedCells[idx]
            if (item.rowSpan > 1) {
                var existing = (item.rowSpan - 1) * borderPx
                for (r in item.row until item.row + item.rowSpan) existing += rowHeights[r]
                val needed = firstPass[idx].height - existing
                if (needed > 0) rowHeights[item.row + item.rowSpan - 1] += needed
            }
        }
        val rowOffsets = IntArray(grid.rowCount + 1)
        for (r in 0 until grid.rowCount) rowOffsets[r + 1] = rowOffsets[r] + rowHeights[r] + borderPx
        val totalHeight = (rowOffsets[grid.rowCount] - borderPx).coerceAtLeast(0)

        val finalPlaceables = measurables.mapIndexed { idx, measurable ->
            val item = grid.placedCells[idx]
            val spanW = (colOffsets[item.col + item.colSpan] - colOffsets[item.col] - borderPx).coerceAtLeast(1)
            val spanH = (rowOffsets[item.row + item.rowSpan] - rowOffsets[item.row] - borderPx).coerceAtLeast(1)
            val p = firstPass[idx]
            if (p.height == spanH && p.width == spanW) p else measurable.measure(Constraints.fixed(spanW, spanH))
        }
        layout(totalWidth, totalHeight) {
            finalPlaceables.forEachIndexed { idx, placeable ->
                val item = grid.placedCells[idx]
                placeable.placeRelative(colOffsets[item.col], rowOffsets[item.row])
            }
        }
    }
}

@Composable
private fun CodeBlockView(block: PostBlock.CodeBlock) {
    val tokens = LocalPostBodyEnv.current.tokens
    if (tokens.isClassic) {
        val text = if (block.language.isNullOrBlank()) "Code:\n${block.code}" else block.code
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(tokens.codeBackground)
                .border(BorderStroke(1.dp, tokens.quoteBorderColor))
                .padding(10.dp),
        ) {
            BasicText(
                text = text,
                style = TextStyle(
                    color = tokens.codeTextColor,
                    fontSize = cssSp(tokens.fontSizeSp),
                    lineHeight = cssSp(tokens.fontSizeSp * tokens.lineHeightMultiplier),
                    fontFamily = FontFamily.Monospace,
                ),
            )
        }
        return
    }
    Column(Modifier.postCard(tokens, background = tokens.codeBackground).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        block.language?.takeIf { it.isNotBlank() }?.let { lang ->
            BasicText(lang.uppercase(), style = TextStyle(color = tokens.secondaryTextColor, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold))
        }
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            BasicText(
                text = block.code,
                style = TextStyle(
                    color = tokens.codeTextColor, fontSize = cssSp((tokens.fontSizeSp * 0.85f).coerceIn(11f, 18f)),
                    lineHeight = cssSp(tokens.fontSizeSp * 1.28f), fontFamily = FontFamily.Monospace,
                ),
            )
        }
    }
}

/** Matches WebView CSS px = 1 dp image sizing: small images keep their CSS px size, large ones fit maxWidthDp. */
internal fun resolveImageDisplayDp(
    intrinsicWidthPx: Int,
    intrinsicHeightPx: Int,
    maxWidthDp: Float,
): Pair<Float, Float>? {
    if (intrinsicWidthPx <= 0 || intrinsicHeightPx <= 0 || maxWidthDp <= 0f) return null
    val targetW = intrinsicWidthPx.toFloat().coerceAtMost(maxWidthDp)
    val targetH = (targetW * (intrinsicHeightPx.toFloat() / intrinsicWidthPx.toFloat())).coerceAtLeast(1f)
    return targetW to targetH
}

@Composable
private fun ImageBlockView(
    block: PostBlock.ImageBlock,
    forceShow: Boolean = false,
    cornerRadiusDp: Float = LocalPostBodyEnv.current.tokens.cornerRadiusDp,
    linkUrl: String? = null,
    linkKind: LinkKind = LinkKind.Web,
) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    var revealed by rememberSaveable(block.url, env.showImages, forceShow) { mutableStateOf(forceShow || env.showImages) }
    val targetList = remember(block.fullUrl, env.allImages) { if (env.allImages.contains(block.fullUrl)) env.allImages else listOf(block.fullUrl) }
    val onOpen = {
        if (!linkUrl.isNullOrBlank()) env.callbacks.onLinkClick(linkUrl, linkKind)
        else env.callbacks.onImageClick(block.fullUrl, targetList)
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (revealed) {
            val context = LocalContext.current
            var intrinsicSizePx by remember(block.url) { mutableStateOf<Pair<Int, Int>?>(null) }
            val imageRequest = remember(context, block.url) {
                ImageRequest.Builder(context).data(block.url).size(coil.size.Size.ORIGINAL).crossfade(false).build()
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val maxWidthDp = maxWidth.value.coerceAtLeast(1f)
                val sizeModifier = intrinsicSizePx?.let { (iw, ih) ->
                    resolveImageDisplayDp(iw, ih, maxWidthDp)?.let { (wDp, hDp) ->
                        Modifier.width(wDp.dp).height(hDp.dp)
                    }
                } ?: Modifier.fillMaxWidth().heightIn(min = 64.dp)
                AsyncImage(
                    model = imageRequest,
                    contentDescription = block.caption ?: "帖子图片",
                    contentScale = ContentScale.Fit,
                    onSuccess = { state ->
                        val d = state.result.drawable
                        val w = d.intrinsicWidth
                        val h = d.intrinsicHeight
                        if (w > 0 && h > 0) intrinsicSizePx = w to h
                    },
                    modifier = sizeModifier
                        .clip(RoundedCornerShape(cornerRadiusDp.dp))
                        .let { if (tokens.isClassic) it else it.background(tokens.collapseBackground) }
                        .clickable(onClick = onOpen),
                )
            }
        } else if (tokens.isClassic) {
            val context = LocalContext.current
            val offlineRequest = remember(context) {
                ImageRequest.Builder(context)
                    .data("file:///android_asset/ic_offline_image.png")
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = offlineRequest,
                contentDescription = "点击加载图片",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .heightIn(min = 48.dp, max = 96.dp)
                    .clickable { revealed = true },
            )
        } else {
            Row(
                modifier = Modifier.postCard(tokens).clickable { revealed = true }.padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText("点击加载图片", style = TextStyle(color = tokens.accentColor, fontSize = cssSp(tokens.fontSizeSp * 0.9f), fontWeight = FontWeight.Normal))
                BasicText(
                    "查看大图",
                    style = TextStyle(color = tokens.secondaryTextColor, fontSize = cssSp(tokens.fontSizeSp * 0.8f)),
                    modifier = Modifier.clickable(onClick = onOpen),
                )
            }
        }
        block.caption?.takeIf { it.isNotBlank() }?.let { caption ->
            BasicText(caption, style = TextStyle(color = tokens.secondaryTextColor, fontSize = cssSp((tokens.fontSizeSp * 0.82f).coerceAtLeast(11f))))
        }
    }
}

@Composable
private fun AlbumBlockView(block: PostBlock.Album) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    if (tokens.isClassic) {
        val bg = if (tokens.isDark) Color(0xFF000000) else Color(0xFFE8E8E8)
        val title = block.title?.takeIf { it.isNotBlank() }?.let { "相册列表:$it" } ?: "相册列表"
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(bg)
                .border(BorderStroke(1.dp, Color(0xFF888888)))
                .padding(5.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BasicText(
                text = title,
                style = TextStyle(
                    color = tokens.textColor,
                    fontSize = cssSp(tokens.fontSizeSp),
                    lineHeight = cssSp(tokens.fontSizeSp * tokens.lineHeightMultiplier),
                ),
            )
            for (img in block.images) {
                ImageBlockView(
                    block = PostBlock.ImageBlock(img.url, img.fullUrl, img.caption),
                    cornerRadiusDp = 0f,
                )
            }
        }
        return
    }
    val albumUrls = remember(block.images, env.allImages) { env.allImages.ifEmpty { block.images.map { it.fullUrl } } }
    Column(Modifier.postCard(tokens).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(
            text = block.title?.takeIf { it.isNotBlank() } ?: "相册 (${block.images.size} 张)",
            style = TextStyle(color = tokens.textColor, fontSize = (tokens.fontSizeSp * 0.92f).sp, fontWeight = FontWeight.SemiBold),
        )
        val context = LocalContext.current
        for (rowImages in block.images.chunked(3)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (img in rowImages) {
                    Box(
                        modifier = Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(8.dp))
                            .background(tokens.codeBackground).clickable { env.callbacks.onImageClick(img.fullUrl, albumUrls) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (env.showImages) {
                            val imageRequest = remember(context, img.url) {
                                ImageRequest.Builder(context).data(img.url).crossfade(false).build()
                            }
                            AsyncImage(
                                model = imageRequest,
                                contentDescription = img.caption ?: "相册图片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            BasicText("图片", style = TextStyle(color = tokens.secondaryTextColor, fontSize = 12.sp))
                        }
                    }
                }
                repeat(3 - rowImages.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

internal fun buildClassicDiceText(block: PostBlock.Dice): AnnotatedString = buildAnnotatedString {
    val raw = block.rawText.ifBlank { "ROLL:${block.expression}=${block.total}" }
    val firstEq = raw.indexOf('=')
    val lastEq = raw.lastIndexOf('=')
    when {
        firstEq > 0 && lastEq > firstEq -> {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(raw.substring(0, firstEq)) }
            append(raw.substring(firstEq, lastEq + 1))
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(raw.substring(lastEq + 1)) }
        }
        firstEq > 0 -> {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(raw.substring(0, firstEq)) }
            append("=")
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(raw.substring(firstEq + 1)) }
        }
        else -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(raw) }
    }
}

@Composable
private fun DiceBlockView(block: PostBlock.Dice) {
    val tokens = LocalPostBodyEnv.current.tokens
    if (tokens.isClassic) {
        val text = remember(block) { buildClassicDiceText(block) }
        BasicText(
            text = text,
            style = TextStyle(
                color = tokens.textColor,
                fontSize = cssSp(tokens.fontSizeSp),
                lineHeight = cssSp(tokens.fontSizeSp * tokens.lineHeightMultiplier),
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    Row(
        modifier = Modifier.postCard(tokens, background = tokens.chipBackground.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.clip(RoundedCornerShape(6.dp)).background(tokens.accentColor.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 4.dp)) {
            BasicText("ROLL", style = TextStyle(color = tokens.accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace))
        }
        Column(Modifier.weight(1f)) {
            BasicText(block.expression.ifBlank { "掷骰" }, style = TextStyle(color = tokens.textColor, fontSize = (tokens.fontSizeSp * 0.92f).sp, fontWeight = FontWeight.SemiBold))
            val detail = if (block.rolls.isNotEmpty()) "${block.rolls.joinToString(" + ")} = ${block.total}" else block.rawText
            BasicText(detail, style = TextStyle(color = tokens.secondaryTextColor, fontSize = (tokens.fontSizeSp * 0.85f).sp, fontFamily = FontFamily.Monospace))
        }
    }
}

@Composable
private fun VoteBlockView(block: PostBlock.Vote) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    if (tokens.isClassic) {
        val noticeColor = if (tokens.isDark) Color(0xFFFF6666) else Color(0xFFFF0000)
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PostHairline(tokens.dividerColor)
            BasicText(
                text = "本楼有投票/投注内容，在菜单中点击投票/投注按钮",
                style = TextStyle(
                    color = noticeColor,
                    fontSize = cssSp(tokens.fontSizeSp),
                    lineHeight = cssSp(tokens.fontSizeSp * tokens.lineHeightMultiplier),
                ),
                modifier = Modifier.clickable { env.callbacks.onVoteSubmit(block.voteId, emptyList()) },
            )
            for (option in block.options) {
                BasicText(
                    text = "${option.label}\u2003${option.count}人",
                    style = TextStyle(
                        color = tokens.textColor,
                        fontSize = cssSp(tokens.fontSizeSp),
                        lineHeight = cssSp(tokens.fontSizeSp * tokens.lineHeightMultiplier),
                    ),
                )
            }
        }
        return
    }
    val computedTotal = remember(block.options, block.totalVotes) { maxOf(block.totalVotes, block.options.sumOf { it.count }, 1) }

    Column(Modifier.postCard(tokens).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            BasicText(block.title?.takeIf { it.isNotBlank() } ?: "投票/投注", style = TextStyle(color = tokens.textColor, fontSize = (tokens.fontSizeSp * 0.96f).sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
            if (block.options.isNotEmpty()) {
                BasicText(if (block.isMultiSelect) "多选" else "单选", style = TextStyle(color = tokens.secondaryTextColor, fontSize = 11.sp))
            }
        }
        for (option in block.options) {
            val ratio = (option.count.toFloat() / computedTotal.toFloat()).coerceIn(0f, 1f)
            Column(
                modifier = Modifier.postCard(
                    tokens,
                    background = tokens.quoteBackground,
                    borderColor = tokens.collapseBorderColor,
                    radiusDp = 8f,
                ).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    BasicText(option.label, style = TextStyle(color = tokens.textColor, fontSize = (tokens.fontSizeSp * 0.9f).sp), modifier = Modifier.weight(1f))
                    if (option.count > 0 || block.totalVotes > 0) {
                        BasicText("${option.count} (${(ratio * 100f).roundToInt()}%)", style = TextStyle(color = tokens.secondaryTextColor, fontSize = 11.sp))
                    }
                }
                if (option.count > 0 || block.totalVotes > 0) {
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(tokens.dividerColor)) {
                        Box(Modifier.fillMaxWidth(ratio).fillMaxHeight().background(tokens.accentColor))
                    }
                }
            }
        }
        Box(
            modifier = Modifier.clip(RoundedCornerShape(8.dp))
                .background(tokens.accentColor)
                .clickable { env.callbacks.onVoteSubmit(block.voteId, emptyList()) }
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            BasicText("参与投票/投注", style = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium))
        }
    }
}

@Composable
private fun MediaCardView(badge: String, title: String, subtitle: String, onClick: () -> Unit) {
    val tokens = LocalPostBodyEnv.current.tokens
    if (tokens.isClassic) {
        ClassicActionButton(text = "[$badge] $title", tokens = tokens, onClick = onClick)
        return
    }
    Row(
        modifier = Modifier.postCard(tokens).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.clip(RoundedCornerShape(6.dp)).background(tokens.chipBackground).padding(horizontal = 8.dp, vertical = 4.dp)) {
            BasicText(badge, style = TextStyle(color = tokens.chipTextColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold))
        }
        Column(Modifier.weight(1f)) {
            BasicText(title, style = TextStyle(color = tokens.linkColor, fontSize = (tokens.fontSizeSp * 0.92f).sp, fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(subtitle, style = TextStyle(color = tokens.secondaryTextColor, fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val AUDIO_EXTENSIONS = setOf("mp3", "wav", "aac", "ogg", "m4a", "flac")
private val VIDEO_EXTENSIONS = setOf("mp4", "webm", "mkv", "mov")

@Composable
private fun AttachmentSection(attachments: List<AttachmentItem>) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    if (tokens.isMiuix) {
        Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(
                text = "附件",
                style = TextStyle(color = tokens.miuixAttachTitleColor, fontSize = cssSp(14f), fontWeight = FontWeight.Normal),
            )
            Column(
                modifier = Modifier
                    .postCard(tokens, background = tokens.miuixSurfaceAtDepth(0), borderColor = null, radiusDp = 16f)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AttachmentItemsList(attachments)
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(top = if (tokens.isClassic) 12.dp else 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(
            text = "附件",
            style = TextStyle(color = tokens.textColor, fontSize = cssSp(tokens.fontSizeSp), fontWeight = FontWeight.Normal),
        )
        PostHairline(tokens.dividerColor)
        Column(
            modifier = Modifier
                .let { if (tokens.isClassic) it else it.fillMaxWidth() }
                .border(BorderStroke(1.dp, tokens.classicAttachBorderColor))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AttachmentItemsList(attachments)
        }
    }
}

@Composable
private fun AttachmentItemsList(attachments: List<AttachmentItem>) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    for (item in attachments) {
        val ext = item.name.substringAfterLast('.', "").lowercase()
        when {
            item.isImage -> CollapsibleImageAttachment(item)
            ext in AUDIO_EXTENSIONS -> if (tokens.isMiuix) {
                MediaCardView("音频附件", item.name.ifBlank { "播放音频" }, item.fullUrl) {
                    env.callbacks.onAudioClick(item.fullUrl, item.name)
                }
            } else {
                ClassicAttachmentLink(item.name.ifBlank { "nga_audio.mp3" }, tokens) {
                    env.callbacks.onAudioClick(item.fullUrl, item.name)
                }
            }
            ext in VIDEO_EXTENSIONS -> if (tokens.isMiuix) {
                MediaCardView("视频附件", item.name.ifBlank { "播放视频" }, item.fullUrl) {
                    env.callbacks.onVideoClick(item.fullUrl, item.name)
                }
            } else {
                ClassicAttachmentLink(item.name.ifBlank { "nga_video.mp4" }, tokens) {
                    env.callbacks.onVideoClick(item.fullUrl, item.name)
                }
            }
            else -> if (tokens.isMiuix) {
                Row(
                    modifier = Modifier.postCard(
                        tokens,
                        background = tokens.miuixAttachButtonBackground,
                        borderColor = null,
                        radiusDp = 12f,
                    ).clickable { env.callbacks.onAttachmentClick(item) }.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        item.name.ifBlank { item.url },
                        style = TextStyle(color = tokens.miuixAttachButtonTint, fontSize = cssSp(15f)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    item.sizeBytes?.let { BasicText(formatFileSize(it), style = TextStyle(color = tokens.secondaryTextColor, fontSize = cssSp(11f))) }
                }
            } else {
                ClassicAttachmentLink(item.name.ifBlank { item.url }, tokens) {
                    env.callbacks.onAttachmentClick(item)
                }
            }
        }
    }
}

@Composable
private fun ClassicAttachmentLink(label: String, tokens: PostBodyTokens, onClick: () -> Unit) {
    BasicText(
        text = label,
        style = TextStyle(
            color = tokens.linkColor,
            fontSize = cssSp(tokens.fontSizeSp * 0.9f),
            textDecoration = TextDecoration.Underline,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun CollapsibleImageAttachment(item: AttachmentItem) {
    val tokens = LocalPostBodyEnv.current.tokens
    var expanded by rememberSaveable(item.fullUrl) { mutableStateOf(false) }
    if (expanded) {
        ImageBlockView(
            block = PostBlock.ImageBlock(item.url, item.fullUrl, caption = null),
            forceShow = true,
            cornerRadiusDp = if (tokens.isMiuix) 12f else 0f,
        )
        return
    }
    if (tokens.isMiuix) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(tokens.miuixAttachButtonBackground)
                .clickable { expanded = true }
                .padding(start = 12.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_miuix_image),
                contentDescription = null,
                colorFilter = ColorFilter.tint(tokens.miuixAttachButtonTint),
                modifier = Modifier.size(20.dp),
            )
            BasicText(
                text = "点击显示附件",
                style = TextStyle(
                    color = tokens.miuixAttachButtonTint,
                    fontSize = cssSp(15f),
                    lineHeight = cssSp(20f),
                    fontWeight = FontWeight.Normal,
                ),
            )
        }
        return
    }
    ClassicActionButton(text = "点击显示附件", tokens = tokens, onClick = { expanded = true })
}

@Composable
private fun CommentSection(comments: List<CommentItem>) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    val context = LocalContext.current
    if (tokens.isMiuix) {
        val metaPx = (tokens.fontSizeSp * 0.85f).coerceAtLeast(11f)
        val metaSize = cssSp(metaPx)
        Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText(
                text = "贴条",
                style = TextStyle(color = tokens.miuixMetaTimeColor, fontSize = metaSize, fontWeight = FontWeight.Normal),
            )
            WithTokens(tokens, surfaceDepthDelta = 1) {
                for (comment in comments) {
                    val canClickAuthor = isClickableUser(comment.authorId, comment.author)
                    Column(
                        modifier = Modifier
                            .postCard(tokens, background = tokens.miuixSurfaceAtDepth(0), borderColor = null, radiusDp = 16f)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!comment.avatarUrl.isNullOrBlank()) {
                                val avatarRequest = remember(context, comment.avatarUrl) {
                                    ImageRequest.Builder(context).data(comment.avatarUrl).crossfade(false).build()
                                }
                                AsyncImage(
                                    model = avatarRequest,
                                    contentDescription = comment.author,
                                    placeholder = painterResource(R.drawable.ic_person),
                                    error = painterResource(R.drawable.ic_person),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(32.dp).clip(CircleShape),
                                )
                            } else {
                                Box(
                                    modifier = Modifier.size(32.dp).clip(CircleShape).background(tokens.miuixSurfaceAtDepth(1)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        painter = painterResource(R.drawable.ic_person),
                                        contentDescription = comment.author,
                                        colorFilter = ColorFilter.tint(tokens.miuixMetaTimeColor),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                BasicText(
                                    text = comment.author,
                                    style = TextStyle(
                                        color = tokens.miuixMetaAuthorColor(canClickAuthor),
                                        fontSize = metaSize,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = if (canClickAuthor) {
                                        Modifier.clickable { env.callbacks.onUserClick(comment.authorId, comment.author) }
                                    } else {
                                        Modifier
                                    },
                                )
                                if (comment.postTime.isNotBlank()) {
                                    BasicText(
                                        text = "(${comment.postTime})",
                                        style = TextStyle(
                                            color = tokens.miuixMetaTimeColor,
                                            fontSize = cssSp((metaPx * 0.9f).coerceAtLeast(10f)),
                                            fontWeight = FontWeight.Normal,
                                        ),
                                    )
                                }
                            }
                        }
                        PostBlockList(comment.blocks)
                    }
                }
            }
        }
        return
    }
    if (tokens.isClassic) {
        ClassicCommentSection(comments)
        return
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(
            text = "评论",
            style = TextStyle(color = tokens.textColor, fontSize = cssSp(tokens.fontSizeSp), fontWeight = FontWeight.Normal),
        )
        PostHairline(tokens.dividerColor)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(BorderStroke(1.dp, tokens.classicCommentBorderColor)),
        ) {
            WithTokens(tokens, surfaceDepthDelta = 1) {
                comments.forEachIndexed { idx, comment ->
                    val canClickAuthor = isClickableUser(comment.authorId, comment.author)
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!comment.avatarUrl.isNullOrBlank()) {
                                val avatarRequest = remember(context, comment.avatarUrl) {
                                    ImageRequest.Builder(context).data(comment.avatarUrl).crossfade(false).build()
                                }
                                AsyncImage(
                                    model = avatarRequest,
                                    contentDescription = comment.author,
                                    placeholder = painterResource(R.drawable.ic_person),
                                    error = painterResource(R.drawable.ic_person),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(32.dp).clip(CircleShape),
                                )
                            } else {
                                Image(
                                    painter = painterResource(R.drawable.ic_person),
                                    contentDescription = comment.author,
                                    colorFilter = ColorFilter.tint(tokens.secondaryTextColor),
                                    modifier = Modifier.size(32.dp).clip(CircleShape),
                                )
                            }
                            BasicText(
                                text = comment.author,
                                style = TextStyle(
                                    color = if (canClickAuthor) tokens.linkColor else tokens.textColor,
                                    fontSize = cssSp(tokens.fontSizeSp),
                                    fontWeight = FontWeight.Bold,
                                ),
                                modifier = if (canClickAuthor) {
                                    Modifier.clickable { env.callbacks.onUserClick(comment.authorId.takeIf { it.isNotBlank() }, comment.author) }
                                } else {
                                    Modifier
                                },
                            )
                            if (comment.postTime.isNotBlank()) {
                                BasicText(
                                    text = "(${comment.postTime})",
                                    style = TextStyle(color = tokens.textColor, fontSize = cssSp(tokens.fontSizeSp), fontWeight = FontWeight.Bold),
                                )
                            }
                        }
                        PostBlockList(comment.blocks)
                    }
                    if (idx < comments.lastIndex) PostHairline(tokens.classicCommentBorderColor)
                }
            }
        }
    }
}

@Composable
private fun ClassicCommentSection(comments: List<CommentItem>) {
    val env = LocalPostBodyEnv.current
    val tokens = env.tokens
    val context = LocalContext.current
    val density = LocalDensity.current
    val avatarSizeSp = with(density) { 32.dp.toSp() }
    val defaultAvatar = painterResource(MessageR.drawable.default_avatar)

    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(
            text = "评论",
            style = TextStyle(color = tokens.textColor, fontSize = cssSp(tokens.fontSizeSp), fontWeight = FontWeight.Normal),
        )
        PostHairline(tokens.dividerColor)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(BorderStroke(1.dp, tokens.classicCommentBorderColor)),
        ) {
            WithTokens(tokens, surfaceDepthDelta = 1) {
                comments.forEachIndexed { idx, comment ->
                    val canClickAuthor = isClickableUser(comment.authorId, comment.author)
                    val avatarSlotId = "classic_comment_avatar"
                    val avatarInline = remember(comment.avatarUrl, avatarSizeSp, context) {
                        mapOf(
                            avatarSlotId to InlineTextContent(
                                placeholder = Placeholder(
                                    width = avatarSizeSp,
                                    height = avatarSizeSp,
                                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                                ),
                            ) {
                                val avatarUrl = comment.avatarUrl?.takeIf { it.isNotBlank() }
                                if (avatarUrl != null) {
                                    val avatarRequest = remember(context, avatarUrl) {
                                        ImageRequest.Builder(context).data(avatarUrl).crossfade(false).build()
                                    }
                                    AsyncImage(
                                        model = avatarRequest,
                                        contentDescription = comment.author,
                                        placeholder = defaultAvatar,
                                        error = defaultAvatar,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                                    )
                                } else {
                                    Image(
                                        painter = defaultAvatar,
                                        contentDescription = comment.author,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                                    )
                                }
                            },
                        )
                    }
                    val authorPrefix: AnnotatedString.Builder.() -> Unit = remember(comment, canClickAuthor, tokens, env.callbacks) {
                        {
                            appendInlineContent(avatarSlotId, "[头像]")
                            append(" ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = tokens.textColor)) {
                                if (canClickAuthor) {
                                    withLink(
                                        LinkAnnotation.Clickable(
                                            tag = "comment_author",
                                            styles = TextLinkStyles(SpanStyle(color = tokens.textColor, fontWeight = FontWeight.Bold)),
                                        ) {
                                            env.callbacks.onUserClick(comment.authorId.takeIf { it.isNotBlank() }, comment.author)
                                        },
                                    ) {
                                        append(comment.author)
                                    }
                                } else {
                                    append(comment.author)
                                }
                                if (comment.postTime.isNotBlank()) {
                                    append(" (${comment.postTime})")
                                }
                            }
                            if (comment.blocks.isNotEmpty()) append(" ")
                        }
                    }

                    val firstBlock = comment.blocks.firstOrNull()
                    val firstParagraphSegments = remember(firstBlock) {
                        if (firstBlock is PostBlock.Paragraph && firstBlock.inlines.isNotEmpty()) {
                            splitParagraphSegments(firstBlock.inlines)
                        } else {
                            emptyList()
                        }
                    }
                    val firstTextRun = firstParagraphSegments.firstOrNull() as? ParagraphSegment.TextRun

                    Column(
                        modifier = Modifier.fillMaxWidth().padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(tokens.blockSpacingDp.dp),
                    ) {
                        if (firstTextRun != null) {
                            PostInlineText(
                                inlines = firstTextRun.inlines,
                                tokens = tokens,
                                showImages = env.showImages,
                                allImages = env.allImages,
                                callbacks = env.callbacks,
                                prefix = authorPrefix,
                                extraInlineContent = avatarInline,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            for (segment in firstParagraphSegments.drop(1)) {
                                when (segment) {
                                    is ParagraphSegment.TextRun -> PostInlineText(
                                        segment.inlines, tokens, env.showImages, env.allImages, env.callbacks,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    is ParagraphSegment.ImageRun -> ImageBlockView(
                                        block = PostBlock.ImageBlock(segment.url, segment.fullUrl),
                                        linkUrl = segment.linkUrl,
                                        linkKind = segment.linkKind,
                                    )
                                }
                            }
                            val tailBlocks = comment.blocks.drop(1)
                            if (tailBlocks.isNotEmpty()) PostBlockList(tailBlocks)
                        } else {
                            PostInlineText(
                                inlines = emptyList(),
                                tokens = tokens,
                                showImages = env.showImages,
                                allImages = env.allImages,
                                callbacks = env.callbacks,
                                prefix = authorPrefix,
                                extraInlineContent = avatarInline,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (comment.blocks.isNotEmpty()) PostBlockList(comment.blocks)
                        }
                    }
                    if (idx < comments.lastIndex) PostHairline(tokens.classicCommentBorderColor)
                }
            }
        }
    }
}

@Composable
private fun SignatureSection(blocks: List<PostBlock>) {
    val tokens = LocalPostBodyEnv.current.tokens
    Column(Modifier.fillMaxWidth().padding(top = if (tokens.isClassic) 12.dp else 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(
            text = "签名",
            style = TextStyle(color = tokens.textColor, fontSize = cssSp(tokens.fontSizeSp), fontWeight = FontWeight.Normal),
        )
        PostHairline(tokens.dividerColor)
        PostBlockList(blocks)
    }
}

private fun collectImageUrls(document: PostDocument): List<String> {
    val out = LinkedHashSet<String>()
    fun walk(blocks: List<PostBlock>) {
        for (block in blocks) when (block) {
            is PostBlock.ImageBlock -> out += block.fullUrl
            is PostBlock.Album -> block.images.forEach { out += it.fullUrl }
            is PostBlock.Quote -> walk(block.children)
            is PostBlock.Collapse -> walk(block.children)
            is PostBlock.Align -> walk(block.children)
            is PostBlock.ListBlock -> block.items.forEach(::walk)
            is PostBlock.Table -> block.rows.forEach { r -> r.cells.forEach { walk(it.children) } }
            else -> Unit
        }
    }
    walk(document.blocks)
    document.attachments.filter { it.isImage }.forEach { out += it.fullUrl }
    return out.toList()
}

private fun formatFileSize(bytes: Long): String = when {
    bytes < 1024L -> "${bytes}B"
    bytes < 1024L * 1024L -> String.format("%.1fKB", bytes / 1024.0)
    else -> String.format("%.2fMB", bytes / (1024.0 * 1024.0))
}
