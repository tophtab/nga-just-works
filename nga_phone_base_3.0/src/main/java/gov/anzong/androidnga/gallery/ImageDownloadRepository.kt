package gov.anzong.androidnga.gallery

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import coil.Coil
import coil.annotation.ExperimentalCoilApi
import gov.anzong.androidnga.base.util.ContextUtils
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.io.FileUtils
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

data class SavedImageResult(
    val url: String,
    val file: File,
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
    return if (ext.length in 1..5 && ext.all { it.isLetterOrDigit() }) {
        ".$ext"
    } else {
        ".jpg"
    }
}

class ImageDownloadRepository(
    private val contextProvider: () -> Context = { ContextUtils.getContext() },
    private val outputDirProvider: () -> File = {
        File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "nga_open_source",
        )
    },
    private val httpClient: OkHttpClient = defaultHttpClient,
) : ImageDownloadDataSource {

    override suspend fun saveImage(url: String, index: Int): SavedImageResult {
        val context = contextProvider()
        val suffix = extractImageExtension(url)
        val fileName = "${System.currentTimeMillis()}_$index$suffix"
        val target = File(outputDirProvider(), fileName)

        if (!copyFromCoilDiskCache(context, url, target) && !copyLocalFileUri(url, target)) {
            downloadViaOkHttp(url, target)
        }

        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null, null)
        return SavedImageResult(url = url, file = target)
    }

    @OptIn(ExperimentalCoilApi::class)
    private fun copyFromCoilDiskCache(context: Context, url: String, target: File): Boolean {
        val snapshot = Coil.imageLoader(context).diskCache?.openSnapshot(url) ?: return false
        return snapshot.use { snap ->
            val cachedFile = snap.data.toFile()
            if (!cachedFile.isFile) {
                false
            } else {
                FileUtils.copyFile(cachedFile, target)
                true
            }
        }
    }

    private fun copyLocalFileUri(url: String, target: File): Boolean {
        if (!url.startsWith("file://")) return false
        val source = runCatching { File(URI(url)) }.getOrNull() ?: return false
        if (!source.isFile) return false
        FileUtils.copyFile(source, target)
        return true
    }

    private fun downloadViaOkHttp(url: String, target: File) {
        val request = Request.Builder().url(url).get().build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Failed to download image: HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("Empty image response body")
            try {
                body.byteStream().use { input ->
                    FileUtils.copyInputStreamToFile(input, target)
                }
            } catch (t: Throwable) {
                target.delete()
                throw t
            }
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
