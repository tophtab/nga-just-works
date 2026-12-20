package gov.anzong.androidnga.ui.settings

import android.app.Activity
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.miuix.MiuixSizeDraft
import gov.anzong.androidnga.ui.miuix.MiuixSizeItem
import gov.anzong.androidnga.ui.miuix.MiuixSizeOption
import gov.anzong.androidnga.ui.miuix.PreviewEmoticon
import gov.anzong.androidnga.ui.miuix.SizeSample
import gov.anzong.androidnga.ui.miuix.formatSizeValue

/**
 * Material 3 Compose counterpart of [gov.anzong.androidnga.ui.miuix.miuixSizeSettingsView],
 * sharing [MiuixSizeItem] / [MiuixSizeDraft] and eliminating legacy SignSeekBar & WebView XML.
 */
fun classicSizeSettingsView(activity: Activity, items: List<MiuixSizeItem>): View =
    ComposeView(activity).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            AppM3Theme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    ClassicSizeSettingsContent(
                        items = items,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }

@Composable
private fun ClassicSizeSettingsContent(items: List<MiuixSizeItem>, modifier: Modifier) {
    val draft = remember(items) { MiuixSizeDraft(items) }
    val previewScroll = rememberScrollState()
    val controlsScroll = rememberScrollState()
    val anchors = remember { MiuixSizeOption.entries.associateWith { BringIntoViewRequester() } }
    val target = draft.lastChanged

    LaunchedEffect(target, draft.revision, previewScroll.maxValue, previewScroll.viewportSize) {
        if (target != null && previewScroll.viewportSize > 0) {
            anchors.getValue(target).bringIntoView()
        }
    }

    BoxWithConstraints(modifier) {
        val previewHeight = minOf(320.dp, maxHeight * 0.50f)
        Column(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(previewHeight)
                    .verticalScroll(previewScroll),
            ) {
                ClassicSizePreview(draft.sample(LocalDensity.current.density), anchors)
            }
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(controlsScroll),
            ) {
                ClassicSettingsSection(title = stringResource(R.string.miuix_size_controls)) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        items.forEach { ClassicSizeRow(it, draft) }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ClassicSizePreview(
    sample: SizeSample,
    anchors: Map<MiuixSizeOption, BringIntoViewRequester>,
) {
    fun Modifier.anchor(option: MiuixSizeOption) = bringIntoViewRequester(anchors.getValue(option))
    val colors = MaterialTheme.colorScheme

    ClassicSettingsSection(title = stringResource(R.string.miuix_size_topics)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = stringResource(R.string.miuix_size_subject),
                modifier = Modifier.anchor(MiuixSizeOption.TOPIC).testTag("size_preview_topic"),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = sample.titleSp.sp,
                    lineHeight = (sample.titleSp * 1.32f).sp,
                ),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(R.string.miuix_size_meta),
                modifier = Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }

    Spacer(Modifier.height(12.dp))
    ClassicSettingsSection(title = stringResource(R.string.miuix_size_post)) {
        Column(
            Modifier
                .fillMaxWidth()
                .testTag("size_preview_post")
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.drawerdefaulticon),
                    contentDescription = stringResource(R.string.miuix_size_avatar_label),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .anchor(MiuixSizeOption.AVATAR)
                        .testTag("size_preview_avatar")
                        .size(sample.avatarDp.dp)
                        .clip(CircleShape),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.miuix_size_author),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.primary,
                    )
                    Text(
                        text = stringResource(R.string.miuix_size_floor),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                val body: @Composable (Modifier) -> Unit = { slot ->
                    Text(
                        text = stringResource(R.string.miuix_size_paragraph),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = sample.bodySp.sp,
                            lineHeight = (sample.bodySp * 1.45f).sp,
                        ),
                        color = colors.onSurface,
                        modifier = slot.anchor(MiuixSizeOption.BODY).testTag("size_preview_body"),
                    )
                }
                val face = Modifier.anchor(MiuixSizeOption.EMOTICON)
                if (maxWidth - sample.emoticonDp.dp < 144.dp) {
                    Column {
                        body(Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        PreviewEmoticon(sample.emoticonDp, face, tint = colors.onSurface)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        body(Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        PreviewEmoticon(sample.emoticonDp, face, tint = colors.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicSizeRow(item: MiuixSizeItem, draft: MiuixSizeDraft) {
    val value = draft.value(item.option)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatSizeValue(item.option, value),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("size_control_${item.option.name}")
                .semantics { contentDescription = item.title },
            value = value,
            onValueChange = { draft.change(item.option, it) },
            valueRange = item.min.toFloat()..item.max.toFloat(),
            onValueChangeFinished = { draft.finish(item.option) },
        )
    }
}
