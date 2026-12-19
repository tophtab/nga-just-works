package sp.phone.mvp.model.convert

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.core.HtmlConvertFactory
import gov.anzong.androidnga.core.data.AttachmentData
import gov.anzong.androidnga.core.data.CommentData
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.thread.ReadDecodeMode
import gov.anzong.androidnga.core.thread.ReadShapeProblem
import gov.anzong.androidnga.core.thread.ReadThreadDecodeResult
import gov.anzong.androidnga.core.thread.ReadThreadWireDecoder
import sp.phone.common.PhoneConfiguration
import sp.phone.common.UserManagerImpl
import sp.phone.http.bean.Attachment
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleBlacklist
import sp.phone.mvp.model.thread.ArticleErrors
import sp.phone.mvp.model.thread.ArticleFailure
import sp.phone.mvp.model.thread.ArticleFailureKind
import sp.phone.mvp.model.thread.ArticleRowRenderer
import sp.phone.mvp.model.thread.ArticleSourceText
import sp.phone.theme.ThemeManager
import sp.phone.util.FunctionUtils

/**
 * Created by Justwen on 2017/12/3.
 */
object ArticleConvertFactory {

    private val REGEX_JS_COMMENT = Regex("/\\*\\\$js\\\$\\*/")
    private val REGEX_PLUS_CONTENT = Regex("\"content\":\\+(\\d+),")
    private val REGEX_PLUS_SUBJECT = Regex("\"subject\":\\+(\\d+),")
    private val REGEX_LEADING_ZERO_CONTENT = Regex("\"content\":(0\\d+),")
    private val REGEX_LEADING_ZERO_SUBJECT = Regex("\"subject\":(0\\d+),")
    private val REGEX_LEADING_ZERO_AUTHOR = Regex("\"author\":(0\\d+),")
    private val REGEX_EMPTY_ALTERINFO = Regex("\"alterinfo\":\"\\[(\\w|\\s)+\\]\\s+\",")

    @JvmStatic
    fun getArticleInfo(js: String?): ThreadData? {
        return getArticleInfo(
            js,
            ArticleRowRenderer(::renderRow),
            ArticleBlacklist { uid -> UserManagerImpl.getInstance().checkBlackList(uid) },
        )
    }

    @JvmStatic
    fun getArticleInfo(
        js: String?,
        renderer: ArticleRowRenderer,
        blacklist: ArticleBlacklist,
    ): ThreadData? {
        return parseJsonThreadPage(js, renderer, blacklist, false)
    }

    @JvmStatic
    fun getScopedArticleInfo(
        js: String?,
        renderer: ArticleRowRenderer,
        blacklist: ArticleBlacklist,
    ): ThreadData? {
        return parseJsonThreadPage(js, renderer, blacklist, true)
    }

    private fun parseJsonThreadPage(
        js: String?,
        renderer: ArticleRowRenderer,
        blacklist: ArticleBlacklist,
        strict: Boolean,
    ): ThreadData? {
        if (js == null) {
            return null
        }
        val original = js
        var payload = js
        var data: ThreadData? = null
        try {
            if (strict) payload = ArticleErrors.bodyText(payload)
            if (payload.isEmpty()) {
                return null
            } else if (payload.contains("/*error fill content")) {
                payload = payload.substring(0, payload.indexOf("/*error fill content"))
            }

            payload = payload.replace(REGEX_JS_COMMENT, "")
                .replace(REGEX_PLUS_CONTENT, "\"content\":\"+\$1\",")
                .replace(REGEX_PLUS_SUBJECT, "\"subject\":\"+\$1\",")
                .replace(REGEX_LEADING_ZERO_CONTENT, "\"content\":\"\$1\",")
                .replace(REGEX_LEADING_ZERO_SUBJECT, "\"subject\":\"\$1\",")
                .replace(REGEX_LEADING_ZERO_AUTHOR, "\"author\":\"\$1\",")
                .replace(REGEX_EMPTY_ALTERINFO, "") // 部分页面打不开的问题

            val root = if (strict) ArticleErrors.json(payload) else JSON.parseObject(payload)
            val obj = root?.getJSONObject("data") ?: return null
            val fallbacks = ReadThreadBeanFallbacks.decode(obj, strict)
            val decoded = ReadThreadWireDecoder.decode(
                obj,
                if (strict) ReadDecodeMode.SCOPED else ReadDecodeMode.LEGACY,
                fallbacks.invalidRows,
            )
            when (decoded) {
                is ReadThreadDecodeResult.Failure -> {
                    if (strict) {
                        when (decoded.problem) {
                            ReadShapeProblem.ROW_MAP_OR_COUNT -> throw ArticleFailure(ArticleFailureKind.FORMAT)
                            ReadShapeProblem.INDEXED_ROW -> throw ArticleFailure(ArticleFailureKind.CONTENT)
                            ReadShapeProblem.UNREADABLE_VALUE -> return null
                        }
                    }
                    return null
                }
                is ReadThreadDecodeResult.Success -> {
                    data = ReadThreadLegacyMapper.map(
                        decoded.thread,
                        original,
                        strict,
                        renderer,
                        blacklist,
                        fallbacks,
                    )
                }
            }
        } catch (failure: ArticleFailure) {
            if (strict) throw failure
            return null
        } catch (_: Exception) {
            // Parser exceptions can contain source text. Keep them out of diagnostics.
            return null
        }
        return data
    }

