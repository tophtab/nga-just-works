package gov.anzong.androidnga.gallery

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import coil.Coil
import coil.annotation.ExperimentalCoilApi
import gov.anzong.androidnga.base.util.ContextUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.URI
import java.util.concurrent.TimeUnit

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
    private val httpClient: OkHttpClient = defaultHttpClient,
) : ImageDownloadDataSource {

    override suspend fun saveImage(url: String, index: Int): SavedImageResult {
        val context = contextProvider()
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
                if (!copyFromCoilDiskCache(context, url, out) && !copyLocalFileUri(url, out)) {
                    downloadViaOkHttp(url, out)
                }
            } ?: throw IOException("Failed to open output stream")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
        return SavedImageResult(
            url = url,
            displayPath = "$relativePath/$fileName",
            shareUri = uri.toString(),
            mimeType = mimeType,
        )
    }

    @OptIn(ExperimentalCoilApi::class)
    private fun copyFromCoilDiskCache(context: Context, url: String, out: OutputStream): Boolean {
        val snapshot = Coil.imageLoader(context).diskCache?.openSnapshot(url) ?: return false
        return snapshot.use { snap ->
            val cachedFile = snap.data.toFile()
            if (!cachedFile.isFile) {
                false
            } else {
                cachedFile.inputStream().use { input -> input.copyTo(out) }
                true
            }
        }
    }

    private fun copyLocalFileUri(url: String, out: OutputStream): Boolean {
        if (!url.startsWith("file://")) return false
        val source = runCatching { File(URI(url)) }.getOrNull() ?: return false
        if (!source.isFile) return false
        source.inputStream().use { input -> input.copyTo(out) }
        return true
    }

    private suspend fun downloadViaOkHttp(url: String, out: OutputStream) {
        val request = Request.Builder().url(url).get().build()
        val call = httpClient.newCall(request)
        try {
            runInterruptible {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Failed to download image: HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IOException("Empty image response body")
                    body.byteStream().use { input -> input.copyTo(out) }
                }
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        }
    }

    companion object {
        private val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .followRedirects(true)
                .followSslRedirects(true)
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
        }
    }
}
