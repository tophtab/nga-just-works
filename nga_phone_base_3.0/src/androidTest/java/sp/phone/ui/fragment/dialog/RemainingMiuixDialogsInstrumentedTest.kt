package sp.phone.ui.fragment.dialog

import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.BuildConfig
import gov.anzong.androidnga.NgaClientApp
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.common.Constants
import sp.phone.util.ActivityUtils

/** Real Android/window regressions. Not run by the offline probe; use a disposable test install. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class RemainingMiuixDialogsInstrumentedTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private var previousStyle: String? = null

    @Before fun selectMiuix() {
        instrumentation.runOnMainSync {
            val preferences = PreferenceUtils.getDefaultPreferences()
            previousStyle = preferences.getString(PreferenceKey.KEY_UI_STYLE, null)
            assertTrue(preferences.edit().putString(PreferenceKey.KEY_UI_STYLE, Constants.UI_STYLE_MIUIX).commit())
        }
    }

    @After fun restoreAppearance() {
        instrumentation.runOnMainSync {
            val editor = PreferenceUtils.getDefaultPreferences().edit()
            if (previousStyle == null) editor.remove(PreferenceKey.KEY_UI_STYLE)
            else editor.putString(PreferenceKey.KEY_UI_STYLE, previousStyle)
            assertTrue(editor.commit())
        }
    }

    @Test fun restoredAvatarHasOneOfficialWindowAndItsCloseButtonRemovesOnlyTheFragment() {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertTrue(LegacyMiuixDialog.isMiuix(activity))
                AvatarDialogFragment().apply {
                    arguments = Bundle().apply { putString("name", "Avatar fixture"); putString("url", "") }
                }.showNow(activity.supportFragmentManager, "remaining-avatar")
            }
            await { surfaces().size == 1 }
            scenario.recreate()
            await { surfaces().size == 1 }
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("remaining-avatar") as AvatarDialogFragment
                assertFalse(fragment.showsDialog)
                assertNull(fragment.dialog)
                val click = tagged("remaining_dialog_confirm").config[SemanticsActions.OnClick].action!!
                assertTrue(click())
                click() // retained rapid tap cannot close another fragment or finish the Activity
            }
            await { surfaces().isEmpty() }
            scenario.onActivity { activity ->
                activity.supportFragmentManager.executePendingTransactions()
                assertNull(activity.supportFragmentManager.findFragmentByTag("remaining-avatar"))
                assertFalse(activity.isFinishing)
            }
        }
    }

    @Test fun horizontalProgressArrivingBeforeShowSurvivesRecreationAndBackCancelsOnlyTheSurface() {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                ActivityUtils.SayingDialogFragmentWithProgressBar().apply {
                    arguments = Bundle().apply { putString("content", "Progress fixture") }
                    setProgress(57)
                }.showNow(activity.supportFragmentManager, "remaining-progress")
            }
            await { progress() == 0.57f }
            scenario.recreate()
            await { progress() == 0.57f && surfaces().size == 1 }
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("remaining-progress")
                assertNull((fragment as androidx.fragment.app.DialogFragment).dialog)
                (fragment as ActivityUtils.SayingDialogFragmentWithProgressBar).setProgress(83)
            }
            await { progress() == 0.83f }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            await { surfaces().isEmpty() }
            scenario.onActivity { activity ->
                activity.supportFragmentManager.executePendingTransactions()
                assertNull(activity.supportFragmentManager.findFragmentByTag("remaining-progress"))
                assertFalse(activity.isFinishing)
            }
        }
    }

    @Test fun nonCancelableJsAlertIgnoresBackButAnAbsentWebViewOwnerSettlesItOnce() {
        val confirmed = AtomicInteger()
        val cancelled = AtomicInteger()
        var sheet: MiuixLegacyDialogSurface? = null
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                sheet = LegacyMiuixDialog.showJsResult(activity, "JS alert fixture", false,
                    Runnable { confirmed.incrementAndGet() }, Runnable { cancelled.incrementAndGet() })
                assertNotNull(sheet)
            }
            await { surfaces().size == 1 }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                assertTrue(sheet!!.isShowing())
                assertEquals(0, confirmed.get())
                assertEquals(0, cancelled.get())
                sheet!!.dismissNow()
                sheet!!.dismissNow()
            }
            await { surfaces().isEmpty() }
        }
        assertEquals(0, confirmed.get())
        assertEquals(1, cancelled.get())
    }

    @Test fun longJsConfirmScrollsBehindFixedSafeActionsAndBackCannotAlsoConfirm() {
        val confirmed = AtomicInteger()
        val cancelled = AtomicInteger()
        var sheet: MiuixLegacyDialogSurface? = null
        var retainedConfirm: (() -> Boolean)? = null
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                sheet = LegacyMiuixDialog.showJsResult(activity, "Long content fixture\n".repeat(160), true,
                    Runnable { confirmed.incrementAndGet() }, Runnable { cancelled.incrementAndGet() })
            }
            await {
                surfaces().size == 1 && tagged("remaining_dialog_scroll").config
                    .getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.maxValue?.invoke()?.let { it > 0 } == true &&
                    tagged("remaining_dialog_confirm").boundsInRoot.bottom <= surfaces().single().view.height
            }
            scenario.onActivity {
                val tree = surfaces().single()
                val surface = tagged("remaining_dialog_floating_surface").boundsInRoot
                val body = tagged("remaining_dialog_scroll").boundsInRoot
                val button = tagged("remaining_dialog_confirm")
                val bottomInset = ViewCompat.getRootWindowInsets(tree.view)?.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())?.bottom ?: 0
                assertTrue(surface.left > 0 && surface.right < tree.view.width)
                assertTrue(button.boundsInRoot.top >= body.bottom)
                assertTrue(button.boundsInRoot.bottom <= tree.view.height - bottomInset + 1)
                retainedConfirm = button.config[SemanticsActions.OnClick].action
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            await { surfaces().isEmpty() }
            scenario.onActivity {
                retainedConfirm!!.invoke()
                sheet!!.dismissNow()
            }
        }
        assertEquals(0, confirmed.get())
        assertEquals(1, cancelled.get())
    }

    @Test fun absentLegacyVersionTipDoesNotAddAnEmptyOrDuplicateUpdateWindow() {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assumeTrue(activity.resources.getIdentifier("tip_" + BuildConfig.VERSION_CODE, "string", activity.packageName) == 0)
                VersionUpgradeDialogFragment().showNow(activity.supportFragmentManager, "remaining-version")
                activity.supportFragmentManager.executePendingTransactions()
                assertNull(activity.supportFragmentManager.findFragmentByTag("remaining-version"))
                assertFalse(NgaClientApp.isNewVersion())
            }
            await { surfaces().isEmpty() }
        }
    }

    private data class Tree(val view: View, val nodes: List<SemanticsNode>)
    private fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
    private fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
    private fun trees(): List<Tree> = WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow }
        .flatMap { root -> descendants(root).filterIsInstance<ViewRootForTest>()
            .map { Tree(it as View, flatten(it.semanticsOwner.unmergedRootSemanticsNode)) } }
    private fun SemanticsNode.tag() = config.getOrNull(SemanticsProperties.TestTag)
    private fun surfaces() = trees().filter { tree -> tree.nodes.any { it.tag() == "remaining_dialog_floating_surface" } }
    private fun tagged(tag: String) = surfaces().flatMap { it.nodes }.single { it.tag() == tag }
    private fun progress() = surfaces().flatMap { it.nodes }
        .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) }?.current
    private fun await(check: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 5000
        do {
            instrumentation.waitForIdleSync()
            var ready = false
            instrumentation.runOnMainSync { ready = check() }
            if (ready) return
            SystemClock.sleep(32)
        } while (SystemClock.uptimeMillis() < deadline)
        fail("remaining dialog did not reach the expected Android/window state")
    }
}
