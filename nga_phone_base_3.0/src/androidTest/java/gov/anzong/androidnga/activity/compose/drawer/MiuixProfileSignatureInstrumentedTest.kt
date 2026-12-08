package gov.anzong.androidnga.activity.compose.drawer

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Local HTML only. Real View identity and late callbacks; not executed without device authorization. */
@RunWith(AndroidJUnit4::class)
class MiuixProfileSignatureInstrumentedTest {
    @Test fun unchangedOwnerHtmlKeepsNativeViewAcrossLeaveAndStopWithoutRevivingOldLeases() {
        val active = mutableStateOf(true)
        val started = mutableStateOf(true)
        val snapshot = mutableStateOf(MiuixMyProfileState())
        var owner = MiuixMyProfileOwner.create("101", "Local", null, "local-session")!!
        var requests = 0
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { uid, callback ->
            requests++
            callback(MiuixMyProfileDetails(uid, "Local", null, "Group", "1", "2020-01-02", "0", "OK", "[b]Same local HTML[/b]", null))
            MiuixMyProfileCancel {}
        }, monotonicClock = { 0L }) { snapshot.value = it }
        val fence = MiuixMyProfileActionFence({ controller.state }, { owner })
        val navigationChecks = mutableListOf<Boolean>()
        lateinit var root: ComposeView
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                controller.select(owner)
                controller.load()
                fence.setHost(true, true)
                root = ComposeView(activity).apply {
                    setContent {
                        val state = snapshot.value
                        val visible = active.value
                        val hostStarted = started.value
                        NgaMiuixTheme {
                            key(state.ownerKey) {
                                LazyColumn(Modifier.fillMaxSize()) {
                                    item {
                                        val lease = if (visible && hostStarted) fence.capture() else null
                                        MiuixMyProfileSignature(requireNotNull(state.details).signature) {
                                            navigationChecks += visible && hostStarted && lease != null &&
                                                fence.current(lease)?.takeUnless { it.loading } != null
                                            false // Observe the real lease without launching any external consumer.
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(root)
            }
            var lastHeight = 0
            var stableHeightSamples = 0
            await("Initial local HTML has a stable whole-document native layout") {
                val view = webViews(root).singleOrNull()
                if (view == null || !view.isLaidOut || view.height <= 1 || view.progress != 100 || view.contentHeight <= 1) false
                else {
                    stableHeightSamples = if (view.height == lastHeight) stableHeightSamples + 1 else 0
                    lastHeight = view.height
                    stableHeightSamples >= 4
                }
            }
            lateinit var original: WebView
            lateinit var originalNavigation: () -> Boolean
            lateinit var resumedNavigation: () -> Boolean
            var originalHeight = 0
            scenario.onActivity {
                original = webViews(root).single()
                originalHeight = original.height
                originalNavigation = navigationCallback(original)
                assertTrue(original.webViewClient.shouldOverrideUrlLoading(original, "https://example.invalid/local-positive"))
                assertTrue("Positive control: the live client consulted a currently accepted action lease", navigationChecks.last())
                fence.setHost(false, true)
                active.value = false
            }
            await("Leaving updates the kept document's navigation closure") {
                webViews(root).singleOrNull() === original && navigationCallback(original) !== originalNavigation
            }
            scenario.onActivity {
                assertFalse(released(original))
                assertEquals(originalHeight, original.height)
                assertNotNull(heightCallback(original))
                assertTrue(original.webViewClient.shouldOverrideUrlLoading(original, "https://example.invalid/off-page"))
                assertFalse(navigationChecks.last())
                originalNavigation()
                assertFalse("Retained old callbacks must fail the old fence generation", navigationChecks.last())
                fence.setHost(true, true)
                active.value = true
            }
            await("Returning installs a live lease without replacing the document") {
                webViews(root).singleOrNull() === original && run {
                    navigationCallback(original).invoke()
                    navigationChecks.last()
                }
            }
            scenario.onActivity {
                resumedNavigation = navigationCallback(original)
                originalNavigation()
                assertFalse("Returning cannot revive the first action generation", navigationChecks.last())
                fence.setHost(true, false)
                started.value = false
                controller.stop()
            }
            await("STOP also updates only the navigation closure") {
                webViews(root).singleOrNull() === original && navigationCallback(original) !== resumedNavigation
            }
            scenario.onActivity {
                assertFalse(released(original))
                assertEquals(originalHeight, original.height)
                assertTrue(original.webViewClient.shouldOverrideUrlLoading(original, "https://example.invalid/stopped"))
                assertFalse(navigationChecks.last())
                fence.setHost(true, true)
                started.value = true
                controller.load()
                assertEquals("A fresh STOP/START must not reload local details", 1, requests)
            }
            await("START keeps the document and installs the new active lease") {
                webViews(root).singleOrNull() === original && run {
                    navigationCallback(original).invoke()
                    navigationChecks.last()
                }
            }
            scenario.onActivity {
                resumedNavigation()
                assertFalse("The pre-STOP action generation stays rejected after START", navigationChecks.last())
                fence.revoke()
                owner = MiuixMyProfileOwner.create("202", "Other local", null, "other-local-session")!!
                controller.select(owner)
                controller.load() // Same HTML under a different owner must still replace the native View.
            }
            await("Actual account change releases the old same-HTML document") {
                webViews(root).singleOrNull()?.let { it !== original && it.height > 1 } == true && released(original)
            }
            scenario.onActivity {
                assertNull(original.parent)
                assertNull(heightCallback(original))
                assertEquals(2, requests)
                root.disposeComposition()
                controller.select(null)
                fence.dispose()
            }
        }
    }

    @Test fun adjacentDocumentsDoNotReuseTheOldDomNavigationLeaseOrHeightState() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val first = "[b]First local signature[/b]"
        val signature = mutableStateOf(first)
        var oldNavigationChecks = 0
        var newNavigationChecks = 0
        var root: ComposeView? = null
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                root = ComposeView(activity).apply {
                    setContent {
                        val document = signature.value
                        NgaMiuixTheme {
                            // Match production: the item can measure taller than the viewport.
                            LazyColumn(Modifier.fillMaxSize()) {
                                item {
                                    MiuixMyProfileSignature(document) {
                                        if (document == first) oldNavigationChecks++ else newNavigationChecks++
                                        true
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(root)
            }
            await("First local document is attached") { webViews(requireNotNull(root)).singleOrNull() != null }
            var old: WebView? = null
            var oldClient: WebViewClient? = null
            var oldHeight: ((Int) -> Unit)? = null
            scenario.onActivity {
                old = webViews(requireNotNull(root)).single()
                oldClient = requireNotNull(old).webViewClient
                oldHeight = heightCallback(requireNotNull(old))
                assertNotNull("Retain the actual previous document height closure", oldHeight)
                signature.value = "[i]Second local signature[/i]"
            }
            await("HTML replacement creates a distinct native document View") {
                webViews(requireNotNull(root)).singleOrNull()?.let {
                    it !== old && it.isLaidOut && it.width > 0 && it.height > 1
                } == true
            }
            var currentHeight: ((Int) -> Unit)? = null
            var laidOutHeight = 0
            scenario.onActivity {
                val previous = requireNotNull(old)
                val current = webViews(requireNotNull(root)).single()
                assertNotSame(previous, current)
                assertNull("Previous document is no longer attached", previous.parent)
                assertNull("Release removes its live height sink", heightCallback(previous))
                laidOutHeight = current.height
                assertTrue("The local document has a real nonzero layout, not the probe height", laidOutHeight in 2 until 8192)
                currentHeight = heightCallback(current)
                // Positive control: a viewport clamp must not hide a corrupted height state.
                requireNotNull(currentHeight).invoke(8192)
            }
            await("Current-document height sink can visibly size the native View to 8192px") {
                webViews(requireNotNull(root)).single().height == 8192
            }
            scenario.onActivity { requireNotNull(currentHeight).invoke(laidOutHeight) }
            await("Restore the current document's measured height before the stale callback") {
                webViews(requireNotNull(root)).single().height == laidOutHeight
            }
            val measuredFrames = CountDownLatch(1)
            scenario.onActivity {
                val previous = requireNotNull(old)
                val current = webViews(requireNotNull(root)).single()
                // Simulate callbacks already retained by the platform before replacement.
                // Both callbacks are the previous native document's actual closures/client.
                requireNotNull(oldHeight).invoke(8192)
                requireNotNull(oldClient).onPageFinished(previous, "about:blank")
                assertTrue(requireNotNull(oldClient).shouldOverrideUrlLoading(previous, "https://example.invalid/stale"))
                assertEquals("Old DOM cannot consult the old action lease after release", 0, oldNavigationChecks)
                assertEquals("Old DOM must not borrow the new action lease", 0, newNavigationChecks)
                // Cross frame boundaries so a bad Compose state write can reach measurement.
                current.postOnAnimation { current.postOnAnimation { measuredFrames.countDown() } }
            }
            assertTrue("Wait for native layout frames after the stale callback", measuredFrames.await(4, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                val current = webViews(requireNotNull(root)).single()
                assertTrue("The new document stays laid out", current.isLaidOut && current.height > 1)
                assertEquals("A late old-document height cannot change the new HTML", laidOutHeight, current.height)
            }
        }
    }

    private fun await(message: String, ready: () -> Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + 4000
        var accepted = false
        while (!accepted && SystemClock.uptimeMillis() < deadline) {
            instrumentation.runOnMainSync { accepted = ready() }
            if (!accepted) SystemClock.sleep(20)
        }
        assertTrue(message, accepted)
    }

    private fun released(view: WebView): Boolean =
        view.javaClass.getDeclaredField("released").apply { isAccessible = true }.getBoolean(view)

    @Suppress("UNCHECKED_CAST")
    private fun navigationCallback(view: WebView): () -> Boolean =
        view.javaClass.getDeclaredField("canNavigate").apply { isAccessible = true }.get(view) as () -> Boolean

    @Suppress("UNCHECKED_CAST")
    private fun heightCallback(view: WebView): ((Int) -> Unit)? =
        view.javaClass.getDeclaredField("onHeight").apply { isAccessible = true }.get(view) as ((Int) -> Unit)?

    private fun webViews(view: View): List<WebView> = buildList {
        if (view is WebView) add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) addAll(webViews(view.getChildAt(index)))
    }
}
