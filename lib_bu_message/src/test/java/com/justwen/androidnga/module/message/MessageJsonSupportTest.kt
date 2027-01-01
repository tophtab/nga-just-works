package com.justwen.androidnga.module.message

import com.alibaba.fastjson2.JSON
import com.justwen.androidnga.base.network.ApiError
import com.justwen.androidnga.base.network.ApiResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageJsonSupportTest {

    @Test
    fun parseDataEnvelopeHandlesEmptyPayloadMalformedJsonAndErrorFallbacks() {
        val emptyPayload = MessageJsonSupport.parseDataEnvelope("null") as ApiResult.Failure
        assertTrue(emptyPayload.error is ApiError.Unexpected)
        assertEquals("empty payload", emptyPayload.error.cause.message)

        val malformed = MessageJsonSupport.parseDataEnvelope("{") as ApiResult.Failure
        assertTrue(malformed.error is ApiError.JsonParse)

        val customError = MessageJsonSupport.parseDataEnvelope(
            """{"error":{"0":"denied"}}""",
            defaultErrorMessage = "fallback",
        ) as ApiResult.Failure
        assertEquals("denied", (customError.error as ApiError.Business).message)

        for (raw in listOf("""{"error":{"0":""}}""", "{}")) {
            val fallback = MessageJsonSupport.parseDataEnvelope(raw, defaultErrorMessage = "fallback") as ApiResult.Failure
            assertEquals("fallback", (fallback.error as ApiError.Business).message)
        }
    }

    @Test
    fun parsePageObjectRequiresObjectAtZero() {
        val missingPage = MessageJsonSupport.parsePageObject("""{"data":{}}""") as ApiResult.Failure
        assertEquals("请重新登录", (missingPage.error as ApiError.Business).message)

        val validPage = MessageJsonSupport.parsePageObject("""{"data":{"0":{"nextPage":2}}}""") as ApiResult.Success
        assertEquals(2, validPage.data.getIntValue("nextPage"))
    }

    @Test
    fun parseRowsPreservesPrefixAndKeyOnMalformedRows() {
        val container = JSON.parseObject("""{"0":{"id":1},"1":"bad"}""")
        val result = MessageJsonSupport.parseRows {
            MessageJsonSupport.mapSequentialRows(container, "message list row ") { _, row ->
                row.getIntValue("id")
            }
        } as ApiResult.Failure

        assertTrue(result.error is ApiError.JsonParse)
        assertEquals("message list row 1 is not an object", result.error.cause.message)
    }

    @Test
    fun formatMessageTimeReturnsEmptyForNonPositiveSeconds() {
        assertEquals("", MessageJsonSupport.formatMessageTime(0))
        assertEquals("", MessageJsonSupport.formatMessageTime(-10))
        assertTrue(MessageJsonSupport.formatMessageTime(1_700_000_000).isNotEmpty())
    }
}
