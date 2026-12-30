package sp.phone.task

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class VoteAndOperationDecodeTest {

    @Test
    fun likeDeltaStatesAndOperationResponseDecoders() {
        assertEquals(1, LikeTask.decodeDelta("{\"data\":{\"0\":\"ok\",\"1\":1}}"))
        assertEquals(-2, LikeTask.decodeDelta("{\"data\":{\"0\":\"ok\",\"1\":\"-2\"}}"))
        for (bad in listOf("0", "3", "-3", "1.5", "true", "[]", "{}")) assertNull(LikeTask.decodeDelta("{\"data\":{\"0\":\"ok\",\"1\":$bad}}"))
        for (raw in listOf("{\"error\":[\"d\"],\"data\":{\"0\":\"ok\",\"1\":1}}", "{\"__error\":[\"d\"],\"data\":{\"0\":\"ok\",\"1\":1}}", "{\"data\":{\"0\":\"ok\"}}", "{\"data\":{\"0\":\"ok\",\"1\":\"x\"}}", "{")) {
            assertNull(LikeTask.decodeDelta(raw))
        }
        assertEquals(LikeTask.STATE_UP, LikeTask.stateAfter(LikeTask.SUPPORT, 1))
        assertEquals(LikeTask.STATE_NONE, LikeTask.stateAfter(LikeTask.SUPPORT, -1))
        assertEquals(LikeTask.STATE_DOWN, LikeTask.stateAfter(LikeTask.OPPOSE, -2))
        assertEquals(LikeTask.STATE_NONE, LikeTask.stateAfter(LikeTask.OPPOSE, 1))
        assertEquals(LikeTask.STATE_NONE, LikeTask.stateAfter(LikeTask.SUPPORT, 0))
        assertEquals(LikeTask.STATE_UP, LikeTask.expectedState(LikeTask.STATE_NONE, LikeTask.SUPPORT))
        assertEquals(LikeTask.STATE_NONE, LikeTask.expectedState(LikeTask.STATE_UP, LikeTask.SUPPORT))
        assertEquals(LikeTask.STATE_DOWN, LikeTask.expectedState(LikeTask.STATE_UP, LikeTask.OPPOSE))
        assertEquals(LikeTask.STATE_NONE, LikeTask.expectedState(LikeTask.STATE_DOWN, LikeTask.OPPOSE))
        assertEquals(LikeTask.STATE_UP, LikeTask.expectedState(LikeTask.STATE_DOWN, LikeTask.SUPPORT))

        assertEquals("12", LikeTask.decodeResult("{\"data\":{\"0\":12},\"error\":{\"0\":\"denied\"}}"))
        assertNull(LikeTask.decodeResult("{\"data\":{}}"))
        assertThrows(RuntimeException::class.java) { LikeTask.decodeResult("{\"error\":{\"0\":\"denied\"}}") }
        assertThrows(RuntimeException::class.java) { LikeTask.decodeResult("{") }

        assertEquals("done", ReportTask.parseResult("{\"data\":{\"0\":\"done\"}}"))
        assertEquals("wait", assertThrows(IllegalStateException::class.java) { ReportTask.parseResult("{\"data\":{\"0\":\"done\"},\"error\":{\"0\":\"wait\"}}") }.message)
        assertEquals("举报失败", assertThrows(IllegalStateException::class.java) { ReportTask.parseResult("{}") }.message)
        assertThrows(RuntimeException::class.java) { ReportTask.parseResult("{") }
        runBlocking {
            assertEquals("done", ReportTask({ _, _ -> "{\"data\":{\"0\":\"done\"}}" }, Dispatchers.Unconfined).pos(emptyMap(), emptyMap()).getOrThrow())
            assertEquals("wait", ReportTask({ _, _ -> "{\"error\":{\"0\":\"wait\"}}" }, Dispatchers.Unconfined).pos(emptyMap(), emptyMap()).exceptionOrNull()?.message)
        }

        assertEquals(42 to "Board", SearchBoardTask.decodeBoard("{\"data\":{\"0\":{\"fid\":\"42\",\"name\":\"Board\"}}}")!!.let { it.fid to it.title })
        assertNull(SearchBoardTask.decodeBoard("{\"data\":{\"0\":{\"fid\":42}}}")!!.title)
        assertNull(SearchBoardTask.decodeBoard("{\"data\":{}}"))
        assertNull(SearchBoardTask.decodeBoard("{\"data\":[]}"))
        assertEquals(-17, SearchBoardTask.decodeBoard("{\"data\":[{\"fid\":-17}]}")!!.fid)
        for (bad in listOf("{", "{}", "{\"data\":null}", "{\"data\":{\"0\":{}}}", "{\"data\":{\"0\":{\"fid\":0}}}", "{\"error\":{\"0\":\"d\"}}", "{\"data\":{},\"error\":{\"0\":\"d\"}}")) {
            assertThrows(RuntimeException::class.java) { SearchBoardTask.decodeBoard(bad) }
        }

        fun comment(msg: String, code: Int) = PostCommentTask.Response.decode(
            "<script>window.script_muti_get_var_store={\"data\":{\"__MESSAGE\":{\"1\":\"$msg\",\"3\":$code}}}</script>",
        )
        assertEquals("贴条成功" to true, comment(" 发贴完毕 ", 200).let { it.message to it.success })
        assertEquals("denied" to false, comment("denied", 403).let { it.message to it.success })
        assertFalse(comment("发贴完毕", 403).success || comment("other", 200).success)
        assertEquals("大概没权限,二哥滚粗", comment("", 200).message)
        assertEquals("未知错误", PostCommentTask.Response.decode("{}").message)
        assertEquals("未知错误", PostCommentTask.Response.decode("window.script_muti_get_var_store={</script>").message)
    }
}
