package gov.anzong.androidnga.ui.reader

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val BOTTOM_PULL_THRESHOLD = 64.dp
private val BOTTOM_PULL_MAX_OFFSET = 104.dp
private val BOTTOM_PULL_REFRESHING_OFFSET = 56.dp
private const val BOTTOM_PULL_DRAG_MULTIPLIER = 0.55f
private const val BOTTOM_PULL_MAX_RAW_FACTOR = 4f

internal enum class BottomPullPhase {
    Idle,
    Pulling,
    ThresholdReached,
    Refreshing,
}

internal fun canBottomPullRefresh(
    isCacheMode: Boolean,
    isSingleReplyMode: Boolean,
    isSinglePidMode: Boolean,
    isLastPage: Boolean,
    hasFloors: Boolean,
): Boolean = !isCacheMode && !isSingleReplyMode && !isSinglePidMode && isLastPage && hasFloors

internal fun computeBottomPullOffset(
    rawPullPx: Float,
    triggerThresholdPx: Float,
    maxOffsetPx: Float,
    dragMultiplier: Float = BOTTOM_PULL_DRAG_MULTIPLIER,
): Float {
    if (rawPullPx <= 0f || triggerThresholdPx <= 0f) return 0f
    val linear = rawPullPx * dragMultiplier
    if (linear <= triggerThresholdPx) return linear
    val maxExtra = (maxOffsetPx - triggerThresholdPx).coerceAtLeast(0f)
    if (maxExtra == 0f) return triggerThresholdPx
    val over = linear - triggerThresholdPx
    return triggerThresholdPx + maxExtra * (over / (over + maxExtra))
}

/** Tracks whether an in-flight page refresh originated from the bottom pull gesture. */
internal class BottomRefreshTracker {
    var active by mutableStateOf(false)
        private set
    private var sawRefreshing = false
    private var baselineTotalPages = 0
    private var baselineFloorCount = 0

    fun markTriggered(totalPages: Int, floorCount: Int) {
        active = true
        sawRefreshing = false
        baselineTotalPages = totalPages
        baselineFloorCount = floorCount
    }

    /**
     * Reconciles external [isRefreshing] changes. Returns the updated total page count when a
     * bottom refresh finishes with new pages while the current page's floor count did not grow.
     */
    fun onRefreshState(isRefreshing: Boolean, totalPages: Int, floorCount: Int): Int? {
        if (!active) return null
        if (isRefreshing) {
            sawRefreshing = true
            return null
        }
        if (sawRefreshing) {
            active = false
            sawRefreshing = false
            return totalPages.takeIf { it > baselineTotalPages && floorCount <= baselineFloorCount }
        }
        return null
    }

    fun cancelIfNeverStarted(): Boolean {
        if (active && !sawRefreshing) {
            active = false
            return true
        }
        return false
    }
}

