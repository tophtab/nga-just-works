package gov.anzong.androidnga.core

import gov.anzong.androidnga.core.data.AttachmentData
import gov.anzong.androidnga.core.data.CommentData
import gov.anzong.androidnga.core.data.HtmlData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlConvertFactoryTest {

    private fun baseData(raw: String, dark: Boolean = false): HtmlData =
        HtmlData(raw).apply {
            isDarkMode = dark
            setNGAHost("https://bbs.nga.cn")
            attachmentsPrefix = "https://img.nga.cn/attachments"
            uid = "1001"
            pid = "2002"
            tid = "3003"
        }

    @Test
    fun `converts quote, collapse, table, emoticon, dice and images with theme stylesheet`() {
        val raw = buildString {
            append("[quote][pid=10,20,1]Reply[/pid] [b]Post by [uid=42]Alice[/uid] (2026-01-01 12:00)[/b]<br/>Hi[/quote]")
            append("[collapse=Details]Hidden[/collapse]")
            append("[table][tr][td]Cell[/td][/tr][/table]")
            append("[s:ac:喘][dice]2d6+1[/dice]")
            append("[img]./mon_2026/a.jpg.medium.jpg[/img]")
        }
        val images = mutableListOf<String>()
        val lightHtml = HtmlConvertFactory.convert(baseData(raw, dark = false), images)
        val darkHtml = HtmlConvertFactory.convert(baseData(raw, dark = true), mutableListOf())

        assertTrue(lightHtml.contains("style_light.css"))
        assertTrue(darkHtml.contains("style_dark.css"))
        assertTrue(lightHtml.contains("<div class='quote' >"))
        assertTrue(lightHtml.contains("toggleCollapse(this,\"Details\")"))
        assertTrue(lightHtml.contains("<table cellspacing='0px' class='default'>"))
        assertTrue(lightHtml.contains("file:///android_asset/ac/ac"))
        assertTrue(lightHtml.contains("ROLL:2d6+1"))
        assertEquals(listOf("https://img.nga.cn/attachments/mon_2026/a.jpg"), images)
    }

    @Test
    fun `builds comments, attachments, signature, vote and respects blacklist or offline images`() {
        val data = baseData("Body [img]https://example.com/p.png[/img]").apply {
            isShowImage = false
            subject = "Topic Title"
            signature = "[b]My Sig[/b]"
            vote = "1~OptionA~_1~12,0,12~max_select~1"
            commentList = listOf(
                CommentData().apply {
                    author = "Bob"
                    postTime = "2026-01-02"
                    content = "[b]Reply to [pid=1,2,1]Reply[/pid] Foo[/b]Nice"
                },
            )
            attachmentList = listOf(
                AttachmentData().apply { attachUrl = "mon_2026/b.png"; thumb = "1" },
                AttachmentData().apply { attachUrl = "mon_2026/c.mp3" },
            )
        }
        val images = mutableListOf<String>()
        val html = HtmlConvertFactory.convert(data, images)

        assertTrue(html.contains("<div class='title'>Topic Title</div>"))
        assertTrue(html.contains("ic_offline_image.png"))
        assertTrue(html.contains("评论"))
        assertTrue(html.contains("Bob (2026-01-02)"))
        assertFalse(html.contains("[pid=1,2,1]"))
        assertTrue(html.contains("displayImg(1,\"https://img.nga.cn/attachments/mon_2026/b.png.thumb.jpg\")"))
        assertTrue(html.contains("nga_audio.mp3"))
        assertTrue(html.contains("签名"))
        assertTrue(html.contains("<b>My Sig</b>"))
        assertTrue(html.contains("OptionA"))
        assertTrue(images.contains("https://img.nga.cn/attachments/mon_2026/b.png"))

        val blocked = HtmlConvertFactory.convert(baseData("Secret").apply { isInBackList = true })
        assertTrue(blocked.contains("<h5>[屏蔽]</h5>"))
        assertFalse(blocked.contains("Secret"))
    }
}
