package sp.phone.ui.reply

import android.content.Intent
import android.view.View
import androidx.fragment.app.Fragment
import sp.phone.common.PhoneConfiguration
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.thread.ArticleAccounts
import sp.phone.util.ActivityUtils

/** Shared business entry for both reader appearances; it never changes reader controls. */
class ArticleReplyNavigation {

    // Reader-scoped, main-thread only. The ViewModel never holds a Fragment or View.
    private var sequence: Long = 0L
    private var busy: Boolean = false

    class Request internal constructor(
        internal val source: Fragment,
        internal val view: View?,
        internal val account: String,
        internal val sequence: Long,
    )

    fun onReaderResumed() {
        sequence++
        busy = false
    }

    fun begin(source: Fragment): Request? {
        if (busy || !active(source)) {
            return null
        }
        busy = true
        ++sequence
        if (!UserManagerImpl.getInstance().hasValidUser()) {
            try {
                ActivityUtils.startLoginActivity(source.activity)
            } catch (failure: RuntimeException) {
                busy = false
                throw failure
            }
            return null
        }
        return Request(source, source.view, ArticleAccounts.fingerprint(), sequence)
    }

    fun cancel(request: Request?) {
        if (request != null && request.sequence == sequence) {
            busy = false
        }
    }

    @Suppress("DEPRECATION")
    fun launch(
        source: Fragment,
        request: Request?,
        intent: Intent,
        targetCurrent: Boolean,
        activityResult: Boolean,
    ) {
        if (request == null || request.sequence != sequence || !busy) {
            return
        }
        ++sequence
        val activity = source.activity
        if (!targetCurrent ||
            request.source !== source ||
            !active(source) ||
            activity == null ||
            source.view !== request.view ||
            !UserManagerImpl.getInstance().hasValidUser() ||
            request.account != ArticleAccounts.fingerprint()
        ) {
            busy = false
            return
        }
        try {
            intent.setClass(activity, PhoneConfiguration.getInstance().postActivityClass)
            if (activityResult) {
                activity.startActivityForResult(intent, ActivityUtils.REQUEST_CODE_TOPIC_POST)
            } else {
                source.startActivityForResult(intent, ActivityUtils.REQUEST_CODE_TOPIC_POST)
            }
        } catch (failure: RuntimeException) {
            busy = false
            throw failure
        }
    }

    companion object {
        private fun active(source: Fragment): Boolean {
            val activity = source.activity
            return source.isAdded &&
                source.isResumed &&
                source.view != null &&
                activity != null &&
                !activity.isFinishing &&
                !activity.isDestroyed
        }
    }
}
