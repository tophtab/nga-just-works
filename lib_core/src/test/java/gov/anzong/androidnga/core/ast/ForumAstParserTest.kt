package gov.anzong.androidnga.core.ast

import gov.anzong.androidnga.common.util.EmoticonUtils
import gov.anzong.androidnga.core.data.AttachmentData
import gov.anzong.androidnga.core.data.CommentData
import gov.anzong.androidnga.core.data.HtmlData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumAstParserTest {

    private val testImageBase = "https://img.nga.cn/attachments"

    @Test
    fun parsesInlineStylesAndHtmlEntities() {
        val raw =
            "[B]Bold[/b] [i]Italic[/i] [u]Under[/u] [del]Del[/del] [s]Strike[/s] " +
                "[color=#ff0000]Red[/color] [size=120%]Big[/size] [sup]2[/sup] [sub]n[/sub] " +
                "[font=monospace]Mono[/font]<br/>&lt;a&gt; &amp; &quot;hi&quot; &#39;ok&#39;&nbsp;&#x4E2D;"

        val doc = ForumAstParser.parse(raw, imageBaseUrl = testImageBase)
        assertEquals(1, doc.blocks.size)
        val paragraph = doc.blocks[0] as PostBlock.Paragraph

        val styled = paragraph.inlines.filterIsInstance<PostInline.Styled>()
        assertEquals(10, styled.size)
        assertTrue(styled[0].style.bold)
        assertTrue(styled[1].style.italic)
        assertTrue(styled[2].style.underline)
        assertTrue(styled[3].style.deleted)
        assertTrue(styled[4].style.strike)
        assertEquals("#ff0000", styled[5].style.color)
        assertEquals(120, styled[6].style.sizePercent)
        assertTrue(styled[7].style.superscript)
        assertTrue(styled[8].style.subscript)
        assertEquals("monospace", styled[9].style.font)

        assertTrue(paragraph.inlines.any { it is PostInline.LineBreak })
        val decodedText = paragraph.inlines.filterIsInstance<PostInline.Text>().joinToString("") { it.text }
        assertTrue(decodedText.contains("<a> & \"hi\" 'ok' 中"))
    }

    @Test
    fun parsesEmoticonsAndPreservesUnknownEmoticonAsText() {
        val knownAsset = EmoticonUtils.resolveAssetPath("ac", "blink")
        val raw = "Hi [s:ac:blink] [S:AC:上] [s:dt:roll] and [s:unknown:missing]!"
        val doc = ForumAstParser.parse(raw, imageBaseUrl = testImageBase)
        val paragraph = doc.blocks.single() as PostBlock.Paragraph

        if (knownAsset != null) {
            val emoticons = paragraph.inlines.filterIsInstance<PostInline.Emoticon>()
            assertEquals(3, emoticons.size)
            assertEquals("[s:ac:blink]", emoticons[0].code)
            assertEquals(knownAsset, emoticons[0].assetPath)
            assertEquals("ac", emoticons[0].group)
            assertEquals("[S:AC:上]", emoticons[1].code)
            assertEquals("ac/ac2.png", emoticons[1].assetPath)
            assertEquals("ac", emoticons[1].group)
            assertEquals("[s:dt:roll]", emoticons[2].code)
            assertEquals("dt/dt01.png", emoticons[2].assetPath)
            assertEquals("dt", emoticons[2].group)
        }
        val plain = paragraph.inlines.filterIsInstance<PostInline.Text>().joinToString("") { it.text }
        assertTrue(plain.contains("[s:unknown:missing]"))
    }

    @Test
    fun parsesLinksNgaRefsAtUsersAndBareUrls() {
        val raw =
            "[url]https://example.com[/url] " +
                "[url=https://example.com/docs]Docs[/url] " +
                "[tid=12345]My Topic[/tid] " +
                "[pid=678,12345,1]My Post[/pid] " +
                "[uid=42]Alice[/uid] " +
                "[@Bob] " +
                "Visit https://nga.178.com/test."

        val doc = ForumAstParser.parse(raw, imageBaseUrl = testImageBase)
        val paragraph = doc.blocks.single() as PostBlock.Paragraph

        val links = paragraph.inlines.filterIsInstance<PostInline.Link>()
        assertEquals(6, links.size)

        assertEquals("https://example.com", links[0].url)
        assertEquals(LinkKind.Web, links[0].kind)

        assertEquals("https://example.com/docs", links[1].url)
        assertEquals(listOf(PostInline.Text("Docs")), links[1].label)

        assertEquals(LinkKind.Topic, links[2].kind)
        assertTrue(links[2].url.contains("tid=12345"))

        assertEquals(LinkKind.Post, links[3].kind)
        assertTrue(links[3].url.contains("pid=678"))

        assertEquals(LinkKind.User, links[4].kind)
        assertTrue(links[4].url.contains("uid=42"))

        assertEquals("https://nga.178.com/test", links[5].url)
        assertEquals(LinkKind.Web, links[5].kind)

        val atUser = paragraph.inlines.filterIsInstance<PostInline.AtUser>().single()
        assertEquals("Bob", atUser.username)
        assertNull(atUser.uid)
    }

    @Test
    fun extractsQuoteHeaderAndNestedQuotes() {
        val raw = """
            [quote][b]Reply to [pid=1001,2002,1]Reply[/pid] Post by [uid=42]Alice[/uid] (2025-01-02 12:34)[/b]
            [quote][b]Reply to [tid=2002]Topic[/tid] Post by [uid=7]Bob[/uid] (2025-01-01 09:00)[/b]
            Original message[/quote]
            Alice reply[/quote]
            My response
        """.trimIndent()

        val doc = ForumAstParser.parse(raw, imageBaseUrl = testImageBase)
        assertEquals(2, doc.blocks.size)

        val outerQuote = doc.blocks[0] as PostBlock.Quote
        val outerHeader = outerQuote.header
        assertNotNull(outerHeader)
        assertEquals("Alice", outerHeader?.author)
        assertEquals("42", outerHeader?.uid)
        assertEquals("1001", outerHeader?.pid)
        assertEquals("2002", outerHeader?.tid)
        assertEquals("2025-01-02 12:34", outerHeader?.timestamp)
        assertNotNull(outerHeader?.rawSummary)

        assertEquals(2, outerQuote.children.size)
        val innerQuote = outerQuote.children[0] as PostBlock.Quote
        assertEquals("Bob", innerQuote.header?.author)
        assertEquals("7", innerQuote.header?.uid)
        assertNull(innerQuote.header?.pid)
        assertEquals("2002", innerQuote.header?.tid)
        assertEquals("2025-01-01 09:00", innerQuote.header?.timestamp)
        val innerParagraph = innerQuote.children.single() as PostBlock.Paragraph
        assertEquals(listOf(PostInline.Text("Original message")), innerParagraph.inlines)

        val outerReply = outerQuote.children[1] as PostBlock.Paragraph
        assertEquals(listOf(PostInline.Text("Alice reply")), outerReply.inlines)

        val response = doc.blocks[1] as PostBlock.Paragraph
        assertEquals(listOf(PostInline.Text("My response")), response.inlines)
    }

    @Test
    fun parsesCollapsesHeadingsDividersAndAlign() {
        val raw = """
            ===Section Title===
            ----
            [h]BBCode Heading[/h]
            [hr]
            [collapse=Spoiler]Hidden [b]secret[/b][/collapse]
            [collapse]Untitled[/collapse]
            [align=center]Centered[/align]
            [l]Left text[/l]
            [r]Right text[/r]
        """.trimIndent()

        val doc = ForumAstParser.parse(raw, imageBaseUrl = testImageBase)

        assertTrue(doc.blocks[0] is PostBlock.Heading)
        assertEquals(listOf(PostInline.Text("Section Title")), (doc.blocks[0] as PostBlock.Heading).title)
        assertEquals(PostBlock.Divider, doc.blocks[1])
        assertEquals(listOf(PostInline.Text("BBCode Heading")), (doc.blocks[2] as PostBlock.Heading).title)
        assertEquals(PostBlock.Divider, doc.blocks[3])

        val collapse1 = doc.blocks[4] as PostBlock.Collapse
        assertEquals("Spoiler", collapse1.title)
        assertEquals(1, collapse1.children.size)

        val collapse2 = doc.blocks[5] as PostBlock.Collapse
        assertNull(collapse2.title)

        val center = doc.blocks[6] as PostBlock.Align
        assertEquals(TextAlignMode.Center, center.alignment)
        val left = doc.blocks[7] as PostBlock.Align
        assertEquals(TextAlignMode.Left, left.alignment)
        val right = doc.blocks[8] as PostBlock.Align
        assertEquals(TextAlignMode.Right, right.alignment)
    }

    @Test
    fun parsesCodeBlockAsLiteralText() {
        val raw = """
            [code=kotlin]
            val s = "[b]not parsed[/b]"
            println(s)
            [/code]
        """.trimIndent()

        val doc = ForumAstParser.parse(raw, imageBaseUrl = testImageBase)
        val codeBlock = doc.blocks.single() as PostBlock.CodeBlock
        assertEquals("kotlin", codeBlock.language)
        assertEquals("val s = \"[b]not parsed[/b]\"\nprintln(s)", codeBlock.code)
    }

    @Test
    fun parsesListsAndTables() {
        val raw = """
            [list=1]
            [*]First
            [*]Second[list][*]Nested[/list]
            [/list]
            [table]
            [tr][td=50]Cell A[/td][td colspan=2 rowspan=3]Cell B[/td][/tr]
            [/table]
        """.trimIndent()

        val doc = ForumAstParser.parse(raw, imageBaseUrl = testImageBase)
        assertEquals(2, doc.blocks.size)

        val listBlock = doc.blocks[0] as PostBlock.ListBlock
        assertTrue(listBlock.ordered)
        assertEquals(2, listBlock.items.size)
        assertTrue(listBlock.items[1].any { it is PostBlock.ListBlock && !it.ordered })

        val table = doc.blocks[1] as PostBlock.Table
        assertEquals(1, table.rows.size)
        val row = table.rows[0]
        assertEquals(2, row.cells.size)
        assertEquals(50, row.cells[0].widthPercent)
        assertEquals(1, row.cells[0].colSpan)
        assertEquals(2, row.cells[1].colSpan)
        assertEquals(3, row.cells[1].rowSpan)
    }

    @Test
    fun parsesImagesRelativeUrlsInlineImagesAndAlbums() {
        val raw = """
            [img]./mon_202501/01/pic.jpg.thumb.jpg[/img]
            Inline [img]https://example.com/icon.png[/img] here
            [album=Vacation]
            [img]./mon_202501/01/a.png.medium.jpg[/img]
            ./mon_202501/01/b.jpg
            [/album]
        """.trimIndent()

        val doc = ForumAstParser.parse(raw, imageBaseUrl = testImageBase)
        assertEquals(3, doc.blocks.size)

        val standalone = doc.blocks[0] as PostBlock.ImageBlock
        assertEquals("$testImageBase/mon_202501/01/pic.jpg.thumb.jpg", standalone.url)
        assertEquals("$testImageBase/mon_202501/01/pic.jpg", standalone.fullUrl)

        val para = doc.blocks[1] as PostBlock.Paragraph
        val inlineImg = para.inlines.filterIsInstance<PostInline.InlineImage>().single()
        assertEquals("https://example.com/icon.png", inlineImg.url)

        val album = doc.blocks[2] as PostBlock.Album
        assertEquals("Vacation", album.title)
        assertEquals(2, album.images.size)
        assertEquals("$testImageBase/mon_202501/01/a.png", album.images[0].fullUrl)
        assertEquals("$testImageBase/mon_202501/01/b.jpg", album.images[1].fullUrl)

        assertEquals(
            listOf(
                "$testImageBase/mon_202501/01/pic.jpg",
                "https://example.com/icon.png",
                "$testImageBase/mon_202501/01/a.png",
                "$testImageBase/mon_202501/01/b.jpg",
            ),
            doc.imageUrls,
        )
    }

    @Test
    fun parsesDeterministicDiceAndAudioVideoBlocks() {
        val htmlData = HtmlData(null).apply {
            uid = "100"
            tid = "200"
            pid = "300"
        }
        val raw = """
            [dice]2d6+3[/dice]
            [flash=audio]./mon_202501/01/voice.mp3[/flash]
            [audio=BGM]https://example.com/bgm.mp3[/audio]
            [flash=video]https://www.bilibili.com/video/BV1xx411c7mD[/flash]
            [video=Clip]https://youtu.be/dQw4w9WgXcQ[/video]
        """.trimIndent()

        val doc1 = ForumAstParser.parse(raw, imageBaseUrl = testImageBase, htmlData = htmlData)
        val doc2 = ForumAstParser.parse(raw, imageBaseUrl = testImageBase, htmlData = htmlData)

        assertEquals(5, doc1.blocks.size)
        val dice1 = doc1.blocks[0] as PostBlock.Dice
        val dice2 = doc2.blocks[0] as PostBlock.Dice
        assertEquals("2d6+3", dice1.expression)
        assertEquals(2, dice1.rolls.size)
        assertTrue(dice1.rolls.all { it in 1..6 })
        assertEquals(dice1.rolls.sum() + 3, dice1.total)
        assertEquals(dice1, dice2)
        assertTrue(dice1.rawText.startsWith("ROLL:2d6+3="))

        val audio1 = doc1.blocks[1] as PostBlock.Audio
        assertEquals("$testImageBase/mon_202501/01/voice.mp3", audio1.url)
        val audio2 = doc1.blocks[2] as PostBlock.Audio
        assertEquals("BGM", audio2.title)

        val video1 = doc1.blocks[3] as PostBlock.VideoLink
        assertEquals("bilibili", video1.provider)
        val video2 = doc1.blocks[4] as PostBlock.VideoLink
        assertEquals("Clip", video2.title)
        assertEquals("youtube", video2.provider)
    }

    @Test
    fun buildsFullDocumentFromHtmlData() {
        val htmlData = HtmlData("Body [b]text[/b]").apply {
            pid = "999"
            tid = "888"
            attachmentsPrefix = testImageBase
            vote = "1~Option A~2~Option B~_1~12~_2~8~max_select~2~type~1"
            signature = "My [i]signature[/i]"
            attachmentList = listOf(
                AttachmentData().apply {
                    attachUrl = "./mon_202501/01/photo.png.thumb.jpg"
                    thumb = "1"
                },
                AttachmentData().apply {
                    attachUrl = "./mon_202501/01/archive.zip"
                },
            )
            commentList = listOf(
                CommentData().apply {
                    author = "Reviewer"
                    avatarUrl = "https://example.com/avatar.png"
                    postTime = "2025-01-02 15:00"
                    content = "Nice [b]post[/b]!"
                },
            )
        }

        val doc = ForumAstParser.buildFromHtmlData(
            rawContent = null,
            htmlData = htmlData,
            fromClient = "Android NGA",
        )

        assertEquals(2, doc.blocks.size)
        assertTrue(doc.blocks[0] is PostBlock.Paragraph)

        val vote = doc.blocks[1] as PostBlock.Vote
        assertEquals("999", vote.voteId)
        assertTrue(vote.isMultiSelect)
        assertEquals(20, vote.totalVotes)
        assertEquals(2, vote.options.size)
        assertEquals("Option A", vote.options[0].label)
        assertEquals(12, vote.options[0].count)
        assertEquals("Option B", vote.options[1].label)
        assertEquals(8, vote.options[1].count)

        assertEquals(2, doc.attachments.size)
        assertTrue(doc.attachments[0].isImage)
        assertEquals("$testImageBase/mon_202501/01/photo.png", doc.attachments[0].fullUrl)
        assertFalse(doc.attachments[1].isImage)
        assertEquals("archive.zip", doc.attachments[1].name)

        assertEquals(1, doc.comments.size)
        assertEquals("Reviewer", doc.comments[0].author)
        assertEquals("https://example.com/avatar.png", doc.comments[0].avatarUrl)
        assertEquals("2025-01-02 15:00", doc.comments[0].postTime)
        assertEquals(1, doc.comments[0].blocks.size)

        assertEquals(1, doc.signature.size)
        assertEquals("Android NGA", doc.clientTail)
    }

    @Test
    fun handlesMalformedUnclosedCrossNestedAndDeeplyNestedInputsSafely() {
        // Null and blank
        assertTrue(ForumAstParser.parse(null, imageBaseUrl = testImageBase).blocks.isEmpty())
        assertTrue(ForumAstParser.parse("   ", imageBaseUrl = testImageBase).blocks.isEmpty())

        // Unclosed tags + stray closing tags
        val unclosed = "[quote][b]Hello [i]world[/b]![/i][/table][/collapse][code]unclosed code"
        val unclosedDoc = ForumAstParser.parse(unclosed, imageBaseUrl = testImageBase)
        assertTrue(unclosedDoc.blocks.isNotEmpty())

        // Cross-nested inline tags preserve text without throwing
        val crossNested = "[b]hello [i]world[/b]![/i]"
        val crossDoc = ForumAstParser.parse(crossNested, imageBaseUrl = testImageBase)
        val crossPara = crossDoc.blocks.single() as PostBlock.Paragraph
        assertTrue(crossPara.inlines.isNotEmpty())

        // Deeply nested beyond MAX_DEPTH (24) never overflows stack
        val depth = 40
        val deeplyNested = "[quote]".repeat(depth) + "deep text" + "[/quote]".repeat(depth)
        val deepDoc = ForumAstParser.parse(deeplyNested, imageBaseUrl = testImageBase)
        assertEquals(1, deepDoc.blocks.size)
        assertTrue(deepDoc.blocks[0] is PostBlock.Quote)
    }

    @Test
    fun parsesNgaExtensionsTablesHiddenBlacklistedAndCommentHeaders() {
        // Blacklist & empty/hidden post placeholders
        val blacklisted = ForumAstParser.buildFromHtmlData(
            rawContent = "secret",
            htmlData = HtmlData("secret").apply { isInBackList = true },
        )
        val blacklistText = (blacklisted.blocks.single() as PostBlock.Paragraph).inlines
            .filterIsInstance<PostInline.Styled>().single().children
            .filterIsInstance<PostInline.Text>().single().text
        assertEquals("[屏蔽]", blacklistText)

        val hidden = ForumAstParser.buildFromHtmlData(rawContent = "", htmlData = HtmlData(""))
        val hiddenText = (hidden.blocks.single() as PostBlock.Paragraph).inlines
            .filterIsInstance<PostInline.Styled>().single().children
            .filterIsInstance<PostInline.Text>().single().text
        assertEquals("[隐藏]", hiddenText)

        // Floor subject, lessernuke, numeric emoticon [s:1], [item]/[hip], standalone Reply to, NGA td attrs, game score, comment header strip
        val raw = """
            [b]Reply to [pid=100,200,1]Reply[/pid] Post by [uid=9]Alice[/uid] (2026-01-01 10:00)[/b]
            [lessernuke]核弹处罚[/lessernuke]
            [s:1] [item=123]神装[/item] [hip]装备[/hip]
            [table][tr][td colspan2 width30]左[/td][td rowspan2]右[/td][/tr][/table]
            [randomblock]评分：${'$'}votedata_voteavgvalue (${'$'}votedata_usernum人)[/randomblock]
        """.trimIndent()
        val htmlData = HtmlData(raw).apply {
            subject = "回复副标题"
            vote = "1~总评~_1~10,85~type~2~max~10"
            commentList = listOf(
                CommentData().apply {
                    author = "C1"
                    content = "[b]Reply to [pid=1,2,1]Reply[/pid] Post by [uid=3]Bob[/uid] (2026-01-01 09:00)[/b]<br/>贴条正文"
                },
            )
        }
        val doc = ForumAstParser.buildFromHtmlData(rawContent = raw, htmlData = htmlData)

        assertTrue(doc.blocks.first() is PostBlock.Heading)
        assertTrue(doc.blocks.any { it is PostBlock.Quote && it.header?.pid == "100" && it.header?.author == "Alice" })
        val table = doc.blocks.filterIsInstance<PostBlock.Table>().single()
        assertEquals(2, table.rows.single().cells[0].colSpan)
        assertEquals(30, table.rows.single().cells[0].widthPercent)
        assertEquals(2, table.rows.single().cells[1].rowSpan)
        val allParagraphText = doc.blocks.filterIsInstance<PostBlock.Paragraph>()
            .flatMap { it.inlines }.filterIsInstance<PostInline.Text>().joinToString("") { it.text }
        assertTrue(allParagraphText.contains("8.5"))
        assertTrue(allParagraphText.contains("10人"))
        val commentText = (doc.comments.single().blocks.single() as PostBlock.Paragraph).inlines
            .filterIsInstance<PostInline.Text>().joinToString("") { it.text }
        assertFalse(commentText.contains("Reply to"))
        assertTrue(commentText.contains("贴条正文"))
    }

    @Test
    fun stripsTopicAndShortReplyHeadersFromCommentContent() {
        listOf(
            "[b]Reply to [tid=48169695]主题：某某某[/tid] Post by [uid=3]Bob[/uid] (2026-01-01 09:00)[/b]<br/>贴条正文",
            "[b]回复 [tid=48169695]主题：某某某[/tid] 发表者 [uid=3]Bob[/uid] (2026-01-01 09:00)[/b]<br/>贴条正文",
            "[quote][b]回复 [主题] (2026-01-01 09:00)[/b][/quote]<br/>贴条正文",
            "<b>回应 [回复] [uid=-1]匿名[/uid] (2026-01-01 09:00)</b><br/>贴条正文",
        ).forEach { content ->
            val doc = ForumAstParser.buildFromHtmlData(
                rawContent = null,
                htmlData = HtmlData("").apply {
                    commentList = listOf(
                        CommentData().apply {
                            author = "C"
                            this.content = content
                        },
                    )
                },
            )
            val comment = doc.comments.single()
            assertEquals(content, 1, comment.blocks.size)
            val commentText = (comment.blocks.single() as PostBlock.Paragraph).inlines
                .filterIsInstance<PostInline.Text>().joinToString("") { it.text }
            assertEquals(content, "贴条正文", commentText)
        }
    }

    @Test
    fun parityFixesReplyHeadersThumbnailsRelativeLinksAndCommentImages() {
        listOf(
            "<b>Reply to [pid=123]Post[/pid]</b>\nBody",
            "[b]回复 [tid=456]主题[/tid][/b]\nBody",
            "[b]回应 [pid=123,456,2]Post[/pid][/b]\nBody",
        ).forEach { raw ->
            val doc = ForumAstParser.parse(raw, imageBaseUrl = testImageBase)
            assertTrue("Expected Quote header for $raw", doc.blocks.any { it is PostBlock.Quote && it.header != null })
        }

        val linkDoc = ForumAstParser.buildFromHtmlData(
            rawContent = "[url=/read.php?tid=1]rel[/url] [url]//example.com/a[/url]",
            htmlData = HtmlData("").apply {
                attachmentsPrefix = testImageBase
                setNGAHost("https://bbs.nga.cn/")
            },
        )
        val links = (linkDoc.blocks.single() as PostBlock.Paragraph).inlines.filterIsInstance<PostInline.Link>()
        assertEquals("https://bbs.nga.cn/read.php?tid=1", links[0].url)
        assertEquals("https://example.com/a", links[1].url)

        val htmlData = HtmlData("Text").apply {
            attachmentsPrefix = testImageBase
            attachmentList = listOf(
                AttachmentData().apply { attachUrl = "./mon_202501/01/pic.jpg"; thumb = "1" },
                AttachmentData().apply { attachUrl = "./mon_202501/01/anim.gif"; thumb = "1" },
            )
            commentList = listOf(
                CommentData().apply {
                    author = "C"
                    authorId = "777"
                    content = "[img]./mon_202501/01/c.png[/img]"
                },
            )
        }
        val doc = ForumAstParser.buildFromHtmlData(null, htmlData)
        assertEquals("$testImageBase/mon_202501/01/pic.jpg.thumb.jpg", doc.attachments[0].url)
        assertEquals("$testImageBase/mon_202501/01/pic.jpg", doc.attachments[0].fullUrl)
        assertEquals("$testImageBase/mon_202501/01/anim.gif", doc.attachments[1].url)
        assertEquals("777", doc.comments.single().authorId)
        assertTrue(doc.imageUrls.contains("$testImageBase/mon_202501/01/c.png"))
    }

    @Test
    fun migrationParityFixesGameScoresNestedBlocksQuoteBodyEscapedBracketsAndAnonymousUid() {
        // 1. Game rating card style innerHTML votedata placeholders survive wrapper stripping
        val gameRaw = "[randomblock][style font 4 line-height 1.3 innerHTML &#36;votedata_voteavgvalue][/style] / [style innerHTML &#36;votedata_usernum][/style]人[/randomblock]"
        val gameDoc = ForumAstParser.buildFromHtmlData(
            rawContent = gameRaw,
            htmlData = HtmlData(gameRaw).apply { vote = "1~总评~_1~20,170~type~2~max~10" },
        )
        val gameText = (gameDoc.blocks.first() as PostBlock.Paragraph).inlines
            .filterIsInstance<PostInline.Text>().joinToString("") { it.text }
        assertTrue("Expected substituted score 8.5 in '$gameText'", gameText.contains("8.5"))
        assertTrue("Expected substituted voter count 20 in '$gameText'", gameText.contains("20人"))

        // 2. Block tags nested inside inline formatting tags parse cleanly without leaking raw tags
        val nestedDoc = ForumAstParser.parse(
            "[b][collapse=剧透]秘密[/collapse][/b]\n[color=red][dice]1d6[/dice][/color]\n[size=120%][align=center]居中[/align][/size]",
            imageBaseUrl = testImageBase,
        )
        assertTrue(nestedDoc.blocks.any { it is PostBlock.Collapse && it.title == "剧透" })
        assertTrue(nestedDoc.blocks.any { it is PostBlock.Dice })
        assertTrue(nestedDoc.blocks.any { it is PostBlock.Align && it.alignment == TextAlignMode.Center })

        // 3. Quote starting with [pid=...] before [b]...[/b] preserves inline body after [/b]
        val quoteDoc = ForumAstParser.parse(
            "[quote][pid=100,200,1]Reply[/pid] [b]Post by [uid=42]Alice[/uid] (2026-01-01 10:00)[/b] 同行正文[/quote]",
            imageBaseUrl = testImageBase,
        )
        val quote = quoteDoc.blocks.single() as PostBlock.Quote
        assertEquals("100", quote.header?.pid)
        assertEquals("Alice", quote.header?.author)
        val quoteBodyText = (quote.children.single() as PostBlock.Paragraph).inlines
            .filterIsInstance<PostInline.Text>().joinToString("") { it.text }
        assertTrue(quoteBodyText.contains("同行正文"))

        // 4. Escaped brackets stay literal & anonymous [uid=0]/[-1] are non-clickable text
        val escapedDoc = ForumAstParser.parse(
            "&#91;b&#93;literal&#91;/b&#93; [uid=1]&#91;/uid&#93;Name[/uid] [uid=0]匿名[/uid] [uid=-5]隐身[/uid]",
            imageBaseUrl = testImageBase,
        )
        val escapedPara = escapedDoc.blocks.single() as PostBlock.Paragraph
        assertTrue(escapedPara.inlines.filterIsInstance<PostInline.Styled>().none { it.style.bold })
        val links = escapedPara.inlines.filterIsInstance<PostInline.Link>()
        assertEquals(1, links.size)
        assertEquals(listOf(PostInline.Text("[/uid]Name")), links.single().label)

        // 5. [flash=audio] with query appends &filename=nga_audio.mp3; Chinese comment header strips cleanly
        val audioDoc = ForumAstParser.buildFromHtmlData(
            rawContent = "[flash=audio]./mon_202501/01/v.mp3?duration=9[/flash]",
            htmlData = HtmlData("").apply {
                attachmentsPrefix = testImageBase
                commentList = listOf(
                    CommentData().apply {
                        author = "C"
                        content = "[b]回复 [pid=1,2,1]回复[/pid] 发表者 [uid=3]&#91;Bob&#93;[/uid] (2026-01-01 09:00)[/b]<br/>正文"
                    },
                )
            },
        )
        val audio = audioDoc.blocks.single() as PostBlock.Audio
        assertTrue(audio.url.endsWith("&filename=nga_audio.mp3"))
        val commentText = (audioDoc.comments.single().blocks.single() as PostBlock.Paragraph).inlines
            .filterIsInstance<PostInline.Text>().joinToString("") { it.text }
        assertEquals("正文", commentText)

        // 6. Unclosed [b] before a block tag must not propagate bold across subsequent blocks
        val unclosedBoldDoc = ForumAstParser.parse(
            "[b]未闭合\n[collapse=标题]内容[/collapse]\n后续普通段落",
            imageBaseUrl = testImageBase,
        )
        val trailingPara = unclosedBoldDoc.blocks.last() as PostBlock.Paragraph
        assertTrue(trailingPara.inlines.filterIsInstance<PostInline.Styled>().none { it.style.bold })
    }

    @Test
    fun decodesNgaDoubleEncodedNumericEntitiesAndGuardsBoundaries() {
        val floor21 = "楼主好歹还是车上的，没来得及上车的更惨。连经验都没有，红利也没吃上就&amp;#128138;了[s:a2:偷吃]"
        val floor21Doc = ForumAstParser.parse(floor21, imageBaseUrl = testImageBase)
        val floor21Para = floor21Doc.blocks.single() as PostBlock.Paragraph
        val floor21Text = floor21Para.inlines.filterIsInstance<PostInline.Text>().joinToString("") { it.text }
        assertEquals("楼主好歹还是车上的，没来得及上车的更惨。连经验都没有，红利也没吃上就\uD83D\uDC8A了", floor21Text)
        assertTrue(floor21Para.inlines.any { it is PostInline.Emoticon && it.code == "[s:a2:偷吃]" })

        val surrogateReply = ForumAstParser.parse("&amp;#55357;&amp;#56389;测试正文", imageBaseUrl = testImageBase)
        val surrogateText = (surrogateReply.blocks.single() as PostBlock.Paragraph).inlines
            .filterIsInstance<PostInline.Text>().joinToString("") { it.text }
        assertEquals("\uD83D\uDC45测试正文", surrogateText)

        listOf(
            "&amp;#128138;" to "\uD83D\uDC8A",
            "&amp;#x1F48A;" to "\uD83D\uDC8A",
            "&amp;#10084;&amp;#65039;" to "\u2764\uFE0F",
            "&amp;#128104;&amp;#8205;&amp;#128187;" to "\uD83D\uDC68\u200D\uD83D\uDCBB",
            "&amp;#55357;&amp;#56389;" to "\uD83D\uDC45",
            "&#55357;&#56389;" to "\uD83D\uDC45",
            "&amp;#xD83D;&amp;#xDC45;" to "\uD83D\uDC45",
            "&#xD83D;&#xDC45;" to "\uD83D\uDC45",
            "&amp;#55357;&amp;#56397;&amp;#55356;&amp;#57339;" to "\uD83D\uDC4D\uD83C\uDFFB",
            "&amp;#55357;&amp;#56424;&amp;#8205;&amp;#55357;&amp;#56507;" to "\uD83D\uDC68\u200D\uD83D\uDCBB",
            "&amp;#55356;&amp;#56808;&amp;#55356;&amp;#56819;" to "\uD83C\uDDE8\uD83C\uDDF3",
            "&amp;#55357;&amp;#55357;&amp;#56389;" to "&#55357;\uD83D\uDC45",
            "&#128138;" to "\uD83D\uDC8A",
            "&amp;#60;" to "&#60;",
            "&amp;#20013;" to "&#20013;",
            "&amp;#55357;" to "&#55357;",
            "&#55357;" to "&#55357;",
            "&amp;#56389;" to "&#56389;",
            "&amp;#56389;&amp;#55357;" to "&#56389;&#55357;",
            "&amp;#55357; &amp;#56389;" to "&#55357; &#56389;",
            "&amp;#55357;&#56389;" to "&#55357;&#56389;",
            "&amp;#9999999999;" to "&#9999999999;",
            "&amp;lt;" to "&lt;",
            "&amp;amp;#128138;" to "&amp;#128138;",
            "&amp;amp;#55357;&amp;amp;#56389;" to "&amp;#55357;&amp;#56389;",
        ).forEach { (raw, expected) ->
            assertEquals("Input: $raw", expected, ForumAstParser.decodeHtmlEntities(raw))
        }
    }

    @Test
    fun preservesAstParityForQuoteBalanceBracketedAttributesAndStyleWrappers() {
        val cases: List<Pair<String, (PostDocument) -> Unit>> = listOf(
            // Nested replies inside [quote] are not double-wrapped
            ("[quote][b]Reply to [pid=10,20,1]R[/pid] Post by [uid=1]A[/uid] (2026-01-01 00:00)[/b]\n" +
                "[quote][b]Reply to [tid=20]T[/tid] Post by [uid=2]B[/uid] (2026-01-01 00:00)[/b]\nInner[/quote]\nOuter[/quote]") to { doc ->
                val outer = doc.blocks.single() as PostBlock.Quote
                assertEquals("10", outer.header?.pid)
                assertEquals("A", outer.header?.author)
                val inner = outer.children[0] as PostBlock.Quote
                assertEquals("20", inner.header?.tid)
                assertEquals("B", inner.header?.author)
            },
            // Stray [/quote] before [quote] yields signed balance 0 (<= 0), so reply is wrapped
            "[/quote][quote]Prefix\n[b]Reply to [pid=10,20,1]R[/pid] Post by [uid=1]A[/uid] (2026-01-01 00:00)[/b]\nBody[/quote]" to { doc ->
                val outer = doc.blocks.single() as PostBlock.Quote
                assertNull(outer.header)
                val wrapped = outer.children.filterIsInstance<PostBlock.Quote>().single()
                assertEquals("10", wrapped.header?.pid)
                assertEquals("A", wrapped.header?.author)
            },
            // Stray [/quote] before two [quote]s yields signed balance +1 (> 0), so reply is not wrapped
            "[/quote][quote][quote]Prefix\n[b]Reply to [pid=10,20,1]R[/pid] Post by [uid=1]A[/uid] (2026-01-01 00:00)[/b]\nBody[/quote][/quote]" to { doc ->
                val outer = doc.blocks.single() as PostBlock.Quote
                val inner = outer.children.single() as PostBlock.Quote
                assertTrue(inner.children.none { it is PostBlock.Quote })
            },
            // Mixed standalone and case-insensitive [QUOTE] replies
            ("[b]Reply to [pid=1,2,1]R1[/pid][/b]\n" +
                "[QUOTE][b]Reply to [pid=3,2,1]R2[/pid][/b]\nInQuote[/QUOTE]\n" +
                "[b]Reply to [pid=4,2,1]R3[/pid][/b]") to { doc ->
                val quotes = doc.blocks.filterIsInstance<PostBlock.Quote>()
                assertEquals(listOf("1", "3", "4"), quotes.map { it.header?.pid })
                assertEquals(1, quotes[1].children.size)
            },
            // Unclosed style tags before block tags and close tag outside block slice boundary
            "[collapse=T][b]inside[/collapse][/b]\n[b][i]unclosed\n[collapse=T2]body[/collapse]\ntrailing" to { doc ->
                val collapses = doc.blocks.filterIsInstance<PostBlock.Collapse>()
                assertEquals(listOf("T", "T2"), collapses.map { it.title })
                val trailing = doc.blocks.last() as PostBlock.Paragraph
                assertTrue(trailing.inlines.filterIsInstance<PostInline.Styled>().none { it.style.bold })
            },
            // Bracketed attribute containing a block tag name must not trigger style-wrapper block parsing
            "[b]prefix [url=https://example.com/?a=[quote]]link[/url] suffix[/b]" to { doc ->
                val para = doc.blocks.single() as PostBlock.Paragraph
                assertTrue(para.inlines.any { it is PostInline.Styled && it.style.bold })
            },
            // Nested style wrappers around block tags propagate all styles cleanly
            "[b][color=#ff0000][align=center]Styled[/align][/color][/b]" to { doc ->
                val align = doc.blocks.single() as PostBlock.Align
                assertEquals(TextAlignMode.Center, align.alignment)
                val para = align.children.single() as PostBlock.Paragraph
                val outerStyled = para.inlines.single() as PostInline.Styled
                val innerStyled = outerStyled.children.single() as PostInline.Styled
                assertTrue(outerStyled.style.bold)
                assertEquals("#ff0000", innerStyled.style.color)
            },
        )
        cases.forEach { (raw, verify) ->
            verify(ForumAstParser.parse(raw, imageBaseUrl = testImageBase))
        }
    }

    @Test
    fun scalesLinearlyWithManyUnclosedStyleTagsAndRepeatedReplies() {
        val unclosedStyleCount = 600
        val replyCount = 250
        val payload = buildString {
            repeat(replyCount) { i ->
                append("[b]Reply to [pid=${1000 + i},200,1]R[/pid] Post by [uid=1]U[/uid] (2026-01-01 00:00)[/b]\nbody $i\n")
            }
            repeat(unclosedStyleCount) { i ->
                append(if (i % 2 == 0) "[i]x\n[collapse=S$i]ok[/collapse]\n" else "[color=#ff0000]y\n[collapse=S$i]ok[/collapse]\n")
            }
        }
        // Warm up JIT/regex tables
        ForumAstParser.parse("[b]warmup[/b]\n[b]Reply to [pid=1,2,1]R[/pid][/b]", imageBaseUrl = testImageBase)

        val startNs = System.nanoTime()
        val doc = ForumAstParser.parse(payload, imageBaseUrl = testImageBase)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertEquals(replyCount, doc.blocks.count { it is PostBlock.Quote })
        assertEquals(unclosedStyleCount, doc.blocks.count { it is PostBlock.Collapse })
        assertTrue("Expected linear parse time (< 2000ms), took ${elapsedMs}ms", elapsedMs < 2_000L)
    }
}
