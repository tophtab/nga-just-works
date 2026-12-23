package sp.phone.profile

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import sp.phone.http.bean.AdminForumsData
import sp.phone.http.bean.ProfileData
import sp.phone.http.bean.ReputationData
import sp.phone.ui.profile.ProfileActionOrder
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class ProfileCacheAndSessionTest {
    @get:Rule val tempDir = TemporaryFolder()
    private val origin = "https://bbs.nga.cn"

    private fun key(uid: String, org: String = origin, cid: String = "session-$uid") =
        ProfileCacheStore.identityKey(org, uid, cid)!!

    private fun profile(uid: String, sign: String = "sig-$uid") = ProfileData().apply {
        this.uid = uid; userName = "user-$uid"; this.sign = sign
        avatarUrl = "https://example.invalid/a.png"; money = "1234"; frame = "25"
        emailAddress = "private-email@example.invalid"; phoneNumber = "private-phone"
        memberGroup = "member"; postCount = "17"; registerDate = "2001-01-01"
        isMuted = true; mutedTime = "muted-time"; ipLoc = "private-loc"
        adminForums = mutableListOf(AdminForumsData("414", "board"))
        reputationEntryList = mutableListOf(ReputationData("rep", "12"))
    }

    private fun blockDisk(): CountDownLatch {
        val disk = ProfileDataCache::class.java.getDeclaredField("DISK").apply { isAccessible = true }.get(null) as ExecutorService
        val started = CountDownLatch(1); val release = CountDownLatch(1)
        disk.submit { started.countDown(); try { release.await(5, TimeUnit.SECONDS) } catch (_: InterruptedException) { Thread.currentThread().interrupt() } }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        return release
    }

    private fun restore(cache: ProfileDataCache, uid: String): ProfileData? {
        val ref = AtomicReference<ProfileData?>(); val latch = CountDownLatch(1)
        cache.restorePersistent(uid, key(uid)) { ref.set(it); latch.countDown() }
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        return ref.get()
    }

    @Test
    fun cache_generationsOriginsTargetIsolationAndDefensiveCopies() {
        val now = AtomicLong(1_000L)
        val cache = ProfileDataCache({ now.get() }, 300_000L)
        var login = cache.onAccountChanged("https://bbs.nga.cn/", "101")!!
        val src = profile("101")
        val firstReq = cache.beginRequest("uid=101", true)
        assertTrue(cache.put(firstReq, src))
        src.sign = "mutated"; src.adminForums!!.clear(); now.addAndGet(600_000L)
        val snap = cache.get(login, "101")!!
        assertEquals("sig-101", snap.sign); assertEquals(1, snap.adminForums!!.size)
        assertNull(snap.emailAddress); assertNull(snap.phoneNumber); assertNull(snap.ipLoc)
        snap.sign = "mutated-read"
        assertEquals("sig-101", cache.get(login, "101")!!.sign)
        assertFalse(login.toString().contains("101") || firstReq.toString().contains("101"))

        val r1 = cache.beginRequest("uid=101", true); val r2 = cache.beginRequest("uid=101", true)
        assertTrue(cache.put(r2, profile("101", "latest")))
        assertFalse(cache.put(r1, profile("101", "stale")))
        assertEquals("latest", cache.get(login, "101")!!.sign)
        val beforeInv = cache.beginRequest("uid=101", true)
        cache.invalidate(login)
        assertNull(cache.get(login, "101")); assertFalse(cache.put(beforeInv, profile("101")))
        assertTrue(cache.put(cache.beginRequest("username=user-101", true), profile("101")))
        val retired = cache.beginRequest("uid=101", true).also { cache.retire(it) }
        assertFalse(cache.isCurrent(retired) || cache.put(retired, profile("101")))

        val foreign = ProfileDataCache({ now.get() }, 300_000L).apply { onAccountChanged("https://bbs.nga.cn/", "101") }
        assertFalse(cache.put(foreign.beginRequest("uid=101", true), profile("101")))
        for (nonSelf in listOf("202", "-101")) {
            val req = cache.beginRequest("uid=$nonSelf", false)
            assertTrue(cache.accepts(req, nonSelf)); assertFalse(cache.put(req, profile(nonSelf)))
        }
        assertFalse(cache.put(cache.beginRequest("uid=101", true), profile("202")))
        assertTrue(ProfileDataCache.isSelfTarget("uid=101", "101", "u%201"))
        assertTrue(ProfileDataCache.isSelfTarget("username=u%201", "101", "u%201"))
        for (bad in listOf(null, "", "uid=0101", "uid=101&x=1", "username=u 1", "uid=202")) assertFalse(ProfileDataCache.isSelfTarget(bad, "101", "u%201"))
        for (badUid in listOf(null, "", "0", "-1", "001", "2147483648", "abc")) assertNull(cache.onAccountChanged("https://bbs.nga.cn/", badUid))

        login = cache.onAccountChanged("https://bbs.nga.cn/", "101")!!
        val gen = cache.generation()
        assertTrue(cache.put(cache.beginRequest("uid=101", true), profile("101")))
        val oldReq = cache.beginRequest("uid=101", true)
        cache.onAccountChanged("https://bbs.nga.cn/", "202")
        val back = cache.onAccountChanged("https://bbs.nga.cn/", "101")!!
        assertFalse(cache.isSameLoginGeneration(gen))
        assertNull(cache.get(login, "101")); assertNotNull(cache.get(back, "101"))
        assertFalse(cache.put(oldReq, profile("101")))
        cache.onAccountChanged("https://nga.178.com/", "101")
        assertNull(cache.get(cache.login, "101"))
        for (badOrigin in listOf(null, "https://example.invalid/", "https://user@bbs.nga.cn/", "file:///bbs.nga.cn")) assertNull(cache.onAccountChanged(badOrigin, "101"))
    }

    @Test
    fun cache_persistenceHeldAccountsClearFencingAndRotation() {
        val dir = tempDir.newFolder("persist")
        val ids = mutableMapOf("101" to key("101"), "202" to key("202"))
        fun newOwner(uid: String) = ProfileDataCache({ 0L }, 1L).apply { syncHeldAccounts(dir, ids); onAccountChanged(origin, uid, "session-$uid") }

        val first = newOwner("101")
        assertTrue(first.put(first.beginRequest("uid=101", true), profile("101")))
        assertTrue(first.put(first.beginOwnedRequest("uid=202", "202", key("202")), profile("202")))
        ProfileDataCache.awaitDiskIdle()
        val restarted = newOwner("101")
        assertNull(restarted.get(restarted.login, "101"))
        val hit101 = restore(restarted, "101")!!
        assertEquals("sig-101", hit101.sign); assertNull(hit101.phoneNumber)
        assertEquals("user-202", restore(restarted, "202")!!.userName)
        assertNull(restarted.getOwned("202", key("101")))

        // Removing unrelated held account preserves selected account's in-flight read and request.
        val activeRead = newOwner("101"); ProfileDataCache.awaitDiskIdle()
        val ownReq = activeRead.beginRequest("uid=101", true)
        val readRef = AtomicReference<ProfileData?>(); val readDone = CountDownLatch(1)
        var release = blockDisk()
        try {
            activeRead.restorePersistent("101", key("101")) { readRef.set(it); readDone.countDown() }
            activeRead.syncHeldAccounts(dir, mapOf("101" to key("101")))
            assertTrue(activeRead.isCurrent(ownReq))
        } finally { release.countDown() }
        assertTrue(readDone.await(5, TimeUnit.SECONDS)); assertNotNull(readRef.get())

        // Clear fences queued writes and delayed disk reads.
        val fenced = newOwner("101"); ProfileDataCache.awaitDiskIdle()
        val lateReq = fenced.beginRequest("uid=101", true)
        val staleRead = AtomicReference<ProfileData?>(); val staleDone = CountDownLatch(1)
        release = blockDisk()
        try {
            assertTrue(fenced.put(fenced.beginRequest("uid=101", true), profile("101")))
            fenced.restorePersistent("101", key("101")) { staleRead.set(it); staleDone.countDown() }
            ProfileCacheStore.clearAllFiles(dir)
            assertNull(fenced.get(fenced.login, "101")); assertFalse(fenced.put(lateReq, profile("101")))
        } finally { release.countDown() }
        assertTrue(staleDone.await(5, TimeUnit.SECONDS)); assertNull(staleRead.get())
        ProfileDataCache.awaitDiskIdle(); assertNull(restore(fenced, "101"))

        // Rapid logout+relogin never revives pre-logout file; credential rotation prunes old file.
        val rot = newOwner("101")
        assertTrue(rot.put(rot.beginRequest("uid=101", true), profile("101"))); ProfileDataCache.awaitDiskIdle()
        release = blockDisk()
        try {
            rot.syncHeldAccounts(dir, emptyMap()); rot.onAccountChanged(origin, null, null)
            rot.syncHeldAccounts(dir, ids); rot.onAccountChanged(origin, "101", "session-101")
        } finally { release.countDown() }
        ProfileDataCache.awaitDiskIdle(); assertNull(restore(rot, "101"))
        assertTrue(rot.put(rot.beginRequest("uid=101", true), profile("101"))); ProfileDataCache.awaitDiskIdle()
        rot.syncHeldAccounts(dir, mapOf("101" to key("101", cid = "rotated"), "202" to key("202")))
        rot.onAccountChanged(origin, "101", "rotated"); ProfileDataCache.awaitDiskIdle()
        assertNull(ProfileCacheStore(dir).load("101", key("101")))
    }

    @Test
    fun store_whitelistIsolationCorruptionSymlinksAndClearEpoch() {
        val cacheDir = tempDir.newFolder("store-cache")
        val store = ProfileCacheStore(cacheDir)
        val s101 = ProfileCacheStore.ProfileSummary.fromProfileData(profile("101").apply { mutedTime = """{"phone":"secret-flag"}""" }, key("101"))!!
        val s202 = ProfileCacheStore.ProfileSummary.fromProfileData(profile("202"), key("202"))!!
        assertTrue(store.save(s101) && store.save(s202))
        assertEquals("[账号标记]", store.load("101", key("101"))!!.mutedTime)
        val raw = File(cacheDir, "own-profiles-v1/${key("101")}.bin").readBytes().toString(StandardCharsets.ISO_8859_1)
        assertFalse(raw.contains("private-email") || raw.contains("private-phone") || raw.contains("secret-flag"))
        assertNull(store.load("202", key("101"))); assertNull(store.load("101", key("101", org = "https://nga.178.com"))); assertNull(store.load("../202", key("202")))
        assertNull(ProfileCacheStore.ProfileSummary.fromProfileData(ProfileData().apply { uid = "101" }, key("101")))
        assertNull(ProfileCacheStore.ProfileSummary.fromProfileData(profile("101", "x".repeat(20_000)), key("101")))

        store.retainIdentities(setOf(key("202")), ProfileCacheStore.captureEpoch())
        assertNull(store.load("101", key("101"))); assertNotNull(store.load("202", key("202")))
        val corrupt = File(cacheDir, "own-profiles-v1/${key("101")}.bin").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertNull(store.load("101", key("101"))); assertFalse(corrupt.exists())

        val sibling = File(cacheDir, "author-locations-v1/keep.json").apply { parentFile.mkdirs(); createNewFile() }
        val dangling = Files.createSymbolicLink(File(cacheDir, "own-profiles-v1/dangling").toPath(), File(tempDir.root, "absent").toPath())
        val epochBefore = ProfileCacheStore.captureEpoch()
        val cleared = AtomicInteger(); val clearer = Runnable { cleared.incrementAndGet() }
        ProfileCacheStore.registerMemoryClearer(clearer)
        try { ProfileCacheStore.clearAllFiles(cacheDir) } finally { ProfileCacheStore.unregisterMemoryClearer(clearer) }
        assertEquals(1, cleared.get()); assertTrue(sibling.exists()); assertFalse(Files.exists(dangling, LinkOption.NOFOLLOW_LINKS))
        assertFalse(store.saveIfEpoch(s202, epochBefore))

        val linkedCache = tempDir.newFolder("linked-cache"); val outside = tempDir.newFolder("outside")
        val keep = File(outside, "keep").apply { createNewFile() }
        Files.createSymbolicLink(File(linkedCache, "own-profiles-v1").toPath(), outside.toPath())
        val linkedStore = ProfileCacheStore(linkedCache)
        assertFalse(linkedStore.save(s101)); assertNull(linkedStore.load("101", key("101")))
        ProfileCacheStore.clearAllFiles(linkedCache); assertTrue(keep.exists())
    }

    @Test
    fun ownedTaskAndActionOrderContracts() {
        val req = ProfileOwnedTask.buildRequest("https://bbs.nga.cn/", "202", "held-cid")!!
        assertEquals("ngaPassportUid=202; ngaPassportCid=held-cid", req.header("Cookie"))
        assertEquals("https://bbs.nga.cn/nuke.php?__lib=ucp&__act=get&lite=js&noprefix&uid=202", req.url.toString())
        assertNull(ProfileOwnedTask.buildRequest("https://example.invalid/", "202", "held-cid"))
        assertNull(ProfileOwnedTask.buildRequest(origin, "202", "cid; uid=1"))
        val parsed = ProfileOwnedTask.parse("""window.script_muti_get_var_store={"data":{"0":{"uid":"202","username":"Held","posts":"7","money":"123","regdate":"2001","email":"e@x","phone":"p","group":"m","fame":"25","sign":"s","verified":0,"muteTime":"0","reputation":{"0":{"0":"R","1":"12"}},"adminForums":{"414":"b"}}}}/*${'$'}js${'$'}*/""")!!
        assertEquals("202", parsed.uid); assertEquals("p", parsed.phoneNumber)
        assertNull(ProfileCacheStore.ProfileSummary.fromProfileData(parsed, key("202"))!!.toProfileData().phoneNumber)
        assertNull(ProfileOwnedTask.parse("""{"data":{"0":{"uid":"001","username":"Bad"}}}"""))
        assertThrows(IllegalArgumentException::class.java) { ProfileOwnedTask.parse("<html>denied</html>") }

        val selfInput = listOf("BLACKLIST", "AI", "TOPICS", "REPLIES", "AVATAR", "BROWSER", "COPY", "REFRESH")
        assertEquals(listOf("TOPICS", "REPLIES", "AVATAR", "REFRESH", "BROWSER", "COPY", "AI", "BLACKLIST"), ProfileActionOrder.ordered(selfInput, true) { it })
        assertEquals("BLACKLIST", selfInput[0])
        assertEquals(listOf("TOPICS", "REPLIES", "MESSAGE", "AI", "BROWSER", "COPY", "REFRESH", "BLACKLIST"), ProfileActionOrder.ordered(listOf("AI", "MESSAGE", "BLACKLIST", "TOPICS", "REPLIES", "BROWSER", "COPY", "REFRESH"), false) { it })
        assertEquals(listOf("REFRESH", "BROWSER", "COPY"), ProfileActionOrder.ordered(listOf("COPY", "BROWSER", "REFRESH"), true) { it })
    }
}
