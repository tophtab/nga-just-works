package gov.anzong.androidnga.core.data

import gov.anzong.androidnga.common.util.NgaImageHost

open class HtmlData(var rawData: String?) : Cloneable {

    @JvmField
    var uid: String? = null

    @JvmField
    var pid: String? = null

    @JvmField
    var tid: String? = null

    var isInBackList: Boolean = false

    var isDarkMode: Boolean = false

    /** Rendered for the Miuix appearance (Miuix quote style). */
    var isMiuixStyle: Boolean = false

    var subject: String? = null

    var alertInfo: String? = null

    var textSize: Int = 0
        set(value) {
            field = value
            tableTextSize = (value * 0.9).toInt()
        }

    var emotionSize: Int = 0

    var tableTextSize: Int = 0
        private set

    var isShowImage: Boolean = true

    var vote: String? = null

    var signature: String? = null

    private var mNGAHost: String? = null

    private var mAttachmentsPrefix: String? = null

    var commentList: List<CommentData>? = null

    var attachmentList: List<AttachmentData>? = null

    fun getNGAHost(): String? = mNGAHost

    fun setNGAHost(NGAHost: String?) {
        mNGAHost = NGAHost
    }

    /**
     * 当前渲染上下文的完整附件前缀。未显式设置时走无页面上下文的安全解析结果。
     */
    @set:JvmName("_setAttachmentsPrefix")
    var attachmentsPrefix: String?
        get() = if (mAttachmentsPrefix.isNullOrEmpty()) {
            NgaImageHost.attachmentsPrefix()
        } else {
            mAttachmentsPrefix
        }
        set(value) {
            mAttachmentsPrefix = value
        }

    fun setAttachmentsPrefix(attachmentsPrefix: String?) {
        mAttachmentsPrefix = attachmentsPrefix
    }

    companion object {
        @JvmStatic
        fun create(rawData: String?, host: String?): HtmlData {
            val htmlData = HtmlData(rawData)
            htmlData.setNGAHost(host)
            return htmlData
        }
    }
}
