package gov.anzong.androidnga.core

import gov.anzong.androidnga.common.util.FileUtils
import gov.anzong.androidnga.core.corebuild.HtmlBuilders
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.decode.ForumDecoder

object HtmlStyleSheets {
    fun select(darkMode: Boolean, miuixStyle: Boolean = false): String = when {
        miuixStyle -> if (darkMode) "style_miuix_dark.css" else "style_miuix_light.css"
        else -> if (darkMode) "style_dark.css" else "style_light.css"
    }
}

object HtmlConvertFactory {
    private const val FALLBACK_HTML_TEMPLATE =
        "<!DOCTYPE html>\n<html>\n<head>\n    <meta charset=\"utf-8 \">\n</head>\n" +
            "<script type=\"text/javascript\" src=\"file:///android_asset/html/script.js\"></script>\n" +
            "<link rel='stylesheet' type='text/css' href='file:///android_asset/html/style.css'/>\n" +
            "<link rel='stylesheet' type='text/css' href='file:///android_asset/html/%s'/>\n" +
            "<body onload='javascript:modifyEmotionSize()'>%s</body>\n</html>"

    private val htmlTemplate: String by lazy {
        runCatching { FileUtils.readAssetToString("html/html_template.html") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: FALLBACK_HTML_TEMPLATE
    }

    fun convert(htmlData: HtmlData, images: MutableList<String>? = null): String {
        val builder = StringBuilder()
        when {
            htmlData.isInBackList -> builder.append("<h5>[屏蔽]</h5>")
            htmlData.alertInfo.isNullOrEmpty() && htmlData.rawData.isNullOrEmpty() -> builder.append("<h5>[隐藏]</h5>")
            else -> {
                if (!htmlData.subject.isNullOrEmpty()) {
                    builder.append("<div class='title'>").append(htmlData.subject).append("</div><br>")
                }
                val decoded = ForumDecoder.decode(htmlData.rawData, htmlData, images)
                builder.append(decoded.ifEmpty { htmlData.alertInfo.orEmpty() })
                HtmlBuilders.build(builder, htmlData, images)
            }
        }
        val style = HtmlStyleSheets.select(htmlData.isDarkMode, htmlData.isMiuixStyle)
        return String.format(htmlTemplate, style, builder.toString())
    }
}
