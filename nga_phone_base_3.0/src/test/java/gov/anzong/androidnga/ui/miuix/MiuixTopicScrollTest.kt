package gov.anzong.androidnga.ui.miuix

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import sp.phone.mvp.model.entity.ThreadPageInfo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixTopicScrollTest {
    private fun batch(first: Int) = MiuixTopicRows.topics(List(20) { i ->
        ThreadPageInfo().apply {
            tid = first + i
            subject = "[讨论] 第${tid}帖：手机电脑硬件选择，大家怎么看？"
            author = "楼主"
            lastPoster = "回复"
        }
    })

    @Test fun ordinaryTitlesKeepTheStringFastPathAndStyledTitlesKeepTheirSpans() {
        val plain = ThreadPageInfo().apply { tid = 1; subject = "[讨论] A &amp; B" }
        val styled = ThreadPageInfo().apply { tid = 2; subject = "强调"; topicMisc = "~1~~" }
        val rows = MiuixTopicRows.topics(listOf(plain, styled))
        assertEquals("[讨论] A & B", rows[0].title.toString())
        assertTrue(rows[0].titleTagRanges.isNotEmpty())
        assertTrue(rows[1].styledTitle(Color.Gray, Color.Blue).spanStyles.isNotEmpty())
        assertTrue("unformatted titles should not retain a Spannable per item", rows[0].title is String)
    }

    @Test fun tagBackgroundFollowsVisibleGlyphsAcrossWrappingBidiAndEllipsis() {
        val titles = listOf("[讨论][4K] 组合", "前[abc אבג 42]后", "[  ][👩‍💻]尾", "[一行   \n二行] 末", "[一二三四五六七八九十] 后")
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                window.setContent {
                    Column(Modifier.background(Color.White)) {
                        titles.forEachIndexed { index, text ->
                            val layout = remember { mutableStateOf<TextLayoutResult?>(null) }
                            BasicText(
                                text, style = TextStyle(color = Color.Transparent, fontSize = 16.sp),
                                modifier = Modifier.width(135.dp).miuixTitleTagBackgrounds(
                                    { layout.value }, MiuixTitleTagRanges.parse(text), Color.Magenta,
                                ),
                                maxLines = if (index == titles.lastIndex) 1 else 3,
                                overflow = TextOverflow.Ellipsis, onTextLayout = { layout.value = it },
                            )
                        }
                    }
                }
                window.drawFrames(6)
                val image = window.capture()
                try {
                    for (title in titles) {
                        val node = window.semantics(true).single { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == title }
                        val results = mutableListOf<TextLayoutResult>()
                        assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results))
                        val layout = results.single()
                        val ranges = MiuixTitleTagRanges.parse(title)
                        val origin = node.boundsInWindow.topLeft
                        for (line in 0 until layout.lineCount) {
                            for (offset in layout.getLineStart(line) until layout.getLineEnd(line, visibleEnd = true)) {
                                val glyph = layout.getBoundingBox(offset)
                                if (glyph.isEmpty) continue
                                val point = origin + glyph.center
                                val tagged = ranges.any { offset in it.start until it.end }
                                assertEquals("$title at $offset", if (tagged) Color.Magenta.toArgb() else Color.White.toArgb(),
                                    image.getPixel(point.x.toInt(), point.y.toInt()))
                            }
                        }
                        if (title == titles.last()) {
                            assertTrue(layout.isLineEllipsized(0))
                            val last = layout.getBoundingBox(layout.getLineEnd(0, visibleEnd = true) - 1)
                            assertEquals(Color.White.toArgb(), image.getPixel((origin.x + last.right + 2).toInt(),
                                (origin.y + last.center.y).toInt()))
                        }
                    }
                } finally { image.recycle() }
            }
        }
    }

    @Test fun visibleRowsKeepTitleSpansTextAndActionsAfterReuse() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            val data = List(80) { index ->
                ThreadPageInfo().apply {
                    tid = index + 1
                    subject = when (index % 3) {
                        0 -> "话题 $tid"
                        1 -> "[讨论] 帖子 $tid"
                        else -> "强调 $tid"
                    }
                    if (index % 3 == 2) topicMisc = "~1~~"
                    author = "作者$tid"
                    replies = 20 + index
                }
            }
            val state = MiuixTopicListState().apply {
                initialLoading = false
                hasNextPage = false
                rows = MiuixTopicRows.topics(data)
            }
            val opened = mutableListOf<Int>()
            val events = MiuixTopicListCallbacks(null, { error("no more pages") }, { opened += MiuixTopicRows.info(it).tid })
            MiuixComposeTestWindow(owner.get()).use { window ->
                window.setContent { NgaMiuixTheme { MiuixTopicListPage(owner.get(), state, events) } }
                window.drawFrames(20)
                fun scrollNode() = window.semantics(true).single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                for (first in listOf(0, 42, 6)) {
                    if (first != 0) {
                        assertTrue(scrollNode().config[SemanticsActions.ScrollToIndex].action!!.invoke(first + 1))
                        window.drawFrames(28)
                    }
                    for (index in first + 1..first + 3) {
                        val subject = data[index].subject!!
                        val node = window.semantics(true).first { n ->
                            n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == subject } == true
                        }
                        val list = scrollNode().layoutInfo
                        val wrappers = generateSequence(node.layoutInfo.parentInfo) { it.parentInfo }
                            .takeWhile { it !== list }.count()
                        assertEquals("Measure the card and click target as one row", 1, wrappers)
                        val rowLabels = window.semantics(true).filter { n ->
                            n.config.getOrNull(SemanticsProperties.Text)?.any {
                                it.text == state.rows[index].people || it.text == state.rows[index].replies
                            } == true
                        }
                        assertEquals(2, rowLabels.size)
                        assertTrue("Decoration must not require a second measured metadata row",
                            rowLabels[0].layoutInfo.parentInfo === rowLabels[1].layoutInfo.parentInfo)
                        assertTrue(rowLabels[0].boundsInRoot.right < rowLabels[1].boundsInRoot.left)
                        val styled: AnnotatedString = node.config[SemanticsProperties.Text].first()
                        assertEquals(index % 3 == 2, styled.spanStyles.isNotEmpty())
                        assertTrue(node.boundsInWindow.height > 0f)
                        val action = generateSequence(node) { it.parent }
                            .mapNotNull { it.config.getOrNull(SemanticsActions.OnClick)?.action }.first()
                        assertTrue(action())
                        assertEquals(data[index].tid, opened.last())
                    }
                }
            }
        }
    }

    @Test fun startsNextPageBeforeTheLastRowAndKeepsTheVisibleAnchorOnAppend() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            val state = MiuixTopicListState().apply {
                initialLoading = false
                rows = batch(1)
                nextPage = 2
            }
            val requests = mutableListOf<Int>()
            val callbacks = MiuixTopicListCallbacks(null, {
                requests += state.nextPage
                state.appending = true
            }, {})
            MiuixComposeTestWindow(owner.get()).use { window ->
                window.setContent { NgaMiuixTheme(glassControls = true) { MiuixTopicListPage(owner.get(), state, callbacks) } }
                window.drawFrames(20)
                fun visible() = window.semantics(true).filter { !it.boundsInWindow.isEmpty }.mapNotNull { node ->
                    val title = node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text ?: return@mapNotNull null
                    val id = title.substringAfter("第", "").substringBefore("帖").toIntOrNull() ?: return@mapNotNull null
                    id to node.boundsInWindow.top
                }.sortedBy { it.second }
                val scroll = window.semantics(true).single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                    .config[SemanticsActions.ScrollBy].action!!
                assertTrue(requests.isEmpty())
                fun approachEnd(page: Int) {
                    repeat(35) {
                        if (requests.lastOrNull() == page) return
                        assertTrue(scroll(0f, 96f))
                        window.drawFrames(32)
                    }
                }
                approachEnd(2)
                assertEquals(listOf(2), requests)
                val anchor = visible()
                assertTrue("loading too late: $anchor", anchor.isNotEmpty() && anchor.last().first <= 17)
                state.appendRows(batch(21))
                state.nextPage = 3
                state.appending = false
                window.drawFrames(30)
                assertEquals(anchor, visible())
                assertEquals(listOf(2), requests)
                approachEnd(3)
                assertEquals(listOf(2, 3), requests)
                state.failedPage = 3
                state.appending = false
                scroll(0f, 900f)
                window.drawFrames(50)
                assertEquals(listOf(2, 3), requests)
            }
        }
    }

    @Test fun replySummaryEndsAtTheSameBottomInsetAsTopicMetadata() {
        val rows = listOf(
            MiuixTopicRow(Unit, "reply", "回复内容", null, null, null, summary = "所属帖子 · 昨天"),
            MiuixTopicRow(Unit, "topic", "普通主题", "作者", "最后回复", "16"),
            MiuixTopicRow(Unit, "count", "作者缺失", null, null, "28"),
        )
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            val state = MiuixTopicListState().apply {
                initialLoading = false
                hasNextPage = false
                this.rows = rows
            }
            val events = MiuixTopicListCallbacks(null, {}, {})
            MiuixComposeTestWindow(owner.get()).use { window ->
                window.setContent { NgaMiuixTheme { MiuixTopicListPage(owner.get(), state, events) } }
                window.drawFrames(16)
                fun gap(label: String): Float {
                    val line = window.semantics(true).single {
                        it.config.getOrNull(SemanticsProperties.Text)?.any { span -> span.text == label } == true
                    }
                    val card = generateSequence(line.parent) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) }
                    return card.boundsInRoot.bottom - line.boundsInRoot.bottom
                }
                assertEquals(gap(rows[1].people), gap(rows[0].summary!!), 1f)
                assertEquals(gap(rows[0].summary!!), gap("28"), 1f)
                assertEquals("最后回复", MiuixTopicRow(Unit, "x", "t", "", "最后回复", null).people)
            }
        }
    }
}
