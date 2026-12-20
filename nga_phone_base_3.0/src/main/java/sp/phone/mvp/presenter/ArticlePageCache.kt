package sp.phone.mvp.presenter

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONException
import sp.phone.http.bean.ThreadData
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.thread.ArticleCacheEntry
import sp.phone.mvp.model.thread.ArticleQuery
import sp.phone.mvp.model.thread.ArticleSource
import sp.phone.param.ArticleListParam

/** Eligibility and metadata preparation for saving one full online thread page. */
object ArticlePageCache {

    @JvmStatic
    fun isCacheableContext(param: ArticleListParam?): Boolean {
        // The parent pager may not have a page yet; only its children are 1-based.
        return param != null &&
            param.tid > 0 &&
            param.pid == 0 &&
            param.authorId == 0 &&
            param.searchPost == 0 &&
            !param.loadCache
    }

    @JvmStatic
    fun prepare(param: ArticleListParam?, data: ThreadData?): ArticleListParam? {
        if (param == null ||
            !isCacheableContext(param) ||
            param.page < 1 ||
            data == null ||
            !data.isContentComplete ||
            isBlank(data.rawData) ||
            data.rowList.isNullOrEmpty()
        ) {
            return null
        }

        val paging = data.pagingInfo
        if (paging != null && (
                paging.query != ArticleQuery.from(param) ||
                    paging.resolvedTid != param.tid ||
                    paging.effectivePage != param.page ||
                    paging.generation != param.readerGeneration ||
                    (paging.owner == null && paging.source != ArticleSource.READ_PHP)
                )
        ) {
            return null
        }

        val loadedInfo = data.threadInfo
        if (loadedInfo != null && loadedInfo.tid != param.tid) {
            return null
        }

        var topicInfo = param.topicInfo
        if (isBlank(topicInfo)) {
            if (!isUsableDescription(loadedInfo, param.tid)) {
                return null
            }
            topicInfo = JSON.toJSONString(loadedInfo)
        } else {
            try {
                if (!isUsableDescription(JSON.parseObject(topicInfo, ThreadPageInfo::class.java), param.tid)) {
                    return null
                }
            } catch (_: JSONException) {
                return null
            }
        }

        // The model writes asynchronously; never lend it the live pager parameters.
        val cacheParam = param.clone() as? ArticleListParam
        if (cacheParam != null) {
            cacheParam.topicInfo = topicInfo
            cacheParam.cacheOwner = null
            cacheParam.cacheLayoutId = null
            if (paging != null && paging.owner != null) {
                try {
                    ArticleCacheEntry.forPaging(paging).applyTo(cacheParam)
                } catch (_: IllegalArgumentException) {
                    return null
                }
            }
        }
        return cacheParam
    }

    private fun isUsableDescription(info: ThreadPageInfo?, tid: Int): Boolean {
        return info != null && info.tid == tid && !isBlank(info.subject)
    }

    private fun isBlank(value: String?): Boolean {
        if (value == null) {
            return true
        }
        val trimmed = value.trim()
        var offset = 0
        while (offset < trimmed.length) {
            val codePoint = trimmed.codePointAt(offset)
            if (!Character.isWhitespace(codePoint) && !Character.isSpaceChar(codePoint)) {
                return false
            }
            offset += Character.charCount(codePoint)
        }
        return true
    }
}
