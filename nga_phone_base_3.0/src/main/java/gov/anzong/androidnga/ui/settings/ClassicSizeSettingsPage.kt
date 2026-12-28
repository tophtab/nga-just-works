package gov.anzong.androidnga.ui.settings

import android.app.Activity
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicSectionHeader
import com.justwen.androidnga.ui.compose.classic.ClassicSeekBar
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.miuix.MiuixSizeDraft
import gov.anzong.androidnga.ui.miuix.MiuixSizeItem
import gov.anzong.androidnga.ui.miuix.MiuixSizeOption
import gov.anzong.androidnga.ui.miuix.SizeSample
import gov.anzong.androidnga.ui.miuix.SizeSettingsLayout
import gov.anzong.androidnga.ui.miuix.formatSizeValue
import gov.anzong.androidnga.ui.reader.body.rememberClassicPostBodyTokens
import kotlin.math.roundToInt
import com.justwen.androidnga.module.message.R as MessageR

/**
 * Classic uses one scrollable page for the live preview and size controls.
 * Expressive keeps its own cards and pins the preview when the viewport has room.
 */
fun classicSizeSettingsView(activity: Activity, items: List<MiuixSizeItem>): View =
    ComposeView(activity).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            ClassicTheme {
                ClassicSizeSettingsScreen(items = items)
            }
        }
    }

@Composable
internal fun ClassicSizeSettingsScreen(items: List<MiuixSizeItem>) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val draft = remember(items) { MiuixSizeDraft(items) }

    SizeSettingsLayout(
        draft = draft,
        singleScroll = !expressive,
        modifier = Modifier
            .fillMaxSize()
            .background(colors.windowBackground),
        between = { if (!expressive) ClassicDivider(thickness = 1.dp, horizontalInset = 0.dp) },
        preview = { sample, anchors ->
            if (expressive) {
                ExpressiveSizePreview(sample, anchors)
            } else {
                ClassicSizePreview(sample, anchors)
            }
        },
        controls = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (expressive) 12.dp else ClassicDimens.screenPaddingH),
            ) {
                ClassicSectionHeader(
                    text = stringResource(R.string.miuix_size_controls),
                    modifier = Modifier.padding(
                        start = if (expressive) 12.dp else 0.dp,
                        top = ClassicDimens.spaceMD,
                        bottom = if (expressive) ClassicDimens.spaceSM else ClassicDimens.spaceXS,
                    ),
                )
                Column(verticalArrangement = Arrangement.spacedBy(if (expressive) 2.dp else 0.dp)) {
                    items.forEachIndexed { index, item ->
                        if (!expressive && index > 0) {
                            ClassicDivider(
                                thickness = 1.dp,
                                horizontalInset = 0.dp,
                            )
                        }
                        val currentVal = draft.value(item.option)
                        val rowContent: @Composable () -> Unit = {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = if (expressive) 16.dp else 0.dp,
                                        vertical = 12.dp,
                                    ),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = item.title,
                                        style = ClassicTextStyles.itemTitle,
                                        color = colors.textPrimary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = { draft.reset(item.option) },
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.btn_ic_refresh),
                                            contentDescription = stringResource(R.string.miuix_size_reset, item.title),
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                ClassicIndicatorSeekBar(
                                    value = currentVal,
                                    valueText = formatSizeValue(item.option, currentVal),
                                    onValueChange = { draft.change(item.option, it) },
                                    valueRange = item.min.toFloat()..item.max.toFloat(),
                                    onValueChangeFinished = { draft.finish(item.option) },
                                    modifier = Modifier.fillMaxWidth(),
                                    sliderModifier = Modifier
                                        .testTag("size_control_${item.option.name}")
                                        .semantics { contentDescription = item.title },
                                )
                            }
                        }
                        if (expressive) {
                            Surface(
                                shape = ExpressiveShapes.segmentedItem(index, items.size),
                                color = colors.rowPrimary,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                rowContent()
                            }
                        } else {
                            rowContent()
                        }
                    }
                }
                Spacer(Modifier.height(ClassicDimens.spaceLG))
            }
        },
    )
}

