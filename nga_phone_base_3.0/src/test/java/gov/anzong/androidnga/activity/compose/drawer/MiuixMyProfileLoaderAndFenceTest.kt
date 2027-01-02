package gov.anzong.androidnga.activity.compose.drawer

import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileActionFence.Action
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Test
import sp.phone.common.User
import sp.phone.http.bean.AdminForumsData
import sp.phone.http.bean.ProfileData
import sp.phone.http.bean.ReputationData

class MiuixMyProfileLoaderAndFenceTest {
    private val a = MiuixMyProfileOwner.create("101", "A", null, "session-a")!!
    private val b = MiuixMyProfileOwner.create("202", "B", null, "session-b")!!

    private fun completeDto() = ProfileData().apply {
        uid = "101"
        userName = "服务器名字"
        avatarUrl = "https://example.test/avatar.png"
        emailAddress = "masked-email@test.invalid"
        phoneNumber = "masked-phone-value"
        memberGroup = "会员"
        postCount = "321"
        registerDate = "2020-01-02 03:04:05"
        money = "123456"
        frame = "15"
        ipLoc = "上海"
        sign = "[b]第一行[/b][url=https://example.test/sign]链接[/url][img]https://example.test/sign.png[/img]"
        adminForums = mutableListOf(AdminForumsData("-7", "站务管理测试"), AdminForumsData("414", "软件管理测试"))
        reputationEntryList = mutableListOf(ReputationData("版面关系甲", "17"), ReputationData("版面关系乙", "-3"))
    }

    private fun mapDto(dto: ProfileData): MiuixMyProfileDetails {
        var result: MiuixMyProfileDetails? = null
        val loader = MiuixMyProfileTaskLoader(scope = CoroutineScope(Dispatchers.Unconfined)) { query ->
            assertEquals("uid=101", query)
            Result.success(dto)
        }
        loader.load("101") { result = it }
        return requireNotNull(result)
    }

    @Test
    fun taskLoader_mapsAllFieldsFormatsMoneySanitizesFlagsAndCopiesCollectionsImmutably() {
        val dto = completeDto()
        val details = mapDto(dto)
        dto.adminForums?.clear()
        dto.reputationEntryList?.clear()

        assertEquals("101", details.uid)
        assertEquals("服务器名字", details.name)
        assertEquals("1.5", details.fame)
        assertEquals("masked-email@test.invalid", details.email)
        assertEquals("masked-phone-value", details.phone)
        assertEquals("12 金 · 34 银 · 56 铜", details.moneyLabel)
        assertEquals("上海", details.ipLocation)
        assertEquals(2, details.adminForums.size)
        assertEquals(2, details.reputations.size)
        assertEquals(dto.sign, details.signature)

        // Malformed & overflowing money.
        listOf("not-a-number", "", "N/A").forEach { raw ->
            val mapped = mapDto(completeDto().apply { money = raw })
            assertEquals(raw, mapped.money)
            assertEquals("0 金 · 0 银 · 0 铜", mapped.moneyLabel)
        }
        assertTrue(mapDto(completeDto().apply { money = "9".repeat(40) }).moneyLabel.endsWith("99 银 · 99 铜"))

        // Structured legacy flags never leak raw JSON; real mute time survives.
        val flagged = mapDto(completeDto().apply { isMuted = true; mutedTime = """{"0":123}""" })
        assertEquals("其他账号标记", flagged.status)
        assertNull(flagged.mutedTime)
        assertEquals("2026-01-01", mapDto(completeDto().apply { isMuted = true; mutedTime = "2026-01-01" }).mutedTime)

        // Signature preserves raw value verbatim for editor.
        listOf("", " \n\t ", "N/A").forEach { raw ->
            assertEquals(raw, mapDto(completeDto().apply { sign = raw }).signature)
        }

        // Fallbacks & query passthrough.
        val queries = mutableListOf<String>()
        var errorResult: MiuixMyProfileDetails? = details
        val deferred = CompletableDeferred<Result<ProfileData>>()
        val loader = MiuixMyProfileTaskLoader(scope = CoroutineScope(Dispatchers.Unconfined)) { q ->
            queries += q
            deferred.await()
        }
        loader.loadQuery("username=%D6%D0%CE%C4") { errorResult = it }
        assertEquals(listOf("username=%D6%D0%CE%C4"), queries)
        deferred.complete(Result.failure(IllegalStateException("offline")))
        assertNull(errorResult)

        // User snapshot is independent of subsequent mutations.
        val user = User("101", "Before", "session-a").apply { avatarUrl = "before.png" }
        val snap = requireNotNull(user.toMiuixProfileOwner())
        user.nickName = "After"; user.avatarUrl = "after.png"
        assertEquals("Before", snap.name)
        assertTrue(snap.sameSession(user.toMiuixProfileOwner()))
        user.cid = "rotated"
        assertFalse(snap.sameSession(user.toMiuixProfileOwner()))
    }

    @Test
    fun taskLoader_ownedLoadFencesGuestStaleOwnerWrongUidAndCredentialRotation() {
        var requests = 0
        val staleLoader = MiuixMyProfileTaskLoader(
            cache = MiuixMyProfileCache(),
            readOwner = { b },
            scope = CoroutineScope(Dispatchers.Unconfined),
        ) {
            requests++
            Result.failure(IllegalStateException("unexpected"))
        }
        var results = 0
        staleLoader.loadOwned(a) { assertNull(it); results++ }
        staleLoader.loadOwned(MiuixMyProfileOwner.anonymous()) { assertNull(it); results++ }
        assertEquals(0, requests)
        assertEquals(2, results)

        for (after in listOf<MiuixMyProfileOwner?>(b, null, MiuixMyProfileOwner.create(a.uid, "A", null, "rotated"))) {
            var owner: MiuixMyProfileOwner? = a
            val deferred = CompletableDeferred<Result<ProfileData>>()
            val cache = MiuixMyProfileCache()
            val loader = MiuixMyProfileTaskLoader(
                cache = cache,
                readOwner = { owner },
                scope = CoroutineScope(Dispatchers.Unconfined),
            ) { deferred.await() }
            val controller = MiuixMyProfileController(loader) {}
            controller.select(a); controller.load()
            owner = after
            deferred.complete(Result.success(ProfileData().apply { uid = a.uid; userName = "Late" }))
            assertNull(controller.state.details)
            assertNull(cache.read(cache.select(a)!!))
        }
    }

