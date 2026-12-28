package gov.anzong.androidnga.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.classic.ClassicSectionHeader
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.miuix.MiuixSizeOption
import gov.anzong.androidnga.ui.miuix.SizeSample
import gov.anzong.androidnga.ui.reader.body.rememberExpressivePostBodyTokens

@Composable
internal fun ExpressiveSizePreview(
    sample: SizeSample,
    anchors: Map<MiuixSizeOption, BringIntoViewRequester>,
) {
    val colors = LocalClassicColors.current
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val titleSize = with(density) { sample.titleSp.dp.toSp() }
    val metaSize = with(density) { 12.dp.toSp() }
    val heading = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 8.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        ClassicSectionHeader(stringResource(R.string.miuix_size_topics), modifier = heading)
        Surface(shape = ExpressiveShapes.card, color = scheme.surface) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(
                    text = stringResource(R.string.miuix_size_subject),
                    modifier = Modifier.previewAnchor(anchors, MiuixSizeOption.TOPIC).testTag("size_preview_topic"),
                    color = colors.textPrimary,
                    fontSize = titleSize,
                    lineHeight = titleSize * 1.38f,
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.ic_person),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colors.textSecondary),
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.miuix_size_author),
                        color = colors.textSecondary,
                        fontSize = metaSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.size_preview_last_poster),
                        color = colors.textSecondary,
                        fontSize = metaSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 140.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Row(
                        modifier = Modifier.background(scheme.tertiaryContainer, ExpressiveShapes.pill)
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.replies_icon),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(scheme.onTertiaryContainer),
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.size_preview_replies),
                            color = scheme.onTertiaryContainer,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
        ClassicSectionHeader(stringResource(R.string.miuix_size_post), modifier = heading)
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("size_preview_post"),
            shape = ExpressiveShapes.card,
            color = scheme.surface,
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().background(scheme.primaryContainer.copy(alpha = 0.26f))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ClassicPreviewAvatar(sample, anchors)
                    val floorMetaSize = with(density) { 14.dp.toSp() }
                    val lineHeight = floorMetaSize * 1.17f
                    Column(Modifier.weight(1f).padding(start = 2.dp)) {
                        ClassicPreviewAuthorLine(floorMetaSize, lineHeight)
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = previewLocationAndPosts(),
                                color = colors.textDisabled,
                                fontSize = floorMetaSize,
                                lineHeight = lineHeight,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Image(
                                painter = painterResource(R.drawable.ic_android_12dp),
                                contentDescription = stringResource(R.string.size_preview_client),
                                colorFilter = ColorFilter.tint(colors.textDisabled),
                                modifier = Modifier.padding(end = 2.dp).size(12.dp),
                            )
                            Text(
                                text = stringResource(R.string.size_preview_expressive_floor),
                                color = scheme.onTertiaryContainer,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                modifier = Modifier.padding(start = 6.dp)
                                    .background(scheme.tertiaryContainer, ExpressiveShapes.pill).padding(horizontal = 10.dp),
                            )
                        }
                    }
                }
                SizePreviewBody(
                    sample = sample,
                    tokens = rememberExpressivePostBodyTokens(sample.bodySp, colors.isDark, sample.emoticonDp),
                    anchors = anchors,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }
    }
}
