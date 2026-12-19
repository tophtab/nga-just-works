package sp.phone.task

import gov.anzong.androidnga.http.OnHttpCallBack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.param.SignPostParam

class SignPostTaskTest {

    @Test
    fun execute_postsEncodedSignAndPreventsConcurrentRuns() {
        val gate = CompletableDeferred<String>()
        var captured: Map<String, String>? = null
        val successes = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val task = SignPostTask(
            postForm = { fields ->
                captured = fields
                gate.await()
            },
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
        )

        val callback = object : OnHttpCallBack<String> {
            override fun onSuccess(data: String) {
                successes.add(data)
            }

            override fun onError(text: String?) {
                errors.add(text.orEmpty())
            }
        }

        val param = SignPostParam().apply {
            uid = "12345"
            sign = "hello"
        }
        task.execute(param, callback)
        assertTrue(task.isRunning())
        task.execute(param, callback) // ignored while in-flight

        gate.complete("操作成功")
        assertFalse(task.isRunning())
        assertEquals(listOf("修改成功！"), successes)
        assertTrue(errors.isEmpty())
        assertEquals("set_sign", captured?.get("__lib"))
        assertEquals("12345", captured?.get("uid"))
        assertEquals("hello", captured?.get("sign"))
    }

    @Test
    fun cancel_stopsInFlightRequestWithoutCallingCallback() {
        val gate = CompletableDeferred<String>()
        var invoked = false
        val task = SignPostTask(
            postForm = { gate.await() },
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
        )

        task.execute(
            SignPostParam().apply {
                uid = "12345"
                sign = "hello"
            },
            object : OnHttpCallBack<String> {
                override fun onSuccess(data: String) {
                    invoked = true
                }

                override fun onError(text: String?) {
                    invoked = true
                }
            },
        )
        assertTrue(task.isRunning())
        task.cancel()
        assertFalse(task.isRunning())
        gate.complete("操作成功")
        assertFalse(invoked)
    }
}
