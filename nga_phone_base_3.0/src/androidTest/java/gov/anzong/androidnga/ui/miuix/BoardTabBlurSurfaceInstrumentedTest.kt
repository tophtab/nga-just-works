package gov.anzong.androidnga.ui.miuix

import android.graphics.Color as PixelColor
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.BoardTabBlurSurface
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurface
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.ui.fragment.BoardSubTabs
import kotlin.math.abs

/** Real rendered sampler gate. Requires the parent's shared-track connection; not run offline. */
@RunWith(AndroidJUnit4::class)
class BoardTabBlurSurfaceInstrumentedTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun api33SamplesMovingBodyAndBlursEdgesWithoutRemovingTabClicks() {
        assumeTrue(Build.VERSION.SDK_INT >= 33)
        withFixture(scoped = true) { fixture ->
            val red = sample(fixture)
            onMain { fixture.color = Color.Blue }
            val blue = sample(fixture)
            assertTrue("A solid/empty/opaque track is not a live backdrop", delta(red, blue) > 24)
            onMain { fixture.stripes = true }
            val blurred = sample(fixture)
            // 8dp stripes are narrower than the segmented glass material’s blur radius.
            assertTrue("Sharp stripes remain: background is tinted but not blurred",
                abs(PixelColor.red(blurred) - PixelColor.blue(blurred)) < 24)
            onMain {
                val child = fixture.nodes().filter {
                    it.config.getOrNull(SemanticsProperties.Role) == Role.Tab
                }.single { node -> flatten(node).any { it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text == "子页" } }
                assertTrue(child.config[SemanticsActions.OnClick].action!!.invoke())
                assertEquals(listOf("fid=2"), fixture.calls)
            }
        }
    }

    @Test fun twoLabelsShareTheWholeTrackAndKeepTheThreeDpInset() {
        withFixture(scoped = true) { fixture ->
            await { fixture.nodes().count { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab } == 2 }
            onMain {
                val cells = fixture.nodes().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
                val density = fixture.view.resources.displayMetrics.density
                // 300dp host, 12dp gutters, 3dp inner padding, 8dp between labels.
                cells.forEach {
                    assertEquals(131f * density, it.size.width.toFloat(), 2f)
                    assertEquals(34f * density, it.size.height.toFloat(), 2f)
                }
            }
        }
    }

    @Test fun unscopedSharedTabsKeepTheirOpaqueTrack() {
        withFixture(scoped = false) { fixture ->
            val red = sample(fixture)
            onMain { fixture.color = Color.Blue }
            assertTrue(delta(red, sample(fixture)) <= 2)
        }
    }

    @Test fun oldPlatformBoardScopeFallsBackToOpaqueThemeSurface() {
        assumeTrue(Build.VERSION.SDK_INT < 33)
        withFixture(scoped = true) { fixture ->
            val red = sample(fixture)
            onMain { fixture.color = Color.Blue }
            assertTrue(delta(red, sample(fixture)) <= 2)
        }
    }

    private inner class Fixture(private val scoped: Boolean) {
        var color by mutableStateOf(Color.Red)
        var stripes by mutableStateOf(false)
        var selected by mutableStateOf("fid=1")
        val calls = mutableListOf<String>()
        lateinit var view: ComposeView
        private val tabs = listOf(
            BoardSubTabs.Tab("fid=1", "主页", 1, 0, "主页"),
            BoardSubTabs.Tab("fid=2", "子页", 2, 0, "子页"),
        )

        fun attach(activity: ReaderFixtureActivity) {
            activity.initializeViewTreeOwners()
            view = ComposeView(activity).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setViewTreeNavigationEventDispatcherOwner(activity)
                setContent { NgaMiuixTheme { content() } }
            }
            activity.setContentView(view)
        }

        @Composable private fun content() {
            val surface = rememberMiuixChromeSurface(captureContent = true)
            val page: @Composable () -> Unit = {
                Box(Modifier.fillMaxSize()) {
                    // Only this Compose body is sampled; the text/indicator is a sibling.
                    Canvas(Modifier.fillMaxSize().then(surface.contentModifier)) {
                        drawRect(color)
                        if (stripes) {
                            val stripeWidth = 8.dp.toPx()
                            var left = 0f
                            var index = 0
                            while (left < size.width) {
                                drawRect(if (index % 2 == 0) Color.Red else Color.Blue,
                                    topLeft = Offset(left, 0f),
                                    size = Size(minOf(stripeWidth, size.width - left), size.height))
                                left += stripeWidth
                                index++
                            }
                        }
                    }
                    BoardSubTabsBar(
                        tabs = tabs,
                        selectedKey = selected,
                        onSelect = {
                            calls.add(it)
                            selected = it
                        },
                        modifier = Modifier.align(Alignment.TopCenter).width(300.dp).testTag("board-blur-pixel-track"),
                    )
                }
            }
            if (scoped) BoardTabBlurSurface(surface, page) else page()
        }

        fun nodes(): List<SemanticsNode> = roots(view).flatMap {
            flatten(it.semanticsOwner.unmergedRootSemanticsNode)
        }
    }

    private fun withFixture(scoped: Boolean, block: (Fixture) -> Unit) {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            val fixture = Fixture(scoped)
            scenario.onActivity(fixture::attach)
            try {
                await { fixture.nodes().any { it.config.getOrNull(SemanticsProperties.TestTag) == "board-blur-pixel-track" } }
                block(fixture)
            } finally {
                onMain { fixture.view.disposeComposition() }
            }
        }
    }

    private fun sample(fixture: Fixture): Int {
        instrumentation.waitForIdleSync()
        SystemClock.sleep(200)
        val point = IntArray(2)
        onMain {
            val bounds = fixture.nodes().single {
                it.config.getOrNull(SemanticsProperties.TestTag) == "board-blur-pixel-track"
            }.boundsInRoot
            fixture.view.getLocationOnScreen(point)
            // Empty padding after the second label, away from the selected pill and corners.
            point[0] += (bounds.left + bounds.width * 0.88f).toInt()
            point[1] += (bounds.top + bounds.height * 0.5f).toInt()
        }
        val screenshot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        return try { screenshot.getPixel(point[0], point[1]) } finally { screenshot.recycle() }
    }

    private fun delta(a: Int, b: Int): Int = maxOf(
        abs(PixelColor.red(a) - PixelColor.red(b)),
        abs(PixelColor.green(a) - PixelColor.green(b)),
        abs(PixelColor.blue(a) - PixelColor.blue(b)),
    )
    private fun roots(view: View): List<ViewRootForTest> = buildList {
        if (view is ViewRootForTest) add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) addAll(roots(view.getChildAt(i)))
    }
    private fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)
    private fun await(predicate: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 8000
        while (SystemClock.uptimeMillis() < deadline) {
            var ready = false
            onMain { ready = predicate() }
            if (ready) return
            SystemClock.sleep(30)
        }
        throw AssertionError("Board blur fixture did not reach its real semantic layout")
    }
}
