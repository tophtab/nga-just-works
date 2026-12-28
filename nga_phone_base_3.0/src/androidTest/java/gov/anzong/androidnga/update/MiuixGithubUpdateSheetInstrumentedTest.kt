package gov.anzong.androidnga.update

import android.annotation.TargetApi
import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PointF
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.ViewModelProvider
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.MiuixControls
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.min

/**
 * Device execution requires separate authorization. Local releases, no HTTP; ACTION_VIEW is
 * intercepted in interaction tests. Geometry comes from real native popup roots, not a fake
 * Compose viewport. Repeat on actual day/night, font-scale and task-size configurations.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class MiuixGithubUpdateSheetInstrumentedTest {
    @get:Rule val appearance = GithubUpdateAppearanceFixture(miuix = true)

    @Test fun soleComposeHostRestoresOwnersMenuNotesAndCancelsAfterOfficialExit() {
        val release = release()
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            var oldHost: View? = null
            var restored: GithubUpdateSheetFragment? = null
            var cancel = ""
            var update = ""
            var more = ""
            var releasePage = ""
            scenario.onActivity { activity ->
                GithubUpdateSheetFragment.newInstance(release).showNow(activity.supportFragmentManager, GithubUpdateSheetFragment.TAG)
                cancel = activity.getString(R.string.github_updater_cancel)
                update = activity.getString(R.string.github_updater_update)
                more = activity.getString(R.string.github_updater_more_actions)
                releasePage = activity.getString(R.string.github_updater_view_release)
                oldHost = assertHost(activity)
            }
            await { nodes().any { it.label() == cancel } }
            scenario.onActivity { appearance.setRendered(false) }
            scenario.recreate()
            scenario.onActivity { activity ->
                assertNull("Only the old owned decor attachment is removed", oldHost?.parent)
                assertNotSame(oldHost, assertHost(activity))
                restored = activity.supportFragmentManager.findFragmentByTag(GithubUpdateSheetFragment.TAG) as GithubUpdateSheetFragment
            }
            await { nodes().any { it.label() == cancel } }
            onMain {
                val all = nodes()
                val notes = all.first { it.config.getOrNull(SemanticsProperties.TestTag) == "github_update_notes" }
                assertNotNull("Only notes own vertical scrolling", notes.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange))
                val updateNode = all.first { it.label() == update && it.config.getOrNull(SemanticsActions.OnClick) != null }
                assertTrue("Fixed update action sits below the bounded notes viewport", updateNode.boundsInRoot.top >= notes.boundsInRoot.bottom)
                click(more)
            }
            await { nodes().any { it.label() == releasePage } }
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            assertTrue(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            await { nodes().none { it.label() == releasePage } }
            onMain { click(cancel) }
            await { restored?.isAdded == false && restored?.view == null }
        }
    }

    @Test fun releasePageThenRecreateBeforeExitDoesNotReopenReplayOrKeepTheGate() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        // Accept the real ACTION_VIEW call without launching any browser or download application.
        val monitor = instrumentation.addMonitor(IntentFilter(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addDataScheme("https")
        },
            Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true)
        try {
            ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
                var update = ""
                var more = ""
                var page = ""
                var oldHost: ComposeView? = null
                var fragment: GithubUpdateSheetFragment? = null
                var gate: GithubShownTags? = null
                var finished = 0
                scenario.onActivity { activity ->
                    val current = release()
                    val owner = ViewModelProvider(activity).get(GithubUpdateViewModel::class.java)
                    gate = GithubUpdateController::class.java.getDeclaredField("shown").apply { isAccessible = true }
                        .get(owner.controller) as GithubShownTags
                    gate!!.activate(current.version.tag)
                    fragment = GithubUpdateSheetFragment.newInstance(current).also {
                        it.setOnDismissListener { finished++ }
                        it.showNow(activity.supportFragmentManager, GithubUpdateSheetFragment.TAG)
                    }
                    oldHost = assertHost(activity) as ComposeView
                    update = activity.getString(R.string.github_updater_update)
                    more = activity.getString(R.string.github_updater_more_actions)
                    page = activity.getString(R.string.github_updater_view_release)
                }
                await { nodes().any { it.label() == update } }
                onMain {
                    click(more)
                }
                await { nodes().any { it.label() == page } }
                onMain {
                    click(page)
                    // Cancel the frame/animation immediately after the real click, not after a sleep:
                    // this guarantees save/recreate happens without an onDismissFinished callback.
                    oldHost!!.disposeComposition()
                    val saved = Bundle()
                    fragment!!.onSaveInstanceState(saved)
                    assertTrue(saved.getBoolean("github_update_pending_dismiss"))
                    assertEquals(0, finished)
                    assertTrue(gate!!.isActive("6.3.9"))
                    assertEquals(1, monitor.hits)
                }
                scenario.recreate()
                scenario.onActivity { activity ->
                    activity.supportFragmentManager.executePendingTransactions()
                    assertNull(activity.supportFragmentManager.findFragmentByTag(GithubUpdateSheetFragment.TAG))
                    assertNull(oldHost!!.parent)
                    assertFalse("Restored pending close must release the real process gate", gate!!.isActive("6.3.9"))
                    assertTrue("No new official window is created for the saved close", nodes().none { it.label() == update })
                    assertEquals("Restoration cannot replay the accepted external action", 1, monitor.hits)
                }
            }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 30)
    fun shortNotesSurfaceUsesActualPopupWindowMarginsAndHeaderGeometry() {
        withSheet("## Local fixture\n- One short release note") { fixture ->
            onMain {
                assertBottomGeometry(fixture)
                assertHeaderAndFooter(fixture)
            }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 30)
    fun realExpandedTaskKeeps640DpCapWithoutCentering() {
        withSheet("## Local fixture\n- One short release note") { fixture ->
            onMain {
                val task = RectF(fixture.activity.windowManager.currentWindowMetrics.bounds)
                val density = tagged(SURFACE).composeView.resources.displayMetrics.density
                assumeTrue("Needs a real >=840dp by >=480dp task; this test does not resize it",
                    task.width() / density >= 840f && task.height() / density >= 480f)
                val surface = assertBottomGeometry(fixture)
                assertEquals("Preserve the existing expanded-window width cap", 640f * density,
                    surface.width(), PIXEL_TOLERANCE)
                // The measured bottom gap above is also the non-centering guard.
                // Unlike an aspect-ratio heuristic it still works with enlarged text.
                assertHeaderAndFooter(fixture)
            }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 30)
    fun longNotesTouchScrollKeepsHeaderAndFooterFixedWithoutDismissing() {
        withoutExternalActions { monitor ->
            withSheet { fixture ->
                lateinit var before: PanelSnapshot
                lateinit var path: List<PointF>
                onMain {
                    assertBottomGeometry(fixture)
                    assertHeaderAndFooter(fixture)
                    before = panelSnapshot(fixture)
                    val notes = tagged(NOTES)
                    val range = requireNotNull(notes.node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange))
                    assertTrue("Long local notes must actually overflow", range.maxValue() > 0f)
                    val density = notes.composeView.resources.displayMetrics.density
                    assumeTrue("Real notes viewport must have room for a touch swipe",
                        before.notes.height() > 48f * density)
                    val start = PointF(before.notes.centerX(), before.notes.bottom - 8f * density)
                    path = listOf(start, PointF(start.x,
                        start.y - min(160f * density, before.notes.height() - 16f * density)))
                }
                touchPath(path)
                await {
                    tagged(NOTES).node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)!!.value() > before.scroll
                }
                awaitNotesScrollSettled()
                onMain {
                    val after = panelSnapshot(fixture)
                    assertRectEquals("Notes viewport does not move", before.notes, after.notes)
                    assertRectEquals("Title remains fixed while notes scroll", before.header, after.header)
                    assertRectEquals("Update action is outside the notes scroll owner", before.update, after.update)
                    assertRectEquals("Cancel action is outside the notes scroll owner", before.cancel, after.cancel)
                    assertOpenWithoutActions(fixture, monitor)
                }
                // Swipe back down in the body as well: it must scroll, not invoke header dismissal.
                val down = listOf(path.last(), path.first())
                var scrolled = 0f
                onMain { scrolled = panelSnapshot(fixture).scroll }
                touchPath(down)
                await {
                    tagged(NOTES).node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)!!.value() < scrolled
                }
                awaitNotesScrollSettled()
                onMain {
                    val after = panelSnapshot(fixture)
                    assertRectEquals("Footer remains fixed during downward body scrolling", before.update, after.update)
                    assertRectEquals("Cancel remains fixed during downward body scrolling", before.cancel, after.cancel)
                    assertOpenWithoutActions(fixture, monitor)
                }
            }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 30)
    fun morePopupActionsRemainReachableAndBackReturnsToUpdateSheet() {
        withoutExternalActions { monitor ->
            withSheet { fixture ->
                lateinit var card: RectF
                lateinit var button: PointF
                onMain {
                    card = assertBottomGeometry(fixture)
                    assertHeaderAndFooter(fixture)
                    val more = tagged(MORE).screenBounds()
                    button = PointF(more.centerX(), more.centerY())
                }
                touchPath(listOf(button))
                awaitStableNode { locatedNodes().firstOrNull {
                    it.node.label() == fixture.releasePage && it.node.config.getOrNull(SemanticsActions.OnClick) != null
                } }
                onMain {
                    val releasePage = actionNode(fixture.releasePage)
                    val skip = actionNode(fixture.skip)
                    val sheetWindow = tagged(SURFACE).window
                    if (MiuixControls.isGlassEnabled(PreferenceUtils.getDefaultPreferences())) {
                        assertSame("Glass menu is hosted by the dialog Scaffold", sheetWindow, releasePage.window)
                        assertSame(sheetWindow, tagged("miuix_glass_popup").window)
                    } else {
                        assertNotSame("Standard menu owns its native popup", sheetWindow, releasePage.window)
                    }
                    assertSame("Both more actions share one menu window", releasePage.window, skip.window)
                    val menuWindows = locatedNodes().filter {
                        it.node.label() == fixture.releasePage || it.node.label() == fixture.skip
                    }.map { it.window }.distinct()
                    assertEquals("Only one more-actions popup", 1, menuWindows.size)
                    val task = RectF(fixture.activity.windowManager.currentWindowMetrics.bounds)
                    assertInside("Release-page action is not clipped by the actual task", task, releasePage.screenBounds())
                    assertInside("Skip action is not clipped by the actual task", task, skip.screenBounds())
                    assertRectEquals("Opening more does not reposition the card", card, tagged(SURFACE).screenBounds())
                    assertOpenWithoutActions(fixture, monitor)
                }
                val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
                assertTrue(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
                await { nodes().none { it.label() == fixture.releasePage || it.label() == fixture.skip } }
                awaitStableNode { locatedNodes().firstOrNull { it.node.config.getOrNull(SemanticsProperties.TestTag) == SURFACE } }
                onMain {
                    assertRectEquals("First Back closes only more, retaining the update sheet", card, tagged(SURFACE).screenBounds())
                    assertHeaderAndFooter(fixture)
                    assertOpenWithoutActions(fixture, monitor)
                }
            }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 30)
    fun headerDownwardGestureDismissesOnceWithoutOpeningOrSkipping() {
        withoutExternalActions { monitor ->
            withSheet { fixture ->
                lateinit var path: List<PointF>
                onMain {
                    assertBottomGeometry(fixture)
                    assertHeaderAndFooter(fixture)
                    // Cross 80dp after the real device's touch slop, allowing 8dp rounding slack.
                    path = headerPath(fixture, listOf(closingDragDp(fixture)))
                }
                touchPath(path)
                await { !fixture.fragment.isAdded && fixture.fragment.view == null }
                onMain {
                    assertEquals("The existing dismissal owner cleans up exactly once", 1, fixture.finished)
                    assertTrue("The official popup has left its native root",
                        locatedNodes().none { it.node.config.getOrNull(SemanticsProperties.TestTag) == SURFACE })
                    assertNoActions(fixture, monitor)
                }
            }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 30)
    fun headerBelowThresholdReversalAndCancelKeepTheSheetOpen() {
        withoutExternalActions { monitor ->
            withSheet { fixture ->
                var closingDistance = 0f
                onMain { closingDistance = closingDragDp(fixture) }
                for ((offsets, cancelled) in listOf(
                    listOf(64f) to false,
                    // 112dp total downward travel, but only 64dp net: reversal must subtract.
                    listOf(64f, 16f, 64f) to false,
                    listOf(closingDistance) to true,
                )) {
                    lateinit var path: List<PointF>
                    onMain { path = headerPath(fixture, offsets) }
                    touchPath(path, cancelled)
                    InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                    onMain { assertOpenWithoutActions(fixture, monitor) }
                }
            }
        }
    }

    private data class SheetFixture(
        val activity: ReaderFixtureActivity,
        val fragment: GithubUpdateSheetFragment,
        val title: String,
        val update: String,
        val cancel: String,
        val releasePage: String,
        val skip: String,
        val skippedBefore: String?,
        var finished: Int = 0,
    )

    private fun withSheet(notes: String = longNotes(), block: (SheetFixture) -> Unit) {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            lateinit var fixture: SheetFixture
            scenario.onActivity { activity ->
                val fragment = GithubUpdateSheetFragment.newInstance(release(notes))
                fixture = SheetFixture(activity, fragment,
                    activity.getString(R.string.github_updater_title, "6.3.9"),
                    activity.getString(R.string.github_updater_update),
                    activity.getString(R.string.github_updater_cancel),
                    activity.getString(R.string.github_updater_view_release),
                    activity.getString(R.string.github_updater_skip),
                    activity.getSharedPreferences("github_updater", Context.MODE_PRIVATE)
                        .getString("last_skipped_stable_tag", null))
                fragment.setOnDismissListener { fixture.finished++ }
                fragment.showNow(activity.supportFragmentManager, GithubUpdateSheetFragment.TAG)
                assertHost(activity)
            }
            awaitStableNode { locatedNodes().firstOrNull { it.node.config.getOrNull(SemanticsProperties.TestTag) == SURFACE } }
            block(fixture)
        }
    }

    private fun withoutExternalActions(block: (Instrumentation.ActivityMonitor) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = instrumentation.addMonitor(IntentFilter(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addDataScheme("https")
        }, Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true)
        try {
            block(monitor)
            assertEquals("Gestures/menu dismissal must not launch any external URL", 0, monitor.hits)
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    private fun assertNoActions(fixture: SheetFixture, monitor: Instrumentation.ActivityMonitor) {
        assertEquals("No APK or release-page action was issued", 0, monitor.hits)
        assertEquals("No skip action was persisted", fixture.skippedBefore,
            fixture.activity.getSharedPreferences("github_updater", Context.MODE_PRIVATE)
                .getString("last_skipped_stable_tag", null))
    }

    private fun assertOpenWithoutActions(fixture: SheetFixture, monitor: Instrumentation.ActivityMonitor) {
        assertTrue("The fragment remains open", fixture.fragment.isAdded)
        assertNotNull(fixture.fragment.view)
        val saved = Bundle()
        fixture.fragment.onSaveInstanceState(saved)
        assertFalse("Gesture must not enter the persisted close state", saved.getBoolean("github_update_pending_dismiss"))
        assertEquals(0, fixture.finished)
        tagged(SURFACE)
        assertNoActions(fixture, monitor)
    }

    @TargetApi(30)
    private fun assertBottomGeometry(fixture: SheetFixture): RectF {
        val surface = tagged(SURFACE)
        assertNotSame("Geometry must belong to the official popup ViewRoot, not the Activity host",
            fixture.activity.window.decorView, surface.window)
        val task = RectF(fixture.activity.windowManager.currentWindowMetrics.bounds)
        assertRectEquals("Native popup and current task must share the same screen coordinate frame",
            task, viewScreenBounds(surface.window))
        val insets = requireNotNull(surface.window.rootWindowInsets) { "Native popup insets are required" }
        assertFalse("Fixture does not request an IME", insets.isVisible(WindowInsets.Type.ime()))
        // Compose inset padding consumes overlapping navigation/caption insets once per edge.
        val safe = insets.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.captionBar())
        val top = insets.getInsets(WindowInsets.Type.statusBars() or WindowInsets.Type.captionBar() or WindowInsets.Type.displayCutout()).top
        val density = surface.composeView.resources.displayMetrics.density
        val bounds = surface.screenBounds()
        val glass = MiuixControls.isGlassEnabled(PreferenceUtils.getDefaultPreferences())
        val outside = if (glass) 0f else 12f * density
        val leftInset = if (glass) 0 else safe.left
        val rightInset = if (glass) 0 else safe.right
        val available = task.width() - leftInset - rightInset - 2 * outside
        assertTrue("A real positive-width task is required", available > 0f)
        val width = min(640f * density, available)
        assertEquals("Only the standard dialog leaves outside gutters",
            width, bounds.width(), PIXEL_TOLERANCE)
        val left = task.left + leftInset + (task.width() - leftInset - rightInset - width) / 2f
        assertEquals("Painted left edge is inset from the actual native window", left, bounds.left, PIXEL_TOLERANCE)
        assertEquals("Painted right edge is inset from the actual native window", left + width, bounds.right, PIXEL_TOLERANCE)
        assertEquals("Glass attaches to the window; the standard dialog leaves a bottom gap",
            if (glass) 0f else safe.bottom + outside, task.bottom - bounds.bottom, PIXEL_TOLERANCE)
        assertTrue("The surface never overlaps the actual top safe area", bounds.top >= task.top + top - PIXEL_TOLERANCE)
        if (glass) {
            for (label in listOf(fixture.update, fixture.cancel)) {
                val action = actionNode(label, surface.window).screenBounds()
                assertTrue("Bottom actions stay above gesture navigation",
                    action.bottom <= task.bottom - safe.bottom + PIXEL_TOLERANCE)
            }
        }
        return bounds
    }

    private fun assertHeaderAndFooter(fixture: SheetFixture) {
        val surface = tagged(SURFACE)
        val header = tagged(HEADER)
        val more = tagged(MORE)
        val notes = tagged(NOTES)
        val titles = locatedNodes().filter { it.window === surface.window && it.node.label() == fixture.title }
        assertEquals("Only one title; no duplicate official/custom header", 1, titles.size)
        val title = titles.single()
        val density = surface.composeView.resources.displayMetrics.density
        for (part in listOf(header, more, notes, title)) {
            assertSame("Header and notes belong to the sole sheet popup", surface.window, part.window)
            assertInside("Raw content bounds stay inside the painted surface", surface.screenBounds(), part.screenBounds())
        }
        assertInside("More is measured inside the bounded title row", header.screenBounds(), more.screenBounds())
        assertInside("Title is measured inside the bounded title row", header.screenBounds(), title.screenBounds())
        assertEquals("The title is centered in the entire header despite the trailing overflow action",
            header.screenBounds().centerX(), title.screenBounds().centerX(), PIXEL_TOLERANCE)
        assertTrue("More retains a 48dp horizontal touch target", more.screenBounds().width() >= 48f * density - PIXEL_TOLERANCE)
        assertTrue("More retains a 48dp vertical touch target", more.screenBounds().height() >= 48f * density - PIXEL_TOLERANCE)
        val text = title.screenBounds()
        val icon = more.screenBounds()
        assertTrue("Wrapping title cannot overlap the more button in either layout direction",
            text.right <= icon.left + PIXEL_TOLERANCE || icon.right <= text.left + PIXEL_TOLERANCE)
        val layouts = mutableListOf<TextLayoutResult>()
        val getLayout = requireNotNull(title.node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action)
        assertTrue(getLayout.invoke(layouts))
        assertTrue("Actual title text layout is available", layouts.isNotEmpty())
        layouts.forEach { assertFalse("Actual configured font scale must not truncate the title", it.hasVisualOverflow) }
        assertNull("Header never owns the notes scroll", header.node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange))
        for (label in listOf(fixture.update, fixture.cancel)) {
            val action = actionNode(label, surface.window)
            assertInside("Fixed footer remains in the actual painted surface", surface.screenBounds(), action.screenBounds())
            assertTrue("Footer is below, not inside, the notes viewport",
                action.screenBounds().top >= notes.screenBounds().bottom - PIXEL_TOLERANCE)
            assertNull("Footer does not own notes scrolling", action.node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange))
        }
    }

    private data class PanelSnapshot(val header: RectF, val notes: RectF, val update: RectF, val cancel: RectF, val scroll: Float)

    private fun panelSnapshot(fixture: SheetFixture) = PanelSnapshot(
        tagged(HEADER).screenBounds(), tagged(NOTES).screenBounds(),
        actionNode(fixture.update, tagged(SURFACE).window).screenBounds(),
        actionNode(fixture.cancel, tagged(SURFACE).window).screenBounds(),
        requireNotNull(tagged(NOTES).node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)).value(),
    )

    private fun closingDragDp(fixture: SheetFixture): Float {
        val density = tagged(HEADER).composeView.resources.displayMetrics.density
        return 80f + ViewConfiguration.get(fixture.activity).scaledTouchSlop / density + 8f
    }

    private fun headerPath(fixture: SheetFixture, offsetsDp: List<Float>): List<PointF> {
        val title = locatedNodes().single { it.window === tagged(SURFACE).window && it.node.label() == fixture.title }
        val bounds = title.screenBounds()
        val start = PointF(bounds.centerX(), bounds.centerY())
        val density = title.composeView.resources.displayMetrics.density
        return (listOf(start) + offsetsDp.map { PointF(start.x, start.y + it * density) }).also { path ->
            path.forEach { assertTrue("Header drag remains in the actual popup surface, away from system gestures",
                tagged(SURFACE).screenBounds().contains(it.x, it.y)) }
        }
    }

    /** Inject screen-space touchscreen events; no semantics ScrollBy or dismiss callback shortcut. */
    private fun touchPath(points: List<PointF>, cancelled: Boolean = false) {
        require(points.isNotEmpty())
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()
        fun send(action: Int, point: PointF) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                assertTrue("Native input injection must be accepted", automation.injectInputEvent(event, true))
            } finally { event.recycle() }
        }
        var ended = false
        try {
            send(MotionEvent.ACTION_DOWN, points.first())
            points.zipWithNext().forEach { (from, to) ->
                for (step in 1..12) {
                    SystemClock.sleep(16)
                    val fraction = step / 12f
                    send(MotionEvent.ACTION_MOVE, PointF(from.x + (to.x - from.x) * fraction,
                        from.y + (to.y - from.y) * fraction))
                }
            }
            // Hold at the endpoint so body-scroll assertions do not race a newly released fling.
            repeat(3) {
                SystemClock.sleep(32)
                send(MotionEvent.ACTION_MOVE, points.last())
            }
            send(if (cancelled) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, points.last())
            ended = true
        } finally {
            if (!ended) send(MotionEvent.ACTION_CANCEL, points.last())
        }
    }

    private data class LocatedNode(val window: View, val composeView: View, val node: SemanticsNode) {
        fun screenBounds(): RectF {
            // size + positionInRoot are intentionally raw, not clipped boundsInRoot.
            val origin = IntArray(2)
            composeView.getLocationOnScreen(origin)
            val position = node.positionInRoot
            return RectF(origin[0] + position.x, origin[1] + position.y,
                origin[0] + position.x + node.size.width, origin[1] + position.y + node.size.height)
        }
    }

    private fun locatedNodes(): List<LocatedNode> = WindowInspector.getGlobalWindowViews().flatMap { window ->
        fun views(view: View): List<View> = listOf(view) + if (view is ViewGroup)
            (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()
        fun semantics(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::semantics)
        views(window).flatMap { view ->
            if (view is ViewRootForTest) semantics(view.semanticsOwner.rootSemanticsNode).map { LocatedNode(window, view, it) }
            else emptyList()
        }
    }

    private fun tagged(tag: String): LocatedNode = locatedNodes().filter {
        it.node.config.getOrNull(SemanticsProperties.TestTag) == tag
    }.also { assertEquals("Exactly one real popup node for $tag", 1, it.size) }.single()

    private fun actionNode(label: String, window: View? = null): LocatedNode = locatedNodes().filter {
        (window == null || it.window === window) && it.node.label() == label && it.node.config.getOrNull(SemanticsActions.OnClick) != null
    }.also { assertEquals("Exactly one reachable action for $label", 1, it.size) }.single()

    private fun viewScreenBounds(view: View): RectF {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return RectF(location[0].toFloat(), location[1].toFloat(),
            (location[0] + view.width).toFloat(), (location[1] + view.height).toFloat())
    }

    private fun assertInside(message: String, outer: RectF, inner: RectF) {
        assertTrue("$message: outer=$outer, raw=$inner", inner.width() > 0f && inner.height() > 0f &&
            inner.left >= outer.left - PIXEL_TOLERANCE && inner.top >= outer.top - PIXEL_TOLERANCE &&
            inner.right <= outer.right + PIXEL_TOLERANCE && inner.bottom <= outer.bottom + PIXEL_TOLERANCE)
    }

    private fun assertRectEquals(message: String, expected: RectF, actual: RectF) {
        assertEquals("$message (left)", expected.left, actual.left, PIXEL_TOLERANCE)
        assertEquals("$message (top)", expected.top, actual.top, PIXEL_TOLERANCE)
        assertEquals("$message (right)", expected.right, actual.right, PIXEL_TOLERANCE)
        assertEquals("$message (bottom)", expected.bottom, actual.bottom, PIXEL_TOLERANCE)
    }

    private fun awaitNotesScrollSettled() {
        var previous = Float.NaN
        var stableSamples = 0
        await {
            val current = requireNotNull(tagged(NOTES).node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)).value()
            stableSamples = if (abs(current - previous) <= 1f) stableSamples + 1 else 0
            previous = current
            stableSamples >= 5
        }
    }

    private fun awaitStableNode(find: () -> LocatedNode?) {
        var previous: RectF? = null
        var stableSamples = 0
        await {
            val current = find()?.screenBounds()
            val old = previous
            stableSamples = if (current != null && old != null &&
                abs(current.left - old.left) <= 1f && abs(current.top - old.top) <= 1f &&
                abs(current.right - old.right) <= 1f && abs(current.bottom - old.bottom) <= 1f)
                stableSamples + 1 else 0
            previous = current
            stableSamples >= 5
        }
    }

    private companion object {
        const val SURFACE = "github_update_floating_surface"
        const val HEADER = "github_update_header"
        const val MORE = "github_update_more"
        const val NOTES = "github_update_notes"
        const val PIXEL_TOLERANCE = 2f
    }

    private fun assertHost(activity: ReaderFixtureActivity): View {
        val fragment = activity.supportFragmentManager.findFragmentByTag(GithubUpdateSheetFragment.TAG) as GithubUpdateSheetFragment
        assertFalse("No Material DialogFragment window around the official sheet", fragment.showsDialog)
        assertNull(fragment.dialog)
        assertEquals("6.3.9", fragment.visibleTag())
        val host = fragment.requireView()
        assertTrue(host is ComposeView)
        assertSame(activity.window.decorView, host.parent)
        assertSame(fragment.viewLifecycleOwner, host.findViewTreeLifecycleOwner())
        assertNotNull(host.findViewTreeViewModelStoreOwner())
        assertNotNull(host.findViewTreeSavedStateRegistryOwner())
        return host
    }

    private fun click(label: String) {
        val target = nodes().first { it.label() == label && it.config.getOrNull(SemanticsActions.OnClick) != null }
        assertTrue(requireNotNull(target.config.getOrNull(SemanticsActions.OnClick)?.action).invoke())
    }

    private fun SemanticsNode.label(): String? = config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
        ?: config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("")

    private fun nodes(): List<SemanticsNode> = WindowInspector.getGlobalWindowViews().flatMap { root ->
        fun views(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()
        fun semantics(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::semantics)
        views(root).filterIsInstance<ViewRootForTest>().flatMap { semantics(it.semanticsOwner.rootSemanticsNode) }
    }

    private fun await(predicate: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        var ready = false
        do {
            onMain { ready = predicate() }
            if (!ready) SystemClock.sleep(30)
        } while (!ready && SystemClock.uptimeMillis() < deadline)
        assertTrue("Official popup must finish its lifecycle/animation", ready)
    }

    private fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private fun longNotes() = "## Local fixture\n" + (1..80).joinToString("\n") { "- Local release note $it" }

    private fun release(notes: String = longNotes()): GithubRelease = requireNotNull(GithubReleaseParser.parse(com.alibaba.fastjson2.JSON.toJSONString(mapOf(
        "tag_name" to "6.3.9", "draft" to false, "prerelease" to false,
        "html_url" to "https://github.com/tophtab/nga-just-works/releases/tag/6.3.9",
        "published_at" to "2026-12-01T05:32:57Z",
        "body" to notes,
        "assets" to listOf(mapOf("name" to "NGA-Just-Works-6.3.9.apk", "state" to "uploaded",
            "browser_download_url" to "https://github.com/tophtab/nga-just-works/releases/download/6.3.9/NGA-Just-Works-6.3.9.apk")),
    ))))
}
