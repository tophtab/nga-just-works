package gov.anzong.androidnga.activity

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import sp.phone.task.AvatarAttachmentUpload
import sp.phone.task.AvatarFileUploadTask
import sp.phone.util.FunctionUtils
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.CookieHandler
import java.net.CookieManager
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

class AvatarWorkflowTest {

    private class FakeConn(
        url: URL,
        var payload: String = "{\"data\":{\"0\":\"操作成功 你可能需要重新登录以显示新的头像\"}}",
        private val charset: Charset = Charset.forName("GBK"),
        var statusCode: Int = 200,
    ) : HttpURLConnection(url) {
        val written = ByteArrayOutputStream(); var outputCalls = 0; var disconnects = 0
        override fun connect() { connected = true }
        override fun disconnect() { disconnects++ }
        override fun usingProxy() = false
        override fun getOutputStream(): OutputStream { outputCalls++; return written }
        override fun getResponseCode() = statusCode
        override fun getInputStream(): InputStream = ByteArrayInputStream(payload.toByteArray(charset))
        fun fixedSize() = if (fixedContentLengthLong >= 0) fixedContentLengthLong else fixedContentLength.toLong()
    }

    @Test
    fun attachmentUploadPostClientAndSetTaskEnforceIsolationAndLeases() {
        val pre = "window.script_muti_get_var_store={\"data\":{\"auth\":\"fixture-allow\"}};"
        val ok = "{data:{url:\"mon_202612/ab/picture.png\",attachments:\"f\",attachments_check:\"c\"}}"
        val png = byteArrayOf(3, 7, 8, 19, 42)
        val calls = mutableListOf<FakeConn>()
        val upload = AvatarAttachmentUpload("https://bbs.nga.cn/", "syn-owner", "ua", { true }) { u ->
            FakeConn(u, if (calls.isEmpty()) pre else ok, StandardCharsets.UTF_8).also { calls += it }
        }
        assertEquals("https://img.nga.cn/attachments/mon_202612/ab/picture.png", upload.send(png))
        val (forum, image) = calls[0] to calls[1]
        assertEquals(listOf("bbs.nga.cn", "/post.php", "syn-owner", 0), listOf(forum.url.host, forum.url.path, forum.getRequestProperty("Cookie"), forum.written.size()))
        assertEquals(listOf("https", "img8.nga.cn", "/attach.php", null), listOf(image.url.protocol, image.url.host, image.url.path, image.getRequestProperty("Cookie")))
        val imgBody = String(image.written.toByteArray(), StandardCharsets.ISO_8859_1)
        assertTrue("name=\"auth\"\r\n\r\nfixture-allow\r\n" in imgBody && "syn-owner" !in imgBody && String(png, StandardCharsets.ISO_8859_1) in imgBody)
        calls.forEach { assertTrue(it.requestMethod == "POST" && it.disconnects >= 1 && !it.instanceFollowRedirects && it.readTimeout > 0) }

        for (badPre in listOf("{}", "<html>", "{error:{},data:{auth:'unused'}}", "{data:{auth:'bad\\r\\nvalue'}}")) {
            val c = mutableListOf<FakeConn>()
            assertNull(AvatarAttachmentUpload("https://bbs.nga.cn/", "syn", "ua", { true }) { FakeConn(it, badPre, StandardCharsets.UTF_8).also { fc -> c += fc } }.send(png))
            assertTrue(c.size == 1 && c[0].disconnects >= 1)
        }
        var allowed = true; val revCalls = mutableListOf<FakeConn>()
        val rev = AvatarAttachmentUpload("https://bbs.nga.cn/", "syn", "ua", { allowed }) { allowed = false; FakeConn(it, pre, StandardCharsets.UTF_8).also { fc -> revCalls += fc } }
        assertNull(rev.send(png)); assertEquals(1, revCalls.size); rev.cancel(); assertNull(rev.send(png))
        for (badHost in listOf("http://bbs.nga.cn/", "https://bbs.nga.cn.attacker.invalid/", "https://user@bbs.nga.cn/", "https://bbs.nga.cn:444/")) {
            assertNull(AvatarAttachmentUpload(badHost, "f", "ua", { true }) { fail(); error("") }.send(png))
        }
        for (badUrl in listOf("https://evil.invalid/a.png", "//evil.invalid/img", "../a.jpg", "mon_01/%2E%2E/a.jpg", "http://img.nga.cn/a.png", "")) {
            assertNull(AvatarAttachmentUpload.pictureUrl("{data:{url:'$badUrl'}}"))
        }
        assertNull(AvatarAttachmentUpload.pictureUrl("{error_code:9,data:{url:'mon_01/a.png'}}"))
        assertNull(AvatarAttachmentUpload.pictureUrl("{error:'denied',data:{url:'mon_01/a.png'}}"))
        assertEquals("https://img.nga.cn/attachments/mon_01/ok.png", AvatarAttachmentUpload.pictureUrl("{data:{url:'./mon_01/ok.png'}}"))

        val nonameOk = AvatarFileUploadTask.decodeUploadResponse("{error:false,data:\"https://example.invalid/合成.png\"}")!!
        assertEquals(Triple(false, null, "https://example.invalid/合成.png"), Triple(nonameOk.error, nonameOk.errorinfo, nonameOk.data))
        val nonameErr = AvatarFileUploadTask.decodeUploadResponse("{error:true,errorinfo:\"denied\",data:\"unused\"}")!!
        assertEquals(Triple(true, "denied", "unused"), Triple(nonameErr.error, nonameErr.errorinfo, nonameErr.data))
        assertFalse(AvatarFileUploadTask.decodeUploadResponse("{error_code:9}")!!.error)
        assertNull(AvatarFileUploadTask.decodeUploadResponse("null"))
        for (bad in listOf("{", "{}{}", "<html>bad</html>", "window.script_muti_get_var_store={}")) assertThrows(RuntimeException::class.java) { AvatarFileUploadTask.decodeUploadResponse(bad) }

        // AvatarPostClient & AvatarSetTask
        val url = URL("https://bbs.nga.cn/nuke.php?"); val fake = FakeConn(url); var opens = 0
        val client = AvatarPostClient(url.toString(), "cookie-A", { true }) { u -> assertEquals(url, u); opens++; fake }
        val body = "lite=js&func=avatar&icon=头像"
        assertSame(fake, client.post_body(body))
        assertEquals(listOf(1, "POST", "cookie-A", "application/x-www-form-urlencoded", false),
            listOf(opens, fake.requestMethod, fake.getRequestProperty("Cookie"), fake.getRequestProperty("Content-Type"), fake.instanceFollowRedirects))
        assertArrayEquals(body.toByteArray(Charset.forName("GBK")), fake.written.toByteArray())
        assertEquals(fake.written.size().toLong(), fake.fixedSize())
        client.disconnect(); assertEquals(1, fake.disconnects)

        assertNull(AvatarPostClient(url.toString(), "c", { false }) { fail(); error("") }.post_body("b"))
        var openOk = true; val c2 = FakeConn(url)
        assertNull(AvatarPostClient(url.toString(), "c", { openOk }) { openOk = false; c2 }.post_body("b"))
        assertEquals(0 to 1, c2.outputCalls to c2.disconnects)
        val prev = CookieHandler.getDefault()
        try { CookieHandler.setDefault(CookieManager()); assertNull(AvatarPostClient(url.toString(), "c", { true }) { fail(); error("") }.post_body("b")) } finally { CookieHandler.setDefault(prev) }
        for (bad in listOf("http://bbs.nga.cn/nuke.php?", "https://nga.178.com\"/nuke.php?", "https://u:p@bbs.nga.cn/nuke.php?")) {
            assertNull(AvatarPostClient(bad, "c", { true }) { fail(); error("") }.post_body("b"))
        }

        for (code in listOf(503, 302, 401)) {
            val f = FakeConn(url, statusCode = code); var tries = 0
            assertFalse(AvatarSetTask(url.toString(), "c", "https://images.example.test/a.png", { true }, { fail() }) { tries++; f }.doInBackground())
            assertEquals(Triple(1, 1, 1), Triple(tries, f.outputCalls, f.disconnects))
            val sent = String(f.written.toByteArray(), Charset.forName("GBK"))
            assertTrue(sent.startsWith("lite=js&noprefix&func=avatar&icon=") && sent.endsWith("&__ngaClientChecksum=null"))
        }
        assertTrue(AvatarSetTask(url.toString(), "c", "https://images.example.test/a.png", { true }, {}) { FakeConn(url) }.doInBackground())
        assertFalse(AvatarSetTask(url.toString(), "c", "https://images.example.test/a.png", { true }, {}) { FakeConn(url, "{\"error\":{\"0\":\"操作成功 你可能需要重新登录以显示新的头像\"}}") }.doInBackground())
        var done = 0
        val cancelled = AvatarSetTask(url.toString(), "c", "https://images.example.test/a.png", { false }, { done++ }) { fail(); error("") }
        assertFalse(cancelled.doInBackground()); cancelled.cancelPost(); cancelled.onPostExecute(true); assertEquals(0, done)
    }

