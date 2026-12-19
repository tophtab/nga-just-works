package sp.phone.util

import android.content.Context
import android.text.TextUtils
import androidx.annotation.ColorInt
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.decode.ForumDecoder
import sp.phone.common.PhoneConfiguration
import sp.phone.http.bean.Attachment
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.theme.ThemeManager

/**
 * Created by liuboyu on 16/6/30.
 */
object HtmlUtils {

    private const val TAG_IGNORE_CASE = "(?i)"
    private const val TAG_END_DIV = "</div>"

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

    @JvmStatic
    fun initStaticStrings(activity: Context) {
        hide = activity.getString(R.string.hide)
        blacklistban = activity.getString(R.string.blacklistban)
        legend = activity.getString(R.string.legend)
        attachment = activity.getString(R.string.attachment)
        comment = activity.getString(R.string.comment)
        sig = activity.getString(R.string.sig)
    }

    @JvmStatic
    fun convertWebColor(@ColorInt color: Int): String =
        String.format("#%06x", color and 0xFFFFFF)

    private fun buildHeader(row: ThreadRowInfo?, fgColorStr: String?): String {
        if (row == null || (StringUtils.isEmpty(row.subject) && !row.getISANONYMOUS())) {
            return ""
        }
        val sb = StringBuilder()
        sb.append("<h4 style='color:").append(fgColorStr).append("' >")
        if (!StringUtils.isEmpty(row.subject)) {
            sb.append(row.subject)
        }
        if (row.getISANONYMOUS()) {
            sb.append("<font style='color:#D00;font-weight: bold;'>").append("[匿名]").append("</font>")
        }
        sb.append("</h4>")
        return sb.toString()
    }

    @JvmStatic
    fun convertToHtmlText(
        row: ThreadRowInfo,
        showImage: Boolean,
        imageQuality: Int,
        fgColorStr: String?,
        context: Context?,
    ): String {
        if (StringUtils.isEmpty(hide) && context != null) {
            initStaticStrings(context)
        }

        val imageUrls = ArrayList<String>()
        var ngaHtml = ForumDecoder.decode(
            row.content,
            HtmlData.create(row.content, Utils.getNGAHost()),
            imageUrls,
        )
        if (row.get_isInBlackList()) {
            ngaHtml = "<HTML> <HEAD><META http-equiv=Content-Type content= \"text/html; charset=utf-8 \">" +
                "<body '>" +
                "<font color='red' size='2'>[$blacklistban]</font></font></body>"
        } else {
            if (StringUtils.isEmpty(ngaHtml)) {
                ngaHtml = row.alterinfo
            }
            if (StringUtils.isEmpty(ngaHtml)) {
                ngaHtml = "<font color='red'>[$hide]</font>"
            }
            ngaHtml = ngaHtml +
                buildComment(row, fgColorStr, showImage, imageQuality) +
                buildAttachment(row, showImage, imageQuality, imageUrls) +
                buildSignature(row, showImage, imageQuality) +
                buildVote(row)
            ngaHtml = "<HTML> <HEAD><META http-equiv=Content-Type content= \"text/html; charset=utf-8 \">" +
                buildHeader(row, fgColorStr) +
                "<body style=word-break:break-all; '>" +
                "<font color='#$fgColorStr' size='2'>$ngaHtml</font>" +
                "<script type=\"text/javascript\" src=\"file:///android_asset/html/script.js\"></script>" +
                "</body>"
        }
        row.imageUrls.addAll(imageUrls)
        return ngaHtml
    }

    private fun buildAttachment(
        row: ThreadRowInfo?,
        showImage: Boolean,
        imageQuality: Int,
        imageUrls: MutableList<String>,
    ): String {
        val attachs = row?.attachs
        if (attachs == null || attachs.isEmpty()) {
            return ""
        }
        var ret = StringBuilder()
        val theme = ThemeManager.getInstance()
        ret.append("<br/><br/>").append(attachment).append("<hr/><br/>")
        if (theme.isNightMode()) {
            ret.append("<table style='border:1px solid #b9986e;padding:10px;color:#6b2d25;font-size:10'>")
        } else {
            ret.append("<table style='border:1px solid #b9986e;padding:10px;color:#6b2d25;font-size:10'>")
        }
        ret.append("<tbody>")
        var attachmentCount = 0
        var imageAttachmentCount = 0
        for (entry in attachs.entries) {
            val value = entry.value ?: continue
            val attachUrl = value.attachurl
            if (attachUrl != null && attachUrl.contains("mp3")) {
                ret = buildAudioAttachment(ret, value)
            } else if (attachUrl != null && attachUrl.contains("mp4")) {
                ret = buildVideoAttachment(ret, value)
            } else {
                imageAttachmentCount++
                buildImageAttachment(ret, value, imageAttachmentCount, imageUrls)
            }
            attachmentCount++
        }
        if (imageAttachmentCount > 0) {
            ret.append("<script> function displayImg(a,b){ document.getElementById('img'+a).src=b; document.getElementById('show' + a).style.display='none'; } </script>")
        }
        ret.append("</tbody></table>")
        return if (attachmentCount == 0) "" else ret.toString()
    }

