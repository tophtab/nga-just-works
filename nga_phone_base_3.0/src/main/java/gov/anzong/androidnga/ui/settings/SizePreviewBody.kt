package gov.anzong.androidnga.ui.settings

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.dp
import gov.anzong.androidnga.R
import gov.anzong.androidnga.core.ast.PostInline
import gov.anzong.androidnga.ui.miuix.MiuixSizeOption
import gov.anzong.androidnga.ui.miuix.SizeSample
import gov.anzong.androidnga.ui.reader.body.PostBodyCallbacks
import gov.anzong.androidnga.ui.reader.body.PostBodyTokens
import gov.anzong.androidnga.ui.reader.body.PostInlineText
import gov.anzong.androidnga.ui.reader.body.resolveEmoticonDisplayDp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

private const val FaceAsset = "ac/ac2.png"
private const val FaceSlot = "size_preview_emoticon"
private const val FaceMarker = "\uFFFC"

internal fun Modifier.previewAnchor(
    anchors: Map<MiuixSizeOption, BringIntoViewRequester>,
    option: MiuixSizeOption,
) = anchors[option]?.let { bringIntoViewRequester(it) } ?: this

/** Use the reader's inline slot API so the actual image can also own its scroll anchor. */
@Composable
internal fun SizePreviewBody(
    sample: SizeSample,
    tokens: PostBodyTokens,
    anchors: Map<MiuixSizeOption, BringIntoViewRequester>,
    modifier: Modifier = Modifier,
) {
    val paragraph = stringResource(R.string.miuix_size_paragraph, FaceMarker)
    val label = stringResource(R.string.miuix_size_face_label)
    val assets = LocalContext.current.assets
    val bitmap by produceState<ImageBitmap?>(null, assets) {
        value = withContext(Dispatchers.IO) {
            try {
                assets.open(FaceAsset).use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
            } catch (_: IOException) {
                null
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val face = bitmap
        val (width, height) = resolveEmoticonDisplayDp(
            FaceAsset,
            tokens.emoticonSizeDp.coerceAtMost(maxWidth.value.toInt()),
            face?.let { it.width to it.height },
        )
        val placeholder = with(LocalDensity.current) {
            Placeholder(width.dp.toSp(), height.dp.toSp(), PlaceholderVerticalAlign.AboveBaseline)
        }
        val inlineFace = InlineTextContent(placeholder) {
            val image = Modifier.fillMaxSize().previewAnchor(anchors, MiuixSizeOption.EMOTICON).testTag(FaceSlot)
            if (face == null) {
                Image(
                    painter = painterResource(R.drawable.ic_miuix_emoticon),
                    contentDescription = label,
                    modifier = image,
                    colorFilter = ColorFilter.tint(tokens.textColor),
                )
            } else {
                Image(
                    bitmap = face,
                    contentDescription = label,
                    modifier = image,
                    contentScale = ContentScale.Fit,
                    colorFilter = if (tokens.isDark) ColorFilter.tint(tokens.textColor) else null,
                )
            }
        }
        PostInlineText(
            inlines = listOf(PostInline.Text(paragraph.substringAfter(FaceMarker, missingDelimiterValue = ""))),
            tokens = tokens,
            // Keep even the lowest zoom values distinguishable while dragging.
            fontSizeOverrideSp = sample.bodySp,
            showImages = true,
            allImages = emptyList(),
            callbacks = remember { PostBodyCallbacks() },
            prefix = {
                append(paragraph.substringBefore(FaceMarker))
                appendInlineContent(FaceSlot, label)
            },
            extraInlineContent = mapOf(FaceSlot to inlineFace),
            modifier = Modifier.fillMaxWidth().previewAnchor(anchors, MiuixSizeOption.BODY).testTag("size_preview_body"),
        )
    }
}
