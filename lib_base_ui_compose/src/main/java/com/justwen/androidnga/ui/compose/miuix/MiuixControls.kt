package com.justwen.androidnga.ui.compose.miuix

import android.content.SharedPreferences
import android.os.Build
import android.preference.PreferenceManager
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.core.content.edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey.KEY_MIUIX_CONTROL_STYLE
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonColors
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.FloatingActionButton
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.IconButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextButtonColors
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButton
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

object MiuixControls {
    const val STANDARD = "miuix"
    const val GLASS = "glass"

    fun isGlassEnabled(prefs: SharedPreferences = PreferenceUtils.getDefaultPreferences()): Boolean =
        prefs.getString(KEY_MIUIX_CONTROL_STYLE, GLASS) != STANDARD

    fun setGlassEnabled(enabled: Boolean, prefs: SharedPreferences = PreferenceUtils.getDefaultPreferences()) {
        // Keep the old dropdown's string key and values, including an explicit opt-out.
        prefs.edit { putString(KEY_MIUIX_CONTROL_STYLE, if (enabled) GLASS else STANDARD) }
    }
}

// Only NgaMiuixTheme opts in. A shared row in Classic/Expressive must never inherit the preference.
internal val LocalGlassControls = compositionLocalOf { false }
val glassControlsEnabled: Boolean @Composable get() = LocalGlassControls.current

/**
 * Miuix 按钮规范：灰底页面、顶栏和页级悬浮操作跟随「玻璃悬浮」开关；白底卡片、
 * 正文内的按钮始终用原生 Miuix。深色模式沿用相同的容器角色，不看按钮自身填充色，
 * 也不根据滚动到悬浮按钮下方的内容切换。菜单和底部弹窗独立读取全局开关。
 */
internal val LocalButtonOnGray = compositionLocalOf { false }
val glassButtonsEnabled: Boolean @Composable get() = glassControlsEnabled && LocalButtonOnGray.current

/** Scope only the buttons: a menu or sheet opened from a white card owns its own material. */
@Composable
fun MiuixButtonSurface(onGray: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalButtonOnGray provides onGray, content = content)
}

@Composable
internal fun rememberGlassControls(): Boolean =
    rememberMiuixPreference(KEY_MIUIX_CONTROL_STYLE, MiuixControls::isGlassEnabled)

@Composable
@Suppress("DEPRECATION") // Match the existing default preference namespace without a global Activity reference.
internal fun <T> rememberMiuixPreference(key: String, read: (SharedPreferences) -> T): T {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    var value by remember(prefs, key) { mutableStateOf(read(prefs)) }
    DisposableEffect(prefs, key) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changedKey ->
            if (changedKey == null || changedKey == key) value = read(prefs)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        value = read(prefs)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return value
}

// Only siblings of the captured content may sample it. Inline buttons use the library's
// unsampled fill; the menu host, top bar and FAB can safely reuse the page recording.
internal val LocalMenuChrome = compositionLocalOf<MiuixChromeSurface?> { null }
private val LocalButtonChrome = compositionLocalOf<MiuixChromeSurface?> { null }
val miuixMenuBackdrop: Backdrop? @Composable get() = LocalMenuChrome.current.recording()
internal fun MiuixChromeSurface?.recording(): Backdrop? =
    if (Build.VERSION.SDK_INT >= 33) (this as? RecordedChromeSurface)?.backdrop else null

@Composable
internal fun ChromeActions(chrome: MiuixChromeSurface?, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMenuChrome provides chrome, LocalButtonChrome provides chrome, content = content)
}

@Composable
fun MiuixControlIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    holdDownState: Boolean = false,
    minWidth: Dp = IconButtonDefaults.MinWidth,
    minHeight: Dp = IconButtonDefaults.MinHeight,
    content: @Composable () -> Unit,
) {
    if (!glassButtonsEnabled) {
        IconButton(onClick, modifier, enabled, holdDownState, minWidth = minWidth, minHeight = minHeight, content = content)
        return
    }
    // GlassIconButton has no enabled flag. Keep disabled buttons inert, including semantics.
    if (!enabled) {
        Box(modifier.defaultMinSize(minWidth, minHeight).graphicsLayer { alpha = 0.38f }
            .semantics(mergeDescendants = true) { role = Role.Button; disabled() }, Alignment.Center) { content() }
        return
    }
    val diameter = minOf(minWidth, minHeight)
    GlassIconButton(
        onClick = onClick,
        modifier = modifier.semantics { role = Role.Button },
        backdrop = LocalButtonChrome.current.recording(),
        size = diameter,
        shape = remember(diameter) { GlassShape(diameter / 2, extension = 1f) },
        shadow = GlassShadows.Float,
        content = content,
    )
}

