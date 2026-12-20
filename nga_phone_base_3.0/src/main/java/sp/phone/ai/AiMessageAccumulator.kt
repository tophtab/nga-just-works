package sp.phone.ai

import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONObject
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/** One transient message with answer/reasoning projections, before any UI or copy operation. */
internal class AiMessageAccumulator(
    private val listener: AiResponseParser.ProgressListener,
) {
    private val answer = StringBuilder()
    private val reasoning = StringBuilder()
    private val leading = StringBuilder()
    private val closing = StringBuilder()
    private var closeTag: String? = null
    private var leadingStart = -1
    private var answerStart = -1
    private var answerStarted = false
    private var plainAnswer = false
    private var lastProgress = 0L
    private var publishedAnswer = ""
    private var publishedReasoning = ""

    @Throws(AiResponseParser.InvalidResponseException::class)
    fun append(content: String, nativeReasoning: String) {
        appendBounded(reasoning, nativeReasoning)
        for (i in 0 until content.length) {
            if (answerStarted) {
                appendAnswer(content.substring(i))
                break
            }
            val character = content[i]
            val currentCloseTag = closeTag
            if (currentCloseTag != null) {
                closing.append(character)
                // Keep only a possible closing-tag suffix between chunks. Everything else is
                // reasoning, including '<' that turns out not to begin the matching close tag.
                while (!currentCloseTag.startsWith(closing.toString())) {
                    appendBounded(reasoning, closing.substring(0, 1))
                    closing.deleteCharAt(0)
                }
                if (currentCloseTag.contentEquals(closing)) {
                    closing.setLength(0)
                    closeTag = null
                }
                continue
            }
            appendBounded(leading, character.toString())
            if (leadingStart < 0) {
                if (isSpace(character)) {
                    continue
                }
                leadingStart = leading.length - 1
            }
            val candidate = leading.substring(leadingStart)
            var possibleTag = false
            for (tag in OPEN_TAGS) {
                if (tag == candidate) {
                    closeTag = "</" + tag.substring(1)
                    leading.setLength(0)
                    leadingStart = -1
                    possibleTag = true
                    break
                }
                possibleTag = possibleTag || tag.startsWith(candidate)
            }
            if (!possibleTag) {
                answerStarted = true
                appendAnswer(leading.toString())
                leading.setLength(0)
            }
        }
        publish(false)
    }

    @Throws(AiResponseParser.InvalidResponseException::class)
    fun complete(finishReason: String?): String {
        finishPendingText()
        val exhausted = "length" == finishReason
        if (!plainAnswer && isSerializedProtocol(answer.toString())) {
            throw AiResponseParser.InvalidResponseException(
                if (exhausted) AiError.OUTPUT_EXHAUSTED else AiError.INVALID_RESPONSE,
            )
        }
        plainAnswer = true
        publish(true)
        if (exhausted) {
            throw AiResponseParser.InvalidResponseException(AiError.OUTPUT_EXHAUSTED)
        }
        if (finishReason != null && "stop" != finishReason
            && "tool_calls" != finishReason && "function_call" != finishReason
        ) {
            throw AiResponseParser.InvalidResponseException(AiError.INVALID_RESPONSE)
        }
        if (isBlank(answer)) {
            throw AiResponseParser.InvalidResponseException(AiError.EMPTY_RESPONSE)
        }
        return answer.toString()
    }

    @Throws(AiResponseParser.InvalidResponseException::class)
    private fun finishPendingText() {
        if (closeTag != null) {
            // A matched but unclosed thinking section is never promoted to an answer.
            appendBounded(reasoning, closing.toString())
            closing.setLength(0)
        } else if (leading.isNotEmpty()) {
            appendAnswer(leading.toString())
            leading.setLength(0)
        }
    }

    fun publish(force: Boolean) {
        val now = System.nanoTime()
        if (!force && lastProgress != 0L && now - lastProgress < PROGRESS_INTERVAL_NANOS) {
            return
        }
        // Potential envelopes are held until complete validation. Even an early snapshot must
        // never expose raw protocol as answer text. Ordinary prose streams immediately.
        val visibleAnswer = if (plainAnswer) answer.toString() else ""
        val visibleReasoning = reasoning.toString()
        if (visibleAnswer != publishedAnswer || visibleReasoning != publishedReasoning) {
            publishedAnswer = visibleAnswer
            publishedReasoning = visibleReasoning
            lastProgress = now
            listener.onProgress(visibleAnswer, visibleReasoning)
        }
    }

    @Throws(AiResponseParser.InvalidResponseException::class)
    fun finishPartial() {
        try {
            finishPendingText()
            if (!plainAnswer) {
                // An interrupted ordinary JSON/code reply is still received answer text.
                // Apply the same screening as completion before releasing a held candidate.
                plainAnswer = !isSerializedProtocol(answer.toString())
            }
        } finally {
            publish(true)
        }
    }

    @Throws(AiResponseParser.InvalidResponseException::class)
    private fun appendAnswer(text: String) {
        val previousLength = answer.length
        appendBounded(answer, text)
        if (answerStart < 0) {
            for (i in previousLength until answer.length) {
                if (!isSpace(answer[i])) {
                    answerStart = i
                    break
                }
            }
        }
        if (!plainAnswer && answerStart >= 0 && answer[answerStart] != '{') {
            val prefix = answer.substring(answerStart, minOf(answer.length, answerStart + 8))
            var possibleProtocol = false
            for (marker in PROTOCOL_PREFIXES) {
                possibleProtocol = possibleProtocol || marker.startsWith(prefix) || prefix.startsWith(marker)
            }
            plainAnswer = !possibleProtocol
        }
    }

    companion object {
        private val OPEN_TAGS = arrayOf("<think>", "<thinking>")
        private val PROTOCOL_PREFIXES = arrayOf("data:", "event:", "id:", ":", "[DONE]")
        private val PROGRESS_INTERVAL_NANOS = TimeUnit.MILLISECONDS.toNanos(50)
        private val CHAT_OBJECT = Pattern.compile(
            "\"object\"\\s*:\\s*\"chat\\.completion(?:\\.chunk)?\"",
        )
        private val LINE_BREAK = Pattern.compile("\\r\\n|\\r|\\n")

        @Throws(AiResponseParser.InvalidResponseException::class)
        private fun appendBounded(target: StringBuilder, text: String) {
            if (text.length > AiResponseParser.MAX_TEXT_CHARS - target.length) {
                throw AiResponseParser.InvalidResponseException(AiError.RESPONSE_TOO_LARGE)
            }
            target.append(text)
        }

        private fun isSerializedProtocol(text: String): Boolean {
            val value = trimWhitespace(text)
            if ("[DONE]" == value || isProtocolObject(value)) {
                return true
            }
            val data = StringBuilder()
            for (line in LINE_BREAK.split(value)) {
                if (line.isEmpty()) {
                    if (isProtocolData(data.toString())) {
                        return true
                    }
                    data.setLength(0)
                } else if (line.startsWith("data:")) {
                    val payload = trimWhitespace(line.substring(5))
                    if (isProtocolData(payload)) {
                        return true
                    }
                    if (data.isNotEmpty()) {
                        data.append('\n')
                    }
                    data.append(payload)
                }
            }
            return isProtocolData(data.toString())
        }

        private fun isProtocolData(data: String): Boolean {
            val value = trimWhitespace(data)
            return "[DONE]" == value || isProtocolObject(value)
        }

        private fun isProtocolObject(value: String): Boolean {
            if (!value.startsWith("{")) {
                return false
            }
            val obj = try {
                SafeJsonParser.parseObject(value)
            } catch (_: RuntimeException) {
                // Recognize even an interrupted envelope when its explicit object type survives.
                return CHAT_OBJECT.matcher(value).find()
            }
            if ("chat.completion" == obj["object"]
                || "chat.completion.chunk" == obj["object"]
            ) {
                return true
            }
            val choices = obj["choices"]
            if (choices is JSONArray) {
                if (choices.isEmpty()) {
                    return true
                }
                for (row in choices) {
                    if (row is JSONObject && (row["delta"] is JSONObject
                            || row["message"] is JSONObject)
                    ) {
                        return true
                    }
                }
            }
            if ("assistant" == obj["role"] && (obj.containsKey("content")
                    || obj.containsKey("reasoning_content") || obj.containsKey("reasoning"))
            ) {
                return true
            }
            val usage = obj["usage"]
            return usage is JSONObject && (usage.containsKey("total_tokens")
                || usage.containsKey("completion_tokens")
                || usage.containsKey("prompt_tokens"))
        }

        private fun isBlank(text: CharSequence): Boolean {
            for (i in 0 until text.length) {
                if (!isSpace(text[i])) {
                    return false
                }
            }
            return true
        }

        private fun isSpace(character: Char): Boolean {
            return Character.isWhitespace(character) || Character.isSpaceChar(character) || character == '\ufeff'
        }

        private fun trimWhitespace(text: String): String {
            var start = 0
            var end = text.length
            while (start < end && isSpace(text[start])) {
                start++
            }
            while (end > start && isSpace(text[end - 1])) {
                end--
            }
            return text.substring(start, end)
        }
    }
}
