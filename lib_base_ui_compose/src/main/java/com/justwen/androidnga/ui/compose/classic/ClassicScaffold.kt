package com.justwen.androidnga.ui.compose.classic

import android.graphics.Color as AndroidColor
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import com.justwen.androidnga.ui.compose.miuix.findActivity
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import com.justwen.androidnga.ui.compose.widget.TopAppBarNavigationIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

const val CLASSIC_LONG_PRESS_REPEAT_MS = 5_000L

/**
 * Zero-recomposition overlay controller for Classic `scroll|enterAlways|snap` toolbars.
 *
 * Scroll updates write directly to [offsetPx] inside [NestedScrollConnection.onPostScroll] without
 * launching per-frame coroutines or resizing the underlying list; read [offsetPx] only inside
 * placement (`Modifier.offset { IntOffset(0, state.offsetPx.roundToInt()) }`) so scrolling never
 * triggers composition or list re-measurement.
 */
@Stable
class ClassicCollapsibleTopBarState(
    private val maxCollapsePx: Float,
    private val scope: CoroutineScope,
    private val enabledProvider: () -> Boolean,
    private val canSnapCollapsed: () -> Boolean,
    private val enterAlways: Boolean = true,
    private val consumePreScroll: Boolean = false,
    private val canCollapse: () -> Boolean = { true },
    private val distanceToTopPx: () -> Float = { 0f },
    private val onScrollDelta: ((consumedY: Float, source: NestedScrollSource) -> Unit)? = null,
) {
    var offsetPx by mutableFloatStateOf(0f)
        private set

    private var snapJob: Job? = null

    fun reset() {
        snapJob?.cancel()
        offsetPx = 0f
    }

    fun animateExpand() {
        if (offsetPx == 0f) return
        snapJob?.cancel()
        snapJob = scope.launch {
            animate(
                initialValue = offsetPx,
                targetValue = 0f,
                animationSpec = tween(160),
            ) { value, _ -> offsetPx = value }
        }
    }

    private fun applyOffsetDelta(deltaY: Float): Float {
        val previous = offsetPx
        val next = (previous + deltaY).coerceIn(-maxCollapsePx, 0f)
        val applied = next - previous
        if (applied != 0f) {
            snapJob?.cancel()
            offsetPx = next
        }
        return applied
    }

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            if (!consumePreScroll || !enabledProvider() || maxCollapsePx <= 0f) return Offset.Zero
            val dy = available.y
            val applied = when {
                dy < 0f && offsetPx > -maxCollapsePx && (offsetPx < 0f || canCollapse()) -> {
                    applyOffsetDelta(dy)
                }
                dy > 0f && offsetPx < 0f -> {
                    val expandableDy = if (enterAlways) {
                        dy
                    } else {
                        (dy - distanceToTopPx().coerceAtLeast(0f)).coerceAtLeast(0f)
                    }
                    if (expandableDy > 0f) applyOffsetDelta(expandableDy) else 0f
                }
                else -> 0f
            }
            if (applied != 0f) {
                onScrollDelta?.invoke(applied, source)
                return Offset(0f, applied)
            }
            return Offset.Zero
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            if (consumePreScroll) {
                if (consumed.y != 0f) onScrollDelta?.invoke(consumed.y, source)
                if (!enabledProvider() || maxCollapsePx <= 0f) return Offset.Zero
                if (available.y > 0f && offsetPx < 0f) {
                    val applied = applyOffsetDelta(available.y)
                    if (applied != 0f) {
                        onScrollDelta?.invoke(applied, source)
                        return Offset(0f, applied)
                    }
                }
                return Offset.Zero
            }
            onScrollDelta?.invoke(consumed.y, source)
            if (!enabledProvider() || maxCollapsePx <= 0f) return Offset.Zero
            val expandFromConsumed = consumed.y > 0f && (enterAlways || !canSnapCollapsed())
            val effectiveConsumedY = if (consumed.y < 0f || expandFromConsumed) consumed.y else 0f
            val deltaY = effectiveConsumedY + if (available.y > 0f && offsetPx < 0f) available.y else 0f
            if (deltaY != 0f) {
                snapJob?.cancel()
                offsetPx = (offsetPx + deltaY).coerceIn(-maxCollapsePx, 0f)
            }
            return Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            if (enabledProvider() && maxCollapsePx > 0f) {
                val current = offsetPx
                if (current < 0f && current > -maxCollapsePx) {
                    val target = if (!canSnapCollapsed() || current > -maxCollapsePx * 0.5f) {
                        0f
                    } else {
                        -maxCollapsePx
                    }
                    snapJob?.cancel()
                    animate(
                        initialValue = current,
                        targetValue = target,
                        animationSpec = tween(160),
                    ) { value, _ -> offsetPx = value }
                }
            }
            return Velocity.Zero
        }
    }
}

