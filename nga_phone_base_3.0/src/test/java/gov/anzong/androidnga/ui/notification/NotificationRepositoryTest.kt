package gov.anzong.androidnga.ui.notification

import com.justwen.androidnga.base.network.ApiError
import com.justwen.androidnga.base.network.ApiResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class NotificationRepositoryTest {

    @Test
    fun fetchRecentReplies_parsesLegacyScriptWrapperPayload() = runBlocking {
        var requestedUrl: String? = null
        val payload = """window.script_muti_get_var_store={"data":{"0":{"0":[
            {"0":1,"1":10001,"2":"Alice","5":"First topic","6":20001,"7":30001,"9":1700000000},
            {"0":2,"1":10002,"2":"Bob","5":"Second topic","6":20002,"8":30002,"9":1700000060}
        ],"unread":1}}}"""

        val repo = RecentNotificationRepository(
            hostProvider = { "https://bbs.nga.cn/" },
            getString = { url ->
                requestedUrl = url
                payload
            },
            postUrl = { error("unexpected post") },
        )

        val result = repo.fetchRecentReplies()

        assertEquals("https://bbs.nga.cn/nuke.php?__lib=noti&__output=8&__act=get_all", requestedUrl)
        assertTrue(result is ApiResult.Success)
        val replies = (result as ApiResult.Success).data
        assertEquals(2, replies.size)
        assertEquals("Alice", replies[0].userName)
        assertEquals("First topic", replies[0].title)
        assertEquals("20001", replies[0].tidStr)
        assertEquals("30001", replies[0].pidStr)
        assertEquals("10001", replies[0].userId)
        assertTrue(replies[0].isUnread)
        assertEquals("30002", replies[1].pidStr)
        assertTrue(replies[1].isUnread)
    }

    @Test
    fun fetchRecentReplies_classifiesIoFailure() = runBlocking {
        val repo = RecentNotificationRepository(
            hostProvider = { "https://bbs.nga.cn/" },
            getString = { throw IOException("offline") },
            postUrl = { "" },
        )

        val result = repo.fetchRecentReplies()

        assertTrue(result is ApiResult.Failure)
        assertTrue((result as ApiResult.Failure).error is ApiError.NetworkUnavailable)
    }

    @Test
    fun clearAllNotifications_postsToDeleteEndpoint() = runBlocking {
        var postedUrl: String? = null
        val repo = RecentNotificationRepository(
            hostProvider = { "https://nga.178.com/" },
            getString = { error("unexpected get") },
            postUrl = { url ->
                postedUrl = url
                """{"data":{"0":"ok"}}"""
            },
        )

        val result = repo.clearAllNotifications()

        assertEquals("https://nga.178.com/nuke.php?__lib=noti&raw=3&__act=del", postedUrl)
        assertTrue(result is ApiResult.Success)
        assertFalse(result is ApiResult.Failure)
    }
}
