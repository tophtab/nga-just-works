package gov.anzong.androidnga.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowDpSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Pure Kotlin two-pane split policy aligned with `TabletSplit` (`>= 840dp` wide and `>= 600dp` short side).
 */
object AdaptiveSplitPolicy {

    const val MIN_TWO_PANE_WIDTH_DP = 840
    const val MIN_TWO_PANE_SHORT_SIDE_DP = 600

    fun isTwoPaneEligible(widthDp: Int, heightDp: Int): Boolean =
        widthDp >= MIN_TWO_PANE_WIDTH_DP && minOf(widthDp, heightDp) >= MIN_TWO_PANE_SHORT_SIDE_DP
}

/**
 * Computes whether the current window supports side-by-side two-pane Compose layout using
 * Jetpack Material3 Adaptive window metrics and [AdaptiveSplitPolicy].
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun rememberIsTwoPaneAdaptive(): Boolean {
    val adaptiveInfo = currentWindowAdaptiveInfo()
    val windowDpSize = currentWindowDpSize()
    return remember(adaptiveInfo.windowSizeClass, windowDpSize) {
        val isExpandedWidth = adaptiveInfo.windowSizeClass.isWidthAtLeastBreakpoint(
            AdaptiveSplitPolicy.MIN_TWO_PANE_WIDTH_DP,
        )
        isExpandedWidth && AdaptiveSplitPolicy.isTwoPaneEligible(
            widthDp = windowDpSize.width.value.toInt(),
            heightDp = windowDpSize.height.value.toInt(),
        )
    }
}

/**
 * Responsive list + detail container supporting both Miuix and Material 3 appearances.
 *
 * When [isTwoPane] is true, renders a 40/60 side-by-side split separated by a subtle themed
 * vertical hairline; on compact screens, renders [detailPane] when active and [listPane] otherwise.
 */
@Composable
fun NgaAdaptiveTwoPane(
    isTwoPane: Boolean,
    isMiuixStyle: Boolean,
    listPane: @Composable () -> Unit,
    detailPane: @Composable (() -> Unit)?,
    emptyDetailPlaceholder: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (isTwoPane) {
        val dividerColor = if (isMiuixStyle) {
            MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
        }
        Row(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(0.40f)
                    .fillMaxHeight(),
            ) {
                listPane()
            }
            VerticalDivider(
                modifier = Modifier.fillMaxHeight(),
                thickness = 0.5.dp,
                color = dividerColor,
            )
            Box(
                modifier = Modifier
                    .weight(0.60f)
                    .fillMaxHeight(),
            ) {
                if (detailPane != null) {
                    detailPane()
                } else {
                    emptyDetailPlaceholder()
                }
            }
        }
    } else {
        Box(modifier = modifier.fillMaxSize()) {
            if (detailPane != null) {
                detailPane()
            } else {
                listPane()
            }
        }
    }
}
