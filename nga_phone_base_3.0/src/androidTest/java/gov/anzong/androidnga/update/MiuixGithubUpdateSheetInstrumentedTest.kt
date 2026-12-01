package gov.anzong.androidnga.update

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.ViewModelProvider
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.R
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Compile checked only unless a device run is explicitly authorized. Local data, no HTTP or links. */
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

    @Test fun successfulOpenThenRecreateBeforeExitDoesNotReopenReplayOrKeepTheGate() {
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
                }
                await { nodes().any { it.label() == update } }
                onMain {
                    click(update)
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

    private fun release(): GithubRelease = requireNotNull(GithubReleaseParser.parse(com.alibaba.fastjson2.JSON.toJSONString(mapOf(
        "tag_name" to "6.3.9", "draft" to false, "prerelease" to false,
        "html_url" to "https://github.com/tophtab/nga-just-works/releases/tag/6.3.9",
        "published_at" to "2026-12-01T05:32:57Z",
        "body" to "## Local fixture\n" + (1..80).joinToString("\n") { "- Local release note $it" },
        "assets" to listOf(mapOf("name" to "NGA-Just-Works-6.3.9.apk", "state" to "uploaded",
            "browser_download_url" to "https://github.com/tophtab/nga-just-works/releases/download/6.3.9/NGA-Just-Works-6.3.9.apk")),
    ))))
}
