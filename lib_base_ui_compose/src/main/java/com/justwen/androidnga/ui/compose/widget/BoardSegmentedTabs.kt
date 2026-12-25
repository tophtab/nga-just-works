package com.justwen.androidnga.ui.compose.widget

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.isMiuixComposition
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

// Same dimensions as GlassSegmentedTabRowDefaults. Keep the API 33 renderer out of old devices.
val BoardSegmentHeight = 34.dp
internal val BoardSegmentGap = 8.dp
private val TrackInset = 3.dp

/** A neutral overlay on the sampled glass, including dynamically tinted themes. */
@Composable
internal fun boardIndicatorColor() = if (MiuixTheme.colorScheme.background.luminance() < .5f) {
    Color.White.copy(alpha = .133f)
} else {
    Color.Black.copy(alpha = .04f)
}

/** Shared by all-board categories and the home/child routes, not the reader's page numbers. */
@Composable
fun SharedMiuixTabRow(
    titles: List<String>,
    keys: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    animationToken: Any? = null,
    onSelectionReady: ((Int, Any?) -> Unit)? = null,
) {
    if (!isMiuixComposition || titles.size != keys.size || selectedIndex !in titles.indices) return
    val scheme = MiuixTheme.colorScheme
    val normal = MiuixTheme.textStyles.body2
    val selected = MiuixTheme.textStyles.subtitle
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val minimum = remember(titles, measurer, selected, normal, density) {
        with(density) {
            val label = titles.maxOf { text ->
                maxOf(
                    measurer.measure(text, selected, maxLines = 1).size.width,
                    measurer.measure(text, normal, maxLines = 1).size.width,
                )
            }
            maxOf(TabRowDefaults.TabRowMinWidth, label.toDp() + 32.dp)
        }
    }
    BoxWithConstraints(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics { collectionInfo = CollectionInfo(1, titles.size) },
    ) {
        val slot = (maxWidth - TrackInset * 2 - BoardSegmentGap * (titles.size - 1)) / titles.size
        val fits = slot >= minimum
        if (Build.VERSION.SDK_INT >= 33 && fits) {
            val shown = renderGlassSegments(titles, selectedIndex, onSelect, animationToken, onSelectionReady)
            if (shown) return@BoxWithConstraints
        }

        // The stock control has equal slots and handles drags as selection, not scrolling.
        // Keep the same connected track and let the existing scroll/indicator owner reveal long labels.
        val dark = scheme.background.luminance() < .5f
        val colors = MiuixTabColors(
            track = Color.Transparent,
            selectedBackground = boardIndicatorColor(),
            selectedContent = scheme.onBackground,
            unselectedContent = scheme.onSurfaceVariantSummary,
            cornerRadius = BoardSegmentHeight / 2,
            textStyle = normal,
            selectedTextStyle = selected,
        )
        val fallback = Modifier.shadow(4.dp, CircleShape)
            .background(if (dark) scheme.surfaceContainer else Color.White)
        val track = if (Build.VERSION.SDK_INT >= 33) Modifier.boardGlassTrack(fallback) else fallback
        MiuixReorderableTabRow(
            selectedTabIndex = selectedIndex,
            tabs = colors,
            modifier = track.padding(TrackInset),
            animationToken = animationToken,
            onAnimationFinished = onSelectionReady,
            segmented = true,
        ) {
            titles.forEachIndexed { index, title ->
                key(keys[index]) {
                    MiuixTab(
                        title = title,
                        selected = index == selectedIndex,
                        dragging = false,
                        tabs = colors,
                        onClick = { onSelect(index) },
                        modifier = (if (fits) Modifier.width(slot) else Modifier).semantics {
                            collectionItemInfo = CollectionItemInfo(0, 1, index, 1)
                        },
                        index = index,
                        segmented = true,
                    )
                }
            }
        }
    }
}
