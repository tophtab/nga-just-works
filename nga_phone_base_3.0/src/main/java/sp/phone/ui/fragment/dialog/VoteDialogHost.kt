package sp.phone.ui.fragment.dialog

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import com.justwen.androidnga.ui.compose.classic.classicColorsFor
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.common.util.NLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.commons.io.IOUtils
import sp.phone.common.PhoneConfiguration
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.param.HttpPostClient
import sp.phone.theme.ThemeManager
import sp.phone.util.ActivityUtils
import java.util.concurrent.atomic.AtomicBoolean

object VoteDialogHost {

    private const val MIUIX_STYLE_MARKER = "<style id=\"miuix-vote-theme\">"
    private val HEAD_END = Regex("</head\\s*>", RegexOption.IGNORE_CASE)
    private val RGB_HEX = Regex("[0-9a-fA-F]{6}")
    private val VOTE_IDS_REGEX = Regex("^\\d+(,\\d+)*$")

    internal enum class VoteAction(val wireValue: String) {
        VOTE("vote"),
        SETTLE("settle"),
    }

    private val submitScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Suppress("DEPRECATION")
    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    fun show(context: Context, row: ThreadRowInfo) {
        val miuix = LegacyMiuixDialog.isMiuix(context)
        val theme = ThemeManager.getInstance()
        val isDark = theme.isNightMode()
        val (fgColorHex, bgColorHex) = resolveColors(miuix, isDark, theme.getThemeIndex())
        val pendingJsDialogs = mutableListOf<MiuixLegacyDialogSurface>()
        val pendingJsResults = mutableListOf<SingleSettlementJsResult>()

        val webView = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.allowContentAccess = false
            settings.allowFileAccessFromFileURLs = false
            settings.allowUniversalAccessFromFileURLs = false
            settings.defaultFontSize = PhoneConfiguration.getInstance().topicContentSize
            setBackgroundColor(Color.TRANSPARENT)
            isLongClickable = false
            setOnLongClickListener { true }
            addJavascriptInterface(VoteProxyBridge(context, row.tid, submitScope), "ProxyBridge")
            isFocusableInTouchMode = true
            isFocusable = true
            isHapticFeedbackEnabled = true
            isClickable = true
            requestFocusFromTouch()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                @Suppress("OVERRIDE_DEPRECATION")
                override fun shouldOverrideUrlLoading(view: WebView, url: String?): Boolean = true
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    super.onProgressChanged(view, newProgress)
                    view.requestFocus(View.FOCUS_DOWN)
                    view.setOnTouchListener { v, event ->
                        if ((event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_UP) && !v.hasFocus()) {
                            v.requestFocus(View.FOCUS_DOWN)
                        }
                        false
                    }
                }

