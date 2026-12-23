package gov.anzong.androidnga.activity.compose

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Color as AndroidColor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.R as ComposeUiR
import com.justwen.androidnga.ui.compose.expressive.LocalExpressiveMode
import com.justwen.androidnga.ui.compose.widget.TextSelectionContainer
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextSelectionContainerInstrumentedTest {

    @Test
    fun lightModeSelectionToolbarIsOpaqueAndShowsOnlyThreeActions() = verify(dark = false, expressive = false)

    @Test
    fun darkModeSelectionToolbarIsOpaqueAndShowsOnlyThreeActions() = verify(dark = true, expressive = false)

    @Test
    fun expressiveLightModeSelectionToolbarUsesSurfaceContainerHighest() = verify(dark = false, expressive = true)

    private fun verify(dark: Boolean, expressive: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val uiAutomation = instrumentation.uiAutomation.apply {
            serviceInfo = serviceInfo.apply {
                flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            }
        }
        val targetContext = instrumentation.targetContext
        val expectedLabels = listOf(
            targetContext.getString(android.R.string.copy),
            targetContext.getString(android.R.string.selectAll),
            targetContext.getString(ComposeUiR.string.selection_web_search),
        )
        val bodyBounds = AtomicReference<androidx.compose.ui.geometry.Rect?>(null)
        val windowOffset = IntArray(2)

        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            val expressiveContainer = if (dark) Color(0xFF383441) else Color(0xFFDFD3EE)
            scenario.onActivity { activity ->
                val bg = if (dark) Color(0xFF141218) else Color(0xFFFEF7FF)
                val fg = if (dark) Color(0xFFE6E1E5) else Color(0xFF1C1B1F)
                val scheme = if (dark) {
                    darkColorScheme(surfaceContainerHighest = expressiveContainer, onSurface = fg)
                } else {
                    lightColorScheme(surfaceContainerHighest = expressiveContainer, onSurface = fg)
                }
                val composeView = ComposeView(activity).apply {
                    setContent {
                        CompositionLocalProvider(LocalExpressiveMode provides expressive) {
                            MaterialTheme(colorScheme = scheme) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(bg)
                                        .padding(top = 140.dp, start = 20.dp, end = 20.dp),
                                ) {
                                    BasicText(
                                        text = "背景干扰文字 背景干扰文字 背景干扰文字",
                                        style = TextStyle(color = Color.Red, fontSize = 20.sp),
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    TextSelectionContainer(modifier = Modifier.fillMaxWidth()) {
                                        BasicText(
                                            text = "测试长按选词功能是否正常显示三个按钮",
                                            style = TextStyle(color = fg, fontSize = 22.sp),
                                            modifier = Modifier.onGloballyPositioned { coords ->
                                                bodyBounds.set(coords.boundsInWindow())
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(composeView)
            }
            instrumentation.waitForIdleSync()
            Thread.sleep(350)
            scenario.onActivity { activity ->
                activity.window.decorView.getLocationOnScreen(windowOffset)
            }

            val rectInWindow = requireNotNull(bodyBounds.get()) { "Body text never positioned" }
            val x = windowOffset[0] + rectInWindow.left + rectInWindow.width * 0.35f
            val y = windowOffset[1] + rectInWindow.top + rectInWindow.height * 0.5f
            val downTime = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            uiAutomation.injectInputEvent(down, true)
            down.recycle()
            Thread.sleep(800)
            val up = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            uiAutomation.injectInputEvent(up, true)
            up.recycle()
            Thread.sleep(600)

            val screenshot = requireNotNull(uiAutomation.takeScreenshot()) { "Screenshot unavailable" }

            val copyLabel = expectedLabels.first()
            val labels = mutableListOf<String>()
            var capsuleRect: android.graphics.Rect? = null
            for (window in uiAutomation.windows) {
                val root = window.root ?: continue
                if (findNodeByText(root, copyLabel) == null) continue
                val union = android.graphics.Rect()
                collectTextsAndBounds(root, labels, union)
                if (!union.isEmpty) capsuleRect = union
                break
            }
            assertEquals("Expected exact three selection actions", expectedLabels, labels)
            val rect = requireNotNull(capsuleRect) { "Selection toolbar capsule not found" }

            val expectedBg = when {
                expressive -> expressiveContainer.toArgb()
                dark -> AndroidColor.rgb(0x2C, 0x2C, 0x2E)
                else -> AndroidColor.WHITE
            }
            val sampleY = (rect.top - (8f * targetContext.resources.displayMetrics.density).toInt()).coerceIn(0, screenshot.height - 1)
            val sampleXs = listOf(0.15f, 0.50f, 0.85f).map { f ->
                (rect.left + (rect.width() * f).toInt()).coerceIn(0, screenshot.width - 1)
            }
            sampleXs.forEach { sx ->
                val pixel = screenshot.getPixel(sx, sampleY)
                assertTrue(
                    "Toolbar pixel at ($sx,$sampleY) was #${Integer.toHexString(pixel)}, expected opaque #${Integer.toHexString(expectedBg)}",
                    colorsClose(pixel, expectedBg, tolerance = 6),
                )
            }
            screenshot.recycle()
        }
    }

    private fun findNodeByText(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        if (node.text?.toString() == text) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findNodeByText(child, text)?.let { return it }
        }
        return null
    }

    private fun collectTextsAndBounds(
        node: AccessibilityNodeInfo,
        out: MutableList<String>,
        unionBounds: android.graphics.Rect,
    ) {
        if (!node.text.isNullOrEmpty()) {
            out.add(node.text.toString())
            val r = android.graphics.Rect()
            node.getBoundsInScreen(r)
            unionBounds.union(r)
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collectTextsAndBounds(it, out, unionBounds) }
        }
    }

    private fun colorsClose(actual: Int, expected: Int, tolerance: Int): Boolean =
        abs(AndroidColor.red(actual) - AndroidColor.red(expected)) <= tolerance &&
            abs(AndroidColor.green(actual) - AndroidColor.green(expected)) <= tolerance &&
            abs(AndroidColor.blue(actual) - AndroidColor.blue(expected)) <= tolerance
}
