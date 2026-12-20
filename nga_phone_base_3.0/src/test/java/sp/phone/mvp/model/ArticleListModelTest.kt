package sp.phone.mvp.model

import gov.anzong.androidnga.http.OnHttpCallBack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.http.bean.ThreadData
import sp.phone.param.ArticleListParam

class ArticleListModelTest {

    @Test
    fun getUrl_buildsExpectedReadPhpQueryParameters() {
        val model = object : ArticleListModel(
            getStringWithHeaders = { _, _ -> "" },
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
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
    fun loadPage_cancelsInFlightWorkOnDetachWithoutInvokingCallback() {
        val gate = CompletableDeferred<String>()
        var called = false
        val model = object : ArticleListModel(
            getStringWithHeaders = { _, _ -> gate.await() },
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
        ) {
            override fun getAvailableDomain(): String = "https://bbs.nga.cn"
        }

        model.loadPage(
            ArticleListParam().apply { page = 1; tid = 100 },
            mapOf("Cookie" to "test"),
            object : OnHttpCallBack<ThreadData> {
                override fun onError(text: String?) {
                    called = true
                }

                override fun onSuccess(data: ThreadData) {
                    called = true
                }
            },
        )
        model.detach()
        gate.complete("{}")
        assertTrue("Detached model must suppress late callbacks", !called)
    }

    @Test
    fun launchIo_canBeReusedAfterDetach() {
        val gate = CompletableDeferred<String>()
        val successes = mutableListOf<String>()
        val errors = mutableListOf<Exception>()
        val model = ArticleListModel(
            getStringWithHeaders = { _, _ -> "" },
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
        )

        model.launchIo(
            onError = { errors.add(it) },
            onSuccess = { successes.add(it) },
        ) { gate.await() }
        model.detach()
        gate.complete("stale")
        assertTrue("Detached work must not deliver late results", successes.isEmpty())
        assertTrue(errors.isEmpty())

        model.launchIo(
            onError = { errors.add(it) },
            onSuccess = { successes.add(it) },
        ) { "fresh" }
        assertEquals(listOf("fresh"), successes)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun launchIo_doesNotInvokeOnErrorWhenOnSuccessThrows() {
        var uncaught: Throwable? = null
        val handler = CoroutineExceptionHandler { _, throwable -> uncaught = throwable }
        val model = ArticleListModel(
            getStringWithHeaders = { _, _ -> "" },
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined + handler,
        )

        var errorCalled = false
        model.launchIo(
            onError = { errorCalled = true },
            onSuccess = { throw IllegalStateException("ui boom") },
        ) { "ok" }

        assertTrue("onSuccess exception must not trigger onError", !errorCalled)
        assertTrue("Expected uncaught IllegalStateException, got $uncaught", uncaught is IllegalStateException)
    }
}
