package sp.phone.ai

/** Only fixed, public messages cross the transport/UI boundary. */
enum class AiError(val message: String) {
    AUTHENTICATION("认证失败，请检查 API Key"),
    ADDRESS("API 服务地址不可用，请检查地址"),
    RATE_LIMIT("请求过于频繁或额度不足，请稍后重试"),
    SERVER("AI 服务暂时不可用，请稍后重试"),
    NETWORK("网络连接失败，请稍后重试"),
    TIMEOUT("请求超时，请稍后重试"),
    INVALID_REQUEST("请求未被接受，请检查模型和配置"),
    INVALID_RESPONSE("AI 服务返回了无法识别的结果"),
    EMPTY_RESPONSE("AI 服务未返回回复正文，请重试"),
    OUTPUT_EXHAUSTED("AI 服务达到输出上限，回复未完成，请重试"),
    INTERRUPTED_RESPONSE("AI 回复中断，内容可能不完整，请重试"),
    RESPONSE_TOO_LARGE("AI 服务返回的内容过长，请重试"),
    CANCELLED("请求已取消");

    companion object {
        @JvmStatic
        fun forHttpStatus(status: Int): AiError = when {
            status == 401 || status == 403 -> AUTHENTICATION
            status == 404 || (status in 300 until 400) -> ADDRESS
            status == 429 -> RATE_LIMIT
            status >= 500 -> SERVER
            status >= 400 -> INVALID_REQUEST
            else -> INVALID_RESPONSE
        }
    }
}
