package gov.anzong.androidnga.activity.compose.drawer

import android.graphics.Color as AndroidColor
import android.view.TextureView
import android.view.WindowManager
import androidx.compose.foundation.Canvas

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurface
import gov.anzong.androidnga.ui.reader.ArticlePageState
import gov.anzong.androidnga.ui.reader.canSampleReaderPages
import sp.phone.http.bean.ThreadData
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeTopBar
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.activity.SettingsActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Real screen pixels: tint-only and foreground-blur mutations must both fail. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class MiuixChromeBlurInstrumentedTest {
    @Test fun everyHomeStyleSamplesBodyPixelsAndLeavesForegroundSharp() {
        val style = mutableStateOf("classic")
        val reversed = mutableStateOf(false)
        var view: ComposeView? = null
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                view = ComposeView(activity).apply {
                    setContent {
                        NgaMiuixTheme {
                            val chrome = miuixHomeNavigationSurface(style.value)
                            Box(Modifier.fillMaxSize()) {
                                // Content and sampling chrome are siblings, with actual overlap.
                                Canvas(Modifier.fillMaxSize().then(chrome.contentModifier)) {
                                    val a = if (reversed.value) Color.Blue else Color.Red
                                    val b = if (reversed.value) Color.Red else Color.Blue
                                    drawRect(a, size = Size(size.width / 2, size.height))
                                    drawRect(b, topLeft = Offset(size.width / 2, 0f), size = Size(size.width / 2, size.height))
                                }
                                MiuixChromeTopBar(chrome.chrome) {
                                    Canvas(Modifier.fillMaxWidth().height(100.dp)) {
                                        // Deliberately sharp icon-like foreground, never in capture.
                                        drawRect(Color.Black, Offset(size.width * .75f, size.height * .4f), Size(16.dp.toPx(), 16.dp.toPx()))
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }
            for (value in listOf("classic", "floating", "os4", "liquid")) {
                scenario.onActivity { style.value = value; reversed.value = false }
                awaitFrames(scenario)
                val origin = IntArray(2)
                var width = 0
                var density = 1f
                scenario.onActivity {
                    val current = requireNotNull(view)
                    current.getLocationOnScreen(origin)
                    width = current.width
                    density = current.resources.displayMetrics.density
                }
                val bitmap = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
                val y = origin[1] + (25 * density).toInt()
                val center = origin[0] + width / 2
                // On each side of the source edge the opposing channel proves spatial mixing.
                val left = bitmap.getPixel(center - (3 * density).toInt(), y)
                val right = bitmap.getPixel(center + (3 * density).toInt(), y)
                val farLeft = bitmap.getPixel(center - (60 * density).toInt(), y)
                val farRight = bitmap.getPixel(center + (60 * density).toInt(), y)
                assertTrue("$value is tint-only, not a sampled blur", AndroidColor.blue(left) > AndroidColor.blue(farLeft) + 5 && AndroidColor.red(right) > AndroidColor.red(farRight) + 5)
                val iconX = origin[0] + (width * .75f).toInt()
                val iconY = origin[1] + (48 * density).toInt()
                val inside = bitmap.getPixel(iconX + (2 * density).toInt(), iconY)
                val outside = bitmap.getPixel(iconX - (2 * density).toInt(), iconY)
                assertTrue("$value blurred the foreground", AndroidColor.red(inside) < 8 && AndroidColor.green(inside) < 8 && AndroidColor.blue(inside) < 8 && AndroidColor.green(outside) > 100)
                bitmap.recycle()
                // A flat translucent paint cannot respond to a changed captured body.
                scenario.onActivity { reversed.value = true }
                awaitFrames(scenario)
                val changed = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
                val changedLeft = changed.getPixel(center - (60 * density).toInt(), y)
                assertTrue("$value did not resample changed content", abs(AndroidColor.red(changedLeft) - AndroidColor.red(farLeft)) > 20)
                changed.recycle()
            }
        }
    }

    /** No network or player needed: exercise a real SurfaceTexture under the reader's safety gate. */
    @Test fun nativeSurfaceProtectsCurrentAndAdjacentPagesButNotDistantCache() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            val videoPage = mutableStateOf(0)
            var texture: TextureView? = null
            var sampling: Boolean? = null
            val plain = ArticlePageState.Content(1, ThreadData(), emptyList())
            scenario.onActivity { activity ->
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        NgaMiuixTheme {
                            val page = videoPage.value
                            val pages = if (page == 0) mapOf(1 to plain) else
                                mapOf(1 to plain, page to plain.copy(page = page, hasNativeVideo = true))
                            val surface = rememberMiuixChromeSurface(captureContent = canSampleReaderPages(pages, (1..7).toList(), 0, false))
                            androidx.compose.runtime.SideEffect { sampling = surface.topBarColor == Color.Transparent }
                            Box(Modifier.fillMaxSize()) {
                                Box(Modifier.fillMaxSize().then(surface.contentModifier)) {
                                    if (page in 1..2) AndroidView(
                                        factory = { context -> TextureView(context).also { texture = it } },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                MiuixChromeTopBar(surface) { Box(Modifier.fillMaxWidth().height(80.dp)) }
                            }
                        }
                    }
                })
            }
            for (page in listOf(0, 7, 2, 1, 2, 7, 0)) {
                scenario.onActivity { videoPage.value = page }
                awaitFrames(scenario)
                scenario.onActivity {
                    assertTrue("Incorrect background capture for page $page", sampling == (page == 0 || page == 7))
                    if (page in 1..2) {
                        val current = requireNotNull(texture)
                        assertTrue(current.isAvailable && current.isAttachedToWindow)
                        val canvas = requireNotNull(current.lockCanvas())
                        try { canvas.drawColor(AndroidColor.GREEN) } finally { current.unlockCanvasAndPost(canvas) }
                    } else assertTrue(texture?.isAttachedToWindow != true)
                }
                if (page in 1..2) {
                    awaitFrames(scenario)
                    val centre = IntArray(2)
                    scenario.onActivity {
                        val current = requireNotNull(texture)
                        current.getLocationOnScreen(centre)
                        centre[0] += current.width / 2
                        centre[1] += current.height / 2
                    }
                    val shot = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
                    try {
                        val pixel = shot.getPixel(centre[0], centre[1])
                        assertTrue("Native frame is missing", AndroidColor.green(pixel) > 200 && AndroidColor.red(pixel) < 60)
                    } finally { shot.recycle() }
                }
            }
        }
    }

    private fun awaitFrames(scenario: ActivityScenario<SettingsActivity>) {
        val latch = CountDownLatch(1)
        scenario.onActivity { activity ->
            var frames = 0
            activity.window.decorView.postOnAnimation(object : Runnable {
                override fun run() {
                    if (++frames >= 8) latch.countDown() else activity.window.decorView.postOnAnimation(this)
                }
            })
        }
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }
}
