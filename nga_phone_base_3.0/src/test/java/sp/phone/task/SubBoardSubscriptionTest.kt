package sp.phone.task

import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.mvp.model.entity.SubBoard
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

class SubBoardSubscriptionTest {

    private companion object {
        const val SUCCESS_BODY = "/*\$js\$*/{\"data\":{\"0\":\"操作成功\"}}/*\$js\$*/"
    }

    private fun board(type: Int = 1, fid: Int = 0, stid: Int = 0, tid: String? = null, parent: String? = "7", checked: Boolean = true) =
        SubBoard().apply { this.type = type; this.fid = fid; this.stid = stid; tidStr = tid; parentFidStr = parent; isChecked = checked; name = "row-$fid" }

    @Test
    fun actionAndStateEnforceMappingSingleFlightRowIdentityAndClear() {
        for ((type, target, expected) in listOf(
            Triple(0, true, "add"), Triple(0, false, "del"),
            Triple(1, true, "del"), Triple(1, false, "add"),
            Triple(2, true, "add"), Triple(2, false, "del"),
        )) assertEquals(expected, SubBoardSubscriptionAction.forTarget(type, target))

        val state = SubBoardSubscriptionState()
        val a = board(fid = 1, checked = true)
        val b = board(fid = 1, checked = true)
        assertTrue(state.isCurrent() && !state.hasPending())

        val c1 = state.begin(a)!!
        assertFalse(c1.isTargetChecked() || state.checkedFor(a) || state.isPending(b))
        assertTrue(state.isPending(a) && a.isChecked && state.begin(a) == null)

        val c2 = state.begin(b)!!
        assertFalse(state.complete(b, c1, true))
        assertTrue(state.complete(b, c2, false) && b.isChecked && state.hasPending())
        assertTrue(state.complete(a, c1, true) && !state.complete(a, c1, true) && !a.isChecked && !state.hasPending())

        val c3 = state.begin(a)!!
        assertFalse(state.complete(a, c1, false))
        assertTrue(state.complete(a, c3, true) && a.isChecked)

        val abandoned = state.begin(a)!!
        state.clear()
        assertFalse(state.hasPending() || state.complete(a, abandoned, true))
        assertTrue(a.isChecked)
    }

