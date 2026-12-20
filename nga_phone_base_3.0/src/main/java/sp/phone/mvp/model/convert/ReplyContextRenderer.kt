package sp.phone.mvp.model.convert

import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.decode.ForumDecoder
import sp.phone.common.PhoneConfiguration
import sp.phone.common.UserManagerImpl
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleErrors
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.mvp.model.thread.ArticleSourceText
import sp.phone.replycontext.ReplyContextBody
import sp.phone.replycontext.ReplyHeaderReference.Target
import sp.phone.theme.ThemeManager

/** Exact parent selection and the existing body decoder; no invented attribution/editable quote. */
object ReplyContextRenderer {

    @JvmStatic
    fun hasExactRow(page: ThreadData?, target: Target?): Boolean {
        if (!sameThread(page, target)) return false
        val rows = page!!.rowList ?: return false
        for (row in rows) {
            if (matches(page, row, target!!)) return true
        }
        return false
    }

    @JvmStatic
    fun find(page: ThreadData?, target: Target?): ThreadRowInfo? {
        if (!sameThread(page, target)) return null
        val rows = page!!.rowList ?: return null
        var found: ThreadRowInfo? = null
        var matches = 0
        for (row in rows) {
            if (matches(page, row, target!!)) {
                found = row
                matches++
            }
        }
        if (matches != 1 || found == null || !ArticleRowPresentation.isPost(found) ||
            (target!!.pid == 0 && (!ArticleRowPresentation.hasFloor(found) || found.lou != 0))
        ) {
            return null
        }
        return found
    }

    private fun sameThread(page: ThreadData?, target: Target?): Boolean {
        return page != null && target != null &&
            (page.pagingInfo == null || page.pagingInfo!!.resolvedTid == target.tid) &&
            (page.threadInfo == null || page.threadInfo!!.tid == target.tid)
    }

    private fun matches(page: ThreadData, row: ThreadRowInfo?, target: Target): Boolean {
        return row != null && (
            (row.tid == target.tid && row.pid == target.pid) ||
                (row.tid == 0 && row.pid == target.pid && (page.pagingInfo != null || page.threadInfo != null))
            )
    }

    @JvmStatic
    fun render(
        parentPage: ThreadData?,
        parent: ThreadRowInfo?,
        target: Target?,
    ): ReplyContextBody? {
        if (parent == null || find(parentPage, target) !== parent || !ArticleRowPresentation.hasSource(parent) ||
            parent.content?.trim { it <= ' ' }.isNullOrEmpty() || parent.get_isInBlackList() ||
            (parent.presentation != null && !parent.presentation!!.supplementalContentAvailable) ||
            (parent.authorid > 0 && UserManagerImpl.getInstance().checkBlackList(parent.authorid.toString()))
        ) {
            return null
        }
        // A display-only HtmlData uses the parent's own identity/attachments and normal decoder options.
        // No title/signature/comments/vote are projected as if they were this child's quote text.
        val data = HtmlData(ArticleSourceText.renderBody(parent))
        data.attachmentsPrefix = attachmentsPrefix(parentPage!!)
        data.isDarkMode = ThemeManager.getInstance().isNightMode()
        data.isMiuixStyle = ThemeManager.getInstance().isMiuixStyle()
        data.textSize = PhoneConfiguration.getInstance().topicContentSize
        data.emotionSize = PhoneConfiguration.getInstance().emoticonSize
        data.isShowImage = PhoneConfiguration.getInstance().isImageLoadEnabled()
        data.setNGAHost(Utils.getNGAHost())
        data.pid = parent.pid.toString()
        data.tid = target!!.tid.toString() // Exact row TID or explicitly validated response TID.
        data.uid = parent.authorid.toString()
        val attachs = parent.attachs
        if (attachs != null) {
            data.attachmentList = ArticleConvertFactory.buildAttachmentData(attachs)
        }
        val images = ArrayList<String>()
        val html = ForumDecoder.decode(data.rawData, data, images)
        if (html == null || html.trim { it <= ' ' }.isEmpty()) return null
        return ReplyContextBody(
            target,
            html,
            images,
            ContextUtils.getContext().getString(
                if (target.pid == 0) R.string.reply_context_topic_source else R.string.reply_context_parent_source,
            ),
        )
    }

    private fun attachmentsPrefix(parentPage: ThreadData): String {
        val rawData = parentPage.rawData
        if (rawData != null) {
            try {
                val root = ArticleErrors.json(rawData)
                val data = root.getJSONObject("data")
                return ArticleConvertFactory.resolveAttachmentsPrefix(data ?: root)
            } catch (_: RuntimeException) {
                /* No raw response/credential text in diagnostics. */
            }
        }
        return NgaImageHost.attachmentsPrefix(null)
    }
}
