package sp.phone.task

import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileCache
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileController
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileOwner
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileTaskLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import sp.phone.http.bean.ProfileData
import java.util.concurrent.atomic.AtomicReference

class ProfileTaskChainTest {

    private class PendingCall {
        val deferred = CompletableDeferred<String>()
        var cancelled = false
    }

    private fun envelope(uid: String, name: String, sign: String = "B signature") =
        """window.script_muti_get_var_store={"data":{"0":{"uid":$uid,"username":"$name","group":"会员","posts":123,"fame":15,"sign":"$sign","verified":0,"regdate":1}}}/*${'$'}js${'$'}*/"""

    @Test
    fun accountSwitchCancelsRealTaskAndOnlyCurrentDtoReachesState() = runBlocking {
        val calls = mutableMapOf<String, PendingCall>()
        val urls = mutableListOf<String>()
        val task = JsonProfileLoadTask(
            quiet = true,
            fetch = { url, _ ->
                urls += url
                val call = PendingCall().also { calls[if (url.endsWith("uid=101")) "101" else "202"] = it }
                try {
                    call.deferred.await()
                } catch (e: CancellationException) {
                    call.cancelled = true
                    throw e
                }
            },
            ioDispatcher = Dispatchers.Unconfined,
        )
        val active = AtomicReference<MiuixMyProfileOwner?>()
        val loader = MiuixMyProfileTaskLoader(
            cache = MiuixMyProfileCache(),
            readOwner = active::get,
            scope = CoroutineScope(Dispatchers.Unconfined),
            loadProfile = { query -> task.load(query, "https://example.test/") },
        )
        val controller = MiuixMyProfileController(loader) {}

        active.set(MiuixMyProfileOwner.create("101", "Local A", null, "session-a"))
        controller.select(active.get()); controller.load(false)
        assertFalse(calls["101"]!!.cancelled)

        active.set(MiuixMyProfileOwner.create("202", "Local B", null, "session-b"))
        controller.select(active.get())
        assertNull(controller.state.details); assertTrue(calls["101"]!!.cancelled)
        controller.load(false)

        calls["101"]!!.deferred.complete(envelope("101", "Late A"))
        assertNull(controller.state.details)
        calls["202"]!!.deferred.complete(envelope("202", "Server B"))
        val details = controller.state.details!!
        assertEquals("202", details.uid); assertEquals("Server B", details.name)
        assertEquals("会员", details.group); assertEquals("123", details.postCount)
        assertEquals("1.5", details.fame); assertEquals("B signature", details.signature)
        assertFalse(controller.state.loading)

        active.set(null); controller.select(null)
        assertNull(controller.state.details)
        controller.load(false); assertEquals(2, urls.size)
    }

    @Test
    fun quietTaskParsesEnvelopeCancelsCoroutineAndDeliversErrors() = runBlocking {
        val urls = mutableListOf<String>()
        val headers = mutableListOf<Map<String, String>>()
        lateinit var last: PendingCall
        val task = JsonProfileLoadTask(
            quiet = true,
            fetch = { url, reqHeaders ->
                urls += url
                headers += reqHeaders
                val call = PendingCall().also { last = it }
                try {
                    call.deferred.await()
                } catch (e: CancellationException) {
                    call.cancelled = true
                    throw e
                }
            },
            ioDispatcher = Dispatchers.Unconfined,
        )

        var firstResult: Result<ProfileData>? = null
        val job1 = launch(Dispatchers.Unconfined) { firstResult = task.load("uid=101", "https://example.test/") }
        last.deferred.complete(envelope("101", "Server Alice", "hello"))
        job1.join()
        val data = firstResult!!.getOrThrow()
        assertEquals("101", data.uid)
        assertEquals("Server Alice", data.userName)
        assertEquals("15", data.frame)
        assertEquals("hello", data.sign)
        assertTrue(urls[0].endsWith("nuke.php?__lib=ucp&__act=get&lite=js&noprefix&uid=101"))
        assertTrue(headers[0]["Referer"]!!.endsWith("nuke.php?func=ucp&lite=jsx&uid=101"))

        var cancelledResult: Result<ProfileData>? = null
        val job2 = launch(Dispatchers.Unconfined) { cancelledResult = task.load("uid=101", "https://example.test/") }
        assertFalse(last.cancelled)
        job2.cancel()
        assertTrue(last.cancelled)
        last.deferred.complete(envelope("101", "Late"))
        assertNull(cancelledResult)

        var errorResult: Result<ProfileData>? = null
        val job3 = launch(Dispatchers.Unconfined) { errorResult = task.load("uid=101", "https://example.test/") }
        last.deferred.completeExceptionally(IllegalStateException("offline"))
        job3.join()
        assertEquals("offline", errorResult!!.exceptionOrNull()?.message)
    }
}
