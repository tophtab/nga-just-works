package gov.anzong.androidnga.ui.reader.body

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import gov.anzong.androidnga.core.ast.InlineStyle
import gov.anzong.androidnga.core.ast.LinkKind
import gov.anzong.androidnga.core.ast.PostBlock
import gov.anzong.androidnga.core.ast.PostInline
import gov.anzong.androidnga.core.ast.QuoteHeader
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
    fun miuixBodyTokens_stepSurfaceDepthAndFilterAnonymousUsers() {
        val light = sampleTokens(isDark = false).copy(isMiuix = true)
        assertEquals(listOf(Color(0xFFF0F0F0), Color(0xFFE3E3E3), Color(0xFFD7D7D7), Color(0xFFD7D7D7)), listOf(0, 1, 2, 5).map(light::miuixSurfaceAtDepth))
        assertEquals(Color(0xFFE3E3E3), light.miuixMetaChipBackground(nested = false))
        assertEquals(Color.White, light.miuixMetaChipBackground(nested = true))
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
    }
}
