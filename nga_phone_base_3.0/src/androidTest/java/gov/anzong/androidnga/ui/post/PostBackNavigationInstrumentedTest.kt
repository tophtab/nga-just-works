package gov.anzong.androidnga.ui.post

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.justwen.androidnga.ui.compose.miuix.PredictiveBack
import gov.anzong.androidnga.activity.PostActivity
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.base.util.PreferenceUtils
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.common.Constants
import sp.phone.param.ParamKey
import sp.phone.param.PostParam
import sp.phone.theme.ThemeManager

@RunWith(AndroidJUnit4::class)
class PostBackNavigationInstrumentedTest {

    @Test
    fun firstEdgeSwipeBackWithImeAndDraftExitsImmediately() {
        val cases = listOf(
            Case(Constants.UI_STYLE_CLASSIC, TopicPostViewModel.ACTION_NEW, null, predictiveBack = false),
            Case(Constants.UI_STYLE_CLASSIC, PostParam.ACTION_REPLY, "123456", predictiveBack = false),
            Case(Constants.UI_STYLE_MIUIX, TopicPostViewModel.ACTION_NEW, null, predictiveBack = false),
            Case(Constants.UI_STYLE_MIUIX, PostParam.ACTION_REPLY, "123456", predictiveBack = true),
            Case(Constants.UI_STYLE_EXPRESSIVE, PostParam.ACTION_REPLY, "123456", predictiveBack = false),
        )
        cases.forEach { case ->
            withSettings(case.style, case.predictiveBack) {
                launchFromHostAndVerify(createPostIntent(case.action, case.tid)) { activity ->
                    waitForImeVisible(activity, "$case")
                    enterDraftText(activity, case.action)
                    waitForImeVisible(activity, "$case after draft")

                    val metrics = activity.resources.displayMetrics
                    val startY = (metrics.heightPixels * 0.4f).toInt()
                    val endX = (metrics.widthPixels * 0.35f).toInt()
                    execShell("input swipe 2 $startY $endX $startY 180")

                    assertTrue(
                        "[$case] First edge swipe back should exit directly without hiding IME first or showing discard dialog",
                        waitUntil(timeoutMs = 2_500L) { isActivityFinished(activity) },
                    )
                }
            }
        }
    }

    @Test
    fun firstKeyBackWithImeAndDraftExitsImmediately() {
        listOf(
            TopicPostViewModel.ACTION_NEW to null,
            PostParam.ACTION_REPLY to "123456",
        ).forEach { (action, tid) ->
            withSettings(Constants.UI_STYLE_MIUIX, predictiveBack = false) {
                launchFromHostAndVerify(createPostIntent(action, tid)) { activity ->
                    waitForImeVisible(activity, action)
                    enterDraftText(activity, action)
                    waitForImeVisible(activity, "$action after draft")

                    InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

                    assertTrue(
                        "[$action] First KEYCODE_BACK with IME visible and draft should exit immediately",
                        waitUntil(timeoutMs = 2_500L) { isActivityFinished(activity) },
                    )
                }
            }
        }
    }

    @Test
    fun toolbarBackWithDraftExitsImmediatelyWithoutDialog() {
        listOf(
            Constants.UI_STYLE_CLASSIC to TopicPostViewModel.ACTION_NEW,
            Constants.UI_STYLE_MIUIX to PostParam.ACTION_REPLY,
        ).forEach { (style, action) ->
            withSettings(style, predictiveBack = false) {
                val tid = if (action == PostParam.ACTION_REPLY) "123456" else null
                launchFromHostAndVerify(createPostIntent(action, tid)) { activity ->
                    waitForImeVisible(activity, "$style/$action")
                    enterDraftText(activity, action)

                    assertTrue("[$style/$action] Toolbar back button not found", clickBackButton(activity))
                    assertTrue(
                        "[$style/$action] Toolbar back with draft should exit immediately without discard dialog",
                        waitUntil(timeoutMs = 2_500L) { isActivityFinished(activity) },
                    )
                }
            }
        }
    }

    private data class Case(
        val style: String,
        val action: String,
        val tid: String?,
        val predictiveBack: Boolean,
    )

