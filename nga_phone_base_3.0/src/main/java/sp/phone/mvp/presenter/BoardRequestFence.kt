package sp.phone.mvp.presenter

import gov.anzong.androidnga.http.OnHttpCallBack
import java.util.function.Supplier

/** Board route/account receipt owner; non-board presenters retain their existing callbacks. */
class BoardRequestFence(private val owner: Supplier<Any?>) {
    private var generation: Long = 0L

    fun invalidate() {
        generation++
    }

    fun <T> guard(delegate: OnHttpCallBack<T>): OnHttpCallBack<T> {
        val ticket = generation
        val account = owner.get()
        return object : OnHttpCallBack<T> {
            private fun current(): Boolean = generation == ticket && owner.get() === account

            override fun onSuccess(data: T) {
                if (current()) delegate.onSuccess(data)
            }

            override fun onError(text: String?) {
                if (current()) delegate.onError(text)
            }

            override fun onError(msg: String?, t: Throwable?) {
                if (current()) delegate.onError(msg, t)
            }
        }
    }
}
