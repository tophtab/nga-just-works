package gov.anzong.androidnga.ui.post

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import gov.anzong.androidnga.activity.PostActivity
import gov.anzong.androidnga.activity.SettingsActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.common.Constants
import sp.phone.param.ParamKey
import sp.phone.param.PostParam
import sp.phone.theme.ThemeManager

@RunWith(AndroidJUnit4::class)
class PostEditorAutoFocusInstrumentedTest {

    @Test
    fun newThreadAutoFocusesTitleAndShowsImeAcrossAllStyles() {
        ALL_STYLES.forEach { style ->
            withUiStyle(style) {
                launchFromHostAndVerify(createPostIntent(TopicPostViewModel.ACTION_NEW)) { activity ->
                    var titleFocused = false
                    var bodyFocused = true
                    var imeVisible = false
                    waitUntil(timeoutMs = 3_000L) {
                        InstrumentationRegistry.getInstrumentation().runOnMainSync {
                            val decor = activity.window.decorView
                            bodyFocused = findView(decor, InlineMediaEditText::class.java)?.hasFocus() == true
                            titleFocused = findFocusedTextField(decor) != null
                            imeVisible = isImeVisible(decor)
                        }
                        titleFocused && !bodyFocused && imeVisible
                    }
                    assertTrue("[$style] Expected title BasicTextField to receive focus on new thread", titleFocused)
                    assertFalse("[$style] Expected body EditText not to steal focus on new thread", bodyFocused)
                    assertTrue("[$style] Expected soft keyboard to be visible on new thread", imeVisible)
                }
            }
        }
    }

    @Test
    fun replyAutoFocusesBodyAndShowsImeAcrossAllStyles() {
        ALL_STYLES.forEach { style ->
            withUiStyle(style) {
                launchFromHostAndVerify(createPostIntent(PostParam.ACTION_REPLY, tid = "123456")) { activity ->
                    var body: InlineMediaEditText? = null
                    var bodyFocused = false
                    var imeVisible = false
                    waitUntil(timeoutMs = 3_000L) {
                        InstrumentationRegistry.getInstrumentation().runOnMainSync {
                            val decor = activity.window.decorView
                            val found = findView(decor, InlineMediaEditText::class.java)
                            body = found
                            bodyFocused = found?.hasFocus() == true
                            imeVisible = isImeVisible(decor)
                        }
                        bodyFocused && imeVisible
                    }
                    assertNotNull("[$style] Expected InlineMediaEditText to be attached", body)
                    assertTrue("[$style] Expected body InlineMediaEditText to receive focus on reply", bodyFocused)
                    assertTrue("[$style] Expected soft keyboard to be visible on reply", imeVisible)
                }
            }
        }
    }

    private fun launchFromHostAndVerify(intent: Intent, verify: (PostActivity) -> Unit) {
        ActivityScenario.launch(SettingsActivity::class.java).use { hostScenario ->
            var launched: PostActivity? = null
            hostScenario.onActivity { host -> host.startActivity(intent) }
            waitUntil(timeoutMs = 3_000L) {
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    launched = ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<PostActivity>()
                        .firstOrNull()
                }
                launched != null
            }
            val activity = requireNotNull(launched) { "PostActivity did not reach RESUMED from host activity" }
            try {
                verify(activity)
            } finally {
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    if (!activity.isFinishing) activity.finish()
                }
            }
        }
    }

    private fun createPostIntent(action: String, tid: String? = null): Intent {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return Intent(context, PostActivity::class.java).apply {
            putExtra(ParamKey.KEY_ACTION, action)
            putExtra(ParamKey.KEY_FID, -7)
            if (tid != null) putExtra(ParamKey.KEY_TID, tid)
        }
    }

    private fun withUiStyle(style: String, block: () -> Unit) {
        val tm = ThemeManager.getInstance()
        val uiStyleField = ThemeManager::class.java.getDeclaredField("mUiStyle").apply { isAccessible = true }
        val miuixField = ThemeManager::class.java.getDeclaredField("mMiuixStyle").apply { isAccessible = true }
        var previousStyle = Constants.UI_STYLE_CLASSIC
        var previousMiuix = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            previousStyle = uiStyleField.get(tm) as String
            previousMiuix = miuixField.getBoolean(tm)
            uiStyleField.set(tm, style)
            miuixField.setBoolean(tm, style == Constants.UI_STYLE_MIUIX)
        }
        try {
            block()
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                uiStyleField.set(tm, previousStyle)
                miuixField.setBoolean(tm, previousMiuix)
            }
        }
    }

    private fun isImeVisible(decor: View): Boolean =
        ViewCompat.getRootWindowInsets(decor)?.isVisible(WindowInsetsCompat.Type.ime()) == true

    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(80L)
        }
        condition()
    }

    private fun <T : View> findView(root: View, type: Class<T>): T? {
        if (type.isInstance(root)) return type.cast(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findView(root.getChildAt(i), type)?.let { return it }
            }
        }
        return null
    }

    private fun findFocusedTextField(root: View): SemanticsNode? {
        val composeRoot = findViewRootForTest(root) ?: return null
        return findSemanticsNode(composeRoot.semanticsOwner.unmergedRootSemanticsNode) { node ->
            node.config.getOrNull(SemanticsProperties.Focused) == true &&
                node.config.getOrNull(SemanticsActions.SetText) != null
        }
    }

    private fun findViewRootForTest(view: View): ViewRootForTest? {
        if (view is ViewRootForTest) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findViewRootForTest(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun findSemanticsNode(
        node: SemanticsNode,
        predicate: (SemanticsNode) -> Boolean,
    ): SemanticsNode? {
        if (predicate(node)) return node
        for (child in node.children) {
            findSemanticsNode(child, predicate)?.let { return it }
        }
        return null
    }

    private companion object {
        val ALL_STYLES = listOf(
            Constants.UI_STYLE_CLASSIC,
            Constants.UI_STYLE_EXPRESSIVE,
            Constants.UI_STYLE_MIUIX,
        )
    }
}
