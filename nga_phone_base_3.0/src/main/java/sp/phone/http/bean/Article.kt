package sp.phone.http.bean

import gov.anzong.androidnga.common.base.JavaBean

class Article : JavaBean {

    var title: String? = null
    var content: String? = null
    var floor: Int = 0
    var lastTime: String? = null
    var url: String? = null
    var user: User? = null
}
