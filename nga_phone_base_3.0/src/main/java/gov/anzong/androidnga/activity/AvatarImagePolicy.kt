package gov.anzong.androidnga.activity

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/** Pure image-input/URL limits, shared by Android adapters and offline tests. */
object AvatarImagePolicy {
    const val MAX_BYTES: Int = 12 * 1024 * 1024
    const val MAX_PIXELS: Long = 24_000_000L
    const val MAX_DIMENSION: Int = 8192

    @JvmStatic
    fun isAllowed(scheme: String?, mimeType: String?, byteCount: Long, width: Int, height: Int): Boolean {
        if ("content" != scheme || !isRasterMime(mimeType) || byteCount <= 0 || byteCount > MAX_BYTES
            || width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION
        ) {
            return false
        }
        return width.toLong() * height <= MAX_PIXELS
    }

    @JvmStatic
    fun isRasterMime(mimeType: String?): Boolean {
        if (mimeType == null) return false
        var type = mimeType.trim().lowercase(Locale.ROOT)
        val parameter = type.indexOf(';')
        if (parameter >= 0) type = type.substring(0, parameter).trim()
        return type == "image/jpeg" || type == "image/png" || type == "image/webp"
            || type == "image/gif" || type == "image/heic" || type == "image/heif"
            || type == "image/avif"
    }

    @JvmStatic
    @Throws(IOException::class)
    fun readBounded(input: InputStream?, limit: Long, check: Check?): ByteArray {
        if (input == null) throw IOException("Image is unavailable")
        return input.use { stream ->
            if (check == null || limit <= 0 || limit > MAX_BYTES) {
                throw IOException("Invalid size limit")
            }
            val output = ByteArrayOutputStream(minOf(limit, 8192L).toInt())
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                if (!check.allowed()) throw IOException("Image processing cancelled")
                val read = stream.read(buffer)
                if (read < 0) break
                if (read == 0) {
                    val one = stream.read()
                    if (one < 0) break
                    if (++total > limit) throw IOException("Image exceeds the size limit")
                    output.write(one)
                    continue
                }
                total += read
                if (total > limit) throw IOException("Image exceeds the size limit")
                output.write(buffer, 0, read)
            }
            if (total == 0L || !check.allowed()) throw IOException("Image is empty or cancelled")
            output.toByteArray()
        }
    }

    @JvmStatic
    fun sampleSize(width: Int, height: Int): Int {
        if (width <= 0 || height <= 0) return 1
        var sample = 1
        while ((width / sample > 512 || height / sample > 512) && sample <= Int.MAX_VALUE / 2) {
            sample *= 2
        }
        return sample
    }

    @JvmStatic
    fun uploadDimensions(width: Int, height: Int): IntArray {
        if (width <= 0 || height <= 0) return intArrayOf(0, 0)
        val scale = minOf(1.0, minOf(180.0 / width, 255.0 / height))
        return intArrayOf(
            maxOf(1, Math.round(width * scale).toInt()),
            maxOf(1, Math.round(height * scale).toInt()),
        )
    }

    @JvmStatic
    fun isSafeUploadedUrl(value: String?): Boolean {
        if (value.isNullOrEmpty() || value.length > 4096) return false
        return try {
            val uri = URI(value)
            val scheme = uri.scheme
            val host = uri.host
            val rawAuthority = uri.rawAuthority
            scheme != null && (scheme.equals("https", ignoreCase = true) || scheme.equals("http", ignoreCase = true))
                && !host.isNullOrEmpty() && uri.userInfo == null
                && rawAuthority != null && !rawAuthority.contains("\\n")
                && rawAuthority.indexOf('@') < 0
        } catch (_: URISyntaxException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    fun interface Check {
        fun allowed(): Boolean
    }
}
