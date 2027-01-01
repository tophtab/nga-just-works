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
    @Test fun oneGroupHasNoHeaderAndMultipleGroupsKeepTheirPinnedTabs() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                val vm = ForumBoardViewModel
                val boards = vm.bookmarkBoardsLiveData
                val groups = vm.bookmarkGroups
                val original = boards.value
                val originalGroups = groups.value
                var dragging = false
                try {
                    boards.value = emptyList()
                    groups.value = BookmarkGroups()
                    window.setContent {
                        NgaMiuixTheme {
                            CompositionLocalProvider(LocalMiuixHomeContentTopPadding provides 48.dp) {
                                ForumBoardBookmarkContent(false, vm, false) { dragging = it }
                            }
                        }
                    }
                    window.drawFrames(16)
                    fun matches(text: String) = window.semantics().filter {
                        it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text == text
                    }
                    fun assertNoHeader(name: String) {
                        assertTrue("Hidden group name still in the tree: $name", matches(name).isEmpty())
                        val add = matches("+新建收藏分组").single()
                        assertTrue(add.config.contains(SemanticsActions.OnClick))
                        assertEquals(window.decor.width / 2f, add.boundsInRoot.center.x, 1f)
                        assertEquals("Only the home toolbar inset should remain", 48f, add.boundsInRoot.top, 1f)
                    }
                    assertNoHeader("我的收藏")
                    val two = requireNotNull(groups.value.create("游戏"))
                    groups.value = two
                    window.drawFrames(16)
                    fun titleNode() = matches("我的收藏").single()
                    assertTrue(titleNode().config[SemanticsProperties.Selected])
                    assertTrue(matches("游戏").single().config.contains(SemanticsActions.OnLongClick))
                    val bounds = titleNode().boundsInRoot
                    assertTrue(bounds.top >= 48f && bounds.height > 0f)
                    groups.value = requireNotNull(two.delete(two.firstId))
                    window.drawFrames(16)
                    assertNoHeader("游戏")
                    groups.value = two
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
                    assertFalse("The tabs must not drag a covered tile", hold(covered))
                } finally {
                    groups.value = originalGroups
                    boards.value = original
                }
            }
        }
    }

    @Test fun mixedScriptsHaveTheSameTileBaselineAndBottomAtBothScales() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                val vm = ForumBoardViewModel
                val old = vm.bookmarkBoardsLiveData.value
                val groups = vm.bookmarkGroups.value
                val names = listOf("Dota2", "魔法", "中A")
                val scale = androidx.compose.runtime.mutableFloatStateOf(1f)
                try {
                    vm.bookmarkGroups.value = BookmarkGroups()
                    vm.bookmarkBoardsLiveData.value = names.mapIndexed { i, label ->
                        BoardEntity().apply { fid = 182 + i; name = label }
                    }
                    window.setContent {
                        val density = androidx.compose.ui.platform.LocalDensity.current
                        NgaMiuixTheme {
                            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                                androidx.compose.ui.unit.Density(density.density, scale.floatValue)) {
                                ForumBoardBookmarkContent(false, vm, false)
                            }
                        }
                    }
                    for (factor in listOf(1f, 1.6f)) {
                        scale.floatValue = factor
                        window.drawFrames(18)
                        val tiles = names.map { name -> window.semantics().single {
                            it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text == name
                        }.boundsInRoot }
                        assertTrue(tiles.all { !it.isEmpty })
                        assertEquals("$factor: $tiles", 1, tiles.map { it.bottom }.distinct().size)
                        val baselines = names.map { name ->
                            val node = window.semantics(true).single {
                                it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text == name
                            }
                            val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                            node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
                            node.boundsInRoot.top + results.single().firstBaseline
                        }
                        assertTrue("$factor: $baselines", baselines.max() - baselines.min() <= 1f)
                    }
                } finally {
                    vm.bookmarkBoardsLiveData.value = old
                    vm.bookmarkGroups.value = groups
                }
            }
        }
    }
}
