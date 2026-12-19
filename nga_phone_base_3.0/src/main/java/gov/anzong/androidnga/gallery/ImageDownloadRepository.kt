package gov.anzong.androidnga.gallery

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import com.bumptech.glide.Glide
import gov.anzong.androidnga.base.util.ContextUtils
import org.apache.commons.io.FileUtils
import java.io.File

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
) : ImageDownloadDataSource {

    override suspend fun saveImage(url: String, index: Int): SavedImageResult {
        val context = contextProvider()
        val cachedFile = Glide.with(context)
            .downloadOnly()
            .load(url)
            .submit()
            .get()
        val suffix = extractImageExtension(url)
        val fileName = "${System.currentTimeMillis()}_$index$suffix"
        val target = File(outputDirProvider(), fileName)
        FileUtils.copyFile(cachedFile, target)
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null, null)
        return SavedImageResult(url = url, file = target)
    }
}
