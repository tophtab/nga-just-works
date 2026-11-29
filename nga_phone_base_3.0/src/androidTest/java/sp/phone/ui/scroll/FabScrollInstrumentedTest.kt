package sp.phone.ui.scroll
import android.annotation.SuppressLint
import android.graphics.Rect
import android.os.SystemClock
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.floatingactionbutton.FloatingActionButton
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.miuix.MiuixTopicListCallbacks
import gov.anzong.androidnga.ui.miuix.MiuixTopicListState
import gov.anzong.androidnga.ui.miuix.MiuixTopicRow
import gov.anzong.androidnga.ui.miuix.miuixTopicListView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.view.behavior.ScrollAwareFabBehavior
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Explicit test rows exercise real Recycler/Compose consumed-gesture adapters, no forum requests. */
@RunWith(AndroidJUnit4::class)
class FabScrollInstrumentedTest {
    @SuppressLint("RestrictedApi")
    @Test fun classicBehaviorSlidesTheRealFabAndObeysPreferenceAndHiddenActions() = withPreference { prefs ->
        var behavior: ScrollAwareFabBehavior? = null
        var preference: FabScrollPreferenceBinding? = null
        var recycler: RecyclerView? = null
        var button: FloatingActionButton? = null
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            try {
                scenario.onActivity { activity ->
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    val margin = activity.resources.getDimensionPixelSize(R.dimen.fab_margin)
                    val root = CoordinatorLayout(activity)
                    val rv = RecyclerView(activity).apply {
                        layoutManager = LinearLayoutManager(activity)
                        adapter = Rows()
                    }
                    val fab = FloatingActionButton(activity).apply { contentDescription = "测试回复按钮" }
                    root.addView(rv, CoordinatorLayout.LayoutParams(-1, -1))
                    val params = CoordinatorLayout.LayoutParams(-2, -2).apply {
                        gravity = Gravity.END or Gravity.BOTTOM
                        setMargins(margin, margin, margin, margin)
                        behavior = ScrollAwareFabBehavior(activity, null)
                    }
                    root.addView(fab, params)
                    activity.setContentView(root)
                    recycler = rv; button = fab
                    behavior = params.behavior as ScrollAwareFabBehavior
                    preference = FabScrollPreferenceBinding(behavior!!)
                }
                await { read { recycler!!.height > 200 } }
                val slideY = query {
                    (button!!.height + (button!!.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin).toFloat()
                }
                assertTrue(slideY > 0f)

                swipe(rect(recycler!!), down = true)
                await { read { recycler!!.computeVerticalScrollOffset() > 20 } }
                assertTrue("Default-off must leave the button at rest with no scroll hide", query { button!!.translationY == 0f })

                main { prefs.edit().putBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, true).commit() }
                swipe(rect(recycler!!), down = true)
                await { read { button!!.translationY == slideY } }
                assertTrue("The slide keeps the button VISIBLE",
                        query { button!!.visibility == View.VISIBLE })
                assertTrue("A transient slide must not erase action availability",
                        query { button!!.userSetVisibility == View.VISIBLE })

                swipe(rect(recycler!!), down = false)
                await { read { button!!.translationY == 0f } }

                swipe(rect(recycler!!), down = true)
                await { read { button!!.translationY == slideY } }
                main { prefs.edit().putBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, false).commit() }
                await { read { button!!.translationY == 0f } }

                main { prefs.edit().putBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, true).commit() }
                swipe(rect(recycler!!), down = true)
                await { read { button!!.translationY == slideY } }
                main { button!!.visibility = View.GONE }
                val offset = query { recycler!!.computeVerticalScrollOffset() }
                swipe(rect(recycler!!), down = false)
                await { read { recycler!!.computeVerticalScrollOffset() < offset } }
                assertTrue("A cached page's GONE reply action must never be revived",
                        query { button!!.visibility == View.GONE })
                assertTrue("A GONE button keeps its hidden offset", query { button!!.translationY == slideY })
            } finally {
                main { preference?.close() }
            }
        }
    }

    @Test fun actualMiuixLazyListConsumptionSlidesTheRealPostButton() = withPreference { prefs ->
        var controller: FabScrollController? = null
        var preference: FabScrollPreferenceBinding? = null
        val state = MiuixTopicListState().apply {
            initialLoading = false; hasNextPage = false
            rows = List(100) { i -> MiuixTopicRow("explicit-test-row-$i", "fixture-$i", "测试列表条目 $i", "测试作者", null, "0") }
        }
        var host: View? = null
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            try {
                scenario.onActivity { activity ->
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    val owner = Any()
                    controller = FabScrollController(true) { state.fabVisible = it }
                        .apply { setOwner(owner) }
                    preference = FabScrollPreferenceBinding(controller!!)
                    val callbacks = MiuixTopicListCallbacks(null, {}, {}, fab = {}, onScroll = { dy, user, top ->
                        controller!!.onScroll(owner, dy, user, top, false)
                    })
                    host = miuixTopicListView(null, activity, state, callbacks)
                    activity.setContentView(host)
                }
                await { read { host!!.height > 200 } && hasPostButton() }
                main { prefs.edit().putBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, true).commit() }
                swipe(rect(host!!), down = true)
                await { read { !controller!!.isVisible } && !hasPostButton() }
                swipe(rect(host!!), down = false)
                await { read { controller!!.isVisible } && hasPostButton() }
                swipe(rect(host!!), down = true)
                await { read { !controller!!.isVisible } }
                main { prefs.edit().putBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, false).commit() }
                await { read { controller!!.isVisible } && hasPostButton() }
            } finally { main { preference?.close(); controller?.close() } }
        }
    }

    private fun hasPostButton(): Boolean {
        val root = InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow ?: return false
        fun find(n: android.view.accessibility.AccessibilityNodeInfo): Boolean {
            if (n.contentDescription?.toString() == "发帖") return true
            for (i in 0 until n.childCount) if (n.getChild(i)?.let(::find) == true) return true
            return false
        }
        return find(root)
    }
    private fun rect(view: View): Rect {
        var result = Rect()
        main { val p = IntArray(2); view.getLocationOnScreen(p); result = Rect(p[0], p[1], p[0] + view.width, p[1] + view.height) }
        return result
    }
    private fun swipe(bounds: Rect, down: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val x = bounds.exactCenterX()
        val first = if (down) bounds.top + bounds.height() * .72f else bounds.top + bounds.height() * .30f
        val last = if (down) bounds.top + bounds.height() * .30f else bounds.top + bounds.height() * .72f
        val start = SystemClock.uptimeMillis()
        fun event(action: Int, y: Float) {
            MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, y, 0).also {
                it.source = InputDevice.SOURCE_TOUCHSCREEN
                assertTrue(instrumentation.uiAutomation.injectInputEvent(it, true)); it.recycle()
            }
        }
        event(MotionEvent.ACTION_DOWN, first)
        for (i in 1..20) { SystemClock.sleep(15); event(MotionEvent.ACTION_MOVE, first + (last - first) * i / 20f) }
        event(MotionEvent.ACTION_UP, last)
        instrumentation.waitForIdleSync()
    }
    private fun await(condition: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 5000
        while (SystemClock.uptimeMillis() < end) { if (condition()) return; SystemClock.sleep(40) }
        assertTrue("Real UI did not reach the requested visibility state", condition())
    }
    private fun read(condition: () -> Boolean): Boolean {
        val value = AtomicBoolean(); main { value.set(condition()) }; return value.get()
    }
    private fun <T> query(block: () -> T): T {
        val value = AtomicReference<T>(); main { value.set(block()) }; return value.get()
    }
    private fun main(action: () -> Unit) { InstrumentationRegistry.getInstrumentation().runOnMainSync(action) }
    private fun withPreference(block: (android.content.SharedPreferences) -> Unit) {
        val prefs = ContextUtils.getSharedPreferences(PreferenceKey.PERFERENCE)
        val existed = prefs.contains(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL)
        val before = prefs.getBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, false)
        main { assertTrue(prefs.edit().putBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, false).commit()) }
        try { block(prefs) } finally {
            main { val editor = prefs.edit(); if (existed) editor.putBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, before) else editor.remove(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL); assertTrue(editor.commit()) }
        }
    }
    private class Rows : RecyclerView.Adapter<Rows.Holder>() {
        class Holder(val text: TextView) : RecyclerView.ViewHolder(text)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(TextView(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(-1, (64 * resources.displayMetrics.density).toInt())
        })
        override fun getItemCount() = 100
        override fun onBindViewHolder(holder: Holder, position: Int) { holder.text.text = "显式滚动测试行 $position" }
    }
}
