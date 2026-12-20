package sp.phone.view.webview

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import com.justwen.androidnga.base.router.AppRouter
import gov.anzong.androidnga.activity.ArticleListActivity
import gov.anzong.androidnga.activity.TopicListActivity
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.gallery.ImageZoomActivity
import sp.phone.util.StringUtils
import java.io.UnsupportedEncodingException
import java.net.URLDecoder

open class WebViewClientEx : WebViewClient {

    private var imgUrlList: MutableList<String>? = null

    constructor() : super()

    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context?) : super()

    open fun setImgUrls(list: List<String>?) {
        imgUrlList = list?.toMutableList()
    }

    private fun overrideProfileUrlLoading(context: Context, url: String): Boolean {
        for (profileStart in userProfileStarts) {
            if (url.contains(profileStart)) {
                var data = StringUtils.getStringBetween(
                    url,
                    0,
                    profileStart,
                    NGA_USER_PROFILE_END,
                ).result
                if (data != null) {
                    try {
                        data = URLDecoder.decode(data, "utf-8")
                    } catch (e: UnsupportedEncodingException) {
                        e.printStackTrace()
                    }
                }
                if (!data.isNullOrEmpty()) {
                    AppRouter
                        .build(ARouterConstants.ACTIVITY_PROFILE)
                        .withString("mode", "username")
                        .withString("username", data)
                        .navigation(context)
                }
                return true
            }
        }
        return false
    }

    @Suppress("DEPRECATION")
    override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
        val context = view.context
        val targetUrl = if (!url.startsWith("http") && !url.startsWith("market")) {
            "http://$url"
        } else {
            url
        }

        for (read in readPrefixes) {
            if (targetUrl.startsWith(read, startIndex = "http://".length) ||
                targetUrl.startsWith(read, startIndex = "https://".length)
            ) {
                val intent = Intent(context, ArticleListActivity::class.java).apply {
                    data = Uri.parse(targetUrl)
                    putExtra("fromreplyactivity", 1)
                }
                context.startActivity(intent)
                return true
            }
        }

        for (thread in threadPrefixes) {
            if (targetUrl.startsWith(thread, startIndex = "http://".length) ||
                targetUrl.startsWith(thread, startIndex = "https://".length)
            ) {
                val intent = Intent(context, TopicListActivity::class.java).apply {
                    data = Uri.parse(targetUrl)
                }
                context.startActivity(intent)
                return true
            }
        }

        for (suffix in SUFFIX_IMAGE) {
            if (targetUrl.endsWith(suffix)) {
                val list = imgUrlList ?: mutableListOf<String>().also { imgUrlList = it }
                if (list.isEmpty()) {
                    list.add(targetUrl)
                }
                val intent = Intent(context, ImageZoomActivity::class.java).apply {
                    putExtra(ImageZoomActivity.KEY_GALLERY_URLS, list.toTypedArray())
                    putExtra(ImageZoomActivity.KEY_GALLERY_CUR_URL, targetUrl)
                }
                context.startActivity(intent)
                return true
            }
        }

        if (!overrideProfileUrlLoading(context, targetUrl)) {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse(targetUrl)
            }
            try {
                context.startActivity(intent)
            } catch (e: ActivityNotFoundException) {
                e.printStackTrace()
            }
        }
        return true
    }

    override fun onPageFinished(view: WebView, url: String?) {
        view.settings.blockNetworkImage = false
        super.onPageFinished(view, url)
    }

    companion object {
        private const val NGA_USER_PROFILE_END = "&"

        private val SUFFIX_IMAGE = arrayOf(
            ".gif", ".jpg", ".png", ".jpeg", ".bmp", ".webp",
        )

        private const val NGA_READ = "/read.php?"
        private const val NGA_THREAD = "/thread.php?"
        private const val NGA_USER_PROFILE = "/nuke.php?func=ucp&username="

        private val ngaDomains: Array<String> by lazy {
            ContextUtils.getContext().resources
                .getStringArray(gov.anzong.androidnga.common.R.array.nga_domain_no_http)
        }

        private val readPrefixes: Array<String> by lazy {
            Array(ngaDomains.size) { i -> ngaDomains[i] + NGA_READ }
        }

        private val threadPrefixes: Array<String> by lazy {
            Array(ngaDomains.size) { i -> ngaDomains[i] + NGA_THREAD }
        }

        private val userProfileStarts: Array<String> by lazy {
            Array(ngaDomains.size) { i -> ngaDomains[i] + NGA_USER_PROFILE }
        }
    }
}
