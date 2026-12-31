package gov.anzong.androidnga.ui.reader

import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.glassControlsEnabled
import gov.anzong.androidnga.core.ast.PostDocument
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import gov.anzong.androidnga.ui.reader.body.rememberMiuixPostBodyTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleRowKind
import sp.phone.mvp.model.thread.ArticleRowPresentation

@RunWith(AndroidJUnit4::class)
class FloorActionsInstrumentedTest {
    @Test fun togglingGlassLeavesFloorButtonsCompactAndClickable() {
        val glass = mutableStateOf(false)
        var rendered: Boolean? = null
        val row = ThreadRowInfo().apply {
            lou = 1; pid = 109; tid = 103; content = "test"; authorid = 42
            presentation = ArticleRowPresentation(ArticleRowKind.POST, true, true, true, true, false)
        }
        val floor = ArticleFloorItem(row, 1, 109, 103, "local", "42", false, false, "12:00", "#1", 3,
            deviceSummary = "", avatarUrl = null, document = PostDocument(emptyList()), allImageUrls = emptyList(),
            isSignatureVisible = false, isPinned = false, hasAlterInfo = false)
        val calls = mutableListOf<String>()
        val callbacks = ArticleReaderCallbacks(
            onVoteFloor = { pid, up -> calls += "$pid:$up" },
            onReplyFloor = { calls += "reply:${it.pid}" },
        )
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    NgaMiuixTheme(glassControls = glass.value) {
                        val style = glassControlsEnabled
                        SideEffect { rendered = style }
                        ArticleFloorCard(floor, rememberMiuixPostBodyTokens(16f, false),
                            showImages = false, showAvatars = false, showAttachments = false, showSignature = false,
                            isHighlighted = false, isCacheMode = false, isSingleReplyMode = false,
                            isCurrentUser = false, callbacks = callbacks)
                    }
                }
            }
            for (enabled in listOf(false, true)) {
                scenario.onActivity { glass.value = enabled }
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { host ->
                    assertEquals(enabled, rendered)
                    val density = host.resources.displayMetrics.density
                    val actions = roots(host.window.decorView).flatMap { nodes(it.semanticsOwner.rootSemanticsNode) }
                    for (label in listOf("赞同", "反对", "回复", "更多操作")) {
                        val node = actions.single { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true }
                        assertEquals(label, 34f * density, node.size.width.toFloat(), 2f)
                        val height = if (label == "回复" || label == "更多操作") 34f else 30f
                        assertEquals(label, height * density, node.size.height.toFloat(), 2f)
                        if (label != "更多操作") assertTrue(node.config[SemanticsActions.OnClick].action!!.invoke())
                    }
                }
            }
            assertEquals(List(2) { listOf("109:true", "109:false", "reply:109") }.flatten(), calls)
        }
    }

    private fun roots(view: View): List<ViewRootForTest> = buildList {
        if (view is ViewRootForTest) add(view)
        if (view is ViewGroup) repeat(view.childCount) { addAll(roots(view.getChildAt(it))) }
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
}
