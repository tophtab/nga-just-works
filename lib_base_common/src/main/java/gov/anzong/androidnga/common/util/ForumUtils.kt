package gov.anzong.androidnga.common.util

import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.common.R

/**
 * Created by Justwen on 2018/7/2.
 */
object ForumUtils {

    fun getAvailableDomain(): String {
        val context = ContextUtils.getContext()
        val sp = ContextUtils.getDefaultSharedPreferences(context)
        val index = (sp.getString(PreferenceKey.KEY_NGA_DOMAIN, "1") ?: "1").toInt()
        return context.resources.getStringArray(R.array.nga_domain)[index]
    }

    fun getAvailableDomainNoHttp(): String {
        val context = ContextUtils.getContext()
        val sp = ContextUtils.getDefaultSharedPreferences(context)
        val index = (sp.getString(PreferenceKey.KEY_NGA_DOMAIN, "1") ?: "1").toInt()
        return context.resources.getStringArray(R.array.nga_domain_no_http)[index]
    }

    /**
     * @param statusCode
     * @return 返回子板块是否被订阅
     */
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
