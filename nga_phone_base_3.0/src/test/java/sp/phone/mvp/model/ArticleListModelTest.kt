package sp.phone.mvp.model

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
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
}
