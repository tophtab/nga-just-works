package sp.phone.ai

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import com.alibaba.fastjson2.JSONReader

/** Bounded JSON-object decoding without global parser options, type loading, or reference resolution. */
object SafeJsonParser {
    private const val MAX_JSON_CHARS = 512 * 1024
    private const val MAX_JSON_DEPTH = 48

    @JvmStatic
    fun parseObject(json: String?): JSONObject {
        checkNesting(json)
        val decoded = try {
            JSON.parse(
                json,
                JSONReader.Feature.AllowUnQuotedFieldNames,
                JSONReader.Feature.DisableReferenceDetect,
                JSONReader.Feature.DisableSingleQuote,
            )
        } catch (_: RuntimeException) {
            // Parser exceptions can contain the whole response. Do not retain them as causes.
            throw invalidJson()
        }
        if (decoded !is JSONObject) {
            throw invalidJson()
        }
        return decoded
    }

    private fun checkNesting(json: String?) {
        if (json == null || json.isEmpty() || json.length > MAX_JSON_CHARS) {
            throw invalidJson()
        }
        var inString = false
        var escaped = false
        var depth = 0
        for (i in 0 until json.length) {
            val character = json[i]
            if (inString) {
                if (character.code < 0x20) {
                    throw invalidJson()
                }
                if (escaped) {
                    escaped = false
                } else if (character == '\\') {
                    escaped = true
                } else if (character == '"') {
                    inString = false
                }
            } else if (character == '"') {
                inString = true
            } else if (character == '{' || character == '[') {
                if (++depth > MAX_JSON_DEPTH) {
                    throw invalidJson()
                }
            } else if (character == '}' || character == ']') {
                if (--depth < 0) {
                    throw invalidJson()
                }
            } else if (character == '\'' || character == '/') {
                throw invalidJson()
            }
        }
        if (inString || depth != 0) {
            throw invalidJson()
        }
    }

    private fun invalidJson(): IllegalArgumentException = IllegalArgumentException("响应内容无法解析")
}
