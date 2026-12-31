package gov.anzong.androidnga.ui.reader

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.Magnifier
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.widget.TextSelectionContainer
import gov.anzong.androidnga.core.ast.PostBlock
import gov.anzong.androidnga.core.ast.PostDocument
import gov.anzong.androidnga.core.ast.PostInline
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.miuix.dialogNodes
import gov.anzong.androidnga.ui.miuix.drawDialogs
import gov.anzong.androidnga.ui.reader.body.PostDocumentRenderer
import gov.anzong.androidnga.ui.reader.body.rememberClassicPostBodyTokens
import gov.anzong.androidnga.ui.reader.body.rememberMiuixPostBodyTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Implements(Magnifier::class)
class NoOpShadowMagnifier {
    @Implementation fun show(sourceCenterX: Float, sourceCenterY: Float) = Unit
    @Implementation fun show(sourceCenterX: Float, sourceCenterY: Float, magnifierCenterX: Float, magnifierCenterY: Float) = Unit
    @Implementation fun dismiss() = Unit
    @Implementation fun update() = Unit
    @Implementation fun getWidth(): Int = 100
    @Implementation fun getHeight(): Int = 48
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w390dp-h840dp-mdpi", shadows = [NoOpShadowMagnifier::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextSelectionLongPressTest {

    private val mixedSample = "第一段abc第二段def第三段ghi第四段jkl第五段mno第六段pqr第七段"

    @Test
    fun longPressHoldWithJitterNeverDriftsLeftToParagraphStart() {
        listOf(
            "帖子，正文，页面，长按，文本，进入，选词，模式，之后，就会，发生" to "帖子",
            mixedSample to "第一段",
        ).forEach { (sample, paragraphPrefix) ->
            withSelectableText(sample) { window, state, bounds ->
                val x = bounds.left + bounds.width * 0.55f
                val y = bounds.top + bounds.height * 0.35f
                val downTime = dispatchDown(window, x, y)
                window.drawFrames(40)
                val initial = state.joinedText()
                assertTrue("Expected non-empty initial word selection", initial.isNotEmpty())
                assertFalse("Initial selection should not start at paragraph start ($initial)", initial.startsWith(paragraphPrefix))

                repeat(15) { i ->
                    dispatchMove(window, downTime, x + if (i % 2 == 0) -0.4f else 0.4f, y)
                    assertEquals("Jitter step $i drifted selection", initial, state.joinedText())
                }
                dispatchUp(window, downTime, x, y)
                assertEquals("Selection changed on finger release", initial, state.joinedText())
            }
        }
    }

    @Test
    fun longPressDragExpandsRightLeftAndBackWithoutAnchorDrift() {
        withSelectableText(mixedSample) { window, state, bounds ->
            val startX = bounds.left + bounds.width * 0.55f
            val y = bounds.top + bounds.height * 0.35f
            val downTime = dispatchDown(window, startX, y)
            window.drawFrames(40)
            val anchor = state.joinedText()
            assertTrue(anchor.isNotEmpty())

            // Drag right + jitter: left boundary stays anchored at anchor word start.
            var curX = startX
            repeat(12) { curX += 6f; dispatchMove(window, downTime, curX, y) }
            val expandedRight = state.joinedText()
            assertTrue("Expected '$expandedRight' to start with '$anchor'", expandedRight.startsWith(anchor) && expandedRight.length > anchor.length)
            repeat(6) { i ->
                dispatchMove(window, downTime, curX + if (i % 2 == 0) -0.4f else 0.4f, y)
                assertTrue("Right-drag jitter drifted left anchor: ${state.joinedText()}", state.joinedText().startsWith(anchor))
            }

            // Drag left past anchor + jitter: right boundary stays anchored at anchor word end.
            curX = startX
            repeat(16) { curX -= 6f; dispatchMove(window, downTime, curX, y) }
            val expandedLeft = state.joinedText()
            assertTrue("Expected '$expandedLeft' to end with '$anchor'", expandedLeft.endsWith(anchor) && expandedLeft.length > anchor.length)
            repeat(8) { i ->
                dispatchMove(window, downTime, curX + if (i % 2 == 0) -0.4f else 0.4f, y)
                val current = state.joinedText()
                assertTrue("Crossed jitter drifted right anchor: '$current'", current.endsWith(anchor))
                assertFalse("Crossed jitter raced to paragraph start: '$current'", current.startsWith("第一段"))
            }

            // Drag back to initial press point restores the anchor word cleanly.
            dispatchMove(window, downTime, startX, y)
            assertEquals(anchor, state.joinedText())
            dispatchUp(window, downTime, startX, y)
        }
    }