@Stable
internal class BottomPullRefreshState(
    private val triggerThresholdPx: Float,
    private val maxOffsetPx: Float,
    private val refreshingOffsetPx: Float,
    private val scope: CoroutineScope,
    private val enabledProvider: () -> Boolean,
    private val isExternalRefreshingProvider: () -> Boolean,
    private val canScrollForwardProvider: () -> Boolean,
    private val onTriggerRefresh: () -> Unit,
    private val animateOffset: (from: Float, to: Float, onUpdate: (Float) -> Unit) -> Job = { from, to, onUpdate ->
        scope.launch {
            animate(
                initialValue = from,
                targetValue = to,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) { value, _ -> onUpdate(value) }
        }
    },
) {
    private val maxRawPullPx = triggerThresholdPx * BOTTOM_PULL_MAX_RAW_FACTOR
    private var rawPullPx = 0f
    private var animationJob: Job? = null

    var offsetPx by mutableFloatStateOf(0f)
        private set

    var phase by mutableStateOf(BottomPullPhase.Idle)
        private set

    val progress: Float
        get() = if (triggerThresholdPx > 0f) (offsetPx / triggerThresholdPx).coerceIn(0f, 1f) else 0f

    val isVisible: Boolean
        get() = offsetPx > 0.5f || phase == BottomPullPhase.Refreshing

    private fun applyRawPull() {
        val nextOffset = computeBottomPullOffset(rawPullPx, triggerThresholdPx, maxOffsetPx)
        offsetPx = nextOffset
        phase = when {
            rawPullPx <= 0f -> BottomPullPhase.Idle
            nextOffset >= triggerThresholdPx -> BottomPullPhase.ThresholdReached
            else -> BottomPullPhase.Pulling
        }
    }

    private fun settleTo(target: Float) {
        animationJob?.cancel()
        if (offsetPx == target) return
        animationJob = animateOffset(offsetPx, target) { offsetPx = it }
    }

    fun onRefreshingChanged(isBottomRefreshing: Boolean) {
        if (!isBottomRefreshing && phase == BottomPullPhase.Refreshing) {
            rawPullPx = 0f
            phase = BottomPullPhase.Idle
            settleTo(0f)
        }
    }

    fun onEnabledChanged(enabled: Boolean) {
        if (!enabled && phase != BottomPullPhase.Refreshing && (rawPullPx > 0f || offsetPx > 0f)) {
            rawPullPx = 0f
            phase = BottomPullPhase.Idle
            settleTo(0f)
        }
    }

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            if (phase == BottomPullPhase.Refreshing || rawPullPx <= 0f || available.y <= 0f) return Offset.Zero
            animationJob?.cancel()
            val nextRaw = (rawPullPx - available.y).coerceAtLeast(0f)
            val consumedY = rawPullPx - nextRaw
            rawPullPx = nextRaw
            applyRawPull()
            return Offset(0f, consumedY)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
            if (!enabledProvider() || phase == BottomPullPhase.Refreshing || isExternalRefreshingProvider()) {
                return Offset.Zero
            }
            if (canScrollForwardProvider()) return Offset.Zero
            animationJob?.cancel()
            if (rawPullPx == 0f && offsetPx > 0f) {
                rawPullPx = (offsetPx / BOTTOM_PULL_DRAG_MULTIPLIER).coerceAtMost(maxRawPullPx)
            }
            rawPullPx = (rawPullPx - available.y).coerceIn(0f, maxRawPullPx)
            applyRawPull()
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (phase == BottomPullPhase.Refreshing) return Velocity.Zero
            if (rawPullPx <= 0f && offsetPx <= 0f) return Velocity.Zero
            val shouldTrigger = enabledProvider() && !isExternalRefreshingProvider() && offsetPx >= triggerThresholdPx
            rawPullPx = 0f
            if (shouldTrigger) {
                phase = BottomPullPhase.Refreshing
                settleTo(refreshingOffsetPx)
                onTriggerRefresh()
            } else {
                phase = BottomPullPhase.Idle
                settleTo(0f)
            }
            return Velocity(0f, available.y)
        }
    }
}

@Composable
internal fun rememberBottomPullRefreshState(
    enabled: Boolean,
    isBottomRefreshing: Boolean,
    isExternalRefreshing: Boolean,
    canScrollForward: () -> Boolean,
    onRefresh: () -> Unit,
): BottomPullRefreshState {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val thresholdPx = with(density) { BOTTOM_PULL_THRESHOLD.toPx() }
    val maxOffsetPx = with(density) { BOTTOM_PULL_MAX_OFFSET.toPx() }
    val refreshingOffsetPx = with(density) { BOTTOM_PULL_REFRESHING_OFFSET.toPx() }
    val currentEnabled by rememberUpdatedState(enabled)
    val currentExternalRefreshing by rememberUpdatedState(isExternalRefreshing)
    val currentCanScrollForward by rememberUpdatedState(canScrollForward)
    val currentOnRefresh by rememberUpdatedState(onRefresh)

    val state = remember(thresholdPx, maxOffsetPx, refreshingOffsetPx, scope) {
        BottomPullRefreshState(
            triggerThresholdPx = thresholdPx,
            maxOffsetPx = maxOffsetPx,
            refreshingOffsetPx = refreshingOffsetPx,
            scope = scope,
            enabledProvider = { currentEnabled },
            isExternalRefreshingProvider = { currentExternalRefreshing },
            canScrollForwardProvider = { currentCanScrollForward() },
            onTriggerRefresh = { currentOnRefresh() },
        )
    }

    LaunchedEffect(isBottomRefreshing) { state.onRefreshingChanged(isBottomRefreshing) }
    LaunchedEffect(enabled) { state.onEnabledChanged(enabled) }

    val haptic = LocalHapticFeedback.current
    var wasThresholdReached by remember { mutableStateOf(false) }
    val thresholdReached = state.phase == BottomPullPhase.ThresholdReached
    LaunchedEffect(thresholdReached) {
        if (thresholdReached && !wasThresholdReached) {
            haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }
        wasThresholdReached = thresholdReached
    }

    return state
}

