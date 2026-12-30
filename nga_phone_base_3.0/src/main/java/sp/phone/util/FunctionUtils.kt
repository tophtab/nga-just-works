package sp.phone.util

import android.annotation.SuppressLint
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
import androidx.fragment.app.FragmentManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import sp.phone.common.PhoneConfiguration
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleRowKind
import sp.phone.ui.fragment.dialog.ReportDialogFragment

@SuppressLint("DefaultLocale")
object FunctionUtils {

    private val QUOTE_TAGS = listOf(
        "[customachieve]" to "[/customachieve]", "[wow" to "]]", "[lol" to "]]",
        "[cnarmory" to "]", "[usarmory" to "]", "[twarmory" to "]", "[euarmory" to "]",
        "[url" to "[/url]", "[color=" to "[/color]", "[size=" to "[/size]", "[font=" to "[/font]",
        "[b]" to "[/b]", "[u]" to "[/u]", "[i]" to "[/i]", "[del]" to "[/del]",
        "[align=" to "[/align]", "[h]" to "[/h]", "[l]" to "[/l]", "[r]" to "[/r]",
        "[list" to "[/list]", "[img]" to "[/img]", "[album=" to "[/album]",
        "[code]" to "[/code]", "[code=lua]" to "[/code] lua", "[code=php]" to "[/code] php",
        "[code=c]" to "[/code] c", "[code=js]" to "[/code] javascript", "[code=xml]" to "[/code] xml/html",
        "[flash]" to "[/flash]", "[table]" to "[/table]", "[tid" to "[/tid]", "[pid" to "[/pid]",
        "[dice]" to "[/dice]", "[crypt]" to "[/crypt]", "[randomblock]" to "[/randomblock]",
        "[@" to "]", "[t.178.com/" to "]", "[collapse" to "[/collapse]",
    )

    private val RAINBOW_COLORS = listOf(
        "[color=skyblue]", "[color=royalblue]", "[color=blue]", "[color=darkblue]",
        "[color=orange]", "[color=orangered]", "[color=crimson]", "[color=red]",
        "[color=firebrick]", "[color=darkred]", "[color=green]", "[color=limegreen]",
        "[color=seagreen]", "[color=teal]", "[color=deeppink]", "[color=tomato]",
        "[color=coral]", "[color=purple]", "[color=indigo]", "[color=burlywood]",
        "[color=sandybrown]", "[color=sienna]", "[color=chocolate]", "[color=silver]",
    )

    private val COLOR_SKIP_TAGS = listOf(
        "[customachieve]" to "[/customachieve]", "[wow" to "]]", "[lol" to "]]",
        "[cnarmory" to "]", "[usarmory" to "]", "[twarmory" to "]", "[euarmory" to "]",
        "[url" to "[/url]", "[size=" to "]", "[/size]" to "[/size]", "[font=" to "]", "[/font]" to "[/font]",
        "[b]" to "[b]", "[/b]" to "[/b]", "[u]" to "[u]", "[/u]" to "[/u]",
        "[i]" to "[i]", "[/i]" to "[/i]", "[del]" to "[del]", "[/del]" to "[/del]",
        "[align" to "]", "[/align]" to "[/align]", "[l]" to "[l]", "[/l]" to "[/l]",
        "[h]" to "[h]", "[/h]" to "[/h]", "[r]" to "[r]", "[/r]" to "[/r]",
        "[img]" to "[/img]", "[album=" to "[/album]",
        "[code]" to "[/code]", "[code=lua]" to "[/code] lua", "[code=php]" to "[/code] php",
        "[code=c]" to "[/code] c", "[code=js]" to "[/code] javascript", "[code=xml]" to "[/code] xml/html",
        "[flash]" to "[/flash]", "[table]" to "[table]", "[/table]" to "[/table]",
        "[tid" to "[/tid]", "[pid" to "[/pid]", "[dice]" to "[dice]", "[crypt]" to "[crypt]",
        "[randomblock]" to "[randomblock]", "[/randomblock]" to "[/randomblock]",
        "[@" to "]", "[t.178.com/" to "]", "[tr]" to "[tr]", "[/tr]" to "[/tr]",
        "[td" to "]", "[/td]" to "[/td]", "[*]" to "[*]",
        "[list" to "]", "[/list]" to "[/list]", "[collapse" to "]", "[/collapse]" to "[/collapse]",
    )

    fun openUrlByDefaultBrowser(context: Context?, url: String?) {
        if (context == null || url == null) return
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    fun copyToClipboard(context: Context?, text: String?) {
        val clipboard = context?.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(text, text))
        ToastUtils.info(R.string.copied_to_clipboard)
    }

    fun parseAvatarUrl(jsEscapAvatar: String?): String? {
        if (jsEscapAvatar == null) return null
        val start = jsEscapAvatar.indexOf("http")
        if (start == -1) return jsEscapAvatar
        val raw = if (start == 0) {
            jsEscapAvatar
        } else {
            val end = jsEscapAvatar.indexOf('"', start).let { if (it == -1) jsEscapAvatar.length else it }
            jsEscapAvatar.substring(start, end)
        }
        return NgaImageHost.normalizeLegacyHosts(raw)
    }

    fun isComment(row: ThreadRowInfo): Boolean =
        row.presentation?.let { it.kind == ArticleRowKind.COMMENT } ?: (
            row.alterinfo == null &&
                row.attachs == null &&
                row.comments == null &&
                row.js_escap_avatar == null &&
                row.level == null &&
                row.signature == null
            )

    fun handleReport(row: ThreadRowInfo, tid: Int, fm: FragmentManager) {
        ReportDialogFragment().apply {
            arguments = Bundle().apply {
                putInt("tid", tid)
                putInt("pid", row.pid)
            }
        }.show(fm, null)
    }