    @Test
    fun multiParagraphLongPressDragKeepsAnchorFixedAcrossBlocks() {
        val blocks = listOf("首段甲abc首段乙def首段丙", "中段丁ghi中段戊jkl中段己", "末段庚mno末段辛pqr末段壬")
        withWindow { window ->
            val rects = Array(blocks.size) { Rect.Zero }
            lateinit var state: SelectionState
            window.setContent {
                state = rememberSelectionState()
                Box(Modifier.fillMaxSize().padding(24.dp)) {
                    TextSelectionContainer(state = state, modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            blocks.forEachIndexed { idx, text ->
                                BasicText(text, style = TextStyle(fontSize = 18.sp), modifier = Modifier.fillMaxWidth().onGloballyPositioned { rects[idx] = it.boundsInRoot() })
                            }
                        }
                    }
                }
            }
            window.drawFrames(10)
            val downTime = dispatchDown(window, rects[1].left + rects[1].width * 0.45f, rects[1].center.y)
            window.drawFrames(40)
            val anchor = state.joinedText()
            assertTrue("Expected anchor inside middle block ($anchor)", blocks[1].contains(anchor) && anchor.isNotEmpty())

            val topX = rects[0].left + rects[0].width * 0.35f
            dispatchMove(window, downTime, topX, rects[0].center.y)
            val crossedUp = state.selectedTexts.map { it.text }
            assertEquals(2, crossedUp.size)
            assertTrue("Middle block should end with '$anchor' in $crossedUp", crossedUp[1].endsWith(anchor))
            repeat(6) { i ->
                dispatchMove(window, downTime, topX + if (i % 2 == 0) -0.4f else 0.4f, rects[0].center.y)
                assertTrue(state.selectedTexts.last().text.endsWith(anchor))
            }

            dispatchMove(window, downTime, rects[2].left + rects[2].width * 0.45f, rects[2].center.y)
            val expandedDown = state.selectedTexts.map { it.text }
            assertEquals(2, expandedDown.size)
            assertTrue("Middle block should start with '$anchor' in $expandedDown", expandedDown[0].startsWith(anchor))
            dispatchUp(window, downTime, rects[2].left + rects[2].width * 0.45f, rects[2].center.y)
        }
    }

    @Test
    fun manualSelectionHandlesDragNormallyAfterLongPressRelease() {
        withSelectableText(mixedSample) { window, state, bounds ->
            val pressX = bounds.left + bounds.width * 0.50f
            val pressY = bounds.top + bounds.height * 0.35f
            val downTime = dispatchDown(window, pressX, pressY)
            window.drawFrames(40)
            dispatchUp(window, downTime, pressX, pressY)
            window.drawDialogs(10)
            val initial = state.joinedText()
            assertTrue(initial.isNotEmpty())

            dragHandle(window, "SelectionEnd", dx = 60f)
            val afterEndDrag = state.joinedText()
            assertTrue("End handle drag '$afterEndDrag' should extend right of '$initial'", afterEndDrag.startsWith(initial) && afterEndDrag.length > initial.length)

            dragHandle(window, "SelectionStart", dx = -60f)
            val afterStartDrag = state.joinedText()
            assertTrue("Start handle drag '$afterStartDrag' should extend left of '$afterEndDrag'", afterStartDrag.endsWith(afterEndDrag) && afterStartDrag.length > afterEndDrag.length)
        }
    }

    @Test
    fun postDocumentRendererPreservesCustomToolbarInClassicAndMiuixModes() {
        val doc = PostDocument(blocks = listOf(PostBlock.Paragraph(listOf(PostInline.Text("帖子，正文，页面，长按，文本，进入，选词，模式，之后，保持，稳定")))))
        listOf(false, true).forEach { isMiuix ->
            withWindow { window ->
                var bounds = Rect.Zero
                window.setContent {
                    val body: @Composable () -> Unit = {
                        val tokens = if (isMiuix) rememberMiuixPostBodyTokens(18f, isDark = false) else rememberClassicPostBodyTokens(18f, isDark = false)
                        Box(Modifier.fillMaxSize().padding(24.dp)) {
                            PostDocumentRenderer(doc, tokens, showImages = false, modifier = Modifier.onGloballyPositioned { bounds = it.boundsInRoot() })
                        }
                    }
                    if (isMiuix) MiuixTheme { body() } else MaterialTheme { body() }
                }
                window.drawFrames(10)
                val x = bounds.left + bounds.width * 0.55f
                val y = bounds.top + bounds.height * 0.5f
                val downTime = dispatchDown(window, x, y)
                window.drawFrames(40)
                repeat(8) { i -> dispatchMove(window, downTime, x + if (i % 2 == 0) -0.4f else 0.4f, y) }
                dispatchUp(window, downTime, x, y)
                window.drawDialogs(12)

                val toolbar = dialogNodes().firstOrNull { (_, node) -> node.config.getOrNull(SemanticsProperties.TestTag) == "selection_toolbar_capsule" }
                assertNotNull("Expected custom selection toolbar popup (isMiuix=$isMiuix)", toolbar)
                assertEquals(listOf("复制", "全选", "网页搜索"), collectTexts(toolbar!!.second))
            }
        }
    }

    private fun withWindow(block: (MiuixComposeTestWindow) -> Unit) =
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { MiuixComposeTestWindow(it.get()).use(block) }

    private fun withSelectableText(sample: String, block: (MiuixComposeTestWindow, SelectionState, Rect) -> Unit) = withWindow { window ->
        var bounds = Rect.Zero
        lateinit var state: SelectionState
        window.setContent {
            state = rememberSelectionState()
            Box(Modifier.fillMaxSize().padding(24.dp)) {
                TextSelectionContainer(state = state, modifier = Modifier.fillMaxWidth()) {
                    BasicText(sample, style = TextStyle(fontSize = 18.sp), modifier = Modifier.fillMaxWidth().onGloballyPositioned { bounds = it.boundsInRoot() })
                }
            }
        }
        window.drawFrames(10)
        block(window, state, bounds)
    }

    private fun SelectionState.joinedText(): String = selectedTexts.joinToString("") { it.text }
    private fun dispatchDown(window: MiuixComposeTestWindow, x: Float, y: Float): Long = SystemClock.uptimeMillis().also { dispatchTouch(window.decor, it, MotionEvent.ACTION_DOWN, x, y) }
    private fun dispatchMove(window: MiuixComposeTestWindow, downTime: Long, x: Float, y: Float) { dispatchTouch(window.decor, downTime, MotionEvent.ACTION_MOVE, x, y); window.drawFrames(1) }
    private fun dispatchUp(window: MiuixComposeTestWindow, downTime: Long, x: Float, y: Float) { dispatchTouch(window.decor, downTime, MotionEvent.ACTION_UP, x, y); window.drawFrames(5) }
    private fun dispatchTouch(target: View, downTime: Long, action: Int, x: Float, y: Float) =
        MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0).run { target.dispatchTouchEvent(this); recycle() }

    private fun dragHandle(window: MiuixComposeTestWindow, handleName: String, dx: Float) {
        val (view, node) = dialogNodes().first { (_, n) -> n.config.any { (k, v) -> k.name == "SelectionHandleInfo" && v.toString().contains(handleName) } }
        val center = node.boundsInRoot.center
        val downTime = SystemClock.uptimeMillis()
        dispatchTouch(view, downTime, MotionEvent.ACTION_DOWN, center.x, center.y)
        window.drawDialogs(2)
        for (i in 1..8) { dispatchTouch(view, downTime, MotionEvent.ACTION_MOVE, center.x + dx * i / 8f, center.y); window.drawDialogs(1) }
        dispatchTouch(view, downTime, MotionEvent.ACTION_UP, center.x + dx, center.y)
        window.drawDialogs(4)
    }

    private fun collectTexts(node: SemanticsNode): List<String> =
        node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() + node.children.flatMap(::collectTexts)
}
