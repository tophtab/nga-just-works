package sp.phone.profile

import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import sp.phone.http.bean.AdminForumsData
import sp.phone.http.bean.ProfileData
import sp.phone.http.bean.ReputationData
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** Explicit-cookie fetch for a held account. It never uses the currently selected/global cookie jar. */
class ProfileOwnedTask(
    private val callFactory: Call.Factory = CLIENT,
) {
    suspend fun load(origin: String?, uid: String?, credential: String?): Result<ProfileData> = suspendRunCatching {
        val request = buildRequest(origin, uid, credential)
            ?: throw IllegalStateException(LOAD_FAILED_MESSAGE)
        val data = suspendCancellableCoroutine<ProfileData?> { cont ->
            val activeCall = callFactory.newCall(request)
            cont.invokeOnCancellation { activeCall.cancel() }
            activeCall.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resume(null)
                }

                override fun onResponse(call: Call, response: Response) {
                    var parsed: ProfileData? = null
                    try {
                        response.use { owned ->
                            val body = owned.body
                            if (owned.isSuccessful && body != null && body.contentLength() <= MAX_RESPONSE_BYTES) {
                                val bytes = ByteArrayOutputStream()
                                body.byteStream().use { input ->
                                    val buffer = ByteArray(8192)
                                    while (true) {
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        if (bytes.size() + read > MAX_RESPONSE_BYTES) {
                                            throw IOException("profile too large")
                                        }
                                        bytes.write(buffer, 0, read)
                                    }
                                }
                                parsed = parse(String(bytes.toByteArray(), Charset.forName("GBK")))
                                if (parsed != null && uid != parsed!!.uid) parsed = null
                            }
                        }
                    } catch (_: IOException) {
                        // Do not retain or diagnose a body.
                    } catch (_: RuntimeException) {
                        // Do not retain or diagnose a body.
                    }
                    if (cont.isActive) cont.resume(parsed)
                }
            })
        }
        data ?: throw IllegalStateException(LOAD_FAILED_MESSAGE)
    }

    companion object {
        private const val LOAD_FAILED_MESSAGE = "资料加载失败"
        private const val MAX_RESPONSE_BYTES = 512 * 1024
        private val CLIENT: OkHttpClient = OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

        fun buildRequest(origin: String?, uid: String?, credential: String?): Request? {
            val base = ProfileDataCache.normalizeOrigin(origin)
            if (base == null || !ProfileDataCache.validUid(uid) || !validCredential(credential)) {
                return null
            }
            return try {
                Request.Builder()
                    .url("$base/nuke.php?__lib=ucp&__act=get&lite=js&noprefix&uid=$uid")
                    .header("Referer", "$base/nuke.php?func=ucp&lite=jsx&uid=$uid")
                    .header("Cookie", "ngaPassportUid=$uid; ngaPassportCid=$credential")
                    .header("X-User-Agent", "Nga_Official")
                    .build()
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private fun validCredential(value: String?): Boolean {
            if (value == null || value.isEmpty() || value.length > 512) return false
            for (i in 0 until value.length) {
                val c = value[i]
                if (c <= 0x20.toChar() || c >= 0x7f.toChar() ||
                    c == ';' || c == ',' || c == '"' || c == '\\'
                ) {
                    return false
                }
            }
            return true
        }

        private fun orDefault(value: String?, fallback: String): String =
            if (value.isNullOrEmpty()) fallback else value

        private fun formatDate(seconds: String?): String {
            if (seconds == null) return "N/A"
            return try {
                val millis = Math.multiplyExact(seconds.toLong(), 1000L)
                SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(millis))
            } catch (_: NumberFormatException) {
                "N/A"
            } catch (_: ArithmeticException) {
                "N/A"
            }
        }

        /** Parse only the established USER.PROFILE fields; raw response bytes leave scope immediately. */
        fun parse(body: String?): ProfileData? {
            val envelope = ProfileEnvelopeParser.parse(body)
            val data = envelope?.getJSONObject("data")
            val user = data?.getJSONObject("0")
            if (user == null || !ProfileDataCache.validUid(user.getString("uid")) ||
                user.getString("username") == null
            ) {
                return null
            }
            val out = ProfileData()
            out.uid = user.getString("uid")
            out.userName = user.getString("username")
            out.avatarUrl = user.getString("avatar")
            out.memberGroup = orDefault(user.getString("group"), "N/A")
            out.postCount = orDefault(user.getString("posts"), "N/A")
            out.registerDate = formatDate(user.getString("regdate"))
            out.money = orDefault(user.getString("money"), "0")
            out.frame = orDefault(user.getString("fame"), "N/A")
            out.sign = orDefault(user.getString("sign"), "无签名")
            out.ipLoc = user.getString("ipLoc")
            val verified = user.getIntValue("verified")
            out.isNuked = verified == -1
            out.isMuted = verified < -1
            val buffs = user.getJSONObject("buffs")
            if (!out.isNuked && buffs != null && buffs.containsKey("0")) {
                out.isMuted = true
                out.mutedTime = buffs.getString("0")
            } else {
                val muteTime = user.getString("muteTime")
                if (!out.isNuked && !muteTime.isNullOrEmpty() && muteTime != "0") {
                    out.isMuted = true
                    out.mutedTime = muteTime
                }
            }
            val reputation = user.getJSONObject("reputation")
            if (reputation != null) {
                val values = ArrayList<ReputationData>()
                for (i in 0 until minOf(reputation.size, 128)) {
                    val item = reputation.getJSONObject(i.toString())
                    if (item != null) {
                        values.add(ReputationData(item.getString("0"), item.getString("1")))
                    }
                }
                out.reputationEntryList = values
            }
            val forums = user.getJSONObject("adminForums")
            if (forums != null) {
                val values = ArrayList<AdminForumsData>()
                for (fid in forums.keys) {
                    if (values.size == 128) break
                    values.add(AdminForumsData(fid, forums.getString(fid)))
                }
                out.adminForums = values
            }
            val email = user.getString("email")
            val phone = user.getString("phone")
            out.emailAddress = email ?: "N/A"
            out.phoneNumber = phone ?: "N/A"
            return out
        }
    }
}
