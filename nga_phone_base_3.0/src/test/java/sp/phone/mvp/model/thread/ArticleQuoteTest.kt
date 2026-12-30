package sp.phone.mvp.model.thread

import gov.anzong.androidnga.core.ast.ForumAstParser
import gov.anzong.androidnga.core.ast.PostBlock
import gov.anzong.androidnga.core.ast.PostDocument
import gov.anzong.androidnga.core.ast.PostInline
import gov.anzong.androidnga.core.data.HtmlData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.http.bean.ThreadRowInfo

class ArticleQuoteTest {

    private fun row(content: String?) = ThreadRowInfo().apply {
        tid = 100001; pid = 50173; lou = 173; authorid = 42
        author = "Alice"; postdate = "2022-09-24 17:19"; this.content = content
    }

    private fun flattenText(doc: PostDocument): String = buildString {
        fun visitInlines(inlines: List<PostInline>) {
            for (i in inlines) when (i) {
                is PostInline.Text -> append(i.text)
                is PostInline.Styled -> visitInlines(i.children)
                is PostInline.Link -> visitInlines(i.label)
                is PostInline.AtUser -> append(i.username)
                else -> Unit
            }
        }
        fun visitBlocks(blocks: List<PostBlock>) {
            for (b in blocks) when (b) {
                is PostBlock.Paragraph -> visitInlines(b.inlines)
                is PostBlock.Heading -> visitInlines(b.title)
                is PostBlock.Quote -> {
                    b.header?.let { append(it.author.orEmpty()).append(' ').append(it.timestamp.orEmpty()) }
                    visitBlocks(b.children)
                }
                is PostBlock.Collapse -> visitBlocks(b.children)
                is PostBlock.CodeBlock -> append(b.code)
                else -> Unit
            }
        }
        visitBlocks(doc.blocks)
    }

    private fun parsePrefix(prefix: String): String =
        flattenText(ForumAstParser.buildFromHtmlData(prefix, HtmlData.create(prefix, "https://forum.example/")))

    @Test
    fun anonymousAndUnknownFloorAttributionPreservesIdentityAndFloor() {
        val anon = row("正文").apply { isanonymous = true; author = "匿名名称" }
        val anonPrefix = ArticleQuote.replyPrefix(anon)
        assertTrue(anonPrefix.contains("[uid=-1]匿名名称 (173楼)[/uid]"))
        assertTrue(parsePrefix(anonPrefix).contains("正文"))

        val unknownFloor = row("正文").apply {
            lou = -1
            presentation = ArticleRowPresentation(ArticleRowKind.POST, false, true, false, true, null)
        }
        val ufPrefix = ArticleQuote.replyPrefix(unknownFloor)
        assertTrue(ufPrefix.startsWith("[quote][pid=50173]Reply[/pid]"))
        assertFalse(ufPrefix.contains("100001"))
    }

    @Test
    fun completeAndNestedParentSourcesRoundTripWithoutTruncation() {
        val longBody = "长格式直接父楼内容🙂".repeat(40)
        val source = "[quote]先前引用[quote]更早引用[/quote][/quote]\n父楼正文\n[quote]并列引用[/quote][b]$longBody[/b]\n后续正文"
        val r = row(source)
        val prefix = ArticleQuote.replyPrefix(r)
        assertEquals(
            "[quote][pid=50173,100001,9]Reply[/pid] [b]Post by [uid=42]Alice[/uid] (2022-09-24 17:19):[/b]\n$source[/quote]\n",
            prefix,
        )
        assertEquals(source, r.content)
        val text = parsePrefix(prefix)
        listOf("先前引用", "更早引用", "父楼正文", "并列引用", longBody, "后续正文").forEach {
            assertTrue("Missing $it", text.contains(it))
        }
    }

    @Test
    fun htmlReplyHeadersNormalizeAndPreserveFollowingProse() {
        val header = "[b]Reply to [pid=11]Reply[/pid] Post by [uid=9]Bob[/uid] (2022-09-24 16:00)[/b]"
        val htmlHeader = header.replace("[b]", "<B>").replace("[/b]", "</B>")
        for (source in listOf("$header\n直接父楼正文\n后续正文", "$htmlHeader<BR/><br/>直接父楼正文<br/><br/>后续正文")) {
            val prefix = ArticleQuote.replyPrefix(row(source))
            assertTrue(prefix.contains(header))
            val text = parsePrefix(prefix)
            assertTrue(text.contains("直接父楼正文") && text.contains("后续正文"))
        }
    }

    @Test
    fun absentSourceAndHostileNicknamesAreSafe() {
        val unavailable = row("源").apply {
            presentation = ArticleRowPresentation(ArticleRowKind.POST, true, true, false, false, null)
        }
        assertEquals("", ArticleQuote.replyPrefix(unavailable))
        assertEquals("", ArticleQuote.replyPrefix(row(null)))
        assertEquals("", ArticleQuote.replyPrefix(row("正文").apply { tid = 0 }))

        val hostile = row("正文").apply { author = "Alice[/uid][quote] <tag> & Bob" }
        val author = ArticleQuote.authorMarkup(hostile)
        assertEquals("[uid=42]Alice&#91;/uid&#93;&#91;quote&#93; &lt;tag&gt; &amp; Bob[/uid]", author)
        assertEquals(hostile.author, ArticleQuote.mention(hostile))
        val prefix = ArticleQuote.replyPrefix(hostile)
        assertEquals(1, prefix.split("[quote]").size - 1)
    }

    @Test
    fun appApiHtmlNormalizesToBbCodeForReplyQuoteAndEdit() {
        val appHtml =
            """[quote][pid=12,34,1]Reply[/pid] <b>Post by 甲<span class="gray">(3楼)</span> (2026-12-28 10:00):</b><br/>原话[/quote]<br/>""" +
                """<div class="foldBox no"><div class="collapse_btn"><a href="javascript:;" onclick="collapse(this);">+</a>[剧透] 细节 ...</div>""" +
                """<span class="collapse_content" id="foldCnt"><a href="https://nga.178.com/read.php?a=1&amp;b=2">点这里</a> <del class='gray'>划掉</del></span></div>""" +
                """<br/>&lt;literal&gt;"""

        val quoted = ArticleQuote.replyPrefix(row(appHtml))
        assertFalse(quoted.contains("<div"))
        assertFalse(quoted.contains("<a "))
        assertFalse(quoted.contains("<del"))
        assertFalse(quoted.contains("<span"))
        assertFalse(quoted.contains("<b>"))
        assertTrue(quoted.contains("[collapse=&#91;剧透&#93; 细节][url=https://nga.178.com/read.php?a=1&amp;b=2]点这里[/url] [del]划掉[/del][/collapse]"))
        assertTrue(quoted.contains("[b]Post by 甲[color=gray](3楼)[/color] (2026-12-28 10:00):[/b]"))
        assertTrue(quoted.contains("&lt;literal&gt;"))

        val parsed = parsePrefix(quoted)
        assertTrue(parsed.contains("原话") && parsed.contains("点这里") && parsed.contains("划掉") && parsed.contains("<literal>"))

        val editable = ArticleSourceText.editableContent(appHtml)
        assertFalse(editable.contains("<div"))
        assertTrue(editable.contains("[collapse=&#91;剧透&#93; 细节][url=https://nga.178.com/read.php?a=1&b=2]点这里[/url] [del]划掉[/del][/collapse]"))
        assertTrue(editable.endsWith("\n<literal>"))
    }
}
