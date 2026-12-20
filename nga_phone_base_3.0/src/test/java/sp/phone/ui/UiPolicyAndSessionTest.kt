package sp.phone.ui

import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.post.PostAccountChoiceSession
import gov.anzong.androidnga.ui.miuix.SettingsDialogSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import sp.phone.common.OwnedNotificationBadge
import sp.phone.common.VersionUpgradeHelper
import sp.phone.ui.fragment.dialog.InputDialogPolicy
import sp.phone.ui.scroll.FabScrollController
import sp.phone.view.LoadingTipCatalog

class UiPolicyAndSessionTest {

    @Test
    fun loadingTipsFabScrollInputPolicyAndImageMigration() {
        assertFalse(R.string.loading_tip_ai_feature in LoadingTipCatalog.eligibleTips(false))
        assertTrue(R.string.loading_tip_ai_feature in LoadingTipCatalog.eligibleTips(true))
        assertTrue(LoadingTipCatalog.isAiSettingsEntry("pref_ai_settings", "sp.phone.ui.fragment.SettingsAiFragment") { it == "sp.phone.ui.fragment.SettingsAiFragment" })
        assertFalse(LoadingTipCatalog.isAiSettingsEntry("pref_ai_settings", "sp.phone.ui.fragment.SettingsAiFragment") { false })
        assertFalse(LoadingTipCatalog.isAiSettingsEntry("pref_ai_settings", "sp.phone.ui.fragment.SettingsLabFragment") { true })
        assertFalse(LoadingTipCatalog.isAiSettingsEntry("other", "sp.phone.ui.fragment.SettingsAiFragment") { true })

        // FabScrollController
        val page = Any(); val flips = mutableListOf<Boolean>()
        val fab = FabScrollController(true) { flips += it }.apply { setOwner(page) }
        fab.onScroll(page, 100f, true, false, false); assertTrue(fab.isVisible() && flips.isEmpty())
        fab.setEnabled(true)
        fab.onScroll(page, 100f, false, false, false); fab.onScroll(page, 100f, true, false, true)
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 10f)) fab.onScroll(page, bad, true, false, false)
        repeat(20) { fab.onScroll(page, 10f, true, false, false) }
        assertTrue(fab.isVisible())
        fab.onScroll(page, 10.01f, true, false, false); assertFalse(fab.isVisible())
        repeat(20) { fab.onScroll(page, -10f, true, false, false) }; assertFalse(fab.isVisible())
        fab.onScroll(page, -10.01f, true, false, false); assertEquals(listOf(false, true), flips)

        fab.onScroll(page, 11f, true, false, false); fab.onScroll(page, 0f, false, true, false); assertTrue(fab.isVisible())
        fab.onScroll(page, 11f, true, false, false); fab.setEnabled(false); assertTrue(fab.isVisible())
        fab.setEnabled(true); fab.onScroll(page, 11f, true, false, false)
        val next = Any(); fab.setOwner(next); assertTrue(fab.isVisible())
        fab.onScroll(page, 100f, true, false, false); assertTrue(fab.isVisible())
        fab.onScroll(next, 11f, true, false, false); assertFalse(fab.isVisible())
        val n = flips.size; fab.close(); fab.setEnabled(false); fab.reset(); fab.onScroll(next, -50f, true, true, false)
        assertEquals(n, flips.size)

        val absentFlips = mutableListOf<Boolean>()
        val absent = FabScrollController(false) { absentFlips += it }.apply { setOwner(page); setEnabled(true) }
        absent.onScroll(page, -100f, true, true, false); absent.reset()
        assertTrue(!absent.isVisible() && absentFlips.isEmpty())

        // InputDialogPolicy & VersionUpgradeHelper
        assertFalse(InputDialogPolicy.isCommentLengthValid(null) || InputDialogPolicy.isCommentLengthValid("abcde") || InputDialogPolicy.isCommentLengthValid("中".repeat(651)))
        assertTrue(InputDialogPolicy.isCommentLengthValid("abcdef") && InputDialogPolicy.isCommentLengthValid("      ") && InputDialogPolicy.isCommentLengthValid("😀😀😀") && InputDialogPolicy.isCommentLengthValid("中".repeat(650)))
        assertEquals(listOf(1, 20, 0, 2, Int.MAX_VALUE), listOf(InputDialogPolicy.parseJump("1", 1, 20), InputDialogPolicy.parseJump("20", 1, 20), InputDialogPolicy.parseJump("0", 0, 0), InputDialogPolicy.parseJump(" 002 ", 1, 20), InputDialogPolicy.parseJump("2147483647", 0, Int.MAX_VALUE)))
        for (bad in listOf(null, "", " ", "-", "-1", "+1", "1.0", "1a", "1\n2", "一", "２", "0", "21")) assertNull(bad, InputDialogPolicy.parseJump(bad, 1, 20))
        assertNull(InputDialogPolicy.parseJump("2147483648", 0, Int.MAX_VALUE)); assertNull(InputDialogPolicy.parseJump("0", 2, 1))

        assertNull(VersionUpgradeHelper.migrateImageDomainModeValue(null, false))
        assertEquals(listOf("0", "2", "3", "0", "0", "0", "2", "3"), listOf(
            VersionUpgradeHelper.migrateImageDomainModeValue("0", false), VersionUpgradeHelper.migrateImageDomainModeValue("1", false),
            VersionUpgradeHelper.migrateImageDomainModeValue("2", false), VersionUpgradeHelper.migrateImageDomainModeValue("bad", false),
            VersionUpgradeHelper.migrateImageDomainModeValue("3", false), VersionUpgradeHelper.migrateImageDomainModeValue("", false),
            VersionUpgradeHelper.migrateImageDomainModeValue("2", true), VersionUpgradeHelper.migrateImageDomainModeValue("3", true),
        ))
    }

    @Test
    fun notificationBadgeAndDialogChoiceSessionsEnforceOwnershipAndSingleShot() {
        val b = OwnedNotificationBadge().apply { select("101", "fixture-cookie-a") }
        assertTrue(b.success(b.begin(), 8) && b.count() == 8 && b.success(b.begin(), 0) && b.success(b.begin(), -1) && b.count() == 0)
        b.success(b.begin(), 8)
        val pending = b.begin()!!; b.select("101", "fixture-cookie-a")
        assertTrue(b.success(pending, 9) && b.count() == 9)
        val failed = b.begin()!!
        assertTrue(b.error(failed) && b.count() == 9 && !b.success(failed, 100))
        val older = b.begin()!!; val latest = b.begin()!!
        assertTrue(!b.success(older, 100) && b.success(latest, 5) && !b.success(latest, 6))
        val oldA = b.begin()!!; b.select("202", "fixture-cookie-b"); assertEquals(0, b.count())
        val oldB = b.begin()!!; b.select("101", "fixture-cookie-a")
        assertFalse(b.success(oldA, 8) || b.success(oldB, 10))
        val pre = b.begin()!!; b.select("101", "fixture-cookie-new")
        assertFalse(b.success(pre, 8)); assertEquals("fixture-cookie-new", b.begin()!!.cookie())
        val beforeClear = b.begin()!!; b.clear(); assertTrue(b.count() == 0 && !b.success(beforeClear, 99))
        val foreign = OwnedNotificationBadge().apply { select("101", "fixture-cookie-new") }
        val req = b.begin()!!
        assertFalse(foreign.success(req, 8) || req.toString().contains("fixture-cookie") || b.toString().contains("fixture-cookie"))
        b.select(null, null); assertNull(b.begin()); assertFalse(b.success(req, 1))

        // SettingsDialogSession
        var attempts = 0; val longText = "  第一行\r\n\tsecond 😀  ".repeat(50)
        val inv = SettingsDialogSession("saved", 2, { _, _ -> attempts++; false }, { fail() }).apply { text = longText }
        assertFalse(inv.confirm()); assertTrue(inv.isOpen && inv.text == longText && inv.selectedOption == 2 && attempts == 1)

        var confirmed = 0
        val ok = SettingsDialogSession("", 0, { t, _ -> confirmed++; assertEquals("val", t); true }, { fail() }).apply { text = "val" }
        assertTrue(ok.confirm() && !ok.confirm() && !ok.cancel() && !ok.isOpen && confirmed == 1 && ok.text == "")

        var canceled = 0
        val can = SettingsDialogSession("", 3, { _, _ -> fail(); false }, { canceled++ }).apply { text = "secret" }
        assertTrue(can.cancel() && !can.cancel())
        can.text = "late"; can.selectedOption = 1
        assertEquals(Triple(1, "", 3), Triple(canceled, can.text, can.selectedOption))

        // PostAccountChoiceSession
        val s = PostAccountChoiceSession(2)
        assertFalse(s.choose(-1) { fail() } || s.choose(2) { fail() })
        s.finishDismiss { fail() }
        var p = 0
        assertTrue(s.choose(1) { idx -> assertEquals(1, idx); p++; assertFalse(s.choose(0) { fail() }) })
        assertTrue(!s.isOpen && !s.choose(0) { p++ } && p == 1)

        val d = PostAccountChoiceSession(2)
        assertTrue(d.requestDismiss() && !d.requestDismiss() && !d.choose(0) { fail() })
        var cleanups = 0; d.finishDismiss { cleanups++ }; d.finishDismiss { cleanups++ }; assertEquals(1, cleanups)
        assertFalse(PostAccountChoiceSession(0).choose(0) { fail() })
        assertTrue(PostAccountChoiceSession(0).requestDismiss())
    }
}
