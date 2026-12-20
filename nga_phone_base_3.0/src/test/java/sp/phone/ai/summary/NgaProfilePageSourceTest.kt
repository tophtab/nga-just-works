package sp.phone.ai.summary

import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Timeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.ZoneId
import java.util.ArrayDeque

class NgaProfilePageSourceTest {

    @Test
    fun requestQueueEnforcesCooldownCancellationAndSingleActiveCall() {
        var now = 1_000L
        val scheduled = ArrayDeque<Pair<Long, Runnable>>()
        val queue = ProfileRequestQueue(
            { now },
            { action, delay ->
                val pair = (now + delay) to action
                scheduled.add(pair)
                SummaryController.Cancelable { scheduled.remove(pair) }
            },
        )
        val started = mutableListOf<String>()
        val tickets = mutableMapOf<String, ProfileRequestQueue.Ticket>()
        val t1 = queue.enqueue { t -> started += "1"; tickets["1"] = t }
        val t2 = queue.enqueue { t -> started += "2"; tickets["2"] = t }
        val t3 = queue.enqueue { t -> started += "3"; tickets["3"] = t }
        assertEquals(listOf("1"), started)

        // Canceled waiting item does not consume a slot.
        t2.cancel()
        now += 700L
        t1.complete()
        assertEquals(listOf("1"), started) // Still requires 500ms cooldown after completion.
        assertEquals(1_700L + ProfileRequestQueue.REQUEST_INTERVAL_MILLIS, scheduled.peek()!!.first)

        // Duplicate complete does not shorten or restart cooldown.
        t1.complete()
        now += ProfileRequestQueue.REQUEST_INTERVAL_MILLIS
        scheduled.remove().second.run()
        assertEquals(listOf("1", "3"), started)
        t3.complete()
    }

