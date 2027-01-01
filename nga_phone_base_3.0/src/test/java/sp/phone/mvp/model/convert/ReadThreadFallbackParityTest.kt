package sp.phone.mvp.model.convert

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONFactory
import com.alibaba.fastjson2.JSONObject
import com.alibaba.fastjson2.JSONReader
import com.alibaba.fastjson2.JSONWriter
import com.alibaba.fastjson2.util.Fnv
import sp.phone.http.bean.ThreadRowInfo
import gov.anzong.androidnga.common.util.NgaImageHost
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import sp.phone.mvp.model.thread.ArticleBlacklist
import sp.phone.mvp.model.thread.ArticleFailure
import sp.phone.mvp.model.thread.ArticleRowRenderer

/** Fixed snapshots came from the actual pre-wiring facade, not a duplicate mapper. */
class ReadThreadFallbackParityTest {
    @Before fun resetHost() { NgaImageHost.invalidate() }

    private fun snapshot(raw: String, scoped: Boolean): JSONObject {
        val output = JSONObject()
        val renders = JSONArray()
        val lookups = JSONArray()
        val renderer = ArticleRowRenderer { row, prefix ->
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

    @Test fun blacklistBeanNamesSurviveBothFacadeModes() {
        for (name in listOf("_IsInBlackList", "_isInBlackList", "isInBlackList")) {
            val row = JSONObject().apply { put("content", "body"); put(name, true) }
            val oldBean = row.toJavaObject(ThreadRowInfo::class.java, JSONReader.Feature.SupportSmartMatch)
            assertTrue(name, oldBean.isInBlackList)
            val data = JSON.parseObject("""{"__ROWS":1,"__R__ROWS":1,"__R":{}}""")
            data.getJSONObject("__R")["0"] = row
            val raw = JSONObject().apply { put("data", data) }.toJSONString()
            for (strict in listOf(false, true)) {
                val renderer = ArticleRowRenderer { _, _ -> }
                val blacklist = ArticleBlacklist { false }
                val result = if (strict) ArticleConvertFactory.getScopedArticleInfo(raw, renderer, blacklist)
                    else ArticleConvertFactory.getArticleInfo(raw, renderer, blacklist)
                assertNotNull("$name strict=$strict", result)
                assertEquals("$name strict=$strict", oldBean.isInBlackList, result!!.rowList!!.single().isInBlackList)
            }
        }
    }

    @Test fun coercibleCountsRetainBeanFallbacksAndSparseTraversalIsBounded() {
        for (count in listOf<Any>("1", 1L, 1)) {
            val data = JSON.parseObject("""{"__R":{"0":{"hotReplies":["fallback"],"isInBlackList":true}}}""")
            data["__R__ROWS"] = count
            for (strict in listOf(false, true)) {
                val fallback = ReadThreadBeanFallbacks.decode(data, strict).row("__R[0]")
                assertEquals(listOf("fallback"), fallback.hotReplies)
                assertTrue(fallback.isInBlackList)
            }
        }
        val sparse = JSON.parseObject("""{"__R__ROWS":2147483647,"__R":{"2147483646":{"hotReplies":["last"]},"01":{"hotReplies":["ignored"]}}}""")
        val fallbacks = ReadThreadBeanFallbacks.decode(sparse, true)
        assertEquals(listOf("last"), fallbacks.row("__R[2147483646]").hotReplies)
        assertNull(fallbacks.row("__R[1]").hotReplies)
    }

    @Test fun actualFacadeMatchesFrozenPreWiringOutputs() {
        val inputs = JSON.parseArray(javaClass.getResource("/read-wire-fallback-parity/inputs.json")!!.readText())
        val actual = JSONObject()
        for (item in inputs) {
            val input = item as JSONObject
            for (scoped in listOf(false, true)) {
                actual["${input.getString("name")}:$scoped"] = snapshot(input.getString("raw"), scoped)
            }
        }
        val expected = JSON.parseObject(javaClass.getResource("/read-wire-fallback-parity/baseline.json")!!.readText())
        val rawAttachmentArtifacts = setOf("attachment-size:false", "attachment-size:true", "attachment-subid:false", "attachment-subid:true")
        for (name in expected.keys) {
            if (name in rawAttachmentArtifacts) {
                // Matched separately against actual old production-rendering outcomes in ContainerParityTest.
                assertEquals("success", expected.getJSONObject(name).getString("outcome"))
                assertEquals("null", actual.getJSONObject(name).getString("outcome"))
                assertTrue(actual.getJSONObject(name).getJSONArray("renders").isEmpty())
            } else assertEquals(name, expected[name], actual[name])
        }
    }

    @Test fun normalRowsSkipEmptyFallbackStorageAndStillTraverseComments() {
        val data = JSON.parseObject(
            """{"__R__ROWS":2,"__R":{
                "0":{"pid":10,"tid":1,"fid":2,"lou":0,"author":"alice","authorid":7,"subject":"hello","content":"body","postdate":"2026-01-01","alterinfo":"","from_client":"8 iOS",
                    "comment":{
                        "0":{"pid":11,"content":"plain comment","author":"bob"},
                        "1":{"pid":12,"content":"hot comment","hotReplies":["101"]}
                    }},
                "1":{"pid":13,"content":"invalid parent","isInBlackList":{"bad":1},
                    "comment":{"0":{"pid":14,"hotReplies":["202"]}}}
            }}"""
        )
        for (strict in listOf(false, true)) {
            val fallbacks = ReadThreadBeanFallbacks.decode(data, strict)
            assertFalse("strict=$strict", fallbacks.hasRow("__R[0]"))
            assertFalse("strict=$strict", fallbacks.hasRow("__R[0].comment[0]"))
            assertNull("strict=$strict", fallbacks.row("__R[0]").hotReplies)
            assertFalse("strict=$strict", fallbacks.row("__R[0]").isInBlackList)
            assertTrue("strict=$strict", fallbacks.hasRow("__R[0].comment[1]"))
            assertEquals("strict=$strict", listOf("101"), fallbacks.row("__R[0].comment[1]").hotReplies)
            assertTrue("strict=$strict", "__R[1]" in fallbacks.invalidRows)
            assertFalse("strict=$strict", fallbacks.hasRow("__R[1]"))
            assertTrue("strict=$strict", fallbacks.hasRow("__R[1].comment[0]"))
            assertEquals("strict=$strict", listOf("202"), fallbacks.row("__R[1].comment[0]").hotReplies)
        }
    }

    @Test fun aliasConflictsAndSmartMatchVariantsPreserveBothModes() {
        val smartMatchData = JSON.parseObject(
            """{"__R__ROWS":1,"__R":{"0":{
                "pid":1,"HOT_REPLIES":["9"],"from-client-model":"iPhone",
                "IS-IN-BLACK-LIST":true,"__comments":[{"pid":2}]
            }}}"""
        )
        for (strict in listOf(false, true)) {
            val row = ReadThreadBeanFallbacks.decode(smartMatchData, strict).row("__R[0]")
            assertEquals("strict=$strict", listOf("9"), row.hotReplies)
            assertEquals("strict=$strict", "iPhone", row.fromClientModel)
            assertTrue("strict=$strict", row.isInBlackList)
            assertEquals("strict=$strict", 1, row.comments?.size)
        }

        val validConflicts = listOf(
            JSON.parseObject("""{"pid":1,"isInBlackList":false,"IsInBlackList":true}"""),
            JSON.parseObject("""{"pid":1,"isInBlackList":false,"_IsInBlackList":true}"""),
            JSON.parseObject("""{"pid":1,"formattedHtmlData":"first","mFormattedHtmlData":"second"}"""),
        )
        for (rowJson in validConflicts) {
            val data = JSONObject().apply {
                put("__R__ROWS", 1)
                put("__R", JSONObject().apply { put("0", rowJson) })
            }
            for (strict in listOf(false, true)) {
                val expected = legacyDecode(data, strict).first.getValue("__R[0]")
                val actual = ReadThreadBeanFallbacks.decode(data, strict)
                assertTrue("strict=$strict", actual.invalidRows.isEmpty())
                val decoded = actual.row("__R[0]")
                assertEquals("strict=$strict", expected.isInBlackList, decoded.isInBlackList)
                assertEquals("strict=$strict", expected.formattedHtmlData, decoded.formattedHtmlData)
            }
        }

        val invalidAliasRows = listOf(
            JSON.parseObject("""{"pid":1,"isInBlackList":{"bad":1},"IsInBlackList":true}"""),
            JSON.parseObject("""{"pid":1,"IsInBlackList":true,"isInBlackList":{"bad":1}}"""),
        )
        for (rowJson in invalidAliasRows) {
            val data = JSONObject().apply {
                put("__R__ROWS", 1)
                put("__R", JSONObject().apply { put("0", rowJson) })
            }
            for (strict in listOf(false, true)) {
                val actual = ReadThreadBeanFallbacks.decode(data, strict)
                assertEquals("strict=$strict $rowJson", setOf("__R[0]"), actual.invalidRows)
            }
        }
    }

    @Test fun typicalMultiFloorPayloadFastPathOutperformsBaseline() {
        val table = JSONObject()
        for (floor in 0 until 20) {
            val comments = JSONObject()
            for (c in 0 until 3) {
                comments[c.toString()] = JSONObject().apply {
                    put("pid", floor * 100 + c + 1)
                    put("tid", 1000)
                    put("fid", 7)
                    put("author", "commenter_$c")
                    put("authorid", 1000 + c)
                    put("content", "nested reply body $floor-$c")
                    put("postdate", "2026-01-01 12:00")
                    put("from_client", "8 iOS")
                }
            }
            table[floor.toString()] = JSONObject().apply {
                put("pid", floor * 100)
                put("tid", 1000)
                put("fid", 7)
                put("lou", floor)
                put("author", "user_$floor")
                put("authorid", 500 + floor)
                put("subject", "topic $floor")
                put("content", "post body content $floor")
                put("postdate", "2026-01-01 12:00")
                put("alterinfo", "")
                put("from_client", "8 iOS")
                put("score", floor)
                put("level", "member")
                put("vote", "0")
                put("signature", "sig")
                put("comment", comments)
            }
        }
        val payload = JSONObject().apply {
            put("__R__ROWS", 20)
            put("__R", table)
        }

        val baselineCheck = legacyDecode(payload, true)
        val optimizedCheck = ReadThreadBeanFallbacks.decode(payload, true)
        assertEquals(baselineCheck.second, optimizedCheck.invalidRows)
        assertFalse(optimizedCheck.hasRow("__R[0]"))

        repeat(40) {
            legacyDecode(payload, true)
            ReadThreadBeanFallbacks.decode(payload, true)
        }
        val iterations = 200
        val baselineStart = System.nanoTime()
        repeat(iterations) { legacyDecode(payload, true) }
        val baselineNs = System.nanoTime() - baselineStart

        val optimizedStart = System.nanoTime()
        repeat(iterations) { ReadThreadBeanFallbacks.decode(payload, true) }
        val optimizedNs = System.nanoTime() - optimizedStart

        assertTrue(
            "Expected optimized fast path (${optimizedNs / 1_000_000.0}ms) to beat baseline (${baselineNs / 1_000_000.0}ms)",
            optimizedNs < baselineNs,
        )
    }

    private fun legacyDecode(data: JSONObject, strict: Boolean): Pair<Map<String, ThreadRowInfo>, Set<String>> {
        val legacyFields = setOf(
            "comments", "hotReplies", "isInBlackList", "_IsInBlackList", "_isInBlackList",
            "formattedHtmlData", "mFormattedHtmlData", "imageUrls", "mImageUrlList", "presentation",
            "fromClientModel", "from_client_model",
        )
        val rows = linkedMapOf<String, ThreadRowInfo>()
        val invalid = linkedSetOf<String>()
        val reader = JSONFactory.getDefaultObjectReaderProvider().getObjectReader(ThreadRowInfo::class.java)
        fun visit(table: JSONObject, count: Int, parent: String) {
            val indices = table.keys.mapNotNull { key ->
                key.toIntOrNull()?.takeIf { it >= 0 && it < count && it.toString() == key }
            }.sorted()
            for (index in indices) {
                val source = table[index.toString()] as? JSONObject ?: continue
                val path = "$parent[$index]"
                val ordered = if (strict) JSONObject(HashMap(source)) else source
                val selected = JSONObject()
                try {
                    for (name in ordered.keys) {
                        val field = reader.getFieldReader(name)
                            ?: reader.getFieldReaderLCase(Fnv.hashCode64LCase(name))
                        if (field != null && field.fieldName in legacyFields) {
                            if (selected.containsKey(field.fieldName)) {
                                selected.toJavaObject(ThreadRowInfo::class.java, JSONReader.Feature.SupportSmartMatch)
                            }
                            selected[field.fieldName] = ordered[name]
                        }
                    }
                    rows[path] = selected.toJavaObject(ThreadRowInfo::class.java, JSONReader.Feature.SupportSmartMatch)
                } catch (_: RuntimeException) {
                    invalid.add(path)
                }
                val comments = source["comment"] as? JSONObject
                if (comments != null) visit(comments, comments.size, "$path.comment")
            }
        }
        val table = data["__R"] as? JSONObject
        val count = try { data.getInteger("__R__ROWS") } catch (_: RuntimeException) { null }
        if (table != null && count != null) visit(table, count, "__R")
        return rows to invalid
    }
}
