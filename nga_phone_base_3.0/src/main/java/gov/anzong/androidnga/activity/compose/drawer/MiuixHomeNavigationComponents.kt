package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite

import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Person
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem


internal fun miuixHomeCategoryTitle(id: String): String = when (id) {
    "bookmark" -> "收藏板块"
    "all" -> "全部板块"
    "profile" -> "个人资料"
    else -> id
}

/** One semantic icon pair for both rail and all three official bottom components. */
internal fun miuixHomeDestinationIcon(id: String, selected: Boolean): ImageVector = when (id) {
    "bookmark" -> if (selected) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder
    "all" -> if (selected) AllBoardsFilled else AllBoardsOutline
    else -> if (selected) Icons.Filled.Person else Icons.Outlined.Person
}

private val AllBoardsFilled = allBoardsIcon(true)
private val AllBoardsOutline = allBoardsIcon(false)

/** Original four-board glyph: the same geometry has a filled and outlined state. */
private fun allBoardsIcon(filled: Boolean): ImageVector = ImageVector.Builder(
    name = if (filled) "AllBoardsFilled" else "AllBoardsOutline",
    defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24f, viewportHeight = 24f,
).apply {
    for ((left, top) in listOf(3f to 3f, 13f to 3f, 3f to 13f, 13f to 13f)) {
        path(fill = if (filled) SolidColor(Color.Black) else null,
            stroke = if (filled) null else SolidColor(Color.Black), strokeLineWidth = 1.7f) {
            val right = left + 8f
            val bottom = top + 8f
            moveTo(left + 1.3f, top)
            lineTo(right - 1.3f, top)
            quadTo(right, top, right, top + 1.3f)
            lineTo(right, bottom - 1.3f)
            quadTo(right, bottom, right - 1.3f, bottom)
            lineTo(left + 1.3f, bottom)
            quadTo(left, bottom, left, bottom - 1.3f)
            lineTo(left, top + 1.3f)
            quadTo(left, top, left + 1.3f, top)
            close()
        }
    }
}.build()

@Composable
internal fun MiuixHomeBottomNavigation(
    selectedId: String,
    style: String,
    onSelect: (String) -> Unit,
) {
    val ids = MIUIX_HOME_NAV_IDS
    Box(Modifier.fillMaxWidth()) {
        when (style) {

            "floating" -> FloatingNavigationBar {
                ids.forEach { id ->
                    FloatingNavigationBarItem(
                        selected = id == selectedId,
                        onClick = { onSelect(id) },
                        icon = miuixHomeDestinationIcon(id, id == selectedId),
                        label = miuixHomeCategoryTitle(id),
                    )
                }
            }
            else -> NavigationBar {
                ids.forEach { id ->
                    NavigationBarItem(
                        selected = id == selectedId,
                        onClick = { onSelect(id) },
                        icon = miuixHomeDestinationIcon(id, id == selectedId),
                        label = miuixHomeCategoryTitle(id),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MiuixHomeCategoryRail(
    selectedId: String,
    header: @Composable () -> Unit,
    onSelect: (String) -> Unit,
) {
    NavigationRail(
        expanded = true,
        expandedWidth = MIUIX_HOME_RAIL_WIDTH_DP.dp,
        minWidth = MIUIX_HOME_RAIL_WIDTH_DP.dp,
        defaultWindowInsetsPadding = false,
        modifier = Modifier.fillMaxHeight(),
        header = { header() },
    ) {
        MIUIX_HOME_NAV_IDS.forEach { id ->
            NavigationRailItem(
                selected = selectedId == id,
                onClick = { onSelect(id) },
                icon = miuixHomeDestinationIcon(id, id == selectedId),
                label = miuixHomeCategoryTitle(id),
                modifier = Modifier.padding(vertical = 2.dp),
            )
        }
    }
}

internal const val MIUIX_HOME_RAIL_WIDTH_DP = 240f
