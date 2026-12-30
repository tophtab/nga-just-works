package sp.phone.task

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sp.phone.param.SignPostParam
import java.net.URLEncoder

/**
 * 签名修改任务（协程版，移除 RxJava2）。
 */
class SignPostTask(
    private val postForm: suspend (Map<String, String>) -> String = { fields ->
        RetrofitHelper.getInstance().serviceKt.post(fieldMap = fields)
    },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun execute(postParam: SignPostParam): Result<String> {
        val params = linkedMapOf(
            "__lib" to "set_sign",
            "__act" to "set",
            "raw" to "3",
            "lite" to "js",
            "charset" to "gbk",
            "uid" to postParam.uid.orEmpty(),
            "sign" to URLEncoder.encode(postParam.sign.orEmpty(), "GBK"),
        )
        return suspendRunCatching {
            val response = withContext(ioDispatcher) { postForm(params) }
            if (response.contains("操作成功")) {
                "修改成功！"
            } else {
                throw IllegalStateException(response)
            }
        }
    }
}
