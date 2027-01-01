package com.justwen.androidnga.module.message.list

import com.alibaba.fastjson2.JSONObject
import com.justwen.androidnga.base.network.ApiError
import com.justwen.androidnga.base.network.ApiResult
import com.justwen.androidnga.core.data.MessageListInfo
import com.justwen.androidnga.core.data.MessageThreadPageInfo
import com.justwen.androidnga.module.message.LegacyMessageJson
import com.justwen.androidnga.module.message.MessageJsonSupport

/**
 * Pure `MESSAGE.LIST` parser: raw response text in, typed page out.
 *
 * The wire shape and the JS/comment repairs are the legacy factory behavior; the model
 * is still the existing `MessageListInfo`, so paging coordinates keep their meaning.
 */
internal object MessageListParser {

    private const val ROW_PREFIX = "message list row "

    fun parse(raw: String?): ApiResult<MessageListInfo> {
        if (raw.isNullOrEmpty()) {
            return ApiResult.failure(ApiError.Unexpected(IllegalStateException("empty response")))
        }
        val page = when (val result = MessageJsonSupport.parsePageObject(LegacyMessageJson.clean(raw))) {
            is ApiResult.Success -> result.data
            is ApiResult.Failure -> return result
        }
        val entries = when (val result = MessageJsonSupport.parseRows { parseEntries(page) }) {
            is ApiResult.Success -> result.data
            is ApiResult.Failure -> return result
        }

        val info = MessageListInfo()
        info.set__nextPage(page.getIntValue("nextPage"))
        info.set__currentPage(page.getIntValue("currentPage"))
        info.set__rowsPerPage(page.getIntValue("rowsPerPage"))
        info.setMessageEntryList(entries)
        return ApiResult.success(info)
    }

    /**
     * Rows start at key `0` and continue while the next numeric key exists. This is the
     * old factory's indexing; `0` also holds the page coordinates.
     */
    private fun parseEntries(page: JSONObject): List<MessageThreadPageInfo> =
        MessageJsonSupport.mapSequentialRows(page, ROW_PREFIX) { _, row ->
            MessageThreadPageInfo().apply {
                mid = row.getIntValue("mid")
                posts = row.getIntValue("posts")
                subject = row.getString("subject")
                from_username = row.getString("from_username")
                last_from_username = row.getString("last_from_username")
                time = MessageJsonSupport.formatMessageTime(row.getIntValue("time"))
                lastTime = MessageJsonSupport.formatMessageTime(row.getIntValue("last_modify"))
            }
        }
}
