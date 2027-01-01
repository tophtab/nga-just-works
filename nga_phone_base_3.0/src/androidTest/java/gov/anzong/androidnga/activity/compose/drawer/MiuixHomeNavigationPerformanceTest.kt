package gov.anzong.androidnga.activity.compose.drawer

import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import gov.anzong.androidnga.activity.MainActivity
import gov.anzong.androidnga.activity.MiuixMainActivity
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.ui.fragment.dialog.VersionUpgradeDialogFragment
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/** Real MainActivity -> NavigationDrawerFragment -> existing pager/grids, not a Settings host.
 * Run on a disconnected, account-free disposable .debug installation with
 * ngaNavigationDisposable=true. Classic/Miuix appearances are prepared externally; unsupported
 * appearance tests are explicitly skipped, never switched by the test. No FPS benefit is asserted.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 26)
class MiuixHomeNavigationPerformanceTest {
    @Test fun miuixRegularClicks() = measure(miuix = true, style = "classic", mode = InputMode.CLICK)
    @Test fun miuixRegularSwipes() = measure(miuix = true, style = "classic", mode = InputMode.SWIPE)
    @Test fun miuixFloatingClicks() = measure(miuix = true, style = "floating", mode = InputMode.CLICK)
    @Test fun miuixFloatingSwipes() = measure(miuix = true, style = "floating", mode = InputMode.SWIPE)
    @Test @SdkSuppress(minSdkVersion = 33)
    fun miuixOs4Clicks() = measure(miuix = true, style = "os4", mode = InputMode.CLICK)
    @Test @SdkSuppress(minSdkVersion = 33)
    fun miuixOs4Swipes() = measure(miuix = true, style = "os4", mode = InputMode.SWIPE)
    @Test @SdkSuppress(minSdkVersion = 33)
    fun miuixLiquidClicks() = measure(miuix = true, style = "liquid", mode = InputMode.CLICK)
    @Test @SdkSuppress(minSdkVersion = 33)
    fun miuixLiquidSwipes() = measure(miuix = true, style = "liquid", mode = InputMode.SWIPE)
    @Test @SdkSuppress(minSdkVersion = 33)
    fun miuixLiquidReverseThenOpenProfile() = measure(miuix = true, style = "liquid", mode = InputMode.REVERSE)
    @Test fun classicCategoryClicks() = measure(miuix = false, style = null, mode = InputMode.CLICK)
    @Test fun classicCategorySwipes() = measure(miuix = false, style = null, mode = InputMode.SWIPE)

    private enum class InputMode { CLICK, SWIPE, REVERSE }
    private data class SwitchWindow(
        val from: String, val to: String, val round: Int, val firstVisit: Boolean,
        val startNs: Long, val endNs: Long, val after: HomeUiState, val tapNs: Long?,
    )

    private fun measure(miuix: Boolean, style: String?, mode: InputMode) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        OfflineHomeNavigationFixture.open(miuix, style).use { fixture ->
            val activityClass = if (miuix) MiuixMainActivity::class.java else MainActivity::class.java
            val intent = Intent(instrumentation.targetContext, activityClass)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            val windows = mutableListOf<SwitchWindow>()
            val result = JSONObject().put("schema", 2).put("status", "incomplete")
                .put("host", activityClass.name).put("appearance", if (miuix) "miuix" else "classic")
                .put("style", style ?: "classic-category-tabs").put("input", mode.name.lowercase())
                .put("sdk", Build.VERSION.SDK_INT).put("buildType", "debug").put("coldStartMeasured", false)
                .put("fixtureRowsPerRoot", OfflineHomeNavigationFixture.ROW_COUNT)
                .put("categoryCount", fixture.categories.size).put("accounts", 0)
                .put("offlineGuard", "no INTERNET-capable network observed; no request-count claim")
                .put("preloadingChanged", miuix).put("effectsChanged", false)
                .put("preloadPolicy", if (miuix) "staged-idle-neighbours" else "classic")
            try {
                ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                    scenario.onActivity { activity ->
                        assertEquals("Use the actual launch Activity", activityClass, activity.javaClass)
                        assertEquals("Actual host appearance must match this group", miuix,
                            (activity as MiuixChromeOwner).isMiuixStyle)
                        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        // Dismiss only the local first-install changelog; never edit version keys.
                        activity.supportFragmentManager.fragments.filterIsInstance<VersionUpgradeDialogFragment>()
                            .forEach { it.dismiss() }
                    }
                    instrumentation.waitForIdleSync()
                    val driver = RealHomeDriver(scenario, fixture, miuix)
                    driver.awaitSettled("bookmark")
                    // Setup is outside the frame intervals: a deep, nonempty real bookmark grid.
                    val beforeScroll = driver.firstVisibleFixturePosition("bookmark")
                    driver.scrollBookmark()
                    val bookmarkPosition = driver.awaitStableBookmarkPosition()
                    assertNotEquals("The real 120-row grid must scroll, not an empty host", beforeScroll.first, bookmarkPosition.first)
                    fixture.assertOfflineAndGuest()
                    fixture.assertOrderUnchanged()
                    var captured: HomeNavigationFrameMetrics? = null
                    scenario.onActivity { activity ->
                        val decor = activity.window.decorView
                        result.put("widthPx", decor.width).put("heightPx", decor.height)
                            .put("density", activity.resources.displayMetrics.density)
                            .put("refreshRateHz", requireNotNull(decor.display).refreshRate)
                        captured = HomeNavigationFrameMetrics(activity)
                    }
                    val metrics = requireNotNull(captured)
                    try {
                        val sequence = when {
                            mode == InputMode.REVERSE -> listOf("profile", "bookmark")
                            miuix && mode == InputMode.CLICK -> listOf("all", "profile", "bookmark", "profile", "all", "bookmark")
                            miuix -> listOf("all", "profile", "all", "bookmark")
                            else -> listOf(fixture.categories[0].id, fixture.categories[1].id,
                                fixture.categories[0].id, "bookmark")
                        }
                        val visited = mutableSetOf("bookmark")
                        repeat(3) { round ->
                            for (expected in sequence) {
                                fixture.assertOfflineAndGuest()
                                val before = driver.readState()
                                assertNotEquals("A no-op must not count as a destination switch", expected, before.selectedId)
                                val startNs = System.nanoTime()
                                val tapNs = when (mode) {
                                    InputMode.CLICK -> driver.tap(expected)
                                    InputMode.SWIPE -> {
                                        driver.swipeTo(expected, before.selectedId)
                                        null
                                    }
                                    InputMode.REVERSE -> {
                                        if (before.selectedId == "bookmark") driver.reverseBeforeSwitch(before)
                                        driver.tap(expected)
                                    }
                                }
                                val after = driver.awaitSettled(expected)
                                val settledNs = System.nanoTime()
                                if (expected == "bookmark") {
                                    val returned = driver.firstVisibleFixturePosition("bookmark")
                                    assertEquals("Round trip lost the actual first visible bookmark", bookmarkPosition.first, returned.first)
                                    assertEquals("Round trip moved the bookmark viewport", bookmarkPosition.second.toDouble(), returned.second.toDouble(), 2.0)
                                }
                                windows += SwitchWindow(before.selectedId, expected, round, visited.add(expected),
                                    startNs, settledNs, after, tapNs)
                            }
                        }
                        driver.awaitDraws(3)
                        scenario.onActivity { metrics.detach() }
                        val samples = metrics.snapshot()
                        val allAccepted = mutableListOf<NavigationFrameSample>()
                        val transitions = JSONArray()
                        for (window in windows) {
                            val segment = HomeNavigationFrameStats.during(samples, window.startNs, window.endNs)
                            val summary = HomeNavigationFrameStats.summarize(segment)
                            assertTrue("Every verified switch needs real Window samples: ${window.from}->${window.to}", summary.frames > 0)
                            allAccepted += segment
                            transitions.put(summary.toJson().put("from", window.from).put("to", window.to)
                                .put("round", window.round).put("firstDestinationVisit", window.firstVisit)
                                .put("startNs", window.startNs).put("endNs", window.endNs)
                                .put("tapToVerifiedSettleNs", window.tapNs?.let { window.endNs - it } ?: JSONObject.NULL)
                                .put("selectedId", window.after.selectedId).put("currentId", window.after.currentId ?: JSONObject.NULL)
                                .put("settledId", window.after.settledId).put("visibleFixtureRows", window.after.fixtureRowCount)
                                .put("selectedCategoryIds", JSONArray(window.after.selectedCategoryIds))
                                .put("frames", summary.frames).put("timeline", segment.toJson()))
                        }
                        assertEquals("Count actual verified operations, not a click loop", sequence.size * 3, windows.size)
                        assertEquals("Every operation must have its own evidence", windows.size, transitions.length())
                        fixture.assertOfflineAndGuest()
                        fixture.assertOrderUnchanged()
                        val overall = HomeNavigationFrameStats.summarize(allAccepted)
                        result.put("status", "passed").put("verifiedSwitches", windows.size)
                            .put("transitions", transitions).put("summary", overall.toJson())
                            .put("invalidFrameReports", metrics.invalidReports.get())
                            .put("reportsComplete", overall.droppedReports == 0 && metrics.invalidReports.get() == 0)
                    } finally {
                        try { scenario.onActivity { metrics.detach() } } finally { metrics.close() }
                    }
                }
                writeEvidence(result)
            } catch (failure: Throwable) {
                result.put("status", "failed").put("verifiedSwitchesBeforeFailure", windows.size)
                    .put("failure", failure.javaClass.simpleName + ": " + failure.message)
                try { writeEvidence(result) } catch (evidenceFailure: Throwable) { failure.addSuppressed(evidenceFailure) }
                throw failure
            }
        }
    }

    private fun writeEvidence(result: JSONObject) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = requireNotNull(instrumentation.targetContext.getExternalFilesDir(null))
        val file = File(directory, "nga-navigation-${result.getString("appearance")}-${result.getString("style")}-${result.getString("input")}-${System.nanoTime()}.json")
        file.writeText(result.toString())
        val saved = JSONObject(file.readText())
        assertEquals("Read back the exact evidence file", result.getString("status"), saved.getString("status"))
        if (saved.getString("status") == "passed") assertEquals(saved.getInt("verifiedSwitches"), saved.getJSONArray("transitions").length())
        val summary = JSONObject().put("path", file.absolutePath).put("status", saved.getString("status"))
            .put("verifiedSwitches", saved.optInt("verifiedSwitches", saved.optInt("verifiedSwitchesBeforeFailure")))
            .put("summary", saved.optJSONObject("summary") ?: JSONObject.NULL)
        instrumentation.sendStatus(0, Bundle().apply { putString("navigation_frame_metrics", summary.toString()) })
        println("NGA_NAV_FRAME_METRICS=$summary")
    }

    private data class TextBox(val text: String, val bounds: Rect)
    private data class HomeUiState(
        val selectedId: String, val currentId: String?, val settledId: String?,
        val selectedIds: List<String>, val navigationPending: Boolean, val isScrollInProgress: Boolean,
        val offsetFraction: Float, val pagerBounds: Rect, val navigationBounds: Map<String, Rect>,
        val texts: List<TextBox>, val selectedCategoryIds: List<String>, val fixtureRowCount: Int,
    )

    /** Reads only the actual fragment's native Compose owner. No Compose test-rule dependency. */
    private class RealHomeDriver(
        private val scenario: ActivityScenario<MainActivity>,
        private val fixture: OfflineHomeNavigationFixture,
        private val miuix: Boolean,
    ) {
        private val instrumentation = InstrumentationRegistry.getInstrumentation()
        private val ids: List<String> get() = if (miuix) MIUIX_HOME_NAV_IDS else fixture.orderedIds
        private fun label(id: String): String = if (miuix) miuixHomeCategoryTitle(id) else fixture.boards.single { it.id == id }.name

        fun readState(): HomeUiState {
            var state: HomeUiState? = null
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag(NavigationDrawerFragment::class.java.simpleName)
                assertTrue("The real MainActivity must own its existing home fragment", fragment is NavigationDrawerFragment)
                val roots = mutableListOf<ViewRootForTest>()
                fun visitView(view: View) {
                    if (view is ViewRootForTest) roots += view
                    if (view is ViewGroup) for (index in 0 until view.childCount) visitView(view.getChildAt(index))
                }
                visitView(requireNotNull(fragment).requireView())
                val root = roots.single()
                val nodes = mutableListOf<SemanticsNode>()
                fun visit(node: SemanticsNode) { nodes += node; node.children.forEach(::visit) }
                visit(root.semanticsOwner.unmergedRootSemanticsNode)
                val decor = activity.window.decorView
                val screen = IntArray(2).also(decor::getLocationOnScreen)
                val window = IntArray(2).also(decor::getLocationInWindow)
                fun bounds(node: SemanticsNode): Rect {
                    val box = node.boundsInWindow
                    return Rect((box.left + screen[0] - window[0]).roundToInt(), (box.top + screen[1] - window[1]).roundToInt(),
                        (box.right + screen[0] - window[0]).roundToInt(), (box.bottom + screen[1] - window[1]).roundToInt())
                }
                fun hasLabel(node: SemanticsNode, value: String): Boolean =
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == value } == true ||
                        node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(value) == true
                fun action(value: String): Pair<Boolean, Rect>? {
                    val owners = nodes.filter { hasLabel(it, value) }.mapNotNull { child ->
                        generateSequence(child) { it.parent }.firstOrNull { it.config.getOrNull(SemanticsActions.OnClick) != null }
                    }.distinctBy { it.id }.filter { bounds(it).let { box -> box.width() > 0 && box.height() > 0 } }
                    if (owners.isEmpty()) return null
                    assertEquals("One real clickable owner for $value", 1, owners.size)
                    val owner = owners.single()
                    val selected = generateSequence(owner) { it.parent }.any { it.config.getOrNull(SemanticsProperties.Selected) == true }
                    return selected to bounds(owner)
                }
                val actions = ids.mapNotNull { id -> action(label(id))?.let { id to it } }.toMap()
                val selectedIds = ids.filter { actions[it]?.first == true }
                val pagerNode: SemanticsNode
                val selectedId: String
                val currentId: String?
                val settledId: String?
                val pending: Boolean
                val inProgress: Boolean
                val offset: Float
                if (miuix) {
                    pagerNode = nodes.single { it.config.getOrNull(MiuixHomePagerObservationKey) != null }
                    val observed = requireNotNull(pagerNode.config.getOrNull(MiuixHomePagerObservationKey)).invoke()
                    selectedId = observed.selectedId
                    currentId = observed.currentId
                    settledId = observed.settledId
                    pending = observed.navigationPending
                    inProgress = observed.isScrollInProgress
                    offset = observed.offsetFraction
                } else {
                    pagerNode = nodes.single { it.config.getOrNull(ClassicHomePagerObservationKey) != null }
                    val observed = requireNotNull(pagerNode.config.getOrNull(ClassicHomePagerObservationKey)).invoke()
                    selectedId = selectedIds.singleOrNull().orEmpty()
                    currentId = null // Classic's existing interaction callback exposes settled, not currentPage.
                    settledId = fixture.orderedIds.getOrNull(observed.settledPage)
                    pending = false
                    inProgress = observed.isScrollInProgress
                    offset = 0f
                }
                val pagerBounds = bounds(pagerNode)
                val texts = nodes.flatMap { node ->
                    val box = bounds(node)
                    if (box.width() <= 0 || box.height() <= 0 || !pagerBounds.contains(box.centerX(), box.centerY())) emptyList()
                    else node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { TextBox(it.text, box) }
                }
                val selectedCategories = if (miuix && selectedId == "all") fixture.categories.mapNotNull { category ->
                    action(category.name)?.takeIf { it.first }?.let { category.id }
                } else emptyList()
                state = HomeUiState(selectedId, currentId, settledId, selectedIds, pending, inProgress, offset,
                    pagerBounds, actions.mapValues { it.value.second }, texts, selectedCategories,
                    texts.count { it.text.startsWith("W18-") })
            }
            return requireNotNull(state)
        }

        private fun settled(state: HomeUiState, expected: String): Boolean =
            state.selectedId == expected && (!miuix || state.currentId == expected) && state.settledId == expected &&
                state.selectedIds == listOf(expected) && !state.navigationPending && !state.isScrollInProgress &&
                abs(state.offsetFraction) <= 0.001f &&
                state.texts.any { it.text.startsWith(fixture.contentToken(if (expected == "all") fixture.categories[0].id else expected)) } &&
                (expected != "all" || state.selectedCategoryIds == listOf(fixture.categories[0].id))

        fun awaitSettled(expected: String): HomeUiState {
            val deadline = SystemClock.uptimeMillis() + 5_000
            var last: HomeUiState? = null
            var lastFailure: Throwable? = null
            var stable = 0
            do {
                try {
                    val value = readState()
                    last = value
                    stable = if (settled(value, expected)) stable + 1 else 0
                    if (stable >= 3) {
                        awaitDraws(2)
                        val drawn = readState()
                        assertTrue("A selected button is not proof of a settled, nonempty page", settled(drawn, expected))
                        return drawn
                    }
                } catch (failure: Throwable) { lastFailure = failure; stable = 0 }
                SystemClock.sleep(16)
            } while (SystemClock.uptimeMillis() < deadline)
            throw AssertionError("Actual page did not settle at $expected: selected=${last?.selectedId}, current=${last?.currentId}, " +
                "settled=${last?.settledId}, selectedActions=${last?.selectedIds}, pending=${last?.navigationPending}, " +
                "scrolling=${last?.isScrollInProgress}, rows=${last?.fixtureRowCount}", lastFailure)
        }

        fun tap(id: String): Long {
            val box = requireNotNull(readState().navigationBounds[id]) { "No visible real navigation action for $id" }
            val down = SystemClock.uptimeMillis()
            val tapNs = System.nanoTime()
            send(MotionEvent.ACTION_DOWN, down, box.exactCenterX(), box.exactCenterY())
            send(MotionEvent.ACTION_UP, down, box.exactCenterX(), box.exactCenterY())
            return tapNs
        }

        fun swipeTo(id: String, from: String) {
            val delta = ids.indexOf(id) - ids.indexOf(from)
            assertEquals("A native swipe must reach one adjacent destination", 1, abs(delta))
            val box = readState().pagerBounds
            assertTrue("Use the actual pager viewport, not a synthetic width", box.width() > 0 && box.height() > 0)
            val start = box.left + box.width() * if (delta > 0) .82f else .18f
            val end = box.left + box.width() * if (delta > 0) .18f else .82f
            drag(start, box.top + box.height() * .58f, end, box.top + box.height() * .58f)
        }

        // Observe actual page movement in both directions before releasing on the original tab.
        fun reverseBeforeSwitch(before: HomeUiState) {
            val box = before.pagerBounds
            val y = box.top + box.height() * .58f
            val start = box.left + box.width() * .72f
            val step = box.width() * .04f
            val down = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, down, start, y)
            var x = start
            try {
                for (i in 1..8) {
                    SystemClock.sleep(16)
                    x = start - i * step
                    send(MotionEvent.ACTION_MOVE, down, x, y)
                }
                val away = readState()
                assertTrue("Pager never followed the drag", away.isScrollInProgress && away.offsetFraction > .1f)
                for (i in 7 downTo 0) {
                    SystemClock.sleep(16)
                    x = start - i * step
                    send(MotionEvent.ACTION_MOVE, down, x, y)
                }
                val back = readState()
                assertEquals(before.selectedId, back.currentId)
                assertTrue("No reversal observed", abs(back.offsetFraction) < away.offsetFraction)
            } finally { send(MotionEvent.ACTION_UP, down, x, y) }
        }

        fun scrollBookmark() {
            val box = readState().pagerBounds
            drag(box.left + box.width() * .55f, box.top + box.height() * .78f,
                box.left + box.width() * .55f, box.top + box.height() * .32f)
        }

        private fun drag(startX: Float, startY: Float, endX: Float, endY: Float) {
            val down = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, down, startX, startY)
            try {
                for (step in 1..18) {
                    SystemClock.sleep(16)
                    send(MotionEvent.ACTION_MOVE, down, startX + (endX - startX) * step / 18f,
                        startY + (endY - startY) * step / 18f)
                }
            } finally { send(MotionEvent.ACTION_UP, down, endX, endY) }
        }

        private fun send(action: Int, down: Long, x: Float, y: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue("Native input injection failed", instrumentation.uiAutomation.injectInputEvent(event, true)) }
            finally { event.recycle() }
        }

        fun firstVisibleFixturePosition(id: String): Pair<String, Int> {
            val prefix = fixture.contentToken(id)
            val first = readState().texts.filter { it.text.startsWith(prefix) }
                .sortedWith(compareBy<TextBox> { it.bounds.top }.thenBy { it.bounds.left }).first()
            return first.text to first.bounds.top
        }

        fun awaitStableBookmarkPosition(): Pair<String, Int> {
            val deadline = SystemClock.uptimeMillis() + 5_000
            var previous: Pair<String, Int>? = null
            var stable = 0
            do {
                val position = firstVisibleFixturePosition("bookmark")
                stable = if (position == previous) stable + 1 else 0
                if (stable >= 4) { awaitDraws(2); return firstVisibleFixturePosition("bookmark") }
                previous = position
                SystemClock.sleep(32)
            } while (SystemClock.uptimeMillis() < deadline)
            error("The actual bookmark grid did not stop scrolling")
        }

        fun awaitDraws(count: Int) {
            val done = CountDownLatch(1)
            scenario.onActivity { activity ->
                var remaining = count
                activity.window.decorView.postOnAnimation(object : Runnable {
                    override fun run() {
                        if (--remaining <= 0) done.countDown() else activity.window.decorView.postOnAnimation(this)
                    }
                })
            }
            assertTrue("Actual display callbacks did not arrive", done.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
        }
    }
}