    @Test
    fun snapshotAndClientValidateOriginsAuthUaCharsetsLimitsAndLifecycle() {
        val snap = SubBoardSubscriptionClient.Snapshot("https://bbs.nga.cn/", true, "17", "fixture-cid", "fixture-UA")
        val req = snap.request(1, "8", "777", "add")
        assertEquals("https", req.url.scheme); assertEquals("bbs.nga.cn", req.url.host)
        assertEquals("__lib=user_option&__act=set&raw=3&type=1&__output=8&fid=8&add=777", req.url.encodedQuery)
        assertEquals("POST", req.method)
        assertEquals(0L, Buffer().also { req.body!!.writeTo(it) }.size)
        assertTrue(req.body!!.isOneShot() && req.body!!.contentType() == null)
        assertEquals("ngaPassportUid=17; ngaPassportCid=fixture-cid", req.header("Cookie"))
        assertEquals("fixture-UA", req.header("User-Agent"))
        assertEquals("Nga_Official", req.header("X-User-Agent"))
        assertEquals("SubBoardSubscriptionSnapshot(redacted)", snap.toString())

        for (host in listOf("bbs.nga.cn", "bbs.ngacn.cc", "nga.178.com", "nga.donews.com", "ngabbs.com")) {
            val r = SubBoardSubscriptionClient.Snapshot("https://$host:443/", false, null, null, "ua").request(0, "8", "123", "del")
            assertEquals(host, r.url.host); assertEquals("", r.header("Cookie"))
        }
        for (bad in listOf(
            "http://bbs.nga.cn", "https://bbs.nga.cn.evil.invalid", "https://evil.invalid", "https://img.nga.cn",
            "https://127.0.0.1", "https://bbs.nga.cn:444", "https://user@bbs.nga.cn", "https://bbs.nga.cn/read.php",
            "https://bbs.nga.cn?x=1", "https://bbs.nga.cn#f", "https://bbs%2enga.cn", " https://bbs.nga.cn", "https://bbs.nga.cn\\x",
        )) assertEquals(SubBoardSubscriptionClient.Kind.PROTOCOL, assertThrows(SubBoardSubscriptionClient.Failure::class.java) {
            SubBoardSubscriptionClient.Snapshot(bad, false, null, null, "ua")
        }.kind)

        for (uid in listOf("0", "-1", "01", "2147483648", "17; x=1", "")) {
            assertEquals(SubBoardSubscriptionClient.Kind.AUTH, assertThrows(SubBoardSubscriptionClient.Failure::class.java) {
                SubBoardSubscriptionClient.Snapshot("https://bbs.nga.cn", true, uid, "cid", "ua")
            }.kind)
        }
        for (cid in listOf("", "c\r\nx: 1", "c; x=1", "c,o", "c\"", "c\\", "c v", "x".repeat(4097))) {
            val err = assertThrows(SubBoardSubscriptionClient.Failure::class.java) {
                SubBoardSubscriptionClient.Snapshot("https://bbs.nga.cn", true, "17", cid, "ua")
            }
            assertEquals(SubBoardSubscriptionClient.Kind.AUTH, err.kind); assertNull(err.cause)
        }
        for (ua in listOf("", "ua\r\nCookie: x", "x".repeat(2049))) {
            assertThrows(SubBoardSubscriptionClient.Failure::class.java) {
                SubBoardSubscriptionClient.Snapshot("https://bbs.nga.cn", false, null, null, ua)
            }
        }
        val c = SubBoardSubscriptionClient.newClient()
        assertFalse(c.retryOnConnectionFailure || c.followRedirects || c.followSslRedirects)
        assertTrue(c.interceptors.isEmpty() && c.networkInterceptors.isEmpty())
        assertSame(CookieJar.NO_COOKIES, c.cookieJar)
        assertSame(Authenticator.NONE, c.authenticator); assertSame(Authenticator.NONE, c.proxyAuthenticator)

        // Valid & invalid Content-Type / charsets / sizes / IO / HTTP statuses / cancellation
        for ((ct, cs) in listOf(
            null to "GBK", "application/json" to "GBK", "text/plain; charset=GBK" to "GBK",
            "text/javascript; charset=\"gbk\"" to "GBK", "application/json; charset=UTF-8" to "UTF-8",
            "application/json; charset=GB2312" to "GB2312", "application/json; charset=GB18030" to "GB18030",
        )) synthResp(200, ct, SUCCESS_BODY.toByteArray(Charset.forName(cs)).toResponseBody(null)).use {
            assertEquals(SUCCESS_BODY, SubBoardSubscriptionClient.decode(it))
        }
        for (ct in listOf(
            "image/png", "application/octet-stream", "application/json; charset=UTF-16",
            "application/json; charset=GBK; charset=GBK", "application/json; charset=GBK; charset=UTF-8",
            "application/json; charset", "application/json; charset=", "application/json; charset=\"GBK",
            "application/json; charset = GBK extra", "application/json; charsetfoo=GBK", "application/json;",
        )) ClientFixture().apply { deliver(200, ct, SUCCESS_BODY.toByteArray(Charset.forName("GBK")).toResponseBody(null)); assertUnknown() }

        ClientFixture().apply {
            val dup = synthResp(200, "application/json; charset=GBK", SUCCESS_BODY.toByteArray(Charset.forName("GBK")).toResponseBody(null))
                .newBuilder().addHeader("Content-Type", "application/json; charset=UTF-8").build()
            call.callback!!.onResponse(call, dup); assertUnknown()
        }
        for (ct in listOf("application/json; charset=UTF-8", "application/json; charset=GBK")) {
            ClientFixture().apply { deliver(200, ct, byteArrayOf(0x81.toByte()).toResponseBody(null)); assertUnknown() }
        }
        for (len in listOf(SubBoardSubscriptionClient.MAX_BODY_BYTES + 1L, 0L, 50L)) {
            val b = TrackingBody(Buffer(), len)
            ClientFixture().apply { deliver(200, "application/json", b); assertUnknown() }
            assertTrue(b.closed)
        }
        val big = TrackingBody(Buffer().write(ByteArray(SubBoardSubscriptionClient.MAX_BODY_BYTES + 1)), -1)
        ClientFixture().apply { deliver(200, "application/json", big); assertUnknown() }
        assertTrue(big.closed)

        val ioBody = TrackingBody(object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long = throw IOException("private-secret")
            override fun timeout() = Timeout(); override fun close() {}
        }, -1)
        val ioFix = ClientFixture().apply { deliver(200, "application/json", ioBody); assertUnknown() }
        assertTrue(ioBody.closed && ioFix.errors.single().cause == null && !ioFix.errors.single().toString().contains("private-secret"))

