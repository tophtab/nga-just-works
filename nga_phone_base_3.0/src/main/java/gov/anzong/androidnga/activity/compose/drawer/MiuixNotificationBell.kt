// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0
// Adapted from NotificationOutline.Glass.Regular, commit 542463a0863b393a3d6052237daae6c3da217e70.
// Only the accessor/package changed; path, transform and optical size are unchanged. See SOURCE_LEDGER.md.
package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

internal val MiuixNotificationBell: ImageVector
    get() {
        if (_notificationOutlineRegular != null) return _notificationOutlineRegular!!
        _notificationOutlineRegular = ImageVector.Builder(
            name = "NotificationOutline.Glass.Regular",
            defaultWidth = 28.0f.dp,
            defaultHeight = 28.0f.dp,
            viewportWidth = 1333.3833f,
            viewportHeight = 1333.3833f,
            autoMirror = false,
        ).apply {
            group(scaleY = -1.0f, translationX = 95.2417f, translationY = 1238.1417f) {
                addPath(
                    pathData = listOf(
                        PathNode.MoveTo(999.1f, 263.9f),
                        PathNode.QuadTo(1009.1f, 271.9f, 1014.6f, 283.9f),
                        PathNode.QuadTo(1020.1f, 295.9f, 1019.1f, 307.9f),
                        PathNode.QuadTo(1018.1f, 319.9f, 1006.6f, 334.9f),
                        PathNode.QuadTo(995.1f, 349.9f, 968.1f, 378.9f),
                        PathNode.LineTo(954.1f, 394.9f),
                        PathNode.QuadTo(917.1f, 433.9f, 896.1f, 483.4f),
                        PathNode.QuadTo(875.1f, 532.9f, 872.1f, 586.9f),
                        PathNode.LineTo(859.1f, 798.9f),
                        PathNode.QuadTo(855.1f, 873.9f, 815.1f, 935.9f),
                        PathNode.QuadTo(775.1f, 997.9f, 711.1f, 1033.9f),
                        PathNode.QuadTo(647.1f, 1069.9f, 572.1f, 1069.9f),
                        PathNode.QuadTo(497.1f, 1069.9f, 432.6f, 1033.9f),
                        PathNode.QuadTo(368.1f, 997.9f, 328.6f, 935.4f),
                        PathNode.QuadTo(289.1f, 872.9f, 284.1f, 797.9f),
                        PathNode.LineTo(270.1f, 576.9f),
                        PathNode.QuadTo(267.1f, 527.9f, 245.6f, 480.4f),
                        PathNode.QuadTo(224.1f, 432.9f, 189.1f, 394.9f),
                        PathNode.LineTo(161.1f, 364.9f),
                        PathNode.QuadTo(143.1f, 344.9f, 134.1f, 331.9f),
                        PathNode.QuadTo(125.1f, 318.9f, 124.1f, 307.9f),
                        PathNode.QuadTo(122.1f, 295.9f, 127.6f, 283.9f),
                        PathNode.QuadTo(133.1f, 271.9f, 144.1f, 263.9f),
                        PathNode.QuadTo(154.1f, 256.9f, 167.6f, 254.9f),
                        PathNode.QuadTo(181.1f, 252.9f, 210.1f, 251.9f),
                        PathNode.LineTo(933.1f, 251.9f),
                        PathNode.QuadTo(962.1f, 252.9f, 976.1f, 254.9f),
                        PathNode.QuadTo(990.1f, 256.9f, 999.1f, 263.9f),
                        PathNode.Close,
                        PathNode.MoveTo(269.1f, 356.9f),
                        PathNode.QuadTo(310.1f, 407.9f, 331.6f, 464.4f),
                        PathNode.QuadTo(353.1f, 520.9f, 356.1f, 580.9f),
                        PathNode.LineTo(369.1f, 793.9f),
                        PathNode.QuadTo(372.1f, 846.9f, 400.1f, 890.4f),
                        PathNode.QuadTo(428.1f, 933.9f, 473.6f, 959.4f),
                        PathNode.QuadTo(519.1f, 984.9f, 572.1f, 984.9f),
                        PathNode.QuadTo(625.1f, 984.9f, 670.1f, 959.4f),
                        PathNode.QuadTo(715.1f, 933.9f, 743.1f, 890.4f),
                        PathNode.QuadTo(771.1f, 846.9f, 773.1f, 793.9f),
                        PathNode.LineTo(786.1f, 581.9f),
                        PathNode.QuadTo(790.1f, 520.9f, 811.1f, 465.4f),
                        PathNode.QuadTo(832.1f, 409.9f, 874.1f, 355.9f),
                        PathNode.QuadTo(881.1f, 346.9f, 878.6f, 341.9f),
                        PathNode.QuadTo(876.1f, 336.9f, 866.1f, 336.9f),
                        PathNode.LineTo(278.1f, 336.9f),
                        PathNode.QuadTo(266.1f, 336.9f, 263.6f, 341.9f),
                        PathNode.QuadTo(261.1f, 346.9f, 269.1f, 356.9f),
                        PathNode.Close,
                        PathNode.MoveTo(708.1f, 158.9f),
                        PathNode.QuadTo(713.1f, 167.9f, 708.1f, 174.4f),
                        PathNode.QuadTo(703.1f, 180.9f, 692.1f, 180.9f),
                        PathNode.LineTo(449.1f, 180.9f),
                        PathNode.QuadTo(439.1f, 180.9f, 434.6f, 174.4f),
                        PathNode.QuadTo(430.1f, 167.9f, 435.1f, 158.9f),
                        PathNode.QuadTo(456.1f, 117.9f, 492.1f, 95.4f),
                        PathNode.QuadTo(528.1f, 72.9f, 572.1f, 72.9f),
                        PathNode.QuadTo(615.1f, 72.9f, 651.6f, 95.9f),
                        PathNode.QuadTo(688.1f, 118.9f, 708.1f, 158.9f),
                        PathNode.Close,
                    ),
                    fill = SolidColor(Color.Black),
                    fillAlpha = 1f,
                    pathFillType = PathFillType.NonZero,
                )
            }
        }.build()
        return _notificationOutlineRegular!!
    }

private var _notificationOutlineRegular: ImageVector? = null
