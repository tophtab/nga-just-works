package gov.anzong.androidnga.common.util

import android.content.Context
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.common.R

/**
 * Created by Justwen on 2018/7/2.
 */
object ForumUtils {

    @Suppress("DEPRECATION")
    @JvmStatic
    fun getAvailableDomain(): String {
        val context = ContextUtils.getContext()
        val sp = context.getSharedPreferences(PreferenceKey.PERFERENCE, Context.MODE_PRIVATE)
        val index = (sp.getString(PreferenceKey.KEY_NGA_DOMAIN, "1") ?: "1").toInt()
        return context.resources.getStringArray(R.array.nga_domain)[index]
    }

    @Suppress("DEPRECATION")
    @JvmStatic
    fun getAvailableDomainNoHttp(): String {
        val context = ContextUtils.getContext()
        val sp = context.getSharedPreferences(PreferenceKey.PERFERENCE, Context.MODE_PRIVATE)
        val index = (sp.getString(PreferenceKey.KEY_NGA_DOMAIN, "1") ?: "1").toInt()
        return context.resources.getStringArray(R.array.nga_domain_no_http)[index]
    }

    /**
     * @param statusCode
     * @return 返回子板块是否被订阅
     */
    @JvmStatic
    fun isBoardSubscribed(statusCode: Int): Boolean {
        // 3,810 返回false
        return statusCode == 7
            || statusCode == 558
            || statusCode == 542
            || statusCode == 2606
            || statusCode == 2590
            || statusCode == 4654
    }
}
