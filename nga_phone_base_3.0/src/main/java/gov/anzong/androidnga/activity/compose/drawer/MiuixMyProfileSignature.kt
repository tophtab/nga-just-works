package gov.anzong.androidnga.activity.compose.drawer

import android.content.Context
import android.graphics.Canvas
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import gov.anzong.androidnga.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.decode.ForumDecoder
import gov.anzong.androidnga.ui.miuix.MiuixSignatureHtml
import sp.phone.view.webview.WebViewClientEx
import sp.phone.view.webview.WebViewEx
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MiuixMyProfileSignature(signature: String, canNavigate: () -> Boolean) {
    val colors = MiuixTheme.colorScheme
    val fg = colors.onSurface.toArgb().profileHex()
    val bg = colors.surfaceContainer.toArgb().profileHex()
    val border = colorResource(R.color.miuix_divider_line).toArgb().profileHex()
    val html = remember(signature, fg, bg, border) {
        val displaySignature = signature.takeIf { it.isNotBlank() && it != "N/A" } ?: "无签名"
        val decoded = ForumDecoder.decode(displaySignature, HtmlData.create(displaySignature, Utils.getNGAHost()))
        MiuixSignatureHtml.wrap(decoded, fg, bg, true, border).replace("<HEAD>",
            "<HEAD><meta name='viewport' content='width=device-width,initial-scale=1'>" +
                "<style>html,body{margin:0;overflow-wrap:anywhere}img{max-width:100%;height:auto}</style>")
    }
    // Never lend a new action lease or height state to a previous HTML document.
    key(html) {
        val density = LocalDensity.current
        var contentHeight by remember { mutableIntStateOf(1) }
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(with(density) { contentHeight.toDp() }.coerceAtLeast(1.dp)),
            factory = { context -> MiuixMyProfileSignatureView(context) },
            update = { view ->
                // Lease updates must run even when show() skips an unchanged HTML document.
                view.canNavigate = canNavigate
                view.onHeight = { contentHeight = it }
                view.show(html)
            },
            onRelease = { it.release() },
        )
    }
}

private fun Int.profileHex() = (this and 0xFFFFFF).toString(16).padStart(6, '0')

/** Whole-document height, not a nested vertical scroller: the outer profile list owns scrolling. */
private class MiuixMyProfileSignatureView(context: Context) : WebViewEx(context) {
    var canNavigate: () -> Boolean = { false }
    var onHeight: ((Int) -> Unit)? = null
    private var html: String? = null
    private var released = false
    private val pendingHeight = SignatureHeightUpdate(::post) { onHeight?.invoke(it) }

    init {
        setLocalMode() // Reuse established local script, image and URL behavior; add no JS bridge.
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        webViewClient = object : WebViewClientEx() {
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                if (released || !canNavigate()) true else super.shouldOverrideUrlLoading(view, url)
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                shouldOverrideUrlLoading(view, request.url.toString())
            override fun onPageFinished(view: WebView, url: String) {
                if (!released) { super.onPageFinished(view, url); invalidate() }
            }
        }
    }

    override fun onDownloadStart(url: String, userAgent: String, contentDisposition: String, mimeType: String, contentLength: Long) {
        if (!released && canNavigate()) super.onDownloadStart(url, userAgent, contentDisposition, mimeType, contentLength)
    }

    fun show(value: String) {
        if (released || html == value) return
        html = value
        loadDataWithBaseURL(null, value, "text/html", "utf-8", null)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (released) return
        // contentHeight tracks late image layout too. Post state updates out of the draw phase.
        @Suppress("DEPRECATION")
        val height = kotlin.math.ceil(contentHeight.toDouble() * scale).toInt().coerceAtLeast(1)
        pendingHeight.offer(height)
    }

    fun release() {
        if (released) return
        released = true
        pendingHeight.cancel()
        removeCallbacks(pendingHeight)
        canNavigate = { false }
        onHeight = null
        stopLoading()
        webViewClient = WebViewClient()
        webChromeClient = null
        setDownloadListener(null)
        removeAllViews()
        destroy()
    }
}

/** One UI-thread callback per document. Late images can resize it several times before dispatch. */
internal class SignatureHeightUpdate(
    private val enqueue: (Runnable) -> Boolean,
    private val deliver: (Int) -> Unit,
) : Runnable {
    private var latest = 0
    private var delivered = 0
    private var queued = false
    private var cancelled = false

    fun offer(height: Int) {
        if (cancelled) return
        latest = height
        if (!queued && latest != delivered) queued = enqueue(this)
    }

    override fun run() {
        queued = false
        if (cancelled || delivered == latest) return
        delivered = latest
        deliver(latest)
    }

    fun cancel() { cancelled = true }
}
