package gov.anzong.androidnga.activity.compose.drawer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.activity.SettingsActivity
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Measures the production frame used by UserHeaderView, not a copied drawer placeholder.
 * The 55dp content probe isolates the frame from account observers and avatar network loading.
 * Bitmap samples cover the ComposeView's inset background, not the OS status-bar overlay.
 * This source must be run on a device to establish frame/color results; APK compilation is not a pass.
 */
@RunWith(AndroidJUnit4::class)
class ClassicUserHeaderFrameInstrumentedTest {
    @Test
    fun persistentHeaderOwnsInsetWithoutShrinkingOrObscuringContent() {
        val frame = renderFrame(isPersistent = true)
        assertTrue("A positive native status-bar inset is required", frame.statusInsetPx > 0)
        assertEquals("The primary header starts at the root top", 0f, frame.header.top, 1f)
        assertEquals(
            "Inset is outside the full 160dp account content",
            frame.statusInsetPx + 160f * frame.density,
            frame.header.height,
            1f,
        )
        assertEquals(
            "Account content begins below the status bar",
            frame.statusInsetPx.toFloat(),
            frame.content.top - frame.header.top,
            1f,
        )
        assertContentFrame(frame)
        assertEquals("The inset band belongs to the primary header", TestPrimary.toArgb(), frame.insetPixel)
        assertEquals("The menu below the header keeps its own background", TestMenu.toArgb(), frame.menuPixel)
    }

    @Test
    fun defaultHeaderFrameAddsNoStatusInset() {
        // The helper's default branch calls ClassicUserHeaderFrame() without a mode override.
        val frame = renderFrame(isPersistent = false)
        assertTrue("The no-extra-padding control also requires a positive native inset", frame.statusInsetPx > 0)
        assertEquals("Default header height stays 160dp", 160f * frame.density, frame.header.height, 1f)
        assertEquals("Modal/phone header adds no second top inset", frame.header.top, frame.content.top, 1f)
        assertContentFrame(frame)
    }

    private fun assertContentFrame(frame: FrameSnapshot) {
        assertEquals("Content retains the full 160dp area", 160f * frame.density, frame.content.height, 1f)
        assertEquals("Content reaches the header bottom", frame.header.bottom, frame.content.bottom, 1f)
        assertEquals("Avatar-sized content is not shrunk", 55f * frame.density, frame.avatarProbe.height, 1f)
        assertEquals("Avatar-sized content remains centered", frame.content.center.y, frame.avatarProbe.center.y, 1f)
        assertTrue("Avatar-sized content stays inside the inset-safe area", frame.avatarProbe.top >= frame.content.top)
        assertTrue("Avatar-sized content stays inside the header", frame.avatarProbe.bottom <= frame.content.bottom)
    }

    private fun renderFrame(isPersistent: Boolean): FrameSnapshot {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            var headerBounds = Rect.Zero
            var contentBounds = Rect.Zero
            var avatarBounds = Rect.Zero
            var statusInsetPx = 0
            var densityValue = 1f
            lateinit var view: ComposeView
            val ready = CountDownLatch(1)
            val completed = AtomicReference<FrameSnapshot>()
            scenario.onActivity { activity ->
                WindowCompat.setDecorFitsSystemWindows(activity.window, false)
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
                WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                    .show(WindowInsetsCompat.Type.statusBars())
                view = ComposeView(activity).apply {
                    setContent {
                        val density = LocalDensity.current
                        val topInset = WindowInsets.statusBars.getTop(density)
                        SideEffect {
                            densityValue = density.density
                            statusInsetPx = topInset
                        }
                        MaterialTheme(colorScheme = lightColorScheme(primary = TestPrimary, background = TestMenu)) {
                            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                Box(Modifier.width(280.dp).onGloballyPositioned {
                                    headerBounds = it.boundsInRoot()
                                }) {
                                    val content: @Composable () -> Unit = {
                                        Box(Modifier.fillMaxSize().onGloballyPositioned {
                                            contentBounds = it.boundsInRoot()
                                        }) {
                                            Box(Modifier.align(Alignment.Center).size(55.dp).onGloballyPositioned {
                                                avatarBounds = it.boundsInRoot()
                                            })
                                        }
                                    }
                                    if (isPersistent) {
                                        ClassicUserHeaderFrame(isPersistent = true, content = content)
                                    } else {
                                        ClassicUserHeaderFrame(content = content)
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(view)
                ViewCompat.requestApplyInsets(view)
                val deadline = SystemClock.uptimeMillis() + 5_000
                view.postOnAnimation(object : Runnable {
                    private var previous: FrameSnapshot? = null
                    private var stableFrames = 0

                    override fun run() {
                        val current = FrameSnapshot(headerBounds, contentBounds, avatarBounds, statusInsetPx, densityValue)
                        val measured = current.header.height > 0f && current.content.height > 0f &&
                            current.avatarProbe.height > 0f && current.statusInsetPx > 0
                        stableFrames = if (measured && current == previous) stableFrames + 1 else 0
                        previous = current
                        if (stableFrames >= 2) {
                            completed.set(current)
                            ready.countDown()
                        } else if (SystemClock.uptimeMillis() < deadline) {
                            view.postOnAnimation(this)
                        }
                    }
                })
            }
            assertTrue("The actual header frame did not settle with a positive status inset", ready.await(6, TimeUnit.SECONDS))
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            var result = requireNotNull(completed.get())
            scenario.onActivity {
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                try {
                    view.draw(Canvas(bitmap))
                    val x = (result.header.left + result.header.width / 2f).toInt()
                    val insetY = (result.header.top + result.statusInsetPx / 2f).toInt()
                    val menuY = (result.header.bottom + 8f * result.density).toInt()
                    assertTrue("The menu sample must be visible in the viewport", menuY < bitmap.height)
                    result = result.copy(insetPixel = bitmap.getPixel(x, insetY), menuPixel = bitmap.getPixel(x, menuY))
                } finally {
                    bitmap.recycle()
                }
            }
            return result
        }
    }

    private data class FrameSnapshot(
        val header: Rect,
        val content: Rect,
        val avatarProbe: Rect,
        val statusInsetPx: Int,
        val density: Float,
        val insetPixel: Int = 0,
        val menuPixel: Int = 0,
    )

    private companion object {
        val TestPrimary = Color(0xFF8C4034)
        val TestMenu = Color(0xFFF2E7D5)
    }
}
