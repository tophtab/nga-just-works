package gov.anzong.androidnga.activity

import sp.phone.param.AvatarPostAction
import sp.phone.param.HttpPostClient
import java.io.IOException
import java.nio.charset.Charset
import java.util.function.BooleanSupplier
import java.util.function.Consumer

/** Extracted avatar-setting continuation of AvatarPostActivity's ArticlePostTask. */
class AvatarSetTask @JvmOverloads constructor(
    endpoint: String?,
    cookie: String?,
    private val avatarUrl: String?,
    private val allowed: BooleanSupplier,
    private val completion: Consumer<Boolean>,
    connections: AvatarPostClient.ConnectionFactory? = null,
) {
    @Volatile
    private var cancelled = false

    private val client: AvatarPostClient = if (connections == null) {
        AvatarPostClient(endpoint, cookie, BooleanSupplier { mayContinue() })
    } else {
        AvatarPostClient(endpoint, cookie, BooleanSupplier { mayContinue() }, connections)
    }

    private fun mayContinue(): Boolean = !cancelled && allowed.asBoolean

    fun cancelPost() {
        cancelled = true
        client.disconnect()
    }

    fun doInBackground(): Boolean {
        if (!mayContinue() || !AvatarImagePolicy.isSafeUploadedUrl(avatarUrl)) return false
        val action = AvatarPostAction()
        action.seticon_(avatarUrl)
        // Keep AvatarPostAction's wire fields/GBK encoding and the HttpPostClient API.
        val formClient: HttpPostClient = client
        return try {
            val connection = formClient.post_body(action.toString())
            if (connection == null || !mayContinue()) return false
            val status = connection.responseCode
            if (status < 200 || status >= 300 || !mayContinue()) return false
            connection.inputStream.use { input ->
                val bytes = AvatarImagePolicy.readBounded(input, 64 * 1024L) { mayContinue() }
                mayContinue() && AvatarReplyParser.isSuccess(String(bytes, Charset.forName("GBK")))
            }
        } catch (_: IOException) {
            false
        } catch (_: RuntimeException) {
            false
        } finally {
            client.disconnect()
        }
    }

    fun onPostExecute(result: Boolean) {
        if (!cancelled) completion.accept(mayContinue() && result)
    }
}
