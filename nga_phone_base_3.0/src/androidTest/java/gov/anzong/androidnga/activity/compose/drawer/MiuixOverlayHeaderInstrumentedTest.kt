package gov.anzong.androidnga.activity.compose.drawer

import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.widget.TabLayoutWithPager
import gov.anzong.androidnga.activity.SettingsActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Text
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Uses the real shared header/pager seam to catch a zero-height first-frame avoidance. */
@RunWith(AndroidJUnit4::class)
class MiuixOverlayHeaderInstrumentedTest {
    @Test fun firstLayoutAlreadyIncludesRootAndCategoryHeaderAvoidance() = checkFirstLayout(0, 0)

    @Test fun staleCategoryStartsOnTheNearestAvailablePage() {
        checkFirstLayout(-1, 0)
        checkFirstLayout(7, 1)
    }

    private fun checkFirstLayout(initialPage: Int, expectedPage: Int) {
        val headerSamples = mutableListOf<Float>()
        val ready = CountDownLatch(1)
        var pageBounds = Rect.Zero
        var itemBounds = Rect.Zero
        val tabTop = 64.dp
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        NgaMiuixTheme {
                            TabLayoutWithPager(
                                tabs = listOf("分类一", "分类二"), tabKeys = listOf("one", "two"),
                                initialPage = initialPage,
                                pagerModifier = Modifier.fillMaxSize(), overlayTabs = true, tabsTopPadding = tabTop,
                                overlayPageContent = { index, measuredHeader ->
                                    if (index != expectedPage) return@TabLayoutWithPager
                                    headerSamples += measuredHeader.value
                                    Box(Modifier.fillMaxSize().onGloballyPositioned { pageBounds = it.boundsInWindow() }) {
                                        Box(Modifier.padding(top = measuredHeader).onGloballyPositioned { ready.countDown() }) {
                                            Text("首项可点击内容", modifier = Modifier.onGloballyPositioned { itemBounds = it.boundsInWindow() })
                                        }
                                    }
                                },
                            )
                        }
                    }
                })
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertTrue(headerSamples.isNotEmpty())
            assertTrue("No first frame may use zero or only the root header height: $headerSamples", headerSamples.all { it > tabTop.value })
            val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
            assertTrue("Expected page must be visible", itemBounds.width > 0f && itemBounds.height > 0f)
            assertTrue("First item must sit below both headers", itemBounds.top - pageBounds.top > tabTop.value * density)
        }
    }
}
