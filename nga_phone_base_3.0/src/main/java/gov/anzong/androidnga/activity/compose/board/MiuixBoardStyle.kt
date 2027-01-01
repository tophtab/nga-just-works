package gov.anzong.androidnga.activity.compose.board

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.squircle.rememberSquircleShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Share one mixed-script line box across the grid, including fallback font metrics. */
@Composable
internal fun Modifier.miuixBoardLabelInsets(): Modifier {
    val sample = rememberTextMeasurer(cacheSize = 1).measure("板Ag", style = MiuixTheme.textStyles.body2, maxLines = 1)
    return with(LocalDensity.current) {
        this@miuixBoardLabelInsets.paddingFromBaseline(
            top = sample.firstBaseline.toDp(),
            bottom = (sample.size.height - sample.lastBaseline).toDp(),
        )
    }
}

private val BoardTileShape = RoundedCornerShape(16.dp)

@Composable
internal fun Modifier.miuixBoardTile(drag: BookmarkDrag?): Modifier {
    // Match the floating surface's soft shadow to the card, not the grid cell and its gutter.
    val shape = rememberSquircleShape(BoardTileShape)
    val surface = MiuixTheme.colorScheme.surfaceContainer
    val movement = if (drag == null) this else {
        val strength = if (surface.luminance() < 0.5f) 0.2f else 0.1f
        graphicsLayer {
            scaleX = 1f + 0.04f * drag.lift
            scaleY = scaleX
        }.dropShadow(shape) {
            radius = 10.dp.toPx()
            color = Color.Black
            alpha = strength * drag.lift
        }
    }
    return movement.clip(shape).background(surface)
}

@Composable
internal fun miuixBoardTextColor(): Color = MiuixTheme.colorScheme.onSurfaceContainer

@Composable
internal fun miuixBoardHintColor(): Color = MiuixTheme.colorScheme.onSurfaceVariantSummary
