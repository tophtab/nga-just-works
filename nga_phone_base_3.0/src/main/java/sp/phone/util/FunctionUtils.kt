package sp.phone.util

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.common.util.NLog
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.decode.ForumDecoder
import sp.phone.common.PhoneConfiguration
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleRowKind
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.proxy.ProxyBridge
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.dialog.ClassicComposeDialogHost
import sp.phone.ui.fragment.dialog.ClassicM3DialogCard
import sp.phone.ui.fragment.dialog.LegacyMiuixDialog
import sp.phone.ui.fragment.dialog.MiuixLegacyDialogSurface
import sp.phone.ui.fragment.dialog.MiuixVoteHtml
import sp.phone.ui.fragment.dialog.ReportDialogFragment
import sp.phone.view.webview.WebViewClientEx

@SuppressLint("DefaultLocale")
object FunctionUtils {

    @JvmField
    var userDistance: String? = null

    @JvmField
    var meter: String? = null

    @JvmField
    var kiloMeter: String? = null

    @JvmField
    var hide: String? = null

    @JvmField
    var blacklistban: String? = null

    @JvmField
    var legend: String? = null

    @JvmField
    var attachment: String? = null

    @JvmField
    var comment: String? = null

    @JvmField
    var sig: String? = null

    private fun initStaticStrings(activity: Context) {
        userDistance = activity.getString(R.string.user_distance)
        meter = activity.getString(R.string.meter)
        kiloMeter = activity.getString(R.string.kilo_meter)
        hide = activity.getString(R.string.hide)
        blacklistban = activity.getString(R.string.blacklistban)
        legend = activity.getString(R.string.legend)
        attachment = activity.getString(R.string.attachment)
        comment = activity.getString(R.string.comment)
        sig = activity.getString(R.string.sig)
    }

    @JvmStatic
    fun openUrlByDefaultBrowser(context: Context?, url: String?) {
        if (context == null || url == null) return
        val intent = Intent().apply {
            action = "android.intent.action.VIEW"
            data = Uri.parse(url)
        }
        context.startActivity(intent)
    }

