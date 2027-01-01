package com.justwen.androidnga.module.message.post

import com.justwen.androidnga.base.network.ApiResult
import com.justwen.androidnga.base.network.BusinessException
import com.justwen.androidnga.module.message.LegacyMessageJson
import com.justwen.androidnga.module.message.MessageJsonSupport

/**
 * Pure `MESSAGE.SEND` response parser.
 *
 * Success is still the server's legacy success text; anything else is a business
 * rejection with a readable reason instead of a bare throwable.
 */
internal object MessagePostParser {

    private const val GENERIC_FAILURE = "发送失败！"

    private val SUCCESS_TAGS = setOf("发送完毕 ...", " @提醒每24小时不能超过50个", "操作成功")

    fun parse(raw: String): ApiResult<String> {
        val data = when (val result = MessageJsonSupport.parseDataEnvelope(LegacyMessageJson.clean(raw), GENERIC_FAILURE)) {
            is ApiResult.Success -> result.data
            is ApiResult.Failure -> return result
        }

        val message = data.getString("0")
        return if (message != null && message in SUCCESS_TAGS) {
            ApiResult.success(message)
        } else {
            ApiResult.failure(BusinessException(message = GENERIC_FAILURE))
        }
    }
}
