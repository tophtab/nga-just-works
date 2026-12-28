package gov.anzong.androidnga.clipboard

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.DialogInterface
import android.content.Intent
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import gov.anzong.androidnga.activity.ArticleListActivity
import gov.anzong.androidnga.activity.BaseActivity
import gov.anzong.androidnga.arouter.AppRouterRegistry
import sp.phone.param.ParamKey
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ClipboardPromptLifecycleTest {
    class Screen : BaseActivity()

    @Test fun newEntryPromptsByDefaultAndStoppingRetiresTheOldWindow() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        val key = PreferenceKey.KEY_CLIPBOARD_NGA_LINK
        val prefs = PreferenceUtils.getDefaultPreferences()
        val old = prefs.all[key] as? Boolean
        val callbacks = ClipboardNgaLinkPromptController()
        val clip = requireNotNull(app.getSystemService(ClipboardManager::class.java))
        fun idle() = shadowOf(Looper.getMainLooper()).idle()
        prefs.edit().remove(key).commit()
        app.registerActivityLifecycleCallbacks(callbacks)
        try {
            clip.setPrimaryClip(ClipData.newPlainText("", "https://bbs.nga.cn/read.php?tid=345"))
            Robolectric.buildActivity(Screen::class.java, Intent(Intent.ACTION_MAIN)).setup().use { owner ->
                val screen = owner.get()
                owner.windowFocusChanged(true)
                idle()
                val first = ShadowDialog.getLatestDialog()
                assertTrue("Prompt missing on a fresh install", first is AlertDialog && first.isShowing)
                owner.pause().stop()
                assertFalse(first.isShowing)
                // Robolectric performs onStart inside restart() on this SDK.
                owner.restart().resume().visible().windowFocusChanged(true)
                idle()
                val second = ShadowDialog.getLatestDialog() as AlertDialog
                assertTrue(second !== first && second.isShowing)
                second.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
                idle()
                assertFalse(second.isShowing)
                assertEquals(null, shadowOf(screen).nextStartedActivity)
                prefs.edit().putBoolean(key, false).commit()
                owner.pause().stop().restart().resume().visible().windowFocusChanged(true)
                idle()
                assertFalse(ShadowDialog.getLatestDialog().isShowing)
                prefs.edit().putBoolean(key, true).commit()
                AppRouterRegistry.init(app)
                owner.pause().stop().restart().resume().visible().windowFocusChanged(true)
                idle()
                val positive = ShadowDialog.getLatestDialog() as AlertDialog
                assertTrue(positive.isShowing)
                positive.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
                idle()
                val opened = requireNotNull(shadowOf(screen).nextStartedActivity)
                assertEquals(ArticleListActivity::class.java.name, opened.component?.className)
                assertEquals(345, opened.getIntExtra(ParamKey.KEY_TID, 0))
                assertEquals(null, shadowOf(screen).nextStartedActivity)
            }
        } finally {
            app.unregisterActivityLifecycleCallbacks(callbacks)
            clip.clearPrimaryClip()
            prefs.edit().apply { if (old == null) remove(key) else putBoolean(key, old) }.commit()
        }
    }
}