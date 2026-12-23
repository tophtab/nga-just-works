package sp.phone.mvp.model.convert

import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONObject
import gov.anzong.androidnga.core.ast.ForumAstParser
import gov.anzong.androidnga.core.ast.PostBlock
import gov.anzong.androidnga.core.data.HtmlData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.mvp.model.thread.AppArticleParser
import sp.phone.mvp.model.thread.ArticleBlacklist
import sp.phone.mvp.model.thread.ArticleQuery
import sp.phone.mvp.model.thread.ArticleRowRenderer
import sp.phone.mvp.model.thread.ArticleSourceText

class AppArticleRenderingTest {
    private fun fixture() = JSONObject().apply {
        put("currentPage", 1); put("perPage", 20); put("totalPage", 1)
        put("result", JSONArray().apply {
            add(JSONObject().apply {
                put("tid", 100001); put("pid", 0); put("lou", 0); put("content", "parent body")
            })
        })
    }

    private fun row(root: JSONObject) = root.getJSONArray("result").getJSONObject(0)

    private fun attachment(path: Any?, thumb: Any?) = JSONObject().apply {
        put("attachurl", path); put("thumb", thumb)
    }

    private val parser = AppArticleParser(ArticleRowRenderer { row, prefix ->
        val html = HtmlData.create(ArticleSourceText.renderBody(row), "https://forum.example/")
        html.attachmentsPrefix = prefix
        if (row.attachs != null) html.attachmentList = ArticleConvertFactory.buildAttachmentData(row.attachs)
        if (row.comments != null) html.commentList = ArticleConvertFactory.buildCommentData(row.comments)
        val doc = ForumAstParser.buildFromHtmlData(html.rawData, html)
        row.imageUrls.clear()
        row.imageUrls.addAll(doc.imageUrls)
    }, ArticleBlacklist { false })

    private fun parse(root: JSONObject) = parser.parse(root.toJSONString(), ArticleQuery(100001, 0, 0, 0), 1)

    @Test
    fun attachmentAndInlineMediaUseOnePagePrefixAndDeduplicateImages() {
        val source = "[img]./mon_test/a.jpg[/img][flash]./mon_test/v.mp4[/flash]"
        for (prefix in listOf("https://first.example/attachments", "http://img9.nga.cn/attachments")) {
            val root = fixture().apply { put("attachPrefix", prefix) }
            row(root)["content"] = source
            row(root)["attches"] = JSONArray().apply {
                add(attachment("mon_test/a.jpg", "56"))
                add(attachment("mon_test/b.jpg", "120"))
                add(attachment("mon_test/c.jpg", "1"))
                add(attachment("mon_test/sound.mp3", "0"))
                add(attachment("mon_test/v.mp4", "0"))
            }
            val data = parse(root)
            val post = data.rowList!!.single()
            assertEquals(source, post.content)
            assertEquals(root.toJSONString(), data.rawData)
            assertEquals(listOf("$prefix/mon_test/a.jpg", "$prefix/mon_test/b.jpg", "$prefix/mon_test/c.jpg"), post.imageUrls)
            assertTrue(post.attachs!!.values.all { it?.aid == null })
            assertTrue(data.isContentComplete)

            val html = HtmlData.create(ArticleSourceText.renderBody(post), "https://forum.example/").apply {
                attachmentsPrefix = prefix
                attachmentList = ArticleConvertFactory.buildAttachmentData(post.attachs)
            }
            val doc = ForumAstParser.buildFromHtmlData(html.rawData, html)
            assertTrue(doc.blocks.any { it is PostBlock.VideoLink && it.url == "$prefix/mon_test/v.mp4" })
            assertTrue(doc.attachments.any { it.url == "$prefix/mon_test/sound.mp3" })
        }
    }

    @Test
    fun invalidAttachmentKeepsValidSiblingsAndParentBodyWithNotice() {
        val root = fixture()
        row(root)["attches"] = JSONArray().apply {
            add(attachment("mon_test/valid.jpg", "56"))
            add(attachment(null, "1"))
            add(attachment(JSONObject(), "1"))
            add(attachment("mon_test/unknown-thumb.jpg", 120))
        }
        val data = parse(root)
        val post = data.rowList!!.single()
        val body = ArticleSourceText.renderBody(post)!!
        assertEquals("parent body", post.content)
        assertTrue(body.contains("parent body"))
        assertTrue(body.contains("暂无法完整显示"))
        assertEquals(2, post.imageUrls.size)
        assertTrue(post.imageUrls[0].endsWith("/mon_test/valid.jpg"))
    }
}
