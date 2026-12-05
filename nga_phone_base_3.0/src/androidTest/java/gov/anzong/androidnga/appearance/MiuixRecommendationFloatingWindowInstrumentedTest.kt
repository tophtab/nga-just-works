package gov.anzong.androidnga.appearance

import android.accessibilityservice.AccessibilityService
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import sp.phone.theme.ThemeManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.BooleanSupplier
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Real-window regression; run only after explicit device authorization.
 * PixelCopy measures the painted OUTER surface, not a button/Column padding bound.
 * No HTTP, external activities, stored appearance switch, launcher alias or exit is requested.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class MiuixRecommendationFloatingWindowInstrumentedTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val title get() = instrumentation.targetContext.getString(R.string.miuix_recommendation_title)
    private val optOut get() = instrumentation.targetContext.getString(R.string.miuix_recommendation_dont_remind)
    private val confirm get() = instrumentation.targetContext.getString(R.string.miuix_recommendation_confirm)

    // Only this eligibility key is temporarily cleared and restored. Rendered style is
    // changed in this disposable process, as in the existing update-sheet fixture.
    @get:Rule val eligibility: ExternalResource = object : ExternalResource() {
        private lateinit var preferences: SharedPreferences
        private var hadOptOut = false
        private var oldOptOut = false
        private var oldRendered = false
        private var oldExit = false
        private var oldStoredStyle: String? = null
        private val renderedStyle = ThemeManager::class.java.getDeclaredField("mMiuixStyle").apply { isAccessible = true }

        override fun before() = onMain {
            preferences = PreferenceUtils.getDefaultPreferences()
            hadOptOut = preferences.contains(MiuixRecommendationPolicy.KEY_DONT_REMIND)
            oldOptOut = preferences.getBoolean(MiuixRecommendationPolicy.KEY_DONT_REMIND, false)
            oldStoredStyle = preferences.getString(PreferenceKey.KEY_UI_STYLE, null)
            oldRendered = ThemeManager.getInstance().isMiuixStyle
            oldExit = NgaUiStyle.appearanceExitInProgress
            assertTrue(preferences.edit().putBoolean(MiuixRecommendationPolicy.KEY_DONT_REMIND, false).commit())
            renderedStyle.setBoolean(ThemeManager.getInstance(), false)
            NgaUiStyle.appearanceExitInProgress = false
            assertFalse(NgaUiStyle.isMiuix())
        }

        override fun after() = onMain {
            try {
                assertEquals("No real stored style switch or launcher transition is requested", oldStoredStyle,
                    preferences.getString(PreferenceKey.KEY_UI_STYLE, null))
                assertFalse("Back/outside and fake action callbacks must not persist opt-out",
                    preferences.getBoolean(MiuixRecommendationPolicy.KEY_DONT_REMIND, false))
            } finally {
                val edit = preferences.edit()
                if (hadOptOut) edit.putBoolean(MiuixRecommendationPolicy.KEY_DONT_REMIND, oldOptOut)
                else edit.remove(MiuixRecommendationPolicy.KEY_DONT_REMIND)
                assertTrue(edit.commit())
                renderedStyle.setBoolean(ThemeManager.getInstance(), oldRendered)
                NgaUiStyle.appearanceExitInProgress = oldExit
            }
        }
    }

    @Test fun outerSurfaceHasAnInsetIndependentGapAndRoundedBottomCornersWithOneFragmentWindow() {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            var fragment: MiuixRecommendationDialog? = null
            var host: View? = null
            var baseline: Set<View> = emptySet()
            scenario.onActivity { activity ->
                baseline = attachedRoots().toSet()
                fragment = MiuixRecommendationDialog().also {
                    it.showNow(activity.supportFragmentManager, MiuixRecommendationDialog.TAG)
                }
                host = assertFragmentHost(activity, fragment!!)
            }
            awaitSettledPopup()
            onMain {
                assertEquals("The official component owns the sole extra window/scrim", 1,
                    attachedRoots().count { it !in baseline })
                assertNotSame(host!!.rootView, popupTree().root)
            }
            val measurement = captureSurface()
            try {
                // rc01 DialogDefaults.outsideMargin.height == 12dp. The safe boundary is
                // ABOVE nav/caption/IME, so content padding or filled system bars cannot pass.
                assertEquals("The gap must be outside the painted surface, after system insets: $measurement",
                    12f * measurement.density, measurement.safeGapPx.toFloat(), 2f * measurement.density)
                assertTrue("The surface has a real horizontal outer margin: $measurement",
                    measurement.bodyLeftPx >= 10f * measurement.density)
                assertTrue("Detached type must round the BOTTOM corners, not only the top: $measurement",
                    measurement.bottomLeftPx > measurement.bodyLeftPx + 8f * measurement.density)
            } finally {
                measurement.bitmap.recycle()
            }
            assertTrue(instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
            await { fragment?.isAdded == false && host?.parent == null && allNodes().none { it.label() == title } }
            onMain { assertEquals(baseline, attachedRoots().toSet()) }
        }
    }

    @Test fun outsideDismissDoesNotWriteAnySettingAndRemovesOnlyTheOwnedHost() {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            var fragment: MiuixRecommendationDialog? = null
            var host: View? = null
            scenario.onActivity { activity ->
                fragment = MiuixRecommendationDialog().also {
                    it.showNow(activity.supportFragmentManager, MiuixRecommendationDialog.TAG)
                }
                host = assertFragmentHost(activity, fragment!!)
            }
            awaitSettledPopup()
            onMain {
                // The official layout exposes its outside-scrim dismiss semantic. This
                // exercises its real callback without depending on OEM touch coordinates.
                val outside = popupTree().nodes.first {
                    it.config.getOrNull(SemanticsActions.OnClick)?.label == "Dismiss"
                }
                assertTrue(outside.config[SemanticsActions.OnClick].action!!.invoke())
            }
            await { fragment?.isAdded == false && host?.parent == null && allNodes().none { it.label() == title } }
        }
    }

    @Test fun failedActionsStayOpenAndAcceptedConfirmWaitsForExitWithoutReplayingAfterStateReuse() {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            val actions = ActionHarness()
            scenario.onActivity(actions::attach)
            awaitSettledPopup()
            onMain {
                click(optOut)
                click(confirm)
                assertEquals(1, actions.optOutWrites)
                assertEquals(1, actions.confirmWrites)
                assertTrue(actions.state.show)
                assertEquals(0, actions.finished)
                actions.acceptConfirm = true
                click(confirm)
                assertFalse(actions.state.show)
                assertEquals(2, actions.confirmWrites)
                assertEquals("The action must not skip the official hide animation", 0, actions.finished)
                actions.state.performAction { fail("A closing state cannot replay a write"); true }
            }
            await { actions.finished == 1 && actions.host?.parent == null && allNodes().none { it.label() == title } }
            scenario.onActivity { activity ->
                val closingView = actions.create(activity)
                assertFalse(actions.state.show)
                (activity.window.decorView as ViewGroup).addView(closingView)
                assertTrue("Reusing a closing state must not create another official window",
                    allNodes().none { it.label() == title })
                (activity.window.decorView as ViewGroup).removeView(closingView)
                actions.state.finishDismiss { fail("The lifecycle cleanup must remain one-shot") }
                assertEquals(1, actions.finished)
                assertEquals(1, actions.optOutWrites)
                assertEquals(2, actions.confirmWrites)
            }
        }
    }

    @Test fun acceptedOptOutDoesNotRunConfirmAndUsesTheSameOneShotExitCallback() {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            val actions = ActionHarness().apply { acceptOptOut = true }
            scenario.onActivity(actions::attach)
            awaitSettledPopup()
            onMain {
                click(optOut)
                assertFalse(actions.state.show)
                assertEquals(1, actions.optOutWrites)
                assertEquals(0, actions.confirmWrites)
                assertEquals(0, actions.finished)
            }
            await { actions.finished == 1 && actions.host?.parent == null && allNodes().none { it.label() == title } }
            onMain {
                actions.state.performAction { fail("Confirm cannot run after accepted opt-out"); true }
                actions.state.finishDismiss { fail("The same state cannot detach twice") }
            }
        }
    }

    @Test fun outsideTapClosesTheOfficialDialogAndFinishesOnceWithoutWritingEitherAction() {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            val actions = ActionHarness()
            scenario.onActivity(actions::attach)
            awaitSettledPopup()
            var point = FloatArray(2)
            onMain {
                val tree = popupTree()
                val bounds = tree.nodes.single { it.label() == title }.boundsInRoot
                val composePosition = IntArray(2).also(tree.composeView::getLocationOnScreen)
                val rootPosition = IntArray(2).also(tree.root::getLocationOnScreen)
                val density = tree.root.resources.displayMetrics.density
                val topInset = ViewCompat.getRootWindowInsets(tree.root)?.getInsets(
                    WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.captionBar() or
                        WindowInsetsCompat.Type.displayCutout(),
                )?.top ?: 0
                val safeTop = rootPosition[1] + topInset
                // The source contract keeps 24dp insideMargin; tap above the OUTER surface.
                val surfaceTop = composePosition[1] + bounds.top - 24f * density
                assertTrue("The outside tap must be below system bars and above the dialog surface",
                    surfaceTop > safeTop + 16f * density)
                point = floatArrayOf(composePosition[0] + bounds.center.x, (safeTop + surfaceTop) / 2f)
            }
            val downTime = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, point[0], point[1], 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) }
                finally { event.recycle() }
            }
            await { actions.finished == 1 && actions.host?.parent == null && allNodes().none { it.label() == title } }
            onMain {
                assertFalse(actions.state.show)
                assertEquals(0, actions.optOutWrites)
                assertEquals(0, actions.confirmWrites)
                assertEquals(1, actions.finished)
                actions.state.finishDismiss { fail("Outside-tap cleanup must remain one-shot") }
                actions.state.performAction {
                    fail("A dismissed dialog must reject late actions")
                    false
                }
            }
        }
    }

    @Test fun downwardSwipeKeepsTheOfficialDialogOpenUntilBackWithoutWritingEitherAction() {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            val actions = ActionHarness()
            scenario.onActivity(actions::attach)
            awaitSettledPopup()
            var points = floatArrayOf()
            onMain {
                val tree = popupTree()
                val bounds = tree.nodes.first { it.label() == title }.boundsInRoot
                val composePosition = IntArray(2).also(tree.composeView::getLocationOnScreen)
                val rootPosition = IntArray(2).also(tree.root::getLocationOnScreen)
                val density = tree.root.resources.displayMetrics.density
                points = floatArrayOf(
                    composePosition[0] + bounds.center.x,
                    composePosition[1] + bounds.center.y,
                    rootPosition[1] + tree.root.height - 4f * density,
                )
                assertTrue("The swipe must cross the former sheet's dismissal distance",
                    points[2] > points[1] + 48f * density)
            }
            val downTime = SystemClock.uptimeMillis()
            fun inject(action: Int, y: Float) {
                val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, points[0], y, 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) }
                finally { event.recycle() }
            }
            inject(MotionEvent.ACTION_DOWN, points[1])
            for (step in 1..12) {
                SystemClock.sleep(10)
                inject(MotionEvent.ACTION_MOVE, points[1] + (points[2] - points[1]) * step / 12f)
            }
            inject(MotionEvent.ACTION_UP, points[2])
            // The user chose official WindowDialog back/outside behavior, with no custom
            // drag adapter. Keep the actual swipe regression; it must now leave it open.
            val observationEnd = SystemClock.uptimeMillis() + 700
            do {
                onMain {
                    assertTrue("A downward swipe must not dismiss the official dialog", actions.state.show)
                    assertNotNull(actions.host?.parent)
                    assertEquals(1, allNodes().count { it.label() == title })
                    assertEquals(0, actions.optOutWrites)
                    assertEquals(0, actions.confirmWrites)
                    assertEquals(0, actions.finished)
                }
                SystemClock.sleep(30)
            } while (SystemClock.uptimeMillis() < observationEnd)
            assertTrue(instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
            await { actions.finished == 1 && actions.host?.parent == null && allNodes().none { it.label() == title } }
            onMain {
                assertFalse(actions.state.show)
                assertEquals(0, actions.optOutWrites)
                assertEquals(0, actions.confirmWrites)
                assertEquals(1, actions.finished)
                actions.state.finishDismiss { fail("Back cleanup must remain one-shot after the swipe") }
            }
        }
    }

    private class ActionHarness {
        val state = MiuixRecommendationSheetState()
        var acceptOptOut = false
        var acceptConfirm = false
        var optOutWrites = 0
        var confirmWrites = 0
        var finished = 0
        var host: ComposeView? = null

        fun create(activity: ReaderFixtureActivity): ComposeView = MiuixRecommendationUi.createView(
            activity, state,
            BooleanSupplier { optOutWrites++; acceptOptOut },
            BooleanSupplier { confirmWrites++; acceptConfirm },
            Runnable {
                finished++
                host?.let { view -> (view.parent as? ViewGroup)?.removeView(view) }
            },
        )

        fun attach(activity: ReaderFixtureActivity) {
            activity.initializeViewTreeOwners()
            host = create(activity)
            (activity.window.decorView as ViewGroup).addView(host,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    private fun assertFragmentHost(activity: ReaderFixtureActivity, fragment: MiuixRecommendationDialog): View {
        assertFalse("No Android/Material dialog around the official window", fragment.showsDialog)
        assertNull(fragment.dialog)
        val host = fragment.requireView()
        assertTrue(host is ComposeView)
        assertSame(activity.window.decorView, host.parent)
        assertSame(fragment.viewLifecycleOwner, host.findViewTreeLifecycleOwner())
        assertNotNull(host.findViewTreeViewModelStoreOwner())
        assertNotNull(host.findViewTreeSavedStateRegistryOwner())
        return host
    }

    private data class PopupTree(val root: View, val composeView: View, val nodes: List<SemanticsNode>)
    private data class CopyTarget(val window: Window, val width: Int, val height: Int, val density: Float,
        val sampleY: Int, val safeBottom: Int)
    private data class SurfaceMeasurement(val bitmap: Bitmap, val density: Float, val surfaceBottomPx: Int,
        val safeGapPx: Int, val bodyLeftPx: Int, val bottomLeftPx: Int) {
        override fun toString() = "surfaceBottom=$surfaceBottomPx safeGap=$safeGapPx " +
            "bodyLeft=$bodyLeftPx bottomLeft=$bottomLeftPx density=$density"
    }

    private fun captureSurface(): SurfaceMeasurement {
        lateinit var target: CopyTarget
        onMain {
            val tree = popupTree()
            val root = tree.root
            val provider = descendants(root).filterIsInstance<DialogWindowProvider>().single()
            val rootPosition = IntArray(2).also(root::getLocationInWindow)
            val composePosition = IntArray(2).also(tree.composeView::getLocationInWindow)
            val actionBottom = tree.nodes.first { it.label() == confirm && it.config.getOrNull(SemanticsActions.OnClick) != null }
                .boundsInRoot.bottom
            val density = root.resources.displayMetrics.density
            val sampleY = (actionBottom + composePosition[1] - rootPosition[1] + 6f * density).roundToInt()
            val insets = requireNotNull(ViewCompat.getRootWindowInsets(root)) { "Actual dialog window insets must be available" }
            val safeBottom = max(insets.getInsets(WindowInsetsCompat.Type.ime()).bottom,
                insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom +
                    insets.getInsets(WindowInsetsCompat.Type.captionBar()).bottom)
            target = CopyTarget(provider.window, root.width, root.height, density, sampleY, safeBottom)
        }
        assertTrue(target.sampleY in 0 until target.height)
        val bitmap = Bitmap.createBitmap(target.width, target.height, Bitmap.Config.ARGB_8888)
        val latch = CountDownLatch(1)
        val result = AtomicInteger(-1)
        PixelCopy.request(target.window, bitmap, { code -> result.set(code); latch.countDown() }, Handler(Looper.getMainLooper()))
        assertTrue("PixelCopy must return a real rendered frame", latch.await(5, TimeUnit.SECONDS))
        assertEquals(PixelCopy.SUCCESS, result.get())
        val center = target.width / 2
        // Six dp below the action is still in the official 24dp inner padding; follow
        // the contiguous surface colour from there to its real outer boundary.
        val surfaceColor = bitmap.getPixel(center, target.sampleY)
        var bottom = target.sampleY
        while (bottom + 1 < target.height && sameColor(bitmap.getPixel(center, bottom + 1), surfaceColor)) bottom++
        val bodyY = max(0, bottom - (64f * target.density).roundToInt())
        val cornerY = max(0, bottom - max(1, (2f * target.density).roundToInt()))
        fun leftAt(y: Int) = (0 until center).firstOrNull { sameColor(bitmap.getPixel(it, y), surfaceColor) }
            ?: throw AssertionError("No painted surface on row $y")
        return SurfaceMeasurement(bitmap, target.density, bottom,
            target.height - target.safeBottom - bottom - 1, leftAt(bodyY), leftAt(cornerY))
    }

    private fun sameColor(a: Int, b: Int) = abs(Color.red(a) - Color.red(b)) <= 3 &&
        abs(Color.green(a) - Color.green(b)) <= 3 && abs(Color.blue(a) - Color.blue(b)) <= 3 &&
        abs(Color.alpha(a) - Color.alpha(b)) <= 3

    private fun popupTree(): PopupTree {
        val trees = attachedRoots().flatMap { root ->
            descendants(root).filter { it is ViewRootForTest }.mapNotNull { view ->
                val nodes = flatten((view as ViewRootForTest).semanticsOwner.rootSemanticsNode)
                if (nodes.any { it.label() == title }) PopupTree(root, view, nodes) else null
            }
        }
        assertEquals("Only one official popup semantics tree must contain the recommendation", 1, trees.size)
        return trees.single()
    }

    private fun attachedRoots() = WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow }
    private fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
    private fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
    private fun allNodes() = attachedRoots().flatMap { root -> descendants(root).filterIsInstance<ViewRootForTest>()
        .flatMap { flatten(it.semanticsOwner.rootSemanticsNode) } }
    private fun SemanticsNode.label() = config.getOrNull(SemanticsProperties.Text)?.joinToString("\n") { it.text }.orEmpty()
    private fun click(label: String) {
        val node = allNodes().first { it.label() == label && it.config.getOrNull(SemanticsActions.OnClick) != null }
        assertTrue(node.config[SemanticsActions.OnClick].action!!.invoke())
    }

    private fun awaitSettledPopup() {
        var previousBottom = Float.NaN
        var stableFrames = 0
        await {
            if (allNodes().none { it.label() == title }) false else {
                val bottom = popupTree().nodes.first { it.label() == confirm }.boundsInRoot.bottom
                stableFrames = if (abs(previousBottom - bottom) < 0.01f) stableFrames + 1 else 0
                previousBottom = bottom
                stableFrames >= 4
            }
        }
    }

    private fun await(predicate: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 5000
        while (SystemClock.uptimeMillis() < deadline) {
            var done = false
            onMain { done = predicate() }
            if (done) return
            SystemClock.sleep(30)
        }
        throw AssertionError("Recommendation window/lifecycle did not reach the expected state")
    }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)
}
