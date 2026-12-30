package gov.anzong.androidnga.activity.compose.drawer

import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Card
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import java.util.concurrent.atomic.AtomicInteger

/**
 * Real production composables in a local 320dp LazyColumn item, not a resized native task.
 * Raw positionInRoot + size deliberately retain the item's full measured height, including
 * content below the viewport; neither clipped AX bounds nor synthetic heights are used.
 * Dark/light and 2f font scale are composition-only controls, not device/theme-preference edits.
 * Compile/device execution belongs to the build owner. No profile loader or account actions run.
 */
@RunWith(AndroidJUnit4::class)
class MiuixProfileCompactContentInstrumentedTest {
    @Test fun lightInfoKeepsAllNineFieldsInEqualDisjointColumnsWithFullLongEmail() {
        verifyInfo(dark = false, fontScale = 1f, details = details(mutedTime = "本地禁言期限", ipLocation = null))
    }

    @Test fun darkDoubleFontInfoWrapsWithoutLosingLabelsOrOptionalFieldOrder() {
        verifyInfo(dark = true, fontScale = 2f, details = details(mutedTime = null, ipLocation = "本地测试地域"))
    }

    @Test fun actionGridKeepsEightIndependentSemanticClicksAndHalfWidthOddTail() {
        val titles = listOf("AI 资料总结", "屏蔽此用户", "搜索主题", "搜索回复", "修改头像", "用浏览器打开", "复制链接", "刷新个人资料")
        for ((dark, fontScale) in listOf(false to 1f, true to 2f)) {
            val calls = List(titles.size) { AtomicInteger() }
            val entries = titles.mapIndexed { index, title ->
                MiuixDrawerEntry(action = MiuixMyProfileActionFence.Action.entries[index], title = title, icon = NgaSymbolIcons.Info, onClick = { calls[index].incrementAndGet() })
            }
            val shown = mutableStateOf(entries)
            withFixture(dark, fontScale, content = { MiuixMyProfileActionGrid(entries = shown.value) }) { root, density ->
                var firstWidth = 0f
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    val all = rawSemanticsNodes(root)
                    assertTwoColumns(all, ACTION, ACTION_ROW, titles.size)
                    val owners = titles.indices.map { index -> clickable(tagged(all, "$ACTION$index")) }
                    assertEquals("Each button has its own native click owner", titles.size, owners.map { it.id }.distinct().size)
                    firstWidth = bounds(tagged(all, "${ACTION}0")).width()
                    titles.indices.forEach { index ->
                        val button = tagged(all, "$ACTION$index")
                        val owner = owners[index]
                        assertInside(bounds(tagged(all, "$ACTION_ROW${index / 2}")), bounds(owner))
                        for (target in listOf(button, owner)) {
                            assertTrue("Action $index retains raw 48dp width", target.size.width >= 48f * density - TOLERANCE)
                            assertTrue("Action $index retains raw 48dp height", target.size.height >= 48f * density - TOLERANCE)
                        }
                        val text = textNode(button)
                        assertInside(bounds(button), bounds(text))
                        assertFullText(text, label = titles[index], value = titles[index])
                        // Invoke the actual SemanticsActions.OnClick owner, NOT a touchscreen tap.
                        assertTrue(requireNotNull(owner.config.getOrNull(SemanticsActions.OnClick)?.action).invoke())
                        assertEquals("Only the intended closure fires, once per semantic click",
                            titles.indices.map { if (it <= index) 1 else 0 }, calls.map { it.get() })
                    }
                    shown.value = entries.take(7)
                }
                await { rawSemanticsNodes(root).count { it.tag()?.matches(Regex("${ACTION}\\d+")) == true } == 7 }
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    val all = rawSemanticsNodes(root)
                    assertTwoColumns(all, ACTION, ACTION_ROW, 7)
                    assertEquals("Odd tail reserves the other column instead of stretching", firstWidth,
                        bounds(tagged(all, "${ACTION}6")).width(), TOLERANCE)
                    assertEquals("Layout-only removal cannot dispatch callbacks", List(titles.size) { 1 }, calls.map { it.get() })
                    shown.value = emptyList()
                }
                await { rawSemanticsNodes(root).none { it.tag()?.startsWith(ACTION) == true } }
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    val all = rawSemanticsNodes(root)
                    assertFalse("Empty entries emit neither action nodes nor rows", all.any { it.tag()?.startsWith(ACTION) == true })
                    assertFalse("Empty grid has no surviving click owner", all.any { it.config.getOrNull(SemanticsActions.OnClick) != null })
                    assertEquals(List(titles.size) { 1 }, calls.map { it.get() })
                }
            }
        }
    }

    private fun verifyInfo(dark: Boolean, fontScale: Float, details: MiuixMyProfileDetails) {
        val labels = listOf("邮箱", "电话", "用户组", "发帖数", "金钱", "账号状态", "注册时间", "IP 属地") +
            if (details.mutedTime != null) listOf("禁言时间") else emptyList()
        val values = listOf(details.email, details.phone, details.group, details.postCount, details.moneyLabel,
            details.status, details.registeredAt, details.ipLocation?.takeIf(String::isNotBlank) ?: "暂无资料") +
            listOfNotNull(details.mutedTime)
        withFixture(dark, fontScale, content = { MiuixMyProfileInfo(details = details) }) { root, _ ->
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val all = rawSemanticsNodes(root)
                assertTwoColumns(all, FIELD, INFO_ROW, labels.size)
                labels.indices.forEach { index ->
                    val field = tagged(all, "$FIELD$index")
                    val text = textNode(field)
                    assertInside(bounds(field), bounds(text))
                    assertFullText(text, labels[index], values[index])
                }
                assertTrue("Extremely long email really exercises native multiline layout",
                    textLayout(textNode(tagged(all, "${FIELD}0"))).lineCount > 1)
                assertTrue("Fields 0 and 2 belong to different vertically ordered rows",
                    bounds(tagged(all, "${FIELD}2")).top >= bounds(tagged(all, "${INFO_ROW}0")).bottom - TOLERANCE)
                assertInside(bounds(tagged(all, CARD)), bounds(tagged(all, "$INFO_ROW${(labels.size - 1) / 2}")))
            }
        }
    }

    private fun details(mutedTime: String?, ipLocation: String?) = MiuixMyProfileDetails(
        uid = "123", name = "本地组件资料", avatarUrl = null, group = "本地测试用户组", postCount = "12345",
        registeredAt = "2020-01-02 03:04", fame = "0", status = "本地账号状态", signature = "",
        email = "profile.compact.native.geometry.".repeat(5) + "long-email@example.invalid",
        phone = "本地测试电话", money = "12345", ipLocation = ipLocation, mutedTime = mutedTime,
    )

    private fun withFixture(
        dark: Boolean,
        fontScale: Float,
        content: @Composable () -> Unit,
        verify: (ComposeView, Float) -> Unit,
    ) {
        var host: ComposeView? = null
        var density = 0f
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                host = ComposeView(activity).apply {
                    setContent {
                        density = LocalDensity.current.density
                        NgaMiuixTheme {
                            // NgaMiuixTheme follows app-owned night state; override only this fixture
                            // subtree with its public controller rather than writing that app state.
                            val controller = remember(dark) { ThemeController(if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light) }
                            MiuixTheme(controller = controller) {
                                CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                                    LazyColumn(Modifier.width(320.dp).fillMaxHeight().testTag(FIXTURE)) {
                                        item(key = "controlled-profile-components") {
                                            Card(Modifier.fillMaxWidth().testTag(CARD)) { content() }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(host)
            }
            val root = requireNotNull(host)
            await { rawSemanticsNodes(root).any { it.tag() == FIXTURE && it.size.width > 0 && it.size.height > 0 } }
            var measuredWidth = 0f
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                measuredWidth = tagged(rawSemanticsNodes(root), FIXTURE).size.width.toFloat()
            }
            // Raise the JUnit assumption on the test thread, not inside the native UI looper.
            assumeTrue("Native host is too narrow for this controlled 320dp component fixture",
                measuredWidth >= 320f * density - TOLERANCE)
            assertEquals("The component constraint, not the task width, is 320dp", 320f * density,
                measuredWidth, TOLERANCE)
            verify(root, density)
        }
    }

    private fun assertTwoColumns(all: List<SemanticsNode>, cellPrefix: String, rowPrefix: String, count: Int) {
        assertEquals("No omitted/duplicate cells", count, all.count { it.tag()?.matches(Regex("${cellPrefix}\\d+")) == true })
        assertEquals("Exactly two cells per row, except the odd tail", (count + 1) / 2,
            all.count { it.tag()?.matches(Regex("${rowPrefix}\\d+")) == true })
        val width = bounds(tagged(all, "${cellPrefix}0")).width()
        for (index in 0 until count) {
            val cell = bounds(tagged(all, "$cellPrefix$index"))
            val row = bounds(tagged(all, "$rowPrefix${index / 2}"))
            assertTrue("Cell $index has actual positive native dimensions", cell.width() > 0f && cell.height() > 0f)
            assertEquals("Every column, including an odd tail, has equal measured width", width, cell.width(), TOLERANCE)
            assertInside(row, cell)
            if (index % 2 == 0 && index + 1 < count) {
                val other = bounds(tagged(all, "$cellPrefix${index + 1}"))
                assertTrue("Paired cells are horizontally ordered and never overlap", cell.right <= other.left)
                assertTrue("Paired cells occupy the same real row", maxOf(cell.top, other.top) < minOf(cell.bottom, other.bottom))
            }
            if (index % 2 == 0 && index >= 2) {
                val previous = bounds(tagged(all, "$rowPrefix${index / 2 - 1}"))
                assertTrue("Rows grow naturally without vertical overlap", row.top >= previous.bottom - TOLERANCE)
            }
        }
    }

    private fun assertFullText(node: SemanticsNode, label: String, value: String) {
        val result = textLayout(node)
        val full = result.layoutInput.text.text
        assertTrue("Complete label and value remain inline: $label", full.startsWith(label) && full.endsWith(value))
        assertFalse("Native text must wrap, not clip: $label", result.hasVisualOverflow)
        for (line in 0 until result.lineCount) assertFalse("No native ellipsis: $label", result.isLineEllipsized(line))
    }

    private fun textNode(node: SemanticsNode): SemanticsNode = descendants(node).filter {
        it.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null
    }.also { assertEquals("One full annotated text, not split label/value nodes", 1, it.size) }.single()

    private fun textLayout(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        assertTrue(requireNotNull(node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action).invoke(results))
        return results.single()
    }

    private fun clickable(start: SemanticsNode): SemanticsNode {
        var node = start
        while (node.config.getOrNull(SemanticsActions.OnClick) == null && node.parent != null) node = requireNotNull(node.parent)
        assertNotNull("A real button click owner is required", node.config.getOrNull(SemanticsActions.OnClick))
        return node
    }

    private fun SemanticsNode.tag(): String? = config.getOrNull(SemanticsProperties.TestTag)
    private fun tagged(all: List<SemanticsNode>, tag: String): SemanticsNode = all.filter { it.tag() == tag }
        .also { assertEquals("Exactly one native node for $tag", 1, it.size) }.single()

    private fun bounds(node: SemanticsNode): RectF {
        val position = node.positionInRoot
        return RectF(position.x, position.y, position.x + node.size.width, position.y + node.size.height)
    }

    private fun assertInside(outer: RectF, inner: RectF) {
        assertTrue("Raw bounds $inner must fit in $outer", inner.left >= outer.left - TOLERANCE &&
            inner.right <= outer.right + TOLERANCE && inner.top >= outer.top - TOLERANCE && inner.bottom <= outer.bottom + TOLERANCE)
    }

    private fun descendants(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::descendants)
    private fun roots(view: View): List<ViewRootForTest> = buildList {
        if (view is ViewRootForTest) add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) addAll(roots(view.getChildAt(index)))
    }

    private fun rawSemanticsNodes(view: View): List<SemanticsNode> {
        val owners = roots(view)
        if (owners.isEmpty()) return emptyList() // Attachment can still be pending during await.
        assertEquals("Fixture geometry shares one actual Compose root", 1, owners.size)
        return descendants(owners.single().semanticsOwner.unmergedRootSemanticsNode)
    }

    private fun await(ready: () -> Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + 5_000
        do {
            var complete = false
            instrumentation.runOnMainSync { complete = ready() }
            if (complete) return
            SystemClock.sleep(25)
        } while (SystemClock.uptimeMillis() < deadline)
        fail("Native compact-profile fixture did not settle")
    }

    private companion object {
        const val FIXTURE = "profile-compact-controlled-fixture"
        const val CARD = "profile-compact-controlled-card"
        const val FIELD = "miuix_profile_field_"
        const val INFO_ROW = "miuix_profile_info_row_"
        const val ACTION = "miuix_profile_action_"
        const val ACTION_ROW = "miuix_profile_action_row_"
        const val TOLERANCE = 2f
    }
}
