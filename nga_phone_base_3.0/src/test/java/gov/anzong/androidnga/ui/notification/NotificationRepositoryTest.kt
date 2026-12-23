package gov.anzong.androidnga.ui.notification

import com.justwen.androidnga.base.network.ApiError
import com.justwen.androidnga.base.network.ApiResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class NotificationRepositoryTest {

    @Test
    fun fetchRecentReplies_parsesScriptWrapperAndSurfacesServerErrors() = runBlocking {
        var requestedUrl: String? = null
        val payload = """window.script_muti_get_var_store={"data":{"0":{"0":[
            {"0":1,"1":10001,"2":"Alice","5":"First topic","6":20001,"7":30001,"9":1700000000},
            {"0":2,"1":10002,"2":"Bob","5":"Second topic","6":20002,"8":30002,"9":1700000060}
        ],"unread":1}}}"""

        val repo = RecentNotificationRepository(
            hostProvider = { "https://bbs.nga.cn/" },
            getString = { url -> requestedUrl = url; payload },
            postUrl = { error("unexpected post") },
        )

        val result = repo.fetchRecentReplies() as ApiResult.Success
        assertEquals("https://bbs.nga.cn/nuke.php?__lib=noti&__output=8&__act=get_all", requestedUrl)
        assertEquals(listOf("30001", "30002"), result.data.map { it.pidStr })
        assertTrue(result.data.all { it.isUnread })

        val errorRepo = RecentNotificationRepository(
            hostProvider = { "https://bbs.nga.cn/" },
            getString = { """window.script_muti_get_var_store={"error":{"0":"请先登录"}}""" },
            postUrl = { "" },
        )
        val business = (errorRepo.fetchRecentReplies() as ApiResult.Failure).error
        assertTrue(business is ApiError.Business)
        assertEquals("请先登录", (business as ApiError.Business).message)
    }

    @Test
    fun fetchAndClear_handleIoFailureAndDeleteEndpoint() = runBlocking {
        val ioRepo = RecentNotificationRepository(
            hostProvider = { "https://bbs.nga.cn/" },
            getString = { throw IOException("offline") },
            postUrl = { "" },
        )
        assertTrue((ioRepo.fetchRecentReplies() as ApiResult.Failure).error is ApiError.NetworkUnavailable)

        var postedUrl: String? = null
        val okRepo = RecentNotificationRepository(
            hostProvider = { "https://nga.178.com/" },
            getString = { error("unexpected get") },
            postUrl = { url -> postedUrl = url; """{"data":{"0":"ok"}}""" },
        )
        assertTrue(okRepo.clearAllNotifications() is ApiResult.Success)
        assertEquals("https://nga.178.com/nuke.php?__lib=noti&raw=3&__act=del", postedUrl)
    }
}
