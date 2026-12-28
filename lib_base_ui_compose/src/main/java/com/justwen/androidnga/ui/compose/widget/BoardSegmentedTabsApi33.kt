package com.justwen.androidnga.ui.compose.widget

import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.justwen.androidnga.ui.compose.miuix.LocalBoardTabSurface
import com.justwen.androidnga.ui.compose.miuix.RecordedChromeSurface
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRowDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.theme.MiuixTheme

@RequiresApi(33)
@Composable
internal fun renderGlassSegments(
    titles: List<String>,
    index: Int,
    onSelect: (Int) -> Unit,
): Boolean {
    val surface = LocalBoardTabSurface.current as? RecordedChromeSurface ?: return false
    GlassSegmentedTabRow(
        tabs = titles,
        selectedIndex = index,
        onSelect = onSelect,
        backdrop = surface.backdrop,
        modifier = Modifier.fillMaxWidth(),
        indicatorColor = boardIndicatorColor(),
        selectedContentColor = MiuixTheme.colorScheme.onBackground,
        contentColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
    return true
}

@RequiresApi(33)
@Composable
internal fun Modifier.boardGlassTrack(fallback: Modifier): Modifier {
    val surface = LocalBoardTabSurface.current as? RecordedChromeSurface ?: return then(fallback)
    return glassPanel(
        backdrop = surface.backdrop,
        shape = GlassSegmentedTabRowDefaults.shape(),
        material = GlassSegmentedTabRowDefaults.material(),
        stroke = GlassSegmentedTabRowDefaults.stroke(),
        shadow = GlassShadows.Float,
        shading = false,
    )
}
