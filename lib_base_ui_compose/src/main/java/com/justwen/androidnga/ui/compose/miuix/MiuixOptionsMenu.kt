package com.justwen.androidnga.ui.compose.miuix

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.drawable.Drawable
import android.view.MenuItem
import android.view.Window
import androidx.annotation.DrawableRes
import androidx.appcompat.view.menu.MenuItemImpl
import androidx.appcompat.widget.PopupMenu
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.get
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.justwen.androidnga.ui.compose.classic.toOpaqueIconBitmap
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.ListPopupDefaults
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.window.LocalWindowComponentFrame
import top.yukonga.miuix.kmp.window.WindowComponentFrame
import top.yukonga.miuix.kmp.theme.LocalDismissState
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Miuix replacements for classic icons, registered once by the app: options-menu entries are
 * matched by item id, OptionMenuData actions by their classic drawable. Icons without a
 * registered replacement keep the classic drawable, tinted with the Miuix content colour.
 */
object MiuixMenuIcons {
    private val byItemId = HashMap<Int, Int>()
    private val byClassicIcon = HashMap<Int, Int>()

    fun registerMenuItem(itemId: Int, @DrawableRes miuixIcon: Int) {
        byItemId[itemId] = miuixIcon
    }

    fun registerIcon(@DrawableRes classicIcon: Int, @DrawableRes miuixIcon: Int) {
        byClassicIcon[classicIcon] = miuixIcon
    }

    internal fun forItem(itemId: Int): Int? = byItemId[itemId]

    internal fun forIcon(classicIcon: Int?): Int? = classicIcon?.let { byClassicIcon[it] ?: it }
}

/** One visible options-menu entry of a legacy host, ready to render in a Miuix top bar. */
class MiuixMenuEntry internal constructor(
    val item: MenuItem,
    val title: String,
    val icon: Drawable?,
    val asAction: Boolean,
    val enabled: Boolean,
)

/** A plain Miuix action for screens that do not use an Android options menu. */
class MiuixAction(
    val title: String,
    val icon: ImageVector? = null,
    @param:DrawableRes val iconRes: Int? = null,
    val alwaysShow: Boolean = false,
    val enabled: Boolean = true,
    // null preserves a normal action; non-null (including zero) reserves the fixed badge hit box.
    val badgeCount: Int? = null,
    val onClick: () -> Unit,
)

/**
 * Builds the host's options menu exactly as the classic toolbar does: the Activity and every
 * attached fragment receive onCreateOptionsMenu/onPrepareOptionsMenu through the window
 * callback, so menu logic stays with its existing owners.
 */
@Composable
fun rememberHostOptionsMenu(activity: Activity?): List<MiuixMenuEntry> {
    val chrome = (activity as? MiuixChromeOwner)?.miuixChrome
    val generation = chrome?.menuGeneration ?: 0
    var resumeCount by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeCount++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val entries by produceState(emptyList(), activity, generation, resumeCount) {
        value = activity?.let(::buildHostOptionsMenu).orEmpty()
    }
    return entries
}

private fun buildHostOptionsMenu(activity: Activity): List<MiuixMenuEntry> {
    val decor = activity.window?.decorView ?: return emptyList()
    val menu = PopupMenu(activity, decor).menu
    if (!activity.onCreatePanelMenu(Window.FEATURE_OPTIONS_PANEL, menu)) return emptyList()
    activity.onPreparePanel(Window.FEATURE_OPTIONS_PANEL, null, menu)
    val entries = ArrayList<MiuixMenuEntry>(menu.size())
    for (index in 0 until menu.size()) {
        val item = menu[index]
        if (!item.isVisible) continue
        entries += MiuixMenuEntry(
            item = item,
            title = item.title?.toString().orEmpty(),
            icon = item.icon,
            asAction = item.requestsActionButton(),
            enabled = item.isEnabled,
        )
    }
    return entries
}

/**
 * The classic toolbar promotes `ifRoom`/`always` items to icons. MenuItemImpl is the only
 * holder of that flag, and AppCompat's PopupMenu always produces MenuItemImpl instances.
 */
@SuppressLint("RestrictedApi")
private fun MenuItem.requestsActionButton(): Boolean {
    val impl = this as? MenuItemImpl ?: return false
    return impl.requiresActionButton() || impl.requestsActionButton()
}