    @JvmStatic
    fun copyToClipboard(context: Context?, text: String?) {
        if (context == null) return
        val clipboardManager =
            context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboardManager != null) {
            val clipData = ClipData.newPlainText(text, text)
            clipboardManager.setPrimaryClip(clipData)
            ActivityUtils.showToast(R.string.copied_to_clipboard)
        }
    }

    @Suppress("DEPRECATION", "UNUSED_PARAMETER")
    @SuppressLint("SetJavaScriptEnabled")
    @JvmStatic
    fun Create_Signature_Dialog(row: ThreadRowInfo, context: Context, scrollview: View?) {
        val name = row.author
        val theme = ThemeManager.getInstance()
        val bgColor = context.resources.getColor(theme.getBackgroundColor(0)) and 0xffffff
        val fgColor = context.resources.getColor(theme.foregroundColor) and 0xffffff
        val bgcolorStr = String.format("%06x", bgColor)
        val fgColorStr = String.format("%06x", fgColor)

        val client: WebViewClient = WebViewClientEx()
        val contentTV = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            setBackgroundColor(0)
            isFocusableInTouchMode = false
            isFocusable = false
            isLongClickable = false
        }
        val showImage = PhoneConfiguration.getInstance().isImageLoadEnabled()
        val setting = contentTV.settings
        setting.defaultFontSize = PhoneConfiguration.getInstance().topicContentSize
        setting.javaScriptEnabled = true
        contentTV.webViewClient = client
        contentTV.loadDataWithBaseURL(
            null,
            signatureToHtmlText(row, showImage, 0, fgColorStr, bgcolorStr, context),
            "text/html",
            "utf-8",
            null,
        )

        val dialog = ClassicComposeDialogHost.createDialog(
            context = context,
            onDismiss = {
                contentTV.stopLoading()
                (contentTV.parent as? ViewGroup)?.removeView(contentTV)
                contentTV.destroy()
            },
        ) { dismiss ->
            ClassicM3DialogCard(
                title = "${name}的签名",
                confirmText = "关闭",
                scrollableBody = false,
                onConfirm = dismiss,
            ) {
                AndroidView(
                    factory = {
                        (contentTV.parent as? ViewGroup)?.removeView(contentTV)
                        contentTV
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 420.dp),
                )
            }
        }
        dialog.show()
    }

    @Suppress("DEPRECATION", "UNUSED_PARAMETER")
    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    @JvmStatic
    fun createVoteDialog(row: ThreadRowInfo, context: Context, scrollview: View?, toast: Toast?) {
        val activity = context as FragmentActivity
        val miuix = LegacyMiuixDialog.isMiuix(context)
        val jsDialogs = ArrayList<MiuixLegacyDialogSurface>()
        val classicJsDialogs = ArrayList<Pair<Dialog, () -> Unit>>()

        val theme = ThemeManager.getInstance()
        val bgColor = context.resources.getColor(theme.getBackgroundColor(0)) and 0xffffff
        val fgColor = context.resources.getColor(theme.foregroundColor) and 0xffffff
        val bgcolorStr = String.format("%06x", bgColor)
        val fgColorStr = String.format("%06x", fgColor)

        val client: WebViewClient = WebViewClientEx(activity)
        val contentTV = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            setBackgroundColor(0)
            isLongClickable = false
            setOnLongClickListener { true }
        }
        if (!miuix) {
            activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)
        }
        val showImage = PhoneConfiguration.getInstance().isImageLoadEnabled()
        val setting = contentTV.settings
        setting.defaultFontSize = PhoneConfiguration.getInstance().topicContentSize
        setting.javaScriptEnabled = true
        setting.javaScriptCanOpenWindowsAutomatically = true
        contentTV.addJavascriptInterface(ProxyBridge(context, toast), "ProxyBridge")
        contentTV.isFocusableInTouchMode = true
        contentTV.isFocusable = true
        contentTV.isHapticFeedbackEnabled = true
        contentTV.isClickable = true
        contentTV.requestFocusFromTouch()
        contentTV.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                view?.requestFocus(View.FOCUS_DOWN)
                view?.setOnTouchListener { v, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP -> {
                            if (!v.hasFocus()) {
                                v.requestFocus(View.FOCUS_DOWN)
                            }
                        }
                    }
                    false
                }
            }

            override fun onJsAlert(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?,
            ): Boolean {
                if (result == null) return false
                val sheet = LegacyMiuixDialog.showJsResult(
                    context,
                    message ?: "",
                    false,
                    { result.confirm() },
                    { result.cancel() },
                )
                if (sheet != null) {
                    jsDialogs.add(sheet)
                    return true
                }
                var settled = false
                fun settle(confirm: Boolean) {
                    if (settled) return
                    settled = true
                    if (confirm) result.confirm() else result.cancel()
                }
                val jsDialog = ClassicComposeDialogHost.createDialog(
                    context = context,
                    cancelable = false,
                    onDismiss = { settle(false) },
                ) { dismiss ->
                    ClassicM3DialogCard(
                        confirmText = "确定",
                        onConfirm = {
                            settle(true)
                            dismiss()
                        },
                    ) {
                        Text(
                            text = message ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                classicJsDialogs.add(jsDialog to { settle(false) })
                jsDialog.show()
                return true
            }

            override fun onJsConfirm(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?,
            ): Boolean {
                if (result == null) return false
                val sheet = LegacyMiuixDialog.showJsResult(
                    context,
                    message ?: "",
                    true,
                    { result.confirm() },
                    { result.cancel() },
                )
                if (sheet != null) {
                    jsDialogs.add(sheet)
                    return true
                }
                var settled = false
                fun settle(confirm: Boolean) {
                    if (settled) return
                    settled = true
                    if (confirm) result.confirm() else result.cancel()
                }
                val jsDialog = ClassicComposeDialogHost.createDialog(
                    context = context,
                    cancelable = true,
                    onDismiss = { settle(false) },
                ) { dismiss ->
                    ClassicM3DialogCard(
                        confirmText = "确定",
                        dismissText = "取消",
                        onConfirm = {
                            settle(true)
                            dismiss()
                        },
                        onDismiss = {
                            settle(false)
                            dismiss()
                        },
                    ) {
                        Text(
                            text = message ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                classicJsDialogs.add(jsDialog to { settle(false) })
                jsDialog.show()
                return true
            }
        }
        contentTV.webViewClient = client
        var voteHtml = VoteToHtmlText(row, showImage, 0, fgColorStr, bgcolorStr)
        if (miuix) {
            voteHtml = MiuixVoteHtml.apply(voteHtml, fgColorStr, bgcolorStr, theme.isNightMode())
        }
        contentTV.loadDataWithBaseURL(null, voteHtml, "text/html", "utf-8", null)
        contentTV.requestLayout()
        if (miuix) {
            LegacyMiuixDialog.showWebContent(
                context,
                context.getString(R.string.miuix_remaining_vote_title),
                contentTV,
            ) {
                // Settle every pending JS result before destroying its WebView.
                for (sheet in jsDialogs) {
                    sheet.dismissNow()
                }
                jsDialogs.clear()
                contentTV.stopLoading()
                contentTV.webChromeClient = null
                (contentTV.parent as? ViewGroup)?.removeView(contentTV)
                contentTV.destroy()
            }
            return
        }
        val dialog = ClassicComposeDialogHost.createDialog(
            context = context,
            onDismiss = {
                for ((jsDialog, settleCancel) in classicJsDialogs) {
                    settleCancel()
                    if (jsDialog.isShowing) {
                        jsDialog.dismiss()
                    }
                }
                classicJsDialogs.clear()
                for (sheet in jsDialogs) {
                    sheet.dismissNow()
                }
                jsDialogs.clear()
                contentTV.stopLoading()
                contentTV.webChromeClient = null
                (contentTV.parent as? ViewGroup)?.removeView(contentTV)
                contentTV.destroy()
            },
        ) { dismiss ->
            ClassicM3DialogCard(
                title = "投票/投注",
                confirmText = "关闭",
                scrollableBody = false,
                onConfirm = dismiss,
            ) {
                AndroidView(
                    factory = {
                        (contentTV.parent as? ViewGroup)?.removeView(contentTV)
                        contentTV
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 420.dp),
                )
            }
        }
        dialog.show()
        dialog.window?.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
    }

    @Suppress("DEPRECATION")
    @JvmStatic
    fun handleNickName(
        row: ThreadRowInfo,
        fgColor: Int,
        nickNameTV: TextView,
        topicOwner: String?,
        context: Context,
    ) {
        initStaticStrings(context)
        var color = fgColor
        var nickName = if (StringUtils.isEmpty(row.author)) "未知用户" else row.author
        if ("-1" == row.yz) { // nuked
            color = nickNameTV.resources.getColor(R.color.title_red)
            nickName += "(VIP)"
        } else if ((!StringUtils.isEmpty(row.muteTime) && "0" != row.muteTime) || row.isMuted) {
            color = nickNameTV.resources.getColor(R.color.title_orange)
            nickName += "($legend)"
        }
        if (row.get_isInBlackList()) {
            color = nickNameTV.resources.getColor(R.color.title_orange)
            nickName += "($blacklistban)"
        }
        if (row.getISANONYMOUS()) {
            color = nickNameTV.resources.getColor(R.color.title_red)
            nickName += "(匿名)"
        }

        if (ArticleRowPresentation.isThreadAuthor(row, topicOwner)) {
            nickName += "(楼主)"
        }

        nickNameTV.text = nickName
        val tp = nickNameTV.paint
        tp.isFakeBoldText = true // bold for Chinese character
        nickNameTV.setTextColor(color)
    }

    @JvmStatic
    fun signatureToHtmlText(
        row: ThreadRowInfo,
        showImage: Boolean,
        imageQuality: Int,
        fgColorStr: String?,
        bgcolorStr: String?,
        context: Context,
    ): String {
        initStaticStrings(context)
        var ngaHtml = ForumDecoder.decode(
            row.signature,
            HtmlData.create(row.signature, Utils.getNGAHost()),
        )
        if (StringUtils.isEmpty(ngaHtml)) {
            ngaHtml = row.alterinfo
        }
        if (StringUtils.isEmpty(ngaHtml)) {
            ngaHtml = "<font color='red'>[${context.getString(R.string.hide)}]</font>"
        }
        ngaHtml = "<HTML> <HEAD><META   http-equiv=Content-Type   content= \"text/html;   charset=utf-8 \">" +
            "<body bgcolor= '#$bgcolorStr'>" +
            "<font color='#$fgColorStr' size='2'>$ngaHtml</font></body>" +
            "<script type=\"text/javascript\" src=\"file:///android_asset/html/script.js\"></script>"

        return ngaHtml
    }

    @JvmStatic
    fun VoteToHtmlText(
        row: ThreadRowInfo,
        showImage: Boolean,
        imageQuality: Int,
        fgColorStr: String?,
        bgcolorStr: String?,
    ): String {
        if (StringUtils.isEmpty(row.vote)) {
            return "本楼没有投票/投注内容"
        }
        val ngaHtml = "${row.tid},'${row.vote}'"
        return "<!DOCTYPE html><html><head><meta http-equiv=Content-Type content=\"text/html;charset=utf-8\">" +
            "<script type=\"text/javascript\" src=\"file:///android_asset/vote/vote.js\"></script>" +
            "<link rel=\"stylesheet\" type=\"text/css\" href=\"file:///android_asset/vote/vote.css\" />" +
            " </head><body style=\"color:#$fgColorStr\"bgcolor= '#$bgcolorStr'>" +
            "<span id='votec'></span><script>vote($ngaHtml)</script></body></html>"
    }

    @JvmStatic
    fun parseAvatarUrl(js_escap_avatar: String?): String? {
        // "js_escap_avatar":"{ \"t\":1,\"l\":2,\"0\":{ \"0\":\"http://pic2.178.com/53/533387/month_1109/93ba4788cc8c7d6c75453fa8a74f3da6.jpg\",\"cX\":0.47,\"cY\":0.78},\"1\":{ \"0\":\"http://pic2.178.com/53/533387/month_1108/8851abc8674af3adc622a8edff731213.jpg\",\"cX\":0.49,\"cY\":0.68}}"
        if (js_escap_avatar == null) return null

        var ret: String? = null
        val start = js_escap_avatar.indexOf("http")
        if (start == -1) {
            return js_escap_avatar
        } else if (start == 0) {
            ret = js_escap_avatar
        } else {
            var end = js_escap_avatar.indexOf("\"", start)
            if (end == -1) {
                end = js_escap_avatar.length
            }
            try {
                ret = js_escap_avatar.substring(start, end)
            } catch (_: Exception) {
                NLog.e("FunctionUtils", "cann't handle avatar url $js_escap_avatar")
            }
        }
        return NgaImageHost.normalizeLegacyHosts(ret)
    }

    @JvmStatic
    fun isComment(row: ThreadRowInfo): Boolean {
        val presentation = row.presentation
        if (presentation != null) {
            return presentation.kind == ArticleRowKind.COMMENT
        }
        return row.alterinfo == null &&
            row.attachs == null &&
            row.comments == null &&
            row.js_escap_avatar == null &&
            row.level == null &&
            row.signature == null
    }

    @JvmStatic
    fun handleReport(row: ThreadRowInfo, tid: Int, fm: FragmentManager) {
        val df: DialogFragment = ReportDialogFragment().apply {
            arguments = Bundle().apply {
                putInt("tid", tid)
                putInt("pid", row.pid)
            }
        }
        df.show(fm, null)
    }

    @JvmStatic
    fun checkContent(content: String?): String {
        var result = (content ?: "").trim()
        var mode = false
        val quotekeyword = arrayOf(
            arrayOf("[customachieve]", "[/customachieve]"), // 0
            arrayOf("[wow", "]]"),
            arrayOf("[lol", "]]"),
            arrayOf("[cnarmory", "]"),
            arrayOf("[usarmory", "]"),
            arrayOf("[twarmory", "]"), // 5
            arrayOf("[euarmory", "]"),
            arrayOf("[url", "[/url]"),
            arrayOf("[color=", "[/color]"),
            arrayOf("[size=", "[/size]"),
            arrayOf("[font=", "[/font]"), // 10
            arrayOf("[b]", "[/b]"),
            arrayOf("[u]", "[/u]"),
            arrayOf("[i]", "[/i]"),
            arrayOf("[del]", "[/del]"),
            arrayOf("[align=", "[/align]"), // 15
            arrayOf("[h]", "[/h]"),
            arrayOf("[l]", "[/l]"),
            arrayOf("[r]", "[/r]"),
            arrayOf("[list", "[/list]"),
            arrayOf("[img]", "[/img]"), // 20
            arrayOf("[album=", "[/album]"),
            arrayOf("[code]", "[/code]"),
            arrayOf("[code=lua]", "[/code] lua"),
            arrayOf("[code=php]", "[/code] php"),
            arrayOf("[code=c]", "[/code] c"), // 25
            arrayOf("[code=js]", "[/code] javascript"),
            arrayOf("[code=xml]", "[/code] xml/html"),
            arrayOf("[flash]", "[/flash]"),
            arrayOf("[table]", "[/table]"),
            arrayOf("[tid", "[/tid]"), // 30
            arrayOf("[pid", "[/pid]"),
            arrayOf("[dice]", "[/dice]"),
            arrayOf("[crypt]", "[/crypt]"),
            arrayOf("[randomblock]", "[/randomblock]"),
            arrayOf("[@", "]"),
            arrayOf("[t.178.com/", "]"),
            arrayOf("[collapse", "[/collapse]"),
        )
        result = result.trimStart('\n')
        if (result.length > 100) {
            result = result.substring(0, 99)
            mode = true
        }
        for (i in 0 until 38) {
            while (result.lowercase().lastIndexOf(quotekeyword[i][0]) >
                result.lowercase().lastIndexOf(quotekeyword[i][1])
            ) {
                result = result.substring(0, result.lowercase().lastIndexOf(quotekeyword[i][0]))
            }
        }
        if (mode) {
            result += "......"
        }
        return result
    }

    @JvmStatic
    fun ColorTxt(bodyString: String): String {
        var text = bodyString.trimStart('\n')
        var existquotetxt = ""
        if (text.lowercase().indexOf("[quote]") == 0) {
            existquotetxt = text.substring(0, text.lowercase().indexOf("[/quote]")) + "[/quote]"
            text = text.substring(text.lowercase().indexOf("[/quote]") + 8)
        }
        var bslenth = text.length

        val scolor = arrayOf(
            "[color=skyblue]", "[color=royalblue]", "[color=blue]", "[color=darkblue]",
            "[color=orange]", "[color=orangered]", "[color=crimson]", "[color=red]",
            "[color=firebrick]", "[color=darkred]", "[color=green]", "[color=limegreen]",
            "[color=seagreen]", "[color=teal]", "[color=deeppink]", "[color=tomato]",
            "[color=coral]", "[color=purple]", "[color=indigo]", "[color=burlywood]",
            "[color=sandybrown]", "[color=sienna]", "[color=chocolate]", "[color=silver]",
        )
        val keyword = arrayOf(
            arrayOf("[customachieve]", "[/customachieve]", "16"),
            arrayOf("[wow", "]]", "2"),
            arrayOf("[lol", "]]", "2"),
            arrayOf("[cnarmory", "]", "1"),
            arrayOf("[usarmory", "]", "1"),
            arrayOf("[twarmory", "]", "1"),
            arrayOf("[euarmory", "]", "1"),
            arrayOf("[url", "[/url]", "6"),
            arrayOf("[size=", "]", "1"),
            arrayOf("[/size]", "[/size]", "7"),
            arrayOf("[font=", "]", "1"),
            arrayOf("[/font]", "[/font]", "7"),
            arrayOf("[b]", "[b]", "3"),
            arrayOf("[/b]", "[/b]", "4"),
            arrayOf("[u]", "[u]", "3"),
            arrayOf("[/u]", "[/u]", "4"),
            arrayOf("[i]", "[i]", "3"),
            arrayOf("[/i]", "[/i]", "4"),
            arrayOf("[del]", "[del]", "5"),
            arrayOf("[/del]", "[/del]", "6"),
            arrayOf("[align", "]", "1"),
            arrayOf("[/align]", "[/align]", "8"),
            arrayOf("[l]", "[l]", "3"),
            arrayOf("[/l]", "[/l]", "4"),
            arrayOf("[h]", "[h]", "3"),
            arrayOf("[/h]", "[/h]", "4"),
            arrayOf("[r]", "[r]", "3"),
            arrayOf("[/r]", "[/r]", "4"),
            arrayOf("[img]", "[/img]", "6"),
            arrayOf("[album=", "[/album]", "8"),
            arrayOf("[code]", "[/code]", "7"),
            arrayOf("[code=lua]", "[/code] lua", "11"),
            arrayOf("[code=php]", "[/code] php", "11"),
            arrayOf("[code=c]", "[/code] c", "9"),
            arrayOf("[code=js]", "[/code] javascript", "18"),
            arrayOf("[code=xml]", "[/code] xml/html", "16"),
            arrayOf("[flash]", "[/flash]", "8"),
            arrayOf("[table]", "[table]", "7"),
            arrayOf("[/table]", "[/table]", "8"),
            arrayOf("[tid", "[/tid]", "6"),
            arrayOf("[pid", "[/pid]", "6"),
            arrayOf("[dice]", "[/dice]", "7"),
            arrayOf("[crypt]", "[/crypt]", "8"),
            arrayOf("[randomblock]", "[randomblock]", "13"),
            arrayOf("[/randomblock]", "[/randomblock]", "14"),
            arrayOf("[@", "]", "1"),
            arrayOf("[t.178.com/", "]", "1"),
            arrayOf("[tr]", "[tr]", "4"),
            arrayOf("[/tr]", "[/tr]", "5"),
            arrayOf("[td", "]", "1"),
            arrayOf("[/td]", "[/td]", "5"),
            arrayOf("[*]", "[*]", "3"),
            arrayOf("[list", "]", "1"),
            arrayOf("[/list]", "[/list]", "7"),
            arrayOf("[collapse", "]", "1"),
            arrayOf("[/collapse]", "[/collapse]", "11"),
        )
        val arrtxtchar = text.toCharArray()
        var txtsendout = scolor[(Math.random() * 23).toInt()]
        var quotetxt: String
        var i = 0
        while (i < bslenth) {
            val ch = arrtxtchar[i].toString()
            if (ch != "\n" && ch != "[" && ch != " ") {
                txtsendout += arrtxtchar[i].toString() + "[/color]" + scolor[(Math.random() * 23).toInt()]
            } else if (ch == "[") {
                if (text.lowercase().indexOf("[quote]", i - 1) == i) {
                    if (text.lowercase().indexOf("[quote]", i - 1) >
                        text.lowercase().indexOf("[/quote]", i - 1)
                    ) {
                        quotetxt = text.substring(i + 7)
                        if (quotetxt.lowercase().lastIndexOf("[") >= 0) {
                            quotetxt = quotetxt.substring(0, quotetxt.lowercase().lastIndexOf("["))
                        }
                        while (quotetxt.endsWith(".")) {
                            quotetxt = quotetxt.substring(0, quotetxt.length - 1)
                        }
                        bslenth = text.length
                        txtsendout = txtsendout.substring(0, txtsendout.lowercase().lastIndexOf("[color"))
                        quotetxt = "[quote]" + checkContent(quotetxt) + "[/quote]"
                        txtsendout += quotetxt + scolor[(Math.random() * 23).toInt()]
                        break
                    } else {
                        quotetxt = text.substring(i + 7, text.lowercase().indexOf("[/quote]", i))
                        while (quotetxt.endsWith(".")) {
                            quotetxt = quotetxt.substring(0, quotetxt.length - 1)
                        }
                        txtsendout = txtsendout.substring(0, txtsendout.lowercase().lastIndexOf("[color"))
                        quotetxt = "[quote]" + checkContent(quotetxt) + "[/quote]"
                        txtsendout += quotetxt + scolor[(Math.random() * 23).toInt()]
                        i = text.lowercase().indexOf("[/quote]", i) + 7
                    }
                } else if (text.lowercase().indexOf("[color", i - 1) == i) {
                    if (text.lowercase().indexOf("[/color]", i) >= 0) {
                        txtsendout += text.substring(
                            text.indexOf("]", i) + 1,
                            text.lowercase().indexOf("[/color]", i) + 8,
                        ) + scolor[(Math.random() * 23).toInt()]
                        i = text.indexOf("[/color]", i) + 7
                    } else {
                        text = text.substring(0, i) +
                            text.substring(text.lowercase().indexOf("]", i) + 1, bslenth)
                        i = text.indexOf("]", i)
                    }
                } else {
                    for (ia in 0 until 56) {
                        if (text.lowercase().indexOf(keyword[ia][0], i - 1) == i) {
                            if (text.lowercase().indexOf(keyword[ia][1], i) >= 0) {
                                txtsendout =
                                    txtsendout.substring(0, txtsendout.lowercase().lastIndexOf("[color"))
                                txtsendout += text.substring(
                                    i,
                                    text.lowercase().indexOf(keyword[ia][1], i),
                                ) + keyword[ia][1] + scolor[(Math.random() * 23).toInt()]
                                i = text.lowercase().indexOf(keyword[ia][1], i) +
                                    keyword[ia][2].toInt() - 1
                            } else {
                                val itmp = text.indexOf("]", i)
                                text = text.substring(0, i) +
                                    text.substring(text.lowercase().indexOf("]", i) + 1, bslenth)
                                i = itmp
                            }
                            break
                        }
                    }
                }
            } else if (ch == " " || ch == "\n") {
                txtsendout = txtsendout.substring(0, txtsendout.lowercase().lastIndexOf("[color"))
                txtsendout += text.substring(i, i + 1) + scolor[(Math.random() * 23).toInt()]
            }
            i++
        }
        if (txtsendout.lowercase().lastIndexOf("[color") >= 0) {
            txtsendout = txtsendout.substring(0, txtsendout.lowercase().lastIndexOf("[color"))
        }
        txtsendout = existquotetxt + txtsendout.replace("&nbsp;", " ").trim()
        return txtsendout
    }

    @JvmStatic
    fun ColorTxtCheck(text: String?): String {
        if (text == null) return ""
        return if (PhoneConfiguration.getInstance().isShowColorText()) {
            ColorTxt(text.trim())
        } else {
            text
        }
    }

    @Suppress("DEPRECATION")
    @JvmStatic
    fun getPath(context: Context, uri: Uri?): String? {
        if (uri == null) return null

        // DocumentProvider
        if (DocumentsContract.isDocumentUri(context, uri)) {
            // ExternalStorageProvider
            if (isExternalStorageDocument(uri)) {
                val docId = DocumentsContract.getDocumentId(uri)
                val split = docId.split(":")
                val type = split[0]
                if ("primary".equals(type, ignoreCase = true)) {
                    return "${Environment.getExternalStorageDirectory()}/${split[1]}"
                }
            } else if (isDownloadsDocument(uri)) { // DownloadsProvider
                val id = DocumentsContract.getDocumentId(uri)
                val contentUri = ContentUris.withAppendedId(
                    Uri.parse("content://downloads/public_downloads"),
                    id.toLong(),
                )
                return getDataColumn(context, contentUri, null, null)
            } else if (isMediaDocument(uri)) { // MediaProvider
                val docId = DocumentsContract.getDocumentId(uri)
                val split = docId.split(":")
                val type = split[0]

                val contentUri: Uri? = when (type) {
                    "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    else -> null
                }

                val selection = "_id=?"
                val selectionArgs = arrayOf(split[1])

                return getDataColumn(context, contentUri, selection, selectionArgs)
            }
        } else if ("content".equals(uri.scheme, ignoreCase = true)) { // MediaStore (and general)
            return getDataColumn(context, uri, null, null)
        } else if ("file".equals(uri.scheme, ignoreCase = true)) { // File
            return uri.path
        }

        return null
    }

    @JvmStatic
    fun getDataColumn(
        context: Context,
        uri: Uri?,
        selection: String?,
        selectionArgs: Array<String>?,
    ): String? {
        if (uri == null) return null
        val column = "_data"
        val projection = arrayOf(column)
        context.contentResolver.query(uri, projection, selection, selectionArgs, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val columnIndex = cursor.getColumnIndexOrThrow(column)
                return cursor.getString(columnIndex)
            }
        }
        return null
    }

    @JvmStatic
    fun isExternalStorageDocument(uri: Uri?): Boolean =
        "com.android.externalstorage.documents" == uri?.authority

    @JvmStatic
    fun isDownloadsDocument(uri: Uri?): Boolean =
        "com.android.providers.downloads.documents" == uri?.authority

    @JvmStatic
    fun isMediaDocument(uri: Uri?): Boolean =
        "com.android.providers.media.documents" == uri?.authority
}
