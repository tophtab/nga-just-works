package gov.anzong.androidnga.core.ast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureNanoTime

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

    @Test
    fun fastPathReturnsInputUnchangedWhenNoAngleBracketPresent() {
        val plain = "[b]纯BBCode[/b][uid=1]user[/uid][code]x = 1[/code]"
        assertSame(plain, NgaHtmlNormalizer.normalize(plain))
    }

    @Test
    fun preservesParityForUnclosedTagsUnsafeUrlsAndLiteralBlocks() {
        // Unclosed <a>, <div>, <span>, <h4>, <pre>
        assertEquals(
            "[url=https://bbs.nga.cn/1]one[url=https://bbs.nga.cn/2]two[/url][/url]",
            NgaHtmlNormalizer.normalize("""<a href="https://bbs.nga.cn/1">one<a href="https://bbs.nga.cn/2">two"""),
        )
        assertEquals(
            "safe text",
            NgaHtmlNormalizer.normalize("""<a href="javascript:alert(1)">safe text</a>"""),
        )
        assertEquals(
            "data text",
            NgaHtmlNormalizer.normalize("""<a href="DATA:text/html,x">data text"""),
        )
        assertEquals(
            "[b][url=https://bbs.nga.cn]hello[/url]world[/b]",
            NgaHtmlNormalizer.normalize("""<b><a href="https://bbs.nga.cn">hello</a>world</b>"""),
        )
        // Misnested </b> inside unclosed <a> is ignored while outer <b> closes at end
        assertEquals(
            "[b][url=https://bbs.nga.cn]helloworld[/url][/b]",
            NgaHtmlNormalizer.normalize("""<b><a href="https://bbs.nga.cn">hello</b>world"""),
        )
        assertEquals(
            "\n[align=center]居中未闭合\n[quote]引用未闭合[/quote]\n[/align]\n",
            NgaHtmlNormalizer.normalize("""<div style="text-align:center">居中未闭合<div class="quote">引用未闭合"""),
        )
        assertEquals(
            "[b][color=royalblue]未闭合span[/color][/b]",
            NgaHtmlNormalizer.normalize("""<span class="royalblue" style="font-weight:bold">未闭合span"""),
        )
        assertEquals(
            "\n[h]未闭合标题[/h]\n",
            NgaHtmlNormalizer.normalize("""<h4 class="subtitle">  未闭合标题  """),
        )
        assertEquals(
            "\n[hr]\n",
            NgaHtmlNormalizer.normalize("""<h4>   </h4>"""),
        )
        assertEquals(
            "\n[code]line1\nline2[/code]\n",
            NgaHtmlNormalizer.normalize("""<pre>line1<br/>line2"""),
        )
        assertEquals(
            "\n[code]int x = 1;[/code]\n",
            NgaHtmlNormalizer.normalize("""<pre><code>int x = 1;</code></pre>"""),
        )

        // Unclosed [uid=...] does not swallow subsequent HTML
        assertEquals(
            "[uid=1][b]加粗[/b][uid=2][i]斜体[/i]",
            NgaHtmlNormalizer.normalize("""[uid=1]<b>加粗</b>[uid=2]<i>斜体</i>"""),
        )

        // [code] containing closing HTML tags must not break outer tag matching
        assertEquals(
            "[url=https://bbs.nga.cn][code]</a></div>[/code]文本[/url]",
            NgaHtmlNormalizer.normalize("""<a href="https://bbs.nga.cn">[code]</a></div>[/code]文本</a>"""),
        )

        // <pre> containing [uid=1] must not cause pre-scan to skip </pre>
        assertEquals(
            "\n[code][uid=1][/code]\n[url=https://bbs.nga.cn]link[/url][/uid]",
            NgaHtmlNormalizer.normalize("""<pre>[uid=1]</pre><a href="https://bbs.nga.cn">link</a>[/uid]"""),
        )
    }

    @Test
    fun preservesParityForNestedFoldBoxAndMultiAttributeTags() {
        // FoldBox without collapse_content falls back to normalizing its body,
        // and titles with brackets are escaped.
        val fallbackBox = """前<div class="foldBox no"><b>回退正文</b></div>后"""
        assertEquals(
            "前\n[collapse][b]回退正文[/b][/collapse]\n后",
            NgaHtmlNormalizer.normalize(fallbackBox),
        )
        val bracketTitleBox = """<div class="foldBox"><div class="collapse_btn"><a href="javascript:;">+</a>[A] 标题 ...</div><div class="collapse_content">内容</div></div><br/>"""
        assertEquals(
            "[collapse=&#91;A&#93; 标题]内容[/collapse]\n",
            NgaHtmlNormalizer.normalize(bracketTitleBox),
        )

        // Multi-attribute <img>, <td>/<th>, <span>, <font>, duplicate attributes (first wins)
        val multiAttr = """
            <img class="nga-emotion" alt="ac:blink" src="https://img.nga.cn/ignored.png"/>
            <img src="https://img.nga.cn/first.jpg" src="https://img.nga.cn/second.jpg" alt=""/>
            <table><tr><th colspan="2" rowspan="3" width="40%" style="width:80%">表头</th><td style="width:60%">单元格</td></tr></table>
            <span class="red" style="color:#00ff00;font-size:150%;font-family:'Consolas';text-decoration:line-through underline;font-weight:700;font-style:italic">全样式</span>
            <font color="#112233" face="monospace">字体</font>
        """.trimIndent()
        val normalized = NgaHtmlNormalizer.normalize(multiAttr)
        assertTrue(normalized.contains("[s:ac:blink]"))
        assertTrue(normalized.contains("[img]https://img.nga.cn/first.jpg[/img]"))
        assertFalse(normalized.contains("second.jpg"))
        assertTrue(normalized.contains("[td colspan=2 rowspan=3 width=40][b]表头[/b][/td]"))
        assertTrue(normalized.contains("[td width=60]单元格[/td]"))
        assertTrue(
            normalized.contains(
                "[color=#00ff00][size=150%][font=Consolas][del][u][b][i]全样式[/i][/b][/u][/del][/font][/size][/color]",
            ),
        )
        assertTrue(normalized.contains("[color=#112233][font=monospace]字体[/font][/color]"))
    }

    @Test
    fun scalesLinearlyOnLargeAdversarialInputs() {
        fun buildNestedFoldBox(depth: Int): String = buildString {
            repeat(depth) { i ->
                append("""<div class="foldBox no"><div class="collapse_btn"><a href="javascript:;" onclick="collapse(this);">+</a>标题$i ...</div><span class="collapse_content" id="foldCnt$i">""")
            }
            append("<b>leaf</b>")
            repeat(depth) { append("</span></div>") }
        }

        fun buildUnclosedAnchors(count: Int): String = buildString {
            repeat(count) { i ->
                append("""<a href="https://bbs.nga.cn/read.php?tid=$i">item$i """)
            }
        }

        fun buildUnclosedUids(count: Int): String = buildString {
            append("<b>prefix</b>")
            repeat(count) { i -> append("[uid=$i]user$i ") }
        }

        fun buildMultiAttrTable(rows: Int): String = buildString {
            append("<table cellspacing='0px' style='border:1px solid #aaa;width:99.9%'>")
            repeat(rows) { i ->
                append("""<tr><td colspan="2" rowspan="2" width="30%" style="width:30%"><span class="royalblue" style="color:#ff0000;font-size:120%;font-weight:bold"><img class="nga-emotion" alt="ac:blink" src="https://img.nga.cn/a$i.png"/></span></td><td style="width:70%"><img src="https://img.nga.cn/b$i.jpg" alt="pic$i"/><font color="#123456" face="Arial">cell$i</font></td></tr>""")
            }
            append("</table>")
        }

        // Verify correctness on the required adversarial sizes
        val fold200 = NgaHtmlNormalizer.normalize(buildNestedFoldBox(200))
        assertTrue(fold200.startsWith("[collapse=标题0]"))
        assertTrue(fold200.contains("[b]leaf[/b]"))
        assertTrue(fold200.endsWith("[/collapse]"))

        val unclosedA1000 = NgaHtmlNormalizer.normalize(buildUnclosedAnchors(1000))
        assertTrue(unclosedA1000.startsWith("[url=https://bbs.nga.cn/read.php?tid=0]item0 "))
        assertTrue(unclosedA1000.endsWith("[/url]"))

        val unclosedUid1000 = NgaHtmlNormalizer.normalize(buildUnclosedUids(1000))
        assertTrue(unclosedUid1000.startsWith("[b]prefix[/b][uid=0]user0 "))
        assertTrue(unclosedUid1000.endsWith("[uid=999]user999 "))

        // Verify linear scaling (4 * N vs N) across all 4 workloads
        val scenarios = listOf(
            Triple("nested_foldBox", buildNestedFoldBox(100), buildNestedFoldBox(400)),
            Triple("unclosed_a", buildUnclosedAnchors(1000), buildUnclosedAnchors(4000)),
            Triple("unclosed_uid", buildUnclosedUids(1000), buildUnclosedUids(4000)),
            Triple("multi_attr_table", buildMultiAttrTable(250), buildMultiAttrTable(1000)),
        )

        repeat(10) {
            for ((_, small, _) in scenarios) {
                NgaHtmlNormalizer.normalize(small)
            }
        }

        fun medianMs(input: String): Double {
            repeat(3) { NgaHtmlNormalizer.normalize(input) }
            val samples = LongArray(7) { measureNanoTime { NgaHtmlNormalizer.normalize(input) } }.sortedArray()
            return samples[samples.size / 2] / 1_000_000.0
        }

        for ((name, small, large) in scenarios) {
            val tSmall = medianMs(small)
            val tLarge = medianMs(large)
            val ratio = if (tSmall > 0.0) tLarge / tSmall else 0.0
            assertTrue(
                "Expected $name (4N) to complete quickly (< 500ms), got ${tLarge}ms (N=${tSmall}ms, ratio=${ratio}x)",
                tLarge < 500.0,
            )
            if (tSmall >= 0.5) {
                assertTrue(
                    "Expected linear scaling for $name (4N/N < 10x), got ${ratio}x (N=${tSmall}ms, 4N=${tLarge}ms)",
                    ratio < 10.0,
                )
            }
        }
    }
}