    private fun buildAudioAttachment(ret: StringBuilder, attachment: Attachment): StringBuilder {
        val url = attachment.attachurl
        ret.append("<tr><td><a href='")
            .append(NgaImageHost.attachmentsPrefix())
            .append("/")
            .append(url)
            .append("'>")
            .append("nga_audio.mp3</a>")
            .append("</td></tr>")
        return ret
    }

    private fun buildVideoAttachment(ret: StringBuilder, attachment: Attachment): StringBuilder {
        val url = attachment.attachurl
        ret.append("<tr><td><a href='")
            .append(NgaImageHost.attachmentsPrefix())
            .append("/")
            .append(url)
            .append("'>")
            .append("nga_video.mp4</a>")
            .append("</td></tr>")
        return ret
    }

    private fun buildImageAttachment(
        ret: StringBuilder,
        attachment: Attachment,
        index: Int,
        imageUrls: MutableList<String>,
    ): StringBuilder {
        val attachUrl = "${NgaImageHost.attachmentsPrefix()}/${attachment.attachurl}"
        var attachUrlThumb = attachUrl
        val indexStr = index.toString()
        if ("1" == attachment.thumb) {
            attachUrlThumb = "$attachUrlThumb.thumb.jpg"
        }
        ret.append("<tr><td>")
            .append(
                String.format(
                    "<button id='show%s' type='button' onclick='displayImg(%s,\"%s\")'>点击显示附件</button>",
                    indexStr,
                    indexStr,
                    attachUrlThumb,
                ),
            )
            .append(String.format("<a href=%s>", attachUrl))
            .append(String.format("<img style='max-width:100%%'; id='img%s'/>", indexStr))
            .append("</a></td></tr>")
        if (!imageUrls.contains(attachUrl)) {
            imageUrls.add(attachUrl)
        }
        return ret
    }

    private fun buildComment(
        row: ThreadRowInfo?,
        fgColor: String?,
        showImage: Boolean,
        imageQuality: Int,
    ): StringBuilder {
        val ret = StringBuilder()
        val comments = row?.comments
        if (comments == null || comments.isEmpty()) {
            return ret
        }
        ret.append(
            String.format(
                "<br/><br/>%s<hr/><br/><table border='1px' cellpadding='10px' style='table-layout:fixed;word-break:break-all;border-collapse:collapse; color:%s'>",
                comment,
                fgColor,
            ),
        )
        for (item in comments) {
            val author = item.author
            var avatarUrl = FunctionUtils.parseAvatarUrl(item.js_escap_avatar)
            if (!showImage || TextUtils.isEmpty(avatarUrl)) {
                avatarUrl = "file:///android_asset/default_avatar.png"
            }
            var content = item.content.orEmpty()
            val end = content.indexOf("[/b]")
            val time = "(${item.postdate})"
            content = content.substring(end + 4)
            content = ForumDecoder.decode(content, HtmlData.create(content, Utils.getNGAHost()))
            ret.append(
                String.format(
                    "<tr><td width='10%%'> <img src='%s' align='absmiddle' style='max-width:32;' />  <span style='font-weight:bold'>%s %s</span>%s</td></tr>",
                    avatarUrl,
                    author,
                    time,
                    content,
                ),
            )
        }
        ret.append("</table>")
        return ret
    }

    private fun buildSignature(
        row: ThreadRowInfo?,
        showImage: Boolean,
        imageQuality: Int,
    ): String {
        val signature = row?.signature
        if (signature.isNullOrEmpty() || !PhoneConfiguration.getInstance().isShowSignature()) {
            return ""
        }
        return "<br/></br>" +
            sig +
            "<hr/><br/>" +
            StringUtils.decodeForumTag(signature, showImage, imageQuality, null)
    }

    private fun buildVote(row: ThreadRowInfo?): String {
        if (row == null || StringUtils.isEmpty(row.vote)) {
            return ""
        }
        return "<br/><hr/>本楼有投票/投注内容,长按本楼在菜单中点击投票/投注按钮"
    }
}
