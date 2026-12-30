package gov.anzong.androidnga.activity

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.graphics.Matrix
import android.os.Build
import android.os.Bundle
import android.view.animation.AnimationUtils
import android.view.animation.Transformation
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeState
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.drawer.NavigationDrawerViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import sp.phone.util.ActivityUtils

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32, 35], application = Application::class)
class SettingsLaunchTransitionTest {
    class Home : Activity(), MiuixChromeOwner {
        override val miuixChrome = MiuixChromeState()
        override var isMiuixStyle = true
        override var isExpressiveStyle = false
        val events = mutableListOf<String>()

        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
            super.startActivityForResult(intent, requestCode, options)
            events.add("launch")
        }

        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        override fun overridePendingTransition(enterAnim: Int, exitAnim: Int) {
            events.add("motion")
            super.overridePendingTransition(enterAnim, exitAnim)
        }
    }

    @Test fun onlyLegacyMiuixAppliesTheSlideImmediatelyAfterOpeningSettings() {
        MiuixTransitions.register(R.anim.miuix_open_enter, R.anim.miuix_open_exit,
            R.anim.miuix_close_enter, R.anim.miuix_close_exit)
        for ((miuix, expressive) in listOf(false to false, false to true, true to false)) {
            Robolectric.buildActivity(Home::class.java).setup().use { owner ->
                val home = owner.get()
                home.isMiuixStyle = miuix
                home.isExpressiveStyle = expressive
                NavigationDrawerViewModel().startSettingsPage(home)
                val shadow = shadowOf(home)
                val launch = shadow.nextStartedActivityForResult
                assertEquals(SettingsActivity::class.java.name, launch.intent.component?.className)
                assertEquals(ActivityUtils.REQUEST_CODE_SETTING, launch.requestCode)
                if (!miuix || Build.VERSION.SDK_INT >= 34) {
                    assertEquals(listOf("launch"), home.events)
                } else {
                    assertEquals(listOf("launch", "motion"), home.events)
                    assertTrue(launch.intent.getBooleanExtra(SettingsActivity.EXTRA_HOME_SLIDE, false))
                    assertEquals(R.anim.miuix_open_enter, shadow.pendingTransitionEnterAnimationResourceId)
                    assertEquals(R.anim.miuix_open_exit, shadow.pendingTransitionExitAnimationResourceId)
                }
            }
        }
    }

    @Test fun destinationKeepsCloseButDoesNotReplayTheOpen() {
        MiuixTransitions.register(R.anim.miuix_open_enter, R.anim.miuix_open_exit,
            R.anim.miuix_close_enter, R.anim.miuix_close_exit)
        Robolectric.buildActivity(Home::class.java).setup().use { owner ->
            val destination = owner.get()
            val shadow = shadowOf(destination)
            MiuixTransitions.apply(destination, opaqueWindow = false, legacyOpenHandled = Build.VERSION.SDK_INT < 34)
            assertTrue(destination.events.isEmpty())
            if (Build.VERSION.SDK_INT >= 34) {
                val open = requireNotNull(shadow.getOverriddenActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN))
                val close = requireNotNull(shadow.getOverriddenActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE))
                assertEquals(R.anim.miuix_open_enter, open.enterAnim)
                assertEquals(R.anim.miuix_open_exit, open.exitAnim)
                assertEquals(R.anim.miuix_close_enter, close.enterAnim)
                assertEquals(R.anim.miuix_close_exit, close.exitAnim)
            } else {
                MiuixTransitions.applyClose(destination)
                assertEquals(R.anim.miuix_close_enter, shadow.pendingTransitionEnterAnimationResourceId)
                assertEquals(R.anim.miuix_close_exit, shadow.pendingTransitionExitAnimationResourceId)
            }
        }
    }

    @Test fun onlyCoveredWindowDimsInSyncWithParallax() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        fun sample(id: Int): List<Float> {
            val animation = AnimationUtils.loadAnimation(app, id)
            animation.initialize(1000, 1600, 1000, 1600)
            animation.startTime = 0L
            val frame = Transformation()
            return (0L..500L step 25L).map { time ->
                frame.clear()
                animation.getTransformation(time, frame)
                val values = FloatArray(9).also(frame.matrix::getValues)
                val depth = when (id) {
                    R.anim.miuix_open_exit, R.anim.miuix_close_enter -> -values[Matrix.MTRANS_X] / 250f
                    else -> 0f
                }
                assertEquals("window=$id at ${time}ms", 1f - depth * 0.5f, frame.alpha, 0.002f)
                assertEquals(0f, values[Matrix.MTRANS_Y], 0.1f)
                values[Matrix.MTRANS_X]
            }
        }
        val enter = sample(R.anim.miuix_open_enter)
        val back = sample(R.anim.miuix_close_exit)
        val cover = sample(R.anim.miuix_open_exit)
        val reveal = sample(R.anim.miuix_close_enter)
        assertEquals(1000f, enter.first(), 1f)
        assertEquals(0f, enter.last(), 1f)
        assertTrue(enter[4] in 1f..999f && enter.zipWithNext().all { it.first >= it.second })
        for (i in enter.indices) {
            assertEquals(1000f, enter[i] + back[i], 1f)
            assertEquals(-back[i] / 4, cover[i], 1f)
            assertEquals(-enter[i] / 4, reveal[i], 1f)
        }
    }
}