@Composable
private fun ClassicSizePreview(
    sample: SizeSample,
    anchors: Map<MiuixSizeOption, BringIntoViewRequester>,
) {
    val colors = LocalClassicColors.current
    val density = LocalDensity.current
    val topicMetaSize = with(density) { 12.dp.toSp() }
    val floorMetaSize = with(density) { 14.dp.toSp() }
    val heading = Modifier.padding(start = ClassicDimens.screenPaddingH, top = ClassicDimens.spaceMD)
    ClassicSectionHeader(stringResource(R.string.miuix_size_topics), modifier = heading)
    Column(Modifier.fillMaxWidth().background(colors.rowPrimary).padding(12.dp)) {
        Text(
            text = stringResource(R.string.miuix_size_subject),
            color = colors.textPrimary,
            fontSize = with(density) { sample.titleSp.dp.toSp() },
            modifier = Modifier.previewAnchor(anchors, MiuixSizeOption.TOPIC).testTag("size_preview_topic"),
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_person), null, Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.miuix_size_author),
                color = colors.link,
                fontSize = topicMetaSize,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.size_preview_last_poster),
                color = colors.link,
                fontSize = topicMetaSize,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 140.dp),
            )
            Spacer(Modifier.width(8.dp))
            Image(painterResource(R.drawable.replies_icon), null, Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.size_preview_replies), color = colors.link, fontSize = topicMetaSize)
        }
    }
    ClassicDivider(horizontalInset = 0.dp)
    ClassicSectionHeader(stringResource(R.string.miuix_size_post), modifier = heading)
    Column(Modifier.fillMaxWidth().testTag("size_preview_post").background(colors.rowPrimary)) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ClassicPreviewAvatar(sample, anchors)
            Column(Modifier.weight(1f).padding(start = 2.dp)) {
                ClassicPreviewAuthorLine(floorMetaSize)
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = previewLocationAndPosts(),
                        color = colors.textDisabled,
                        fontSize = floorMetaSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Image(
                        painter = painterResource(R.drawable.ic_android_12dp),
                        contentDescription = stringResource(R.string.size_preview_client),
                        colorFilter = ColorFilter.tint(colorResource(R.color.topic_content_btn_color)),
                        modifier = Modifier.padding(end = 2.dp).size(12.dp),
                    )
                    Text(
                        text = stringResource(R.string.size_preview_classic_floor),
                        color = colors.textDisabled,
                        fontSize = floorMetaSize,
                        maxLines = 1,
                    )
                }
            }
        }
        SizePreviewBody(
            sample = sample,
            tokens = rememberClassicPostBodyTokens(sample.bodySp, colors.isDark, sample.emoticonDp),
            anchors = anchors,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

// Classic and Expressive use the same fallback image and nickname in ClassicArticleFloorItem.
@Composable
internal fun ClassicPreviewAvatar(sample: SizeSample, anchors: Map<MiuixSizeOption, BringIntoViewRequester>) {
    Image(
        painter = painterResource(MessageR.drawable.default_avatar),
        contentDescription = stringResource(R.string.miuix_size_avatar_label),
        contentScale = ContentScale.Crop,
        modifier = Modifier.padding(end = ClassicDimens.spaceSM)
            .previewAnchor(anchors, MiuixSizeOption.AVATAR).testTag("size_preview_avatar")
            .size(sample.avatarDp.dp).clip(ClassicShapes.pill),
    )
}

@Composable
internal fun ClassicPreviewAuthorLine(metaSize: TextUnit, metaLineHeight: TextUnit = TextUnit.Unspecified) {
    val colors = LocalClassicColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(
            text = stringResource(R.string.size_preview_classic_name, stringResource(R.string.miuix_size_author)),
            color = colors.accent,
            style = ClassicTextStyles.subtitle,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(top = ClassicDimens.spaceXS, end = 6.dp),
        )
        Text(
            text = stringResource(R.string.size_preview_time),
            color = colors.textDisabled,
            fontSize = metaSize,
            lineHeight = metaLineHeight,
            maxLines = 1,
        )
    }
}

@Composable
internal fun previewLocationAndPosts() = stringResource(
    R.string.article_author_location_posts,
    stringResource(R.string.size_preview_location),
    stringResource(R.string.size_preview_post_count),
)

@Composable
private fun ClassicIndicatorSeekBar(
    value: Float,
    valueText: String,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    sliderModifier: Modifier = Modifier,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-4f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val minBubbleWidth = 34.dp
    val thumbRadius = 8.dp
    val bubbleBg = if (expressive) MaterialTheme.colorScheme.primary else colors.accent
    val bubbleTextColor = if (expressive) MaterialTheme.colorScheme.onPrimary else Color.White

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 28.dp),
        ) {
            Column(
                modifier = Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    val thumbRadiusPx = thumbRadius.roundToPx()
                    val usablePx = (constraints.maxWidth - thumbRadiusPx * 2).coerceAtLeast(0)
                    val thumbCenterX = (thumbRadiusPx + usablePx * fraction).roundToInt()
                    val x = (thumbCenterX - placeable.width / 2)
                        .coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0))
                    val height = maxOf(constraints.minHeight, placeable.height)
                    layout(constraints.maxWidth, height) {
                        placeable.placeRelative(x, height - placeable.height)
                    }
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(min = minBubbleWidth)
                        .background(bubbleBg, if (expressive) ExpressiveShapes.pill else ClassicShapes.small)
                        .padding(horizontal = if (expressive) 8.dp else 6.dp, vertical = ClassicDimens.spaceXXS),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = valueText,
                        color = bubbleTextColor,
                        style = ClassicTextStyles.caption,
                        lineHeight = 14.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Canvas(modifier = Modifier.size(width = 8.dp, height = 5.dp)) {
                    val path = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(size.width, 0f)
                        lineTo(size.width / 2f, size.height)
                        close()
                    }
                    drawPath(path, color = bubbleBg)
                }
            }
        }
        ClassicSeekBar(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            onValueChangeFinished = onValueChangeFinished,
            modifier = sliderModifier.fillMaxWidth(),
        )
    }
}
