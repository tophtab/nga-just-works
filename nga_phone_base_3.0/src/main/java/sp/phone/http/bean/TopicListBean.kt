package sp.phone.http.bean

import gov.anzong.androidnga.common.base.JavaBean

/**
 * Created by Justwen on 2017/11/23.
 */
class TopicListBean : JavaBean {

    var data: DataBean? = null
    var encode: String? = null
    var time: Int = 0

    class DataBean : JavaBean {

        var __CU: CUBean? = null
        var __GLOBAL: String? = null
        var __F: FBean? = null
        var __ROWS: String? = null
        var __T: MutableMap<String, TBean>? = null
        var __T__ROWS: Int = 0
        var __T__ROWS_PAGE: Int = 0
        var __R__ROWS_PAGE: Int = 0

        class CUBean : JavaBean {

            var uid: Int = 0
            var group_bit: Int = 0
            var admincheck: String? = null
            var rvrc: Int = 0
        }

        class FBean : JavaBean {

            var topped_topic: String? = null
            var sub_forums: String? = null
            var fid: Int = 0

            @JvmField
            var name: String? = null
        }

        class TBean : JavaBean {

            var tid: Int = 0
            var fid: Int = 0
            var quote_from: Int = 0
            var quote_to: String? = null
            var topic_misc: String? = null
            var author: String? = null
            var authorid: String? = null
            var subject: String? = null
            var type: Int = 0
            var postdate: Int = 0
            var lastpost: Int = 0
            var lastposter: String? = null
            var replies: Int = 0
            var lastmodify: Int = 0
            var recommend: Int = 0
            var titlefont: String? = null
            var admin_ui: Int = 0
            var tpcurl: String? = null
            var __P: PBean? = null

            @JvmField
            var parent: String? = null

            @JvmField
            var topic_misc_var: MutableMap<String, String>? = null

            override fun toString(): String {
                return "TBean{" +
                    "tid=" + tid +
                    ", fid=" + fid +
                    ", subject='" + subject + '\'' +
                    ", type=" + type +
                    ", recommend=" + recommend +
                    '}'
            }

            class PBean : JavaBean {

                var tid: Int = 0
                var pid: Int = 0
                var authorid: String? = null
                var type: Int = 0
                var postdate: Int = 0
                var subject: String? = null
                var content: String? = null
            }
        }
    }
}
