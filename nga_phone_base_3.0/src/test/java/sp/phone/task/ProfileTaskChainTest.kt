package sp.phone.task

import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileCache
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileCancel
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileController
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileOwner
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileTaskLoader
import gov.anzong.androidnga.http.OnHttpCallBack
import org.junit.Assert.*
import org.junit.Test
import sp.phone.http.bean.ProfileData
import java.util.concurrent.atomic.AtomicReference

class ProfileTaskChainTest {

    private class PendingCall(
        val mapper: (String) -> ProfileData,
        val onSuccess: (ProfileData) -> Unit,
        val onError: (Throwable) -> Unit,
    ) {
        var cancelled = false
        fun deliver(raw: String) = onSuccess(mapper(raw))
    }

    private fun envelope(uid: String, name: String, sign: String = "B signature") =
        """window.script_muti_get_var_store={"data":{"0":{"uid":$uid,"username":"$name","group":"会员","posts":123,"fame":15,"sign":"$sign","verified":0,"regdate":1}}}/*${'$'}js${'$'}*/"""

    @Test
    fun accountSwitchCancelsRealTaskAndOnlyCurrentDtoReachesState() {
        val calls = mutableMapOf<String, PendingCall>(); val urls = mutableListOf<String>()
        val transport = JsonProfileLoadTask.Transport { url, _, mapper, onSuccess, onError ->
            urls += url
            PendingCall(mapper, onSuccess, onError).also { calls[if (url.endsWith("uid=101")) "101" else "202"] = it }
                .let { c -> JsonProfileLoadTask.CancelHandle { c.cancelled = true } }
        }
        val active = AtomicReference<MiuixMyProfileOwner?>()
        val loader = MiuixMyProfileTaskLoader(MiuixMyProfileCache(), active::get) { query, callback ->
            JsonProfileLoadTask(callback, true, transport).let { t -> t.execute(query, "https://example.test/"); MiuixMyProfileCancel(t::cancel) }
        }
        val controller = MiuixMyProfileController(loader) {}

        active.set(MiuixMyProfileOwner.create("101", "Local A", null, "session-a"))
        controller.select(active.get()); controller.load(false)
        assertFalse(calls["101"]!!.cancelled)

        active.set(MiuixMyProfileOwner.create("202", "Local B", null, "session-b"))
        controller.select(active.get())
        assertNull(controller.state.details); assertTrue(calls["101"]!!.cancelled)
        controller.load(false)

        calls["101"]!!.deliver(envelope("101", "Late A"))
        assertNull(controller.state.details)
        calls["202"]!!.deliver(envelope("202", "Server B"))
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
    fun quietTaskParsesEnvelopeCancelsHandleAndDeliversErrors() {
        val results = mutableListOf<ProfileData>(); val errors = mutableListOf<String>()
        val urls = mutableListOf<String>(); val headers = mutableListOf<Map<String, String>>()
        lateinit var last: PendingCall
        val transport = JsonProfileLoadTask.Transport { url, reqHeaders, mapper, onSuccess, onError ->
            urls += url; headers += reqHeaders
            PendingCall(mapper, onSuccess, onError).also { last = it }.let { c -> JsonProfileLoadTask.CancelHandle { c.cancelled = true } }
        }
        fun newTask() = JsonProfileLoadTask(
            object : OnHttpCallBack<ProfileData> {
                override fun onSuccess(data: ProfileData) { results += data }
                override fun onError(text: String?) { errors += text.orEmpty() }
            },
            true, transport,
        )

        newTask().execute("uid=101", "https://example.test/")
        last.deliver(envelope("101", "Server Alice", "hello"))
        assertEquals(1, results.size); assertEquals("101", results[0].uid)
        assertEquals("Server Alice", results[0].userName); assertEquals("15", results[0].frame); assertEquals("hello", results[0].sign)
        assertTrue(urls[0].endsWith("nuke.php?__lib=ucp&__act=get&lite=js&noprefix&uid=101"))
        assertTrue(headers[0]["Referer"]!!.endsWith("nuke.php?func=ucp&lite=jsx&uid=101"))

        val cancellable = newTask().apply { execute("uid=101", "https://example.test/") }
        assertFalse(last.cancelled); cancellable.cancel(); assertTrue(last.cancelled)
        last.deliver(envelope("101", "Late"))
        assertEquals(1, results.size)

        newTask().execute("uid=101", "https://example.test/")
        last.onError(IllegalStateException("offline"))
        assertEquals(listOf("offline"), errors)
    }
}
