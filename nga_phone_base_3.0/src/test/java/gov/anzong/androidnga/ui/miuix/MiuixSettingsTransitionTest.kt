package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.graphics.Color
import android.graphics.Matrix
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.animation.Transformation
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeState
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.ui.fragment.SettingsFragment

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixSettingsTransitionTest {
    class Host : FragmentActivity(), MiuixChromeOwner {
        override val isMiuixStyle = true
        override val miuixChrome = MiuixChromeState()
        override fun onTitleChanged(title: CharSequence?, color: Int) {
            super.onTitleChanged(title, color)
            miuixChrome.updateTitle(title)
        }
    }

    private fun withSettings(
        frameMs: Long = 16L,
        motionScale: Float = 1f,
        check: MiuixComposeTestWindow.(Host, SettingsFragment, ComposeView, () -> Long, (Long) -> Unit) -> Unit,
    ) {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        Robolectric.buildActivity(Host::class.java).setup().use { owner ->
            val activity = owner.get()
            // Rendering and looper idling can advance uptime independently of the Compose frame clock.
            var time = 0L
            var step = frameMs
            MiuixComposeTestWindow(activity, { time += step; time }, motionScale).use { window ->
                val fragment = SettingsFragment()
                activity.supportFragmentManager.beginTransaction().add(fragment, "settings").commitNow()
                val view = fragment.requireView() as ComposeView
                view.setBackgroundColor(Color.MAGENTA) // Expose holes between the two opaque pages.
                view.setParentCompositionContext(window.recomposer)
                activity.addContentView(view, ViewGroup.LayoutParams(-1, -1))
                try {
                    window.drawFrames(24)
                    window.check(activity, fragment, view, { time }, { step = it })
                } finally {
                    activity.supportFragmentManager.beginTransaction().remove(fragment).commitNow()
                    (view.parent as? ViewGroup)?.removeView(view)
                }
            }
        }
    }

    private fun ComposeView.nodes(): List<SemanticsNode> {
        val owner = (getChildAt(0) as ViewRootForTest).semanticsOwner
        fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
        return flatten(owner.unmergedRootSemanticsNode)
    }

    private fun ComposeView.offsets() = nodes()
        .filter { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
        .map { it.positionInRoot.x.roundToInt() }

    // Each step is 10 ms of unscaled animation time, including at 0.5x.
    private fun atBothScales(check: MiuixComposeTestWindow.(Host, SettingsFragment, ComposeView) -> Unit) {
        for (scale in listOf(1f, 0.5f)) withSettings((10 * scale).toLong(), scale) { host, fragment, view, _, _ ->
            check(host, fragment, view)
        }
    }

    @Test fun aboutUnifiesVersionUpdateControlsAndProjectLinks() = withSettings { activity, fragment, view, _, _ ->
        val about = SettingsFragment.CATEGORY_ABOUT
        val category = fragment.currentCategories().single { it.id == about }
        assertEquals("关于", category.title)
        assertFalse(category.sections.flatMap { it.items }.any { it.title == "关于" })
        fragment.openCategory(about)
        drawFrames(55)
        assertEquals("关于", activity.miuixChrome.title)
        assertTrue(view.shows(activity.getString(R.string.start_title)))
        fun row(label: String) = view.nodes().single { node ->
            !node.boundsInRoot.isEmpty && node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }
        val automatic = row(activity.getString(R.string.github_updater_auto_check))
        val manual = row("检查更新")
        val log = row("更新日志")
        assertEquals(automatic.boundsInRoot.left, manual.boundsInRoot.left, 1f)
        assertEquals(manual.boundsInRoot.left, log.boundsInRoot.left, 1f)
        fun target(label: SemanticsNode) = generateSequence(label) { it.parent }
            .first { it.config.contains(SemanticsActions.OnClick) }
        val autoRow = target(automatic)
        val checkRow = target(manual)
        val logRow = target(log)
        assertEquals("Both controls share one card", autoRow.parent?.id, checkRow.parent?.id)
        assertEquals("Check directly follows the switch", autoRow.boundsInRoot.bottom, checkRow.boundsInRoot.top, 1f)
        assertEquals("Changelog directly follows check", checkRow.boundsInRoot.bottom, logRow.boundsInRoot.top, 1f)
        val key = PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES
        val preferences = PreferenceUtils.getDefaultPreferences()
        val initial = preferences.all[key] as? Boolean
        try {
            val toggle = view.nodes().single { it.config.contains(SemanticsProperties.ToggleableState) }
            val click = generateSequence(toggle) { it.parent }.mapNotNull { it.config.getOrNull(SemanticsActions.OnClick)?.action }.first()
            assertTrue(click())
            drawFrames(8)
            assertEquals(!(initial ?: true), preferences.getBoolean(key, true))
            val list = view.nodes().first { it.config.contains(SemanticsActions.ScrollBy) }
            assertTrue(list.config[SemanticsActions.ScrollBy].action!!.invoke(0f, 900f))
            drawFrames(40)
            for (label in listOf("源代码", "问题反馈", "开源许可", "原项目代码", "原项目美工", "项目声明")) {
                assertTrue("Missing about entry: $label", view.shows(label))
            }
            assertTrue(view.nodes().any { it.config.contains(SemanticsActions.OnLongClick) })
        } finally {
            preferences.edit().apply { if (initial == null) remove(key) else putBoolean(key, initial) }.commit()
        }
        activity.onBackPressedDispatcher.onBackPressed()
        drawFrames(55)
        assertEquals(null, fragment.activeCategoryId())
        assertFalse(activity.isFinishing)
    }

    @Test fun onlyTheCoveredSettingsPageDarkensAndRestores() = atBothScales { activity, fragment, view ->
        val origin = IntArray(2).also(view::getLocationInWindow)
        // Follow each page's own surface as it slides; do not compare a navigation
        // glyph or its ripple to a different point of the stationary header.
        fun sample(x: Int): Int {
            val image = capture()
            return try {
                (0..8).maxOf { Color.green(image.getPixel(origin[0] + x + it, origin[1] + 3)) }
            } finally { image.recycle() }
        }
        val left = view.width / 5
        val right = view.width - left
        val surface = sample(left)
        fun checkHalfway() {
            repeat(55) {
                drawFrames(1)
                val positions = view.offsets()
                if (positions.size == 2 && positions.max() in view.width * 3 / 10..view.width * 7 / 10) {
                    val depth = 1f - positions.max().toFloat() / view.width
                    assertEquals("covered page at $positions", surface * (1f - .5f * depth), sample(left + positions.min()).toFloat(), 6f)
                    assertEquals("foreground must stay opaque", surface.toFloat(), sample(right).toFloat(), 3f)
                    return
                }
            }
            error("no intermediate frame")
        }
        assertTrue(surface > 180)
        fragment.openCategory(SettingsFragment.CATEGORY_READING)
        checkHalfway()
        drawFrames(56)
        activity.onBackPressedDispatcher.onBackPressed()
        checkHalfway()
        drawFrames(56)
        assertEquals(surface, sample(left))
    }

    @Test fun openingAndReturningStayContinuous() = withSettings { activity, fragment, view, _, _ ->
        fun frames(count: Int = 38) = List(count) { drawFrames(1); view.offsets() }
        fun settled() {
            assertEquals(listOf(0), view.offsets())
            assertFalse(activity.isFinishing)
        }
        settled()
        fragment.openCategory(SettingsFragment.CATEGORY_READING)
        val enter = frames()
        settled()
        activity.onBackPressedDispatcher.onBackPressed()
        val exit = frames()
        settled()
        for ((i, run) in listOf(enter, exit).withIndex()) {
            assertTrue(run.all { it.isNotEmpty() })
            val slide = run.filter { it.size == 2 }.map { it.max() }
            assertTrue(slide.distinct().size >= 5)
            assertTrue(slide.zipWithNext().all { (a, b) -> if (i == 0) a >= b else a <= b })
        }
        fragment.openCategory(SettingsFragment.CATEGORY_READING)
        drawFrames(5)
        activity.onBackPressedDispatcher.onBackPressed()
        assertTrue(frames(75).all { it.isNotEmpty() })
        settled()
    }

    @Test fun reversingDuringEntryKeepsTheNormalReturnPace() = atBothScales { activity, fragment, view ->
        fun returnTime(enterFrames: Int): Int {
            fragment.openCategory(SettingsFragment.CATEGORY_READING)
            drawFrames(enterFrames)
            var previous = view.offsets().max()
            activity.onBackPressedDispatcher.onBackPressed()
            var reverseStarted = false
            var reverseStartX = previous
            var reverseStartFrame = 0
            var elapsed = 0
            for (index in 0 until 85) {
                drawFrames(1)
                val offsets = view.offsets()
                val current = if (offsets == listOf(0)) 0 else offsets.max()
                if (!reverseStarted && current > previous) {
                    reverseStarted = true
                    reverseStartX = previous
                    reverseStartFrame = index
                }
                if (reverseStarted && current >= reverseStartX + (view.width - reverseStartX) * 0.9f) {
                    elapsed = (index - reverseStartFrame) * 10
                    break
                }
                previous = current
            }
            assertTrue("return never covered 90%: ${view.offsets()}", elapsed > 0)
            drawFrames(35)
            assertEquals(listOf(0), view.offsets())
            return elapsed
        }
        val normal = returnTime(56)
        assertTrue("normal return: $normal ms", normal in 210..250)
        for (delay in listOf(40, 20)) {
            val reversed = returnTime(delay)
            assertTrue("entry delay=$delay frames: 90% in $reversed ms vs $normal ms",
                abs(reversed - normal) <= 20)
        }
    }

    @Test fun categoryTransitionTracksMiuixWindowMotionAtSystemScale() {
        for (scale in listOf(1f, 0.5f)) withSettings(frameMs = 10, motionScale = scale) {
            activity, fragment, view, clock, _ ->
            val motion = AnimationUtils.loadAnimation(activity, R.anim.miuix_open_enter).apply {
                initialize(view.width, view.height, view.width, view.height)
                startTime = 0L
            }
            fragment.openCategory(SettingsFragment.CATEGORY_READING)
            drawFrames(2) // Let Compose install the target before sampling active animation time.
            val start = clock() + 10L // AnimatedContent begins on the following frame.
            var settled = false
            for (index in 0 until 65) {
                drawFrames(1)
                val elapsed = ((clock() - start) / scale).toLong()
                val transform = Transformation()
                motion.getTransformation(elapsed, transform)
                val expected = FloatArray(9).also(transform.matrix::getValues)[Matrix.MTRANS_X].roundToInt()
                val positions = view.offsets()
                val actual = if (positions == listOf(0)) 0 else positions.max()
                assertEquals("scale=$scale elapsed=${clock() - start}", expected, actual)
                if (positions == listOf(0)) { settled = true; break }
            }
            assertTrue("Miuix transition did not settle at scale=$scale", settled)
        }
    }

    @Test fun delayedFirstComposeFrameMatchesMiuixPaceRatherThanAnUnrelatedJump() =
        withSettings(frameMs = 10) { activity, fragment, view, clock, setStep ->
            val motion = AnimationUtils.loadAnimation(activity, R.anim.miuix_open_enter).apply {
                initialize(view.width, view.height, view.width, view.height)
                startTime = 0L
            }
            fragment.openCategory(SettingsFragment.CATEGORY_READING)
            drawFrames(2)
            drawFrames(1) // Ensure the target is actively moving before introducing the long display-frame gap.
            val start = clock()
            setStep(100)
            drawFrames(1)
            val elapsed = clock() - start
            val transform = Transformation()
            motion.getTransformation(elapsed, transform)
            val expected = FloatArray(9).also(transform.matrix::getValues)[Matrix.MTRANS_X].roundToInt()
            val actual = view.offsets().max()
            assertEquals("early presentation gap=${elapsed}ms", expected, actual)
            assertTrue("sampled default easing moves over a large skipped frame", view.width - actual > view.width / 3)
            setStep(10)
            drawFrames(50)
            assertEquals(listOf(0), view.offsets())
        }

    private fun ComposeView.shows(text: String) = nodes().any { node ->
        !node.boundsInRoot.isEmpty && node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    @Test fun chromeTitleRefreshDoesNotRequireRebuildingTheSettingsRows() = withSettings { host, _, view, _, _ ->
        host.miuixChrome.updateTitle("设置标题更新")
        drawFrames(6)
        assertTrue("same page title was not refreshed", view.shows("设置标题更新"))
        assertEquals(listOf(0), view.offsets())
    }

    // Viewport coordinates, half-open intervals. Include the right edge even if the last page is clipped.
    private fun gapSample(positions: List<Int>, width: Int): Int? {
        var coveredTo = 0
        var largest = IntRange.EMPTY
        for (position in positions.sorted() + width) {
            val left = position.coerceIn(0, width)
            if (left - coveredTo > largest.count()) largest = coveredTo until left
            coveredTo = maxOf(coveredTo, (position + width).coerceAtMost(width))
        }
        return if (largest.isEmpty()) null else largest.first + largest.count() / 2
    }

    @Test fun pixelProbeTargetsTheUncoveredInterval() {
        assertEquals(45, gapSample(listOf(90), 390))
        assertEquals(190, gapSample(listOf(240, -250), 390))
        assertEquals(345, gapSample(listOf(-90), 390))
        assertEquals(389, gapSample(listOf(-1, 390), 390))
        assertEquals(195, gapSample(emptyList(), 390))
        assertEquals(170, gapSample(listOf(200, -250), 390))
        assertEquals(null, gapSample(listOf(-60, 310), 390))
    }

    @Test fun switchingCategoryWhileReturningNeverExposesTheWindow() = atBothScales { activity, fragment, view ->
        val reading = SettingsFragment.CATEGORY_READING
        val account = SettingsFragment.CATEGORY_ACCOUNT
        val location = IntArray(2).also(view::getLocationInWindow)
        fun select(id: String) {
            val title = fragment.currentCategories().single { it.id == id }.title
            val row = view.nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == title } == true }
            val click = generateSequence(row) { it.parent }.mapNotNull { it.config.getOrNull(SemanticsActions.OnClick)?.action }.first()
            assertTrue(click())
            assertEquals(id, fragment.activeCategoryId())
        }
        for (target in listOf(account, reading, SettingsFragment.CATEGORY_NETWORK)) {
            fragment.openCategory(reading)
            drawFrames(56)
            activity.onBackPressedDispatcher.onBackPressed()
            drawFrames(30)
            if (target == SettingsFragment.CATEGORY_NETWORK) {
                select(account)
                drawFrames(3)
                activity.onBackPressedDispatcher.onBackPressed()
                drawFrames(3)
            }
            select(target)
            repeat(100) { i ->
                drawFrames(1)
                val positions = view.offsets()
                val gap = gapSample(positions, view.width)
                val msg = "$target frame $i: $positions"
                if (gap != null || i == 17) {
                    val frame = capture()
                    try {
                        val pixel = frame.getPixel(location[0] + (gap ?: view.width / 9), location[1] + view.height / 2)
                        assertTrue("window exposed: $msg at $gap", pixel != Color.MAGENTA)
                    } finally { frame.recycle() }
                }
                assertEquals(msg, null, gap)
            }
            assertEquals(listOf(0), view.offsets())
            assertFalse(activity.isFinishing)
            assertEquals(target, fragment.activeCategoryId())
            val item = fragment.findCategorySections(target).first { it.items.isNotEmpty() }.items.first()
            assertTrue("wrong visible page: $target", view.shows(item.title))
            activity.onBackPressedDispatcher.onBackPressed()
            drawFrames(56)
        }
    }
}
