package sp.phone.task

import com.alibaba.fastjson2.JSON
import gov.anzong.androidnga.common.base.JavaBean
import gov.anzong.androidnga.http.OnHttpCallBack

open class ReportTask {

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

    fun pos(
        queryMap: Map<String, String>,
        fieldMap: Map<String, String>,
        callBack: OnHttpCallBack<String>,
    ) {
        TaskCoroutineBridge.postForm(
            queryMap,
            fieldMap,
            { body -> deliverResult(body, callBack) },
            { error -> callBack.onError(error.message) },
        )
    }

    companion object {
        @JvmStatic
        fun deliverResult(payload: String?, callBack: OnHttpCallBack<String>) {
            val resultBean = JSON.parseObject(payload, ResultBean::class.java)
            if (resultBean == null) {
                callBack.onError("举报失败")
                return
            }
            val error = resultBean.error
            val data = resultBean.data
            if (error != null) {
                callBack.onError(error["0"])
            } else if (data != null) {
                @Suppress("UNCHECKED_CAST")
                (callBack as OnHttpCallBack<String?>).onSuccess(data["0"])
            }
        }
    }
}
