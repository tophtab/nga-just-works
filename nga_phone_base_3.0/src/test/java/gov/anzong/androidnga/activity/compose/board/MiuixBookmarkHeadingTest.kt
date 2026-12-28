package gov.anzong.androidnga.activity.compose.board

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.activity.compose.drawer.LocalMiuixHomeContentTopPadding
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.core.board.data.BoardEntity
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32, 35], application = Application::class, qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixBookmarkHeadingTest {
    @Test fun bookmarkUsesFullSelectedSlotWithoutIntroducingAFakeTab() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                var dragging = false
                window.setContent {
                    NgaMiuixTheme {
                        CompositionLocalProvider(LocalMiuixHomeContentTopPadding provides 48.dp) {
                            ForumBoardBookmarkContent(
                                singleAccount = false,
                                forumBoardViewModel = ForumBoardViewModel,
                                includeSystemBottomInset = false,
                            ) {
                                dragging = it
                            }
                        }
                    }
                }
                window.drawFrames(16)
                fun titleNode() = window.semantics(unmerged = true).single {
                    it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text == "我的收藏"
                }
                val heading = titleNode()
                assertTrue(heading.config.contains(SemanticsProperties.Heading))
                assertFalse(heading.config.contains(SemanticsActions.OnClick))
                val bounds = heading.boundsInRoot
                assertEquals(15f, bounds.left, 1f)
                assertEquals(57f, bounds.top, 1f)
                assertEquals(34f, bounds.height, 1f)
                assertEquals(window.decor.width / 2f, bounds.center.x, 1f)

                val boards = ForumBoardViewModel.bookmarkBoardsLiveData
                val original = boards.value
                try {
                    boards.value = List(60) { index ->
                        BoardEntity().apply { fid = 100_000 + index; name = "本地$index" }
                    }
                    window.drawFrames(12)
                    fun firstTile() = window.semantics(unmerged = true).firstOrNull {
                        it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text == "本地0"
                    }
                    assertTrue(requireNotNull(firstTile()).boundsInRoot.top > bounds.bottom)
                    val grid = window.semantics(unmerged = true).single {
                        it.config.contains(SemanticsProperties.VerticalScrollAxisRange)
                    }
                    assertTrue(requireNotNull(grid.config[SemanticsActions.ScrollBy].action).invoke(0f, 480f))
                    window.drawFrames(48)
                    assertTrue(firstTile()?.boundsInRoot?.isEmpty != false)
                    assertEquals(bounds, titleNode().boundsInRoot)
                    val title = titleNode().boundsInWindow
                    val tiles = window.semantics(unmerged = true).filter {
                        it.config.contains(SemanticsActions.CustomActions)
                    }.map { it.boundsInWindow }.filter { it.width > 0f && it.height > 0f }
                    val covered = tiles.first { it.overlaps(title) }.intersect(title).center
                    val visible = tiles.first { it.top > title.bottom }.center
                    fun hold(at: androidx.compose.ui.geometry.Offset): Boolean {
                        val down = SystemClock.uptimeMillis()
                        fun send(action: Int) {
                            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.x, at.y, 0)
                            event.source = InputDevice.SOURCE_TOUCHSCREEN
                            try { window.decor.dispatchTouchEvent(event) } finally { event.recycle() }
                        }
                        send(MotionEvent.ACTION_DOWN)
                        window.drawFrames(38)
                        val active = dragging
                        send(MotionEvent.ACTION_CANCEL)
                        window.drawFrames(4)
                        assertFalse(dragging)
                        return active
                    }
                    assertTrue("Visible tiles still start a reorder", hold(visible))
                    assertFalse("The heading must not drag a covered tile", hold(covered))
                } finally {
                    boards.value = original
                }
            }
        }
    }
}
