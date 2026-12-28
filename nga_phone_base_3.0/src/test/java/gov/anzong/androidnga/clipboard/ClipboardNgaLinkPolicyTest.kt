package gov.anzong.androidnga.clipboard

import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.fragment.app.FragmentActivity
import gov.anzong.androidnga.navigation.NgaRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ClipboardNgaLinkPolicyTest {
    @Test fun enabledPlainTextNgaLinksResolveToTypedRoutes() {
        val app = Robolectric.buildActivity(FragmentActivity::class.java).setup().get().application
        val clip = ClipData.newPlainText("copied link", "  https://bbs.nga.cn/read.php?tid=123456&pid=789  ")
        assertEquals(
            NgaRoute.ArticleReader(tid = 123456, pid = 789),
            ClipboardNgaLinkPolicy.routeFromClip(clip, enabled = true),
        )
    }

    @Test fun directLinkIntentsAreNotRepromptedAsClipboardLinks() {
        assertTrue(ClipboardNgaLinkPolicy.shouldInspect(Intent.ACTION_MAIN, hasData = false))
        assertFalse(ClipboardNgaLinkPolicy.shouldInspect(Intent.ACTION_VIEW, hasData = true))
        assertFalse(ClipboardNgaLinkPolicy.shouldInspect(Intent("android.nfc.action.NDEF_DISCOVERED").action, hasData = true))
    }

    @Test fun foregroundGateChecksOnceAndIgnoresConfigurationRecreation() {
        val gate = ClipboardForegroundEntryGate()
        assertTrue(gate.activityStarted())
        val firstEntry = requireNotNull(gate.claimEntry())
        assertNull(gate.claimEntry())
        assertFalse(gate.activityStarted()) // A child Activity is not a new app entry.
        assertFalse(gate.activityStopped(changingConfigurations = false))
        assertFalse(gate.activityStopped(changingConfigurations = true)) // Rotation preserves the active session.
        assertFalse(gate.activityStarted())
        assertTrue(gate.activityStopped(changingConfigurations = false)) // The app really left foreground.
        assertTrue(gate.activityStarted())
        val nextEntry = requireNotNull(gate.claimEntry())
        assertTrue(nextEntry > firstEntry)
    }

    @Test fun ignoreAmbiguousIdsAndInvalidRawTextBeforeTrimming() {
        val link = "https://bbs.nga.cn/read.php?tid=123"
        for (invalid in listOf("$link&tid=456", "$link&pid=-5", "$link\n", " ".repeat(4096) + link)) {
            assertNull(ClipboardNgaLinkPolicy.routeFromClip(ClipData.newPlainText("", invalid), enabled = true))
        }
        assertEquals(NgaRoute.TopicList(fid = -7), ClipboardNgaLinkPolicy.routeFromClip(
            ClipData.newPlainText("", "https://bbs.nga.cn/thread.php?fid=-7"), enabled = true))
    }

    @Test fun disabledForeignMultilineAndNonTextClipsAreIgnored() {
        val app = Robolectric.buildActivity(FragmentActivity::class.java).setup().get().application
        val nga = ClipData.newPlainText("copied link", "https://bbs.nga.cn/thread.php?fid=7")
        val foreign = ClipData.newPlainText("copied link", "https://bbs.nga.cn.evil.example/read.php?tid=1")
        val multiline = ClipData.newPlainText("copied notes", "copied from a note\nhttps://bbs.nga.cn/read.php?tid=1")
        val uriOnly = ClipData.newUri(app.contentResolver, "copied URI", Uri.parse("https://bbs.nga.cn/read.php?tid=1"))
        assertNull(ClipboardNgaLinkPolicy.routeFromClip(nga, enabled = false))
        assertNull(ClipboardNgaLinkPolicy.routeFromClip(foreign, enabled = true))
        assertNull(ClipboardNgaLinkPolicy.routeFromClip(multiline, enabled = true))
        assertNull(ClipboardNgaLinkPolicy.routeFromClip(uriOnly, enabled = true))
        assertNull(ClipboardNgaLinkPolicy.routeFromClip(null, enabled = true))
    }
}