    @Test
    fun guestCacheIsBoundToTheCurrentGuestVisitOnly() {
        var state = MiuixMyProfileState()
        var owner: MiuixMyProfileOwner? = null
        val fence = MiuixMyProfileActionFence({ state }, { owner }).also { it.setHost(true, true) }
        val opened = mutableListOf<MiuixProfileLink>()
        fun links() = fence.bindHomeLinks(state) { opened += it }
        val first = links()
        MiuixProfileLink.entries.forEach(first)
        assertEquals(listOf(MiuixProfileLink.Cache), opened)
        opened.clear()
        fence.setHost(false, true)
        first(MiuixProfileLink.Cache)
        fence.setHost(true, true)
        first(MiuixProfileLink.Cache)
        val beforeLogin = links()
        owner = a
        beforeLogin(MiuixProfileLink.Cache)
        owner = null
        state = MiuixMyProfileState()
        beforeLogin(MiuixProfileLink.Cache)
        assertTrue(opened.isEmpty())
        links()(MiuixProfileLink.Cache)
        assertEquals(listOf(MiuixProfileLink.Cache), opened)
    }

    @Test
    fun homeLinksBelongToOneVisitEvenWhenTheOwnerDoesNotChange() {
        val state = MiuixMyProfileState(owner = a)
        val fence = MiuixMyProfileActionFence({ state }, { a }).also { it.setHost(true, true) }
        val opened = mutableListOf<MiuixProfileLink>()
        fun links() = fence.bindHomeLinks(state) { opened += it }
        for ((active, started) in listOf(false to true, true to false)) {
            val old = links()
            fence.setHost(active, started)
            old(MiuixProfileLink.Cache)
            fence.setHost(true, true)
            old(MiuixProfileLink.Favorites)
            assertTrue(opened.isEmpty())
            links()(MiuixProfileLink.Topics)
            assertEquals(listOf(MiuixProfileLink.Topics), opened)
            opened.clear()
        }
    }

    @Test
    fun actionFence_guardsActionsSelectionsAndOneShotEditTickets() {
        val baseDetails = MiuixMyProfileDetails("101", "A", null, "会员", "1", "2020", "1", "正常", "[b]s[/b]", null)
        var owner: MiuixMyProfileOwner? = a
        var state = MiuixMyProfileState(owner = a, details = baseDetails)
        val fence = MiuixMyProfileActionFence({ state }, { owner }).also { it.setHost(true, true) }

        // Action selection rules.
        val selfActions = MiuixMyProfileActionFence.selection(state)
        assertTrue(selfActions.containsAll(listOf(Action.AI, Action.TOPICS, Action.REPLIES, Action.AVATAR, Action.SIGNATURE)))
        assertFalse(Action.BLACKLIST in selfActions)
        assertEquals(listOf(Action.AVATAR, Action.BROWSER, Action.COPY, Action.REFRESH), MiuixMyProfileActionFence.selection(state.copy(details = null)))
        assertEquals(listOf(Action.BROWSER, Action.COPY), MiuixMyProfileActionFence.selection(state.copy(loading = true)))

        // Guarded closure fires for active owner and is revoked across host stop/leave/dispose/credential change.
        var calls = 0
        val activeClick = fence.guard(requireNotNull(fence.capture()), Action.TOPICS) { calls++ }
        activeClick()
        assertEquals(1, calls)

        val stoppedClick = fence.guard(requireNotNull(fence.capture()), Action.COPY) { calls++ }
        fence.setHost(true, false); stoppedClick()
        fence.setHost(true, true); stoppedClick()
        assertEquals(1, calls)

        // Signature & avatar tickets survive legitimate stop and are one-shot.
        val sigTicket = requireNotNull(fence.beginEdit(requireNotNull(fence.capture()), Action.SIGNATURE))
        assertTrue(fence.canSubmitSignature(sigTicket))
        fence.setHost(true, false)
        assertFalse(fence.canSubmitSignature(sigTicket))
        assertTrue(fence.acceptEdit(sigTicket, Action.SIGNATURE))
        assertFalse(fence.acceptEdit(sigTicket, Action.SIGNATURE))

        fence.setHost(true, true)
        val avatarTicket = requireNotNull(fence.beginEdit(requireNotNull(fence.capture()), Action.AVATAR))
        fence.setHost(true, false)
        assertFalse(fence.acceptEdit(avatarTicket, Action.SIGNATURE))
        assertTrue(fence.acceptEdit(avatarTicket, Action.AVATAR))
        assertFalse(fence.acceptEdit(avatarTicket, Action.AVATAR))

        // Credential rotation & dispose reject captured tickets/closures.
        fence.setHost(true, true)
        val ticketBeforeRotate = requireNotNull(fence.beginEdit(requireNotNull(fence.capture()), Action.AVATAR))
        owner = MiuixMyProfileOwner.create("101", "A", null, "rotated")
        assertFalse(fence.acceptEdit(ticketBeforeRotate, Action.AVATAR))
        fence.dispose()
        assertNull(fence.capture())
    }
}
