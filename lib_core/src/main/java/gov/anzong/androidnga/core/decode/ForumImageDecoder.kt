package gov.anzong.androidnga.core.decode

import gov.anzong.androidnga.base.util.StringUtils
import gov.anzong.androidnga.common.util.EmoticonUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.decode.IForumDecoder.Companion.IGNORE_CASE_TAG
import java.util.regex.Pattern

/**
 * Created by Justwen on 2018/8/25.
 */
class ForumImageDecoder : IForumDecoder {

    private val mImageUrls: MutableList<String> = ArrayList()

    override fun decode(content: String?): String {
        return decode(content, null)
    }

    override fun decode(content: String?, htmlData: HtmlData?): String {
        if (content == null) return ""
        val attachmentsPrefix = if (htmlData == null) {
            NgaImageHost.attachmentsPrefix()
        } else {
            htmlData.attachmentsPrefix
        }
        // 老帖子正文里写死的旧图床地址，切常量救不回来，只能在这儿重写主机名。
        // 放在链的这一步是因为此时 [img] 的完整 URL 形式已定型，且表情已被上一步换成本地 asset。
        var result: String = NgaImageHost.normalizeLegacyHosts(content, attachmentsPrefix) ?: content

        val replace = String.format(REPLACE_IMG_NO_HTTP, attachmentsPrefix, "\$1")
        result = StringUtils.replaceAll(result, REGEX_IMG_NO_HTTP, replace)
        result = StringUtils.replaceAll(result, REGEX_IMG_WITH_HTTP, REPLACE_IMG_WITH_HTTP)
        result = StringUtils.replaceAll(result, "(http\\S+).gif.(thumb_s|medium|thumb|thumb_ss).jpg", "\$1.gif")
        result = StringUtils.replaceAll(
            result,
            "<a href='(http\\S+).(png|jpg).(thumb_s|medium|thumb|thumb_ss).jpg'",
            "<a href='\$1.\$2'",
        )

        val p = Pattern.compile(REGEX_IMG)
        val m = p.matcher(result)
        mImageUrls.clear()
        val showImage = htmlData == null || htmlData.isShowImage
        while (m.find()) {
            val s0 = m.group()
            var s1 = m.group(1) ?: continue
            val path = EmoticonUtils.getPathByURI(s1)
            if (path != null) {
                val newImgBlock = String.format(HTML_EMOTICON, path)
                result = result.replace(s0, newImgBlock)
                    // 移除可点击状态
                    .replace(String.format(HTML_IMG_LINK, s1), "")
            } else {
                if (!showImage) {
                    result = result.replace(s0, HTML_IMG_DEFAULT)
                }
                s1 = THUMB_IMAGE_PATTERN.matcher(s1).replaceFirst("\$1.\$2")
                mImageUrls.add(s1)
            }
        }
        return result
    }

    override fun getImageUrls(): List<String> {
        return mImageUrls
    }

    companion object {
        private const val HTML_EMOTICON = "<img class='emoticon' src='file:///android_asset/%s' >"

        private const val HTML_IMG_DEFAULT = "<img src='file:///android_asset/ic_offline_image.png' >"

        private const val HTML_IMG_LINK = "<a href='%s'>"

        private const val REGEX_IMG = IGNORE_CASE_TAG + "<img src='(http\\S+)'>"

        private const val REGEX_IMG_NO_HTTP = IGNORE_CASE_TAG + "\\[img]\\s*\\.(/[^\\[|\\]]+)\\s*\\[/img]"

        /** %1$s 是含协议的附件目录前缀（如 https://img.nga.cn/attachments），%2$s 是捕获到的路径。 */
        private const val REPLACE_IMG_NO_HTTP = "<a href='%1\$s%2\$s'><img src='%1\$s%2\$s'></a>"

        private const val REGEX_IMG_WITH_HTTP = IGNORE_CASE_TAG + "\\[img]\\s*(http[^\\[|\\]]+)\\s*\\[/img]"

        private const val REPLACE_IMG_WITH_HTTP = "<a href='\$1'><img src='\$1'></a>"

        private val THUMB_IMAGE_PATTERN = Pattern.compile("(http\\S+).(png|jpg).(thumb_s|medium|thumb|thumb_ss).jpg")
    }
}