@Composable
internal fun ArticleBottomPullRefreshBox(
    state: BottomPullRefreshState,
    isMiuix: Boolean,
    indicatorBottomPadding: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .nestedScroll(state.nestedScrollConnection),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = -state.offsetPx },
            content = content,
        )
        if (state.isVisible) {
            BottomPullIndicator(
                phase = state.phase,
                progressProvider = { state.progress },
                isMiuix = isMiuix,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = indicatorBottomPadding)
                    .graphicsLayer {
                        val p = if (state.phase == BottomPullPhase.Refreshing) 1f else state.progress
                        alpha = (p * 1.4f).coerceIn(0f, 1f)
                        translationY = (1f - p) * 16.dp.toPx()
                    },
            )
        }
    }
}

@Composable
private fun BottomPullIndicator(
    phase: BottomPullPhase,
    progressProvider: () -> Float,
    isMiuix: Boolean,
    modifier: Modifier = Modifier,
) {
    val label = when (phase) {
        BottomPullPhase.ThresholdReached -> "松手刷新"
        BottomPullPhase.Refreshing -> "正在刷新"
        else -> "上拉刷新"
    }
    if (isMiuix) {
        val activeColor = if (phase == BottomPullPhase.ThresholdReached) {
            MiuixTheme.colorScheme.primary
        } else {
            MiuixTheme.colorScheme.onSurfaceVariantSummary
        }
        Row(
            modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (phase == BottomPullPhase.Refreshing) {
                InfiniteProgressIndicator(
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    size = 16.dp,
                )
            } else {
                PullProgressRing(
                    progressProvider = progressProvider,
                    color = activeColor,
                    trackColor = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.22f),
                    size = 16.dp,
                )
            }
            MiuixText(
                text = label,
                color = activeColor,
                style = MiuixTheme.textStyles.footnote1,
            )
        }
    } else {
        val colors = LocalClassicColors.current
        val expressive = isExpressiveComposition
        val containerColor = when {
            expressive -> MaterialTheme.colorScheme.surfaceContainerHigh
            colors.isDark -> Color(0xFF424242)
            else -> Color.White
        }
        val accentColor = if (expressive) MaterialTheme.colorScheme.primary else colors.accent
        val secondaryTextColor = if (expressive) MaterialTheme.colorScheme.onSurfaceVariant else colors.textSecondary
        val activeTextColor = if (phase == BottomPullPhase.ThresholdReached) accentColor else secondaryTextColor

        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(20.dp),
            color = containerColor,
            shadowElevation = 3.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (phase == BottomPullPhase.Refreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = accentColor,
                        strokeWidth = 2.dp,
                    )
                } else {
                    PullProgressRing(
                        progressProvider = progressProvider,
                        color = accentColor,
                        trackColor = secondaryTextColor.copy(alpha = 0.22f),
                        size = 16.dp,
                    )
                }
                Text(
                    text = label,
                    color = activeTextColor,
                    style = if (expressive) MaterialTheme.typography.labelMedium else ClassicTextStyles.caption,
                )
            }
        }
    }
}

@Composable
private fun PullProgressRing(
    progressProvider: () -> Float,
    color: Color,
    trackColor: Color,
    size: Dp,
) {
    Canvas(modifier = Modifier.size(size)) {
        val strokeWidth = 2.dp.toPx()
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        drawCircle(color = trackColor, style = stroke)
        val sweep = 360f * progressProvider().coerceIn(0f, 1f)
        if (sweep > 0f) {
            drawArc(
                color = color,
                startAngle = 90f,
                sweepAngle = sweep,
                useCenter = false,
                style = stroke,
            )
        }
    }
}
