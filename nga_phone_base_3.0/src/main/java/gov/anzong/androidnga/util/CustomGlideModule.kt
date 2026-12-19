package gov.anzong.androidnga.util

import android.app.ActivityManager
import android.content.Context
import com.bumptech.glide.Glide
import com.bumptech.glide.GlideBuilder
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.cache.InternalCacheDiskCacheFactory
import com.bumptech.glide.load.engine.cache.LruResourceCache
import com.bumptech.glide.request.RequestOptions

/**
 * Configures Glide without compile-time annotation processing (GlideApp / glide:compiler).
 *
 * @author Justwen
 */
object CustomGlideModule {

    @JvmStatic
    fun init(context: Context) {
        val appContext = context.applicationContext
        val builder = GlideBuilder()
        applyOptions(appContext, builder)
        Glide.init(appContext, builder)
    }

    @JvmStatic
    fun applyOptions(context: Context, builder: GlideBuilder) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am != null) {
            val memoryCacheSize = 1024 * 1024 * am.memoryClass / 3
            builder.setMemoryCache(LruResourceCache(memoryCacheSize.toLong()))
        }
        val requestOptions = RequestOptions().format(DecodeFormat.PREFER_ARGB_8888)
        builder.setDefaultRequestOptions(requestOptions)
        builder.setDiskCache(InternalCacheDiskCacheFactory(context))
    }
}
