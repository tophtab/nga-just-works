package sp.phone.mvp.model.convert

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONObject
import com.alibaba.fastjson2.JSONReader
import com.alibaba.fastjson2.JSONWriter
import sp.phone.http.bean.ThreadRowInfo
import gov.anzong.androidnga.common.util.NgaImageHost
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import sp.phone.mvp.model.thread.ArticleBlacklist
import sp.phone.mvp.model.thread.ArticleFailure
import sp.phone.mvp.model.thread.ArticleFailureKind
import sp.phone.mvp.model.thread.ArticleRowRenderer

/** Fixed snapshots came from the actual pre-wiring facade, not a duplicate mapper. */
class ReadThreadContainerParityTest {
    @Before fun resetHost() { NgaImageHost.invalidate() }

    private fun snapshot(raw: String, scoped: Boolean): JSONObject {
        val output = JSONObject()
        val renders = JSONArray()
        val lookups = JSONArray()
        val renderer = ArticleRowRenderer { row, prefix ->
            if (row.attachs != null) ArticleConvertFactory.buildAttachmentData(row.attachs)
            val event = JSONObject()
            event["prefix"] = prefix
            event["attachmentKeys"] = row.attachs?.keys?.toList()
            event["row"] = JSON.parseObject(JSON.toJSONString(row, JSONWriter.Feature.WriteNulls))
            renders.add(event)
            row.formattedHtmlData = "fixture-render:${row.pid}"
            row.imageUrls.clear()
            row.imageUrls.add("fixture-image:${row.pid}")
        }
        val blacklist = ArticleBlacklist { uid -> lookups.add(uid); uid == "42" }
        try {
            val result = if (scoped) ArticleConvertFactory.getScopedArticleInfo(raw, renderer, blacklist)
                else ArticleConvertFactory.getArticleInfo(raw, renderer, blacklist)
            output["outcome"] = if (result == null) "null" else "success"
            if (result != null) {
                assertEquals(raw, result.rawData)
                val value = JSON.parseObject(JSON.toJSONString(result, JSONWriter.Feature.WriteNulls))
                value.remove("rawData") // Checked exactly above; avoid copying each fixture twice.
                output["data"] = value
            }
        } catch (failure: ArticleFailure) {
            output["outcome"] = failure.kind.name
        }
        output["renders"] = renders
        output["blacklistLookups"] = lookups
        return output
    }

    @Test fun actualFacadeMatchesFrozenPreWiringOutputs() {
        val inputs = JSON.parseArray(javaClass.getResource("/read-wire-container-parity/inputs.json")!!.readText())
        val actual = JSONObject()
        for (item in inputs) {
            val input = item as JSONObject
            for (scoped in listOf(false, true)) {
                actual["${input.getString("name")}:$scoped"] = snapshot(input.getString("raw"), scoped)
            }
        }
        val expected = JSON.parseObject(javaClass.getResource("/read-wire-container-parity/baseline.json")!!.readText())
        for (name in expected.keys) assertEquals(name, expected[name], actual[name])
    }

    @Test fun blankStringAttachsDecodesAllFloorsWhileStrictStillRejectsBrokenShapes() {
        val raw = """{"data":{"__ROWS":7,"__R__ROWS":3,"__R":{""" +
            """"0":{"tid":39215028,"fid":-7,"pid":0,"lou":0,"authorid":448229,"subject":"主楼","content":"main"},""" +
            """"1":{"tid":39215028,"fid":-7,"pid":856575823,"lou":1,"authorid":62609444,"content":"reply1","attachs":""},""" +
            """"2":{"tid":39215028,"fid":-7,"pid":856578232,"lou":2,"authorid":619204,"content":"reply2","attachs":"   ","alterinfo":"[E1762939235\t0\t0]"}""" +
            """}}}"""
        val renderer = ArticleRowRenderer { row, _ ->
            row.attachs?.let { ArticleConvertFactory.buildAttachmentData(it) }
        }
        val blacklist = ArticleBlacklist { false }
        for (scoped in listOf(false, true)) {
            val page = if (scoped) ArticleConvertFactory.getScopedArticleInfo(raw, renderer, blacklist)
                else ArticleConvertFactory.getArticleInfo(raw, renderer, blacklist)
            assertNotNull("scoped=$scoped", page)
            assertEquals(listOf(0, 1, 2), page!!.rowList!!.map { it.lou })
            assertTrue(page.rowList!!.all { it.attachs == null })
        }
        for (broken in listOf(
            """{"data":{"__ROWS":1,"__R__ROWS":1,"__R":{"0":{"content":"x","attachs":"bad"}}}}""",
            """{"data":{"__ROWS":1,"__R__ROWS":1,"__R":{"0":{"content":"x","attachs":[]}}}}""",
        )) {
            assertNull(ArticleConvertFactory.getArticleInfo(broken, renderer, blacklist))
            assertNull(ArticleConvertFactory.getScopedArticleInfo(broken, renderer, blacklist))
        }
        val missingSlot = """{"data":{"__ROWS":2,"__R__ROWS":2,"__R":{"0":{"content":"ok","attachs":""}}}}"""
        try {
            ArticleConvertFactory.getScopedArticleInfo(missingSlot, renderer, blacklist)
            fail("Expected strict mode to reject missing indexed row")
        } catch (e: ArticleFailure) {
            assertEquals(ArticleFailureKind.FORMAT, e.kind)
        }
    }
}
