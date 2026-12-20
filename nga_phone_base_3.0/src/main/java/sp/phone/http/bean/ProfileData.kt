package sp.phone.http.bean

import gov.anzong.androidnga.common.base.JavaBean

class ProfileData : JavaBean {

    var adminForums: MutableList<AdminForumsData>? = null
    var reputationEntryList: MutableList<ReputationData>? = null
    var avatarUrl: String? = null
    var emailAddress: String? = null
    var frame: String? = null
    var memberGroup: String? = null
    var money: String? = null
    var isMuted: Boolean = false
    var mutedTime: String? = null
    var isNuked: Boolean = false
    var phoneNumber: String? = null
    var postCount: String? = null
    var registerDate: String? = null
    var sign: String? = null
    var uid: String? = null
    var userName: String? = null

    @JvmField
    var ipLoc: String? = null
}
