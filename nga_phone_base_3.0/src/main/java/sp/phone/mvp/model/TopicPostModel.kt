package sp.phone.mvp.model

import android.net.Uri
import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONReader
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import com.justwen.androidnga.base.network.retrofit.RetrofitServiceKt
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.base.logger.Logger
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.util.NLog
import gov.anzong.androidnga.common.util.suspendRunCatching
import gov.anzong.androidnga.util.ToastUtils
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.apache.commons.io.IOUtils
import sp.phone.common.PhoneConfiguration
import sp.phone.http.bean.TopicPostBean
import sp.phone.param.HttpPostClient
import sp.phone.param.ParamKey
import sp.phone.param.PostParam
import sp.phone.util.ImageUtils
import sp.phone.util.StringUtils
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Coroutines-backed post preflight, topic category, submission, and attachment upload model.
 */
class TopicPostModel(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val uploadService: RetrofitServiceKt by lazy {
        val builder = RetrofitHelper.getInstance().createOkHttpClientBuilder()
        builder.connectTimeout(5, TimeUnit.MINUTES)
        RetrofitHelper.getInstance().createRetrofit(builder).create(RetrofitServiceKt::class.java)
    }

    suspend fun getPostInfo(postParam: PostParam): Result<PostParam> = withContext(ioDispatcher) {
        suspendRunCatching {
            val url = buildString {
                append(Utils.getNGAHost()).append("post.php?")
                append("fid=").append(postParam.postFid).append("&lite=js")
                postParam.postAction?.let { append("&action=").append(it) }
                postParam.postPid?.let { append("&pid=").append(it) }
                postParam.postTid?.let { append("&tid=").append(it) }
                postParam.stid?.let { append("&stid=").append(it) }
            }
            val raw = uploadService.postUrl(url)
            NLog.d(raw)
            val clean = raw.replace("window.script_muti_get_var_store=", "")
            postParam.authCode = decodePreflight(clean)
            postParam
        }.recoverCatching {
            throw IllegalStateException("获取附件验证码失败，将无法上传附件！！", it)
        }
    }

    suspend fun loadTopicCategory(postParam: PostParam): Result<List<String>> = withContext(ioDispatcher) {
        suspendRunCatching {
            val query = linkedMapOf(
                "__lib" to "topic_key",
                "__act" to "get",
                ParamKey.KEY_FID to postParam.postFid.toString(),
                "__output" to "8",
            )
            decodeTopicCategories(uploadService.getString(query))
        }
    }

    suspend fun post(postParam: PostParam): Result<String> = withContext(ioDispatcher) {
        suspendRunCatching {
            val body = postParam.toString()
            val client = HttpPostClient(Utils.getNGAHost() + "post.php?").apply {
                cookie = PhoneConfiguration.getInstance().cookie
            }
            val conn = try {
                client.post_body(body)
            } catch (e: IOException) {
                throw IOException("网络错误", e)
            } ?: throw IOException("网络错误")
            val (resultText, hasHttpError) = try {
                val code = conn.responseCode
                val input = when {
                    code >= 500 -> throw IOException(SERVER_OVERLOAD_ERROR)
                    code >= 400 -> conn.errorStream
                    else -> conn.inputStream
                } ?: throw IOException("网络错误")
                val html = input.use { IOUtils.toString(it, "gbk") }
                extractReplyResult(html) to (code >= 400)
            } catch (e: IOException) {
                if (e.message == SERVER_OVERLOAD_ERROR || e.message == "网络错误") throw e
                throw IOException("网络错误", e)
            } finally {
                conn.disconnect()
            }
            if (hasHttpError) throw IllegalStateException(resultText)
            val matched = SUCCESS_RESULTS.firstOrNull { resultText.contains(it) }
                ?: throw IllegalStateException(resultText)
            matched
        }
    }

    suspend fun uploadFile(uri: Uri, postParam: PostParam): Result<String> =
        uploadFileInternal(uri, postParam, compress = false)

    private suspend fun uploadFileInternal(
        uri: Uri,
        postParam: PostParam,
        compress: Boolean,
    ): Result<String> = withContext(ioDispatcher) {
        suspendRunCatching {
            val body = prepareMultipartBody(uri, postParam, compress)
            val rawResponse = uploadService.uploadFile(BASE_URL_ATTACHMENT_SERVER, body).use { it.string() }
            val clean = rawResponse.replace("window.script_muti_get_var_store=", "")
            val response = runCatching { decodeUploadResponse(clean, compress) }.getOrElse {
                Logger.d("exception occur while uploading file $clean")
                throw IllegalStateException("上传图片失败，请尝试更换域名后重试", it)
            }
            if (response.compressRequired) {
                withContext(Dispatchers.Main.immediate) {
                    ToastUtils.showShortToast("附件过大，无法上传，重新进行压缩并上传")
                }
                return@suspendRunCatching uploadFileInternal(uri, postParam, compress = true).getOrThrow()
            }
            postParam.appendAttachment(
                response.attachments.orEmpty(),
                response.attachmentsCheck.orEmpty(),
            )
            response.url.orEmpty()
        }
    }

    private fun prepareMultipartBody(uri: Uri, postParam: PostParam, compress: Boolean): MultipartBody {
        val context = ContextUtils.getContext()
        val cr = context.contentResolver
        val contentType = cr.getType(uri)
        if (StringUtils.isEmpty(contentType)) {
            throw IllegalArgumentException(context.getString(R.string.invalid_img_selected))
        }
        val fileName = contentType!!.replace('/', '.')
        val fileSize = cr.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
        val img = if (compress && fileSize >= 1024 * 1024) {
            cr.openInputStream(uri).use { s1 ->
                cr.openInputStream(uri).use { s2 ->
                    ImageUtils.fitImageToUpload(s1, s2)
                }
            }
        } else {
            cr.openInputStream(uri).use { input ->
                IOUtils.toByteArray(input)
            }
        }
        return buildMultipartBody(fileName, img ?: ByteArray(0), postParam)
    }

    private fun buildMultipartBody(fileName: String, bytes: ByteArray, postParam: PostParam): MultipartBody =
        MultipartBody.Builder()
            .setType("multipart/form-data".toMediaType())
            .addPart(
                MultipartBody.Part.createFormData(
                    "attachment_file1",
                    fileName,
                    bytes.toRequestBody("image/jpeg".toMediaType()),
                ),
            )
            .addFormDataPart("attachment_file1_url_utf8_name", fileName)
            .addFormDataPart("fid", postParam.postFid.toString())
            .addFormDataPart("auth", postParam.authCode.orEmpty())
            .addFormDataPart("func", "upload")
            .addFormDataPart("v2", "1")
            .addFormDataPart("lite", "js")
            .addFormDataPart("attachment_file1_auto_size", "")
            .addFormDataPart("attachment_file1_watermark", "")
            .addFormDataPart("attachment_file1_dscp", "")
            .addFormDataPart("attachment_file1_img", "1")
            .addFormDataPart("origin_domain", "bbs.ngacn.cc")
            .build()

    private fun extractReplyResult(html: String): String {
        val start = html.indexOf(RESULT_START_TAG)
        if (start == -1) return "发帖失败"
        val contentStart = start + RESULT_START_TAG.length
        val end = html.indexOf(RESULT_END_TAG, contentStart)
        return if (end < 0) "发帖失败" else html.substring(contentStart, end)
    }

    class UploadResponse(
        val compressRequired: Boolean,
        val attachments: String?,
        val attachmentsCheck: String?,
        val url: String?,
    )

    companion object {
        private const val BASE_URL_ATTACHMENT_SERVER = "https://img8.nga.cn/attach.php?"
        private const val SERVER_OVERLOAD_ERROR = "二哥在用服务器下毛片"
        private const val RESULT_START_TAG = "<title>"
        private const val RESULT_END_TAG = "</title>"
        private val SUCCESS_RESULTS = arrayOf("发贴完毕", "@提醒每24小时不能超过50个")

        fun decodePreflight(payload: String): String? {
            val bean = JSON.parseObject(
                payload,
                TopicPostBean::class.java,
                JSONReader.Feature.SupportSmartMatch,
            )
            return bean.data!!.auth
        }

        fun decodeTopicCategories(payload: String): List<String> {
            val obj = JSON.parseObject(payload).getJSONObject("data").getJSONObject("0")
            val result = ArrayList<String>()
            var index = 0
            while (obj.containsKey(index.toString())) {
                result.add(obj.getJSONObject(index.toString()).getString("0"))
                index++
            }
            return result
        }

        /** Pure response selection; the caller still owns compression, mutation and callbacks. */
        fun decodeUploadResponse(payload: String, compressed: Boolean): UploadResponse {
            val obj = JSON.parseObject(payload, JSONReader.Feature.AllowUnQuotedFieldNames)
            if (obj.containsKey("error_code")) {
                val errorCode: Int = obj.getInteger("error_code")!!
                if (errorCode == 9 && !compressed) {
                    return UploadResponse(true, null, null, null)
                }
            }
            val data = obj.getJSONObject("data")
            return UploadResponse(
                false,
                data.getString("attachments"),
                data.getString("attachments_check"),
                data.getString("url"),
            )
        }
    }
}
