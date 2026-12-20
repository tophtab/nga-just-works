package sp.phone.mvp.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.mvp.model.convert.ForumNotificationFactory
import sp.phone.mvp.model.convert.TopicConvertFactory
import sp.phone.mvp.model.entity.RecentReplyInfo
import java.nio.charset.StandardCharsets

class ModelDecodeTest {

    @Test
    fun topicConvertFactoryDecodesArchivedJdataNestedAliasesAndRejectsInvalid() {
        for (name in listOf("escaped_quote", "hex_spaced_field", "hex_unknown_first", "hex_unknown_last", "nested_hex", "valid_control")) {
            val raw = requireNotNull(javaClass.getResourceAsStream("/json-topic-jdata/$name.json")) { name }.use { String(it.readAllBytes(), StandardCharsets.UTF_8) }
            val bean = TopicConvertFactory.decodeTopicList(raw)!!
            assertEquals(Triple("synthetic", 1, 1), Triple(bean.data!!.__F!!.name, bean.data!!.__F!!.fid, bean.time))
            assertTrue(name, bean.data!!.__T!!.isEmpty())
        }

        val rich = TopicConvertFactory.decodeTopicList(
            "{\"encode\":\"GBK\",\"time\":1700000000,\"data\":{\"__CU\":{\"uid\":42,\"group_bit\":7,\"admincheck\":\"none\",\"rvrc\":15}," +
                "\"__F\":{\"fid\":-7,\"name\":\"合成版块\",\"sub_forums\":{\"1\":{\"0\":12,\"1\":\"子版\"}}},\"__ROWS\":83,\"__T__ROWS\":1," +
                "\"__T__ROWS_PAGE\":20,\"__R__ROWS_PAGE\":30,\"__T\":{\"0\":{\"tid\":120002,\"fid\":-7,\"authorid\":42,\"author\":\"甲\"," +
                "\"lastposter\":\"乙\",\"subject\":\"合成题\",\"titlefont\":\"b red\",\"topic_misc\":\"0,1\",\"postdate\":1700000000," +
                "\"replies\":83,\"type\":16,\"parent\":{\"2\":\"版面镜像\"},\"topic_misc_var\":{\"3\":7}," +
                "\"__P\":{\"pid\":50012,\"authorid\":43,\"content\":\"合成回复\",\"postdate\":1700000001}}}}}",
        )!!
        assertEquals(listOf("GBK", 7, "83", 1, 20, 30), listOf(rich.encode, rich.data!!.__CU!!.group_bit, rich.data!!.__ROWS, rich.data!!.__T__ROWS, rich.data!!.__T__ROWS_PAGE, rich.data!!.__R__ROWS_PAGE))
        assertTrue(rich.data!!.__F!!.sub_forums!!.contains("子版"))
        val row = rich.data!!.__T!!["0"]!!
        assertEquals(listOf("42", "乙", "b red", "0,1", 1700000000, 83, 16, 50012, "43", "合成回复"),
            listOf(row.authorid, row.lastposter, row.titlefont, row.topic_misc, row.postdate, row.replies, row.type, row.__P!!.pid, row.__P!!.authorid, row.__P!!.content))
        assertTrue(row.parent!!.contains("版面镜像"))

        assertNull(TopicConvertFactory.decodeTopicList("null"))
        assertNull(TopicConvertFactory.decodeTopicList("{\"error\":{\"0\":\"rejected\"}}")!!.data)
        assertNull(TopicConvertFactory.decodeTopicList("{}")!!.data)
        assertNull(TopicConvertFactory.decodeTopicList("{\"data\":{}}")!!.data!!.__T)
        assertEquals("synthetic", TopicConvertFactory.decodeTopicList(
            "{\"extension\":{\"@type\":\"not.a.LoadableClass\",\"\$ref\":\"$\"},\"data\":{\"__F\":{\"name\":\"synthetic\",\"fid\":1},\"__T\":{}},\"time\":1}",
        )!!.data!!.__F!!.name)
        for (bad in listOf("{", "{}{}", "{\"data\":{\"__T\":", "<html>bad</html>", "window.script_muti_get_var_store={}")) {
            assertThrows(bad, RuntimeException::class.java) { TopicConvertFactory.decodeTopicList(bad) }
        }
    }