/** Dispatches a selection the same way the classic toolbar does, then refreshes the menu. */
fun Activity.performHostMenuItem(item: MenuItem) {
    onMenuItemSelected(Window.FEATURE_OPTIONS_PANEL, item)
    (this as? MiuixChromeOwner)?.miuixChrome?.invalidateMenu()
}

/**
 * Renders host menu entries: action entries become icon buttons (at most [maxActions]) and the
 * rest go to a Miuix overflow popup. [iconFor] lets the app map menu ids to Miuix icons.
 */
@Composable
fun RowScope.MiuixHostMenuActions(
    activity: Activity?,
    entries: List<MiuixMenuEntry>,
    iconFor: (MenuItem) -> ImageVector? = { null },
    maxActions: Int = 2,
    extraActions: List<MiuixAction> = emptyList(),
    onOverflowOpen: () -> Unit = {},
) {
    val promoted = remember(entries, iconFor, maxActions) {
        entries.filter {
            it.asAction && (it.icon != null || iconFor(it.item) != null || MiuixMenuIcons.forItem(it.item.itemId) != null)
        }.take(maxActions)
    }
    val overflow = remember(entries, promoted) { entries.filterNot { it in promoted } }
    val actions = remember(activity, iconFor, extraActions, promoted, overflow) {
        extraActions.map { it.toHostAction() } + promoted.map { entry ->
            HostAction(entry.title, iconFor(entry.item), MiuixMenuIcons.forItem(entry.item.itemId), entry.icon, true, entry.enabled) {
                activity?.performHostMenuItem(entry.item)
            }
        } + overflow.map { entry ->
            HostAction(entry.title, iconFor(entry.item), MiuixMenuIcons.forItem(entry.item.itemId), entry.icon, false, entry.enabled) {
                activity?.performHostMenuItem(entry.item)
            }
        }
    }
    // Space the painted circles, including overflow, without moving the end gutter or the anchors.
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (glassControlsEnabled) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiuixActionRow(actions, onOverflowOpen = onOverflowOpen)
    }
}

/** Renders plain [MiuixAction]s with the same icon/overflow split as host menus. */
@Composable
fun RowScope.MiuixActions(
    actions: List<MiuixAction>,
    fitAllItems: Boolean = false,
    showOverflowIcons: Boolean = true,
) {
    val hostActions = remember(actions) { actions.map { it.toHostAction() } }
    MiuixActionRow(hostActions, fitAllItems, showOverflowIcons)
}

private fun MiuixAction.toHostAction() =
    HostAction(title, icon, MiuixMenuIcons.forIcon(iconRes), null, alwaysShow, enabled, badgeCount, onClick)

private class HostAction(
    val title: String,
    val vector: ImageVector?,
    val iconRes: Int?,
    val drawable: Drawable?,
    val asIcon: Boolean,
    val enabled: Boolean,
    val badgeCount: Int? = null,
    val onClick: () -> Unit,
) {
    val hasIcon: Boolean get() = vector != null || iconRes != null || drawable != null
}

@Composable
private fun RowScope.MiuixActionRow(
    actions: List<HostAction>,
    fitAllItems: Boolean = false,
    showOverflowIcons: Boolean = true,
    onOverflowOpen: () -> Unit = {},
) {
    val icons = remember(actions) { actions.filter { it.asIcon && it.hasIcon } }
    val overflow = remember(actions) { actions.filterNot { it in icons } }
    val overflowTitles = remember(overflow) { overflow.map { it.title } }
    val overflowEnabled = remember(overflow) { overflow.map { it.enabled } }
    icons.forEach { action ->
        key(action.title) {
            // One fixed hit box regardless of count. Badge is a sibling, never inside the
            // IconButton's circular clip and never a new Row item that displaces overflow.
            Box(
                modifier = Modifier
                    .then(if (action.badgeCount != null) Modifier.size(48.dp) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                MiuixControlIconButton(
                    onClick = action.onClick,
                    enabled = action.enabled,
                    minWidth = if (action.badgeCount != null) 48.dp else 44.dp,
                    minHeight = if (action.badgeCount != null) 48.dp else 44.dp,
                ) {
                    ActionIcon(action)
                }
                miuixActionBadgeLabel(action.badgeCount ?: 0)?.let { label ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clearAndSetSemantics { }
                            .background(Color(0xFFE53935), CircleShape)
                            .sizeIn(minWidth = 16.dp, minHeight = 16.dp)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = label, color = Color.White, fontSize = 10.sp, lineHeight = 12.sp)
                    }
                }
            }
        }
    }
    if (overflow.isNotEmpty()) {
        MiuixOverflowMenu(
            items = overflowTitles,
            onOpen = onOverflowOpen,
            itemIcon = { index ->
                if (!showOverflowIcons) null else {
                    val item = overflow[index]
                    item.vector ?: item.iconRes?.takeIf { fitAllItems }?.let { ImageVector.vectorResource(it) }
                }
            },
            enabled = overflowEnabled,
            fitAllItems = fitAllItems,
            onItemClick = { index -> overflow[index].onClick() },
        )
    }
}

