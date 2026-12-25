package gov.anzong.androidnga.activity.compose.drawer

import android.graphics.Color
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.activity.SettingsActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Captures actual rendered pixels, not only matching theme token names in source. */
@RunWith(AndroidJUnit4::class)
class MiuixHomeSurfaceInstrumentedTest {
    @Test fun everyBottomBarStyleKeepsTheScaffoldSurfaceBehindItsPage() {
        val style = mutableStateOf("classic")
        var expectedSurface = 0
        var compose: ComposeView? = null
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                compose = ComposeView(activity).apply {
                    setContent {
                        NgaMiuixTheme {
                            val surface = MiuixTheme.colorScheme.surface
                            SideEffect { expectedSurface = surface.toArgb() }
                            val effects = miuixHomeNavigationSurface(style.value)
                            Box(Modifier.fillMaxSize().background(surface)) {
                                Box(Modifier.fillMaxSize().then(effects.contentModifier))
                            }
                        }
                    }
                }
                activity.setContentView(compose)
            }
            for (value in listOf("classic", "floating", "os4", "liquid")) {
                scenario.onActivity { style.value = value }
                awaitFrames(scenario)
                val point = IntArray(2)
                scenario.onActivity { compose!!.getLocationOnScreen(point); point[0] += compose!!.width / 2; point[1] += compose!!.height / 2 }
                val bitmap = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
                val actual = bitmap.getPixel(point[0], point[1])
                bitmap.recycle()
                for (channel in listOf(Color::red, Color::green, Color::blue)) {
                    assertEquals("Style=$value changed the real scaffold background, expected=${Integer.toHexString(expectedSurface)}, actual=${Integer.toHexString(actual)}",
                        channel(expectedSurface).toDouble(), channel(actual).toDouble(), 1.0)
                }
            }
        }
    }

    private fun awaitFrames(scenario: ActivityScenario<SettingsActivity>) {
        val done = CountDownLatch(1)
        scenario.onActivity { activity ->
            var count = 0
            activity.window.decorView.postOnAnimation(object : Runnable {
                override fun run() {
                    if (++count >= 5) done.countDown() else activity.window.decorView.postOnAnimation(this)
                }
            })
        }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }
}
