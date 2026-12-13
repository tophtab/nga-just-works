package gov.anzong.androidnga.activity.compose.drawer

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Capture only: no effects, refresh-rate, pager preloading or animation settings are changed. */
internal class HomeNavigationFrameMetrics(activity: Activity) : AutoCloseable {
    private val window: Window = activity.window
    private val refreshRate = requireNotNull(window.decorView.display).refreshRate
    private val fallbackBudgetNs: Long
    private val worker = HandlerThread("nga-home-navigation-frames").apply { start() }
    private val handler = Handler(worker.looper)
    private val frames = mutableListOf<NavigationFrameSample>()
    val invalidReports = AtomicInteger()
    private var detached = false
    private val listener = Window.OnFrameMetricsAvailableListener { _, metrics, droppedReports ->
        val deadline = if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.DEADLINE) else -1L
        val vsync = metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP)
        val total = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
        if (total > 0 && vsync > 0 && droppedReports >= 0) {
            synchronized(frames) {
                frames += NavigationFrameSample(
                    vsyncNs = vsync,
                    totalNs = total,
                    budgetNs = deadline.takeIf { it > 0 } ?: fallbackBudgetNs,
                    layoutNs = metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION),
                    drawNs = metrics.getMetric(FrameMetrics.DRAW_DURATION),
                    syncNs = metrics.getMetric(FrameMetrics.SYNC_DURATION),
                    droppedReports = droppedReports,
                )
            }
        } else invalidReports.incrementAndGet()
    }

    init {
        require(refreshRate.isFinite() && refreshRate > 0f) { "No observed display refresh rate" }
        fallbackBudgetNs = (1_000_000_000.0 / refreshRate).toLong()
        window.addOnFrameMetricsAvailableListener(listener, handler)
    }

    /** Call on the Activity thread, then drain outside that thread. */
    fun detach() {
        if (!detached) {
            // Pre-31 has no per-frame deadline: a changed display mode invalidates this run.
            if (Build.VERSION.SDK_INT < 31) assertTrue("Display mode changed during sampling; rerun with a fixed mode",
                window.decorView.display?.refreshRate == refreshRate)
            window.removeOnFrameMetricsAvailableListener(listener)
            detached = true
        }
    }

    fun snapshot(): List<NavigationFrameSample> {
        val drained = CountDownLatch(1)
        check(handler.post { drained.countDown() })
        assertTrue("Frame callback queue did not drain", drained.await(5, TimeUnit.SECONDS))
        return synchronized(frames) { frames.toList() }
    }

    override fun close() {
        worker.quitSafely()
        worker.join(5_000)
        assertTrue("Frame metrics worker did not stop", !worker.isAlive)
    }
}

internal fun NavigationFrameSummary.toJson(): JSONObject = JSONObject()
    .put("frames", frames).put("p50Ns", p50Ns).put("p95Ns", p95Ns).put("maxNs", maxNs)
    .put("slowFrames", slowFrames).put("over50ms", over50ms).put("slowFrameRatio", slowFrameRatio)
    .put("droppedReports", droppedReports)

internal fun List<NavigationFrameSample>.toJson(): JSONArray = JSONArray(map { sample ->
    JSONObject().put("vsyncNs", sample.vsyncNs).put("totalNs", sample.totalNs).put("budgetNs", sample.budgetNs)
        .put("layoutNs", sample.layoutNs).put("drawNs", sample.drawNs).put("syncNs", sample.syncNs)
        .put("droppedReports", sample.droppedReports)
})