    private fun waitForImeVisible(activity: PostActivity, label: String) {
        var visible = false
        waitUntil(timeoutMs = 3_000L) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                visible = ViewCompat.getRootWindowInsets(activity.window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
            visible
        }
        assertTrue("[$label] Expected soft keyboard to be visible", visible)
    }

    private fun enterDraftText(activity: PostActivity, action: String) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            if (action == TopicPostViewModel.ACTION_NEW) {
                findSemanticsNode(activity.window.decorView, merged = false) { node ->
                    node.config.getOrNull(SemanticsActions.SetText) != null
                }?.config?.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString("测试标题"))
            }
            findView(activity.window.decorView, InlineMediaEditText::class.java)?.setText("测试正文内容")
        }
    }

    private fun clickBackButton(activity: PostActivity): Boolean {
        var clicked = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val node = findSemanticsNode(activity.window.decorView, merged = true) { candidate ->
                candidate.config.getOrNull(SemanticsProperties.ContentDescription)
                    ?.any { it == "返回" || it.equals("Back", ignoreCase = true) } == true &&
                    candidate.config.getOrNull(SemanticsActions.OnClick) != null
            }
            clicked = node?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true
        }
        return clicked
    }

    private fun isActivityFinished(activity: PostActivity): Boolean {
        var finished = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            finished = activity.isFinishing || activity.isDestroyed
        }
        return finished
    }

    private fun execShell(cmd: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd).use { pfd ->
            ParcelFileDescriptor.AutoCloseInputStream(pfd).readBytes()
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
            val activity = requireNotNull(launched) { "PostActivity did not reach RESUMED" }
            try {
                verify(activity)
            } finally {
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    if (!activity.isFinishing && !activity.isDestroyed) activity.finish()
                }
            }
        }
    }

    private fun createPostIntent(action: String, tid: String? = null): Intent =
        Intent(InstrumentationRegistry.getInstrumentation().targetContext, PostActivity::class.java).apply {
            putExtra(ParamKey.KEY_ACTION, action)
            putExtra(ParamKey.KEY_FID, -7)
            if (tid != null) putExtra(ParamKey.KEY_TID, tid)
        }

    private fun withSettings(style: String, predictiveBack: Boolean, block: () -> Unit) {
        val tm = ThemeManager.getInstance()
        val uiStyleField = ThemeManager::class.java.getDeclaredField("mUiStyle").apply { isAccessible = true }
        val miuixField = ThemeManager::class.java.getDeclaredField("mMiuixStyle").apply { isAccessible = true }
        var previousStyle = Constants.UI_STYLE_CLASSIC
        var previousMiuix = false
        val previousPredictive = PredictiveBack.isEnabled()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            previousStyle = uiStyleField.get(tm) as String
            previousMiuix = miuixField.getBoolean(tm)
            uiStyleField.set(tm, style)
            miuixField.setBoolean(tm, style == Constants.UI_STYLE_MIUIX)
            PreferenceUtils.putData(PredictiveBack.KEY, predictiveBack)
        }
        try {
            block()
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                uiStyleField.set(tm, previousStyle)
                miuixField.setBoolean(tm, previousMiuix)
                PreferenceUtils.putData(PredictiveBack.KEY, previousPredictive)
            }
        }
    }

    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return true
            SystemClock.sleep(80L)
        }
        return condition()
    }

    private fun <T> findView(root: View, type: Class<T>): T? {
        if (type.isInstance(root)) return type.cast(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) findView(root.getChildAt(i), type)?.let { return it }
        }
        return null
    }

    private fun findSemanticsNode(
        root: View,
        merged: Boolean,
        predicate: (SemanticsNode) -> Boolean,
    ): SemanticsNode? {
        val composeRoot = findView(root, ViewRootForTest::class.java) ?: return null
        val start = if (merged) {
            composeRoot.semanticsOwner.rootSemanticsNode
        } else {
            composeRoot.semanticsOwner.unmergedRootSemanticsNode
        }
        fun walk(node: SemanticsNode): SemanticsNode? {
            if (predicate(node)) return node
            for (child in node.children) walk(child)?.let { return it }
            return null
        }
        return walk(start)
    }
}