@Composable
private fun ActionIcon(action: HostAction) {
    val tint = MiuixTheme.colorScheme.onBackground
    val description = miuixActionBadgeDescription(action.title, action.badgeCount ?: 0)
    val vector = action.vector
    if (vector != null) {
        Icon(imageVector = vector, contentDescription = description, tint = tint)
        return
    }
    val iconRes = action.iconRes
    if (iconRes != null) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
        return
    }
    val drawable = action.drawable ?: return
    val sizePx = with(LocalDensity.current) { 24.dp.roundToPx() }
    val bitmap = remember(drawable, sizePx) {
        drawable.toOpaqueIconBitmap(sizePx)
    }
    Icon(bitmap = bitmap, contentDescription = description, tint = tint, modifier = Modifier.size(24.dp))
}

/** The HyperOS "more" button with a context-menu style popup. */
@Composable
fun MiuixOverflowMenu(
    items: List<String>,
    onItemClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: List<Boolean> = emptyList(),
    itemIcon: @Composable (Int) -> ImageVector? = { null },
    fitAllItems: Boolean = false,
    onOpen: () -> Unit = {},
) {
    var showPopup by remember { mutableStateOf(false) }
    var holdDown by remember { mutableStateOf(false) }
    Box {
        MiuixControlIconButton(
            modifier = modifier,
            minWidth = if (fitAllItems) 48.dp else 44.dp,
            minHeight = if (fitAllItems) 48.dp else 44.dp,
            onClick = {
                onOpen()
                showPopup = true
                holdDown = true
            },
            holdDownState = holdDown,
        ) {
            Icon(
                imageVector = NgaSymbolIcons.More,
                contentDescription = "更多选项",
                tint = MiuixTheme.colorScheme.onBackground,
            )
        }
        // Keep the official popup host; give only Home safe drawing/IME bounds.
        val inheritedFrame = LocalWindowComponentFrame.current
        val frame = if (fitAllItems) WindowComponentFrame(
            insets = (inheritedFrame?.insets ?: WindowInsets(0, 0, 0, 0))
                .union(WindowInsets.safeDrawing).union(WindowInsets.ime),
            topCornerRadius = inheritedFrame?.topCornerRadius ?: 0.dp,
            bottomCornerRadius = inheritedFrame?.bottomCornerRadius ?: 0.dp,
        ) else inheritedFrame
        CompositionLocalProvider(LocalWindowComponentFrame provides frame) {
            MiuixControlPopup(
                show = showPopup,
                fitAllItems = fitAllItems,
                popupPositionProvider = ListPopupDefaults.ContextMenuPositionProvider,
                alignment = PopupPositionProvider.Align.TopEnd,
                onDismissRequest = { showPopup = false },
                onDismissFinished = { holdDown = false },
            ) {
                val dismiss = LocalDismissState.current
                val rows: @Composable () -> Unit = {
                    items.forEachIndexed { index, title ->
                        key(index) {
                            val item: @Composable () -> Unit = {
                                MiuixMenuItem(
                                    text = title,
                                    optionSize = items.size,
                                    isSelected = false,
                                    index = index,
                                    enabled = enabled.getOrElse(index) { true },
                                    icon = if (glassControlsEnabled) itemIcon(index) else null,
                                    onSelectedIndexChange = { selected ->
                                        dismiss?.invoke()
                                        if (enabled.getOrElse(selected) { true }) onItemClick(selected)
                                    },
                                )
                            }
                            if (fitAllItems) {
                                Box(Modifier.semantics { isTraversalGroup = true; traversalIndex = index.toFloat() },
                                    propagateMinConstraints = true) { item() }
                            } else item()
                        }
                    }
                }
                if (fitAllItems && !glassControlsEnabled) HomeOverflowLayout(rows) else MiuixMenuColumn(content = rows)
            }
        }
    }
}
