package gov.anzong.androidnga.ui.miuix

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.SavedStateHandle
import gov.anzong.androidnga.activity.compose.MiuixSearchPage
import gov.anzong.androidnga.activity.compose.SearchModel
import gov.anzong.androidnga.activity.compose.SearchViewModel
import gov.anzong.androidnga.activity.compose.SearchViewModel.Companion.SEARCH_MODE_BOARD
import gov.anzong.androidnga.activity.compose.SearchViewModel.Companion.SEARCH_MODE_TOPIC
import gov.anzong.androidnga.activity.compose.SearchViewModel.Companion.SEARCH_MODE_USER
import gov.anzong.androidnga.base.util.ContextUtils
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w390dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixSearchHistoryTest {
    private fun withSearch(check: MiuixComposeTestWindow.(SearchViewModel, List<String>) -> Unit) {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        val saved = SearchModel()
        val old = listOf(SEARCH_MODE_TOPIC, SEARCH_MODE_BOARD, SEARCH_MODE_USER).associateWith(saved::getSearchHistory)
        try {
            old.keys.forEach(saved::clearHistory)
            listOf("相机", "qq", "小米运动健康", "千岛", "微信输入法").forEach { saved.putHistory(SEARCH_MODE_TOPIC, it) }
            saved.putHistory(SEARCH_MODE_BOARD, "qq")
            val model = SearchViewModel(SavedStateHandle())
            val searches = mutableListOf<String>()
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
                MiuixComposeTestWindow(owner.get()).use { window ->
                    window.setContent { MiuixSearchPage(model, {}, { searches += it }) }
                    window.drawFrames(32)
                    window.check(model, searches)
                }
            }
        } finally {
            old.forEach { (mode, before) ->
                saved.clearHistory(mode)
                before.asReversed().forEach { saved.putHistory(mode, it) }
            }
        }
    }

    private fun MiuixComposeTestWindow.labels(label: String) = semantics(true).filter { node ->
        !node.boundsInWindow.isEmpty && node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    }

    private fun MiuixComposeTestWindow.click(label: String, long: Boolean = false) {
        val action = if (long) SemanticsActions.OnLongClick else SemanticsActions.OnClick
        val button = generateSequence(labels(label).first()) { it.parent }.first { it.config.contains(action) }
        assertTrue(button.config[action].action!!.invoke())
        drawFrames(24)
    }

    private fun MiuixComposeTestWindow.deletes(): List<SemanticsNode> = semantics().filter { node ->
        !node.boundsInWindow.isEmpty && node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("删除") == true
    }

    @Test fun hintFollowsTheScopeWhileOptionsAndDraftStillWork() = withSearch { model, searches ->
        assertTrue(labels("搜索").isNotEmpty())
        assertTrue(labels("搜索历史").isNotEmpty())
        assertTrue(labels("清除历史").isNotEmpty())
        assertTrue(labels("搜索选项").isEmpty())
        assertTrue(labels("搜索主题").isNotEmpty())
        assertEquals(true, semantics(true).single { it.config.contains(SemanticsActions.SetText) }
            .config.getOrNull(SemanticsProperties.Focused))
        click("包括正文")
        assertTrue(model.state.value.withContent)
        for ((label, mode) in listOf("板块" to SEARCH_MODE_BOARD, "用户" to SEARCH_MODE_USER, "主题" to SEARCH_MODE_TOPIC)) {
            click(label)
            assertEquals(mode, model.state.value.mode)
            assertTrue(labels("搜索$label").isNotEmpty())
            assertTrue(labels("搜索选项").isEmpty())
            if (mode == SEARCH_MODE_USER) {
                click("用户ID")
                assertEquals(SearchViewModel.SEARCH_MODE_USER_ID, model.state.value.userMode)
            }
        }
        val field = semantics(true).single { it.config.contains(SemanticsActions.SetText) }
        assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("测试")))
        drawFrames(10)
        assertTrue(labels("搜索主题").isEmpty())
        assertEquals("测试", model.state.value.text)
        assertTrue(semantics(true).single { it.config.contains(SemanticsActions.OnImeAction) }
            .config[SemanticsActions.OnImeAction].action!!.invoke())
        assertEquals(listOf("测试"), searches)
    }

    @Test fun oneDeleteAtTheRightOfTheLongPressedWordAndNoCrossScopeLeak() = withSearch { model, searches ->
        assertTrue(deletes().isEmpty())
        click("千岛", long = true)
        assertTrue(deletes().single().boundsInWindow.left >= labels("千岛").single().boundsInWindow.right - 1)
        click("qq", long = true)
        val remove = deletes().single()
        assertTrue(remove.boundsInWindow.left >= labels("qq").single().boundsInWindow.right - 1)
        assertTrue(searches.isEmpty())
        click("板块")
        assertTrue(deletes().isEmpty())
        click("主题")
        assertTrue(deletes().isEmpty())
        click("qq", long = true)
        assertTrue(deletes().single().config[SemanticsActions.OnClick].action!!.invoke())
        drawFrames(18)
        assertTrue(deletes().isEmpty())
        assertTrue(searches.isEmpty())
        assertFalse(model.historyFor(SEARCH_MODE_TOPIC).value.contains("qq"))
        assertFalse(SearchModel().getSearchHistory(SEARCH_MODE_TOPIC).contains("qq"))
        assertEquals(listOf("qq"), model.historyFor(SEARCH_MODE_BOARD).value)
        click("千岛")
        assertEquals(listOf("千岛"), searches)
    }

    @Test fun repeatsMoveToFrontOnlyInTheActiveScope() = withSearch { _, _ ->
        val history = SearchModel()
        history.clearHistory(SEARCH_MODE_TOPIC)
        listOf("A", "B", "A").forEach { history.putHistory(SEARCH_MODE_TOPIC, it) }
        assertEquals(listOf("A", "B"), SearchModel().getSearchHistory(SEARCH_MODE_TOPIC))
        assertEquals(null, history.putHistory(SEARCH_MODE_TOPIC, "A"))
        assertEquals(listOf("qq"), history.getSearchHistory(SEARCH_MODE_BOARD))
        repeat(SearchModel.SEARCH_KEY_MAX_COUNT) { history.putHistory(SEARCH_MODE_TOPIC, "关键词$it") }
        history.putHistory(SEARCH_MODE_TOPIC, "关键词0")
        val kept = history.getSearchHistory(SEARCH_MODE_TOPIC)
        assertEquals("关键词0", kept.first())
        assertEquals(SearchModel.SEARCH_KEY_MAX_COUNT, kept.distinct().size)
    }
}
