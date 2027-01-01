package gov.anzong.androidnga.ui.reader.body

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import gov.anzong.androidnga.core.ast.AttachmentItem
import gov.anzong.androidnga.core.ast.CommentItem
import gov.anzong.androidnga.core.ast.InlineStyle
import gov.anzong.androidnga.core.ast.LinkKind
import gov.anzong.androidnga.core.ast.PostBlock
import gov.anzong.androidnga.core.ast.PostDocument
import gov.anzong.androidnga.core.ast.PostInline
import gov.anzong.androidnga.core.ast.QuoteHeader
import gov.anzong.androidnga.core.ast.TableCell
import gov.anzong.androidnga.core.ast.TableRow
import gov.anzong.androidnga.core.ast.VoteOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PostBodyInlineTest {

    private fun sampleTokens(isDark: Boolean = false) = PostBodyTokens(
        fontSizeSp = 16f,
        textColor = if (isDark) Color.White else Color.Black,
        secondaryTextColor = Color.Gray,
        linkColor = Color.Blue,
        quoteBackground = Color.LightGray,
        quoteBorderColor = Color.Blue,
        collapseBackground = Color.LightGray,
        collapseBorderColor = Color.Gray,
        codeBackground = Color.DarkGray,
        codeTextColor = Color.White,
        tableHeaderBackground = Color.LightGray,
        tableBorderColor = Color.Gray,
        dividerColor = Color.Gray,
        chipBackground = Color.LightGray,
        chipTextColor = Color.Black,
        accentColor = Color.Blue,
        errorColor = Color.Red,
        cornerRadiusDp = 12f,
        blockSpacingDp = 8f,
        isDark = isDark,
        isMiuix = false,
    )

    @Test
    fun resolveNgaColor_parsesNamedAndHexColors() {
        assertNotNull(PostColorResolver.resolveNgaColor("red", isDark = false))
        assertNotNull(PostColorResolver.resolveNgaColor("SkyBlue", isDark = false))
        assertNotNull(PostColorResolver.resolveNgaColor("#f0a", isDark = false))
        assertNotNull(PostColorResolver.resolveNgaColor("#336699", isDark = false))
        assertNull(PostColorResolver.resolveNgaColor("", isDark = false))
        assertNull(PostColorResolver.resolveNgaColor("not-a-color", isDark = false))
    }

    @Test
    fun resolveNgaColor_adjustsContrastInDarkAndLightModes() {
        val blackInDark = PostColorResolver.resolveNgaColor("black", isDark = true)
        assertNotNull(blackInDark)
        assertTrue("Black text should be lightened on dark mode", blackInDark!!.luminance() > 0.2f)

        val whiteInLight = PostColorResolver.resolveNgaColor("white", isDark = false)
        assertNotNull(whiteInLight)
        assertTrue("White text should be darkened on light mode", whiteInLight!!.luminance() < 0.5f)
    }

    @Test
    fun buildPostInlineContent_rendersStyledSpansLinksMentionsAndMediaSlots() {
        val inlines = listOf(
            PostInline.Text("Hello "),
            PostInline.Styled(
                style = InlineStyle(
                    bold = true,
                    italic = true,
                    underline = true,
                    strike = true,
                    color = "red",
                    sizePercent = 125,
                    font = "monospace",
                    superscript = true,
                ),
                children = listOf(PostInline.Text("NGA")),
            ),
            PostInline.LineBreak,
            PostInline.Link(
                url = "https://bbs.nga.cn/read.php?tid=123",
                label = emptyList(),
                kind = LinkKind.Topic,
            ),
            PostInline.Text(" "),
            PostInline.AtUser(username = "tester", uid = "42"),
            PostInline.Emoticon(code = "ac:怕", assetPath = "ac/ac01.png", group = "ac"),
            PostInline.InlineImage(url = "https://img.nga.cn/a.png"),
        )

        val built = buildPostInlineContent(inlines, sampleTokens(), PostBodyCallbacks())
        val text = built.annotatedString.text
        assertTrue(text.contains("Hello NGA\n"))
        assertTrue(text.contains("https://bbs.nga.cn/read.php?tid=123"))
        assertTrue(text.contains("@tester"))
        assertEquals(2, built.slots.size)
        assertEquals("emo_0", built.slots[0].id)
        assertEquals("ac/ac01.png", built.slots[0].emoticon?.assetPath)
        assertEquals("img_1", built.slots[1].id)
        assertEquals("https://img.nga.cn/a.png", built.slots[1].inlineImage?.fullUrl)

        val span = InlineStyle(
            bold = true,
            italic = true,
            underline = true,
            strike = true,
            font = "monospace",
            superscript = true,
        ).toSpanStyle(sampleTokens())
        assertEquals(FontWeight.Bold, span.fontWeight)
        assertEquals(FontStyle.Italic, span.fontStyle)
        assertEquals(FontFamily.Monospace, span.fontFamily)
        assertEquals(BaselineShift.Superscript, span.baselineShift)
        assertEquals(
            TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough)),
            span.textDecoration,
        )
    }

    @Test
    fun miuixCollapseAndAttachmentFollowTheReaderPalette() {
        val light = sampleTokens(isDark = false).copy(isMiuix = true)
        val dark = sampleTokens(isDark = true).copy(isMiuix = true)
        assertEquals(Color(0xFF0B61CC), light.miuixAttachButtonTint)
        assertEquals(Color(0xFF333333), light.miuixCollapseButtonText)
        assertEquals(Color(0xFF86B8FF), dark.miuixAttachButtonTint)
        assertEquals(Color(0xFFE3E3E3), dark.miuixCollapseButtonText)
        assertEquals(Color(0xFF2D2D2D), dark.miuixCollapseButtonBackground(nested = false))
        assertEquals(Color(0xFF404040), dark.miuixCollapseButtonBackground(nested = true))
    }

    @Test
    fun miuixQuoteBadgesSeparateJumpLinksFromLabelsInBothThemes() {
        val light = sampleTokens().copy(isMiuix = true)
        val dark = light.copy(isDark = true)
        assertEquals(Color(0xFF383838), dark.miuixMetaChipBackground(surfaceDepth = 1))
        for (depth in 1..4) {
            assertTrue(dark.miuixMetaChipBackground(depth) != dark.miuixSurfaceAtDepth(depth - 1))
        }
        assertEquals(Color(0xFF86B8FF), dark.miuixMetaChipText(clickable = true))
        assertEquals(Color(0xFFE6E6E6), dark.miuixMetaChipText(clickable = false))
        assertEquals(Color(0xFF0B61CC), light.miuixMetaChipText(clickable = true))
        assertEquals(Color.Black, light.miuixMetaChipText(clickable = false))
        assertEquals(Color(0xFF0962D9), light.miuixMetaAuthorColor(clickable = true))
    }

    @Test
    fun miuixBodyTokens_stepSurfaceDepthAndFilterAnonymousUsers() {
        val light = sampleTokens(isDark = false).copy(isMiuix = true)
        assertEquals(listOf(Color(0xFFF0F0F0), Color(0xFFE3E3E3), Color(0xFFD7D7D7), Color(0xFFD7D7D7)), listOf(0, 1, 2, 5).map(light::miuixSurfaceAtDepth))
        assertEquals(Color(0xFFE3E3E3), light.miuixMetaChipBackground(surfaceDepth = 0))
        assertEquals(Color.White, light.miuixMetaChipBackground(surfaceDepth = 1))
        assertEquals(Color(0xFFF0F0F0), light.miuixCollapseButtonBackground(nested = false))
        assertEquals(Color.White, light.miuixCollapseButtonBackground(nested = true))

        val dark = sampleTokens(isDark = true).copy(isMiuix = true)
        assertEquals(listOf(Color(0xFF2D2D2D), Color(0xFF383838), Color(0xFF444444), Color(0xFF444444)), listOf(0, 1, 2, 4).map(dark::miuixSurfaceAtDepth))
        assertEquals(Color(0xFF86B8FF), dark.miuixMetaAuthorColor(clickable = true))
        assertEquals(Color(0xFFE6E6E6), dark.miuixMetaAuthorColor(clickable = false))

        assertTrue(isClickableUser("42", "Alice"))
        listOf(null to "Alice", "" to "Alice", "0" to "Guest", "-100" to "Anony", "42" to "#anony_abc").forEach { (uid, author) ->
            assertFalse("Expected non-clickable for uid=$uid author=$author", isClickableUser(uid, author))
        }

        assertTrue(isClickableQuoteAuthor(null, "Alice"))
        assertTrue(isClickableQuoteAuthor("42", "Alice"))
        listOf("0" to "Guest", "-1" to "Anony", "42" to "#anony_abc", null to "[anon]").forEach { (uid, author) ->
            assertFalse("Expected non-clickable quote author for uid=$uid author=$author", isClickableQuoteAuthor(uid, author))
        }

        // Emoticon sizing: ac/a2 scale by configuredWidthDp; other packs preserve intrinsic dimensions
        assertEquals(60f to 52f, resolveEmoticonDisplayDp("ac/ac13.png", 60, 150 to 130))
        assertEquals(65f to 60f, resolveEmoticonDisplayDp("ng/ng_6.png", 120, 65 to 60))

        // CSS px -> Compose sp cancels system fontScale so reader body matches 6.5.1 WebView sizing
        assertEquals(16f, cssPxToSp(19.2f, fontScale = 1.2f).value, 0.01f)
        assertEquals(16f, InlineStyle(sizePercent = 120).toSpanStyle(sampleTokens(), fontScale = 1.2f).fontSize.value, 0.01f)
        assertEquals(Color(0xFFB9986E), light.classicAttachBorderColor)
        assertEquals(Color(0xFFA1A1A1), light.classicCommentBorderColor)
    }

    @Test
    fun classicHelpersMatch651ImageQuoteDiceMentionAndColorSemantics() {
        // Image sizing uses CSS px = 1 dp clamped to container width
        assertEquals(300f to 200f, resolveImageDisplayDp(300, 200, 360f))
        assertEquals(360f to 240f, resolveImageDisplayDp(1200, 800, 360f))
        assertNull(resolveImageDisplayDp(0, 200, 360f))
        assertNull(resolveImageDisplayDp(200, 100, 0f))

        val classic = sampleTokens().copy(isClassic = true, linkColor = Color(0xFF3181F4))
        // Classic @mention uses [@username]
        val mention = buildPostInlineContent(listOf(PostInline.AtUser("tester", "42")), classic, PostBodyCallbacks())
        assertEquals("[@tester]", mention.annotatedString.text)

        // Classic quote header formats match 6.5.1
        listOf(
            QuoteHeader(author = "Alice", uid = "42", pid = "10", tid = "20", timestamp = "2026-01-01 12:00") to
                "[Reply] Post by [Alice] (2026-01-01 12:00)",
            QuoteHeader(author = "Alice", uid = "42", pid = null, tid = "20", timestamp = "2026-01-01 12:00") to
                "Reply to [Topic] Post by [Alice] (2026-01-01 12:00)",
            QuoteHeader(author = "#anony_abc", uid = null, pid = null, tid = null, timestamp = "2026-01-01") to
                "Post by #anony_abc (2026-01-01)",
            QuoteHeader(author = null, uid = null, pid = null, tid = null, timestamp = null, rawSummary = "自定义引用") to "自定义引用",
        ).forEach { (header, expected) ->
            assertEquals(expected, buildClassicQuoteHeaderText(header, classic, PostBodyCallbacks()).text)
        }

        // Classic dice keeps ROLL:expr=...=total with bold ends
        val dice = buildClassicDiceText(PostBlock.Dice("2d6", listOf(3, 5), 8, "ROLL:2d6=d6(3)+d6(5)=8"))
        assertEquals("ROLL:2d6=d6(3)+d6(5)=8", dice.text)
        assertTrue(dice.spanStyles.any { it.start == 0 && it.end == "ROLL:2d6".length && it.item.fontWeight == FontWeight.Bold })
        assertTrue(dice.spanStyles.any { it.start == dice.text.length - 1 && it.end == dice.text.length && it.item.fontWeight == FontWeight.Bold })

        // W3C standard CSS named colors
        assertEquals(Color(0xFFFF0000), PostColorResolver.resolveNgaColor("red", isDark = false))
        assertEquals(Color(0xFF008000), PostColorResolver.resolveNgaColor("green", isDark = false))

        // Line height: Classic and inline-media/oversized paragraphs use natural metrics so emoticons raise line height
        val modern = sampleTokens()
        assertEquals(TextUnit.Unspecified, resolvePostTextLineHeight(classic, 19.2f, 1f, hasInlineMedia = false, hasOversizedText = false))
        assertEquals(TextUnit.Unspecified, resolvePostTextLineHeight(modern, 19.2f, 1f, hasInlineMedia = true, hasOversizedText = false))
        assertEquals(TextUnit.Unspecified, resolvePostTextLineHeight(modern, 19.2f, 1f, hasInlineMedia = false, hasOversizedText = true))
        assertEquals(19.2f * modern.lineHeightMultiplier, resolvePostTextLineHeight(modern, 19.2f, 1f, hasInlineMedia = false, hasOversizedText = false).value, 0.01f)
        assertTrue(listOf(PostInline.Styled(InlineStyle(sizePercent = 150), listOf(PostInline.Text("big")))).hasOversizedText())
        assertFalse(listOf(PostInline.Styled(InlineStyle(sizePercent = 90), listOf(PostInline.Text("small")))).hasOversizedText())

        // Classic preserves raw CSS colors (including white/silver spoiler text); modern adjusts contrast
        assertEquals(Color.White, InlineStyle(color = "white").toSpanStyle(classic).color)
        assertEquals(Color.Black, InlineStyle(color = "black").toSpanStyle(classic.copy(isDark = true)).color)

        // Inline images on the same line coalesce into a single ImageRow; line breaks or text split them
        val segments = splitParagraphSegments(
            listOf(
                PostInline.InlineImage("https://img/1.png"),
                PostInline.Text(" "),
                PostInline.InlineImage("https://img/2.png"),
                PostInline.LineBreak,
                PostInline.InlineImage("https://img/3.png"),
            ),
        )
        assertEquals(2, segments.size)
        assertEquals(2, (segments[0] as ParagraphSegment.ImageRow).images.size)
        assertEquals(1, (segments[1] as ParagraphSegment.ImageRow).images.size)

        // Classic table column widths adapt to content rather than splitting evenly
        val table = PostBlock.Table(
            rows = listOf(
                TableRow(
                    listOf(
                        TableCell(listOf(PostBlock.Paragraph(listOf(PostInline.Text("1"))))),
                        TableCell(listOf(PostBlock.Paragraph(listOf(PostInline.Text("这是一段非常长的表格说明文字用于验证内容自适应列宽分配逻辑"))))),
                    ),
                ),
            ),
        )
        val grid = buildTableGrid(table)
        val natural = estimateTableColNaturalWidthsPx(grid, fontSizePx = 16f, emoticonSizePx = 60f, cellPaddingPx = 14)
        val colWidths = computeClassicTableColWidths(grid, availableWidthPx = 360, minColWidthPx = 48, naturalColWidthsPx = natural)
        assertEquals(360, colWidths.sum())
        assertTrue("Short column (${colWidths[0]}) should stay compact while long column (${colWidths[1]}) gets majority", colWidths[0] <= 64 && colWidths[1] >= 296)

        // Classic vote block matches 6.5.1 type=1 (poll), type=2 (score), type=3 (total)
        val (pollNotice, pollLines) = resolveClassicVoteDisplay(
            PostBlock.Vote("1", null, listOf(VoteOption("1", "选项A", 5)), false, 5, "1~选项A~_1~5~type~1"),
        )
        assertTrue(pollNotice)
        assertEquals(listOf("选项A\u20035人"), pollLines)
        val (scoreNotice, scoreLines) = resolveClassicVoteDisplay(
            PostBlock.Vote("1", null, listOf(VoteOption("1", "总评 (8.5)", 10)), false, 10, "1~总评~_1~10,85~type~2~max~10"),
        )
        assertFalse(scoreNotice)
        assertEquals(listOf("总分：8.5分\n共计10人评分"), scoreLines)
        val (totalNotice, totalLines) = resolveClassicVoteDisplay(
            PostBlock.Vote("1", null, listOf(VoteOption("1", "99", 0)), false, 0, "1~99~type~3"),
        )
        assertFalse(totalNotice)
        assertEquals(listOf("总分：99"), totalLines)

        // Classic ordinary links stay regular weight (matching 6.5.1 ForumBasicDecoder) while @mentions stay bold
        val classicLink = buildPostInlineContent(
            listOf(PostInline.Link("https://nga.178.com", listOf(PostInline.Text("link")), LinkKind.Web)),
            classic,
            PostBodyCallbacks(),
        )
        assertNull(classicLink.annotatedString.getLinkAnnotations(0, 4).single().item.styles?.style?.fontWeight)
        assertEquals(
            FontWeight.Bold,
            mention.annotatedString.getLinkAnnotations(0, mention.annotatedString.length).single().item.styles?.style?.fontWeight,
        )

        // WebView textZoom scaling matches 6.5.1 Classic UA <button> (13.33px * zoom) and Miuix attach button (15px * zoom)
        listOf(14.4f to 8f, 19.2f to 10.6667f, 24f to 13.3333f).forEach { (bodyPx, expectedClassicBtnPx) ->
            val scaled = sampleTokens().copy(fontSizeSp = bodyPx)
            assertEquals(expectedClassicBtnPx, CLASSIC_HTML_BUTTON_BASE_PX * scaled.webViewZoomScale, 0.01f)
        }

        // HyperOS variable-font WebView weight matching activates only when key_miui_font_weight_scale > 50 on API 26+
        listOf(
            Triple(35, 80, true) to true,
            Triple(26, 51, true) to true,
            Triple(35, 50, true) to false,
            Triple(35, -1, true) to false,
            Triple(35, 80, false) to false,
            Triple(25, 80, true) to false,
        ).forEach { (input, expected) ->
            assertEquals(
                "Unexpected HyperOS body font activation for $input",
                expected,
                shouldUseHyperOsWebViewBodyFont(input.first, input.second, input.third),
            )
        }
    }

    @Test fun nativeVideoGuardIncludesNestedPlayersCommentsSignaturesAndAttachments() {
        val video = PostBlock.VideoLink("https://example.invalid/media.mp4")
        val nested = PostBlock.Collapse(null, listOf(PostBlock.Quote(null, listOf(video))))
        val table = PostBlock.Table(listOf(TableRow(listOf(TableCell(listOf(nested))))))
        val plain = PostDocument(listOf(PostBlock.VideoLink("https://example.invalid/watch")))
        assertFalse(plain.canHostNativeVideo())
        assertTrue(PostDocument(listOf(table)).canHostNativeVideo())
        assertTrue(plain.copy(comments = listOf(CommentItem("a", "1", null, "", listOf(nested)))).canHostNativeVideo())
        assertTrue(plain.copy(signature = listOf(nested)).canHostNativeVideo())
        val attachment = AttachmentItem("file.MOV", "a", "a", isImage = false)
        assertTrue(plain.copy(attachments = listOf(attachment)).canHostNativeVideo())
        assertFalse(plain.copy(attachments = listOf(attachment.copy(name = "file.mp3"))).canHostNativeVideo())
    }

    @Test
    fun inlineMediaHelpers_classifyDirectVideoParseDurationAndCoordinatePlayback() {
        listOf(
            "https://img.nga.178.com/attachments/mon_2026/clip.mp4" to true,
            "https://img.nga.178.com/attachments/mon_2026/clip.WEBM?x=1" to true,
            "https://example.com/stream?filename=test.mov" to true,
            "https://www.bilibili.com/video/BV1xx411c7mD" to false,
            "https://youtu.be/dQw4w9WgXcQ" to false,
            "not-a-url.mp4" to false,
        ).forEach { (url, expected) ->
            assertEquals("url=$url", expected, isPlayableDirectVideoUrl(url))
        }

        assertEquals(12_000, parseDurationHintMs("https://img.nga.cn/a.mp3?duration=12&filename=nga_audio.mp3"))
        assertEquals(0, parseDurationHintMs("https://img.nga.cn/a.mp3"))
        assertEquals("00:00", formatMediaTime(0))
        assertEquals("01:05", formatMediaTime(65_400))
        assertEquals(0, resolveSeekTargetMs(0.5f, 0))
        assertEquals(0, resolveSeekTargetMs(0.5f, -100))
        assertEquals(0, resolveSeekTargetMs(-0.2f, 10_000))
        assertEquals(5_000, resolveSeekTargetMs(0.5f, 10_000))
        assertEquals(10_000, resolveSeekTargetMs(1.5f, 10_000))

        val idA = Any()
        val idB = Any()
        var pausedA = 0
        var pausedB = 0
        InlineMediaPlaybackCoordinator.claim(idA) { pausedA++ }
        InlineMediaPlaybackCoordinator.claim(idB) { pausedB++ }
        assertEquals(1, pausedA)
        assertEquals(0, pausedB)
        InlineMediaPlaybackCoordinator.release(idB)
        InlineMediaPlaybackCoordinator.claim(idA) { pausedA++ }
        assertEquals(0, pausedB)
        InlineMediaPlaybackCoordinator.release(idA)
    }
}