@Composable
fun rememberClassicCollapsibleTopBarState(
    maxCollapsePx: Float,
    enabled: Boolean,
    canSnapCollapsed: () -> Boolean = { true },
    enterAlways: Boolean = true,
    consumePreScroll: Boolean = false,
    canCollapse: () -> Boolean = { true },
    distanceToTopPx: () -> Float = { 0f },
    onScrollDelta: ((consumedY: Float, source: NestedScrollSource) -> Unit)? = null,
): ClassicCollapsibleTopBarState {
    val scope = rememberCoroutineScope()
    val currentEnabled by rememberUpdatedState(enabled)
    val currentCanSnap by rememberUpdatedState(canSnapCollapsed)
    val currentCanCollapse by rememberUpdatedState(canCollapse)
    val currentDistanceToTop by rememberUpdatedState(distanceToTopPx)
    val currentOnScrollDelta by rememberUpdatedState(onScrollDelta)
    return remember(maxCollapsePx, scope, enterAlways, consumePreScroll) {
        ClassicCollapsibleTopBarState(
            maxCollapsePx = maxCollapsePx,
            scope = scope,
            enabledProvider = { currentEnabled },
            canSnapCollapsed = { currentCanSnap() },
            enterAlways = enterAlways,
            consumePreScroll = consumePreScroll,
            canCollapse = { currentCanCollapse() },
            distanceToTopPx = { currentDistanceToTop() },
            onScrollDelta = { consumedY, source -> currentOnScrollDelta?.invoke(consumedY, source) },
        )
    }
}

/**
 * Rasterizes a menu [Drawable] with an opaque white tint so XML drawables tinted with
 * `?attr/colorControlNormal` (54% alpha in light themes) do not lose opacity when rendered
 * in Compose [Icon] with a custom tint.
 */
fun Drawable.toOpaqueIconBitmap(sizePx: Int): ImageBitmap {
    val copy = DrawableCompat.wrap(constantState?.newDrawable()?.mutate() ?: mutate())
    DrawableCompat.setTint(copy, AndroidColor.WHITE)
    return copy.toBitmap(sizePx, sizePx).asImageBitmap()
}

@Composable
fun ClassicSystemBarsEffect(
    statusBarColor: Color = LocalClassicColors.current.primaryDark,
    navigationBarColor: Color = if (isExpressiveComposition) {
        LocalClassicColors.current.windowBackground
    } else {
        LocalClassicColors.current.rowPrimary
    },
    darkTheme: Boolean = LocalClassicColors.current.isDark,
) {
    val view = LocalView.current
    val activity = remember(view) { view.context.findActivity() }
    SideEffect {
        val window = activity?.window ?: return@SideEffect
        @Suppress("DEPRECATION")
        window.statusBarColor = statusBarColor.toArgb()
        @Suppress("DEPRECATION")
        window.navigationBarColor = navigationBarColor.toArgb()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkTheme && statusBarColor.luminance() > 0.5f
            isAppearanceLightNavigationBars = !darkTheme && navigationBarColor.luminance() > 0.5f
        }
    }
}