                override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                    val guarded = SingleSettlementJsResult(result).also(pendingJsResults::add)
                    val sheet = LegacyMiuixDialog.showJsResult(
                        context, message, false,
                        Runnable { guarded.confirm() },
                        Runnable { guarded.cancel() },
                    )
                    if (sheet != null) {
                        pendingJsDialogs.add(sheet)
                        return true
                    }
                    AlertDialog.Builder(context)
                        .setMessage(message)
                        .setPositiveButton(android.R.string.ok) { _, _ -> guarded.confirm() }
                        .setCancelable(false)
                        .setOnDismissListener { guarded.cancel() }
                        .show()
                    return true
                }

                override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                    val guarded = SingleSettlementJsResult(result).also(pendingJsResults::add)
                    val sheet = LegacyMiuixDialog.showJsResult(
                        context, message, true,
                        Runnable { guarded.confirm() },
                        Runnable { guarded.cancel() },
                    )
                    if (sheet != null) {
                        pendingJsDialogs.add(sheet)
                        return true
                    }
                    AlertDialog.Builder(context)
                        .setMessage(message)
                        .setPositiveButton(android.R.string.ok) { _, _ -> guarded.confirm() }
                        .setNegativeButton(android.R.string.cancel) { _, _ -> guarded.cancel() }
                        .setOnCancelListener { guarded.cancel() }
                        .setOnDismissListener { guarded.cancel() }
                        .show()
                    return true
                }
            }
        }

        val rawHtml = buildVoteHtml(row, fgColorHex, bgColorHex)
        val finalHtml = if (miuix) applyMiuixVoteTheme(rawHtml, fgColorHex, bgColorHex, isDark) else rawHtml
        webView.loadDataWithBaseURL(null, finalHtml, "text/html", "utf-8", null)
        webView.requestLayout()

        fun cleanup() {
            pendingJsDialogs.toList().forEach(MiuixLegacyDialogSurface::dismissNow)
            pendingJsDialogs.clear()
            pendingJsResults.toList().forEach(SingleSettlementJsResult::cancel)
            pendingJsResults.clear()
            webView.stopLoading()
            webView.webChromeClient = null
            webView.removeJavascriptInterface("ProxyBridge")
            webView.destroy()
        }

        if (miuix) {
            val host = LegacyMiuixDialog.showWebContent(context, "投票/投注", webView, Runnable { cleanup() })
            if (host != null) return
        }

        val container = FrameLayout(context).apply {
            addView(
                webView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        val dialog = AlertDialog.Builder(context)
            .setTitle("投票/投注")
            .setView(container)
            .setPositiveButton("关闭") { d, _ -> d.dismiss() }
            .setOnDismissListener { cleanup() }
            .create()
        dialog.show()
        dialog.window?.apply {
            clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)
        }
    }

    internal fun buildVoteHtml(row: ThreadRowInfo, fgColorHex: String, bgColorHex: String): String {
        val vote = row.vote?.takeIf { it.isNotBlank() } ?: return "本楼没有投票/投注内容"
        val safeFg = fgColorHex.takeIf { RGB_HEX.matches(it) } ?: "000000"
        val safeBg = bgColorHex.takeIf { RGB_HEX.matches(it) } ?: "FFFFFF"
        val encodedVote = encodeJsStringForScript(vote)
        return "<!DOCTYPE html><html><head><meta http-equiv=Content-Type content=\"text/html;charset=utf-8\">" +
            "<script type=\"text/javascript\" src=\"file:///android_asset/vote/vote.js\"></script>" +
            "<link rel=\"stylesheet\" type=\"text/css\" href=\"file:///android_asset/vote/vote.css\" />" +
            "</head><body style=\"color:#$safeFg\" bgcolor='#$safeBg'><span id='votec'></span>" +
            "<script>vote(${row.tid},$encodedVote)</script></body></html>"
    }

    internal fun encodeJsStringForScript(raw: String): String = buildString(raw.length + 2) {
        append('"')
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\'' -> append("\\u0027")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '<' -> append("\\u003C")
                '>' -> append("\\u003E")
                '&' -> append("\\u0026")
                '\u2028' -> append("\\u2028")
                '\u2029' -> append("\\u2029")
                else -> if (ch.code < 0x20) {
                    append("\\u%04X".format(ch.code))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }

    internal fun buildVoteRequestBody(action: VoteAction, tid: Int, voteIds: String?): String? {
        if (tid <= 0) return null
        val normalized = voteIds?.trim().orEmpty()
        if (!VOTE_IDS_REGEX.matches(normalized)) return null
        return "__lib=vote&raw=3&lite=js&__act=${action.wireValue}&tid=$tid&voteid=$normalized"
    }

    internal fun applyMiuixVoteTheme(html: String, foreground: String, background: String, dark: Boolean): String {
        if (!RGB_HEX.matches(foreground) || !RGB_HEX.matches(background) || MIUIX_STYLE_MARKER in html) return html
        val match = HEAD_END.find(html) ?: return html
        val style = "$MIUIX_STYLE_MARKER" +
            "html{color-scheme:${if (dark) "dark" else "light"};}" +
            "body{color:#$foreground;background:#$background;}" +
            ".silver{color:inherit;border-color:currentColor;}a,.red{color:inherit;}" +
            "input,button{font:inherit;color:inherit;accent-color:currentColor;}" +
            "input[type=number],button{background:#$background;border:1px solid currentColor;border-radius:16px;" +
            "min-height:44px;padding:8px 12px;box-sizing:border-box;max-width:100%;}" +
            "input[type=number]{min-width:5em;}button{margin-top:12px;}" +
            "input:focus-visible,button:focus-visible{outline:2px solid currentColor;outline-offset:2px;}" +
            "</style>"
        return html.substring(0, match.range.first) + style + html.substring(match.range.first)
    }

    private fun resolveColors(miuix: Boolean, isDark: Boolean, themeIndex: Int): Pair<String, String> = when {
        miuix && isDark -> "E6E6E6" to "222224"
        miuix -> "1A1A1A" to "FFFFFF"
        else -> {
            val colors = classicColorsFor(isDark, themeIndex)
            val fg = (colors.textPrimary.value shr 32).toInt() and 0xFFFFFF
            val bg = (colors.dialogSurface.value shr 32).toInt() and 0xFFFFFF
            String.format("%06X", fg) to String.format("%06X", bg)
        }
    }

    private class SingleSettlementJsResult(private val delegate: JsResult) {
        private val settled = AtomicBoolean(false)
        fun confirm() { if (settled.compareAndSet(false, true)) delegate.confirm() }
        fun cancel() { if (settled.compareAndSet(false, true)) delegate.cancel() }
    }

    private class VoteProxyBridge(
        private val context: Context,
        private val tid: Int,
        private val scope: CoroutineScope,
    ) {
        @JavascriptInterface
        fun submitVote(voteIds: String?) {
            dispatch(VoteAction.VOTE, voteIds)
        }

        @JavascriptInterface
        fun submitSettle(voteIds: String?) {
            dispatch(VoteAction.SETTLE, voteIds)
        }

        private fun dispatch(action: VoteAction, voteIds: String?) {
            scope.launch {
                ActivityUtils.getInstance().noticeSaying("正在提交...", context)
                val result = try {
                    withContext(Dispatchers.IO) { submitVote(context, action, tid, voteIds) }
                } finally {
                    ActivityUtils.getInstance().dismiss()
                }
                val text = when {
                    result.isBlank() -> "未知错误,请重试"
                    result.startsWith("操作成功") -> "操作成功"
                    else -> result
                }
                ToastUtils.info(text)
            }
        }
    }

    internal fun submitVote(context: Context, action: VoteAction, tid: Int, voteIds: String?): String {
        val body = buildVoteRequestBody(action, tid, voteIds) ?: return "选择错误"
        val result = runCatching {
            val client = HttpPostClient("${Utils.getNGAHost()}nuke.php?$body")
            client.cookie = PhoneConfiguration.getInstance().cookie
            val conn = client.post_body(body) ?: return "网络错误"
            val stream = when {
                conn.responseCode >= 500 -> null
                conn.responseCode >= 400 -> conn.errorStream
                else -> conn.inputStream
            } ?: return "二哥在用服务器下毛片"
            val raw = stream.use { IOUtils.toString(it, "gbk") } ?: return context.getString(R.string.network_error)
            parseProxyResponse(raw)
        }.getOrElse {
            NLog.e("VoteDialogHost", "Vote submit failed: ${it.message}")
            ""
        }
        return result
    }

    internal fun parseProxyResponse(raw: String): String {
        val cleaned = raw.replace("window.script_muti_get_var_store=", "").trim()
        val root = runCatching { JSON.parseObject(cleaned) }.getOrNull()
        val data = root?.get("data") as? JSONObject
        val error = root?.get("error") as? JSONObject
        val selected = data ?: error ?: return "请重新登录"
        return selected.getString("0")?.takeIf { it.isNotBlank() } ?: "二哥又开始乱搞了"
    }
}
