package sp.phone.task;

import com.alibaba.fastjson2.JSON;

import java.util.Map;

import gov.anzong.androidnga.http.OnHttpCallBack;

public class ReportTask {

    public static class ResultBean implements gov.anzong.androidnga.common.base.JavaBean {

        /**
         * error : {"0":"你在217秒后方可举报"}
         * data : {"0":"操作成功"}
         * time : 1601530856
         */

        private Map<String, String> error;
        private Map<String, String> data;
        private int time;

        public Map<String, String> getError() {
            return error;
        }

        public Map<String, String> getData() {
            return data;
        }

        public void setData(Map<String, String> data) {
            this.data = data;
        }

        public void setError(Map<String, String> error) {
            this.error = error;
        }

        public int getTime() {
            return time;
        }

        public void setTime(int time) {
            this.time = time;
        }
    }

    public void pos(Map<String, String> queryMap, Map<String, String> fieldMap, OnHttpCallBack<String> callBack) {
        TaskCoroutineBridge.postForm(
                queryMap,
                fieldMap,
                body -> deliverResult(body, callBack),
                error -> callBack.onError(error.getMessage()));
    }

    static void deliverResult(String payload, OnHttpCallBack<String> callBack) {
        ResultBean resultBean = JSON.parseObject(payload, ResultBean.class);
        if (resultBean == null) {
            callBack.onError("举报失败");
        } else if (resultBean.error != null) {
            callBack.onError(resultBean.error.get("0"));
        } else if (resultBean.data != null) {
            callBack.onSuccess(resultBean.data.get("0"));
        }
    }
}
