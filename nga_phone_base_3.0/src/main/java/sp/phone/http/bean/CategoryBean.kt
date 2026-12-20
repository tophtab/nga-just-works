package sp.phone.http.bean

import gov.anzong.androidnga.common.base.JavaBean

class CategoryBean : JavaBean {

    var id: String? = null
    var name: String? = null
    var sub: MutableList<SubBean>? = null

    class SubBean : JavaBean {

        var name: String? = null
        var content: MutableList<ContentBean>? = null

        class ContentBean : JavaBean {

            var fid: Int = 0
            var name: String? = null
            var info: String? = null
            var nameS: String? = null
            var infoS: String? = null
            var stid: Int = 0
            var head: String? = null

            override fun toString(): String {
                return "ContentBean{" +
                    "fid=" + fid +
                    ", name='" + name + '\'' +
                    ", info='" + info + '\'' +
                    ", nameS='" + nameS + '\'' +
                    ", infoS='" + infoS + '\'' +
                    ", stid=" + stid +
                    ", head='" + head + '\'' +
                    '}'
            }
        }
    }
}
