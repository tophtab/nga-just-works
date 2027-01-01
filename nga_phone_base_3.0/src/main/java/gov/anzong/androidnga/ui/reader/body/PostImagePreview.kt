package gov.anzong.androidnga.ui.reader.body

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import coil.compose.AsyncImage
import coil.decode.Decoder
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import gov.anzong.androidnga.core.ast.PostBlock
import java.io.IOException
import java.util.WeakHashMap

internal val LocalReaderPreviews = staticCompositionLocalOf<ReaderPreviews?> { null }

/** Bounded geometry only after the last nearby copy leaves. Never persist URLs or share between readers. */
internal class ReaderPreviews {
    val dimensions = LruCache<String, IntSize>(256)
    val active = mutableMapOf<PreviewKey, PreviewCopies>()
}

// Body previews use the available width and retain source geometry. Album tiles are cropped
// to the measured rectangle; neither their pixels nor their aspect ratio belong to the body.
internal data class PreviewKey(val url: String, val width: Int, val cropHeight: Int? = null)

/** Only identical previews share a bitmap; independently animating drawables keep their own painters. */
internal class PreviewCopies {
    val owners = mutableListOf<Any>()
    var primary by mutableStateOf<Any?>(null)
    var bitmap by mutableStateOf<ImageBitmap?>(null)
    var size by mutableStateOf<IntSize?>(null)
    var independent by mutableStateOf(false)
}

private class PreviewHorizon {
    var near by mutableStateOf(false)
    private var lastTop: Int? = null

    fun update(top: Int, bottom: Int, horizontalOverlap: Boolean, height: Int) {
        // A small lead in the direction of travel, a shorter tail and hysteresis on exit.
        val forward = top <= (lastTop ?: top)
        lastTop = top
        val lead = height / 4
        val tail = height / 10
        val margin = if (near) height / 5 else 0
        near = horizontalOverlap && height > 0 && bottom > -(if (forward) tail else lead) - margin &&
            top < height + (if (forward) lead else tail) + margin
    }
}

/** Track the actual slot, not the whole (potentially thousands of pixels tall) lazy floor. */
@Composable
internal fun NearPostImage(modifier: Modifier, label: String, content: @Composable () -> Unit) {
    val root = LocalView.current.rootView
    val horizon = remember(root) { PreviewHorizon() }
    Box(
        modifier.semantics { contentDescription = label }
            .onLayoutRectChanged(throttleMillis = 0, debounceMillis = 0) { bounds ->
                val rect = bounds.boundsInWindow
                horizon.update(rect.top, rect.bottom, rect.right > 0 && rect.left < root.width, root.height)
            },
    ) {
        if (horizon.near) content()
    }
}

/** Source bounds are not the sampled drawable's bounds. Peek on Coil's decoder dispatcher,
 * without consuming the stream or replacing Coil's EXIF and animated image decoders. */
private class PreviewHeader : Decoder.Factory {
    private companion object {
        // Only accessed from the painter's main-thread success callback. Coil can return the same
        // sampled bitmap to a new reader without decoding it again. Keep no URLs or strong pixels.
        val sourceByBitmap = WeakHashMap<Bitmap, IntSize>()
    }

    @Volatile private var original: IntSize? = null

    override fun create(result: coil.fetch.SourceResult, options: coil.request.Options, imageLoader: coil.ImageLoader): Decoder? {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            result.source.source().peek().inputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth > 0 && bounds.outHeight > 0) original = IntSize(bounds.outWidth, bounds.outHeight)
        } catch (_: IOException) {
            // Let the real decoder decide whether it can read this source.
        }
        return null
    }

    fun displaySize(bitmap: Bitmap?, w: Int, h: Int): IntSize {
        val raw = original ?: return bitmap?.let { sourceByBitmap[it] } ?: IntSize(w, h)
        val oriented = if ((raw.width > raw.height) != (w > h)) IntSize(raw.height, raw.width) else raw
        if (bitmap != null && (oriented.width != w || oriented.height != h)) sourceByBitmap[bitmap] = oriented
        return oriented
    }
}

