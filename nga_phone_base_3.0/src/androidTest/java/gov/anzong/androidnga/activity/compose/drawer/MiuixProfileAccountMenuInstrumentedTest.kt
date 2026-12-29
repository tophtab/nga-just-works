package gov.anzong.androidnga.activity.compose.drawer

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import gov.anzong.androidnga.ui.post.TopicPostScreen
import gov.anzong.androidnga.ui.post.TopicPostUiState
import gov.anzong.androidnga.ui.post.TopicPostViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.common.User
import sp.phone.param.PostParam
import top.yukonga.miuix.kmp.basic.Scaffold
import java.util.concurrent.atomic.AtomicInteger

/**
 * Exercises the real parameter-only menu and its native popup windows, without UserManager.
 * The Row is an isolated component host, NOT evidence for the complete profile/card layout.
 * Device execution requires separate authorization; compilation belongs to the build owner.
 * Click helpers invoke actual public semantics actions; outside/back use native window input.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class MiuixProfileAccountMenuInstrumentedTest {
    @Test fun emptyAccountsExposeDirectLoginAndDispatchExactlyOnce() {
        val logins = AtomicInteger()
        val switches = AtomicInteger()
        withMenu(MenuState(onLogin = { logins.incrementAndGet() }, onSwitch = { switches.incrementAndGet() })) { _, _ ->
            onMain {
                assertFalse("No account rows for an empty list", nodes().any { n ->
                    n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith("切换到") }
                })
                assertNull("No account-switch icon when there are no accounts", node(SWITCH))
                assertEquals("Direct login button is visible once", 1, nodes().count { it.hasLabel(DIRECT_LOGIN) })
                click(DIRECT_LOGIN)
            }
            assertEquals(1, logins.get())
            assertEquals(0, switches.get())
        }
    }

    @Test fun existingAccountsMarkCurrentSelectionAndSwitchToIndexOneExactlyOnce() {
        val accounts = accounts()
        val switches = AtomicInteger()
        val selected = AtomicInteger(-1)
        val logins = AtomicInteger()
        withMenu(MenuState(users = accounts, onSwitch = { selected.set(it); switches.incrementAndGet() },
            onLogin = { logins.incrementAndGet() })) { _, _ ->
            openMenu()
            onMain {
                val glass = nodes().any { it.config.getOrNull(SemanticsProperties.TestTag) == "miuix_glass_popup" }
                assertSelected(label(accounts[0]), true)
                assertSelected(label(accounts[1]), false)
                assertSelected(LOGIN, false)
                assertTrue("Login remains the final row", requireNotNull(node(LOGIN)).boundsInWindow.top >=
                    requireNotNull(node(label(accounts[1]))).boundsInWindow.bottom)
                click(label(accounts[1]))
                if (glass) assertEquals("Changing the owner would cut off the exit animation", 0, switches.get())
            }
            await { node(LOGIN) == null && switches.get() > 0 }
            assertEquals(1, selected.get())
            assertEquals(1, switches.get())
            assertEquals(0, logins.get())
        }
    }

    @Test fun loginWithExistingAccountsDoesNotDispatchAnAccountIndex() {
        val logins = AtomicInteger()
        val switches = AtomicInteger()
        withMenu(MenuState(users = accounts(), onLogin = { logins.incrementAndGet() },
            onSwitch = { switches.incrementAndGet() })) { _, _ ->
            openMenu()
            onMain { click(LOGIN) }
            await { node(LOGIN) == null && logins.get() > 0 }
            assertEquals(1, logins.get())
            assertEquals(0, switches.get())
        }
    }

    @Test fun disabledMenuHasNoEnabledClickTargetOrPopup() {
        val calls = AtomicInteger()
        withMenu(MenuState(users = accounts(), enabled = false, onLogin = { calls.incrementAndGet() },
            onSwitch = { calls.incrementAndGet() })) { _, _ ->
            onMain {
                val icon = node(SWITCH)
                assertTrue("Inactive control is absent, disabled, or has no click action", icon == null ||
                    ancestors(icon).any { it.config.contains(SemanticsProperties.Disabled) } ||
                    ancestors(icon).none { it.config.getOrNull(SemanticsActions.OnClick) != null })
                assertNull(node(LOGIN))
                assertFalse(nodes().any { it.hasLabel(label(accounts()[0])) })
            }
            assertEquals(0, calls.get())
        }
    }

    @Test fun disablingOpenMenuDismissesAndReopeningUsesLatestAccountsSelectionAndCallbacks() {
        val oldCalls = AtomicInteger()
        val newLogins = AtomicInteger()
        val newSwitches = AtomicInteger()
        val selected = AtomicInteger(-1)
        val oldAccounts = accounts()
        val replacement = listOf(User("2001", "更新甲"), User("2002", "更新乙"))
        withMenu(MenuState(users = oldAccounts, onLogin = { oldCalls.incrementAndGet() },
            onSwitch = { oldCalls.incrementAndGet() })) { state, _ ->
            openMenu()
            onMain {
                state.value = state.value.copy(enabled = false, users = replacement, activeIndex = 1,
                    onLogin = { newLogins.incrementAndGet() },
                    onSwitch = { selected.set(it); newSwitches.incrementAndGet() })
            }
            await { node(LOGIN) == null }
            onMain { state.value = state.value.copy(enabled = true) }
            await { node(SWITCH)?.let { icon ->
                ancestors(icon).none { it.config.contains(SemanticsProperties.Disabled) }
            } == true }
            onMain { assertNull("Re-enabling must not resurrect the old open state", node(LOGIN)) }
            openMenu()
            onMain {
                assertNull(node(label(oldAccounts[0])))
                assertNull(node(label(oldAccounts[1])))
                assertSelected(label(replacement[0]), false)
                assertSelected(label(replacement[1]), true)
                click(label(replacement[0]))
            }
            await { node(LOGIN) == null && newSwitches.get() > 0 }
            assertEquals(0, selected.get())
            assertEquals(1, newSwitches.get())
            openMenu()
            onMain { click(LOGIN) }
            await { node(LOGIN) == null && newLogins.get() > 0 }
            assertEquals(1, newLogins.get())
            assertEquals("Neither old callback can survive parameter replacement", 0, oldCalls.get())
        }
    }

    @Test fun backAndOutsideDismissWithoutCallbacksAndAllowReopening() {
        val calls = AtomicInteger()
        withMenu(MenuState(users = accounts(), onLogin = { calls.incrementAndGet() },
            onSwitch = { calls.incrementAndGet() })) { _, activity ->
            openMenu()
            assertTrue(InstrumentationRegistry.getInstrumentation().uiAutomation
                .performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
            await { node(LOGIN) == null }
            onMain {
                assertFalse("Back dismisses the popup, not its host", activity.isFinishing)
                assertNotNull(node(SWITCH))
            }
            openMenu()
            var x = 0f
            var y = 0f
            onMain {
                val content = activity.findViewById<View>(android.R.id.content)
                val location = IntArray(2)
                content.getLocationOnScreen(location)
                // The fixture anchors the menu at the top; this is inside the content, at its bottom.
                x = location[0] + content.width / 2f
                y = location[1] + content.height - 24f
            }
            val down = SystemClock.uptimeMillis()
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            for ((action, time) in listOf(MotionEvent.ACTION_DOWN to down, MotionEvent.ACTION_UP to down + 20)) {
                val event = MotionEvent.obtain(down, time, action, x, y, 0)
                try { instrumentation.sendPointerSync(event) } finally { event.recycle() }
            }
            await { node(LOGIN) == null }
            assertEquals(0, calls.get())
            openMenu()
            onMain { assertNotNull(node(label(accounts()[1]))) }
        }
    }

    @Test fun newPostAndReplyRevealTheSameSelectedAccountAndLoginInOneTap() {
        for (action in listOf(TopicPostViewModel.ACTION_NEW, PostParam.ACTION_REPLY)) {
            val selected = AtomicInteger(-1)
            val logins = AtomicInteger()
            val users = accounts()
            val initial = MenuState(users = users.take(1), onSwitch = selected::set, onLogin = { logins.incrementAndGet() })
            withMenu(initial, postAction = action) { state, _, _ ->
                openMenu()
                onMain {
                    assertNull("No intermediate overflow menu in the editor", node("更多选项"))
                    assertSelected(label(users.first()), true)
                    click(LOGIN)
                }
                await { node(LOGIN) == null && logins.get() > 0 }
                assertEquals(1, logins.get())
                assertEquals(-1, selected.get())

                onMain { state.value = state.value.copy(users = users) }
                openMenu()
                await { node(label(users[1])) != null }
                onMain { click(label(users[1])) }
                await { node(LOGIN) == null && selected.get() >= 0 }
                assertEquals(1, selected.get())
                onMain { state.value = state.value.copy(activeIndex = selected.get()) }
                openMenu()
                await { node(label(users[1])) != null }
                onMain {
                    assertSelected(label(users.first()), false)
                    assertSelected(label(users[1]), true)
                }
            }
        }
    }

    @Test fun stoppedHostRejectsRetainedPopupActionsAndDoesNotReopenOnStart() {
        val calls = AtomicInteger()
        val users = accounts()
        val initial = MenuState(users = users, onSwitch = { calls.incrementAndGet() }, onLogin = { calls.incrementAndGet() })
        withMenu(initial, postAction = null) { _, _, scenario ->
            openMenu()
            var retained: (() -> Boolean)? = null
            onMain { retained = clickAction(label(users[1])) }
            scenario.moveToState(Lifecycle.State.CREATED)
            onMain { requireNotNull(retained).invoke() }
            assertEquals(0, calls.get())
            scenario.moveToState(Lifecycle.State.RESUMED)
            await { node(SWITCH) != null && node(LOGIN) == null }
            openMenu()
            onMain { click(label(users[1])) }
            assertEquals(1, calls.get())
        }
    }

    private data class MenuState(
        val users: List<User> = emptyList(),
        val activeIndex: Int = 0,
        val enabled: Boolean = true,
        val onSwitch: (Int) -> Unit = {},
        val onLogin: () -> Unit = {},
    )

    private fun withMenu(initial: MenuState, verify: (MutableState<MenuState>, ReaderFixtureActivity) -> Unit) =
        withMenu(initial, postAction = null) { state, activity, _ -> verify(state, activity) }

    private fun withMenu(
        initial: MenuState,
        postAction: String?,
        verify: (MutableState<MenuState>, ReaderFixtureActivity, ActivityScenario<ReaderFixtureActivity>) -> Unit,
    ) {
        val state = mutableStateOf(initial)
        val accounts = MutableStateFlow(UserManager.AccountState(initial.users, initial.activeIndex))
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            var activity: ReaderFixtureActivity? = null
            scenario.onActivity { owner ->
                activity = owner
                val host = ComposeView(owner).apply {
                    setContent {
                        val current = state.value
                        SideEffect { accounts.value = UserManager.AccountState(current.users, current.activeIndex) }
                        val menu: @Composable () -> Unit = {
                            MiuixAccountMenu(accountStates = accounts, enabled = current.enabled,
                                onSwitch = { _, index -> current.onSwitch(index) }, onLogin = current.onLogin)
                        }
                        if (postAction == null) {
                            NgaMiuixTheme {
                                Scaffold { padding ->
                                    Row(Modifier.fillMaxWidth().padding(padding), horizontalArrangement = Arrangement.End) { menu() }
                                }
                            }
                        } else {
                            TopicPostScreen(
                                state = TopicPostUiState(action = postAction, isMiuixStyle = true,
                                    title = "draft title", body = TextFieldValue("draft body")),
                                onBack = {}, onSubmit = {}, onTitleChange = {}, onBodyChange = {},
                                onTransformBody = {}, onInsertSnippet = {}, onSelectCategory = {}, onRetryCategories = {},
                                onToggleAnonymous = {}, onTogglePanel = {}, onClosePanel = {}, onSelectAccount = {},
                                onSetWysiwyg = {},
                                onPickImage = {}, onInsertAttachment = {}, accountAction = menu,
                            )
                        }
                    }
                }
                // ComponentActivity installs lifecycle/saved-state/navigation owners on the decor.
                owner.setContentView(host)
            }
            await { nodes().any { it.boundsInWindow.width > 0f && it.boundsInWindow.height > 0f } }
            verify(state, requireNotNull(activity), scenario)
        }
    }

    private fun openMenu() {
        await { node(SWITCH) != null }
        onMain { click(SWITCH) }
        await { node(LOGIN) != null }
    }

    private fun accounts() = listOf(User("1001", "测试甲"), User("1002", "测试乙"))
    private fun label(user: User) = "切换到 ${accountLabel(user)}"
    private fun SemanticsNode.hasLabel(label: String) =
        config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
            config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(label)
    private fun node(label: String) = nodes().firstOrNull { it.hasLabel(label) }
    private fun ancestors(node: SemanticsNode): Sequence<SemanticsNode> = generateSequence(node) { it.parent }

    private fun click(label: String) {
        assertTrue(clickAction(label).invoke())
    }

    private fun clickAction(label: String): () -> Boolean {
        val owner = ancestors(requireNotNull(node(label)) { "Missing menu control: $label" }).firstOrNull {
            it.config.getOrNull(SemanticsActions.OnClick) != null
        }
        assertNotNull("Real clickable semantics owner: $label", owner)
        assertFalse(requireNotNull(owner).config.contains(SemanticsProperties.Disabled))
        return requireNotNull(owner.config.getOrNull(SemanticsActions.OnClick)?.action)
    }

    private fun assertSelected(label: String, selected: Boolean) {
        val values = ancestors(requireNotNull(node(label))).mapNotNull {
            it.config.getOrNull(SemanticsProperties.Selected)
        }.toList()
        if (selected) assertTrue("Current account exposes selected semantics: $label", values.contains(true))
        else assertFalse("Other accounts/login must not be selected: $label", values.contains(true))
    }

    /** Public native roots include WindowListPopup; no reflective Compose node discovery. Main thread only. */
    private fun nodes(): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun collect(node: SemanticsNode) { result.add(node); node.children.forEach(::collect) }
        fun visit(view: View) {
            if (view is ViewRootForTest) collect(view.semanticsOwner.unmergedRootSemanticsNode)
            if (view is ViewGroup) for (index in 0 until view.childCount) visit(view.getChildAt(index))
        }
        WindowInspector.getGlobalWindowViews().forEach(::visit)
        return result.distinctBy { it.id }
    }

    private fun onMain(action: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(action)

    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        do {
            var ready = false
            onMain { ready = condition() }
            if (ready) return
            SystemClock.sleep(16)
        } while (SystemClock.uptimeMillis() < deadline)
        onMain { assertTrue("Timed out waiting for the actual native menu state", condition()) }
    }

    private companion object {
        const val SWITCH = "切换账号"
        const val LOGIN = "登录账号"
        const val DIRECT_LOGIN = "登录"
    }
}
