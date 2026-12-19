package sp.phone.param

import android.os.Parcel
import android.os.Parcelable
import sp.phone.util.StringUtils
import java.io.UnsupportedEncodingException
import java.net.URLEncoder

open class PostParam : Parcelable {

    private var anonymous: Boolean = false

    private var attachments: StringBuilder? = null

    private var attachmentsCheck: StringBuilder? = null

    @get:Synchronized
    @set:Synchronized
    var authCode: String? = null

    var postAction: String? = null

    var postContent: String? = null

    var postFid: Int = 0

    var postPid: String? = null

    var postSubject: String? = null

    val postTid: String?

    var stid: String? = null

    constructor(tid: String?, subject: String?, content: String?) {
        postTid = tid
        postSubject = subject
        postContent = content
    }

    protected constructor(parcel: Parcel) {
        postPid = parcel.readString()
        postAction = parcel.readString()
        postFid = parcel.readInt()
        postTid = parcel.readString()
        postSubject = parcel.readString()
        postContent = parcel.readString()
        anonymous = parcel.readByte() != 0.toByte()
        authCode = parcel.readString()
        stid = parcel.readString()
    }

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeString(postPid)
        dest.writeString(postAction)
        dest.writeInt(postFid)
        dest.writeString(postTid)
        dest.writeString(postSubject)
        dest.writeString(postContent)
        dest.writeByte(if (anonymous) 1.toByte() else 0.toByte())
        dest.writeString(authCode)
        dest.writeString(stid)
    }

    override fun describeContents(): Int = 0

    fun setAnonymous(anonymous: Boolean) {
        this.anonymous = anonymous
    }

    override fun toString(): String {
        val builder = StringBuilder("step=2")
        builder.append("&post_content=").append(StringUtils.encodeUrl(postContent.orEmpty(), "GBK"))
        postPid?.let { builder.append("&pid=").append(it) }
        postTid?.let { builder.append("&tid=").append(it) }
        postAction?.let { builder.append("&action=").append(it) }
        postSubject?.let { builder.append("&post_subject=").append(StringUtils.encodeUrl(it, "GBK")) }
        if (postFid != 0) {
            builder.append("&fid=").append(postFid)
        }
        if (anonymous) {
            builder.append("&anony=1")
        }
        attachments?.let {
            builder.append("&attachments=").append(it).append("&attachments_check=").append(attachmentsCheck)
        }
        stid?.let { builder.append("&stid=").append(it) }
        return builder.toString()
    }

    fun appendAttachment(attachment: String?, attachmentCheck: String?) {
        try {
            if (attachments == null) {
                attachments = StringBuilder()
                attachmentsCheck = StringBuilder()
            }
            attachments?.append(URLEncoder.encode("\t", "GBK"))?.append(attachment)
            attachmentsCheck?.append(URLEncoder.encode("\t", "GBK"))?.append(attachmentCheck)
        } catch (e: UnsupportedEncodingException) {
            e.printStackTrace()
        }
    }

    companion object {
        const val ACTION_REPLY = "reply"
        const val EXTRA_REPLY_REFRESH_TID = "reply_refresh_tid"

        @JvmField
        val CREATOR: Parcelable.Creator<PostParam> = object : Parcelable.Creator<PostParam> {
            override fun createFromParcel(parcel: Parcel): PostParam = PostParam(parcel)

            override fun newArray(size: Int): Array<PostParam?> = arrayOfNulls(size)
        }
    }
}
