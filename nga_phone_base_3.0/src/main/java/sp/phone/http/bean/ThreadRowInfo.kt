package sp.phone.http.bean

import com.alibaba.fastjson2.annotation.JSONField
import gov.anzong.androidnga.common.base.JavaBean
import sp.phone.mvp.model.thread.ArticleRowPresentation

/**
 * 每一行的内容
 */
class ThreadRowInfo : JavaBean {

    @JvmField
    var tid: Int = 0

    @JvmField
    var fid: Int = 0

    @JvmField
    var author: String? = null // user name

    @JvmField
    var authorid: Int = 0

    @JvmField
    var subject: String? = null

    @JvmField
    var vote: String? = null

    @JvmField
    var postdate: String? = null

    @JvmField
    var pid: Int = 0

    @JvmField
    var isanonymous: Boolean = false

    @JvmField
    var alterinfo: String? = null // something like "edited by ..."

    @JvmField
    var content: String? = null

    @JvmField
    var lou: Int = 0

    @JvmField
    var attachs: MutableMap<String, Attachment?>? = null

    @JvmField
    var level: String? = null

    @JvmField
    var yz: String? = null // negative integer if user is nuked

    @JvmField
    var js_escap_avatar: String? = null // avatar url

    @JvmField
    var muteTime: String? = null

    @JvmField
    var aurvrc: Int = 0 // prestige

    @JvmField
    var signature: String? = null

    @JvmField
    var comments: MutableList<ThreadRowInfo>? = null

    @JvmField
    var hotReplies: MutableList<String>? = null // 热门回复

    @JvmField
    @field:JSONField(alternateNames = ["_isInBlackList", "_IsInBlackList"])
    var isInBlackList: Boolean = false

    @JvmField
    var mFormattedHtmlData: String? = null

    @JvmField
    var from_client: String? = null

    @JvmField
    var from_client_model: String? = null

    @JvmField
    var mMuted: Boolean = false

    @JvmField
    var mPostCount: String? = null

    @JvmField
    var mReputation: Float = 0f

    @JvmField
    var mMemberGroup: String? = null

    @JvmField
    var mImageUrlList: MutableList<String> = ArrayList()

    @JvmField
    var score: Int = 0

    /** The current user's vote on this floor in this session (LikeTask.STATE_*); read.php does not report it. */
    // Session-only UI state: kept out of JSON like ThreadData's derived fields.
    @Transient
    @field:JSONField(serialize = false, deserialize = false)
    @get:JSONField(serialize = false, deserialize = false)
    @set:JSONField(serialize = false, deserialize = false)
    var voteState: Int = 0

    var presentation: ArticleRowPresentation? = null

    val imageUrls: MutableList<String>
        get() = mImageUrlList

    var fromClient: String?
        get() = from_client
        set(value) {
            from_client = value
        }

    var fromClientModel: String?
        get() = from_client_model
        set(value) {
            from_client_model = value
        }

    var formattedHtmlData: String?
        get() = mFormattedHtmlData
        set(value) {
            mFormattedHtmlData = value
        }

    @get:JSONField(name = "muted")
    @set:JSONField(name = "muted")
    var isMuted: Boolean
        get() = mMuted
        set(value) {
            mMuted = value
        }

    var postCount: String?
        get() = mPostCount
        set(value) {
            mPostCount = value
        }

    var reputation: Float
        get() = mReputation
        set(value) {
            mReputation = value
        }

    var memberGroup: String?
        get() = mMemberGroup
        set(value) {
            mMemberGroup = value
        }

    fun addImageUrl(url: String) {
        mImageUrlList.add(url)
    }

    fun getScore(): Int = score

    fun setScore(score: Int) {
        this.score = score
    }

    fun set_IsInBlackList(isin: Boolean) {
        this.isInBlackList = isin
    }

    fun get_isInBlackList(): Boolean = isInBlackList

    fun getAttachs(): MutableMap<String, Attachment?>? = attachs

    fun setAttachs(attachs: MutableMap<String, Attachment?>?) {
        this.attachs = attachs
    }

    fun getSignature(): String? = signature

    fun setSignature(signature: String?) {
        this.signature = signature
    }

    fun getJs_escap_avatar(): String? = js_escap_avatar

    fun setJs_escap_avatar(js_escap_avatar: String?) {
        this.js_escap_avatar = js_escap_avatar
    }

    fun getAlterinfo(): String? = alterinfo

    fun setAlterinfo(alterinfo: String?) {
        this.alterinfo = alterinfo
    }

    fun getISANONYMOUS(): Boolean = isanonymous

    fun setISANONYMOUS(isanonymous: Boolean) {
        this.isanonymous = isanonymous
    }

    fun getLou(): Int = lou

    fun setLou(lou: Int) {
        this.lou = lou
    }

    fun getTid(): Int = tid

    fun setTid(tid: Int) {
        this.tid = tid
    }

    fun getAuthorid(): Int = authorid

    fun setAuthorid(authorid: Int) {
        this.authorid = authorid
    }

    fun getPid(): Int = pid

    fun setPid(pid: Int) {
        this.pid = pid
    }

    fun getFid(): Int = fid

    fun getSubject(): String? = subject

    fun setSubject(subject: String?) {
        this.subject = subject
    }

    fun getVote(): String? = vote

    fun setVote(vote: String?) {
        this.vote = vote
    }

    fun getPostdate(): String? = postdate

    fun setPostdate(postdate: String?) {
        this.postdate = postdate
    }

    fun getAuthor(): String? = author

    fun setAuthor(author: String?) {
        this.author = author
    }

    fun getContent(): String? = content

    fun setContent(content: String?) {
        this.content = content
    }

    fun getComments(): MutableList<ThreadRowInfo>? = comments

    fun setComments(comments: MutableList<ThreadRowInfo>?) {
        this.comments = comments
    }

    fun getLevel(): String? = level

    fun setLevel(level: String?) {
        this.level = level
    }

    fun getAurvrc(): Int = aurvrc

    fun setAurvrc(aurvrc: Int) {
        this.aurvrc = aurvrc
    }

    fun getYz(): String? = yz

    fun setYz(yz: String?) {
        this.yz = yz
    }

    fun getMuteTime(): String? = muteTime

    fun setMuteTime(muteTime: String?) {
        this.muteTime = muteTime
    }
}
