package gov.anzong.androidnga.ui.about

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.justwen.androidnga.ui.compose.classic.ClassicCard
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicSectionHeader
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors

@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.aboutItemInteraction(item: AboutItem): Modifier = when {
    item.onLongClick != null ->
        combinedClickable(onClick = item.onClick ?: {}, onLongClick = item.onLongClick)
    item.onClick != null -> clickable(onClick = item.onClick)
    else -> this
}

@Composable
fun AboutScreen(sections: List<AboutSection>) {
    val colors = LocalClassicColors.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.aboutWindowBackground),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(sections, key = { it.id }) { section ->
            AboutSectionCard(section)
        }
        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun AboutSectionCard(section: AboutSection) {
    val colors = LocalClassicColors.current
    ClassicCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.aboutCardBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = ClassicDimens.spaceSM),
        ) {
            if (!section.title.isNullOrEmpty()) {
                ClassicSectionHeader(
                    text = section.title,
                    modifier = Modifier.padding(
                        start = ClassicDimens.spaceLG,
                        end = ClassicDimens.spaceLG,
                        top = ClassicDimens.spaceSM,
                        bottom = 6.dp,
                    ),
                )
            }
            section.items.forEach { item ->
                AboutItemRow(item)
            }
        }
    }
}

@Composable
private fun AboutItemRow(item: AboutItem) {
    val colors = LocalClassicColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .aboutItemInteraction(item)
            .padding(horizontal = ClassicDimens.spaceLG, vertical = ClassicDimens.spaceMD),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (item.iconRes != 0) {
            AboutItemIcon(item)
            Spacer(modifier = Modifier.width(ClassicDimens.spaceXL))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = if (item.onLogoTap != null) {
                    ClassicTextStyles.cardTitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal)
                } else {
                    ClassicTextStyles.itemTitle
                },
                color = colors.aboutTitle,
            )
            if (!item.subtitle.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(ClassicDimens.spaceXXS))
                Text(
                    text = item.subtitle,
                    style = ClassicTextStyles.subtitle,
                    color = colors.aboutSubtitle,
                )
            }
        }
    }
}

@Composable
internal fun AboutAppIcon(@DrawableRes iconRes: Int, title: String, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bitmap = remember(context, iconRes, px) {
        ContextCompat.getDrawable(context, iconRes)?.toBitmap(width = px, height = px)?.asImageBitmap()
    }
    if (bitmap != null) Image(bitmap, contentDescription = title, modifier = modifier.size(size))
}

@Composable
private fun AboutItemIcon(item: AboutItem) {
    val colors = LocalClassicColors.current
    if (item.onLogoTap != null) {
        AboutAppIcon(
            iconRes = item.iconRes,
            title = item.title,
            size = 48.dp,
            modifier = Modifier.clickable(role = Role.Button, onClick = item.onLogoTap),
        )
    } else {
        Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(item.iconRes),
                contentDescription = null,
                tint = colors.aboutIcon,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}
