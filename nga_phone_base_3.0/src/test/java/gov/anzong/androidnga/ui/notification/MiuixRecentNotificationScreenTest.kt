package gov.anzong.androidnga.ui.notification

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixRecentNotificationScreenTest {
    @Test fun refreshKeepsReadingPositionAndOpensCurrentReplyButShowsNewRowsAtTop() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                val rows = List(65) { i ->
                    RecentNotificationItem(
                        pidStr = "${600 + i}", tidStr = "${400 + i}", userId = "$i", userName = "楼友$i",
                        title = "提醒正文-${1000 + i}", typeText = "回复了你", timeText = "刚刚", isUnread = false,
                    )
                }
                var state by mutableStateOf(NotificationUiState(isInitialLoading = false, items = rows))
                var opened: RecentNotificationItem? = null
                window.setContent {
                    NgaMiuixTheme {
                        MiuixPage(title = "最近被喷", largeTitle = false) { page ->
                            MiuixRecentNotificationScreen(page, state, {}, { opened = it }, {}, {})
                        }
                    }
                }
                window.drawFrames(24)
                fun scrollTo(index: Int) {
                    val list = window.semantics(true).single { it.config.contains(SemanticsActions.ScrollToIndex) }
                    assertTrue(list.config[SemanticsActions.ScrollToIndex].action!!.invoke(index))
                    window.drawFrames(48)
                }
                fun title(item: RecentNotificationItem) = window.semantics(true).single { node ->
                    !node.boundsInWindow.isEmpty && node.config.getOrNull(SemanticsProperties.Text)
                        ?.any { it.text == item.title } == true
                }
                val firstY = title(rows.first()).boundsInWindow.top
                scrollTo(25) // The leading spacer occupies index 0.
                val anchor = rows[24]
                val y = title(anchor).boundsInWindow.top
                val updated = rows.map { it.copy(timeText = "1分钟前", isUnread = true) }
                val newRows = List(3) { i -> anchor.copy(title = "新通知$i") }
                for (items in listOf(newRows + updated, updated.drop(2))) {
                    state = state.copy(items = items)
                    window.drawFrames(16)
                    val current = title(anchor)
                    assertEquals("${anchor.title} moved", y, current.boundsInWindow.top, 1f)
                    val click = generateSequence(current) { it.parent }
                        .mapNotNull { it.config.getOrNull(SemanticsActions.OnClick)?.action }.first()
                    assertTrue(click())
                    assertEquals(updated[24], opened)
                }
                scrollTo(0)
                state = state.copy(items = newRows + state.items)
                window.drawFrames(16)
                assertEquals(firstY, title(newRows.first()).boundsInWindow.top, 1f)
            }
        }
    }
}
