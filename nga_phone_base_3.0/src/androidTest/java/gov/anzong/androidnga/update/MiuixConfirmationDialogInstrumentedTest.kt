package gov.anzong.androidnga.update

import android.content.DialogInterface
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentDialog
import androidx.appcompat.app.AlertDialog
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialogs
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import gov.anzong.androidnga.common.ui.dialog.ConfirmDialog
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.ExternalResource
import sp.phone.ui.fragment.dialog.AlertDialogFragment
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/** Native execution needs separate authorization. All callbacks are local counters, never forum writes. */
@RunWith(AndroidJUnit4::class)
class MiuixConfirmationDialogInstrumentedTest {
    @get:Rule val appearance = ConfirmationAppearanceFixture(miuix = true)
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Before fun installCommonDialogFactory() { MiuixConfirmationDialogs.install() }

    @Test fun confirmationTitleUsesCenteredTextLayout() = withDialog { _ ->
        onMain {
            val title = nodes().single { text(it) == "本地确认" }
            val layouts = mutableListOf<TextLayoutResult>()
            val getLayout = requireNotNull(title.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action)
            assertTrue(getLayout.invoke(layouts))
            assertEquals(TextAlign.Center, layouts.single().layoutInput.style.textAlign)
        }
    }

    @Test fun longBodyScrollsWhilePositiveIsReachableAndSingleUse() = withDialog(longBody = true) { f ->
        assertSettledGeometry()
        onMain {
            val tree = popupTree()
            assertNotNull(tree.nodes.first { tagged(it, SCROLL) }.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange))
            val action = clickAction(f.positiveText)
            assertTrue(action.invoke())
            action.invoke()
        }
        await { !hasSurface() && f.dialog.closes == 1 }
        onMain {
            assertEquals(1, f.positive.get())
            assertEquals(0, f.negative.get())
            assertEquals(0, f.dialog.cancels)
        }
    }

    @Test fun explicitNegativeNeverInvokesPositiveOrOnCancel() = withDialog { f ->
        click(f.negativeText)
        await { !hasSurface() && f.dialog.closes == 1 }
        onMain {
            assertEquals(0, f.positive.get())
            assertEquals(1, f.negative.get())
            assertEquals(0, f.dialog.cancels)
        }
    }

    @Test fun backCancelsOnceWithoutEitherButtonAction() = withDialog { f ->
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        await { !hasSurface() && f.dialog.closes == 1 }
        onMain {
            assertEquals(1, f.dialog.cancels)
            assertEquals(0, f.positive.get())
            assertEquals(0, f.negative.get())
        }
    }

    @Test fun outsideDismissSemanticsCancelsOnceWithoutEitherButtonAction() = withDialog { f ->
        onMain {
            val dismiss = nodes().first { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Dismiss" }
            val action = requireNotNull(dismiss.config.getOrNull(SemanticsActions.OnClick)?.action)
            action.invoke()
            action.invoke()
        }
        await { !hasSurface() && f.dialog.closes == 1 }
        onMain {
            assertEquals(1, f.dialog.cancels)
            assertEquals(0, f.positive.get())
            assertEquals(0, f.negative.get())
        }
    }

    @Test fun stoppedDialogFragmentReleasesAndRemountsItsComposeWindowWithoutAnAction() = withDialog { f ->
        lateinit var oldHost: ComposeView
        f.scenario.onActivity { oldHost = assertHostOwners(f.dialog) }
        f.scenario.moveToState(Lifecycle.State.CREATED)
        await { !hasSurface() }
        onMain { assertNull(oldHost.parent) }
        f.scenario.moveToState(Lifecycle.State.RESUMED)
        await { hasSurface() }
        f.scenario.onActivity {
            assertNotSame(oldHost, assertHostOwners(f.dialog))
            assertEquals(0, f.positive.get())
            assertEquals(0, f.negative.get())
            assertEquals(0, f.dialog.cancels)
        }
        f.scenario.onActivity { f.dialog.dismiss() }
        await { !hasSurface() }
    }

    @Test fun originalCommonCompanionEntryUsesInstalledFactoryAndRunsItsRunnableOnce() {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            val calls = AtomicInteger()
            lateinit var positiveText: String
            scenario.onActivity { activity ->
                positiveText = activity.getText(android.R.string.ok).toString()
                ConfirmDialog.showConfirmDialog(activity, "本地共享确认测试", Runnable { calls.incrementAndGet() })
            }
            await { hasSurface() }
            scenario.onActivity { activity ->
                assertEquals(1, activity.supportFragmentManager.fragments.count { it is ConfirmDialog })
                assertFalse((activity.supportFragmentManager.fragments.first { it is ConfirmDialog } as ConfirmDialog).dialog is AlertDialog)
            }
            onMain { val action = clickAction(positiveText); action.invoke(); action.invoke() }
            await { !hasSurface() }
            assertEquals(1, calls.get())
        }
    }

    @Test fun directSettingsConfirmationCancelsAndReopensBeforeActingOnce() {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            val requests = AtomicInteger()
            val owner = androidx.fragment.app.Fragment(android.R.layout.simple_list_item_1)
            scenario.onActivity { it.supportFragmentManager.beginTransaction().add(android.R.id.content, owner).commitNow() }
            fun open() {
                scenario.onActivity {
                    assertTrue(MiuixConfirmationDialogs.show(
                        owner, owner.viewLifecycleOwner, "清除缓存？", "本地测试", "清除", "取消",
                        { _, _ -> requests.incrementAndGet() }, null,
                    ))
                }
                await { hasSurface() }
            }
            open()
            assertEquals(0, requests.get())
            click("取消")
            await { !hasSurface() }
            assertEquals(0, requests.get())
            open()
            onMain { val action = clickAction("清除"); action.invoke(); action.invoke() }
            await { !hasSurface() }
            assertEquals(1, requests.get())
        }
    }

    @Test fun classicHostUsesItsComposeDialogAndDispatchesOnlyCancel() {
        onMain { appearance.setRendered(false) }
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            val negative = AtomicInteger()
            val positive = AtomicInteger()
            lateinit var cancelText: String
            scenario.onActivity { activity ->
                cancelText = activity.getString(android.R.string.cancel)
                val dialog = AlertDialogFragment.create("经典确认", "本地经典确认正文")
                dialog.setPositiveClickListener { _, _ -> positive.incrementAndGet() }
                dialog.setNegativeClickListener { _, which ->
                    assertEquals(DialogInterface.BUTTON_NEGATIVE, which)
                    negative.incrementAndGet()
                }
                dialog.showNow(activity.supportFragmentManager, "classic-confirmation")
                assertTrue(dialog.requireDialog() is ComponentDialog)
            }
            await { nodes().any { text(it) == cancelText } }
            onMain { assertFalse(hasSurface()) }
            click(cancelText)
            await { negative.get() == 1 && nodes().none { text(it) == "经典确认" } }
            assertEquals(0, positive.get())
        }
    }

    private data class Fixture(val scenario: ActivityScenario<ReaderFixtureActivity>, val dialog: TrackingAlert,
        val positive: AtomicInteger, val negative: AtomicInteger, val positiveText: String, val negativeText: String)

    private fun withDialog(longBody: Boolean = false, block: (Fixture) -> Unit) {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            lateinit var fixture: Fixture
            scenario.onActivity { activity ->
                val positive = AtomicInteger()
                val negative = AtomicInteger()
                val dialog = TrackingAlert().apply { arguments = Bundle().apply {
                    putString("title", "本地确认")
                    putString("message", if (longBody) "长确认正文\n".repeat(120) else "是否继续本地测试？")
                } }
                dialog.setPositiveClickListener { native, which ->
                    assertSame(dialog.requireDialog(), native)
                    assertEquals(DialogInterface.BUTTON_POSITIVE, which)
                    positive.incrementAndGet()
                }
                dialog.setNegativeClickListener { native, which ->
                    assertSame(dialog.requireDialog(), native)
                    assertEquals(DialogInterface.BUTTON_NEGATIVE, which)
                    negative.incrementAndGet()
                }
                dialog.showNow(activity.supportFragmentManager, "miuix-confirmation")
                fixture = Fixture(scenario, dialog, positive, negative,
                    activity.getText(android.R.string.ok).toString(), activity.getText(android.R.string.cancel).toString())
            }
            await { hasSurface() }
            scenario.onActivity { assertHostOwners(fixture.dialog) }
            block(fixture)
        }
    }

    class TrackingAlert : AlertDialogFragment() {
        var cancels = 0
        var closes = 0
        override fun onCancel(dialog: DialogInterface) { cancels++; super.onCancel(dialog) }
        override fun onDismiss(dialog: DialogInterface) { closes++; super.onDismiss(dialog) }
    }

    private fun assertHostOwners(dialog: AlertDialogFragment): ComposeView {
        val host = descendants(dialog.requireDialog().window!!.decorView).filterIsInstance<ComposeView>().single()
        assertSame(dialog, host.findViewTreeLifecycleOwner())
        assertSame(dialog, host.findViewTreeViewModelStoreOwner())
        assertSame(dialog, host.findViewTreeSavedStateRegistryOwner())
        return host
    }

    private data class PopupTree(val root: View, val compose: View, val nodes: List<SemanticsNode>)
    private fun popupTree(): PopupTree = WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow }
        .flatMap { root -> descendants(root).filter { it is ViewRootForTest }.mapNotNull { compose ->
            val all = flatten((compose as ViewRootForTest).semanticsOwner.rootSemanticsNode)
            if (all.any { tagged(it, SURFACE) }) PopupTree(root, compose, all) else null
        } }.single()

    private fun assertSettledGeometry() {
        var previous = Float.NaN
        var stable = 0
        await {
            val tree = popupTree()
            val bottom = tree.nodes.first { tagged(it, SURFACE) }.boundsInRoot.bottom
            stable = if (abs(previous - bottom) < 1f) stable + 1 else 0
            previous = bottom
            stable >= 3
        }
        onMain {
            val tree = popupTree()
            val surface = tree.nodes.first { tagged(it, SURFACE) }.boundsInRoot
            val rootPosition = IntArray(2).also(tree.root::getLocationInWindow)
            val composePosition = IntArray(2).also(tree.compose::getLocationInWindow)
            val bottom = composePosition[1] - rootPosition[1] + surface.bottom
            val inset = ViewCompat.getRootWindowInsets(tree.root)?.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.captionBar())?.bottom ?: 0
            val gap = tree.root.height - inset - bottom
            val density = tree.root.resources.displayMetrics.density
            assertTrue("Detached panel leaves a safe outside gap", gap >= 4f * density)
            assertTrue("Confirmation stays bottom-floating, not centered", gap <= 40f * density)
            assertTrue("A visible rounded surface has width", surface.width > 0)
        }
    }

    private fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
    private fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
    private fun nodes(): List<SemanticsNode> = WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow }
        .flatMap { root -> descendants(root).filterIsInstance<ViewRootForTest>().flatMap { flatten(it.semanticsOwner.rootSemanticsNode) } }
    private fun tagged(node: SemanticsNode, tag: String) = node.config.getOrNull(SemanticsProperties.TestTag) == tag
    private fun hasSurface() = nodes().any { tagged(it, SURFACE) }
    private fun text(node: SemanticsNode) = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
    private fun clickAction(label: String): () -> Boolean =
        generateSequence(nodes().first { text(it) == label }) { it.parent }
            .mapNotNull { it.config.getOrNull(SemanticsActions.OnClick)?.action }.first()
    private fun click(label: String) = onMain { assertTrue(clickAction(label).invoke()) }
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)
    private fun await(predicate: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        var ready = false
        do { onMain { ready = predicate() }; if (!ready) SystemClock.sleep(30) }
        while (!ready && SystemClock.uptimeMillis() < deadline)
        assertTrue("Confirmation lifecycle/animation did not settle", ready)
    }
    private companion object {
        const val SURFACE = "miuix_confirmation_floating_surface"
        const val SCROLL = "miuix_confirmation_scroll"
    }
}

/** Same rendered-only override as existing fixtures; restore the actual singleton, never preferences. */
class ConfirmationAppearanceFixture(private val miuix: Boolean) : ExternalResource() {
    private val managerClass = Class.forName("sp.phone.theme.ThemeManager")
    private val manager = managerClass.getMethod("getInstance").invoke(null)
    private val styleField = managerClass.getDeclaredField("mMiuixStyle").apply { isAccessible = true }
    private var previous = false

    override fun before() = onMain {
        previous = styleField.getBoolean(manager)
        setRendered(miuix)
    }
    override fun after() = onMain { setRendered(previous) }
    fun setRendered(miuix: Boolean) {
        styleField.setBoolean(manager, miuix)
        assertEquals("The actual appearance service must see the test's rendered flag", miuix, NgaUiStyle.isMiuix())
    }
    private fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
}
