package gov.anzong.androidnga.gallery

import androidx.compose.animation.core.FloatExponentialDecaySpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.miuix.MiuixLoading
import com.justwen.androidnga.ui.compose.miuix.MiuixMessage
import com.justwen.androidnga.ui.compose.miuix.isMiuixComposition
import gov.anzong.androidnga.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val MIN_SCALE = 1f
private const val MAX_SCALE = 10f
private const val DOUBLE_TAP_MID_SCALE = 2.5f
private const val DOUBLE_TAP_HIGH_SCALE = 5f
private const val ZOOM_ACTIVE_THRESHOLD = 1.01f
private const val ZOOM_SNAP_THRESHOLD = 1.02f
private const val EDGE_EPSILON = 1f
private const val DOUBLE_TAP_ANIM_DURATION_MS = 220
private const val FLING_MIN_VELOCITY = 120f

/**
 * Pure Compose zoomable gallery pager powered by Coil and [HorizontalPager].
 * Supports pinch-to-zoom, bounded panning with edge handoff to the pager,
 * double-tap zoom toggle, and single-tap callback.
 */
@Composable
fun ImageZoomPager(
    urls: List<String>,
    initialIndex: Int,
    onPageSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onTap: (() -> Unit)? = null,
) {
    if (urls.isEmpty()) return

    val currentOnPageSelected by rememberUpdatedState(onPageSelected)
    val currentOnTap by rememberUpdatedState(onTap)

    val safeInitialIndex = initialIndex.coerceIn(0, urls.lastIndex)
    val pagerState = rememberPagerState(
        initialPage = safeInitialIndex,
        pageCount = { urls.size },
    )

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                currentOnPageSelected(page)
            }
    }

    HorizontalPager(
        state = pagerState,
        modifier = modifier.fillMaxSize(),
        key = { index -> "$index:${urls[index]}" },
        beyondViewportPageCount = 1,
    ) { page ->
        ZoomableImagePage(
            url = urls[page],
            isSettledPage = pagerState.settledPage == page,
            onTap = { currentOnTap?.invoke() },
        )
    }
}

