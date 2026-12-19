package sp.phone.mvp.model

import gov.anzong.androidnga.http.OnHttpCallBack
import kotlinx.coroutines.CompletableDeferred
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
}
