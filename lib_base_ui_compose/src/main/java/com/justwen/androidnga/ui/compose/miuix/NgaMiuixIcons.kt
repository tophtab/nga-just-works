package com.justwen.androidnga.ui.compose.miuix

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Application-owned outline icons shared by settings and the Miuix UI.
 * Drawn with HyperOS proportions (24dp box, 1.7dp rounded strokes) so they sit next to
 * `MiuixIcons` without looking foreign. Tinted by the caller like every Miuix icon.
 */
object NgaMiuixIcons {

    val Menu: ImageVector by lazy {
        strokeIcon("NgaMenu") {
            moveTo(4.5f, 7f); lineTo(19.5f, 7f)
            moveTo(4.5f, 12f); lineTo(19.5f, 12f)
            moveTo(4.5f, 17f); lineTo(19.5f, 17f)
        }
    }

    val Person: ImageVector by lazy {
        strokeIcon("NgaPerson") {
            moveTo(12f, 12f)
            arcTo(3.6f, 3.6f, 0f, true, true, 12.001f, 12f)
            moveTo(5f, 19.5f)
            curveTo(5.8f, 16.2f, 8.6f, 14.5f, 12f, 14.5f)
            curveTo(15.4f, 14.5f, 18.2f, 16.2f, 19f, 19.5f)
        }
    }

    val Reply: ImageVector by lazy {
        strokeIcon("NgaReplyCount") {
            moveTo(6.5f, 5.5f); lineTo(17.5f, 5.5f)
            curveTo(18.6f, 5.5f, 19.5f, 6.4f, 19.5f, 7.5f)
            lineTo(19.5f, 14.5f)
            curveTo(19.5f, 15.6f, 18.6f, 16.5f, 17.5f, 16.5f)
            lineTo(10.5f, 16.5f); lineTo(6.5f, 19.5f); lineTo(6.5f, 16.5f)
            curveTo(5.4f, 16.5f, 4.5f, 15.6f, 4.5f, 14.5f)
            lineTo(4.5f, 7.5f)
            curveTo(4.5f, 6.4f, 5.4f, 5.5f, 6.5f, 5.5f)
            close()
        }
    }

    val SourceCode: ImageVector by lazy {
        strokeIcon("NgaSourceCode") {
            moveTo(7f, 7.5f); lineTo(3f, 11.5f)
            quadTo(2.5f, 12f, 3f, 12.5f); lineTo(7f, 16.5f)
            moveTo(14f, 5f); lineTo(10f, 19f)
            moveTo(17f, 7.5f); lineTo(21f, 11.5f)
            quadTo(21.5f, 12f, 21f, 12.5f); lineTo(17f, 16.5f)
        }
    }

    val Appearance: ImageVector by lazy {
        strokeIcon("NgaAppearance") {
            moveTo(8.5f, 4f)
            curveTo(9.5f, 7.8f, 14.5f, 7.8f, 15.5f, 4f)
            lineTo(18f, 4.8f); lineTo(21.5f, 9.5f); lineTo(18.5f, 12f)
            lineTo(17f, 10.5f); lineTo(17f, 19f); quadTo(17f, 20f, 16f, 20f)
            lineTo(8f, 20f); quadTo(7f, 20f, 7f, 19f); lineTo(7f, 10.5f)
            lineTo(5.5f, 12f); lineTo(2.5f, 9.5f); lineTo(6f, 4.8f); close()
        }
    }

    val Filters: ImageVector by lazy {
        strokeIcon("NgaFilters") {
            for ((x, y) in listOf(9f to 8f, 15f to 16f)) {
                moveTo(3.5f, y); lineTo(x - 2.5f, y)
                arcTo(2.5f, 2.5f, 0f, false, true, x + 2.5f, y)
                arcTo(2.5f, 2.5f, 0f, false, true, x - 2.5f, y)
                moveTo(x + 2.5f, y); lineTo(20.5f, y)
            }
        }
    }

    val Network: ImageVector by lazy {
        strokeIcon("NgaNetwork") {
            moveTo(3.5f, 12f)
            arcTo(8.5f, 8.5f, 0f, false, true, 20.5f, 12f)
            arcTo(8.5f, 8.5f, 0f, false, true, 3.5f, 12f)
            lineTo(20.5f, 12f)
            moveTo(12f, 3.5f)
            curveTo(7.5f, 7.5f, 7.5f, 16.5f, 12f, 20.5f)
            curveTo(16.5f, 16.5f, 16.5f, 7.5f, 12f, 3.5f)
        }
    }

    val Sparkles: ImageVector by lazy {
        strokeIcon("NgaSparkles") {
            moveTo(10f, 6f)
            quadTo(11.5f, 12.5f, 17f, 13.5f)
            quadTo(11.5f, 14.5f, 10f, 21f)
            quadTo(8.5f, 14.5f, 3f, 13.5f)
            quadTo(8.5f, 12.5f, 10f, 6f)
            moveTo(18f, 3f); lineTo(18f, 9f)
            moveTo(15f, 6f); lineTo(21f, 6f)
        }
    }

    val Info: ImageVector by lazy {
        strokeIcon("NgaInfo") {
            moveTo(3.5f, 12f)
            arcTo(8.5f, 8.5f, 0f, false, true, 20.5f, 12f)
            arcTo(8.5f, 8.5f, 0f, false, true, 3.5f, 12f)
            moveTo(12f, 8f); lineTo(12f, 8.2f)
            moveTo(12f, 11.5f); lineTo(12f, 16f)
        }
    }

    private fun strokeIcon(name: String, block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round,
            pathBuilder = block,
        ).build()
}
