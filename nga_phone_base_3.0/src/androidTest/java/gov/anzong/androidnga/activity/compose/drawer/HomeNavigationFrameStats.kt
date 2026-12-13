package gov.anzong.androidnga.activity.compose.drawer

import kotlin.math.ceil

/** Test-only values; no Android dependency so the statistics can be exercised on the host JVM. */
internal data class NavigationFrameSample(
    val vsyncNs: Long,
    val totalNs: Long,
    val budgetNs: Long,
    val layoutNs: Long = 0,
    val drawNs: Long = 0,
    val syncNs: Long = 0,
    val droppedReports: Int = 0,
)

internal data class NavigationFrameSummary(
    val frames: Int,
    val p50Ns: Long,
    val p95Ns: Long,
    val maxNs: Long,
    val slowFrames: Int,
    val over50ms: Int,
    val slowFrameRatio: Double,
    val droppedReports: Int,
)

internal object HomeNavigationFrameStats {
    /** Nearest-rank quantiles, with each frame's own deadline/observed display budget. */
    fun summarize(samples: List<NavigationFrameSample>): NavigationFrameSummary {
        require(samples.isNotEmpty()) { "A verified transition must contain real Window frames" }
        require(samples.all { it.totalNs > 0 && it.budgetNs > 0 && it.droppedReports >= 0 }) {
            "Invalid duration, budget or missing-report count"
        }
        val durations = samples.map { it.totalNs }.sorted()
        fun percentile(fraction: Double): Long = durations[(ceil(durations.size * fraction).toInt() - 1).coerceAtLeast(0)]
        val slow = samples.count { it.totalNs > it.budgetNs }
        return NavigationFrameSummary(
            frames = samples.size,
            p50Ns = percentile(.50),
            p95Ns = percentile(.95),
            maxNs = durations.last(),
            slowFrames = slow,
            over50ms = durations.count { it > 50_000_000L },
            slowFrameRatio = slow.toDouble() / samples.size,
            droppedReports = samples.sumOf { it.droppedReports },
        )
    }

    /** Vsync timestamps and switch boundaries both use System.nanoTime(), never callback arrival. */
    fun during(samples: List<NavigationFrameSample>, startNs: Long, endNs: Long): List<NavigationFrameSample> {
        require(startNs < endNs) { "Empty or reversed transition interval" }
        return samples.filter { it.vsyncNs >= startNs && it.vsyncNs < endNs }
    }
}