    fun ColorTxtCheck(text: String?): String {
        if (text == null) return ""
        return if (PhoneConfiguration.getInstance().isShowColorText()) ColorTxt(text.trim()) else text
    }

    private fun checkContent(content: String): String {
        var result = content.trim().trimStart('\n')
        val truncated = result.length > 100
        if (truncated) result = result.substring(0, 99)
        for ((open, close) in QUOTE_TAGS) {
            while (result.lowercase().lastIndexOf(open) > result.lowercase().lastIndexOf(close)) {
                result = result.substring(0, result.lowercase().lastIndexOf(open))
            }
        }
        return if (truncated) "$result......" else result
    }

    private fun randomColor(): String = RAINBOW_COLORS[(Math.random() * 23).toInt()]

    private fun ColorTxt(bodyString: String): String {
        var text = bodyString.trimStart('\n')
        var existQuote = ""
        if (text.startsWith("[quote]", ignoreCase = true)) {
            val endQuote = text.indexOf("[/quote]", ignoreCase = true)
            if (endQuote >= 0) {
                existQuote = text.substring(0, endQuote + 8)
                text = text.substring(endQuote + 8)
            }
        }
        var out = randomColor()
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            val lower = text.lowercase()
            when {
                ch != '\n' && ch != '[' && ch != ' ' -> out += "$ch[/color]${randomColor()}"
                ch == '[' -> when {
                    lower.indexOf("[quote]", (i - 1).coerceAtLeast(0)) == i -> {
                        val closeIdx = lower.indexOf("[/quote]", i)
                        val openPos = out.lowercase().lastIndexOf("[color")
                        if (openPos >= 0) out = out.substring(0, openPos)
                        if (closeIdx < 0) {
                            var quote = text.substring(i + 7)
                            val lastBracket = quote.lastIndexOf('[')
                            if (lastBracket >= 0) quote = quote.substring(0, lastBracket)
                            out += "[quote]${checkContent(quote.trimEnd('.'))}[/quote]${randomColor()}"
                            break
                        } else {
                            val quote = text.substring(i + 7, closeIdx).trimEnd('.')
                            out += "[quote]${checkContent(quote)}[/quote]${randomColor()}"
                            i = closeIdx + 7
                        }
                    }
                    lower.indexOf("[color", (i - 1).coerceAtLeast(0)) == i -> {
                        val closeIdx = lower.indexOf("[/color]", i)
                        if (closeIdx >= 0) {
                            out += text.substring(text.indexOf(']', i) + 1, closeIdx + 8) + randomColor()
                            i = closeIdx + 7
                        } else {
                            val closeBracket = text.indexOf(']', i)
                            text = text.substring(0, i) + text.substring(closeBracket + 1)
                            i = closeBracket
                        }
                    }
                    else -> {
                        for ((open, close) in COLOR_SKIP_TAGS) {
                            if (lower.indexOf(open, (i - 1).coerceAtLeast(0)) == i) {
                                val closeIdx = lower.indexOf(close, i)
                                if (closeIdx >= 0) {
                                    val openPos = out.lowercase().lastIndexOf("[color")
                                    if (openPos >= 0) out = out.substring(0, openPos)
                                    out += text.substring(i, closeIdx) + close + randomColor()
                                    i = closeIdx + close.length - 1
                                } else {
                                    val closeBracket = text.indexOf(']', i)
                                    text = text.substring(0, i) + text.substring(closeBracket + 1)
                                    i = closeBracket
                                }
                                break
                            }
                        }
                    }
                }
                else -> {
                    val openPos = out.lowercase().lastIndexOf("[color")
                    if (openPos >= 0) out = out.substring(0, openPos)
                    out += ch + randomColor()
                }
            }
            i++
        }
        val trailingColor = out.lowercase().lastIndexOf("[color")
        if (trailingColor >= 0) out = out.substring(0, trailingColor)
        return existQuote + out.replace("&nbsp;", " ").trim()
    }

    @Suppress("DEPRECATION")
    fun getPath(context: Context, uri: Uri?): String? {
        if (uri == null) return null
        return when {
            DocumentsContract.isDocumentUri(context, uri) -> {
                val docId = DocumentsContract.getDocumentId(uri)
                when (uri.authority) {
                    "com.android.externalstorage.documents" -> {
                        val parts = docId.split(":")
                        if ("primary".equals(parts[0], ignoreCase = true)) {
                            "${Environment.getExternalStorageDirectory()}/${parts[1]}"
                        } else null
                    }
                    "com.android.providers.downloads.documents" -> {
                        val contentUri = ContentUris.withAppendedId(
                            Uri.parse("content://downloads/public_downloads"),
                            docId.toLong(),
                        )
                        getDataColumn(context, contentUri, null, null)
                    }
                    "com.android.providers.media.documents" -> {
                        val parts = docId.split(":")
                        val contentUri = when (parts[0]) {
                            "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                            "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                            "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                            else -> null
                        }
                        getDataColumn(context, contentUri, "_id=?", arrayOf(parts[1]))
                    }
                    else -> null
                }
            }
            "content".equals(uri.scheme, ignoreCase = true) -> getDataColumn(context, uri, null, null)
            "file".equals(uri.scheme, ignoreCase = true) -> uri.path
            else -> null
        }
    }

    private fun getDataColumn(
        context: Context,
        uri: Uri?,
        selection: String?,
        selectionArgs: Array<String>?,
    ): String? {
        if (uri == null) return null
        context.contentResolver.query(uri, arrayOf("_data"), selection, selectionArgs, null)?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(cursor.getColumnIndexOrThrow("_data"))
        }
        return null
    }
}
