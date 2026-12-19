package sp.phone.http.bean

import gov.anzong.androidnga.common.base.JavaBean

/**
 * Created by Justwen on 2017/6/10.
 */
class TopicPostBean : JavaBean {

    var data: DataBean? = null
    var encode: String? = null
    var time: Int = 0
    var debug: Any? = null

    class DataBean : JavaBean {

        var action: String? = null
        var fid: Int = 0
        var auth: String? = null
        var if_moderator: Int = 0
        var tid: String? = null
        var __CU: CUBean? = null
        var __GLOBAL: String? = null
        var __F: FBean? = null
        var attach_url: String? = null

        class CUBean : JavaBean {

            var uid: Int = 0
            var group_bit: Int = 0
            var admincheck: String? = null
            var rvrc: Int = 0
        }

        class FBean : JavaBean {

            var bit_data: Int = 0
            var fid: Int = 0
            var name: String? = null
        }
    }
}
