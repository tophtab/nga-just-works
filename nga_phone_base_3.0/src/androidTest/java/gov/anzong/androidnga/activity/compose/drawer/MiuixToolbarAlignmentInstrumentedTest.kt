package gov.anzong.androidnga.activity.compose.drawer

import android.graphics.RectF
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.MiuixAction
import com.justwen.androidnga.ui.compose.miuix.MiuixActions
import com.justwen.androidnga.ui.compose.miuix.MiuixCardHorizontalMargin
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.activity.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Search
import java.util.concurrent.atomic.AtomicInteger

/**
 * Actual shared MiuixPage/MiuixActions + official card geometry, not nominal arithmetic.
 * SettingsActivity is only a Compose host. No account/network/preference writes are arranged.
 * Run on both phone and wide/landscape windows; each case exercises overflow present/absent
 * and host badge counts 0/8/100. These fixtures are not real unread counts.
 */
@RunWith(AndroidJUnit4::class)
class MiuixToolbarAlignmentInstrumentedTest {
    @Test fun smallBarLtr() = verify(largeTitle = false, direction = LayoutDirection.Ltr)
    @Test fun smallBarRtl() = verify(largeTitle = false, direction = LayoutDirection.Rtl)
    @Test fun largeBarLtr() = verify(largeTitle = true, direction = LayoutDirection.Ltr)
    @Test fun largeBarRtl() = verify(largeTitle = true, direction = LayoutDirection.Rtl)

