package gov.anzong.androidnga.activity

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.CancellationSignal
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.function.BooleanSupplier

/** Snapshot a granted content URI once; the confirmed upload never reopens a mutable provider. */
object AvatarImageInput {
    @JvmStatic
    @Throws(IOException::class)
    fun prepare(context: Context?, uri: Uri?, allowed: BooleanSupplier): Prepared =
        prepare(context, uri, allowed, Reader())

    @JvmStatic
    @Throws(IOException::class)
    fun prepare(context: Context?, uri: Uri?, allowed: BooleanSupplier, reader: Reader): Prepared {
        val authority = uri?.authority
        if (context == null || uri == null || "content" != uri.scheme
            || authority.isNullOrEmpty() || authority.contains("@")
        ) {
            throw IOException("Unsupported image URI")
        }
        if (!allowed.asBoolean) throw IOException("Cancelled")
        val type = context.contentResolver.getType(uri)
        if (type != null && !AvatarImagePolicy.isRasterMime(type)) {
            throw IOException("Unsupported image type")
        }
        val bytes = reader.read(context, uri, allowed)
        var image: Bitmap? = null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (!AvatarImagePolicy.isAllowed(
                    uri.scheme,
                    bounds.outMimeType,
                    bytes.size.toLong(),
                    bounds.outWidth,
                    bounds.outHeight,
                )
            ) {
                throw IOException("Image is invalid or exceeds the limits")
            }
            if (!allowed.asBoolean) throw IOException("Cancelled")
            val options = BitmapFactory.Options().apply {
                inSampleSize = AvatarImagePolicy.sampleSize(bounds.outWidth, bounds.outHeight)
            }
            var decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                ?: throw IOException("Image cannot be decoded")
            image = decoded
            val orientation = orientation(bytes)
            if (!orientation.isIdentity) {
                val rotated = Bitmap.createBitmap(
                    decoded,
                    0,
                    0,
                    decoded.width,
                    decoded.height,
                    orientation,
                    true,
                )
                if (rotated !== decoded) decoded.recycle()
                decoded = rotated
                image = decoded
            }
            val size = AvatarImagePolicy.uploadDimensions(decoded.width, decoded.height)
            if (decoded.width != size[0] || decoded.height != size[1]) {
                val scaled = Bitmap.createScaledBitmap(decoded, size[0], size[1], true)
                if (scaled !== decoded) decoded.recycle()
                decoded = scaled
                image = decoded
            }
            val png = ByteArrayOutputStream()
            if (!decoded.compress(Bitmap.CompressFormat.PNG, 100, png) || png.size() <= 0
                || png.size() > AvatarImagePolicy.MAX_BYTES || !allowed.asBoolean
            ) {
                throw IOException("Cancelled or invalid image")
            }
            val result = Prepared(decoded, png.toByteArray())
            image = null
            return result
        } finally {
            bytes.fill(0)
            if (image != null && !image.isRecycled) image.recycle()
        }
    }

    /** Cancellation closes an active provider pipe and signals a pending descriptor open. */
    class Reader {
        private val signal = CancellationSignal()

        @Volatile
        private var input: InputStream? = null

        @Throws(IOException::class)
        fun read(context: Context, uri: Uri, allowed: BooleanSupplier): ByteArray {
            if (signal.isCanceled || !allowed.asBoolean) throw IOException("Cancelled")
            try {
                val descriptor = context.contentResolver.openAssetFileDescriptor(uri, "r", signal)
                    ?: throw IOException("Image is unavailable")
                return descriptor.use { afd ->
                    val stream = afd.createInputStream()
                    input = stream
                    AvatarImagePolicy.readBounded(stream, AvatarImagePolicy.MAX_BYTES.toLong()) {
                        !signal.isCanceled && allowed.asBoolean
                    }
                }
            } finally {
                input = null
            }
        }

        fun cancel() {
            try {
                signal.cancel()
            } catch (_: RuntimeException) {
            }
            val stream = input
            if (stream != null) {
                try {
                    stream.close()
                } catch (_: IOException) {
                } catch (_: RuntimeException) {
                }
            }
        }
    }

    private fun orientation(bytes: ByteArray): Matrix {
        val matrix = Matrix()
        // PNG/GIF/WEBP may not carry EXIF. A missing orientation is normal, not a decode failure.
        var orientation = ExifInterface.ORIENTATION_NORMAL
        try {
            ByteArrayInputStream(bytes).use { input ->
                orientation = ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        } catch (_: IOException) {
        }
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
        }
        return matrix
    }

    class Prepared internal constructor(
        @JvmField val preview: Bitmap,
        private var bytes: ByteArray?,
    ) {
        @Synchronized
        fun copyUploadBytes(): ByteArray {
            val current = bytes ?: throw IllegalStateException("Prepared avatar released")
            return current.clone()
        }

        @Synchronized
        fun release() {
            bytes?.let {
                it.fill(0)
                bytes = null
            }
            if (!preview.isRecycled) preview.recycle()
        }
    }
}
