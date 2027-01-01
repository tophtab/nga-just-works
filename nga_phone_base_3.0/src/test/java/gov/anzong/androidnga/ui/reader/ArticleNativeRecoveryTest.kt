package gov.anzong.androidnga.ui.reader

import gov.anzong.androidnga.ui.reader.ArticleReaderViewModelTest.FakeArticlePageRepository
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModelTest.FakeArticleReaderEnvironment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import okhttp3.Dispatcher
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import sp.phone.mvp.model.ArticleListModel
import sp.phone.mvp.model.thread.AppArticleParser
import sp.phone.mvp.model.thread.ArticleAccount
import sp.phone.mvp.model.thread.ArticleBlacklist
import sp.phone.mvp.model.thread.ArticleByteClient
import sp.phone.mvp.model.thread.ArticleOperation
import sp.phone.mvp.model.thread.ArticleRowRenderer
import sp.phone.mvp.model.thread.ArticleSource
import sp.phone.mvp.model.thread.NormalArticleParser
import sp.phone.param.ArticleListParam

/** No socket: OkHttp intercepts synthetic bytes before DNS. Exercise the real decoder and both parsers. */
class ArticleNativeRecoveryTest {
    private fun invalidByte(json: String) = json.toByteArray().apply { this[indexOf(63)] = -1 }
    private val damaged = invalidByte("""{"data":{"__T":{"tid":10001,"subject":"topic"},
        "__R":{"0":{"tid":10001,"pid":0,"lou":0,"content":"坏?字节"}}}}""")
    private val normal = """{"data":{"__ROWS":1,"__R__ROWS":1,"__PAGE":1,"__R__ROWS_PAGE":20,
        "__T":{"tid":10001,"subject":"topic"},"__R":{"0":{"tid":10001,"pid":0,"lou":0,"content":"正文"}}}}""".toByteArray()
    private val app = """{"currentPage":1,"perPage":10,"totalPage":1,"vrows":1,"tsubject":"topic",
        "result":[{"tid":10001,"pid":0,"lou":0,"content":"正文","author":{"uid":10,"username":"OP"}}]}""".toByteArray()

    private class Trace {
        val ops = mutableListOf<ArticleOperation>()
        val events = mutableListOf<ArticleReaderEvent>()
        var writes = 0
        val browsers get() = events.filterIsInstance<ArticleReaderEvent.FallbackToWebView>()
    }

