package sp.phone.http.bean

import com.alibaba.fastjson2.annotation.JSONField
import gov.anzong.androidnga.common.base.JavaBean
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.thread.ArticlePagingInfo

class ThreadData : JavaBean {

    var rowList: MutableList<ThreadRowInfo>? = null
    var threadInfo: ThreadPageInfo? = null
    var __ROWS: Int = 0

    /** Page the server actually rendered; 0 when the response did not report one. */
    // Response-derived paging coordinates, not part of the legacy serialized bean shape.
    @field:JSONField(serialize = false, deserialize = false)
    @get:JSONField(serialize = false, deserialize = false)
    @set:JSONField(serialize = false, deserialize = false)
    var __PAGE: Int = 0

    /** Rows per page the server actually rendered with; 0 when the response did not report one. */
    @field:JSONField(serialize = false, deserialize = false)
    @get:JSONField(serialize = false, deserialize = false)
    @set:JSONField(serialize = false, deserialize = false)
    var __R__ROWS_PAGE: Int = 0

    var rowNum: Int = 0
    var pagingInfo: ArticlePagingInfo? = null
    @field:JSONField(name = "contentComplete")
    @get:JSONField(name = "contentComplete")
    @set:JSONField(name = "contentComplete")
    var isContentComplete: Boolean = true

    /**
     * 从服务端获取的原始数据
     */
    var rawData: String? = null

    @field:JSONField(serialize = false, deserialize = false)
    @get:JSONField(serialize = false, deserialize = false)
    @set:JSONField(serialize = false, deserialize = false)
    var attachmentsPrefix: String? = null
}
