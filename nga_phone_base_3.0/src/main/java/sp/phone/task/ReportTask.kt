package sp.phone.task

import com.alibaba.fastjson2.JSON
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.common.base.JavaBean
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

open class ReportTask(
    private val postForm: suspend (Map<String, String>, Map<String, String>) -> String = { queryMap, fieldMap ->
        RetrofitHelper.getInstance().serviceKt.post(queryMap = queryMap, fieldMap = fieldMap)
    },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    open class ResultBean : JavaBean {
        /**
         * error : {"0":"你在217秒后方可举报"}
         * data : {"0":"操作成功"}
         * time : 1601530856
         */
        var error: Map<String, String>? = null
        var data: Map<String, String>? = null
        var time: Int = 0
    }

    suspend fun pos(
        queryMap: Map<String, String>,
        fieldMap: Map<String, String>,
    ): Result<String> = suspendRunCatching {
        val body = withContext(ioDispatcher) { postForm(queryMap, fieldMap) }
        parseResult(body)
    }

    companion object {
        fun parseResult(payload: String?): String {
            val resultBean = JSON.parseObject(payload, ResultBean::class.java)
                ?: throw IllegalStateException("举报失败")
            val error = resultBean.error
            if (error != null) {
                throw IllegalStateException(error["0"])
            }
            val data = resultBean.data
                ?: throw IllegalStateException("举报失败")
            return data["0"].orEmpty()
        }
    }
}
