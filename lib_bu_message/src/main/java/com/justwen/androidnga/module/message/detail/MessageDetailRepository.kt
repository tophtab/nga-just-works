package com.justwen.androidnga.module.message.detail

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.justwen.androidnga.base.network.ApiResult
import com.justwen.androidnga.core.data.MessageArticlePageInfo
import com.justwen.androidnga.module.message.BaseMessagePagingSource
import com.justwen.androidnga.module.message.MESSAGE_PAGE_SIZE
import com.justwen.androidnga.module.message.MessageGetRequest
import com.justwen.androidnga.module.message.MessagePage
import com.justwen.androidnga.module.message.defaultMessageGetRequest
import kotlinx.coroutines.flow.Flow

/**
 * `MESSAGE.READ` repository. It owns the request and paging shape only; the page title and
 * recipient are navigation state now, so there is no mutable process-wide field here.
 */
class MessageDetailRepository(
    private val request: MessageGetRequest = defaultMessageGetRequest,
) {

    fun messageDetailData(mid: String): Flow<PagingData<MessageArticlePageInfo>> = Pager(
        config = PagingConfig(MessageDetailPagingSource.PAGE_SIZE),
        pagingSourceFactory = { MessageDetailPagingSource(mid, request) },
    ).flow
}

class MessageDetailPagingSource(
    private val mid: String,
    request: MessageGetRequest = defaultMessageGetRequest,
) : BaseMessagePagingSource<MessageArticlePageInfo>(request) {

    override val act: String = "read"

    override fun extraParams(): Map<String, String> = mapOf("mid" to mid)

    override fun parsePage(raw: String, page: Int): ApiResult<MessagePage<MessageArticlePageInfo>> =
        when (val parsed = MessageDetailParser.parse(raw, page)) {
            is ApiResult.Success -> ApiResult.success(
                MessagePage(parsed.data.messageEntryList.orEmpty(), parsed.data.get__nextPage()),
            )
            is ApiResult.Failure -> parsed
        }

    companion object {
        const val PAGE_SIZE = MESSAGE_PAGE_SIZE
    }
}