@Composable
internal fun PostImagePreview(
    block: PostBlock.ImageBlock,
    tokens: PostBodyTokens,
    maxWidthDp: Float,
    inline: Boolean,
    cornerRadius: Dp,
    onOpen: () -> Unit,
) {
    val store = LocalReaderPreviews.current ?: remember { ReaderPreviews() }
    val url = block.url
    val width = with(LocalDensity.current) { maxWidthDp.dp.roundToPx().coerceIn(1, 4096) }
    val key = remember(url, width) { PreviewKey(url, width) }
    var measured by remember(store, url) { mutableStateOf(store.dimensions[url]) }
    val size = measured?.let { resolveImageDisplayDp(it.width, it.height, maxWidthDp) }
    val geometry = when {
        size != null -> Modifier.size(size.first.dp, size.second.dp)
        inline -> Modifier.size(48.dp)
        else -> Modifier.fillMaxWidth().height(64.dp)
    }
    NearPostImage(
        geometry.clip(RoundedCornerShape(cornerRadius))
            .let { if (tokens.isClassic) it else it.background(tokens.collapseBackground) }
            .clickable(onClick = onOpen),
        block.caption ?: "帖子图片",
    ) {
        SharedPreview(store, key) { measured = it }
    }
}

@Composable
internal fun AlbumThumbnail(store: ReaderPreviews, image: PostBlock.ImageBlock) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    NearPostImage(Modifier.fillMaxSize().onSizeChanged { size = it }, image.caption ?: "相册图片") {
        if (size.width > 0 && size.height > 0) {
            val key = remember(image.url, size) { PreviewKey(image.url, size.width, size.height) }
            SharedPreview(store, key)
        }
    }
}

@Composable
private fun SharedPreview(store: ReaderPreviews, key: PreviewKey, onBounds: (IntSize) -> Unit = {}) {
    val owner = remember(store, key) { Any() }
    var copies by remember(owner) { mutableStateOf<PreviewCopies?>(null) }
    DisposableEffect(owner) {
        val group = store.active.getOrPut(key) { PreviewCopies().also { it.primary = owner } }
        group.owners.add(owner)
        copies = group
        onDispose {
            group.owners.remove(owner)
            if (group.owners.isEmpty()) store.active.remove(key)
            else if (group.primary === owner && group.bitmap == null) group.primary = group.owners.first()
        }
    }
    val group = copies ?: return
    val scale = if (key.cropHeight == null) ContentScale.Fit else ContentScale.Crop
    if (owner !== group.primary && !group.independent) {
        group.bitmap?.let { bitmap ->
            group.size?.let { bounds -> androidx.compose.runtime.SideEffect { onBounds(bounds) } }
            Image(bitmap, null, Modifier.fillMaxSize(), contentScale = scale)
        }
        return
    }
    val context = LocalContext.current
    val header = remember(owner) { if (key.cropHeight == null) PreviewHeader() else null }
    val request = remember(context, owner) {
        val builder = ImageRequest.Builder(context).data(key.url).crossfade(false)
        if (header != null) {
            builder.size(key.width, minOf(8192, 8 * 1024 * 1024 / key.width))
                .scale(Scale.FIT).precision(Precision.INEXACT)
                .setParameter("postPreviewWidth", key.width).decoderFactory(header)
        } else {
            builder.size(key.width, checkNotNull(key.cropHeight)).scale(Scale.FILL)
        }
        builder.build()
    }
    AsyncImage(
        model = request, contentDescription = null, contentScale = scale,
        modifier = Modifier.fillMaxSize(),
        onSuccess = { state ->
            val d = state.result.drawable
            if (header != null && d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
                val bounds = header.displaySize((d as? BitmapDrawable)?.bitmap, d.intrinsicWidth, d.intrinsicHeight)
                store.dimensions.put(key.url, bounds)
                onBounds(bounds)
                group.size = bounds
            }
            if (d is BitmapDrawable && d !is android.graphics.drawable.Animatable) {
                group.bitmap = d.bitmap.asImageBitmap()
            } else group.independent = true
        },
        onError = { group.independent = true },
    )
}
