package gov.anzong.androidnga.core.ast

data class PostDocument(
    val blocks: List<PostBlock>,
    val attachments: List<AttachmentItem> = emptyList(),
    val comments: List<CommentItem> = emptyList(),
    val signature: List<PostBlock> = emptyList(),
    val clientTail: String? = null,
    val imageUrls: List<String> = emptyList(),
)

data class InlineStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val deleted: Boolean = false,
    val color: String? = null,
    val sizePercent: Int? = null,
    val superscript: Boolean = false,
    val subscript: Boolean = false,
    val font: String? = null,
)

enum class LinkKind {
    Web,
    Topic,
    Post,
    User,
}

sealed interface PostInline {
    data class Text(val text: String) : PostInline

    data class Styled(
        val style: InlineStyle,
        val children: List<PostInline>,
    ) : PostInline

    data class Link(
        val url: String,
        val label: List<PostInline>,
        val kind: LinkKind = LinkKind.Web,
    ) : PostInline

    data class Emoticon(
        val code: String,
        val assetPath: String,
        val group: String,
    ) : PostInline

    data class InlineImage(
        val url: String,
        val fullUrl: String = url,
    ) : PostInline

    data class AtUser(
        val username: String,
        val uid: String? = null,
    ) : PostInline

    data object LineBreak : PostInline
}

enum class TextAlignMode {
    Left,
    Center,
    Right,
}

data class QuoteHeader(
    val author: String?,
    val uid: String?,
    val pid: String?,
    val tid: String?,
    val timestamp: String?,
    val rawSummary: String? = null,
)

data class TableRow(val cells: List<TableCell>)

data class TableCell(
    val children: List<PostBlock>,
    val colSpan: Int = 1,
    val rowSpan: Int = 1,
    val widthPercent: Int? = null,
)

data class VoteOption(
    val id: String,
    val label: String,
    val count: Int = 0,
)

sealed interface PostBlock {
    data class Paragraph(val inlines: List<PostInline>) : PostBlock

    data class Heading(val title: List<PostInline>) : PostBlock

    data class Align(
        val alignment: TextAlignMode,
        val children: List<PostBlock>,
    ) : PostBlock

    data class Quote(
        val header: QuoteHeader?,
        val children: List<PostBlock>,
    ) : PostBlock

    data class Collapse(
        val title: String?,
        val children: List<PostBlock>,
    ) : PostBlock

    data class ListBlock(
        val ordered: Boolean,
        val items: List<List<PostBlock>>,
    ) : PostBlock

    data class Table(val rows: List<TableRow>) : PostBlock

    data class CodeBlock(
        val language: String?,
        val code: String,
    ) : PostBlock

    data class ImageBlock(
        val url: String,
        val fullUrl: String = url,
        val caption: String? = null,
    ) : PostBlock

    data class Album(
        val title: String?,
        val images: List<ImageBlock>,
    ) : PostBlock

    data class Dice(
        val expression: String,
        val rolls: List<Int>,
        val total: Int,
        val rawText: String,
    ) : PostBlock

    data class Vote(
        val voteId: String,
        val title: String?,
        val options: List<VoteOption>,
        val isMultiSelect: Boolean = false,
        val totalVotes: Int = 0,
        val rawData: String = "",
    ) : PostBlock

    data class Audio(
        val url: String,
        val title: String? = null,
    ) : PostBlock

    data class VideoLink(
        val url: String,
        val title: String? = null,
        val provider: String? = null,
    ) : PostBlock

    data class Notice(
        val title: String,
        val children: List<PostBlock>,
    ) : PostBlock

    data object Divider : PostBlock
}

data class AttachmentItem(
    val name: String,
    val url: String,
    val fullUrl: String,
    val isImage: Boolean,
    val sizeBytes: Long? = null,
)

data class CommentItem(
    val author: String,
    val authorId: String,
    val avatarUrl: String?,
    val postTime: String,
    val blocks: List<PostBlock>,
)
