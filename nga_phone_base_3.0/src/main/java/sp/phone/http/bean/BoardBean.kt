package sp.phone.http.bean

import gov.anzong.androidnga.common.base.JavaBean

/**
 * Created by Justwen on 2019/6/16.
 */
class BoardBean : JavaBean {

    @JvmField
    var name: String? = null

    @JvmField
    var id: String? = null

    @JvmField
    var content: MutableList<ContentBean>? = null

    class ContentBean : JavaBean {

        @JvmField
        var fid: Int = 0

        @JvmField
        var name: String? = null

        @JvmField
        var info: String? = null

        @JvmField
        var nameS: String? = null

        @JvmField
        var infoS: String? = null

        @JvmField
        var stid: Int = 0

        @JvmField
        var head: String? = null
    }
}
