package sp.phone.mvp.model.thread

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Timeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.charset.Charset

/** Android's ICU decoder must classify a truncated multibyte tail as FORMAT, not PROTOCOL. */
@RunWith(AndroidJUnit4::class)
class ArticleByteClientAndroidTest {
    private val account = ArticleAccount.from(true, "42", "synthetic-session")
    private val query = ArticleQuery(39215028, 0, 0, 0)

    private fun read(body: ByteArray, contentType: String = "text/javascript; charset=GBK"): Result<String> {
        val operation = ArticleOperation(
            ArticleRequestKey(query, 1, ArticleSource.READ_PHP, 20, account.owner, 1),
            "https://bbs.nga.cn",
            account,
            "Synthetic-UA/1.0",
        )
        val factory = Call.Factory { request ->
            object : Call {
                override fun request(): Request = request
                override fun execute(): Response = throw UnsupportedOperationException()
                override fun enqueue(responseCallback: Callback) {
                    responseCallback.onResponse(
                        this,
                        Response.Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Type", contentType)
                            .body(object : ResponseBody() {
                                override fun contentType(): MediaType? = null
                                override fun contentLength(): Long = body.size.toLong()
                                override fun source(): BufferedSource = Buffer().write(body)
                            })
                            .build(),
                    )
                }
                override fun cancel() = Unit
                override fun isExecuted(): Boolean = true
                override fun isCanceled(): Boolean = false
                override fun timeout(): Timeout = Timeout.NONE
                override fun clone(): Call = this
            }
        }
        return runBlocking { runCatching { ArticleByteClient(factory).read(operation) } }
    }

    @Test
    fun truncatedTrailingMultibyteIsFormatWhileMiddleMalformedStaysProtocol() {
        val truncatedGbk = "测试".toByteArray(Charset.forName("GBK")) + byteArrayOf(0xB0.toByte())
        val truncatedFailure = read(truncatedGbk).exceptionOrNull() as? ArticleFailure
        assertEquals(ArticleFailureKind.FORMAT, truncatedFailure?.kind)

        val malformedMiddle = byteArrayOf('a'.code.toByte(), 0xFF.toByte(), 'b'.code.toByte())
        val malformedFailure = read(malformedMiddle, "application/json; charset=UTF-8").exceptionOrNull() as? ArticleFailure
        assertEquals(ArticleFailureKind.PROTOCOL, malformedFailure?.kind)
    }
}