@Composable
fun ClassicTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    containerColor: Color = LocalClassicColors.current.toolbarBackground,
    statusBarColor: Color = LocalClassicColors.current.primaryDark,
    elevation: Dp = ClassicDimens.toolbarElevation,
    applyStatusBarsPadding: Boolean = true,
    endPadding: Dp = 0.dp,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val effectiveElevation = if (expressive) 0.dp else elevation
    val effectiveEndPadding = if (expressive && endPadding == 0.dp) 4.dp else endPadding

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        contentColor = colors.toolbarText,
        shadowElevation = effectiveElevation,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (applyStatusBarsPadding) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(statusBarColor)
                        .statusBarsPadding(),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ClassicDimens.toolbarHeight)
                    .padding(start = if (expressive) 12.dp else 4.dp, end = if (expressive) 12.dp else effectiveEndPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (navigationIcon != null) {
                    if (expressive) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(ClassicShapes.pill)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center,
                        ) {
                            navigationIcon()
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                    } else {
                        navigationIcon()
                        Spacer(modifier = Modifier.width(20.dp))
                    }
                } else {
                    Spacer(modifier = Modifier.width(if (expressive) 4.dp else 12.dp))
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    title()
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        }
    }
}

/**
 * AppCompat Toolbar overflow button (40dp wide with 6dp start / 10dp end padding around the 24dp
 * MoreVert glyph), aligning its icon center with legacy ActionMenuPresenter overflow buttons.
 */
@Composable
fun ClassicOverflowIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "更多选项",
    tint: Color = LocalClassicColors.current.toolbarText,
) {
    val expressive = isExpressiveComposition
    val interactionSource = remember { MutableInteractionSource() }
    if (expressive) {
        Box(
            modifier = modifier
                .padding(start = 4.dp)
                .size(40.dp)
                .clip(ClassicShapes.pill)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true, color = tint),
                    role = Role.Button,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
        return
    }
    Box(
        modifier = modifier
            .width(40.dp)
            .height(48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = 20.dp, color = tint),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(start = 6.dp, end = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.MoreVert,
            contentDescription = contentDescription,
            tint = tint,
        )
    }
}

@Composable
fun ClassicOverflowIconButton(
    onClick: () -> Unit,
    tint: ColorProducer,
    modifier: Modifier = Modifier,
    contentDescription: String = "更多选项",
) {
    val expressive = isExpressiveComposition
    val interactionSource = remember { MutableInteractionSource() }
    val painter = rememberVectorPainter(Icons.Default.MoreVert)
    if (expressive) {
        Box(
            modifier = modifier
                .padding(start = 4.dp)
                .size(40.dp)
                .clip(ClassicShapes.pill)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(color = tint, bounded = true),
                    role = Role.Button,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painter,
                tint = tint,
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp),
            )
        }
        return
    }
    Box(
        modifier = modifier
            .width(40.dp)
            .height(48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = tint, bounded = false, radius = 20.dp),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(start = 6.dp, end = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painter,
            tint = tint,
            contentDescription = contentDescription,
        )
    }
}

