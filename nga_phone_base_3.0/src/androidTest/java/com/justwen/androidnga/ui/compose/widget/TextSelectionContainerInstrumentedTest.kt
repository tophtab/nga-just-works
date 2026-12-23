package com.justwen.androidnga.ui.compose.widget

import android.os.SystemClock
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.Window
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.activity.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(AndroidJUnit4::class)
class TextSelectionContainerInstrumentedTest {

    @Test
    fun longPressShowsOnlyCopySelectAllAndWebSearch() {
        val observedMenus = CopyOnWriteArrayList<List<String>>()
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var composeView: ComposeView
            scenario.onActivity { activity ->
                val original = activity.window.callback
                activity.window.callback = Proxy.newProxyInstance(
                    Window.Callback::class.java.classLoader,
                    arrayOf(Window.Callback::class.java),
                ) { _, method, args ->
                    if (method.name == "onWindowStartingActionMode" && args != null && args.isNotEmpty() && args[0] is ActionMode.Callback) {
                        val cb = args[0] as ActionMode.Callback
                        val wrapped = wrapActionModeCallback(cb, observedMenus)
                        args[0] = wrapped
                    }
                    if (args == null) method.invoke(original) else method.invoke(original, *args)
                } as Window.Callback

                composeView = ComposeView(activity).apply {
                    setContent {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            TextSelectionContainer {
                                BasicText(
                                    text = "艾泽拉斯测试正文用于长按选词验证，包含多个词组方便选词。",
                                    style = TextStyle(fontSize = 22.sp),
                                )
                            }
                        }
                    }
                }
                activity.setContentView(composeView)
            }

            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.waitForIdleSync()
            SystemClock.sleep(300)

            val loc = IntArray(2)
            scenario.onActivity { composeView.getLocationOnScreen(loc) }
            val cx = loc[0] + composeView.width / 2f
            val cy = loc[1] + composeView.height / 2f
            val downTime = SystemClock.uptimeMillis()
            instrumentation.sendPointerSync(
                MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, cx, cy, 0),
            )
            SystemClock.sleep(800)
            val upTime = SystemClock.uptimeMillis()
            instrumentation.sendPointerSync(
                MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, cx, cy, 0),
            )

            val deadline = SystemClock.uptimeMillis() + 3_000L
            while (observedMenus.isEmpty() && SystemClock.uptimeMillis() < deadline) {
                SystemClock.sleep(100)
            }

            assertTrue("Expected ActionMode to start on long press; observedMenus=$observedMenus", observedMenus.isNotEmpty())
            val finalMenu = observedMenus.last()
            assertEquals("Observed menus history=$observedMenus", listOf("复制", "全选", "网页搜索"), finalMenu)
        }
    }

    private fun wrapActionModeCallback(
        delegate: ActionMode.Callback,
        observed: CopyOnWriteArrayList<List<String>>,
    ): ActionMode.Callback2 = object : ActionMode.Callback2() {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            val result = delegate.onCreateActionMode(mode, menu)
            record(menu)
            return result
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
            val result = delegate.onPrepareActionMode(mode, menu)
            record(menu)
            return result
        }

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean =
            delegate.onActionItemClicked(mode, item)

        override fun onDestroyActionMode(mode: ActionMode) = delegate.onDestroyActionMode(mode)

        override fun onGetContentRect(mode: ActionMode, view: View, outRect: android.graphics.Rect) {
            if (delegate is ActionMode.Callback2) delegate.onGetContentRect(mode, view, outRect)
            else super.onGetContentRect(mode, view, outRect)
        }

        private fun record(menu: Menu) {
            val titles = (0 until menu.size()).map { menu.getItem(it).title?.toString().orEmpty() }
            observed.add(titles)
        }
    }
}
