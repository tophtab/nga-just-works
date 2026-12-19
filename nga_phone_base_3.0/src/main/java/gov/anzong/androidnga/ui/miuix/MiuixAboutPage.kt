package gov.anzong.androidnga.ui.miuix

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import gov.anzong.androidnga.ui.about.AboutItem
import gov.anzong.androidnga.ui.about.AboutSection
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.SmallTitle

/**
 * Renders the About screen's shared [AboutSection] list with Miuix cards so both Classic (M3)
 * and Miuix appearances stay in sync from a single source of truth.
 */
@Composable
fun MiuixAboutPage(
    page: MiuixPageContent,
    sections: List<AboutSection>,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(page.scrollModifier),
        contentPadding = miuixListPadding(page.padding, extraBottom = 24.dp),
    ) {
        itemsIndexed(sections, key = { _, section -> section.id }) { index, section ->
            val cardTitle = section.title
            if (!cardTitle.isNullOrEmpty()) {
                SmallTitle(text = cardTitle)
            } else if (index == 0) {
                Box(Modifier.padding(top = 12.dp))
            }
            MiuixGroupCard {
                section.items.forEach { item ->
                    AboutActionRow(item)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AboutActionRow(item: AboutItem) {
    val click = item.onClick
    val longClick = item.onLongClick
    BasicComponent(
        title = item.title,
        summary = item.subtitle,
        modifier = if (click != null || longClick != null) {
            Modifier.combinedClickable(
                onClick = { click?.invoke() },
                onLongClick = longClick,
            )
        } else {
            Modifier
        },
    )
}
