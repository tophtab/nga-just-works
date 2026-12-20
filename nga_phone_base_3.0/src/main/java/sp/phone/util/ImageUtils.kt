package sp.phone.util

import android.graphics.Bitmap
import android.graphics.Bitmap.CompressFormat
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.widget.ImageView
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import gov.anzong.androidnga.base.util.ContextUtils
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sqrt

object ImageUtils {

    private var sDefaultAvatar: Drawable? = null

    private fun computeSampleSize(
        options: BitmapFactory.Options,
        minSideLength: Int,
        maxNumOfPixels: Int,
    ): Int {
        val w = options.outWidth.toDouble()
        val h = options.outHeight.toDouble()
        val lowerBound = if (maxNumOfPixels == -1) 1 else ceil(sqrt(w * h / maxNumOfPixels)).toInt()
        val upperBound = if (minSideLength == -1) 128 else min(floor(w / minSideLength), floor(h / minSideLength)).toInt()
        val initial = when {
            upperBound < lowerBound -> lowerBound
            maxNumOfPixels == -1 && minSideLength == -1 -> 1
            minSideLength == -1 -> lowerBound
            else -> upperBound
        }
        return if (initial <= 8) {
            var rounded = 1
            while (rounded < initial) rounded = rounded shl 1
            rounded
        } else {
            (initial + 7) / 8 * 8
        }
    }

    @Suppress("DEPRECATION")
    fun fitImageToUpload(inputStream: InputStream?, inputStream2: InputStream?): ByteArray? {
        if (inputStream == null || inputStream === inputStream2) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(inputStream, null, opts)
        opts.inSampleSize = computeSampleSize(opts, 512, 1024 * 1024)
        opts.inJustDecodeBounds = false
        opts.inInputShareable = true
        opts.inPurgeable = true
        val bitmap = BitmapFactory.decodeStream(inputStream2, null, opts) ?: return null
        return ByteArrayOutputStream().also { bitmap.compress(CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun toRoundCorner(bitmap: Bitmap, ratio: Float): Bitmap {
        val size = min(bitmap.width, bitmap.height)
        val cropped = Bitmap.createBitmap(
            bitmap,
            (bitmap.width - size) / 2,
            (bitmap.height - size) / 2,
            size,
            size,
        )
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint().apply { isAntiAlias = true }
        val rect = Rect(0, 0, size, size)
        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawRoundRect(RectF(rect), size / ratio, size / ratio, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(cropped, rect, rect, paint)
        return output
    }

    private fun getDefaultAvatarDrawable(): Drawable {
        sDefaultAvatar?.let { return it }
        val res = ContextUtils.getContext().resources
        val defaultAvatar = BitmapFactory.decodeResource(
            res,
            com.justwen.androidnga.module.message.R.drawable.default_avatar,
        )
        return BitmapDrawable(res, toRoundCorner(defaultAvatar, 2f)).also { sDefaultAvatar = it }
    }

    fun loadAvatar(imageView: ImageView, url: String?) {
        val defaultAvatar = getDefaultAvatarDrawable()
        val requestContext = imageView.context
        val request = ImageRequest.Builder(requestContext)
            .data(url)
            .placeholder(defaultAvatar)
            .error(defaultAvatar)
            .fallback(defaultAvatar)
            .diskCachePolicy(CachePolicy.ENABLED)
            .target(imageView)
            .build()
        Coil.imageLoader(requestContext).enqueue(request)
    }
}