    @Test
    fun notificationAndTopicPostDecodersHandleGoldenAndFailClosedCases() {
        val quoted = "window.script_muti_get_var_store={\"data\":{\"0\":{\"unread\":2,\"0\":[" +
            "{\"0\":1,\"1\":42,\"2\":\"合成甲\",\"5\":\"题一\",\"6\":120002,\"7\":50012,\"9\":1700000000}," +
            "{\"0\":2,\"1\":43,\"2\":\"合成乙\",\"5\":\"题二\",\"6\":120003,\"8\":50013,\"9\":1700000001}],\"1\":[{\"0\":3,\"2\":\"合成消息\"}]}}}"
        val unquoted = "{\"data\":{0:{\"unread\":2,0:[{0:1,1:42,2:\"合成甲\",5:\"题一\",6:120002,7:50012,9:1700000000}," +
            "{0:2,1:43,2:\"合成乙\",5:\"题二\",6:120003,8:50013,9:1700000001}],1:[{0:3,2:\"合成消息\"}]}}}"

        fun verify(raw: String, unread: Boolean) {
            val all = ForumNotificationFactory.buildNotificationList(raw)
            val first = all[0] as RecentReplyInfo
            assertEquals(listOf(3, "50012", "120002", "42", "1700000000", "题一", "合成甲", "50013", "合成消息"),
                listOf(all.size, first.pidStr, first.tidStr, first.userId, first.timeStamp, first.title, first.userName, (all[1] as RecentReplyInfo).pidStr, all[2].userName))
            assertTrue(all.all { it.isUnread == unread })
            assertEquals(listOf("50012", "50013"), ForumNotificationFactory.buildRecentReplyList(raw).map { it.pidStr })
        }
        verify(quoted, true)
        assertNotNull(ForumNotificationFactory.decodeNotificationData(unquoted))
        verify("window.script_muti_get_var_store=$unquoted", true)
        verify(unquoted.replace("\"unread\":2", "\"unread\":0"), false)
        assertTrue(ForumNotificationFactory.buildRecentReplyList("{\"data\":{\"0\":{\"unread\":0,\"0\":[]}}}").isEmpty())
        assertNull(ForumNotificationFactory.decodeNotificationData("{\"data\":{}}"))
        for (bad in listOf("{", "{}{}", "{\"error\":{\"0\":\"denied\"}}")) assertThrows(RuntimeException::class.java) { ForumNotificationFactory.decodeNotificationData(bad) }

        assertTrue(ForumNotificationFactory.buildOwnedNotificationList("{\"data\":{\"0\":{\"unread\":0,\"0\":[],\"1\":[]}}}").isEmpty())
        assertTrue(ForumNotificationFactory.buildOwnedNotificationList("{\"data\":{\"0\":{\"unread\":0}}}").isEmpty())
        val owned = ForumNotificationFactory.buildOwnedNotificationList("window.script_muti_get_var_store={data:{0:{unread:1,0:[{0:1,1:42,2:\"f\",5:\"t\",6:123,7:456,9:1700000000}]}}}")
        assertEquals(Triple(1, true, "456"), Triple(owned.size, owned[0].isUnread, (owned[0] as RecentReplyInfo).pidStr))
        for (raw in listOf(
            "{", "{}", "null", "<html>login</html>", "{\"data\":{}}", "{\"data\":{\"0\":{}}}",
            "{\"error\":{\"0\":\"login\"}}", "{\"data\":{\"0\":{\"unread\":0}},\"error\":{\"0\":\"expired\"}}",
            "{\"data\":{\"0\":{\"unread\":1,\"0\":[{\"0\":1,\"1\":42,\"2\":\"f\",\"5\":\"t\",\"6\":123,\"7\":456,\"9\":1700000000},{}]}}}",
            "{\"data\":{\"0\":{\"unread\":-1}}}", "{\"data\":{\"0\":{\"unread\":1.5}}}", "{\"data\":{\"0\":{\"unread\":\"bad\"}}}",
            "{\"data\":{\"0\":{\"unread\":1}}}", "{\"data\":{\"0\":{\"unread\":0,\"0\":{}}}}", "{\"data\":{\"0\":{\"unread\":0,\"1\":[null]}}}",
        )) assertThrows(raw, RuntimeException::class.java) { ForumNotificationFactory.buildOwnedNotificationList(raw) }

        // TopicPostModel
        val data = "{attachments:\"syn-a\",attachments_check:\"syn-check\",url:\"https://example.invalid/合成.png?x=1&y=2\"}"
        val ok = TopicPostModel.decodeUploadResponse("{data:$data}", false)
        assertEquals(listOf(false, "syn-a", "syn-check", "https://example.invalid/合成.png?x=1&y=2"), listOf(ok.compressRequired, ok.attachments, ok.attachmentsCheck, ok.url))
        for (p in listOf("{error_code:9}", "{error_code:\"9\",data:[]}", "{error_code:9,data:$data}")) {
            val r = TopicPostModel.decodeUploadResponse(p, false)
            assertTrue(r.compressRequired && r.attachments == null && r.attachmentsCheck == null && r.url == null)
        }
        assertThrows(RuntimeException::class.java) { TopicPostModel.decodeUploadResponse("{error_code:9}", true) }
        assertThrows(RuntimeException::class.java) { TopicPostModel.decodeUploadResponse("{error_code:8,error:\"x\"}", false) }
        for (p in listOf("{error_code:9,data:$data}", "{error_code:8,data:$data}")) {
            val r = TopicPostModel.decodeUploadResponse(p, true)
            assertFalse(r.compressRequired); assertEquals("syn-a", r.attachments)
        }
        assertNull(TopicPostModel.decodeUploadResponse("{data:{}}", false).attachments)
        val nums = TopicPostModel.decodeUploadResponse("{data:{attachments:12,attachments_check:34,url:56}}", false)
        assertEquals(listOf("12", "34", "56"), listOf(nums.attachments, nums.attachmentsCheck, nums.url))
        for (bad in listOf("{error:{\"0\":\"x\"}}", "{}", "null", "[]", "{", "{}{}", "{error_code:null,data:$data}", "{error_code:\"wrong\",data:$data}", "{data:[]}", "window.script_muti_get_var_store={data:$data}")) {
            assertThrows(bad, RuntimeException::class.java) { TopicPostModel.decodeUploadResponse(bad, false) }
        }

        assertEquals("fixture-auth", TopicPostModel.decodePreflight("{\"data\":{\"auth\":\"fixture-auth\",\"fid\":42}}"))
        assertNull(TopicPostModel.decodePreflight("{\"data\":{}}"))
        assertThrows(RuntimeException::class.java) { TopicPostModel.decodePreflight("{\"error\":{\"0\":\"denied\"}}") }
        assertThrows(RuntimeException::class.java) { TopicPostModel.decodePreflight("{") }
        assertEquals(listOf("first", null), TopicPostModel.decodeTopicCategories("{\"data\":{\"0\":{\"0\":{\"0\":\"first\"},\"1\":{},\"3\":{\"0\":\"skipped\"}}}}"))
        assertTrue(TopicPostModel.decodeTopicCategories("{\"data\":{\"0\":{}}}").isEmpty())
        assertThrows(RuntimeException::class.java) { TopicPostModel.decodeTopicCategories("{\"error\":{\"0\":\"denied\"}}") }
        assertThrows(RuntimeException::class.java) { TopicPostModel.decodeTopicCategories("{") }
    }
}
