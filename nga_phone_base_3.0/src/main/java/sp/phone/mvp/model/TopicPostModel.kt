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
import gov.anzong.androidnga.http.OnHttpCallBack
import gov.anzong.androidnga.util.ToastUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.apache.commons.io.IOUtils
import sp.phone.http.bean.TopicPostBean
import sp.phone.mvp.contract.TopicPostContract
import sp.phone.param.ParamKey
import sp.phone.param.PostParam
import sp.phone.task.TopicPostTask
import sp.phone.util.ImageUtils
import sp.phone.util.StringUtils
import java.util.concurrent.TimeUnit

/**
 * Coroutines-backed post preflight, topic category, and attachment upload model (replaces RxJava2).
 */
open class TopicPostModel @JvmOverloads constructor(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : BaseModel(), TopicPostContract.Model {

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)

    private val uploadService: RetrofitServiceKt by lazy {
        val builder = RetrofitHelper.getInstance().createOkHttpClientBuilder()
        builder.connectTimeout(5, TimeUnit.MINUTES)
        RetrofitHelper.getInstance().createRetrofit(builder).create(RetrofitServiceKt::class.java)
    }

    override fun detach() {
        scope.coroutineContext.cancelChildren()
        super.detach()
    }

    override fun getPostInfo(postParam: PostParam, callBack: OnHttpCallBack<PostParam>) {
        val url = buildString {
            append(Utils.getNGAHost()).append("post.php?")
            append("fid=").append(postParam.postFid).append("&lite=js")
            postParam.postAction?.let { append("&action=").append(it) }
            postParam.postPid?.let { append("&pid=").append(it) }
            postParam.postTid?.let { append("&tid=").append(it) }
            postParam.stid?.let { append("&stid=").append(it) }
        }
        scope.launch {
            try {
                val updated = withContext(ioDispatcher) {
                    val raw = uploadService.postUrl(url)
                    NLog.d(raw)
                    val clean = raw.replace("window.script_muti_get_var_store=", "")
                    postParam.authCode = decodePreflight(clean)
                    postParam
                }
                callBack.onSuccess(updated)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                callBack.onError("获取附件验证码失败，将无法上传附件！！")
            }
        }
    }

    override fun loadTopicCategory(postParam: PostParam, callBack: OnHttpCallBack<List<String>>) {
        val query = linkedMapOf(
            "__lib" to "topic_key",
            "__act" to "get",
            ParamKey.KEY_FID to postParam.postFid.toString(),
            "__output" to "8",
        )
        scope.launch {
            try {
                val categories = withContext(ioDispatcher) {
                    decodeTopicCategories(uploadService.getString(query))
                }
                callBack.onSuccess(categories)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                callBack.onError(t.localizedMessage ?: "加载分类失败")
            }
        }
    }

    override fun post(postParam: PostParam, callBack: TopicPostTask.CallBack) {
        TopicPostTask(ContextUtils.getContext(), callBack).execute(postParam.toString())
    }

    override fun uploadFile(uri: Uri, postParam: PostParam, callBack: OnHttpCallBack<String>) {
        uploadFile(uri, postParam, callBack, compress = false)
    }

    private fun uploadFile(
        uri: Uri,
        postParam: PostParam,
        callBack: OnHttpCallBack<String>,
        compress: Boolean,
    ) {
        scope.launch {
            try {
                val rawResponse = withContext(ioDispatcher) {
                    val body = prepareMultipartBody(uri, postParam, compress)
                    uploadService.uploadFile(BASE_URL_ATTACHMENT_SERVER, body).use { it.string() }
                }
                val clean = rawResponse.replace("window.script_muti_get_var_store=", "")
                try {
                    val response = decodeUploadResponse(clean, compress)
                    if (response.compressRequired) {
                        ToastUtils.showShortToast("附件过大，无法上传，重新进行压缩并上传")
                        uploadFile(uri, postParam, callBack, compress = true)
                        return@launch
                    }
                    postParam.appendAttachment(
                        response.attachments.orEmpty(),
                        response.attachmentsCheck.orEmpty(),
                    )
                    callBack.onSuccess(response.url.orEmpty())
                } catch (_: Exception) {
                    Logger.d("exception occur while uploading file $clean")
                    callBack.onError("上传图片失败，请尝试更换域名后重试")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                callBack.onError(t.message ?: "上传图片失败")
            }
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

    private fun buildMultipartBody(fileName: String, bytes: ByteArray, postParam: PostParam): MultipartBody {
        return MultipartBody.Builder()
            .setType("multipart/form-data".toMediaType())
            .addPart(
                MultipartBody.Part.createFormData(
                    "attachment_file1",
                    fileName,
                    bytes.toRequestBody("image/jpeg".toMediaType()),
                ),
            )
            .addFormDataPart("attachment_file1_url_utf8_name", String(fileName.toByteArray(), Charsets.UTF_8))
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
    }

    class UploadResponse(
        @JvmField val compressRequired: Boolean,
        @JvmField val attachments: String?,
        @JvmField val attachmentsCheck: String?,
        @JvmField val url: String?,
    )

    companion object {
        private const val BASE_URL_ATTACHMENT_SERVER = "https://img8.nga.cn/attach.php?"

        @JvmStatic
        fun decodePreflight(payload: String): String? {
            val bean = JSON.parseObject(
                payload,
                TopicPostBean::class.java,
                JSONReader.Feature.SupportSmartMatch,
            )
            return bean.data!!.auth
        }

        @JvmStatic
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
        @JvmStatic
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
