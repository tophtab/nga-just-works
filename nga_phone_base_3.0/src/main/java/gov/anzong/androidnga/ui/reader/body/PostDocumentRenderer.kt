package gov.anzong.androidnga.ui.reader.body

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import gov.anzong.androidnga.core.ast.AttachmentItem
import gov.anzong.androidnga.core.ast.CommentItem
import gov.anzong.androidnga.core.ast.PostBlock
import gov.anzong.androidnga.core.ast.PostDocument
import gov.anzong.androidnga.core.ast.QuoteHeader
import gov.anzong.androidnga.core.ast.TextAlignMode
import kotlin.math.roundToInt

/**
 * Pure Compose, dual-appearance (Classic M3 / Miuix) post document renderer backed by [PostDocument].
 * Replaces legacy WebView + HTML templates for every floor body, quote, collapse, table, code block,
 * image, album, dice, vote, audio/video link, attachment list, comment list, signature and tail.
 */
@Composable
fun PostDocumentRenderer(
    document: PostDocument,
    tokens: PostBodyTokens,
    showImages: Boolean,
    showSignature: Boolean = false,
    callbacks: PostBodyCallbacks = PostBodyCallbacks(),
    modifier: Modifier = Modifier,
) {
    val allImages = remember(document) {
        if (document.imageUrls.isNotEmpty()) {
            document.imageUrls
        } else {
            collectImageUrls(document)
        }
    }

    SelectionContainer(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(tokens.blockSpacingDp.dp),
        ) {
            PostBlockList(
                blocks = document.blocks,
                tokens = tokens,
                showImages = showImages,
                allImages = allImages,
                callbacks = callbacks,
            )

            if (document.attachments.isNotEmpty()) {
                AttachmentSection(
                    attachments = document.attachments,
                    tokens = tokens,
                    showImages = showImages,
                    allImages = allImages,
                    callbacks = callbacks,
                )
            }

            if (document.comments.isNotEmpty()) {
                CommentSection(
                    comments = document.comments,
                    tokens = tokens,
                    showImages = showImages,
                    allImages = allImages,
                    callbacks = callbacks,
                )
            }

            if (showSignature && document.signature.isNotEmpty()) {
                SignatureSection(
                    blocks = document.signature,
                    tokens = tokens,
                    showImages = showImages,
                    allImages = allImages,
                    callbacks = callbacks,
                )
            }

            val tail = document.clientTail?.takeIf { it.isNotBlank() }
            if (tail != null) {
                BasicText(
                    text = tail,
                    style = TextStyle(
                        color = tokens.secondaryTextColor,
                        fontSize = (tokens.fontSizeSp * 0.78f).coerceAtLeast(11f).sp,
                    ),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun PostBlockList(
    blocks: List<PostBlock>,
    tokens: PostBodyTokens,
    showImages: Boolean,
    allImages: List<String>,
    callbacks: PostBodyCallbacks,
    textAlign: TextAlign = TextAlign.Start,
    depth: Int = 0,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(tokens.blockSpacingDp.dp),
    ) {
        for (block in blocks) {
            PostBlockNode(
                block = block,
                tokens = tokens,
                showImages = showImages,
                allImages = allImages,
                callbacks = callbacks,
                textAlign = textAlign,
                depth = depth,
            )
        }
    }
}

@Composable
private fun PostBlockNode(
    block: PostBlock,
    tokens: PostBodyTokens,
    showImages: Boolean,
    allImages: List<String>,
    callbacks: PostBodyCallbacks,
    textAlign: TextAlign,
    depth: Int,
) {
    when (block) {
        is PostBlock.Paragraph -> {
            if (block.inlines.isNotEmpty()) {
                PostInlineText(
                    inlines = block.inlines,
                    tokens = tokens,
                    showImages = showImages,
                    allImages = allImages,
                    callbacks = callbacks,
                    textAlign = textAlign,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        is PostBlock.Heading -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PostInlineText(
                    inlines = block.title,
                    tokens = tokens,
                    showImages = showImages,
                    allImages = allImages,
                    callbacks = callbacks,
                    textAlign = textAlign,
                    fontSizeOverrideSp = (tokens.fontSizeSp * 1.15f).coerceAtMost(28f),
                    fontWeightOverride = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(tokens.dividerColor),
                )
            }
        }

        is PostBlock.Align -> {
            val mapped = when (block.alignment) {
                TextAlignMode.Left -> TextAlign.Start
                TextAlignMode.Center -> TextAlign.Center
                TextAlignMode.Right -> TextAlign.End
            }
            PostBlockList(
                blocks = block.children,
                tokens = tokens,
                showImages = showImages,
                allImages = allImages,
                callbacks = callbacks,
                textAlign = mapped,
                depth = depth + 1,
            )
        }

        is PostBlock.Quote -> QuoteBlockView(
            block = block,
            tokens = tokens,
            showImages = showImages,
            allImages = allImages,
            callbacks = callbacks,
            depth = depth,
        )

        is PostBlock.Collapse -> CollapseBlockView(
            block = block,
            tokens = tokens,
            showImages = showImages,
            allImages = allImages,
            callbacks = callbacks,
            depth = depth,
        )

        is PostBlock.ListBlock -> ListBlockView(
            block = block,
            tokens = tokens,
            showImages = showImages,
            allImages = allImages,
            callbacks = callbacks,
            depth = depth,
        )

        is PostBlock.Table -> TableBlockView(
            block = block,
            tokens = tokens,
            showImages = showImages,
            allImages = allImages,
            callbacks = callbacks,
            depth = depth,
        )

        is PostBlock.CodeBlock -> CodeBlockView(
            block = block,
            tokens = tokens,
        )

        is PostBlock.ImageBlock -> ImageBlockView(
            block = block,
            tokens = tokens,
            showImages = showImages,
            allImages = allImages,
            callbacks = callbacks,
        )

        is PostBlock.Album -> AlbumBlockView(
            block = block,
            tokens = tokens,
            showImages = showImages,
            allImages = allImages,
            callbacks = callbacks,
        )

        is PostBlock.Dice -> DiceBlockView(
            block = block,
            tokens = tokens,
        )

        is PostBlock.Vote -> VoteBlockView(
            block = block,
            tokens = tokens,
            callbacks = callbacks,
        )

        is PostBlock.Audio -> MediaCardView(
            badge = "音频",
            title = block.title?.takeIf { it.isNotBlank() } ?: "点击播放音频",
            subtitle = block.url,
            tokens = tokens,
            onClick = { callbacks.onAudioClick(block.url, block.title) },
        )

        is PostBlock.VideoLink -> MediaCardView(
            badge = block.provider?.takeIf { it.isNotBlank() } ?: "视频",
            title = block.title?.takeIf { it.isNotBlank() } ?: "打开视频链接",
            subtitle = block.url,
            tokens = tokens,
            onClick = { callbacks.onVideoClick(block.url, block.title) },
        )

        PostBlock.Divider -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .height(1.dp)
                    .background(tokens.dividerColor),
            )
        }
    }
}

@Composable
private fun QuoteBlockView(
    block: PostBlock.Quote,
    tokens: PostBodyTokens,
    showImages: Boolean,
    allImages: List<String>,
    callbacks: PostBodyCallbacks,
    depth: Int,
) {
    val shape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    val quoteTokens = remember(tokens) {
        tokens.copy(fontSizeSp = (tokens.fontSizeSp * 0.94f).coerceAtLeast(12f))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(tokens.quoteBackground),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(tokens.quoteBorderColor),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            block.header?.let { header ->
                QuoteHeaderRow(
                    header = header,
                    tokens = quoteTokens,
                    callbacks = callbacks,
                )
            }
            if (block.children.isNotEmpty()) {
                PostBlockList(
                    blocks = block.children,
                    tokens = quoteTokens,
                    showImages = showImages,
                    allImages = allImages,
                    callbacks = callbacks,
                    depth = depth + 1,
                )
            }
        }
    }
}

@Composable
private fun QuoteHeaderRow(
    header: QuoteHeader,
    tokens: PostBodyTokens,
    callbacks: PostBodyCallbacks,
) {
    val label = remember(header) {
        val parts = mutableListOf<String>()
        header.author?.takeIf { it.isNotBlank() }?.let { parts += it }
        header.timestamp?.takeIf { it.isNotBlank() }?.let { parts += it }
        when {
            parts.isNotEmpty() -> "回复 ${parts.joinToString(" · ")}"
            !header.rawSummary.isNullOrBlank() -> header.rawSummary!!
            else -> "引用内容"
        }
    }
    val canJump = !header.pid.isNullOrBlank() || !header.tid.isNullOrBlank()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (canJump) {
                    Modifier.clickable { callbacks.onQuoteJump(header.pid, header.tid) }
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = if (canJump) tokens.linkColor else tokens.secondaryTextColor,
                fontSize = (tokens.fontSizeSp * 0.85f).coerceAtLeast(11f).sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (canJump) {
            BasicText(
                text = "跳转 ›",
                style = TextStyle(
                    color = tokens.linkColor,
                    fontSize = (tokens.fontSizeSp * 0.8f).coerceAtLeast(11f).sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }
    }
}

@Composable
private fun CollapseBlockView(
    block: PostBlock.Collapse,
    tokens: PostBodyTokens,
    showImages: Boolean,
    allImages: List<String>,
    callbacks: PostBodyCallbacks,
    depth: Int,
) {
    var expanded by rememberSaveable(block.title, block.children.size) { mutableStateOf(false) }
    val shape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    val headerLabel = block.title?.takeIf { it.isNotBlank() } ?: "折叠内容"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tokens.collapseBackground)
            .border(BorderStroke(1.dp, tokens.collapseBorderColor), shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                text = if (expanded) "▾ $headerLabel" else "▸ $headerLabel",
                style = TextStyle(
                    color = tokens.accentColor,
                    fontSize = (tokens.fontSizeSp * 0.92f).coerceAtLeast(12f).sp,
                    fontWeight = FontWeight.Medium,
                ),
                modifier = Modifier.weight(1f),
            )
            BasicText(
                text = if (expanded) "收起" else "展开",
                style = TextStyle(
                    color = tokens.secondaryTextColor,
                    fontSize = (tokens.fontSizeSp * 0.8f).coerceAtLeast(11f).sp,
                ),
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .height(1.dp)
                        .background(tokens.dividerColor),
                )
                PostBlockList(
                    blocks = block.children,
                    tokens = tokens,
                    showImages = showImages,
                    allImages = allImages,
                    callbacks = callbacks,
                    depth = depth + 1,
                )
            }
        }
    }
}

