package gov.anzong.androidnga.ui.miuix

import android.app.Activity
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.MiuixTopBarBlur
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixIcons
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.reader.body.rememberMiuixPostBodyTokens
import gov.anzong.androidnga.ui.reader.bodyFontSizeFromZoom
import gov.anzong.androidnga.ui.settings.SizePreviewBody
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Slider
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

/** A drag and its finish can arrive before recomposition. Read the latest draft in both paths. */
internal class MiuixSizeDraft(items: List<MiuixSizeItem>) {
    private val byOption = items.associateBy { it.option }
    private val values = byOption.mapValues { (_, item) ->
        mutableFloatStateOf(item.initial.coerceIn(item.min, item.max).toFloat())
    }

    fun value(option: MiuixSizeOption) = values.getValue(option).floatValue

    fun change(option: MiuixSizeOption, value: Float) {
        val item = byOption.getValue(option)
        values.getValue(option).floatValue = value.coerceIn(item.min.toFloat(), item.max.toFloat())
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
                MiuixPage(
                    topBarBlur = MiuixTopBarBlur.Settings,
                    title = chrome?.title.orEmpty(),
                    navIcon = MiuixNavIcon.Back,
                    onNavigationClick = {
                        (activity as? ComponentActivity)?.onBackPressedDispatcher?.onBackPressed() ?: activity.finish()
                    },
                ) { page ->
                    MiuixSizeSettingsContent(
                        items, page.scrollModifier, miuixListPadding(page.padding, extraBottom = 24.dp),
                    )
                }
            }
        }
    }

@Composable
internal fun MiuixSizeSettingsContent(
    items: List<MiuixSizeItem>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val draft = remember(items) { MiuixSizeDraft(items) }
    SizeSettingsLayout(draft, modifier, contentPadding) { sample ->
        MiuixGroupCard(Modifier.padding(top = 12.dp)) {
            Column(Modifier.fillMaxWidth()) {
                MiuixSizePreview(sample)
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                items.forEach { SizeRow(it, draft) }
            }
        }
    }
}

/** Keep one scrolling parent at every height, including while the app bar collapses. */
@Composable
internal fun SizeSettingsLayout(
    draft: MiuixSizeDraft,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable (SizeSample) -> Unit,
) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding)) {
        content(draft.sample(LocalDensity.current.density))
    }
}

@Composable
private fun MiuixSizePreview(sample: SizeSample) {
    val colors = MiuixTheme.colorScheme
    val text = MiuixTheme.textStyles
    val author = stringResource(R.string.miuix_size_author)
    val muted = colors.onSurfaceVariantSummary
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(
            text = stringResource(R.string.miuix_size_subject),
            modifier = Modifier.testTag("size_preview_topic"),
            style = text.body1.copy(fontSize = sample.titleSp.sp, lineHeight = sample.titleSp.sp * 1.32f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            color = colors.onSurfaceContainer,
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(NgaMiuixIcons.Person, contentDescription = null, modifier = Modifier.size(15.dp), tint = muted)
            Text(
                text = stringResource(R.string.size_preview_people, author, stringResource(R.string.size_preview_last_poster)),
                modifier = Modifier.weight(1f).padding(start = 4.dp, end = 12.dp),
                style = text.footnote1,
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
                    style = text.footnote1,
                    color = muted,
                )
            }
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
    val tokens = rememberMiuixPostBodyTokens(sample.bodySp, NgaUiStyle.isNightMode(), sample.emoticonDp)
    Column(Modifier.fillMaxWidth().testTag("size_preview_post").padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val avatarLabel = stringResource(R.string.miuix_size_avatar_label)
            Box(
                modifier = Modifier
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
                        style = text.body1.copy(fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                        color = tokens.accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.size_preview_op),
                        modifier = Modifier.background(tokens.accentColor.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                        style = text.footnote1.copy(
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = tokens.accentColor,
                        maxLines = 1,
                    )
                }
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val metaStyle = text.footnote1.copy(fontSize = 11.sp, lineHeight = 16.sp)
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
                style = text.footnote1.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
                color = muted,
            )
        }
        SizePreviewBody(sample, tokens, Modifier.padding(top = 10.dp))
    }
}

internal fun formatSizeValue(option: MiuixSizeOption, value: Float): String =
    if (option == MiuixSizeOption.BODY) "${value.roundToInt()}%" else value.roundToInt().toString()

@Composable
private fun SizeRow(item: MiuixSizeItem, draft: MiuixSizeDraft) {
    val colors = MiuixTheme.colorScheme
    val text = MiuixTheme.textStyles
    val value = draft.value(item.option)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(item.title, style = text.body1, color = colors.onSurfaceContainer, modifier = Modifier.weight(1f))
            Text(formatSizeValue(item.option, value), style = text.body2, color = colors.primary)
            IconButton(
                onClick = { draft.reset(item.option) },
                minWidth = 48.dp,
                minHeight = 48.dp,
            ) {
                Icon(
                    imageVector = NgaSymbolIcons.Refresh,
                    contentDescription = stringResource(R.string.miuix_size_reset, item.title),
                    tint = colors.onSurfaceVariantSummary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Slider(
            value = value,
            valueRange = item.min.toFloat()..item.max.toFloat(),
            onValueChange = { draft.change(item.option, it) },
            onValueChangeFinished = { draft.finish(item.option) },
            modifier = Modifier.fillMaxWidth()
                .testTag("size_control_${item.option.name}")
                .semantics { contentDescription = item.title }
                .padding(top = 8.dp),
        )
    }
}
