package gov.anzong.androidnga.ui.reader

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.util.SparseArray
import android.view.ViewGroup
import android.view.autofill.AutofillValue
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.core.ast.LinkKind
import sp.phone.param.ArticleLinkParser
import java.net.URLDecoder

private val IMAGE_SUFFIXES = arrayOf(".gif", ".jpg", ".png", ".jpeg", ".bmp", ".webp")
private const val CLASSIC_HTML_BASE_URL = "file:///android_asset/html/"

@SuppressLint("SetJavaScriptEnabled")
internal class ClassicLocalWebView(context: Context) : WebView(context), DownloadListener {

    private var loadedHtml: String? = null
    private var emotionSizeCss: String = "60px"
    private var imageUrls: List<String> = emptyList()
    private var callbacks: ArticleReaderCallbacks = ArticleReaderCallbacks()

    init {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        isFocusable = false
        isFocusableInTouchMode = false
        isLongClickable = false
        setBackgroundColor(Color.TRANSPARENT)
        setDownloadListener(this)

        runCatching {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = true
            settings.disabledActionModeMenuItems =
                WebSettings.MENU_ITEM_SHARE or WebSettings.MENU_ITEM_PROCESS_TEXT
            settings.blockNetworkImage = true
            addJavascriptInterface(this, "action")
        }

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                handleUrl(request.url.toString())

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                handleUrl(url)

            override fun onPageFinished(view: WebView, url: String?) {
                view.settings.blockNetworkImage = false
                view.evaluateJavascript("if(typeof modifyEmotionSize==='function'){modifyEmotionSize();}", null)
                super.onPageFinished(view, url)
            }
        }
    }

    fun bind(
        html: String,
        images: List<String>,
        textZoom: Int,
        emotionSizePx: Int,
        readerCallbacks: ArticleReaderCallbacks,
    ) {
        imageUrls = images
        callbacks = readerCallbacks
        val nextEmotionCss = "${emotionSizePx.coerceAtLeast(1)}px"
        val emotionChanged = emotionSizeCss != nextEmotionCss
        emotionSizeCss = nextEmotionCss
        val targetZoom = textZoom.coerceAtLeast(1)
        if (settings.textZoom != targetZoom) {
            settings.textZoom = targetZoom
        }
        if (loadedHtml != html) {
            loadedHtml = html
            settings.blockNetworkImage = true
            loadDataWithBaseURL(CLASSIC_HTML_BASE_URL, html, "text/html", "utf-8", null)
        } else if (emotionChanged) {
            evaluateJavascript("if(typeof modifyEmotionSize==='function'){modifyEmotionSize();}", null)
        }
    }

    fun resetForReuse() {
        loadedHtml = null
        imageUrls = emptyList()
        stopLoading()
        loadUrl("about:blank")
    }

    @JavascriptInterface
    fun getEmotionSize(): String = emotionSizeCss

    override fun autofill(value: AutofillValue?) {
        runCatching { super.autofill(value) }
    }

    override fun autofill(values: SparseArray<AutofillValue>) {
        runCatching { super.autofill(values) }
    }

    override fun onDownloadStart(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        contentLength: Long,
    ) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
            context.startActivity(intent)
        }
    }

    private fun handleUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("javascript:", ignoreCase = true)) return true
        val url = when {
            listOf("http://", "https://", "market://", "nga://", "mailto:").any { trimmed.startsWith(it, ignoreCase = true) } -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> Utils.getNGAHost().trimEnd('/') + trimmed
            else -> "https://$trimmed"
        }
        val lower = url.lowercase()
        val uri = runCatching { Uri.parse(url) }.getOrNull()
        val isNga = ArticleLinkParser.isNgaHost(uri?.host)

        if (isNga && lower.contains("/read.php?")) {
            val pid = uri?.getQueryParameter("pid")
            if (!pid.isNullOrBlank()) {
                callbacks.onQuoteJump(pid, uri.getQueryParameter("tid"))
            } else {
                callbacks.onLinkClick(url, LinkKind.Topic)
            }
            return true
        }
        if (isNga && lower.contains("/thread.php?")) {
            callbacks.onLinkClick(url, LinkKind.Web)
            return true
        }
        if (IMAGE_SUFFIXES.any { lower.substringBefore('?').endsWith(it) }) {
            val gallery = imageUrls.ifEmpty { listOf(url) }
            callbacks.onImageClick(url, gallery)
            return true
        }
        if (isNga && lower.contains("/nuke.php?func=ucp")) {
            val uid = uri?.getQueryParameter("uid")
            val username = uri?.getQueryParameter("username")?.let {
                runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
            }
            if (!uid.isNullOrBlank() || !username.isNullOrBlank()) {
                callbacks.onAuthorClick(uid, username)
                return true
            }
        }
        callbacks.onLinkClick(url, LinkKind.Web)
        return true
    }
}

@Composable
fun ClassicArticleWebView(
    html: String,
    imageUrls: List<String>,
    textZoom: Int,
    emotionSizePx: Int,
    callbacks: ArticleReaderCallbacks,
    modifier: Modifier = Modifier,
) {
    val latestCallbacks by rememberUpdatedState(callbacks)
    AndroidView(
        factory = { context -> ClassicLocalWebView(context) },
        update = { webView ->
            webView.bind(
                html = html,
                images = imageUrls,
                textZoom = textZoom,
                emotionSizePx = emotionSizePx,
                readerCallbacks = latestCallbacks,
            )
        },
        onReset = { webView -> webView.resetForReuse() },
        onRelease = { webView ->
            webView.stopLoading()
            webView.destroy()
        },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .defaultMinSize(minHeight = 48.dp),
    )
}
