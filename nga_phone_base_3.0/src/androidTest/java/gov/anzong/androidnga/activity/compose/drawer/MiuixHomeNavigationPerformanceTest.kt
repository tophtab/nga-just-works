package gov.anzong.androidnga.activity.compose.drawer

import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.MotionEvent
import android.view.InputDevice
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/** Comparative Window FrameMetrics for the same real three-page host and tap sequence. */
@RunWith(AndroidJUnit4::class)
class MiuixHomeNavigationPerformanceTest {
    @Test fun measureRealDestinationSwitchesWithoutDisablingEffects() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val frames = Collections.synchronizedList(mutableListOf<Long>())
        val timeline = Collections.synchronizedList(mutableListOf<JSONObject>())
        val worker = HandlerThread("nga-test-frame-metrics").apply { start() }
        val capturing = java.util.concurrent.atomic.AtomicBoolean(false)
        val phase = java.util.concurrent.atomic.AtomicReference("initial-host")
        val listener = android.view.Window.OnFrameMetricsAvailableListener { _, metric, _ ->
            if (capturing.get()) frames += metric.getMetric(FrameMetrics.TOTAL_DURATION)
            timeline += JSONObject().put("timeNs", SystemClock.elapsedRealtimeNanos())
                .put("phase", phase.get()).put("totalNs", metric.getMetric(FrameMetrics.TOTAL_DURATION))
                .put("layoutNs", metric.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION))
                .put("drawNs", metric.getMetric(FrameMetrics.DRAW_DURATION))
                .put("syncNs", metric.getMetric(FrameMetrics.SYNC_DURATION))
        }
        var frameBudget = 16_666_667L
        val switched = mutableListOf<String>()
        try {
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    frameBudget = (1_000_000_000.0 / (activity.window.decorView.display?.refreshRate ?: 60f)).toLong()
                    activity.setContentView(ComposeView(activity).apply {
                        setContent {
                            Box(Modifier.fillMaxSize()) {
                                Box(Modifier.width(500.dp)) {
                                    MiuixHomeScreen("Navigation performance", emptyList(), ForumBoardViewModel,
                                        emptyList(), MiuixDrawerEntry("关于", Icons.Outlined.Notifications) {}, {}, {}, { _, _ -> })
                                }
                            }
                        }
                    })
                    activity.window.addOnFrameMetricsAvailableListener(listener, Handler(worker.looper))
                }
                instrumentation.waitForIdleSync()
                SystemClock.sleep(250)
                capturing.set(true)
                phase.set("navigation")
                repeat(2) {
                    for (label in listOf("全部板块", "个人资料", "收藏板块", "个人资料", "全部板块", "收藏板块")) {
                        val bounds = navigationBounds(label)
                        phase.set("switch-${switched.size}-$label")
                        val start = SystemClock.uptimeMillis()
                        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, bounds.exactCenterX(), bounds.exactCenterY(), 0)
                            event.source = InputDevice.SOURCE_TOUCHSCREEN
                            assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)); event.recycle()
                        }
                        // Constant bounded sampling window in baseline and candidate, not a success metric.
                        SystemClock.sleep(700)
                        instrumentation.waitForIdleSync()
                        switched += label
                    }
                }
                capturing.set(false)
                scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
            }
        } finally { worker.quitSafely(); worker.join(2000) }
        val values = synchronized(frames) { frames.toList().filter { it > 0 }.sorted() }
        assertTrue("No real Window frames were recorded", values.isNotEmpty())
        val p50 = values[((values.size - 1) * .50).toInt()]
        val p95 = values[((values.size - 1) * .95).toInt()]
        val data = JSONObject().put("frames", values.size).put("budgetNs", frameBudget)
            .put("p50Ns", p50).put("p95Ns", p95).put("slowFrames", values.count { it > frameBudget })
            .put("over50ms", values.count { it > 50_000_000 }).put("maxNs", values.last())
            .put("switches", switched.size).put("samplesNs", org.json.JSONArray(values))
            .put("timeline", org.json.JSONArray(synchronized(timeline) { timeline.toList() }))
        val resultFile = java.io.File(instrumentation.targetContext.getExternalFilesDir(null), "nga-navigation-frame-metrics.json")
        resultFile.writeText(data.toString())
        val summary = JSONObject(data.toString()).apply { remove("samplesNs"); remove("timeline") }
        instrumentation.sendStatus(0, android.os.Bundle().apply { putString("navigation_frame_metrics", summary.toString()) })
        println("NGA_NAV_FRAME_METRICS=$summary")
    }

    private fun navigationBounds(label: String): Rect {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val until = SystemClock.uptimeMillis() + 5000
        do {
            val root = automation.rootInActiveWindow
            val found = mutableListOf<AccessibilityNodeInfo>()
            fun visit(node: AccessibilityNodeInfo) {
                node.refresh()
                if (node.contentDescription?.toString() == label || node.text?.toString() == label) found += node
                for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
            }
            root?.let(::visit)
            val boxes = found.mapNotNull { item ->
                var target: AccessibilityNodeInfo? = item
                while (target != null && !target.isClickable) target = target.parent
                target?.let { Rect().also(it::getBoundsInScreen) }
            }.filter { it.width() > 0 && it.height() > 0 }.distinct()
            if (boxes.size == 1) return boxes.single()
            SystemClock.sleep(40)
        } while (SystemClock.uptimeMillis() < until)
        error("Unique navigation action not found: $label; visible=${automation.rootInActiveWindow?.let { root ->
            val values = mutableListOf<String>()
            fun inspect(node: AccessibilityNodeInfo) {
                val text = node.text?.toString(); val description = node.contentDescription?.toString()
                if (!text.isNullOrEmpty() || !description.isNullOrEmpty()) values += "text=$text desc=$description click=${node.isClickable} bounds=${Rect().also(node::getBoundsInScreen)}"
                for (i in 0 until node.childCount) node.getChild(i)?.let(::inspect)
            }
            inspect(root); values.joinToString(" | ")
        }}")
    }
}
