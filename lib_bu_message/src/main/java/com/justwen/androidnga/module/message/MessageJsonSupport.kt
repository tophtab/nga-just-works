package com.justwen.androidnga.module.message

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import com.justwen.androidnga.base.network.ApiError
import com.justwen.androidnga.base.network.ApiResult
import com.justwen.androidnga.base.network.BusinessException
import gov.anzong.androidnga.base.util.StringUtils

internal class MalformedMessageRowException(rowPrefix: String, key: String) :
    IllegalArgumentException("$rowPrefix$key is not an object")

/**
 * Shared `fastjson2` envelope unwrapping, sequential numeric-key row iteration and
 * timestamp formatting for the private-message parsers.
 *
 * Raw JS-wrapper stripping and token repair stay in [LegacyMessageJson]; this object
 * handles the structured JSON layer above it so list, detail and send parsers cannot drift.
 */
internal object MessageJsonSupport {

    const val RELOGIN_MESSAGE = "请重新登录"

    fun parseDataEnvelope(json: String, defaultErrorMessage: String = RELOGIN_MESSAGE): ApiResult<JSONObject> {
        val root = try {
            JSON.parseObject(json)
        } catch (e: Exception) {
            return ApiResult.failure(e)
        } ?: return ApiResult.failure(ApiError.Unexpected(IllegalStateException("empty payload")))

        val data = root.get("data") as? JSONObject
        if (data != null) return ApiResult.success(data)
        val message = (root.get("error") as? JSONObject)?.getString("0")?.takeIf { it.isNotEmpty() }
            ?: defaultErrorMessage
        return ApiResult.failure(BusinessException(message = message))
    }

    fun parsePageObject(json: String, defaultErrorMessage: String = RELOGIN_MESSAGE): ApiResult<JSONObject> =
        when (val dataResult = parseDataEnvelope(json, defaultErrorMessage)) {
            is ApiResult.Failure -> dataResult
            is ApiResult.Success -> (dataResult.data.get("0") as? JSONObject)
                ?.let { ApiResult.success(it) }
                ?: ApiResult.failure(BusinessException(message = defaultErrorMessage))
        }

    fun objectOrNull(container: JSONObject, key: String, rowPrefix: String): JSONObject? {
        if (!container.containsKey(key)) return null
        return container.get(key) as? JSONObject ?: throw MalformedMessageRowException(rowPrefix, key)
    }

    inline fun <T> mapSequentialRows(
        container: JSONObject,
        rowPrefix: String,
        transform: (index: Int, row: JSONObject) -> T,
    ): List<T> {
        val entries = ArrayList<T>()
        var index = 0
        while (true) {
            val row = objectOrNull(container, index.toString(), rowPrefix) ?: break
            entries.add(transform(index, row))
            index++
        }
        return entries
    }

    inline fun <T> parseRows(block: () -> List<T>): ApiResult<List<T>> = try {
        ApiResult.success(block())
    } catch (error: MalformedMessageRowException) {
        ApiResult.failure(ApiError.JsonParse(error.message, error))
    }

    fun formatMessageTime(seconds: Int): String =
        if (seconds > 0) StringUtils.timeStamp2Date1(seconds.toString()) else ""
}
