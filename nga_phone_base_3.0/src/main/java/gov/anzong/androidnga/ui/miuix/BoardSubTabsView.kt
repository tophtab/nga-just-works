package gov.anzong.androidnga.ui.miuix

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicTabItem
import com.justwen.androidnga.ui.compose.miuix.BoardTabBlurSurface
import com.justwen.androidnga.ui.compose.miuix.isMiuixComposition
import com.justwen.androidnga.ui.compose.widget.SharedMiuixTabRow
import sp.phone.ui.fragment.BoardSubTabs

/** Stateless navigation chrome: route keys and selection belong to the existing fragment. */
@Composable
internal fun BoardSubTabsBar(
    tabs: List<BoardSubTabs.Tab>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    animationToken: Any? = null,
    onAnimationFinished: ((Int, Any?) -> Unit)? = null,
    /** The topic page already supplies a sampled background behind its entire topBarExtra. */
    backgroundBlurred: Boolean = false,
) {
    if (tabs.size <= 1) return
    val selectedIndex = tabs.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    val currentTabs by rememberUpdatedState(tabs)
    val currentKey by rememberUpdatedState(selectedKey)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val select: (String) -> Unit = { routeKey ->
        // Even a retained old semantics/click closure cannot navigate a removed or selected tab.
        if (routeKey != currentKey && currentTabs.any { it.key == routeKey }) {
            currentOnSelect(routeKey)
        }
    }

    if (isMiuixComposition) {
        val titles = remember(tabs) { tabs.map { it.title } }
        val row: @Composable () -> Unit = {
            SharedMiuixTabRow(
                titles = titles,
                keys = tabs.map { it.key },
                selectedIndex = selectedIndex,
                onSelect = { index -> tabs.getOrNull(index)?.key?.let(select) },
                modifier = modifier.fillMaxWidth(),
                animationToken = animationToken,
                onAnimationFinished = onAnimationFinished,
            )
        }
        // The Miuix page background lies behind its topBarExtra. Clear only the small track;
        // the shared row paints the sampled background in a foreground-free sibling.
        if (backgroundBlurred) BoardTabBlurSurface(content = row) else row()
    } else {
        val colorScheme = MaterialTheme.colorScheme
        PrimaryScrollableTabRow(
            selectedTabIndex = selectedIndex,
            modifier = modifier.fillMaxWidth().semantics {
                collectionInfo = CollectionInfo(rowCount = 1, columnCount = tabs.size)
            },
            containerColor = colorScheme.primary,
            contentColor = colorScheme.onPrimary,
            edgePadding = 0.dp,
            indicator = {
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(selectedIndex, matchContentSize = false),
                    color = colorScheme.onPrimary,
                )
            },
        ) {
            tabs.forEachIndexed { index, tab ->
                key(tab.key) {
                    ClassicTabItem(
                        label = tab.title,
                        selected = index == selectedIndex,
                        contentColor = colorScheme.onPrimary,
                        fontSize = 16.sp,
                        selectedFontWeight = FontWeight.Normal,
                        unselectedFontWeight = FontWeight.Normal,
                        horizontalPadding = 12.dp,
                        textAlign = TextAlign.Center,
                        onClick = { select(tab.key) },
                        modifier = Modifier
                            .height(ClassicDimens.tabBarHeight)
                            .semantics {
                                collectionItemInfo = CollectionItemInfo(0, 1, index, 1)
                            },
                    )
                }
            }
        }
    }
}
