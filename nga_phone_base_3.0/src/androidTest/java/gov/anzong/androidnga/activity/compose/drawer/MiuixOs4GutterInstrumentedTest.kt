package gov.anzong.androidnga.activity.compose.drawer

import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Scaffold
import kotlin.math.abs

/** Actual native task/bar bounds. Compile-only until device execution is separately authorized. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class MiuixOs4GutterInstrumentedTest {
    @Test fun glassCapsuleRetainsSymmetricOuterBreathingRoomAndThreeTouchTargets() = checkGlassBar("os4")
    @Test fun liquidCapsuleKeepsThreeDestinationsAndSeparateSearch() = checkGlassBar("liquid")

    private fun checkGlassBar(style: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val selected = mutableStateOf("bookmark")
        var searches = 0
        var host: ComposeView? = null
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                host = ComposeView(activity).apply {
                    setContent {
                        NgaMiuixTheme {
                            val navigation = miuixHomeNavigationSurface(style)
                            Scaffold(
                                modifier = Modifier.fillMaxSize(),
                                bottomBar = {
                                    Box(Modifier.fillMaxWidth()) {
                                        navigation.bottomBar(selected.value, { searches++ }) { selected.value = it }
                                    }
                                },
                            ) {
                                Canvas(Modifier.fillMaxSize().then(navigation.contentModifier)) {
                                    drawRect(Color(0xFF197D68))
                                }
                            }
                        }
                    }
                }
                activity.setContentView(host)
            }
            val deadline = SystemClock.uptimeMillis() + 4000
            var ready = false
            while (!ready && SystemClock.uptimeMillis() < deadline) {
                instrumentation.runOnMainSync {
                    ready = nodes(requireNotNull(host)).any {
                        it.config.getOrNull(SemanticsProperties.TestTag) == "miuix_${style}_navigation" && it.size.width > 0
                    }
                }
                if (!ready) SystemClock.sleep(20)
            }
            assertTrue("Actual glass node must have been laid out", ready)
            if (style == "liquid") {
                // A uniform page exposes the lens rim even when there is nothing to refract.
                instrumentation.waitForIdleSync()
                val image = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
                try {
                    scenario.onActivity { activity ->
                        val view = requireNotNull(host)
                        val search = nodes(view).single { it.config.getOrNull(SemanticsProperties.TestTag) == "miuix_liquid_search" }
                        val origin = rootOrigin(search, view)
                        val density = activity.resources.displayMetrics.density
                        val x = origin[0] + search.boundsInRoot.center.x.toInt()
                        val top = origin[1] + search.boundsInRoot.top.toInt()
                        val bottom = origin[1] + search.boundsInRoot.bottom.toInt()
                        val rim = (3..9).flatMap { dp ->
                            val inset = (dp * density).toInt()
                            listOf(top + inset, bottom - 1 - inset)
                        }.map { android.graphics.Color.green(image.getPixel(x, it)) }
                        assertTrue("The lens must not flatten into an OS4 fill", rim.max() - rim.min() > 6)
                    }
                } finally { image.recycle() }
            }
            scenario.onActivity { activity ->
                val root = requireNotNull(host)
                val all = nodes(root)
                val glass = all.single { it.config.getOrNull(SemanticsProperties.TestTag) == "miuix_${style}_navigation" }
                val location = IntArray(2)
                root.getLocationOnScreen(location)
                val origin = rootOrigin(glass, root)
                val rectangle = RectF(
                    origin[0] + glass.positionInRoot.x,
                    origin[1] + glass.positionInRoot.y,
                    origin[0] + glass.positionInRoot.x + glass.size.width,
                    origin[1] + glass.positionInRoot.y + glass.size.height,
                )
                val density = activity.resources.displayMetrics.density
                val safe = root.rootWindowInsets?.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout())
                val left = rectangle.left - location[0] - (safe?.left ?: 0)
                val right = location[0] + root.width - (safe?.right ?: 0) - rectangle.right
                // OS4 tags the inset group. Liquid tags the full host and insets its children.
                if (style == "os4") {
                    val gutter = 24f * density
                    assertTrue("Left outer gutter is outside the capsule, not item padding: $rectangle", left >= gutter - 2)
                    assertTrue("Right outer gutter is outside the capsule, not item padding: $rectangle", right >= gutter - 2)
                    assertTrue("Insets-adjusted outer gutters remain symmetric", abs(left - right) <= 2)
                }
                val search = all.single { it.config.getOrNull(SemanticsProperties.TestTag) == "miuix_${style}_search" }
                assertEquals(search.size.width, search.size.height)
                assertTrue(search.size.width >= 48 * density - 1)
                assertTrue(glass.boundsInRoot.contains(search.boundsInRoot.center))
                val targets = MIUIX_HOME_NAV_IDS.map { id ->
                    val label = miuixHomeCategoryTitle(id)
                    val action = all.firstOrNull {
                        it.config.getOrNull(SemanticsActions.OnClick) != null &&
                            (it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true ||
                                it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true)
                    }
                    assertNotNull("Destination stays exposed as an actual clickable node: $label", action)
                    val node = requireNotNull(action)
                    assertFalse("Search stays separate from tabs", node.boundsInRoot.overlaps(search.boundsInRoot))
                    assertTrue("44dp-wide touch target remains: $label", node.size.width >= 44 * density - 2)
                    assertTrue("44dp-high touch target remains: $label", node.size.height >= 44 * density - 2)
                    node
                }
                if (style == "liquid") {
                    // Test the clickable children, not the full-width backdrop host.
                    val first = targets.first().boundsInRoot
                    val last = targets.last().boundsInRoot
                    assertTrue(first.left >= (safe?.left ?: 0) + 24 * density - 2)
                    assertTrue(last.right < search.boundsInRoot.left)
                    assertTrue(search.boundsInRoot.right <= root.width - (safe?.right ?: 0) - 24 * density + 2)
                    assertEquals(true, targets.first().config.getOrNull(SemanticsProperties.Selected))
                }
                assertTrue(requireNotNull(search.config.getOrNull(SemanticsActions.OnClick)?.action).invoke())
                assertEquals(1, searches)
                assertEquals("bookmark", selected.value)
                assertTrue(requireNotNull(targets.last().config.getOrNull(SemanticsActions.OnClick)?.action).invoke())
                assertEquals("profile", selected.value)
                assertEquals(1, searches)
            }
        }
    }

    private fun roots(view: View): List<ViewRootForTest> = buildList {
        if (view is ViewRootForTest) add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) addAll(roots(view.getChildAt(index)))
    }

    private fun nodes(view: View): List<SemanticsNode> = roots(view).flatMap {
        flatten(it.semanticsOwner.unmergedRootSemanticsNode)
    }

    private fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)

    private fun rootOrigin(node: SemanticsNode, view: View): IntArray {
        val owner = roots(view).single { flatten(it.semanticsOwner.unmergedRootSemanticsNode).any { candidate -> candidate.id == node.id } }
        return IntArray(2).also { (owner as View).getLocationOnScreen(it) }
    }
}
