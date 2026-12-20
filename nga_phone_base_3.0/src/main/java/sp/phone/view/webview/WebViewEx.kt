package sp.phone.view.webview

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.util.AttributeSet
import android.webkit.DownloadListener
import android.webkit.WebView

open class WebViewEx @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : WebView(context, attrs), DownloadListener {

    private var webViewClientEx: WebViewClientEx? = null

    init {
        initialize()
    }

    private fun initialize() {
        setDownloadListener(this)
        try {
            isFocusable = false
            isVerticalScrollBarEnabled = false
        } catch (_: Exception) {
            // 某些机型的WebView不支持以上方法的调用
        }
    }

    private fun downloadByBrowser(url: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            data = Uri.parse(url)
        }
        context.startActivity(intent)
    }

    @SuppressLint("SetJavaScriptEnabled")
    open fun setLocalMode() {
        val client = WebViewClientEx()
        webViewClientEx = client
        webViewClient = client
        settings.javaScriptEnabled = true

        isFocusableInTouchMode = false
        isFocusable = false
        isLongClickable = false
        setBackgroundColor(Color.TRANSPARENT)
    }

    open fun getWebViewClientEx(): WebViewClientEx? = webViewClientEx

    open fun setTextSize(size: Int) {
        settings.defaultFontSize = size
    }

    override fun onDownloadStart(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String,
        contentLength: Long,
    ) {
        downloadByBrowser(url)
    }
}