// Use a light/dark glass lens with an accent glyph instead of the library's near-solid
// primary overlay. Without a recording it must still be distinguishable from the stock FAB.
val miuixFabIconColor @Composable get() = with(MiuixTheme.colorScheme) {
    if (glassButtonsEnabled) primary else onPrimary
}

@Composable
fun MiuixControlFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    solidContainerColor: Color = MiuixTheme.colorScheme.primary,
    content: @Composable () -> Unit,
) {
    if (glassButtonsEnabled) {
        GlassFloatingActionButton(onClick = onClick, modifier = modifier.semantics { role = Role.Button },
            backdrop = LocalButtonChrome.current.recording(), shadow = GlassShadows.Float,
            material = GlassTopAppBarDefaults.buttonMaterial(), fill = MiuixTheme.colorScheme.surfaceContainer,
            size = 60.dp, shape = remember { GlassShape(30.dp, extension = 1f) }, content = content)
    } else {
        FloatingActionButton(onClick = onClick, modifier = modifier, containerColor = solidContainerColor, content = content)
    }
}

/** Paint the compact pill only. Its parent owns the full touch slot, role and click. */
@Composable
fun Modifier.miuixActionPill(source: MutableInteractionSource, radius: Dp): Modifier {
    if (!glassButtonsEnabled) return this
    val shape = remember(radius) { GlassShape(radius, extension = 1f) }
    return glassPress(source, true).glassPanel(
        backdrop = LocalButtonChrome.current.recording(),
        shape = shape,
        material = GlassTopAppBarDefaults.buttonMaterial(),
        stroke = GlassTopAppBarDefaults.buttonStroke(),
        shadow = GlassShadows.Float,
        fallback = Modifier.clip(shape).background(MiuixTheme.colorScheme.surfaceContainer),
    )
}

/** The reader owns both tap and repeat-on-hold. Do not stack a second clickable on that gesture. */
@Composable
fun MiuixGlassRepeatFab(
    modifier: Modifier,
    interactionSource: MutableInteractionSource,
    content: @Composable () -> Unit,
) {
    val shape = remember { GlassShape(30.dp, extension = 1f) }
    Box(
        modifier = modifier.size(60.dp).glassPress(interactionSource, true).glassPanel(
            backdrop = LocalButtonChrome.current.recording(),
            shape = shape,
            material = GlassTopAppBarDefaults.buttonMaterial(),
            stroke = GlassFloatingActionButtonDefaults.stroke(),
            shadow = GlassShadows.Float,
            fallback = Modifier.clip(shape).background(MiuixTheme.colorScheme.surfaceContainer),
        ),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
fun MiuixControlButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = ButtonDefaults.CornerRadius,
    minWidth: Dp = ButtonDefaults.MinWidth,
    minHeight: Dp = ButtonDefaults.MinHeight,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin,
    content: @Composable RowScope.() -> Unit,
) {
    if (!glassButtonsEnabled) {
        Button(onClick, modifier, enabled, cornerRadius, minWidth, minHeight, colors, insideMargin, content = content)
        return
    }
    val source = remember { MutableInteractionSource() }
    GlassDialogButton(onClick, modifier.glassPress(source, enabled), enabled,
        cornerRadius = cornerRadius, minWidth = minWidth, minHeight = minHeight, insideMargin = insideMargin,
        interactionSource = source, content = content)
}

@Composable
fun MiuixControlTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minHeight: Dp = ButtonDefaults.MinHeight,
    colors: TextButtonColors = ButtonDefaults.textButtonColors(),
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin,
    destructive: Boolean = false,
) {
    if (!glassButtonsEnabled) {
        val buttonColors = if (destructive) {
            ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error)
        } else colors
        TextButton(text, onClick, modifier, enabled, minHeight = minHeight, colors = buttonColors, insideMargin = insideMargin)
        return
    }
    val role = when {
        destructive -> GlassDialogButtonRole.Destructive
        colors == ButtonDefaults.textButtonColorsPrimary() -> GlassDialogButtonRole.Primary
        else -> GlassDialogButtonRole.Normal
    }
    val source = remember { MutableInteractionSource() }
    GlassDialogButton(onClick, modifier.glassPress(source, enabled), enabled, role,
        minHeight = minHeight, insideMargin = insideMargin, interactionSource = source) {
        Text(text, style = MiuixTheme.textStyles.button)
    }
}
