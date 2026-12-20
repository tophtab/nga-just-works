package gov.anzong.androidnga.core.corebuild

import gov.anzong.androidnga.core.data.AttachmentData
import gov.anzong.androidnga.core.data.HtmlData

/**
 * Created by Justwen on 2018/8/28.
 */
open class HtmlAttachmentBuilder : IHtmlBuild {

    override fun build(htmlData: HtmlData, images: MutableList<String>?): CharSequence {
        val attachmentList = htmlData.attachmentList
        if (attachmentList.isNullOrEmpty()) {
            return ""
        }
        var ret = StringBuilder()
        if (htmlData.isMiuixStyle) {
            // Miuix: a small summary-style label and the frame of a quote block (style_miuix_*.css).
            ret.append("<div class='attach-title'>附件</div>")
            ret.append("<table class='attach'>")
        } else {
            ret.append("<br/><br/>附件<hr/><br/>")
            if (htmlData.isDarkMode) {
                ret.append("<table style='border:1px solid #b9986e;padding:10px;color:#6b2d25;font-size:10'>")
            } else {
                ret.append("<table style='border:1px solid #b9986e;padding:10px;color:#6b2d25;font-size:10'>")
            }
        }
        ret.append("<tbody>")
        var attachmentCount = 0
        var imageAttachmentCount = 0
        val attachmentsPrefix = htmlData.attachmentsPrefix

        for (attach in attachmentList) {
            val attachUrl = attach.attachUrl
            if (attachUrl != null && attachUrl.contains("mp3")) {
                ret = buildAudioAttachment(ret, attach, attachmentsPrefix)
            } else if (attachUrl != null && attachUrl.contains("mp4")) {
                ret = buildVideoAttachment(ret, attach, attachmentsPrefix)
            } else {
                imageAttachmentCount++
                buildImageAttachment(ret, attach, imageAttachmentCount, images, attachmentsPrefix)
            }
            attachmentCount++
        }

        if (imageAttachmentCount > 0) {
            ret.append("<script> function displayImg(a,b){ document.getElementById('img'+a).src=b; document.getElementById('show' + a).style.display='none'; } </script>")
        }
        ret.append("</tbody></table>")
        return if (attachmentCount == 0) {
            ""
        } else {
            ret
        }
    }

    companion object {
        private fun buildAudioAttachment(
            ret: StringBuilder,
            attachment: AttachmentData,
            attachmentsPrefix: String?,
        ): StringBuilder {
            val url = attachment.attachUrl
            ret.append("<tr><td><a href='")
                .append(attachmentsPrefix)
                .append("/")
                .append(url)
                .append("'>")
                .append("nga_audio.mp3</a>")
                .append("</td></tr>")
            return ret
        }

        private fun buildVideoAttachment(
            ret: StringBuilder,
            attachment: AttachmentData,
            attachmentsPrefix: String?,
        ): StringBuilder {
            val url = attachment.attachUrl
            ret.append("<tr><td><a href='")
                .append(attachmentsPrefix)
                .append("/")
                .append(url)
                .append("'>")
                .append("nga_video.mp4</a>")
                .append("</td></tr>")
            return ret
        }

        private fun buildImageAttachment(
            ret: StringBuilder,
            attachment: AttachmentData,
            index: Int,
            imageUrls: MutableList<String>?,
            attachmentsPrefix: String?,
        ): StringBuilder {
            val attachUrl = "$attachmentsPrefix/${attachment.attachUrl}"
            var attachUrlThumb = attachUrl
            val indexStr = index.toString()
            if ("1" == attachment.thumb) {
                attachUrlThumb = "$attachUrlThumb.thumb.jpg"
            }
            ret.append("<tr><td>")
                .append(
                    String.format(
                        "<button id='show%s' class='attach-show' type='button' onclick='displayImg(%s,\"%s\")'>点击显示附件</button>",
                        indexStr,
                        indexStr,
                        attachUrlThumb,
                    ),
                )
                .append(String.format("<a href=%s>", attachUrl))
                .append(String.format("<img style='max-width:100%%'; id='img%s'/>", indexStr))
                .append("</a></td></tr>")
            if (imageUrls != null && !imageUrls.contains(attachUrl)) {
                imageUrls.add(attachUrl)
            }
            return ret
        }
    }
}
