package sp.phone.mvp.model

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Timeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.mvp.model.thread.AppArticleParser
import sp.phone.mvp.model.thread.ArticleAccount
import sp.phone.mvp.model.thread.ArticleBlacklist
import sp.phone.mvp.model.thread.ArticleByteClient
import sp.phone.mvp.model.thread.ArticleFailure
import sp.phone.mvp.model.thread.ArticleFailureKind
import sp.phone.mvp.model.thread.ArticleOperation
import sp.phone.mvp.model.thread.ArticleQuery
import sp.phone.mvp.model.thread.ArticleRequestKey
import sp.phone.mvp.model.thread.ArticleRowRenderer
import sp.phone.mvp.model.thread.ArticleSource
import sp.phone.param.ArticleListParam

class ArticleListModelTest {

    @Test
    fun getUrl_buildsExpectedReadPhpQueryParameters() {
        val model = object : ArticleListModel(
            getStringWithHeaders = { _, _ -> "" },
            ioDispatcher = Dispatchers.Unconfined,
        ) {
            override fun getAvailableDomain(): String = "https://bbs.nga.cn"
        }

        val param = ArticleListParam().apply {
            page = 3
            tid = 12345
            pid = 67890
            authorId = 42
        }
        assertEquals(
            "https://bbs.nga.cn/read.php?&page=3&__output=8&noprefix&v2&tid=12345&pid=67890&authorid=42",
            model.getUrl(param),
        )
    }

    @Test
    fun loadPage_propagatesCoroutineCancellation() = runBlocking {
        val gate = CompletableDeferred<String>()
        val model = object : ArticleListModel(
            getStringWithHeaders = { _, _ -> gate.await() },
            ioDispatcher = Dispatchers.Unconfined,
        ) {
            override fun getAvailableDomain(): String = "https://bbs.nga.cn"
        }

        var completed = false
        val job = launch {
            model.loadPage(ArticleListParam().apply { page = 1; tid = 100 })
            completed = true
        }
        job.cancel()
        gate.complete("{}")
        job.join()
        assertTrue("Cancelled loadPage must not return a Result", !completed)
    }

    @Test
    fun loadScopedPage_dispatchesAppApiAndStampsOwnerAndGeneration() = runBlocking {
        val appJson = """{"currentPage":1,"perPage":10,"totalPage":3,"vrows":25,"tsubject":"置顶帖",""" +
            """"result":[{"tid":39215028,"pid":0,"lou":0,"content":"主楼","author":{"uid":10,"username":"OP"}}]}"""
        var capturedRequest: Request? = null
        val factory = Call.Factory { req ->
            capturedRequest = req
            object : Call {
                override fun request(): Request = req
                override fun execute(): Response = throw UnsupportedOperationException()
                override fun enqueue(responseCallback: Callback) {
                    val bytes = appJson.toByteArray()
                    val body = object : ResponseBody() {
                        override fun contentType(): MediaType? = null
                        override fun contentLength(): Long = bytes.size.toLong()
                        override fun source(): BufferedSource = Buffer().write(bytes)
                    }
                    responseCallback.onResponse(
                        this,
                        Response.Builder()
                            .request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                            .header("Content-Type", "application/json; charset=UTF-8")
                            .body(body).build(),
                    )
                }
                override fun cancel() = Unit
                override fun isExecuted(): Boolean = true
                override fun isCanceled(): Boolean = false
                override fun timeout(): Timeout = Timeout.NONE
                override fun clone(): Call = this
            }
        }
        val appParser = AppArticleParser(ArticleRowRenderer { _, _ -> }, ArticleBlacklist { false })
        val model = ArticleListModel(
            byteClient = ArticleByteClient(factory),
            ioDispatcher = Dispatchers.Unconfined,
            appParser = appParser::parse,
        )
        val account = ArticleAccount.from(true, "42", "cid-token")
        val query = ArticleQuery(39215028, 0, 0, 0)
        val op = ArticleOperation(
            ArticleRequestKey(query, 5L, ArticleSource.APP_API, 20, account.owner, 1),
            "https://bbs.nga.cn",
            account,
            "Test-UA",
        )

        val data = model.loadScopedPage(op).getOrThrow()
        assertEquals("POST", capturedRequest!!.method)
        assertEquals("https://bbs.nga.cn/app_api.php?__lib=post&__act=list", capturedRequest!!.url.toString())
        assertEquals("Nga_Official", capturedRequest!!.header("X-User-Agent"))
        val form = capturedRequest!!.body as FormBody
        assertEquals(mapOf("page" to "1", "tid" to "39215028"), (0 until form.size).associate { form.name(it) to form.value(it) })
        assertEquals(ArticleSource.APP_API, data.pagingInfo?.source)
        assertEquals("42", data.pagingInfo?.owner)
        assertEquals(5L, data.pagingInfo?.generation)
        assertEquals(10, data.pagingInfo?.pageSize)
        assertEquals(3, data.pagingInfo?.totalPages)
    }

    @Test
    fun loadScopedPage_mapsTransportAndParserErrorsToArticleFailure() = runBlocking {
        val factory = Call.Factory { req ->
            object : Call {
                override fun request(): Request = req
                override fun execute(): Response = throw UnsupportedOperationException()
                override fun enqueue(responseCallback: Callback) {
                    val bytes = "not-json".toByteArray()
                    val body = object : ResponseBody() {
                        override fun contentType(): MediaType? = null
                        override fun contentLength(): Long = bytes.size.toLong()
                        override fun source(): BufferedSource = Buffer().write(bytes)
                    }
                    responseCallback.onResponse(
                        this,
                        Response.Builder()
                            .request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                            .header("Content-Type", "application/json; charset=UTF-8")
                            .body(body).build(),
                    )
                }
                override fun cancel() = Unit
                override fun isExecuted(): Boolean = true
                override fun isCanceled(): Boolean = false
                override fun timeout(): Timeout = Timeout.NONE
                override fun clone(): Call = this
            }
        }
        val model = ArticleListModel(
            byteClient = ArticleByteClient(factory),
            ioDispatcher = Dispatchers.Unconfined,
            normalParser = { _, _, _ -> throw ArticleFailure(ArticleFailureKind.FORMAT) },
        )
        val account = ArticleAccount.from(false, null, null)
        val op = ArticleOperation(
            ArticleRequestKey(ArticleQuery(39215028, 0, 0, 0), 1L, ArticleSource.READ_PHP, 20, account.owner, 1),
            "https://bbs.nga.cn",
            account,
            "Test-UA",
        )
        val failure = model.loadScopedPage(op).exceptionOrNull() as? ArticleFailure
        assertEquals(ArticleFailureKind.FORMAT, failure?.kind)
    }
}
