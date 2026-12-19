package sp.phone.ai

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** Incremental UTF-8/SSE framing for one OpenAI-compatible completion, independent of Android. */
internal class AiStreamParser private constructor(listener: AiResponseParser.ProgressListener) {
    private val message = AiMessageAccumulator(listener)
    private val line = StringBuilder()
    private val data = StringBuilder()
    private var event = ""
    private var eventChars = 0
    private var hasData = false
    private var skipLf = false
    private var firstCharacter = true
    private var complete = false
    private var answer: String? = null

    @Throws(AiResponseParser.InvalidResponseException::class)
    private fun accept(character: Char) {
        if (firstCharacter) {
            firstCharacter = false
            if (character == '\ufeff') {
                return
            }
        }
        if (skipLf) {
            skipLf = false
            if (character == '\n') {
                return
            }
        }
        if (++eventChars > MAX_EVENT_CHARS) {
            throw AiResponseParser.InvalidResponseException(AiError.RESPONSE_TOO_LARGE)
        }
        if (character == '\r' || character == '\n') {
            consumeLine()
            skipLf = character == '\r'
        } else {
            line.append(character)
        }
    }

    @Throws(AiResponseParser.InvalidResponseException::class)
    private fun consumeLine() {
        if (line.isEmpty()) {
            dispatch()
            data.setLength(0)
            hasData = false
            event = ""
            eventChars = 0
            return
        }
        val value = line.toString()
        line.setLength(0)
        if (value[0] == ':') {
            return
        }
        val colon = value.indexOf(':')
        val field = if (colon < 0) value else value.substring(0, colon)
        var payload = if (colon < 0) "" else value.substring(colon + 1)
        if (payload.startsWith(" ")) {
            payload = payload.substring(1)
        }
        if ("data" == field) {
            if (hasData) {
                data.append('\n')
            }
            hasData = true
            data.append(payload)
        } else if ("event" == field) {
            event = payload
        }
        // id, retry, comments, and unknown SSE fields carry no answer/reasoning content.
    }

    @Throws(AiResponseParser.InvalidResponseException::class)
    private fun dispatch() {
        if ("error" == event) {
            throw AiResponseParser.InvalidResponseException(AiError.SERVER)
        }
        if (!hasData || data.toString().trim { it <= ' ' }.isEmpty()) {
            return
        }
        val payload = data.toString().trim { it <= ' ' }
        if ("[DONE]" == payload) {
            answer = message.complete(null)
            complete = true
            return
        }
        val chunk = AiResponseParser.chatChunk(payload, true)
        message.append(chunk.content, chunk.reasoning)
        if (chunk.finishReason != null) {
            answer = message.complete(chunk.finishReason)
            complete = true
        }
    }

    companion object {
        // Matches the shared JSON decoder's character bound; transport and channel limits differ.
        const val MAX_EVENT_CHARS: Int = 512 * 1024

        @JvmStatic
        @Throws(IOException::class, AiResponseParser.InvalidResponseException::class)
        fun read(input: InputStream, listener: AiResponseParser.ProgressListener): String {
            val parser = AiStreamParser(listener)
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val bytes = ByteBuffer.allocate(8192)
            bytes.limit(0)
            val characters = CharBuffer.allocate(2048)
            var eof = false
            try {
                input.use { stream ->
                    while (true) {
                        val decoded = decoder.decode(bytes, characters, eof)
                        characters.flip()
                        // A bulk Reader can throw after decoding a valid prefix without returning its
                        // length. Consume that prefix first so malformed later bytes cannot erase it.
                        while (characters.hasRemaining()) {
                            parser.accept(characters.get())
                            if (parser.complete) {
                                return parser.answer!!
                            }
                        }
                        characters.clear()
                        if (decoded.isError) {
                            decoded.throwException()
                        }
                        if (decoded.isOverflow) {
                            continue
                        }
                        if (eof) {
                            // SSE dispatch needs the blank line. An unfinished frame is not completion.
                            throw AiResponseParser.InvalidResponseException(AiError.INTERRUPTED_RESPONSE)
                        }
                        bytes.compact()
                        val count = stream.read(bytes.array(), bytes.position(), bytes.remaining())
                        if (count == -1) {
                            eof = true
                        } else {
                            bytes.position(bytes.position() + count)
                        }
                        bytes.flip()
                    }
                }
            } finally {
                parser.message.finishPartial()
            }
            throw AiResponseParser.InvalidResponseException(AiError.INTERRUPTED_RESPONSE)
        }
    }
}
