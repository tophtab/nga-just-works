package sp.phone.ai

import java.net.URI
import java.net.URISyntaxException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** One validated, in-memory configuration. Never serialize this object to logs or Bundles. */
class AiConfig @JvmOverloads constructor(
    endpoint: String?,
    apiKey: String?,
    model: String?,
    profilePrompt: AiProfilePrompt? = AiProfilePrompt.DEFAULT,
) {
    /** The complete HTTP(S) Chat Completions URL, including any user-supplied version prefix. */
    val endpoint: String = normalizeEndpoint(endpoint)
    val apiKey: String = normalizeApiKey(apiKey)
    val model: String = normalizeModel(model)
    val profilePrompt: AiProfilePrompt = profilePrompt
        ?: throw IllegalArgumentException("请选择查成分提示词")

    override fun toString(): String = "AiConfig{configured}"

    companion object {
        private const val MAX_ENDPOINT_LENGTH = 2048
        private const val MAX_KEY_LENGTH = 4096
        private const val MAX_MODEL_LENGTH = 256
        private const val COMPLETIONS_PATH = "/chat/completions"

        @JvmStatic
        fun normalizeEndpoint(value: String?): String {
            val candidate = requiredText(value, MAX_ENDPOINT_LENGTH, "请输入有效的 API 服务地址")
            val uri = try {
                URI(candidate)
            } catch (_: URISyntaxException) {
                // URI exceptions include their input. Never retain one as a cause.
                throw IllegalArgumentException("请输入有效的 API 服务地址")
            }
            if (!("https".equals(uri.scheme, ignoreCase = true) || "http".equals(uri.scheme, ignoreCase = true))
                || uri.isOpaque
                || uri.rawAuthority == null || uri.rawUserInfo != null
                || uri.rawQuery != null || uri.rawFragment != null
            ) {
                throw IllegalArgumentException("API 地址必须使用 HTTP 或 HTTPS，且不能包含账号、查询参数或片段")
            }
            val url = candidate.toHttpUrlOrNull()
            if (url == null || url.username.isNotEmpty() || url.password.isNotEmpty()) {
                throw IllegalArgumentException("请输入有效的 API 服务地址")
            }
            var path = url.encodedPath
            while (path.endsWith("/")) {
                path = path.substring(0, path.length - 1)
            }
            if (!path.endsWith(COMPLETIONS_PATH)) {
                path += COMPLETIONS_PATH
            }
            val normalized = url.newBuilder().encodedPath(path).build().toString()
            if (normalized.length > MAX_ENDPOINT_LENGTH) {
                throw IllegalArgumentException("API 服务地址过长")
            }
            return normalized
        }

        @JvmStatic
        fun normalizeApiKey(value: String?): String {
            val normalized = requiredText(value, MAX_KEY_LENGTH, "请输入有效的 API Key")
            for (i in 0 until normalized.length) {
                val character = normalized[i]
                if (character.code <= 0x20 || character.code >= 0x7f) {
                    throw IllegalArgumentException("API Key 不能包含空白或非 ASCII 字符")
                }
            }
            return normalized
        }

        @JvmStatic
        fun normalizeModel(value: String?): String {
            return requiredText(value, MAX_MODEL_LENGTH, "请输入有效的模型名称")
        }

        private fun requiredText(value: String?, maxLength: Int, error: String): String {
            if (value == null || value.length > maxLength) {
                throw IllegalArgumentException(error)
            }
            for (i in 0 until value.length) {
                if (Character.isISOControl(value[i])) {
                    throw IllegalArgumentException(error)
                }
            }
            val normalized = value.trim { it <= ' ' }
            if (normalized.isEmpty()) {
                throw IllegalArgumentException(error)
            }
            return normalized
        }
    }
}
