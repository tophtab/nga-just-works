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
        listOf(
            Case(Constants.UI_STYLE_CLASSIC, TopicPostViewModel.ACTION_NEW, null, predictiveBack = false),
            Case(Constants.UI_STYLE_CLASSIC, PostParam.ACTION_REPLY, "123456", predictiveBack = false),
            Case(Constants.UI_STYLE_MIUIX, TopicPostViewModel.ACTION_NEW, null, predictiveBack = false),
            Case(Constants.UI_STYLE_MIUIX, PostParam.ACTION_REPLY, "123456", predictiveBack = true),
            Case(Constants.UI_STYLE_EXPRESSIVE, PostParam.ACTION_REPLY, "123456", predictiveBack = false),
        ).forEach { case ->
            withSettings(case.style, case.predictiveBack) {
                launchPost(case.action, case.tid) { activity ->
                    waitForImeVisible(activity, "$case")
                    enterDraftText(activity, case.action)
                    waitForImeVisible(activity, "$case after draft")
                    edgeSwipeBack(activity)
                    assertTrue("[$case] First swipe back should exit directly", waitFinished(activity))
                }
            }
        }
    }

    @Test
    fun edgeSwipeBackWithBottomPanelOpenExitsDirectlyWithoutRestoringIme() {
        listOf(
            Triple(Constants.UI_STYLE_MIUIX, "添加表情", "主题分类"),
            Triple(Constants.UI_STYLE_CLASSIC, "表情", "文字格式"),
        ).forEach { (style, panelA, panelB) ->
            listOf(panelA, panelB).forEach { buttonDesc ->
                withSettings(style, predictiveBack = false) {
                    launchPost(PostParam.ACTION_REPLY, "123456") { activity ->
                        waitForImeVisible(activity, "$style/$buttonDesc")
                        assertTrue("[$style] Bottom button '$buttonDesc' not found", clickByDesc(activity, buttonDesc))
                        waitUntil(2_000L) { !isImeVisible(activity) }
                        edgeSwipeBack(activity)
                        assertTrue("[$style/$buttonDesc] Swipe back with panel open should exit directly", waitFinished(activity))
                    }
                }
            }
        }
    }

    @Test
    fun keyBackAndToolbarBackWithDraftExitImmediately() {
        listOf(TopicPostViewModel.ACTION_NEW to null, PostParam.ACTION_REPLY to "123456").forEach { (action, tid) ->
            withSettings(Constants.UI_STYLE_MIUIX, predictiveBack = false) {
                launchPost(action, tid) { activity ->
                    waitForImeVisible(activity, action)
                    enterDraftText(activity, action)
                    InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                    assertTrue("[$action] First KEYCODE_BACK should exit immediately", waitFinished(activity))
                }
            }
        }
        listOf(Constants.UI_STYLE_CLASSIC to TopicPostViewModel.ACTION_NEW, Constants.UI_STYLE_MIUIX to PostParam.ACTION_REPLY)
            .forEach { (style, action) ->
                withSettings(style, predictiveBack = false) {
                    launchPost(action, if (action == PostParam.ACTION_REPLY) "123456" else null) { activity ->
                        waitForImeVisible(activity, "$style/$action")
                        enterDraftText(activity, action)
                        assertTrue("[$style] Toolbar back button not found", clickByDesc(activity, "返回", "Back"))
                        assertTrue("[$style] Toolbar back should exit immediately", waitFinished(activity))
                    }
                }
            }
    }

    private data class Case(val style: String, val action: String, val tid: String?, val predictiveBack: Boolean)

    private fun edgeSwipeBack(activity: PostActivity) {
        val metrics = activity.resources.displayMetrics
        val y = (metrics.heightPixels * 0.4f).toInt()
        val endX = (metrics.widthPixels * 0.35f).toInt()
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("input swipe 2 $y $endX $y 180").use { pfd ->
                ParcelFileDescriptor.AutoCloseInputStream(pfd).readBytes()
            }
    }

    private fun isImeVisible(activity: PostActivity): Boolean = onMain {
        ViewCompat.getRootWindowInsets(activity.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true
    }

    private fun waitForImeVisible(activity: PostActivity, label: String) {
        assertTrue("[$label] Expected soft keyboard to be visible", waitUntil(3_000L) { isImeVisible(activity) })
    }

    private fun waitFinished(activity: PostActivity): Boolean =
        waitUntil(2_500L) { onMain { activity.isFinishing || activity.isDestroyed } }

    private fun enterDraftText(activity: PostActivity, action: String) = onMain {
        if (action == TopicPostViewModel.ACTION_NEW) {
            findSemanticsNode(activity.window.decorView, merged = false) {
                it.config.getOrNull(SemanticsActions.SetText) != null
            }?.config?.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString("测试标题"))
        }
        findView(activity.window.decorView, InlineMediaEditText::class.java)?.setText("测试正文内容")
    }

    private fun clickByDesc(activity: PostActivity, vararg descriptions: String): Boolean = onMain {
        val node = findSemanticsNode(activity.window.decorView, merged = true) { candidate ->
            candidate.config.getOrNull(SemanticsProperties.ContentDescription)
                ?.any { d -> descriptions.any { d.equals(it, ignoreCase = true) } } == true &&
                candidate.config.getOrNull(SemanticsActions.OnClick) != null
        }
        node?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true
    }

    private fun launchPost(action: String, tid: String?, verify: (PostActivity) -> Unit) {
        val intent = Intent(InstrumentationRegistry.getInstrumentation().targetContext, PostActivity::class.java).apply {
            putExtra(ParamKey.KEY_ACTION, action)
            putExtra(ParamKey.KEY_FID, -7)
            if (tid != null) putExtra(ParamKey.KEY_TID, tid)
        }
        ActivityScenario.launch(SettingsActivity::class.java).use { hostScenario ->
            var launched: PostActivity? = null
            hostScenario.onActivity { it.startActivity(intent) }
            waitUntil(3_000L) {
                launched = onMain {
                    ActivityLifecycleMonitorRegistry.getInstance()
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
                onMain { if (!activity.isFinishing && !activity.isDestroyed) activity.finish() }
            }
        }
    }

    private fun withSettings(style: String, predictiveBack: Boolean, block: () -> Unit) {
        val tm = ThemeManager.getInstance()
        val uiStyleField = ThemeManager::class.java.getDeclaredField("mUiStyle").apply { isAccessible = true }
        val miuixField = ThemeManager::class.java.getDeclaredField("mMiuixStyle").apply { isAccessible = true }
        val previous = onMain {
            Triple(uiStyleField.get(tm) as String, miuixField.getBoolean(tm), PredictiveBack.isEnabled()).also {
                uiStyleField.set(tm, style)
                miuixField.setBoolean(tm, style == Constants.UI_STYLE_MIUIX)
                PreferenceUtils.putData(PredictiveBack.KEY, predictiveBack)
            }
        }
        try {
            block()
        } finally {
            onMain {
                uiStyleField.set(tm, previous.first)
                miuixField.setBoolean(tm, previous.second)
                PreferenceUtils.putData(PredictiveBack.KEY, previous.third)
            }
        }
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Any? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result = block() }
        @Suppress("UNCHECKED_CAST")
        return result as T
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

    private fun findSemanticsNode(root: View, merged: Boolean, predicate: (SemanticsNode) -> Boolean): SemanticsNode? {
        val composeRoot = findView(root, ViewRootForTest::class.java) ?: return null
        val start = if (merged) composeRoot.semanticsOwner.rootSemanticsNode else composeRoot.semanticsOwner.unmergedRootSemanticsNode
        fun walk(node: SemanticsNode): SemanticsNode? {
            if (predicate(node)) return node
            for (child in node.children) walk(child)?.let { return it }
            return null
        }
        return walk(start)
    }
}
