package gov.anzong.androidnga.activity.compose.drawer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.MiuixAction
import com.justwen.androidnga.ui.compose.miuix.MiuixActions
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.activity.SettingsActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Search
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Explicit host-badge fixtures, NOT server unread counts. Only an in-composition Int changes;
 * no NotificationController, account mutation, preference writes or notification API is used
 * to arrange 8/100. The existing SettingsActivity is just a ComposeView host.
 */
@RunWith(AndroidJUnit4::class)
class MiuixNotificationBadgeInstrumentedTest {
    @Test fun hostBadge8And100KeepHitTargetOverflowAndRealCountAccessibility() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val count = mutableIntStateOf(0)
        val clicks = AtomicInteger()
        var density = 1f
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                density = activity.resources.displayMetrics.density
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        NgaMiuixTheme {
                            Column {
                                SmallTopAppBar(
                                    title = "通知角标 UI fixture",
                                    actions = {
                                        MiuixActions(listOf(
                                            MiuixAction("搜索", icon = MiuixIcons.Search, alwaysShow = true) {},
                                            MiuixAction("最近被喷", icon = MiuixNotificationBell,
                                                alwaysShow = true, badgeCount = count.intValue) { clicks.incrementAndGet() },
                                            MiuixAction("fixture overflow") {},
                                        ))
                                    },
                                )
                            }
                        }
                    }
                })
            }
            frames(scenario)
            val zero = actions("最近被喷")
            var eightRedWidth = 0
            for (fixtureCount in listOf(8, 100)) {
                scenario.onActivity { count.intValue = fixtureCount }
                frames(scenario)
                val description = "最近被喷，${fixtureCount}条未读"
                val boxes = actions(description)
                assertEquals("Count must not displace More", zero[2], boxes[2])
                assertEquals("Count must not expand the bell's layout box", zero[1], boxes[1])
                assertTrue("Keep a 44dp bell hit target: ${boxes[1]}, density=$density", boxes[1].width() >= 44 * density - 1)
                assertTrue("Keep a 44dp bell hit target: ${boxes[1]}, density=$density", boxes[1].height() >= 44 * density - 1)
                assertTrue("Search precedes bell", boxes[0].right <= boxes[1].left + 1)
                assertTrue("Badge box must not overlap More", boxes[1].right <= boxes[2].left + 1)
                val root = requireNotNull(instrumentation.uiAutomation.rootInActiveWindow)
                assertEquals(1, nodes(root).count { it.contentDescription?.toString() == description })
                assertFalse("Visual badge text must not be a second announcement",
                    nodes(root).any { it.text?.toString() in listOf("8", "99+") })

                val image = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
                try {
                    val bell = boxes[1]
                    val badgeRegion = Rect(bell.centerX() - (8 * density).toInt(), bell.top,
                        bell.right, bell.centerY())
                    val redXs = mutableSetOf<Int>()
                    var white = 0
                    for (y in badgeRegion.top until badgeRegion.bottom) {
                        for (x in badgeRegion.left until badgeRegion.right) {
                            val color = image.getPixel(x, y)
                            if (Color.red(color) > 180 && Color.green(color) < 110 && Color.blue(color) < 110) redXs += x
                            if (Color.red(color) > 235 && Color.green(color) > 235 && Color.blue(color) > 235) white++
                        }
                    }
                    assertTrue("Badge needs an unclipped red top-right background", redXs.size >= 10 * density)
                    assertTrue("Badge needs white text", white > 0)
                    if (fixtureCount == 8) eightRedWidth = redXs.size
                    else assertTrue("99+ must fit instead of clipping to a single digit", redXs.size >= eightRedWidth)
                    val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "notification-badge-fixtures")
                    directory.mkdirs()
                    File(directory, "hostbadge$fixtureCount.png").outputStream().use {
                        image.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                } finally { image.recycle() }
            }
            val root = requireNotNull(instrumentation.uiAutomation.rootInActiveWindow)
            val bell = clickable(nodes(root).single { it.contentDescription?.toString() == "最近被喷，100条未读" })
            assertTrue(bell.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            instrumentation.waitForIdleSync()
            assertEquals(1, clicks.get())
        }
    }

    private fun actions(bellDescription: String): List<Rect> {
        val device = InstrumentationRegistry.getInstrumentation().uiAutomation
        device.waitForIdle(150, 3_000)
        val wanted = listOf("搜索", bellDescription, "更多选项")
        val deadline = SystemClock.uptimeMillis() + 5_000
        var all: List<AccessibilityNodeInfo> = emptyList()
        do {
            device.rootInActiveWindow?.let { root -> root.refresh(); all = nodes(root) }
            if (wanted.all { description -> all.count { it.contentDescription?.toString() == description } == 1 }) {
                return wanted.map { description ->
                    val node = clickable(all.single { it.contentDescription?.toString() == description })
                    Rect().also(node::getBoundsInScreen)
                }
            }
            SystemClock.sleep(40)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Updated badge semantics did not arrive: expected=$wanted, actual=${all.mapNotNull { it.contentDescription?.toString() }}")
    }

    private fun clickable(start: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var node = start
        while (!node.isClickable && node.parent != null) node = node.parent
        assertTrue("Action must remain clickable", node.isClickable)
        return node
    }

    private fun nodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> = buildList {
        fun visit(node: AccessibilityNodeInfo) {
            // Refresh each virtual child, not just the root: Compose reuses these IDs
            // while its count semantics change. This public API is available at min29.
            node.refresh()
            add(node)
            for (index in 0 until node.childCount) node.getChild(index)?.let(::visit)
        }
        visit(root)
    }

    private fun frames(scenario: ActivityScenario<SettingsActivity>) {
        val latch = CountDownLatch(1)
        scenario.onActivity { activity ->
            activity.window.decorView.postOnAnimation {
                activity.window.decorView.postOnAnimation { latch.countDown() }
            }
        }
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        SystemClock.sleep(150)
    }
}
