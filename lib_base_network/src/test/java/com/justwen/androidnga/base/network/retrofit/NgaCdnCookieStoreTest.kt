package com.justwen.androidnga.base.network.retrofit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaCdnCookieStoreTest {
    @Test
    fun storesOnlyC3vkPerHostAndHonorsExpiry() {
        var now = 1_000L
        val store = NgaCdnCookieStore { now }
        assertTrue(store.updateFrom("bbs.nga.cn", listOf(
            "lastvisit=1; Path=/",
            "C3VK=abc123; Max-Age=300; Path=/",
        )))
        assertEquals("C3VK=abc123", store.cookieHeader("bbs.nga.cn"))
        assertNull(store.cookieHeader("ngabbs.com"))
        now += 299_999L
        assertEquals("C3VK=abc123", store.cookieHeader("bbs.nga.cn"))
        now += 1L
        assertNull(store.cookieHeader("bbs.nga.cn"))
    }

    @Test
    fun ignoresUnrelatedInvalidAndImmediatelyExpiredCookies() {
        val store = NgaCdnCookieStore { 5_000L }
        assertFalse(store.updateFrom("bbs.nga.cn", listOf("lastvisit=1; Path=/", "C3VK=; Path=/")))
        assertFalse(store.updateFrom("bbs.nga.cn", listOf("C3VK=bad value; Path=/")))
        assertNull(store.cookieHeader("bbs.nga.cn"))
        assertFalse(store.updateFrom("bbs.nga.cn", listOf("C3VK=abc; Max-Age=0; Path=/")))
        assertNull(store.cookieHeader("bbs.nga.cn"))
    }

    @Test
    fun mergesAccountCookieWithChallengeWithoutDroppingOrDuplicating() {
        assertEquals(
            "ngaPassportUid=1; ngaPassportCid=c; C3VK=abc123",
            NgaCdnCookieStore.mergeCookieHeader("ngaPassportUid=1; ngaPassportCid=c", "C3VK=abc123"),
        )
        assertEquals(
            "ngaPassportUid=1; ngaPassportCid=c; C3VK=abc123",
            NgaCdnCookieStore.mergeCookieHeader(
                "ngaPassportUid=1; C3VK=old; ngaPassportCid=c",
                "C3VK=abc123",
            ),
        )
        assertEquals("C3VK=abc123", NgaCdnCookieStore.mergeCookieHeader("", "C3VK=abc123"))
        assertEquals("ngaPassportUid=1", NgaCdnCookieStore.mergeCookieHeader("ngaPassportUid=1", null))
        assertNull(NgaCdnCookieStore.mergeCookieHeader(null, null))
    }

    @Test
    fun scopesHostsAndChallengePaths() {
        for (host in listOf("bbs.nga.cn", "bbs.ngacn.cc", "nga.178.com", "nga.donews.com", "ngabbs.com")) {
            assertTrue(host, NgaCdnCookieStore.isNgaHost(host))
        }
        assertFalse(NgaCdnCookieStore.isNgaHost("example.com"))
        for (path in listOf("/read.php", "/thread.php", "/forum.php")) assertTrue(path, NgaCdnCookieStore.isChallengePath(path))
        assertFalse(NgaCdnCookieStore.isChallengePath("/nuke.php"))
    }
}
