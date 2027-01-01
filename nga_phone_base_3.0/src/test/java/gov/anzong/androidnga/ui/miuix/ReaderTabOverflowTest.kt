package gov.anzong.androidnga.ui.miuix

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderTabOverflowTest {
    @Test fun narrowLargeTextKeepsEveryPageNumberWhole() {
        val labels = listOf("7", "10", "99", "100", "999", "1000", "1138", "2368", "3001")
        val pager = PagerState(5) { labels.size }
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme {
                        CompositionLocalProvider(LocalDensity provides Density(1f, 1.7f)) {
                            Column(Modifier.fillMaxSize()) {
                                MiuixReaderPageTabs(ReaderPaginationSelection(labels, 5), pager, {}, Modifier.width(276.dp))
                                HorizontalPager(pager, Modifier.fillMaxWidth().height(96.dp)) { Box(Modifier.fillMaxSize()) }
                            }
                        }
                    }
                }
                window.drawFrames(18)
                val nodes = window.semantics(true).filterNot { it.boundsInRoot.isEmpty }
                val tabs = nodes.filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
                val chosen = tabs.single { it.config[SemanticsProperties.Selected] }
                val texts = nodes.filter { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text in labels } == true }
                assertTrue(texts.any { it.config[SemanticsProperties.Text].first().text == "1000" })
                for (node in texts) {
                    val layouts = mutableListOf<TextLayoutResult>()
                    assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
                    val layout = layouts.single()
                    val label = layout.layoutInput.text.text
                    assertTrue("$label: ${layout.size}, ${tabs.map { it.boundsInRoot }}",
                        !layout.isLineEllipsized(0) && layout.getLineEnd(0, visibleEnd = true) == label.length)
                    assertTrue("$label is clipped vertically", layout.getLineBottom(0) <= node.boundsInRoot.height + 1f)
                }
                assertTrue("Visible slots: ${tabs.size}", tabs.size in 1..4)
                assertEquals(138f, chosen.boundsInRoot.center.x, 3f)
            }
        }
    }
}
