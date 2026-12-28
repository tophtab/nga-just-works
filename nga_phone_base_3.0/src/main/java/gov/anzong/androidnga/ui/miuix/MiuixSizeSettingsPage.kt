package gov.anzong.androidnga.ui.miuix

import android.app.Activity
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixIcons
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.reader.body.rememberMiuixPostBodyTokens
import gov.anzong.androidnga.ui.reader.bodyFontSizeFromZoom
import gov.anzong.androidnga.ui.settings.SizePreviewBody
import gov.anzong.androidnga.ui.settings.previewAnchor
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

enum class MiuixSizeOption { TOPIC, AVATAR, EMOTICON, BODY }

class MiuixSizeItem(
    val option: MiuixSizeOption,
    val title: String,
    val min: Int,
    val max: Int,
    val initial: Int,
    val default: Int,
    val onCommit: (Int) -> Unit,
)

internal data class SizeSample(val titleSp: Int, val avatarDp: Float, val emoticonDp: Int, val bodySp: Float)

internal data class SizeSettingsVisuals(
    val bodyStyle: TextStyle,
    val authorStyle: TextStyle,
    val valueStyle: TextStyle,
    val metaStyle: TextStyle,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val primary: Color,
    val sectionGap: Dp = 0.dp,
    val previewMaxHeight: Dp = 324.dp,
    val previewHeightFraction: Float = 0.52f,
    val rowVerticalPadding: Dp = 10.dp,
)

/** A drag and its finish can arrive before recomposition. Read the latest draft in both paths. */
internal class MiuixSizeDraft(items: List<MiuixSizeItem>) {
    private val byOption = items.associateBy { it.option }
    private val values = byOption.mapValues { (_, item) ->
        mutableFloatStateOf(item.initial.coerceIn(item.min, item.max).toFloat())
    }
    var lastChanged by mutableStateOf<MiuixSizeOption?>(null)
        private set
    var revision by mutableIntStateOf(0)
        private set

    fun value(option: MiuixSizeOption) = values.getValue(option).floatValue

    fun change(option: MiuixSizeOption, value: Float) {
        val item = byOption.getValue(option)
        values.getValue(option).floatValue = value.coerceIn(item.min.toFloat(), item.max.toFloat())
        lastChanged = option
        revision++
    }

    fun finish(option: MiuixSizeOption) {
        byOption.getValue(option).onCommit(value(option).roundToInt())
    }

    fun reset(option: MiuixSizeOption) {
        val item = byOption.getValue(option)
        change(option, item.default.toFloat())
        finish(option)
    }

    fun sample(density: Float): SizeSample = SizeSample(
        titleSp = value(MiuixSizeOption.TOPIC).roundToInt(),
        avatarDp = value(MiuixSizeOption.AVATAR).roundToInt() / density,
        emoticonDp = value(MiuixSizeOption.EMOTICON).roundToInt(),
        bodySp = bodyFontSizeFromZoom(value(MiuixSizeOption.BODY).roundToInt()),
    )
}

fun miuixSizeSettingsView(activity: Activity, items: List<MiuixSizeItem>): View =
    ComposeView(activity).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            NgaMiuixTheme {
                val chrome = (activity as? MiuixChromeOwner)?.miuixChrome
                val colors = MiuixTheme.colorScheme
                val text = MiuixTheme.textStyles
                MiuixPage(
                    title = chrome?.title.orEmpty(),
                    navIcon = MiuixNavIcon.Back,
                    onNavigationClick = {
                        (activity as? ComponentActivity)?.onBackPressedDispatcher?.onBackPressed() ?: activity.finish()
                    },
                ) { page ->
                    SizeSettingsContent(
                        items = items,
                        visuals = SizeSettingsVisuals(
                            bodyStyle = text.body1,
                            authorStyle = text.body1,
                            valueStyle = text.body2,
                            metaStyle = text.footnote1,
                            onSurface = colors.onSurfaceContainer,
                            onSurfaceMuted = colors.onSurfaceVariantSummary,
                            primary = colors.primary,
                        ),
                        scrollModifier = page.scrollModifier,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = miuixListPadding(page.padding, extraBottom = 24.dp),
                        section = { title, content ->
                            SmallTitle(text = title)
                            MiuixGroupCard { content() }
                        },
                        slider = { value, range, onChange, onFinish, sliderModifier ->
                            Slider(
                                modifier = sliderModifier.padding(top = 8.dp),
                                value = value,
                                onValueChange = onChange,
                                valueRange = range,
                                onValueChangeFinished = onFinish,
                            )
                        },
                    )
                }
            }
        }
    }

