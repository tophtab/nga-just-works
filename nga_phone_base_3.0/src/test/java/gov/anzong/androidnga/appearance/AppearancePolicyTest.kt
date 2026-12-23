package gov.anzong.androidnga.appearance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.common.Constants

class AppearancePolicyTest {

    private open class FakePort : AppearanceExitSequence.Port {
        val events = mutableListOf<String>()
        var safe = true; var aliasOk = true; var animation: Runnable? = null
        override fun exitStarted() { events += "start" }
        override fun animate(done: Runnable) { events += "animate"; animation = done }
        override fun closeOriginTask() { events += "close-origin" }
        override fun applySavedStyle() { events += "apply-style" }
        override fun canSyncAliases() = safe
        override fun syncAliases(): Boolean { events += "sync"; return aliasOk }
        override fun exitFinished() { events += "finished" }
    }

    @Test
    fun exitSequenceOrdersStagesDeduplicatesCallbacksAndHandlesDeferral() {
        val p = FakePort(); val s = AppearanceExitSequence(p)
        s.request(listOf("main", "settings")); s.request(listOf("ignored"))
        assertEquals(listOf("start", "animate"), p.events)
        p.animation!!.run(); p.animation!!.run()
        s.destroyed("settings"); assertFalse("sync" in p.events)
        s.destroyed("main"); s.destroyed("main")
        assertEquals(listOf("start", "animate", "close-origin", "apply-style", "sync", "finished"), p.events)
        assertFalse(s.isExiting)

        // Early destruction before animation completes
        val pEarly = FakePort(); val sEarly = AppearanceExitSequence(pEarly)
        sEarly.request(listOf("s")); sEarly.destroyed("s"); pEarly.animation!!.run()
        assertEquals(1, pEarly.events.count { it == "apply-style" })

        // Deferred alias sync cannot fire during next exit; failed sync stays pending until verified
        val pDef = FakePort().apply { safe = false }; val sDef = AppearanceExitSequence(pDef)
        sDef.request(listOf("c")); pDef.animation!!.run(); sDef.destroyed("c")
        assertTrue(sDef.hasPendingAliases() && !sDef.isExiting && "sync" !in pDef.events)
        sDef.request(listOf("m")); pDef.safe = true; sDef.retryAliasesWhenSafe()
        assertFalse("sync" in pDef.events)
        pDef.animation!!.run(); sDef.destroyed("m"); sDef.retryAliasesWhenSafe()
        assertEquals(2 to 1, pDef.events.count { it == "apply-style" } to pDef.events.count { it == "sync" })

        val pFail = FakePort().apply { aliasOk = false }; val sFail = AppearanceExitSequence(pFail)
        sFail.request(listOf("s")); pFail.animation!!.run(); sFail.destroyed("s")
        assertTrue(sFail.hasPendingAliases())
        pFail.aliasOk = true; sFail.retryAliasesWhenSafe()
        assertFalse(sFail.hasPendingAliases())
        assertEquals(2, pFail.events.count { it == "sync" })
    }

    @Test
    fun exitSequenceHandlesDeadlinesAndPortExceptions() {
        val pre = FakePort(); val sPre = AppearanceExitSequence(pre)
        sPre.request(listOf("s")); sPre.timeout(); pre.animation!!.run(); sPre.destroyed("s")
        assertFalse("close-origin" in pre.events || "apply-style" in pre.events || "sync" in pre.events)

        val post = FakePort(); val sPost = AppearanceExitSequence(post)
        sPost.request(listOf("main", "s")); post.animation!!.run(); sPost.timeout()
        assertFalse(sPost.isExiting || "apply-style" in post.events)
        sPost.request(listOf("new")); sPost.destroyed("s"); assertFalse("apply-style" in post.events)
        sPost.destroyed("main"); sPost.destroyed("main"); post.animation!!.run()
        assertEquals(listOf(1, 1, 1, 1), listOf("close-origin", "apply-style", "sync", "finished").map { k -> post.events.count { it == k } })

        val failClose = object : FakePort() { override fun closeOriginTask() = error("denied") }
        val sFC = AppearanceExitSequence(failClose)
        sFC.request(listOf("s")); failClose.animation!!.run(); sFC.timeout(); sFC.destroyed("s")
        assertFalse(sFC.isExiting || "apply-style" in failClose.events || "sync" in failClose.events)

        val failClean = object : FakePort() { override fun exitFinished() = error("gone") }
        val sClean = AppearanceExitSequence(failClean)
        sClean.request(listOf("s")); failClean.animation!!.run(); sClean.destroyed("s")
        assertFalse(sClean.isExiting)
    }

    @Test
    fun recommendationPolicyTruthTableAndSingleClaimPerProcess() {
        for (restored in listOf(false, true)) for (miuix in listOf(false, true)) for (dismissed in listOf(false, true)) {
            val policy = MiuixRecommendationPolicy()
            assertEquals(!restored && !miuix && !dismissed, policy.onMainCreated(restored, miuix, dismissed))
            assertFalse(policy.onMainCreated(false, false, false) || policy.onMainCreated(true, false, false))
        }
        for (miuix in listOf(false, true)) for (dismissed in listOf(false, true)) for (exiting in listOf(false, true)) {
            assertEquals(!miuix && !dismissed && !exiting, MiuixRecommendationPolicy.isEligible(miuix, dismissed, exiting))
        }
    }

    @Test
    fun normalizeUiStyleSupportsClassicMiuixAndExpressive() {
        listOf(
            "classic" to Constants.UI_STYLE_CLASSIC,
            "miuix" to Constants.UI_STYLE_MIUIX,
            "expressive" to Constants.UI_STYLE_EXPRESSIVE,
            null to Constants.UI_STYLE_DEFAULT,
            "" to Constants.UI_STYLE_DEFAULT,
            "unknown" to Constants.UI_STYLE_DEFAULT,
        ).forEach { (raw, expected) ->
            assertEquals(expected, Constants.normalizeUiStyle(raw))
        }
    }
}
