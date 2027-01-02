package gov.anzong.androidnga.activity.compose.filter

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.expressive.ExpressiveTheme
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.miuix.dialogNodes
import gov.anzong.androidnga.ui.miuix.drawDialogs
import com.justwent.androidnga.bu.UserManager
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import sp.phone.common.User
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w360dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FilterRulesUiTest {
    private enum class Style { Classic, Expressive, Miuix, Glass }

    private fun show(style: Style, vm: FilterWordViewModel, check: MiuixComposeTestWindow.() -> Unit) {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            MiuixComposeTestWindow(controller.get()).use { host ->
                host.setContent {
                    when (style) {
                        Style.Classic -> ClassicTheme(previewIndex = 0) { FilterRulesPage(vm) }
                        Style.Expressive -> ExpressiveTheme(dynamicColor = false) { FilterRulesPage(vm) }
                        else -> NgaMiuixTheme(glassControls = style == Style.Glass) {
                            MiuixPage(title = "屏蔽规则", largeTitle = false) { FilterRulesPage(vm, it) }
                        }
                    }
                }
                host.drawDialogs()
                host.check()
            }
        }
    }

    private fun visible() = dialogNodes().map { it.second }.filter { !it.boundsInWindow.isEmpty }
    private fun nodes(value: String) = visible().filter { n ->
        n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == value } == true ||
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(value) == true
    }
    private fun action(value: String): SemanticsNode = nodes(value).single { it.config.contains(SemanticsActions.OnClick) }
    private fun MiuixComposeTestWindow.click(value: String) {
        assertTrue(value, action(value).config[SemanticsActions.OnClick].action!!.invoke())
        drawDialogs(48)
    }
    private fun fields() = visible().filter { it.config.contains(SemanticsActions.SetText) }.sortedBy { it.boundsInWindow.top }
    private fun MiuixComposeTestWindow.enter(text: String, index: Int = 0) {
        assertTrue(fields()[index].config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text)))
        drawDialogs(8)
    }
    private fun MiuixComposeTestWindow.awaitText(value: String) {
        repeat(120) {
            if (nodes(value).isNotEmpty()) return
            drawDialogs(2)
        }
        error("Missing $value")
    }

    @Test fun localAndWebsiteRulesAreSeparateFromTheKindPicker() {
        for (style in Style.entries) {
            val store = FilterStoreEngine()
            show(style, FilterWordViewModel(store)) {
                assertTrue("Missing local scope", nodes("本机规则").isNotEmpty())
                assertTrue("Missing website scope", nodes("官网规则").isNotEmpty())
                assertTrue("Missing first-run guidance", nodes("还没有屏蔽用户").isNotEmpty())
                click("新增")
                assertEquals(2, fields().size)
                enter("123/夏/夜")
                assertEquals("夏/夜", fields().last().config[SemanticsProperties.EditableText].text)
                click("保存")
                assertTrue(store.filterUserById("123"))
                assertTrue(nodes("UID 123").isNotEmpty())
                click("新增")
                enter("123/重复")
                click("保存")
                assertTrue(nodes("已屏蔽这个 UID").isNotEmpty())
                assertEquals(2, fields().size)
                click("取消")
                click("移除“夏/夜”")
                click("取消")
                assertTrue(store.filterUserById("123"))
                click("移除“夏/夜”")
                click("移除")
                assertTrue(store.userFilterList.isEmpty())
            }
        }
    }

    @Test fun searchSelectionIsScopedAndRegexCanBeFixedInPlace() {
        for (style in Style.entries) {
            val store = FilterStoreEngine(
                initialUsers = listOf(User("88", "Alpha"), User("89", "Alpha"), User("90", "Beta")),
                initialWords = listOf(FilterKeyword("旧")),
            )
            show(style, FilterWordViewModel(store)) {
                click("搜索规则")
                enter("89")
                assertTrue(nodes("UID 88").isEmpty())
                assertTrue(nodes("UID 89").isNotEmpty())
                enter("none")
                assertTrue(nodes("没有匹配的规则").isNotEmpty())
                enter("alpha")
                assertTrue(action("UID 89").config[SemanticsActions.OnLongClick].action!!.invoke())
                drawDialogs()
                click("全选")
                click("移除 (2)")
                click("移除")
                assertEquals(listOf("90"), store.userFilterList.map { it.userId })
                click("取消")
                click("关键词 1")
                click("旧")
                enter("[")
                click("保存")
                assertTrue(store.filterWord("旧"))
                assertEquals("[", fields().single().config[SemanticsProperties.EditableText].text)
                enter("^剧透")
                click("保存")
                assertFalse(store.filterWord("旧"))
                assertTrue(store.filterWord("剧透预警"))
                assertTrue(nodes("正则表达式").isNotEmpty())
            }
        }
    }

    @Test fun websiteIsReadOnlyAndDoesNotLeakRulesAcrossAccounts() {
        val accounts = MutableStateFlow(UserManager.AccountState(emptyList(), 0))
        val calls = AtomicInteger()
        val vm = FilterWordViewModel(FilterStoreEngine(), accounts = { accounts }) {
            if (calls.incrementAndGet() == 1) Result.failure(IllegalStateException())
            else Result.success(listOf("17/冬/雪", "18") to listOf("攻略"))
        }
        show(Style.Glass, vm) {
            assertEquals(0, calls.get())
            click("官网规则")
            awaitText("登录后可查看官网规则")
            assertEquals(0, calls.get())
            accounts.value = UserManager.AccountState(listOf(User("2", "示例")), 0, 1)
            awaitText("暂时无法读取官网规则")
            click("重试")
            awaitText("冬/雪")
            assertTrue(nodes("UID 18").isNotEmpty())
            assertTrue(nodes("批量管理").isEmpty() && nodes("新增").isEmpty())
            click("关键词 1")
            assertFalse(nodes("攻略").single().config.contains(SemanticsActions.OnClick))
            click("刷新官网规则")
            awaitText("攻略")
            assertEquals(3, calls.get())
            accounts.value = UserManager.AccountState(emptyList(), 0, 2)
            awaitText("登录后可查看官网规则")
            assertTrue(nodes("攻略").isEmpty())
        }
    }

    @Test fun restoreActiveDraftButNotAnEditorAlreadyDismissed() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        val store = FilterStoreEngine()
        val vm = FilterWordViewModel(store)
        val mounted = mutableStateOf(true)
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                window.setContent {
                    val holder = rememberSaveableStateHolder()
                    if (mounted.value) holder.SaveableStateProvider("rules") {
                        NgaMiuixTheme(glassControls = true) {
                            MiuixPage(title = "屏蔽规则", largeTitle = false) { FilterRulesPage(vm, it) }
                        }
                    }
                }
                fun remount() {
                    mounted.value = false
                    window.drawDialogs(6)
                    mounted.value = true
                    window.drawDialogs()
                }
                window.drawDialogs()
                window.click("新增")
                window.enter("340/夏夜")
                remount()
                assertEquals(listOf("340", "夏夜"), fields().map { it.config[SemanticsProperties.EditableText].text })
                val staleSave = action("保存").config[SemanticsActions.OnClick].action!!
                assertTrue(action("取消").config[SemanticsActions.OnClick].action!!.invoke())
                staleSave()
                window.drawDialogs(1)
                remount()
                assertTrue(store.userFilterList.isEmpty())
                assertTrue("Closing an editor must not restore the old draft", fields().isEmpty())
            }
        }
    }
}