        for ((code, kind) in listOf(401 to SubBoardSubscriptionClient.Kind.AUTH, 403 to SubBoardSubscriptionClient.Kind.ACCESS, 429 to SubBoardSubscriptionClient.Kind.RATE_LIMIT)) {
            val f = ClientFixture()
            f.deliver(code, "text/html", "no".toByteArray(StandardCharsets.UTF_8).toResponseBody(null))
            assertEquals(kind, f.errors.single().kind); assertEquals(1, f.acquisitions)
        }
        for (st in listOf(301, 302, 307, 308, 408, 500, 503)) {
            ClientFixture().apply { deliver(st, "text/html", "x".toByteArray().toResponseBody(null)); assertUnknown() }
        }
        ClientFixture().apply { call.callback!!.onFailure(call, SocketTimeoutException("timeout")); assertUnknown() }

        val errs = mutableListOf<SubBoardSubscriptionClient.Failure>()
        SubBoardSubscriptionClient { throw IllegalStateException("private-url") }.post(sampleReq()).enqueue(object : SubBoardSubscriptionClient.Listener {
            override fun onSuccess(text: String) = error("unexpected")
            override fun onError(failure: SubBoardSubscriptionClient.Failure) { errs += failure }
        })
        assertEquals(SubBoardSubscriptionClient.Kind.PROTOCOL, errs.single().kind)
        assertTrue(errs.single().cause == null && !errs.single().toString().contains("private-url"))

