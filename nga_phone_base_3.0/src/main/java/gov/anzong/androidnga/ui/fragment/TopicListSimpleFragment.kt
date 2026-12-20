package gov.anzong.androidnga.ui.fragment

import android.os.Bundle
import android.text.TextUtils
import kotlinx.coroutines.flow.update
import sp.phone.util.StringUtils

/**
 * 提供了带ActionBar主题列表Fragment
 */
class TopicListSimpleFragment : TopicListBaseFragment() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val computedTitle = computeTitle()
        if (computedTitle != null) {
            setTitle(computedTitle)
        }
        configFlow.update {
            it.copy(
                title = computedTitle.orEmpty(),
                isReplyList = isReplyList,
                showTopBar = true,
            )
        }
    }

    private fun computeTitle(): String? {
        val param = mRequestParam ?: return null
        return when {
            !StringUtils.isEmpty(param.key) -> {
                if (param.content == 1) {
                    if (!StringUtils.isEmpty(param.fidGroup)) {
                        "搜索全站(包含正文):${param.key}"
                    } else {
                        "搜索(包含正文):${param.key}"
                    }
                } else {
                    if (!StringUtils.isEmpty(param.fidGroup)) {
                        "搜索全站:${param.key}"
                    } else {
                        "搜索:${param.key}"
                    }
                }
            }
            !StringUtils.isEmpty(param.author) -> {
                if (param.searchPost > 0) {
                    "搜索${param.author}的回复"
                } else {
                    "搜索${param.author}的主题"
                }
            }
            param.recommend == 1 -> "${param.title} - 精华区"
            param.twentyfour == 1 -> "${param.title} - 24小时热帖"
            !TextUtils.isEmpty(param.title) -> param.title
            else -> null
        }
    }
}
