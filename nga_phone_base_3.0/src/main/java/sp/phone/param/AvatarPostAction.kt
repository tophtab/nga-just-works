package sp.phone.param

import sp.phone.util.StringUtils

class AvatarPostAction {
    private val func_: String = "avatar"
    private var icon_: String? = null
    private var __ngaClientChecksum: String? = null

    fun seticon_(icon: String?) {
        icon_ = icon
    }

    fun geticon_(): String? = icon_

    fun set__ngaClientChecksum(getngaClientChecksum: String?) {
        __ngaClientChecksum = getngaClientChecksum
    }

    override fun toString(): String {
        return StringBuilder()
            .append("lite=js&noprefix")
            .append("&func=")
            .append(func_)
            .append("&icon=")
            .append(StringUtils.encodeUrl(icon_, "GBK"))
            .append("&__ngaClientChecksum=")
            .append(__ngaClientChecksum)
            .toString()
    }
}