        val canceled = ClientFixture()
        canceled.handle.cancel()
        val late = TrackingBody(Buffer().writeUtf8("late"), -1)
        canceled.deliver(200, "application/json; charset=UTF-8", late)
        assertTrue(canceled.call.cancelled && canceled.values.isEmpty() && canceled.errors.isEmpty() && late.closed)
    }

    @Test
    fun orderResolverAndStoreEnforceKeysProjectionDragScopeAndObservers() {
        val base = board(1, 10, 20, "tid:12", "p:7", true)
        val key = SubBoardOrderResolver.key(base)!!
        for (diff in listOf(
            board(2, 10, 20, "tid:12", "p:7"), board(1, 11, 20, "tid:12", "p:7"),
            board(1, 10, 21, "tid:12", "p:7"), board(1, 10, 20, "tid:13", "p:7"),
            board(1, 10, 20, "tid:12", "p:8"),
        )) assertNotEquals(key, SubBoardOrderResolver.key(diff))
        assertNotEquals(SubBoardOrderResolver.key(board(1, 10, 20, null, "7")), SubBoardOrderResolver.key(board(1, 10, 20, "", "7")))
        assertNotEquals(SubBoardOrderResolver.key(board(1, 10, 20, "a:b", "c")), SubBoardOrderResolver.key(board(1, 10, 20, "a", "b:c")))
        base.isChecked = false; base.name = "changed"
        assertEquals(key, SubBoardOrderResolver.key(base))

        val a = board(fid = 1); val b = board(fid = 2); val added = board(fid = 3)
        val freshA = board(fid = 1, checked = false).apply { name = "fresh" }
        val proj = SubBoardOrderResolver.project(listOf(freshA, null, b, board(fid = 1), added),
            listOf(SubBoardOrderResolver.key(b), "stale", null, SubBoardOrderResolver.key(b), SubBoardOrderResolver.key(a)))
        assertSameOrder(listOf(b, freshA, added), proj)
        assertTrue(SubBoardOrderResolver.project(null, listOf("x")).isEmpty())

        val list = mutableListOf(a, b, added)
        assertFalse(SubBoardOrderResolver.move(list, 0, 0) || SubBoardOrderResolver.move(list, -1, 0) || SubBoardOrderResolver.move(list, 0, 3))
        val drag = SubBoardOrderResolver.Drag(list)
        assertTrue(drag.move(list, 0, 2) && drag.changed(list) && drag.move(list, 2, 0) && !drag.changed(list))
        assertTrue(drag.move(list, 0, 2) && drag.cancel(list) && !drag.cancel(list))
        assertSameOrder(listOf(a, b, added), list)
        val replaced = SubBoardOrderResolver.Drag(list)
        list[0] = board(fid = 99)
        assertFalse(replaced.isCurrent(list) || replaced.cancel(list))
        val done = SubBoardOrderResolver.Drag(list)
        assertTrue(done.move(list, 2, 0)); done.finish()
        assertFalse(done.isCurrent(list) || done.move(list, 0, 1))

        // OrderStore
        val backing = mutableMapOf<String, List<String>>()
        var writes = 0; var failRead = false; var failWrite = false
        var activeUid = "11"; var activeToken = "epoch-1"
        val store = SubBoardOrderStore(object : SubBoardOrderStore.Persistence {
            override fun read(scopeKey: String) = if (failRead) throw IllegalArgumentException("corrupt") else backing[scopeKey]
            override fun write(scopeKey: String, order: List<String>) { if (failWrite) error("reject"); writes++; backing[scopeKey] = ArrayList(order) }
        }) { u, t -> u == activeUid && t == activeToken }

        val root = SubBoardOrderStore.Scope("11", 7, 0)
        assertTrue(root.isValid() && !SubBoardOrderStore.Scope("", 7, 0).isValid() && !SubBoardOrderStore.Scope("11", 0, 0).isValid())
        var brokenCalls = 0; var healthyCalls = 0; var otherCalls = 0
        val healthy = SubBoardOrderStore.Observer { healthyCalls++ }
        store.observe(root, "epoch-1") { brokenCalls++; error("retired") }
        store.observe(root, "epoch-1", healthy)
        store.observe(SubBoardOrderStore.Scope("11", 8, 0), "epoch-1") { otherCalls++ }

        assertFalse(store.save(root, null, root, listOf(b, a)) || store.save(root, "epoch-1", SubBoardOrderStore.Scope("11", 8, 0), listOf(b, a)))
        assertTrue(store.save(root, "epoch-1", root, listOf(b, a)))
        assertEquals(Triple(1, 1, 0), Triple(brokenCalls, healthyCalls, otherCalls))
        assertSameOrder(listOf(b, a), store.project(root, listOf(a, b)))
        assertSameOrder(listOf(a, b), store.project(SubBoardOrderStore.Scope("12", 7, 0), listOf(a, b)))
        store.load(root).clear(); assertEquals(2, store.load(root).size)

        assertTrue(store.save(root, "epoch-1", root, listOf(b, a)))
        assertEquals(1 to 2, brokenCalls to healthyCalls)
        store.unobserve(healthy)
        activeUid = "12"; assertFalse(store.save(root, "epoch-1", root, listOf(a, b)))
        activeUid = "11"; activeToken = "epoch-2"
        assertFalse(store.save(root, "epoch-1", root, listOf(a, b)))
        assertTrue(store.save(root, "epoch-2", root, listOf(a, b)))
        assertEquals(2, healthyCalls)

        failRead = true; assertSameOrder(listOf(a, b), store.project(root, listOf(a, b)))
        failRead = false; failWrite = true; assertFalse(store.save(root, "epoch-2", root, listOf(b, a)))
    }

    private fun <T> assertSameOrder(expected: List<T>, actual: List<T>) {
        assertEquals(expected.size, actual.size)
        expected.indices.forEach { i -> assertSame(expected[i], actual[i]) }
    }

    private fun sampleReq(): Request = SubBoardSubscriptionClient.Snapshot("https://bbs.nga.cn", false, null, null, "ua").request(0, "8", "123", "del")
    private fun synthResp(code: Int, contentType: String?, body: ResponseBody): Response =
        Response.Builder().request(sampleReq()).protocol(Protocol.HTTP_1_1).code(code).message("ok").body(body)
            .apply { if (contentType != null) header("Content-Type", contentType) }.build()

    private inner class ClientFixture {
        var acquisitions = 0
        val call = LocalCall(sampleReq())
        val values = mutableListOf<String>()
        val errors = mutableListOf<SubBoardSubscriptionClient.Failure>()
        val handle = SubBoardSubscriptionClient { acquisitions++; call }.post(sampleReq()).enqueue(object : SubBoardSubscriptionClient.Listener {
            override fun onSuccess(text: String) { values += text }
            override fun onError(failure: SubBoardSubscriptionClient.Failure) { errors += failure }
        })
        fun deliver(code: Int, contentType: String?, body: ResponseBody) = call.callback!!.onResponse(call, synthResp(code, contentType, body))
        fun assertUnknown() {
            assertTrue(values.isEmpty() && acquisitions == 1)
            assertEquals(SubBoardSubscriptionClient.Kind.UNKNOWN, errors.single().kind)
            assertTrue(errors.single().message!!.let { "结果未知" in it && "不要立即重试" in it })
        }
    }

    private class LocalCall(private val req: Request) : Call {
        var callback: Callback? = null; var cancelled = false
        override fun request() = req
        override fun execute(): Response = error("no socket")
        override fun enqueue(responseCallback: Callback) { callback = responseCallback }
        override fun cancel() { cancelled = true }
        override fun isExecuted() = callback != null
        override fun isCanceled() = cancelled
        override fun timeout() = Timeout()
        override fun clone(): Call = error("no clone")
    }

    private class TrackingBody(source: Source, private val declared: Long) : ResponseBody() {
        private val buffered = source.buffer(); var closed = false
        override fun contentType(): MediaType? = null
        override fun contentLength() = declared
        override fun source(): BufferedSource = buffered
        override fun close() { closed = true; super.close() }
    }
}
