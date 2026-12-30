package gov.anzong.androidnga.core.ast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaHtmlNormalizerTest {

    private val testImageBase = "https://img.nga.cn/attachments"

    @Test
    fun parsesAppApiHtmlStrikethroughAndInlineFormatting() {
        listOf(
            "感谢<del class='gray'> 还说要请吃饭 </del>结束" to "还说要请吃饭",
            "前<del>旧内容</del>后" to "旧内容",
            "前<s>删除</s>后" to "删除",
            "前<strike>划掉</strike>后" to "划掉",
            "前<span style=\"text-decoration:line-through\">行内划掉</span>后" to "行内划掉",
            "前[del ]空格容错[/del ]后" to "空格容错",
            "前[strike]bbcode划掉[/strike]后" to "bbcode划掉",
        ).forEach { (raw, expectedText) ->
            val doc = ForumAstParser.parse(raw, imageBaseUrl = testImageBase)
            val para = doc.blocks.single() as PostBlock.Paragraph
            val struck = para.inlines.filterIsInstance<PostInline.Styled>()
                .firstOrNull { it.style.deleted || it.style.strike }
            assertTrue("Expected strikethrough span for: $raw", struck != null)
            val innerText = struck!!.children.filterIsInstance<PostInline.Text>().joinToString("") { it.text }
            assertTrue("Expected '$expectedText' in '$innerText'", innerText.contains(expectedText))
            val allPlain = para.inlines.filterIsInstance<PostInline.Text>().joinToString("") { it.text }
            assertFalse("Raw tag leaked in '$allPlain' for: $raw", allPlain.contains("<del") || allPlain.contains("[del"))
        }

        val styledRaw = """
            <b>粗体</b> <i>斜体</i> <u>下划线</u> <sup>2</sup> <sub>n</sub>
            <span class="royalblue"><b><span style="font-size:120%;line-height:183%">蓝字大号</span></b></span>
            <font color="#ff0000">红字</font>
        """.trimIndent()
        val styledDoc = ForumAstParser.parse(styledRaw, imageBaseUrl = testImageBase)
        val allInlines = styledDoc.blocks.filterIsInstance<PostBlock.Paragraph>().flatMap { it.inlines }
        val styled = allInlines.filterIsInstance<PostInline.Styled>()
        assertTrue(styled.any { it.style.bold })
        assertTrue(styled.any { it.style.italic })
        assertTrue(styled.any { it.style.underline })
        assertTrue(styled.any { it.style.superscript })
        assertTrue(styled.any { it.style.subscript })
        assertTrue(styled.any { it.style.color == "royalblue" })
        assertTrue(styled.any { it.style.color == "#ff0000" })
        val nestedSize = styled.first { it.style.color == "royalblue" }
            .children.filterIsInstance<PostInline.Styled>().single()
            .children.filterIsInstance<PostInline.Styled>().single()
        assertEquals(120, nestedSize.style.sizePercent)
    }

    @Test
    fun parsesAppApiHtmlBlocksCollapseTablesListsHeadingsMediaAndQuotes() {
        val raw = """
            <h4 class='subtitle'>物品</h4>
            <h4 class='subtitle'></h4>
            <ul><li>第一项</li><li>第二项</li></ul>
            <ol><li>有序一</li></ol>
            <div><table cellspacing='0px' style='border:1px solid #aaa;width:99.9%'><tr><td rowspan=2 style='width:30%;border-left:1px solid #aaa'><b>标题</b></td><td><div style="text-align:center">居中</div></td></tr></table></div>
            <div class="foldBox no"><div class="collapse_btn"><a href="javascript:;" onclick="collapse(this);">+</a>[剧透] 外层 ...</div><span class="collapse_content" id="foldCnt">外层正文<div class="foldBox no"><div class="collapse_btn"><a href="javascript:;" onclick="collapse(this);">+</a>内层 ...</div><span class="collapse_content" id="foldCnt"><del class='gray'>内层删除线</del></span></div></span></div>
            <span class="video"><video src="https://img.nga.cn/attachments/mon_2026/a.mp4"></video></span>
            <span class="audio" onclick="audioClick(event)"> <audio src="https://img.nga.cn/attachments/mon_2026/b.mp3"></audio></span>
            [quote][pid=891760444,48160472,1]Reply[/pid] <b>Post by 戊成易戊臧祝<span class="gray">(13楼)</span> (2026-12-02 14:31):</b><br/><br/>引用正文[/quote]
        """.trimIndent()

        val doc = ForumAstParser.parse(raw, imageBaseUrl = testImageBase)

        val heading = doc.blocks.filterIsInstance<PostBlock.Heading>().single()
        assertEquals(listOf(PostInline.Text("物品")), heading.title)
        assertTrue(doc.blocks.any { it is PostBlock.Divider })

        val lists = doc.blocks.filterIsInstance<PostBlock.ListBlock>()
        assertEquals(2, lists.size)
        assertFalse(lists[0].ordered)
        assertEquals(2, lists[0].items.size)
        assertTrue(lists[1].ordered)
        assertEquals(1, lists[1].items.size)

        val table = doc.blocks.filterIsInstance<PostBlock.Table>().single()
        val cells = table.rows.single().cells
        assertEquals(2, cells[0].rowSpan)
        assertEquals(30, cells[0].widthPercent)
        assertTrue(cells[1].children.any { it is PostBlock.Align && it.alignment == TextAlignMode.Center })

        val outerCollapse = doc.blocks.filterIsInstance<PostBlock.Collapse>().single()
        assertEquals("[剧透] 外层", outerCollapse.title)
        val innerCollapse = outerCollapse.children.filterIsInstance<PostBlock.Collapse>().single()
        assertEquals("内层", innerCollapse.title)
        val innerDel = (innerCollapse.children.single() as PostBlock.Paragraph).inlines
            .filterIsInstance<PostInline.Styled>().single()
        assertTrue(innerDel.style.deleted)

        val video = doc.blocks.filterIsInstance<PostBlock.VideoLink>().single()
        assertEquals("https://img.nga.cn/attachments/mon_2026/a.mp4", video.url)
        val audio = doc.blocks.filterIsInstance<PostBlock.Audio>().single()
        assertEquals("https://img.nga.cn/attachments/mon_2026/b.mp3", audio.url)

        val quote = doc.blocks.filterIsInstance<PostBlock.Quote>().single()
        assertEquals("891760444", quote.header?.pid)
        assertEquals("戊成易戊臧祝", quote.header?.author)
        assertEquals("2026-12-02 14:31", quote.header?.timestamp)
        val quoteBody = (quote.children.single() as PostBlock.Paragraph).inlines
            .filterIsInstance<PostInline.Text>().joinToString("") { it.text }
        assertEquals("引用正文", quoteBody)
    }

    @Test
    fun preservesEscapedHtmlCodeBlocksAndPlainAngleBrackets() {
        val raw = """
            &lt;del class='gray'&gt;原样标签&lt;/del&gt; 且 1 < 2 && <未知标签>
            [code=html]
            <del class='gray'>代码内保留</del>
            [/code]
        """.trimIndent()

        val doc = ForumAstParser.parse(raw, imageBaseUrl = testImageBase)
        assertEquals(2, doc.blocks.size)

        val para = doc.blocks[0] as PostBlock.Paragraph
        assertTrue(para.inlines.filterIsInstance<PostInline.Styled>().isEmpty())
        val plain = para.inlines.filterIsInstance<PostInline.Text>().joinToString("") { it.text }
        assertEquals("<del class='gray'>原样标签</del> 且 1 < 2 && <未知标签>", plain)

        val codeBlock = doc.blocks[1] as PostBlock.CodeBlock
        assertEquals("html", codeBlock.language)
        assertEquals("<del class='gray'>代码内保留</del>", codeBlock.code)
    }

    @Test
    fun normalizesAppApiCollapseLinksAndProtectsUidLiteralMarkup() {
        val raw = """<div class="foldBox no"><div class="collapse_btn"><a href="javascript:;" onclick="collapse(this);">+</a>点击显示内容 ...</div><span class="collapse_content" id="foldCnt"><a href="https://nga.178.com">https://nga.178.com</a> 和 <a href="https://bbs.nga.cn/read.php?tid=1">帖子</a></span></div>"""
        assertEquals(
            "[collapse][url]https://nga.178.com[/url] 和 [url=https://bbs.nga.cn/read.php?tid=1]帖子[/url][/collapse]",
            NgaHtmlNormalizer.normalize(raw),
        )

        val withButtonAndDiv = """前文<div class="foldBox no"><div class="collapse_btn"><button>+</button>隐藏细节 ...</div><div class="collapse_content">内容</div></div>后文"""
        assertEquals(
            "前文\n[collapse=隐藏细节]内容[/collapse]\n后文",
            NgaHtmlNormalizer.normalize(withButtonAndDiv),
        )

        val withUid = "[uid=42]<b>name</b><br/>[/uid]<br/><b>正文</b>"
        assertEquals(
            "[uid=42]<b>name</b><br/>[/uid]\n[b]正文[/b]",
            NgaHtmlNormalizer.normalize(withUid),
        )
    }
}