    @Test
    fun requestBuilderFreezesSessionAndRejectsUntrustedOrigins() {
        val req = NgaProfilePageSource.buildRequest(
            "https://bbs.nga.cn", "ngaPassportUid=1; ngaPassportCid=c", "CustomUA", "42", ProfileSummaryLoader.Kind.REPLIES,
        )
        assertEquals("https://bbs.nga.cn/thread.php?authorid=42&searchpost=1&page=1&lite=js&noprefix", req.url.toString())
        assertEquals("ngaPassportUid=1; ngaPassportCid=c", req.header("Cookie"))
        assertEquals("CustomUA", req.header("User-Agent"))

        for (bad in listOf("http://evil.example", "https://bbs.nga.cn.evil.com", "ftp://bbs.nga.cn", "")) {
            assertThrows(IllegalArgumentException::class.java) {
                NgaProfilePageSource.buildRequest(bad, "", "", "42", ProfileSummaryLoader.Kind.TOPICS)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            NgaProfilePageSource.buildRequest("https://bbs.nga.cn", "", "", "abc", ProfileSummaryLoader.Kind.TOPICS)
        }
    }

    @Test
    fun parsePageExtractsMatchingAuthorFiltersUnavailableAndCapsAtTwenty() {
        val replyJson = """
            window.script_muti_get_var_store={
              "data":{
                "__T__ROWS":2,
                "__T":{
                  "0":{"tid":101,"authorid":999,"subject":"主题A","parent":{"2":"水区"},"__P":{"pid":1,"authorid":42,"content":"[quote]引[/quote]本尊回复","postdate":1700000000}},
                  "1":{"tid":102,"authorid":999,"subject":"不可用","parent":{"2":"水区"},"__P":{"pid":2,"authorid":42,"content":"屏蔽","error":"denied"}}
                }
              }
            }
        """.trimIndent()
        val page = NgaProfilePageSource.parsePage(replyJson, "42", ProfileSummaryLoader.Kind.REPLIES)
        assertEquals(1, page.entries.size)
        assertTrue(page.entries[0].body.contains("本尊回复"))

        // Other author rows are rejected explicitly.
        val otherAuthor = """{"data":{"__T__ROWS":1,"__T":{"0":{"tid":103,"authorid":999,"subject":"他人","parent":{"2":"水区"},"__P":{"pid":3,"authorid":777,"content":"别人","postdate":1700000000}}}}}"""
        assertThrows(NgaProfilePageSource.PageException::class.java) {
            NgaProfilePageSource.parsePage(otherAuthor, "42", ProfileSummaryLoader.Kind.REPLIES)
        }

        // 25 valid topics capped at MAX_ITEMS_PER_PAGE (20).
        val rows = (0 until 25).joinToString(",") { i ->
            """"$i":{"tid":${i + 1},"authorid":42,"subject":"T$i","parent":{"2":"版块"},"postdate":1700000000}"""
        }
        val topicsPage = NgaProfilePageSource.parsePage("""{"data":{"__T__ROWS":25,"__T":{$rows}}}""", "42", ProfileSummaryLoader.Kind.TOPICS)
        assertEquals(ProfileSummaryInput.MAX_ITEMS_PER_PAGE, topicsPage.entries.size)

        // Malformed / challenge / whole-page error fail safely without leaking input.
        for (bad in listOf("", "<html>challenge secret-token</html>", """{"data":{"__MESSAGE":{"1":"访问受限"}}}""")) {
            val ex = assertThrows(NgaProfilePageSource.PageException::class.java) {
                NgaProfilePageSource.parsePage(bad, "42", ProfileSummaryLoader.Kind.TOPICS)
            }
            assertFalse((ex.message ?: "").contains("secret-token"))
        }
    }

    @Test
    fun loadFirstPageRejectsHttpFailuresRedirectsAndCancellation() {
        var now = 1_000L
        val queue = ProfileRequestQueue({ now }) { action, _ -> action.run(); SummaryController.Cancelable.NONE }
        val calls = mutableListOf<FakeCall>()
        val source = NgaProfilePageSource("https://bbs.nga.cn", "c=1", "UA", Call.Factory { req ->
            FakeCall(req).also { calls += it }
        }, queue)

        // HTTP 403 error stops cleanly without parsing body.
        var ok: ProfileSummaryLoader.Page? = null
        var err: String? = null
        source.loadFirstPage("42", ProfileSummaryLoader.Kind.TOPICS, object : ProfileSummaryLoader.PageCallback {
            override fun onSuccess(page: ProfileSummaryLoader.Page?) { ok = page }
            override fun onError(safeMessage: String?) { err = safeMessage }
        })
        val c1 = calls.last()
        c1.cb!!.onResponse(c1, response(c1.request(), 403, "forbidden-body"))
        assertNull(ok)
        assertTrue(!err.isNullOrEmpty() && !err!!.contains("forbidden-body"))

        // Cancellation cancels underlying call and suppresses late callback.
        now += 1_000L
        err = null
        val handle = source.loadFirstPage("42", ProfileSummaryLoader.Kind.REPLIES, object : ProfileSummaryLoader.PageCallback {
            override fun onSuccess(page: ProfileSummaryLoader.Page?) { ok = page }
            override fun onError(safeMessage: String?) { err = safeMessage }
        })
        val c2 = calls.last()
        handle.cancel()
        assertTrue(c2.canceled)
        c2.cb!!.onFailure(c2, IOException("canceled"))
        assertNull(ok)
        assertNull(err)
    }

    private fun response(req: Request, code: Int, body: String) = Response.Builder()
        .request(req).protocol(Protocol.HTTP_1_1).code(code).message("M")
        .body(body.toResponseBody("application/json; charset=UTF-8".toMediaType())).build()

    private class FakeCall(private val req: Request) : Call {
        var cb: Callback? = null
        var canceled = false
        override fun request() = req
        override fun execute(): Response = error("unused")
        override fun enqueue(responseCallback: Callback) { cb = responseCallback }
        override fun cancel() { canceled = true }
        override fun isExecuted() = cb != null
        override fun isCanceled() = canceled
        override fun timeout() = Timeout()
        override fun clone(): Call = error("unused")
    }
}