    @Test
    fun imagePolicySessionReplyDecodersAndAvatarUrlNormalization() {
        for (s in listOf(null, "file", "http", "https", "data")) assertFalse(AvatarImagePolicy.isAllowed(s, "image/png", 1, 20, 20))
        for (m in listOf(null, "text/html", "image/svg+xml", "image/*")) assertFalse(AvatarImagePolicy.isAllowed("content", m, 1, 20, 20))
        assertTrue(AvatarImagePolicy.isAllowed("content", "image/png", AvatarImagePolicy.MAX_BYTES.toLong(), 512, 512))
        assertTrue(AvatarImagePolicy.isAllowed("content", "image/jpeg", 1L, 6000, 4000))
        for ((bytes, w, h) in listOf(
            Triple(AvatarImagePolicy.MAX_BYTES.toLong() + 1L, 20, 20), Triple(0L, 20, 20), Triple(-1L, 20, 20),
            Triple(1L, 0, 20), Triple(1L, 8193, 1), Triple(1L, 8192, 8192), Triple(1L, Int.MAX_VALUE, Int.MAX_VALUE), Triple(1L, 6001, 4000),
        )) assertFalse(AvatarImagePolicy.isAllowed("content", "image/png", bytes, w, h))

        assertArrayEquals(byteArrayOf(1, 2, 3), AvatarImagePolicy.readBounded(ByteArrayInputStream(byteArrayOf(1, 2, 3)), 3) { true })
        assertThrows(IOException::class.java) { AvatarImagePolicy.readBounded(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)), 3) { true } }
        assertThrows(IOException::class.java) { AvatarImagePolicy.readBounded(ByteArrayInputStream(ByteArray(0)), 3) { true } }
        assertThrows(IOException::class.java) { AvatarImagePolicy.readBounded(ByteArrayInputStream(byteArrayOf(1)), 3) { false } }
        val zeroRead = object : InputStream() { var n = 0; override fun read(b: ByteArray, o: Int, l: Int) = if (n == 0) 0 else -1; override fun read() = if (n++ == 0) 7 else -1 }
        assertArrayEquals(byteArrayOf(7), AvatarImagePolicy.readBounded(zeroRead, 3) { true })

        for ((w, h) in listOf(1 to 8192, 8192 to 1, 200 to 200, 180 to 255, 1 to 1)) {
            val d = AvatarImagePolicy.uploadDimensions(w, h); val ss = AvatarImagePolicy.sampleSize(w, h)
            assertTrue(d[0] in 1..minOf(180, w) && d[1] in 1..minOf(255, h) && ss >= 1 && (ss and (ss - 1)) == 0)
        }
        for (bad in listOf(null, "", "file:///a", "javascript:alert(1)", "https://u:p@example.test/a", "https:///a", "http://example.test/a\nX")) assertFalse(AvatarImagePolicy.isSafeUploadedUrl(bad))
        assertTrue(AvatarImagePolicy.isSafeUploadedUrl("https://example.test/avatar.png") && AvatarImagePolicy.isSafeUploadedUrl("http://example.test/合成.png?x=1"))

        val s = AvatarChangeSession()
        assertFalse(s.confirm() || s.uploadComplete() || s.succeed())
        assertTrue(s.prepare() && !s.confirm() && s.previewReady() && s.confirm() && !s.confirm() && s.uploadComplete() && !s.uploadComplete() && s.succeed() && !s.succeed() && !s.cancel())
        for (stage in 0..4) {
            val c = AvatarChangeSession()
            if (stage >= 1) c.prepare(); if (stage >= 2) c.previewReady(); if (stage >= 3) c.confirm(); if (stage >= 4) c.uploadComplete()
            assertTrue(c.cancel() && !c.cancel() && !c.prepare() && !c.previewReady() && !c.confirm() && !c.uploadComplete() && !c.succeed() && !c.isActive())
        }

        val okJson = "{\"data\":{\"0\":\"操作成功 你可能需要重新登录以显示新的头像\"}}"
        assertTrue(AvatarReplyParser.isSuccess("window.script_muti_get_var_store=$okJson;/*\$js\$*/") && AvatarReplyParser.isSuccess("window.script_muti_get_var_store=$okJson;"))
        for (bad in listOf("{\"data\":{\"0\":\"操作成功 你可能需要重新登录以显示新的头像\"},\"error\":{\"0\":\"denied\"}}", "{\"error\":{\"0\":\"操作成功 你可能需要重新登录以显示新的头像\"}}", "{\"data\":{\"0\":\"失败\"}}", "{\"data\":{}}", "{\"data\":[]}", "<html>操作成功 你可能需要重新登录以显示新的头像</html>", null)) {
            assertFalse(AvatarReplyParser.isSuccess(bad))
        }
        val reply = "{\"data\":{\"0\":\"done\"},\"error\":{\"0\":\"denied\"}}"
        assertEquals("done", AvatarPostActivity.selectReplyResult(AvatarPostActivity.decodeResultData(reply, "data")))
        assertEquals("denied", AvatarPostActivity.selectReplyResult(AvatarPostActivity.decodeResultData(reply, "error")))
        assertEquals("发送失败", AvatarPostActivity.selectReplyResult(null))
        assertNull(AvatarPostActivity.selectReplyResult(AvatarPostActivity.decodeResultData("{\"data\":{}}", "data")))
        assertThrows(RuntimeException::class.java) { AvatarPostActivity.decodeResultData("{", "data") }
        assertThrows(ClassCastException::class.java) { AvatarPostActivity.decodeResultData("{\"data\":[]}", "data") }

        assertEquals("https://img.nga.cn/avatars/mon_test/avatar.jpg", FunctionUtils.parseAvatarUrl("http://img.nga.178.com/avatars/mon_test/avatar.jpg"))
        assertEquals("https://img2.nga.cn/avatars/mon_test/avatar.jpg", FunctionUtils.parseAvatarUrl("{\"0\":{\"0\":\"https://img2.ngacn.cc/avatars/mon_test/avatar.jpg\"}}"))
        assertEquals("https://img.nga.cn/avatars/current.jpg", FunctionUtils.parseAvatarUrl("https://img.nga.cn/avatars/current.jpg"))
        assertEquals("https://avatar.example/avatar.jpg", FunctionUtils.parseAvatarUrl("https://avatar.example/avatar.jpg"))
        assertEquals("not-a-url", FunctionUtils.parseAvatarUrl("not-a-url"))
        assertEquals("HTTP://img.nga.178.com/avatars/unextractable.jpg", FunctionUtils.parseAvatarUrl("HTTP://img.nga.178.com/avatars/unextractable.jpg"))
        assertEquals("", FunctionUtils.parseAvatarUrl("")); assertNull(FunctionUtils.parseAvatarUrl(null))
    }
}
