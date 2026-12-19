package gov.anzong.androidnga.ui.miuix

import android.app.Activity
import android.graphics.BitmapFactory
import android.view.View
import androidx.activity.ComponentActivity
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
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
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import gov.anzong.androidnga.R
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    val onCommit: (Int) -> Unit,
)

internal data class SizeSample(val titleSp: Int, val avatarDp: Float, val emoticonDp: Int, val bodySp: Float)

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
        val item = byOption.getValue(option)
        val value = value(option)
        item.onCommit(value.roundToInt())
    }

    fun sample(density: Float): SizeSample = SizeSample(
        titleSp = value(MiuixSizeOption.TOPIC).roundToInt(),
        // ArticleListAdapter sizes avatars in physical pixels. Reader images use CSS pixels.
        avatarDp = value(MiuixSizeOption.AVATAR).roundToInt() / density,
        emoticonDp = value(MiuixSizeOption.EMOTICON).roundToInt(),
        // The reader's style.css starts at 24px and applies the stored text-zoom percentage.
        bodySp = 24f * value(MiuixSizeOption.BODY).roundToInt() / 100f,
    )
}

fun miuixSizeSettingsView(activity: Activity, items: List<MiuixSizeItem>): View =
    ComposeView(activity).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            NgaMiuixTheme {
                val chrome = (activity as? MiuixChromeOwner)?.miuixChrome
                MiuixPage(
                    title = chrome?.title.orEmpty(),
                    navIcon = MiuixNavIcon.Back,
                    onNavigationClick = {
                        (activity as? ComponentActivity)?.onBackPressedDispatcher?.onBackPressed() ?: activity.finish()
                    },
                ) { page ->
                    val padding = miuixListPadding(page.padding, extraBottom = 24.dp)
                    SizeSettingsContent(items, page.scrollModifier, Modifier.fillMaxSize().padding(
                        top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding(),
                    ))
                }
            }
        }
    }

@Composable
internal fun SizeSettingsContent(items: List<MiuixSizeItem>, scrollModifier: Modifier, modifier: Modifier) {
    val draft = remember(items) { MiuixSizeDraft(items) }
    val previewScroll = rememberScrollState()
    val controlsScroll = rememberScrollState()
    val anchors = remember { MiuixSizeOption.entries.associateWith { BringIntoViewRequester() } }
    val target = draft.lastChanged
    // Scroll only enough to reveal the changed element, including a middle row on short screens.
    LaunchedEffect(target, draft.revision, previewScroll.maxValue, previewScroll.viewportSize) {
        if (target != null && previewScroll.viewportSize > 0) {
            anchors.getValue(target).bringIntoView()
        }
    }
    BoxWithConstraints(modifier) {
        val previewHeight = minOf(324.dp, maxHeight * 0.52f)
        val preview: @Composable (Modifier) -> Unit = { slot ->
            Column(slot.verticalScroll(previewScroll)) {
                SizePreview(draft.sample(LocalDensity.current.density), anchors)
            }
        }
        val controls: @Composable (Modifier) -> Unit = { slot ->
            Column(slot.then(scrollModifier).verticalScroll(controlsScroll)) {
                SmallTitle(text = stringResource(R.string.miuix_size_controls))
                MiuixGroupCard {
                    Column(Modifier.fillMaxWidth()) {
                        items.forEach { SizeRow(it, draft) }
                    }
                }
            }
        }
        // Keep previews above controls in portrait and landscape. Give each its own scroll owner.
        Column(Modifier.fillMaxSize()) {
            preview(Modifier.fillMaxWidth().height(previewHeight))
            controls(Modifier.fillMaxWidth().weight(1f))
        }
    }
}

@Composable
private fun SizePreview(sample: SizeSample, anchors: Map<MiuixSizeOption, BringIntoViewRequester>) {
    fun Modifier.anchor(option: MiuixSizeOption) = bringIntoViewRequester(anchors.getValue(option))
    val colors = MiuixTheme.colorScheme
    val text = MiuixTheme.textStyles
    SmallTitle(text = stringResource(R.string.miuix_size_topics))
    MiuixGroupCard {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(stringResource(R.string.miuix_size_subject),
                modifier = Modifier.anchor(MiuixSizeOption.TOPIC).testTag("size_preview_topic"),
                style = text.body1.copy(fontSize = sample.titleSp.sp, lineHeight = (sample.titleSp * 1.32f).sp),
                maxLines = 3, overflow = TextOverflow.Ellipsis, color = colors.onSurfaceContainer)
            Text(stringResource(R.string.miuix_size_meta), modifier = Modifier.padding(top = 6.dp),
                style = text.footnote1, color = colors.onSurfaceVariantSummary)
        }
    }
    SmallTitle(text = stringResource(R.string.miuix_size_post))
    MiuixGroupCard {
        Column(Modifier.fillMaxWidth().testTag("size_preview_post").padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.drawerdefaulticon), stringResource(R.string.miuix_size_avatar_label),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.anchor(MiuixSizeOption.AVATAR).testTag("size_preview_avatar").size(sample.avatarDp.dp).clip(CircleShape))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.miuix_size_author), style = text.body1, color = colors.primary)
                    Text(stringResource(R.string.miuix_size_floor), style = text.footnote1,
                        color = colors.onSurfaceVariantSummary)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                val body: @Composable (Modifier) -> Unit = { slot ->
                    Text(stringResource(R.string.miuix_size_paragraph),
                        style = text.body1.copy(fontSize = sample.bodySp.sp, lineHeight = (sample.bodySp * 1.45f).sp),
                        color = colors.onSurfaceContainer,
                        modifier = slot.anchor(MiuixSizeOption.BODY).testTag("size_preview_body"))
                }
                val face = Modifier.anchor(MiuixSizeOption.EMOTICON)
                if (maxWidth - sample.emoticonDp.dp < 144.dp) {
                    Column {
                        body(Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        PreviewEmoticon(sample.emoticonDp, face)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        body(Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        PreviewEmoticon(sample.emoticonDp, face)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PreviewEmoticon(
    width: Int,
    anchor: Modifier,
    tint: Color = MiuixTheme.colorScheme.onSurfaceContainer,
) {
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
    val modifier = anchor.testTag("size_preview_emoticon").size(width.dp)
    val description = stringResource(R.string.miuix_size_face_label)
    val ink = ColorFilter.tint(tint)
    val bitmap = face
    if (bitmap == null) Image(painterResource(R.drawable.ic_miuix_emoticon), description, modifier, colorFilter = ink)
    else Image(bitmap, description, modifier, contentScale = ContentScale.Fit, colorFilter = ink)
}

internal fun formatSizeValue(option: MiuixSizeOption, value: Float): String =
    if (option == MiuixSizeOption.BODY) "${value.roundToInt()}%" else value.roundToInt().toString()

@Composable
private fun SizeRow(item: MiuixSizeItem, draft: MiuixSizeDraft) {
    val value = draft.value(item.option)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(item.title, style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onSurfaceContainer, modifier = Modifier.weight(1f))
            Text(formatSizeValue(item.option, value),
                style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.primary)
        }
        Slider(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("size_control_${item.option.name}")
                .semantics { contentDescription = item.title },
            value = value,
            onValueChange = { draft.change(item.option, it) },
            valueRange = item.min.toFloat()..item.max.toFloat(),
            onValueChangeFinished = { draft.finish(item.option) },
        )
    }
}