private val MinimumSplitViewportHeight = 480.dp

@Composable
internal fun SizeSettingsLayout(
    draft: MiuixSizeDraft,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    previewMaxHeight: Dp = 324.dp,
    previewHeightFraction: Float = 0.52f,
    scrollModifier: Modifier = Modifier,
    singleScroll: Boolean = false,
    between: @Composable () -> Unit = {},
    preview: @Composable (sample: SizeSample, anchors: Map<MiuixSizeOption, BringIntoViewRequester>) -> Unit,
    controls: @Composable () -> Unit,
) {
    val controlsScroll = rememberScrollState()
    BoxWithConstraints(modifier) {
        val contentModifier = Modifier.fillMaxSize().padding(contentPadding)
        // Decide using the host height, not the space left by the collapsing Miuix bar:
        // collapsing the bar must not switch scroll owners mid-gesture.
        if (singleScroll || maxHeight < MinimumSplitViewportHeight) {
            Column(contentModifier.then(scrollModifier).verticalScroll(controlsScroll)) {
                preview(draft.sample(LocalDensity.current.density), emptyMap())
                between()
                controls()
            }
        } else {
            val previewScroll = rememberScrollState()
            val anchors = remember { MiuixSizeOption.entries.associateWith { BringIntoViewRequester() } }
            val target = draft.lastChanged
            LaunchedEffect(target, draft.revision, previewScroll.maxValue, previewScroll.viewportSize) {
                if (target != null && previewScroll.viewportSize > 0) {
                    anchors.getValue(target).bringIntoView()
                }
            }
            val availableHeight = maxHeight - contentPadding.calculateTopPadding() - contentPadding.calculateBottomPadding()
            val previewHeight = minOf(previewMaxHeight, availableHeight.coerceAtLeast(0.dp) * previewHeightFraction)
            Column(contentModifier) {
                Column(Modifier.fillMaxWidth().height(previewHeight).verticalScroll(previewScroll)) {
                    preview(draft.sample(LocalDensity.current.density), anchors)
                }
                between()
                Column(Modifier.fillMaxWidth().weight(1f).then(scrollModifier).verticalScroll(controlsScroll)) {
                    controls()
                }
            }
        }
    }
}

@Composable
internal fun SizeSettingsContent(
    items: List<MiuixSizeItem>,
    visuals: SizeSettingsVisuals,
    modifier: Modifier,
    contentPadding: PaddingValues,
    scrollModifier: Modifier,
    section: @Composable (title: String, content: @Composable () -> Unit) -> Unit,
    slider: @Composable (
        value: Float,
        range: ClosedFloatingPointRange<Float>,
        onChange: (Float) -> Unit,
        onFinish: () -> Unit,
        modifier: Modifier,
    ) -> Unit,
) {
    val draft = remember(items) { MiuixSizeDraft(items) }
    SizeSettingsLayout(
        draft = draft,
        modifier = modifier,
        contentPadding = contentPadding,
        previewMaxHeight = visuals.previewMaxHeight,
        previewHeightFraction = visuals.previewHeightFraction,
        scrollModifier = scrollModifier,
        between = { if (visuals.sectionGap > 0.dp) Spacer(Modifier.height(visuals.sectionGap)) },
        preview = { sample, anchors -> MiuixSizePreview(sample, anchors, visuals, section) },
        controls = {
            section(stringResource(R.string.miuix_size_controls)) {
                Column(Modifier.fillMaxWidth().padding(vertical = if (visuals.sectionGap > 0.dp) 6.dp else 0.dp)) {
                    items.forEach { SizeRow(it, draft, visuals, slider) }
                }
            }
            if (visuals.sectionGap > 0.dp) Spacer(Modifier.height(16.dp))
        },
    )
}

