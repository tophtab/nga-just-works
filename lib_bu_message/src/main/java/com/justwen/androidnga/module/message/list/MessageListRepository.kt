package com.justwen.androidnga.module.message.list

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.justwen.androidnga.base.network.ApiResult
import com.justwen.androidnga.core.data.MessageThreadPageInfo
import com.justwen.androidnga.module.message.BaseMessagePagingSource
import com.justwen.androidnga.module.message.MESSAGE_PAGE_SIZE
import com.justwen.androidnga.module.message.MessageGetRequest
import com.justwen.androidnga.module.message.MessagePage
import com.justwen.androidnga.module.message.defaultMessageGetRequest
import kotlinx.coroutines.flow.Flow

/**
 * `MESSAGE.LIST` repository: builds the request and maps the parser result to paging.
 *
 * The transport is injectable so the paging source can be exercised on the JVM without
 * the Android-backed Retrofit singleton.
 */
class MessageListRepository(
    private val request: MessageGetRequest = defaultMessageGetRequest,
) {

    fun messageListData(): Flow<PagingData<MessageThreadPageInfo>> = Pager(
        config = PagingConfig(PAGE_SIZE),
        pagingSourceFactory = { MessageListPagingSource(request) },
    ).flow

    companion object {
        const val PAGE_SIZE = MESSAGE_PAGE_SIZE
    }
}

class MessageListPagingSource(
    request: MessageGetRequest = defaultMessageGetRequest,
) : BaseMessagePagingSource<MessageThreadPageInfo>(request) {

    override val act: String = "list"

    override fun parsePage(raw: String, page: Int): ApiResult<MessagePage<MessageThreadPageInfo>> =
        when (val parsed = MessageListParser.parse(raw)) {
            is ApiResult.Success -> ApiResult.success(
                MessagePage(parsed.data.messageEntryList.orEmpty(), parsed.data.get__nextPage()),
            )
            is ApiResult.Failure -> parsed
        }
}
