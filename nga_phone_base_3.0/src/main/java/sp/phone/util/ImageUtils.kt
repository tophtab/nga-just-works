package sp.phone.util

import android.graphics.Bitmap
import android.graphics.Bitmap.CompressFormat
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.widget.ImageView
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.transform.CircleCropTransformation
import gov.anzong.androidnga.base.util.ContextUtils
import org.apache.commons.io.FilenameUtils
import sp.phone.common.PhoneConfiguration
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object ImageUtils {

    internal val LOG_TAG: String = ImageUtils::class.java.simpleName
    internal const val max_avatar_height: Int = 255

    @JvmField
    var zf: ZipFile? = null

    private var sDefaultAvatar: Drawable? = null

    // Convert to pixels
    @JvmStatic
    fun DtoP(dValue: Int): Int {
        val metrics = ContextUtils.getResources().displayMetrics
        val ret = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dValue.toFloat(), metrics)
        return ret.toInt()
    }

    @JvmStatic
    fun zoomImageByWidth(bitmap: Bitmap?, bookWidth: Int, isDIP: Boolean): Bitmap? {
        if (bitmap == null) return null
        val width = bitmap.width
        val height = bitmap.height
        val newWidth = if (isDIP) DtoP(bookWidth) else bookWidth
        val newHeight = ((height * newWidth) / width).toFloat()

        if (newWidth < 2 || newHeight < 1.01f) return null

        val scaleWidth = 1f * newWidth / width
        val scaleHeight = newHeight / height

        val matrix = Matrix()
        matrix.postScale(scaleWidth, scaleHeight)
        return Bitmap.createBitmap(bitmap, 0, 0, width, height, matrix, true)
    }

    @JvmStatic
    fun zoomImageByHeight(bitmap: Bitmap?, bookHeight: Int): Bitmap? {
        if (bitmap == null) return null
        val width = bitmap.width
        val height = bitmap.height

        val newHeight = bookHeight
        val newWidth = ((width * newHeight) / height).toFloat()

        if (newWidth < 2 || newHeight < 1.01f) return null

        val scaleWidth = 1f * newWidth / width
        val scaleHeight = 1f * newHeight / height

        val matrix = Matrix()
        matrix.postScale(scaleWidth, scaleHeight)
        return Bitmap.createBitmap(bitmap, 0, 0, width, height, matrix, true)
    }

    @JvmStatic
    fun zoomImageByWidth(drawable: Drawable?, bookWidth: Int, isDIP: Boolean): Bitmap? {
        if (drawable == null) return null
        val origBmp = drawableToBitmap(drawable)
        val newbmp = zoomImageByWidth(origBmp, bookWidth, isDIP)
        if (origBmp !== newbmp) {
            origBmp.recycle()
        }
        return newbmp
    }

    @Suppress("DEPRECATION")
    @JvmStatic
    fun drawableToBitmap(drawable: Drawable): Bitmap {
        val width = drawable.intrinsicWidth
        val height = drawable.intrinsicHeight
        val config = if (drawable.opacity != PixelFormat.OPAQUE) {
            Bitmap.Config.ARGB_8888
        } else {
            Bitmap.Config.RGB_565
        }
        val bitmap = Bitmap.createBitmap(width, height, config)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
        return bitmap
    }

    @JvmStatic
    fun newImage(oldImage: String?, userId: String?): String? {
        val extension = FilenameUtils.getExtension(oldImage)
        val path = FilenameUtils.getPath(oldImage)
        return if (extension != null) {
            if (path.isNullOrEmpty()) {
                null
            } else if (extension.length == 3) {
                "${HttpUtil.PATH_AVATAR}/$userId.$extension"
            } else if (extension.length >= 4 && "?" == extension.substring(3, 4)) {
                "${HttpUtil.PATH_AVATAR}/$userId.${extension.substring(0, 3)}"
            } else {
                "${HttpUtil.PATH_AVATAR}/$userId.jpg"
            }
        } else {
            "${HttpUtil.PATH_AVATAR}/$userId.jpg"
        }
    }

    @JvmStatic
    fun getCacheStream(userId: String?, extension: String?): InputStream? {
        var inputStream: InputStream? = null
        try {
            val zip = zf
            if (zip != null) {
                val entry = zip.getEntry("avatarImage/$userId.$extension")
                if (entry != null) {
                    inputStream = zip.getInputStream(entry)
                }
            }
        } catch (e: IOException) {
            e.printStackTrace()
        }
        return inputStream
    }

    @JvmStatic
    fun getImageType(uri: String?): String? {
        var extension = FilenameUtils.getExtension(uri) ?: return null
        if (extension.length > 3 && extension.indexOf("?") == 3) {
            extension = extension.substring(0, 3)
        }
        return if (extension.length == 3) extension else null
    }

    @JvmStatic
    fun getImageName(uri: String?): String? {
        if (StringUtils.isEmpty(uri)) return null
        var ret = FilenameUtils.getName(uri)
        if (StringUtils.isEmpty(ret)) return null
        val pos = ret.indexOf("?")
        if (pos != -1) {
            ret = ret.substring(0, pos)
        }
        return ret
    }

    private fun computeSampleSize(
        options: BitmapFactory.Options,
        minSideLength: Int,
        maxNumOfPixels: Int,
    ): Int {
        val initialSize = computeInitialSampleSize(options, minSideLength, maxNumOfPixels)
        return if (initialSize <= 8) {
            var roundedSize = 1
            while (roundedSize < initialSize) {
                roundedSize = roundedSize shl 1
            }
            roundedSize
        } else {
            (initialSize + 7) / 8 * 8
        }
    }

    private fun computeInitialSampleSize(
        options: BitmapFactory.Options,
        minSideLength: Int,
        maxNumOfPixels: Int,
    ): Int {
        val w = options.outWidth.toDouble()
        val h = options.outHeight.toDouble()

        val lowerBound = if (maxNumOfPixels == -1) {
            1
        } else {
            ceil(sqrt(w * h / maxNumOfPixels)).toInt()
        }
        val upperBound = if (minSideLength == -1) {
            128
        } else {
            min(floor(w / minSideLength), floor(h / minSideLength)).toInt()
        }

        if (upperBound < lowerBound) {
            // return the larger one when there is no overlapping zone.
            return lowerBound
        }

        return if (maxNumOfPixels == -1 && minSideLength == -1) {
            1
        } else if (minSideLength == -1) {
            lowerBound
        } else {
            upperBound
        }
    }

    @Suppress("DEPRECATION")
    @JvmStatic
    @JvmOverloads
    fun loadAvatarFromSdcard(avatarPath: String?, maxHeight: Int = max_avatar_height): Bitmap? {
        val opts = BitmapFactory.Options()
        opts.inJustDecodeBounds = true
        BitmapFactory.decodeFile(avatarPath, opts)
        val avatarWidth = PhoneConfiguration.getInstance().avatarSize

        val minSideLength = min(avatarWidth, maxHeight)
        opts.inSampleSize = computeSampleSize(opts, minSideLength, avatarWidth * maxHeight)
        opts.inJustDecodeBounds = false
        opts.inInputShareable = true
        opts.inPurgeable = true
        var bitmap = BitmapFactory.decodeFile(avatarPath, opts)
        if (bitmap != null && bitmap.width != avatarWidth) {
            val tmp = bitmap
            bitmap = zoomImageByWidth(tmp, avatarWidth, false)
            tmp.recycle()
        }
        return bitmap
    }

    @Suppress("ResourceType")
    @JvmStatic
    fun loadDefaultAvatar(): Bitmap? {
        val res = ContextUtils.getResources()
        val is1 = res.openRawResource(com.justwen.androidnga.module.message.R.drawable.default_avatar)
        val is2 = res.openRawResource(com.justwen.androidnga.module.message.R.drawable.default_avatar)
        return loadAvatarFromStream(is1, is2)
    }

    @Suppress("DEPRECATION")
    @JvmStatic
    @JvmOverloads
    fun loadAvatarFromStream(
        inputStream: InputStream?,
        inputStream2: InputStream?,
        maxHeight: Int = max_avatar_height,
    ): Bitmap? {
        if (inputStream == null || inputStream === inputStream2) return null
        val opts = BitmapFactory.Options()
        opts.inJustDecodeBounds = true
        val avatarWidth = PhoneConfiguration.getInstance().avatarSize

        val minSideLength = min(avatarWidth, maxHeight)
        opts.inSampleSize = computeSampleSize(opts, minSideLength, avatarWidth * maxHeight)
        opts.inJustDecodeBounds = false
        opts.inInputShareable = true
        opts.inPurgeable = true
        var bitmap = BitmapFactory.decodeStream(inputStream2, null, opts)
        if (bitmap != null && bitmap.width != avatarWidth) {
            val tmp = bitmap
            bitmap = zoomImageByWidth(tmp, avatarWidth, false)
            tmp.recycle()
        }
        return bitmap
    }

    @Suppress("DEPRECATION")
    @JvmStatic
    fun fitImageToUpload(inputStream: InputStream?, inputStream2: InputStream?): ByteArray? {
        if (inputStream == null || inputStream === inputStream2) return null
        val opts = BitmapFactory.Options()
        opts.inJustDecodeBounds = true
        BitmapFactory.decodeStream(inputStream, null, opts)
        val minSideLength = 512
        opts.inSampleSize = computeSampleSize(opts, minSideLength, 1024 * 1024)
        opts.inJustDecodeBounds = false
        opts.inInputShareable = true
        opts.inPurgeable = true
        val bitmap = BitmapFactory.decodeStream(inputStream2, null, opts) ?: return null
        val stream = ByteArrayOutputStream()
        bitmap.compress(CompressFormat.PNG, 100, stream)
        return stream.toByteArray()
    }

    @Suppress("DEPRECATION")
    @JvmStatic
    fun fitNGAImageToUpload(inputStream: InputStream?, opts: BitmapFactory.Options): ByteArray? {
        if (inputStream == null) return null

        var width = opts.outWidth
        var height = opts.outHeight

        if (height > 255) {
            if (width <= 180) {
                width = 255 * width / height
                height = 255
            } else {
                if ((height / width).toFloat() > (255 / 180).toFloat()) {
                    width = 255 * width / height
                    height = 255
                } else if ((height / width).toFloat() < (255 / 180).toFloat()) {
                    height = 180 * height / width
                    width = 180
                } else {
                    height = 255
                    width = 180
                }
            }
        } else {
            if (width > 180) {
                height = 180 * height / width
                width = 180
            }
        }

        val widthchuli = if (opts.outWidth % width == 0) {
            opts.outWidth / width
        } else {
            opts.outWidth / width + 1
        }
        val heightchuli = if (opts.outHeight % height == 0) {
            opts.outHeight / height
        } else {
            opts.outHeight / height + 1
        }
        opts.inSampleSize = max(widthchuli, heightchuli)
        opts.inJustDecodeBounds = false
        opts.inPurgeable = true
        var bitmap = BitmapFactory.decodeStream(inputStream, null, opts) ?: return null
        if (opts.outHeight > 255 || opts.outWidth > 180) {
            bitmap = Bitmap.createScaledBitmap(bitmap, width, height, true)
        }
        val stream = ByteArrayOutputStream()
        bitmap.compress(CompressFormat.PNG, 100, stream)
        return stream.toByteArray()
    }

    @JvmStatic
    fun recycleImageView(avatarIV: ImageView?) {
        val drawable = avatarIV?.drawable
        if (drawable is BitmapDrawable) {
            drawable.bitmap?.recycle()
        }
    }

    @JvmStatic
    fun toRoundCorner(bitmap: Bitmap, ratio: Float): Bitmap {
        val size = min(bitmap.width, bitmap.height)
        val cropped = Bitmap.createBitmap(
            bitmap,
            (bitmap.width - size) / 2,
            (bitmap.height - size) / 2,
            size,
            size,
        )
        val output = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)

        val canvas = Canvas(output)
        val paint = Paint().apply { isAntiAlias = true }
        val rect = Rect(0, 0, cropped.width, cropped.height)
        val rectF = RectF(rect)

        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawRoundRect(
            rectF,
            cropped.width.toFloat() / ratio,
            cropped.height.toFloat() / ratio,
            paint,
        )
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(cropped, rect, rect, paint)
        return output
    }

    private fun getDefaultAvatarDrawable(): Drawable {
        sDefaultAvatar?.let { return it }
        val context = ContextUtils.getContext()
        val defaultAvatar = BitmapFactory.decodeResource(
            context.resources,
            com.justwen.androidnga.module.message.R.drawable.default_avatar,
        )
        return BitmapDrawable(context.resources, toRoundCorner(defaultAvatar, 2f)).also {
            sDefaultAvatar = it
        }
    }

    @JvmStatic
    @JvmOverloads
    fun loadRoundCornerAvatar(
        imageView: ImageView,
        url: String?,
        onlyRetrieveFromCache: Boolean = false,
    ) {
        val defaultAvatar = getDefaultAvatarDrawable()
        val requestContext = imageView.context
        // Keep requests with this avatar's screen even while the global current Activity changes.
        val requestBuilder = ImageRequest.Builder(requestContext)
            .data(url)
            .placeholder(defaultAvatar)
            .error(defaultAvatar)
            .fallback(defaultAvatar)
            .transformations(CircleCropTransformation())
            .diskCachePolicy(CachePolicy.ENABLED)
            .target(imageView)
        if (onlyRetrieveFromCache) {
            requestBuilder.networkCachePolicy(CachePolicy.DISABLED)
        }
        Coil.imageLoader(requestContext).enqueue(requestBuilder.build())
    }

    @Deprecated("Use loadAvatar instead")
    @JvmStatic
    fun loadDefaultAvatar(imageView: ImageView, url: String?) {
        loadAvatar(imageView, url)
    }

    @JvmStatic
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