    /** 从当前 THREAD.PAGE 的 data 中提取并解析页面级附件前缀。 */
    @JvmStatic
    fun resolveAttachmentsPrefix(data: JSONObject?): String {
        var serverAttachmentBaseView: String? = null
        if (data != null) {
            val globalValue = data["__GLOBAL"]
            if (globalValue is JSONObject) {
                val rawValue = globalValue["_ATTACH_BASE_VIEW"]
                if (rawValue is String) {
                    serverAttachmentBaseView = rawValue
                }
            }
        }
        return NgaImageHost.attachmentsPrefix(serverAttachmentBaseView)
    }

    /** Source-neutral rendering seam. Normal-only WP preprocessing stays above this boundary. */
    @JvmStatic
    fun renderRow(row: ThreadRowInfo, attachmentsPrefix: String?) {
        val imageUrls = ArrayList<String>()
        val ngaHtml = HtmlConvertFactory.convert(
            buildHtmlData(row, attachmentsPrefix),
            imageUrls,
        )
        row.imageUrls.clear()
        row.imageUrls.addAll(imageUrls)
        row.formattedHtmlData = ngaHtml
    }

    private fun buildHtmlData(row: ThreadRowInfo, attachmentsPrefix: String?): HtmlData {
        val htmlData = HtmlData(ArticleSourceText.renderBody(row))
        htmlData.attachmentsPrefix = attachmentsPrefix
        htmlData.alertInfo = row.alterinfo
        htmlData.isDarkMode = ThemeManager.getInstance().isNightMode()
        htmlData.isMiuixStyle = ThemeManager.getInstance().isMiuixStyle()
        htmlData.isInBackList = row.get_isInBlackList()
        htmlData.textSize = PhoneConfiguration.getInstance().topicContentSize
        htmlData.emotionSize = PhoneConfiguration.getInstance().emoticonSize
        htmlData.signature = if (PhoneConfiguration.getInstance().isShowSignature()) row.signature else null
        htmlData.vote = row.vote
        htmlData.subject = row.subject
        htmlData.isShowImage = PhoneConfiguration.getInstance().isImageLoadEnabled()
        htmlData.setNGAHost(Utils.getNGAHost())
        htmlData.pid = row.pid.toString()
        htmlData.tid = row.tid.toString()
        htmlData.uid = row.authorid.toString()
        val attachs = row.attachs
        if (attachs != null) {
            htmlData.attachmentList = buildAttachmentData(attachs)
        }
        val comments = row.comments
        if (comments != null) {
            htmlData.commentList = buildCommentData(comments)
        }
        return htmlData
    }

    /** Same projection for ordinary and App comments; does not require Android display settings. */
    @JvmStatic
    fun buildCommentData(source: List<ThreadRowInfo>?): MutableList<CommentData> {
        val comments = ArrayList<CommentData>()
        for (value in source!!) {
            val comment = CommentData()
            comment.author = value.author
            var body = ArticleSourceText.renderBody(value)
            val sourceBody = value.content
            // A display notice must not hide alterinfo when the source body is empty.
            if (sourceBody.isNullOrEmpty() && value.alterinfo != null) {
                body = if (body == null) value.alterinfo else body + value.alterinfo
            }
            comment.content = body
            comment.postTime = value.postdate
            comment.avatarUrl = FunctionUtils.parseAvatarUrl(value.js_escap_avatar)
            comments.add(comment)
        }
        return comments
    }

    /** Exact production rendering projection, exposed for host verification without theme/context setup. */
    @JvmStatic
    fun buildAttachmentData(source: Map<String, Attachment?>?): MutableList<AttachmentData> {
        val attachments = ArrayList<AttachmentData>()
        for (entry in source!!.entries) {
            val attachment = entry.value!!
            val data = AttachmentData()
            data.attachUrl = attachment.attachurl
            data.thumb = attachment.thumb
            attachments.add(data)
        }
        return attachments
    }
}
