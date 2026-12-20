package gov.anzong.androidnga.core

import android.text.TextUtils
import gov.anzong.androidnga.common.util.FileUtils
import gov.anzong.androidnga.core.corebuild.HtmlBuilder
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.decode.ForumDecoder

object HtmlConvertFactory {

    @Volatile
    private var sHtmlTemplate: String? = null

    init {
        sHtmlTemplate = FileUtils.readAssetToString("html/html_template.html")
    }

    @JvmStatic
    fun convert(htmlData: HtmlData, images: MutableList<String>?): String {
        val builder = StringBuilder()

        if (htmlData.isInBackList) {
            builder.append("<h5>[屏蔽]</h5>")
        } else if (TextUtils.isEmpty(htmlData.alertInfo) && TextUtils.isEmpty(htmlData.rawData)) {
            builder.append("<h5>[隐藏]</h5>")
        } else {
            if (!TextUtils.isEmpty(htmlData.subject)) {
                builder.append(String.format("<div class='title'>%s</div><br>", htmlData.subject))
            }
            var ngaHtml = ForumDecoder.decode(htmlData.rawData, htmlData, images)
            if (TextUtils.isEmpty(ngaHtml)) {
                ngaHtml = htmlData.alertInfo
            }
            builder.append(ngaHtml)
            HtmlBuilder.build(builder, htmlData, images)
        }

        val html = builder.toString()
        val style = HtmlStyleSheets.select(htmlData.isDarkMode, htmlData.isMiuixStyle)
        return String.format(sHtmlTemplate!!, style, html)
    }
}
