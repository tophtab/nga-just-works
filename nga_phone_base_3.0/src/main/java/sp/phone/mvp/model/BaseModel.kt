package sp.phone.mvp.model

import gov.anzong.androidnga.common.util.ForumUtils

/**
 * Created by Justwen on 2017/11/25.
 */
open class BaseModel {

    @Volatile
    private var mDomain: String? = null

    open fun detach() {
    }

    protected open fun getAvailableDomain(): String {
        var domain = mDomain
        if (domain == null) {
            domain = ForumUtils.getAvailableDomain()
            mDomain = domain
        }
        return domain
    }
}
