package sp.phone.http

/**
 * Created by Justwen on 2017/10/10.
 */
fun interface OnSimpleHttpCallBack<T> {

    fun onResult(data: T)
}
