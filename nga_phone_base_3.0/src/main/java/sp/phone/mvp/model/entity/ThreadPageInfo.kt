package sp.phone.mvp.model.entity

import com.alibaba.fastjson2.annotation.JSONField
import gov.anzong.androidnga.common.base.JavaBean
import sp.phone.mvp.model.thread.ArticleCacheEntry
import java.util.Objects

open class ThreadPageInfo : JavaBean {

    open var tid: Int = 0

    var author: String? = null

    var fid: Int = 0

    @get:JSONField(alternateNames = ["authorid"])
    @set:JSONField(alternateNames = ["authorid"])
    var authorId: Int = 0

    @get:JSONField(alternateNames = ["lastposter"])
    @set:JSONField(alternateNames = ["lastposter"])
    var lastPoster: String? = null

    var replies: Int = 0

    var subject: String? = null

    @get:JSONField(alternateNames = ["titlefont"])
    @set:JSONField(alternateNames = ["titlefont"])
    var titleFont: String? = null

    var type: Int = 0

    @get:JSONField(alternateNames = ["topic_misc"])
    @set:JSONField(alternateNames = ["topic_misc"])
    var topicMisc: String? = null

    var page: Int = 0

    var pid: Int = 0

    var position: Int = 0

    @field:JSONField(name = "anonymity")
    @get:JSONField(name = "anonymity")
    @set:JSONField(name = "anonymity")
    var isAnonymity: Boolean = false

    @get:JSONField(alternateNames = ["postdate"])
    @set:JSONField(alternateNames = ["postdate"])
    var postDate: Int = 0

    var replyInfo: ReplyInfo? = null

    /**
     * 是否是版面镜像
     */
    @field:JSONField(name = "mirrorBoard")
    @get:JSONField(name = "mirrorBoard")
    var isMirrorBoard: Boolean = false
        private set

    var board: String? = null
        set(value) {
            field = value
            isMirrorBoard = "版面镜像" == value
        }

    @Transient
    @get:JSONField(serialize = false, deserialize = false)
    @set:JSONField(serialize = false, deserialize = false)
    var cacheEntry: ArticleCacheEntry? = null

    class ReplyInfo : JavaBean {
        var pidStr: String? = null
        var content: String? = null
        var subject: String? = null
        var postDate: String? = null
        var authorId: String? = null
        var tidStr: String? = null
    }

    override fun equals(other: Any?): Boolean {
        return other is ThreadPageInfo &&
            tid == other.tid &&
            pid == other.pid &&
            Objects.equals(cacheEntry, other.cacheEntry)
    }

    override fun hashCode(): Int = Objects.hash(tid, pid, cacheEntry)

    override fun toString(): String = "tid = $tid  pid = $pid"
}
