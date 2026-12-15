package gov.anzong.androidnga.activity.compose.drawer

import org.junit.Assert.*
import org.junit.Test

class MiuixMyProfileCacheTest {
    private val a = owner("101", "session-a")
    private val b = owner("202", "session-b")
    private fun owner(uid: String, session: String) = MiuixMyProfileOwner.create(uid, uid, null, session)!!
    private fun details(uid: String) = MiuixMyProfileDetails(uid, uid, null, "会员", "1", "2020", "0", "正常", "签名", null)

    @Test fun successRemainsReusableAcrossTheOldTtlBoundary() {
        var now = 0L
        val cache = MiuixMyProfileCache(monotonicClock = { now })
        val lease = cache.select(a)!!
        assertNull(cache.read(lease))
        val stored = cache.store(lease, details(a.uid))!!
        assertSame(stored, cache.read(lease)?.details)
        now = 59_999L
        assertSame(stored, cache.read(cache.select(owner(a.uid, "session-a"))!!)?.details)
        now = 60_000L
        assertSame(stored, cache.read(lease)?.details)
        assertTrue(cache.isCurrent(lease))
    }

    @Test fun accountSwitchPreservesOnlySuccessButRevokesOldRequestLease() {
        val cache = MiuixMyProfileCache()
        val oldA = cache.select(a)!!
        val storedA = cache.store(oldA, details(a.uid))
        val selectedB = cache.select(b)!!
        assertNull(cache.read(selectedB))
        assertFalse(cache.isCurrent(oldA))
        cache.store(selectedB, details(b.uid))
        val returnedA = cache.select(a)!!
        assertSame(storedA, cache.read(returnedA)?.details)
        assertNull(cache.store(oldA, details(a.uid).copy(name = "late")))
        assertSame(storedA, cache.read(returnedA)?.details)
    }

    @Test fun sameUidDifferentLoginNeverRevivesAnOlderLoginEvenIfCredentialIsReused() {
        val cache = MiuixMyProfileCache()
        val old = cache.select(a)!!
        cache.store(old, details(a.uid))
        val changed = cache.select(owner(a.uid, "rotated"))!!
        assertNull(cache.read(changed))
        assertNull(cache.store(old, details(a.uid)))
        cache.store(changed, details(a.uid).copy(name = "new login"))
        assertNull(cache.read(cache.select(a)!!))
    }

    @Test fun logoutClearsEveryAccountAndLateCallbacksCannotRepopulateTheSameCredentials() {
        val cache = MiuixMyProfileCache()
        val old = cache.select(a)!!
        cache.store(old, details(a.uid))
        val selectedB = cache.select(b)!!
        cache.store(selectedB, details(b.uid))
        assertNull(cache.select(null))
        assertNull(cache.store(old, details(a.uid)))
        assertNull(cache.read(cache.select(a)!!))
        assertNull(cache.read(cache.select(b)!!))
    }

    @Test fun editInvalidationRetiresTheResponseLeaseAndDoesNotStoreFailureOrWrongUid() {
        val cache = MiuixMyProfileCache()
        val original = cache.select(a)!!
        cache.store(original, details(a.uid))
        val refreshed = cache.invalidate(original)!!
        assertNull(cache.read(refreshed))
        assertNull(cache.store(original, details(a.uid)))
        assertNull(cache.store(refreshed, null))
        assertNull(cache.store(refreshed, details(b.uid)))
        assertNull(cache.read(refreshed))
        assertNotNull(cache.store(refreshed, details(a.uid)))
    }

    @Test fun guestIsNeverAValidCacheOwnerAndBackwardClockCannotExpireSuccess() {
        var now = 100L
        val cache = MiuixMyProfileCache(monotonicClock = { now })
        assertNull(cache.select(MiuixMyProfileOwner.anonymous()))
        val lease = cache.select(a)!!
        cache.store(lease, details(a.uid))
        now = 99L
        assertNotNull(cache.read(lease))
    }

    @Test fun originChangesAndPrivateContactFieldsNeverShareACachedSnapshot() {
        var origin: String? = "https://bbs.nga.cn"
        val cache = MiuixMyProfileCache(readOrigin = { origin })
        val first = cache.select(a)!!
        val stored = cache.store(first, details(a.uid).copy(email = "private-email", phone = "private-phone", ipLocation = "private-location"))!!
        assertEquals("暂无资料", stored.email); assertEquals("暂无资料", stored.phone); assertNull(stored.ipLocation)
        origin = "https://nga.178.com"
        assertNull(cache.read(first)); assertNull(cache.store(first, details(a.uid)))
        val changed = cache.select(a)!!
        assertNull(cache.read(changed)); assertFalse(first.sameGeneration(changed))
        origin = null
        assertNull(cache.select(a)); assertNull(cache.read(changed))
    }

    @Test fun storageIsBoundedAndDoesNotRetainRemovedAccounts() {
        val cache = MiuixMyProfileCache(maxEntries = 2)
        val c = owner("303", "session-c")
        for (owner in listOf(a, b, c)) cache.store(cache.select(owner)!!, details(owner.uid))
        assertNull(cache.read(cache.select(a)!!))
        cache.store(cache.select(b)!!, details(b.uid))
        cache.retainAccounts(listOf(a))
        assertNull(cache.read(cache.select(b)!!))
    }

    @Test fun cachedListsAreDefensiveSnapshotsAndCannotBeMutatedByTheCaller() {
        val forums = mutableListOf(MiuixMyProfileAdminForum("7", "论坛"))
        val reputations = mutableListOf(MiuixMyProfileReputation("威望", "1"))
        val cache = MiuixMyProfileCache()
        val lease = cache.select(a)!!
        val stored = cache.store(lease, details(a.uid).copy(adminForums = forums, reputations = reputations))!!
        forums.clear(); reputations.clear()
        assertEquals(1, stored.adminForums.size)
        assertEquals(1, stored.reputations.size)
        try {
            (stored.adminForums as MutableList).clear()
            fail("Cached forum lists must be immutable")
        } catch (_: UnsupportedOperationException) { }
        assertSame(stored, cache.read(lease)?.details)
    }

    @Test fun ownersAndCacheLeasesNeverRetainRawLoginCredentials() {
        val credential = "raw-login-test-value"
        val owner = owner("101", credential)
        val cache = MiuixMyProfileCache()
        val lease = cache.select(owner)!!
        assertFalse(owner.toString().contains(credential))
        assertFalse(lease.toString().contains(credential))
        val ownerStrings = owner.javaClass.declaredFields.filter { it.type == String::class.java }.map {
            it.isAccessible = true; it.get(owner)
        }
        val leaseStrings = lease.javaClass.declaredFields.filter { it.type == String::class.java }.map {
            it.isAccessible = true; it.get(lease)
        }
        assertFalse(ownerStrings.contains(credential))
        assertFalse(leaseStrings.contains(credential))
        assertTrue(owner.sameSession(owner("101", credential)))
        assertFalse(owner.sameSession(owner("101", "different")))
    }
}
