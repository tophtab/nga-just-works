package gov.anzong.androidnga.util;

import android.app.ActivityManager;
import android.content.Context;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.bumptech.glide.GlideBuilder;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.cache.InternalCacheDiskCacheFactory;
import com.bumptech.glide.load.engine.cache.LruResourceCache;
import com.bumptech.glide.request.RequestOptions;

/**
 * Configures Glide without compile-time annotation processing (GlideApp / glide:compiler).
 *
 * @author Justwen
 */
public final class CustomGlideModule {

    private CustomGlideModule() {
    }

    public static void init(@NonNull Context context) {
        Context appContext = context.getApplicationContext();
        GlideBuilder builder = new GlideBuilder();
        applyOptions(appContext, builder);
        Glide.init(appContext, builder);
    }

    public static void applyOptions(@NonNull Context context, @NonNull GlideBuilder builder) {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            int memoryCacheSize = 1024 * 1024 * am.getMemoryClass() / 3;
            builder.setMemoryCache(new LruResourceCache(memoryCacheSize));
        }
        RequestOptions requestOptions = new RequestOptions();
        requestOptions = requestOptions.format(DecodeFormat.PREFER_ARGB_8888);
        builder.setDefaultRequestOptions(requestOptions);
        builder.setDiskCache(new InternalCacheDiskCacheFactory(context));
    }

}
