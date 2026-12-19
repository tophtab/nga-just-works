package sp.phone.http.bean

import gov.anzong.androidnga.common.base.JavaBean

class User : JavaBean {

    var userId: String? = null
    var nickName: String? = null
    var cid: String? = null
    var replyString: String? = null
    var replyTotalNum: Int = 0
    var blackList: String? = ""
}
