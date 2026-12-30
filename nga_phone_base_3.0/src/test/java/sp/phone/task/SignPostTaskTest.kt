package sp.phone.task

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.param.SignPostParam
import java.net.URLEncoder
import java.nio.charset.Charset

class SignPostTaskTest {

    @Test
    fun execute_postsEncodedSignAndMapsSuccessAndError() = runBlocking {
        var captured: Map<String, String>? = null
        var nextResponse = "操作成功"
        val task = SignPostTask(
            postForm = { fields ->
                captured = fields
                nextResponse
            },
            ioDispatcher = Dispatchers.Unconfined,
        )

        val param = SignPostParam().apply {
            uid = "12345"
            sign = "hello"
        }
        val success = task.execute(param)
        assertEquals("修改成功！", success.getOrThrow())
        assertEquals("set_sign", captured?.get("__lib"))
        assertEquals("12345", captured?.get("uid"))
        assertEquals("hello", captured?.get("sign"))

        nextResponse = "签名过长"
        val failure = task.execute(param)
        assertTrue(failure.isFailure)
        assertEquals("签名过长", failure.exceptionOrNull()?.message)
    }

    @Test
    fun execute_propagatesCancellationWithoutSwallowingAndAllowsRerun() = runBlocking {
        val firstGate = CompletableDeferred<String>()
        val secondGate = CompletableDeferred<String>()
        val capturedFields = mutableListOf<Map<String, String>>()
        val task = SignPostTask(
            postForm = { fields ->
                capturedFields.add(fields)
                if (capturedFields.size == 1) firstGate.await() else secondGate.await()
            },
            ioDispatcher = Dispatchers.Unconfined,
        )

        var firstResult: Result<String>? = null
        val firstJob = launch(Dispatchers.Unconfined) {
            firstResult = task.execute(SignPostParam().apply { uid = "12345"; sign = "旧签名" })
        }
        assertTrue(firstJob.isActive)
        firstJob.cancel()
        firstGate.complete("操作成功")
        assertNull("Cancelled first request must not return a Result", firstResult)

        var secondResult: Result<String>? = null
        val secondJob = launch(Dispatchers.Unconfined) {
            secondResult = task.execute(SignPostParam().apply { uid = "12345"; sign = "你好世界" })
        }
        assertTrue(secondJob.isActive)
        secondGate.complete("操作成功")
        secondJob.join()

        assertEquals("修改成功！", secondResult?.getOrThrow())
        assertEquals("gbk", capturedFields.last()["charset"])
        assertEquals(
            URLEncoder.encode("你好世界", Charset.forName("GBK")),
            capturedFields.last()["sign"],
        )
    }
}
