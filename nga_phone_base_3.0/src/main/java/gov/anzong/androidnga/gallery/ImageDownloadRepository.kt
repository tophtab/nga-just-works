package gov.anzong.androidnga.gallery

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.bumptech.glide.Glide
import gov.anzong.androidnga.base.util.ContextUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runInterruptible
import java.io.IOException

data class SavedImageResult(
    val url: String,
    val displayPath: String,
    val shareUri: String,
    val mimeType: String,
)

interface ImageDownloadDataSource {
    suspend fun saveImage(url: String, index: Int): SavedImageResult
}

internal fun extractImageExtension(url: String): String {
    val cleanPath = url.substringBefore('?').substringBefore('#')
    val lastSegment = cleanPath.substringAfterLast('/')
    val dotIndex = lastSegment.lastIndexOf('.')
    if (dotIndex <= 0 || dotIndex >= lastSegment.length - 1) return ".jpg"
    val ext = lastSegment.substring(dotIndex + 1)
    return if (ext.length in 1..5 && ext.all { it.isLetterOrDigit() }) ".$ext" else ".jpg"
}

internal fun imageMimeType(extension: String): String = when (extension.lowercase()) {
    ".png" -> "image/png"
    ".webp" -> "image/webp"
    ".gif" -> "image/gif"
    ".bmp" -> "image/bmp"
    else -> "image/jpeg"
}

class ImageDownloadRepository(
    private val contextProvider: () -> Context = { ContextUtils.getContext() },
) : ImageDownloadDataSource {

    override suspend fun saveImage(url: String, index: Int): SavedImageResult {
        val context = contextProvider()
        val requestManager = Glide.with(context)
        val future = requestManager.downloadOnly().load(url).submit()
        try {
            val cachedFile = runInterruptible { future.get() }
            val suffix = extractImageExtension(url)
            val mimeType = imageMimeType(suffix)
            val fileName = "${System.currentTimeMillis()}_$index$suffix"
            val relativePath = "${Environment.DIRECTORY_PICTURES}/nga_open_source"
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Failed to create MediaStore entry")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    cachedFile.inputStream().use { input -> input.copyTo(out) }
                } ?: throw IOException("Failed to open output stream")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            return SavedImageResult(
                url = url,
                displayPath = "$relativePath/$fileName",
                shareUri = uri.toString(),
                mimeType = mimeType,
            )
        } catch (e: CancellationException) {
            future.cancel(true)
            throw e
        } finally {
            requestManager.clear(future)
        }
    }
}
