package sp.phone.mvp.model;

import gov.anzong.androidnga.common.util.ForumUtils;

/**
 * Created by Justwen on 2017/11/25.
 */

public abstract class BaseModel {

    private volatile String mDomain;

    public BaseModel() {
    }

    public void detach() {
    }

    protected String getAvailableDomain() {
        if (mDomain == null) {
            mDomain = ForumUtils.getAvailableDomain();
        }
        return mDomain;
    }
}
