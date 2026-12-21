package com.justwen.androidnga.ui.compose.classic

import android.graphics.Color as AndroidColor
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import com.justwen.androidnga.ui.compose.miuix.findActivity
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import com.justwen.androidnga.ui.compose.widget.TopAppBarNavigationIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val CLASSIC_LONG_PRESS_REPEAT_MS = 5_000L
val ClassicToolbarHeight = 56.dp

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
    navigationBarColor: Color = LocalClassicColors.current.rowPrimary,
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
            isAppearanceLightStatusBars = false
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
    containerColor: Color = LocalClassicColors.current.primary,
    statusBarColor: Color = LocalClassicColors.current.primaryDark,
    elevation: Dp = 4.dp,
    applyStatusBarsPadding: Boolean = true,
    endPadding: Dp = 0.dp,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        contentColor = Color.White,
        shadowElevation = elevation,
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
                    .height(ClassicToolbarHeight)
                    .padding(start = 4.dp, end = endPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (navigationIcon != null) {
                    navigationIcon()
                    Spacer(modifier = Modifier.width(20.dp))
                } else {
                    Spacer(modifier = Modifier.width(12.dp))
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
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .width(40.dp)
            .height(48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = 20.dp, color = Color.White),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(start = 6.dp, end = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.MoreVert,
            contentDescription = contentDescription,
            tint = Color.White,
        )
    }
}

@Composable
fun ClassicOverflowDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    overlapAnchor: Boolean = true,
    minWidth: Dp = 196.dp,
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
    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            shape = RoundedCornerShape(2.dp),
            color = colors.dialogSurface,
            shadowElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier
                    .width(IntrinsicSize.Max)
                    .widthIn(min = minWidth)
                    .padding(vertical = 8.dp)
                    .verticalScroll(rememberScrollState()),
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
    DropdownMenuItem(
        text = {
            Text(
                text = text,
                color = if (enabled) colors.textPrimary else colors.textDisabled,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 16.dp),
        onClick = onClick,
    )
}

@Composable
fun ClassicTopAppBarTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 20.sp,
        fontWeight = FontWeight.Medium,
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
                        tint = Color.White,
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
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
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
                            tint = Color.White,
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
    containerColor: Color = LocalClassicColors.current.primary,
    statusBarColor: Color = LocalClassicColors.current.primaryDark,
    elevation: Dp = topAppBarData.elevation,
) {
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
                        tint = Color.White,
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
 * Material 2 circular 56dp FAB with optional 5-second hold-to-refresh matching legacy
 * LongPressRepeater behavior on topic/article screens.
 */
@Composable
fun ClassicFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPressRepeat: (() -> Unit)? = null,
    repeatIntervalMs: Long = CLASSIC_LONG_PRESS_REPEAT_MS,
    containerColor: Color = LocalClassicColors.current.accent,
    contentColor: Color = Color.White,
    icon: @Composable () -> Unit = {
        Icon(Icons.Default.Add, contentDescription = "Add", tint = contentColor)
    },
) {
    val gestureModifier = Modifier.longPressRepeatable(
        onClick = onClick,
        onLongPressRepeat = onLongPressRepeat,
        role = Role.Button,
        repeatIntervalMs = repeatIntervalMs,
    )

    Box(
        modifier = modifier
            .size(56.dp)
            .shadow(elevation = 6.dp, shape = CircleShape)
            .clip(CircleShape)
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
    containerColor: Color = LocalClassicColors.current.rowPrimary,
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