@Composable
fun ClassicOverflowDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    overlapAnchor: Boolean = true,
    minWidth: Dp = ClassicDimens.menuMinWidth,
    offset: DpOffset = DpOffset(x = (-4).dp, y = 0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!expanded) return
    val colors = LocalClassicColors.current
    val density = LocalDensity.current
    val positionProvider = remember(overlapAnchor, offset, density) {
        val offsetXPx = with(density) { offset.x.roundToPx() }
        val offsetYPx = with(density) { offset.y.roundToPx() }
        val edgeMarginPx = with(density) { 4.dp.roundToPx() }
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val desiredX = if (layoutDirection == LayoutDirection.Ltr) {
                    anchorBounds.right - popupContentSize.width + offsetXPx
                } else {
                    anchorBounds.left - offsetXPx
                }
                val maxX = (windowSize.width - popupContentSize.width - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                val x = desiredX.coerceIn(edgeMarginPx, maxX)

                val rawY = if (overlapAnchor) {
                    anchorBounds.top + offsetYPx
                } else {
                    val below = anchorBounds.bottom + offsetYPx
                    if (below + popupContentSize.height <= windowSize.height - edgeMarginPx) {
                        below
                    } else {
                        anchorBounds.top - popupContentSize.height - offsetYPx
                    }
                }
                val maxY = (windowSize.height - popupContentSize.height - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                val y = rawY.coerceIn(edgeMarginPx, maxY)
                return IntOffset(x, y)
            }
        }
    }
    val expressive = isExpressiveComposition
    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            shape = if (expressive) ExpressiveShapes.menu else ClassicShapes.menu,
            color = colors.popupSurface,
            shadowElevation = if (expressive) 4.dp else ClassicDimens.menuElevation,
        ) {
            Column(
                modifier = Modifier
                    .width(IntrinsicSize.Max)
                    .widthIn(min = minWidth, max = 320.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = if (expressive) 6.dp else 0.dp),
                content = content,
            )
        }
    }
}

