package gov.anzong.androidnga.activity.compose.drawer

import gov.anzong.androidnga.http.OnHttpCallBack
import org.junit.Assert.*
import org.junit.Test
import sp.phone.http.bean.ProfileData
import sp.phone.common.User

class MiuixMyProfileTaskLoaderTest {
    @Test fun callerSuppliedUidOrUsernameQueryIsPassedThroughVerbatim() {
        val received = mutableListOf<String>()
        val loader = MiuixMyProfileTaskLoader { query, _ ->
            received += query
            MiuixMyProfileCancel { }
        }
        loader.loadQuery("uid=123", { })
        loader.loadQuery("username=%D6%D0%CE%C4", { })
        assertEquals(listOf("uid=123", "username=%D6%D0%CE%C4"), received)
    }

    @Test fun productionAdapterMapsServerFieldsAndPropagatesCancellation() {
        var callback: OnHttpCallBack<ProfileData>? = null
        var argument: String? = null
        var cancelled = false
        val loader = MiuixMyProfileTaskLoader { input, completion ->
            argument = input
            callback = completion
            MiuixMyProfileCancel { cancelled = true }
        }
        var result: MiuixMyProfileDetails? = null
        val request = loader.load("101") { result = it }
        assertEquals("uid=101", argument)
        callback!!.onSuccess(ProfileData().apply {
            uid = "101"
            userName = "Server name"
            memberGroup = "会员"
            postCount = "123"
            registerDate = "2020-01-02 03:04:05"
            frame = "15"
            sign = "Server signature"
            avatarUrl = "https://example.test/avatar.png"
            isMuted = true
            mutedTime = "2026-01-01"
            ipLoc = "上海"
        })
        assertEquals("101", result?.uid)
        assertEquals("Server name", result?.name)
        assertEquals("会员", result?.group)
        assertEquals("123", result?.postCount)
        assertEquals("2020-01-02 03:04:05", result?.registeredAt)
        assertEquals("1.5", result?.fame)
        assertEquals("Server signature", result?.signature)
        assertEquals("https://example.test/avatar.png", result?.avatarUrl)
        assertTrue(result?.status?.contains("禁言") == true)
        assertEquals("上海", result?.ipLocation)
        request.cancel()
        assertTrue(cancelled)
    }

    @Test fun productionAdapterFeedsControllerAndLateAccountAIsRejected() {
        val callbacks = mutableListOf<OnHttpCallBack<ProfileData>>()
        var cancellations = 0
        var selectedOwner = MiuixMyProfileOwner.create("101", "A", null, "session-a")
        val loader = MiuixMyProfileTaskLoader(cache = MiuixMyProfileCache(), readOwner = { selectedOwner }) { _, callback ->
            callbacks += callback
            MiuixMyProfileCancel { cancellations++ }
        }
        val controller = MiuixMyProfileController(loader) {}
        controller.select(selectedOwner)
        controller.load()
        selectedOwner = MiuixMyProfileOwner.create("202", "B", null, "session-b")
        controller.select(selectedOwner)
        controller.load()
        assertEquals(1, cancellations)
        callbacks[0].onSuccess(ProfileData().apply { uid = "101"; userName = "A late" })
        assertNull(controller.state.details)
        callbacks[1].onSuccess(ProfileData().apply { uid = "202"; userName = "B current" })
        assertEquals("B current", controller.state.details?.name)
        controller.select(null)
        assertNull(controller.state.details)
        controller.load()
        assertEquals(2, callbacks.size)
    }

    @Test fun transportErrorsAreTerminalAndMissingFieldsHaveReadableFallbacks() {
        var callback: OnHttpCallBack<ProfileData>? = null
        val loader = MiuixMyProfileTaskLoader { _, completion ->
            callback = completion
            MiuixMyProfileCancel {}
        }
        val results = mutableListOf<MiuixMyProfileDetails?>()
        loader.load("101", results::add)
        callback!!.onError("offline")
        assertEquals(listOf<MiuixMyProfileDetails?>(null), results)
        loader.load("101", results::add)
        requireNotNull(callback).onSuccess(ProfileData().apply { uid = "101"; frame = "Unknown"; isNuked = true })
        assertEquals("UID 101", results.last()?.name)
        assertEquals("暂无资料", results.last()?.group)
        assertEquals("", results.last()?.signature)
        assertEquals("Unknown", results.last()?.fame)
        assertTrue(results.last()?.status?.contains("封禁") == true)
    }

    @Test fun emptySignatureRemainsTheExactEditorPrefix() = assertSignatureSnapshot("")

    @Test fun whitespaceSignatureRemainsTheExactEditorPrefix() = assertSignatureSnapshot(" \n\t ")

    @Test fun serverSentinelSignatureRemainsTheExactEditorPrefix() = assertSignatureSnapshot("N/A")

    private fun assertSignatureSnapshot(raw: String) {
        var callback: OnHttpCallBack<ProfileData>? = null
        val loader = MiuixMyProfileTaskLoader { _, completion ->
            callback = completion
            MiuixMyProfileCancel {}
        }
        var result: MiuixMyProfileDetails? = null
        loader.load("101") { result = it }
        requireNotNull(callback).onSuccess(ProfileData().apply { uid = "101"; sign = raw })
        assertEquals("Presentation placeholders must not become editable account data", raw, result?.signature)
    }

    @Test fun structuredProfileFlagsNeverLeakRawJsonOrAssumeEveryFlagIsAMute() {
        var callback: OnHttpCallBack<ProfileData>? = null
        val loader = MiuixMyProfileTaskLoader { _, completion ->
            callback = completion
            MiuixMyProfileCancel {}
        }
        var result: MiuixMyProfileDetails? = null
        loader.load("101") { result = it }
        callback!!.onSuccess(ProfileData().apply {
            uid = "101"
            isMuted = true
            mutedTime = """{"0":123,"1":107,"9":"客户端皮肤"}"""
        })
        assertEquals("其他账号标记", result?.status)
        assertFalse(result?.status.orEmpty().contains("{"))
    }

    @Test fun snapshotsAreIndependentOfInPlaceUserMutationsAndRejectStaleSessions() {
        val user = User("101", "Before", "session-a").apply { avatarUrl = "before.png" }
        val snapshot = requireNotNull(user.toMiuixProfileOwner())

        user.nickName = "After"
        user.avatarUrl = "after.png"
        assertEquals("Before", snapshot.name)
        assertEquals("before.png", snapshot.avatarUrl)
        assertTrue(snapshot.sameSession(user.toMiuixProfileOwner()))
        user.cid = "session-new"
        assertFalse(snapshot.sameSession(user.toMiuixProfileOwner()))
        assertFalse(snapshot.sameSession(null))
        assertFalse(snapshot.sameSession(User("202", "B", "session-b").toMiuixProfileOwner()))
    }
}
