package gov.anzong.androidnga.util

import androidx.annotation.StringRes

/**
 * Created by Justwen on 2018/8/11.
 */
@Deprecated("Use gov.anzong.androidnga.base.util.ToastUtils instead")
object ToastUtils {

    fun showShortToast(text: String?) {
        gov.anzong.androidnga.base.util.ToastUtils.showToast(text)
    }

    fun showShortToast(@StringRes strId: Int) {
        gov.anzong.androidnga.base.util.ToastUtils.showToast(strId)
    }

    fun showToast(text: String?) {
        showShortToast(text)
    }

    fun showToast(@StringRes strId: Int) {
        showShortToast(strId)
    }
}