@Composable
fun ClassicOverflowMenuItem(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (expressive) {
                    Modifier
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                        .clip(RoundedCornerShape(12.dp))
                } else {
                    Modifier
                },
            )
            .heightIn(min = ClassicDimens.listRowMinHeight)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (expressive) 12.dp else ClassicDimens.spaceLG),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.textPrimary else colors.textDisabled,
            style = if (expressive) MaterialTheme.typography.bodyLarge else ClassicTextStyles.itemTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ClassicTopAppBarTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    Text(
        text = text,
        color = colors.toolbarText,
        style = if (expressive) MaterialTheme.typography.titleLarge else ClassicTextStyles.toolbarTitle,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
fun ClassicOptionActionMenu(
    optionActions: List<OptionMenuData>? = null,
    compactOverflow: Boolean = true,
) {
    if (optionActions.isNullOrEmpty()) return
    val colors = LocalClassicColors.current
    val tint = colors.toolbarText
    val showItems = optionActions.filter { it.type == OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW }
    val hideItems = optionActions.filter { it.type == OptionMenuData.OPTION_MENU_TYPE_HIDDEN }

    Row(verticalAlignment = Alignment.CenterVertically) {
        showItems.forEach { item ->
            val iconRes = item.icon
            if (iconRes != null) {
                IconButton(onClick = item.action) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = item.title,
                        tint = tint,
                    )
                }
            } else if (!item.title.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clickable(onClick = item.action)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item.title.orEmpty(),
                        color = tint,
                        style = ClassicTextStyles.button,
                    )
                }
            }
        }
        if (hideItems.isNotEmpty()) {
            var expanded by remember { mutableStateOf(false) }
            Box {
                if (compactOverflow) {
                    ClassicOverflowIconButton(onClick = { expanded = !expanded })
                } else {
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "更多选项",
                            tint = tint,
                        )
                    }
                }
                ClassicOverflowDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    overlapAnchor = compactOverflow,
                    minWidth = if (compactOverflow) 196.dp else 112.dp,
                    offset = if (compactOverflow) {
                        DpOffset(x = (-4).dp, y = 0.dp)
                    } else {
                        DpOffset(x = (-12).dp, y = 0.dp)
                    },
                ) {
                    hideItems.forEach { item ->
                        ClassicOverflowMenuItem(
                            text = item.title.orEmpty(),
                            onClick = {
                                expanded = false
                                item.action()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ClassicTopAppBarEx(
    topAppBarData: TopAppBarData,
    containerColor: Color = LocalClassicColors.current.toolbarBackground,
    statusBarColor: Color = LocalClassicColors.current.primaryDark,
    elevation: Dp = topAppBarData.elevation,
) {
    val toolbarText = LocalClassicColors.current.toolbarText
    ClassicTopAppBar(
        containerColor = containerColor,
        statusBarColor = statusBarColor,
        elevation = elevation,
        endPadding = topAppBarData.actionEndPadding,
        title = {
            val custom = topAppBarData.customTopBar
            if (custom != null) custom() else ClassicTopAppBarTitle(topAppBarData.title)
        },
        navigationIcon = if (topAppBarData.showNavigationIcon) {
            {
                IconButton(onClick = { topAppBarData.navigationIconAction?.invoke() }) {
                    Icon(
                        imageVector = when (topAppBarData.navigationIcon) {
                            TopAppBarNavigationIcon.Back -> Icons.AutoMirrored.Filled.ArrowBack
                            TopAppBarNavigationIcon.Menu -> Icons.Default.Menu
                        },
                        tint = toolbarText,
                        contentDescription = topAppBarData.navigationIcon.contentDescription,
                    )
                }
            }
        } else {
            null
        },
        actions = {
            ClassicOptionActionMenu(
                optionActions = topAppBarData.optionMenuData,
                compactOverflow = topAppBarData.actionEndPadding == 0.dp,
            )
        },
    )
}

/**
 * Material 2 circular 56dp FAB (or Material 3 Expressive 18dp tonal squircle FAB when expressive)
 * with optional 5-second hold-to-refresh matching legacy LongPressRepeater behavior.
 */
@Composable
fun ClassicFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPressRepeat: (() -> Unit)? = null,
    repeatIntervalMs: Long = CLASSIC_LONG_PRESS_REPEAT_MS,
    containerColor: Color = if (isExpressiveComposition) {
        MaterialTheme.colorScheme.primary
    } else {
        LocalClassicColors.current.accent
    },
    contentColor: Color = if (isExpressiveComposition) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        Color.White
    },
    icon: @Composable () -> Unit = {
        Icon(Icons.Default.Add, contentDescription = "Add", tint = contentColor)
    },
) {
    val expressive = isExpressiveComposition
    val fabShape = if (expressive) ExpressiveShapes.fab else ClassicShapes.pill
    val fabSize = if (expressive) 62.dp else ClassicDimens.fabSize
    val fabElevation = if (expressive) 4.dp else ClassicDimens.fabElevation
    val gestureModifier = Modifier.longPressRepeatable(
        onClick = onClick,
        onLongPressRepeat = onLongPressRepeat,
        role = Role.Button,
        repeatIntervalMs = repeatIntervalMs,
        indication = ripple(bounded = true, color = contentColor),
    )

    Box(
        modifier = modifier
            .size(fabSize)
            .shadow(elevation = fabElevation, shape = fabShape)
            .clip(fabShape)
            .background(containerColor)
            .then(gestureModifier),
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

@Composable
fun ClassicScaffold(
    topAppBarData: TopAppBarData = TopAppBarData("App"),
    fabClick: (() -> Unit)? = null,
    containerColor: Color = if (isExpressiveComposition) {
        LocalClassicColors.current.windowBackground
    } else {
        LocalClassicColors.current.rowPrimary
    },
    statusBarColor: Color = LocalClassicColors.current.primaryDark,
    consumeNavigationBarPadding: Boolean = true,
    appContent: @Composable (() -> Unit)? = null,
) {
    val colors = LocalClassicColors.current
    ClassicSystemBarsEffect(
        statusBarColor = statusBarColor,
        navigationBarColor = if (consumeNavigationBarPadding) containerColor else Color.Transparent,
        darkTheme = colors.isDark,
    )
    Scaffold(
        containerColor = containerColor,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ClassicTopAppBarEx(
                topAppBarData = topAppBarData,
                statusBarColor = statusBarColor,
            )
        },
        floatingActionButton = {
            if (fabClick != null) {
                ClassicFab(
                    onClick = fabClick,
                    modifier = Modifier.navigationBarsPadding(),
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(if (consumeNavigationBarPadding) Modifier.navigationBarsPadding() else Modifier),
        ) {
            appContent?.invoke()
        }
    }
}
