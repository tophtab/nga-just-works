package sp.phone.mvp.model

import gov.anzong.androidnga.common.base.JavaBean

/**
 * 获取版块列表
 * Created by elrond on 2017/9/29.
 */
class ForumsListModel : JavaBean {
    var code: Int = 0
    var msg: String? = null
    var result: ArrayList<Result>? = null

    class Result : JavaBean {
        var id: String? = null
        var name: String? = null
        var groups: ArrayList<Group>? = null
    }

    class Group : JavaBean {
        var id: String? = null
        var name: String? = null
        var forums: ArrayList<Forum>? = null
    }

    class Forum : JavaBean {
        var id: Int = 0
        var name: String? = null
        var stid: Int = 0

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other == null || javaClass != other.javaClass) return false

            val forum = other as Forum

            if (id != forum.id) return false
            return if (name != null) name == forum.name else forum.name == null
        }

        override fun hashCode(): Int {
            var result = id
            result = 31 * result + (name?.hashCode() ?: 0)
            return result
        }
    }
}
