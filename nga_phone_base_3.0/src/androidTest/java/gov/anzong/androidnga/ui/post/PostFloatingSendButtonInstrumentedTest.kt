package gov.anzong.androidnga.ui.post

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ComposeView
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
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.common.Constants
import sp.phone.param.ParamKey
import sp.phone.param.PostParam
import sp.phone.theme.ThemeManager
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class PostFloatingSendButtonInstrumentedTest {

    @Test
    fun sendButtonIsFloatingAboveBottomBarAcrossAllStylesAndActions() {
        withFloatingSendButtonPreference(null) {
            verifySendButtonLayout(expectFloating = true)
        }
    }

    @Test
    fun sendButtonRestoresToTopBarWhenFloatingDisabledAcrossAllStylesAndActions() {
        withFloatingSendButtonPreference(false) {
            verifySendButtonLayout(expectFloating = false)
        }
    }

    @Test
    fun realTapOnFloatingSendButtonTriggersSubmitAndBlocksWhileSending() {
        verifyRealTapAndSendingState(isFloatingSendButton = true)
    }

    @Test
    fun realTapOnTopBarSendButtonTriggersSubmitAndBlocksWhileSending() {
        verifyRealTapAndSendingState(isFloatingSendButton = false)
    }

    private fun verifySendButtonLayout(expectFloating: Boolean) {
        val styles = listOf(
            Constants.UI_STYLE_MIUIX to "添加表情",
            Constants.UI_STYLE_CLASSIC to "表情",
            Constants.UI_STYLE_EXPRESSIVE to "表情",
        )
        val actions = listOf(
            TopicPostViewModel.ACTION_NEW to null,
            PostParam.ACTION_REPLY to "123456",
        )
        styles.forEach { (style, emoticonDesc) ->
            actions.forEach { (action, tid) ->
                withUiStyle(style) {
                    launchPost(action, tid) { activity ->
                        waitUntil(3_000L) {
                            onMain {
                                val decor = activity.window.decorView
                                val imeVisible = ViewCompat.getRootWindowInsets(decor)
                                    ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                                imeVisible && findAllNodesByDesc(decor, "发送").isNotEmpty()
                            }
                        }
                        val snapshot = onMain {
                            val decor = activity.window.decorView
                            val sendNodes = findAllNodesByDesc(decor, "发送")
                            val backNode = findAllNodesByDesc(decor, "返回", "Back").firstOrNull()
                            val emoticonNode = findAllNodesByDesc(decor, emoticonDesc).firstOrNull()
                            LayoutSnapshot(
                                sendBounds = sendNodes.map { it.boundsInWindow },
                                backBounds = backNode?.boundsInWindow,
                                emoticonBounds = emoticonNode?.boundsInWindow,
                                decorWidth = decor.width,
                                density = activity.resources.displayMetrics.density,
                            )
                        }
                        val label = "$style/$action/floating=$expectFloating"
                        assertEquals("[$label] Expected exactly one send button", 1, snapshot.sendBounds.size)
                        val send = snapshot.sendBounds.single()
                        val back = requireNotNull(snapshot.backBounds) { "[$label] Back button not found" }
                        val emoticon = requireNotNull(snapshot.emoticonBounds) { "[$label] Bottom toolbar button not found" }
                        if (expectFloating) {
                            val minFabPx = 56f * snapshot.density - 2f
                            assertTrue("[$label] Send button must not sit in top bar: send=$send back=$back", send.top > back.bottom)
                            assertTrue("[$label] Send button must sit above bottom toolbar: send=$send bar=$emoticon", send.bottom <= emoticon.top + 2f)
                            assertTrue("[$label] Send button must align toward trailing edge: send=$send width=${snapshot.decorWidth}", send.right > snapshot.decorWidth * 0.7f)
                            assertTrue("[$label] Send button width must match FAB size: ${send.width}px < ${minFabPx}px", send.width >= minFabPx)
                            assertTrue("[$label] Send button height must match FAB size: ${send.height}px < ${minFabPx}px", send.height >= minFabPx)
                        } else {
                            assertTrue("[$label] Restored send button must sit in top bar: send=$send back=$back", send.top < back.bottom && send.bottom > back.top)
                            assertTrue("[$label] Restored send button must align toward trailing edge: send=$send width=${snapshot.decorWidth}", send.right > snapshot.decorWidth * 0.7f)
                        }
                    }
                }
            }
        }
    }

    private fun verifyRealTapAndSendingState(isFloatingSendButton: Boolean) {
        listOf(true, false).forEach { isMiuix ->
            val submitCount = AtomicInteger(0)
            var uiState by mutableStateOf(
                TopicPostUiState(
                    action = PostParam.ACTION_REPLY,
                    isMiuixStyle = isMiuix,
                    isFloatingSendButton = isFloatingSendButton,
                ),
            )
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContentView(
                        ComposeView(activity).apply {
                            setContent {
                                TopicPostScreen(
                                    state = uiState,
                                    onBack = {},
                                    onSubmit = { submitCount.incrementAndGet() },
                                    onTitleChange = {},
                                    onBodyChange = {},
                                    onTransformBody = {},
                                    onInsertSnippet = {},
                                    onSelectCategory = {},
                                    onRetryCategories = {},
                                    onToggleAnonymous = {},
                                    onTogglePanel = {},
                                    onClosePanel = {},
                                    onSetWysiwyg = { uiState = uiState.copy(isWysiwyg = it) },
                                    onSelectAccount = {},
                                    onPickImage = {},
                                    onInsertAttachment = {},
                                )
                            }
                        },
                    )
                }
                var sendBounds: Rect? = null
                var stableSamples = 0
                waitUntil(4_000L) {
                    var current: Rect? = null
                    var imeVisible = false
                    scenario.onActivity { activity ->
                        val decor = activity.window.decorView
                        imeVisible = ViewCompat.getRootWindowInsets(decor)
                            ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                        current = findAllNodesByDesc(decor, "发送")
                            .firstOrNull()?.boundsInWindow
                    }
                    if (imeVisible && current != null && current!!.width > 0f) {
                        if (current == sendBounds) {
                            stableSamples++
                        } else {
                            sendBounds = current
                            stableSamples = 0
                        }
                        stableSamples >= 3
                    } else {
                        sendBounds = current
                        stableSamples = 0
                        false
                    }
                }
                val label = "miuix=$isMiuix/floating=$isFloatingSendButton"
                val bounds = requireNotNull(sendBounds) { "[$label] Send button not found" }
                tapScreen(bounds.center.x, bounds.center.y)
                assertTrue(
                    "[$label] Real tap on send button should invoke onSubmit",
                    waitUntil(2_000L) { submitCount.get() == 1 },
                )

                scenario.onActivity { uiState = uiState.copy(isSending = true) }
                var sendingBounds: Rect? = null
                waitUntil(2_000L) {
                    scenario.onActivity { activity ->
                        val decor = activity.window.decorView
                        sendingBounds = if (findAllNodesByDesc(decor, "发送").isEmpty()) {
                            findAllNodesByDesc(decor, "正在发送", requireClickable = false).firstOrNull()?.boundsInWindow
                        } else {
                            null
                        }
                    }
                    sendingBounds != null
                }
                assertNotNull("[$label] Sending progress indicator should replace send icon", sendingBounds)
                tapScreen(bounds.center.x, bounds.center.y)
                SystemClock.sleep(300L)
                assertEquals("[$label] Tap while sending must not trigger duplicate submit", 1, submitCount.get())
            }
        }
    }

    private fun withFloatingSendButtonPreference(value: Boolean?, block: () -> Unit) {
        val preferences = PreferenceUtils.getDefaultPreferences()
        val existed = preferences.contains(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON)
        val previousValue = preferences.getBoolean(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON, true)
        onMain {
            val editor = preferences.edit()
            if (value == null) {
                editor.remove(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON)
            } else {
                editor.putBoolean(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON, value)
            }
            assertTrue(editor.commit())
        }
        try {
            block()
        } finally {
            onMain {
                val editor = preferences.edit()
                if (existed) {
                    editor.putBoolean(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON, previousValue)
                } else {
                    editor.remove(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON)
                }
                assertTrue(editor.commit())
            }
        }
    }

    private data class LayoutSnapshot(
        val sendBounds: List<Rect>,
        val backBounds: Rect?,
        val emoticonBounds: Rect?,
        val decorWidth: Int,
        val density: Float,
    )

    private fun tapScreen(x: Float, y: Float) {
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("input tap ${x.roundToInt()} ${y.roundToInt()}").use { pfd ->
                ParcelFileDescriptor.AutoCloseInputStream(pfd).readBytes()
            }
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

    private fun withUiStyle(style: String, block: () -> Unit) {
        val tm = ThemeManager.getInstance()
        val uiStyleField = ThemeManager::class.java.getDeclaredField("mUiStyle").apply { isAccessible = true }
        val miuixField = ThemeManager::class.java.getDeclaredField("mMiuixStyle").apply { isAccessible = true }
        val previous = onMain {
            (uiStyleField.get(tm) as String to miuixField.getBoolean(tm)).also {
                uiStyleField.set(tm, style)
                miuixField.setBoolean(tm, style == Constants.UI_STYLE_MIUIX)
            }
        }
        try {
            block()
        } finally {
            onMain {
                uiStyleField.set(tm, previous.first)
                miuixField.setBoolean(tm, previous.second)
            }
        }
    }

    private fun findAllNodesByDesc(
        root: View,
        vararg descriptions: String,
        requireClickable: Boolean = true,
    ): List<SemanticsNode> {
        val composeRoot = findView(root, ViewRootForTest::class.java) ?: return emptyList()
        val results = ArrayList<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            val matchesDesc = node.config.getOrNull(SemanticsProperties.ContentDescription)
                ?.any { d -> descriptions.any { d.equals(it, ignoreCase = true) } } == true
            val matchesClick = !requireClickable || node.config.getOrNull(SemanticsActions.OnClick) != null
            if (matchesDesc && matchesClick) results.add(node)
            for (child in node.children) walk(child)
        }
        walk(composeRoot.semanticsOwner.rootSemanticsNode)
        return results
    }

    private fun <T> findView(root: View, type: Class<T>): T? {
        if (type.isInstance(root)) return type.cast(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) findView(root.getChildAt(i), type)?.let { return it }
        }
        return null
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
}
