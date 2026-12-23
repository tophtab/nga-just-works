package gov.anzong.androidnga.appearance

import android.animation.ValueAnimator
import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.settings.SettingsItem
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.SettingsFragment
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(AndroidJUnit4::class)
class AppearanceExitInstrumentedTest {
    @Test
    fun bothDirectionsExitNormallyWithoutProcessKill() {
        val initial = ThemeManager.getInstance().isMiuixStyle()
        val pid = Process.myPid()
        toggle(!initial)
        assertEquals(pid, Process.myPid())
        toggle(initial)
        assertEquals(pid, Process.myPid())
    }

    private fun toggle(miuix: Boolean) {
        val instr = InstrumentationRegistry.getInstrumentation()
        val app = instr.targetContext.applicationContext as Application
        val destroyed = CountDownLatch(1)
        val moved = AtomicBoolean()
        var target: SettingsActivity? = null
        var taskId = -1
        val callbacks = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityDestroyed(a: Activity) { if (a === target) destroyed.countDown() }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
        }
        app.registerActivityLifecycleCallbacks(callbacks)
        try {
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    target = activity
                    taskId = activity.taskId
                    val decor = activity.window.decorView
                    val deadline = SystemClock.uptimeMillis() + 2000
                    decor.postOnAnimation(object : Runnable {
                        override fun run() {
                            if (decor.scaleX < 0.999f || decor.translationY > 0.1f) moved.set(true)
                            if (!activity.isDestroyed && SystemClock.uptimeMillis() < deadline) decor.postOnAnimation(this)
                        }
                    })
                    val settings = activity.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().first()
                    val item = settings.findSettingItem(PreferenceKey.KEY_UI_STYLE) as SettingsItem.Choice
                    item.onValueSelected(if (miuix) "miuix" else "classic")
                }
                assertTrue(destroyed.await(8, TimeUnit.SECONDS))
                instr.waitForIdleSync()
                if (ValueAnimator.areAnimatorsEnabled()) assertTrue(moved.get())
                assertEquals(miuix, ThemeManager.getInstance().isMiuixStyle())
                assertFalse(NgaUiStyle.appearanceExitInProgress)
                val am = requireNotNull(app.getSystemService(ActivityManager::class.java))
                assertFalse(am.appTasks.any { it.taskInfo?.taskId == taskId })
            }
        } finally {
            app.unregisterActivityLifecycleCallbacks(callbacks)
        }
    }
}
