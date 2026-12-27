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
    if (!glassControlsEnabled) {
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
        shape = remember(diameter) { GlassShape(diameter / 2, smoothing = 0f) },
        shadow = GlassShadows.Float,
        content = content,
    )
}

@Composable
fun MiuixControlFab(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (glassControlsEnabled) {
        GlassFloatingActionButton(onClick = onClick, modifier = modifier.semantics { role = Role.Button },
            backdrop = LocalButtonChrome.current.recording(), shadow = GlassShadows.Float,
            size = 60.dp, shape = remember { GlassShape(30.dp, smoothing = 0f) }, content = content)
    } else {
        FloatingActionButton(onClick = onClick, modifier = modifier, content = content)
    }
}

/** The reader owns both tap and repeat-on-hold. Do not stack a second clickable on that gesture. */
@Composable
fun MiuixGlassRepeatFab(
    modifier: Modifier,
    interactionSource: MutableInteractionSource,
    content: @Composable () -> Unit,
) {
    val shape = remember { GlassShape(30.dp, smoothing = 0f) }
    Box(
        modifier = modifier.size(60.dp).glassPress(interactionSource, true).glassPanel(
            backdrop = LocalButtonChrome.current.recording(),
            shape = shape,
            material = GlassFloatingActionButtonDefaults.material(),
            stroke = GlassFloatingActionButtonDefaults.stroke(),
            shadow = GlassShadows.Float,
            fallback = Modifier.clip(shape).background(GlassFloatingActionButtonDefaults.fill()),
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
    if (!glassControlsEnabled) {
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
) {
    if (!glassControlsEnabled) {
        TextButton(text, onClick, modifier, enabled, minHeight = minHeight, colors = colors, insideMargin = insideMargin)
        return
    }
    val role = if (colors == ButtonDefaults.textButtonColorsPrimary()) GlassDialogButtonRole.Primary
        else GlassDialogButtonRole.Normal
    val source = remember { MutableInteractionSource() }
    GlassDialogButton(onClick, modifier.glassPress(source, enabled), enabled, role,
        minHeight = minHeight, insideMargin = insideMargin, interactionSource = source) {
        Text(text, style = MiuixTheme.textStyles.button)
    }
}