    private fun exercise(
        vararg responses: Pair<Int, ByteArray>,
        browser: Boolean = true,
        alternates: List<String> = listOf("2", "3"),
        verify: suspend Trace.(ArticleReaderViewModel) -> Unit,
    ) = runBlocking {
        val trace = Trace()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val env = object : FakeArticleReaderEnvironment() {
            override fun retryAccounts() = alternates.map { ArticleAccount.from(true, it, "fixture") }
            override fun isWebViewFallbackEnabled() = browser
        }
        val client = ArticleByteClient.newClient().newBuilder().dispatcher(Dispatcher()).addInterceptor { chain ->
            val request = chain.request()
            val operation = trace.ops.last()
            check(request.header("Cookie") == operation.account.cookieHeader())
            check(request.url.encodedPath == if (operation.source == ArticleSource.APP_API) "/app_api.php" else "/read.php")
            val (status, bytes) = responses.getOrNull(trace.ops.lastIndex) ?: (0 to byteArrayOf())
            if (status == 0) throw java.io.IOException("Offline or unexpected request")
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .header("Content-Type", "application/json; charset=UTF-8").body(bytes.toResponseBody()).build()
        }.build()
        try {
            val renderer = ArticleRowRenderer { _, _ -> }
            val blacklist = ArticleBlacklist { false }
            val model = ArticleListModel(ArticleByteClient(client), Dispatchers.Unconfined,
                NormalArticleParser(renderer, blacklist)::parse, AppArticleParser(renderer, blacklist)::parse)
            val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
                trace.ops += op
                model.loadScopedPage(op)
            }, onCacheThread = { _, _ -> trace.writes++; Result.success(Unit) })
            val vm = ArticleReaderViewModel(repo, env, externalScope = scope,
                ioDispatcher = Dispatchers.Unconfined, defaultDispatcher = Dispatchers.Unconfined,
                defaultSource = ArticleSource.READ_PHP)
            scope.launch(start = CoroutineStart.UNDISPATCHED) { vm.events.collect { trace.events += it } }
            vm.initialize(ArticleListParam().apply { tid = 10001 })
            withTimeout(5000) {
                vm.uiState.first { it.pages[1] is ArticlePageState.Content || it.pages[1] is ArticlePageState.Error }
            }
            yield()
            assertEquals(responses.size, trace.ops.size)
            assertTrue(trace.ops.all { it.key == trace.ops.first().key })
            assertEquals("42", env.currentOwner())
            assertEquals("42", trace.ops.first().key.owner)
            trace.verify(vm)
        } finally {
            scope.cancel()
            client.dispatcher.executorService.shutdown()
        }
    }

    @Test fun unreadableResponseRecoversOnThirdAccountWithoutChangingActiveAccountOrCachingIt() =
        exercise(200 to damaged, 200 to damaged, 200 to normal) { vm ->
            assertEquals(listOf("42", "2", "3"), ops.map { it.account.owner })
            assertTrue(ops.all { it.source == ArticleSource.READ_PHP })
            val page = vm.uiState.value.pages[1] as ArticlePageState.Content
            assertEquals("正文", page.pageData.rowList!!.single().content)
            assertNull(page.pageData.rawData)
            assertTrue(browsers.isEmpty())
            vm.cacheThread(); yield()
            assertEquals(0, writes)
        }

    @Test fun expiredAlternatesDoNotCancelThePrimaryNativeFallback() =
        exercise(200 to damaged, 401 to damaged, 401 to damaged, 200 to app) { vm ->
            assertEquals(listOf("42", "2", "3", "42"), ops.map { it.account.owner })
            val page = vm.uiState.value.pages[1] as ArticlePageState.Content
            assertEquals(ArticleSource.APP_API, page.pageData.pagingInfo?.source)
            assertTrue(browsers.isEmpty())
        }

    @Test fun accessAndRateLimitDoNotSpendAnotherAccountOrOpenTheBrowser() {
        for (response in listOf(403 to damaged, 429 to damaged, 302 to damaged,
            200 to "<html>login</html>".toByteArray(), 200 to """{"msg":"请输入验证码"}""".toByteArray(),
            200 to """{"error":{"0":"主题已删除"}}""".toByteArray())) {
            exercise(response) { vm ->
                assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Error)
                assertTrue(browsers.isEmpty())
            }
        }
    }

    @Test fun damagedSiteMessagesNeverCauseAnAccountChangeOrAWebView() {
        for (json in listOf(
            """{"msg":"需要验?证码"}""",
            """{"error":{"0":"没有权限?"}}""",
            """{"data":{"__MESSAGE":{"1":"访问验证?"},"__T":{"tid":10001},"__R":{"0":{"tid":10001,"pid":0,"content":"x"}}}}""",
        )) {
            exercise(200 to invalidByte(json)) { vm ->
                assertEquals("42", ops.single().account.owner)
                assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Error)
                assertTrue(browsers.isEmpty())
            }
        }
    }

    @Test fun ambiguousResponseOnlyTriesTheSameAccountsNativeInterface() {
        for (opaque in listOf(invalidByte("""{"data":{"__T":{"subject":"?"}}}"""),
            """{"data":{"truncated":""".toByteArray(), """{"data":{}}""".toByteArray())) {
            exercise(200 to opaque, 200 to app) { vm ->
                assertEquals(listOf("42", "42"), ops.map { it.account.owner })
                assertEquals(ArticleSource.APP_API, ops.last().source)
                assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Content)
                assertTrue(browsers.isEmpty())
            }
        }
    }

    @Test fun nativeFallbackDoesNotRestartAccountSelection() =
        exercise(200 to """{"data":{}}""".toByteArray(), 401 to byteArrayOf()) { vm ->
            assertEquals(listOf("42", "42"), ops.map { it.account.owner })
            assertEquals(ArticleSource.APP_API, ops.last().source)
            assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Error)
            assertTrue(browsers.isEmpty())
        }

    @Test fun failedAlternateDoesNotEraseThePrimaryNativeCandidate() {
        for (alternate in listOf(200 to byteArrayOf(), 0 to byteArrayOf())) {
            exercise(200 to damaged, alternate, 200 to app) { vm ->
                assertEquals(listOf("42", "2", "42"), ops.map { it.account.owner })
                assertEquals(ArticleSource.APP_API, ops.last().source)
                assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Content)
                assertTrue(browsers.isEmpty())
            }
        }
    }

    @Test fun alternateAccessStopCancelsEvenAPreviouslyAvailableFallback() {
        for (alternate in listOf(403 to damaged, 429 to damaged, 200 to """{"msg":"访问验证"}""".toByteArray())) {
            exercise(200 to damaged, alternate) { vm ->
                assertTrue(ops.all { it.source == ArticleSource.READ_PHP })
                assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Error)
                assertTrue(browsers.isEmpty())
            }
        }
    }

    @Test fun damagedPageMustHaveRowsForTheRequestedThreadBeforeTryingAnotherAccount() {
        val format = normal.decodeToString().replace("\"__R__ROWS\":1", "\"__R__ROWS\":2").toByteArray()
        exercise(200 to format, 200 to normal) { vm ->
            assertEquals(listOf("42", "2"), ops.map { it.account.owner })
            assertTrue(ops.all { it.source == ArticleSource.READ_PHP })
            assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Content)
        }
        val wrong = invalidByte("""{"data":{"__T":{"tid":8},"__R":{"0":{"tid":8,"pid":0,"content":"?"}}}}""")
        exercise(200 to wrong, 200 to app) { vm ->
            assertEquals(listOf("42", "42"), ops.map { it.account.owner })
            assertEquals(ArticleSource.APP_API, ops.last().source)
            assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Content)
        }
    }

    @Test fun ambiguousAuthenticationIsNotAnInvitationToChangeAccounts() {
        for (json in listOf(
            """{"msg":"权限不足，请先登录"}""",
            """{"msg":"请重新登录并完成安全验证"}""",
            """{"msg":"请先登录并通过站点检查"}""",
            """{"error":{"0":"权限不足，请先登录"}}""",
            """{"data":{"__MESSAGE":{"1":"重新登录后需人工核验"}}}""",
            """{"msg":"请等待审核","error":{"0":"未登录"}}""",
        )) {
            exercise(200 to json.toByteArray()) { vm ->
                assertEquals("42", ops.single().account.owner)
                assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Error)
                assertTrue(browsers.isEmpty())
            }
        }
    }

    @Test fun nativeOnlyRecoveryCannotTurnIntoAnAutomaticBrowserLaunch() {
        for (unknown in listOf("""{"data":{}}""".toByteArray(), invalidByte("""{"data":{"unexpected":"?"}}"""))) {
            for (last in listOf(200 to damaged, 200 to "{}".toByteArray(), 503 to byteArrayOf())) {
                exercise(200 to unknown, last) { vm ->
                    assertEquals(listOf("42", "42"), ops.map { it.account.owner })
                    assertEquals(ArticleSource.APP_API, ops.last().source)
                    assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Error)
                    assertTrue(browsers.isEmpty())
                }
            }
        }
    }

    @Test fun unknownAlternatesReturnToPrimaryAppOnceThenOpenWebViewOnlyAfterItFails() {
        for (last in listOf(app, damaged, "{}".toByteArray())) {
            exercise(
                200 to damaged,
                200 to """{"data":{}}""".toByteArray(),
                200 to """{"data":{"unexpected":"response"}}""".toByteArray(),
                200 to last,
            ) { vm ->
                assertEquals(listOf("42", "2", "3", "42"), ops.map { it.account.owner })
                assertSame(ops.last(), ops.single { it.source == ArticleSource.APP_API })
                assertEquals(last === app, vm.uiState.value.pages[1] is ArticlePageState.Content)
                assertEquals(if (last === app) 0 else 1, browsers.size)
            }
        }
    }

    @Test fun mixedExpiredAndUnknownResponsesDoNotSkipALaterReadableAccount() {
        val auth = 401 to byteArrayOf()
        val unknown = 200 to """{"data":{}}""".toByteArray()
        for (second in listOf(auth, unknown)) {
            exercise(auth, auth, second, 200 to normal, alternates = listOf("2", "3", "4")) { vm ->
                assertEquals(listOf("42", "2", "3", "4"), ops.map { it.account.owner })
                assertTrue(ops.all { it.source == ArticleSource.READ_PHP })
                assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Content)
                assertTrue(browsers.isEmpty())
            }
        }
    }

    @Test fun mixedFailuresNeverUseAnAlternateForTheAppRequest() {
        val auth = 401 to byteArrayOf()
        val unknown = 200 to """{"data":{}}""".toByteArray()
        for ((first, second) in listOf(auth to unknown, unknown to auth)) {
            exercise(auth, first, second, 200 to app) { vm ->
                assertEquals("42", ops.single { it.source == ArticleSource.APP_API }.account.owner)
                assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Content)
                assertTrue(browsers.isEmpty())
            }
        }
    }

    @Test fun expiredPrimaryAppSessionIsNotASignalToOpenWebView() {
        val unknown = 200 to """{"data":{}}""".toByteArray()
        exercise(200 to damaged, unknown, unknown, 401 to byteArrayOf()) { vm ->
            assertEquals("42", ops.single { it.source == ArticleSource.APP_API }.account.owner)
            assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Error)
            assertTrue(browsers.isEmpty())
        }
    }

    @Test fun allUnknownEvenAfterPrimaryAuthUsesOnlyPrimaryAppAndHonoursWebViewPreference() {
        val unknown = 200 to """{"data":{}}""".toByteArray()
        for (enabled in listOf(false, true)) {
            exercise(401 to byteArrayOf(), unknown, unknown, unknown, 0 to byteArrayOf(),
                browser = enabled, alternates = listOf("2", "3", "4")) { _ ->
                assertEquals(listOf("42", "2", "3", "4", "42"), ops.map { it.account.owner })
                assertSame(ops.last(), ops.single { it.source == ArticleSource.APP_API })
                assertEquals(if (enabled) 1 else 0, browsers.size)
            }
        }
    }

    @Test fun onlyUnknownAlternatesAllowAutomaticFallbackForAnEmptyAppResponse() {
        val unknown = 200 to """{"data":{}}""".toByteArray()
        val empty = 200 to byteArrayOf()
        exercise(200 to damaged, unknown, empty, alternates = listOf("2")) { _ ->
            assertEquals("42", ops.single { it.source == ArticleSource.APP_API }.account.owner)
            assertEquals(1, browsers.size)
        }
        exercise(200 to damaged, unknown, 401 to byteArrayOf(), empty) { _ -> assertTrue(browsers.isEmpty()) }
        val notices = listOf("访问验证", "请完成安全验证", "权限不足", "操作过于频繁")
        for (stop in listOf(403 to damaged, 429 to damaged) + notices.map { 200 to """{"msg":"$it"}""".toByteArray() }) {
            exercise(200 to damaged, unknown, stop) { _ -> assertTrue(browsers.isEmpty()) }
            exercise(200 to damaged, unknown, unknown, stop) { _ -> assertTrue(browsers.isEmpty()) }
        }
    }

    @Test fun readableLastAlternateWinsAfterAnEarlierUnknownResponse() =
        exercise(
            200 to damaged,
            200 to """{"data":{}}""".toByteArray(),
            200 to normal,
        ) { vm ->
            assertEquals(listOf("42", "2", "3"), ops.map { it.account.owner })
            assertTrue(ops.all { it.source == ArticleSource.READ_PHP })
            assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Content)
            assertTrue(browsers.isEmpty())
        }

    @Test fun unknownPrimaryWithoutAnAlternateStillStopsAfterItsSingleAppFallback() {
        exercise(200 to """{"data":{}}""".toByteArray(), 200 to damaged) { vm ->
            assertEquals(listOf("42", "42"), ops.map { it.account.owner })
            assertEquals(ArticleSource.APP_API, ops.last().source)
            assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Error)
            assertTrue(browsers.isEmpty())
        }
    }

    @Test fun webViewIsTheLastResortAndRespectsThePreference() {
        for (enabled in listOf(false, true)) {
            exercise(200 to damaged, 200 to damaged, 200 to damaged, 200 to damaged, browser = enabled) { vm ->
                assertEquals(listOf("42", "2", "3", "42"), ops.map { it.account.owner })
                assertEquals(ArticleSource.APP_API, ops.last().source)
                assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Error)
                assertEquals(if (enabled) 1 else 0, browsers.size)
                if (enabled) assertEquals("https://bbs.nga.cn/read.php?page=1&tid=10001", browsers.single().url)
            }
        }
    }
}