@Composable
private fun ListBlockView(
    block: PostBlock.ListBlock,
    tokens: PostBodyTokens,
    showImages: Boolean,
    allImages: List<String>,
    callbacks: PostBodyCallbacks,
    depth: Int,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        block.items.forEachIndexed { index, itemBlocks ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                BasicText(
                    text = if (block.ordered) "${index + 1}." else "•",
                    style = TextStyle(
                        color = tokens.secondaryTextColor,
                        fontSize = tokens.fontSizeSp.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    modifier = Modifier
                        .widthIn(min = 20.dp)
                        .padding(end = 6.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    PostBlockList(
                        blocks = itemBlocks,
                        tokens = tokens,
                        showImages = showImages,
                        allImages = allImages,
                        callbacks = callbacks,
                        depth = depth + 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun TableBlockView(
    block: PostBlock.Table,
    tokens: PostBodyTokens,
    showImages: Boolean,
    allImages: List<String>,
    callbacks: PostBodyCallbacks,
    depth: Int,
) {
    if (block.rows.isEmpty()) return
    val shape = RoundedCornerShape((tokens.cornerRadiusDp - 2f).coerceAtLeast(6f).dp)
    val cellTokens = remember(tokens) {
        tokens.copy(fontSizeSp = (tokens.fontSizeSp * 0.9f).coerceAtLeast(12f))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        Column(
            modifier = Modifier
                .clip(shape)
                .border(BorderStroke(1.dp, tokens.tableBorderColor), shape),
        ) {
            block.rows.forEachIndexed { rowIndex, tableRow ->
                val isHeader = rowIndex == 0 && block.rows.size > 1
                Row(
                    modifier = Modifier
                        .height(IntrinsicSize.Min)
                        .background(
                            if (isHeader) tokens.tableHeaderBackground else tokens.collapseBackground.copy(alpha = 0.25f),
                        ),
                ) {
                    tableRow.cells.forEachIndexed { colIndex, cell ->
                        val minWidth = when {
                            cell.widthPercent != null -> (cell.widthPercent!! * 3.2f).coerceIn(72f, 260f).dp
                            cell.colSpan > 1 -> (96 * cell.colSpan).coerceAtMost(320).dp
                            else -> 96.dp
                        }
                        Box(
                            modifier = Modifier
                                .widthIn(min = minWidth, max = 280.dp)
                                .fillMaxHeight()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            PostBlockList(
                                blocks = cell.children,
                                tokens = cellTokens,
                                showImages = showImages,
                                allImages = allImages,
                                callbacks = callbacks,
                                depth = depth + 1,
                            )
                        }
                        if (colIndex < tableRow.cells.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(tokens.tableBorderColor),
                            )
                        }
                    }
                }
                if (rowIndex < block.rows.lastIndex) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(tokens.tableBorderColor),
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeBlockView(
    block: PostBlock.CodeBlock,
    tokens: PostBodyTokens,
) {
    val shape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tokens.codeBackground)
            .border(BorderStroke(1.dp, tokens.collapseBorderColor), shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val lang = block.language?.takeIf { it.isNotBlank() }
        if (lang != null) {
            BasicText(
                text = lang.uppercase(),
                style = TextStyle(
                    color = tokens.secondaryTextColor,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            BasicText(
                text = block.code,
                style = TextStyle(
                    color = tokens.codeTextColor,
                    fontSize = (tokens.fontSizeSp * 0.85f).coerceIn(11f, 18f).sp,
                    lineHeight = (tokens.fontSizeSp * 1.28f).sp,
                    fontFamily = FontFamily.Monospace,
                ),
            )
        }
    }
}

@Composable
private fun ImageBlockView(
    block: PostBlock.ImageBlock,
    tokens: PostBodyTokens,
    showImages: Boolean,
    allImages: List<String>,
    callbacks: PostBodyCallbacks,
) {
    var revealed by rememberSaveable(block.url, showImages) { mutableStateOf(showImages) }
    val shape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    val targetList = remember(block.fullUrl, allImages) {
        if (allImages.contains(block.fullUrl)) allImages else listOf(block.fullUrl)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (revealed) {
            val context = LocalContext.current
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(block.url)
                    .crossfade(true)
                    .build(),
                contentDescription = block.caption ?: "帖子图片",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp, max = 560.dp)
                    .clip(shape)
                    .background(tokens.collapseBackground)
                    .clickable { callbacks.onImageClick(block.fullUrl, targetList) },
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(tokens.collapseBackground)
                    .border(BorderStroke(1.dp, tokens.collapseBorderColor), shape)
                    .clickable { revealed = true }
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText(
                    text = "点击加载图片",
                    style = TextStyle(
                        color = tokens.accentColor,
                        fontSize = (tokens.fontSizeSp * 0.9f).sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
                BasicText(
                    text = "查看大图",
                    style = TextStyle(
                        color = tokens.secondaryTextColor,
                        fontSize = (tokens.fontSizeSp * 0.8f).sp,
                    ),
                    modifier = Modifier.clickable {
                        callbacks.onImageClick(block.fullUrl, targetList)
                    },
                )
            }
        }

        val caption = block.caption?.takeIf { it.isNotBlank() }
        if (caption != null) {
            BasicText(
                text = caption,
                style = TextStyle(
                    color = tokens.secondaryTextColor,
                    fontSize = (tokens.fontSizeSp * 0.82f).coerceAtLeast(11f).sp,
                ),
            )
        }
    }
}

@Composable
private fun AlbumBlockView(
    block: PostBlock.Album,
    tokens: PostBodyTokens,
    showImages: Boolean,
    allImages: List<String>,
    callbacks: PostBodyCallbacks,
) {
    val shape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    val albumUrls = remember(block.images, allImages) {
        if (allImages.isNotEmpty()) allImages else block.images.map { it.fullUrl }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tokens.collapseBackground)
            .border(BorderStroke(1.dp, tokens.collapseBorderColor), shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText(
            text = block.title?.takeIf { it.isNotBlank() } ?: "相册 (${block.images.size} 张)",
            style = TextStyle(
                color = tokens.textColor,
                fontSize = (tokens.fontSizeSp * 0.92f).sp,
                fontWeight = FontWeight.SemiBold,
            ),
        )
        val rows = block.images.chunked(3)
        val context = LocalContext.current
        for (rowImages in rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (img in rowImages) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(tokens.codeBackground)
                            .clickable { callbacks.onImageClick(img.fullUrl, albumUrls) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (showImages) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(img.url)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = img.caption ?: "相册图片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            BasicText(
                                text = "图片",
                                style = TextStyle(
                                    color = tokens.secondaryTextColor,
                                    fontSize = 12.sp,
                                ),
                            )
                        }
                    }
                }
                repeat(3 - rowImages.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DiceBlockView(
    block: PostBlock.Dice,
    tokens: PostBodyTokens,
) {
    val shape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tokens.chipBackground.copy(alpha = 0.55f))
            .border(BorderStroke(1.dp, tokens.collapseBorderColor), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(tokens.accentColor.copy(alpha = 0.16f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            BasicText(
                text = "ROLL",
                style = TextStyle(
                    color = tokens.accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                ),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = block.expression.ifBlank { "掷骰" },
                style = TextStyle(
                    color = tokens.textColor,
                    fontSize = (tokens.fontSizeSp * 0.92f).sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
            val detail = if (block.rolls.isNotEmpty()) {
                "${block.rolls.joinToString(" + ")} = ${block.total}"
            } else {
                block.rawText
            }
            BasicText(
                text = detail,
                style = TextStyle(
                    color = tokens.secondaryTextColor,
                    fontSize = (tokens.fontSizeSp * 0.85f).sp,
                    fontFamily = FontFamily.Monospace,
                ),
            )
        }
    }
}

@Composable
private fun VoteBlockView(
    block: PostBlock.Vote,
    tokens: PostBodyTokens,
    callbacks: PostBodyCallbacks,
) {
    val selected = remember(block.voteId) { mutableStateListOf<String>() }
    val shape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    val computedTotal = remember(block.options, block.totalVotes) {
        maxOf(block.totalVotes, block.options.sumOf { it.count }, 1)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tokens.collapseBackground)
            .border(BorderStroke(1.dp, tokens.collapseBorderColor), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = block.title?.takeIf { it.isNotBlank() } ?: "投票",
                style = TextStyle(
                    color = tokens.textColor,
                    fontSize = (tokens.fontSizeSp * 0.96f).sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                modifier = Modifier.weight(1f),
            )
            BasicText(
                text = if (block.isMultiSelect) "多选" else "单选",
                style = TextStyle(
                    color = tokens.secondaryTextColor,
                    fontSize = 11.sp,
                ),
            )
        }

        for (option in block.options) {
            val isChosen = selected.contains(option.id)
            val ratio = (option.count.toFloat() / computedTotal.toFloat()).coerceIn(0f, 1f)
            val percent = (ratio * 100f).roundToInt()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isChosen) tokens.accentColor.copy(alpha = 0.14f) else tokens.quoteBackground,
                    )
                    .border(
                        BorderStroke(
                            width = 1.dp,
                            color = if (isChosen) tokens.accentColor else tokens.collapseBorderColor,
                        ),
                        RoundedCornerShape(8.dp),
                    )
                    .clickable {
                        if (block.isMultiSelect) {
                            if (isChosen) selected.remove(option.id) else selected.add(option.id)
                        } else {
                            selected.clear()
                            selected.add(option.id)
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "${if (isChosen) "● " else "○ "}${option.label}",
                        style = TextStyle(
                            color = tokens.textColor,
                            fontSize = (tokens.fontSizeSp * 0.9f).sp,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    if (option.count > 0 || block.totalVotes > 0) {
                        BasicText(
                            text = "${option.count} ($percent%)",
                            style = TextStyle(
                                color = tokens.secondaryTextColor,
                                fontSize = 11.sp,
                            ),
                        )
                    }
                }
                if (option.count > 0 || block.totalVotes > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(tokens.dividerColor),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(ratio)
                                .fillMaxHeight()
                                .background(tokens.accentColor),
                        )
                    }
                }
            }
        }

        if (block.options.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (selected.isNotEmpty()) tokens.accentColor else tokens.dividerColor,
                    )
                    .clickable(enabled = selected.isNotEmpty()) {
                        callbacks.onVoteSubmit(block.voteId, selected.toList())
                    }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                BasicText(
                    text = "提交投票",
                    style = TextStyle(
                        color = if (selected.isNotEmpty()) androidx.compose.ui.graphics.Color.White else tokens.secondaryTextColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
            }
        }
    }
}

@Composable
private fun MediaCardView(
    badge: String,
    title: String,
    subtitle: String,
    tokens: PostBodyTokens,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tokens.collapseBackground)
            .border(BorderStroke(1.dp, tokens.collapseBorderColor), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(tokens.chipBackground)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            BasicText(
                text = badge,
                style = TextStyle(
                    color = tokens.chipTextColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = TextStyle(
                    color = tokens.linkColor,
                    fontSize = (tokens.fontSizeSp * 0.92f).sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = subtitle,
                style = TextStyle(
                    color = tokens.secondaryTextColor,
                    fontSize = 11.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AttachmentSection(
    attachments: List<AttachmentItem>,
    tokens: PostBodyTokens,
    showImages: Boolean,
    allImages: List<String>,
    callbacks: PostBodyCallbacks,
) {
    val shape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tokens.collapseBackground)
            .border(BorderStroke(1.dp, tokens.collapseBorderColor), shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText(
            text = "附件 (${attachments.size})",
            style = TextStyle(
                color = tokens.secondaryTextColor,
                fontSize = (tokens.fontSizeSp * 0.85f).coerceAtLeast(11f).sp,
                fontWeight = FontWeight.SemiBold,
            ),
        )
        for (item in attachments) {
            if (item.isImage) {
                ImageBlockView(
                    block = PostBlock.ImageBlock(
                        url = item.url,
                        fullUrl = item.fullUrl,
                        caption = item.name.takeIf { it.isNotBlank() },
                    ),
                    tokens = tokens,
                    showImages = showImages,
                    allImages = allImages,
                    callbacks = callbacks,
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(tokens.quoteBackground)
                        .clickable { callbacks.onAttachmentClick(item) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = item.name.ifBlank { item.url },
                        style = TextStyle(
                            color = tokens.linkColor,
                            fontSize = (tokens.fontSizeSp * 0.88f).sp,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    item.sizeBytes?.let { bytes ->
                        BasicText(
                            text = formatFileSize(bytes),
                            style = TextStyle(
                                color = tokens.secondaryTextColor,
                                fontSize = 11.sp,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentSection(
    comments: List<CommentItem>,
    tokens: PostBodyTokens,
    showImages: Boolean,
    allImages: List<String>,
    callbacks: PostBodyCallbacks,
) {
    val shape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    val commentTokens = remember(tokens) {
        tokens.copy(fontSizeSp = (tokens.fontSizeSp * 0.88f).coerceAtLeast(12f))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tokens.quoteBackground)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText(
            text = "评论 (${comments.size})",
            style = TextStyle(
                color = tokens.secondaryTextColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        )
        comments.forEachIndexed { idx, comment ->
            val context = LocalContext.current
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!comment.avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(comment.avatarUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = comment.author,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape),
                        )
                    }
                    BasicText(
                        text = comment.author,
                        style = TextStyle(
                            color = tokens.linkColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        modifier = Modifier.clickable {
                            callbacks.onUserClick(comment.authorId.takeIf { it.isNotBlank() }, comment.author)
                        },
                    )
                    if (comment.postTime.isNotBlank()) {
                        BasicText(
                            text = comment.postTime,
                            style = TextStyle(
                                color = tokens.secondaryTextColor,
                                fontSize = 11.sp,
                            ),
                        )
                    }
                }
                PostBlockList(
                    blocks = comment.blocks,
                    tokens = commentTokens,
                    showImages = showImages,
                    allImages = allImages,
                    callbacks = callbacks,
                    depth = 1,
                )
            }
            if (idx < comments.lastIndex) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(tokens.dividerColor),
                )
            }
        }
    }
}

@Composable
private fun SignatureSection(
    blocks: List<PostBlock>,
    tokens: PostBodyTokens,
    showImages: Boolean,
    allImages: List<String>,
    callbacks: PostBodyCallbacks,
) {
    val sigTokens = remember(tokens) {
        tokens.copy(
            fontSizeSp = (tokens.fontSizeSp * 0.85f).coerceAtLeast(11f),
            textColor = tokens.secondaryTextColor,
        )
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(tokens.dividerColor),
        )
        PostBlockList(
            blocks = blocks,
            tokens = sigTokens,
            showImages = showImages,
            allImages = allImages,
            callbacks = callbacks,
            depth = 1,
        )
    }
}

private fun collectImageUrls(document: PostDocument): List<String> {
    val out = LinkedHashSet<String>()
    fun walkBlocks(blocks: List<PostBlock>) {
        for (block in blocks) {
            when (block) {
                is PostBlock.ImageBlock -> out += block.fullUrl
                is PostBlock.Album -> block.images.forEach { out += it.fullUrl }
                is PostBlock.Quote -> walkBlocks(block.children)
                is PostBlock.Collapse -> walkBlocks(block.children)
                is PostBlock.Align -> walkBlocks(block.children)
                is PostBlock.ListBlock -> block.items.forEach { walkBlocks(it) }
                is PostBlock.Table -> block.rows.forEach { row ->
                    row.cells.forEach { walkBlocks(it.children) }
                }
                else -> Unit
            }
        }
    }
    walkBlocks(document.blocks)
    document.attachments.filter { it.isImage }.forEach { out += it.fullUrl }
    return out.toList()
}

private fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "${bytes}B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1fKB", kb)
    return String.format("%.2fMB", kb / 1024.0)
}
