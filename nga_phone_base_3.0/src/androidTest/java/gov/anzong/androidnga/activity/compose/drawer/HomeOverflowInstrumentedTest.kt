package gov.anzong.androidnga.activity.compose.drawer

import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.justwen.androidnga.ui.compose.miuix.MiuixAction
import com.justwen.androidnga.ui.compose.miuix.MiuixActions
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.activity.SettingsActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import java.util.concurrent.atomic.AtomicInteger

/** Production MiuixActions fixture; no account/network/preference mutation. Run at both viewport
 * sizes (360x600 and 1280x720) externally; LocalDensity changes font only, never fakes the window.
 * Bounds come from the actual popup accessibility window, not from nominal row geometry.
 */
@RunWith(AndroidJUnit4::class)
class HomeOverflowInstrumentedTest {
    @Test fun actualHomeExposesEveryExistingActionWithoutScrolling() {
        org.junit.Assume.assumeTrue(sp.phone.theme.ThemeManager.getInstance().isMiuixStyle)
        ActivityScenario.launch(gov.anzong.androidnga.activity.MainActivity::class.java).use { scenario ->
            var safe = Rect(); var density = 1f
            scenario.onActivity { activity ->
                activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                density = activity.resources.displayMetrics.density
                val decor = activity.window.decorView
                decor.post {
                    val origin = IntArray(2).also(decor::getLocationOnScreen)
                    val insets = ViewCompat.getRootWindowInsets(decor)?.getInsets(WindowInsetsCompat.Type.systemBars())
                    safe = Rect(origin[0] + (insets?.left ?: 0), origin[1] + (insets?.top ?: 0),
                        origin[0] + decor.width - (insets?.right ?: 0), origin[1] + decor.height - (insets?.bottom ?: 0))
                }
            }
            val labels = listOf("我的主题", "我的回复", "我的缓存", "短消息", "收藏夹", "添加版面ID", "由URL读取", "清理收藏板块", "设置", "关于")
            val more = awaitNodes { nodes -> nodes.any { it.contentDescription == "更多选项" } }.single { it.contentDescription == "更多选项" }
            assertTrue(clickable(more).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            awaitNodes { nodes -> labels.all { label -> nodes.any { it.text?.toString() == label } } }
            SystemClock.sleep(650)
            InstrumentationRegistry.getInstrumentation().runOnMainSync { assertActualComposeGeometry(labels, safe, density, inspectAllRootsForScroll = false) }
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            val bitmap = requireNotNull(automation.takeScreenshot())
            val crop = android.graphics.Bitmap.createBitmap(bitmap, safe.left, safe.top, safe.width(), safe.height())
            java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "home-complete-menu.png")
                .outputStream().use { crop.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            crop.recycle(); bitmap.recycle()
            assertTrue(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
        }
    }

    @Test fun sevenEightNineTenItemsAllVisibleNoScrollFirstLastClick() = verify(fontScale = 1f)
    @Test fun sevenEightNineTenItemsAtDoubleFontAllVisibleNoScrollFirstLastClick() = verify(fontScale = 2f)
    @Test fun rightToLeftRowsKeepExplicitColumnTraversalOrder() = verify(fontScale = 2f, rtl = true)

    @Test fun impossibleViewportExposesAReadableLiveWarning() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val options = android.app.ActivityOptions.makeBasic().setLaunchBounds(Rect(0, 0, 320, 320)).toBundle()
        ActivityScenario.launch(SettingsActivity::class.java, options).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        val density = LocalDensity.current
                        CompositionLocalProvider(LocalDensity provides Density(density.density, 3f)) {
                            NgaMiuixTheme {
                                SmallTopAppBar(title = "Small window", actions = {
                                    // Deliberately exceed even the desktop's two-column
                                    // capacity; WSA may retain the prior task bounds.
                                    MiuixActions(List(50) { MiuixAction("菜单项目 ${it + 1}") {} }, fitAllItems = true)
                                })
                            }
                        }
                    }
                })
            }
            val more = awaitNodes { nodes -> nodes.any { it.contentDescription == "更多选项" } }.single { it.contentDescription == "更多选项" }
            assertTrue(clickable(more).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            val warning = awaitNodes { nodes -> nodes.any { it.text?.toString()?.startsWith("窗口过小") == true } }
                .single { it.text?.toString()?.startsWith("窗口过小") == true }
            assertTrue("Physical boundary warning must be independently visible", warning.isVisibleToUser)
            assertEquals("Physical boundary must announce without merging menu actions", View.ACCESSIBILITY_LIVE_REGION_POLITE, warning.liveRegion)
        }
    }

    private fun verify(fontScale: Float, rtl: Boolean = false) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val clicked = AtomicInteger(-1)
        val requestedWidth = InstrumentationRegistry.getArguments().getString("ngaMenuWidthDp")?.toIntOrNull()
        val requestedHeight = InstrumentationRegistry.getArguments().getString("ngaMenuHeightDp")?.toIntOrNull()
        val launchOptions = if (requestedWidth != null && requestedHeight != null) {
            val density = instrumentation.targetContext.resources.displayMetrics.density
            android.app.ActivityOptions.makeBasic().setLaunchBounds(Rect(0, 0,
                (requestedWidth * density).toInt(), (requestedHeight * density).toInt())).toBundle()
        } else null
        ActivityScenario.launch(SettingsActivity::class.java, launchOptions).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            for (count in 7..10) {
                val titles = (0 until count - 2).map { "主页选项${it + 1}" } + listOf("设置", "关于")
                var density = 1f
                var safe = Rect()
                scenario.onActivity { activity ->
                    density = activity.resources.displayMetrics.density
                    val view = ComposeView(activity)
                    activity.setContentView(view)
                    view.setContent {
                        val physical = LocalDensity.current
                        CompositionLocalProvider(LocalDensity provides Density(physical.density, fontScale),
                            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                            NgaMiuixTheme {
                                Column {
                                    SmallTopAppBar(title = "Home More fixture", actions = {
                                        MiuixActions(titles.mapIndexed { index, title ->
                                            MiuixAction(title) { clicked.set(index) }
                                        }, fitAllItems = true)
                                    })
                                }
                            }
                        }
                    }
                    view.post {
                        val decor = activity.window.decorView
                        val origin = IntArray(2).also(decor::getLocationOnScreen)
                        val insets = ViewCompat.getRootWindowInsets(decor)?.getInsets(
                            WindowInsetsCompat.Type.systemBars() or
                                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
                        safe = Rect(origin[0] + (insets?.left ?: 0), origin[1] + (insets?.top ?: 0),
                            origin[0] + decor.width - (insets?.right ?: 0),
                            origin[1] + decor.height - (insets?.bottom ?: 0))
                    }
                }
                instrumentation.waitForIdleSync()
                // Reopen after each click: exercise real popup dismissal plus first AND last mapping.
                if (count == 7) println("NGA_HOME_MENU_VIEWPORT requested=${requestedWidth}x$requestedHeight actual=$safe density=$density font=$fontScale")
                for (target in listOf(0, count - 1)) {
                    clicked.set(-1)
                    val more = awaitNodes { nodes -> nodes.any { it.contentDescription == "更多选项" } }
                        .single { it.contentDescription == "更多选项" }
                    assertTrue(clickable(more).performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    awaitNodes { nodes -> titles.all { title -> nodes.any { it.text?.toString() == title } } }
                    // Wait for the official reveal animation before checking actual visible bounds.
                    SystemClock.sleep(650)
                    val visible = awaitNodes { nodes -> titles.all { title -> nodes.any { it.text?.toString() == title && it.isVisibleToUser } } }
                    var rawBoxes = emptyList<RectF>()
                    instrumentation.runOnMainSync { rawBoxes = assertActualComposeGeometry(titles, safe, density) }
                    assertFalse("Home More must have no scroll semantics: count=$count font=$fontScale",
                        visible.any { it.isScrollable || it.actionList.any { action ->
                            action.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ||
                                action.id == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD } })
                    val boxes = titles.map { title ->
                        val node = visible.single { it.text?.toString() == title }
                        val action = clickable(node)
                        assertTrue("$title must be visible", node.isVisibleToUser)
                        val bounds = Rect().also(action::getBoundsInScreen)
                        assertTrue("$title outside safe viewport $safe: $bounds", safe.contains(bounds))
                        // Minimum target size is asserted from the unclipped measured
                        // Compose node above; AX can retain an old reveal transform.
                        // Actual coordinate taps below verify the measured target works.
                        assertTrue("$title minimum measured 44dp hit height", rawBoxes[titles.indexOf(title)].height() >= 44 * density - 1)
                        bounds
                    }
                    // Raw measured layout is the strict overlap authority. Accessibility
                    // screen transforms can lag the official popup reveal animation.
                    // Tap the measured first/last row with actual touch input.
                    val point = rawBoxes[target]
                    val start = SystemClock.uptimeMillis()
                    for (action in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
                        val event = android.view.MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, point.centerX(), point.centerY(), 0)
                        event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                        assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true))
                        event.recycle()
                    }
                    instrumentation.waitForIdleSync()
                    assertEquals("First/last callback must retain source index", target, clicked.get())
                    awaitNodes { nodes -> nodes.none { it.text?.toString() == titles.last() } }
                }
            }
        }
    }

    private fun awaitNodes(ready: (List<AccessibilityNodeInfo>) -> Boolean): List<AccessibilityNodeInfo> {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val deadline = SystemClock.uptimeMillis() + 5_000
        var last = emptyList<AccessibilityNodeInfo>()
        do {
            automation.rootInActiveWindow?.let { root ->
                last = buildList {
                    fun visit(node: AccessibilityNodeInfo) {
                        node.refresh(); add(node)
                        for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
                    }
                    visit(root)
                }
            }
            if (ready(last)) return last
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Popup semantics timeout: ${last.map { it.text ?: it.contentDescription }}")
    }

    private fun clickable(start: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var node = start
        while (!node.isClickable && node.parent != null) node = node.parent
        assertTrue("Menu item needs real click semantics", node.isClickable)
        return node
    }

    /** Accessibility bounds can already be clipped. Check raw layout size + screen position too,
     * so a partially clipped tall row cannot pass merely because its visible fragment is >=44dp. */
    private fun assertActualComposeGeometry(titles: List<String>, safe: Rect, density: Float, inspectAllRootsForScroll: Boolean = true): List<RectF> {
        val roots = buildList<ViewRootForTest> {
            fun visit(view: View) {
                if (view is ViewRootForTest) add(view)
                if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
            }
            WindowInspector.getGlobalWindowViews().forEach(::visit)
        }
        val nodes = buildList<SemanticsNode> {
            fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
            roots.forEach { visit(it.semanticsOwner.unmergedRootSemanticsNode) }
        }
        val boxes = titles.map { title ->
            var row = nodes.single { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
            }
            while (row.config.getOrNull(SemanticsActions.OnClick) == null && row.parent != null) row = row.parent!!
            assertNotNull("$title raw semantics must be clickable", row.config.getOrNull(SemanticsActions.OnClick))
            var traversal = row.parent
            while (traversal != null && traversal.config.getOrNull(SemanticsProperties.TraversalIndex) == null) traversal = traversal.parent
            assertNotNull("$title needs an explicit traversal owner", traversal)
            assertEquals("$title traversal owner must be a group", true, traversal!!.config.getOrNull(SemanticsProperties.IsTraversalGroup))
            assertEquals("$title stable column order", titles.indexOf(title).toFloat(), traversal.config.getOrNull(SemanticsProperties.TraversalIndex))
            val position = row.positionOnScreen
            val size = row.size
            assertTrue("$title raw top/left outside safe viewport: $position", position.x >= safe.left - 1 && position.y >= safe.top - 1)
            assertTrue("$title raw measured row clipped: $position $size vs $safe",
                position.x + size.width <= safe.right + 1 && position.y + size.height <= safe.bottom + 1)
            assertTrue("$title raw minimum hit height", size.height >= 44 * density - 2)
            RectF(position.x, position.y, position.x + size.width, position.y + size.height)
        }
        boxes.forEachIndexed { index, box -> boxes.drop(index + 1).forEach { other ->
            assertFalse("Actual measured menu rows overlap", RectF.intersects(box, other))
        } }
        // Fixtures contain only the menu. Actual Home also has intentionally
        // scrollable grids underneath; those are not part of the popup contract.
        if (inspectAllRootsForScroll) assertFalse("No raw Compose scroll semantics may be installed", nodes.any {
            it.config.getOrNull(SemanticsActions.ScrollBy) != null ||
                it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null ||
                it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null
        })
        return boxes
    }
}