    private fun verify(largeTitle: Boolean, direction: LayoutDirection) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        for (withOverflow in listOf(false, true)) {
            val count = mutableIntStateOf(0)
            val navigationClicks = AtomicInteger()
            val actionClicks = AtomicInteger()
            val menuClicks = AtomicInteger()
            val titleClicks = AtomicInteger()
            var density = 1f
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    density = activity.resources.displayMetrics.density
                    activity.setContentView(ComposeView(activity).apply {
                        setContent {
                            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                                NgaMiuixTheme {
                                    MiuixPage(
                                        title = "顶栏边缘回归",
                                        largeTitle = largeTitle,
                                        navIcon = MiuixNavIcon.Back,
                                        onNavigationClick = { navigationClicks.incrementAndGet() },
                                        onTitleClick = { titleClicks.incrementAndGet() },
                                        // Keep this fixture independent of backdrop replay.
                                        captureContentForBlur = false,
                                        actions = {
                                            MiuixActions(buildList {
                                                add(MiuixAction("通知", icon = MiuixNotificationBell,
                                                    alwaysShow = true, badgeCount = count.intValue) {})
                                                add(MiuixAction("末个操作", icon = MiuixIcons.Search,
                                                    alwaysShow = true) { actionClicks.incrementAndGet() })
                                                if (withOverflow) add(MiuixAction(MENU_TEXT) { menuClicks.incrementAndGet() })
                                            })
                                        },
                                    ) { page ->
                                        // Same outer margin as real topic cards; put semantics AFTER
                                        // padding so raw measured bounds exclude the outer gutter.
                                        Card(
                                            modifier = Modifier
                                                .padding(top = page.padding.calculateTopPadding())
                                                .padding(horizontal = MiuixCardHorizontalMargin)
                                                .semantics { contentDescription = CARD_DESCRIPTION }
                                                .fillMaxWidth(),
                                            insideMargin = PaddingValues(0.dp),
                                        ) {
                                            Box(Modifier.fillMaxWidth().height(48.dp))
                                        }
                                    }
                                }
                            }
                        }
                    })
                }
                var baseline: Geometry? = null
                for (hostCount in listOf(0, 8, 100)) {
                    scenario.onActivity { count.intValue = hostCount }
                    val description = if (hostCount == 0) "通知" else "通知，${hostCount}条未读"
                    val measured = awaitGeometry(description, withOverflow)
                    assertEdgesAndTargets(measured, density, direction, withOverflow)
                    baseline?.let { initial ->
                        assertRect("Badge must not displace navigation", initial.navigation, measured.navigation)
                        assertRect("Badge keeps its 48dp layout", initial.badge, measured.badge)
                        assertRect("Badge must not displace trailing action", initial.action, measured.action)
                        if (withOverflow) assertRect("Badge must not displace More", initial.overflow!!, measured.overflow!!)
                    } ?: run { baseline = measured }
                }
                val final = awaitGeometry("通知，100条未读", withOverflow)
                tap(final.navigation)
                instrumentation.waitForIdleSync()
                assertEquals("Navigation fires exactly once", 1, navigationClicks.get())
                tap(final.action)
                instrumentation.waitForIdleSync()
                assertEquals("Trailing action fires exactly once", 1, actionClicks.get())
                if (withOverflow) {
                    tap(final.overflow!!)
                    val popupItem = awaitMenuItem()
                    tap(popupItem)
                    instrumentation.waitForIdleSync()
                    assertEquals("Overflow dispatch fires exactly once", 1, menuClicks.get())
                }
                assertEquals("Child buttons must not leak taps to the title", 0, titleClicks.get())
            }
        }
    }

    private data class Geometry(
        val card: RectF,
        val navigation: RectF,
        val badge: RectF,
        val action: RectF,
        val overflow: RectF?,
    )

    private fun assertEdgesAndTargets(boxes: Geometry, density: Float, direction: LayoutDirection, withOverflow: Boolean) {
        val trailing = if (withOverflow) boxes.overflow!! else boxes.action
        val tolerance = 1.5f // Physical-pixel rounding, not a dp allowance for another gutter.
        if (direction == LayoutDirection.Ltr) {
            assertEquals("Navigation/card start edge", boxes.card.left, boxes.navigation.left, tolerance)
            assertEquals("Last action/card end edge", boxes.card.right, trailing.right, tolerance)
        } else {
            assertEquals("RTL navigation/card start edge", boxes.card.right, boxes.navigation.right, tolerance)
            assertEquals("RTL last action/card end edge", boxes.card.left, trailing.left, tolerance)
        }
        val targets = listOfNotNull(boxes.navigation, boxes.badge, boxes.action, boxes.overflow)
        targets.forEach {
            assertTrue("Measured clickable width must be >=44dp: $it", it.width() >= 44 * density - 1)
            assertTrue("Measured clickable height must be >=44dp: $it", it.height() >= 44 * density - 1)
        }
        val ordered = targets.sortedBy { it.left }
        ordered.zipWithNext().forEach { (left, right) ->
            assertTrue("Clickable layouts must not overlap: $left / $right", left.right <= right.left + 1)
        }
    }

    private fun awaitGeometry(badgeDescription: String, withOverflow: Boolean): Geometry {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + 5_000
        var found: Geometry? = null
        do {
            instrumentation.runOnMainSync {
                val nodes = composeNodes()
                fun described(description: String) = nodes.singleOrNull {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true
                }
                val card = described(CARD_DESCRIPTION)
                val navigation = described("返回")
                val badge = described(badgeDescription)
                val action = described("末个操作")
                val overflow = if (withOverflow) described("更多选项") else null
                if (card != null && navigation != null && badge != null && action != null && (!withOverflow || overflow != null)) {
                    found = Geometry(rawBounds(card), rawBounds(clickable(navigation)), rawBounds(clickable(badge)),
                        rawBounds(clickable(action)), overflow?.let { rawBounds(clickable(it)) })
                }
            }
            if (found != null && found.card.width() > 0f) return found
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Toolbar/card semantics did not arrive: badge=$badgeDescription overflow=$withOverflow")
    }

    private fun awaitMenuItem(): RectF {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + 5_000
        var found: RectF? = null
        do {
            instrumentation.runOnMainSync {
                composeNodes().singleOrNull { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == MENU_TEXT } == true
                }?.let { found = rawBounds(clickable(it)) }
            }
            if (found != null && found.width() > 0f) {
                // Allow the official popup's reveal transform to settle before coordinate input.
                SystemClock.sleep(350)
                instrumentation.runOnMainSync {
                    composeNodes().singleOrNull { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == MENU_TEXT } == true
                    }?.let { found = rawBounds(clickable(it)) }
                }
                return checkNotNull(found)
            }
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Overflow popup item did not arrive")
    }

    private fun composeNodes(): List<SemanticsNode> = buildList {
        fun visitNode(node: SemanticsNode) { add(node); node.children.forEach(::visitNode) }
        fun visitView(view: View) {
            if (view is ViewRootForTest) visitNode(view.semanticsOwner.unmergedRootSemanticsNode)
            if (view is ViewGroup) for (index in 0 until view.childCount) visitView(view.getChildAt(index))
        }
        WindowInspector.getGlobalWindowViews().forEach(::visitView)
    }

    private fun clickable(start: SemanticsNode): SemanticsNode {
        var node = start
        while (node.config.getOrNull(SemanticsActions.OnClick) == null && node.parent != null) node = node.parent!!
        assertNotNull("Button needs real click semantics", node.config.getOrNull(SemanticsActions.OnClick))
        return node
    }

    private fun rawBounds(node: SemanticsNode): RectF {
        val position = node.positionOnScreen
        return RectF(position.x, position.y, position.x + node.size.width, position.y + node.size.height)
    }

    private fun assertRect(message: String, expected: RectF, actual: RectF) {
        assertEquals(message, expected.left, actual.left, 1f)
        assertEquals(message, expected.top, actual.top, 1f)
        assertEquals(message, expected.right, actual.right, 1f)
        assertEquals(message, expected.bottom, actual.bottom, 1f)
    }

    private fun tap(bounds: RectF) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val start = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, bounds.centerX(), bounds.centerY(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue("Touch event injection failed", automation.injectInputEvent(event, true)) }
            finally { event.recycle() }
        }
    }

    private companion object {
        const val CARD_DESCRIPTION = "toolbar-card-edge-fixture"
        const val MENU_TEXT = "顶栏回归菜单"
    }
}
