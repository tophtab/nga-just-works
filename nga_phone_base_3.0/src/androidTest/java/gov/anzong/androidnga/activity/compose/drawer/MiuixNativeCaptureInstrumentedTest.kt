package gov.anzong.androidnga.activity.compose.drawer

import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurface
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** Executes the actual capture policy; network/live-thread video remains a separate gate. */
@RunWith(AndroidJUnit4::class)
class MiuixNativeCaptureInstrumentedTest {
    @Test fun nativeContentDrawsOnlyOnceWhileComposePagesKeepTheirBackdrop() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val capture = mutableStateOf(false)
        val version = mutableStateOf(0)
        val calls = AtomicInteger()
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        NgaMiuixTheme {
                            val chrome = rememberMiuixChromeSurface(captureContent = capture.value)
                            Box(Modifier.fillMaxSize().then(chrome.contentModifier)) {
                                Canvas(Modifier.fillMaxSize()) {
                                    calls.incrementAndGet()
                                    drawRect(if (version.value % 2 == 0) Color.Red else Color.Blue, topLeft = Offset.Zero)
                                }
                            }
                        }
                    }
                })
            }
            SystemClock.sleep(200)
            instrumentation.waitForIdleSync()
            val deltas = mutableListOf<Int>()
            for (enabled in listOf(false, true, false)) {
                scenario.onActivity { capture.value = enabled }
                SystemClock.sleep(100)
                instrumentation.waitForIdleSync()
                val before = calls.get()
                scenario.onActivity { version.value++ }
                SystemClock.sleep(100)
                instrumentation.waitForIdleSync()
                val drawn = calls.get() - before
                // rc06 draws the recorded layer instead of invoking the body twice.
                assertEquals("A body must draw once with or without capture. enabled=$enabled", 1, drawn)
                deltas += drawn
            }
            println("NGA_NATIVE_CAPTURE_DRAW_COUNTS=$deltas")
        }
    }
}
