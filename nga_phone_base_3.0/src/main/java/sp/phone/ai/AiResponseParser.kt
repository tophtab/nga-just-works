package sp.phone.ai

import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONObject
import java.util.Collections

/** Typed decoding for the bounded Chat Completions and model-list response contracts. */
internal object AiResponseParser {
    const val MAX_TEXT_CHARS: Int = 256 * 1024
    const val MAX_MODELS: Int = 1024

    fun interface ProgressListener {
        fun onProgress(answer: String, reasoning: String)
    }

    @JvmStatic
    @Throws(InvalidResponseException::class)
    fun firstText(json: String?): String = completionText(json) { _, _ -> }

    @JvmStatic
    @Throws(InvalidResponseException::class)
    fun completionText(json: String?, listener: ProgressListener): String {
        if (json != null && json.length > AiStreamParser.MAX_EVENT_CHARS) {
            throw InvalidResponseException(AiError.RESPONSE_TOO_LARGE)
        }
        val message = AiMessageAccumulator(listener)
        try {
            val chunk = chatChunk(json, false)
            message.append(chunk.content, chunk.reasoning)
            // A complete JSON response remains compatible without an explicit finish_reason.
            return message.complete(chunk.finishReason)
        } finally {
            message.finishPartial()
        }
    }

    @JvmStatic
    @Throws(InvalidResponseException::class)
    fun chatChunk(json: String?, streaming: Boolean): Chunk {
        val root = decodeObject(json)
        if (root["error"] != null) {
            throw InvalidResponseException(AiError.SERVER)
        }
        val choicesValue = root["choices"]
        if (choicesValue !is JSONArray) {
            throw InvalidResponseException(AiError.INVALID_RESPONSE)
        }
        if (choicesValue.isEmpty()) {
            if (streaming || root["usage"] is JSONObject) {
                return Chunk("", "", null)
            }
            throw InvalidResponseException(AiError.INVALID_RESPONSE)
        }
        val choice = firstChoice(choicesValue)
        if (choice == null) {
            if (streaming) {
                return Chunk("", "", null)
            }
            throw InvalidResponseException(AiError.INVALID_RESPONSE)
        }
        val finish = optionalString(choice["finish_reason"])
        val value = choice[if (streaming) "delta" else "message"]
        if (value == null && streaming && finish != null) {
            return Chunk("", "", finish)
        }
        if (value !is JSONObject) {
            throw InvalidResponseException(AiError.INVALID_RESPONSE)
        }
        val content = optionalString(value["content"])
        val reasoningContent = optionalString(value["reasoning_content"])
        val reasoning = optionalString(value["reasoning"])
        return Chunk(
            content ?: "",
            if (!reasoningContent.isNullOrEmpty()) reasoningContent else reasoning ?: "",
            finish,
        )
    }

    @Throws(InvalidResponseException::class)
    private fun firstChoice(choices: JSONArray): JSONObject? {
        // Prefer index zero even if a provider reorders its choices. Without indexes, retain
        // ordinary first-choice JSON compatibility; never borrow text from another choice.
        var unindexedFirst: JSONObject? = null
        var indexed = false
        for (i in 0 until choices.size) {
            val value = choices[i]
            if (value !is JSONObject) {
                if (i == 0) {
                    throw InvalidResponseException(AiError.INVALID_RESPONSE)
                }
                continue
            }
            val index = value["index"]
            if (!value.containsKey("index")) {
                if (i == 0) {
                    unindexedFirst = value
                }
                continue
            }
            if (index !is Int || index < 0) {
                throw InvalidResponseException(AiError.INVALID_RESPONSE)
            }
            indexed = true
            if (index == 0) {
                return value
            }
        }
        return if (indexed) null else unindexedFirst
    }

    @Throws(InvalidResponseException::class)
    private fun optionalString(value: Any?): String? {
        if (value != null && value !is String) {
            throw InvalidResponseException(AiError.INVALID_RESPONSE)
        }
        return value as String?
    }

    class Chunk(
        @JvmField val content: String,
        @JvmField val reasoning: String,
        @JvmField val finishReason: String?,
    )

    @JvmStatic
    @Throws(InvalidResponseException::class)
    fun modelIds(json: String?): List<String> {
        val data = decodeObject(json)["data"]
        if (data !is JSONArray) {
            throw InvalidResponseException(AiError.INVALID_RESPONSE)
        }
        if (data.size > MAX_MODELS) {
            throw InvalidResponseException(AiError.RESPONSE_TOO_LARGE)
        }
        val models = LinkedHashSet<String>()
        for (row in data) {
            if (row !is JSONObject) {
                throw InvalidResponseException(AiError.INVALID_RESPONSE)
            }
            val id = row["id"]
            if (id !is String) {
                throw InvalidResponseException(AiError.INVALID_RESPONSE)
            }
            try {
                models.add(AiConfig.normalizeModel(id))
            } catch (_: IllegalArgumentException) {
                throw InvalidResponseException(AiError.INVALID_RESPONSE)
            }
        }
        return Collections.unmodifiableList(ArrayList(models))
    }

    @Throws(InvalidResponseException::class)
    private fun decodeObject(json: String?): JSONObject {
        return try {
            SafeJsonParser.parseObject(json)
        } catch (_: RuntimeException) {
            throw InvalidResponseException(AiError.INVALID_RESPONSE)
        }
    }

    class InvalidResponseException(
        @JvmField val error: AiError,
    ) : Exception("Invalid AI response")
}