@Composable
private fun MiuixSizePreview(
    sample: SizeSample,
    anchors: Map<MiuixSizeOption, BringIntoViewRequester>,
    visuals: SizeSettingsVisuals,
    section: @Composable (title: String, content: @Composable () -> Unit) -> Unit,
) {
    val author = stringResource(R.string.miuix_size_author)
    val muted = visuals.onSurfaceMuted
    section(stringResource(R.string.miuix_size_topics)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = stringResource(R.string.miuix_size_subject),
                modifier = Modifier.previewAnchor(anchors, MiuixSizeOption.TOPIC).testTag("size_preview_topic"),
                style = visuals.bodyStyle.copy(fontSize = sample.titleSp.sp, lineHeight = sample.titleSp.sp * 1.32f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                color = visuals.onSurface,
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(NgaMiuixIcons.Person, contentDescription = null, modifier = Modifier.size(15.dp), tint = muted)
                Text(
                    text = stringResource(R.string.size_preview_people, author, stringResource(R.string.size_preview_last_poster)),
                    modifier = Modifier.weight(1f).padding(start = 4.dp, end = 12.dp),
                    style = visuals.metaStyle,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.widthIn(min = 56.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(NgaMiuixIcons.Reply, contentDescription = null, modifier = Modifier.size(15.dp), tint = muted)
                    Text(
                        text = stringResource(R.string.size_preview_replies),
                        modifier = Modifier.padding(start = 4.dp),
                        style = visuals.metaStyle,
                        color = muted,
                    )
                }
            }
        }
    }
    if (visuals.sectionGap > 0.dp) Spacer(Modifier.height(visuals.sectionGap))
    section(stringResource(R.string.miuix_size_post)) {
        val tokens = rememberMiuixPostBodyTokens(sample.bodySp, NgaUiStyle.isNightMode(), sample.emoticonDp)
        Column(Modifier.fillMaxWidth().testTag("size_preview_post").padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val avatarLabel = stringResource(R.string.miuix_size_avatar_label)
                Box(
                    modifier = Modifier
                        .previewAnchor(anchors, MiuixSizeOption.AVATAR)
                        .testTag("size_preview_avatar")
                        .semantics {
                            contentDescription = avatarLabel
                            role = Role.Image
                        }
                        .size(sample.avatarDp.dp)
                        .clip(CircleShape)
                        .background(tokens.chipBackground),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_person),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(muted),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = author,
                            modifier = Modifier.weight(1f, fill = false),
                            style = visuals.authorStyle.copy(fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                            color = tokens.accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.size_preview_op),
                            modifier = Modifier.background(tokens.accentColor.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                            style = visuals.metaStyle.copy(
                                fontSize = 10.sp,
                                lineHeight = 13.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = tokens.accentColor,
                            maxLines = 1,
                        )
                    }
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        val metaStyle = visuals.metaStyle.copy(fontSize = 11.sp, lineHeight = 16.sp)
                        Text(
                            text = stringResource(
                                R.string.miuix_size_meta,
                                stringResource(R.string.size_preview_time),
                                stringResource(R.string.size_preview_post_count),
                                stringResource(R.string.size_preview_location),
                            ),
                            modifier = Modifier.weight(1f, fill = false),
                            style = metaStyle,
                            color = muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(" · ", style = metaStyle, color = muted)
                        Image(
                            painter = painterResource(R.drawable.ic_android_12dp),
                            contentDescription = stringResource(R.string.size_preview_client),
                            colorFilter = ColorFilter.tint(muted),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.miuix_size_floor),
                    modifier = Modifier.padding(start = 8.dp),
                    style = visuals.metaStyle.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
                    color = muted,
                )
            }
            SizePreviewBody(sample, tokens, anchors, Modifier.padding(top = 10.dp))
        }
    }
}

internal fun formatSizeValue(option: MiuixSizeOption, value: Float): String =
    if (option == MiuixSizeOption.BODY) "${value.roundToInt()}%" else value.roundToInt().toString()

@Composable
private fun SizeRow(
    item: MiuixSizeItem,
    draft: MiuixSizeDraft,
    visuals: SizeSettingsVisuals,
    slider: @Composable (
        value: Float,
        range: ClosedFloatingPointRange<Float>,
        onChange: (Float) -> Unit,
        onFinish: () -> Unit,
        modifier: Modifier,
    ) -> Unit,
) {
    val value = draft.value(item.option)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = visuals.rowVerticalPadding)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(item.title, style = visuals.bodyStyle, color = visuals.onSurface, modifier = Modifier.weight(1f))
            Text(formatSizeValue(item.option, value), style = visuals.valueStyle, color = visuals.primary)
            IconButton(
                onClick = { draft.reset(item.option) },
                minWidth = 48.dp,
                minHeight = 48.dp,
            ) {
                Icon(
                    imageVector = NgaSymbolIcons.Refresh,
                    contentDescription = stringResource(R.string.miuix_size_reset, item.title),
                    tint = visuals.onSurfaceMuted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        slider(
            value,
            item.min.toFloat()..item.max.toFloat(),
            { draft.change(item.option, it) },
            { draft.finish(item.option) },
            Modifier.fillMaxWidth()
                .testTag("size_control_${item.option.name}")
                .semantics { contentDescription = item.title },
        )
    }
}
