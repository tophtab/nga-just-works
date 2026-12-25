package gov.anzong.androidnga.activity.compose.drawer

import android.graphics.Color as AndroidColor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Real production navigation, Scaffold padding, touch targets and rendered background. */
@RunWith(AndroidJUnit4::class)
class MiuixFloatingBarInstrumentedTest {
    @Test fun capsuleFloatsOverContentButLastRowClearsItInBothThemes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val style = mutableStateOf("floating")
        val selected = mutableStateOf("bookmark")
        val dark = mutableStateOf(false)
        val green = Color(0xFF179D70)
        val purple = Color(0xFF9148C4)
        val orange = Color(0xFFCA6530)
        var root: ComposeView? = null
        var bar = Rect.Zero
        var body = Rect.Zero
        var last = Rect.Zero
        var scrollToLast: (() -> Unit)? = null
        var finishedScroll = false
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                root = ComposeView(activity).apply {
                    setContent {
                        NgaMiuixTheme {
                            val controller = remember(dark.value) { ThemeController(if (dark.value) ColorSchemeMode.Dark else ColorSchemeMode.Light) }
                            MiuixTheme(controller = controller) {
                                val navigation = miuixHomeNavigationSurface(style.value)
                                val list = rememberLazyListState()
                                val scope = rememberCoroutineScope()
                                SideEffect {
                                    scrollToLast = { scope.launch { list.scrollToItem(23); finishedScroll = true } }
                                }
                                Scaffold(
                                    modifier = Modifier.fillMaxSize(),
                                    containerColor = MiuixTheme.colorScheme.surface,
                                    bottomBar = {
                                        Box(Modifier.fillMaxWidth().onGloballyPositioned { bar = it.boundsInWindow() }) {
                                            navigation.bottomBar(selected.value, null) { selected.value = it }
                                        }
                                    },
                                ) { padding ->
                                    val overlay = navigation.drawsBehindBar
                                    val bottom = padding.calculateBottomPadding()
                                    // This is the production HomeScreen's existing handoff:
                                    // an overlay owns list clearance, not a shrunken viewport.
                                    Box(Modifier.fillMaxSize().then(navigation.contentModifier)
                                        .padding(bottom = if (overlay) 0.dp else bottom)
                                        .onGloballyPositioned { body = it.boundsInWindow() }) {
                                        Canvas(Modifier.fillMaxSize()) {
                                            drawRect(when (selected.value) { "all" -> purple; "profile" -> orange; else -> green })
                                        }
                                        LazyColumn(
                                            state = list,
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(bottom = if (overlay) bottom else 0.dp),
                                        ) {
                                            items(24, key = { it }) { index ->
                                                Text("Explicit fixture row $index", modifier = Modifier.fillMaxWidth().height(48.dp)
                                                    .padding(start = 28.dp).then(if (index == 23) Modifier.onGloballyPositioned { last = it.boundsInWindow() } else Modifier))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(root)
            }
            for (night in listOf(false, true)) {
                scenario.onActivity { dark.value = night; style.value = "floating"; selected.value = "bookmark" }
                awaitFrames(scenario)
                assertOverlayPixels(root!!, bar, body, 0xFF179D70.toInt(), "floating night=$night")
                for ((label, expected) in listOf("全部板块" to 0xFF9148C4.toInt(), "个人资料" to 0xFFCA6530.toInt(), "收藏板块" to 0xFF179D70.toInt())) {
                    tapNavigation(label)
                    awaitFrames(scenario)
                    assertOverlayPixels(root!!, bar, body, expected, "floating $label night=$night")
                }
                scenario.onActivity { finishedScroll = false; scrollToLast!!.invoke() }
                val deadline = SystemClock.uptimeMillis() + 3000
                while (!finishedScroll && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(20)
                awaitFrames(scenario)
                assertTrue("Last row must be measured after scrolling", last.height > 0)
                assertTrue("Floating navigation must not cover the final item: row=$last bar=$bar", last.bottom <= bar.top + 1)
                scenario.onActivity { style.value = "classic" }
                awaitFrames(scenario)
                assertTrue("Regular navigation keeps its occupied-space layout", body.bottom <= bar.top + 1)
                scenario.onActivity { style.value = "os4" }
                awaitFrames(scenario)
                assertEquals("OS4 and its old-API floating fallback remain overlays", root!!.height.toFloat(), body.bottom, 1f)
                scenario.onActivity { style.value = "liquid" }
                awaitFrames(scenario)
                assertEquals("Liquid Glass uses the same overlay viewport", root!!.height.toFloat(), body.bottom, 1f)
                scenario.onActivity { style.value = "floating" }
                awaitFrames(scenario)
                assertOverlayPixels(root!!, bar, body, 0xFF179D70.toInt(), "returned floating night=$night")
            }
            val screenshot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            val origin = IntArray(2)
            scenario.onActivity { root!!.getLocationOnScreen(origin) }
            val cropped = android.graphics.Bitmap.createBitmap(screenshot, origin[0], origin[1], root!!.width, root!!.height)
            java.io.File(instrumentation.targetContext.getExternalFilesDir(null), "floating-bar-overlay.png")
                .outputStream().use { cropped.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            cropped.recycle(); screenshot.recycle()
        }
    }

    private fun assertOverlayPixels(root: ComposeView, bar: Rect, body: Rect, expected: Int, label: String) {
        assertTrue("Navigation slot must be visible", bar.height > 0)
        // Check pixels first: the old bug exposes the gray Scaffold, not the body colour.
        val origin = IntArray(2)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { root.getLocationOnScreen(origin) }
        val bitmap = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        // Pixel probes stay in the rendered app surface. The system's bottom
        // navigation/gesture strip may add its own contrast scrim and is not the
        // unwanted Scaffold plate behind the capsule.
        for ((x, y) in listOf(
            8 to (bar.top + 16).toInt(),
            (root.width - 8) to (bar.top + 16).toInt(),
            8 to (bar.top - 8).toInt(),
        )) {
            val actual = bitmap.getPixel(origin[0] + x, origin[1] + y)
            assertTrue("$label has a full-width base at ($x,$y): expected=${Integer.toHexString(expected)} actual=${Integer.toHexString(actual)}",
                // Preserve the stock capsule's soft shadow at its side margin.
                // This tiny channel allowance cannot accept the old gray base.
                kotlin.math.abs(AndroidColor.red(expected) - AndroidColor.red(actual)) <= 10 &&
                    kotlin.math.abs(AndroidColor.green(expected) - AndroidColor.green(actual)) <= 10 &&
                    kotlin.math.abs(AndroidColor.blue(expected) - AndroidColor.blue(actual)) <= 10)
        }
        bitmap.recycle()
        assertEquals("Floating viewport must reach the bottom", root.height.toFloat(), body.bottom, 1f)
    }

    private fun tapNavigation(label: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val deadline = SystemClock.uptimeMillis() + 3000
        var target: AccessibilityNodeInfo? = null
        do {
            fun visit(node: AccessibilityNodeInfo) {
                node.refresh()
                if (node.text?.toString() == label || node.contentDescription?.toString() == label) {
                    var candidate: AccessibilityNodeInfo? = node
                    while (candidate != null && !candidate.isClickable) candidate = candidate.parent
                    if (candidate != null) target = candidate
                }
                for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
            }
            automation.rootInActiveWindow?.let(::visit)
            if (target == null) SystemClock.sleep(25)
        } while (target == null && SystemClock.uptimeMillis() < deadline)
        val bounds = android.graphics.Rect().also { requireNotNull(target) { "No actual bar action: $label" }.getBoundsInScreen(it) }
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, bounds.exactCenterX(), bounds.exactCenterY(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            assertTrue(automation.injectInputEvent(event, true)); event.recycle()
        }
    }

    private fun awaitFrames(scenario: ActivityScenario<ReaderFixtureActivity>) {
        val done = CountDownLatch(1)
        scenario.onActivity { activity ->
            var frames = 0
            activity.window.decorView.postOnAnimation(object : Runnable {
                override fun run() {
                    if (++frames >= 8) done.countDown() else activity.window.decorView.postOnAnimation(this)
                }
            })
        }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }
}
