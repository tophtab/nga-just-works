package gov.anzong.androidnga.ui.settings

import android.app.Activity
import android.graphics.BitmapFactory
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.miuix.MiuixSizeDraft
import gov.anzong.androidnga.ui.miuix.MiuixSizeItem
import gov.anzong.androidnga.ui.miuix.MiuixSizeOption
import gov.anzong.androidnga.ui.miuix.SizeSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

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
                            .navigationBarsPadding()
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
                Text(
                    text = stringResource(R.string.miuix_size_controls),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                ) {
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

    Text(
        text = stringResource(R.string.miuix_size_topics),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = stringResource(R.string.miuix_size_subject),
                modifier = Modifier.anchor(MiuixSizeOption.TOPIC),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = sample.titleSp.sp,
                    lineHeight = (sample.titleSp * 1.32f).sp,
                ),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.miuix_size_meta),
                modifier = Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    Spacer(Modifier.height(12.dp))
    Text(
        text = stringResource(R.string.miuix_size_post),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.drawerdefaulticon),
                    contentDescription = stringResource(R.string.miuix_size_avatar_label),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .anchor(MiuixSizeOption.AVATAR)
                        .size(sample.avatarDp.dp)
                        .clip(CircleShape),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.miuix_size_author),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.miuix_size_floor),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = slot.anchor(MiuixSizeOption.BODY),
                    )
                }
                val face = Modifier.anchor(MiuixSizeOption.EMOTICON)
                if (maxWidth - sample.emoticonDp.dp < 144.dp) {
                    Column {
                        body(Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        ClassicPreviewEmoticon(sample.emoticonDp, face)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        body(Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        ClassicPreviewEmoticon(sample.emoticonDp, face)
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicPreviewEmoticon(width: Int, modifier: Modifier = Modifier) {
    val assets = LocalContext.current.assets
    val face by produceState<ImageBitmap?>(null, assets) {
        value = withContext(Dispatchers.IO) {
            try {
                assets.open("ac/ac2.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
            } catch (_: java.io.IOException) {
                null
            }
        }
    }
    val iconModifier = modifier.size(width.dp)
    val description = stringResource(R.string.miuix_size_face_label)
    val ink = ColorFilter.tint(MaterialTheme.colorScheme.onSurface)
    val bitmap = face
    if (bitmap == null) {
        Image(painterResource(R.drawable.ic_miuix_emoticon), description, iconModifier, colorFilter = ink)
    } else {
        Image(bitmap, description, iconModifier, contentScale = ContentScale.Fit, colorFilter = ink)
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
                text = if (item.option == MiuixSizeOption.BODY) "${value.roundToInt()}%" else value.roundToInt().toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            modifier = Modifier.fillMaxWidth(),
            value = value,
            onValueChange = { draft.change(item.option, it) },
            valueRange = item.min.toFloat()..item.max.toFloat(),
            onValueChangeFinished = { draft.finish(item.option) },
        )
    }
}