@Composable
private fun ZoomableImagePage(
    url: String,
    isSettledPage: Boolean,
    onTap: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val currentOnTap by rememberUpdatedState(onTap)

    var scale by remember(url) { mutableFloatStateOf(MIN_SCALE) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var imageSize by remember(url) { mutableStateOf(Size.Unspecified) }
    var zoomAnimationJob by remember(url) { mutableStateOf<Job?>(null) }

    LaunchedEffect(isSettledPage) {
        if (!isSettledPage) {
            zoomAnimationJob?.cancel()
            scale = MIN_SCALE
            offset = Offset.Zero
        }
    }

    val imageRequest = remember(url, context) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { newSize ->
                containerSize = newSize
                if (scale > MIN_SCALE) {
                    offset = clampOffset(offset, newSize, imageSize, scale)
                }
            }
            .pointerInput(url) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    zoomAnimationJob?.cancel()
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    var pastTouchSlop = false
                    var didPanWhileZoomed = false
                    var wasCanceled = false
                    val touchSlop = viewConfiguration.touchSlop
                    var zoomAcc = 1f
                    var panAcc = Offset.Zero

                    do {
                        val event = awaitPointerEvent()
                        val canceled = event.changes.any { it.isConsumed }
                        if (canceled) {
                            wasCanceled = true
                        } else {
                            val pointerCount = event.changes.count { it.pressed }
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()

                            if (pointerCount == 1) {
                                event.changes.firstOrNull { it.pressed }?.let { active ->
                                    velocityTracker.addPosition(active.uptimeMillis, active.position)
                                }
                            } else {
                                velocityTracker.resetTracking()
                            }

                            if (!pastTouchSlop) {
                                zoomAcc *= zoomChange
                                panAcc += panChange
                                val centroidSize = event.calculateCentroidSize(useCurrent = false)
                                val zoomMotion = abs(1f - zoomAcc) * centroidSize
                                val panMotion = panAcc.getDistance()
                                if (pointerCount > 1 || zoomMotion > touchSlop || panMotion > touchSlop) {
                                    pastTouchSlop = true
                                }
                            }

                            if (pastTouchSlop) {
                                val isPinching = pointerCount > 1 || abs(zoomChange - 1f) > 0.001f
                                if (isPinching) {
                                    didPanWhileZoomed = false
                                    val oldScale = scale
                                    val newScale = (oldScale * zoomChange).coerceIn(MIN_SCALE, MAX_SCALE)
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    val center = Offset(
                                        x = containerSize.width / 2f,
                                        y = containerSize.height / 2f,
                                    )
                                    val scaleFactor = if (oldScale > 0f) newScale / oldScale else 1f
                                    val rawOffset = if (
                                        centroid != Offset.Unspecified &&
                                        centroid.x.isFinite() &&
                                        centroid.y.isFinite()
                                    ) {
                                        offset * scaleFactor + panChange + (centroid - center) * (1f - scaleFactor)
                                    } else {
                                        offset * scaleFactor + panChange
                                    }
                                    scale = newScale
                                    offset = if (newScale <= ZOOM_ACTIVE_THRESHOLD) {
                                        Offset.Zero
                                    } else {
                                        clampOffset(rawOffset, containerSize, imageSize, newScale)
                                    }
                                    event.changes.forEach { change ->
                                        if (change.positionChanged()) change.consume()
                                    }
                                } else if (scale > ZOOM_ACTIVE_THRESHOLD) {
                                    val maxOffset = calculateMaxOffset(containerSize, imageSize, scale)
                                    val atLeftEdgeDraggingRight =
                                        offset.x >= maxOffset.x - EDGE_EPSILON && panChange.x > 0f
                                    val atRightEdgeDraggingLeft =
                                        offset.x <= -maxOffset.x + EDGE_EPSILON && panChange.x < 0f
                                    val isMostlyHorizontal = abs(panChange.x) > abs(panChange.y)

                                    if (isMostlyHorizontal && (atLeftEdgeDraggingRight || atRightEdgeDraggingLeft)) {
                                        // Leave unconsumed so HorizontalPager can swipe to the adjacent page.
                                    } else {
                                        didPanWhileZoomed = true
                                        offset = clampOffset(offset + panChange, containerSize, imageSize, scale)
                                        event.changes.forEach { change ->
                                            if (change.positionChanged()) change.consume()
                                        }
                                    }
                                }
                                // When scale <= ZOOM_ACTIVE_THRESHOLD and single finger: leave unconsumed
                                // so HorizontalPager swipes between images without interference.
                            }
                        }
                    } while (!wasCanceled && event.changes.any { it.pressed })

                    if (scale < ZOOM_SNAP_THRESHOLD) {
                        scale = MIN_SCALE
                        offset = Offset.Zero
                    } else if (!wasCanceled && didPanWhileZoomed) {
                        val velocity = velocityTracker.calculateVelocity()
                        if (abs(velocity.x) > FLING_MIN_VELOCITY || abs(velocity.y) > FLING_MIN_VELOCITY) {
                            val currentScale = scale
                            val decay = FloatExponentialDecaySpec(frictionMultiplier = 1.6f)
                            zoomAnimationJob = coroutineScope.launch {
                                launch {
                                    var prevX = offset.x
                                    animateDecay(prevX, velocity.x, decay) { value, _ ->
                                        val deltaX = value - prevX
                                        prevX = value
                                        offset = clampOffset(
                                            Offset(offset.x + deltaX, offset.y),
                                            containerSize,
                                            imageSize,
                                            currentScale,
                                        )
                                    }
                                }
                                launch {
                                    var prevY = offset.y
                                    animateDecay(prevY, velocity.y, decay) { value, _ ->
                                        val deltaY = value - prevY
                                        prevY = value
                                        offset = clampOffset(
                                            Offset(offset.x, offset.y + deltaY),
                                            containerSize,
                                            imageSize,
                                            currentScale,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .pointerInput(url) {
                detectTapGestures(
                    onDoubleTap = { tapOffset ->
                        zoomAnimationJob?.cancel()
                        val startScale = scale
                        val startOffset = offset
                        val targetScale = when {
                            startScale < DOUBLE_TAP_MID_SCALE - 0.1f -> DOUBLE_TAP_MID_SCALE
                            startScale < DOUBLE_TAP_HIGH_SCALE - 0.2f -> DOUBLE_TAP_HIGH_SCALE
                            else -> MIN_SCALE
                        }
                        val targetOffset = if (targetScale <= ZOOM_ACTIVE_THRESHOLD) {
                            Offset.Zero
                        } else {
                            val center = Offset(
                                x = containerSize.width / 2f,
                                y = containerSize.height / 2f,
                            )
                            val scaleFactor = if (startScale > 0f) targetScale / startScale else targetScale
                            val rawOffset = startOffset * scaleFactor + (tapOffset - center) * (1f - scaleFactor)
                            clampOffset(rawOffset, containerSize, imageSize, targetScale)
                        }
                        zoomAnimationJob = coroutineScope.launch {
                            animate(
                                initialValue = 0f,
                                targetValue = 1f,
                                animationSpec = tween(durationMillis = DOUBLE_TAP_ANIM_DURATION_MS),
                            ) { fraction, _ ->
                                scale = startScale + (targetScale - startScale) * fraction
                                offset = Offset(
                                    x = startOffset.x + (targetOffset.x - startOffset.x) * fraction,
                                    y = startOffset.y + (targetOffset.y - startOffset.y) * fraction,
                                )
                            }
                        }
                    },
                    onTap = {
                        currentOnTap()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val miuix = isMiuixComposition
        var attempt by remember(url) { mutableIntStateOf(0) }
        // Coil 2: restart only this painter. The pager, transforms and sibling requests stay alive.
        key(attempt) {
            SubcomposeAsyncImage(
                model = imageRequest,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
                onSuccess = { state ->
                    imageSize = state.painter.intrinsicSize
                },
                loading = {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (miuix) {
                            MiuixLoading()
                        } else {
                            CircularProgressIndicator(color = LocalClassicColors.current.accent)
                        }
                    }
                },
                error = {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val failure = stringResource(R.string.gallery_load_failed)
                        if (miuix) {
                            MiuixMessage(failure, actionText = stringResource(R.string.btn_reload), onAction = { attempt++ })
                        } else {
                            Text(failure, color = LocalClassicColors.current.textSecondary)
                        }
                    }
                },
                success = {
                    SubcomposeAsyncImageContent(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            },
                        contentScale = ContentScale.Fit,
                    )
                },
            )
        }
    }
}

private fun calculateMaxOffset(
    containerSize: IntSize,
    imageSize: Size,
    scale: Float,
): Offset {
    if (containerSize.width <= 0 || containerSize.height <= 0 || scale <= MIN_SCALE) {
        return Offset.Zero
    }
    val cw = containerSize.width.toFloat()
    val ch = containerSize.height.toFloat()
    val (fittedW, fittedH) = if (
        imageSize != Size.Unspecified &&
        imageSize.width.isFinite() &&
        imageSize.height.isFinite() &&
        imageSize.width > 0f &&
        imageSize.height > 0f
    ) {
        val fitScale = minOf(cw / imageSize.width, ch / imageSize.height)
        (imageSize.width * fitScale) to (imageSize.height * fitScale)
    } else {
        cw to ch
    }
    val maxX = ((fittedW * scale - cw) / 2f).coerceAtLeast(0f)
    val maxY = ((fittedH * scale - ch) / 2f).coerceAtLeast(0f)
    return Offset(maxX, maxY)
}

private fun clampOffset(
    offset: Offset,
    containerSize: IntSize,
    imageSize: Size,
    scale: Float,
): Offset {
    val max = calculateMaxOffset(containerSize, imageSize, scale)
    return Offset(
        x = offset.x.coerceIn(-max.x, max.x),
        y = offset.y.coerceIn(-max.y, max.y),
    )
}
