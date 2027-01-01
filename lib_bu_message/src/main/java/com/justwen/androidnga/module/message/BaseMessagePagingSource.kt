package com.justwen.androidnga.module.message

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.justwen.androidnga.base.network.ApiResult
import com.justwen.androidnga.base.network.apiSafeCall

internal const val MESSAGE_PAGE_SIZE = 20

internal data class MessagePage<T>(val entries: List<T>, val nextPage: Int)

/**
 * Shared paging skeleton for private-message endpoints (`MESSAGE.LIST` and `MESSAGE.READ`).
 *
 * The constructor and template hooks stay `internal` so subclasses outside `lib_bu_message`
 * cannot extend it while the public paging sources in this module preserve their contract.
 */
abstract class BaseMessagePagingSource<T : Any> internal constructor(
    private val request: MessageGetRequest,
) : PagingSource<Int, T>() {

    internal abstract val act: String
    internal open fun extraParams(): Map<String, String> = emptyMap()
    internal abstract fun parsePage(raw: String, page: Int): ApiResult<MessagePage<T>>

    override fun getRefreshKey(state: PagingState<Int, T>): Int? = null

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> {
        val page = params.key ?: 1
        val query = buildMap {
            put("__lib", "message")
            put("__act", "message")
            put("act", act)
            put("lite", "js")
            putAll(extraParams())
            put("page", page.toString())
        }
        var nextKey: Int? = null

        val result = apiSafeCall(
            request = { request(query) },
            parse = { raw ->
                when (val parsed = parsePage(raw, page)) {
                    is ApiResult.Success -> {
                        val entries = parsed.data.entries
                        // A parsed empty page is an empty success, not an expired login.
                        // Stop on empty pages even if the server still advertises a next page.
                        nextKey = if (entries.isNotEmpty() && parsed.data.nextPage > 0) page + 1 else null
                        ApiResult.success(entries)
                    }
                    is ApiResult.Failure -> parsed
                }
            },
        )

        return when (result) {
            is ApiResult.Success -> LoadResult.Page(result.data, previousKey(page), nextKey)
            is ApiResult.Failure -> LoadResult.Error(result.error.cause)
        }
    }

    private fun previousKey(page: Int): Int? = if (page > 1) page - 1 else null
}
